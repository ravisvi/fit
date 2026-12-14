package com.ravi.fit.domain.coach

/**
 * Persisted or auto-derived pre-run pacing and durability focus cue surfaced on `Today` and `Runs`.
 *
 * @property sourceSessionId Health Connect session ID of the run that generated this cue.
 * @property sourceLabel Human-readable provenance badge (e.g., `"Auto cue · Tue, Nov 24"` or `"Coach cue ✨"`).
 * @property wholeRunCapBpm Optional whole-run heart-rate ceiling in BPM recommended for the next easy run.
 * @property openingPaceChip Short opening pace guidance chip (e.g., `"Open Km 1–2 ~7:55/km"`).
 * @property durabilityGoalChip Short continuous-running target chip (e.g., `"Goal: 22m continuous"`).
 * @property summaryLine One-line physiological rationale explaining the pacing target.
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when this cue was generated.
 * @property isCoachUpgraded `true` when produced or refined by the Cloud Gemini Coach.
 */
data class NextRunFocusCue(
    val sourceSessionId: String,
    val sourceLabel: String,
    val wholeRunCapBpm: Int?,
    val openingPaceChip: String,
    val durabilityGoalChip: String,
    val summaryLine: String,
    val createdAtEpochMillis: Long,
    val isCoachUpgraded: Boolean = false,
)

/**
 * Post-lift strength focus cue persisted from a Strength AI Coach debrief for a specific template.
 *
 * @property templateId Target master workout template identifier (or title slug when matched).
 * @property sourceSessionId Strength session ID whose debrief produced this cue.
 * @property headline Concise focus headline shown when launching or tailoring the next lift.
 * @property loadAdjustmentHint Quantified weight, rep, or RIR cue for the next session.
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when generated.
 */
data class NextStrengthFocusCue(
    val templateId: String,
    val sourceSessionId: String,
    val headline: String,
    val loadAdjustmentHint: String,
    val createdAtEpochMillis: Long,
)

/**
 * Actionable exercise swap proposal emitted in a Coach follow-up turn for 1-tap athlete confirmation.
 *
 * @property templateId Target workout template identifier where the swap applies.
 * @property fromExerciseId Existing exercise identifier to replace.
 * @property toExerciseId Recommended biomechanically equivalent exercise identifier.
 * @property reason Concise sports-science justification for the swap.
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when proposed.
 */
data class ProposedStrengthSwap(
    val templateId: String,
    val fromExerciseId: String,
    val toExerciseId: String,
    val reason: String,
    val createdAtEpochMillis: Long,
)

/**
 * Time-bounded (`7-day`) cross-modal athlete body/joint note shared between Running and Strength tailoring.
 *
 * @property note Short athlete-reported physical cue (e.g., `"Left knee tight on Km 4"`).
 * @property suggestedRunCapDeltaBpm Signed BPM offset applied to the easy-run ceiling (`<= 0` when protective).
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when saved.
 * @property expiresAtEpochMillis UTC epoch timestamp in milliseconds when this note automatically expires.
 */
data class CrossModalBodyNote(
    val note: String,
    val suggestedRunCapDeltaBpm: Int = 0,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)

/**
 * Persisted historical AI Coach note linked to a specific exercise so athletes see prior
 * form, load, or autoregulation guidance directly beneath the exercise in future workouts.
 *
 * @property exerciseId Canonical exercise identifier (e.g., `"barbell_squat"`).
 * @property note Concise coach takeaway or form/load note for this exercise.
 * @property sourceWorkoutKey Origin workout key (`"strength:<sessionId>"`) that produced this note.
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when this note was recorded.
 */
data class ExerciseCoachNote(
    val exerciseId: String,
    val note: String,
    val sourceWorkoutKey: String = "",
    val createdAtEpochMillis: Long,
)

/**
 * Lightweight timestamp index linking a persisted run Coach thread (`"run:<sessionId>"`) to the
 * run's start timestamp and duration so re-synced Health Connect runs resolve prior coaching even
 * when Health Connect assigns a new `sessionId`.
 *
 * @property workoutKey Canonical `"run:<sessionId>"` key where the thread's messages are stored.
 * @property startTimeEpochMillis Run start UTC epoch timestamp in milliseconds.
 * @property durationSeconds Run duration in whole seconds.
 */
data class RunThreadMetadata(
    val workoutKey: String,
    val startTimeEpochMillis: Long,
    val durationSeconds: Long,
)

