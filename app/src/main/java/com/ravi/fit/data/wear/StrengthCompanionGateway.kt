package com.ravi.fit.data.wear

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Bridge publishing active Strength workout and rest-timer snapshots to the optional `:wear`
 * companion and receiving wrist timer control actions back while a session is active.
 */
interface StrengthCompanionGateway {
    /**
     * Streams watch-initiated [WatchTimerActionPayload] commands (`ADD_15S`, `SKIP`, `START_TIMER`).
     */
    fun observeWatchActions(): Flow<WatchTimerActionPayload>

    /**
     * Pushes the latest [StrengthCompanionSnapshot] to any paired Wear OS companion device.
     *
     * @param snapshot Current phone Strength workout and countdown snapshot.
     */
    suspend fun publishSnapshot(snapshot: StrengthCompanionSnapshot)

    /**
     * Sends a one-shot haptic timer-completion buzz trigger to paired Wear OS companion devices.
     *
     * @param label Short label identifying the completed timer phase.
     * @param isTimerStillRunning `true` when a follow-on countdown phase is already active (e.g., circuit).
     */
    suspend fun sendTimerBuzz(
        label: String,
        isTimerStillRunning: Boolean = false,
    )
}

/**
 * Default no-op [StrengthCompanionGateway] used in unit tests and environments without Wear OS.
 */
object NoOpStrengthCompanionGateway : StrengthCompanionGateway {
    override fun observeWatchActions(): Flow<WatchTimerActionPayload> = emptyFlow()

    override suspend fun publishSnapshot(snapshot: StrengthCompanionSnapshot) = Unit

    override suspend fun sendTimerBuzz(
        label: String,
        isTimerStillRunning: Boolean,
    ) = Unit
}

/**
 * Production [StrengthCompanionGateway] backed by Google Play Services Wearable `DataClient`,
 * `MessageClient`, and `NodeClient`. Silently ignores missing Play Services or disconnected watches.
 *
 * @property context Android [Context] used to resolve Wearable API clients.
 */
class PlayServicesWearCompanionGateway(
    private val context: Context,
) : StrengthCompanionGateway {

    private val appContext: Context = context.applicationContext ?: context

    /**
     * Registers a `MessageClient.OnMessageReceivedListener` for [StrengthCompanionPaths.TIMER_ACTION_PATH]
     * only while collected, unregistering immediately when cancelled or when the workout ends.
     */
    override fun observeWatchActions(): Flow<WatchTimerActionPayload> = callbackFlow {
        val messageClient = runCatching { Wearable.getMessageClient(appContext) }.getOrNull()
        if (messageClient == null) {
            close()
            return@callbackFlow
        }
        val listener = MessageClient.OnMessageReceivedListener { event ->
            if (event.path != StrengthCompanionPaths.TIMER_ACTION_PATH) return@OnMessageReceivedListener
            StrengthCompanionCodec.decodeWatchAction(event.data)?.let { payload ->
                trySend(payload)
            }
        }
        messageClient.addListener(listener)
        awaitClose {
            runCatching { messageClient.removeListener(listener) }
        }
    }

    /**
     * Updates the persisted Wear `DataItem` snapshot and broadcasts an immediate `MessageClient`
     * snapshot to connected watch nodes for low-latency countdown synchronization.
     *
     * @param snapshot Latest phone workout and rest-timer state.
     */
    override suspend fun publishSnapshot(snapshot: StrengthCompanionSnapshot) {
        val json = StrengthCompanionCodec.encodeSnapshotJson(snapshot)
        runCatching {
            val dataClient = Wearable.getDataClient(appContext)
            val request = PutDataMapRequest.create(StrengthCompanionPaths.SNAPSHOT_PATH).apply {
                dataMap.putString(KEY_SNAPSHOT_JSON, json)
                dataMap.putLong(KEY_UPDATED_AT, snapshot.updatedAtEpochMillis)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request).awaitBestEffort()
        }
        sendMessageToConnectedNodes(
            path = StrengthCompanionPaths.SNAPSHOT_PATH,
            payload = json.toByteArray(Charsets.UTF_8),
        )
    }

    /**
     * Dispatches a wrist haptic buzz message over `MessageClient` to connected watch nodes.
     *
     * @param label Completed timer label included in the buzz payload.
     * @param isTimerStillRunning `true` when a follow-on phase countdown remains active.
     */
    override suspend fun sendTimerBuzz(
        label: String,
        isTimerStillRunning: Boolean,
    ) {
        sendMessageToConnectedNodes(
            path = StrengthCompanionPaths.TIMER_BUZZ_PATH,
            payload = StrengthCompanionCodec.encodeTimerBuzz(
                label = label,
                isTimerStillRunning = isTimerStillRunning,
            ),
        )
    }

    /**
     * Sends [payload] along [path] to every currently connected Wear node, swallowing errors safely.
     *
     * @param path Wearable message path.
     * @param payload UTF-8 JSON payload bytes.
     */
    private suspend fun sendMessageToConnectedNodes(
        path: String,
        payload: ByteArray,
    ) {
        runCatching {
            val nodes = Wearable.getNodeClient(appContext).connectedNodes.awaitBestEffort() ?: return
            val messageClient = Wearable.getMessageClient(appContext)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, path, payload).awaitBestEffort()
            }
        }
    }

    /**
     * Awaits a GMS [Task] without throwing on unavailable Play Services or disconnected devices.
     *
     * @return Task result when successful, or `null` on failure or cancellation.
     */
    private suspend fun <T> Task<T>.awaitBestEffort(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener {
            if (cont.isActive) cont.resume(null)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.resume(null)
        }
    }

    /** DataMap key constants shared with `:wear` Data Layer listeners. */
    companion object {
        internal const val KEY_SNAPSHOT_JSON: String = "snapshot_json"
        internal const val KEY_UPDATED_AT: String = "updated_at"
    }
}
