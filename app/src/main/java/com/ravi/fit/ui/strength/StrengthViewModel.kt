package com.ravi.fit.ui.strength

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachRepository
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.NoOpStrengthHeartRateSource
import com.ravi.fit.data.strength.StrengthHeartRateSource
import com.ravi.fit.data.strength.StrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.data.wear.NoOpStrengthCompanionGateway
import com.ravi.fit.data.wear.StrengthCompanionGateway
import com.ravi.fit.data.wear.StrengthCompanionSnapshot
import com.ravi.fit.data.wear.WatchTimerAction
import com.ravi.fit.data.wear.WatchTimerActionPayload
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.domain.strength.CircuitPlayerReducer
import com.ravi.fit.domain.strength.CircuitPlayerState
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.LiveHeartRateSample
import com.ravi.fit.domain.strength.LiveHeartRateStatus
import com.ravi.fit.domain.strength.LiveStrengthHeartRateState
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthHeartRateProtocol
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TailorSheetUiState
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.TemplateStudioDraftReducer
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.domain.strength.WorkoutTemplate
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Unapplied exact weight or repetition edits captured from an open `InlineExactSetEditorRow`
 * so `Done`, 1-tap `RIR`, and `+ Add Set` commit them sequentially before mutating completion
 * or cloning sets in Room.
 *
 * @property setId Primary key of the set row whose inline editor holds unapplied edits.
 * @property weightLbs Pending exact external load in pounds, or `null` when unchanged.
 * @property repsOrSeconds Pending exact repetitions or seconds, or `null` when unchanged.
 */
data class PendingInlineSetEdit(
    val setId: Long,
    val weightLbs: Double? = null,
    val repsOrSeconds: Int? = null,
)

