package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.ui.theme.FitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI regression tests for GitHub Issue #73 verifying that tapping
 * `"Coach Review"` on any completed session card inside [StrengthHubScreen] both dispatches
 * session selection and smoothly scrolls down to the Strength AI Coach card — including when
 * the tapped session is already active in the AI Coach.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StrengthHubCoachReviewScrollTest {

    /** Compose UI test rule hosting [StrengthHubScreen] inside a Pixel-sized viewport. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies that tapping `"Coach Review"` on the session already marked `"Active in AI Coach ✓"`
     * still invokes the selection callback and scrolls the hub down to reveal the AI Coach card.
     */
    @Test
    fun coachReview_whenAlreadySelected_selectsSessionAndScrollsToCoachCard() {
        val selectedSessionIds = mutableListOf<String>()
        val viewState = buildStrengthHubViewState(selectedCoachSessionId = FIRST_SESSION_ID)

        renderStrengthHub(
            viewState = viewState,
            onSelectForCoach = { sessionId -> selectedSessionIds.add(sessionId) },
        )

        composeRule.onNodeWithTag("coach_select_$FIRST_SESSION_ID").performScrollTo()
        composeRule.waitForIdle()
        val scrollBeforeClick = currentScrollOffsetPx()

        composeRule.onNodeWithTag("coach_select_$FIRST_SESSION_ID").performClick()
        composeRule.waitForIdle()

        val scrollAfterClick = currentScrollOffsetPx()
        assertEquals(listOf(FIRST_SESSION_ID), selectedSessionIds)
        assertTrue(
            "Expected tapping Coach Review on an already-selected session to scroll down to the coach card " +
                "(before=$scrollBeforeClick, after=$scrollAfterClick)",
            scrollAfterClick > scrollBeforeClick,
        )
        composeRule.onNodeWithTag(MOCK_COACH_CARD_TAG).assertIsDisplayed()
    }

    /**
     * Verifies that tapping `"Coach Review"` on a non-selected completed session updates selection
     * and scrolls the hub down to reveal the AI Coach card.
     */
    @Test
    fun coachReview_whenUnselected_selectsSessionAndScrollsToCoachCard() {
        val selectedSessionIds = mutableListOf<String>()
        val viewState = buildStrengthHubViewState(selectedCoachSessionId = FIRST_SESSION_ID)

        renderStrengthHub(
            viewState = viewState,
            onSelectForCoach = { sessionId -> selectedSessionIds.add(sessionId) },
        )

        composeRule.onNodeWithTag("coach_select_$SECOND_SESSION_ID").performScrollTo()
        composeRule.waitForIdle()
        val scrollBeforeClick = currentScrollOffsetPx()

        composeRule.onNodeWithTag("coach_select_$SECOND_SESSION_ID").performClick()
        composeRule.waitForIdle()

        val scrollAfterClick = currentScrollOffsetPx()
        assertEquals(listOf(SECOND_SESSION_ID), selectedSessionIds)
        assertTrue(
            "Expected tapping Coach Review on another session to scroll down to the coach card " +
                "(before=$scrollBeforeClick, after=$scrollAfterClick)",
            scrollAfterClick > scrollBeforeClick,
        )
        composeRule.onNodeWithTag(MOCK_COACH_CARD_TAG).assertIsDisplayed()
    }

    /**
     * Renders [StrengthHubScreen] wrapped in [FitTheme] with a mock below-the-fold AI Coach card.
     *
     * @param viewState Pre-populated [StrengthHubViewState] containing completed sessions.
     * @param onSelectForCoach Callback capturing selected `sessionId` values.
     */
    private fun renderStrengthHub(
        viewState: StrengthHubViewState,
        onSelectForCoach: (String) -> Unit,
    ) {
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                StrengthHubScreen(
                    viewState = viewState,
                    callbacks = StrengthLoggerCallbacks(
                        onSelectCompletedSessionForCoach = onSelectForCoach,
                    ),
                    coachContent = {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MOCK_COACH_CARD_HEIGHT_DP.dp)
                                .testTag(MOCK_COACH_CARD_TAG),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Text(text = "Strength AI Coach")
                            }
                        }
                    },
                )
            }
        }
    }

    /**
     * Reads the current vertical scroll pixel offset of `strength_hub_scroll_column`.
     */
    private fun currentScrollOffsetPx(): Float {
        val semanticsNode = composeRule
            .onNodeWithTag(SCROLL_COLUMN_TAG)
            .fetchSemanticsNode()
        return semanticsNode.config[SemanticsProperties.VerticalScrollAxisRange].value()
    }

    /**
     * Builds a deterministic [StrengthHubViewState] with two completed strength sessions.
     *
     * @param selectedCoachSessionId Session identifier currently active in the AI Coach.
     */
    private fun buildStrengthHubViewState(
        selectedCoachSessionId: String,
    ): StrengthHubViewState = StrengthHubViewState(
        completedSessions = listOf(
            buildCompletedSummary(
                sessionId = FIRST_SESSION_ID,
                title = "Heavy Benchpress Based",
                completedAtEpochMillis = FIRST_SESSION_COMPLETED_MILLIS,
            ),
            buildCompletedSummary(
                sessionId = SECOND_SESSION_ID,
                title = "Heavy Squat Based",
                completedAtEpochMillis = SECOND_SESSION_COMPLETED_MILLIS,
            ),
        ),
        selectedCoachSessionId = selectedCoachSessionId,
    )

    /**
     * Creates one [CompletedStrengthWorkoutSummary] fixture for scroll regression testing.
     *
     * @param sessionId Unique completed session identifier.
     * @param title Routine display title.
     * @param completedAtEpochMillis Completion timestamp in UTC epoch milliseconds.
     */
    private fun buildCompletedSummary(
        sessionId: String,
        title: String,
        completedAtEpochMillis: Long,
    ): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = sessionId,
        sourceTemplateId = "template_$sessionId",
        title = title,
        isTimedCircuit = false,
        startedAtEpochMillis = completedAtEpochMillis - SESSION_DURATION_MILLIS,
        completedAtEpochMillis = completedAtEpochMillis,
        durationSeconds = SESSION_DURATION_SECONDS,
        completedSetCount = SAMPLE_SET_COUNT,
        totalVolumeLbs = SAMPLE_VOLUME_LBS,
        notes = "Solid top set.",
        coachContext = StrengthCoachContext(
            sessionId = sessionId,
            templateTitle = title,
            durationSeconds = SESSION_DURATION_SECONDS,
            exercises = emptyList(),
        ),
    )

    private companion object {
        /** Test tag applied to the scrollable root column of [StrengthHubScreen]. */
        const val SCROLL_COLUMN_TAG = "strength_hub_scroll_column"

        /** Test tag applied to the mock below-the-fold AI Coach card. */
        const val MOCK_COACH_CARD_TAG = "mock_strength_coach_card"

        /** Realistic height (`240 dp`) for the mock AI Coach card below completed sessions. */
        const val MOCK_COACH_CARD_HEIGHT_DP = 240

        /** First completed session identifier (pre-selected in the AI Coach). */
        const val FIRST_SESSION_ID = "session-bench-1"

        /** Second completed session identifier (initially unselected). */
        const val SECOND_SESSION_ID = "session-squat-2"

        /** Sample completed session duration (`45 min` in seconds). */
        const val SESSION_DURATION_SECONDS = 2_700L

        /** Sample completed session duration in milliseconds. */
        const val SESSION_DURATION_MILLIS = 2_700_000L

        /** Sample completed set count for fixture summaries. */
        const val SAMPLE_SET_COUNT = 12

        /** Sample session volume in pounds for fixture summaries. */
        const val SAMPLE_VOLUME_LBS = 9_450.0

        /** Deterministic historical completion timestamp (`2025-01-10T10:00:00Z`) outside the 24h resume window. */
        const val FIRST_SESSION_COMPLETED_MILLIS = 1_736_503_200_000L

        /** Deterministic historical completion timestamp (`2025-01-08T10:00:00Z`) outside the 24h resume window. */
        const val SECOND_SESSION_COMPLETED_MILLIS = 1_736_330_400_000L
    }
}
