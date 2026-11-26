package com.ravi.fit.ui.strength

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.strength.StrengthRepository
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.StrengthHubViewState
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
 * Presentation state holder coordinating the Phase 5 Strength & Timed-Circuit Logger, haptics-only
 * rest/circuit countdown timers, template/session separation, and Strength AI Coach selection.
 *
 * @property repository Offline-first [StrengthRepository] managing templates, live sessions, and sets.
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
    private var timerJob: Job? = null

    /** Combined stream of [StrengthHubViewState] observed by `StrengthHubScreen`. */
    val uiState: StateFlow<StrengthHubViewState> = combine(
        combine(
            repository.templatesFlow.onStart { emit(emptyList()) },
            repository.exercisesFlow.onStart { emit(emptyList()) },
            repository.activeSessionFlow.onStart { emit(null) },
            repository.completedSessionsFlow.onStart { emit(emptyList()) },
            ::CatalogAndSessionSnapshot,
        ),
        restTimerFlow,
        finishPromptFlow,
        selectedCoachSessionIdFlow,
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
     * Clones [templateId] into a mutable live workout session.
     *
     * @param templateId Master [WorkoutTemplate] identifier to start.
     */
    fun startWorkout(templateId: String) {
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
     * Assembles [StrengthHubViewState] from repository streams and ephemeral timer/dialog state.
     *
     * @param snapshot Grouped repository flows.
     * @param restTimer Current haptics-only [RestTimerState].
     * @param showPrompt Whether the structural-change finish prompt is visible.
     * @param selectedCoachId Optional focused completed session ID.
     */
    private fun assembleViewState(
        snapshot: CatalogAndSessionSnapshot,
        restTimer: RestTimerState,
        showPrompt: Boolean,
        selectedCoachId: String?,
    ): StrengthHubViewState = StrengthHubViewState(
        templates = snapshot.templates,
        exercises = snapshot.exercises,
        activeSession = snapshot.activeSession,
        completedSessions = snapshot.completedSessions,
        restTimer = restTimer,
        showFinishTemplatePrompt = showPrompt,
        selectedCoachSessionId = selectedCoachId ?: snapshot.completedSessions.firstOrNull()?.sessionId,
    )

    /**
     * Internal holder grouping the four repository streams inside `combine`.
     *
     * @property templates Ordered master workout templates.
     * @property exercises Available exercise definitions.
     * @property activeSession Current live workout session, if any.
     * @property completedSessions Recent finished workouts.
     */
    private data class CatalogAndSessionSnapshot(
        val templates: List<WorkoutTemplate>,
        val exercises: List<ExerciseDefinition>,
        val activeSession: ActiveWorkoutSession?,
        val completedSessions: List<CompletedStrengthWorkoutSummary>,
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
