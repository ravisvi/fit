package com.ravi.fit.ui.coach

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ExerciseCoachNote
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.ui.runs.RunsScreen
import com.ravi.fit.ui.runs.RunsUiState
import com.ravi.fit.ui.strength.ActiveStrengthWorkoutCard
import com.ravi.fit.ui.strength.StrengthHubScreen
import com.ravi.fit.ui.theme.FitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compose UI regression tests for Issue #47 verifying:
 * - Saved AI Coach takeaway snippets render beneath synced run cards on [RunsScreen].
 * - Saved AI Coach takeaway snippets render beneath completed strength cards on [StrengthHubScreen].
 * - Historical per-exercise Coach notes render directly beneath `"Last: ..."` in
 *   [ActiveStrengthWorkoutCard] with expandable multi-note history.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class HistoricalCoachNotesUiTest {

    /** Compose rule driving UI composition and assertions under Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies [RunsScreen] renders the saved Coach takeaway snippet under a run card that has a
     * saved note and omits it on runs without a saved note.
     */
    @Test
    fun runsScreen_displaysSavedCoachSnippetUnderRunCard() {
        val runWithCoach = AnalyzedRun(
            sessionId = "run-coached-1",
            displayTitle = "Morning Aerobic Run",
            startTimeEpochMillis = SAMPLE_EPOCH_MILLIS,
            durationSeconds = 2_400L,
            distanceMeters = 5_800.0,
            avgPaceSecondsPerKm = 414,
            avgHeartRateBpm = 136,
            maxHeartRateBpm = 143,
            zoneBreakdown = ZoneBreakdown(120L, 2_160L, 120L),
            efficiencyFactor = 1.07,
            cardiacDrift = null,
            longestContinuousZone2Seconds = 1_920L,
            runTag = RunTag.EASY_Z2,
            notes = "",
        )
        val runWithoutCoach = runWithCoach.copy(sessionId = "run-plain-2", displayTitle = "Easy Shakeout")

        composeRule.setContent {
            FitTheme {
                RunsScreen(
                    settings = UserSettings(),
                    healthPermissions = HealthPermissionState(
                        availability = HealthConnectAvailability.AVAILABLE,
                        grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                    ),
                    onSelectRunningStage = {},
                    onHealthConnectAction = {},
                    runsUiState = RunsUiState(analyzedRuns = listOf(runWithCoach, runWithoutCoach)),
                    coachNotesBySessionId = mapOf(
                        "run-coached-1" to "Controlled Z2 effort with zero late walk breaks.",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("run_card_run-coached-1")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("run_coach_note_run-coached-1", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("✨ Coach: Controlled Z2 effort with zero late walk breaks.", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("run_coach_note_run-plain-2", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    /**
     * Verifies [StrengthHubScreen] displays the saved Coach takeaway snippet beneath a completed
     * strength session card.
     */
    @Test
    fun strengthHubScreen_displaysSavedCoachSnippetUnderCompletedSessionCard() {
        val completed = CompletedStrengthWorkoutSummary(
            sessionId = "strength-done-1",
            sourceTemplateId = "heavy_squat",
            title = "Heavy Squat Based",
            isTimedCircuit = false,
            startedAtEpochMillis = SAMPLE_EPOCH_MILLIS,
            completedAtEpochMillis = SAMPLE_EPOCH_MILLIS + 2_700_000L,
            durationSeconds = 2_700L,
            completedSetCount = 12,
            totalVolumeLbs = 9_450.0,
            notes = "Felt strong.",
            coachContext = StrengthCoachContext(
                sessionId = "strength-done-1",
                templateTitle = "Heavy Squat Based",
                durationSeconds = 2_700L,
                exercises = emptyList(),
                sourceTemplateId = "heavy_squat",
            ),
        )

        composeRule.setContent {
            FitTheme {
                StrengthHubScreen(
                    viewState = StrengthHubViewState(completedSessions = listOf(completed)),
                    coachNotesBySessionId = mapOf(
                        "strength-done-1" to "Top squat RIR 2 supports +5 lb next week.",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("strength_coach_note_strength-done-1")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("✨ Coach: Top squat RIR 2 supports +5 lb next week.", substring = true)
            .assertIsDisplayed()
    }

    /**
     * Verifies [ActiveStrengthWorkoutCard] displays historical per-exercise Coach notes directly
     * beneath `"Last: ..."`, meets `48.dp` toggle height, and expands older historical notes
     * via `"History (2)"`.
     */
    @Test
    fun activeStrengthWorkoutCard_displaysAndExpandsHistoricalExerciseCoachNotes() {
        val session = buildSingleExerciseSession()
        val historicalNotes = mapOf(
            SQUAT_EXERCISE_ID to listOf(
                ExerciseCoachNote(
                    exerciseId = SQUAT_EXERCISE_ID,
                    note = "Hold 185 lb × 5 until bar speed stays crisp at RIR 2.",
                    sourceWorkoutKey = "strength:prev-2",
                    createdAtEpochMillis = SAMPLE_EPOCH_MILLIS,
                ),
                ExerciseCoachNote(
                    exerciseId = SQUAT_EXERCISE_ID,
                    note = "Brace hard out of the hole on Set 2.",
                    sourceWorkoutKey = "strength:prev-1",
                    createdAtEpochMillis = SAMPLE_EPOCH_MILLIS - ONE_WEEK_MILLIS,
                ),
            ),
        )

        composeRule.setContent {
            FitTheme {
                ActiveStrengthWorkoutCard(
                    session = session,
                    exerciseCoachNotesByExerciseId = historicalNotes,
                )
            }
        }

        composeRule.onNodeWithTag("exercise_coach_note_$SQUAT_EXERCISE_ID").assertIsDisplayed()
        composeRule.onNodeWithText("Hold 185 lb × 5 until bar speed stays crisp at RIR 2.", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Brace hard out of the hole on Set 2.", substring = true)
            .assertDoesNotExist()
        assertToggleMeetsMinimumTarget("exercise_coach_note_toggle_$SQUAT_EXERCISE_ID")

        composeRule.onNodeWithTag("exercise_coach_note_toggle_$SQUAT_EXERCISE_ID").performClick()
        composeRule.onNodeWithText("Brace hard out of the hole on Set 2.", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Hide").assertIsDisplayed()
        assertToggleMeetsMinimumTarget("exercise_coach_note_toggle_$SQUAT_EXERCISE_ID")
    }

    /**
     * Verifies a single long (>3 lines at `1.3x` font scale) [ExerciseCoachNote] surfaces an
     * accessible `48.dp` `"Read more"` / `"Show less"` toggle that reveals the full unclipped note.
     */
    @Test
    fun activeStrengthWorkoutCard_singleLongCoachNote_offersAccessibleExpandToggle() {
        val longCue = "Control a 3-second eccentric down to parallel, pause briefly at the bottom " +
            "without relaxing your upper-back shelf, drive knees out hard out of the hole, and " +
            "keep bar speed crisp before adding 5 lb next week."
        val session = buildSingleExerciseSession()
        val historicalNotes = mapOf(
            SQUAT_EXERCISE_ID to listOf(
                ExerciseCoachNote(
                    exerciseId = SQUAT_EXERCISE_ID,
                    note = longCue,
                    sourceWorkoutKey = "strength:prev-1",
                    createdAtEpochMillis = SAMPLE_EPOCH_MILLIS,
                ),
            ),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = LARGE_FONT_SCALE),
            ) {
                FitTheme {
                    ActiveStrengthWorkoutCard(
                        session = session,
                        exerciseCoachNotesByExerciseId = historicalNotes,
                    )
                }
            }
        }

        val toggleTag = "exercise_coach_note_toggle_$SQUAT_EXERCISE_ID"
        composeRule.onNodeWithTag("exercise_coach_note_$SQUAT_EXERCISE_ID").assertIsDisplayed()
        composeRule.onNodeWithTag(toggleTag).assertIsDisplayed()
        composeRule.onNodeWithText("Read more").assertIsDisplayed()
        assertToggleMeetsMinimumTarget(toggleTag)
        assertTrue(
            "Expected collapsed long note to report line truncation",
            isNoteTextEllipsized(longCue),
        )

        composeRule.onNodeWithTag(toggleTag).performClick()
        composeRule.onNodeWithText("Show less").assertIsDisplayed()
        assertToggleMeetsMinimumTarget(toggleTag)
        assertFalse(
            "Expected expanded long note to render without ellipsis",
            isNoteTextEllipsized(longCue),
        )

        composeRule.onNodeWithTag(toggleTag).performClick()
        composeRule.onNodeWithText("Read more").assertIsDisplayed()
    }

    /**
     * Verifies a single short (<=3 lines at `1.3x` font scale) [ExerciseCoachNote] displays cleanly
     * without rendering an unnecessary expand toggle.
     */
    @Test
    fun activeStrengthWorkoutCard_singleShortCoachNote_omitsToggle() {
        val shortCue = "Hold 185 lb × 5 at RIR 2."
        val session = buildSingleExerciseSession()
        val historicalNotes = mapOf(
            SQUAT_EXERCISE_ID to listOf(
                ExerciseCoachNote(
                    exerciseId = SQUAT_EXERCISE_ID,
                    note = shortCue,
                    sourceWorkoutKey = "strength:prev-1",
                    createdAtEpochMillis = SAMPLE_EPOCH_MILLIS,
                ),
            ),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = LARGE_FONT_SCALE),
            ) {
                FitTheme {
                    ActiveStrengthWorkoutCard(
                        session = session,
                        exerciseCoachNotesByExerciseId = historicalNotes,
                    )
                }
            }
        }

        composeRule.onNodeWithText(shortCue, substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_coach_note_toggle_$SQUAT_EXERCISE_ID").assertDoesNotExist()
    }

    /**
     * Builds a minimal single-exercise [ActiveWorkoutSession] fixture for Coach note rendering tests.
     */
    private fun buildSingleExerciseSession(): ActiveWorkoutSession = ActiveWorkoutSession(
        sessionId = "active-1",
        sourceTemplateId = "heavy_squat",
        title = "Heavy Squat Based",
        isTimedCircuit = false,
        workSeconds = 0,
        transitionSeconds = 0,
        restSeconds = 120,
        startedAtEpochMillis = SAMPLE_EPOCH_MILLIS,
        hasStructuralChanges = false,
        notes = "",
        exerciseGroups = listOf(
            ActiveExerciseGroup(
                exerciseOrder = 0,
                exerciseId = SQUAT_EXERCISE_ID,
                exerciseName = "Barbell Squat",
                movementPattern = MovementPattern.SQUAT,
                ghostLastPerformance = "Last: 185 lb × 5 @ RIR 2",
                sets = listOf(
                    LoggedStrengthSet(
                        setId = 1L,
                        setNumber = 1,
                        setType = SetType.TOP,
                        weightLbs = 185.0,
                        repsOrSeconds = 5,
                        isTimedSet = false,
                        rir = null,
                        isCompleted = false,
                        estimatedOneRepMaxLbs = null,
                        targetRir = 2,
                    ),
                ),
                showEarlyRirZeroHint = false,
            ),
        ),
    )

    /**
     * Asserts the node matching [tag] satisfies Material 3 `48.dp` minimum width and height bounds.
     *
     * @param tag Compose test tag identifying the interactive control.
     */
    private fun assertToggleMeetsMinimumTarget(tag: String) {
        composeRule.onNodeWithTag(tag)
            .assertWidthIsAtLeast(MIN_TOUCH_TARGET_DP.dp)
            .assertHeightIsAtLeast(MIN_TOUCH_TARGET_DP.dp)
    }

    /**
     * Returns `true` when the text node containing [noteSubstring] reports visual overflow or ellipsis.
     *
     * @param noteSubstring Substring identifying the target rendered Coach note text node.
     */
    private fun isNoteTextEllipsized(noteSubstring: String): Boolean {
        val node = composeRule.onNodeWithText(noteSubstring, substring = true, useUnmergedTree = true)
            .fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        if (action?.action?.invoke(results) != true) return false
        return results.any { result ->
            result.hasVisualOverflow || (0 until result.lineCount).any(result::isLineEllipsized)
        }
    }

    private companion object {
        private const val SQUAT_EXERCISE_ID: String = "barbell_squat"
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val MIN_TOUCH_TARGET_DP: Int = 48
        private const val SAMPLE_EPOCH_MILLIS: Long = 1_795_530_600_000L
        private const val ONE_WEEK_MILLIS: Long = 7L * 24L * 60L * 60L * 1_000L
    }
}
