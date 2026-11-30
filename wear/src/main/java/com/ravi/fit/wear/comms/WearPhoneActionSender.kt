package com.ravi.fit.wear.comms

import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.ravi.fit.wear.model.WatchTimerAction
import com.ravi.fit.wear.model.WearCompanionCodec
import com.ravi.fit.wear.model.WearCompanionPaths

/**
 * Dispatches watch-initiated timer commands (`+15s`, `Skip`, `Start Timer`) back to `:app`.
 */
interface WearPhoneActionSender {
    /**
     * Sends [action] with optional [seconds] parameter to connected phone nodes.
     *
     * @param action [WatchTimerAction] command to invoke on `:app`.
     * @param seconds Positive second delta or timer duration.
     */
    fun sendTimerAction(
        action: WatchTimerAction,
        seconds: Int = DEFAULT_ACTION_SECONDS,
    )

    /** Default action duration constant for [WearPhoneActionSender]. */
    companion object {
        /** Default `+15s` extension applied by wrist timer adjustments. */
        const val DEFAULT_ACTION_SECONDS: Int = 15
    }
}

/**
 * No-op [WearPhoneActionSender] for standalone unit tests.
 */
object NoOpWearPhoneActionSender : WearPhoneActionSender {
    override fun sendTimerAction(action: WatchTimerAction, seconds: Int) = Unit
}

/**
 * Production [WearPhoneActionSender] transmitting commands over Google Play Services `MessageClient`.
 *
 * @property context Android [Context] resolving Wearable API clients.
 */
class PlayServicesWearPhoneActionSender(
    private val context: Context,
) : WearPhoneActionSender {

    private val appContext: Context = context.applicationContext ?: context

    /**
     * Broadcasts [action] to all currently connected phone nodes, swallowing missing Play Services errors.
     *
     * @param action [WatchTimerAction] command to invoke on `:app`.
     * @param seconds Positive second delta or timer duration.
     */
    override fun sendTimerAction(
        action: WatchTimerAction,
        seconds: Int,
    ) {
        val payload = WearCompanionCodec.encodeWatchAction(action = action, seconds = seconds)
        runCatching {
            val messageClient = Wearable.getMessageClient(appContext)
            Wearable.getNodeClient(appContext).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { node ->
                    messageClient.sendMessage(node.id, WearCompanionPaths.TIMER_ACTION_PATH, payload)
                }
            }
        }
    }
}
