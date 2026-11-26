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
 * @property rir Logged Reps-in-Reserve (`0..4`), or `null` for warm-up/timed sets.
 * @property isCompleted `true` when checked off by the athlete (unchecked sets never block Finish).
 * @property estimatedOneRepMaxLbs Live Epley estimated 1RM in pounds, or `null` when inapplicable.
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
 * @property roundsCount Total circuit rounds configured for the routine (`1` for straight-set workouts).
 * @property startedAtEpochMillis UTC epoch timestamp in milliseconds when the workout started.
 * @property hasStructuralChanges `true` if exercises were swapped, reordered, added, or set counts changed.
 * @property notes Athlete workout notes.
 * @property exerciseGroups Ordered [ActiveExerciseGroup] cards in the live session.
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
 * Unidirectional UI state snapshot driving the Phase 5–6 Strength Hub, Program & Template Studio,
 * and live workout logger.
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
)

