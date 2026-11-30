package com.ravi.fit.domain.strength

import com.ravi.fit.domain.coach.StrengthCoachContext

/**
 * Biomechanical movement-pattern taxonomy enabling 1-tap mid-workout exercise swaps when gym
 * equipment is busy and tracking lower-body CNS/muscular load alongside running.
 *
 * @property displayLabel Human-readable movement category name.
 * @property isHeavyLowerBody `true` for quad-dominant squat and posterior-chain hinge movements.
 */
enum class MovementPattern(
    val displayLabel: String,
    val isHeavyLowerBody: Boolean,
) {
    /** Horizontal pressing movements (e.g., Bench Press, DB Floor Press, Weighted Push-ups). */
    HORIZONTAL_PUSH("Horizontal Push", false),

    /** Vertical pressing movements (e.g., Overhead Press, Neutral Grip DB Press, Dips). */
    VERTICAL_PUSH("Vertical Push", false),

    /** Knee-dominant lower-body movements (e.g., Barbell Squat, Goblet Squat, Bulgarian Split Squat). */
    SQUAT("Squat", true),

    /** Hip-dominant posterior-chain movements (e.g., Deadlift, RDL, Kickstand RDL). */
    HINGE("Hinge", true),

    /** Vertical pulling movements (e.g., Pull-ups, Assisted Pull-ups, Single-Arm Pulldowns). */
    VERTICAL_PULL("Vertical Pull", false),

    /** Horizontal pulling & rear-delt movements (e.g., Seated Cable Row, DB Row, Face Pulls). */
    HORIZONTAL_PULL("Horizontal Pull", false),

    /** Anterior & rotational trunk stability movements (e.g., Leg Raises, Hollow Body Hold, Plank). */
    CORE("Core", false),

    /** Loaded locomotion & grip movements (e.g., Farmer's Carries, Suitcase Carries). */
    CARRY("Carry", false),
    ;

    /**
     * Safe lookup helper for persisted [MovementPattern] identifiers.
     */
    companion object {
        /**
         * Resolves [rawName] to a [MovementPattern], defaulting to [HORIZONTAL_PUSH] if unrecognized.
         *
         * @param rawName Stored enum identifier from Room or JSON.
         */
        fun fromStoredName(rawName: String?): MovementPattern =
            entries.firstOrNull { entry -> entry.name.equals(rawName?.trim(), ignoreCase = true) }
                ?: HORIZONTAL_PUSH
    }
}

/**
 * Classification tag applied to individual strength sets for ramping and autoregulation.
 *
 * @property shortBadge Compact single-letter badge (`"W"`, `"T"`, `"B"`) rendered on set rows.
 * @property displayLabel Full human-readable set intent label.
 */
enum class SetType(
    val shortBadge: String,
    val displayLabel: String,
) {
    /** Sub-maximal preparatory warm-up set (`W`). */
    WARMUP("W", "Warm-up"),

    /** Primary heavy top set of the day (`T`). */
    TOP("T", "Top"),

    /** Hypertrophy / volume back-off or straight working set (`B`). */
    WORKING("B", "Working"),
    ;

    /**
     * Safe lookup and cycling helpers for [SetType].
     */
    companion object {
        /**
         * Resolves [rawName] to a [SetType], defaulting safely to [WORKING].
         *
         * @param rawName Stored enum identifier from Room.
         */
        fun fromStoredName(rawName: String?): SetType =
            entries.firstOrNull { entry -> entry.name.equals(rawName?.trim(), ignoreCase = true) }
                ?: WORKING

        /**
         * Cycles to the next [SetType] (`WARMUP -> TOP -> WORKING -> WARMUP`) when tapped in the logger.
         *
         * @param current Current [SetType] assigned to the set.
         */
        fun next(current: SetType): SetType = when (current) {
            WARMUP -> TOP
            TOP -> WORKING
            WORKING -> WARMUP
        }
    }
}

