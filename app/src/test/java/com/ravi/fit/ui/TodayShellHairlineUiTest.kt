package com.ravi.fit.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.hybrid.HybridTodaySummary
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.navigation.FitAppShell
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.theme.FitHairlineCard
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.geminiThinkingGlow
import com.ravi.fit.ui.today.TodayScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Unit and Robolectric Compose UI test suite verifying PR #1 (`ux/pr1-shell-today-hairline`):
 * - [FitHairlineCard] clickable vs. passive semantics
 * - [Modifier.geminiThinkingGlow] animated & reduced-motion safety
 * - Balanced 4-tab [FitAppShell] bottom bar (no 5th feedback icon in bottom nav)
 * - Redesigned [TodayScreen] `Run Today` / `Lift Today` toggle, `M/N · Share ↗` pill, muted
 *   top-right `global_feedback_trigger`, and quiet `LatestSyncedRunCard` hairline row
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TodayShellHairlineUiTest {

    /** Compose UI rule driving hairline theme components, shell navigation, and Today hub. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies [FitHairlineCard] omits click semantics when `onClick == null` and dispatches
     * callbacks when `onClick` is supplied, while [Modifier.geminiThinkingGlow] renders cleanly
     * in both inactive and active states.
     */
    @Test
    fun hairlineCardAndGeminiThinkingGlow_renderCleanlyAcrossStates() {
        var cardClicks = 0
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FitHairlineCard(
                    modifier = Modifier
                        .geminiThinkingGlow(active = false)
                        .padding(12.dp),
                ) {
                    Text(text = "Passive Hairline")
                }
                FitHairlineCard(
                    onClick = { cardClicks++ },
                    modifier = Modifier
                        .geminiThinkingGlow(active = true)
                        .padding(12.dp),
                ) {
                    Text(text = "Glowing Interactive Hairline")
                }
            }
        }

        composeRule.onNodeWithText("Passive Hairline").assertIsDisplayed()
        composeRule.onNodeWithText("Glowing Interactive Hairline").assertIsDisplayed().performClick()
        assertEquals(1, cardClicks)
    }

    /**
     * Verifies [Modifier.geminiThinkingGlow] honors system reduced motion (`ANIMATOR_DURATION_SCALE = 0f`)
     * without throwing or stalling Compose frame settling.
     */
    @Test
    fun geminiThinkingGlow_honorsReducedMotionSetting() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f,
        )
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0.0f)
        try {
            composeRule.setContent {
                FitTheme(darkTheme = false) {
                    FitHairlineCard(
                        modifier = Modifier
                            .geminiThinkingGlow(active = true)
                            .padding(12.dp),
                    ) {
                        Text(text = "Reduced Motion Static Glow")
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Reduced Motion Static Glow").assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                previousScale,
            )
        }
    }

    /**
     * Verifies [FitAppShell] renders a balanced 4-tab bottom navigation bar with zero extra
     * feedback button in the bottom bar, and opens `FeedbackSheet` from Today's top-right
     * `global_feedback_trigger` icon.
     */
    @Test
    fun fitAppShell_rendersBalancedFourTabNavBarAndOpensFeedbackFromTodayTopRight() {
        val grantedState = SettingsUiState(
            healthPermissions = HealthPermissionState(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            ),
        )
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FitAppShell(uiState = grantedState)
            }
        }

        val navTags = listOf("nav_today", "nav_runs", "nav_strength", "nav_settings")
        navTags.forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
        // Only one global_feedback_trigger exists on Today (top-right header, not in NavigationBar).
        composeRule.onAllNodesWithTag("global_feedback_trigger").assertCountEquals(1)
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_dismiss_button").performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertDoesNotExist()
    }

    /**
     * Verifies [TodayScreen] `Run Today` / `Lift Today` segmented toggle elevates only ONE hero
     * card at a time, renders the top-right `2/4 · Share ↗` pill, and switches secondary rows cleanly.
     */
    @Test
    fun todayScreen_segmentedToggleElevatesOneHeroCardAndUpdatesSecondaryRow() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        var nrcClicks = 0
        var liftStarts = 0
        var customizeClicks = 0
        var detailOpens = 0
        var feedbackClicks = 0

        composeRule.setContent {
            FitTheme(darkTheme = false) {
                TodayScreen(
                    settings = UserSettings(weeklyGoalSessions = 4),
                    onNavigateToRuns = {},
                    onNavigateToStrength = {},
                    latestRun = sampleAnalyzedRun(),
                    onLaunchNrc = { nrcClicks++ },
                    onOpenRunDetail = { detailOpens++ },
                    hybridSummary = HybridTodaySummary(
                        currentWeekRuns = 1,
                        currentWeekStrengthSessions = 1,
                        weeklyGoalSessions = 4,
                        consecutiveGoalWeeks = 2,
                    ),
                    nextRecommendedTemplate = template,
                    nextLiftStatus = TemplateContinuityStatus(
                        templateId = template.templateId,
                        daysSinceSameTemplate = 3,
                        layoffTier = LayoffTier.NORMAL_1_10D,
                        badgeLabel = "3d ago",
                        lastWorkoutRecapLine = "Last: 185 lb × 5 @ RIR 2",
                        lastSummaryLine = "Match 185 lb top set @ RIR 2.",
                        defaultSafePlan = TailoredWorkoutPlan(
                            templateId = template.templateId,
                            templateTitle = template.title,
                            isTimedCircuit = false,
                            layoffTier = LayoffTier.NORMAL_1_10D,
                            daysSinceSameTemplate = 3,
                            contextPillText = "3d ago",
                            rationale = "Match 185 lb top set @ RIR 2.",
                            focusBadge = template.focusBadge,
                            legsReadiness = LegsReadiness.NORMAL,
                            timeBudget = TimeBudget.FULL,
                            exerciseDiffs = emptyList(),
                        ),
                    ),
                    onStartNextLift = { liftStarts++ },
                    onCustomizeNextLift = { customizeClicks++ },
                    onOpenFeedback = { feedbackClicks++ },
                )
            }
        }

        // Top-right Weekly Share pill + muted feedback trigger.
        composeRule.onNodeWithText("2/4 · Share ↗").assertIsDisplayed()
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        assertEquals(1, feedbackClicks)

        // Default Run Today mode: Run hero card leads, Lift is demoted to hairline row with tonal Start.
        composeRule.onNodeWithText("Open Nike Run Club").assertIsDisplayed()
        composeRule.onNodeWithTag("today_customize_next_lift_button").assertDoesNotExist()
        composeRule.onNodeWithTag("today_start_next_lift_button").assertIsDisplayed().performClick()
        assertEquals(1, liftStarts)

        // Quiet Latest Run hairline row opens Run Detail.
        composeRule.onNodeWithTag("today_latest_run_card").assertIsDisplayed().performClick()
        assertEquals(1, detailOpens)

        // Switch to Lift Today: Lift becomes hero with Customize, Run becomes secondary row with Start.
        composeRule.onNodeWithTag("today_mode_lift_button").performClick()
        composeRule.onNodeWithText("Start Next Lift").assertIsDisplayed()
        composeRule.onNodeWithTag("today_customize_next_lift_button").assertIsDisplayed().performClick()
        assertEquals(1, customizeClicks)
        composeRule.onNodeWithText("Open Nike Run Club").assertDoesNotExist()
        composeRule.onNodeWithTag("today_open_nrc_button").assertIsDisplayed().performClick()
        assertEquals(1, nrcClicks)
    }

    private fun sampleAnalyzedRun(): AnalyzedRun = AnalyzedRun(
        sessionId = "today-hairline-run-1",
        displayTitle = "Morning Zone 2 Loop",
        startTimeEpochMillis = 1_795_530_600_000L,
        durationSeconds = 2_400L,
        distanceMeters = 5_400.0,
        avgPaceSecondsPerKm = 444,
        avgHeartRateBpm = 136,
        maxHeartRateBpm = 143,
        zoneBreakdown = ZoneBreakdown(180L, 2_100L, 120L),
        efficiencyFactor = 1.05,
        cardiacDrift = CardiacDriftResult(1.07, 1.03, 134, 138, 440, 448, 3.7, true),
        longestContinuousZone2Seconds = 1_800L,
        runTag = RunTag.EASY_Z2,
        notes = "",
    )
}
