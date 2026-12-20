package com.ravi.fit.data.backup

import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.sanitizeSettings
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Typed failure categories emitted by [BackupJsonCodec] during strict `.sfbackup` parsing.
 */
enum class BackupFormatErrorReason {
    /** Input was empty or not a valid JSON object. */
    INVALID_JSON,

    /** Unexpected trailing tokens followed the root JSON object. */
    TRAILING_TOKENS,

    /** Envelope `format` did not match [BackupJsonCodec.FORMAT_ID]. */
    UNSUPPORTED_FORMAT,

    /** Envelope `formatVersion` was missing, `< 1`, or newer than [BackupJsonCodec.FORMAT_VERSION]. */
    UNSUPPORTED_FORMAT_VERSION,

    /** Archive `roomSchemaVersion` was `< 1` or newer than [FitDatabase.SCHEMA_VERSION]. */
    UNSUPPORTED_SCHEMA_VERSION,

    /** A mandatory envelope or entity field was missing. */
    MISSING_REQUIRED_FIELD,

    /** A field had an invalid type or out-of-domain value. */
    INVALID_FIELD_VALUE,

    /** A Base64-encoded cryptographic field could not be decoded. */
    INVALID_BASE64,
}

/**
 * Typed exception raised by [BackupJsonCodec] when decoding malformed or incompatible backups.
 *
 * @property reason Categorized format validation error.
 * @param message Human-readable diagnostic summary.
 * @param cause Optional underlying parser exception.
 */
