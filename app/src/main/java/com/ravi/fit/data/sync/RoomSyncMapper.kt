package com.ravi.fit.data.sync

import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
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
import java.security.MessageDigest

/**
 * Pure Kotlin bidirectional mappers between all 7 Room entities + 8 DataStore [UserSettings]
 * fields and Firestore-compatible `Map<String, Any?>` payloads.
 *
 * Guarantees that zero hardware-backed `AndroidKeyStore` secrets (Gemini API key, GitHub PAT,
 * tokens, or credentials) are ever included in any outbound sync map.
 */
object RoomSyncMapper {
    // region Secret guard

    /**
     * Asserts that [map] contains no keys matching [FirestoreSyncPaths.FORBIDDEN_SECRET_KEY_TOKENS].
     *
     * @param map Outbound or inbound payload map to inspect.
     * @throws IllegalArgumentException if any key matches a forbidden secret token.
     */
    fun requireNoSecretKeys(map: Map<String, Any?>) {
        val offendingKeys = map.keys.filter(::isForbiddenSecretKey)
        require(offendingKeys.isEmpty()) {
            "Forbidden secret key(s) detected in Firestore sync payload: ${offendingKeys.joinToString()}"
        }
    }

    /**
     * Checks whether [key] matches a forbidden secret key name or token segment.
     *
     * @param key Payload map key name.
     */
    fun isForbiddenSecretKey(key: String): Boolean {
        val normalized = key.trim().lowercase()
        if (normalized in FirestoreSyncPaths.FORBIDDEN_SECRET_KEY_TOKENS) return true
        val segments = normalized.split('_', '-', '.', ' ').filter { it.isNotEmpty() }.toSet()
        return segments.any { it in FirestoreSyncPaths.FORBIDDEN_SECRET_KEY_TOKENS } ||
            normalized.contains("apikey") ||
            normalized.contains("keystore") ||
            normalized.contains("githubpat") ||
            normalized.contains("privatekey") ||
            normalized.contains("credential") ||
            normalized.contains("password") ||
            normalized.contains("secret")
    }

    // endregion

    // region RunAnnotationEntity

    /** Converts a [RunAnnotationEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: RunAnnotationEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "sessionId" to entity.sessionId,
        "runTagName" to entity.runTagName,
        "notes" to entity.notes,
        "updatedAtEpochMillis" to entity.updatedAtEpochMillis,
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [RunAnnotationEntity] from a Firestore payload map. */
    fun runAnnotationFromMap(map: Map<String, Any?>): RunAnnotationEntity {
        requireNoSecretKeys(map)
        return RunAnnotationEntity(
            sessionId = map.requireString("sessionId"),
            runTagName = map.requireString("runTagName"),
            notes = map.optionalString("notes").orEmpty(),
            updatedAtEpochMillis = map.requireLong("updatedAtEpochMillis"),
        )
    }

    /** Wraps a [RunAnnotationEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(entity: RunAnnotationEntity, isDeleted: Boolean = false): FirestoreSyncRecord =
        FirestoreSyncRecord(
            docId = entity.sessionId,
            updatedAtEpochMillis = entity.updatedAtEpochMillis,
            isDeleted = isDeleted,
            payload = toMap(entity),
        )

    // endregion

    // region CoachMessageEntity

    /** Converts a [CoachMessageEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: CoachMessageEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "id" to entity.id,
        "workoutKey" to entity.workoutKey,
        "workoutKind" to entity.workoutKind,
        "role" to entity.role,
        "content" to entity.content,
        "createdAtEpochMillis" to entity.createdAtEpochMillis,
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [CoachMessageEntity] from a Firestore payload map. */
    fun coachMessageFromMap(map: Map<String, Any?>): CoachMessageEntity {
        requireNoSecretKeys(map)
        return CoachMessageEntity(
            id = map.optionalLong("id") ?: UNASSIGNED_LOCAL_ROW_ID,
            workoutKey = map.requireString("workoutKey"),
            workoutKind = map.requireString("workoutKind"),
            role = map.requireString("role"),
            content = map.requireString("content"),
            createdAtEpochMillis = map.requireLong("createdAtEpochMillis"),
        )
    }

