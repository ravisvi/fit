package com.ravi.fit.ui.runs

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.ui.theme.FitTheme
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
 * Focused Robolectric Compose UI regression tests verifying that [RunsScreen]'s Next Run Focus
 * briefing strip renders the full `openingPaceChip` without ellipsis or visual overflow at both
 * `1.0x` and `1.3x` font scales on a `411dp × 891dp` viewport while keeping the first synced run
 * card above the fold.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RunsPreRunBriefingUiTest {

    /** Compose rule driving [RunsScreen] under Robolectric Skia rendering. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies `openingPaceChip` renders completely with `hasVisualOverflow == false`, does not
     * overlap `"Open NRC"`, and keeps the first synced run card above `891dp` at `1.0x` dark theme.
     */
    @Test
    fun runsScreen_openingPaceChipRendersWithoutOverflowAtDefaultFontScale() {
        assertOpeningPaceAndAboveFold(
            darkTheme = true,
            fontScale = DEFAULT_FONT_SCALE,
        )
    }

    /**
     * Verifies `openingPaceChip` renders completely with `hasVisualOverflow == false`, does not
     * overlap `"Open NRC"`, and keeps the first synced run card above `891dp` at `1.3x` light theme.
     */
    @Test
    fun runsScreen_openingPaceChipRendersWithoutOverflowAtLargeFontScale() {
        assertOpeningPaceAndAboveFold(
            darkTheme = false,
            fontScale = LARGE_FONT_SCALE,
        )
    }

    /**
     * Mounts [RunsScreen] with the specified theme and [fontScale], then validates the briefing
     * strip layout, `hasVisualOverflow == false`, non-overlap with the CTA, and fold position.
     *
     * @param darkTheme Whether dark Material 3 styling is applied.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     */
    private fun assertOpeningPaceAndAboveFold(
        darkTheme: Boolean,
        fontScale: Float,
    ) {
        val briefing = buildSampleBriefing()
        mountRunsScreen(
            briefing = briefing,
            darkTheme = darkTheme,
            fontScale = fontScale,
        )

        composeRule.onNodeWithText("Cap ≤ ${briefing.wholeRunCapBpm} BPM").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_opening_pace_chip").assertIsDisplayed()
        assertOpeningPaceHasNoVisualOverflow(expectedText = briefing.openingPaceChip)
        assertStripDoesNotOverlapNrcButton()
        assertFirstRunCardAboveFold()
    }

    /**
     * Renders [RunsScreen] with realistic synced-run and [PreRunBriefing] fixtures.
     *
     * @param briefing Sample [PreRunBriefing] displayed in `RunsTopNextFocusCard`.
     * @param darkTheme Whether dark Material 3 styling is applied.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     */
    private fun mountRunsScreen(
        briefing: PreRunBriefing,
        darkTheme: Boolean,
        fontScale: Float,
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
                            onSelectRunningStage = {},
                            onHealthConnectAction = {},
                            runsUiState = buildSampleRunsUiState(),
                            preRunBriefing = briefing,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Inspects `SemanticsActions.GetTextLayoutResult` on `runs_opening_pace_chip` and asserts
     * zero visual overflow, zero line ellipsizing, and full text equality.
     *
     * @param expectedText Full opening pace chip string expected to render untruncated.
     */
    private fun assertOpeningPaceHasNoVisualOverflow(expectedText: String) {
        val node = composeRule.onNodeWithTag("runs_opening_pace_chip").fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult on runs_opening_pace_chip", action?.action?.invoke(layoutResults) == true)
        assertTrue("Expected at least one TextLayoutResult", layoutResults.isNotEmpty())

        val result = layoutResults.first()
        val lineWidths = (0 until result.lineCount).map { line ->
            result.getLineRight(line) - result.getLineLeft(line)
        }
        val diagnostics = "lineCount=${result.lineCount}, size=${result.size}, " +
            "lineWidths=$lineWidths, didOverflowHeight=${result.didOverflowHeight}, " +
            "constraints=${result.layoutInput.constraints}"
        assertEquals(expectedText, result.layoutInput.text.text)
        assertTrue(
            "Expected non-ellipsizing overflow policy ($diagnostics)",
            result.layoutInput.overflow != TextOverflow.Ellipsis,
        )
        assertFalse("Expected didOverflowHeight == false for '$expectedText' ($diagnostics)", result.didOverflowHeight)
        assertTrue(
            "Expected measured width ${result.size.width} <= maxWidth ${result.layoutInput.constraints.maxWidth}",
            result.size.width <= result.layoutInput.constraints.maxWidth,
        )
        // Compose 1.7 TextLayoutResult.didOverflowWidth compares size.width against multiParagraph.width
        // (constraints.maxWidth) when unwrapped text is narrower than maxWidth, so check actual line widths.
        for (line in 0 until result.lineCount) {
            assertFalse("Line $line of '$expectedText' should not ellipsize ($diagnostics)", result.isLineEllipsized(line))
            assertTrue(
                "Line $line width ${lineWidths[line]} exceeded layout width ${result.size.width} ($diagnostics)",
                lineWidths[line] <= result.size.width + LINE_WIDTH_EPSILON_PX,
            )
        }
    }

    /**
     * Verifies `runs_pre_run_briefing_strip` sits strictly to the left of `runs_open_nrc_button`
     * without horizontal overlap.
     */
    private fun assertStripDoesNotOverlapNrcButton() {
        val stripBounds = composeRule.onNodeWithTag("runs_pre_run_briefing_strip").getUnclippedBoundsInRoot()
        val buttonBounds = composeRule.onNodeWithTag("runs_open_nrc_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected briefing strip right (${stripBounds.right}) <= Open NRC left (${buttonBounds.left})",
            stripBounds.right <= buttonBounds.left + BOUNDARY_EPSILON_DP.dp,
        )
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
     * Builds the deterministic [PreRunBriefing] matching the `sf_runs_*` golden scenario.
     *
     * @return Sample [PreRunBriefing] with an opening Km 1–2 pace target.
     */
    private fun buildSampleBriefing(): PreRunBriefing = PreRunBriefing(
        wholeRunCapBpm = SAMPLE_CAP_BPM,
        capReasonLine = "Heavy Squat 25h ago",
        sourceBadge = "Auto cue · Sat, Nov 28",
        openingPaceChip = SAMPLE_OPENING_PACE_CHIP,
        durabilityGoalChip = "Goal: 46m continuous",
        summaryLine = "Strong aerobic control last run; nudge continuous Zone 2 minutes upward safely.",
        isPeakSoreness = true,
        sourceSessionId = PRIMARY_RUN_ID,
    )

    /**
     * Builds deterministic [RunsUiState] containing a synced Fitbit run and progression metrics.
     *
     * @return Sample [RunsUiState] with a primary synced run card.
     */
    private fun buildSampleRunsUiState(): RunsUiState = RunsUiState(
        analyzedRuns = listOf(
            AnalyzedRun(
                sessionId = PRIMARY_RUN_ID,
                displayTitle = "Morning Zone 2 Build",
                startTimeEpochMillis = SAMPLE_RUN_START_MILLIS,
                durationSeconds = SAMPLE_RUN_DURATION_SECONDS,
                distanceMeters = SAMPLE_RUN_DISTANCE_METERS,
                avgPaceSecondsPerKm = SAMPLE_RUN_PACE_SECONDS_PER_KM,
                avgHeartRateBpm = SAMPLE_RUN_AVG_BPM,
                maxHeartRateBpm = SAMPLE_RUN_MAX_BPM,
                zoneBreakdown = ZoneBreakdown(
                    belowZoneSeconds = 0L,
                    inZone2Seconds = SAMPLE_RUN_DURATION_SECONDS,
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
                longestContinuousZone2Seconds = SAMPLE_RUN_DURATION_SECONDS,
                runTag = RunTag.EASY_Z2,
                notes = "",
            ),
        ),
        baseBuilderProgress = BaseBuilderProgress(
            longestZone2Minutes = SAMPLE_LONGEST_Z2_MINUTES,
            suggestedNextLongRunMinutes = SAMPLE_NEXT_LONG_RUN_MINUTES,
            currentWeekZone2Minutes = SAMPLE_WEEKLY_Z2_MINUTES,
        ),
        currentWeekRunCount = 2,
    )

    private companion object {
        const val DEFAULT_FONT_SCALE: Float = 1.0f
        const val LARGE_FONT_SCALE: Float = 1.3f
        const val VIEWPORT_HEIGHT_DP: Int = 891
        const val BOUNDARY_EPSILON_DP: Float = 0.5f
        const val LINE_WIDTH_EPSILON_PX: Float = 1.0f
        const val PRIMARY_RUN_ID: String = "runs_briefing_primary"
        const val SAMPLE_CAP_BPM: Int = 139
        const val SAMPLE_OPENING_PACE_CHIP: String = "Open Km 1–2 ~8:05/km"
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