/**
 * Structured initial post-workout analysis returned by the Cloud Gemini Performance Coach.
 *
 * @property headline Crisp one-sentence verdict summarizing the workout.
 * @property whatWentWell Bullet takeaways highlighting strong execution or progression.
 * @property diagnosis Bullet takeaways diagnosing cardiac drift, walk breaks, or RIR fatigue.
 * @property nextRunFocus Optional [NextRunFocusCue] extracted from a running debrief.
 * @property nextStrengthFocus Optional [NextStrengthFocusCue] extracted from a strength debrief.
 * @property exerciseNotes Optional per-exercise [ExerciseCoachNote] items extracted from a strength debrief.
 */
data class StructuredCoachDebrief(
    val headline: String,
    val whatWentWell: List<String>,
    val diagnosis: List<String>,
    val nextRunFocus: NextRunFocusCue? = null,
    val nextStrengthFocus: NextStrengthFocusCue? = null,
    val exerciseNotes: List<ExerciseCoachNote> = emptyList(),
)

/**
 * Structured follow-up chat response returned by the Cloud Gemini Coach with optional 1-tap updates.
 *
 * @property replyMarkdown Clean answer body rendered via `CoachRichTextRenderer`.
 * @property proposedRunFocus Optional updated [NextRunFocusCue] awaiting athlete confirmation.
 * @property proposedStrengthSwap Optional [ProposedStrengthSwap] awaiting athlete confirmation.
 * @property bodyNote Optional 7-day [CrossModalBodyNote] extracted from athlete symptom feedback.
 */
data class CoachFollowUpEnvelope(
    val replyMarkdown: String,
    val proposedRunFocus: NextRunFocusCue? = null,
    val proposedStrengthSwap: ProposedStrengthSwap? = null,
    val bodyNote: CrossModalBodyNote? = null,
)

/**
 * Discriminated union representing either a structured initial workout debrief or a follow-up Q&A turn.
 */
sealed interface ParsedCoachTurn {
    /**
     * Initial structured post-workout debrief rendered with semantic left accent bars.
     *
     * @property debrief Parsed [StructuredCoachDebrief] sections and optional next-session focus.
     */
    data class Debrief(val debrief: StructuredCoachDebrief) : ParsedCoachTurn

    /**
     * Conversational follow-up reply with optional inline delta confirmation actions.
     *
     * @property envelope Parsed [CoachFollowUpEnvelope] message and optional proposals.
     */
    data class FollowUp(val envelope: CoachFollowUpEnvelope) : ParsedCoachTurn
}

/**
 * Reconciled single-truth pre-run briefing combining auto-derived telemetry cues, Coach upgrades,
 * active lower-body fatigue guardrails, and cross-modal body notes.
 *
 * @property wholeRunCapBpm Single authoritative Zone 2 ceiling in BPM (`min` across active constraints).
 * @property capReasonLine Concise one-line explanation for [wholeRunCapBpm].
 * @property sourceBadge Short provenance label (`"Coach cue ✨"`, `"Auto cue · ..."`, or `"Zone 2 target"`).
 * @property openingPaceChip Concrete Km 1–2 opening pace guidance chip.
 * @property durabilityGoalChip Concrete continuous-running or Zone 2 duration goal chip.
 * @property summaryLine Brief coaching summary line for the next run.
 * @property bodyNoteLabel Optional active cross-modal body note banner text.
 * @property isPeakSoreness `true` when lower-body soreness is inside the `24–48h` peak DOMS window.
 * @property sourceSessionId Session ID of the run backing this briefing, if any.
 * @property isCoachUpgraded `true` when backed by an explicit Cloud Gemini Coach cue.
 */
data class PreRunBriefing(
    val wholeRunCapBpm: Int,
    val capReasonLine: String,
    val sourceBadge: String,
    val openingPaceChip: String,
    val durabilityGoalChip: String,
    val summaryLine: String,
    val bodyNoteLabel: String? = null,
    val isPeakSoreness: Boolean = false,
    val sourceSessionId: String? = null,
    val isCoachUpgraded: Boolean = false,
)

/**
 * Canonical Room `cueKey` and `category` constants shared across `CoachingCueDao` callers.
 */
object CoachingCueKeys {
    /** Category tag for active pre-run pacing cues. */
    const val CATEGORY_RUN_FOCUS: String = "RUN_FOCUS"

    /** Category tag for per-template next-lift strength cues. */
    const val CATEGORY_STRENGTH_FOCUS: String = "STRENGTH_FOCUS"