    /**
     * Computes a deterministic, collision-free Firestore document ID for [entity] from its
     * workout key, modality, role, creation timestamp, and content instead of its local SQLite `id`.
     *
     * @param entity Source [CoachMessageEntity] row.
     */
    fun coachMessageDocId(entity: CoachMessageEntity): String {
        val canonicalInput = buildString {
            appendLengthPrefixed(entity.workoutKey)
            append(HASH_FIELD_SEPARATOR)
            appendLengthPrefixed(entity.workoutKind)
            append(HASH_FIELD_SEPARATOR)
            appendLengthPrefixed(entity.role)
            append(HASH_FIELD_SEPARATOR)
            append(entity.createdAtEpochMillis)
            append(HASH_FIELD_SEPARATOR)
            appendLengthPrefixed(entity.content)
        }
        return COACH_MESSAGE_DOC_ID_PREFIX + sha256Hex(canonicalInput)
    }

    /** Wraps a [CoachMessageEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(entity: CoachMessageEntity, isDeleted: Boolean = false): FirestoreSyncRecord =
        FirestoreSyncRecord(
            docId = coachMessageDocId(entity),
            updatedAtEpochMillis = entity.createdAtEpochMillis,
            isDeleted = isDeleted,
            payload = toMap(entity),
        )

    // endregion

    // region ExerciseEntity

    /** Converts an [ExerciseEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: ExerciseEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "exerciseId" to entity.exerciseId,
        "name" to entity.name,
        "movementPattern" to entity.movementPattern,
        "isTimedDefault" to entity.isTimedDefault,
    ).also(::requireNoSecretKeys)

    /** Reconstructs an [ExerciseEntity] from a Firestore payload map. */
    fun exerciseFromMap(map: Map<String, Any?>): ExerciseEntity {
        requireNoSecretKeys(map)
        return ExerciseEntity(
            exerciseId = map.requireString("exerciseId"),
            name = map.requireString("name"),
            movementPattern = map.requireString("movementPattern"),
            isTimedDefault = map.requireBoolean("isTimedDefault"),
        )
    }

    /** Wraps an [ExerciseEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(
        entity: ExerciseEntity,
        updatedAtEpochMillis: Long,
        isDeleted: Boolean = false,
    ): FirestoreSyncRecord = FirestoreSyncRecord(
        docId = entity.exerciseId,
        updatedAtEpochMillis = updatedAtEpochMillis,
        isDeleted = isDeleted,
        payload = toMap(entity),
    )

    // endregion

    // region WorkoutTemplateEntity

    /** Converts a [WorkoutTemplateEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: WorkoutTemplateEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "templateId" to entity.templateId,
        "sortOrder" to entity.sortOrder.toLong(),
        "title" to entity.title,
        "focusBadge" to entity.focusBadge,
        "isTimedCircuit" to entity.isTimedCircuit,
        "workSeconds" to entity.workSeconds.toLong(),
        "transitionSeconds" to entity.transitionSeconds.toLong(),
        "restSeconds" to entity.restSeconds.toLong(),
        "roundsCount" to entity.roundsCount.toLong(),
        "slotsJson" to entity.slotsJson,
        "isArchived" to entity.isArchived,
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [WorkoutTemplateEntity] from a Firestore payload map. */
    fun workoutTemplateFromMap(map: Map<String, Any?>): WorkoutTemplateEntity {
        requireNoSecretKeys(map)
        return WorkoutTemplateEntity(
            templateId = map.requireString("templateId"),
            sortOrder = map.requireInt("sortOrder"),
            title = map.requireString("title"),
            focusBadge = map.requireString("focusBadge"),
            isTimedCircuit = map.requireBoolean("isTimedCircuit"),
            workSeconds = map.requireInt("workSeconds"),
            transitionSeconds = map.requireInt("transitionSeconds"),
            restSeconds = map.requireInt("restSeconds"),
            roundsCount = map.requireInt("roundsCount"),
            slotsJson = map.requireString("slotsJson"),
            isArchived = map.optionalBoolean("isArchived") ?: false,
        )
    }

