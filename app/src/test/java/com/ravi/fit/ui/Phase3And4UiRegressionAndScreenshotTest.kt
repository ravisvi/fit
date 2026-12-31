package com.ravi.fit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachHttpTransport
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.OfflineFirstCoachRepository
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.local.CoachMessageDao
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.HealthConnectRunSource
import com.ravi.fit.data.runs.OfflineFirstRunRepository
import com.ravi.fit.data.runs.RunDeduplicator
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.adjustCeilingBpm
import com.ravi.fit.data.settings.adjustFloorBpm
import com.ravi.fit.data.settings.adjustWeeklyGoal
import com.ravi.fit.data.settings.sanitizeDynamicModelId
import com.ravi.fit.domain.aerobic.AerobicAnalyzer
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.CadenceSamplePoint
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.LapInterval
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.domain.aerobic.SplitAnalyzer
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.PerKilometerSplitsCard
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end Robolectric + Compose UI regression, semantics, and deterministic Pixel (`411dp × 891dp`,
 * `xxhdpi`, API 34) screenshot inspection suite covering Phases 3 & 4 (`V0-03` + `V0-04`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase3And4UiRegressionAndScreenshotTest {

    /** Compose test rule hosting composables inside a Robolectric-backed activity. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root Android host view captured inside `setContent` for synchronous Skia bitmap rendering. */
    private var hostView: View? = null

    /**
     * Verifies overlapping Fitbit (`com.fitbit.FitbitMobile`) + NRC (`com.nike.plusgps`) sessions
     * deduplicate to `1 / 3 Workouts This Week`, preserve pre-existing alias notes, render per-km
     * splits and Run-vs-Walk durability, and persist edited notes with inline save feedback.
     */
    @Test
    fun duplicateRuns_deduplicateToSingleRun_preserveAliasNotes_renderSplitsDurability_andSaveNotesLight() {
        val fixture = createPhase3And4Fixture(seedAliasNote = true)
        mountPhase3And4FitApp(fixture = fixture, darkTheme = false)

        assertTodayDeduplicatedAdherenceAndCapture()
        openRunsVerifySingleRunWithPercentRunAndOpenDetail(fixture = fixture)
        assertDurabilityAndSplitsCardsAndCapture()
        verifyAliasNoteContinuityAppendAndSaveNotes(fixture = fixture)
    }

    /**
     * Verifies dark-theme Cloud Gemini AI Performance Coach end-to-end: missing-key error handling,
     * 1-tap share brief with splits and durability, Settings API key vault & model switching,
     * multi-turn Run split Q&A, and Strength Hub RIR coaching chips.
     */
    @Test
    fun cloudGeminiCoach_handlesMissingKey_sharesBrief_configuresVault_andCoachesRunAndStrengthDark() {
        val fixture = createPhase3And4Fixture(seedAliasNote = true)
        mountPhase3And4FitApp(fixture = fixture, darkTheme = true)

        verifyMissingKeyBannerAndShareBriefOnRunDetail(fixture = fixture)
        configureApiKeyAndModelInSettingsAndCapture(fixture = fixture)
        reopenRunDetailVerifyCoachDiagnosisAndFollowUpDark(fixture = fixture)
        navigateToStrengthVerifyRirChipsAndCaptureDark(fixture = fixture)
    }

    /**
     * Verifies issue #51: when an API key is configured and DNS fails persistently,
     * `CoachErrorBanner` hides raw hostnames, renders `48dp` Retry and Dismiss buttons instead of
     * `coach_open_settings_button`, re-sends the exact failed prompt on Retry, and clears stale
     * errors on route disposal.
     */
    @Test
    fun coachErrorBanner_showsRetryAndDismissWhenConfigured_recoversOnRetry_andClearsOnRouteDisposal() {
        val fixture = createPhase3And4Fixture(
            seedAliasNote = false,
            initialApiKey = FAKE_VAULT_API_KEY,
            transientRetryDelayMillis = ZERO_LONG,
        )
        mountPhase3And4FitApp(fixture = fixture, darkTheme = false)
        composeRule.onNodeWithTag("today_latest_run_card").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_analyze_button").performScrollTo().assertIsDisplayed()

        enqueueUnknownHostPair(fixture.coachTransport)
        composeRule.onNodeWithTag("coach_chip_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(2, fixture.coachTransport.callCount)

        composeRule.onNodeWithTag("coach_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("generativelanguage.googleapis.com", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Check your internet connection", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_open_settings_button").assertDoesNotExist()
        assertMinTouchTargetHeight("coach_retry_button")
        assertMinTouchTargetHeight("coach_dismiss_error_button")

        composeRule.onNodeWithTag("coach_dismiss_error_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_error_banner").assertDoesNotExist()

        enqueueUnknownHostPair(fixture.coachTransport)
        composeRule.onNodeWithTag("coach_chip_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_error_banner").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("coach_retry_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_error_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("coach_message_1").performScrollTo().assertIsDisplayed()
        assertTrue(fixture.coachTransport.lastRequestJsonBody.contains("why did I need to walk late in this run"))

        enqueueUnknownHostPair(fixture.coachTransport)
        composeRule.onNodeWithTag("coach_chip_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_error_banner").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.onNodeWithTag("today_latest_run_card").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_error_banner").assertDoesNotExist()
    }

    /**
     * Verifies [SplitAnalyzer.sanitizeSessionLaps] clamps out-of-bounds laps, trims overlaps,
     * drops invalid durations, resolves per-km splits from `laps` when `speedSamples` is empty,
     * and wires sanitized laps onto [AnalyzedRun.laps].
     */
    @Test
    fun splitAnalyzerAndAerobicAnalyzer_sanitizesDeviceLaps_andUsesLapsWhenSpeedSamplesEmpty() {
        val messyOverlapRun = buildOverlappingOutOfBoundsLapRunRecord()
        val sanitizedMessy = SplitAnalyzer.sanitizeSessionLaps(messyOverlapRun)
        assertEquals(EXPECTED_SANITIZED_LAP_COUNT, sanitizedMessy.size)
        assertEquals(LAP_RUN_START_MILLIS, sanitizedMessy[ZERO_INT].startTimeEpochMillis)
        assertEquals(LAP_RUN_START_MILLIS + LAP_ONE_DURATION_MILLIS, sanitizedMessy[ZERO_INT].endTimeEpochMillis)
        assertEquals(LAP_RUN_START_MILLIS + LAP_ONE_DURATION_MILLIS, sanitizedMessy[SINGLE_INDEX_OFFSET].startTimeEpochMillis)

        val rawWithLaps = buildLapFallbackRunRecord()
        val sanitizedLaps = SplitAnalyzer.sanitizeSessionLaps(rawWithLaps)
        assertEquals(EXPECTED_SANITIZED_LAP_COUNT, sanitizedLaps.size)
        assertEquals(LAP_RUN_START_MILLIS, sanitizedLaps[ZERO_INT].startTimeEpochMillis)

        val splits = SplitAnalyzer.computeKilometerSplits(rawWithLaps, LAP_Z2_FLOOR_BPM, LAP_Z2_CEILING_BPM)
        assertEquals(EXPECTED_LAP_SPLIT_COUNT, splits.size)
        assertEquals(LAP_ONE_PACE_SEC, splits[ZERO_INT].paceSecondsPerKm)
        assertEquals(EXPECTED_LAP_ONE_AVG_BPM, splits[ZERO_INT].avgHeartRateBpm)
        assertEquals(LAP_ONE_MAX_BPM, splits[ZERO_INT].maxHeartRateBpm)
        assertEquals(LAP_TWO_PACE_SEC, splits[SINGLE_INDEX_OFFSET].paceSecondsPerKm)
        assertTrue(splits[LAP_THIRD_INDEX].isPartialSplit)
        assertEquals(LAP_THREE_PACE_SEC, splits[LAP_THIRD_INDEX].paceSecondsPerKm)

        val durationOnlyLapSplits = SplitAnalyzer.computeKilometerSplits(
            buildDurationOnlyLapFallbackRunRecord(),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        assertEquals(EXPECTED_DURATION_LAP_SPLIT_COUNT, durationOnlyLapSplits.size)

        val analyzed = AerobicAnalyzer.analyzeRun(rawWithLaps, LAP_Z2_FLOOR_BPM, LAP_Z2_CEILING_BPM)
        assertEquals(EXPECTED_SANITIZED_LAP_COUNT, analyzed.laps.size)
    }

    /**
     * Verifies [CoachPromptBuilder.buildWorkoutBrief] appends `### Device-Recorded Laps:` with
     * duration, distance, and derived pace when `laps` is non-empty, and omits it when empty.
     */
    @Test
    fun coachPromptBuilder_includesDeviceRecordedLaps_whenLapsPresent() {
        val runWithLaps = AerobicAnalyzer.analyzeRun(buildLapFallbackRunRecord(), LAP_Z2_FLOOR_BPM, LAP_Z2_CEILING_BPM)
        val contextWithLaps = RunCoachContext(
            run = runWithLaps,
            zone2FloorBpm = LAP_Z2_FLOOR_BPM,
            zone2CeilingBpm = LAP_Z2_CEILING_BPM,
            runningStage = RunningStage.BASE_BUILDER_60M,
            baseBuilderProgress = BaseBuilderProgress(),
            recentRuns = listOf(runWithLaps),
        )
        val briefWithLaps = CoachPromptBuilder.buildWorkoutTelemetryBrief(contextWithLaps)

        assertTrue(briefWithLaps.contains("### Device-Recorded Laps:"))
        assertTrue(briefWithLaps.contains("- Lap 1: 6:00 | 1.00 km | Pace 6:00 /km"))
        assertTrue(briefWithLaps.contains("- Lap 2: 7:00 | 1.00 km | Pace 7:00 /km"))
        assertTrue(briefWithLaps.contains("- Lap 3: 4:00 | 0.50 km | Pace 8:00 /km"))

        val briefWithoutLaps = CoachPromptBuilder.buildWorkoutTelemetryBrief(
            contextWithLaps.copy(run = runWithLaps.copy(laps = emptyList())),
        )
        assertFalse(briefWithoutLaps.contains("### Device-Recorded Laps:"))
    }

    /**
     * Verifies [CoachPromptBuilder.buildWorkoutTelemetryBrief] preserves sub-second precision when
     * computing lap duration and derived pace (e.g., `95_900 ms` / `400 m` -> `1:36` & `4:00 /km`).
     */
    @Test
    fun coachPromptBuilder_preservesSubSecondLapPrecision() {
        val baseRun = AerobicAnalyzer.analyzeRun(buildLapFallbackRunRecord(), LAP_Z2_FLOOR_BPM, LAP_Z2_CEILING_BPM)
        val subSecondLap = LapInterval(
            startTimeEpochMillis = LAP_RUN_START_MILLIS,
            endTimeEpochMillis = LAP_RUN_START_MILLIS + SUBSECOND_TRACK_LAP_MILLIS,
            lengthMeters = SUBSECOND_TRACK_LAP_METERS,
        )
        val brief = CoachPromptBuilder.buildWorkoutTelemetryBrief(
            RunCoachContext(
                run = baseRun.copy(laps = listOf(subSecondLap)),
                zone2FloorBpm = LAP_Z2_FLOOR_BPM,
                zone2CeilingBpm = LAP_Z2_CEILING_BPM,
                runningStage = RunningStage.BASE_BUILDER_60M,
                baseBuilderProgress = BaseBuilderProgress(),
                recentRuns = listOf(baseRun),
            ),
        )
        assertTrue(brief.contains("- Lap 1: 1:36 | 0.40 km | Pace 4:00 /km"))
    }

    /**
     * Verifies auto-laps without a trailing partial lap (`4 × 1000m` `[0..24m]` + `[24m..29m30s]`
     * tail on a `4850m` run) keep `6:00 /km` on `Km 1–4` and emit `Km 5 (0.85 km)` with tail HR.
     */
    @Test
    fun splitAnalyzer_autoLapsWithUnlappedTail_preservesTailTelemetryAndPaces() {
        val splits = SplitAnalyzer.computeKilometerSplits(
            buildAutoLapsWithTailRunRecord(),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        assertEquals(EXPECTED_AUTO_LAP_SPLIT_COUNT, splits.size)
        for (index in ZERO_INT until AUTO_LAP_FULL_COUNT) {
            assertEquals(LAP_ONE_PACE_SEC, splits[index].paceSecondsPerKm)
            assertFalse(splits[index].isPartialSplit)
        }
        val tailSplit = splits[AUTO_LAP_FULL_COUNT]
        assertTrue(tailSplit.isPartialSplit)
        assertEquals(AUTO_LAP_TAIL_METERS, tailSplit.distanceMeters, DISTANCE_ASSERT_TOLERANCE_METERS)
        assertEquals(EXPECTED_AUTO_LAP_TAIL_PACE_SEC, tailSplit.paceSecondsPerKm)
        assertEquals(AUTO_LAP_TAIL_HR_AVG_BPM, tailSplit.avgHeartRateBpm)
        assertEquals(AUTO_LAP_TAIL_HR_MAX_BPM, tailSplit.maxHeartRateBpm)
    }

    /**
     * Verifies a single manual lap `[0..6m]` (`1000m` or `null`) inside a `30m` `5000m` speed-less
     * run expands across `[0..30m]` without compressing all `5.0 km` into the first `6m`.
     */
    @Test
    fun splitAnalyzer_singleManualLapInLongerRun_expandsAcrossFullSession() {
        val measuredManualSplits = SplitAnalyzer.computeKilometerSplits(
            buildSingleManualLapRunRecord(manualLapLengthMeters = FULL_KM_METERS),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        val unmeasuredManualSplits = SplitAnalyzer.computeKilometerSplits(
            buildSingleManualLapRunRecord(manualLapLengthMeters = null),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        listOf(measuredManualSplits, unmeasuredManualSplits).forEach { splits ->
            assertEquals(EXPECTED_MANUAL_LAP_SPLIT_COUNT, splits.size)
            splits.forEach { split ->
                assertEquals(LAP_ONE_PACE_SEC, split.paceSecondsPerKm)
                assertFalse(split.isPartialSplit)
            }
        }
    }

    /**
     * Verifies a `2s` stop-button tail with minor GPS overshoot (`10,080m` or `10,040m` across
     * `10 × 1000m` laps) caps unmeasured gap speed so the `2s` tail never becomes a bogus split.
     */
    @Test
    fun splitAnalyzer_stopButtonTailWithGpsOvershoot_capsGapSpeedWithoutBogusSplit() {
        val overshootSplits = SplitAnalyzer.computeKilometerSplits(
            buildStopButtonOvershootRunRecord(TEN_K_OVERSHOOT_METERS),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        assertEquals(EXPECTED_TEN_K_FULL_COUNT, overshootSplits.count { split -> !split.isPartialSplit })
        val trailingPartial = overshootSplits.last()
        assertTrue(trailingPartial.isPartialSplit)
        assertTrue(trailingPartial.durationSeconds >= MIN_REALISTIC_PARTIAL_DURATION_SEC)
        assertTrue((trailingPartial.paceSecondsPerKm ?: ZERO_INT) >= MIN_REALISTIC_PARTIAL_PACE_SEC)

        val subThresholdSplits = SplitAnalyzer.computeKilometerSplits(
            buildStopButtonOvershootRunRecord(TEN_K_SUB_THRESHOLD_METERS),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        assertEquals(EXPECTED_TEN_K_FULL_COUNT, subThresholdSplits.size)
    }

    /**
     * Verifies mixed `lengthMeters` (`null` + measured) when `officialDistanceMeters == null`
     * still emits splits from measured laps totaling `>= 50.0 m`.
     */
    @Test
    fun splitAnalyzer_mixedLapLengthsWithoutOfficialDistance_keepsMeasuredLaps() {
        val splits = SplitAnalyzer.computeKilometerSplits(
            buildMixedLapWithoutOfficialDistanceRunRecord(),
            LAP_Z2_FLOOR_BPM,
            LAP_Z2_CEILING_BPM,
        )
        assertEquals(EXPECTED_LAP_SPLIT_COUNT, splits.size)
        assertEquals(LAP_ONE_PACE_SEC, splits[ZERO_INT].paceSecondsPerKm)
        assertEquals(LAP_ONE_PACE_SEC, splits[SINGLE_INDEX_OFFSET].paceSecondsPerKm)
        assertTrue(splits[LAP_THIRD_INDEX].isPartialSplit)
        assertEquals(LAP_PARTIAL_METERS, splits[LAP_THIRD_INDEX].distanceMeters, DISTANCE_ASSERT_TOLERANCE_METERS)
    }

    /**
     * Verifies [PerKilometerSplitsCard] renders `Avg / Max BPM` and `% Z2` on two compact lines
     * with clean `-- / -- BPM` / `--% Z2` fallback and zero text clipping at `1.3x` font scale.
     */
    @Test
    fun perKilometerSplitsCard_displaysAvgAndMaxBpmWithoutClipping_atLargeFontScale() {
        val sampleSplits = buildLargeFontSampleSplits()
        composeRule.setContent {
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = LARGE_FONT_SCALE),
            ) {
                FitTheme(darkTheme = false) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.padding(SPLIT_CARD_TEST_PADDING_DP.dp)) {
                            PerKilometerSplitsCard(splits = sampleSplits)
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithText("135 / 148 BPM").assertIsDisplayed()
        composeRule.onNodeWithText("94% Z2").assertIsDisplayed()
        composeRule.onNodeWithText("-- BPM").assertIsDisplayed()
        composeRule.onNodeWithText("--% Z2").assertIsDisplayed()
        assertNoSplitTextVisualOverflow()
        capturePixelScreenshot(SHOT_07_SPLITS_LARGE_FONT_LIGHT)
    }

    /**
     * Builds two [KilometerSplit] samples (one with full HR/cadence and one partial split with
     * unrecorded HR) for large-font `PerKilometerSplitsCard` rendering and overflow tests.
     */
    private fun buildLargeFontSampleSplits(): List<KilometerSplit> = listOf(
        KilometerSplit(
            kilometerIndex = SINGLE_INDEX_OFFSET,
            distanceMeters = FULL_KM_METERS,
            durationSeconds = LAP_ONE_DURATION_MILLIS / MILLIS_PER_SECOND,
            paceSecondsPerKm = LAP_ONE_PACE_SEC,
            avgHeartRateBpm = SPLIT_CARD_AVG_BPM,
            maxHeartRateBpm = SPLIT_CARD_MAX_BPM,
            inZone2Percent = SPLIT_CARD_Z2_PCT,
            avgCadenceSpm = STEADY_RUN_CADENCE_SPM.toInt(),
            runningPercent = FULL_PERCENT_INT,
        ),
        KilometerSplit(
            kilometerIndex = LAP_THIRD_INDEX,
            distanceMeters = LAP_PARTIAL_METERS,
            durationSeconds = LAP_THREE_DURATION_MILLIS / MILLIS_PER_SECOND,
            paceSecondsPerKm = LAP_THREE_PACE_SEC,
            avgHeartRateBpm = null,
            maxHeartRateBpm = null,
            inZone2Percent = ZERO_INT,
            avgCadenceSpm = null,
            runningPercent = FULL_PERCENT_INT,
            isPartialSplit = true,
        ),
    )

    /**
     * Asserts `TodayScreen` shows `"1 / 3 Workouts This Week"` for the deduplicated run and captures
     * `01_phase3_today_dedup_1of3_light.png`.
     */
    private fun assertTodayDeduplicatedAdherenceAndCapture() {
        composeRule.onNodeWithTag("hc_banner").assertDoesNotExist()
        composeRule.onNodeWithText("1/3 · Share ↗").assertIsDisplayed()
        capturePixelScreenshot(SHOT_01_TODAY_DEDUP_LIGHT)
    }

    /**
     * Navigates to `RunsScreen`, verifies only the canonical Fitbit run card exists with `"% Run"`,
     * confirms the NRC duplicate card is absent, and opens `RunDetailScreen`.
     *
     * @param fixture Active [Phase3And4UiFixture] exposing the real [RunsViewModel].
     */
    private fun openRunsVerifySingleRunWithPercentRunAndOpenDetail(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("nav_runs").performClick()
        assertEquals(EXPECTED_SINGLE_DEDUP_RUN_COUNT, fixture.runsViewModel.uiState.value.analyzedRuns.size)
        composeRule.onNodeWithTag("run_card_$NRC_DUPLICATE_SESSION_ID").assertDoesNotExist()
        composeRule.onNodeWithTag("run_card_$FITBIT_CANONICAL_SESSION_ID").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("% Run", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_card_$FITBIT_CANONICAL_SESSION_ID").performScrollTo().performClick()
    }

    /**
     * Checks `run_walk_durability_card` on `Overview`, switches to `Km Splits` to verify
     * `run_splits_card` and per-kilometer split rows, returns to `Overview`, and captures
     * `02_phase3_run_detail_splits_durability_light.png`.
     */
    private fun assertDurabilityAndSplitsCardsAndCapture() {
        composeRule.onNodeWithTag("run_walk_durability_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Run vs. Walk Durability").assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_tab_KM_SPLITS").performClick()
        composeRule.onNodeWithTag("run_splits_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("split_row_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("129 / 134 BPM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("split_row_4").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("split_row_5").performScrollTo().assertIsDisplayed()
        capturePixelScreenshot(SHOT_02_RUN_DETAIL_SPLITS_LIGHT)
        composeRule.onNodeWithTag("run_detail_tab_OVERVIEW").performClick()
    }

    /**
     * Verifies the pre-seeded NRC alias note loads into `run_notes_input`, appends text, checks
     * `"Unsaved changes — tap Save Notes"`, saves, verifies `"Notes Saved ✓"` + `"Saved to on-device run log ✓"`,
     * and captures `03_phase3_run_detail_notes_saved_light.png`.
     *
     * @param fixture Active [Phase3And4UiFixture] holding [RunsViewModel] for persistence verification.
     */
    private fun verifyAliasNoteContinuityAppendAndSaveNotes(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("run_notes_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_notes_input").assertTextContains(ALIAS_PREEXISTING_NOTE, substring = true)
        composeRule.onNodeWithTag("run_notes_status_text")
            .performScrollTo()
            .assertTextEquals(SAVED_NOTES_STATUS_TEXT)

        composeRule.onNodeWithTag("run_notes_input").performTextReplacement(UPDATED_ALIAS_RUN_NOTE)
        composeRule.onNodeWithTag("run_notes_status_text")
            .performScrollTo()
            .assertTextEquals(UNSAVED_NOTES_STATUS_TEXT)

        composeRule.onNodeWithTag("save_run_notes_button").performScrollTo().performClick()
        composeRule.onNodeWithText(SAVED_NOTES_BUTTON_LABEL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_notes_status_text")
            .performScrollTo()
            .assertTextEquals(SAVED_NOTES_STATUS_TEXT)
        assertEquals(UPDATED_ALIAS_RUN_NOTE, fixture.runsViewModel.findRun(FITBIT_CANONICAL_SESSION_ID)?.notes)
        assertEquals(UPDATED_ALIAS_RUN_NOTE, fixture.runsViewModel.findRun(NRC_DUPLICATE_SESSION_ID)?.notes)
        capturePixelScreenshot(SHOT_03_RUN_DETAIL_NOTES_SAVED_LIGHT)
    }

    /**
     * Opens `RunDetailScreen`, clicks `coach_analyze_button` before an API key exists to verify
     * `coach_error_banner`, then clicks `coach_share_gemini_button` and inspects the shared brief.
     *
     * @param fixture Active [Phase3And4UiFixture] recording HTTP calls and shared text payloads.
     */
    private fun verifyMissingKeyBannerAndShareBriefOnRunDetail(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("today_latest_run_card").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_analyze_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("coach_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_open_settings_button").performScrollTo().assertIsDisplayed()
        assertEquals(ZERO_INT, fixture.coachTransport.callCount)

        composeRule.onNodeWithTag("coach_share_gemini_button").performScrollTo().performClick()
        assertEquals(SINGLE_INDEX_OFFSET, fixture.sharedGeminiBriefs.size)
        assertSharedTelemetryBriefContainsSplitsAndDurability(sharedBrief = fixture.sharedGeminiBriefs.single())
    }

    /**
     * Verifies [sharedBrief] includes structured Run-vs-Walk durability metrics and per-km splits.
     *
     * @param sharedBrief Formatted plain-text workout brief emitted via `onShareText`.
     */
    private fun assertSharedTelemetryBriefContainsSplitsAndDurability(sharedBrief: String) {
        assertTrue(sharedBrief.contains("Act as my personal hybrid running & strength coach."))
        assertTrue(sharedBrief.contains("Run vs. Walk Durability:"))
        assertTrue(sharedBrief.contains("% Running"))
        assertTrue(sharedBrief.contains("Sustained Walk Breaks:"))
        assertTrue(sharedBrief.contains("### Per-Kilometer Splits:"))
        assertTrue(sharedBrief.contains("- Km 1: Pace"))
        assertTrue(sharedBrief.contains("- Km 4: Pace"))
        assertTrue(sharedBrief.contains("### Device-Recorded Laps:"))
        assertTrue(sharedBrief.contains("- Lap 1:"))
    }

    /**
     * Navigates to `Settings`, opens the AI Coach drill-down sheet, saves an in-memory encrypted
     * key, switches models via the dynamic dropdown (`gemini-3-flash-preview` -> `gemini-4-hydrogen`),
     * captures `04_phase4_settings_ai_coach_vault_dark.png`, and closes the sheet.
     *
     * @param fixture Active [Phase3And4UiFixture] exposing [SettingsViewModel] and [InMemoryApiKeyVault].
     */
    private fun configureApiKeyAndModelInSettingsAndCapture(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("nav_settings").assertIsSelected()

        composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().performClick()
        composeRule.onNodeWithTag("ai_coach_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_api_key_input").performScrollTo().performTextInput(FAKE_VAULT_API_KEY)
        composeRule.onNodeWithTag("save_gemini_key_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("ai_key_status_label")
            .performScrollTo()
            .assertTextContains(EXPECTED_MASKED_KEY_TAIL, substring = true)

        composeRule.onNodeWithTag("coach_model_dropdown_trigger").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_model_option_${GeminiCoachModel.GEMINI_2_5_FLASH.modelId}").performClick()
        assertEquals(GeminiCoachModel.GEMINI_2_5_FLASH, fixture.settingsViewModel.uiState.value.settings.coachModel)

        composeRule.onNodeWithTag("coach_model_dropdown_trigger").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_model_option_${GeminiCoachModel.GEMINI_2_5_PRO.modelId}").performClick()
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO, fixture.settingsViewModel.uiState.value.settings.coachModel)

        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()
        composeRule.onNodeWithTag("ai_coach_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().assertIsDisplayed()
        capturePixelScreenshot(SHOT_04_SETTINGS_VAULT_DARK)
    }

    /**
     * Returns to `RunDetailScreen`, runs initial AI Coach split analysis (`coach_message_1`), sends
     * a follow-up question (`coach_message_2` / `coach_message_3`), and captures dark chat screenshot.
     *
     * @param fixture Active [Phase3And4UiFixture] tracking outbound Gemini transport calls.
     */
    private fun reopenRunDetailVerifyCoachDiagnosisAndFollowUpDark(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("run_card_$FITBIT_CANONICAL_SESSION_ID").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("coach_analyze_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("coach_error_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("coach_message_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(RUN_DIAGNOSIS_KEY_PHRASE, substring = true).performScrollTo().assertIsDisplayed()
        assertFalse(fixture.coachTransport.lastEndpointUrl.contains(FAKE_VAULT_API_KEY))
        assertTrue(fixture.coachTransport.lastEndpointUrl.endsWith("/gemini-4-hydrogen:generateContent"))

        composeRule.onNodeWithTag("coach_question_input").performScrollTo().performTextInput(RUN_FOLLOW_UP_QUESTION)
        composeRule.onNodeWithTag("coach_send_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_message_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_message_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(RUN_FOLLOW_UP_KEY_PHRASE, substring = true).performScrollTo().assertIsDisplayed()
        capturePixelScreenshot(SHOT_05_RUN_COACH_CHAT_DARK)
    }

    /**
     * Navigates to the `Strength` tab, scrolls to `workout_coach_card`, verifies `"RIR & Fatigue"`
     * and `"Next Lift Loads"` chips render and work, and captures `06_phase4_strength_hub_coach_dark.png`.
     *
     * @param fixture Active [Phase3And4UiFixture] tracking total Gemini transport calls.
     */
    private fun navigateToStrengthVerifyRirChipsAndCaptureDark(fixture: Phase3And4UiFixture) {
        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsSelected()

        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("RIR & Fatigue").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Next Lift Loads").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("coach_chip_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_message_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(STRENGTH_RIR_KEY_PHRASE, substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("coach_chip_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_message_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(STRENGTH_LOADS_KEY_PHRASE, substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(EXPECTED_TOTAL_COACH_HTTP_CALLS, fixture.coachTransport.callCount)
        capturePixelScreenshot(SHOT_06_STRENGTH_COACH_DARK)
    }

    /**
     * Constructs an isolated [Phase3And4UiFixture] wired to real `RunsViewModel`, `SettingsViewModel`,
     * `CoachViewModel`, `OfflineFirstRunRepository`, and `OfflineFirstCoachRepository`.
     *
     * @param seedAliasNote Whether to pre-seed an athlete note under [NRC_DUPLICATE_SESSION_ID].
     * @return Populated [Phase3And4UiFixture] ready for UI mounting.
     */
    private fun createPhase3And4Fixture(
        seedAliasNote: Boolean,
        initialApiKey: String? = null,
        transientRetryDelayMillis: Long = DEFAULT_TEST_RETRY_DELAY_MILLIS,
    ): Phase3And4UiFixture {
        val settingsRepository = InMemoryPhase3And4SettingsRepository()
        val apiKeyVault = InMemoryApiKeyVault(initialKey = initialApiKey)
        val settingsViewModel = createGrantedSettingsViewModel(settingsRepository, apiKeyVault)
        val initialAnnotations = if (seedAliasNote) buildPreSeededAliasAnnotationMap() else emptyMap()
        val annotationDao = FakeAnnotationDao(initialEntities = initialAnnotations)
        val runSource = FakeRunSource(
            runsToReturn = listOf(buildCanonicalFitbitRun34Min(), buildOverlappingNrcDuplicateRun34Min()),
        )
        val runRepository = OfflineFirstRunRepository(runSource, annotationDao) { FIXED_NOW_EPOCH_MILLIS }
        val runsViewModel = RunsViewModel(
            runRepository = runRepository,
            settingsRepository = settingsRepository,
            clockMillis = { FIXED_NOW_EPOCH_MILLIS },
            zoneId = UTC_ZONE,
            computeDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
        ).also { vm -> vm.syncRuns() }
        val coachTransport = FakeCoachHttpTransport()
        val coachViewModel = createCoachViewModel(
            settingsRepository = settingsRepository,
            apiKeyVault = apiKeyVault,
            coachTransport = coachTransport,
            transientRetryDelayMillis = transientRetryDelayMillis,
        )
        return Phase3And4UiFixture(settingsViewModel, runsViewModel, coachViewModel, coachTransport)
    }

    /**
     * Creates a [CoachViewModel] backed by [OfflineFirstCoachRepository], [InMemoryCoachMessageDao],
     * [GeminiCoachClient], [apiKeyVault], and [coachTransport] with a monotonically advancing clock.
     *
     * @param settingsRepository Repository providing model selection and athlete profile context.
     * @param apiKeyVault In-memory [ApiKeyVault] shared with [SettingsViewModel].
     * @param coachTransport Fake [CoachHttpTransport] returning deterministic JSON replies.
     * @param transientRetryDelayMillis Delay before retrying transient DNS failures in [GeminiCoachClient].
     * @return Configured [CoachViewModel].
     */
    private fun createCoachViewModel(
        settingsRepository: SettingsRepository,
        apiKeyVault: ApiKeyVault,
        coachTransport: FakeCoachHttpTransport,
        transientRetryDelayMillis: Long = DEFAULT_TEST_RETRY_DELAY_MILLIS,
    ): CoachViewModel {
        var advancingClockMillis = FIXED_NOW_EPOCH_MILLIS
        val coachRepository = OfflineFirstCoachRepository(
            coachMessageDao = InMemoryCoachMessageDao(),
            geminiCoachClient = GeminiCoachClient(
                apiKeyVault = apiKeyVault,
                transport = coachTransport,
                transientRetryDelayMillis = transientRetryDelayMillis,
            ),
            clockMillis = {
                advancingClockMillis += MILLIS_PER_SECOND
                advancingClockMillis
            },
        )
        return CoachViewModel(
            coachRepository = coachRepository,
            settingsRepository = settingsRepository,
            apiKeyVault = apiKeyVault,
        )
    }

    /**
     * Enqueues two [UnknownHostException] failures (initial attempt + 1 bounded retry) onto [transport].
     *
     * @param transport Fake transport under test.
     */
    private fun enqueueUnknownHostPair(transport: FakeCoachHttpTransport) {
        val rawError =
            "Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname"
        transport.nextFailures.addLast(UnknownHostException(rawError))
        transport.nextFailures.addLast(UnknownHostException(rawError))
    }

    /**
     * Asserts that the composable tagged [tag] is displayed and meets the 48dp minimum touch target height.
     *
     * @param tag Compose semantics `testTag` of the interactive control.
     */
    private fun assertMinTouchTargetHeight(tag: String) {
        val node = composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().fetchSemanticsNode()
        val heightDp = with(composeRule.density) { node.size.height.toDp().value }
        assertTrue("Expected $tag height >= 48dp, got ${heightDp}dp", heightDp >= MIN_TOUCH_TARGET_DP)
    }

    /**
     * Builds the pre-seeded [RunAnnotationEntity] map keyed by [NRC_DUPLICATE_SESSION_ID] to verify
     * cross-origin alias note continuity after deduplication.
     *
     * @return Single-entry map containing the athlete's note stored under the NRC duplicate session ID.
     */
    private fun buildPreSeededAliasAnnotationMap(): Map<String, RunAnnotationEntity> = mapOf(
        NRC_DUPLICATE_SESSION_ID to RunAnnotationEntity(
            sessionId = NRC_DUPLICATE_SESSION_ID,
            runTagName = RunTag.EASY_Z2.name,
            notes = ALIAS_PREEXISTING_NOTE,
            updatedAtEpochMillis = INITIAL_ALIAS_NOTE_UPDATED_MILLIS,
        ),
    )

    /**
     * Creates a [SettingsViewModel] with all 7 Health Connect permissions granted and shared [apiKeyVault].
     *
     * @param settingsRepository In-memory [SettingsRepository] storing user preferences.
     * @param apiKeyVault In-memory [ApiKeyVault] managing API key state.
     * @return Configured [SettingsViewModel] with refreshed Health Connect state.
     */
    private fun createGrantedSettingsViewModel(
        settingsRepository: SettingsRepository,
        apiKeyVault: ApiKeyVault,
    ): SettingsViewModel {
        val gateway = FakeGrantedHealthConnectGateway()
        return SettingsViewModel(
            settingsRepository = settingsRepository,
            healthConnectManager = HealthConnectManager(gateway = gateway),
            apiKeyVault = apiKeyVault,
        ).also { vm -> vm.refreshHealthPermissions() }
    }

    /**
     * Mounts [FitApp] inside [FitTheme] connected to [fixture] and captures `hostView = LocalView.current`.
     *
     * @param fixture Backing [Phase3And4UiFixture] providing real ViewModels and callback recorders.
     * @param darkTheme Whether dark Material 3 theme tokens should be rendered.
     */
    private fun mountPhase3And4FitApp(
        fixture: Phase3And4UiFixture,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    runsViewModel = fixture.runsViewModel,
                    coachViewModel = fixture.coachViewModel,
                    onShareText = { text -> fixture.sharedGeminiBriefs.add(text) },
                )
            }
        }
    }

    /**
     * Builds today's canonical 34-minute (`2,040s`) Fitbit Watch run (`com.fitbit.FitbitMobile`)
     * with 1 Hz speed, heart-rate, and step-cadence samples including a 4-minute late walk break.
     *
     * @return Canonical [RawRunRecord] producing 5 kilometer splits and `88%` running durability.
     */
    private fun buildCanonicalFitbitRun34Min(): RawRunRecord {
        val endMillis = RUN_34M_START_EPOCH_MILLIS + (RUN_34M_DURATION_SECONDS * MILLIS_PER_SECOND)
        return RawRunRecord(
            sessionId = FITBIT_CANONICAL_SESSION_ID,
            title = "Afternoon Zone 2 Park Run",
            startTimeEpochMillis = RUN_34M_START_EPOCH_MILLIS,
            endTimeEpochMillis = endMillis,
            distanceMeters = RUN_34M_DISTANCE_METERS,
            dataOriginPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            elevationGainMeters = RUN_34M_ELEVATION_GAIN_METERS,
            heartRateSamples = buildOneHertzHeartRateSeries(
                startEpochMillis = RUN_34M_START_EPOCH_MILLIS,
                durationSeconds = RUN_34M_DURATION_SECONDS,
                bpmForSecond = ::resolveFitbitRunBpmAtSecond,
            ),
            speedSamples = buildOneHertzSpeedSeries(
                startEpochMillis = RUN_34M_START_EPOCH_MILLIS,
                durationSeconds = RUN_34M_DURATION_SECONDS,
                speedForSecond = ::resolveFitbitRunSpeedAtSecond,
            ),
            cadenceSamples = buildOneHertzCadenceSeries(
                startEpochMillis = RUN_34M_START_EPOCH_MILLIS,
                durationSeconds = RUN_34M_DURATION_SECONDS,
                spmForSecond = ::resolveFitbitRunCadenceAtSecond,
            ),
            laps = buildCanonicalFitbitLaps34Min(endMillis),
        )
    }

    /**
     * Builds two device-recorded lap segments covering the 34-minute Fitbit run for end-to-end
     * [AnalyzedRun.laps] and [CoachPromptBuilder] telemetry brief verification.
     *
     * @param endEpochMillis Session end UTC timestamp in milliseconds.
     * @return Two-lap chronological [LapInterval] list.
     */
    private fun buildCanonicalFitbitLaps34Min(endEpochMillis: Long): List<LapInterval> {
        val midpointMillis = RUN_34M_START_EPOCH_MILLIS + (MIDPOINT_SECOND * MILLIS_PER_SECOND)
        return listOf(
            LapInterval(RUN_34M_START_EPOCH_MILLIS, midpointMillis, CANONICAL_LAP_ONE_METERS),
            LapInterval(midpointMillis, endEpochMillis, RUN_34M_DISTANCE_METERS - CANONICAL_LAP_ONE_METERS),
        )
    }

    /**
     * Builds a [RawRunRecord] with out-of-order, out-of-bounds, overlapping, and zero-duration
     * [LapInterval] entries to verify [SplitAnalyzer.sanitizeSessionLaps] clamping and trimming.
     */
    private fun buildOverlappingOutOfBoundsLapRunRecord(): RawRunRecord {
        val lap1Start = LAP_RUN_START_MILLIS
        val lap1End = lap1Start + LAP_ONE_DURATION_MILLIS
        val lap2End = lap1End + LAP_TWO_DURATION_MILLIS
        val lap3End = lap2End + LAP_THREE_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "lap-messy-sanitize-run",
            title = "Messy Laps Run",
            startTimeEpochMillis = lap1Start,
            endTimeEpochMillis = lap3End,
            distanceMeters = LAP_TOTAL_DISTANCE_METERS,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
            laps = listOf(
                LapInterval(lap1End - LAP_OVERLAP_MILLIS, lap2End, FULL_KM_METERS),
                LapInterval(lap1Start - LAP_OUT_OF_BOUNDS_OFFSET_MILLIS, lap1End, FULL_KM_METERS),
                LapInterval(lap2End, lap2End, ZERO_DOUBLE),
                LapInterval(lap2End, lap3End + LAP_OUT_OF_BOUNDS_OFFSET_MILLIS, LAP_PARTIAL_METERS),
            ),
        )
    }

    /**
     * Builds a speed-less [RawRunRecord] with out-of-order and zero-duration noise laps whose
     * valid laps cover `[0..360s]`, `[360..780s]`, and `[780..1020s]` at `1000m / 1000m / 500m`.
     *
     * @return [RawRunRecord] containing `3` valid sanitized laps totaling `2.50 km`.
     */
    private fun buildLapFallbackRunRecord(): RawRunRecord {
        val lap1Start = LAP_RUN_START_MILLIS
        val lap1End = lap1Start + LAP_ONE_DURATION_MILLIS
        val lap2End = lap1End + LAP_TWO_DURATION_MILLIS
        val lap3End = lap2End + LAP_THREE_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "lap-fallback-run",
            title = "Lap-Only Zone 2 Run",
            startTimeEpochMillis = lap1Start,
            endTimeEpochMillis = lap3End,
            distanceMeters = LAP_TOTAL_DISTANCE_METERS,
            heartRateSamples = listOf(
                HeartRateSamplePoint(lap1Start + MILLIS_PER_SECOND, LAP_ONE_START_BPM),
                HeartRateSamplePoint(lap1Start + LAP_HALF_OFFSET_MILLIS, LAP_ONE_MAX_BPM),
                HeartRateSamplePoint(lap1End + MILLIS_PER_SECOND, LAP_TWO_AVG_BPM),
                HeartRateSamplePoint(lap2End + MILLIS_PER_SECOND, LAP_TWO_AVG_BPM),
            ),
            speedSamples = emptyList(),
            laps = listOf(
                LapInterval(lap1End, lap2End, FULL_KM_METERS),
                LapInterval(lap1Start, lap1End, FULL_KM_METERS),
                LapInterval(lap2End, lap2End, ZERO_DOUBLE),
                LapInterval(lap2End, lap3End, LAP_PARTIAL_METERS),
            ),
        )
    }

    /**
     * Builds a speed-less [RawRunRecord] whose sanitized laps omit `lengthMeters` so
     * [SplitAnalyzer] distributes `distanceMeters` proportionally by lap duration.
     *
     * @return [RawRunRecord] with `2` equal-duration unmeasured laps totaling `2.00 km`.
     */
    private fun buildDurationOnlyLapFallbackRunRecord(): RawRunRecord {
        val start = LAP_RUN_START_MILLIS
        val mid = start + LAP_ONE_DURATION_MILLIS
        val end = mid + LAP_ONE_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "lap-duration-only-run",
            title = "Duration Lap Run",
            startTimeEpochMillis = start,
            endTimeEpochMillis = end,
            distanceMeters = LAP_DURATION_ONLY_DISTANCE_METERS,
            heartRateSamples = listOf(HeartRateSamplePoint(start + MILLIS_PER_SECOND, LAP_ONE_START_BPM)),
            speedSamples = emptyList(),
            laps = listOf(
                LapInterval(start, mid, null),
                LapInterval(mid, end, null),
            ),
        )
    }

    /**
     * Builds a `4850m` speed-less run with `4 × 1000m` auto-laps `[0..24m]` plus an un-lapped
     * `[24m..29m30s]` tail carrying late-run HR samples.
     *
     * @return [RawRunRecord] exercising trailing unmeasured-tail allocation.
     */
    private fun buildAutoLapsWithTailRunRecord(): RawRunRecord {
        val start = LAP_RUN_START_MILLIS
        val laps = List(AUTO_LAP_FULL_COUNT) { index ->
            val lapStart = start + (index * LAP_ONE_DURATION_MILLIS)
            LapInterval(lapStart, lapStart + LAP_ONE_DURATION_MILLIS, FULL_KM_METERS)
        }
        val autoLapsEnd = start + (AUTO_LAP_FULL_COUNT * LAP_ONE_DURATION_MILLIS)
        val sessionEnd = autoLapsEnd + AUTO_LAP_TAIL_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "auto-laps-with-tail-run",
            title = "Auto-Laps With Tail",
            startTimeEpochMillis = start,
            endTimeEpochMillis = sessionEnd,
            distanceMeters = AUTO_LAP_TOTAL_DISTANCE_METERS,
            heartRateSamples = listOf(
                HeartRateSamplePoint(start + MILLIS_PER_SECOND, LAP_ONE_START_BPM),
                HeartRateSamplePoint(autoLapsEnd + AUTO_LAP_TAIL_HR_OFFSET_ONE_MILLIS, AUTO_LAP_TAIL_HR_FIRST_BPM),
                HeartRateSamplePoint(autoLapsEnd + AUTO_LAP_TAIL_HR_OFFSET_TWO_MILLIS, AUTO_LAP_TAIL_HR_MAX_BPM),
            ),
            speedSamples = emptyList(),
            laps = laps,
        )
    }

    /**
     * Builds a `30m` (`5000m`) speed-less run containing only a single manual lap `[0..6m]`.
     *
     * @param manualLapLengthMeters Optional distance recorded on the single manual lap.
     * @return [RawRunRecord] exercising full-session expansion around a single manual lap.
     */
    private fun buildSingleManualLapRunRecord(manualLapLengthMeters: Double?): RawRunRecord {
        val start = LAP_RUN_START_MILLIS
        val manualLapEnd = start + LAP_ONE_DURATION_MILLIS
        val sessionEnd = start + MANUAL_LAP_SESSION_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "single-manual-lap-run",
            title = "Single Manual Lap",
            startTimeEpochMillis = start,
            endTimeEpochMillis = sessionEnd,
            distanceMeters = MANUAL_LAP_SESSION_DISTANCE_METERS,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
            laps = listOf(LapInterval(start, manualLapEnd, manualLapLengthMeters)),
        )
    }

    /**
     * Builds a speed-less `10 × 1000m` auto-lap run (`[0..60m]`) followed by a `2s` stop-button
     * tail `[60m..60m02s]` with official distance [officialDistanceMeters].
     *
     * @param officialDistanceMeters Session-level official distance including GPS overshoot.
     * @return [RawRunRecord] exercising unmeasured gap speed capping.
     */
    private fun buildStopButtonOvershootRunRecord(officialDistanceMeters: Double): RawRunRecord {
        val start = LAP_RUN_START_MILLIS
        val laps = List(EXPECTED_TEN_K_FULL_COUNT) { index ->
            val lapStart = start + (index * LAP_ONE_DURATION_MILLIS)
            LapInterval(lapStart, lapStart + LAP_ONE_DURATION_MILLIS, FULL_KM_METERS)
        }
        val sessionEnd = start + (EXPECTED_TEN_K_FULL_COUNT * LAP_ONE_DURATION_MILLIS) + STOP_BUTTON_TAIL_MILLIS
        return RawRunRecord(
            sessionId = "stop-button-overshoot-run",
            title = "10K Stop-Button Overshoot",
            startTimeEpochMillis = start,
            endTimeEpochMillis = sessionEnd,
            distanceMeters = officialDistanceMeters,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
            laps = laps,
        )
    }

    /**
     * Builds a speed-less run with `officialDistanceMeters == null` mixing measured laps
     * (`1000m`, `1000m`, `500m`) and an unmeasured cooldown lap (`lengthMeters = null`).
     *
     * @return [RawRunRecord] verifying measured laps remain intact without session distance.
     */
    private fun buildMixedLapWithoutOfficialDistanceRunRecord(): RawRunRecord {
        val start = LAP_RUN_START_MILLIS
        val lap1End = start + LAP_ONE_DURATION_MILLIS
        val lap2End = lap1End + LAP_ONE_DURATION_MILLIS
        val lap3End = lap2End + LAP_THREE_DURATION_MILLIS
        val cooldownEnd = lap3End + LAP_THREE_DURATION_MILLIS
        return RawRunRecord(
            sessionId = "mixed-laps-no-official-distance",
            title = "Mixed Laps No Total Distance",
            startTimeEpochMillis = start,
            endTimeEpochMillis = cooldownEnd,
            distanceMeters = null,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
            laps = listOf(
                LapInterval(start, lap1End, FULL_KM_METERS),
                LapInterval(lap1End, lap2End, FULL_KM_METERS),
                LapInterval(lap2End, lap3End, LAP_PARTIAL_METERS),
                LapInterval(lap3End, cooldownEnd, null),
            ),
        )
    }

    /**
     * Asserts no text node inside the active Compose tree exceeds its layout width or wraps the
     * `"Avg / Max BPM"` cell onto multiple lines at `1.3x` font scale.
     */
    private fun assertNoSplitTextVisualOverflow() {
        val rootNode = composeRule.onRoot().fetchSemanticsNode()
        val stack = ArrayDeque(listOf(rootNode))
        while (stack.isNotEmpty()) {
            val node = stack.removeFirst()
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            if (action != null) {
                val results = mutableListOf<TextLayoutResult>()
                action.action?.invoke(results)
                results.forEach { layout ->
                    val labelText = layout.layoutInput.text.text
                    val lineClipped = (ZERO_INT until layout.lineCount).any { line ->
                        (layout.getLineRight(line) - layout.getLineLeft(line)) - layout.size.width > TEXT_CLIP_EPSILON_PX
                    }
                    assertFalse("Unexpected horizontal clipping on split text: $labelText", lineClipped)
                    if (labelText.endsWith("BPM") || labelText.endsWith("/km") || labelText.endsWith("%")) {
                        assertEquals("Expected single-line split cell for '$labelText'", SINGLE_INDEX_OFFSET, layout.lineCount)
                    }
                }
            }
            node.children.forEach { child -> stack.addLast(child) }
        }
    }

    /**
     * Builds the overlapping Nike Run Club (`com.nike.plusgps`) duplicate recording of the exact
     * same 34-minute run under [NRC_DUPLICATE_SESSION_ID].
     *
     * @return Overlapping secondary [RawRunRecord] merged into [FITBIT_CANONICAL_SESSION_ID].
     */
    private fun buildOverlappingNrcDuplicateRun34Min(): RawRunRecord {
        val startMillis = RUN_34M_START_EPOCH_MILLIS + NRC_START_OFFSET_MILLIS
        val endMillis = RUN_34M_START_EPOCH_MILLIS + (RUN_34M_DURATION_SECONDS * MILLIS_PER_SECOND)
        return RawRunRecord(
            sessionId = NRC_DUPLICATE_SESSION_ID,
            title = "NRC 34-Min Easy Guided Run",
            startTimeEpochMillis = startMillis,
            endTimeEpochMillis = endMillis,
            distanceMeters = NRC_DUPLICATE_DISTANCE_METERS,
            dataOriginPackage = RunDeduplicator.NRC_PACKAGE_NAME,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
        )
    }

    /**
     * Resolves 1 Hz optical heart-rate BPM at [offsetSeconds] for the 34-minute Fitbit run.
     *
     * @param offsetSeconds Elapsed whole seconds from run start (`0 until 2040`).
     * @return Simulated heart rate in beats per minute.
     */
    private fun resolveFitbitRunBpmAtSecond(offsetSeconds: Int): Int = when {
        offsetSeconds < WARMUP_END_SECOND -> WARMUP_BPM
        offsetSeconds < MIDPOINT_SECOND -> FIRST_HALF_Z2_BPM
        offsetSeconds < WALK_BREAK_START_SECOND -> PRE_WALK_Z2_BPM
        offsetSeconds < WALK_BREAK_END_SECOND -> WALK_RECOVERY_BPM
        else -> CLOSING_RUN_BPM
    }

    /**
     * Resolves 1 Hz GPS speed (`m/s`) at [offsetSeconds], dropping below `1.95 m/s` during Km 4 walking.
     *
     * @param offsetSeconds Elapsed whole seconds from run start (`0 until 2040`).
     * @return Simulated speed in meters per second.
     */
    private fun resolveFitbitRunSpeedAtSecond(offsetSeconds: Int): Double = when {
        offsetSeconds < WALK_BREAK_START_SECOND -> STEADY_RUN_SPEED_MPS
        offsetSeconds < WALK_BREAK_END_SECOND -> LATE_WALK_SPEED_MPS
        else -> CLOSING_RUN_SPEED_MPS
    }

    /**
     * Resolves 1 Hz step cadence (`spm`) at [offsetSeconds], reflecting running vs. walking cadence.
     *
     * @param offsetSeconds Elapsed whole seconds from run start (`0 until 2040`).
     * @return Simulated step rate in steps per minute.
     */
    private fun resolveFitbitRunCadenceAtSecond(offsetSeconds: Int): Double = when {
        offsetSeconds < WALK_BREAK_START_SECOND -> STEADY_RUN_CADENCE_SPM
        offsetSeconds < WALK_BREAK_END_SECOND -> LATE_WALK_CADENCE_SPM
        else -> CLOSING_RUN_CADENCE_SPM
    }

    /**
     * Generates a 1 Hz [HeartRateSamplePoint] series starting at [startEpochMillis] for [durationSeconds].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Number of 1-second samples to generate.
     * @param bpmForSecond Mapper resolving BPM for each elapsed second.
     * @return Chronological list of [HeartRateSamplePoint] items.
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
     * Generates a 1 Hz [SpeedSamplePoint] series starting at [startEpochMillis] for [durationSeconds].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Number of 1-second samples to generate.
     * @param speedForSecond Mapper resolving speed (`m/s`) for each elapsed second.
     * @return Chronological list of [SpeedSamplePoint] items.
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
     * Generates a 1 Hz [CadenceSamplePoint] series starting at [startEpochMillis] for [durationSeconds].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Number of 1-second samples to generate.
     * @param spmForSecond Mapper resolving cadence (`spm`) for each elapsed second.
     * @return Chronological list of [CadenceSamplePoint] items.
     */
    private fun buildOneHertzCadenceSeries(
        startEpochMillis: Long,
        durationSeconds: Int,
        spmForSecond: (Int) -> Double,
    ): List<CadenceSamplePoint> = List(durationSeconds) { offsetSeconds ->
        CadenceSamplePoint(
            timestampEpochMillis = startEpochMillis + (offsetSeconds * MILLIS_PER_SECOND),
            stepsPerMinute = spmForSecond(offsetSeconds),
        )
    }

    /**
     * Renders `hostView` synchronously via `hostView.draw(Canvas(bitmap))` into
     * `build/reports/phase3_4_screenshots/[pngFileName]` and verifies non-zero dimensions and non-blank pixels.
     *
     * @param pngFileName Target `.png` filename inside `build/reports/phase3_4_screenshots/`.
     */
    private fun capturePixelScreenshot(pngFileName: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView) { "Expected captured hostView for $pngFileName" }
        assertTrue("Expected non-zero hostView width for $pngFileName", view.width > ZERO_INT)
        assertTrue("Expected non-zero hostView height for $pngFileName", view.height > ZERO_INT)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        assertNonBlankRenderedBitmap(bitmap = bitmap, pngFileName = pngFileName)

        val reportDir = File(SCREENSHOT_REPORT_DIR_PATH).apply { mkdirs() }
        val pngFile = File(reportDir, pngFileName)
        FileOutputStream(pngFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        assertTrue("Expected non-empty PNG output for $pngFileName", pngFile.isFile && pngFile.length() > ZERO_LONG)
        val semanticsFile = File(reportDir, pngFileName.removeSuffix(PNG_SUFFIX) + SEMANTICS_SUFFIX)
        semanticsFile.writeText(composeRule.onRoot().printToString())
    }

    /**
     * Verifies [bitmap] has positive Pixel dimensions and contains multiple distinct opaque rendered colors.
     *
     * @param bitmap Synchronously drawn Skia [Bitmap] to inspect.
     * @param pngFileName Screenshot filename included in failure diagnostics.
     */
    private fun assertNonBlankRenderedBitmap(
        bitmap: Bitmap,
        pngFileName: String,
    ) {
        assertTrue("Bitmap width must be positive for $pngFileName", bitmap.width > ZERO_INT)
        assertTrue("Bitmap height must be positive for $pngFileName", bitmap.height > ZERO_INT)
        val distinctColors = HashSet<Int>()
        var opaquePixelCount = ZERO_INT
        for (gridX in ZERO_INT until PIXEL_GRID_SAMPLES) {
            val x = (gridX * (bitmap.width - SINGLE_INDEX_OFFSET)) / (PIXEL_GRID_SAMPLES - SINGLE_INDEX_OFFSET)
            for (gridY in ZERO_INT until PIXEL_GRID_SAMPLES) {
                val y = (gridY * (bitmap.height - SINGLE_INDEX_OFFSET)) / (PIXEL_GRID_SAMPLES - SINGLE_INDEX_OFFSET)
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) > ZERO_INT) {
                    opaquePixelCount += SINGLE_INDEX_OFFSET
                    distinctColors.add(color)
                }
            }
        }
        assertTrue("Expected opaque rendered pixels in $pngFileName", opaquePixelCount > ZERO_INT)
        assertTrue(
            "Expected non-blank UI with >= $MIN_DISTINCT_COLORS colors in $pngFileName, got ${distinctColors.size}",
            distinctColors.size >= MIN_DISTINCT_COLORS,
        )
    }

    /**
     * Bundles real Phase 3 & 4 ViewModels alongside fake transport and share-intent capture list.
     *
     * @property settingsViewModel Real [SettingsViewModel] managing settings, Health Connect, and key vault.
     * @property runsViewModel Real [RunsViewModel] managing run deduplication, splits, durability, and notes.
     * @property coachViewModel Real [CoachViewModel] driving Running & Strength Cloud Gemini coaching.
     * @property coachTransport Fake [FakeCoachHttpTransport] recording Gemini REST requests.
     * @property sharedGeminiBriefs Captured workout brief strings emitted by `onShareText`.
     */
    private class Phase3And4UiFixture(
        val settingsViewModel: SettingsViewModel,
        val runsViewModel: RunsViewModel,
        val coachViewModel: CoachViewModel,
        val coachTransport: FakeCoachHttpTransport,
        val sharedGeminiBriefs: MutableList<String> = mutableListOf(),
    )

    /**
     * In-memory [HealthConnectRunSource] returning overlapping multi-origin [RawRunRecord] fixtures.
     *
     * @property runsToReturn Seeded Health Connect running records filtered by query time bounds.
     */
    private class FakeRunSource(
        val runsToReturn: List<RawRunRecord>,
    ) : HealthConnectRunSource {

        /**
         * Filters [runsToReturn] to records starting inclusively between [startTimeMillis] and [endTimeMillis].
         *
         * @param startTimeMillis Lower inclusive query timestamp in milliseconds.
         * @param endTimeMillis Upper inclusive query timestamp in milliseconds.
         */
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runsToReturn.filter { record ->
            record.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    /**
     * `StateFlow`-backed [RunAnnotationDao] supporting pre-seeded alias session notes and live upserts.
     *
     * @param initialEntities Initial [RunAnnotationEntity] map keyed by `sessionId`.
     */
    private class FakeAnnotationDao(
        initialEntities: Map<String, RunAnnotationEntity> = emptyMap(),
    ) : RunAnnotationDao {

        /** Reactive map of stored [RunAnnotationEntity] rows keyed by `sessionId`. */
        private val entitiesFlow = MutableStateFlow(initialEntities)

        /** Streams all persisted [RunAnnotationEntity] rows whenever [entitiesFlow] changes. */
        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> =
            entitiesFlow.map { map -> map.values.toList() }

        /**
         * Returns the [RunAnnotationEntity] matching [sessionId], or `null` when absent.
         *
         * @param sessionId Health Connect exercise session identifier.
         */
        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? =
            entitiesFlow.value[sessionId]

        /**
         * Inserts or replaces [entity] keyed by `entity.sessionId`.
         *
         * @param entity Run annotation entity to store.
         */
        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            entitiesFlow.value = entitiesFlow.value + (entity.sessionId to entity)
        }
    }

    /**
     * Complete in-memory [SettingsRepository] supporting Zone 2 bounds, stage, weekly goal,
     * [GeminiCoachModel] switching, and athlete profile persistence.
     *
     * @param initialSettings Starting [UserSettings] snapshot.
     */
    private class InMemoryPhase3And4SettingsRepository(
        initialSettings: UserSettings = UserSettings(),
    ) : SettingsRepository {

        /** Backing [MutableStateFlow] holding current [UserSettings]. */
        private val state = MutableStateFlow(initialSettings)

        /** Continuous stream of [UserSettings] updates. */
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

        /**
         * Adjusts Zone 2 floor BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateFloorBpm(deltaBpm: Int) {
            state.update { current -> adjustFloorBpm(current, deltaBpm) }
        }

        /**
         * Adjusts Zone 2 ceiling BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateCeilingBpm(deltaBpm: Int) {
            state.update { current -> adjustCeilingBpm(current, deltaBpm) }
        }

        /** Restores Zone 2 bounds to `126–144 BPM`. */
        override suspend fun resetZoneToDefault() {
            state.update { current ->
                current.copy(
                    zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM,
                    zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM,
                )
            }
        }

        /**
         * Adjusts weekly workout goal by [deltaSessions].
         *
         * @param deltaSessions Signed session delta.
         */
        override suspend fun updateWeeklyGoal(deltaSessions: Int) {
            state.update { current -> adjustWeeklyGoal(current, deltaSessions) }
        }

        /**
         * Updates active [RunningStage] to [stage].
         *
         * @param stage Selected [RunningStage].
         */
        override suspend fun updateRunningStage(stage: RunningStage) {
            state.update { current -> current.copy(runningStage = stage) }
        }

        /**
         * Updates active [GeminiCoachModel] preset to [model].
         *
         * @param model Selected [GeminiCoachModel].
         */
        override suspend fun updateCoachModel(model: GeminiCoachModel) {
            state.update { current ->
                current.copy(coachModel = model, selectedCoachModelId = model.modelId)
            }
        }

        /**
         * Updates active dynamic Gemini model ID to [modelId] and keeps [GeminiCoachModel] synced.
         *
         * @param modelId Selected dynamic model identifier (`"auto"` or slug).
         */
        override suspend fun updateSelectedCoachModelId(modelId: String) {
            val cleaned = sanitizeDynamicModelId(modelId)
            state.update { current ->
                current.copy(
                    selectedCoachModelId = cleaned,
                    coachModel = GeminiCoachModel.fromModelId(cleaned),
                )
            }
        }

        /**
         * Updates persisted athlete profile context to [profileSummary].
         *
         * @param profileSummary Athlete profile summary text.
         */
        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val sanitized = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { current -> current.copy(athleteProfileSummary = sanitized) }
        }
    }

    /**
     * In-memory [HealthConnectGateway] reporting `AVAILABLE` with all required permissions granted.
     */
    private class FakeGrantedHealthConnectGateway : HealthConnectGateway {
        /** Reports [HealthConnectAvailability.AVAILABLE]. */
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

        /** Returns all 7 required Health Connect permissions. */
        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * In-memory [ApiKeyVault] double tracking key configuration and masked suffix reactively.
     *
     * @param initialKey Optional initial API key string, or `null` when unconfigured.
     */
    private class InMemoryApiKeyVault(
        initialKey: String?,
    ) : ApiKeyVault {
        private var storedKey: String? = initialKey
        private val mutableStatus = MutableStateFlow(computeStatus())

        /** Reactive [ApiKeyVaultStatus] observed by Settings and Coach ViewModels. */
        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

        /** Returns the active trimmed API key, or `null` when unconfigured. */
        override fun resolveActiveApiKey(): String? = storedKey

        /**
         * Stores [rawApiKey] in memory and emits [ApiKeySource.ENCRYPTED_ON_DEVICE] status.
         *
         * @param rawApiKey Raw key string entered in Settings.
         */
        override fun saveUserApiKey(rawApiKey: String) {
            storedKey = rawApiKey.trim().takeIf(String::isNotEmpty)
            mutableStatus.value = computeStatus()
        }

        /** Clears any stored key and reverts to [ApiKeySource.NOT_CONFIGURED]. */
        override fun clearUserApiKey() {
            storedKey = null
            mutableStatus.value = computeStatus()
        }

        /** Computes masked [ApiKeyVaultStatus] from [storedKey]. */
        private fun computeStatus(): ApiKeyVaultStatus {
            val key = storedKey ?: return ApiKeyVaultStatus()
            return ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
        }
    }

    /**
     * In-memory [CoachMessageDao] storing per-workout multi-turn conversation threads reactively.
     */
    private class InMemoryCoachMessageDao : CoachMessageDao {
        private var nextRowId: Long = INITIAL_DAO_ROW_ID
        private val messagesFlow = MutableStateFlow<List<CoachMessageEntity>>(emptyList())

        /** Streams all persisted [CoachMessageEntity] items in chronological order. */
        override fun observeAllMessages(): Flow<List<CoachMessageEntity>> = messagesFlow

        /**
         * Streams persisted messages matching [workoutKey].
         *
         * @param workoutKey Scoped workout key.
         */
        override fun observeMessagesForWorkout(workoutKey: String): Flow<List<CoachMessageEntity>> =
            messagesFlow.map { list -> list.filter { entity -> entity.workoutKey == workoutKey } }

        /**
         * Returns persisted messages matching any key in [workoutKeys].
         *
         * @param workoutKeys Candidate canonical and alias workout keys.
         */
        override suspend fun getMessagesForWorkoutKeys(workoutKeys: List<String>): List<CoachMessageEntity> =
            messagesFlow.value.filter { entity -> entity.workoutKey in workoutKeys }

        /**
         * Appends [entity] with a monotonically increasing ID.
         *
         * @param entity Message row to insert.
         * @return Assigned row ID.
         */
        override suspend fun insertMessage(entity: CoachMessageEntity): Long {
            val inserted = entity.copy(id = nextRowId++)
            messagesFlow.value = messagesFlow.value + inserted
            return inserted.id
        }

        /**
         * Deletes messages belonging to any key in [workoutKeys].
         *
         * @param workoutKeys Workout keys to clear.
         */
        override suspend fun deleteMessagesForWorkoutKeys(workoutKeys: List<String>) {
            messagesFlow.value = messagesFlow.value.filterNot { entity -> entity.workoutKey in workoutKeys }
        }
    }

    /**
     * Deterministic [CoachHttpTransport] returning sports-science Gemini JSON payloads for Running
     * and Strength prompts while recording outbound endpoint URLs.
     */
    private class FakeCoachHttpTransport : CoachHttpTransport {
        /** Total HTTPS POST invocations received. */
        var callCount: Int = ZERO_INT

        /** Most recent endpoint URL passed to [postGenerateContent]. */
        var lastEndpointUrl: String = ""

        /** Most recent serialized JSON request payload passed to [postGenerateContent]. */
        var lastRequestJsonBody: String = ""

        /** Optional FIFO queue of network exceptions thrown before falling back to HTTP 200 replies. */
        val nextFailures: ArrayDeque<Exception> = ArrayDeque()

        /**
         * Records request metadata and returns a valid HTTP 200 Gemini JSON candidate response.
         *
         * @param endpointUrl Sanitized Gemini endpoint URL.
         * @param apiKey Secret key transmitted via header.
         * @param requestJsonBody Serialized `generateContent` JSON body.
         * @return Pair of `(200, responseJson)`.
         */
        override suspend fun postGenerateContent(
            endpointUrl: String,
            apiKey: String,
            requestJsonBody: String,
        ): Pair<Int, String> {
            callCount += SINGLE_INDEX_OFFSET
            lastEndpointUrl = endpointUrl
            lastRequestJsonBody = requestJsonBody
            if (nextFailures.isNotEmpty()) {
                throw nextFailures.removeFirst()
            }
            val replyText = selectCoachReply(requestJsonBody)
            return HTTP_STATUS_OK to wrapGeminiCandidateJson(replyText)
        }

        /**
         * Selects a realistic coaching reply matching the workout modality and athlete prompt.
         *
         * @param requestJsonBody Outbound JSON payload containing telemetry and prompt turns.
         */
        private fun selectCoachReply(requestJsonBody: String): String = when {
            requestJsonBody.contains("4-Template Personal Strength Program") &&
                requestJsonBody.contains("exact weights") -> STRENGTH_NEXT_LOADS_REPLY
            requestJsonBody.contains("4-Template Personal Strength Program") -> STRENGTH_RIR_FATIGUE_REPLY
            requestJsonBody.contains(RUN_FOLLOW_UP_QUESTION) -> RUN_FOLLOW_UP_REPLY
            else -> RUN_INITIAL_DIAGNOSIS_REPLY
        }

        /**
         * Serializes [replyText] into a valid Gemini `candidates[0].content.parts[0].text` JSON string.
         *
         * @param replyText Coaching response text.
         */
        private fun wrapGeminiCandidateJson(replyText: String): String {
            val part = JSONObject().put("text", replyText)
            val content = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
            val candidate = JSONObject().put("content", content)
            return JSONObject().put("candidates", JSONArray().put(candidate)).toString()
        }
    }

    /**
     * Deterministic constants, session IDs, physiological telemetry, and screenshot paths for Phases 3 & 4.
     */
    companion object {
        private const val SCREENSHOT_REPORT_DIR_PATH = "build/reports/phase3_4_screenshots"
        private const val PNG_SUFFIX = ".png"
        private const val SEMANTICS_SUFFIX = ".semantics.txt"
        private const val FULL_PNG_QUALITY = 100
        private const val PIXEL_GRID_SAMPLES = 24
        private const val MIN_DISTINCT_COLORS = 2
        private const val ZERO_INT = 0
        private const val ZERO_LONG = 0L
        private const val SINGLE_INDEX_OFFSET = 1
        private const val INITIAL_DAO_ROW_ID = 1L
        private const val HTTP_STATUS_OK = 200
        private const val MILLIS_PER_SECOND = 1_000L
        private const val EXPECTED_SINGLE_DEDUP_RUN_COUNT = 1
        private const val EXPECTED_TOTAL_COACH_HTTP_CALLS = 4
        private const val DEFAULT_TEST_RETRY_DELAY_MILLIS = 2_000L
        private const val MIN_TOUCH_TARGET_DP = 47.9f

        private const val SHOT_01_TODAY_DEDUP_LIGHT = "01_phase3_today_dedup_1of3_light.png"
        private const val SHOT_02_RUN_DETAIL_SPLITS_LIGHT = "02_phase3_run_detail_splits_durability_light.png"
        private const val SHOT_03_RUN_DETAIL_NOTES_SAVED_LIGHT = "03_phase3_run_detail_notes_saved_light.png"
        private const val SHOT_04_SETTINGS_VAULT_DARK = "04_phase4_settings_ai_coach_vault_dark.png"
        private const val SHOT_05_RUN_COACH_CHAT_DARK = "05_phase4_run_detail_coach_chat_dark.png"
        private const val SHOT_06_STRENGTH_COACH_DARK = "06_phase4_strength_hub_coach_dark.png"
        private const val SHOT_07_SPLITS_LARGE_FONT_LIGHT = "07_phase3_splits_avg_max_130font_light.png"

        private const val ZERO_DOUBLE = 0.0
        private const val FULL_KM_METERS = 1_000.0
        private const val LAP_PARTIAL_METERS = 500.0
        private const val LAP_TOTAL_DISTANCE_METERS = 2_500.0
        private const val LAP_DURATION_ONLY_DISTANCE_METERS = 2_000.0
        private const val CANONICAL_LAP_ONE_METERS = 2_256.0
        private const val LAP_RUN_START_MILLIS = 1_795_700_000_000L
        private const val LAP_ONE_DURATION_MILLIS = 360_000L
        private const val LAP_TWO_DURATION_MILLIS = 420_000L
        private const val LAP_THREE_DURATION_MILLIS = 240_000L
        private const val LAP_HALF_OFFSET_MILLIS = 180_000L
        private const val LAP_OVERLAP_MILLIS = 30_000L
        private const val LAP_OUT_OF_BOUNDS_OFFSET_MILLIS = 10_000L
        private const val EXPECTED_SANITIZED_LAP_COUNT = 3
        private const val EXPECTED_LAP_SPLIT_COUNT = 3
        private const val EXPECTED_DURATION_LAP_SPLIT_COUNT = 2
        private const val SUBSECOND_TRACK_LAP_MILLIS = 95_900L
        private const val SUBSECOND_TRACK_LAP_METERS = 400.0
        private const val AUTO_LAP_FULL_COUNT = 4
        private const val EXPECTED_AUTO_LAP_SPLIT_COUNT = 5
        private const val AUTO_LAP_TAIL_DURATION_MILLIS = 330_000L
        private const val AUTO_LAP_TOTAL_DISTANCE_METERS = 4_850.0
        private const val AUTO_LAP_TAIL_METERS = 850.0
        private const val EXPECTED_AUTO_LAP_TAIL_PACE_SEC = 388
        private const val AUTO_LAP_TAIL_HR_OFFSET_ONE_MILLIS = 60_000L
        private const val AUTO_LAP_TAIL_HR_OFFSET_TWO_MILLIS = 240_000L
        private const val AUTO_LAP_TAIL_HR_FIRST_BPM = 141
        private const val AUTO_LAP_TAIL_HR_AVG_BPM = 142
        private const val AUTO_LAP_TAIL_HR_MAX_BPM = 143
        private const val MANUAL_LAP_SESSION_DURATION_MILLIS = 1_800_000L
        private const val MANUAL_LAP_SESSION_DISTANCE_METERS = 5_000.0
        private const val EXPECTED_MANUAL_LAP_SPLIT_COUNT = 5
        private const val EXPECTED_TEN_K_FULL_COUNT = 10
        private const val STOP_BUTTON_TAIL_MILLIS = 2_000L
        private const val TEN_K_OVERSHOOT_METERS = 10_080.0
        private const val TEN_K_SUB_THRESHOLD_METERS = 10_040.0
        private const val MIN_REALISTIC_PARTIAL_DURATION_SEC = 20L
        private const val MIN_REALISTIC_PARTIAL_PACE_SEC = 300
        private const val DISTANCE_ASSERT_TOLERANCE_METERS = 1e-3
        private const val LAP_THIRD_INDEX = 2
        private const val LAP_ONE_PACE_SEC = 360
        private const val LAP_TWO_PACE_SEC = 420
        private const val LAP_THREE_PACE_SEC = 480
        private const val LAP_Z2_FLOOR_BPM = 126
        private const val LAP_Z2_CEILING_BPM = 144
        private const val LAP_ONE_START_BPM = 133
        private const val EXPECTED_LAP_ONE_AVG_BPM = 137
        private const val LAP_ONE_MAX_BPM = 141
        private const val LAP_TWO_AVG_BPM = 138
        private const val SPLIT_CARD_AVG_BPM = 135
        private const val SPLIT_CARD_MAX_BPM = 148
        private const val SPLIT_CARD_Z2_PCT = 94
        private const val FULL_PERCENT_INT = 100
        private const val LARGE_FONT_SCALE = 1.3f
        private const val SPLIT_CARD_TEST_PADDING_DP = 16
        private const val TEXT_CLIP_EPSILON_PX = 2f

        private const val ALIAS_NOTE_AGE_MILLIS = 60_000L
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")
        private val FIXED_NOW_EPOCH_MILLIS: Long = Instant.parse("2026-11-25T18:00:00Z").toEpochMilli()
        private val RUN_34M_START_EPOCH_MILLIS: Long = Instant.parse("2026-11-25T15:00:00Z").toEpochMilli()
        private val INITIAL_ALIAS_NOTE_UPDATED_MILLIS: Long = FIXED_NOW_EPOCH_MILLIS - ALIAS_NOTE_AGE_MILLIS

        private const val FITBIT_CANONICAL_SESSION_ID = "fitbit-run-canonical"
        private const val NRC_DUPLICATE_SESSION_ID = "6497f3ef-bcdc-376c-bb06-87cd629c9261"
        private const val NRC_START_OFFSET_MILLIS = 15_000L

        private const val RUN_34M_DURATION_SECONDS = 2_040
        private const val RUN_34M_DISTANCE_METERS = 4_554.0
        private const val NRC_DUPLICATE_DISTANCE_METERS = 4_510.0
        private const val RUN_34M_ELEVATION_GAIN_METERS = 28.0

        private const val WARMUP_END_SECOND = 180
        private const val MIDPOINT_SECOND = 960
        private const val WALK_BREAK_START_SECOND = 1_560
        private const val WALK_BREAK_END_SECOND = 1_800

        private const val WARMUP_BPM = 122
        private const val FIRST_HALF_Z2_BPM = 134
        private const val PRE_WALK_Z2_BPM = 140
        private const val WALK_RECOVERY_BPM = 132
        private const val CLOSING_RUN_BPM = 139

        private const val STEADY_RUN_SPEED_MPS = 2.35
        private const val LATE_WALK_SPEED_MPS = 1.45
        private const val CLOSING_RUN_SPEED_MPS = 2.25

        private const val STEADY_RUN_CADENCE_SPM = 166.0
        private const val LATE_WALK_CADENCE_SPM = 118.0
        private const val CLOSING_RUN_CADENCE_SPM = 164.0

        private const val ALIAS_PREEXISTING_NOTE = "Mostly walking in Km 4 to cap HR in Zone 2."
        private const val UPDATED_ALIAS_RUN_NOTE =
            "Mostly walking in Km 4 to cap HR in Zone 2. Next run: open Km 1 slower."
        private const val UNSAVED_NOTES_STATUS_TEXT = "Unsaved changes — tap Save Notes"
        private const val SAVED_NOTES_STATUS_TEXT = "Saved to on-device run log ✓"
        private const val SAVED_NOTES_BUTTON_LABEL = "Notes Saved ✓"

        private const val FAKE_VAULT_API_KEY = "test_local_vault_key_9F4B"
        private const val EXPECTED_MASKED_KEY_TAIL = "••••9F4B"

        private const val RUN_DIAGNOSIS_KEY_PHRASE =
            "Split Diagnosis: Km 1–3 opened at 7:05/km, nudging HR to 140 BPM"
        private const val RUN_INITIAL_DIAGNOSIS_REPLY =
            "What Went Well: 91% of your 34:00 run stayed aerobic inside 126–144 BPM.\n" +
                "Split Diagnosis: Km 1–3 opened at 7:05/km, nudging HR to 140 BPM so a 4:00 walk break was needed in Km 4.\n" +
                "Next Run Gameplan: Start Km 1–2 at 7:25/km capped at 136 BPM to push continuous running past 26:00."
        private const val RUN_FOLLOW_UP_QUESTION = "What exact BPM cap should I hold in Km 1?"
        private const val RUN_FOLLOW_UP_KEY_PHRASE = "Cap Km 1–2 at 135 BPM"
        private const val RUN_FOLLOW_UP_REPLY =
            "Cap Km 1–2 at 135 BPM (~7:25/km) so cardiac drift stays under 4% through Km 5."

        private const val STRENGTH_RIR_KEY_PHRASE = "Holding top and working sets at RIR 2"
        private const val STRENGTH_RIR_FATIGUE_REPLY =
            "RIR Check: Holding top and working sets at RIR 2 drives strength gains while sparing CNS recovery for Zone 2 runs."
        private const val STRENGTH_LOADS_KEY_PHRASE = "Add +5 lb on Squat/Deadlift"
        private const val STRENGTH_NEXT_LOADS_REPLY =
            "Next Lift Target: Add +5 lb on Squat/Deadlift or +2.5 lb on Bench/OHP once your top set of 5 finishes cleanly at RIR >= 2."
    }
}