/**
 * Canonical exercise entry inside the Movement-Pattern Exercise Library.
 *
 * @property exerciseId Stable slug identifier (e.g., `"barbell_bench_press"`).
 * @property name Display name shown on templates, swap sheets, and set logs.
 * @property movementPattern Biomechanical [MovementPattern] used for `⇄` equivalent swaps.
 * @property isTimedDefault `true` when sets default to seconds (holds/circuits) instead of reps.
 */
data class ExerciseDefinition(
    val exerciseId: String,
    val name: String,
    val movementPattern: MovementPattern,
    val isTimedDefault: Boolean = false,
)

/**
 * Ordered exercise slot stored inside a master [WorkoutTemplate].
 *
 * @property exerciseId Identifier of the [ExerciseDefinition] assigned to this slot.
 * @property exerciseName Cached display name of the exercise.
 * @property movementPattern Biomechanical [MovementPattern] of this slot.
 * @property targetSets Total number of sets cloned into a new live session.
 * @property targetRepsOrSeconds Default target repetitions (or duration in seconds when [isTimed] is `true`).
 * @property defaultWeightLbs Suggested starting load in pounds (`0.0` for bodyweight/timed).
 * @property isTimed `true` when sets track duration in seconds rather than repetitions.
 * @property includeWarmupSet Whether Set 1 defaults to [SetType.WARMUP] on ramping lifts.
 * @property includeTopSet Whether the primary working set defaults to [SetType.TOP] on ramping lifts.
 */
data class TemplateExerciseSlot(
    val exerciseId: String,
    val exerciseName: String,
    val movementPattern: MovementPattern,
    val targetSets: Int,
    val targetRepsOrSeconds: Int,
    val defaultWeightLbs: Double = 0.0,
    val isTimed: Boolean = false,
    val includeWarmupSet: Boolean = false,
    val includeTopSet: Boolean = false,
)

/**
 * Master reusable strength or timed-circuit blueprint cloned into a mutable [ActiveWorkoutSession].
 *
 * @property templateId Unique stable template identifier.
 * @property title Routine display name (e.g., `"Heavy Squat Based"`).
 * @property focusBadge Concise biomechanical or timer format pill label.
 * @property isTimedCircuit `true` for interval-driven circuits (e.g., `45s / 30s / 90s × 3`).
 * @property workSeconds Default work interval in seconds for timed circuits.
 * @property transitionSeconds Default jump-rope / station transition interval in seconds.
 * @property restSeconds Default rest timer duration in seconds between sets or rounds.
 * @property roundsCount Number of circuit rounds when [isTimedCircuit] is `true`.
 * @property slots Ordered list of [TemplateExerciseSlot] entries comprising the routine.
 * @property isArchived `true` when hidden from the active Strength Hub into the archive drawer.
 */
data class WorkoutTemplate(
    val templateId: String,
    val title: String,
    val focusBadge: String,
    val isTimedCircuit: Boolean,
    val workSeconds: Int,
    val transitionSeconds: Int,
    val restSeconds: Int,
    val roundsCount: Int,
    val slots: List<TemplateExerciseSlot>,
    val isArchived: Boolean = false,
)

/**
 * Mutable editor blueprint used inside the Phase 6 (`V0-06`) Program & Template Studio when
 * creating a brand-new routine or editing an existing [WorkoutTemplate].
 *
 * @property editingTemplateId Existing `templateId` being edited, or `null` when creating a new routine.
 * @property title User-editable routine display name.
 * @property focusBadge Short biomechanical or interval-format subtitle pill.
 * @property isTimedCircuit `true` for interval circuits; `false` for straight/ramping strength routines.
 * @property workSeconds Work station interval in seconds when [isTimedCircuit] is `true`.
 * @property transitionSeconds Station transition / jump-rope interval in seconds when [isTimedCircuit] is `true`.
 * @property restSeconds Rest duration in seconds between sets or circuit rounds.
 * @property roundsCount Number of rounds when [isTimedCircuit] is `true`.
 * @property slots Ordered [TemplateExerciseSlot] list configured in the editor.
 */