    /** Wraps a [WorkoutTemplateEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(
        entity: WorkoutTemplateEntity,
        updatedAtEpochMillis: Long,
        isDeleted: Boolean = false,
    ): FirestoreSyncRecord = FirestoreSyncRecord(
        docId = entity.templateId,
        updatedAtEpochMillis = updatedAtEpochMillis,
        isDeleted = isDeleted,
        payload = toMap(entity),
    )

    // endregion

    // region WorkoutSessionEntity

    /** Converts a [WorkoutSessionEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: WorkoutSessionEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "sessionId" to entity.sessionId,
        "sourceTemplateId" to entity.sourceTemplateId,
        "title" to entity.title,
        "isTimedCircuit" to entity.isTimedCircuit,
        "workSeconds" to entity.workSeconds.toLong(),
        "transitionSeconds" to entity.transitionSeconds.toLong(),
        "restSeconds" to entity.restSeconds.toLong(),
        "status" to entity.status,
        "startedAtEpochMillis" to entity.startedAtEpochMillis,
        "completedAtEpochMillis" to entity.completedAtEpochMillis,
        "hasStructuralChanges" to entity.hasStructuralChanges,
        "healthConnectSessionId" to entity.healthConnectSessionId,
        "notes" to entity.notes,
        "isSessionOnlyTailoring" to entity.isSessionOnlyTailoring,
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [WorkoutSessionEntity] from a Firestore payload map. */
    fun workoutSessionFromMap(map: Map<String, Any?>): WorkoutSessionEntity {
        requireNoSecretKeys(map)
        return WorkoutSessionEntity(
            sessionId = map.requireString("sessionId"),
            sourceTemplateId = map.requireString("sourceTemplateId"),
            title = map.requireString("title"),
            isTimedCircuit = map.requireBoolean("isTimedCircuit"),
            workSeconds = map.requireInt("workSeconds"),
            transitionSeconds = map.requireInt("transitionSeconds"),
            restSeconds = map.requireInt("restSeconds"),
            status = map.requireString("status"),
            startedAtEpochMillis = map.requireLong("startedAtEpochMillis"),
            completedAtEpochMillis = map.optionalLong("completedAtEpochMillis"),
            hasStructuralChanges = map.requireBoolean("hasStructuralChanges"),
            healthConnectSessionId = map.optionalString("healthConnectSessionId"),
            notes = map.optionalString("notes").orEmpty(),
            isSessionOnlyTailoring = map.optionalBoolean("isSessionOnlyTailoring") ?: false,
        )
    }

