package com.ravi.fit.data.backup

import androidx.room.withTransaction
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.settings.SettingsRepository
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Categorized failure reasons emitted when exporting an encrypted `.sfbackup` archive.
 */
enum class BackupExportErrorReason {
    /** Passphrase was blank or whitespace-only. */
    BLANK_PASSPHRASE,

    /** Writing bytes to the destination [OutputStream] failed. */
    IO_ERROR,

    /** Key derivation or AES-GCM encryption failed. */
    CRYPTO_ERROR,

    /** An unexpected error occurred while snapshotting or serializing data. */
    UNEXPECTED_ERROR,
}

/**
 * Typed outcome returned by [BackupRepository.exportBackup].
 */
sealed interface BackupExportResult {
    /**
     * Backup succeeded and was fully written to the destination stream.
     *
     * @property exportedAtEpochMillis UTC epoch timestamp recorded inside the archive.
     * @property totalRowCount Total number of Room rows written across all 7 tables.
     */
    data class Success(
        val exportedAtEpochMillis: Long,
        val totalRowCount: Int,
    ) : BackupExportResult

    /**
     * Backup failed before or during writing.
     *
     * @property reason Categorized export failure reason.
     * @property message Human-readable error message safe for display.
     */
    data class Failure(
        val reason: BackupExportErrorReason,
        val message: String,
    ) : BackupExportResult
}

/**
 * Categorized failure reasons emitted when restoring an encrypted `.sfbackup` archive.
 */
enum class BackupRestoreErrorReason {
    /** Restore was blocked because a live strength workout is currently in progress. */
    ACTIVE_WORKOUT_IN_PROGRESS,

    /** Passphrase was blank or whitespace-only. */
    BLANK_PASSPHRASE,

    /** Passphrase was incorrect or the encrypted archive was modified/corrupted. */
    WRONG_PASSPHRASE_OR_CORRUPT,

    /** Outer file is not a valid SimplyFit `.sfbackup` archive. */
    UNSUPPORTED_FORMAT,

    /** Archive `formatVersion` or `roomSchemaVersion` is newer than supported by this app. */
    UNSUPPORTED_VERSION,

    /** Decrypted payload JSON was malformed or failed structural validation. */
    INVALID_BACKUP_DATA,

    /** Reading bytes from the source [InputStream] failed or exceeded [BackupRepository.MAX_BACKUP_BYTES]. */
    IO_ERROR,

    /** An unexpected error occurred while applying the restore. */
    UNEXPECTED_ERROR,
}

/**
 * Typed outcome returned by [BackupRepository.restoreBackup].
 */
sealed interface BackupRestoreResult {
    /**
     * Backup was fully decrypted, validated, and atomically restored into Room and DataStore.
     *
     * @property exportedAtEpochMillis UTC epoch timestamp recorded inside the restored archive.
     * @property restoredRowCount Total number of Room rows restored across all 7 tables.
     */
    data class Success(
        val exportedAtEpochMillis: Long,
        val restoredRowCount: Int,
    ) : BackupRestoreResult

    /**
     * Restore failed without partially modifying existing Room or DataStore data.
     *
     * @property reason Categorized restore failure reason.
     * @property message Human-readable error message safe for display.
     */
    data class Failure(
        val reason: BackupRestoreErrorReason,
        val message: String,
    ) : BackupRestoreResult
}

/**
 * Coordinates zero-Firebase encrypted backup export and atomic full-replace restore for all 7
 * Room tables and all 8 DataStore user settings.
 *
 * Device-local secrets (`SecureApiKeyStore`, `SecureGitHubTokenStore`) and in-memory diagnostic
 * buffers (`DiagnosticLogBuffer`) are intentionally never referenced, exported, or overwritten.
 *
 * @property database Local [FitDatabase] backing the 7 exported/restored tables.
 * @property settingsRepository [SettingsRepository] supplying and replacing the 8 DataStore settings.
 * @property nowEpochMillis Injectable UTC clock used for export timestamps and expired cue pruning.
 * @property ioDispatcher Coroutine dispatcher used for crypto, JSON, stream I/O, and DB transactions.
 */