data class TemplateStudioDraft(
    val editingTemplateId: String? = null,
    val title: String = "",
    val focusBadge: String = "Custom Hybrid Routine",
    val isTimedCircuit: Boolean = false,
    val workSeconds: Int = 0,
    val transitionSeconds: Int = 0,
    val restSeconds: Int = 120,
    val roundsCount: Int = 1,
    val slots: List<TemplateExerciseSlot> = emptyList(),
) {
    /** Whether [title] is non-blank and at least one [TemplateExerciseSlot] has been configured. */
    val canSave: Boolean get() = title.isNotBlank() && slots.isNotEmpty()
}

/**
 * Mutable set row inside an [ActiveWorkoutSession] supporting steppers, RIR `0..4`, and Epley 1RM.
 *
 * @property setId Unique Room primary key of this set row.
 * @property setNumber 1-based ordinal within its parent exercise group.
 * @property setType Assigned [SetType] (`WARMUP`, `TOP`, or `WORKING`).
 * @property weightLbs Load in pounds (`0.0` for bodyweight).
 * @property repsOrSeconds Target/completed repetitions or duration in seconds.
 * @property isTimedSet `true` when [repsOrSeconds] represents seconds rather than reps.
 * @property rir Logged Reps-in-Reserve (`0..4`), or `null` until rated by the athlete.
 * @property isCompleted `true` when checked off by the athlete (unchecked sets never block Finish).
 * @property estimatedOneRepMaxLbs Live Epley estimated 1RM in pounds, or `null` when inapplicable.
 * @property targetRir Optional prescribed target Reps-in-Reserve (`0..4`) shown as a `🎯` coaching marker.
 */
data class LoggedStrengthSet(
    val setId: Long,
    val setNumber: Int,
    val setType: SetType,
    val weightLbs: Double,
    val repsOrSeconds: Int,
    val isTimedSet: Boolean,
    val rir: Int?,
    val isCompleted: Boolean,
    val estimatedOneRepMaxLbs: Double?,
    val targetRir: Int? = null,
)

/**
 * Grouped exercise card inside an [ActiveWorkoutSession] pairing ghost history, sets, and RIR hints.
 *
 * @property exerciseOrder 0-based position of this exercise inside the live session.
 * @property exerciseId Active [ExerciseDefinition] identifier.
 * @property exerciseName Display name of the exercise.
 * @property movementPattern Biomechanical [MovementPattern] used to filter `⇄` equivalent swaps.
 * @property ghostLastPerformance Optional prior-session reference (`"Last: 185 lb × 5 @ RIR 2"`).
 * @property sets Ordered list of [LoggedStrengthSet] rows for this exercise.
 * @property showEarlyRirZeroHint `true` when `RIR 0` was hit with uncompleted working sets remaining.
 */
data class ActiveExerciseGroup(
    val exerciseOrder: Int,
    val exerciseId: String,
    val exerciseName: String,
    val movementPattern: MovementPattern,
    val ghostLastPerformance: String?,
    val sets: List<LoggedStrengthSet>,
    val showEarlyRirZeroHint: Boolean,
)

