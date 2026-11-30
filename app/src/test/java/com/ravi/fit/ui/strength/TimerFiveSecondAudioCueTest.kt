package com.ravi.fit.ui.strength

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.settings.DataStoreSettingsRepository
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.ui.settings.SettingsScreen
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Unit and Robolectric Compose UI tests for Issue #23: opt-in non-focus-stealing 5-second countdown
 * audio cue across DataStore persistence, rest timers, guided timed circuits, and [SettingsScreen].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimerFiveSecondAudioCueTest {

    /** Compose UI test rule driving [SettingsScreen] interactions and touch-target checks. */
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: FitDatabase
    private lateinit var repository: OfflineFirstStrengthRepository
    private lateinit var viewModelStore: ViewModelStore
    private var fakeClockMillis: Long = INITIAL_CLOCK_MILLIS

    /**
     * Initializes an isolated in-memory [FitDatabase] and [OfflineFirstStrengthRepository] per test.
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = StubHealthConnectStrengthGateway,
        )
        viewModelStore = ViewModelStore()
        fakeClockMillis = INITIAL_CLOCK_MILLIS
    }

    /**
     * Cancels active [ViewModel] scopes before closing the in-memory Room database after each test.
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
     * Verifies [DataStoreSettingsRepository] defaults `timerFiveSecondAudioCueEnabled` to `false`
     * and persists `true` -> `false` round trips cleanly.
     */
    @Test
    fun dataStoreRepository_persistsFiveSecondAudioCueToggle() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "timer_cue_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        val settingsRepo = DataStoreSettingsRepository(dataStore)

        assertFalse(settingsRepo.settingsFlow.first().timerFiveSecondAudioCueEnabled)

        settingsRepo.updateTimerFiveSecondAudioCueEnabled(true)
        assertTrue(settingsRepo.settingsFlow.first().timerFiveSecondAudioCueEnabled)

        settingsRepo.updateTimerFiveSecondAudioCueEnabled(false)
        assertFalse(settingsRepo.settingsFlow.first().timerFiveSecondAudioCueEnabled)
        file.delete()
    }

    /**
     * Verifies synthesized PCM chime samples are non-empty, tapered cleanly to zero at boundaries,
     * and contain non-zero audible waveform energy in the middle.
     */
    @Test
    fun synthesizeCountdownChimePcm_producesClickFreeTaperedWaveform() {
        val pcm = AndroidVibrationCueEmitter.synthesizeCountdownChimePcm()
        assertTrue("Expected > 1000 PCM samples", pcm.size > MIN_PCM_SAMPLES)
        assertEquals(0, pcm.first().toInt())
        assertTrue("Expected smooth tail near zero", abs(pcm.last().toInt()) <= MAX_EDGE_AMPLITUDE)
        assertTrue("Expected audible peak energy", pcm.maxOf { abs(it.toInt()) } > MIN_PEAK_AMPLITUDE)
    }

    /**
     * Verifies rest timer boundary `6s -> 5s -> 4s -> 0s` fires the 5-second cue once at `5s` only
     * when enabled, never when disabled, and `+15s` re-arms the 5-second cue cleanly.
     */
    @Test
    fun restTimer_firesFiveSecondCueOnceAtBoundaryAndRearmsAfterAddSeconds() {
        val settingsRepo = FakeCueSettingsRepository(initialEnabled = false)
        val emitter = RecordingCueEmitter()
        val viewModel = createViewModel(settingsRepo, emitter)

        // Disabled by default: 6s -> 0s emits zero 5s cues and one completion buzz.
        viewModel.startQuickTimer(label = "Rest Timer", durationSeconds = SIX_SECONDS)
        repeat(SIX_SECONDS) { viewModel.stepTimerDownOneSecond() }
        assertEquals(0, emitter.fiveSecondCueCount)
        assertEquals(1, emitter.completedBuzzCount)

        // Enable opt-in cue and verify 6s -> 5s -> 4s -> +15s -> ... -> 5s -> 0s.
        settingsRepo.setFiveSecondCueEnabledSync(true)
        drainMainLooper()

        viewModel.startQuickTimer(label = "Rest Timer", durationSeconds = SIX_SECONDS)
        viewModel.stepTimerDownOneSecond() // 6 -> 5
        assertEquals(1, emitter.fiveSecondCueCount)
        viewModel.stepTimerDownOneSecond() // 5 -> 4
        assertEquals(1, emitter.fiveSecondCueCount)

        // Extend by +15s (4s -> 19s) to re-arm.
        viewModel.addTimerSeconds(FIFTEEN_SECONDS)
        drainMainLooper()
        assertEquals(NINETEEN_SECONDS, viewModel.uiState.value.restTimer.remainingSeconds)
        repeat(THIRTEEN_SECONDS) { viewModel.stepTimerDownOneSecond() } // 19 -> 6
        assertEquals(1, emitter.fiveSecondCueCount)
        viewModel.stepTimerDownOneSecond() // 6 -> 5 (second trigger)
        assertEquals(2, emitter.fiveSecondCueCount)
        repeat(FIVE_SECONDS) { viewModel.stepTimerDownOneSecond() } // 5 -> 0
        assertEquals(2, emitter.fiveSecondCueCount)
        assertEquals(2, emitter.completedBuzzCount)
    }

    /**
     * Verifies wall-clock Doze catch-up (`6s -> 4s` fires once; `6s -> 0s` suppresses stale 5s
     * warning) and confirms short timers (`<= 5s`) never spuriously trigger the 5-second warning.
     */
    @Test
    fun restTimer_wallClockCatchUpAndShortTimersObeyBoundaryInvariants() {
        val settingsRepo = FakeCueSettingsRepository(initialEnabled = true)
        val emitter = RecordingCueEmitter()
        val viewModel = createViewModel(settingsRepo, emitter)
        drainMainLooper()

        // Short timer started at 3s must never fire 5s warning.
        viewModel.startQuickTimer(label = "Short", durationSeconds = THREE_SECONDS)
        repeat(THREE_SECONDS) { viewModel.stepTimerDownOneSecond() }
        assertEquals(0, emitter.fiveSecondCueCount)
        assertEquals(1, emitter.completedBuzzCount)

        // Wall-clock jump from 6s straight to 4s fires 5s cue exactly once.
        viewModel.startQuickTimer(label = "Rest", durationSeconds = SIX_SECONDS)
        fakeClockMillis += TWO_SECONDS_MILLIS
        viewModel.stepTimerFromWallClock()
        drainMainLooper()
        assertEquals(FOUR_SECONDS, viewModel.uiState.value.restTimer.remainingSeconds)
        assertEquals(1, emitter.fiveSecondCueCount)
        fakeClockMillis += ONE_SECOND_MILLIS
        viewModel.stepTimerFromWallClock()
        assertEquals(1, emitter.fiveSecondCueCount)
        viewModel.skipTimer()

        // Wall-clock jump from 6s straight to <= 0s suppresses stale 5s cue and buzzes completion only.
        viewModel.startQuickTimer(label = "Rest", durationSeconds = SIX_SECONDS)
        fakeClockMillis += SEVEN_SECONDS_MILLIS
        viewModel.stepTimerFromWallClock()
        assertEquals(1, emitter.fiveSecondCueCount)
        assertEquals(2, emitter.completedBuzzCount)
    }

    /**
     * Verifies guided timed circuits trigger the 5-second cue at `5s`, preserve arming across
     * pause/resume at `5s` without double-firing, re-arm after `+15s`, and re-arm on next phase.
     */
    @Test
    fun guidedCircuit_triggersAtFiveSecondsPreservesPauseAndRearmsAcrossPhases() {
        val settingsRepo = FakeCueSettingsRepository(initialEnabled = true)
        val emitter = RecordingCueEmitter()
        val viewModel = createViewModel(settingsRepo, emitter)
        awaitCondition { viewModel.uiState.value.templates.isNotEmpty() }

        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT)
        awaitCondition { viewModel.uiState.value.activeSession != null }
        viewModel.startGuidedCircuit()
        drainMainLooper()
        val initialRemaining = viewModel.uiState.value.circuitPlayer.remainingSeconds
        assertTrue("Expected initial circuit WORK phase > 5s", initialRemaining > FIVE_SECONDS)

        // Step down to 6s remaining -> zero 5s cues yet.
        repeat(initialRemaining - SIX_SECONDS) { viewModel.stepGuidedCircuitDownOneSecond() }
        drainMainLooper()
        assertEquals(SIX_SECONDS, viewModel.uiState.value.circuitPlayer.remainingSeconds)
        assertEquals(0, emitter.fiveSecondCueCount)

        // Cross 6s -> 5s -> triggers once.
        viewModel.stepGuidedCircuitDownOneSecond()
        drainMainLooper()
        assertEquals(FIVE_SECONDS, viewModel.uiState.value.circuitPlayer.remainingSeconds)
        assertEquals(1, emitter.fiveSecondCueCount)

        // Pause and resume at 5s -> stepping 5s -> 4s must NOT double-fire.
        viewModel.togglePauseGuidedCircuit()
        viewModel.togglePauseGuidedCircuit()
        viewModel.stepGuidedCircuitDownOneSecond()
        drainMainLooper()
        assertEquals(FOUR_SECONDS, viewModel.uiState.value.circuitPlayer.remainingSeconds)
        assertEquals(1, emitter.fiveSecondCueCount)

        // Add +15s (4s -> 19s) -> re-arms and fires again when crossing 6s -> 5s.
        viewModel.addGuidedCircuitSeconds(FIFTEEN_SECONDS)
        repeat(FOURTEEN_SECONDS) { viewModel.stepGuidedCircuitDownOneSecond() } // 19 -> 5
        drainMainLooper()
        assertEquals(FIVE_SECONDS, viewModel.uiState.value.circuitPlayer.remainingSeconds)
        assertEquals(2, emitter.fiveSecondCueCount)

        // Finish WORK phase (5 -> 0) into TRANSITION (15s) -> re-arms for next phase.
        repeat(FIVE_SECONDS) { viewModel.stepGuidedCircuitDownOneSecond() }
        drainMainLooper()
        val transitionState = viewModel.uiState.value.circuitPlayer
        assertEquals(CircuitPhase.TRANSITION, transitionState.phase)
        assertTrue(transitionState.remainingSeconds > FIVE_SECONDS)

        // Wall-clock jump on TRANSITION down to 4s fires once for the new phase.
        fakeClockMillis += (transitionState.remainingSeconds - FOUR_SECONDS) * ONE_SECOND_MILLIS
        viewModel.stepGuidedCircuitFromWallClock()
        assertEquals(3, emitter.fiveSecondCueCount)
    }

    /**
     * Verifies [SettingsScreen] renders the opt-in 5-second cue switch with `>= 48.dp` touch
     * height and toggles [SettingsViewModel] state cleanly.
     */
    @Test
    fun settingsScreen_rendersFiveSecondAudioCueSwitchAndPersistsToggle() {
        val settingsRepo = FakeCueSettingsRepository(initialEnabled = false)
        val healthManager = HealthConnectManager(gateway = StubHealthConnectGateway)
        val settingsViewModel = SettingsViewModel(
            settingsRepository = settingsRepo,
            healthConnectManager = healthManager,
        )

        composeRule.setContent {
            val state by settingsViewModel.uiState.collectAsState()
            FitTheme(darkTheme = false) {
                SettingsScreen(
                    uiState = SettingsUiState(
                        settings = state.settings,
                        healthPermissions = state.healthPermissions,
                    ),
                    onAdjustFloorBpm = settingsViewModel::adjustFloorBpm,
                    onAdjustCeilingBpm = settingsViewModel::adjustCeilingBpm,
                    onResetZoneToDefault = settingsViewModel::resetZoneToDefault,
                    onSelectRunningStage = settingsViewModel::selectRunningStage,
                    onAdjustWeeklyGoal = settingsViewModel::adjustWeeklyGoal,
                    onHealthConnectAction = {},
                    onSetTimerFiveSecondAudioCueEnabled = settingsViewModel::setTimerFiveSecondAudioCueEnabled,
                )
            }
        }

        composeRule.onNodeWithText("5-second timer audio cue (never pauses music)")
            .performScrollTo()
            .assertIsDisplayed()
        val switchNode = composeRule.onNodeWithTag("timer_five_second_audio_cue_switch")
        switchNode.assertIsDisplayed().assertIsOff()
        val bounds = switchNode.getUnclippedBoundsInRoot()
        assertTrue("Expected >= 48.dp switch touch height", (bounds.bottom - bounds.top) >= 47.9.dp)

        switchNode.performClick()
        awaitCondition { settingsViewModel.uiState.value.settings.timerFiveSecondAudioCueEnabled }
        composeRule.waitForIdle()
        switchNode.assertIsOn()
    }

    /**
     * Constructs a deterministic [StrengthViewModel] with manual stepping and controllable clock.
     *
     * @param settingsRepository Fake [SettingsRepository] controlling the 5-second audio cue flag.
     * @param emitter [RecordingCueEmitter] capturing 5-second cues and completion buzzes.
     */
    private fun createViewModel(
        settingsRepository: SettingsRepository,
        emitter: RecordingCueEmitter,
    ): StrengthViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StrengthViewModel(
                repository = repository,
                hapticCueEmitter = emitter,
                tickDelayMillis = MANUAL_TICK_DISABLED,
                settingsRepository = settingsRepository,
                monotonicClockMillis = { fakeClockMillis },
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[StrengthViewModel::class.java]
    }

    /**
     * Drains queued Robolectric main-looper tasks so coroutine collectors process updates.
     */
    private fun drainMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Polls main-looper idle until [predicate] succeeds or fails after a short bounded timeout.
     *
     * @param predicate Condition awaited before continuing assertions.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_NANOS
        while (!predicate() && System.nanoTime() < deadlineNanos) {
            drainMainLooper()
            Thread.sleep(POLL_SLEEP_MILLIS)
        }
        assertTrue("Timed out awaiting expected timer/settings state", predicate())
    }

    /**
     * Recording [HapticCueEmitter] double counting completion buzzes and 5-second countdown cues.
     */
    private class RecordingCueEmitter : HapticCueEmitter {
        /** Number of completion haptic double-pulses triggered. */
        var completedBuzzCount: Int = 0

        /** Number of opt-in 5-second countdown cues triggered. */
        var fiveSecondCueCount: Int = 0

        override fun triggerTimerCompletedBuzz() {
            completedBuzzCount += 1
        }

        override fun triggerFiveSecondCountdownCue() {
            fiveSecondCueCount += 1
        }
    }

    /**
     * In-memory [SettingsRepository] double exposing synchronous and suspend toggling of the 5s cue.
     *
     * @param initialEnabled Initial opt-in toggle state for `timerFiveSecondAudioCueEnabled`.
     */
    private class FakeCueSettingsRepository(
        initialEnabled: Boolean,
    ) : SettingsRepository {
        private val flow = MutableStateFlow(
            UserSettings(timerFiveSecondAudioCueEnabled = initialEnabled),
        )

        override val settingsFlow: Flow<UserSettings> = flow.asStateFlow()

        override suspend fun updateFloorBpm(deltaBpm: Int) = Unit
        override suspend fun updateCeilingBpm(deltaBpm: Int) = Unit
        override suspend fun resetZoneToDefault() = Unit
        override suspend fun updateWeeklyGoal(deltaSessions: Int) = Unit
        override suspend fun updateRunningStage(stage: RunningStage) = Unit

        override suspend fun updateTimerFiveSecondAudioCueEnabled(enabled: Boolean) {
            flow.update { current -> current.copy(timerFiveSecondAudioCueEnabled = enabled) }
        }

        /**
         * Updates the 5-second audio cue preference synchronously for deterministic timer tests.
         *
         * @param enabled Target opt-in toggle state.
         */
        fun setFiveSecondCueEnabledSync(enabled: Boolean) {
            flow.update { current -> current.copy(timerFiveSecondAudioCueEnabled = enabled) }
        }
    }

    /**
     * Minimal [HealthConnectGateway] stub for mounting [SettingsViewModel] in Compose tests.
     */
    private object StubHealthConnectGateway : HealthConnectGateway {
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE
        override suspend fun getGrantedPermissions(): Set<String> = emptySet()
    }

    /**
     * No-op [HealthConnectStrengthGateway] stub for isolated local Room timer tests.
     */
    private object StubHealthConnectStrengthGateway : HealthConnectStrengthGateway {
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String? = null
    }

    companion object {
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val INITIAL_CLOCK_MILLIS: Long = 100_000L
        private const val ONE_SECOND_MILLIS: Long = 1_000L
        private const val TWO_SECONDS_MILLIS: Long = 2_000L
        private const val SEVEN_SECONDS_MILLIS: Long = 7_000L
        private const val THREE_SECONDS: Int = 3
        private const val FOUR_SECONDS: Int = 4
        private const val FIVE_SECONDS: Int = 5
        private const val SIX_SECONDS: Int = 6
        private const val THIRTEEN_SECONDS: Int = 13
        private const val FOURTEEN_SECONDS: Int = 14
        private const val FIFTEEN_SECONDS: Int = 15
        private const val NINETEEN_SECONDS: Int = 19
        private const val MIN_PCM_SAMPLES: Int = 1_000
        private const val MAX_EDGE_AMPLITUDE: Int = 10
        private const val MIN_PEAK_AMPLITUDE: Int = 1_000
        private const val AWAIT_TIMEOUT_NANOS: Long = 5_000_000_000L
        private const val POLL_SLEEP_MILLIS: Long = 10L
        private const val TEARDOWN_SETTLE_MILLIS: Long = 50L
    }
}