class BackupRepository(
    private val database: FitDatabase,
    private val settingsRepository: SettingsRepository,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Snapshots all 7 Room tables (skipping expired `coaching_cues`) and all 8 DataStore settings,
     * encrypts the JSON payload with [passphrase], and writes the `.sfbackup` envelope to [outputStream].
     *
     * @param outputStream Destination stream (e.g., opened via Storage Access Framework `CreateDocument`).
     * @param passphrase Non-blank user-chosen encryption passphrase.
     * @return Typed [BackupExportResult] describing success or failure.
     */
    suspend fun exportBackup(
        outputStream: OutputStream,
        passphrase: String,
    ): BackupExportResult = withContext(ioDispatcher) {
        if (passphrase.isBlank()) {
            return@withContext BackupExportResult.Failure(
                reason = BackupExportErrorReason.BLANK_PASSPHRASE,
                message = "Enter a passphrase to encrypt your backup.",
            )
        }
        try {
            val exportedAt = nowEpochMillis()
            val tables = readBackupTablesSnapshot(exportedAt)
            val settings = settingsRepository.settingsFlow.first()
            val payload = BackupPayload(
                roomSchemaVersion = FitDatabase.SCHEMA_VERSION,
                exportedAtEpochMillis = exportedAt,
                settings = settings,
                tables = tables,
            )
            val plaintextBytes = BackupJsonCodec.encodePayload(payload).toByteArray(StandardCharsets.UTF_8)
            val encrypted = BackupCrypto.encrypt(plaintext = plaintextBytes, passphrase = passphrase)
            val envelope = BackupEnvelope(
                roomSchemaVersion = FitDatabase.SCHEMA_VERSION,
                exportedAtEpochMillis = exportedAt,
                encrypted = encrypted,
            )
            val envelopeBytes = BackupJsonCodec.encodeEnvelope(envelope).toByteArray(StandardCharsets.UTF_8)
            outputStream.write(envelopeBytes)
            outputStream.flush()
            BackupExportResult.Success(
                exportedAtEpochMillis = exportedAt,
                totalRowCount = tables.totalRowCount,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: BackupCryptoException) {
            val reason = if (exception.reason == BackupCryptoErrorReason.BLANK_PASSPHRASE) {
                BackupExportErrorReason.BLANK_PASSPHRASE
            } else {
                BackupExportErrorReason.CRYPTO_ERROR
            }
            BackupExportResult.Failure(reason, exception.message ?: "Encryption failed.")
        } catch (exception: IOException) {
            BackupExportResult.Failure(
                reason = BackupExportErrorReason.IO_ERROR,
                message = "Could not write backup file.",
            )
        } catch (exception: Exception) {
            BackupExportResult.Failure(
                reason = BackupExportErrorReason.UNEXPECTED_ERROR,
                message = "Unexpected error while exporting backup.",
            )
        }
    }

    /**
     * Reads, decrypts, and fully validates an encrypted `.sfbackup` archive in memory before
     * atomically replacing all 7 Room tables and all 8 DataStore settings.
     *
     * Refuses to run when [isActiveWorkoutInProgress] is `true` so live timers and workout state
     * are never disrupted. On any failure, existing Room and DataStore data remain untouched.
     *
     * @param inputStream Source stream (e.g., opened via Storage Access Framework `OpenDocument`).
     * @param passphrase Passphrase used when the backup archive was created.
     * @param isActiveWorkoutInProgress `true` when an active strength workout is running.
     * @return Typed [BackupRestoreResult] describing success or failure.
     */
    suspend fun restoreBackup(
        inputStream: InputStream,
        passphrase: String,
        isActiveWorkoutInProgress: Boolean,
    ): BackupRestoreResult = withContext(ioDispatcher) {
        if (isActiveWorkoutInProgress) {
            return@withContext BackupRestoreResult.Failure(
                reason = BackupRestoreErrorReason.ACTIVE_WORKOUT_IN_PROGRESS,
                message = "Finish or discard your active workout before restoring a backup.",
            )
        }
        if (passphrase.isBlank()) {
            return@withContext BackupRestoreResult.Failure(
                reason = BackupRestoreErrorReason.BLANK_PASSPHRASE,
                message = "Enter your backup passphrase to restore.",
            )
        }
        try {
            val rawBytes = readBytesBounded(inputStream)
            val envelopeJson = String(rawBytes, StandardCharsets.UTF_8)
            val envelope = BackupJsonCodec.decodeEnvelope(envelopeJson)
            val plaintextBytes = BackupCrypto.decrypt(payload = envelope.encrypted, passphrase = passphrase)
            val payloadJson = String(plaintextBytes, StandardCharsets.UTF_8)
            val payload = BackupJsonCodec.decodePayload(payloadJson)

            applyRestoreAtomically(payload)

            BackupRestoreResult.Success(
                exportedAtEpochMillis = payload.exportedAtEpochMillis,
                restoredRowCount = payload.tables.totalRowCount,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: BackupCryptoException) {
            BackupRestoreResult.Failure(
                reason = mapCryptoRestoreError(exception.reason),
                message = exception.message ?: "Incorrect passphrase or corrupted backup file.",
            )
        } catch (exception: BackupFormatException) {
            BackupRestoreResult.Failure(
                reason = mapFormatRestoreError(exception.reason),
                message = exception.message ?: "Invalid backup file.",
            )
        } catch (exception: IOException) {
            BackupRestoreResult.Failure(
                reason = BackupRestoreErrorReason.IO_ERROR,
                message = exception.message ?: "Could not read backup file.",
            )
        } catch (exception: Exception) {
            BackupRestoreResult.Failure(
                reason = BackupRestoreErrorReason.UNEXPECTED_ERROR,
                message = "Unexpected error while restoring backup.",
            )
        }
    }

    /**
     * Captures a consistent transactional snapshot of all 7 Room tables, skipping expired
     * `coaching_cues` rows whose `expiresAtEpochMillis` has elapsed at or before [exportedAt].
     *
     * @param exportedAt Export UTC epoch timestamp in milliseconds.
     */
    private suspend fun readBackupTablesSnapshot(exportedAt: Long): BackupTables {
        return database.withTransaction {
            val runAnnotations = database.runAnnotationDao().observeAllAnnotations().first()
            val coachMessages = database.coachMessageDao().observeAllMessages().first()
            val strengthDao = database.strengthDao()
            val exercises = strengthDao.getAllExercises()
            val templates = strengthDao.getAllTemplates()
            val sessions = strengthDao.getAllSessions()
            val sessionSets = strengthDao.getAllSessionSets()
            val activeCues = database.coachingCueDao().getAllCues().filter { cue ->
                cue.expiresAtEpochMillis == null || cue.expiresAtEpochMillis > exportedAt
            }
            BackupTables(
                runAnnotations = runAnnotations,
                coachMessages = coachMessages,
                exercises = exercises,
                workoutTemplates = templates,
                workoutSessions = sessions,
                sessionSets = sessionSets,
                coachingCues = activeCues,
            )
        }
    }

    /**
     * Atomically replaces all 7 Room tables inside a single transaction preserving primary-key IDs,
     * then writes all 8 sanitized DataStore settings.
     *
     * @param payload Fully validated decrypted backup payload.
     */
    private suspend fun applyRestoreAtomically(payload: BackupPayload) {
        val tables = payload.tables
        database.withTransaction {
            database.clearAllTables()
            if (tables.runAnnotations.isNotEmpty()) {
                val runAnnotationDao = database.runAnnotationDao()
                tables.runAnnotations.forEach { annotation ->
                    runAnnotationDao.upsertAnnotation(annotation)
                }
            }
            if (tables.coachMessages.isNotEmpty()) {
                val coachMessageDao = database.coachMessageDao()
                tables.coachMessages.forEach { message ->
                    coachMessageDao.insertMessage(message)
                }
            }
            val strengthDao = database.strengthDao()
            if (tables.exercises.isNotEmpty()) {
                strengthDao.upsertExercises(tables.exercises)
            }
            if (tables.workoutTemplates.isNotEmpty()) {
                strengthDao.upsertTemplates(tables.workoutTemplates)
            }
            if (tables.workoutSessions.isNotEmpty()) {
                strengthDao.insertAllSessions(tables.workoutSessions)
            }
            if (tables.sessionSets.isNotEmpty()) {
                strengthDao.insertSets(tables.sessionSets)
            }
            if (tables.coachingCues.isNotEmpty()) {
                database.coachingCueDao().insertAllCues(tables.coachingCues)
            }
        }
        settingsRepository.replaceSettings(payload.settings)
    }

    /**
     * Reads bytes from [inputStream] enforcing [MAX_BACKUP_BYTES] to guard against oversized inputs.
     *
     * @param inputStream Source stream to read completely.
     */
    private fun readBytesBounded(inputStream: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(STREAM_BUFFER_SIZE_BYTES)
        var totalBytes = 0
        while (true) {
            val read = inputStream.read(buffer)
            if (read < 0) break
            totalBytes += read
            if (totalBytes > MAX_BACKUP_BYTES) {
                throw IOException("Backup file exceeds the ${MAX_BACKUP_BYTES / (1024 * 1024)} MB safety limit.")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    /** Maps a [BackupCryptoErrorReason] to a [BackupRestoreErrorReason]. */
    private fun mapCryptoRestoreError(reason: BackupCryptoErrorReason): BackupRestoreErrorReason {
        return if (reason == BackupCryptoErrorReason.BLANK_PASSPHRASE) {
            BackupRestoreErrorReason.BLANK_PASSPHRASE
        } else {
            BackupRestoreErrorReason.WRONG_PASSPHRASE_OR_CORRUPT
        }
    }

    /** Maps a [BackupFormatErrorReason] to a [BackupRestoreErrorReason]. */
    private fun mapFormatRestoreError(reason: BackupFormatErrorReason): BackupRestoreErrorReason {
        return when (reason) {
            BackupFormatErrorReason.UNSUPPORTED_FORMAT -> BackupRestoreErrorReason.UNSUPPORTED_FORMAT
            BackupFormatErrorReason.UNSUPPORTED_FORMAT_VERSION,
            BackupFormatErrorReason.UNSUPPORTED_SCHEMA_VERSION,
            -> BackupRestoreErrorReason.UNSUPPORTED_VERSION
            BackupFormatErrorReason.INVALID_JSON,
            BackupFormatErrorReason.TRAILING_TOKENS,
            BackupFormatErrorReason.MISSING_REQUIRED_FIELD,
            BackupFormatErrorReason.INVALID_FIELD_VALUE,
            BackupFormatErrorReason.INVALID_BASE64,
            -> BackupRestoreErrorReason.INVALID_BACKUP_DATA
        }
    }

    /**
     * Safety constants for [BackupRepository].
     */
    companion object {
        /** Upper bound on accepted `.sfbackup` file size (50 MB) to guard against OOM on invalid files. */
        const val MAX_BACKUP_BYTES: Int = 50 * 1024 * 1024

        /** Read buffer size in bytes when streaming from SAF [InputStream]. */
        private const val STREAM_BUFFER_SIZE_BYTES: Int = 8 * 1024
    }
}