/**
 * Live mutable strength or timed-circuit workout cloned from a [WorkoutTemplate].
 *
 * @property sessionId Unique workout session UUID.
 * @property sourceTemplateId Identifier of the [WorkoutTemplate] from which this session was cloned.
 * @property title Workout title.
 * @property isTimedCircuit `true` when running a timed interval/circuit template.
 * @property workSeconds Default work interval duration in seconds for circuit quick-timers.
 * @property transitionSeconds Default jump-rope / station transition duration in seconds.
 * @property restSeconds Default rest timer duration in seconds triggered on set completion.
 * @property startedAtEpochMillis UTC epoch timestamp in milliseconds when the workout started.
 * @property hasStructuralChanges `true` if exercises were swapped, reordered, added, or set counts changed.
 * @property notes Athlete workout notes.
 * @property exerciseGroups Ordered [ActiveExerciseGroup] cards in the live session.
 * @property roundsCount Total circuit rounds configured for the routine (`1` for straight-set workouts).
 * @property isSessionOnlyTailoring `true` when adjusted for today only without altering master template prompts.
 * @property sessionFocusCue Optional coaching focus banner displayed during the active workout.
 * @property sessionFocusBadge Optional compact focus chip label (e.g., `"Re-entry"` or `"Tailored"`).
 */
data class ActiveWorkoutSession(
    val sessionId: String,
    val sourceTemplateId: String,
    val title: String,
    val isTimedCircuit: Boolean,
    val workSeconds: Int,
    val transitionSeconds: Int,
    val restSeconds: Int,
    val startedAtEpochMillis: Long,
    val hasStructuralChanges: Boolean,
    val notes: String,
    val exerciseGroups: List<ActiveExerciseGroup>,
    val roundsCount: Int = 1,
    val isSessionOnlyTailoring: Boolean = false,
    val sessionFocusCue: String? = null,
    val sessionFocusBadge: String? = null,
)

/**
 * Sequential phase of the guided auto-advancing timed-circuit player.
 *
 * @property displayLabel Human-readable badge text rendered on the guided circuit player card.
 */
enum class CircuitPhase(val displayLabel: String) {
    /** Active exercise station interval (e.g., 45s work). */
    WORK("Work"),

    /** Station-to-station jump-rope or movement transition interval (e.g., 30s). */
    TRANSITION("Transition"),

    /** Recovery rest interval between full circuit rounds (e.g., 90s). */
    ROUND_REST("Round Rest"),

    /** Terminal state reached after the final station of the final round finishes. */
    COMPLETED("Completed"),
}

/**
 * Haptics-only state snapshot driving the guided auto-advancing timed-circuit player.
 *
 * @property isActive `true` once the guided circuit has been started and not yet reset.
 * @property isPaused `true` when the athlete paused the guided circuit countdown.
 * @property phase Current [CircuitPhase] (`WORK`, `TRANSITION`, `ROUND_REST`, or `COMPLETED`).
 * @property currentRound 1-based active round index.
 * @property totalRounds Total target rounds for the circuit routine.
 * @property currentStationIndex 0-based index of the active station in `session.exerciseGroups`.
 * @property currentStationName Display name of the active station, transition, or rest phase.
 * @property nextStationName Optional upcoming station or phase name shown in `"Up Next: ..."`.
 * @property remainingSeconds Countdown seconds remaining in the current phase.
 * @property totalSeconds Initial duration in seconds of the current phase for progress rendering.
 */
data class CircuitPlayerState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val phase: CircuitPhase = CircuitPhase.WORK,
    val currentRound: Int = 1,
    val totalRounds: Int = 3,
    val currentStationIndex: Int = 0,
    val currentStationName: String = "",
    val nextStationName: String? = null,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 0,
)

/**
 * Haptics-only visual countdown state for rest intervals and timed-circuit work/jump-rope stations.
 *
 * @property isRunning `true` while the countdown timer is actively ticking.
 * @property label Short timer phase caption (e.g., `"Rest Timer"`, `"Circuit Work"`, `"Jump Rope"`).
 * @property remainingSeconds Seconds remaining before haptic completion buzz.
 * @property totalSeconds Initial duration of the active countdown in seconds.
 */
data class RestTimerState(
    val isRunning: Boolean = false,
    val label: String = "Rest Timer",
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 0,
)