    /** Wraps a [WorkoutSessionEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(entity: WorkoutSessionEntity, isDeleted: Boolean = false): FirestoreSyncRecord =
        FirestoreSyncRecord(
            docId = entity.sessionId,
            updatedAtEpochMillis = entity.completedAtEpochMillis ?: entity.startedAtEpochMillis,
            isDeleted = isDeleted,
            payload = toMap(entity),
        )

    // endregion

    // region SessionSetEntity

    /** Converts a [SessionSetEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: SessionSetEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "setId" to entity.setId,
        "sessionId" to entity.sessionId,
        "exerciseOrder" to entity.exerciseOrder.toLong(),
        "exerciseId" to entity.exerciseId,
        "exerciseName" to entity.exerciseName,
        "movementPattern" to entity.movementPattern,
        "setNumber" to entity.setNumber.toLong(),
        "setType" to entity.setType,
        "weightLbs" to entity.weightLbs,
        "repsOrSeconds" to entity.repsOrSeconds.toLong(),
        "isTimedSet" to entity.isTimedSet,
        "rir" to entity.rir?.toLong(),
        "isCompleted" to entity.isCompleted,
        "completedAtEpochMillis" to entity.completedAtEpochMillis,
        "targetRir" to entity.targetRir?.toLong(),
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [SessionSetEntity] from a Firestore payload map. */
    fun sessionSetFromMap(map: Map<String, Any?>): SessionSetEntity {
        requireNoSecretKeys(map)
        return SessionSetEntity(
            setId = map.optionalLong("setId") ?: UNASSIGNED_LOCAL_ROW_ID,
            sessionId = map.requireString("sessionId"),
            exerciseOrder = map.requireInt("exerciseOrder"),
            exerciseId = map.requireString("exerciseId"),
            exerciseName = map.requireString("exerciseName"),
            movementPattern = map.requireString("movementPattern"),
            setNumber = map.requireInt("setNumber"),
            setType = map.requireString("setType"),
            weightLbs = map.requireDouble("weightLbs"),
            repsOrSeconds = map.requireInt("repsOrSeconds"),
            isTimedSet = map.requireBoolean("isTimedSet"),
            rir = map.optionalInt("rir"),
            isCompleted = map.requireBoolean("isCompleted"),
            completedAtEpochMillis = map.optionalLong("completedAtEpochMillis"),
            targetRir = map.optionalInt("targetRir"),
        )
    }

    /**
     * Computes a deterministic, collision-free Firestore document ID for [entity] from its
     * globally unique `sessionId`, `exerciseOrder`, and `setNumber` instead of its local SQLite `setId`.
     *
     * @param entity Source [SessionSetEntity] row.
     */
    fun sessionSetDocId(entity: SessionSetEntity): String {
        val canonicalInput = buildString {
            appendLengthPrefixed(entity.sessionId)
            append(HASH_FIELD_SEPARATOR)
            append(entity.exerciseOrder)
            append(HASH_FIELD_SEPARATOR)
            append(entity.setNumber)
        }
        return SESSION_SET_DOC_ID_PREFIX + sha256Hex(canonicalInput)
    }

    /** Wraps a [SessionSetEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(
        entity: SessionSetEntity,
        fallbackUpdatedAtEpochMillis: Long,
        isDeleted: Boolean = false,
    ): FirestoreSyncRecord = FirestoreSyncRecord(
        docId = sessionSetDocId(entity),
        updatedAtEpochMillis = entity.completedAtEpochMillis ?: fallbackUpdatedAtEpochMillis,
        isDeleted = isDeleted,
        payload = toMap(entity),
    )

    // endregion

    // region CoachingCueEntity

    /** Converts a [CoachingCueEntity] to a Firestore-compatible payload map. */
    fun toMap(entity: CoachingCueEntity): Map<String, Any?> = linkedMapOf<String, Any?>(
        "cueKey" to entity.cueKey,
        "category" to entity.category,
        "payloadJson" to entity.payloadJson,
        "sourceWorkoutKey" to entity.sourceWorkoutKey,
        "updatedAtEpochMillis" to entity.updatedAtEpochMillis,
        "expiresAtEpochMillis" to entity.expiresAtEpochMillis,
        "isDismissed" to entity.isDismissed,
    ).also(::requireNoSecretKeys)

    /** Reconstructs a [CoachingCueEntity] from a Firestore payload map. */
    fun coachingCueFromMap(map: Map<String, Any?>): CoachingCueEntity {
        requireNoSecretKeys(map)
        return CoachingCueEntity(
            cueKey = map.requireString("cueKey"),
            category = map.requireString("category"),
            payloadJson = map.requireString("payloadJson"),
            sourceWorkoutKey = map.requireString("sourceWorkoutKey"),
            updatedAtEpochMillis = map.requireLong("updatedAtEpochMillis"),
            expiresAtEpochMillis = map.optionalLong("expiresAtEpochMillis"),
            isDismissed = map.optionalBoolean("isDismissed") ?: false,
        )
    }

