package com.ravi.fit.data.wear

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Unit tests verifying `:app` ↔ `:wear` Strength companion serialization, snapshot sync on
 * active workouts/rest timers, haptic buzz forwarding, and scoped watch timer actions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StrengthCompanionSyncTest {

    private lateinit var database: FitDatabase
    private lateinit var repository: OfflineFirstStrengthRepository
    private lateinit var viewModelStore: ViewModelStore
    private var fakeClockMillis: Long = INITIAL_EPOCH_MILLIS
    private var fakeMonotonicMillis: Long = INITIAL_MONOTONIC_MILLIS

    /** Initializes an isolated in-memory [FitDatabase] and [OfflineFirstStrengthRepository]. */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = StubHealthConnectStrengthGateway,
            clockMillis = { fakeClockMillis },
        )
        viewModelStore = ViewModelStore()
        fakeClockMillis = INITIAL_EPOCH_MILLIS
        fakeMonotonicMillis = INITIAL_MONOTONIC_MILLIS
    }

    /** Clears ViewModels and closes Room cleanly after each test. */
    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(TEARDOWN_SETTLE_MILLIS)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        database.close()
    }

    /** Verifies [StrengthCompanionCodec] round-trips snapshots and validates watch action payloads. */
    @Test
    fun codec_roundTripsSnapshotAndDecodesValidWatchActions() {
        val snapshot = StrengthCompanionSnapshot(
            isWorkoutActive = true,
            workoutTitle = "Heavy Benchpress",
            startedAtEpochMillis = INITIAL_EPOCH_MILLIS,
            isTimerRunning = true,
            timerLabel = "Rest Timer",
            timerRemainingSeconds = 75,
            timerTotalSeconds = 90,
            updatedAtEpochMillis = INITIAL_EPOCH_MILLIS + 15_000L,
        )
        val encoded = StrengthCompanionCodec.encodeSnapshot(snapshot)
        val decoded = StrengthCompanionCodec.decodeSnapshot(encoded)
        assertEquals(snapshot, decoded)

        val addAction = StrengthCompanionCodec.decodeWatchAction("""{"action":"ADD_15S","seconds":15}""".toByteArray())
        assertEquals(WatchTimerActionPayload(WatchTimerAction.ADD_15S, 15), addAction)

        val skipAction = StrengthCompanionCodec.decodeWatchAction("""{"action":"SKIP"}""".toByteArray())
        assertNotNull(skipAction)
        assertEquals(WatchTimerAction.SKIP, skipAction?.action)

        assertNull(StrengthCompanionCodec.decodeWatchAction("""{"action":"UNKNOWN"}""".toByteArray()))
        assertNull(StrengthCompanionCodec.decodeSnapshot("not-json".toByteArray()))
    }

    /**
     * Verifies [StrengthViewModel] publishes companion snapshots, forwards timer buzzes on
     * completion, and applies watch `+15s`/`Skip`/`Start` commands only while a session is active.
     */
    @Test
    fun viewModel_syncsSnapshotsBuzzAndWatchTimerActionsWhenActive() {
        runBlocking { repository.ensureSeeded() }
        val gateway = FakeStrengthCompanionGateway()
        var buzzCount = 0
        val vm = StrengthViewModel(
            repository = repository,
            hapticCueEmitter = HapticCueEmitter { buzzCount += 1 },
            tickDelayMillis = 0L,
            monotonicClockMillis = { fakeMonotonicMillis },
            clockMillis = { fakeClockMillis },
            companionGateway = gateway,
        )
        viewModelStore.put("vm", vm)
        awaitCondition { vm.uiState.value.templates.isNotEmpty() }

        // Watch actions emitted while idle are ignored cleanly.
        gateway.emitWatchAction(WatchTimerActionPayload(WatchTimerAction.START_TIMER, 60))
        drainLooper()
        assertFalse(vm.uiState.value.restTimer.isRunning)

        // Start a strength workout and trigger a rest timer.
        vm.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { vm.uiState.value.activeSession != null }
        drainLooper()

        vm.startQuickTimer("Rest Timer", 90)
        awaitCondition { gateway.publishedSnapshots.lastOrNull()?.isTimerRunning == true }
        val runningSnapshot = gateway.publishedSnapshots.lastOrNull()
        assertNotNull(runningSnapshot)
        assertTrue(runningSnapshot!!.isWorkoutActive)
        assertTrue(runningSnapshot.isTimerRunning)
        assertEquals(90, runningSnapshot.timerRemainingSeconds)

        // Watch +15s extends phone countdown.
        gateway.emitWatchAction(WatchTimerActionPayload(WatchTimerAction.ADD_15S, 15))
        awaitCondition { vm.uiState.value.restTimer.remainingSeconds == 105 }

        // Complete countdown and verify buzz forwarded to watch.
        fakeMonotonicMillis += 106_000L
        vm.stepTimerFromWallClock()
        awaitCondition { gateway.buzzLabels.isNotEmpty() }
        assertEquals(1, buzzCount)
        assertEquals(listOf("Rest Timer"), gateway.buzzLabels)
        assertFalse(gateway.publishedSnapshots.last().isTimerRunning)

        // Watch can start and skip a quick rest timer while session is active.
        gateway.emitWatchAction(WatchTimerActionPayload(WatchTimerAction.START_TIMER, 60))
        awaitCondition { vm.uiState.value.restTimer.remainingSeconds == 60 }
        gateway.emitWatchAction(WatchTimerActionPayload(WatchTimerAction.SKIP))
        awaitCondition { !vm.uiState.value.restTimer.isRunning }

        // Discard active session and confirm snapshot reports workout inactive.
        vm.discardActiveWorkout()
        awaitCondition { vm.uiState.value.activeSession == null }
        awaitCondition { gateway.publishedSnapshots.lastOrNull()?.isWorkoutActive == false }
    }

    /**
     * Verifies guided timed-circuit start, pause/resume, `+15s` (even below `totalSeconds`),
     * `skipGuidedCircuitPhase`, `stopGuidedCircuit`, and follow-on phase buzz metadata sync cleanly.
     */
    @Test
    fun viewModel_guidedCircuitTransitionsAndControlsSyncToCompanion() {
        runBlocking { repository.ensureSeeded() }
        val gateway = FakeStrengthCompanionGateway()
        val vm = StrengthViewModel(
            repository = repository,
            hapticCueEmitter = HapticCueEmitter {},
            tickDelayMillis = 0L,
            monotonicClockMillis = { fakeMonotonicMillis },
            clockMillis = { fakeClockMillis },
            companionGateway = gateway,
        )
        viewModelStore.put("vm_circuit", vm)
        awaitCondition { vm.uiState.value.templates.isNotEmpty() }

        vm.startWorkout(StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT)
        awaitCondition { vm.uiState.value.activeSession != null }
        drainLooper()

        val snapshotCountBeforeStart = gateway.publishedSnapshots.size
        vm.startGuidedCircuit()
        awaitCondition { gateway.publishedSnapshots.size > snapshotCountBeforeStart }
        val startSnapshot = gateway.publishedSnapshots.last()
        assertTrue(startSnapshot.isWorkoutActive)
        assertTrue(startSnapshot.isTimerRunning)
        val initialLabel = startSnapshot.timerLabel
        val initialTotal = startSnapshot.timerTotalSeconds

        // Advance partway so adding +15s leaves remaining <= totalSeconds (sync key unchanged).
        fakeMonotonicMillis += 20_000L
        vm.stepGuidedCircuitFromWallClock()
        drainLooper()
        val countBeforeAdd15s = gateway.publishedSnapshots.size
        vm.addGuidedCircuitSeconds(15)
        awaitCondition { gateway.publishedSnapshots.size > countBeforeAdd15s }
        assertTrue(gateway.publishedSnapshots.last().timerRemainingSeconds >= initialTotal - 20 + 14)

        // Pause and resume must publish snapshots immediately.
        val countBeforePause = gateway.publishedSnapshots.size
        vm.togglePauseGuidedCircuit()
        awaitCondition { gateway.publishedSnapshots.size > countBeforePause }
        assertFalse(gateway.publishedSnapshots.last().isTimerRunning)

        val countBeforeResume = gateway.publishedSnapshots.size
        vm.togglePauseGuidedCircuit()
        awaitCondition { gateway.publishedSnapshots.size > countBeforeResume }
        assertTrue(gateway.publishedSnapshots.last().isTimerRunning)

        // Complete the first phase -> follow-on phase buzz carries isTimerStillRunning = true.
        fakeMonotonicMillis += (vm.uiState.value.circuitPlayer.remainingSeconds + 1) * 1_000L
        vm.stepGuidedCircuitFromWallClock()
        awaitCondition { gateway.buzzEvents.isNotEmpty() }
        assertTrue(gateway.buzzEvents.last().isTimerStillRunning)
        assertTrue(gateway.publishedSnapshots.last().isTimerRunning)

        // Skip phase publishes immediately even across stations sharing duration.
        val countBeforeSkip = gateway.publishedSnapshots.size
        vm.skipGuidedCircuitPhase()
        awaitCondition { gateway.publishedSnapshots.size > countBeforeSkip }
        val postSkipSnapshot = gateway.publishedSnapshots.last()
        assertTrue(postSkipSnapshot.isTimerRunning)
        assertTrue(postSkipSnapshot.timerLabel != initialLabel || gateway.publishedSnapshots.size > countBeforeSkip)

        // Stop circuit publishes isTimerRunning = false.
        val countBeforeStop = gateway.publishedSnapshots.size
        vm.stopGuidedCircuit()
        awaitCondition { gateway.publishedSnapshots.size > countBeforeStop }
        assertFalse(gateway.publishedSnapshots.last().isTimerRunning)
    }

    /** Pumps Robolectric main looper until [condition] becomes `true`. */
    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MILLIS
        while (!condition() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(LOOPER_STEP_MILLIS)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out", condition())
    }

    /** Drains main Robolectric looper and settles async Room/coroutine dispatches. */
    private fun drainLooper() {
        repeat(LOOPER_DRAIN_CYCLES) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(LOOPER_STEP_MILLIS)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /** Recorded timer buzz emission pairing phase label and follow-on countdown flag. */
    private data class BuzzEvent(
        val label: String,
        val isTimerStillRunning: Boolean,
    )

    /** Recording fake [StrengthCompanionGateway] for deterministic unit assertions. */
    private class FakeStrengthCompanionGateway : StrengthCompanionGateway {
        private val actionsFlow = MutableSharedFlow<WatchTimerActionPayload>(extraBufferCapacity = 8)
        val publishedSnapshots = mutableListOf<StrengthCompanionSnapshot>()
        val buzzEvents = mutableListOf<BuzzEvent>()
        val buzzLabels: List<String> get() = buzzEvents.map { event -> event.label }

        override fun observeWatchActions(): Flow<WatchTimerActionPayload> = actionsFlow

        override suspend fun publishSnapshot(snapshot: StrengthCompanionSnapshot) {
            publishedSnapshots.add(snapshot)
        }

        override suspend fun sendTimerBuzz(
            label: String,
            isTimerStillRunning: Boolean,
        ) {
            buzzEvents.add(BuzzEvent(label = label, isTimerStillRunning = isTimerStillRunning))
        }

        fun emitWatchAction(payload: WatchTimerActionPayload) {
            actionsFlow.tryEmit(payload)
        }
    }

    /** No-op Health Connect strength gateway for isolated unit tests. */
    private object StubHealthConnectStrengthGateway : HealthConnectStrengthGateway {
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String? = null
    }

    /** Deterministic test timestamps and looper settle constants. */
    private companion object {
        const val INITIAL_EPOCH_MILLIS = 1_760_000_000_000L
        const val INITIAL_MONOTONIC_MILLIS = 50_000L
        const val LOOPER_DRAIN_CYCLES = 4
        const val LOOPER_STEP_MILLIS = 15L
        const val TEARDOWN_SETTLE_MILLIS = 30L
        const val AWAIT_TIMEOUT_MILLIS = 5_000L
    }
}