/**
 * Completed strength session snapshot shown in recent Strength history and fed directly into the
 * Cloud Gemini Strength AI Coach (`StrengthCoachContext`).
 *
 * @property sessionId Unique completed workout session identifier.
 * @property sourceTemplateId Source [WorkoutTemplate] identifier.
 * @property title Routine title.
 * @property isTimedCircuit Whether the session was a timed circuit.
 * @property startedAtEpochMillis Session start UTC epoch milliseconds.
 * @property completedAtEpochMillis Session completion UTC epoch milliseconds.
 * @property durationSeconds Elapsed workout duration in whole seconds.
 * @property completedSetCount Total number of checked-off sets.
 * @property totalVolumeLbs Sum of `weightLbs × reps` across completed weighted sets.
 * @property notes Athlete session notes.
 * @property coachContext Pre-built [StrengthCoachContext] ready for `WorkoutCoachCard`.
 */
data class CompletedStrengthWorkoutSummary(
    val sessionId: String,
    val sourceTemplateId: String,
    val title: String,
    val isTimedCircuit: Boolean,
    val startedAtEpochMillis: Long,
    val completedAtEpochMillis: Long,
    val durationSeconds: Long,
    val completedSetCount: Int,
    val totalVolumeLbs: Double,
    val notes: String,
    val coachContext: StrengthCoachContext,
)

/**
 * Ephemeral UI state for the `0ms` offline-first [TailorWorkoutSheet] modal bottom sheet.
 *
 * @property isOpen `true` while the tailoring bottom sheet is presented.
 * @property template Target master [WorkoutTemplate] being tailored, or `null` when closed.
 * @property legsReadiness Active [LegsReadiness] filter selection (`FRESH`, `NORMAL`, `SORE_PROTECT_RUN`).
 * @property timeBudget Active [TimeBudget] filter selection (`FULL`, `EXPRESS_30M`).
 * @property variants Map of readiness/time keys (`"fresh"`, `"normal"`, `"sore"`, `"express30"`) to [TailoredWorkoutPlan].
 * @property activePlan Currently previewed [TailoredWorkoutPlan] including any manual `±2.5 lb` nudges.
 * @property isRefiningWithCoach `true` while a non-blocking Cloud Gemini refinement request is in flight.
 * @property coachAdjustedCount Number of exercise or circuit values modified by Gemini refinement.
 * @property isApplyToActiveSession `true` when editing uncompleted sets of an in-progress session.
 */
data class TailorSheetUiState(
    val isOpen: Boolean = false,
    val template: WorkoutTemplate? = null,
    val legsReadiness: LegsReadiness = LegsReadiness.NORMAL,
    val timeBudget: TimeBudget = TimeBudget.FULL,
    val variants: Map<String, TailoredWorkoutPlan> = emptyMap(),
    val activePlan: TailoredWorkoutPlan? = null,
    val isRefiningWithCoach: Boolean = false,
    val coachAdjustedCount: Int = 0,
    val isApplyToActiveSession: Boolean = false,
)

/**
 * Unidirectional UI state snapshot driving the Phase 5–8 Strength Hub, Program & Template Studio,
 * continuity badges, `TailorWorkoutSheet`, and live workout logger.
 *
 * @property templates Ordered active master [WorkoutTemplate] routines (4 personal routines pre-seeded).
 * @property archivedTemplates Archived [WorkoutTemplate] routines available for 1-tap restoration.
 * @property exercises Movement-Pattern Exercise Library entries available for swaps, studio, and additions.
 * @property activeSession Currently active mutable [ActiveWorkoutSession], or `null` when idle.
 * @property completedSessions Recent finished [CompletedStrengthWorkoutSummary] sessions newest first.
 * @property restTimer Haptics-only [RestTimerState] for rest intervals and timed-circuit stations.
 * @property showFinishTemplatePrompt `true` when Finish requires choosing Keep vs. Update Template.
 * @property selectedCoachSessionId Optional `sessionId` of a completed workout focused in AI Coach.
 * @property studioDraft Active [TemplateStudioDraft] when the Template Studio editor is open, or `null`.
 * @property circuitPlayer Current [CircuitPlayerState] for guided timed-circuit sessions.
 * @property continuityByTemplateId Pre-computed [TemplateContinuityStatus] keyed by `templateId`.
 * @property tailorSheet Reactive [TailorSheetUiState] backing the `0ms` offline-first workout tailor sheet.
 * @property liveHeartRate Strength-only [LiveStrengthHeartRateState] streamed from the Pixel Watch companion.
 */
