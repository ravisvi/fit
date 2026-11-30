package com.ravi.fit.data.strength

import android.content.Context
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.ravi.fit.domain.strength.LiveHeartRateSample
import com.ravi.fit.domain.strength.StrengthHeartRateProtocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Strength-only live Heart Rate source receiving samples from the `:wear` companion over Play
 * Services Wearable `MessageClient`. Strictly scoped to active Strength / Timed-Circuit sessions
 * and never invoked during running workouts.
 */
interface StrengthHeartRateSource {
    /** Hot stream of incoming [LiveHeartRateSample] readings while a strength lease is active. */
    val samplesFlow: Flow<LiveHeartRateSample>

    /**
     * Registers message reception and sends `/simplyfit/strength/hr_start` to connected watch nodes.
     *
     * @param sessionId Active strength workout session identifier.
     */
    suspend fun startStrengthSessionLease(sessionId: String)

    /**
     * Sends `/simplyfit/strength/hr_lease` heartbeat so the watch's 45s watchdog stays armed.
     *
     * @param sessionId Active strength workout session identifier.
     */
    suspend fun renewStrengthSessionLease(sessionId: String)

    /**
     * Sends `/simplyfit/strength/hr_stop` and unregisters the phone message listener immediately.
     *
     * @param sessionId Strength workout session identifier that ended or was discarded.
     */
    suspend fun stopStrengthSessionLease(sessionId: String)
}

/**
 * Safe no-op [StrengthHeartRateSource] used in unit tests and environments without Wearable pairing.
 */
object NoOpStrengthHeartRateSource : StrengthHeartRateSource {
    override val samplesFlow: Flow<LiveHeartRateSample> = emptyFlow()
    override suspend fun startStrengthSessionLease(sessionId: String) = Unit
    override suspend fun renewStrengthSessionLease(sessionId: String) = Unit
    override suspend fun stopStrengthSessionLease(sessionId: String) = Unit
}

/**
 * Production Play Services Wearable `MessageClient` adapter implementing [StrengthHeartRateSource].
 * Registers its `OnMessageReceivedListener` strictly between [startStrengthSessionLease] and
 * [stopStrengthSessionLease] and swallows missing-GMS/disconnected-watch errors gracefully.
 *
 * @property context Android [Context] resolving Wearable `MessageClient` and `NodeClient`.
 */
class WearableStrengthHeartRateSource(
    private val context: Context,
) : StrengthHeartRateSource {

    private val appContext: Context = context.applicationContext ?: context
    private val _samplesFlow = MutableSharedFlow<LiveHeartRateSample>(extraBufferCapacity = SAMPLE_BUFFER_CAPACITY)
    private var isListenerRegistered: Boolean = false

    private val messageListener = MessageClient.OnMessageReceivedListener { event: MessageEvent ->
        if (event.path != StrengthHeartRateProtocol.PATH_HR_SAMPLE) return@OnMessageReceivedListener
        val sample = StrengthHeartRateProtocol.decodeSample(event.data) ?: return@OnMessageReceivedListener
        _samplesFlow.tryEmit(sample)
    }

    /** Stream of decoded [LiveHeartRateSample] readings received from the paired watch. */
    override val samplesFlow: Flow<LiveHeartRateSample> = _samplesFlow.asSharedFlow()

    /**
     * Registers [messageListener] with Play Services Wearable and broadcasts `PATH_HR_START`.
     *
     * @param sessionId Active strength session ID included as the lease payload.
     */
    override suspend fun startStrengthSessionLease(sessionId: String) {
        synchronized(this) {
            if (!isListenerRegistered) {
                runCatching {
                    Wearable.getMessageClient(appContext).addListener(messageListener)
                    isListenerRegistered = true
                }
            }
        }
        sendToConnectedNodes(StrengthHeartRateProtocol.PATH_HR_START, sessionId)
    }

    /**
     * Broadcasts `PATH_HR_LEASE` to connected watch nodes to keep the 45-second watch lease alive.
     *
     * @param sessionId Active strength session ID included as the heartbeat payload.
     */
    override suspend fun renewStrengthSessionLease(sessionId: String) {
        sendToConnectedNodes(StrengthHeartRateProtocol.PATH_HR_LEASE, sessionId)
    }

    /**
     * Broadcasts `PATH_HR_STOP` and removes [messageListener] so zero background overhead remains.
     *
     * @param sessionId Ended or discarded strength session ID.
     */
    override suspend fun stopStrengthSessionLease(sessionId: String) {
        sendToConnectedNodes(StrengthHeartRateProtocol.PATH_HR_STOP, sessionId)
        synchronized(this) {
            if (isListenerRegistered) {
                runCatching {
                    Wearable.getMessageClient(appContext).removeListener(messageListener)
                }
                isListenerRegistered = false
            }
        }
    }

    /**
     * Dispatches [path] with UTF-8 [sessionId] payload to all currently connected Wearable nodes.
     *
     * @param path Canonical `/simplyfit/strength/hr_*` Wearable message path.
     * @param sessionId Strength session identifier encoded as UTF-8 bytes.
     */
    private fun sendToConnectedNodes(path: String, sessionId: String) {
        runCatching {
            val payload = sessionId.encodeToByteArray()
            val messageClient = Wearable.getMessageClient(appContext)
            Wearable.getNodeClient(appContext)
                .connectedNodes
                .addOnSuccessListener { nodes ->
                    nodes.forEach { node ->
                        messageClient.sendMessage(node.id, path, payload)
                    }
                }
        }
    }

    /**
     * Buffer sizing constants for [WearableStrengthHeartRateSource].
     */
    companion object {
        private const val SAMPLE_BUFFER_CAPACITY: Int = 32
    }
}