class BackupFormatException(
    val reason: BackupFormatErrorReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Outer unencrypted JSON wrapper stored directly in `.sfbackup` files.
 *
 * @property format Format magic identifier (always [BackupJsonCodec.FORMAT_ID]).
 * @property formatVersion Envelope format version (`1`).
 * @property roomSchemaVersion Room database schema version active when exported.
 * @property exportedAtEpochMillis UTC epoch timestamp in milliseconds when exported.
 * @property encrypted Encrypted payload bytes and KDF metadata.
 */
data class BackupEnvelope(
    val format: String = BackupJsonCodec.FORMAT_ID,
    val formatVersion: Int = BackupJsonCodec.FORMAT_VERSION,
    val roomSchemaVersion: Int,
    val exportedAtEpochMillis: Long,
    val encrypted: EncryptedBackupPayload,
)

/**
 * Snapshot of all 7 Room database tables included in an encrypted backup archive.
 *
 * @property runAnnotations Rows from `run_annotations`.
 * @property coachMessages Rows from `coach_messages`.
 * @property exercises Rows from `exercises`.
 * @property workoutTemplates Rows from `workout_templates`.
 * @property workoutSessions Rows from `workout_sessions`.
 * @property sessionSets Rows from `session_sets`.
 * @property coachingCues Rows from `coaching_cues` (expired rows filtered out on export).
 */
data class BackupTables(
    val runAnnotations: List<RunAnnotationEntity> = emptyList(),
    val coachMessages: List<CoachMessageEntity> = emptyList(),
    val exercises: List<ExerciseEntity> = emptyList(),
    val workoutTemplates: List<WorkoutTemplateEntity> = emptyList(),
    val workoutSessions: List<WorkoutSessionEntity> = emptyList(),
    val sessionSets: List<SessionSetEntity> = emptyList(),
    val coachingCues: List<CoachingCueEntity> = emptyList(),
) {
    /** Total number of database rows across all 7 backed-up tables. */
    val totalRowCount: Int
        get() = runAnnotations.size +
            coachMessages.size +
            exercises.size +
            workoutTemplates.size +
            workoutSessions.size +
            sessionSets.size +
            coachingCues.size
}

/**
 * Decrypted backup payload containing schema metadata, all 8 DataStore settings, and 7 Room tables.
 *
 * @property roomSchemaVersion Room schema version active when the payload was created.
 * @property exportedAtEpochMillis UTC epoch timestamp in milliseconds when the payload was created.
 * @property settings Validated snapshot of all 8 user preferences.
 * @property tables Snapshot of all 7 Room database tables.
 */
data class BackupPayload(
    val roomSchemaVersion: Int,
    val exportedAtEpochMillis: Long,
    val settings: UserSettings,
    val tables: BackupTables,
)

/**
 * Pure `org.json` encoder and strict forward-safe decoder for `.sfbackup` envelopes and payloads.
 *
 * Contains zero references to secret stores or diagnostic buffers.
 */
object BackupJsonCodec {
    /** Canonical `.sfbackup` format magic identifier. */
    const val FORMAT_ID: String = "simplyfit-backup"

    /** Current supported `.sfbackup` envelope format version. */
    const val FORMAT_VERSION: Int = 1

    /** File extension used when saving encrypted archives via Storage Access Framework. */
    const val FILE_EXTENSION: String = ".sfbackup"

    // Outer envelope keys.
    private const val KEY_FORMAT = "format"
    private const val KEY_FORMAT_VERSION = "formatVersion"
    private const val KEY_ROOM_SCHEMA_VERSION = "roomSchemaVersion"
    private const val KEY_EXPORTED_AT = "exportedAtEpochMillis"
    private const val KEY_KDF = "kdf"
    private const val KEY_KDF_ITERATIONS = "kdfIterations"
    private const val KEY_SALT_BASE64 = "saltBase64"
    private const val KEY_IV_BASE64 = "ivBase64"
    private const val KEY_CIPHERTEXT_BASE64 = "ciphertextBase64"

    // Decrypted payload root keys.
    private const val KEY_SETTINGS = "settings"
    private const val KEY_TABLES = "tables"

    // DataStore settings keys (matching DataStoreSettingsRepository).
    private const val KEY_ZONE2_FLOOR_BPM = "zone2_floor_bpm"
    private const val KEY_ZONE2_CEILING_BPM = "zone2_ceiling_bpm"
    private const val KEY_WEEKLY_GOAL_SESSIONS = "weekly_goal_sessions"
    private const val KEY_RUNNING_STAGE = "running_stage"
    private const val KEY_COACH_MODEL = "gemini_coach_model"
    private const val KEY_ATHLETE_PROFILE = "athlete_profile_summary"
    private const val KEY_FIVE_SECOND_AUDIO_CUE = "timer_five_second_audio_cue_enabled"
    private const val KEY_GYM_EXPERIENCE_MODE = "gym_experience_mode"

    // Room table names.
    private const val TABLE_RUN_ANNOTATIONS = "run_annotations"
    private const val TABLE_COACH_MESSAGES = "coach_messages"
    private const val TABLE_EXERCISES = "exercises"
    private const val TABLE_WORKOUT_TEMPLATES = "workout_templates"
    private const val TABLE_WORKOUT_SESSIONS = "workout_sessions"
    private const val TABLE_SESSION_SETS = "session_sets"
    private const val TABLE_COACHING_CUES = "coaching_cues"

    private const val NULL_CHAR = '\u0000'

    /**
     * Serializes a [BackupEnvelope] into UTF-8 JSON suitable for writing to a `.sfbackup` file.
     *
     * @param envelope Outer envelope containing metadata and encrypted payload bytes.
     * @return Compact JSON representation of [envelope].
     */
    fun encodeEnvelope(envelope: BackupEnvelope): String {
        val encoder = Base64.getEncoder()
        return JSONObject()
            .put(KEY_FORMAT, envelope.format)
            .put(KEY_FORMAT_VERSION, envelope.formatVersion)
            .put(KEY_ROOM_SCHEMA_VERSION, envelope.roomSchemaVersion)
            .put(KEY_EXPORTED_AT, envelope.exportedAtEpochMillis)
            .put(KEY_KDF, envelope.encrypted.kdf)
            .put(KEY_KDF_ITERATIONS, envelope.encrypted.kdfIterations)
            .put(KEY_SALT_BASE64, encoder.encodeToString(envelope.encrypted.salt))
            .put(KEY_IV_BASE64, encoder.encodeToString(envelope.encrypted.iv))
            .put(KEY_CIPHERTEXT_BASE64, encoder.encodeToString(envelope.encrypted.ciphertext))
            .toString()
    }

    /**
     * Strictly parses and validates an outer `.sfbackup` JSON envelope.
     *
     * @param rawJson UTF-8 JSON string read from the backup file.
     * @return Validated [BackupEnvelope].
     * @throws BackupFormatException On malformed JSON, trailing tokens, unsupported version, or bad Base64.
     */
    fun decodeEnvelope(rawJson: String): BackupEnvelope {
        val root = parseStrictJsonObject(rawJson)
        val format = requireNonBlankString(root, KEY_FORMAT)
        if (format != FORMAT_ID) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.UNSUPPORTED_FORMAT,
                message = "Unsupported backup format.",
            )
        }
        val formatVersion = requireInt(root, KEY_FORMAT_VERSION)
        if (formatVersion < 1 || formatVersion > FORMAT_VERSION) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.UNSUPPORTED_FORMAT_VERSION,
                message = "Unsupported backup format version: $formatVersion.",
            )
        }
        val roomSchemaVersion = requireInt(root, KEY_ROOM_SCHEMA_VERSION)
        validateSchemaVersion(roomSchemaVersion)

        val exportedAt = requireLong(root, KEY_EXPORTED_AT)
        val kdf = requireNonBlankString(root, KEY_KDF)
        val kdfIterations = requireInt(root, KEY_KDF_ITERATIONS)
        val salt = decodeBase64Field(root, KEY_SALT_BASE64)
        val iv = decodeBase64Field(root, KEY_IV_BASE64)
        val ciphertext = decodeBase64Field(root, KEY_CIPHERTEXT_BASE64)

        return BackupEnvelope(
            format = format,
            formatVersion = formatVersion,
            roomSchemaVersion = roomSchemaVersion,
            exportedAtEpochMillis = exportedAt,
            encrypted = EncryptedBackupPayload(
                kdf = kdf,
                kdfIterations = kdfIterations,
                salt = salt,
                iv = iv,
                ciphertext = ciphertext,
            ),
        )
    }

    /**
     * Serializes a decrypted [BackupPayload] into UTF-8 JSON prior to encryption.
     *
     * @param payload Full backup payload containing settings and all 7 Room tables.
     * @return Compact JSON string representing [payload].
     */
    fun encodePayload(payload: BackupPayload): String {
        val tablesJson = JSONObject()
            .put(TABLE_RUN_ANNOTATIONS, encodeRunAnnotations(payload.tables.runAnnotations))
            .put(TABLE_COACH_MESSAGES, encodeCoachMessages(payload.tables.coachMessages))
            .put(TABLE_EXERCISES, encodeExercises(payload.tables.exercises))
            .put(TABLE_WORKOUT_TEMPLATES, encodeTemplates(payload.tables.workoutTemplates))
            .put(TABLE_WORKOUT_SESSIONS, encodeSessions(payload.tables.workoutSessions))
            .put(TABLE_SESSION_SETS, encodeSessionSets(payload.tables.sessionSets))
            .put(TABLE_COACHING_CUES, encodeCoachingCues(payload.tables.coachingCues))

        return JSONObject()
            .put(KEY_ROOM_SCHEMA_VERSION, payload.roomSchemaVersion)
            .put(KEY_EXPORTED_AT, payload.exportedAtEpochMillis)
            .put(KEY_SETTINGS, encodeSettings(payload.settings))
            .put(KEY_TABLES, tablesJson)
            .toString()
    }

    /**
     * Parses and validates a decrypted [BackupPayload] JSON document using `opt*` defaults for
     * forward-safe optional fields while rejecting unsupported schema versions or trailing tokens.
     *
     * @param rawJson Decrypted UTF-8 payload JSON string.
     * @return Parsed and sanitized [BackupPayload].
     * @throws BackupFormatException On malformed JSON, trailing tokens, or unsupported schema version.
     */
    fun decodePayload(rawJson: String): BackupPayload {
        val root = parseStrictJsonObject(rawJson)
        val roomSchemaVersion = requireInt(root, KEY_ROOM_SCHEMA_VERSION)
        validateSchemaVersion(roomSchemaVersion)

        val exportedAt = root.optLong(KEY_EXPORTED_AT, 0L)
        val settingsObj = root.optJSONObject(KEY_SETTINGS)
        val settings = if (settingsObj != null) decodeSettings(settingsObj) else UserSettings()

        val tablesObj = root.optJSONObject(KEY_TABLES)
            ?: throw BackupFormatException(
                reason = BackupFormatErrorReason.MISSING_REQUIRED_FIELD,
                message = "Backup payload is missing required '$KEY_TABLES' object.",
            )

        val tables = BackupTables(
            runAnnotations = decodeRunAnnotations(tablesObj.optJSONArray(TABLE_RUN_ANNOTATIONS)),
            coachMessages = decodeCoachMessages(tablesObj.optJSONArray(TABLE_COACH_MESSAGES)),
            exercises = decodeExercises(tablesObj.optJSONArray(TABLE_EXERCISES)),
            workoutTemplates = decodeTemplates(tablesObj.optJSONArray(TABLE_WORKOUT_TEMPLATES)),
            workoutSessions = decodeSessions(tablesObj.optJSONArray(TABLE_WORKOUT_SESSIONS)),
            sessionSets = decodeSessionSets(tablesObj.optJSONArray(TABLE_SESSION_SETS)),
            coachingCues = decodeCoachingCues(tablesObj.optJSONArray(TABLE_COACHING_CUES)),
        )

        return BackupPayload(
            roomSchemaVersion = roomSchemaVersion,
            exportedAtEpochMillis = exportedAt,
            settings = settings,
            tables = tables,
        )
    }

    /**
     * Validates that [schemaVersion] is supported by this app binary.
     *
     * @param schemaVersion Room schema version declared in the archive.
     */
    private fun validateSchemaVersion(schemaVersion: Int) {
        if (schemaVersion < 1 || schemaVersion > FitDatabase.SCHEMA_VERSION) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.UNSUPPORTED_SCHEMA_VERSION,
                message = "Backup schema version $schemaVersion is not supported by this app version.",
            )
        }
    }

    /**
     * Parses [rawJson] as a single root [JSONObject] and rejects any trailing non-whitespace tokens.
     *
     * @param rawJson Raw JSON text to parse.
     */
    private fun parseStrictJsonObject(rawJson: String): JSONObject {
        if (rawJson.isBlank()) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_JSON,
                message = "Backup JSON content is empty.",
            )
        }
        try {
            val tokener = JSONTokener(rawJson)
            val parsed = tokener.nextValue()
            if (parsed !is JSONObject) {
                throw BackupFormatException(
                    reason = BackupFormatErrorReason.INVALID_JSON,
                    message = "Backup root must be a JSON object.",
                )
            }
            if (tokener.nextClean() != NULL_CHAR) {
                throw BackupFormatException(
                    reason = BackupFormatErrorReason.TRAILING_TOKENS,
                    message = "Unexpected trailing content after backup JSON object.",
                )
            }
            return parsed
        } catch (exception: BackupFormatException) {
            throw exception
        } catch (exception: JSONException) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_JSON,
                message = "Backup JSON could not be parsed.",
                cause = exception,
            )
        }
    }

    /**
     * Reads a required non-blank string field from [obj].
     *
     * @param obj Source [JSONObject].
     * @param key Field name.
     */
    private fun requireNonBlankString(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.MISSING_REQUIRED_FIELD,
                message = "Missing required backup field '$key'.",
            )
        }
        val value = obj.opt(key)
        if (value !is String || value.isBlank()) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_FIELD_VALUE,
                message = "Backup field '$key' must be a non-blank string.",
            )
        }
        return value
    }

    /**
     * Reads a required integer field from [obj].
     *
     * @param obj Source [JSONObject].
     * @param key Field name.
     */
    private fun requireInt(obj: JSONObject, key: String): Int {
        if (!obj.has(key) || obj.isNull(key)) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.MISSING_REQUIRED_FIELD,
                message = "Missing required backup field '$key'.",
            )
        }
        val value = obj.opt(key)
        return when (value) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else {
                throw BackupFormatException(
                    reason = BackupFormatErrorReason.INVALID_FIELD_VALUE,
                    message = "Backup field '$key' is out of integer range.",
                )
            }
            else -> throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_FIELD_VALUE,
                message = "Backup field '$key' must be an integer.",
            )
        }
    }

    /**
     * Reads a required long field from [obj].
     *
     * @param obj Source [JSONObject].
     * @param key Field name.
     */
    private fun requireLong(obj: JSONObject, key: String): Long {
        if (!obj.has(key) || obj.isNull(key)) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.MISSING_REQUIRED_FIELD,
                message = "Missing required backup field '$key'.",
            )
        }
        val value = obj.opt(key)
        return when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_FIELD_VALUE,
                message = "Backup field '$key' must be an integer timestamp.",
            )
        }
    }

    /**
     * Decodes a required Base64 string field from [obj].
     *
     * @param obj Source [JSONObject].
     * @param key Field name.
     */
    private fun decodeBase64Field(obj: JSONObject, key: String): ByteArray {
        val encoded = requireNonBlankString(obj, key)
        return try {
            Base64.getDecoder().decode(encoded)
        } catch (exception: IllegalArgumentException) {
            throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_BASE64,
                message = "Backup field '$key' is not valid Base64.",
                cause = exception,
            )
        }
    }

    /**
     * Encodes all 8 [UserSettings] preferences into a JSON object.
     *
     * @param settings Current user settings snapshot.
     */
    private fun encodeSettings(settings: UserSettings): JSONObject {
        return JSONObject()
            .put(KEY_ZONE2_FLOOR_BPM, settings.zone2FloorBpm)
            .put(KEY_ZONE2_CEILING_BPM, settings.zone2CeilingBpm)
            .put(KEY_WEEKLY_GOAL_SESSIONS, settings.weeklyGoalSessions)
            .put(KEY_RUNNING_STAGE, settings.runningStage.name)
            .put(KEY_COACH_MODEL, settings.coachModel.name)
            .put(KEY_ATHLETE_PROFILE, settings.athleteProfileSummary)
            .put(KEY_FIVE_SECOND_AUDIO_CUE, settings.timerFiveSecondAudioCueEnabled)
            .put(KEY_GYM_EXPERIENCE_MODE, settings.gymExperienceMode.name)
    }

    /**
     * Decodes and sanitizes [UserSettings] using `opt*` defaults for forward compatibility.
     *
     * @param obj Settings [JSONObject] read from the payload.
     */
    private fun decodeSettings(obj: JSONObject): UserSettings {
        val rawStage = obj.optString(KEY_RUNNING_STAGE, RunningStage.BASE_BUILDER_60M.name)
        val stage = RunningStage.entries.firstOrNull { it.name == rawStage }
            ?: RunningStage.BASE_BUILDER_60M
        val rawCoachModel = if (obj.has(KEY_COACH_MODEL) && !obj.isNull(KEY_COACH_MODEL)) {
            obj.optString(KEY_COACH_MODEL)
        } else {
            null
        }
        val rawGymMode = obj.optString(KEY_GYM_EXPERIENCE_MODE, GymExperienceMode.BEGINNER.name)
        val gymMode = GymExperienceMode.entries.firstOrNull { it.name == rawGymMode }
            ?: GymExperienceMode.BEGINNER

        return sanitizeSettings(
            rawFloorBpm = obj.optInt(KEY_ZONE2_FLOOR_BPM, UserSettings.DEFAULT_FLOOR_BPM),
            rawCeilingBpm = obj.optInt(KEY_ZONE2_CEILING_BPM, UserSettings.DEFAULT_CEILING_BPM),
            rawWeeklyGoal = obj.optInt(KEY_WEEKLY_GOAL_SESSIONS, UserSettings.DEFAULT_WEEKLY_GOAL),
            stage = stage,
            coachModel = GeminiCoachModel.fromStoredValue(rawCoachModel),
            athleteProfileSummary = obj.optString(
                KEY_ATHLETE_PROFILE,
                RunCoachContext.DEFAULT_ATHLETE_PROFILE,
            ),
            timerFiveSecondAudioCueEnabled = obj.optBoolean(KEY_FIVE_SECOND_AUDIO_CUE, false),
            gymExperienceMode = gymMode,
        )
    }

    /** Encodes `run_annotations` entities. */
    private fun encodeRunAnnotations(items: List<RunAnnotationEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("sessionId", entity.sessionId)
                    .put("runTagName", entity.runTagName)
                    .put("notes", entity.notes)
                    .put("updatedAtEpochMillis", entity.updatedAtEpochMillis),
            )
        }
    }

    /** Decodes `run_annotations` entities. */
    private fun decodeRunAnnotations(array: JSONArray?): List<RunAnnotationEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_RUN_ANNOTATIONS)
            RunAnnotationEntity(
                sessionId = requireNonBlankString(obj, "sessionId"),
                runTagName = obj.optString("runTagName", ""),
                notes = obj.optString("notes", ""),
                updatedAtEpochMillis = obj.optLong("updatedAtEpochMillis", 0L),
            )
        }
    }

    /** Encodes `coach_messages` entities preserving explicit primary-key IDs. */
    private fun encodeCoachMessages(items: List<CoachMessageEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("id", entity.id)
                    .put("workoutKey", entity.workoutKey)
                    .put("workoutKind", entity.workoutKind)
                    .put("role", entity.role)
                    .put("content", entity.content)
                    .put("createdAtEpochMillis", entity.createdAtEpochMillis),
            )
        }
    }

    /** Decodes `coach_messages` entities preserving explicit primary-key IDs. */
    private fun decodeCoachMessages(array: JSONArray?): List<CoachMessageEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_COACH_MESSAGES)
            CoachMessageEntity(
                id = obj.optLong("id", 0L),
                workoutKey = requireNonBlankString(obj, "workoutKey"),
                workoutKind = obj.optString("workoutKind", ""),
                role = obj.optString("role", ""),
                content = obj.optString("content", ""),
                createdAtEpochMillis = obj.optLong("createdAtEpochMillis", 0L),
            )
        }
    }

    /** Encodes `exercises` entities. */
    private fun encodeExercises(items: List<ExerciseEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("exerciseId", entity.exerciseId)
                    .put("name", entity.name)
                    .put("movementPattern", entity.movementPattern)
                    .put("isTimedDefault", entity.isTimedDefault),
            )
        }
    }

    /** Decodes `exercises` entities. */
    private fun decodeExercises(array: JSONArray?): List<ExerciseEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_EXERCISES)
            ExerciseEntity(
                exerciseId = requireNonBlankString(obj, "exerciseId"),
                name = obj.optString("name", ""),
                movementPattern = obj.optString("movementPattern", ""),
                isTimedDefault = obj.optBoolean("isTimedDefault", false),
            )
        }
    }

    /** Encodes `workout_templates` entities. */
    private fun encodeTemplates(items: List<WorkoutTemplateEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("templateId", entity.templateId)
                    .put("sortOrder", entity.sortOrder)
                    .put("title", entity.title)
                    .put("focusBadge", entity.focusBadge)
                    .put("isTimedCircuit", entity.isTimedCircuit)
                    .put("workSeconds", entity.workSeconds)
                    .put("transitionSeconds", entity.transitionSeconds)
                    .put("restSeconds", entity.restSeconds)
                    .put("roundsCount", entity.roundsCount)
                    .put("slotsJson", entity.slotsJson)
                    .put("isArchived", entity.isArchived),
            )
        }
    }

    /** Decodes `workout_templates` entities with forward-safe `opt*` defaults. */
    private fun decodeTemplates(array: JSONArray?): List<WorkoutTemplateEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_WORKOUT_TEMPLATES)
            WorkoutTemplateEntity(
                templateId = requireNonBlankString(obj, "templateId"),
                sortOrder = obj.optInt("sortOrder", index),
                title = obj.optString("title", ""),
                focusBadge = obj.optString("focusBadge", ""),
                isTimedCircuit = obj.optBoolean("isTimedCircuit", false),
                workSeconds = obj.optInt("workSeconds", 0),
                transitionSeconds = obj.optInt("transitionSeconds", 0),
                restSeconds = obj.optInt("restSeconds", 0),
                roundsCount = obj.optInt("roundsCount", 1),
                slotsJson = obj.optString("slotsJson", "[]"),
                isArchived = obj.optBoolean("isArchived", false),
            )
        }
    }

    /** Encodes `workout_sessions` entities. */
    private fun encodeSessions(items: List<WorkoutSessionEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("sessionId", entity.sessionId)
                    .put("sourceTemplateId", entity.sourceTemplateId)
                    .put("title", entity.title)
                    .put("isTimedCircuit", entity.isTimedCircuit)
                    .put("workSeconds", entity.workSeconds)
                    .put("transitionSeconds", entity.transitionSeconds)
                    .put("restSeconds", entity.restSeconds)
                    .put("status", entity.status)
                    .put("startedAtEpochMillis", entity.startedAtEpochMillis)
                    .put("completedAtEpochMillis", entity.completedAtEpochMillis ?: JSONObject.NULL)
                    .put("hasStructuralChanges", entity.hasStructuralChanges)
                    .put("healthConnectSessionId", entity.healthConnectSessionId ?: JSONObject.NULL)
                    .put("notes", entity.notes)
                    .put("isSessionOnlyTailoring", entity.isSessionOnlyTailoring),
            )
        }
    }

    /** Decodes `workout_sessions` entities with explicit null handling and `opt*` defaults. */
    private fun decodeSessions(array: JSONArray?): List<WorkoutSessionEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_WORKOUT_SESSIONS)
            WorkoutSessionEntity(
                sessionId = requireNonBlankString(obj, "sessionId"),
                sourceTemplateId = obj.optString("sourceTemplateId", ""),
                title = obj.optString("title", ""),
                isTimedCircuit = obj.optBoolean("isTimedCircuit", false),
                workSeconds = obj.optInt("workSeconds", 0),
                transitionSeconds = obj.optInt("transitionSeconds", 0),
                restSeconds = obj.optInt("restSeconds", 0),
                status = obj.optString("status", "COMPLETED"),
                startedAtEpochMillis = obj.optLong("startedAtEpochMillis", 0L),
                completedAtEpochMillis = optNullableLong(obj, "completedAtEpochMillis"),
                hasStructuralChanges = obj.optBoolean("hasStructuralChanges", false),
                healthConnectSessionId = optNullableString(obj, "healthConnectSessionId"),
                notes = obj.optString("notes", ""),
                isSessionOnlyTailoring = obj.optBoolean("isSessionOnlyTailoring", false),
            )
        }
    }

    /** Encodes `session_sets` entities preserving explicit primary-key IDs. */
    private fun encodeSessionSets(items: List<SessionSetEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("setId", entity.setId)
                    .put("sessionId", entity.sessionId)
                    .put("exerciseOrder", entity.exerciseOrder)
                    .put("exerciseId", entity.exerciseId)
                    .put("exerciseName", entity.exerciseName)
                    .put("movementPattern", entity.movementPattern)
                    .put("setNumber", entity.setNumber)
                    .put("setType", entity.setType)
                    .put("weightLbs", entity.weightLbs)
                    .put("repsOrSeconds", entity.repsOrSeconds)
                    .put("isTimedSet", entity.isTimedSet)
                    .put("rir", entity.rir ?: JSONObject.NULL)
                    .put("isCompleted", entity.isCompleted)
                    .put("completedAtEpochMillis", entity.completedAtEpochMillis ?: JSONObject.NULL)
                    .put("targetRir", entity.targetRir ?: JSONObject.NULL),
            )
        }
    }

    /** Decodes `session_sets` entities preserving explicit primary-key IDs and nullable RIR values. */
    private fun decodeSessionSets(array: JSONArray?): List<SessionSetEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_SESSION_SETS)
            val weight = obj.optDouble("weightLbs", 0.0)
            SessionSetEntity(
                setId = obj.optLong("setId", 0L),
                sessionId = requireNonBlankString(obj, "sessionId"),
                exerciseOrder = obj.optInt("exerciseOrder", 0),
                exerciseId = obj.optString("exerciseId", ""),
                exerciseName = obj.optString("exerciseName", ""),
                movementPattern = obj.optString("movementPattern", ""),
                setNumber = obj.optInt("setNumber", 1),
                setType = obj.optString("setType", "WORKING"),
                weightLbs = if (weight.isFinite()) weight else 0.0,
                repsOrSeconds = obj.optInt("repsOrSeconds", 0),
                isTimedSet = obj.optBoolean("isTimedSet", false),
                rir = optNullableInt(obj, "rir"),
                isCompleted = obj.optBoolean("isCompleted", false),
                completedAtEpochMillis = optNullableLong(obj, "completedAtEpochMillis"),
                targetRir = optNullableInt(obj, "targetRir"),
            )
        }
    }

    /** Encodes `coaching_cues` entities. */
    private fun encodeCoachingCues(items: List<CoachingCueEntity>): JSONArray = JSONArray().apply {
        items.forEach { entity ->
            put(
                JSONObject()
                    .put("cueKey", entity.cueKey)
                    .put("category", entity.category)
                    .put("payloadJson", entity.payloadJson)
                    .put("sourceWorkoutKey", entity.sourceWorkoutKey)
                    .put("updatedAtEpochMillis", entity.updatedAtEpochMillis)
                    .put("expiresAtEpochMillis", entity.expiresAtEpochMillis ?: JSONObject.NULL)
                    .put("isDismissed", entity.isDismissed),
            )
        }
    }

    /** Decodes `coaching_cues` entities with explicit nullable expiration handling. */
    private fun decodeCoachingCues(array: JSONArray?): List<CoachingCueEntity> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val obj = requireArrayObject(array, index, TABLE_COACHING_CUES)
            CoachingCueEntity(
                cueKey = requireNonBlankString(obj, "cueKey"),
                category = obj.optString("category", ""),
                payloadJson = obj.optString("payloadJson", "{}"),
                sourceWorkoutKey = obj.optString("sourceWorkoutKey", ""),
                updatedAtEpochMillis = obj.optLong("updatedAtEpochMillis", 0L),
                expiresAtEpochMillis = optNullableLong(obj, "expiresAtEpochMillis"),
                isDismissed = obj.optBoolean("isDismissed", false),
            )
        }
    }

    /** Extracts a [JSONObject] element at [index] from [array] or throws [BackupFormatException]. */
    private fun requireArrayObject(array: JSONArray, index: Int, tableName: String): JSONObject {
        return array.optJSONObject(index)
            ?: throw BackupFormatException(
                reason = BackupFormatErrorReason.INVALID_FIELD_VALUE,
                message = "Entry $index in table '$tableName' must be a JSON object.",
            )
    }

    /** Reads an optional nullable [Long], returning `null` when absent or explicitly `JSONObject.NULL`. */
    private fun optNullableLong(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optLong(key)
    }

    /** Reads an optional nullable [Int], returning `null` when absent or explicitly `JSONObject.NULL`. */
    private fun optNullableInt(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optInt(key)
    }

    /** Reads an optional nullable [String], returning `null` when absent or explicitly `JSONObject.NULL`. */
    private fun optNullableString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key)
    }
}