data class StrengthHubViewState(
    val templates: List<WorkoutTemplate> = emptyList(),
    val archivedTemplates: List<WorkoutTemplate> = emptyList(),
    val exercises: List<ExerciseDefinition> = emptyList(),
    val activeSession: ActiveWorkoutSession? = null,
    val completedSessions: List<CompletedStrengthWorkoutSummary> = emptyList(),
    val restTimer: RestTimerState = RestTimerState(),
    val showFinishTemplatePrompt: Boolean = false,
    val selectedCoachSessionId: String? = null,
    val studioDraft: TemplateStudioDraft? = null,
    val circuitPlayer: CircuitPlayerState = CircuitPlayerState(),
    val continuityByTemplateId: Map<String, TemplateContinuityStatus> = emptyMap(),
    val tailorSheet: TailorSheetUiState = TailorSheetUiState(),
    val liveHeartRate: LiveStrengthHeartRateState = LiveStrengthHeartRateState(),
)

/**
 * Continuity layoff tier derived from days since the same routine (and softened by cross-template
 * movement-pattern recency within `7` days).
 */
enum class LayoffTier {
    /** `0–10` days since same template: normal continuity and RIR-gated `+2.5 lb` progression. */
    NORMAL_1_10D,

    /** `11–20` days since same template: conservative `~-7.5%` re-entry deload and `🎯 RIR 3`. */
    RE_ENTRY_11_20D,

    /** `21+` days since same template: protective `~-12.5%` ramp-back, `🎯 RIR 3`, and `-1` working set. */
    RAMP_BACK_21D_PLUS,
}

/**
 * Athlete-selected lower-body and CNS readiness state in `TailorWorkoutSheet`.
 */
enum class LegsReadiness {
    /** Well-rested legs and nervous system; allows RIR-earned progression. */
    FRESH,

    /** Standard readiness preserving current continuity loads. */
    NORMAL,

    /** Heavy or sore legs; trims lower-body load/volume to protect upcoming Zone 2 runs. */
    SORE_PROTECT_RUN,
}

/**
 * Athlete-selected session duration budget in `TailorWorkoutSheet`.
 */
enum class TimeBudget {
    /** Standard full routine volume and intervals. */
    FULL,

    /** Condensed ~30-minute express prescription trimming accessory volume or circuit rounds. */
    EXPRESS_30M,
}

/**
 * Single tailored set prescription produced by `StrengthContinuityEngine`.
 *
 * @property setNumber 1-based ordinal within its exercise slot.
 * @property setType Prescribed [SetType] (`WARMUP`, `TOP`, or `WORKING`).
 * @property weightLbs Prescribed load in pounds (`0.0` for bodyweight/timed).
 * @property repsOrSeconds Prescribed repetition count or timed seconds.
 * @property isTimedSet `true` when [repsOrSeconds] represents seconds.
 * @property targetRir Optional target Reps-in-Reserve (`0..4`) rendered as `🎯 RIR N`.
 */
data class PrescribedSetSpec(
    val setNumber: Int,
    val setType: SetType,
    val weightLbs: Double,
    val repsOrSeconds: Int,
    val isTimedSet: Boolean,
    val targetRir: Int?,
)

