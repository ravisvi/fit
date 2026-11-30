package com.ravi.fit.wear

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [StrengthHeartRateLeaseManager] verifying active-session lease registration,
 * sample encoding/filtering, explicit stop cleanup, and 45-second watchdog battery protection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StrengthHeartRateLeaseManagerTest {

    /**
     * Verifies starting a lease registers `MeasureClient` once, forwards valid BPM readings to the
     * phone node, ignores out-of-range readings, and unregisters cleanly on stop.
     */
    @Test
    fun leaseLifecycle_registersOnceForwardsValidSamplesAndUnregistersOnStop() = runTest {
        val sensor = FakeWearSensorGateway()
        val sender = RecordingPhoneSender()
        val manager = StrengthHeartRateLeaseManager(
            sensorGateway = sensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )

        manager.onStartOrRenewLease(PHONE_NODE_ID)
        manager.onStartOrRenewLease(PHONE_NODE_ID)
        assertEquals(1, sensor.registerCount)
        assertTrue(manager.statusFlow.value.isStreaming)

        // Out-of-range BPMs are ignored safely.
        sensor.emit(bpm = 0, timestampMillis = SAMPLE_EPOCH_MS)
        sensor.emit(bpm = 300, timestampMillis = SAMPLE_EPOCH_MS)
        assertTrue(sender.sentMessages.isEmpty())

        // Valid BPM is forwarded over /simplyfit/strength/hr_sample.
        sensor.emit(bpm = 132, timestampMillis = SAMPLE_EPOCH_MS)
        assertEquals(1, sender.sentMessages.size)
        val (nodeId, path, payload) = sender.sentMessages.single()
        assertEquals(PHONE_NODE_ID, nodeId)
        assertEquals(StrengthHeartRateLeaseManager.PATH_HR_SAMPLE, path)
        assertEquals("132:$SAMPLE_EPOCH_MS", payload.decodeToString())
        assertEquals(132, manager.statusFlow.value.lastBpm)

        manager.onStopLease()
        assertEquals(1, sensor.unregisterCount)
        assertFalse(manager.statusFlow.value.isStreaming)
        assertNull(manager.statusFlow.value.lastBpm)
    }

    /**
     * Verifies renewing the lease extends the watchdog deadline and letting 45s elapse without
     * renewal automatically unregisters `MeasureClient` to prevent watch battery drain.
     */
    @Test
    fun leaseWatchdog_renewsOnHeartbeatAndAutoStopsAfterTimeout() = runTest {
        val sensor = FakeWearSensorGateway()
        val sender = RecordingPhoneSender()
        val manager = StrengthHeartRateLeaseManager(
            sensorGateway = sensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )

        manager.onStartOrRenewLease(PHONE_NODE_ID)
        advanceTimeBy(30_000L)
        runCurrent()
        assertTrue(manager.statusFlow.value.isStreaming)

        // Renew at 30s -> should remain streaming at 60s total (30s after renewal).
        manager.onStartOrRenewLease(PHONE_NODE_ID)
        advanceTimeBy(30_000L)
        runCurrent()
        assertTrue(manager.statusFlow.value.isStreaming)
        assertEquals(0, sensor.unregisterCount)

        // Let the remaining 15s + margin elapse -> watchdog auto-stops optical HR.
        advanceTimeBy(16_000L)
        runCurrent()
        assertFalse(manager.statusFlow.value.isStreaming)
        assertEquals(1, sensor.unregisterCount)
    }

    /**
     * In-memory [WearHeartRateSensorGateway] stub for deterministic lease testing.
     */
    private class FakeWearSensorGateway : WearHeartRateSensorGateway {
        /** Number of times `registerHeartRateCallback` was invoked. */
        var registerCount: Int = 0

        /** Number of times `unregisterHeartRateCallback` was invoked. */
        var unregisterCount: Int = 0

        private var callback: ((Int, Long) -> Unit)? = null

        override fun registerHeartRateCallback(onHeartRateSample: (Int, Long) -> Unit) {
            registerCount += 1
            callback = onHeartRateSample
        }

        override fun unregisterHeartRateCallback() {
            unregisterCount += 1
            callback = null
        }

        /**
         * Delivers a synthetic HR sample to the currently registered callback, if any.
         *
         * @param bpm Heart rate value in beats per minute.
         * @param timestampMillis Sample UTC epoch milliseconds.
         */
        fun emit(bpm: Int, timestampMillis: Long) {
            callback?.invoke(bpm, timestampMillis)
        }
    }

    /**
     * Recording [PhoneHeartRateSender] capturing all outbound Wearable payloads.
     */
    private class RecordingPhoneSender : PhoneHeartRateSender {
        /** Captured `(nodeId, path, payload)` messages in send order. */
        val sentMessages: MutableList<Triple<String, String, ByteArray>> = mutableListOf()

        override fun sendMessage(nodeId: String, path: String, payload: ByteArray) {
            sentMessages.add(Triple(nodeId, path, payload))
        }
    }

    companion object {
        private const val PHONE_NODE_ID: String = "pixel-phone-node-1"
        private const val LEASE_TIMEOUT_MS: Long = 45_000L
        private const val SAMPLE_EPOCH_MS: Long = 1_760_000_000_000L
    }
}