    /** Wraps a [CoachingCueEntity] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(entity: CoachingCueEntity, isDeleted: Boolean = false): FirestoreSyncRecord =
        FirestoreSyncRecord(
            docId = entity.cueKey,
            updatedAtEpochMillis = entity.updatedAtEpochMillis,
            isDeleted = isDeleted,
            payload = toMap(entity),
        )

    // endregion

    // region UserSettings (8 DataStore preferences)

    /** DataStore key matching `zone2_floor_bpm`. */
    const val KEY_ZONE2_FLOOR_BPM: String = "zone2_floor_bpm"

    /** DataStore key matching `zone2_ceiling_bpm`. */
    const val KEY_ZONE2_CEILING_BPM: String = "zone2_ceiling_bpm"

    /** DataStore key matching `weekly_goal_sessions`. */
    const val KEY_WEEKLY_GOAL_SESSIONS: String = "weekly_goal_sessions"

    /** DataStore key matching `running_stage`. */
    const val KEY_RUNNING_STAGE: String = "running_stage"

    /** DataStore key matching `gemini_coach_model`. */
    const val KEY_COACH_MODEL: String = "gemini_coach_model"

    /** DataStore key matching `athlete_profile_summary`. */
    const val KEY_ATHLETE_PROFILE_SUMMARY: String = "athlete_profile_summary"

    /** DataStore key matching `timer_five_second_audio_cue_enabled`. */
    const val KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED: String = "timer_five_second_audio_cue_enabled"

    /** DataStore key matching `gym_experience_mode`. */
    const val KEY_GYM_EXPERIENCE_MODE: String = "gym_experience_mode"

    /**
     * Converts all 8 non-secret DataStore [UserSettings] preferences to a Firestore-compatible map.
     */
    fun toMap(settings: UserSettings): Map<String, Any?> = linkedMapOf<String, Any?>(
        KEY_ZONE2_FLOOR_BPM to settings.zone2FloorBpm.toLong(),
        KEY_ZONE2_CEILING_BPM to settings.zone2CeilingBpm.toLong(),
        KEY_WEEKLY_GOAL_SESSIONS to settings.weeklyGoalSessions.toLong(),
        KEY_RUNNING_STAGE to settings.runningStage.name,
        KEY_COACH_MODEL to settings.coachModel.name,
        KEY_ATHLETE_PROFILE_SUMMARY to settings.athleteProfileSummary,
        KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED to settings.timerFiveSecondAudioCueEnabled,
        KEY_GYM_EXPERIENCE_MODE to settings.gymExperienceMode.name,
    ).also(::requireNoSecretKeys)

    /**
     * Reconstructs a validated [UserSettings] snapshot from a Firestore payload map using
     * [sanitizeSettings] so physiological bounds and defaults are always preserved.
     */
    fun userSettingsFromMap(map: Map<String, Any?>): UserSettings {
        requireNoSecretKeys(map)
        val rawFloor = map.optionalInt(KEY_ZONE2_FLOOR_BPM) ?: UserSettings.DEFAULT_FLOOR_BPM
        val rawCeiling = map.optionalInt(KEY_ZONE2_CEILING_BPM) ?: UserSettings.DEFAULT_CEILING_BPM
        val rawWeeklyGoal = map.optionalInt(KEY_WEEKLY_GOAL_SESSIONS) ?: UserSettings.DEFAULT_WEEKLY_GOAL
        val rawStage = map.optionalString(KEY_RUNNING_STAGE)
        val stage = RunningStage.entries.firstOrNull { it.name == rawStage }
            ?: RunningStage.BASE_BUILDER_60M
        val coachModel = GeminiCoachModel.fromStoredValue(map.optionalString(KEY_COACH_MODEL))
        val profile = map.optionalString(KEY_ATHLETE_PROFILE_SUMMARY)
            ?: RunCoachContext.DEFAULT_ATHLETE_PROFILE
        val fiveSecondCueEnabled = map.optionalBoolean(KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED) ?: false
        val rawGymMode = map.optionalString(KEY_GYM_EXPERIENCE_MODE)
        val gymMode = GymExperienceMode.entries.firstOrNull { it.name == rawGymMode }
            ?: GymExperienceMode.BEGINNER
        return sanitizeSettings(
            rawFloorBpm = rawFloor,
            rawCeilingBpm = rawCeiling,
            rawWeeklyGoal = rawWeeklyGoal,
            stage = stage,
            coachModel = coachModel,
            athleteProfileSummary = profile,
            timerFiveSecondAudioCueEnabled = fiveSecondCueEnabled,
            gymExperienceMode = gymMode,
        )
    }

