package com.ravi.fit.data.settings

import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.domain.coach.RunCoachContext

/**
 * Represents the user's active two-stage aerobic running progression mode.
 */
enum class RunningStage {
    /**
     * Stage 1: Aerobic Base Builder focused on reaching 60 continuous minutes in Zone 2
     * with less than 5% cardiac drift.
     */
    BASE_BUILDER_60M,

    /**
     * Stage 2: Nike Run Club Plan & 80/20 Run Log Mode for post-milestone structured training.
     */
    NRC_PLAN_LOG
}

/**
 * Controls how exercise substitution (`⇄ Swap`) behaves during live strength workouts.
 */
enum class GymExperienceMode {
    /**
     * Guided swap mode showing same-pattern movements plus curated primary-muscle equivalents
     * so newer lifters stay within safe biomechanical guardrails.
     */
    BEGINNER,

    /**
     * Extended swap mode unlocking broader cross-pattern muscle-group substitutes, full
     * exercise library search, and on-the-fly custom exercise creation directly inside Swap.
     */
    ADVANCED,
}

/**
 * Immutable snapshot of user-configurable training settings persisted on the device.
 *
 * @property zone2FloorBpm Lower heart-rate bound (in BPM) for the aerobic Zone 2 target window.
 * @property zone2CeilingBpm Upper heart-rate bound (in BPM) for the aerobic Zone 2 target window.
 * @property weeklyGoalSessions Target number of combined running and strength sessions per week.
 * @property runningStage Active aerobic progression mode governing the Runs experience.
 * @property coachModel Selected Cloud Gemini model preset used by the AI Performance Coach.
 * @property athleteProfileSummary Personal athlete background and goal context sent to the AI Coach.
 * @property timerFiveSecondAudioCueEnabled Opt-in flag enabling a non-focus-stealing 5-second countdown cue.
 * @property gymExperienceMode Active [GymExperienceMode] governing strength exercise swap scope.
 * @property selectedCoachModelId Selected dynamic Gemini model ID (`"auto"` or concrete backend model ID).
 * @property cachedCoachModels Cached backend-fetched [GeminiModelOption] list persisted locally in DataStore.
 */
data class UserSettings(
    val zone2FloorBpm: Int = DEFAULT_FLOOR_BPM,
    val zone2CeilingBpm: Int = DEFAULT_CEILING_BPM,
    val weeklyGoalSessions: Int = DEFAULT_WEEKLY_GOAL,
    val runningStage: RunningStage = RunningStage.BASE_BUILDER_60M,
    val coachModel: GeminiCoachModel = GeminiCoachModel.GEMINI_2_5_PRO,
    val athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    val timerFiveSecondAudioCueEnabled: Boolean = false,
    val gymExperienceMode: GymExperienceMode = GymExperienceMode.BEGINNER,
    val selectedCoachModelId: String = GeminiModelOption.AUTO_MODEL_ID,
    val cachedCoachModels: List<GeminiModelOption> = emptyList(),
) {
    /**
     * Resolves the concrete Gemini model ID to send in API requests, expanding `"auto"` to the
     * newest cached backend model (or [coachModel] fallback when offline/unfetched).
     */
    fun resolveEffectiveCoachModelId(): String {
        val cleaned = sanitizeDynamicModelId(selectedCoachModelId)
        if (!cleaned.equals(GeminiModelOption.AUTO_MODEL_ID, ignoreCase = true)) {
            return cleaned
        }
        return cachedCoachModels.firstOrNull { !it.isAuto && it.modelId.isNotBlank() }?.modelId
            ?: coachModel.modelId
    }

    /**
     * Resolves a concise human-readable label for the active Gemini model selection.
     */
    fun resolveSelectedModelDisplayLabel(): String {
        val cleaned = sanitizeDynamicModelId(selectedCoachModelId)
        if (cleaned.equals(GeminiModelOption.AUTO_MODEL_ID, ignoreCase = true)) {
            return GeminiModelOption.AUTO.displayLabel
        }
        return cachedCoachModels.firstOrNull { it.modelId.equals(cleaned, ignoreCase = true) }?.displayLabel
            ?: GeminiCoachModel.entries.firstOrNull { it.modelId.equals(cleaned, ignoreCase = true) }?.displayLabel
            ?: cleaned
    }

    /**
     * Resolves a concise human-readable display label for the concrete effective Gemini model
     * ([resolveEffectiveCoachModelId]), expanding `"auto"` to the active cached or fallback model label.
     */
    fun resolveEffectiveModelDisplayLabel(): String {
        val effectiveId = resolveEffectiveCoachModelId()
        return cachedCoachModels.firstOrNull { it.modelId.equals(effectiveId, ignoreCase = true) }?.displayLabel
            ?: GeminiCoachModel.entries.firstOrNull { it.modelId.equals(effectiveId, ignoreCase = true) }?.displayLabel
            ?: effectiveId
    }

    /**
     * Default physiological bounds and validation constants for [UserSettings].
     */
    companion object {
        /** Default Zone 2 lower heart-rate threshold in beats per minute. */
        const val DEFAULT_FLOOR_BPM = 126

        /** Default Zone 2 upper heart-rate threshold in beats per minute. */
        const val DEFAULT_CEILING_BPM = 144

        /** Default weekly hybrid adherence session goal. */
        const val DEFAULT_WEEKLY_GOAL = 3

        /** Minimum configurable heart-rate value in beats per minute. */
        const val MIN_BPM = 80

        /** Maximum configurable heart-rate value in beats per minute. */
        const val MAX_BPM = 210

        /** Minimum required heart-rate spread in beats per minute between Zone 2 floor and ceiling. */
        const val MIN_ZONE_GAP_BPM = 10

        /** Minimum selectable weekly session target. */
        const val MIN_WEEKLY_GOAL = 3

        /** Maximum selectable weekly session target. */
        const val MAX_WEEKLY_GOAL = 6

        /** Heart-rate reduction in beats per minute applied to the ceiling on leg-fatigue recovery days. */
        const val RECOVERY_CEILING_OFFSET_BPM = 5
    }
}

