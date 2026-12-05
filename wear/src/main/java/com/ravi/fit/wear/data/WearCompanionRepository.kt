package com.ravi.fit.wear.data

import android.content.Context
import android.content.SharedPreferences
import androidx.wear.tiles.TileService
import com.ravi.fit.wear.comms.NoOpWearPhoneActionSender
import com.ravi.fit.wear.comms.PlayServicesWearPhoneActionSender
import com.ravi.fit.wear.comms.WearPhoneActionSender
import com.ravi.fit.wear.domain.StrengthCalorieEstimator
import com.ravi.fit.wear.haptics.AndroidWearHapticCueEmitter
import com.ravi.fit.wear.haptics.WearHapticCueEmitter
import com.ravi.fit.wear.model.PhoneCompanionSnapshot
import com.ravi.fit.wear.model.WatchTimerAction
import com.ravi.fit.wear.model.WearCompanionCodec
import com.ravi.fit.wear.model.WearCompanionState
import com.ravi.fit.wear.tile.StrengthCompanionTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Shared state repository coordinating phone Data Layer snapshots, wrist rest timers,
 * calorie accumulation, elapsed gym time, haptic buzz deduplication, and Tile refreshes.
 *
 * @property hapticEmitter Tactile-only [WearHapticCueEmitter] buzzing on timer completion.
 * @property phoneActionSender [WearPhoneActionSender] forwarding `+15s`/`Skip`/`Start` back to `:app`.
 * @property preferences Optional [SharedPreferences] persisting latest state across tile updates.
 * @property requestTileRefresh Callback notifying Wear OS Launcher to re-render the companion Tile.
 * @property clockMillis Wall-clock provider returning current UTC epoch milliseconds.
 * @property coroutineScope Optional process-scoped [CoroutineScope] driving ambient timer deadlines.
 */