    /** Wraps [UserSettings] inside a [FirestoreSyncRecord] envelope. */
    fun toSyncRecord(
        settings: UserSettings,
        updatedAtEpochMillis: Long,
        isDeleted: Boolean = false,
    ): FirestoreSyncRecord = FirestoreSyncRecord(
        docId = FirestoreSyncPaths.USER_SETTINGS_DOC_ID,
        updatedAtEpochMillis = updatedAtEpochMillis,
        isDeleted = isDeleted,
        payload = toMap(settings),
    )

    // endregion

    // region Deterministic docId helpers

    /** Sentinel local Room primary key instructing SQLite `AUTOINCREMENT` to assign a fresh row ID. */
    const val UNASSIGNED_LOCAL_ROW_ID: Long = 0L

    private const val COACH_MESSAGE_DOC_ID_PREFIX: String = "msg_"
    private const val SESSION_SET_DOC_ID_PREFIX: String = "set_"
    private const val HASH_ALGORITHM_SHA256: String = "SHA-256"
    private const val HASH_FIELD_SEPARATOR: String = "|"
    private const val LENGTH_PREFIX_SEPARATOR: String = ":"
    private const val HEX_FORMAT: String = "%02x"

    /**
     * Appends [value] with an explicit character length prefix to prevent delimiter collisions.
     *
     * @param value Raw string field to encode into a canonical hash input.
     */
    private fun StringBuilder.appendLengthPrefixed(value: String) {
        append(value.length)
        append(LENGTH_PREFIX_SEPARATOR)
        append(value)
    }

    /**
     * Returns the lowercase hexadecimal SHA-256 digest of [input].
     *
     * @param input Canonicalized UTF-8 key material.
     */
    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance(HASH_ALGORITHM_SHA256).digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> HEX_FORMAT.format(byte) }
    }

    // endregion

    // region Map extraction helpers

    private fun Map<String, Any?>.requireString(key: String): String =
        (this[key] as? String) ?: error("Missing or invalid String field '$key'")

    private fun Map<String, Any?>.optionalString(key: String): String? =
        this[key] as? String

    private fun Map<String, Any?>.requireLong(key: String): Long =
        (this[key] as? Number)?.toLong() ?: error("Missing or invalid Long field '$key'")

    private fun Map<String, Any?>.optionalLong(key: String): Long? =
        (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.requireInt(key: String): Int =
        (this[key] as? Number)?.toInt() ?: error("Missing or invalid Int field '$key'")

    private fun Map<String, Any?>.optionalInt(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<String, Any?>.requireDouble(key: String): Double =
        (this[key] as? Number)?.toDouble() ?: error("Missing or invalid Double field '$key'")

    private fun Map<String, Any?>.requireBoolean(key: String): Boolean =
        (this[key] as? Boolean) ?: error("Missing or invalid Boolean field '$key'")

    private fun Map<String, Any?>.optionalBoolean(key: String): Boolean? =
        this[key] as? Boolean

    // endregion
}