/**
 * Before-vs-after exercise diff row rendered inside `TailorWorkoutSheet`.
 *
 * @property slotIndex 0-based index of the slot in the source [WorkoutTemplate].
 * @property exerciseId Target [ExerciseDefinition] slug.
 * @property exerciseName Exercise display name.
 * @property movementPattern Biomechanical [MovementPattern] of the exercise.
 * @property isAssistedMovement `true` when counterweight assistance is used (inverted deload math).
 * @property previousTopWeightLbs Prior completed top/working load for comparison, or `null` if none.
 * @property prescribedSets Ordered list of [PrescribedSetSpec] rows for this exercise.
 * @property summaryBeforeAfter Concise diff string (e.g., `"170 → 152.5 lb × 5 (-10%)"`).
 * @property previousSetCount Baseline set count before tailoring adjustments (used for `3→2 sets` diffs).
 * @property swappedFromExerciseName Original slot exercise name when replaced by an accepted Coach swap.
 */
data class TailoredExerciseDiff(
    val slotIndex: Int,
    val exerciseId: String,
    val exerciseName: String,
    val movementPattern: MovementPattern,
    val isAssistedMovement: Boolean,
    val previousTopWeightLbs: Double?,
    val prescribedSets: List<PrescribedSetSpec>,
    val summaryBeforeAfter: String,
    val previousSetCount: Int = prescribedSets.size,
    val swappedFromExerciseName: String? = null,
)

/**
 * Interval-only prescription diff for timed circuits (zero `lb` or `RIR` clutter).
 *
 * @property previousRounds Baseline round count from the template.
 * @property prescribedRounds Tailored round count for today's readiness and time budget.
 * @property previousWorkSeconds Baseline work station duration in seconds.
 * @property prescribedWorkSeconds Tailored work station duration in seconds.
 * @property prescribedTransitionSeconds Tailored transition/jump-rope duration in seconds.
 * @property prescribedRestSeconds Tailored between-round rest duration in seconds.
 * @property estimatedTotalMinutes Estimated total circuit duration in whole minutes.
 */
data class TailoredCircuitSpec(
    val previousRounds: Int,
    val prescribedRounds: Int,
    val previousWorkSeconds: Int,
    val prescribedWorkSeconds: Int,
    val prescribedTransitionSeconds: Int,
    val prescribedRestSeconds: Int,
    val estimatedTotalMinutes: Int,
)

/**
 * Complete session-only workout prescription generated instantaneously offline (`0ms`) and
 * optionally refined by Cloud Gemini.
 *
 * @property templateId Source [WorkoutTemplate] identifier.
 * @property templateTitle Routine display title.
 * @property isTimedCircuit `true` for interval circuits; `false` for straight/ramping strength.
 * @property layoffTier Evaluated [LayoffTier] (`NORMAL_1_10D`, `RE_ENTRY_11_20D`, `RAMP_BACK_21D_PLUS`).
 * @property daysSinceSameTemplate Elapsed whole days since this exact template was last completed, or `null`.
 * @property contextPillText Short context pill shown at the top of the sheet (e.g., `"14d since Squat · Re-entry"`).
 * @property rationale Concise sports-science explanation for the tailored plan.
 * @property focusBadge Short badge shown during the live workout (e.g., `"Re-entry"` or `"Express 30m"`).
 * @property legsReadiness Active [LegsReadiness] selection.
 * @property timeBudget Active [TimeBudget] selection.
 * @property exerciseDiffs Ordered [TailoredExerciseDiff] entries mirroring the template slots.
 * @property circuitSpec Optional [TailoredCircuitSpec] when [isTimedCircuit] is `true`.
 * @property isCoachRefined `true` when upgraded by a Cloud Gemini Coach response.
 */
data class TailoredWorkoutPlan(
    val templateId: String,
    val templateTitle: String,
    val isTimedCircuit: Boolean,
    val layoffTier: LayoffTier,
    val daysSinceSameTemplate: Int?,
    val contextPillText: String,
    val rationale: String,
    val focusBadge: String,
    val legsReadiness: LegsReadiness,
    val timeBudget: TimeBudget,
    val exerciseDiffs: List<TailoredExerciseDiff>,
    val circuitSpec: TailoredCircuitSpec? = null,
    val isCoachRefined: Boolean = false,
)

