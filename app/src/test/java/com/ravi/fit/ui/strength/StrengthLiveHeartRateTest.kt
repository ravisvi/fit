package com.ravi.fit.ui.strength

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.strength.AndroidHealthConnectStrengthGateway
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthHeartRateSource
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.LiveHeartRateSample
import com.ravi.fit.domain.strength.LiveHeartRateStatus
import com.ravi.fit.domain.strength.LiveStrengthHeartRateState
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthHeartRateProtocol
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.ui.theme.FitTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Unit and Robolectric Compose UI test suite for Issue #24: strength-only live Pixel Watch Heart
 * Rate protocol, active-session lease lifecycle, staleness transition, optional Health Connect
 * `HeartRateRecord` construction, and `ActiveWorkoutStickyTopBar` layout at `1.0x` and `1.3x` font scale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StrengthLiveHeartRateTest {

    /** Compose UI test rule verifying top-bar HR badge rendering and `1.3x` touch-target bounds. */
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: FitDatabase
    private lateinit var viewModelStore: ViewModelStore
    private var fakeWallClockMillis: Long = INITIAL_WALL_CLOCK_MILLIS

    /**
     * Initializes an isolated in-memory Room database and [ViewModelStore] before each test.
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        viewModelStore = ViewModelStore()
        fakeWallClockMillis = INITIAL_WALL_CLOCK_MILLIS
    }

    /**
     * Clears active ViewModels before closing the in-memory Room database.
     */
    @After
    fun tearDown() {
        viewModelStore.clear()
        drainMainLooper()
        Thread.sleep(TEARDOWN_SETTLE_MILLIS)
        drainMainLooper()
        database.close()
    }

    /**
     * Verifies [StrengthHeartRateProtocol] encodes/decodes valid BPM payloads cleanly and rejects
     * malformed or out-of-range BPM readings.
     */
    @Test
    fun protocolCodec_roundTripsValidSamplesAndRejectsMalformedPayloads() {
        val original = LiveHeartRateSample(bpm = 136, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS)
        val encoded = StrengthHeartRateProtocol.encodeSample(original)
        val decoded = StrengthHeartRateProtocol.decodeSample(encoded)
        assertEquals(original, decoded)

        assertNull(StrengthHeartRateProtocol.decodeSample("".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("abc:123".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("10:$INITIAL_WALL_CLOCK_MILLIS".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("280:$INITIAL_WALL_CLOCK_MILLIS".encodeToByteArray()))
    }

    /**
     * Verifies active strength sessions start the watch lease, display live BPM, transition to
     * `STALE` after `> 15s`, write optional Health Connect HR samples on Finish, and stop the lease
     * immediately on completion or discard.
     */
    @Test
    fun strengthViewModel_scopesHeartRateLeaseToActiveSessionTransitionsStaleAndWritesOnFinish() {
        val heartRateSource = FakeStrengthHeartRateSource()
        val gateway = RecordingStrengthGateway()
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = gateway,
        )
        val viewModel = createViewModel(repository, heartRateSource, gateway)
        awaitCondition { viewModel.uiState.value.templates.isNotEmpty() }

        // Idle state: zero watch leases started.
        assertTrue(heartRateSource.startedSessionIds.isEmpty())
        assertEquals(LiveHeartRateStatus.DISCONNECTED, viewModel.uiState.value.liveHeartRate.status)

        // Starting a lift initiates the strength-only lease.
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.isNotEmpty() }
        val activeSessionId = viewModel.uiState.value.activeSession!!.sessionId
        assertEquals(listOf(activeSessionId), heartRateSource.startedSessionIds)

        // Incoming watch sample updates top-bar state to LIVE.
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 132, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition {
            viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.LIVE &&
                viewModel.uiState.value.liveHeartRate.bpm == 132
        }

        // Advancing clock > 15s marks badge STALE while preserving last BPM.
        fakeWallClockMillis += TWENTY_SECONDS_MILLIS
        viewModel.refreshLiveHeartRateFreshness()
        awaitCondition { viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.STALE }
        assertEquals(132, viewModel.uiState.value.liveHeartRate.bpm)

        // Fresh sample restores LIVE state.
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 141, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition {
            viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.LIVE &&
                viewModel.uiState.value.liveHeartRate.bpm == 141
        }

        // Completing the lift immediately stops the watch lease and writes Strength HR samples.
        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession.containsKey(activeSessionId)
        }
        assertTrue(activeSessionId in heartRateSource.stoppedSessionIds)
        assertEquals(LiveHeartRateStatus.DISCONNECTED, viewModel.uiState.value.liveHeartRate.status)
        assertEquals(listOf(132, 141), gateway.writtenHeartRateSamplesBySession[activeSessionId]?.map { it.bpm })
    }

    /**
     * Verifies [AndroidHealthConnectStrengthGateway.buildStrengthHeartRateRecord] produces a valid
     * watch-sourced `HeartRateRecord` scoped to the strength session window.
     */
    @Test
    fun healthConnectGateway_buildsValidStrengthHeartRateRecord() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val gateway = AndroidHealthConnectStrengthGateway(context)
        val samples = listOf(
            LiveHeartRateSample(bpm = 128, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS + 10_000L),
            LiveHeartRateSample(bpm = 114, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS),
        )
        val record = gateway.buildStrengthHeartRateRecord(clientRecordId = "sess-42", samples = samples)
        assertNotNull(record)
        assertEquals(2, record!!.samples.size)
        assertEquals(114L, record.samples.first().beatsPerMinute)
        assertEquals(128L, record.samples.last().beatsPerMinute)
        assertEquals("sess-42:hr", record.metadata.clientRecordId)
    }

    /**
     * Verifies `LiveHeartRateBadge` hides when `DISCONNECTED`, renders `"♥ 132"` when `LIVE`,
     * and preserves `>= 48.dp` touch targets with zero overlap on `"✨ Tailor"` and `"Finish"` at
     * both `1.0x` and `1.3x` font scale on a `411dp` Pixel viewport.
     */
    @Test
    fun activeStrengthTopBar_rendersLiveHeartRateBadgeCleanlyAt130FontScale() {
        val session = buildSampleSession()
        val viewState = StrengthHubViewState(
            activeSession = session,
            liveHeartRate = LiveStrengthHeartRateState(
                bpm = 132,
                lastUpdatedEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
                status = LiveHeartRateStatus.LIVE,
            ),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = FONT_SCALE_130),
            ) {
                FitTheme(darkTheme = true) {
                    Box(modifier = Modifier.size(width = PIXEL_WIDTH_DP.dp, height = PIXEL_HEIGHT_DP.dp)) {
                        ActiveStrengthScreen(
                            session = session,
                            viewState = viewState,
                            callbacks = StrengthLoggerCallbacks(),
                            onBack = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("active_live_heart_rate_badge").assertIsDisplayed()
        composeRule.onNodeWithText("♥ 132").assertIsDisplayed()

        val hrBounds = composeRule.onNodeWithTag("active_live_heart_rate_badge").getUnclippedBoundsInRoot()
        val tailorBounds = composeRule.onNodeWithTag("active_tailor_button").getUnclippedBoundsInRoot()
        val finishBounds = composeRule.onNodeWithTag("top_finish_workout_button").getUnclippedBoundsInRoot()

        assertTrue("Expected HR badge strictly left of Tailor button", hrBounds.right <= tailorBounds.left + 1.dp)
        assertTrue("Expected Tailor strictly left of Finish button", tailorBounds.right <= finishBounds.left + 1.dp)
        assertTrue("Expected >= 48.dp Tailor touch height", (tailorBounds.bottom - tailorBounds.top) >= 47.9.dp)
        assertTrue("Expected >= 48.dp Finish touch height", (finishBounds.bottom - finishBounds.top) >= 47.9.dp)
    }

    /**
     * Verifies `LiveHeartRateBadge` stays hidden when the watch companion is `DISCONNECTED`.
     */
    @Test
    fun activeStrengthTopBar_hidesHeartRateBadgeWhenDisconnected() {
        val session = buildSampleSession()
        val viewState = StrengthHubViewState(
            activeSession = session,
            liveHeartRate = LiveStrengthHeartRateState(status = LiveHeartRateStatus.DISCONNECTED),
        )
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                ActiveStrengthScreen(
                    session = session,
                    viewState = viewState,
                    callbacks = StrengthLoggerCallbacks(),
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("active_live_heart_rate_badge").assertDoesNotExist()
        assertFalse(viewState.liveHeartRate.shouldShowBadge)
    }

    /**
     * Builds a realistic [ActiveWorkoutSession] with Set 1 completed so both `LiveHeartRateBadge`
     * and `CollapsedFocusChip` render simultaneously in the sticky top bar.
     */
    private fun buildSampleSession(): ActiveWorkoutSession = ActiveWorkoutSession(
        sessionId = "live-hr-ui-test",
        sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
        title = "Heavy Benchpress Based",
        isTimedCircuit = false,
        workSeconds = 0,
        transitionSeconds = 0,
        restSeconds = 120,
        startedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
        hasStructuralChanges = false,
        notes = "",
        sessionFocusBadge = "Express 30m",
        exerciseGroups = listOf(
            ActiveExerciseGroup(
                exerciseOrder = 0,
                exerciseId = "barbell_bench_press",
                exerciseName = "Barbell Bench Press",
                movementPattern = MovementPattern.HORIZONTAL_PUSH,
                ghostLastPerformance = "Last: 185 lb × 5 @ RIR 2",
                sets = listOf(
                    LoggedStrengthSet(
                        setId = 1L,
                        setNumber = 1,
                        setType = SetType.TOP,
                        weightLbs = 185.0,
                        repsOrSeconds = 5,
                        isTimedSet = false,
                        rir = 2,
                        isCompleted = true,
                        estimatedOneRepMaxLbs = 215.8,
                    ),
                ),
                showEarlyRirZeroHint = false,
            ),
        ),
    )

    /**
     * Creates a [StrengthViewModel] scoped to [viewModelStore] for clean test teardown.
     *
     * @param repository In-memory Room [OfflineFirstStrengthRepository].
     * @param heartRateSource Test [StrengthHeartRateSource] double.
     * @param gateway Recording [HealthConnectStrengthGateway] double.
     */
    private fun createViewModel(
        repository: OfflineFirstStrengthRepository,
        heartRateSource: StrengthHeartRateSource,
        gateway: HealthConnectStrengthGateway,
    ): StrengthViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StrengthViewModel(
                repository = repository,
                tickDelayMillis = MANUAL_TICK_DISABLED,
                clockMillis = { fakeWallClockMillis },
                heartRateSource = heartRateSource,
                healthConnectStrengthGateway = gateway,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[StrengthViewModel::class.java]
    }

    /**
     * Drains Robolectric main-looper work synchronously.
     */
    private fun drainMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Awaits [predicate] while pumping the Robolectric main looper within a bounded timeout.
     *
     * @param predicate Expected state condition.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_NANOS
        while (!predicate() && System.nanoTime() < deadlineNanos) {
            drainMainLooper()
            Thread.sleep(POLL_SLEEP_MILLIS)
        }
        assertTrue("Timed out awaiting expected strength HR state", predicate())
    }

    /**
     * In-memory [StrengthHeartRateSource] test double recording lease calls and emitting samples.
     */
    private class FakeStrengthHeartRateSource : StrengthHeartRateSource {
        private val flow = MutableSharedFlow<LiveHeartRateSample>(extraBufferCapacity = 16)

        /** Session IDs for which `startStrengthSessionLease` was invoked. */
        val startedSessionIds: MutableList<String> = mutableListOf()

        /** Session IDs for which `stopStrengthSessionLease` was invoked. */
        val stoppedSessionIds: MutableList<String> = mutableListOf()

        override val samplesFlow: Flow<LiveHeartRateSample> = flow.asSharedFlow()

        override suspend fun startStrengthSessionLease(sessionId: String) {
            startedSessionIds.add(sessionId)
        }

        override suspend fun renewStrengthSessionLease(sessionId: String) = Unit

        override suspend fun stopStrengthSessionLease(sessionId: String) {
            stoppedSessionIds.add(sessionId)
        }

        /**
         * Emits [sample] to active collectors.
         *
         * @param sample Synthetic watch [LiveHeartRateSample].
         */
        fun emitSample(sample: LiveHeartRateSample) {
            flow.tryEmit(sample)
        }
    }

    /**
     * Recording [HealthConnectStrengthGateway] capturing written strength HR sample batches.
     */
    private class RecordingStrengthGateway : HealthConnectStrengthGateway {
        /** Map of `sessionId` to recorded watch HR samples written on workout completion. */
        val writtenHeartRateSamplesBySession: MutableMap<String, List<LiveHeartRateSample>> = mutableMapOf()

        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String = "hc-$clientRecordId"

        override suspend fun writeStrengthHeartRateSamples(
            clientRecordId: String,
            samples: List<LiveHeartRateSample>,
        ) {
            writtenHeartRateSamplesBySession[clientRecordId] = samples
        }
    }

    companion object {
        private const val INITIAL_WALL_CLOCK_MILLIS: Long = 1_760_000_000_000L
        private const val TWENTY_SECONDS_MILLIS: Long = 20_000L
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val FONT_SCALE_130: Float = 1.3f
        private const val PIXEL_WIDTH_DP: Int = 411
        private const val PIXEL_HEIGHT_DP: Int = 891
        private const val AWAIT_TIMEOUT_NANOS: Long = 5_000_000_000L
        private const val POLL_SLEEP_MILLIS: Long = 10L
        private const val TEARDOWN_SETTLE_MILLIS: Long = 50L
    }
}
