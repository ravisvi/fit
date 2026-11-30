package com.ravi.fit.wear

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
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-scoped holder bridging [WearStrengthHrListenerService] and [WearCompanionActivity] to a
 * single [StrengthHeartRateLeaseManager] backed by Wear Health Services `MeasureClient`.
 */
object WearHrRuntime {
    private val runtimeScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var cachedManager: StrengthHeartRateLeaseManager? = null

    /**
     * Returns the process-wide [StrengthHeartRateLeaseManager], initializing the `MeasureClient`
     * sensor gateway and Play Services Wearable sender lazily on first access.
     *
     * @param context Android [Context] used to resolve Health Services and Wearable clients.
     */
    fun obtainManager(context: Context): StrengthHeartRateLeaseManager {
        return cachedManager ?: synchronized(this) {
            cachedManager ?: StrengthHeartRateLeaseManager(
                sensorGateway = HealthServicesMeasureGateway(context.applicationContext ?: context),
                phoneSender = WearablePhoneHeartRateSender(context.applicationContext ?: context),
                scope = runtimeScope,
            ).also { created ->
                cachedManager = created
            }
        }
    }
}

/**
 * Production [WearHeartRateSensorGateway] subscribing strictly to Wear Health Services
 * `MeasureClient` (`DataType.HEART_RATE_BPM`) whenever `BODY_SENSORS` permission is granted.
 *
 * @property context Application [Context] used to check `BODY_SENSORS` and obtain `MeasureClient`.
 */
private class HealthServicesMeasureGateway(
    private val context: Context,
) : WearHeartRateSensorGateway {

    private var activeCallback: MeasureCallback? = null

    /**
     * Registers [MeasureCallback] on `DataType.HEART_RATE_BPM` when `BODY_SENSORS` is granted.
     *
     * @param onHeartRateSample Callback delivering `(bpm, epochMillis)` readings to the lease manager.
     * @return `true` if a `MeasureCallback` is registered, or `false` if permission is missing or registration failed.
     */
    override fun registerHeartRateCallback(onHeartRateSample: (Int, Long) -> Unit): Boolean {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.BODY_SENSORS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return false
        if (activeCallback != null) return true
        return runCatching {
            val measureClient = HealthServices.getClient(context).measureClient
            val callback = object : MeasureCallback {
                override fun onAvailabilityChanged(
                    dataType: DeltaDataType<*, *>,
                    availability: Availability,
                ) = Unit

                override fun onDataReceived(data: DataPointContainer) {
                    val bpmDouble = data.getData(DataType.HEART_RATE_BPM).lastOrNull()?.value ?: return
                    val bpmInt = bpmDouble.roundToInt()
                    onHeartRateSample(bpmInt, System.currentTimeMillis())
                }
            }
            measureClient.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
            activeCallback = callback
            true
        }.getOrDefault(false)
    }

    /**
     * Unregisters the active [MeasureCallback] asynchronously via `MeasureClient`.
     */
    override fun unregisterHeartRateCallback() {
        val callback = activeCallback ?: return
        activeCallback = null
        runCatching {
            HealthServices.getClient(context)
                .measureClient
                .unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback)
        }
    }
}

/**
 * Production [PhoneHeartRateSender] forwarding BPM samples over Play Services Wearable `MessageClient`.
 *
 * @property context Application [Context] resolving [Wearable.getMessageClient].
 */
private class WearablePhoneHeartRateSender(
    private val context: Context,
) : PhoneHeartRateSender {

    /**
     * Sends [payload] on [path] to [nodeId], ignoring transient transport failures safely.
     *
     * @param nodeId Paired Pixel phone Wearable node ID.
     * @param path Canonical Wearable message path (`/simplyfit/strength/hr_sample`).
     * @param payload UTF-8 encoded `<bpm>:<epochMillis>` sample payload.
     */
    override fun sendMessage(nodeId: String, path: String, payload: ByteArray) {
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, path, payload)
        }
    }
}

/**
 * Background [WearableListenerService] receiving strength-only HR start/lease/stop commands from
 * `:app` on the Pixel phone. Never handles or interferes with running workouts.
 */
class WearStrengthHrListenerService : WearableListenerService() {

    /**
     * Routes incoming `/simplyfit/strength/hr_*` messages to [StrengthHeartRateLeaseManager].
     *
     * @param messageEvent Incoming Wearable Data Layer [MessageEvent] from the paired phone.
     */
    override fun onMessageReceived(messageEvent: MessageEvent) {
        val manager = WearHrRuntime.obtainManager(applicationContext)
        when (messageEvent.path) {
            StrengthHeartRateLeaseManager.PATH_HR_START,
            StrengthHeartRateLeaseManager.PATH_HR_LEASE,
            -> manager.onStartOrRenewLease(messageEvent.sourceNodeId)
            StrengthHeartRateLeaseManager.PATH_HR_STOP -> manager.onStopLease()
        }
    }
}
