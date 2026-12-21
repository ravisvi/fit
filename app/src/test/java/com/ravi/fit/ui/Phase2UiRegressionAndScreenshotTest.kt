package com.ravi.fit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.HealthConnectRunSource
import com.ravi.fit.data.runs.OfflineFirstRunRepository
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AerobicAnalyzer
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunDetailScreen
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.FakeSettingsHealthConnectGateway
import com.ravi.fit.ui.settings.FakeSettingsRepository
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric + Compose UI end-to-end regression and screenshot inspection suite for Phase 2 (`V0-02`)
 * rendered on a Pixel phone viewport (`411dp × 891dp`, `xxhdpi`, API 34).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase2UiRegressionAndScreenshotTest {

    /** Compose test rule hosting composables inside a Robolectric-backed activity. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root Android host view captured during composition for synchronous Skia bitmap drawing. */
    private var hostView: View? = null

    /**
     * Verifies `TodayScreen` displays weekly synced run adherence (`2 / 3 Workouts This Week`),
     * triggers the 1-tap NRC launcher, navigates to full-screen `RunDetailScreen` (hiding bottom
     * navigation), and returns cleanly to `TodayScreen`.
     */
    @Test
    fun todayHub_displaysWeeklyRunProgress_launchesNrc_andNavigatesToLatestRunDetailAndBack() {
        val fixture = createPhase2Fixture()
        mountPhase2FitApp(fixture = fixture, darkTheme = false)

        composeRule.onNodeWithTag("hc_banner").assertDoesNotExist()
        composeRule.onNodeWithText("2 / 3 Workouts This Week").assertIsDisplayed()
        saveScreenInspection("01_phase2_today_light_populated")

        composeRule.onNodeWithTag("today_open_nrc_button").performScrollTo().performClick()
        assertEquals(EXPECTED_SINGLE_NRC_LAUNCH, fixture.nrcLaunchCount)

        openLatestRunDetailFromTodayAndVerifyScorecard()
        saveScreenInspection("02_phase2_run_detail_top_light")

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_today").assertIsSelected()
    }

    /**
     * Verifies `RunsScreen` Stage 1 Base-Builder milestone & aerobic metrics, 1-tap NRC launchpad,
     * synced Health Connect run feed, and live Stage 2 (`NRC Plan 80/20 Balance`) switching.
     */
    @Test
    fun runsScreen_switchesBetweenBaseBuilderAndNrc8020Modes_syncsAndCapturesLightAndDark() {
        val fixture = createPhase2Fixture()
        mountPhase2FitApp(fixture = fixture, darkTheme = false)

        composeRule.onNodeWithTag("nav_runs").performClick()
        assertRunsBaseBuilderHeaderAndMetricsDisplayed()
        saveScreenInspection("03_phase2_runs_base_top_light")

        verifyRunsFeedSyncAndCapture(fixture = fixture)

        switchToNrcStageOnRunsAndVerify100PercentEasy()
        saveScreenInspection("05_phase2_runs_nrc_mode_light")
    }

    /**
     * Verifies dark-theme `RunsScreen` and `RunDetailScreen` rendering, `RunTag.NRC_SPEED` +
     * post-run notes persistence, and live 80/20 polarization recalculation (`61% Easy / 39% Hard`).
     */
    @Test
    fun runDetail_tagAndNotesEdit_persistsAndRecalculates8020PolarizationLive_andRendersDark() {
        val fixture = createPhase2Fixture(
            initialSettings = UserSettings(runningStage = RunningStage.NRC_PLAN_LOG),
        )
        mountPhase2FitApp(fixture = fixture, darkTheme = true)

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithText("NRC Plan 80/20 Balance").assertIsDisplayed()
        saveScreenInspection("06_phase2_runs_nrc_dark")

        composeRule.onNodeWithTag("run_card_$EASY_24M_SESSION_ID").performScrollTo().performClick()
        composeRule.onNodeWithText("Easy Recovery Shakeout").assertIsDisplayed()
        saveScreenInspection("07_phase2_run_detail_dark")

        annotateRunAsNrcSpeedWithNotes(notes = NRC_FARTLEK_NOTES)
        saveScreenInspection("08_phase2_run_detail_notes_dark")

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        assertUpdatedNrcSpeedPolarizationOnRunsScreen(fixture = fixture, expectedNotes = NRC_FARTLEK_NOTES)
    }

    /**
     * Verifies `RunDetailScreen` renders a 12-minute run with `0` heart-rate samples cleanly
     * without throwing `IllegalArgumentException` on `Modifier.weight` and displays placeholders.
     */
    @Test
    fun runDetail_shortRunUnder20MinAndEmptyHr_rendersGracefullyWithoutDriftOrZeroWeightCrash() {
        val shortEmptyHrRun = buildShortEmptyHrAnalyzedRun12Min()
        assertEquals(EXPECTED_EMPTY_TRACKED_SECONDS, shortEmptyHrRun.zoneBreakdown.totalTrackedSeconds)
        assertNull(shortEmptyHrRun.cardiacDrift)

        mountShortEmptyHrRunDetail(run = shortEmptyHrRun)

        composeRule.onNodeWithText("-- / -- BPM").assertIsDisplayed()
        composeRule.onNodeWithText("Efficiency Factor: --").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "Pa:HR cardiac drift requires at least 20 minutes of running",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_back_button").assertIsDisplayed()
        saveScreenInspection("09_phase2_run_detail_short_empty_light")
    }

    /**
     * Regression test for Issue #97 / PR #3: verifies `RunDetailScreen` at `1.3x` font scale renders
     * the single sticky header `RunTag` chip and 3-tab segmented control (`Overview`, `Km Splits`,
     * `AI Coach ✨`) inside the viewport without horizontal clipping or overlap, and aligns
     * Below / In Z2 / Above Zone 2 durations on a shared horizontal baseline.
     */
    @Test
    fun runDetail_atLargeFontScale_wrapsAllQuickActionChipsWithoutClipping_andAlignsZone2Durations() {
        val analyzedRun = AerobicAnalyzer.analyzeRun(
            raw = buildZone2OutdoorRun38Min(),
            floorBpm = UserSettings.DEFAULT_FLOOR_BPM,
            ceilingBpm = UserSettings.DEFAULT_CEILING_BPM,
        )
        composeRule.setContent {
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = LARGE_FONT_SCALE,
                ),
            ) {
                FitTheme(darkTheme = false) {
                    Surface {
                        RunDetailScreen(
                            run = analyzedRun,
                            settings = UserSettings(),
                            onBackClick = {},
                            onSaveAnnotation = { _, _ -> },
                            coachContent = { Text(text = "Coach slot") },
                        )
                    }
                }
            }
        }

        val viewportWidthPx = requireNotNull(hostView).width.toFloat()
        val headerControlTags = listOf(
            "run_detail_header_tag_chip",
            "run_detail_tab_OVERVIEW",
            "run_detail_tab_KM_SPLITS",
            "run_detail_tab_AI_COACH",
        )
        headerControlTags.forEach { tag ->
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("Control $tag left=${bounds.left} < 0", bounds.left >= ZERO_BOUNDS_PX)
            assertTrue(
                "Control $tag right=${bounds.right} exceeded viewportWidth=$viewportWidthPx",
                bounds.right <= viewportWidthPx,
            )
        }

        val belowNode = composeRule.onNodeWithTag("zone_breakdown_below_duration").performScrollTo()
        val inZ2Node = composeRule.onNodeWithTag("zone_breakdown_in_z2_duration").performScrollTo()
        val aboveNode = composeRule.onNodeWithTag("zone_breakdown_above_duration").performScrollTo()
        belowNode.assertIsDisplayed()
        inZ2Node.assertIsDisplayed()
        aboveNode.assertIsDisplayed()

        val belowBounds = belowNode.fetchSemanticsNode().boundsInRoot
        val inZ2Bounds = inZ2Node.fetchSemanticsNode().boundsInRoot
        val aboveBounds = aboveNode.fetchSemanticsNode().boundsInRoot
        assertEquals(belowBounds.top, inZ2Bounds.top, BASELINE_TOLERANCE_PX)
        assertEquals(inZ2Bounds.top, aboveBounds.top, BASELINE_TOLERANCE_PX)
        assertEquals(belowBounds.bottom, inZ2Bounds.bottom, BASELINE_TOLERANCE_PX)
        assertEquals(inZ2Bounds.bottom, aboveBounds.bottom, BASELINE_TOLERANCE_PX)
    }

    /**
     * Taps `"today_latest_run_card"` on `TodayScreen` and verifies full-screen `RunDetailScreen` state.
     */
    private fun openLatestRunDetailFromTodayAndVerifyScorecard() {
        composeRule.onNodeWithTag("today_latest_run_card").performScrollTo().performClick()
        composeRule.onNodeWithTag("nav_today").assertDoesNotExist()
        composeRule.onNodeWithText("Zone 2 Breakdown (126–144 BPM)").assertIsDisplayed()
        composeRule.onNodeWithText("Pa:HR Drift = 3.2%").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_back_button").assertIsDisplayed()
    }

    /**
     * Asserts Stage 1 Base-Builder milestone copy and unified Aerobic Engine 3-stat strip are visible on `RunsScreen`.
     */
    private fun assertRunsBaseBuilderHeaderAndMetricsDisplayed() {
        composeRule.onNodeWithText("60-Min Continuous Zone 2").assertIsDisplayed()
        composeRule.onNodeWithText("Z2 Pace").assertIsDisplayed()
        composeRule.onNodeWithText("Drift").assertIsDisplayed()
        composeRule.onNodeWithText("Week Z2").assertIsDisplayed()
        composeRule.onNodeWithText("3.2%").assertIsDisplayed()
    }

    /**
     * Scrolls through the `RunsScreen` NRC link, manual sync button, and synced run cards,
     * verifying NRC launch invocation and capturing `"04_phase2_runs_feed_light"`.
     *
     * @param fixture Active [Phase2UiFixture] tracking NRC launch invocations.
     */
    private fun verifyRunsFeedSyncAndCapture(fixture: Phase2UiFixture) {
        composeRule.onNodeWithTag("runs_open_nrc_button").performScrollTo().performClick()
        assertEquals(EXPECTED_SINGLE_NRC_LAUNCH, fixture.nrcLaunchCount)

        composeRule.onNodeWithTag("runs_sync_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_card_$ZONE2_38M_SESSION_ID").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_card_$EASY_24M_SESSION_ID").performScrollTo().assertIsDisplayed()
        saveScreenInspection("04_phase2_runs_feed_light")
    }

    /**
     * Opens the stage dropdown pill on `RunsScreen`, switches to `NRC_PLAN_LOG`, and verifies `100% Easy / 0% Hard`.
     */
    private fun switchToNrcStageOnRunsAndVerify100PercentEasy() {
        composeRule.onNodeWithTag("runs_stage_dropdown_pill").performScrollTo().performClick()
        composeRule.onNodeWithTag("runs_stage_nrc").performClick()
        composeRule.onNodeWithText("NRC Plan 80/20 Balance").assertIsDisplayed()
        composeRule.onNodeWithText("100% Easy / 0% Hard").assertIsDisplayed()
    }

    /**
     * Opens the sticky header `RunTag` chip, selects `RunTag.NRC_SPEED`, enters [notes], and clicks
     * `"save_run_notes_button"` on `RunDetailScreen`.
     *
     * @param notes Post-run qualitative NRC Guided Run notes to enter and save.
     */
    private fun annotateRunAsNrcSpeedWithNotes(notes: String) {
        composeRule.onNodeWithTag("run_detail_header_tag_chip").performClick()
        composeRule.onNodeWithTag("run_tag_NRC_SPEED").performClick()
        composeRule.onNodeWithTag("run_notes_input").performScrollTo().performTextInput(notes)
        composeRule.onNodeWithTag("save_run_notes_button").performScrollTo().performClick()
        composeRule.onNodeWithText(notes).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("save_run_notes_button").performScrollTo().assertIsDisplayed()
    }

    /**
     * Verifies the updated `"NRC Speed"` pill and recalculated `61% Easy / 39% Hard` ratio on `RunsScreen`.
     *
     * @param fixture Active [Phase2UiFixture] holding the backing [RunsViewModel].
     * @param expectedNotes Expected trimmed notes persisted for [EASY_24M_SESSION_ID].
     */
    private fun assertUpdatedNrcSpeedPolarizationOnRunsScreen(
        fixture: Phase2UiFixture,
        expectedNotes: String,
    ) {
        composeRule.onNodeWithText("NRC Speed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("61% Easy / 39% Hard").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("38 min Easy • 24 min Hard this week").performScrollTo().assertIsDisplayed()

        val persistedRun = fixture.runsViewModel.findRun(EASY_24M_SESSION_ID)
        assertEquals(RunTag.NRC_SPEED, persistedRun?.runTag)
        assertEquals(expectedNotes, persistedRun?.notes)
    }

    /**
     * Builds an isolated [Phase2UiFixture] wired through real [RunsViewModel], [OfflineFirstRunRepository],
     * and [SettingsViewModel] with all 5 Health Connect permissions granted and 2 seeded ISO-week runs.
     *
     * @param initialSettings Initial [UserSettings] seeded into [FakeSettingsRepository].
     * @return Populated [Phase2UiFixture] ready for Compose UI mounting.
     */
    private fun createPhase2Fixture(
        initialSettings: UserSettings = UserSettings(),
    ): Phase2UiFixture {
        val settingsRepository = FakeSettingsRepository(initialSettings = initialSettings)
        val settingsViewModel = createGrantedSettingsViewModel(settingsRepository = settingsRepository)
        val runSource = FakePhase2HealthConnectRunSource(
            runsToReturn = listOf(buildZone2OutdoorRun38Min(), buildEasyRecoveryRun24Min()),
        )
        val runRepository = OfflineFirstRunRepository(
            runSource = runSource,
            annotationDao = InMemoryRunAnnotationDao(),
            clockMillis = { FIXED_NOW_EPOCH_MILLIS },
        )
        val runsViewModel = RunsViewModel(
            runRepository = runRepository,
            settingsRepository = settingsRepository,
            clockMillis = { FIXED_NOW_EPOCH_MILLIS },
            zoneId = UTC_ZONE,
            computeDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
        ).also { vm -> vm.syncRuns() }

        return Phase2UiFixture(settingsViewModel, runsViewModel, runRepository)
    }

    /**
     * Creates a [SettingsViewModel] backed by [settingsRepository] with all 5 Health Connect scopes granted.
     *
     * @param settingsRepository In-memory [FakeSettingsRepository] supplying user preferences.
     * @return Configured [SettingsViewModel] with refreshed `AVAILABLE` + `5/5` granted permissions.
     */
    private fun createGrantedSettingsViewModel(
        settingsRepository: FakeSettingsRepository,
    ): SettingsViewModel {
        val gateway = FakeSettingsHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
        return SettingsViewModel(
            settingsRepository = settingsRepository,
            healthConnectManager = HealthConnectManager(gateway = gateway),
        ).also { vm -> vm.refreshHealthPermissions() }
    }

    /**
     * Mounts [FitApp] inside [FitTheme] connected to [fixture] and records `hostView` for PNG inspection.
     *
     * @param fixture Backing [Phase2UiFixture] supplying `SettingsViewModel`, `RunsViewModel`, and NRC counter.
     * @param darkTheme Whether dark Material 3 color tokens should be applied.
     */
    private fun mountPhase2FitApp(
        fixture: Phase2UiFixture,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    runsViewModel = fixture.runsViewModel,
                    onLaunchNrc = { fixture.nrcLaunchCount += 1 },
                )
            }
        }
    }

    /**
     * Mounts [RunDetailScreen] directly inside a light [FitTheme] [Surface] for edge-case scorecard testing.
     *
     * @param run [AnalyzedRun] snapshot to render.
     */
    private fun mountShortEmptyHrRunDetail(run: AnalyzedRun) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = false) {
                Surface {
                    RunDetailScreen(
                        run = run,
                        settings = UserSettings(),
                        onBackClick = {},
                        onSaveAnnotation = { _, _ -> },
                    )
                }
            }
        }
    }

    /**
     * Builds a realistic 38-minute (`2,280s`) outdoor Zone 2 [RawRunRecord] with 1 Hz heart-rate and
     * speed streams achieving `85%` time in Zone 2 (`126–144 BPM`) and `3.2%` `Pa:HR` cardiac drift.
     *
     * @return Seeded 38-minute [RawRunRecord] in the current Monday–Sunday ISO week.
     */
    private fun buildZone2OutdoorRun38Min(): RawRunRecord {
        val endMillis = ZONE2_38M_START_EPOCH_MILLIS + (ZONE2_38M_DURATION_SECONDS * MILLIS_PER_SECOND)
        return RawRunRecord(
            sessionId = ZONE2_38M_SESSION_ID,
            title = "Morning Zone 2 Park Loop",
            startTimeEpochMillis = ZONE2_38M_START_EPOCH_MILLIS,
            endTimeEpochMillis = endMillis,
            distanceMeters = ZONE2_38M_DISTANCE_METERS,
            heartRateSamples = buildOneHertzHeartRateSeries(
                startEpochMillis = ZONE2_38M_START_EPOCH_MILLIS,
                durationSeconds = ZONE2_38M_DURATION_SECONDS,
                bpmForSecond = ::resolveZone2RunBpmAtSecond,
            ),
            speedSamples = buildOneHertzSpeedSeries(
                startEpochMillis = ZONE2_38M_START_EPOCH_MILLIS,
                durationSeconds = ZONE2_38M_DURATION_SECONDS,
                speedForSecond = ::resolveZone2RunSpeedAtSecond,
            ),
        )
    }

    /**
     * Resolves the 1 Hz heart-rate reading at [offsetSeconds] for the 38-minute Zone 2 outdoor run.
     *
     * @param offsetSeconds Elapsed whole seconds from session start (`0 until 2280`).
     * @return Simulated optical heart-rate value in beats per minute.
     */
    private fun resolveZone2RunBpmAtSecond(offsetSeconds: Int): Int = when {
        offsetSeconds < ZONE2_38M_WARMUP_BELOW_SECONDS -> ZONE2_38M_WARMUP_BPM
        offsetSeconds < ZONE2_38M_MIDPOINT_SECOND -> ZONE2_38M_FIRST_HALF_BPM
        offsetSeconds < ZONE2_38M_FINAL_CREST_START_SECOND -> ZONE2_38M_SECOND_HALF_BPM
        else -> ZONE2_38M_CREST_BPM
    }

    /**
     * Resolves the 1 Hz running speed at [offsetSeconds] for the 38-minute Zone 2 outdoor run.
     *
     * @param offsetSeconds Elapsed whole seconds from session start (`0 until 2280`).
     * @return Simulated GPS speed in meters per second.
     */
    private fun resolveZone2RunSpeedAtSecond(offsetSeconds: Int): Double =
        if (offsetSeconds < ZONE2_38M_MIDPOINT_SECOND) {
            ZONE2_38M_FIRST_HALF_SPEED_MPS
        } else {
            ZONE2_38M_SECOND_HALF_SPEED_MPS
        }

    /**
     * Builds a realistic 24-minute (`1,440s`) easy recovery [RawRunRecord] in the same ISO week
     * with 1 Hz heart-rate and speed streams.
     *
     * @return Seeded 24-minute [RawRunRecord] recorded earlier in the current ISO week.
     */
    private fun buildEasyRecoveryRun24Min(): RawRunRecord {
        val endMillis = EASY_24M_START_EPOCH_MILLIS + (EASY_24M_DURATION_SECONDS * MILLIS_PER_SECOND)
        return RawRunRecord(
            sessionId = EASY_24M_SESSION_ID,
            title = "Easy Recovery Shakeout",
            startTimeEpochMillis = EASY_24M_START_EPOCH_MILLIS,
            endTimeEpochMillis = endMillis,
            distanceMeters = EASY_24M_DISTANCE_METERS,
            heartRateSamples = buildOneHertzHeartRateSeries(
                startEpochMillis = EASY_24M_START_EPOCH_MILLIS,
                durationSeconds = EASY_24M_DURATION_SECONDS,
                bpmForSecond = ::resolveRecoveryRunBpmAtSecond,
            ),
            speedSamples = buildOneHertzSpeedSeries(
                startEpochMillis = EASY_24M_START_EPOCH_MILLIS,
                durationSeconds = EASY_24M_DURATION_SECONDS,
                speedForSecond = { EASY_24M_SPEED_MPS },
            ),
        )
    }

    /**
     * Resolves the 1 Hz heart-rate reading at [offsetSeconds] for the 24-minute recovery run.
     *
     * @param offsetSeconds Elapsed whole seconds from session start (`0 until 1440`).
     * @return Simulated optical heart-rate value in beats per minute.
     */
    private fun resolveRecoveryRunBpmAtSecond(offsetSeconds: Int): Int = when {
        offsetSeconds < EASY_24M_WARMUP_BELOW_SECONDS -> EASY_24M_WARMUP_BPM
        offsetSeconds < EASY_24M_MIDPOINT_SECOND -> EASY_24M_FIRST_HALF_BPM
        else -> EASY_24M_SECOND_HALF_BPM
    }

    /**
     * Analyzes a 12-minute (`720s`) run with `0` heart-rate samples (`ZoneBreakdown(0, 0, 0)` and
     * `cardiacDrift = null`) via [AerobicAnalyzer.analyzeRun].
     *
     * @return Analyzed 12-minute [AnalyzedRun] lacking heart-rate and cardiac drift telemetry.
     */
    private fun buildShortEmptyHrAnalyzedRun12Min(): AnalyzedRun {
        val rawShortRun = RawRunRecord(
            sessionId = SHORT_12M_SESSION_ID,
            title = "Quick Shakeout Jog",
            startTimeEpochMillis = SHORT_12M_START_EPOCH_MILLIS,
            endTimeEpochMillis = SHORT_12M_START_EPOCH_MILLIS + (SHORT_12M_DURATION_SECONDS * MILLIS_PER_SECOND),
            distanceMeters = SHORT_12M_DISTANCE_METERS,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
        )
        return AerobicAnalyzer.analyzeRun(
            raw = rawShortRun,
            floorBpm = UserSettings.DEFAULT_FLOOR_BPM,
            ceilingBpm = UserSettings.DEFAULT_CEILING_BPM,
        )
    }

    /**
     * Generates a 1 Hz [HeartRateSamplePoint] stream starting at [startEpochMillis] for [durationSeconds].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Number of 1-second heart-rate samples to generate.
     * @param bpmForSecond Function mapping each elapsed second offset to a BPM reading.
     * @return Chronologically ordered 1 Hz [HeartRateSamplePoint] list.
     */
    private fun buildOneHertzHeartRateSeries(
        startEpochMillis: Long,
        durationSeconds: Int,
        bpmForSecond: (Int) -> Int,
    ): List<HeartRateSamplePoint> = List(durationSeconds) { offsetSeconds ->
        HeartRateSamplePoint(
            timestampEpochMillis = startEpochMillis + (offsetSeconds * MILLIS_PER_SECOND),
            bpm = bpmForSecond(offsetSeconds),
        )
    }

    /**
     * Generates a 1 Hz [SpeedSamplePoint] stream starting at [startEpochMillis] for [durationSeconds].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Number of 1-second speed samples to generate.
     * @param speedForSecond Function mapping each elapsed second offset to speed in `m/s`.
     * @return Chronologically ordered 1 Hz [SpeedSamplePoint] list.
     */
    private fun buildOneHertzSpeedSeries(
        startEpochMillis: Long,
        durationSeconds: Int,
        speedForSecond: (Int) -> Double,
    ): List<SpeedSamplePoint> = List(durationSeconds) { offsetSeconds ->
        SpeedSamplePoint(
            timestampEpochMillis = startEpochMillis + (offsetSeconds * MILLIS_PER_SECOND),
            metersPerSecond = speedForSecond(offsetSeconds),
        )
    }

    /**
     * Captures the root Compose surface PNG and semantics dump under `build/ui_inspection/phase2/`.
     *
     * @param name Base file stem (without extension) for the exported `.png` and `.semantics.txt` artifacts.
     */
    private fun saveScreenInspection(name: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView?.rootView ?: hostView) { "Host view missing for $name" }
        assertTrue("Expected positive view width for $name", view.width > 0)
        assertTrue("Expected positive view height for $name", view.height > 0)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))

        val pngFile = File("$INSPECTION_DIR_PATH/$name.png")
        pngFile.parentFile?.mkdirs()
        FileOutputStream(pngFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        val semanticsFile = File("$INSPECTION_DIR_PATH/$name.semantics.txt")
        semanticsFile.writeText(composeRule.onRoot().printToString())
    }

    /**
     * Bundles real Phase 2 presentation and repository instances with an NRC launch counter.
     *
     * @property settingsViewModel Real [SettingsViewModel] managing Zone 2 bounds and [RunningStage].
     * @property runsViewModel Real [RunsViewModel] orchestrating aerobic analysis and annotations.
     * @property runRepository Real [OfflineFirstRunRepository] coordinating run sync and annotations.
     * @property nrcLaunchCount Number of times 1-tap Nike Run Club launch callbacks were invoked.
     */
    private class Phase2UiFixture(
        val settingsViewModel: SettingsViewModel,
        val runsViewModel: RunsViewModel,
        val runRepository: OfflineFirstRunRepository,
        var nrcLaunchCount: Int = 0,
    )

    /**
     * Deterministic in-memory [HealthConnectRunSource] returning seeded [RawRunRecord] fixtures.
     *
     * @property runsToReturn Seeded Health Connect running records filtered by `[startTimeMillis, endTimeMillis]`.
     */
    private class FakePhase2HealthConnectRunSource(
        var runsToReturn: List<RawRunRecord> = emptyList(),
    ) : HealthConnectRunSource {

        /**
         * Returns seeded runs whose start timestamps fall within `[startTimeMillis, endTimeMillis]`.
         *
         * @param startTimeMillis Inclusive lower epoch bound in milliseconds.
         * @param endTimeMillis Inclusive upper epoch bound in milliseconds.
         */
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runsToReturn.filter { record ->
            record.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    /**
     * Synchronous `StateFlow`-backed [RunAnnotationDao] test double for deterministic UI recomposition.
     */
    private class InMemoryRunAnnotationDao : RunAnnotationDao {

        /** Backing map of persisted [RunAnnotationEntity] rows keyed by `sessionId`. */
        private val entitiesBySessionId = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())

        /**
         * Continuously emits all persisted [RunAnnotationEntity] rows whenever [entitiesBySessionId] updates.
         */
        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> =
            entitiesBySessionId.map { entries -> entries.values.toList() }

        /**
         * Fetches the stored [RunAnnotationEntity] matching [sessionId], or `null` when absent.
         *
         * @param sessionId Unique Health Connect exercise session identifier.
         */
        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? =
            entitiesBySessionId.value[sessionId]

        /**
         * Inserts or replaces [entity] keyed by `entity.sessionId`.
         *
         * @param entity Run annotation snapshot to persist in memory.
         */
        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            entitiesBySessionId.value = entitiesBySessionId.value + (entity.sessionId to entity)
        }
    }

    /**
     * Deterministic timestamps, physiological telemetry constants, and inspection paths for Phase 2 UI tests.
     */
    companion object {
        /** Relative directory under `:app` where Phase 2 PNG screenshots and semantics trees are written. */
        private const val INSPECTION_DIR_PATH = "build/ui_inspection/phase2"

        /** Lossless PNG compression quality passed to [Bitmap.compress]. */
        private const val FULL_PNG_QUALITY = 100

        /** Milliseconds per whole second (`1,000`) for 1 Hz sample spacing. */
        private const val MILLIS_PER_SECOND = 1_000L

        /** Expected invocation count after tapping a 1-tap Nike Run Club launch button once. */
        private const val EXPECTED_SINGLE_NRC_LAUNCH = 1

        /** Expected zero tracked heart-rate seconds for an empty-HR short run. */
        private const val EXPECTED_EMPTY_TRACKED_SECONDS = 0L

        /** Qualitative post-run note entered during the dark-mode annotation test. */
        private const val NRC_FARTLEK_NOTES = "NRC Fartlek Guided Run"

        /** Reference UTC time zone ensuring deterministic Monday–Sunday ISO week calculations. */
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")

        /** Fixed reference clock (`Wednesday, 2026-11-25T18:00:00Z`) inside ISO week `2026-11-23..2026-11-29`. */
        private val FIXED_NOW_EPOCH_MILLIS: Long = Instant.parse("2026-11-25T18:00:00Z").toEpochMilli()

        /** Session ID for the seeded 38-minute Zone 2 outdoor run (`latestRun`). */
        private const val ZONE2_38M_SESSION_ID = "hc_run_38m_z2"

        /** Start timestamp (`Wednesday, 2026-11-25T15:00:00Z`) for the 38-minute Zone 2 run. */
        private val ZONE2_38M_START_EPOCH_MILLIS: Long = Instant.parse("2026-11-25T15:00:00Z").toEpochMilli()

        /** Total duration in seconds (`38 min = 2,280s`) for the 38-minute Zone 2 run. */
        private const val ZONE2_38M_DURATION_SECONDS = 2_280

        /** Total distance in meters (`5.44 km`) for the 38-minute Zone 2 run. */
        private const val ZONE2_38M_DISTANCE_METERS = 5_439.0

        /** Initial warm-up seconds (`4 min = 240s`) spent below Zone 2 (`< 126 BPM`). */
        private const val ZONE2_38M_WARMUP_BELOW_SECONDS = 240

        /** Post-warmup midpoint second (`300s + 990s = 1,290s`) splitting first and second active halves. */
        private const val ZONE2_38M_MIDPOINT_SECOND = 1_290

        /** Second offset (`2,178s`) where a final `102s` crest (`145 BPM`) begins, yielding exact `85%` Zone 2. */
        private const val ZONE2_38M_FINAL_CREST_START_SECOND = 2_178

        /** Warm-up heart rate (`120 BPM`) strictly below the `126 BPM` Zone 2 floor. */
        private const val ZONE2_38M_WARMUP_BPM = 120

        /** Steady first-half Zone 2 heart rate (`134 BPM`). */
        private const val ZONE2_38M_FIRST_HALF_BPM = 134

        /** Steady second-half Zone 2 heart rate (`137 BPM`). */
        private const val ZONE2_38M_SECOND_HALF_BPM = 137

        /** Brief closing uphill crest heart rate (`145 BPM`) strictly above the `144 BPM` ceiling. */
        private const val ZONE2_38M_CREST_BPM = 145

        /** First-half running speed (`2.39 m/s`) yielding `~3.2%` `Pa:HR` cardiac drift against second half. */
        private const val ZONE2_38M_FIRST_HALF_SPEED_MPS = 2.39

        /** Second-half running speed (`2.38 m/s`). */
        private const val ZONE2_38M_SECOND_HALF_SPEED_MPS = 2.38

        /** Session ID for the seeded 24-minute easy recovery run earlier in the same ISO week. */
        private const val EASY_24M_SESSION_ID = "hc_run_24m_easy"

        /** Start timestamp (`Monday, 2026-11-23T16:00:00Z`) for the 24-minute easy recovery run. */
        private val EASY_24M_START_EPOCH_MILLIS: Long = Instant.parse("2026-11-23T16:00:00Z").toEpochMilli()

        /** Total duration in seconds (`24 min = 1,440s`) for the easy recovery run. */
        private const val EASY_24M_DURATION_SECONDS = 1_440

        /** Total distance in meters (`3.20 km`) for the 24-minute easy recovery run. */
        private const val EASY_24M_DISTANCE_METERS = 3_196.8

        /** Initial warm-up seconds (`3 min = 180s`) spent below Zone 2 on the 24-minute recovery run. */
        private const val EASY_24M_WARMUP_BELOW_SECONDS = 180

        /** Post-warmup midpoint second (`300s + 570s = 870s`) for the 24-minute recovery run. */
        private const val EASY_24M_MIDPOINT_SECOND = 870

        /** Warm-up heart rate (`118 BPM`) for the 24-minute recovery run. */
        private const val EASY_24M_WARMUP_BPM = 118

        /** First-half Zone 2 heart rate (`130 BPM`) for the 24-minute recovery run. */
        private const val EASY_24M_FIRST_HALF_BPM = 130

        /** Second-half Zone 2 heart rate (`133 BPM`) for the 24-minute recovery run. */
        private const val EASY_24M_SECOND_HALF_BPM = 133

        /** Steady running speed (`2.22 m/s`) for the 24-minute recovery run. */
        private const val EASY_24M_SPEED_MPS = 2.22

        /** Session ID for the 12-minute empty-HR edge-case run. */
        private const val SHORT_12M_SESSION_ID = "hc_run_12m_no_hr"

        /** Start timestamp (`Tuesday, 2026-11-24T16:00:00Z`) for the 12-minute empty-HR run. */
        private val SHORT_12M_START_EPOCH_MILLIS: Long = Instant.parse("2026-11-24T16:00:00Z").toEpochMilli()

        /** Total duration in seconds (`12 min = 720s`, `< 20 min` cardiac drift threshold). */
        private const val SHORT_12M_DURATION_SECONDS = 720L

        /** Total distance in meters (`2.40 km`) for the 12-minute empty-HR run. */
        private const val SHORT_12M_DISTANCE_METERS = 2_400.0

        /** Accessibility font scale (`1.3x`) used to verify chip wrapping and Zone 2 baseline alignment. */
        private const val LARGE_FONT_SCALE = 1.3f

        /** Minimum non-negative pixel coordinate inside the root viewport. */
        private const val ZERO_BOUNDS_PX = 0f

        /** Sub-pixel baseline alignment tolerance (`1px`) for shared-row Zone 2 duration texts. */
        private const val BASELINE_TOLERANCE_PX = 1f
    }
}