/**
 * Presentation state holder coordinating the Phase 5–8 Strength & Timed-Circuit Logger,
 * Program & Template Studio, haptics-only rest/circuit countdown timers, continuity & layoff
 * tailoring, 1-tap RIR completion, and Strength AI Coach selection.
 *
 * @property repository Offline-first [StrengthRepository] managing templates, studio edits, live sessions, and sets.
 * @property hapticCueEmitter Haptics-only [HapticCueEmitter] buzzing on timer completion (zero audio focus).
 * @property tickDelayMillis Coroutine tick interval in milliseconds (`1000L` in production).
 * @property coachRepository Optional [CoachRepository] providing persisted cues and background Gemini tailoring.
 * @property settingsRepository Optional [SettingsRepository] supplying Gemini model and athlete profile settings.
 * @property apiKeyVault Optional [ApiKeyVault] checking whether a Gemini API key is configured before refining.
 * @property monotonicClockMillis Monotonic elapsed-millisecond clock anchoring wall-clock rest and circuit timers.
 * @property clockMillis Wall-clock provider returning current UTC epoch milliseconds for continuity, tailoring, and HR freshness.
 * @property heartRateSource Strength-only [StrengthHeartRateSource] streaming live Pixel Watch BPM during lifts.
 * @property healthConnectStrengthGateway Optional [HealthConnectStrengthGateway] writing Strength HR samples on finish.
 * @property companionGateway Optional [StrengthCompanionGateway] syncing Strength rest timers to `:wear`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StrengthViewModel(
    private val repository: StrengthRepository,
    private val hapticCueEmitter: HapticCueEmitter = HapticCueEmitter {},
    private val tickDelayMillis: Long = DEFAULT_TICK_MILLIS,
    private val coachRepository: CoachRepository? = null,
    private val settingsRepository: SettingsRepository? = null,
    private val apiKeyVault: ApiKeyVault? = null,
    private val monotonicClockMillis: () -> Long = { SystemClock.elapsedRealtime() },
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val heartRateSource: StrengthHeartRateSource = NoOpStrengthHeartRateSource,
    private val healthConnectStrengthGateway: HealthConnectStrengthGateway? = null,
    private val companionGateway: StrengthCompanionGateway = NoOpStrengthCompanionGateway,
) : ViewModel() {

    private val restTimerFlow = MutableStateFlow(RestTimerState())
    private val finishPromptFlow = MutableStateFlow(false)
    private val selectedCoachSessionIdFlow = MutableStateFlow<String?>(null)
    private val studioDraftFlow = MutableStateFlow<TemplateStudioDraft?>(null)
    private val circuitPlayerFlow = MutableStateFlow(CircuitPlayerState())
    private val tailorStateFlow = MutableStateFlow(TailorInternalState())
    private val sessionFocusFlow = MutableStateFlow<SessionFocusOverlay?>(null)
    private val liveHeartRateFlow = MutableStateFlow(LiveStrengthHeartRateState())
    private val coachingCuesFlow = coachRepository
        ?.observeCoachingCues()
        ?.onStart { emit(emptyList()) }
        ?: flowOf(emptyList())
    private var latestCoachingCues: List<CoachingCueEntity> = emptyList()
    private var timerJob: Job? = null
    private var circuitJob: Job? = null
    private var tailorRefineJob: Job? = null
    private var heartRateSampleJob: Job? = null
    private var heartRateLeaseJob: Job? = null
    private var activeHeartRateSessionId: String? = null
    private var closingHeartRateSessionId: String? = null
    private val recordedHeartRateSamples: MutableList<LiveHeartRateSample> = mutableListOf()
    private val completedHeartRateSamplesBySession: MutableMap<String, List<LiveHeartRateSample>> = LinkedHashMap()
    private var restTimerEndElapsedMillis: Long = 0L
    private var circuitPhaseEndElapsedMillis: Long = 0L
    private var timerFiveSecondAudioCueEnabled: Boolean = false
    private var restFiveSecondCueArmed: Boolean = false
    private var circuitFiveSecondCueArmed: Boolean = false

    private val catalogAndContinuityFlow = combine(
        repository.templatesFlow.onStart { emit(emptyList()) },
        repository.archivedTemplatesFlow.onStart { emit(emptyList()) },
        repository.exercisesFlow.onStart { emit(emptyList()) },
        repository.completedSessionsFlow.onStart { emit(emptyList()) },
        coachingCuesFlow,
    ) { templates, archivedTemplates, exercises, completedSessions, cues ->
        latestCoachingCues = cues
        CatalogAndContinuitySnapshot(
            templates = templates,
            archivedTemplates = archivedTemplates,
            exercises = exercises,
            completedSessions = completedSessions,
            continuityByTemplateId = computeContinuityMap(templates, exercises, completedSessions, cues),
        )
    }.distinctUntilChanged()

    /** Combined stream of [StrengthHubViewState] observed by `StrengthHubScreen`. */
    val uiState: StateFlow<StrengthHubViewState> = combine(
        catalogAndContinuityFlow,
        repository.activeSessionFlow.onStart { emit(null) },
        combine(
            restTimerFlow,
            finishPromptFlow,
            selectedCoachSessionIdFlow,
            studioDraftFlow,
            circuitPlayerFlow,
            ::EphemeralUiSnapshot,
        ),
        combine(
            tailorStateFlow.map { state -> state.sheet }.distinctUntilChanged(),
            sessionFocusFlow,
            liveHeartRateFlow,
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
        settingsRepository?.let { repo ->
            viewModelScope.launch {
                repo.settingsFlow.collect { settings ->
                    timerFiveSecondAudioCueEnabled = settings.timerFiveSecondAudioCueEnabled
                }
            }
        }
        viewModelScope.launch {
            uiState
                .map { state -> state.activeSession?.sessionId }
                .collect(::syncStrengthHeartRateLease)
        }
        launchWearCompanionSync()
    }

    /**
     * Releases any active strength heart-rate watch lease when [StrengthViewModel] is cleared.
     */
    override fun onCleared() {
        val sessionId = activeHeartRateSessionId
        stopStrengthHeartRateLeaseInternal(clearRecordedSamples = true)
        completedHeartRateSamplesBySession.clear()
        if (sessionId != null) {
            runCatching {
                kotlinx.coroutines.runBlocking {
                    heartRateSource.stopStrengthSessionLease(sessionId)
                }
            }
        }
        super.onCleared()
    }

    /**
     * Scopes the Pixel Watch strength-only HR lease strictly to `activeSessionId != null`,
     * leaving running sessions completely untouched.
     *
     * @param activeSessionId Active strength workout session ID, or `null` when idle.
     */
    private suspend fun syncStrengthHeartRateLease(activeSessionId: String?) {
        if (activeSessionId == null || activeSessionId != closingHeartRateSessionId) {
            closingHeartRateSessionId = null
        } else {
            return
        }
        val previousId = activeHeartRateSessionId
        if (previousId == activeSessionId) return
        if (previousId != null) {
            stopStrengthHeartRateLeaseInternal(clearRecordedSamples = true)
            heartRateSource.stopStrengthSessionLease(previousId)
        }
        if (activeSessionId != null) {
            startStrengthHeartRateLeaseInternal(activeSessionId)
        }
    }

    /**
     * Starts sample collection and periodic lease renewal heartbeats for [sessionId].
     *
     * @param sessionId Active strength workout session identifier.
     */
    private suspend fun startStrengthHeartRateLeaseInternal(sessionId: String) {
        activeHeartRateSessionId = sessionId
        recordedHeartRateSamples.clear()
        completedHeartRateSamplesBySession[sessionId]?.let { priorSamples ->
            recordedHeartRateSamples.addAll(
                StrengthHeartRateProtocol.mergeSamples(emptyList(), priorSamples),
            )
        }
        liveHeartRateFlow.value = LiveStrengthHeartRateState(status = LiveHeartRateStatus.DISCONNECTED)
        heartRateSampleJob = viewModelScope.launch {
            heartRateSource.samplesFlow.collect(::recordIncomingHeartRateSample)
        }
        heartRateSource.startStrengthSessionLease(sessionId)
        if (tickDelayMillis > 0L) {
            heartRateLeaseJob = viewModelScope.launch {
                while (activeHeartRateSessionId == sessionId) {
                    delay(StrengthHeartRateProtocol.LEASE_HEARTBEAT_INTERVAL_MILLIS)
                    heartRateSource.renewStrengthSessionLease(sessionId)
                    refreshLiveHeartRateFreshness()
                }
            }
        }
    }

    /**
     * Cancels local HR collection/heartbeat jobs and resets badge state to `DISCONNECTED`.
     *
     * @param clearRecordedSamples Whether to clear the in-memory HR buffer for the session.
     */
    private fun stopStrengthHeartRateLeaseInternal(clearRecordedSamples: Boolean) {
        activeHeartRateSessionId = null
        heartRateSampleJob?.cancel()
        heartRateSampleJob = null
        heartRateLeaseJob?.cancel()
        heartRateLeaseJob = null
        liveHeartRateFlow.value = LiveStrengthHeartRateState(status = LiveHeartRateStatus.DISCONNECTED)
        if (clearRecordedSamples) {
            recordedHeartRateSamples.clear()
        }
    }

    /**
     * Buffers a valid strength-window [sample] and transitions [liveHeartRateFlow] to `LIVE`.
     *
     * @param sample Incoming watch [LiveHeartRateSample].
     */
    private fun recordIncomingHeartRateSample(sample: LiveHeartRateSample) {
        if (activeHeartRateSessionId == null) return
        val lastIndex = recordedHeartRateSamples.lastIndex
        if (lastIndex >= 0 && recordedHeartRateSamples[lastIndex].recordedAtEpochMillis == sample.recordedAtEpochMillis) {
            recordedHeartRateSamples[lastIndex] = sample
        } else if (recordedHeartRateSamples.size < StrengthHeartRateProtocol.MAX_SESSION_SAMPLES) {
            recordedHeartRateSamples.add(sample)
        }
        liveHeartRateFlow.value = LiveStrengthHeartRateState(
            bpm = sample.bpm,
            lastUpdatedEpochMillis = sample.recordedAtEpochMillis,
            status = LiveHeartRateStatus.LIVE,
        )
    }

    /**
     * Caches [samples] for a completed [sessionId] so immediate reopen/undo flows preserve prior
     * watch readings even if `READ_HEART_RATE` is ungranted, keeping the map bounded.
     *
     * @param sessionId Completed workout session identifier.
     * @param samples Ordered, deduplicated [LiveHeartRateSample] list for the session.
     */
    private fun retainCompletedHeartRateSamples(
        sessionId: String,
        samples: List<LiveHeartRateSample>,
    ) {
        if (samples.isEmpty()) return
        completedHeartRateSamplesBySession.remove(sessionId)
        completedHeartRateSamplesBySession[sessionId] = samples
        while (completedHeartRateSamplesBySession.size > MAX_RETAINED_HR_SESSIONS) {
            val oldestKey = completedHeartRateSamplesBySession.keys.firstOrNull() ?: break
            completedHeartRateSamplesBySession.remove(oldestKey)
        }
    }

    /**
     * Marks the displayed HR badge [LiveHeartRateStatus.STALE] when the latest sample age exceeds
     * [StrengthHeartRateProtocol.STALE_THRESHOLD_MILLIS].
     */
    internal fun refreshLiveHeartRateFreshness() {
        val current = liveHeartRateFlow.value
        val lastUpdated = current.lastUpdatedEpochMillis ?: return
        if (current.status == LiveHeartRateStatus.DISCONNECTED) return
        val ageMillis = clockMillis() - lastUpdated
        if (ageMillis > StrengthHeartRateProtocol.STALE_THRESHOLD_MILLIS && current.status != LiveHeartRateStatus.STALE) {
            liveHeartRateFlow.value = current.copy(status = LiveHeartRateStatus.STALE)
        }
    }

    /**
     * Clones [templateId] into a mutable live workout session and closes any open studio draft.
     * Launches the continuity session-only plan only when an accepted Coach exercise swap
     * actually matched a slot inside `status.defaultSafePlan`.
     *
     * @param templateId Master [WorkoutTemplate] identifier to start.
     */
    fun startWorkout(templateId: String) {
        studioDraftFlow.value = null
        sessionFocusFlow.value = null
        val status = uiState.value.continuityByTemplateId[templateId]
        val hasMatchedPlanSwap = status != null &&
            status.defaultSafePlan.exerciseDiffs.any { diff -> !diff.swappedFromExerciseName.isNullOrBlank() }
        if (hasMatchedPlanSwap) {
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
        if (status == null ||
            (status.layoffTier != LayoffTier.RE_ENTRY_11_20D && status.layoffTier != LayoffTier.RAMP_BACK_21D_PLUS)
        ) {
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
        val nowMillis = clockMillis()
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
        val isKeyReady = apiKeyVault == null || apiKeyVault.statusFlow.value.isConfigured
        val shouldRefineWithCoach = coachRepository != null && isKeyReady
        tailorStateFlow.value = TailorInternalState(
            sheet = TailorSheetUiState(
                isOpen = true,
                template = template,
                legsReadiness = LegsReadiness.NORMAL,
                timeBudget = TimeBudget.FULL,
                variants = baselineVariants,
                activePlan = baselineVariants[TailoredVariantsBundle.KEY_NORMAL],
                isRefiningWithCoach = shouldRefineWithCoach,
                coachAdjustedCount = 0,
                isApplyToActiveSession = applyToActiveSession,
            ),
            nudgeDeltas = emptyMap(),
        )
        if (!shouldRefineWithCoach) return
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
        tailorStateFlow.value = TailorInternalState()
    }

    /**
     * Switches [LegsReadiness] inside the open [TailorWorkoutSheet] in `0ms`, re-applying any
     * manual `±2.5 lb` nudges made by the athlete.
     *
     * @param readiness Selected [LegsReadiness] option.
     */
    fun selectTailorLegsReadiness(readiness: LegsReadiness) {
        tailorStateFlow.update { current ->
            val template = current.sheet.template ?: return@update current
            val basePlan = resolvePlanForSelection(
                template = template,
                variants = current.sheet.variants,
                readiness = readiness,
                budget = current.sheet.timeBudget,
            )
            current.copy(
                sheet = current.sheet.copy(
                    legsReadiness = readiness,
                    activePlan = applyManualNudgesToPlan(basePlan, current.nudgeDeltas),
                ),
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
        tailorStateFlow.update { current ->
            val template = current.sheet.template ?: return@update current
            val basePlan = resolvePlanForSelection(
                template = template,
                variants = current.sheet.variants,
                readiness = current.sheet.legsReadiness,
                budget = budget,
            )
            current.copy(
                sheet = current.sheet.copy(
                    timeBudget = budget,
                    activePlan = applyManualNudgesToPlan(basePlan, current.nudgeDeltas),
                ),
            )
        }
    }

    /**
     * Nudges non-timed prescribed weights for [slotIndex] inside [TailorWorkoutSheet] by [deltaLbs],
     * rounded to `2.5 lb`, clamped `>= 0.0` without accumulating negative drift past the `0.0 lb`
     * floor, and updating `summaryBeforeAfter`.
     *
     * @param slotIndex 0-based slot index inside the active [TailoredWorkoutPlan].
     * @param deltaLbs Signed weight adjustment in pounds (e.g., `-2.5` or `+2.5`).
     */
    fun nudgeTailorSlotWeight(
        slotIndex: Int,
        deltaLbs: Double,
    ) {
        if (!deltaLbs.isFinite()) return
        tailorStateFlow.update { current ->
            val sheet = current.sheet
            val template = sheet.template ?: return@update current
            val plan = sheet.activePlan ?: return@update current
            val targetDiff = plan.exerciseDiffs.firstOrNull { diff -> diff.slotIndex == slotIndex }
                ?: return@update current
            val effectiveStep = computeEffectiveSlotNudgeStep(targetDiff, deltaLbs)
            if (abs(effectiveStep) < WEIGHT_EPSILON) return@update current
            val nextSlotDelta = (current.nudgeDeltas[slotIndex] ?: 0.0) + effectiveStep
            val nextNudges = if (abs(nextSlotDelta) < WEIGHT_EPSILON) {
                current.nudgeDeltas - slotIndex
            } else {
                current.nudgeDeltas + (slotIndex to nextSlotDelta)
            }
            val basePlan = resolvePlanForSelection(
                template = template,
                variants = sheet.variants,
                readiness = sheet.legsReadiness,
                budget = sheet.timeBudget,
            )
            current.copy(
                sheet = sheet.copy(activePlan = applyManualNudgesToPlan(basePlan, nextNudges)),
                nudgeDeltas = nextNudges,
            )
        }
    }

    /**
     * Confirms the active [TailoredWorkoutPlan], closing the sheet and either updating uncompleted
     * sets in the live workout or starting a new session-only tailored workout.
     */
    fun confirmTailoredWorkout() {
        val sheet = tailorStateFlow.value.sheet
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
     * Records or updates Reps-in-Reserve (`0..4`) on [setId], flushing any open inline keypad
     * [pendingEdit] sequentially before completion/propagation runs in Room.
     * When [setId] is currently uncompleted in the live session, completes the set atomically in
     * 1 tap and starts the haptics-only rest timer.
     *
     * @param setId Target set primary key.
     * @param rir Selected RIR integer (`0..4`).
     * @param pendingEdit Optional unapplied inline keypad edits to commit before rating RIR.
     */
    fun selectRir(
        setId: Long,
        rir: Int,
        pendingEdit: PendingInlineSetEdit? = null,
    ) {
        val activeSession = uiState.value.activeSession
        val targetSet = activeSession
            ?.exerciseGroups
            ?.asSequence()
            ?.flatMap { group -> group.sets.asSequence() }
            ?.firstOrNull { set -> set.setId == setId }
        val isUncompletedInSession = targetSet != null && !targetSet.isCompleted
        viewModelScope.launch {
            applyPendingInlineEdit(pendingEdit)
            if (isUncompletedInSession) {
                val completed = repository.completeSetWithRir(setId, rir)
                val currentSession = uiState.value.activeSession ?: activeSession
                val restSec = currentSession?.restSeconds ?: DEFAULT_REST_SECONDS
                if (completed && currentSession?.isTimedCircuit != true && restSec > 0) {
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
     * Toggles [setId]'s completion state—flushing any open inline keypad [pendingEdit]
     * sequentially first—and automatically starts the rest timer on straight-set workouts when
     * checked off.
     *
     * @param setId Target set primary key.
     * @param pendingEdit Optional unapplied inline keypad edits to commit before toggling completion.
     */
    fun toggleSetCompleted(
        setId: Long,
        pendingEdit: PendingInlineSetEdit? = null,
    ) {
        viewModelScope.launch {
            applyPendingInlineEdit(pendingEdit)
            val markedDone = repository.toggleSetCompleted(setId)
            val activeSession = uiState.value.activeSession
            val restSec = activeSession?.restSeconds ?: DEFAULT_REST_SECONDS
            if (markedDone && activeSession?.isTimedCircuit != true && restSec > 0) {
                startQuickTimer(REST_TIMER_LABEL, restSec)
            }
        }
    }

    /**
     * Appends `+1 Set` to [exerciseOrder] inside the active workout session, flushing any open
     * inline keypad [pendingEdit] sequentially before cloning the trailing set.
     *
     * @param exerciseOrder 0-based order of the exercise block.
     * @param pendingEdit Optional unapplied inline keypad edits to commit before adding a set.
     */
    fun addSet(
        exerciseOrder: Int,
        pendingEdit: PendingInlineSetEdit? = null,
    ) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch {
            applyPendingInlineEdit(pendingEdit)
            repository.addSetToExercise(sessionId, exerciseOrder)
        }
    }

    /**
     * Commits pending inline weight/rep overrides sequentially inside the caller's coroutine.
     *
     * @param pendingEdit Optional [PendingInlineSetEdit] captured from an open inline keypad.
     */
    private suspend fun applyPendingInlineEdit(pendingEdit: PendingInlineSetEdit?) {
        if (pendingEdit == null) return
        pendingEdit.weightLbs?.let { exactLbs ->
            repository.setExactWeight(pendingEdit.setId, exactLbs)
        }
        pendingEdit.repsOrSeconds?.let { exactReps ->
            repository.setExactRepsOrSeconds(pendingEdit.setId, exactReps)
        }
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
     * Creates a custom [ExerciseDefinition] in Room and immediately swaps the exercise slot at
     * [exerciseOrder] inside the active workout session to it.
     *
     * @param exerciseOrder 0-based position of the exercise group being replaced.
     * @param name Custom exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault Whether sets default to seconds rather than repetitions.
     */
    fun createAndSwapCustomExercise(
        exerciseOrder: Int,
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean = false,
    ) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch {
            val created = repository.createCustomExercise(name, movementPattern, isTimedDefault) ?: return@launch
            repository.swapExercise(sessionId, exerciseOrder, created)
        }
    }

    /**
     * Creates a custom [ExerciseDefinition] in Room and immediately appends it as a new exercise
     * group at the bottom of the active workout session.
     *
     * @param name Custom exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault Whether sets default to seconds rather than repetitions.
     */
    fun createAndAddCustomExercise(
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean = false,
    ) {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        viewModelScope.launch {
            val created = repository.createCustomExercise(name, movementPattern, isTimedDefault) ?: return@launch
            repository.addExerciseToSession(sessionId, created)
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
        restFiveSecondCueArmed = safeSeconds > FIVE_SECOND_CUE_THRESHOLD_SECONDS
        restTimerFlow.value = RestTimerState(true, label, safeSeconds, safeSeconds)
        restTimerEndElapsedMillis = monotonicClockMillis() + safeSeconds * MILLIS_PER_SECOND
        publishCompanionSnapshotNow()
        if (tickDelayMillis <= 0L) return
        timerJob = viewModelScope.launch {
            while (restTimerFlow.value.isRunning && restTimerFlow.value.remainingSeconds > 0) {
                delay(tickDelayMillis)
                stepTimerFromWallClock()
            }
        }
    }

    /**
     * Advances the active countdown by `1` second, emitting the opt-in 5-second warning cue at `5s`
     * and a haptic buzz on completion.
     */
    internal fun stepTimerDownOneSecond() {
        val current = restTimerFlow.value
        if (!current.isRunning) return
        val nextRemaining = current.remainingSeconds - 1
        if (nextRemaining <= 0) {
            completeRestTimer()
        } else {
            restTimerFlow.value = current.copy(remainingSeconds = nextRemaining)
            maybeTriggerRestFiveSecondCue(nextRemaining)
        }
    }

    /**
     * Recomputes rest timer remaining seconds from [monotonicClockMillis] so background/doze never drifts.
     */
    internal fun stepTimerFromWallClock() {
        val current = restTimerFlow.value
        if (!current.isRunning) return
        val remainingMillis = restTimerEndElapsedMillis - monotonicClockMillis()
        if (remainingMillis <= 0L) {
            completeRestTimer()
        } else {
            val nextRemaining = ceilMillisToSeconds(remainingMillis)
            if (nextRemaining != current.remainingSeconds) {
                restTimerFlow.value = current.copy(remainingSeconds = nextRemaining)
            }
            maybeTriggerRestFiveSecondCue(nextRemaining)
        }
    }

    /**
     * Finishes the running rest timer, disarms any pending 5-second warning, and emits completion haptics.
     */
    private fun completeRestTimer() {
        val completedLabel = restTimerFlow.value.label
        timerJob?.cancel()
        restTimerEndElapsedMillis = 0L
        restFiveSecondCueArmed = false
        restTimerFlow.value = RestTimerState()
        hapticCueEmitter.triggerTimerCompletedBuzz()
        viewModelScope.launch {
            companionGateway.sendTimerBuzz(completedLabel, isTimerStillRunning = false)
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Emits the opt-in 5-second countdown cue once when [nextRemaining] enters `1..5` while armed.
     *
     * @param nextRemaining Remaining rest timer seconds after the latest tick or wall-clock sync.
     */
    private fun maybeTriggerRestFiveSecondCue(nextRemaining: Int) {
        if (!shouldTriggerFiveSecondCue(isArmed = restFiveSecondCueArmed, nextRemainingSeconds = nextRemaining)) return
        restFiveSecondCueArmed = false
        hapticCueEmitter.triggerFiveSecondCountdownCue()
    }

    /**
     * Adds [extraSeconds] (e.g., `+15s`) to an active rest/circuit countdown and re-arms the 5s cue
     * whenever the updated remaining duration rises back above `5s`.
     *
     * @param extraSeconds Additional seconds to add.
     */
    fun addTimerSeconds(extraSeconds: Int) {
        restTimerFlow.update { current ->
            if (!current.isRunning) {
                current
            } else {
                val updated = (current.remainingSeconds + extraSeconds).coerceAtLeast(MIN_TIMER_SECONDS)
                current.copy(remainingSeconds = updated, totalSeconds = maxOf(current.totalSeconds, updated))
            }
        }
        val latest = restTimerFlow.value
        if (latest.isRunning) {
            restFiveSecondCueArmed = latest.remainingSeconds > FIVE_SECOND_CUE_THRESHOLD_SECONDS
            restTimerEndElapsedMillis = monotonicClockMillis() + latest.remainingSeconds * MILLIS_PER_SECOND
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Cancels and hides any active rest or circuit countdown immediately.
     */
    fun skipTimer() {
        timerJob?.cancel()
        restTimerEndElapsedMillis = 0L
        restFiveSecondCueArmed = false
        restTimerFlow.value = RestTimerState()
        publishCompanionSnapshotNow()
    }

    /**
     * Starts the guided auto-advancing timed-circuit player for the active circuit workout.
     */
    fun startGuidedCircuit() {
        val session = uiState.value.activeSession ?: return
        val started = CircuitPlayerReducer.start(session)
        circuitPlayerFlow.value = started
        circuitFiveSecondCueArmed = shouldArmCircuitFiveSecondCue(started)
        if (started.isActive) {
            circuitPhaseEndElapsedMillis = monotonicClockMillis() + started.remainingSeconds * MILLIS_PER_SECOND
            launchCircuitTickerIfActive()
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Pauses or resumes the running guided circuit countdown while preserving 5-second cue arming.
     */
    fun togglePauseGuidedCircuit() {
        circuitPlayerFlow.update(CircuitPlayerReducer::togglePause)
        val updated = circuitPlayerFlow.value
        if (updated.isActive && !updated.isPaused && updated.phase != CircuitPhase.COMPLETED) {
            circuitPhaseEndElapsedMillis = monotonicClockMillis() + updated.remainingSeconds * MILLIS_PER_SECOND
            launchCircuitTickerIfActive()
        } else {
            circuitJob?.cancel()
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Adds [extraSeconds] (e.g., `+15s`) to the current guided circuit phase countdown and re-arms
     * the 5-second cue whenever remaining time rises above `5s`.
     *
     * @param extraSeconds Additional seconds to add to the current phase.
     */
    fun addGuidedCircuitSeconds(extraSeconds: Int) {
        circuitPlayerFlow.update { current -> CircuitPlayerReducer.addSeconds(current, extraSeconds) }
        val latest = circuitPlayerFlow.value
        if (latest.isActive && latest.phase != CircuitPhase.COMPLETED) {
            circuitFiveSecondCueArmed = shouldArmCircuitFiveSecondCue(latest)
            if (!latest.isPaused) {
                circuitPhaseEndElapsedMillis = monotonicClockMillis() + latest.remainingSeconds * MILLIS_PER_SECOND
            }
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Immediately advances the guided circuit player to the next station, transition, or round,
     * preserving the ticker loop if running and unpaused.
     */
    fun skipGuidedCircuitPhase() {
        val session = uiState.value.activeSession ?: return
        val next = CircuitPlayerReducer.advancePhase(circuitPlayerFlow.value, session)
        circuitPlayerFlow.value = next
        circuitFiveSecondCueArmed = shouldArmCircuitFiveSecondCue(next)
        if (next.isActive && !next.isPaused && next.phase != CircuitPhase.COMPLETED) {
            circuitPhaseEndElapsedMillis = monotonicClockMillis() + next.remainingSeconds * MILLIS_PER_SECOND
            launchCircuitTickerIfActive()
        } else {
            circuitJob?.cancel()
        }
        publishCompanionSnapshotNow()
    }

    /**
     * Stops and resets the guided circuit player back to its idle state.
     */
    fun stopGuidedCircuit() {
        circuitJob?.cancel()
        circuitPhaseEndElapsedMillis = 0L
        circuitFiveSecondCueArmed = false
        circuitPlayerFlow.value = CircuitPlayerReducer.stop()
        publishCompanionSnapshotNow()
    }

    /**
     * Advances the guided circuit countdown by one second, emitting an opt-in 5-second cue when
     * crossing `5s` and a haptics-only buzz on every phase transition.
     */
    internal fun stepGuidedCircuitDownOneSecond() {
        val session = uiState.value.activeSession ?: return
        val previousState = circuitPlayerFlow.value
        val outcome = CircuitPlayerReducer.stepOneSecond(previousState, session)
        circuitPlayerFlow.value = outcome.state
        if (outcome.didTransitionPhase) {
            circuitFiveSecondCueArmed = shouldArmCircuitFiveSecondCue(outcome.state)
            if (outcome.state.isActive && outcome.state.phase != CircuitPhase.COMPLETED) {
                circuitPhaseEndElapsedMillis = monotonicClockMillis() + outcome.state.remainingSeconds * MILLIS_PER_SECOND
            } else {
                circuitPhaseEndElapsedMillis = 0L
            }
            handleCircuitPhaseTransition(previousState, session)
        } else if (outcome.state.isActive && !outcome.state.isPaused && outcome.state.phase != CircuitPhase.COMPLETED) {
            maybeTriggerCircuitFiveSecondCue(outcome.state.remainingSeconds)
        }
        if (!outcome.state.isActive || outcome.state.phase == CircuitPhase.COMPLETED) {
            circuitFiveSecondCueArmed = false
            circuitJob?.cancel()
        }
    }

    /**
     * Updates the guided circuit countdown against [monotonicClockMillis] so background/doze never drifts.
     */
    internal fun stepGuidedCircuitFromWallClock() {
        val session = uiState.value.activeSession ?: return
        val previousState = circuitPlayerFlow.value
        if (!previousState.isActive || previousState.isPaused || previousState.phase == CircuitPhase.COMPLETED) return
        val remainingMillis = circuitPhaseEndElapsedMillis - monotonicClockMillis()
        if (remainingMillis > 0L) {
            val nextRemaining = ceilMillisToSeconds(remainingMillis)
            if (nextRemaining != previousState.remainingSeconds) {
                circuitPlayerFlow.value = previousState.copy(remainingSeconds = nextRemaining)
            }
            maybeTriggerCircuitFiveSecondCue(nextRemaining)
            return
        }
        val nextState = CircuitPlayerReducer.advancePhase(previousState, session)
        circuitPlayerFlow.value = nextState
        circuitFiveSecondCueArmed = shouldArmCircuitFiveSecondCue(nextState)
        handleCircuitPhaseTransition(previousState, session)
        if (!nextState.isActive || nextState.phase == CircuitPhase.COMPLETED) {
            circuitPhaseEndElapsedMillis = 0L
            circuitFiveSecondCueArmed = false
            circuitJob?.cancel()
        } else {
            circuitPhaseEndElapsedMillis = monotonicClockMillis() + nextState.remainingSeconds * MILLIS_PER_SECOND
        }
    }

    /**
     * Returns whether [state] has an active non-completed circuit phase longer than `5s`.
     *
     * @param state Candidate [CircuitPlayerState] whose phase duration is being evaluated.
     */
    private fun shouldArmCircuitFiveSecondCue(state: CircuitPlayerState): Boolean =
        state.isActive &&
            state.phase != CircuitPhase.COMPLETED &&
            state.remainingSeconds > FIVE_SECOND_CUE_THRESHOLD_SECONDS

    /**
     * Emits the opt-in 5-second countdown cue once for the active guided circuit phase when armed.
     *
     * @param nextRemaining Remaining phase seconds after the latest tick or wall-clock sync.
     */
    private fun maybeTriggerCircuitFiveSecondCue(nextRemaining: Int) {
        if (!shouldTriggerFiveSecondCue(isArmed = circuitFiveSecondCueArmed, nextRemainingSeconds = nextRemaining)) return
        circuitFiveSecondCueArmed = false
        hapticCueEmitter.triggerFiveSecondCountdownCue()
    }

    /**
     * Evaluates the shared 5-second pre-warning firing boundary across rest and guided-circuit timers.
     *
     * @param isArmed Whether the active timer started or re-armed above `5s` and has not yet fired.
     * @param nextRemainingSeconds Remaining countdown seconds (`<= 0` suppresses stale warnings).
     * @return `true` when the opt-in 5-second cue should fire now.
     */
    private fun shouldTriggerFiveSecondCue(
        isArmed: Boolean,
        nextRemainingSeconds: Int,
    ): Boolean = isArmed &&
        timerFiveSecondAudioCueEnabled &&
        nextRemainingSeconds in MIN_TIMER_SECONDS..FIVE_SECOND_CUE_THRESHOLD_SECONDS

    /**
     * Emits the haptics-only transition buzz and marks the just-finished `WORK` station set
     * completed in Room when still pending.
     *
     * @param previousState [CircuitPlayerState] prior to the transition.
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun handleCircuitPhaseTransition(
        previousState: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ) {
        hapticCueEmitter.triggerTimerCompletedBuzz()
        val nextCircuit = circuitPlayerFlow.value
        val hasFollowOnTimer = nextCircuit.isActive &&
            !nextCircuit.isPaused &&
            nextCircuit.phase != CircuitPhase.COMPLETED
        viewModelScope.launch {
            companionGateway.sendTimerBuzz(
                label = previousState.currentStationName.ifBlank { REST_TIMER_LABEL },
                isTimerStillRunning = hasFollowOnTimer,
            )
        }
        publishCompanionSnapshotNow()
        if (previousState.phase != CircuitPhase.WORK) return
        val finishedSet = session.exerciseGroups
            .getOrNull(previousState.currentStationIndex)
            ?.sets
            ?.getOrNull(previousState.currentRound - 1)
            ?: return
        viewModelScope.launch {
            repository.completeSetIfPending(finishedSet.setId)
        }
    }

    /**
     * Launches the wall-clock-anchored coroutine ticker driving the guided circuit player when active.
     */
    private fun launchCircuitTickerIfActive() {
        circuitJob?.cancel()
        val initial = circuitPlayerFlow.value
        if (!initial.isActive || initial.isPaused || initial.phase == CircuitPhase.COMPLETED) return
        if (tickDelayMillis <= 0L) return
        circuitPhaseEndElapsedMillis = monotonicClockMillis() + initial.remainingSeconds * MILLIS_PER_SECOND
        circuitJob = viewModelScope.launch {
            while (
                circuitPlayerFlow.value.isActive &&
                !circuitPlayerFlow.value.isPaused &&
                circuitPlayerFlow.value.phase != CircuitPhase.COMPLETED
            ) {
                delay(tickDelayMillis)
                stepGuidedCircuitFromWallClock()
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
        val capturedSamples = StrengthHeartRateProtocol.mergeSamples(
            existingSamples = completedHeartRateSamplesBySession[sessionId].orEmpty(),
            newSamples = recordedHeartRateSamples,
        )
        retainCompletedHeartRateSamples(sessionId, capturedSamples)
        closingHeartRateSessionId = sessionId
        finishPromptFlow.value = false
        sessionFocusFlow.value = null
        skipTimer()
        stopGuidedCircuit()
        stopStrengthHeartRateLeaseInternal(clearRecordedSamples = true)
        viewModelScope.launch {
            heartRateSource.stopStrengthSessionLease(sessionId)
            val summary = repository.finishSession(sessionId, updateMasterTemplate)
            if (summary != null) {
                if (capturedSamples.isNotEmpty()) {
                    healthConnectStrengthGateway?.writeStrengthHeartRateSamples(
                        clientRecordId = summary.sessionId,
                        samples = capturedSamples,
                        sessionStartEpochMillis = summary.startedAtEpochMillis,
                    )
                }
                coachRepository?.clearAcceptedStrengthSwap(summary.sourceTemplateId)
                selectedCoachSessionIdFlow.value = summary.sessionId
            }
        }
    }

    /**
     * Reopens a recently completed workout [sessionId] back into an active session when no other
     * workout is currently in progress.
     *
     * @param sessionId Completed workout session identifier to resume.
     */
    fun reopenCompletedWorkout(sessionId: String) {
        if (uiState.value.activeSession != null) return
        if (closingHeartRateSessionId == sessionId) {
            closingHeartRateSessionId = null
        }
        finishPromptFlow.value = false
        studioDraftFlow.value = null
        if (selectedCoachSessionIdFlow.value == sessionId) {
            selectedCoachSessionIdFlow.value = null
        }
        viewModelScope.launch { repository.reopenSession(sessionId) }
    }

    /**
     * Discards the active workout session without writing to history or Health Connect.
     */
    fun discardActiveWorkout() {
        val sessionId = uiState.value.activeSession?.sessionId ?: return
        val hadCompletedHeartRate = completedHeartRateSamplesBySession.remove(sessionId)?.isNotEmpty() == true
        closingHeartRateSessionId = sessionId
        finishPromptFlow.value = false
        sessionFocusFlow.value = null
        skipTimer()
        stopGuidedCircuit()
        stopStrengthHeartRateLeaseInternal(clearRecordedSamples = true)
        viewModelScope.launch {
            heartRateSource.stopStrengthSessionLease(sessionId)
            repository.discardSession(sessionId)
            if (hadCompletedHeartRate) {
                healthConnectStrengthGateway?.deleteStrengthHeartRateSamples(sessionId)
            }
        }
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
            val settings = settingsRepository?.settingsFlow?.firstOrNull()
            val modelId = settings?.resolveEffectiveCoachModelId() ?: GeminiCoachClient.DEFAULT_MODEL_ID
            val athleteProfileSummary = settings?.athleteProfileSummary ?: RunCoachContext.DEFAULT_ATHLETE_PROFILE
            val bundle = try {
                repo.tailorWorkoutWithGemini(
                    template = template,
                    baselineVariants = baselineVariants,
                    lastSessionId = lastSessionId,
                    modelId = modelId,
                    athleteProfileSummary = athleteProfileSummary,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            tailorStateFlow.update { current ->
                val sheet = current.sheet
                if (!sheet.isOpen || sheet.template?.templateId != template.templateId) {
                    return@update current
                }
                if (bundle == null) {
                    return@update current.copy(sheet = sheet.copy(isRefiningWithCoach = false))
                }
                val mergedVariants = sheet.variants + bundle.variants
                val basePlan = resolvePlanForSelection(
                    template = template,
                    variants = mergedVariants,
                    readiness = sheet.legsReadiness,
                    budget = sheet.timeBudget,
                )
                current.copy(
                    sheet = sheet.copy(
                        variants = mergedVariants,
                        activePlan = applyManualNudgesToPlan(basePlan, current.nudgeDeltas),
                        isRefiningWithCoach = false,
                        coachAdjustedCount = countCoachAdjustments(baselineVariants, bundle.variants),
                    ),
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
        val nowMillis = clockMillis()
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
     * Computes the actual clamped `2.5 lb` step applied on [diff] for [deltaLbs] so negative
     * manual nudges never accumulate past the `0.0 lb` floor.
     *
     * @param diff Current previewed [TailoredExerciseDiff].
     * @param deltaLbs Requested signed pound adjustment.
     */
    private fun computeEffectiveSlotNudgeStep(
        diff: TailoredExerciseDiff,
        deltaLbs: Double,
    ): Double {
        val nonTimedSets = diff.prescribedSets.filterNot { spec -> spec.isTimedSet }
        val focusSet = nonTimedSets.firstOrNull { spec -> spec.setType == SetType.TOP }
            ?: nonTimedSets.firstOrNull { spec -> spec.setType != SetType.WARMUP }
            ?: nonTimedSets.firstOrNull()
            ?: return 0.0
        val referenceWeight = focusSet.weightLbs
        val adjustedWeight = StrengthContinuityEngine.roundToTwoPointFive((referenceWeight + deltaLbs).coerceAtLeast(0.0))
        return adjustedWeight - referenceWeight
    }

    /**
     * Re-applies accumulated manual `±2.5 lb` slot nudges in [nudgeDeltas] onto [plan].
     *
     * @param plan Base or Gemini-refined [TailoredWorkoutPlan].
     * @param nudgeDeltas Immutable map of `slotIndex -> signed pound adjustment`.
     */
    private fun applyManualNudgesToPlan(
        plan: TailoredWorkoutPlan,
        nudgeDeltas: Map<Int, Double>,
    ): TailoredWorkoutPlan {
        if (nudgeDeltas.isEmpty()) return plan
        val nudgedDiffs = plan.exerciseDiffs.map { diff ->
            val delta = nudgeDeltas[diff.slotIndex] ?: 0.0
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
     * Computes [TemplateContinuityStatus] keyed by `templateId` from repository snapshots and cues.
     *
     * @param templates Ordered active master templates.
     * @param exercises Available exercise library entries.
     * @param completedSessions Completed workout summaries newest first.
     * @param cues Persisted coaching cues from Room.
     */
    private fun computeContinuityMap(
        templates: List<WorkoutTemplate>,
        exercises: List<ExerciseDefinition>,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        cues: List<CoachingCueEntity>,
    ): Map<String, TemplateContinuityStatus> {
        val nowMillis = clockMillis()
        val bodyNote = decodeActiveBodyNote(cues, nowMillis)
        val focusCues = decodeStrengthFocusCues(cues)
        val acceptedSwaps = decodeAcceptedStrengthSwaps(cues, nowMillis)
        val exerciseLibrary = exercises.ifEmpty { StrengthSeedCatalog.defaultExercises() }
        return templates.associate { template ->
            val templateCue = matchStrengthFocusCue(template, focusCues)
            val acceptedSwap = matchAcceptedStrengthSwap(template, acceptedSwaps)
            template.templateId to StrengthContinuityEngine.evaluateTemplateStatus(
                template = template,
                completedSessions = completedSessions,
                nowEpochMillis = nowMillis,
                nextStrengthFocus = templateCue,
                bodyNote = bodyNote,
                acceptedSwap = acceptedSwap,
                exerciseLibrary = exerciseLibrary,
            )
        }
    }

    /**
     * Assembles [StrengthHubViewState] cheaply without recomputing continuity statuses on timer ticks.
     *
     * @param snapshot Grouped catalog and precomputed continuity statuses.
     * @param activeSession Current live workout session, if any.
     * @param ephemeral Grouped timer, prompt, coach selection, and studio draft state.
     * @param tailoring Open tailor sheet and session focus overlay pair.
     */
    private fun assembleViewState(
        snapshot: CatalogAndContinuitySnapshot,
        activeSession: ActiveWorkoutSession?,
        ephemeral: EphemeralUiSnapshot,
        tailoring: TailoringUiSnapshot,
    ): StrengthHubViewState {
        val decoratedSession = activeSession?.let { session ->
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
            continuityByTemplateId = snapshot.continuityByTemplateId,
            tailorSheet = tailoring.tailorSheet,
            liveHeartRate = tailoring.liveHeartRate,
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
        val acceptedSwap = matchAcceptedStrengthSwap(template, decodeAcceptedStrengthSwaps(cues, nowMillis))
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
     * Decodes all active, non-dismissed, non-expired accepted [ProposedStrengthSwap] cues from [cues]
     * with canonical normalized `templateId` slugs.
     *
     * @param cues Persisted Room [CoachingCueEntity] list.
     * @param nowMillis Current UTC epoch timestamp in milliseconds for expiry filtering.
     */
    private fun decodeAcceptedStrengthSwaps(
        cues: List<CoachingCueEntity>,
        nowMillis: Long,
    ): List<ProposedStrengthSwap> =
        cues.asSequence()
            .filter { entity ->
                !entity.isDismissed &&
                    entity.category == CoachingCueKeys.CATEGORY_STRENGTH_SWAP &&
                    (entity.expiresAtEpochMillis == null || entity.expiresAtEpochMillis > nowMillis)
            }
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
        val normalizedId = CoachingCueKeys.normalizeTemplateId(template.templateId)
        val normalizedTitle = CoachingCueKeys.normalizeTemplateId(template.title)
        return cues.firstOrNull { cue ->
            val normalizedCueId = CoachingCueKeys.normalizeTemplateId(cue.templateId)
            normalizedCueId.isNotEmpty() &&
                (normalizedCueId == normalizedId || normalizedCueId == normalizedTitle)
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
     * Converts positive remaining milliseconds into rounded-up whole seconds (`>= 1`).
     *
     * @param remainingMillis Positive remaining duration in milliseconds.
     */
    private fun ceilMillisToSeconds(remainingMillis: Long): Int =
        ((remainingMillis + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND).toInt().coerceAtLeast(MIN_TIMER_SECONDS)

    /**
     * Atomic internal state for [TailorWorkoutSheet] pairing the UI state with immutable manual nudges.
     *
     * @property sheet Exposed [TailorSheetUiState] rendered in Compose.
     * @property nudgeDeltas Accumulated signed pound nudges keyed by `slotIndex`.
     */
    private data class TailorInternalState(
        val sheet: TailorSheetUiState = TailorSheetUiState(),
        val nudgeDeltas: Map<Int, Double> = emptyMap(),
    )

    /**
     * Internal holder grouping repository catalog streams and precomputed continuity statuses.
     *
     * @property templates Ordered active master workout templates.
     * @property archivedTemplates Archived workout templates.
     * @property exercises Available exercise definitions.
     * @property completedSessions Recent finished workouts.
     * @property continuityByTemplateId Precomputed [TemplateContinuityStatus] map keyed by `templateId`.
     */
    private data class CatalogAndContinuitySnapshot(
        val templates: List<WorkoutTemplate>,
        val archivedTemplates: List<WorkoutTemplate>,
        val exercises: List<ExerciseDefinition>,
        val completedSessions: List<CompletedStrengthWorkoutSummary>,
        val continuityByTemplateId: Map<String, TemplateContinuityStatus>,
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
     * Internal holder grouping open tailor sheet state, active session focus, and live watch HR.
     *
     * @property tailorSheet Active [TailorSheetUiState] modal state.
     * @property sessionFocus Ephemeral focus cue & badge attached to a tailored live session.
     * @property liveHeartRate Strength-only [LiveStrengthHeartRateState] from the watch companion.
     */
    private data class TailoringUiSnapshot(
        val tailorSheet: TailorSheetUiState,
        val sessionFocus: SessionFocusOverlay?,
        val liveHeartRate: LiveStrengthHeartRateState,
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
        private const val MILLIS_PER_SECOND: Long = 1_000L
        private const val DEFAULT_REST_SECONDS: Int = 90
        private const val MIN_TIMER_SECONDS: Int = 1
        private const val FIVE_SECOND_CUE_THRESHOLD_SECONDS: Int = 5
        private const val REST_TIMER_LABEL: String = "Rest Timer"
        private const val NO_PRIOR_SESSION_ID: String = "none"
        private const val STRENGTH_SWAP_KEY_PREFIX: String = "strength_swap:"
        private const val WEIGHT_EPSILON: Double = 0.01
        private const val MAX_RETAINED_HR_SESSIONS: Int = 10

        /**
         * Creates a [ViewModelProvider.Factory] wired to [repository], [hapticCueEmitter], and optional
         * [coachRepository], [settingsRepository], [apiKeyVault], [heartRateSource],
         * [healthConnectStrengthGateway], and [companionGateway].
         *
         * @param repository Shared [StrengthRepository] instance.
         * @param hapticCueEmitter Haptics-only [HapticCueEmitter] instance.
         * @param coachRepository Optional [CoachRepository] providing cues and Gemini workout tailoring.
         * @param settingsRepository Optional [SettingsRepository] providing Coach model and athlete profile.
         * @param apiKeyVault Optional [ApiKeyVault] checking API key readiness before refinement.
         * @param heartRateSource Strength-only [StrengthHeartRateSource] streaming watch HR during lifts.
         * @param healthConnectStrengthGateway Optional [HealthConnectStrengthGateway] writing Strength HR samples.
         * @param companionGateway Optional [StrengthCompanionGateway] syncing Strength timers to `:wear`.
         */
        fun factory(
            repository: StrengthRepository,
            hapticCueEmitter: HapticCueEmitter,
            coachRepository: CoachRepository? = null,
            settingsRepository: SettingsRepository? = null,
            apiKeyVault: ApiKeyVault? = null,
            heartRateSource: StrengthHeartRateSource = NoOpStrengthHeartRateSource,
            healthConnectStrengthGateway: HealthConnectStrengthGateway? = null,
            companionGateway: StrengthCompanionGateway = NoOpStrengthCompanionGateway,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StrengthViewModel(
                    repository = repository,
                    hapticCueEmitter = hapticCueEmitter,
                    coachRepository = coachRepository,
                    settingsRepository = settingsRepository,
                    apiKeyVault = apiKeyVault,
                    heartRateSource = heartRateSource,
                    healthConnectStrengthGateway = healthConnectStrengthGateway,
                    companionGateway = companionGateway,
                )
            }
        }
    }

    /**
     * Subscribes to active session/timer transitions to publish compact companion snapshots and
     * listens for watch timer commands strictly while an active strength session is open.
     */
    private fun launchWearCompanionSync() {
        if (companionGateway === NoOpStrengthCompanionGateway) return
        viewModelScope.launch {
            combine(
                repository.activeSessionFlow.onStart { emit(null) },
                restTimerFlow,
                circuitPlayerFlow,
            ) { session, rest, circuit ->
                Triple(session, rest, circuit)
            }
                .distinctUntilChangedBy { (session, rest, circuit) ->
                    buildCompanionSyncKey(session, rest, circuit)
                }
                .collect { (session, rest, circuit) ->
                    publishCompanionSnapshot(session = session, rest = rest, circuit = circuit)
                }
        }
        viewModelScope.launch {
            repository.activeSessionFlow
                .onStart { emit(null) }
                .map { session -> session != null }
                .distinctUntilChanged()
                .flatMapLatest { isActive ->
                    if (isActive) companionGateway.observeWatchActions() else emptyFlow()
                }
                .collect(::handleWatchTimerAction)
        }
    }

    /**
     * Builds a structural deduplication key so 1-second countdown ticks do not spam Wear Data Layer.
     *
     * @param session Current active workout session, or `null`.
     * @param rest Current rest timer state.
     * @param circuit Current guided circuit player state.
     */
    private fun buildCompanionSyncKey(
        session: ActiveWorkoutSession?,
        rest: RestTimerState,
        circuit: CircuitPlayerState,
    ): String = listOf(
        session?.sessionId.orEmpty(),
        session?.title.orEmpty(),
        session?.startedAtEpochMillis?.toString().orEmpty(),
        rest.isRunning.toString(),
        rest.label,
        rest.totalSeconds.toString(),
        circuit.isActive.toString(),
        circuit.isPaused.toString(),
        circuit.phase.name,
        circuit.currentRound.toString(),
        circuit.currentStationIndex.toString(),
        circuit.currentStationName,
        circuit.totalSeconds.toString(),
    ).joinToString(separator = "|")

    /**
     * Emits the current [StrengthCompanionSnapshot] immediately over [companionGateway].
     *
     * @param session Current active strength session, or `null` when idle.
     * @param rest Current rest timer state.
     * @param circuit Current guided circuit player state.
     */
    private fun publishCompanionSnapshotNow(
        session: ActiveWorkoutSession? = uiState.value.activeSession,
        rest: RestTimerState = restTimerFlow.value,
        circuit: CircuitPlayerState = circuitPlayerFlow.value,
    ) {
        publishCompanionSnapshot(session = session, rest = rest, circuit = circuit)
    }

    /**
     * Serializes and dispatches [session], [rest], and [circuit] to `:wear` over [companionGateway].
     *
     * @param session Current active strength session, or `null` when idle.
     * @param rest Current rest timer state.
     * @param circuit Current guided circuit player state.
     */
    private fun publishCompanionSnapshot(
        session: ActiveWorkoutSession?,
        rest: RestTimerState,
        circuit: CircuitPlayerState,
    ) {
        if (companionGateway === NoOpStrengthCompanionGateway) return
        val isCircuitRunning = circuit.isActive && !circuit.isPaused && circuit.phase != CircuitPhase.COMPLETED
        val snapshot = when {
            isCircuitRunning -> StrengthCompanionSnapshot(
                isWorkoutActive = session != null,
                workoutTitle = session?.title.orEmpty(),
                startedAtEpochMillis = session?.startedAtEpochMillis ?: 0L,
                isTimerRunning = true,
                timerLabel = circuit.currentStationName.ifBlank { circuit.phase.name },
                timerRemainingSeconds = circuit.remainingSeconds,
                timerTotalSeconds = circuit.totalSeconds,
                updatedAtEpochMillis = clockMillis(),
            )
            else -> StrengthCompanionSnapshot(
                isWorkoutActive = session != null,
                workoutTitle = session?.title.orEmpty(),
                startedAtEpochMillis = session?.startedAtEpochMillis ?: 0L,
                isTimerRunning = rest.isRunning,
                timerLabel = rest.label,
                timerRemainingSeconds = rest.remainingSeconds,
                timerTotalSeconds = rest.totalSeconds,
                updatedAtEpochMillis = clockMillis(),
            )
        }
        viewModelScope.launch {
            companionGateway.publishSnapshot(snapshot)
        }
    }

    /**
     * Applies a wrist timer command received from `:wear` to the active rest or circuit countdown.
     *
     * @param payload Watch-initiated [WatchTimerActionPayload] action and duration.
     */
    private fun handleWatchTimerAction(payload: WatchTimerActionPayload) {
        when (payload.action) {
            WatchTimerAction.ADD_15S -> {
                if (circuitPlayerFlow.value.isActive) {
                    addGuidedCircuitSeconds(payload.seconds)
                } else {
                    addTimerSeconds(payload.seconds)
                }
            }
            WatchTimerAction.SKIP -> {
                if (circuitPlayerFlow.value.isActive) {
                    skipGuidedCircuitPhase()
                } else {
                    skipTimer()
                }
            }
            WatchTimerAction.START_TIMER -> {
                startQuickTimer(REST_TIMER_LABEL, payload.seconds.coerceAtLeast(MIN_TIMER_SECONDS))
            }
        }
    }
}
