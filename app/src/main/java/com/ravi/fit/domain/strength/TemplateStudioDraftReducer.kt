package com.ravi.fit.domain.strength

import kotlin.math.round

/**
 * Pure, deterministic state reducers for [TemplateStudioDraft] edits inside the Phase 6 (`V0-06`)
 * Program & Template Studio.
 */
object TemplateStudioDraftReducer {
    private const val DEFAULT_STRAIGHT_REST_SECONDS: Int = 120
    private const val DEFAULT_CIRCUIT_WORK_SECONDS: Int = 45
    private const val DEFAULT_CIRCUIT_TRANSITION_SECONDS: Int = 30
    private const val DEFAULT_CIRCUIT_REST_SECONDS: Int = 90
    private const val DEFAULT_CIRCUIT_ROUNDS: Int = 3
    private const val STRAIGHT_SET_ROUNDS: Int = 1
    private const val NO_CIRCUIT_SECONDS: Int = 0

    private const val MIN_REST_SECONDS: Int = 15
    private const val MAX_REST_SECONDS: Int = 300
    private const val MIN_WORK_SECONDS: Int = 10
    private const val MAX_WORK_SECONDS: Int = 180
    private const val MIN_TRANSITION_SECONDS: Int = 0
    private const val MAX_TRANSITION_SECONDS: Int = 120
    private const val MIN_ROUNDS: Int = 1
    private const val MAX_ROUNDS: Int = 10

    private const val DEFAULT_SLOT_SETS: Int = 3
    private const val DEFAULT_SLOT_REPS: Int = 8
    private const val DEFAULT_SLOT_TIMED_SECONDS: Int = 45
    private const val MIN_SLOT_SETS: Int = 1
    private const val MAX_SLOT_SETS: Int = 10
    private const val MIN_SLOT_REPS_OR_SECONDS: Int = 1
    private const val MAX_SLOT_REPS_OR_SECONDS: Int = 300
    private const val MIN_SLOT_WEIGHT_LBS: Double = 0.0
    private const val WEIGHT_ROUND_FACTOR: Double = 10.0
    private val NATURALLY_TIMED_EXERCISE_IDS: Set<String> = setOf(
        "hollow_body_hold",
        "plank_reach_outs",
        "farmers_carries",
        "suitcase_carries",
    )

    /**
     * Builds an initial empty [TemplateStudioDraft] for creating a brand-new routine.
     */
    fun newBlankDraft(): TemplateStudioDraft = TemplateStudioDraft()

    /**
     * Hydrates a [TemplateStudioDraft] from an existing persisted [template] for editing.
     *
     * @param template Existing [WorkoutTemplate] to load into the studio editor.
     */
    fun fromTemplate(template: WorkoutTemplate): TemplateStudioDraft = TemplateStudioDraft(
        editingTemplateId = template.templateId,
        title = template.title,
        focusBadge = template.focusBadge,
        isTimedCircuit = template.isTimedCircuit,
        workSeconds = template.workSeconds,
        transitionSeconds = template.transitionSeconds,
        restSeconds = template.restSeconds,
        roundsCount = template.roundsCount,
        slots = template.slots,
    )

    /**
     * Switches [draft] between straight-set strength mode and timed-circuit interval mode,
     * applying sensible sports-science timer defaults.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param isTimedCircuit Target mode (`true` for timed circuit, `false` for strength).
     */
    fun toggleTimedCircuit(
        draft: TemplateStudioDraft,
        isTimedCircuit: Boolean,
    ): TemplateStudioDraft {
        if (draft.isTimedCircuit == isTimedCircuit) return draft
        if (!isTimedCircuit) {
            val remappedSlots = draft.slots.map { slot ->
                if (slot.isTimed && !isNaturallyTimedSlot(slot)) {
                    slot.copy(
                        isTimed = false,
                        targetRepsOrSeconds = DEFAULT_SLOT_REPS,
                    )
                } else {
                    slot
                }
            }
            return draft.copy(
                isTimedCircuit = false,
                workSeconds = NO_CIRCUIT_SECONDS,
                transitionSeconds = NO_CIRCUIT_SECONDS,
                restSeconds = DEFAULT_STRAIGHT_REST_SECONDS,
                roundsCount = STRAIGHT_SET_ROUNDS,
                slots = remappedSlots,
            )
        }
        val circuitSlots = draft.slots.map { slot ->
            if (!slot.isTimed) {
                slot.copy(
                    isTimed = true,
                    targetRepsOrSeconds = DEFAULT_CIRCUIT_WORK_SECONDS,
                    includeWarmupSet = false,
                    includeTopSet = false,
                )
            } else {
                slot
            }
        }
        return draft.copy(
            isTimedCircuit = true,
            workSeconds = DEFAULT_CIRCUIT_WORK_SECONDS,
            transitionSeconds = DEFAULT_CIRCUIT_TRANSITION_SECONDS,
            restSeconds = DEFAULT_CIRCUIT_REST_SECONDS,
            roundsCount = DEFAULT_CIRCUIT_ROUNDS,
            slots = circuitSlots,
        )
    }

