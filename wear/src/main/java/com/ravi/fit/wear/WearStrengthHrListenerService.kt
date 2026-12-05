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
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.ravi.fit.wear.data.WearCompanionRepository
import com.ravi.fit.wear.model.WearCompanionCodec
import com.ravi.fit.wear.model.WearCompanionPaths
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process-scoped holder bridging [WearStrengthHrListenerService] and [WearCompanionActivity] to a
 * single [StrengthHeartRateLeaseManager] backed by Wear Health Services `MeasureClient`.
 */
object WearHrRuntime {
    private val runtimeScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var cachedManager: StrengthHeartRateLeaseManager? = null

    private var statusBridgeJob: Job? = null

    /**
     * Returns the process-wide [StrengthHeartRateLeaseManager], initializing the `MeasureClient`
     * sensor gateway and Play Services Wearable sender lazily on first access and bridging live
     * HR updates directly into [WearCompanionRepository].
     *
     * @param context Android [Context] used to resolve Health Services and Wearable clients.
     */
    fun obtainManager(context: Context): StrengthHeartRateLeaseManager {
        val appContext = context.applicationContext ?: context
        return cachedManager ?: synchronized(this) {
            cachedManager ?: StrengthHeartRateLeaseManager(
                sensorGateway = HealthServicesMeasureGateway(appContext),
                phoneSender = WearablePhoneHeartRateSender(appContext),
                scope = runtimeScope,
            ).also { created ->
                cachedManager = created
                statusBridgeJob?.cancel()
                statusBridgeJob = bridgeStatusToRepository(
                    manager = created,
                    repository = WearCompanionRepository.getInstance(appContext),
                    hasPermissionCheck = { hasBodySensorsPermission(appContext) },
                )
            }
        }
    }

    /**
     * Forwards live [StrengthHeartRateLeaseManager.statusFlow] readings into [repository] so
     * Tile heart rate and active calories stay fresh even when [WearCompanionActivity] is closed.
     *
     * @param manager Process-wide [StrengthHeartRateLeaseManager] emitting `MeasureClient` samples.
     * @param repository Shared [WearCompanionRepository] storing watch HR and calories.
     * @param hasPermissionCheck Callback checking whether `BODY_SENSORS` permission is granted.
     * @param scope [CoroutineScope] hosting the status collector.
     */
    internal fun bridgeStatusToRepository(
        manager: StrengthHeartRateLeaseManager,
        repository: WearCompanionRepository,
        hasPermissionCheck: () -> Boolean,
        scope: CoroutineScope = runtimeScope,
    ): Job = scope.launch {
        manager.statusFlow.collect { status ->
            repository.updateHeartRate(
                heartRateBpm = status.lastBpm,
                hasPermission = hasPermissionCheck(),
            )
        }
    }

    /**
     * Returns whether `BODY_SENSORS` permission is currently granted to [context].
     *
     * @param context Android [Context] evaluated for `BODY_SENSORS`.
     */
    internal fun hasBodySensorsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BODY_SENSORS) ==
            PackageManager.PERMISSION_GRANTED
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
     * Routes incoming `/simplyfit/strength/hr_*` messages to [StrengthHeartRateLeaseManager] and
     * rest-timer / snapshot messages to [WearCompanionRepository].
     *
     * @param messageEvent Incoming Wearable Data Layer [MessageEvent] from the paired phone.
     */
    override fun onMessageReceived(messageEvent: MessageEvent) {
        val manager = WearHrRuntime.obtainManager(applicationContext)
        val companionRepo = WearCompanionRepository.getInstance(applicationContext)
        when (messageEvent.path) {
            StrengthHeartRateLeaseManager.PATH_HR_START,
            StrengthHeartRateLeaseManager.PATH_HR_LEASE,
            -> manager.onStartOrRenewLease(messageEvent.sourceNodeId)
            StrengthHeartRateLeaseManager.PATH_HR_STOP -> manager.onStopLease()
            WearCompanionPaths.SNAPSHOT_PATH -> {
                companionRepo.applyPhoneSnapshotJson(messageEvent.data.toString(Charsets.UTF_8))
            }
            WearCompanionPaths.TIMER_BUZZ_PATH -> {
                val buzz = WearCompanionCodec.decodeTimerBuzz(messageEvent.data)
                companionRepo.handlePhoneTimerBuzz(isTimerStillRunning = buzz.isTimerStillRunning)
            }
        }
        manager.statusFlow.value.lastBpm?.let { bpm ->
            companionRepo.updateHeartRate(
                heartRateBpm = bpm,
                hasPermission = WearHrRuntime.hasBodySensorsPermission(applicationContext),
            )
        }
    }

    /**
     * Reconciles persisted `DataClient` snapshots whenever the watch reconnects or wakes up.
     *
     * @param dataEvents Buffer of changed Wear Data Layer items.
     */
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val companionRepo = WearCompanionRepository.getInstance(applicationContext)
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            if (event.dataItem.uri.path != WearCompanionPaths.SNAPSHOT_PATH) return@forEach
            val json = DataMapItem.fromDataItem(event.dataItem)
                .dataMap
                .getString(KEY_SNAPSHOT_JSON)
                ?: return@forEach
            companionRepo.applyPhoneSnapshotJson(json)
        }
    }

    /** DataMap key constants matching `:app`'s `PlayServicesWearCompanionGateway`. */
    companion object {
        private const val KEY_SNAPSHOT_JSON = "snapshot_json"
    }
}