/**
 * Clamps raw persisted or user-supplied values into a guaranteed-valid [UserSettings] instance.
 *
 * @param rawFloorBpm Unvalidated Zone 2 floor heart rate in beats per minute.
 * @param rawCeilingBpm Unvalidated Zone 2 ceiling heart rate in beats per minute.
 * @param rawWeeklyGoal Unvalidated weekly hybrid workout session target.
 * @param stage Validated [RunningStage] mode to attach to the resulting settings.
 * @param coachModel Selected [GeminiCoachModel] preset for AI coaching.
 * @param athleteProfileSummary User-curated athlete context string (falls back to default if blank).
 * @param timerFiveSecondAudioCueEnabled Opt-in flag enabling the 5-second rest/circuit countdown cue.
 * @param gymExperienceMode Validated [GymExperienceMode] controlling swap scope during strength workouts.
 * @param selectedCoachModelId Selected dynamic Gemini model ID (`"auto"` or concrete slug).
 * @param cachedCoachModels Cached backend-discovered [GeminiModelOption] entries persisted locally.
 * @return A sanitized [UserSettings] respecting all physiological and goal bounds.
 */
fun sanitizeSettings(
    rawFloorBpm: Int,
    rawCeilingBpm: Int,
    rawWeeklyGoal: Int,
    stage: RunningStage,
    coachModel: GeminiCoachModel = GeminiCoachModel.GEMINI_2_5_PRO,
    athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    timerFiveSecondAudioCueEnabled: Boolean = false,
    gymExperienceMode: GymExperienceMode = GymExperienceMode.BEGINNER,
    selectedCoachModelId: String = GeminiModelOption.AUTO_MODEL_ID,
    cachedCoachModels: List<GeminiModelOption> = emptyList(),
): UserSettings {
    val sanitizedWeeklyGoal = rawWeeklyGoal.coerceIn(
        UserSettings.MIN_WEEKLY_GOAL,
        UserSettings.MAX_WEEKLY_GOAL
    )
    val maxAllowedFloor = UserSettings.MAX_BPM - UserSettings.MIN_ZONE_GAP_BPM
    val sanitizedFloor = rawFloorBpm.coerceIn(UserSettings.MIN_BPM, maxAllowedFloor)
    val minAllowedCeiling = sanitizedFloor + UserSettings.MIN_ZONE_GAP_BPM
    val sanitizedCeiling = rawCeilingBpm.coerceIn(minAllowedCeiling, UserSettings.MAX_BPM)
    val sanitizedProfile = athleteProfileSummary.trim().ifEmpty {
        RunCoachContext.DEFAULT_ATHLETE_PROFILE
    }
    val sanitizedModelId = sanitizeDynamicModelId(selectedCoachModelId)
    val sanitizedCachedModels = cachedCoachModels
        .asSequence()
        .filter { option -> !option.isAuto && isSafeDynamicModelId(option.modelId) }
        .map { option ->
            val cleanedId = option.modelId.trim().removePrefix("models/")
            option.copy(
                modelId = cleanedId,
                displayLabel = option.displayLabel.trim().ifEmpty { cleanedId },
                description = option.description.trim(),
            )
        }
        .distinctBy { option -> option.modelId }
        .toList()
    return UserSettings(
        zone2FloorBpm = sanitizedFloor,
        zone2CeilingBpm = sanitizedCeiling,
        weeklyGoalSessions = sanitizedWeeklyGoal,
        runningStage = stage,
        coachModel = coachModel,
        athleteProfileSummary = sanitizedProfile,
        timerFiveSecondAudioCueEnabled = timerFiveSecondAudioCueEnabled,
        gymExperienceMode = gymExperienceMode,
        selectedCoachModelId = sanitizedModelId,
        cachedCoachModels = sanitizedCachedModels,
    )
}

