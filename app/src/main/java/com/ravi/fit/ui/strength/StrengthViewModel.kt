package com.ravi.fit.ui.strength

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.CoachRepository
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.strength.StrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.domain.strength.CircuitPlayerReducer
import com.ravi.fit.domain.strength.CircuitPlayerState
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TailorSheetUiState
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.TemplateStudioDraftReducer
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.domain.strength.WorkoutTemplate
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Presentation state holder coordinating the Phase 5–8 Strength & Timed-Circuit Logger,
 * Program & Template Studio, haptics-only rest/circuit countdown timers, continuity & layoff
 * tailoring, 1-tap RIR completion, and Strength AI Coach selection.
 *
 * @property repository Offline-first [StrengthRepository] managing templates, studio edits, live sessions, and sets.
 * @property hapticCueEmitter Haptics-only [HapticCueEmitter] buzzing on timer completion (zero audio focus).
 * @property tickDelayMillis Coroutine tick interval in milliseconds (`1000L` in production).
 * @property coachRepository Optional [CoachRepository] providing persisted cues and background Gemini tailoring.
 */
class StrengthViewModel(
    private val repository: StrengthRepository,
    private val hapticCueEmitter: HapticCueEmitter = HapticCueEmitter {},
    private val tickDelayMillis: Long = DEFAULT_TICK_MILLIS,
    private val coachRepository: CoachRepository? = null,
) : ViewModel() {

    private val restTimerFlow = MutableStateFlow(RestTimerState())
    private val finishPromptFlow = MutableStateFlow(false)
    private val selectedCoachSessionIdFlow = MutableStateFlow<String?>(null)
    private val studioDraftFlow = MutableStateFlow<TemplateStudioDraft?>(null)
    private val circuitPlayerFlow = MutableStateFlow(CircuitPlayerState())
    private val tailorSheetFlow = MutableStateFlow(TailorSheetUiState())
    private val sessionFocusFlow = MutableStateFlow<SessionFocusOverlay?>(null)
    private val coachingCuesFlow = coachRepository
        ?.observeCoachingCues()
        ?.onStart { emit(emptyList()) }
        ?: flowOf(emptyList())
    private val manualNudgeDeltas = mutableMapOf<Int, Double>()
    private var latestCoachingCues: List<CoachingCueEntity> = emptyList()
    private var timerJob: Job? = null
    private var circuitJob: Job? = null
    private var tailorRefineJob: Job? = null

    /** Combined stream of [StrengthHubViewState] observed by `StrengthHubScreen`. */
    val uiState: StateFlow<StrengthHubViewState> = combine(
        combine(
            repository.templatesFlow.onStart { emit(emptyList()) },
            repository.archivedTemplatesFlow.onStart { emit(emptyList()) },
            repository.exercisesFlow.onStart { emit(emptyList()) },
            repository.activeSessionFlow.onStart { emit(null) },
            repository.completedSessionsFlow.onStart { emit(emptyList()) },
            ::CatalogAndSessionSnapshot,
        ),
        combine(
            restTimerFlow,
            finishPromptFlow,
            selectedCoachSessionIdFlow,
            studioDraftFlow,
            circuitPlayerFlow,
            ::EphemeralUiSnapshot,
        ),
        combine(
            coachingCuesFlow,
            tailorSheetFlow,
            sessionFocusFlow,
            ::TailoringUiSnapshot,
        ),
        ::assembleViewState,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = StrengthHubViewState(),
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
    }

    /**
     * Clones [templateId] into a mutable live workout session and closes any open studio draft.
     * When an accepted Coach exercise swap exists for [templateId], launches the continuity
     * session-only plan so the accepted swap is honored on normal `"Start Workout"` too.
     *
     * @param templateId Master [WorkoutTemplate] identifier to start.
     */
    fun startWorkout(templateId: String) {
        studioDraftFlow.value = null
        sessionFocusFlow.value = null
        val status = uiState.value.continuityByTemplateId[templateId]
        val template = (uiState.value.templates + uiState.value.archivedTemplates)
            .firstOrNull { candidate -> candidate.templateId == templateId }
        val hasAcceptedSwap = template != null &&
            matchAcceptedStrengthSwap(template, decodeAcceptedStrengthSwaps(latestCoachingCues)) != null
        if (hasAcceptedSwap && status != null) {
            launchTailoredSession(status.defaultSafePlan)
            return
        }
        viewModelScope.launch {
            repository.startSessionFromTemplate(templateId)
        }
    }

    /**
     * Clones [templateId] using exact prior loads without RIR-gated `+2.5 lb` progression or
     * layoff/swap tailoring.
     *
     * @param templateId Master [WorkoutTemplate] identifier to start with raw prior loads.
     */
    fun startRawLastLoadsWorkout(templateId: String) {
        studioDraftFlow.value = null
        sessionFocusFlow.value = null
        viewModelScope.launch {
            repository.startSessionFromTemplate(templateId, useRawLastLoads = true)
        }
    }

    /**
     * Starts a protective session-only tailored workout automatically on `RE_ENTRY_11_20D` or
     * `RAMP_BACK_21D_PLUS` layoffs, or starts [templateId] normally when within `1–10d` continuity.
     *
     * @param templateId Master [WorkoutTemplate] identifier to start safely.
     */
    fun startSafeDefaultWorkout(templateId: String) {
        val status = uiState.value.continuityByTemplateId[templateId]
        val needsProtectivePlan = status?.layoffTier == LayoffTier.RE_ENTRY_11_20D ||
            status?.layoffTier == LayoffTier.RAMP_BACK_21D_PLUS
        if (!needsProtectivePlan || status == null) {
            startWorkout(templateId)
            return
        }
        studioDraftFlow.value = null
        launchTailoredSession(status.defaultSafePlan)
    }

    /**
     * Opens [TailorWorkoutSheet] instantaneously (`0ms`) with deterministic readiness/time variants
     * and launches a non-blocking Cloud Gemini refinement request in the background when configured.
     *
     * @param templateId Master [WorkoutTemplate] identifier to tailor.
     * @param applyToActiveSession `true` when tailoring uncompleted sets of an in-progress workout.
     */
    fun openTailorSheet(
        templateId: String,
        applyToActiveSession: Boolean = false,
    ) {
        val snapshot = uiState.value
        val template = (snapshot.templates + snapshot.archivedTemplates)
            .firstOrNull { candidate -> candidate.templateId == templateId } ?: return
        tailorRefineJob?.cancel()
        manualNudgeDeltas.clear()
        val nowMillis = System.currentTimeMillis()
        val cueContext = resolveTemplateCueContext(template, latestCoachingCues, nowMillis)
        val exerciseLibrary = snapshot.exercises.ifEmpty { StrengthSeedCatalog.defaultExercises() }
        val baselineVariants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = template,
            completedSessions = snapshot.completedSessions,
            nowEpochMillis = nowMillis,
            nextStrengthFocus = cueContext.focusCue,
            bodyNote = cueContext.bodyNote,
            acceptedSwap = cueContext.acceptedSwap,
            exerciseLibrary = exerciseLibrary,
        )
        tailorSheetFlow.value = TailorSheetUiState(
            isOpen = true,
            template = template,
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            variants = baselineVariants,
            activePlan = baselineVariants[TailoredVariantsBundle.KEY_NORMAL],
            isRefiningWithCoach = coachRepository != null,
            coachAdjustedCount = 0,
            isApplyToActiveSession = applyToActiveSession,
        )
        if (coachRepository == null) return
        val lastSessionId = snapshot.completedSessions
            .firstOrNull { summary -> summary.sourceTemplateId == templateId }
            ?.sessionId ?: NO_PRIOR_SESSION_ID
        launchGeminiTailorRefinement(
            template = template,
            baselineVariants = baselineVariants,
            lastSessionId = lastSessionId,
        )
    }

    /**
     * Closes [TailorWorkoutSheet] and cancels any in-flight Gemini refinement request.
     */
    fun closeTailorSheet() {
        tailorRefineJob?.cancel()
        manualNudgeDeltas.clear()
        tailorSheetFlow.value = TailorSheetUiState()
    }

    /**
     * Switches [LegsReadiness] inside the open [TailorWorkoutSheet] in `0ms`, re-applying any
     * manual `±2.5 lb` nudges made by the athlete.
     *
     * @param readiness Selected [LegsReadiness] option.
     */
    fun selectTailorLegsReadiness(readiness: LegsReadiness) {
        tailorSheetFlow.update { current ->
            val template = current.template ?: return@update current
            val basePlan = resolvePlanForSelection(
                template = template,
                variants = current.variants,
                readiness = readiness,
                budget = current.timeBudget,
            )
            current.copy(
                legsReadiness = readiness,
                activePlan = applyManualNudgesToPlan(basePlan),
            )
        }
    }

    /**
     * Switches [TimeBudget] inside the open [TailorWorkoutSheet] in `0ms`, re-applying any manual
     * `±2.5 lb` nudges made by the athlete.
     *
     * @param budget Selected [TimeBudget] option.
     */
    fun selectTailorTimeBudget(budget: TimeBudget) {
        tailorSheetFlow.update { current ->
            val template = current.template ?: return@update current
            val basePlan = resolvePlanForSelection(
                template = template,
                variants = current.variants,
                readiness = current.legsReadiness,
                budget = budget,
            )
            current.copy(
                timeBudget = budget,
                activePlan = applyManualNudgesToPlan(basePlan),
            )
        }
    }

    /**
     * Nudges non-timed prescribed weights for [slotIndex] inside [TailorWorkoutSheet] by [deltaLbs],
     * rounded to `2.5 lb`, clamped `>= 0.0`, and updating `summaryBeforeAfter`.
     *
     * @param slotIndex 0-based slot index inside the active [TailoredWorkoutPlan].
     * @param deltaLbs Signed weight adjustment in pounds (e.g., `-2.5` or `+2.5`).
     */
    fun nudgeTailorSlotWeight(
        slotIndex: Int,
        deltaLbs: Double,
    ) {
        if (!deltaLbs.isFinite()) return
        tailorSheetFlow.update { current ->
            val plan = current.activePlan ?: return@update current
            if (plan.exerciseDiffs.none { diff -> diff.slotIndex == slotIndex }) return@update current
            manualNudgeDeltas[slotIndex] = (manualNudgeDeltas[slotIndex] ?: 0.0) + deltaLbs
            val updatedDiffs = plan.exerciseDiffs.map { diff ->
                if (diff.slotIndex == slotIndex) applyWeightDeltaToDiff(diff, deltaLbs) else diff
            }
            current.copy(activePlan = plan.copy(exerciseDiffs = updatedDiffs))
        }
    }

    /**
     * Confirms the active [TailoredWorkoutPlan], closing the sheet and either updating uncompleted
     * sets in the live workout or starting a new session-only tailored workout.
     */
    fun confirmTailoredWorkout() {
        val sheet = tailorSheetFlow.value
        val plan = sheet.activePlan ?: return
        val applyToActive = sheet.isApplyToActiveSession
        closeTailorSheet()
        studioDraftFlow.value = null
        if (applyToActive) {
            val activeId = uiState.value.activeSession?.sessionId ?: return
            sessionFocusFlow.value = SessionFocusOverlay(activeId, plan.rationale, plan.focusBadge)
            viewModelScope.launch { repository.applyTailoredPlanToActiveSession(plan) }
        } else {
            launchTailoredSession(plan)
        }
    }

    /**
     * Adjusts the load of [setId] by [deltaLbs] pounds.
     *
     * @param setId Target set primary key.
     * @param deltaLbs Signed weight change in pounds (e.g., `-5.0` or `+5.0`).
     */
    fun adjustWeight(setId: Long, deltaLbs: Double) {
        viewModelScope.launch { repository.adjustSetWeight(setId, deltaLbs) }
    }

    /**
     * Adjusts the repetitions or seconds of [setId] by [delta].
     *
     * @param setId Target set primary key.
     * @param delta Signed integer step (`-1` or `+1`).
     */
    fun adjustRepsOrSeconds(setId: Long, delta: Int) {
        viewModelScope.launch { repository.adjustSetRepsOrSeconds(setId, delta) }
    }

    /**
     * Sets an exact load in pounds on [setId] (supporting `2.5 lb` micro-loading and decimal entry).
     *
     * @param setId Target set primary key.
     * @param weightLbs Exact weight in pounds.
     */
    fun setExactWeight(setId: Long, weightLbs: Double) {
        viewModelScope.launch { repository.setExactWeight(setId, weightLbs) }
    }

    /**
     * Sets an exact repetition count or timed duration in seconds on [setId].
     *
     * @param setId Target set primary key.
     * @param repsOrSeconds Exact repetitions or seconds.
     */
    fun setExactRepsOrSeconds(setId: Long, repsOrSeconds: Int) {
        viewModelScope.launch { repository.setExactRepsOrSeconds(setId, repsOrSeconds) }
    }

    /**
     * Records or updates Reps-in-Reserve (`0..4`) on [setId].
     * When [setId] is currently uncompleted in the live session, completes the set atomically in
     * 1 tap and starts the haptics-only rest timer.
     *
     * @param setId Target set primary key.
     * @param rir Selected RIR integer (`0..4`).
     */
    fun selectRir(setId: Long, rir: Int) {
        val targetSet = uiState.value.activeSession
            ?.exerciseGroups
            ?.asSequence()
            ?.flatMap { group -> group.sets.asSequence() }
            ?.firstOrNull { set -> set.setId == setId }
        val isUncompletedInSession = targetSet != null && !targetSet.isCompleted
        viewModelScope.launch {
            if (isUncompletedInSession) {
                val completed = repository.completeSetWithRir(setId, rir)
                val restSec = uiState.value.activeSession?.restSeconds ?: DEFAULT_REST_SECONDS
                if (completed && restSec > 0) {
                    startQuickTimer(REST_TIMER_LABEL, restSec)
                }
            } else {
                repository.selectSetRir(setId, rir)
            }
        }
    }

    /**
     * Cycles [setId]'s classification tag (`W -> T -> B -> W`).
     *
     * @param setId Target set primary key.
     */
    fun cycleSetType(setId: Long) {
        viewModelScope.launch { repository.cycleSetType(setId) }
    }

    /**
     * Toggles [setId]'s completion state and automatically starts the rest timer when checked off.
     *
     * @param setId Target set primary key.
     */
    fun toggleSetCompleted(setId: Long) {
        viewModelScope.launch {
            val markedDone = repository.toggleSetCompleted(setId)
            val restSec = uiState.value.activeSession?.restSeconds ?: DEFAULT_REST_SECONDS
            if (markedDone && restSec > 0) {
                startQuickTimer(REST_TIMER_LABEL, restSec)
            }
        }
    }

    /**
     * Appends `+1 Set` to [exerciseOrder] inside the active workout session.
     *
     * @param exerciseOrder 0-based order of the exercise block.
     */
    fun addSet(exerciseOrder: Int) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch { repository.addSetToExercise(sessionId, exerciseOrder) }
    }

    /**
     * Removes [setId] from the active workout session.
     *
     * @param setId Target set primary key to delete.
     */
    fun removeSet(setId: Long) {
        viewModelScope.launch { repository.removeSet(setId) }
    }

    /**
     * Reorders [fromOrder] by [deltaOrder] (`-1` up, `+1` down) inside the active session.
     *
     * @param fromOrder Current 0-based exercise order.
     * @param deltaOrder Signed position offset.
     */
    fun moveExercise(fromOrder: Int, deltaOrder: Int) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch { repository.moveExercise(sessionId, fromOrder, deltaOrder) }
    }

    /**
     * Swaps the exercise at [exerciseOrder] for [newExercise] within the same movement pattern.
     *
     * @param exerciseOrder 0-based exercise block position.
     * @param newExercise Replacement [ExerciseDefinition].
     */
    fun swapExercise(exerciseOrder: Int, newExercise: ExerciseDefinition) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch { repository.swapExercise(sessionId, exerciseOrder, newExercise) }
    }

    /**
     * Appends [exercise] as a new exercise block at the end of the active session.
     *
     * @param exercise [ExerciseDefinition] selected by the athlete.
     */
    fun addExercise(exercise: ExerciseDefinition) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch { repository.addExerciseToSession(sessionId, exercise) }
    }

    /**
     * Updates session-level qualitative [notes] for the active workout.
     *
     * @param notes Athlete notes text.
     */
    fun updateNotes(notes: String) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch { repository.updateSessionNotes(sessionId, notes) }
    }

    /**
     * Opens the Program & Template Studio initialized with a blank [TemplateStudioDraft].
     */
    fun openNewTemplateStudio() {
        studioDraftFlow.value = TemplateStudioDraftReducer.newBlankDraft()
    }

    /**
     * Opens the Program & Template Studio pre-populated from [templateId] when found.
     *
     * @param templateId Existing [WorkoutTemplate] identifier to edit.
     */
    fun openEditTemplateStudio(templateId: String) {
        val existing = (uiState.value.templates + uiState.value.archivedTemplates)
            .firstOrNull { template -> template.templateId == templateId } ?: return
        studioDraftFlow.value = TemplateStudioDraftReducer.fromTemplate(existing)
    }

    /**
     * Closes the Program & Template Studio without persisting unsaved draft changes.
     */
    fun closeTemplateStudio() {
        studioDraftFlow.value = null
    }

    /**
     * Updates the routine [title] inside the open [TemplateStudioDraft].
     *
     * @param title Updated routine display name.
     */
    fun updateStudioTitle(title: String) {
        studioDraftFlow.update { draft -> draft?.copy(title = title) }
    }

    /**
     * Updates the routine [focusBadge] inside the open [TemplateStudioDraft].
     *
     * @param focusBadge Updated movement-focus subtitle badge.
     */
    fun updateStudioFocusBadge(focusBadge: String) {
        studioDraftFlow.update { draft -> draft?.copy(focusBadge = focusBadge) }
    }

    /**
     * Switches the open [TemplateStudioDraft] between straight-set strength and timed-circuit modes.
     *
     * @param isTimedCircuit `true` for timed circuit; `false` for strength sets.
     */
    fun toggleStudioTimedCircuit(isTimedCircuit: Boolean) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.toggleTimedCircuit(current, isTimedCircuit) }
        }
    }

    /**
     * Adjusts default rest seconds inside the open [TemplateStudioDraft] by [deltaSeconds].
     *
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustStudioRestSeconds(deltaSeconds: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustRestSeconds(current, deltaSeconds) }
        }
    }

    /**
     * Adjusts circuit work seconds inside the open [TemplateStudioDraft] by [deltaSeconds].
     *
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustStudioWorkSeconds(deltaSeconds: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustWorkSeconds(current, deltaSeconds) }
        }
    }

    /**
     * Adjusts circuit transition seconds inside the open [TemplateStudioDraft] by [deltaSeconds].
     *
     * @param deltaSeconds Signed duration delta in seconds.
     */
    fun adjustStudioTransitionSeconds(deltaSeconds: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustTransitionSeconds(current, deltaSeconds) }
        }
    }

    /**
     * Adjusts circuit round count inside the open [TemplateStudioDraft] by [deltaRounds].
     *
     * @param deltaRounds Signed round step (`-1` or `+1`).
     */
    fun adjustStudioRoundsCount(deltaRounds: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustRoundsCount(current, deltaRounds) }
        }
    }

    /**
     * Appends [exercise] as a slot inside the open [TemplateStudioDraft].
     *
     * @param exercise [ExerciseDefinition] selected from the library.
     */
    fun addExerciseToStudioDraft(exercise: ExerciseDefinition) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.appendExerciseSlot(current, exercise) }
        }
    }

    /**
     * Removes the slot at [slotIndex] from the open [TemplateStudioDraft].
     *
     * @param slotIndex 0-based slot index to remove.
     */
    fun removeStudioSlot(slotIndex: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.removeSlotAt(current, slotIndex) }
        }
    }

    /**
     * Reorders the slot at [slotIndex] by [deltaOrder] (`-1` up, `+1` down) inside the studio draft.
     *
     * @param slotIndex Current 0-based slot position.
     * @param deltaOrder Relative offset (`-1` or `+1`).
     */
    fun moveStudioSlot(slotIndex: Int, deltaOrder: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.moveSlot(current, slotIndex, deltaOrder) }
        }
    }

    /**
     * Adjusts target set count on [slotIndex] inside the studio draft by [deltaSets].
     *
     * @param slotIndex 0-based slot position.
     * @param deltaSets Signed set count step.
     */
    fun adjustStudioSlotSets(slotIndex: Int, deltaSets: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustSlotSets(current, slotIndex, deltaSets) }
        }
    }

    /**
     * Adjusts target reps or seconds on [slotIndex] inside the studio draft by [delta].
     *
     * @param slotIndex 0-based slot position.
     * @param delta Signed repetition or second delta.
     */
    fun adjustStudioSlotRepsOrSeconds(slotIndex: Int, delta: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustSlotRepsOrSeconds(current, slotIndex, delta) }
        }
    }

    /**
     * Adjusts default starting load on [slotIndex] inside the studio draft by [deltaLbs].
     *
     * @param slotIndex 0-based slot position.
     * @param deltaLbs Signed weight delta in pounds.
     */
    fun adjustStudioSlotWeight(slotIndex: Int, deltaLbs: Double) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.adjustSlotWeight(current, slotIndex, deltaLbs) }
        }
    }

    /**
     * Toggles warm-up set inclusion on [slotIndex] inside the studio draft.
     *
     * @param slotIndex 0-based slot position.
     */
    fun toggleStudioSlotWarmup(slotIndex: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.toggleSlotWarmup(current, slotIndex) }
        }
    }

    /**
     * Toggles heavy top-set tagging on [slotIndex] inside the studio draft.
     *
     * @param slotIndex 0-based slot position.
     */
    fun toggleStudioSlotTopSet(slotIndex: Int) {
        studioDraftFlow.update { draft ->
            draft?.let { current -> TemplateStudioDraftReducer.toggleSlotTopSet(current, slotIndex) }
        }
    }

    /**
     * Persists the open [TemplateStudioDraft] to Room when valid and closes the studio editor.
     */
    fun saveStudioTemplate() {
        val draft = studioDraftFlow.value ?: return
        if (!draft.canSave) return
        viewModelScope.launch {
            val savedId = repository.saveTemplateDraft(draft)
            if (savedId != null) {
                studioDraftFlow.value = null
            }
        }
    }

    /**
     * Duplicates [templateId] as a new active routine in the Strength Hub.
     *
     * @param templateId Source template identifier to copy.
     */
    fun duplicateTemplate(templateId: String) {
        viewModelScope.launch { repository.duplicateTemplate(templateId) }
    }

    /**
     * Reorders [templateId] by [deltaOrder] (`-1` up, `+1` down) among active Strength Hub templates.
     *
     * @param templateId Target template identifier.
     * @param deltaOrder Relative sort position delta (`-1` or `+1`).
     */
    fun moveTemplate(templateId: String, deltaOrder: Int) {
        viewModelScope.launch { repository.moveTemplateOrder(templateId, deltaOrder) }
    }

    /**
     * Moves [templateId] into the archived routines drawer.
     *
     * @param templateId Target template identifier to archive.
     */
    fun archiveTemplate(templateId: String) {
        viewModelScope.launch { repository.setTemplateArchived(templateId, archived = true) }
    }

    /**
     * Restores [templateId] from the archived drawer back into active Strength Hub routines.
     *
     * @param templateId Target template identifier to restore.
     */
    fun restoreTemplate(templateId: String) {
        viewModelScope.launch { repository.setTemplateArchived(templateId, archived = false) }
    }

    /**
     * Creates a custom [ExerciseDefinition] in the Movement-Pattern Exercise Library and, when
     * [appendToStudioDraft] is `true`, appends it directly to the open [TemplateStudioDraft].
     *
     * @param name Custom exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault Whether sets default to seconds rather than repetitions.
     * @param appendToStudioDraft Whether to append the created exercise into an open studio draft.
     */
    fun createCustomExercise(
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean = false,
        appendToStudioDraft: Boolean = true,
    ) {
        viewModelScope.launch {
            val created = repository.createCustomExercise(name, movementPattern, isTimedDefault) ?: return@launch
            if (appendToStudioDraft) {
                addExerciseToStudioDraft(created)
            }
        }
    }

    /**
     * Starts a haptics-only visual countdown timer for [durationSeconds] labeled with [label].
     *
     * @param label Short timer phase name (e.g., `"Rest Timer"`, `"45s Work"`, `"30s Jump Rope"`).
     * @param durationSeconds Positive countdown duration in seconds.
     */
    fun startQuickTimer(label: String, durationSeconds: Int) {
        val safeSeconds = durationSeconds.coerceAtLeast(MIN_TIMER_SECONDS)
        timerJob?.cancel()
        restTimerFlow.value = RestTimerState(true, label, safeSeconds, safeSeconds)
        if (tickDelayMillis <= 0L) return
        timerJob = viewModelScope.launch {
            while (restTimerFlow.value.isRunning && restTimerFlow.value.remainingSeconds > 0) {
                delay(tickDelayMillis)
                stepTimerDownOneSecond()
            }
        }
    }

    /**
     * Advances the active countdown by `1` second and emits a haptic buzz on completion.
     */
    internal fun stepTimerDownOneSecond() {
        val current = restTimerFlow.value
        if (!current.isRunning) return
        val nextRemaining = current.remainingSeconds - 1
        if (nextRemaining <= 0) {
            timerJob?.cancel()
            restTimerFlow.value = RestTimerState()
            hapticCueEmitter.triggerTimerCompletedBuzz()
        } else {
            restTimerFlow.value = current.copy(remainingSeconds = nextRemaining)
        }
    }

    /**
     * Adds [extraSeconds] (e.g., `+15s`) to an active rest/circuit countdown.
     *
     * @param extraSeconds Additional seconds to add.
     */
    fun addTimerSeconds(extraSeconds: Int) {
        restTimerFlow.update { current ->
            if (!current.isRunning) current
            else {
                val updated = (current.remainingSeconds + extraSeconds).coerceAtLeast(MIN_TIMER_SECONDS)
                current.copy(remainingSeconds = updated, totalSeconds = maxOf(current.totalSeconds, updated))
            }
        }
    }

    /**
     * Cancels and hides any active rest or circuit countdown immediately.
     */
    fun skipTimer() {
        timerJob?.cancel()
        restTimerFlow.value = RestTimerState()
    }

    /**
     * Starts the guided auto-advancing timed-circuit player for the active circuit workout.
     */
    fun startGuidedCircuit() {
        val session = uiState.value.activeSession ?: return
        val started = CircuitPlayerReducer.start(session)
        circuitPlayerFlow.value = started
        if (started.isActive) {
            launchCircuitTickerIfActive()
        }
    }

    /**
     * Pauses or resumes the running guided circuit countdown.
     */
    fun togglePauseGuidedCircuit() {
        circuitPlayerFlow.update(CircuitPlayerReducer::togglePause)
        val updated = circuitPlayerFlow.value
        if (updated.isActive && !updated.isPaused && updated.phase != CircuitPhase.COMPLETED) {
            launchCircuitTickerIfActive()
        } else {
            circuitJob?.cancel()
        }
    }

    /**
     * Adds [extraSeconds] (e.g., `+15s`) to the current guided circuit phase countdown.
     *
     * @param extraSeconds Additional seconds to add to the current phase.
     */
    fun addGuidedCircuitSeconds(extraSeconds: Int) {
        circuitPlayerFlow.update { current -> CircuitPlayerReducer.addSeconds(current, extraSeconds) }
    }

    /**
     * Immediately advances the guided circuit player to the next station, transition, or round.
     */
    fun skipGuidedCircuitPhase() {
        val session = uiState.value.activeSession ?: return
        val next = CircuitPlayerReducer.advancePhase(circuitPlayerFlow.value, session)
        circuitPlayerFlow.value = next
        if (next.phase == CircuitPhase.COMPLETED) {
            circuitJob?.cancel()
        }
    }

    /**
     * Stops and resets the guided circuit player back to its idle state.
     */
    fun stopGuidedCircuit() {
        circuitJob?.cancel()
        circuitPlayerFlow.value = CircuitPlayerReducer.stop()
    }

    /**
     * Advances the guided circuit countdown by one second, emitting a haptics-only buzz on every
     * phase transition without requesting audio focus.
     */
    internal fun stepGuidedCircuitDownOneSecond() {
        val session = uiState.value.activeSession ?: return
        val outcome = CircuitPlayerReducer.stepOneSecond(circuitPlayerFlow.value, session)
        circuitPlayerFlow.value = outcome.state
        if (outcome.didTransitionPhase) {
            hapticCueEmitter.triggerTimerCompletedBuzz()
        }
        if (!outcome.state.isActive || outcome.state.phase == CircuitPhase.COMPLETED) {
            circuitJob?.cancel()
        }
    }

    /**
     * Launches the 1-second coroutine ticker driving the guided circuit player when active.
     */
    private fun launchCircuitTickerIfActive() {
        circuitJob?.cancel()
        if (tickDelayMillis <= 0L) return
        circuitJob = viewModelScope.launch {
            while (
                circuitPlayerFlow.value.isActive &&
                !circuitPlayerFlow.value.isPaused &&
                circuitPlayerFlow.value.phase != CircuitPhase.COMPLETED
            ) {
                delay(tickDelayMillis)
                stepGuidedCircuitDownOneSecond()
            }
        }
    }

    /**
     * Initiates workout completion: prompts Keep vs. Update Template if structural changes were
     * made mid-workout, or finishes immediately otherwise.
     */
    fun requestFinishWorkout() {
        val session = uiState.value.activeSession ?: return
        if (session.hasStructuralChanges) {
            finishPromptFlow.value = true
        } else {
            completeWorkout(updateMasterTemplate = false)
        }
    }

    /**
     * Dismisses the Keep vs. Update Template finish dialog without ending the session.
     */
    fun dismissFinishPrompt() {
        finishPromptFlow.value = false
    }

    /**
     * Completes the active workout, writes `EXERCISE_TYPE_STRENGTH_TRAINING` to Health Connect,
     * optionally updates the master template, and focuses the finished session for AI Coach review.
     *
     * @param updateMasterTemplate `true` to evolve the master [WorkoutTemplate] with structural edits.
     */
    fun completeWorkout(updateMasterTemplate: Boolean) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        finishPromptFlow.value = false
        sessionFocusFlow.value = null
        skipTimer()
        stopGuidedCircuit()
        viewModelScope.launch {
            val summary = repository.finishSession(sessionId, updateMasterTemplate)
            if (summary != null) {
                selectedCoachSessionIdFlow.value = summary.sessionId
            }
        }
    }

    /**
     * Discards the active workout session without writing to history or Health Connect.
     */
    fun discardActiveWorkout() {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        finishPromptFlow.value = false
        sessionFocusFlow.value = null
        skipTimer()
        stopGuidedCircuit()
        viewModelScope.launch { repository.discardSession(sessionId) }
    }

    /**
     * Selects a completed strength session (`sessionId`) as the active context for the AI Coach card.
     *
     * @param sessionId Completed workout session ID.
     */
    fun selectCompletedSessionForCoach(sessionId: String) {
        selectedCoachSessionIdFlow.value = sessionId
    }

    /**
     * Starts a tailored workout session asynchronously and attaches its focus cue/badge to the new session.
     *
     * @param plan Tailored [TailoredWorkoutPlan] to launch.
     */
    private fun launchTailoredSession(plan: TailoredWorkoutPlan) {
        val existingActiveId = uiState.value.activeSession?.sessionId
        viewModelScope.launch {
            val startedId = repository.startTailoredSession(plan)
            if (startedId != null && existingActiveId == null) {
                sessionFocusFlow.value = SessionFocusOverlay(
                    sessionId = startedId,
                    cue = plan.rationale,
                    badge = plan.focusBadge,
                )
            }
        }
    }

    /**
     * Launches a non-blocking Cloud Gemini tailoring pass across all 4 readiness/time variants and
     * merges any refinements onto the open [TailorWorkoutSheet] while preserving manual nudges.
     *
     * @param template Target master [WorkoutTemplate].
     * @param baselineVariants Pre-computed deterministic `0ms` baseline plans.
     * @param lastSessionId Latest completed session ID for [template], or `"none"`.
     */
    private fun launchGeminiTailorRefinement(
        template: WorkoutTemplate,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        lastSessionId: String,
    ) {
        val repo = coachRepository ?: return
        tailorRefineJob = viewModelScope.launch {
            val bundle = try {
                repo.tailorWorkoutWithGemini(
                    template = template,
                    baselineVariants = baselineVariants,
                    lastSessionId = lastSessionId,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            tailorSheetFlow.update { current ->
                if (!current.isOpen || current.template?.templateId != template.templateId) {
                    return@update current
                }
                if (bundle == null) {
                    return@update current.copy(isRefiningWithCoach = false)
                }
                val mergedVariants = current.variants + bundle.variants
                val basePlan = resolvePlanForSelection(
                    template = template,
                    variants = mergedVariants,
                    readiness = current.legsReadiness,
                    budget = current.timeBudget,
                )
                current.copy(
                    variants = mergedVariants,
                    activePlan = applyManualNudgesToPlan(basePlan),
                    isRefiningWithCoach = false,
                    coachAdjustedCount = countCoachAdjustments(baselineVariants, bundle.variants),
                )
            }
        }
    }

    /**
     * Resolves a [TailoredWorkoutPlan] for `(readiness, budget)` from pre-computed [variants],
     * falling back to `0ms` deterministic synthesis for combined non-normal express pairs.
     *
     * @param template Target master [WorkoutTemplate].
     * @param variants Cached variant plans keyed by readiness/time key.
     * @param readiness Selected [LegsReadiness].
     * @param budget Selected [TimeBudget].
     */
    private fun resolvePlanForSelection(
        template: WorkoutTemplate,
        variants: Map<String, TailoredWorkoutPlan>,
        readiness: LegsReadiness,
        budget: TimeBudget,
    ): TailoredWorkoutPlan {
        val exactKey = when {
            budget == TimeBudget.EXPRESS_30M && readiness == LegsReadiness.NORMAL -> TailoredVariantsBundle.KEY_EXPRESS_30M
            budget == TimeBudget.FULL && readiness == LegsReadiness.FRESH -> TailoredVariantsBundle.KEY_FRESH
            budget == TimeBudget.FULL && readiness == LegsReadiness.NORMAL -> TailoredVariantsBundle.KEY_NORMAL
            budget == TimeBudget.FULL && readiness == LegsReadiness.SORE_PROTECT_RUN -> TailoredVariantsBundle.KEY_SORE
            else -> null
        }
        val cached = exactKey?.let(variants::get)
        if (cached != null) return cached
        val nowMillis = System.currentTimeMillis()
        val cueContext = resolveTemplateCueContext(template, latestCoachingCues, nowMillis)
        val exerciseLibrary = uiState.value.exercises.ifEmpty { StrengthSeedCatalog.defaultExercises() }
        return StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = uiState.value.completedSessions,
            legsReadiness = readiness,
            timeBudget = budget,
            nowEpochMillis = nowMillis,
            nextStrengthFocus = cueContext.focusCue,
            bodyNote = cueContext.bodyNote,
            acceptedSwap = cueContext.acceptedSwap,
            exerciseLibrary = exerciseLibrary,
        )
    }

    /**
     * Re-applies accumulated manual `±2.5 lb` slot nudges onto [plan].
     *
     * @param plan Base or Gemini-refined [TailoredWorkoutPlan].
     */
    private fun applyManualNudgesToPlan(plan: TailoredWorkoutPlan): TailoredWorkoutPlan {
        if (manualNudgeDeltas.isEmpty()) return plan
        val nudgedDiffs = plan.exerciseDiffs.map { diff ->
            val delta = manualNudgeDeltas[diff.slotIndex] ?: 0.0
            if (abs(delta) < WEIGHT_EPSILON) diff else applyWeightDeltaToDiff(diff, delta)
        }
        return plan.copy(exerciseDiffs = nudgedDiffs)
    }

    /**
     * Applies [deltaLbs] to all non-timed prescribed sets in [diff], rounded to `2.5 lb` and
     * clamped `>= 0.0`, recomputing `summaryBeforeAfter`.
     *
     * @param diff Target [TailoredExerciseDiff] slot.
     * @param deltaLbs Signed pound adjustment.
     */
    private fun applyWeightDeltaToDiff(
        diff: TailoredExerciseDiff,
        deltaLbs: Double,
    ): TailoredExerciseDiff {
        val updatedSets = diff.prescribedSets.map { spec ->
            if (spec.isTimedSet) {
                spec
            } else {
                val adjusted = StrengthContinuityEngine.roundToTwoPointFive((spec.weightLbs + deltaLbs).coerceAtLeast(0.0))
                spec.copy(weightLbs = adjusted)
            }
        }
        val summary = StrengthContinuityEngine.formatExerciseDiffSummary(
            previousTopWeightLbs = diff.previousTopWeightLbs,
            prescribedSets = updatedSets,
            isAssistedMovement = diff.isAssistedMovement,
        )
        return diff.copy(prescribedSets = updatedSets, summaryBeforeAfter = summary)
    }

    /**
     * Counts exercise or circuit prescription changes produced by Gemini relative to [baselineVariants].
     *
     * @param baselineVariants Pre-Gemini deterministic variant map.
     * @param refinedVariants Post-Gemini variant map returned by `CoachRepository`.
     */
    private fun countCoachAdjustments(
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        refinedVariants: Map<String, TailoredWorkoutPlan>,
    ): Int {
        fun diffCountForKey(key: String): Int {
            val base = baselineVariants[key] ?: return 0
            val refined = refinedVariants[key] ?: return 0
            val baseBySlot = base.exerciseDiffs.associateBy(TailoredExerciseDiff::slotIndex)
            val exerciseChanges = refined.exerciseDiffs.count { diff ->
                val prior = baseBySlot[diff.slotIndex] ?: return@count false
                prior.prescribedSets != diff.prescribedSets
            }
            val baseCircuit = base.circuitSpec
            val refinedCircuit = refined.circuitSpec
            val circuitChanges = if (baseCircuit != null && refinedCircuit != null) {
                (if (baseCircuit.prescribedRounds != refinedCircuit.prescribedRounds) 1 else 0) +
                    (if (baseCircuit.prescribedWorkSeconds != refinedCircuit.prescribedWorkSeconds) 1 else 0)
            } else {
                0
            }
            return exerciseChanges + circuitChanges
        }
        val normalCount = diffCountForKey(TailoredVariantsBundle.KEY_NORMAL)
        if (normalCount > 0) return normalCount
        return baselineVariants.keys.maxOfOrNull(::diffCountForKey) ?: 0
    }

    /**
     * Assembles [StrengthHubViewState] from repository streams, continuity cues, and ephemeral UI state.
     *
     * @param snapshot Grouped repository flows.
     * @param ephemeral Grouped timer, prompt, coach selection, and studio draft state.
     * @param tailoring Grouped Room coaching cues, open tailor sheet, and session focus overlay.
     */
    private fun assembleViewState(
        snapshot: CatalogAndSessionSnapshot,
        ephemeral: EphemeralUiSnapshot,
        tailoring: TailoringUiSnapshot,
    ): StrengthHubViewState {
        latestCoachingCues = tailoring.coachingCues
        val nowMillis = System.currentTimeMillis()
        val bodyNote = decodeActiveBodyNote(tailoring.coachingCues, nowMillis)
        val focusCues = decodeStrengthFocusCues(tailoring.coachingCues)
        val acceptedSwaps = decodeAcceptedStrengthSwaps(tailoring.coachingCues)
        val exerciseLibrary = snapshot.exercises.ifEmpty { StrengthSeedCatalog.defaultExercises() }
        val continuityMap = snapshot.templates.associate { template ->
            val templateCue = matchStrengthFocusCue(template, focusCues)
            val acceptedSwap = matchAcceptedStrengthSwap(template, acceptedSwaps)
            template.templateId to StrengthContinuityEngine.evaluateTemplateStatus(
                template = template,
                completedSessions = snapshot.completedSessions,
                nowEpochMillis = nowMillis,
                nextStrengthFocus = templateCue,
                bodyNote = bodyNote,
                acceptedSwap = acceptedSwap,
                exerciseLibrary = exerciseLibrary,
            )
        }
        val decoratedSession = snapshot.activeSession?.let { session ->
            val focus = tailoring.sessionFocus
            if (focus != null && (focus.sessionId == null || focus.sessionId == session.sessionId)) {
                session.copy(sessionFocusCue = focus.cue, sessionFocusBadge = focus.badge)
            } else {
                session
            }
        }
        return StrengthHubViewState(
            templates = snapshot.templates,
            archivedTemplates = snapshot.archivedTemplates,
            exercises = snapshot.exercises,
            activeSession = decoratedSession,
            completedSessions = snapshot.completedSessions,
            restTimer = ephemeral.restTimer,
            showFinishTemplatePrompt = ephemeral.showFinishPrompt,
            selectedCoachSessionId = ephemeral.selectedCoachId ?: snapshot.completedSessions.firstOrNull()?.sessionId,
            studioDraft = ephemeral.studioDraft,
            circuitPlayer = ephemeral.circuitPlayer,
            continuityByTemplateId = continuityMap,
            tailorSheet = tailoring.tailorSheet,
        )
    }

    /**
     * Extracts the template's matching [NextStrengthFocusCue], active [CrossModalBodyNote], and
     * accepted [ProposedStrengthSwap].
     *
     * @param template Target master [WorkoutTemplate].
     * @param cues Persisted Room [CoachingCueEntity] list.
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private fun resolveTemplateCueContext(
        template: WorkoutTemplate,
        cues: List<CoachingCueEntity>,
        nowMillis: Long,
    ): TemplateCueContext {
        val bodyNote = decodeActiveBodyNote(cues, nowMillis)
        val focusCue = matchStrengthFocusCue(template, decodeStrengthFocusCues(cues))
        val acceptedSwap = matchAcceptedStrengthSwap(template, decodeAcceptedStrengthSwaps(cues))
        return TemplateCueContext(focusCue = focusCue, bodyNote = bodyNote, acceptedSwap = acceptedSwap)
    }

    /**
     * Decodes all active, non-dismissed [NextStrengthFocusCue] records from [cues].
     *
     * @param cues Persisted Room [CoachingCueEntity] list.
     */
    private fun decodeStrengthFocusCues(cues: List<CoachingCueEntity>): List<NextStrengthFocusCue> =
        cues.asSequence()
            .filter { entity -> !entity.isDismissed && entity.category == CoachingCueKeys.CATEGORY_STRENGTH_FOCUS }
            .mapNotNull { entity -> StructuredCoachJsonCodec.decodeNextStrengthFocus(entity.payloadJson) }
            .toList()

    /**
     * Decodes all active, non-dismissed accepted [ProposedStrengthSwap] cues from [cues] with
     * canonical normalized `templateId` slugs.
     *
     * @param cues Persisted Room [CoachingCueEntity] list.
     */
    private fun decodeAcceptedStrengthSwaps(cues: List<CoachingCueEntity>): List<ProposedStrengthSwap> =
        cues.asSequence()
            .filter { entity -> !entity.isDismissed && entity.category == CoachingCueKeys.CATEGORY_STRENGTH_SWAP }
            .mapNotNull { entity ->
                StructuredCoachJsonCodec.decodeProposedStrengthSwap(entity.payloadJson)?.let { swap ->
                    val rawTemplateId = swap.templateId.ifBlank {
                        entity.cueKey.removePrefix(STRENGTH_SWAP_KEY_PREFIX)
                    }
                    val normalizedTemplateId = CoachingCueKeys.normalizeTemplateId(rawTemplateId)
                    if (normalizedTemplateId.isEmpty()) null else swap.copy(templateId = normalizedTemplateId)
                }
            }
            .toList()

    /**
     * Finds the newest accepted [ProposedStrengthSwap] matching [template] by normalized ID or title.
     *
     * @param template Target master [WorkoutTemplate].
     * @param swaps Decoded accepted [ProposedStrengthSwap] cues.
     */
    private fun matchAcceptedStrengthSwap(
        template: WorkoutTemplate,
        swaps: List<ProposedStrengthSwap>,
    ): ProposedStrengthSwap? {
        val normalizedId = CoachingCueKeys.normalizeTemplateId(template.templateId)
        val normalizedTitle = CoachingCueKeys.normalizeTemplateId(template.title)
        return swaps.firstOrNull { swap ->
            swap.templateId == normalizedId || swap.templateId == normalizedTitle
        }
    }

    /**
     * Bundled coaching context resolved for a single [WorkoutTemplate].
     *
     * @property focusCue Optional next-lift coaching cue for the template.
     * @property bodyNote Optional active 7-day cross-modal athlete body note.
     * @property acceptedSwap Optional Coach-proposed exercise swap accepted for this template.
     */
    private data class TemplateCueContext(
        val focusCue: NextStrengthFocusCue?,
        val bodyNote: CrossModalBodyNote?,
        val acceptedSwap: ProposedStrengthSwap?,
    )

    /**
     * Finds the newest [NextStrengthFocusCue] matching [template] by ID or title slug.
     *
     * @param template Target master [WorkoutTemplate].
     * @param cues Decoded [NextStrengthFocusCue] records.
     */
    private fun matchStrengthFocusCue(
        template: WorkoutTemplate,
        cues: List<NextStrengthFocusCue>,
    ): NextStrengthFocusCue? {
        val titleSlug = template.title
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return cues.firstOrNull { cue ->
            cue.templateId == template.templateId || cue.templateId == titleSlug
        }
    }

    /**
     * Decodes the active non-expired [CrossModalBodyNote] from [cues], or `null` when absent.
     *
     * @param cues Persisted Room [CoachingCueEntity] list.
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private fun decodeActiveBodyNote(
        cues: List<CoachingCueEntity>,
        nowMillis: Long,
    ): CrossModalBodyNote? = cues.asSequence()
        .filter { entity ->
            !entity.isDismissed &&
                (entity.cueKey == CoachingCueKeys.KEY_ACTIVE_BODY_NOTE ||
                    entity.category == CoachingCueKeys.CATEGORY_BODY_NOTE)
        }
        .mapNotNull { entity -> StructuredCoachJsonCodec.decodeBodyNote(entity.payloadJson) }
        .firstOrNull { note -> note.expiresAtEpochMillis > nowMillis }

    /**
     * Internal holder grouping the five repository streams inside `combine`.
     *
     * @property templates Ordered active master workout templates.
     * @property archivedTemplates Archived workout templates.
     * @property exercises Available exercise definitions.
     * @property activeSession Current live workout session, if any.
     * @property completedSessions Recent finished workouts.
     */
    private data class CatalogAndSessionSnapshot(
        val templates: List<WorkoutTemplate>,
        val archivedTemplates: List<WorkoutTemplate>,
        val exercises: List<ExerciseDefinition>,
        val activeSession: ActiveWorkoutSession?,
        val completedSessions: List<CompletedStrengthWorkoutSummary>,
    )

    /**
     * Internal holder grouping the five ViewModel-local ephemeral UI flows inside `combine`.
     *
     * @property restTimer Current haptics-only [RestTimerState].
     * @property showFinishPrompt Whether the structural-change finish prompt is visible.
     * @property selectedCoachId Optional focused completed session ID.
     * @property studioDraft Optional active [TemplateStudioDraft] inside Template Studio.
     * @property circuitPlayer Current guided timed-circuit [CircuitPlayerState].
     */
    private data class EphemeralUiSnapshot(
        val restTimer: RestTimerState,
        val showFinishPrompt: Boolean,
        val selectedCoachId: String?,
        val studioDraft: TemplateStudioDraft?,
        val circuitPlayer: CircuitPlayerState,
    )

    /**
     * Internal holder grouping persisted coaching cues, open tailor sheet state, and active session focus.
     *
     * @property coachingCues Persisted Room [CoachingCueEntity] records.
     * @property tailorSheet Active [TailorSheetUiState] modal state.
     * @property sessionFocus Ephemeral focus cue & badge attached to a tailored live session.
     */
    private data class TailoringUiSnapshot(
        val coachingCues: List<CoachingCueEntity>,
        val tailorSheet: TailorSheetUiState,
        val sessionFocus: SessionFocusOverlay?,
    )

    /**
     * Ephemeral focus cue overlay attached to a tailored active session by `sessionId`.
     *
     * @property sessionId Target active workout session ID, or `null` when matching any active session.
     * @property cue Focus rationale text shown in the `"🎯 Today's Focus"` card.
     * @property badge Compact badge text shown in the top bar once Set 1 is completed.
     */
    private data class SessionFocusOverlay(
        val sessionId: String?,
        val cue: String?,
        val badge: String?,
    )

    /**
     * Timer defaults and non-reflective [ViewModelProvider.Factory] for [StrengthViewModel].
     */
    companion object {
        private const val DEFAULT_TICK_MILLIS: Long = 1_000L
        private const val DEFAULT_REST_SECONDS: Int = 90
        private const val MIN_TIMER_SECONDS: Int = 1
        private const val REST_TIMER_LABEL: String = "Rest Timer"
        private const val NO_PRIOR_SESSION_ID: String = "none"
        private const val STRENGTH_SWAP_KEY_PREFIX: String = "strength_swap:"
        private const val WEIGHT_EPSILON: Double = 0.01

        /**
         * Creates a [ViewModelProvider.Factory] wired to [repository], [hapticCueEmitter], and optional [coachRepository].
         *
         * @param repository Shared [StrengthRepository] instance.
         * @param hapticCueEmitter Haptics-only [HapticCueEmitter] instance.
         * @param coachRepository Optional [CoachRepository] providing cues and Gemini workout tailoring.
         */
        fun factory(
            repository: StrengthRepository,
            hapticCueEmitter: HapticCueEmitter,
            coachRepository: CoachRepository? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StrengthViewModel(
                    repository = repository,
                    hapticCueEmitter = hapticCueEmitter,
                    coachRepository = coachRepository,
                )
            }
        }
    }
}
