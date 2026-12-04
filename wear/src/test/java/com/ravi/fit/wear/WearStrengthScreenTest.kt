package com.ravi.fit.wear

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.ravi.fit.wear.model.WearCompanionState
import com.ravi.fit.wear.ui.WearStrengthScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI and screenshot verification suite for `:wear` [WearStrengthScreen],
 * covering both the main gym metrics view (Heart Rate, Calories, Time Spent) when no timeout is
 * active and the circular wrist rest countdown view (`+15s` / `Skip`) when active.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-notlong-round-hdpi")
class WearStrengthScreenTest {

    /** Compose UI rule mounting [WearStrengthScreen] inside a Pixel Watch 3 round viewport. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies that when no timeout is running, the main watch screen renders Heart Rate,
     * Calories (`cal`), Time Spent (`mm:ss`), and quick `60s`/`90s` wrist rest controls cleanly.
     */
    @Test
    fun mainMetricsScreen_displaysHrCaloriesAndTimeWhenTimeoutInactive() {
        var startedDuration = 0
        composeRule.setContent {
            WearStrengthScreen(
                state = WearCompanionState(
                    isWorkoutActive = true,
                    isPhoneSynced = true,
                    workoutTitle = "Heavy Benchpress",
                    heartRateBpm = 132,
                    caloriesKcal = 148,
                    elapsedSeconds = 1125L,
                    isTimerRunning = false,
                    hasSensorPermission = true,
                ),
                onStartTimer = { seconds -> startedDuration = seconds },
                onAdd15Seconds = {},
                onSkipTimer = {},
                onStartStandalone = {},
                onStopStandalone = {},
                onRequestSensorPermission = {},
            )
        }

        composeRule.onNodeWithTag("wear_main_metrics_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Heavy Benchpress").assertIsDisplayed()
        composeRule.onNodeWithText("132").assertIsDisplayed()
        composeRule.onNodeWithText("148").assertIsDisplayed()
        composeRule.onNodeWithText("18:45").assertIsDisplayed()
        composeRule.onNodeWithTag("wear_start_60s_button").assertIsDisplayed().performClick()
        assertEquals(60, startedDuration)

        composeRule.onNodeWithTag("wear_main_metrics_screen")
            .captureRoboImage(
                filePath = snapshotOutputPath("wear_main_metrics_dark.png"),
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
    }

    /**
     * Verifies that when a rest timeout is active, the watch screen switches to the countdown
     * view and dispatches `+15s` and `Skip` actions properly.
     */
    @Test
    fun restTimeoutScreen_displaysCountdownAndHandlesAddAndSkip() {
        var added15s = false
        var skipped = false
        val stateHolder = mutableStateOf(
            WearCompanionState(
                isWorkoutActive = true,
                isPhoneSynced = true,
                workoutTitle = "Heavy Benchpress",
                heartRateBpm = 138,
                caloriesKcal = 152,
                elapsedSeconds = 1160L,
                isTimerRunning = true,
                timerLabel = "Rest Timer",
                timerRemainingSeconds = 75,
                timerTotalSeconds = 90,
                hasSensorPermission = true,
            ),
        )

        composeRule.setContent {
            WearStrengthScreen(
                state = stateHolder.value,
                onStartTimer = {},
                onAdd15Seconds = { added15s = true },
                onSkipTimer = { skipped = true },
                onStartStandalone = {},
                onStopStandalone = {},
                onRequestSensorPermission = {},
            )
        }

        composeRule.onNodeWithTag("wear_rest_timeout_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Rest Timer").assertIsDisplayed()
        composeRule.onNodeWithText("1:15").assertIsDisplayed()
        composeRule.onNodeWithText("♥ 138 bpm").assertIsDisplayed()

        composeRule.onNodeWithTag("wear_rest_timeout_screen")
            .captureRoboImage(
                filePath = snapshotOutputPath("wear_rest_timeout_dark.png"),
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
            )

        val rootBounds = composeRule.onNodeWithTag("wear_rest_timeout_screen").fetchSemanticsNode().boundsInRoot
        val addBounds = composeRule.onNodeWithTag("wear_add_15s_button").fetchSemanticsNode().boundsInRoot
        val skipBounds = composeRule.onNodeWithTag("wear_skip_timer_button").fetchSemanticsNode().boundsInRoot
        val minHorizontalInsetPx = rootBounds.width * 0.12f
        assertTrue("Expected +15s inset from left bezel", addBounds.left - rootBounds.left >= minHorizontalInsetPx)
        assertTrue("Expected Skip inset from right bezel", rootBounds.right - skipBounds.right >= minHorizontalInsetPx)

        composeRule.onNodeWithTag("wear_add_15s_button").performClick()
        assertTrue(added15s)

        composeRule.onNodeWithTag("wear_skip_timer_button").performClick()
        assertTrue(skipped)
    }

    /** Resolves snapshot output path under `wear/build/outputs/snapshots/` so artifacts never clutter git. */
    private fun snapshotOutputPath(filename: String): String {
        val dir = File("build/outputs/snapshots").apply { mkdirs() }
        return File(dir, filename).path
    }
}
