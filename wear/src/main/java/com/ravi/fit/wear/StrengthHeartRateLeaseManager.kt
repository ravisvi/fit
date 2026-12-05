package com.ravi.fit.wear

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Snapshot of the watch companion's strength-only heart-rate streaming lease.
 *
 * @property isStreaming `true` while Wear Health Services `MeasureClient` is actively registered.
 * @property activeNodeId Connected phone Wearable node ID receiving BPM updates, or `null`.
 * @property lastBpm Most recent valid heart-rate reading in BPM, or `null` before first sample.
 * @property lastSampleEpochMillis UTC epoch timestamp of [lastBpm], or `null` before first sample.
 */
data class WearHrStreamStatus(
    val isStreaming: Boolean = false,
    val activeNodeId: String? = null,
    val lastBpm: Int? = null,
    val lastSampleEpochMillis: Long? = null,
)

/**
 * Thin sensor boundary over Wear Health Services `MeasureClient` (`DataType.HEART_RATE_BPM`).
 * Strictly uses passive measurement callbacks rather than workout sessions so Fitbit Exercise
 * running tracking on Pixel Watch 3 is never preempted.
 */
interface WearHeartRateSensorGateway {
    /**
     * Registers a `DataType.HEART_RATE_BPM` measurement callback delivering positive BPM samples.
     *
     * @param onHeartRateSample Callback invoked with `(bpm, recordedAtEpochMillis)` on each reading.
     * @return `true` if measurement registration succeeded, `false` if permission is missing or registration failed.
     */
    fun registerHeartRateCallback(onHeartRateSample: (Int, Long) -> Unit): Boolean

    /**
     * Unregisters any active heart-rate measurement callback immediately to save watch battery.
     */
    fun unregisterHeartRateCallback()
}

/**
 * Outbound transport sending encoded strength HR sample messages back to the paired Pixel phone.
 */
interface PhoneHeartRateSender {
    /**
     * Sends [payload] bytes on [path] to the paired phone identified by [nodeId].
     *
     * @param nodeId Wearable Data Layer node ID of the phone that initiated the strength lease.
     * @param path Canonical Wearable message path (`/simplyfit/strength/hr_sample`).
     * @param payload UTF-8 encoded `<bpm>:<epochMillis>` message payload.
     */
    fun sendMessage(nodeId: String, path: String, payload: ByteArray)
}

/**
 * Manages the active-session strength heart-rate streaming lease on Wear OS with an automatic
 * 45-second watchdog timeout so optical HR measurement stops cleanly if the phone disconnects.
 *
 * @property sensorGateway [WearHeartRateSensorGateway] wrapping `MeasureClient`.
 * @property phoneSender [PhoneHeartRateSender] forwarding valid BPM readings to the phone.
 * @property scope [CoroutineScope] hosting the lease expiration watchdog coroutine.
 * @property leaseTimeoutMillis Duration in milliseconds before an unrenewed lease auto-stops.
 * @property clockMillis Wall-clock epoch millisecond supplier used to timestamp samples.
 */