    /**
     * Returns `true` when [slot] represents an inherently isometric hold or loaded carry that
     * remains timed even in straight-set strength mode.
     *
     * @param slot Template exercise slot to inspect.
     */
    private fun isNaturallyTimedSlot(slot: TemplateExerciseSlot): Boolean =
        slot.exerciseId in NATURALLY_TIMED_EXERCISE_IDS ||
            slot.exerciseName.contains("Hold", ignoreCase = true) ||
            slot.exerciseName.contains("Plank", ignoreCase = true) ||
            slot.exerciseName.contains("Carry", ignoreCase = true) ||
            slot.exerciseName.contains("Carries", ignoreCase = true)

    /**
     * Adjusts `restSeconds` on [draft] by [deltaSeconds], clamped into `15..300s`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustRestSeconds(
        draft: TemplateStudioDraft,
        deltaSeconds: Int,
    ): TemplateStudioDraft = draft.copy(
        restSeconds = (draft.restSeconds + deltaSeconds).coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS),
    )

    /**
     * Adjusts circuit `workSeconds` on [draft] by [deltaSeconds], clamped into `10..180s`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustWorkSeconds(
        draft: TemplateStudioDraft,
        deltaSeconds: Int,
    ): TemplateStudioDraft = draft.copy(
        workSeconds = (draft.workSeconds + deltaSeconds).coerceIn(MIN_WORK_SECONDS, MAX_WORK_SECONDS),
    )

    /**
     * Adjusts circuit `transitionSeconds` on [draft] by [deltaSeconds], clamped into `0..120s`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustTransitionSeconds(
        draft: TemplateStudioDraft,
        deltaSeconds: Int,
    ): TemplateStudioDraft = draft.copy(
        transitionSeconds = (draft.transitionSeconds + deltaSeconds)
            .coerceIn(MIN_TRANSITION_SECONDS, MAX_TRANSITION_SECONDS),
    )

    /**
     * Adjusts circuit `roundsCount` on [draft] by [deltaRounds], clamped into `1..10`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param deltaRounds Signed round step (`-1` or `+1`).
     */
    fun adjustRoundsCount(
        draft: TemplateStudioDraft,
        deltaRounds: Int,
    ): TemplateStudioDraft = draft.copy(
        roundsCount = (draft.roundsCount + deltaRounds).coerceIn(MIN_ROUNDS, MAX_ROUNDS),
    )

    /**
     * Appends [exercise] as a new [TemplateExerciseSlot] at the bottom of [draft].
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param exercise [ExerciseDefinition] to append.
     */
    fun appendExerciseSlot(
        draft: TemplateStudioDraft,
        exercise: ExerciseDefinition,
    ): TemplateStudioDraft {
        val isTimed = draft.isTimedCircuit || exercise.isTimedDefault
        val defaultTarget = when {
            draft.isTimedCircuit && draft.workSeconds > NO_CIRCUIT_SECONDS -> draft.workSeconds
            isTimed -> DEFAULT_SLOT_TIMED_SECONDS
            else -> DEFAULT_SLOT_REPS
        }
        val slot = TemplateExerciseSlot(
            exerciseId = exercise.exerciseId,
            exerciseName = exercise.name,
            movementPattern = exercise.movementPattern,
            targetSets = DEFAULT_SLOT_SETS,
            targetRepsOrSeconds = defaultTarget,
            defaultWeightLbs = MIN_SLOT_WEIGHT_LBS,
            isTimed = isTimed,
        )
        return draft.copy(slots = draft.slots + slot)
    }

    /**
     * Removes the slot at [slotIndex] from [draft] when in bounds.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based index of the slot to remove.
     */
    fun removeSlotAt(
        draft: TemplateStudioDraft,
        slotIndex: Int,
    ): TemplateStudioDraft {
        if (slotIndex !in draft.slots.indices) return draft
        val updated = draft.slots.filterIndexed { index, _ -> index != slotIndex }
        return draft.copy(slots = updated)
    }