/**
 * Normalizes a dynamic Gemini model identifier, falling back to [GeminiModelOption.AUTO_MODEL_ID]
 * when blank or containing unsafe path characters.
 *
 * @param rawModelId Raw persisted or user-selected model identifier.
 */
fun sanitizeDynamicModelId(rawModelId: String?): String {
    val cleaned = rawModelId.orEmpty().trim().removePrefix("models/")
    if (cleaned.equals(GeminiModelOption.AUTO_MODEL_ID, ignoreCase = true)) {
        return GeminiModelOption.AUTO_MODEL_ID
    }
    return if (isSafeDynamicModelId(cleaned)) cleaned else GeminiModelOption.AUTO_MODEL_ID
}

/**
 * Returns `true` when [rawModelId] is non-empty and consists strictly of safe URL path token chars.
 *
 * @param rawModelId Candidate model identifier to validate.
 */
internal fun isSafeDynamicModelId(rawModelId: String): Boolean {
    val cleaned = rawModelId.trim().removePrefix("models/")
    return cleaned.isNotEmpty() && cleaned.all { ch ->
        ch.isLetterOrDigit() || ch == '-' || ch == '.' || ch == '_'
    }
}

/**
 * Adjusts the Zone 2 floor heart rate by [deltaBpm] while preserving at least
 * [UserSettings.MIN_ZONE_GAP_BPM] below the current ceiling.
 *
 * @param current Current [UserSettings] snapshot prior to adjustment.
 * @param deltaBpm Signed change in beats per minute to apply to [UserSettings.zone2FloorBpm].
 * @return Updated [UserSettings] with the clamped Zone 2 floor heart rate.
 */
fun adjustFloorBpm(current: UserSettings, deltaBpm: Int): UserSettings {
    val maxFloorBpm = (current.zone2CeilingBpm - UserSettings.MIN_ZONE_GAP_BPM)
        .coerceAtLeast(UserSettings.MIN_BPM)
    val updatedFloorBpm = (current.zone2FloorBpm + deltaBpm)
        .coerceIn(UserSettings.MIN_BPM, maxFloorBpm)
    return current.copy(zone2FloorBpm = updatedFloorBpm)
}

/**
 * Adjusts the Zone 2 ceiling heart rate by [deltaBpm] while preserving at least
 * [UserSettings.MIN_ZONE_GAP_BPM] above the current floor.
 *
 * @param current Current [UserSettings] snapshot prior to adjustment.
 * @param deltaBpm Signed change in beats per minute to apply to [UserSettings.zone2CeilingBpm].
 * @return Updated [UserSettings] with the clamped Zone 2 ceiling heart rate.
 */
fun adjustCeilingBpm(current: UserSettings, deltaBpm: Int): UserSettings {
    val minCeilingBpm = (current.zone2FloorBpm + UserSettings.MIN_ZONE_GAP_BPM)
        .coerceAtMost(UserSettings.MAX_BPM)
    val updatedCeilingBpm = (current.zone2CeilingBpm + deltaBpm)
        .coerceIn(minCeilingBpm, UserSettings.MAX_BPM)
    return current.copy(zone2CeilingBpm = updatedCeilingBpm)
}

/**
 * Adjusts the weekly hybrid training session goal by [deltaSessions] within
 * [UserSettings.MIN_WEEKLY_GOAL] and [UserSettings.MAX_WEEKLY_GOAL].
 *
 * @param current Current [UserSettings] snapshot prior to adjustment.
 * @param deltaSessions Signed change in weekly sessions to apply to [UserSettings.weeklyGoalSessions].
 * @return Updated [UserSettings] with the clamped weekly session target.
 */
fun adjustWeeklyGoal(current: UserSettings, deltaSessions: Int): UserSettings {
    val updatedGoal = (current.weeklyGoalSessions + deltaSessions).coerceIn(
        UserSettings.MIN_WEEKLY_GOAL,
        UserSettings.MAX_WEEKLY_GOAL
    )
    return current.copy(weeklyGoalSessions = updatedGoal)
}

/**
 * Computes the conservative Zone 2 recovery ceiling heart rate recommended when lower-body
 * strength fatigue is present, never dropping below [UserSettings.zone2FloorBpm].
 *
 * @param settings Active [UserSettings] containing the user's Zone 2 floor and ceiling bounds.
 * @return Recovery ceiling heart rate in beats per minute.
 */
fun recoveryCeilingBpm(settings: UserSettings): Int {
    return (settings.zone2CeilingBpm - UserSettings.RECOVERY_CEILING_OFFSET_BPM)
        .coerceAtLeast(settings.zone2FloorBpm)
}