class StrengthHeartRateLeaseManager(
    private val sensorGateway: WearHeartRateSensorGateway,
    private val phoneSender: PhoneHeartRateSender,
    private val scope: CoroutineScope,
    private val leaseTimeoutMillis: Long = DEFAULT_LEASE_TIMEOUT_MILLIS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val _statusFlow = MutableStateFlow(WearHrStreamStatus())

    /** Observable watch streaming state surfaced in [WearCompanionActivity]. */
    val statusFlow: StateFlow<WearHrStreamStatus> = _statusFlow.asStateFlow()

    private var watchdogJob: Job? = null
    private var currentNodeId: String? = null
    private var isSensorRegistered: Boolean = false

    /**
     * Starts or renews the active strength workout HR lease for [phoneNodeId] and resets the
     * 45-second watchdog timer.
     *
     * @param phoneNodeId Wearable node identifier of the Pixel phone running an active lift.
     */
    @Synchronized
    fun onStartOrRenewLease(phoneNodeId: String) {
        if (phoneNodeId.isBlank()) return
        currentNodeId = phoneNodeId
        if (!isSensorRegistered) {
            isSensorRegistered = sensorGateway.registerHeartRateCallback(::onHeartRateSample)
        }
        val currentStatus = _statusFlow.value
        _statusFlow.value = currentStatus.copy(
            isStreaming = isSensorRegistered,
            activeNodeId = phoneNodeId,
            lastBpm = if (isSensorRegistered) currentStatus.lastBpm else null,
            lastSampleEpochMillis = if (isSensorRegistered) currentStatus.lastSampleEpochMillis else null,
        )
        scheduleWatchdog()
    }

    /**
     * Retries sensor registration immediately for an active phone lease when a prior attempt
     * failed (for example, right after the athlete grants `BODY_SENSORS` mid-workout).
     */
    @Synchronized
    fun retryActiveLeaseRegistration() {
        val activePhoneNodeId = currentNodeId ?: return
        if (!isSensorRegistered) {
            onStartOrRenewLease(activePhoneNodeId)
        }
    }

    /**
     * Immediately stops the active strength workout HR lease and unregisters optical HR sensors.
     */
    @Synchronized
    fun onStopLease() {
        watchdogJob?.cancel()
        watchdogJob = null
        currentNodeId = null
        if (isSensorRegistered) {
            isSensorRegistered = false
            sensorGateway.unregisterHeartRateCallback()
        }
        _statusFlow.value = WearHrStreamStatus(isStreaming = false)
    }

    /**
     * Handles an optical HR reading from [sensorGateway], filtering invalid values and forwarding
     * valid BPM samples to the leased phone node.
     *
     * @param bpm Measured heart rate in beats per minute.
     * @param recordedAtEpochMillis Sample timestamp in UTC epoch milliseconds.
     */
    @Synchronized
    internal fun onHeartRateSample(
        bpm: Int,
        recordedAtEpochMillis: Long = clockMillis(),
    ) {
        val targetNode = currentNodeId ?: return
        if (!isSensorRegistered || bpm !in MIN_VALID_BPM..MAX_VALID_BPM) return
        val timestamp = if (recordedAtEpochMillis > 0L) recordedAtEpochMillis else clockMillis()
        _statusFlow.value = _statusFlow.value.copy(
            isStreaming = true,
            activeNodeId = targetNode,
            lastBpm = bpm,
            lastSampleEpochMillis = timestamp,
        )
        val payload = "$bpm:$timestamp".encodeToByteArray()
        phoneSender.sendMessage(targetNode, PATH_HR_SAMPLE, payload)
    }

    /**
     * Resets the lease watchdog coroutine so optical HR automatically shuts down after
     * [leaseTimeoutMillis] without renewal from the phone.
     */
    private fun scheduleWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(leaseTimeoutMillis)
            onStopLease()
        }
    }

    /**
     * Canonical Wearable Data Layer message paths and lease safety bounds shared with `:app`.
     */
    companion object {
        /** Phone -> watch message path initiating a strength-only live HR stream. */
        const val PATH_HR_START: String = "/simplyfit/strength/hr_start"

        /** Phone -> watch periodic heartbeat message path renewing the 45-second lease. */
        const val PATH_HR_LEASE: String = "/simplyfit/strength/hr_lease"

        /** Phone -> watch message path stopping the live HR stream immediately on Finish/Discard. */
        const val PATH_HR_STOP: String = "/simplyfit/strength/hr_stop"

        /** Watch -> phone message path carrying `<bpm>:<epochMillis>` UTF-8 payloads. */
        const val PATH_HR_SAMPLE: String = "/simplyfit/strength/hr_sample"

        /** Automatic watchdog timeout (`45s`) preventing battery drain if phone disconnects. */
        const val DEFAULT_LEASE_TIMEOUT_MILLIS: Long = 45_000L

        /** Minimum physiologically plausible BPM forwarded to the phone. */
        private const val MIN_VALID_BPM: Int = 30

        /** Maximum physiologically plausible BPM forwarded to the phone. */
        private const val MAX_VALID_BPM: Int = 240
    }
}