    /** Category tag for 7-day cross-modal athlete body notes. */
    const val CATEGORY_BODY_NOTE: String = "BODY_NOTE"

    /** Category tag for accepted or proposed strength swaps. */
    const val CATEGORY_STRENGTH_SWAP: String = "STRENGTH_SWAP"

    /** Category tag for same-day cached multi-variant Gemini tailoring bundles. */
    const val CATEGORY_TAILORED_VARIANTS: String = "TAILORED_VARIANTS"

    /** Category tag for persisted per-exercise historical Coach notes. */
    const val CATEGORY_EXERCISE_NOTES: String = "EXERCISE_NOTES"

    /** Category tag for run Coach thread timestamp metadata enabling Health Connect re-sync fallback. */
    const val CATEGORY_RUN_THREAD_META: String = "RUN_THREAD_META"

    /** Singleton Room key for the active pre-run focus cue. */
    const val KEY_ACTIVE_RUN_FOCUS: String = "run_focus_active"

    /** Singleton Room key for the active 7-day cross-modal body note. */
    const val KEY_ACTIVE_BODY_NOTE: String = "cross_modal_body_note"

    /** Default 7-day lifetime in milliseconds for cross-modal body notes. */
    const val BODY_NOTE_TTL_MILLIS: Long = 7L * 24L * 60L * 60L * 1_000L

    /** Timestamp tolerance window (`±5 minutes`) used to match re-synced Health Connect runs to saved threads. */
    const val RUN_TIMESTAMP_MATCH_WINDOW_MILLIS: Long = 5L * 60L * 1_000L

    /** Maximum number of historical Coach notes retained per exercise in `coaching_cues`. */
    const val MAX_HISTORICAL_NOTES_PER_EXERCISE: Int = 5

    /**
     * Normalizes raw template IDs or human-readable routine titles into canonical template slugs
     * so Coach debrief cues and exercise swaps match seeded templates reliably.
     *
     * @param rawIdOrTitle Raw template identifier or display title (e.g., `"Heavy Squat Based"`).
     */
    fun normalizeTemplateId(rawIdOrTitle: String): String {
        val slug = rawIdOrTitle.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return when (slug) {
            "heavy_squat_based", "heavy_squat" -> "heavy_squat"
            "heavy_benchpress_based", "heavy_bench_based", "heavy_bench" -> "heavy_bench"
            "heavy_deadlift_based", "heavy_deadlift" -> "heavy_deadlift"
            "home_full_body_timed_circuit", "home_full_body", "home_full_body_circuit" -> "home_full_body_circuit"
            else -> slug
        }
    }

    /**
     * Builds the Room `cueKey` for a template's next-lift strength focus cue.
     *
     * @param templateId Target template slug.
     */
    fun strengthFocusKey(templateId: String): String = "strength_focus:${templateId.trim()}"

    /**
     * Builds the Room `cueKey` for a template's accepted strength swap proposal.
     *
     * @param templateId Target template slug.
     */
    fun strengthSwapKey(templateId: String): String = "strength_swap:${templateId.trim()}"

    /**
     * Builds the Room `cueKey` caching same-day Gemini tailoring variants for `(templateId, lastSessionId, dateKey)`.
     *
     * @param templateId Target template slug.
     * @param lastSessionId Latest completed session ID for that template (or `"none"`).
     * @param dateKey Local ISO date string (e.g., `"2026-11-26"`).
     */
    fun tailoredVariantsKey(
        templateId: String,
        lastSessionId: String,
        dateKey: String,
    ): String = "tailored_variants:${templateId.trim()}:${lastSessionId.trim()}:${dateKey.trim()}"

    /**
     * Normalizes a raw exercise ID or display name into a stable lowercase underscore slug.
     *
     * @param rawIdOrName Raw exercise slug or display name (e.g., `"Barbell Squat"`).
     */
    fun normalizeExerciseId(rawIdOrName: String): String = rawIdOrName.trim()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')

    /**
     * Builds the Room `cueKey` storing historical Coach notes for [exerciseId].
     *
     * @param exerciseId Canonical exercise slug.
     */
    fun exerciseNotesKey(exerciseId: String): String = "exercise_notes:${normalizeExerciseId(exerciseId)}"

    /**
     * Builds the Room `cueKey` storing timestamp metadata for a run Coach thread.
     *
     * @param sessionId Health Connect run session ID.
     */
    fun runThreadMetaKey(sessionId: String): String = "run_thread_meta:${sessionId.trim()}"
}