/**
 * Continuity status summary computed for each template card on `StrengthHubScreen` and `TodayScreen`.
 *
 * @property templateId Target [WorkoutTemplate] identifier.
 * @property layoffTier Evaluated [LayoffTier].
 * @property daysSinceSameTemplate Elapsed whole days since last completion of this template, or `null`.
 * @property badgeLabel Concise badge text (e.g., `"Last: 4d ago"`, `"Re-entry · 14d ago"`, `"Ramp-back · 26d"`).
 * @property lastSummaryLine Short summary of the last session or saved Coach hint.
 * @property defaultSafePlan Pre-computed [TailoredWorkoutPlan] ready for 1-tap start in `0ms`.
 * @property lastWorkoutRecapLine Concise recap of the most recent completed session for this template, independent of Coach cues.
 * @property coachFocusHeadline Optional persisted AI Coach focus headline for the next session of this template.
 */
data class TemplateContinuityStatus(
    val templateId: String,
    val layoffTier: LayoffTier,
    val daysSinceSameTemplate: Int?,
    val badgeLabel: String,
    val lastSummaryLine: String,
    val defaultSafePlan: TailoredWorkoutPlan,
    val lastWorkoutRecapLine: String? = null,
    val coachFocusHeadline: String? = null,
)

/**
 * Cached multi-variant tailoring payload fetched in a single background Gemini call so switching
 * readiness/time chips in `TailorWorkoutSheet` never waits on another network request.
 *
 * @property templateId Source [WorkoutTemplate] identifier.
 * @property lastSessionId Latest completed session ID anchoring the cache key (`"none"` when fresh).
 * @property dateKey Local ISO date (`YYYY-MM-DD`) invalidating cache across calendar days.
 * @property rationale Shared Coach rationale summarizing readiness trade-offs.
 * @property variants Map of variant key (`"fresh"`, `"normal"`, `"sore"`, `"express30"`) to [TailoredWorkoutPlan].
 */
data class TailoredVariantsBundle(
    val templateId: String,
    val lastSessionId: String,
    val dateKey: String,
    val rationale: String,
    val variants: Map<String, TailoredWorkoutPlan>,
) {
    /**
     * Resolves the closest matching [TailoredWorkoutPlan] for [legsReadiness] and [timeBudget].
     *
     * @param legsReadiness Selected [LegsReadiness] chip.
     * @param timeBudget Selected [TimeBudget] chip.
     */
    fun variantFor(
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
    ): TailoredWorkoutPlan? {
        if (timeBudget == TimeBudget.EXPRESS_30M) {
            return variants[KEY_EXPRESS_30M] ?: variants[KEY_NORMAL]
        }
        val key = when (legsReadiness) {
            LegsReadiness.FRESH -> KEY_FRESH
            LegsReadiness.NORMAL -> KEY_NORMAL
            LegsReadiness.SORE_PROTECT_RUN -> KEY_SORE
        }
        return variants[key] ?: variants[KEY_NORMAL]
    }

    /**
     * Canonical variant lookup keys shared with `CoachPromptBuilder` and `StructuredCoachJsonCodec`.
     */
    companion object {
        /** Variant key for [LegsReadiness.FRESH] + [TimeBudget.FULL]. */
        const val KEY_FRESH: String = "fresh"

        /** Variant key for [LegsReadiness.NORMAL] + [TimeBudget.FULL]. */
        const val KEY_NORMAL: String = "normal"

        /** Variant key for [LegsReadiness.SORE_PROTECT_RUN] + [TimeBudget.FULL]. */
        const val KEY_SORE: String = "sore"

        /** Variant key for [TimeBudget.EXPRESS_30M]. */
        const val KEY_EXPRESS_30M: String = "express30"
    }
}

