package com.ravi.fit.ui.runs

import android.content.Context
import android.provider.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachWorkoutKind
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.ui.coach.WorkoutCoachCard
import com.ravi.fit.ui.theme.FitTheme
import org.junit.After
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
 * Focused Robolectric Compose UI regression tests covering PR #3 (`RunsScreen` hairline header,
 * stage dropdown pill, unified Aerobic Engine 3-stat strip, above-the-fold synced run cards with
 * mini Zone 2 bars, subtle `Open NRC ↗` link, `global_feedback_trigger`, `RunDetailScreen` 3-tab
 * segmented control & `2×3` grid, and `WorkoutCoachCard` Gemini Thinking Glow + dynamic model label).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RunsPreRunBriefingUiTest {

    /** Compose rule driving UI under Robolectric Skia rendering. */
    @get:Rule
    val composeRule = createComposeRule()

    private var savedAnimatorScale: Float? = null

    /** Restores any modified `ANIMATOR_DURATION_SCALE` after reduced-motion tests. */
    @After
    fun restoreAnimatorScale() {
        val original = savedAnimatorScale ?: return
        val context = ApplicationProvider.getApplicationContext<Context>()
        runCatching {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, original)
        }
        savedAnimatorScale = null
    }

    /**
     * Verifies `RunsScreen` omits the duplicate Pre-Run Briefing card, renders the stage dropdown
     * pill (`Base → 60m Z2`), Aerobic Engine 3-stat strip, `Open NRC ↗` link, and keeps the first
     * synced run card + mini Zone 2 bar above the `891dp` fold at `1.0x` dark theme.
     */
    @Test
    fun runsScreen_hairlineLayoutAndFirstRunCardStayAboveFoldAtDefaultFontScale() {
        assertRunsHairlineAboveFold(
            darkTheme = true,
            fontScale = DEFAULT_FONT_SCALE,
        )
    }

    /**
     * Verifies `RunsScreen` renders untruncated header controls, `Open NRC ↗`, unified Aerobic
     * Engine 3-stat strip, and keeps the first synced run card above `891dp` at `1.3x` light theme.
     */
    @Test
    fun runsScreen_hairlineLayoutAndFirstRunCardStayAboveFoldAtLargeFontScale() {
        assertRunsHairlineAboveFold(
            darkTheme = false,
            fontScale = LARGE_FONT_SCALE,
        )
    }

    /**
     * Verifies `WorkoutCoachCard` exposes the animated Gemini Thinking Glow when `isLoading == true`,
     * renders dynamic model labels without stale `2.5` copy, and remains reduced-motion safe when
     * `ANIMATOR_DURATION_SCALE == 0f`.
     */
    @Test
    fun workoutCoachCard_thinkingGlow_dynamicModelLabel_andReducedMotionSafe() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        savedAnimatorScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrNull()
        runCatching {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        }
        composeRule.mainClock.autoAdvance = false

        val runContext = RunCoachContext(
            run = buildSampleRun(),
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            runningStage = RunningStage.BASE_BUILDER_60M,
            baseBuilderProgress = BaseBuilderProgress(),
        )
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                Surface {
                    WorkoutCoachCard(
                        context = runContext,
                        messages = emptyList(),
                        isLoading = true,
                        errorMessage = null,
                        apiKeyStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••9A1F"),
                        activeModel = GeminiCoachModel.GEMINI_2_5_PRO,
                        activeModelLabel = "Gemini 4 Carbon (Thinking)",
                        onAskCoach = {},
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("coach_thinking_glow").assertIsDisplayed()
        composeRule.onNodeWithTag("workout_coach_card").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Gemini Coach Thinking"),
        )
        composeRule.onNodeWithText("Gemini 4 Carbon").assertIsDisplayed()
        composeRule.onNodeWithText("2.5", substring = true).assertDoesNotExist()
        assertEquals(CoachWorkoutKind.RUN, runContext.workoutKind)
    }

    /**
     * Mounts [RunsScreen] with the specified theme and [fontScale], verifies duplicate briefing
     * removal, stage dropdown switching, `Open NRC ↗` non-overlap/non-clipping, feedback trigger,
     * mini Zone 2 bar, and above-the-fold first run card.
     */
    private fun assertRunsHairlineAboveFold(
        darkTheme: Boolean,
        fontScale: Float,
    ) {
        var selectedStage = RunningStage.BASE_BUILDER_60M
        var feedbackClicked = 0
        mountRunsScreen(
            darkTheme = darkTheme,
            fontScale = fontScale,
            onSelectRunningStage = { updated -> selectedStage = updated },
            onOpenFeedback = { feedbackClicked += 1 },
        )

        composeRule.onNodeWithTag("runs_top_next_focus_card").assertDoesNotExist()
        composeRule.onNodeWithTag("runs_stage_dropdown_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Base → 60m Z2").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_zone2_target_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_open_nrc_button").assertIsDisplayed()
        composeRule.onNodeWithText("Open NRC ↗").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_aerobic_engine_card").assertIsDisplayed()
        composeRule.onNodeWithText("42 / 60 min").assertIsDisplayed()
        composeRule.onNodeWithText("Z2 Pace").assertIsDisplayed()
        composeRule.onNodeWithText("Drift").assertIsDisplayed()
        composeRule.onNodeWithText("Week Z2").assertIsDisplayed()
        composeRule.onNodeWithText("78m").assertIsDisplayed()
        composeRule.onNodeWithTag("run_mini_zone_bar_$PRIMARY_RUN_ID", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        assertEquals(1, feedbackClicked)

        composeRule.onNodeWithTag("runs_stage_dropdown_pill").performClick()
        composeRule.onNodeWithTag("runs_stage_nrc").performClick()
        assertEquals(RunningStage.NRC_PLAN_LOG, selectedStage)

        assertOpenNrcLinkHasNoClipOrOverlap()
        assertFirstRunCardAboveFold()
    }

    /**
     * Renders [RunsScreen] with realistic synced-run fixtures at [fontScale].
     */
    private fun mountRunsScreen(
        darkTheme: Boolean,
        fontScale: Float,
        onSelectRunningStage: (RunningStage) -> Unit,
        onOpenFeedback: () -> Unit,
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = fontScale,
                ),
            ) {
                FitTheme(darkTheme = darkTheme) {
                    Surface {
                        RunsScreen(
                            settings = UserSettings(runningStage = RunningStage.BASE_BUILDER_60M),
                            healthPermissions = HealthPermissionState(
                                availability = HealthConnectAvailability.AVAILABLE,
                                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                            ),
                            onSelectRunningStage = onSelectRunningStage,
                            onHealthConnectAction = {},
                            runsUiState = buildSampleRunsUiState(),
                            onOpenFeedback = onOpenFeedback,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Verifies `"Open NRC ↗"` sits strictly to the right of `runs_zone2_target_pill` with zero
     * horizontal overlap or line clipping.
     */
    private fun assertOpenNrcLinkHasNoClipOrOverlap() {
        val pillBounds = composeRule.onNodeWithTag("runs_zone2_target_pill").getUnclippedBoundsInRoot()
        val linkBounds = composeRule.onNodeWithTag("runs_open_nrc_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected Zone 2 pill right (${pillBounds.right}) <= Open NRC left (${linkBounds.left})",
            pillBounds.right <= linkBounds.left + BOUNDARY_EPSILON_DP.dp,
        )
        val textNode = composeRule.onNodeWithText("Open NRC ↗", useUnmergedTree = true).fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = textNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        if (action?.action?.invoke(layoutResults) == true && layoutResults.isNotEmpty()) {
            val result = layoutResults.first()
            assertFalse(result.didOverflowHeight)
            for (line in 0 until result.lineCount) {
                assertFalse(result.isLineEllipsized(line))
                assertTrue(result.layoutInput.overflow != TextOverflow.Ellipsis)
            }
        }
    }

    /**
     * Verifies the first synced run card remains visible above the `891dp` viewport fold.
     */
    private fun assertFirstRunCardAboveFold() {
        composeRule.onNodeWithTag("run_card_$PRIMARY_RUN_ID").assertIsDisplayed()
        val firstRunBounds = composeRule.onNodeWithTag("run_card_$PRIMARY_RUN_ID").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected first synced run card top (${firstRunBounds.top}) above ${VIEWPORT_HEIGHT_DP}dp fold",
            firstRunBounds.top < VIEWPORT_HEIGHT_DP.dp,
        )
    }

    /**
     * Builds deterministic [RunsUiState] containing a synced Fitbit run and progression metrics.
     */
    private fun buildSampleRunsUiState(): RunsUiState = RunsUiState(
        analyzedRuns = listOf(buildSampleRun()),
        baseBuilderProgress = BaseBuilderProgress(
            longestZone2Minutes = SAMPLE_LONGEST_Z2_MINUTES,
            suggestedNextLongRunMinutes = SAMPLE_NEXT_LONG_RUN_MINUTES,
            currentWeekZone2Minutes = SAMPLE_WEEKLY_Z2_MINUTES,
        ),
        currentWeekRunCount = 2,
    )

    /**
     * Builds a realistic [AnalyzedRun] fixture for `RunsScreen` and `WorkoutCoachCard` tests.
     */
    private fun buildSampleRun(): AnalyzedRun = AnalyzedRun(
        sessionId = PRIMARY_RUN_ID,
        displayTitle = "Morning Zone 2 Build",
        startTimeEpochMillis = SAMPLE_RUN_START_MILLIS,
        durationSeconds = SAMPLE_RUN_DURATION_SECONDS,
        distanceMeters = SAMPLE_RUN_DISTANCE_METERS,
        avgPaceSecondsPerKm = SAMPLE_RUN_PACE_SECONDS_PER_KM,
        avgHeartRateBpm = SAMPLE_RUN_AVG_BPM,
        maxHeartRateBpm = SAMPLE_RUN_MAX_BPM,
        zoneBreakdown = ZoneBreakdown(
            belowZoneSeconds = 120L,
            inZone2Seconds = SAMPLE_RUN_DURATION_SECONDS - 120L,
            aboveZoneSeconds = 0L,
        ),
        efficiencyFactor = SAMPLE_RUN_EF,
        cardiacDrift = CardiacDriftResult(
            firstHalfEf = SAMPLE_RUN_EF,
            secondHalfEf = SAMPLE_RUN_EF,
            firstHalfAvgBpm = SAMPLE_RUN_AVG_BPM,
            secondHalfAvgBpm = SAMPLE_RUN_AVG_BPM,
            firstHalfPaceSecondsPerKm = SAMPLE_RUN_PACE_SECONDS_PER_KM,
            secondHalfPaceSecondsPerKm = SAMPLE_RUN_PACE_SECONDS_PER_KM,
            driftPercent = 0.0,
            isAerobicallyStable = true,
        ),
        longestContinuousZone2Seconds = SAMPLE_RUN_DURATION_SECONDS - 120L,
        runTag = RunTag.EASY_Z2,
        notes = "",
    )

    private companion object {
        const val DEFAULT_FONT_SCALE: Float = 1.0f
        const val LARGE_FONT_SCALE: Float = 1.3f
        const val VIEWPORT_HEIGHT_DP: Int = 891
        const val BOUNDARY_EPSILON_DP: Float = 0.5f
        const val PRIMARY_RUN_ID: String = "runs_briefing_primary"
        const val SAMPLE_RUN_START_MILLIS: Long = 1_764_316_800_000L
        const val SAMPLE_RUN_DURATION_SECONDS: Long = 2_520L
        const val SAMPLE_RUN_DISTANCE_METERS: Double = 5_200.0
        const val SAMPLE_RUN_PACE_SECONDS_PER_KM: Int = 485
        const val SAMPLE_RUN_AVG_BPM: Int = 135
        const val SAMPLE_RUN_MAX_BPM: Int = 141
        const val SAMPLE_RUN_EF: Double = 0.92
        const val SAMPLE_LONGEST_Z2_MINUTES: Int = 42
        const val SAMPLE_NEXT_LONG_RUN_MINUTES: Int = 46
        const val SAMPLE_WEEKLY_Z2_MINUTES: Int = 78
    }
}