    /**
     * Moves the slot at [slotIndex] by [deltaOrder] (`-1` up, `+1` down) when in bounds.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex Current 0-based index of the slot.
     * @param deltaOrder Relative position delta (`-1` or `+1`).
     */
    fun moveSlot(
        draft: TemplateStudioDraft,
        slotIndex: Int,
        deltaOrder: Int,
    ): TemplateStudioDraft {
        val targetIndex = slotIndex + deltaOrder
        if (slotIndex !in draft.slots.indices || targetIndex !in draft.slots.indices) return draft
        val mutable = draft.slots.toMutableList()
        val moved = mutable[slotIndex]
        mutable[slotIndex] = mutable[targetIndex]
        mutable[targetIndex] = moved
        return draft.copy(slots = mutable.toList())
    }

    /**
     * Adjusts `targetSets` on [slotIndex] by [deltaSets], clamped into `1..10`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     * @param deltaSets Signed set count step.
     */
    fun adjustSlotSets(
        draft: TemplateStudioDraft,
        slotIndex: Int,
        deltaSets: Int,
    ): TemplateStudioDraft = updateSlotAt(draft, slotIndex) { slot ->
        slot.copy(targetSets = (slot.targetSets + deltaSets).coerceIn(MIN_SLOT_SETS, MAX_SLOT_SETS))
    }

    /**
     * Adjusts `targetRepsOrSeconds` on [slotIndex] by [delta], clamped into `1..300`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     * @param delta Signed repetition or duration step.
     */
    fun adjustSlotRepsOrSeconds(
        draft: TemplateStudioDraft,
        slotIndex: Int,
        delta: Int,
    ): TemplateStudioDraft = updateSlotAt(draft, slotIndex) { slot ->
        val updated = (slot.targetRepsOrSeconds + delta)
            .coerceIn(MIN_SLOT_REPS_OR_SECONDS, MAX_SLOT_REPS_OR_SECONDS)
        slot.copy(targetRepsOrSeconds = updated)
    }

    /**
     * Adjusts `defaultWeightLbs` on [slotIndex] by [deltaLbs], clamped to `>= 0.0 lb`.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     * @param deltaLbs Signed weight increment/decrement in pounds.
     */
    fun adjustSlotWeight(
        draft: TemplateStudioDraft,
        slotIndex: Int,
        deltaLbs: Double,
    ): TemplateStudioDraft = updateSlotAt(draft, slotIndex) { slot ->
        val raw = (slot.defaultWeightLbs + deltaLbs).coerceAtLeast(MIN_SLOT_WEIGHT_LBS)
        val rounded = round(raw * WEIGHT_ROUND_FACTOR) / WEIGHT_ROUND_FACTOR
        slot.copy(defaultWeightLbs = rounded)
    }

    /**
     * Toggles `includeWarmupSet` on [slotIndex] for ramping compound exercises.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     */
    fun toggleSlotWarmup(
        draft: TemplateStudioDraft,
        slotIndex: Int,
    ): TemplateStudioDraft = updateSlotAt(draft, slotIndex) { slot ->
        slot.copy(includeWarmupSet = !slot.includeWarmupSet)
    }

    /**
     * Toggles `includeTopSet` on [slotIndex] for primary heavy ramping exercises.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     */
    fun toggleSlotTopSet(
        draft: TemplateStudioDraft,
        slotIndex: Int,
    ): TemplateStudioDraft = updateSlotAt(draft, slotIndex) { slot ->
        slot.copy(includeTopSet = !slot.includeTopSet)
    }

    /**
     * Applies [transform] to the [TemplateExerciseSlot] at [slotIndex] when in bounds.
     *
     * @param draft Current [TemplateStudioDraft] snapshot.
     * @param slotIndex 0-based slot position.
     * @param transform Pure slot transformation lambda.
     */
    private fun updateSlotAt(
        draft: TemplateStudioDraft,
        slotIndex: Int,
        transform: (TemplateExerciseSlot) -> TemplateExerciseSlot,
    ): TemplateStudioDraft {
        if (slotIndex !in draft.slots.indices) return draft
        val updated = draft.slots.mapIndexed { index, slot ->
            if (index == slotIndex) transform(slot) else slot
        }
        return draft.copy(slots = updated)
    }
}
