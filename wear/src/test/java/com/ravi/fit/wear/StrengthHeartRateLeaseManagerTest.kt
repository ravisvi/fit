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
     * Verifies failed sensor registration leaves `isStreaming == false` and sample fields null,
     * avoids spurious unregistration on stop, and recovers on subsequent lease renewal.
     */
    @Test
    fun failedRegistration_staysNotStreaming_avoidsSpuriousUnregister_andRecoversOnRenewal() = runTest {
        val sensor = FakeWearSensorGateway(shouldSucceed = false)
        val sender = RecordingPhoneSender()
        val manager = StrengthHeartRateLeaseManager(
            sensorGateway = sensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )

        manager.onStartOrRenewLease(PHONE_NODE_ID)
        assertEquals(1, sensor.registerCount)
        assertFalse(manager.statusFlow.value.isStreaming)
        assertEquals(PHONE_NODE_ID, manager.statusFlow.value.activeNodeId)
        assertNull(manager.statusFlow.value.lastBpm)
        assertNull(manager.statusFlow.value.lastSampleEpochMillis)

        // Samples arriving while unregistered are ignored safely.
        manager.onHeartRateSample(bpm = 128, recordedAtEpochMillis = SAMPLE_EPOCH_MS)
        assertTrue(sender.sentMessages.isEmpty())
        assertFalse(manager.statusFlow.value.isStreaming)

        // Subsequent 15s lease renewal retries registration once permission/sensor is ready.
        sensor.shouldSucceed = true
        manager.onStartOrRenewLease(PHONE_NODE_ID)
        assertEquals(2, sensor.registerCount)
        assertTrue(manager.statusFlow.value.isStreaming)
        assertEquals(PHONE_NODE_ID, manager.statusFlow.value.activeNodeId)

        sensor.emit(bpm = 136, timestampMillis = SAMPLE_EPOCH_MS)
        assertEquals(1, sender.sentMessages.size)
        assertEquals(136, manager.statusFlow.value.lastBpm)
        assertEquals(SAMPLE_EPOCH_MS, manager.statusFlow.value.lastSampleEpochMillis)

        // Stopping a failed lease does not call unregisterHeartRateCallback.
        val failedOnlySensor = FakeWearSensorGateway(shouldSucceed = false)
        val failedOnlyManager = StrengthHeartRateLeaseManager(
            sensorGateway = failedOnlySensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )
        failedOnlyManager.onStartOrRenewLease(PHONE_NODE_ID)
        failedOnlyManager.onStopLease()
        assertEquals(0, failedOnlySensor.unregisterCount)
        assertFalse(failedOnlyManager.statusFlow.value.isStreaming)
        assertNull(failedOnlyManager.statusFlow.value.activeNodeId)
    }

    /**
     * Verifies [StrengthHeartRateLeaseManager.retryActiveLeaseRegistration] immediately registers
     * after a mid-workout `BODY_SENSORS` permission grant and ignores calls when idle or active.
     */
    @Test
    fun retryActiveLeaseRegistration_recoversImmediatelyAfterGrant_andNoOpsOtherwise() = runTest {
        val sensor = FakeWearSensorGateway(shouldSucceed = false)
        val sender = RecordingPhoneSender()
        val manager = StrengthHeartRateLeaseManager(
            sensorGateway = sensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )

        // Idle retry without an active lease is a no-op.
        manager.retryActiveLeaseRegistration()
        assertEquals(0, sensor.registerCount)

        manager.onStartOrRenewLease(PHONE_NODE_ID)
        assertEquals(1, sensor.registerCount)
        assertFalse(manager.statusFlow.value.isStreaming)

        // Mid-workout permission grant triggers immediate retry without waiting for PATH_HR_LEASE.
        sensor.shouldSucceed = true
        manager.retryActiveLeaseRegistration()
        assertEquals(2, sensor.registerCount)
        assertTrue(manager.statusFlow.value.isStreaming)
        assertEquals(PHONE_NODE_ID, manager.statusFlow.value.activeNodeId)

        // Calling retry again while already registered is a no-op.
        manager.retryActiveLeaseRegistration()
        assertEquals(2, sensor.registerCount)

        sensor.emit(bpm = 142, timestampMillis = SAMPLE_EPOCH_MS)
        assertEquals(1, sender.sentMessages.size)
        assertEquals("142:$SAMPLE_EPOCH_MS", sender.sentMessages.single().third.decodeToString())
    }

    /**
     * Verifies the 45-second watchdog still cleans up `activeNodeId` after failed registration
     * without invoking `unregisterHeartRateCallback` and prevents post-expiry retries.
     */
    @Test
    fun failedRegistration_watchdogCleansUpActiveNodeAfterTimeout() = runTest {
        val sensor = FakeWearSensorGateway(shouldSucceed = false)
        val sender = RecordingPhoneSender()
        val manager = StrengthHeartRateLeaseManager(
            sensorGateway = sensor,
            phoneSender = sender,
            scope = backgroundScope,
            leaseTimeoutMillis = LEASE_TIMEOUT_MS,
            clockMillis = { SAMPLE_EPOCH_MS },
        )

        manager.onStartOrRenewLease(PHONE_NODE_ID)
        assertEquals(PHONE_NODE_ID, manager.statusFlow.value.activeNodeId)
        assertFalse(manager.statusFlow.value.isStreaming)

        advanceTimeBy(LEASE_TIMEOUT_MS + 1_000L)
        runCurrent()
        assertFalse(manager.statusFlow.value.isStreaming)
        assertNull(manager.statusFlow.value.activeNodeId)
        assertEquals(0, sensor.unregisterCount)

        // Expired lease is not revived by a late retry call.
        sensor.shouldSucceed = true
        manager.retryActiveLeaseRegistration()
        assertEquals(1, sensor.registerCount)
        assertFalse(manager.statusFlow.value.isStreaming)
    }

    /**
     * In-memory [WearHeartRateSensorGateway] stub for deterministic lease testing.
     *
     * @property shouldSucceed Whether `registerHeartRateCallback` simulates successful sensor registration.
     */
    private class FakeWearSensorGateway(
        var shouldSucceed: Boolean = true,
    ) : WearHeartRateSensorGateway {
        /** Number of times `registerHeartRateCallback` was invoked. */
        var registerCount: Int = 0

        /** Number of times `unregisterHeartRateCallback` was invoked. */
        var unregisterCount: Int = 0

        private var callback: ((Int, Long) -> Unit)? = null

        override fun registerHeartRateCallback(onHeartRateSample: (Int, Long) -> Unit): Boolean {
            registerCount += 1
            if (!shouldSucceed) return false
            callback = onHeartRateSample
            return true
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
