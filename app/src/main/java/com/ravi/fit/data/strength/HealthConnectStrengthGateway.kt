package com.ravi.fit.data.strength

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import com.ravi.fit.data.health.AndroidHealthConnectGateway
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

/**
 * Boundary for writing completed strength & timed-circuit sessions to Android Health Connect
 * (`EXERCISE_TYPE_STRENGTH_TRAINING`) as the unified phone health source of truth.
 */
interface HealthConnectStrengthGateway {
    /**
     * Writes a completed strength workout session to Health Connect and returns the assigned
     * Health Connect record ID, or `null` when Health Connect or `WRITE_EXERCISE` is unavailable.
     *
     * @param clientRecordId Stable local workout `sessionId` preventing duplicate writes.
     * @param title Workout routine title.
     * @param startTimeEpochMillis Session start UTC epoch milliseconds.
     * @param endTimeEpochMillis Session completion UTC epoch milliseconds.
     * @param notes Concise workout summary attached to the Health Connect record.
     */
    suspend fun writeCompletedStrengthSession(
        clientRecordId: String,
        title: String,
        startTimeEpochMillis: Long,
        endTimeEpochMillis: Long,
        notes: String,
    ): String?

    /**
     * Deletes a previously written strength session from Health Connect by its [clientRecordId]
     * when a reopened workout is discarded.
     *
     * @param clientRecordId Stable local workout `sessionId` used as the Health Connect client ID.
     */
    suspend fun deleteStrengthSession(clientRecordId: String) {}
}

/**
 * Production [HealthConnectStrengthGateway] writing [ExerciseSessionRecord] entries via
 * [HealthConnectClient.insertRecords] without failing local saves if permission is revoked.
 *
 * @property context Android [Context] used to resolve Health Connect SDK status and client.
 * @property zoneId Local [ZoneId] providing start and end UTC offsets.
 */
class AndroidHealthConnectStrengthGateway(
    private val context: Context,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : HealthConnectStrengthGateway {

    /**
     * Inserts or updates a single `EXERCISE_TYPE_STRENGTH_TRAINING` record in Health Connect when available.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param title Workout routine title.
     * @param startTimeEpochMillis Session start UTC epoch milliseconds.
     * @param endTimeEpochMillis Session completion UTC epoch milliseconds.
     * @param notes Concise workout summary text.
     */
    override suspend fun writeCompletedStrengthSession(
        clientRecordId: String,
        title: String,
        startTimeEpochMillis: Long,
        endTimeEpochMillis: Long,
        notes: String,
    ): String? {
        val client = resolveClientIfAvailable() ?: return null
        val safeEndMillis = maxOf(endTimeEpochMillis, startTimeEpochMillis + MIN_DURATION_MILLIS)
        val record = buildStrengthExerciseRecord(clientRecordId, title, startTimeEpochMillis, safeEndMillis, notes)
        return insertRecordSafely(client, record)
    }

    /**
     * Removes any Health Connect [ExerciseSessionRecord] matching [clientRecordId] without failing
     * local session deletes if permissions are missing or Health Connect is unavailable.
     *
     * @param clientRecordId Stable local workout `sessionId` matching `Metadata.clientRecordId`.
     */
    override suspend fun deleteStrengthSession(clientRecordId: String) {
        val client = resolveClientIfAvailable() ?: return
        try {
            client.deleteRecords(
                recordType = ExerciseSessionRecord::class,
                recordIdsList = emptyList(),
                clientRecordIdsList = listOf(clientRecordId),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Preserve local discard behavior even when Health Connect delete permission is revoked.
        }
    }

    /**
     * Constructs an [ExerciseSessionRecord] stamped with [Metadata.activelyRecorded] and a
     * monotonically increasing `clientRecordVersion` so re-finished sessions overwrite cleanly.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param title Workout routine title.
     * @param startMillis Session start UTC epoch milliseconds.
     * @param endMillis Clamped session end UTC epoch milliseconds (`> startMillis`).
     * @param notes Trimmed workout summary text.
     */
    internal fun buildStrengthExerciseRecord(
        clientRecordId: String,
        title: String,
        startMillis: Long,
        endMillis: Long,
        notes: String,
    ): ExerciseSessionRecord {
        val startInstant = Instant.ofEpochMilli(startMillis)
        val endInstant = Instant.ofEpochMilli(endMillis)
        return ExerciseSessionRecord(
            startTime = startInstant,
            startZoneOffset = zoneId.rules.getOffset(startInstant),
            endTime = endInstant,
            endZoneOffset = zoneId.rules.getOffset(endInstant),
            metadata = Metadata.activelyRecorded(
                device = Device(type = Device.TYPE_PHONE),
                clientRecordId = clientRecordId,
                clientRecordVersion = endMillis,
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = title.trim().ifEmpty { DEFAULT_STRENGTH_TITLE },
            notes = notes.trim().takeIf(String::isNotEmpty),
        )
    }

    /**
     * Returns an active [HealthConnectClient] when Health Connect is installed and available.
     */
    private fun resolveClientIfAvailable(): HealthConnectClient? {
        val appContext = context.applicationContext ?: context
        val sdkStatus = HealthConnectClient.getSdkStatus(
            appContext,
            AndroidHealthConnectGateway.PROVIDER_PACKAGE_NAME,
        )
        return if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(appContext)
        } else {
            null
        }
    }

    /**
     * Executes `insertRecords` while catching permission/IPC failures so local Room writes never fail.
     *
     * @param client Active [HealthConnectClient].
     * @param record Prepared [ExerciseSessionRecord] to insert.
     */
    private suspend fun insertRecordSafely(
        client: HealthConnectClient,
        record: ExerciseSessionRecord,
    ): String? {
        return try {
            client.insertRecords(listOf(record)).recordIdsList.firstOrNull()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Minimum session duration and fallback title constants for Health Connect inserts.
     */
    companion object {
        private const val MIN_DURATION_MILLIS: Long = 1_000L
        private const val DEFAULT_STRENGTH_TITLE: String = "Strength Training"
    }
}