class WearCompanionRepository(
    private val hapticEmitter: WearHapticCueEmitter,
    private val phoneActionSender: WearPhoneActionSender = NoOpWearPhoneActionSender,
    private val preferences: SharedPreferences? = null,
    private val requestTileRefresh: () -> Unit = {},
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val coroutineScope: CoroutineScope? = null,
) {
    private val stateFlow = MutableStateFlow(loadInitialState())

    /** Live [StateFlow] of [WearCompanionState] observed by the watch UI. */
    val state: StateFlow<WearCompanionState> = stateFlow.asStateFlow()

    private var accumulatedKcal: Double = loadSavedKcal()
    private var lastTickEpochMillis: Long = 0L
    private var timerEndEpochMillis: Long = loadSavedTimerEndMillis()
    private var lastBuzzEpochMillis: Long = 0L
    private var timerDeadlineJob: Job? = null

    init {
        val nowMillis = clockMillis()
        if (timerEndEpochMillis > nowMillis) {
            scheduleTimerDeadline(nowMillis)
        }
    }

    /**
     * Returns the current [WearCompanionState] refreshed to [clockMillis] for Tile rendering.
     */
    @Synchronized
    fun currentSnapshot(): WearCompanionState {
        recomputeFromClock()
        return stateFlow.value
    }

    /**
     * Updates live wrist heart rate BPM and sensor permission flag from `MeasureClient`.
     *
     * @param heartRateBpm Latest optical BPM reading, or `null` when unavailable.
     * @param hasPermission `true` when `BODY_SENSORS` is granted.
     */
    @Synchronized
    fun updateHeartRate(
        heartRateBpm: Int?,
        hasPermission: Boolean,
    ) {
        stateFlow.update { current ->
            current.copy(
                heartRateBpm = heartRateBpm ?: current.heartRateBpm,
                hasSensorPermission = hasPermission,
            )
        }
    }

    /**
     * Updates only sensor permission status without clearing any existing BPM value.
     *
     * @param hasPermission `true` when `BODY_SENSORS` is granted.
     */
    @Synchronized
    fun updateSensorPermission(hasPermission: Boolean) {
        stateFlow.update { current -> current.copy(hasSensorPermission = hasPermission) }
    }

    /**
     * Applies a serialized [PhoneCompanionSnapshot] received from `:app` and requests a Tile refresh.
     *
     * @param rawJson UTF-8 JSON payload matching `WearCompanionCodec`.
     */
    @Synchronized
    fun applyPhoneSnapshotJson(rawJson: String) {
        val snapshot = WearCompanionCodec.decodePhoneSnapshot(rawJson) ?: return
        applyPhoneSnapshot(snapshot)
    }

    /**
     * Applies [snapshot] from `:app`, reconciling elapsed workout duration and active rest countdown.
     *
     * @param snapshot Decoded [PhoneCompanionSnapshot] from Wear Data Layer.
     */
    @Synchronized
    fun applyPhoneSnapshot(snapshot: PhoneCompanionSnapshot) {
        val nowMillis = clockMillis()
        val reconciledTimer = reconcileTimerFromSnapshot(snapshot = snapshot, nowMillis = nowMillis)
        timerEndEpochMillis = reconciledTimer.endEpochMillis
        if (reconciledTimer.isRunning) {
            scheduleTimerDeadline(nowMillis)
        } else {
            cancelTimerDeadline()
        }

        val isNewWorkout = snapshot.isWorkoutActive &&
            snapshot.startedAtEpochMillis != stateFlow.value.sessionStartedAtEpochMillis
        if (isNewWorkout || !snapshot.isWorkoutActive) {
            accumulatedKcal = 0.0
            lastTickEpochMillis = if (snapshot.isWorkoutActive) nowMillis else 0L
        }
        val elapsedSeconds = computeElapsedSeconds(
            isWorkoutActive = snapshot.isWorkoutActive,
            startedAtEpochMillis = snapshot.startedAtEpochMillis,
            nowMillis = nowMillis,
        )
        stateFlow.update { current ->
            current.copy(
                isWorkoutActive = snapshot.isWorkoutActive,
                isPhoneSynced = snapshot.isWorkoutActive,
                workoutTitle = resolveWorkoutTitle(snapshot),
                sessionStartedAtEpochMillis = if (snapshot.isWorkoutActive) snapshot.startedAtEpochMillis else 0L,
                elapsedSeconds = elapsedSeconds,
                caloriesKcal = StrengthCalorieEstimator.roundCalories(accumulatedKcal),
                isTimerRunning = reconciledTimer.isRunning,
                timerLabel = snapshot.timerLabel,
                timerRemainingSeconds = reconciledTimer.remainingSeconds,
                timerTotalSeconds = reconciledTimer.totalSeconds,
                timerEndEpochMillis = reconciledTimer.endEpochMillis,
            )
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Handles a `/simplyfit/strength/timer_buzz` message from `:app`, deduplicating against a
     * local countdown completion within [BUZZ_DEDUP_WINDOW_MILLIS] and preserving any follow-on phase.
     *
     * @param isTimerStillRunning `true` when `:app` already started a follow-on countdown phase.
     */
    @Synchronized
    fun handlePhoneTimerBuzz(isTimerStillRunning: Boolean = false) {
        val nowMillis = clockMillis()
        if (!isTimerStillRunning) {
            val hasNewerLocalTimer = timerEndEpochMillis > nowMillis + BUZZ_DEDUP_WINDOW_MILLIS
            if (!hasNewerLocalTimer) {
                cancelTimerDeadline()
                timerEndEpochMillis = 0L
                stateFlow.update { current ->
                    current.copy(
                        isTimerRunning = false,
                        timerRemainingSeconds = 0,
                        timerTotalSeconds = 0,
                        timerEndEpochMillis = 0L,
                    )
                }
            }
        }
        if (nowMillis - lastBuzzEpochMillis < BUZZ_DEDUP_WINDOW_MILLIS) {
            if (!isTimerStillRunning) {
                persistState()
                requestTileRefresh()
            }
            return
        }
        lastBuzzEpochMillis = nowMillis
        hapticEmitter.buzzTimerCompleted()
        persistState()
        requestTileRefresh()
    }

    /**
     * Starts a local standalone gym session when the athlete opens the companion without phone sync.
     */
    @Synchronized
    fun startStandaloneWorkout() {
        val nowMillis = clockMillis()
        accumulatedKcal = 0.0
        lastTickEpochMillis = nowMillis
        stateFlow.update { current ->
            current.copy(
                isWorkoutActive = true,
                isPhoneSynced = false,
                workoutTitle = STANDALONE_WORKOUT_TITLE,
                sessionStartedAtEpochMillis = nowMillis,
                elapsedSeconds = 0L,
                caloriesKcal = 0,
            )
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Ends a standalone watch gym session cleanly and resets elapsed/calorie counters.
     */
    @Synchronized
    fun stopStandaloneWorkout() {
        cancelTimerDeadline()
        accumulatedKcal = 0.0
        lastTickEpochMillis = 0L
        timerEndEpochMillis = 0L
        stateFlow.update { current ->
            current.copy(
                isWorkoutActive = false,
                isPhoneSynced = false,
                workoutTitle = "",
                sessionStartedAtEpochMillis = 0L,
                elapsedSeconds = 0L,
                caloriesKcal = 0,
                isTimerRunning = false,
                timerRemainingSeconds = 0,
                timerTotalSeconds = 0,
                timerEndEpochMillis = 0L,
            )
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Starts a wrist rest countdown for [durationSeconds] (and ensures a standalone session is active
     * so time spent & calories track seamlessly even when the phone is in a locker).
     *
     * @param durationSeconds Positive rest duration in seconds (e.g., `60` or `90`).
     * @param label Short timer label shown on watch screen and tile.
     */
    @Synchronized
    fun startRestTimer(
        durationSeconds: Int,
        label: String = PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL,
    ) {
        val safeSeconds = durationSeconds.coerceAtLeast(MIN_TIMER_SECONDS)
        val nowMillis = clockMillis()
        val current = stateFlow.value
        val shouldStartStandalone = !current.isWorkoutActive
        if (shouldStartStandalone) {
            accumulatedKcal = 0.0
            lastTickEpochMillis = nowMillis
        }
        timerEndEpochMillis = nowMillis + safeSeconds * MILLIS_PER_SECOND
        scheduleTimerDeadline(nowMillis)
        stateFlow.update { state ->
            state.copy(
                isWorkoutActive = true,
                workoutTitle = state.workoutTitle.ifBlank { STANDALONE_WORKOUT_TITLE },
                sessionStartedAtEpochMillis = if (shouldStartStandalone) nowMillis else state.sessionStartedAtEpochMillis,
                isTimerRunning = true,
                timerLabel = label,
                timerRemainingSeconds = safeSeconds,
                timerTotalSeconds = safeSeconds,
                timerEndEpochMillis = timerEndEpochMillis,
            )
        }
        if (current.isPhoneSynced) {
            phoneActionSender.sendTimerAction(WatchTimerAction.START_TIMER, safeSeconds)
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Adds [deltaSeconds] (`+15s` default) to an active countdown and forwards to `:app` if synced.
     *
     * @param deltaSeconds Additional rest seconds to append.
     */
    @Synchronized
    fun addTimerSeconds(deltaSeconds: Int = DEFAULT_ADD_SECONDS) {
        val current = stateFlow.value
        if (!current.isTimerRunning) return
        val nowMillis = clockMillis()
        val updatedRemaining = (current.timerRemainingSeconds + deltaSeconds).coerceAtLeast(MIN_TIMER_SECONDS)
        val updatedTotal = maxOf(current.timerTotalSeconds, updatedRemaining)
        timerEndEpochMillis = nowMillis + updatedRemaining * MILLIS_PER_SECOND
        scheduleTimerDeadline(nowMillis)
        stateFlow.update { state ->
            state.copy(
                timerRemainingSeconds = updatedRemaining,
                timerTotalSeconds = updatedTotal,
                timerEndEpochMillis = timerEndEpochMillis,
            )
        }
        if (current.isPhoneSynced) {
            phoneActionSender.sendTimerAction(WatchTimerAction.ADD_15S, deltaSeconds)
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Cancels any active wrist rest countdown immediately and forwards `SKIP` to `:app` if synced.
     */
    @Synchronized
    fun skipTimer() {
        val wasSynced = stateFlow.value.isPhoneSynced
        cancelTimerDeadline()
        timerEndEpochMillis = 0L
        stateFlow.update { state ->
            state.copy(
                isTimerRunning = false,
                timerRemainingSeconds = 0,
                timerTotalSeconds = 0,
                timerEndEpochMillis = 0L,
            )
        }
        if (wasSynced) {
            phoneActionSender.sendTimerAction(WatchTimerAction.SKIP)
        }
        persistState()
        requestTileRefresh()
    }

    /**
     * Advances elapsed workout time, accumulated active calories, and active countdown against [clockMillis].
     */
    @Synchronized
    fun recomputeFromClock() {
        val nowMillis = clockMillis()
        val current = stateFlow.value
        val deltaSeconds = advanceActiveCalories(current = current, nowMillis = nowMillis)
        val elapsedSeconds = computeElapsedSeconds(
            isWorkoutActive = current.isWorkoutActive,
            startedAtEpochMillis = current.sessionStartedAtEpochMillis,
            nowMillis = nowMillis,
        )
        val countdown = stepCountdownClock(current = current, nowMillis = nowMillis)
        val nextKcal = StrengthCalorieEstimator.roundCalories(accumulatedKcal)

        if (deltaSeconds > 0L ||
            elapsedSeconds != current.elapsedSeconds ||
            countdown.isRunning != current.isTimerRunning ||
            countdown.remainingSeconds != current.timerRemainingSeconds ||
            timerEndEpochMillis != current.timerEndEpochMillis ||
            nextKcal != current.caloriesKcal
        ) {
            stateFlow.update { state ->
                state.copy(
                    elapsedSeconds = elapsedSeconds,
                    caloriesKcal = nextKcal,
                    isTimerRunning = countdown.isRunning,
                    timerRemainingSeconds = countdown.remainingSeconds,
                    timerTotalSeconds = countdown.totalSeconds,
                    timerEndEpochMillis = if (countdown.isRunning) timerEndEpochMillis else 0L,
                )
            }
        }
        finalizeClockTick(nowMillis = nowMillis, countdown = countdown, deltaSeconds = deltaSeconds)
    }

    /**
     * Arms a process-scoped coroutine job to fire [recomputeFromClock] when [timerEndEpochMillis] elapses.
     *
     * @param nowMillis Current wall-clock UTC epoch milliseconds.
     */
    private fun scheduleTimerDeadline(nowMillis: Long) {
        cancelTimerDeadline()
        val scope = coroutineScope ?: return
        val targetEndMillis = timerEndEpochMillis
        if (targetEndMillis <= nowMillis) return
        val delayMillis = (targetEndMillis - nowMillis).coerceAtLeast(1L)
        timerDeadlineJob = scope.launch {
            delay(delayMillis)
            recomputeFromClock()
        }
    }

    /** Cancels any pending ambient timer deadline coroutine. */
    private fun cancelTimerDeadline() {
        timerDeadlineJob?.cancel()
        timerDeadlineJob = null
    }

    /**
     * Reconciles countdown remaining seconds and deadline timestamp against [nowMillis].
     *
     * @param snapshot Phone snapshot emitted at [PhoneCompanionSnapshot.updatedAtEpochMillis].
     * @param nowMillis Current watch UTC epoch milliseconds.
     */
    private fun reconcileTimerFromSnapshot(
        snapshot: PhoneCompanionSnapshot,
        nowMillis: Long,
    ): ReconciledTimer {
        if (!snapshot.isTimerRunning) return ReconciledTimer()
        val driftSeconds = if (snapshot.updatedAtEpochMillis > 0L) {
            ((nowMillis - snapshot.updatedAtEpochMillis) / MILLIS_PER_SECOND).coerceAtLeast(0L).toInt()
        } else {
            0
        }
        val remaining = (snapshot.timerRemainingSeconds - driftSeconds).coerceAtLeast(0)
        if (remaining <= 0) return ReconciledTimer()
        return ReconciledTimer(
            isRunning = true,
            remainingSeconds = remaining,
            totalSeconds = snapshot.timerTotalSeconds.coerceAtLeast(remaining),
            endEpochMillis = nowMillis + remaining * MILLIS_PER_SECOND,
        )
    }

    /**
     * Resolves a non-empty workout title when [snapshot] indicates an active phone workout.
     *
     * @param snapshot Decoded [PhoneCompanionSnapshot] received from `:app`.
     */
    private fun resolveWorkoutTitle(snapshot: PhoneCompanionSnapshot): String = when {
        !snapshot.isWorkoutActive -> ""
        snapshot.workoutTitle.isNotBlank() -> snapshot.workoutTitle
        else -> DEFAULT_WORKOUT_TITLE
    }

    /**
     * Accumulates incremental active calories since the prior tick and returns elapsed delta seconds.
     *
     * @param current Current [WearCompanionState].
     * @param nowMillis Current UTC epoch milliseconds.
     */
    private fun advanceActiveCalories(
        current: WearCompanionState,
        nowMillis: Long,
    ): Long {
        if (!current.isWorkoutActive) return 0L
        if (lastTickEpochMillis <= 0L) {
            lastTickEpochMillis = nowMillis
            return 0L
        }
        val deltaSeconds = (nowMillis - lastTickEpochMillis) / MILLIS_PER_SECOND
        if (deltaSeconds <= 0L) return 0L
        lastTickEpochMillis += deltaSeconds * MILLIS_PER_SECOND
        accumulatedKcal += StrengthCalorieEstimator.estimateDeltaKcal(
            isWorkoutActive = true,
            heartRateBpm = current.heartRateBpm,
            deltaSeconds = deltaSeconds,
        )
        return deltaSeconds
    }

    /**
     * Evaluates remaining countdown seconds against [timerEndEpochMillis] and detects completion
     * within [STALE_TIMER_GRACE_MILLIS], clearing long-expired timers silently without a late buzz.
     *
     * @param current Current [WearCompanionState].
     * @param nowMillis Current UTC epoch milliseconds.
     */
    private fun stepCountdownClock(
        current: WearCompanionState,
        nowMillis: Long,
    ): CountdownStep {
        if (!current.isTimerRunning || timerEndEpochMillis <= 0L) return CountdownStep()
        val remainingMillis = timerEndEpochMillis - nowMillis
        if (remainingMillis <= 0L) {
            val overdueMillis = -remainingMillis
            timerEndEpochMillis = 0L
            cancelTimerDeadline()
            val withinGrace = overdueMillis <= STALE_TIMER_GRACE_MILLIS
            return CountdownStep(completedNow = withinGrace, clearedStale = !withinGrace)
        }
        val remaining = ((remainingMillis + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND).toInt()
        return CountdownStep(
            isRunning = true,
            remainingSeconds = remaining,
            totalSeconds = current.timerTotalSeconds.coerceAtLeast(remaining),
        )
    }

    /**
     * Fires deduplicated completion haptics and refreshes tile/preferences when needed.
     *
     * @param nowMillis Current UTC epoch milliseconds.
     * @param countdown Latest [CountdownStep] evaluation result.
     * @param deltaSeconds Elapsed seconds accumulated since the prior tick.
     */
    private fun finalizeClockTick(
        nowMillis: Long,
        countdown: CountdownStep,
        deltaSeconds: Long,
    ) {
        if (countdown.completedNow) {
            if (nowMillis - lastBuzzEpochMillis >= BUZZ_DEDUP_WINDOW_MILLIS) {
                lastBuzzEpochMillis = nowMillis
                hapticEmitter.buzzTimerCompleted()
            }
            persistState()
            requestTileRefresh()
        } else if (countdown.clearedStale) {
            persistState()
            requestTileRefresh()
        } else if (deltaSeconds >= TILE_PERSIST_INTERVAL_SECONDS) {
            persistState()
        }
    }

    /**
     * Computes elapsed workout duration in whole seconds when [isWorkoutActive] is `true`.
     *
     * @param isWorkoutActive Whether a strength workout is active.
     * @param startedAtEpochMillis Session start epoch timestamp.
     * @param nowMillis Current UTC epoch timestamp.
     */
    private fun computeElapsedSeconds(
        isWorkoutActive: Boolean,
        startedAtEpochMillis: Long,
        nowMillis: Long,
    ): Long {
        if (!isWorkoutActive || startedAtEpochMillis <= 0L) return 0L
        return ((nowMillis - startedAtEpochMillis) / MILLIS_PER_SECOND).coerceAtLeast(0L)
    }

    /**
     * Restores persisted companion state from [preferences] so Tile requests remain responsive after restarts.
     */
    private fun loadInitialState(): WearCompanionState {
        val prefs = preferences ?: return WearCompanionState()
        val isActive = prefs.getBoolean(PREF_WORKOUT_ACTIVE, false)
        val startedAt = prefs.getLong(PREF_STARTED_AT, 0L)
        val timerEnd = prefs.getLong(PREF_TIMER_END, 0L)
        val nowMillis = clockMillis()
        val remaining = if (timerEnd > nowMillis) {
            ((timerEnd - nowMillis + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND).toInt()
        } else {
            0
        }
        val hr = prefs.getInt(PREF_LAST_HR, NO_HR_SENTINEL).takeIf { it > 0 }
        return WearCompanionState(
            isWorkoutActive = isActive,
            isPhoneSynced = prefs.getBoolean(PREF_PHONE_SYNCED, false),
            workoutTitle = prefs.getString(PREF_WORKOUT_TITLE, "").orEmpty(),
            sessionStartedAtEpochMillis = startedAt,
            heartRateBpm = hr,
            caloriesKcal = StrengthCalorieEstimator.roundCalories(loadSavedKcal()),
            elapsedSeconds = computeElapsedSeconds(isActive, startedAt, nowMillis),
            isTimerRunning = remaining > 0,
            timerLabel = prefs.getString(PREF_TIMER_LABEL, PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL)
                ?: PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL,
            timerRemainingSeconds = remaining,
            timerTotalSeconds = prefs.getInt(PREF_TIMER_TOTAL, remaining),
            timerEndEpochMillis = if (remaining > 0) timerEnd else 0L,
        )
    }

    /** Reads persisted calorie accumulator from [preferences]. */
    private fun loadSavedKcal(): Double =
        (preferences?.getFloat(PREF_KCAL_FLOAT, 0f) ?: 0f).toDouble()

    /** Reads persisted countdown deadline epoch milliseconds from [preferences]. */
    private fun loadSavedTimerEndMillis(): Long {
        val saved = preferences?.getLong(PREF_TIMER_END, 0L) ?: 0L
        return if (saved > clockMillis()) saved else 0L
    }

    /** Writes current companion fields into [preferences] asynchronously. */
    private fun persistState() {
        val prefs = preferences ?: return
        val s = stateFlow.value
        prefs.edit()
            .putBoolean(PREF_WORKOUT_ACTIVE, s.isWorkoutActive)
            .putBoolean(PREF_PHONE_SYNCED, s.isPhoneSynced)
            .putString(PREF_WORKOUT_TITLE, s.workoutTitle)
            .putLong(PREF_STARTED_AT, s.sessionStartedAtEpochMillis)
            .putInt(PREF_LAST_HR, s.heartRateBpm ?: NO_HR_SENTINEL)
            .putFloat(PREF_KCAL_FLOAT, accumulatedKcal.toFloat())
            .putBoolean(PREF_TIMER_RUNNING, s.isTimerRunning)
            .putString(PREF_TIMER_LABEL, s.timerLabel)
            .putLong(PREF_TIMER_END, timerEndEpochMillis)
            .putInt(PREF_TIMER_TOTAL, s.timerTotalSeconds)
            .apply()
    }

    /**
     * Reconciled phone rest timer state computed on snapshot receipt.
     *
     * @property isRunning `true` when the reconciled countdown still has positive time left.
     * @property remainingSeconds Reconciled countdown seconds remaining at receipt time.
     * @property totalSeconds Total countdown duration in seconds for progress arc rendering.
     * @property endEpochMillis Wall-clock UTC epoch millisecond deadline, or `0L` if inactive.
     */
    private data class ReconciledTimer(
        val isRunning: Boolean = false,
        val remainingSeconds: Int = 0,
        val totalSeconds: Int = 0,
        val endEpochMillis: Long = 0L,
    )

    /**
     * Single countdown evaluation step computed from monotonic wall clock.
     *
     * @property isRunning `true` while time remains on the active wrist countdown.
     * @property remainingSeconds Whole seconds remaining on the countdown.
     * @property totalSeconds Total countdown duration in seconds.
     * @property completedNow `true` if the countdown expired within [STALE_TIMER_GRACE_MILLIS].
     * @property clearedStale `true` if a long-expired countdown was silently cleared past grace window.
     */
    private data class CountdownStep(
        val isRunning: Boolean = false,
        val remainingSeconds: Int = 0,
        val totalSeconds: Int = 0,
        val completedNow: Boolean = false,
        val clearedStale: Boolean = false,
    )

    /** Process-wide singleton provider and persistence key constants for [WearCompanionRepository]. */
    companion object {
        private const val PREFS_NAME = "simplyfit_wear_companion"
        private const val PREF_WORKOUT_ACTIVE = "workout_active"
        private const val PREF_PHONE_SYNCED = "phone_synced"
        private const val PREF_WORKOUT_TITLE = "workout_title"
        private const val PREF_STARTED_AT = "started_at"
        private const val PREF_LAST_HR = "last_hr"
        private const val PREF_KCAL_FLOAT = "kcal_float"
        private const val PREF_TIMER_RUNNING = "timer_running"
        private const val PREF_TIMER_LABEL = "timer_label"
        private const val PREF_TIMER_END = "timer_end"
        private const val PREF_TIMER_TOTAL = "timer_total"
        private const val NO_HR_SENTINEL = -1
        private const val MILLIS_PER_SECOND = 1_000L
        private const val BUZZ_DEDUP_WINDOW_MILLIS = 3_000L
        private const val STALE_TIMER_GRACE_MILLIS = 5_000L
        private const val MIN_TIMER_SECONDS = 1
        private const val DEFAULT_ADD_SECONDS = 15
        private const val TILE_PERSIST_INTERVAL_SECONDS = 5L
        private const val DEFAULT_WORKOUT_TITLE = "Strength Workout"
        private const val STANDALONE_WORKOUT_TITLE = "Gym Session"

        @Volatile
        private var instance: WearCompanionRepository? = null

        private val processTimerScope: CoroutineScope =
            CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /**
         * Returns the shared process-wide [WearCompanionRepository] bound to [context].
         *
         * @param context Android [Context] resolving preferences, haptics, Data Layer, and Tile updates.
         */
        fun getInstance(context: Context): WearCompanionRepository {
            val appContext = context.applicationContext ?: context
            return instance ?: synchronized(this) {
                instance ?: WearCompanionRepository(
                    hapticEmitter = AndroidWearHapticCueEmitter(appContext),
                    phoneActionSender = PlayServicesWearPhoneActionSender(appContext),
                    preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
                    requestTileRefresh = {
                        runCatching {
                            TileService.getUpdater(appContext)
                                .requestUpdate(StrengthCompanionTileService::class.java)
                        }
                    },
                    coroutineScope = processTimerScope,
                ).also { created ->
                    instance = created
                }
            }
        }
    }
}
