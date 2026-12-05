package com.ravi.fit.wear.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.wear.StrengthHeartRateLeaseManager
import com.ravi.fit.wear.WearHrRuntime
import com.ravi.fit.wear.data.WearCompanionRepository
import com.ravi.fit.wear.model.WearCompanionState
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Presentation ViewModel for [WearStrengthScreen], bridging [WearCompanionRepository],
 * [StrengthHeartRateLeaseManager] live BPM readings, foreground `MeasureClient` HR fallback for
 * standalone sessions, and 1-second elapsed/calorie/timer ticking.
 *
 * @property repository Shared [WearCompanionRepository] managing gym timer, kcal, and time spent.
 * @property leaseManager Process-wide [StrengthHeartRateLeaseManager] streaming phone-leased HR.
 * @property hasSensorPermissionCheck Permission check callback returning `true` when `BODY_SENSORS` is granted.
 * @property foregroundHeartRateFlow Optional live `MeasureClient` flow used only while UI is open without a phone lease.
 * @property tickIntervalMillis Coroutine tick interval in milliseconds (`1000L` in production).
 */
class WearStrengthViewModel(
    private val repository: WearCompanionRepository,
    private val leaseManager: StrengthHeartRateLeaseManager,
    private val hasSensorPermissionCheck: () -> Boolean,
    private val foregroundHeartRateFlow: Flow<Int>,
    private val tickIntervalMillis: Long = DEFAULT_TICK_MILLIS,
) : ViewModel() {

    /** Live [StateFlow] of [WearCompanionState] observed by [WearStrengthScreen]. */
    val uiState: StateFlow<WearCompanionState> = repository.state

    private var foregroundSensorJob: Job? = null

    init {
        viewModelScope.launch {
            leaseManager.statusFlow.collect { status ->
                val permitted = hasSensorPermissionCheck()
                repository.updateHeartRate(heartRateBpm = status.lastBpm, hasPermission = permitted)
            }
        }
        refreshSensorPermissionAndStart()
        if (tickIntervalMillis > 0L) {
            viewModelScope.launch {
                while (isActive) {
                    delay(tickIntervalMillis)
                    repository.recomputeFromClock()
                }
            }
        }
    }

    /**
     * Re-checks `BODY_SENSORS` permission status and collects foreground `MeasureClient` heart rate
     * when permitted so the wrist main screen displays live BPM even without an active phone lease.
     */
    fun refreshSensorPermissionAndStart() {
        val granted = hasSensorPermissionCheck()
        repository.updateSensorPermission(granted)
        if (!granted) {
            foregroundSensorJob?.cancel()
            foregroundSensorJob = null
            return
        }
        leaseManager.retryActiveLeaseRegistration()
        if (foregroundSensorJob?.isActive == true) return
        foregroundSensorJob = viewModelScope.launch {
            foregroundHeartRateFlow.collect { bpm ->
                repository.updateHeartRate(heartRateBpm = bpm, hasPermission = true)
            }
        }
    }

    /**
     * Starts a wrist rest countdown for [durationSeconds].
     *
     * @param durationSeconds Positive rest countdown duration in seconds.
     */
    fun startRestTimer(durationSeconds: Int) {
        repository.startRestTimer(durationSeconds)
    }

    /**
     * Adds `+15s` (or [deltaSeconds]) to the currently active rest countdown.
     *
     * @param deltaSeconds Additional rest seconds to append.
     */
    fun addTimerSeconds(deltaSeconds: Int = DEFAULT_ADD_SECONDS) {
        repository.addTimerSeconds(deltaSeconds)
    }

    /** Cancels and skips the currently active rest countdown. */
    fun skipTimer() {
        repository.skipTimer()
    }

    /** Starts a standalone watch gym session when the phone isn't actively syncing. */
    fun startStandaloneWorkout() {
        repository.startStandaloneWorkout()
    }

    /** Stops the standalone watch gym session and resets local metrics. */
    fun stopStandaloneWorkout() {
        repository.stopStandaloneWorkout()
    }

    /** Factory and foreground `MeasureClient` helpers for [WearStrengthViewModel]. */
    companion object {
        private const val DEFAULT_TICK_MILLIS = 1_000L
        private const val DEFAULT_ADD_SECONDS = 15
        private const val MIN_VALID_BPM = 35
        private const val MAX_VALID_BPM = 225

        /**
         * Creates a [ViewModelProvider.Factory] wired to [context] repositories and `MeasureClient`.
         *
         * @param context Android [Context] resolving [WearCompanionRepository] and [WearHrRuntime].
         */
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext ?: context
            return viewModelFactory {
                initializer {
                    WearStrengthViewModel(
                        repository = WearCompanionRepository.getInstance(appContext),
                        leaseManager = WearHrRuntime.obtainManager(appContext),
                        hasSensorPermissionCheck = {
                            ContextCompat.checkSelfPermission(
                                appContext,
                                Manifest.permission.BODY_SENSORS,
                            ) == PackageManager.PERMISSION_GRANTED
                        },
                        foregroundHeartRateFlow = observeForegroundMeasureHeartRate(appContext),
                    )
                }
            }
        }

        /**
         * Registers a lightweight `MeasureClient` callback (`DataType.HEART_RATE_BPM`) only while
         * collected in the foreground watch UI, avoiding active session APIs so Fitbit stays untouched.
         *
         * @param appContext Application [Context] resolving [HealthServices].
         */
        private fun observeForegroundMeasureHeartRate(appContext: Context): Flow<Int> = callbackFlow {
            val measureClient = runCatching {
                HealthServices.getClient(appContext).measureClient
            }.getOrNull()
            if (measureClient == null) {
                close()
                return@callbackFlow
            }
            val callback = object : MeasureCallback {
                override fun onAvailabilityChanged(
                    dataType: DeltaDataType<*, *>,
                    availability: Availability,
                ) = Unit

                override fun onDataReceived(data: DataPointContainer) {
                    val bpm = data.getData(DataType.HEART_RATE_BPM)
                        .lastOrNull()
                        ?.value
                        ?.roundToInt()
                        ?.takeIf { value -> value in MIN_VALID_BPM..MAX_VALID_BPM }
                        ?: return
                    trySend(bpm)
                }
            }
            runCatching {
                measureClient.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
            }
            awaitClose {
                runCatching {
                    measureClient.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback)
                }
            }
        }
    }
}
