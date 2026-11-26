package com.ravi.fit.ui.strength

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.strength.StrengthRepository
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.domain.strength.CircuitPlayerReducer
import com.ravi.fit.domain.strength.CircuitPlayerState
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.TemplateStudioDraftReducer
import com.ravi.fit.domain.strength.WorkoutTemplate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Presentation state holder coordinating the Phase 5–6 Strength & Timed-Circuit Logger,
 * Program & Template Studio, haptics-only rest/circuit countdown timers, template/session
 * separation, and Strength AI Coach selection.
 *
 * @property repository Offline-first [StrengthRepository] managing templates, studio edits, live sessions, and sets.
 * @property hapticCueEmitter Haptics-only [HapticCueEmitter] buzzing on timer completion (zero audio focus).
 * @property tickDelayMillis Coroutine tick interval in milliseconds (`1000L` in production).
 */
class StrengthViewModel(
    private val repository: StrengthRepository,
    private val hapticCueEmitter: HapticCueEmitter = HapticCueEmitter {},
    private val tickDelayMillis: Long = DEFAULT_TICK_MILLIS,
) : ViewModel() {

    private val restTimerFlow = MutableStateFlow(RestTimerState())
    private val finishPromptFlow = MutableStateFlow(false)
    private val selectedCoachSessionIdFlow = MutableStateFlow<String?>(null)
    private val studioDraftFlow = MutableStateFlow<TemplateStudioDraft?>(null)
    private val circuitPlayerFlow = MutableStateFlow(CircuitPlayerState())
    private var timerJob: Job? = null
    private var circuitJob: Job? = null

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
     *
     * @param templateId Master [WorkoutTemplate] identifier to start.
     */
    fun startWorkout(templateId: String) {
        studioDraftFlow.value = null
        viewModelScope.launch {
            repository.startSessionFromTemplate(templateId)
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
     * Updates the Reps-in-Reserve (`0..4`) assigned to [setId].
     *
     * @param setId Target set primary key.
     * @param rir Selected RIR integer.
     */
    fun selectRir(setId: Long, rir: Int) {
        viewModelScope.launch { repository.selectSetRir(setId, rir) }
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
     * Assembles [StrengthHubViewState] from repository streams and ephemeral timer/dialog/studio state.
     *
     * @param snapshot Grouped repository flows.
     * @param ephemeral Grouped timer, prompt, coach selection, and studio draft state.
     */
    private fun assembleViewState(
        snapshot: CatalogAndSessionSnapshot,
        ephemeral: EphemeralUiSnapshot,
    ): StrengthHubViewState = StrengthHubViewState(
        templates = snapshot.templates,
        archivedTemplates = snapshot.archivedTemplates,
        exercises = snapshot.exercises,
        activeSession = snapshot.activeSession,
        completedSessions = snapshot.completedSessions,
        restTimer = ephemeral.restTimer,
        showFinishTemplatePrompt = ephemeral.showFinishPrompt,
        selectedCoachSessionId = ephemeral.selectedCoachId ?: snapshot.completedSessions.firstOrNull()?.sessionId,
        studioDraft = ephemeral.studioDraft,
        circuitPlayer = ephemeral.circuitPlayer,
    )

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
     * Timer defaults and non-reflective [ViewModelProvider.Factory] for [StrengthViewModel].
     */
    companion object {
        private const val DEFAULT_TICK_MILLIS: Long = 1_000L
        private const val DEFAULT_REST_SECONDS: Int = 90
        private const val MIN_TIMER_SECONDS: Int = 1
        private const val REST_TIMER_LABEL: String = "Rest Timer"

        /**
         * Creates a [ViewModelProvider.Factory] wired to [repository] and [hapticCueEmitter].
         *
         * @param repository Shared [StrengthRepository] instance.
         * @param hapticCueEmitter Haptics-only [HapticCueEmitter] instance.
         */
        fun factory(
            repository: StrengthRepository,
            hapticCueEmitter: HapticCueEmitter,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StrengthViewModel(
                    repository = repository,
                    hapticCueEmitter = hapticCueEmitter,
                )
            }
        }
    }
}
