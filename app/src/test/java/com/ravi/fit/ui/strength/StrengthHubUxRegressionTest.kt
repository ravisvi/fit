package com.ravi.fit.ui.strength

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TailorSheetUiState
import com.ravi.fit.domain.strength.TimeBudget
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
 * Robolectric Compose UI and domain regression tests for GitHub Issue `#98` verifying:
 * 1. `StrengthHubScreen` template reorder buttons (`↑` / `↓`) meet `>= 48.dp` visual bounds.
 * 2. New template cards do not duplicate `focusBadge` beneath the title while prior-session
 *    load summaries still render.
 * 3. Generic `"Normal continuity loads anchored to your last same-template session."` filler copy
 *    is removed across `StrengthHubScreen`, `TailorWorkoutSheet`, and `ActiveStrengthWorkoutCard`,
 *    showing focus/rationale banners only when actionable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StrengthHubUxRegressionTest {

    /** Compose UI test rule hosting strength composables inside a Pixel-sized viewport. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies `template_menu_*` `⋮` overflow buttons meet `>= 48.dp × 48.dp` visual bounds at `1.3x`
     * accessibility font scale and tuck `↑`, `↓`, `Edit`, `Copy`, and `Archive` inside the menu.
     */
    @Test
    fun templateOverflowMenu_meets48DpBoundsAndHousesCrudActionsAtLargeFontScale() {
        val templates = StrengthSeedCatalog.defaultTemplates().take(2)
        val viewState = StrengthHubViewState(templates = templates)

        renderStrengthHub(viewState = viewState, fontScale = LARGE_FONT_SCALE)

        val density = composeRule.density.density
        templates.forEach { template ->
            val menuTag = "template_menu_${template.templateId}"
            composeRule.onNodeWithTag(menuTag).performScrollTo()
            val bounds = composeRule.onNodeWithTag(menuTag).fetchSemanticsNode().boundsInRoot
            val widthDp = bounds.width / density
            val heightDp = bounds.height / density
            assertTrue(
                "Expected $menuTag width >= $MIN_TOUCH_TARGET_DP dp, got $widthDp dp",
                widthDp >= MIN_TOUCH_TARGET_DP - BOUNDS_EPSILON_DP,
            )
            assertTrue(
                "Expected $menuTag height >= $MIN_TOUCH_TARGET_DP dp, got $heightDp dp",
                heightDp >= MIN_TOUCH_TARGET_DP - BOUNDS_EPSILON_DP,
            )

            composeRule.onNodeWithTag(menuTag).performClick()
            listOf(
                "move_template_up_${template.templateId}",
                "move_template_down_${template.templateId}",
                "edit_template_${template.templateId}",
                "duplicate_template_${template.templateId}",
                "archive_template_${template.templateId}",
            ).forEach { itemTag ->
                composeRule.onNodeWithTag(itemTag).assertIsDisplayed()
                val itemBounds = composeRule.onNodeWithTag(itemTag).fetchSemanticsNode().boundsInRoot
                val itemHeightDp = itemBounds.height / density
                assertTrue(
                    "Expected $itemTag height >= $MIN_TOUCH_TARGET_DP dp, got $itemHeightDp dp",
                    itemHeightDp >= MIN_TOUCH_TARGET_DP - BOUNDS_EPSILON_DP,
                )
            }
            composeRule.onNodeWithTag("edit_template_${template.templateId}").performClick()
        }
    }

    /**
     * Verifies `StrengthHubScreen` renders the calm header (`"Strength"`, `"+ New"`, and optional
     * `global_feedback_trigger`), highlights the `"Up Next"` routine directly without a duplicate
     * `strength_top_next_focus_card`, and promotes the next rotation slot after a logged workout.
     */
    @Test
    fun strengthHub_headerAndUpNextHighlight_removeDuplicateFocusCard() {
        val templates = StrengthSeedCatalog.defaultTemplates().take(2)
        val bench = templates[0]
        val squat = templates[1]
        val completedBench = CompletedStrengthWorkoutSummary(
            sessionId = "s-bench-prev",
            sourceTemplateId = bench.templateId,
            title = bench.title,
            isTimedCircuit = false,
            startedAtEpochMillis = BASE_EPOCH_MILLIS - ONE_DAY_MILLIS - WORKOUT_DURATION_MILLIS,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - ONE_DAY_MILLIS,
            durationSeconds = WORKOUT_DURATION_SECONDS,
            completedSetCount = 4,
            totalVolumeLbs = 2800.0,
            notes = "",
            coachContext = StrengthCoachContext(
                sessionId = "s-bench-prev",
                templateTitle = bench.title,
                durationSeconds = WORKOUT_DURATION_SECONDS,
                exercises = emptyList(),
            ),
        )
        var feedbackOpened = false
        renderStrengthHub(
            viewState = StrengthHubViewState(
                templates = templates,
                completedSessions = listOf(completedBench),
            ),
            fontScale = DEFAULT_FONT_SCALE,
            onOpenFeedback = { feedbackOpened = true },
        )

        composeRule.onNodeWithText("Strength").assertIsDisplayed()
        composeRule.onNodeWithText("+ New").assertIsDisplayed()
        composeRule.onNodeWithTag("open_new_template_studio_button").assertIsDisplayed()
        composeRule.onNodeWithTag("strength_top_next_focus_card").assertDoesNotExist()
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        assertTrue(feedbackOpened)

        composeRule.onNode(
            hasTestTag("strength_up_next_badge") and hasAnyAncestor(hasTestTag("template_card_${squat.templateId}")),
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("strength_up_next_badge") and hasAnyAncestor(hasTestTag("template_card_${bench.templateId}")),
        ).assertDoesNotExist()
    }

    /**
     * Verifies a template with no prior sessions renders its `focusBadge` only once (as the pill)
     * instead of repeating it as plain subtitle text, while a template with prior load history
     * still displays its `lastSummaryLine`.
     */
    @Test
    fun templateCards_hideDuplicateFocusBadgeSubtitleButKeepPriorSummary() {
        val templates = StrengthSeedCatalog.defaultTemplates().take(2)
        val newTemplate = templates[0]
        val loggedTemplate = templates[1]
        val priorSummary = CompletedStrengthWorkoutSummary(
            sessionId = "s-logged-1",
            sourceTemplateId = loggedTemplate.templateId,
            title = loggedTemplate.title,
            isTimedCircuit = false,
            startedAtEpochMillis = BASE_EPOCH_MILLIS - ONE_DAY_MILLIS - WORKOUT_DURATION_MILLIS,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - ONE_DAY_MILLIS,
            durationSeconds = WORKOUT_DURATION_SECONDS,
            completedSetCount = 4,
            totalVolumeLbs = 2400.0,
            notes = "",
            coachContext = StrengthCoachContext(
                sessionId = "s-logged-1",
                templateTitle = loggedTemplate.title,
                durationSeconds = WORKOUT_DURATION_SECONDS,
                exercises = listOf(
                    StrengthExerciseCoachSummary(
                        exerciseName = "Barbell Back Squat",
                        movementPattern = MovementPattern.SQUAT.displayLabel,
                        sets = listOf(
                            StrengthSetCoachSummary(
                                setNumber = 1,
                                setTypeLabel = "Top",
                                weightLbs = 165.0,
                                repsOrSeconds = 5,
                                rir = 2,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val continuityMap = templates.associate { template ->
            template.templateId to StrengthContinuityEngine.evaluateTemplateStatus(
                template = template,
                completedSessions = listOf(priorSummary),
                nowEpochMillis = BASE_EPOCH_MILLIS,
            )
        }
        val viewState = StrengthHubViewState(
            templates = templates,
            completedSessions = listOf(priorSummary),
            continuityByTemplateId = continuityMap,
        )

        renderStrengthHub(viewState = viewState, fontScale = DEFAULT_FONT_SCALE)

        composeRule.onAllNodes(
            hasText(newTemplate.focusBadge) and hasAnyAncestor(hasTestTag("template_card_${newTemplate.templateId}")),
        ).assertCountEquals(1)

        composeRule.onAllNodes(
            hasText(loggedTemplate.focusBadge) and hasAnyAncestor(hasTestTag("template_card_${loggedTemplate.templateId}")),
        ).assertCountEquals(1)

        composeRule.onNode(
            hasText("165 lb × 5 @ RIR 2", substring = true) and
                hasAnyAncestor(hasTestTag("template_card_${loggedTemplate.templateId}")),
        ).assertIsDisplayed()
    }

    /**
     * Verifies normal continuity without modifiers omits legacy generic filler copy from
     * [StrengthContinuityEngine] and `StrengthHubScreen`'s Next Lift Focus card.
     */
    @Test
    fun normalContinuity_omitsGenericFillerOnStrengthHub() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val normalPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = emptyList(),
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(CONCISE_BASELINE_RATIONALE, normalPlan.rationale)

        val status = StrengthContinuityEngine.evaluateTemplateStatus(
            template = template,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        renderStrengthHub(
            viewState = StrengthHubViewState(
                templates = listOf(template),
                continuityByTemplateId = mapOf(template.templateId to status),
            ),
            fontScale = DEFAULT_FONT_SCALE,
        )
        composeRule.onNodeWithText(REMOVED_FILLER_COPY, substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(CONCISE_BASELINE_RATIONALE, substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("strength_top_focus_instruction")
            .assertIsDisplayed()
            .assertTextEquals("Focus: ${template.focusBadge} — aim for RIR 1–2 on working sets.")
    }

    /**
     * Verifies `TailorWorkoutSheetBody` hides `tailor_rationale_box` when `rationale` is blank.
     */
    @Test
    fun tailorSheet_hidesRationaleWhenBlank() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val blankPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = emptyList(),
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        ).copy(rationale = "   ")
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                TailorWorkoutSheetBody(
                    sheetState = TailorSheetUiState(isOpen = true, activePlan = blankPlan),
                    plan = blankPlan,
                    onDismiss = {},
                    onSelectLegs = {},
                    onSelectTime = {},
                    onNudgeWeight = { _, _ -> },
                    onConfirmTailored = {},
                    onStartRawTemplate = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tailor_rationale_box").assertDoesNotExist()
        composeRule.onNodeWithText(REMOVED_FILLER_COPY, substring = true).assertDoesNotExist()
    }

    /**
     * Verifies `TailorWorkoutSheetBody` displays `tailor_rationale_box` when an actionable
     * modifier (`SORE_PROTECT_RUN`) is selected.
     */
    @Test
    fun tailorSheet_displaysRationaleForSoreProtectRun() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val sorePlan = StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = emptyList(),
            legsReadiness = LegsReadiness.SORE_PROTECT_RUN,
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(sorePlan.rationale.isNotBlank())
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                TailorWorkoutSheetBody(
                    sheetState = TailorSheetUiState(
                        isOpen = true,
                        legsReadiness = LegsReadiness.SORE_PROTECT_RUN,
                        activePlan = sorePlan,
                    ),
                    plan = sorePlan,
                    onDismiss = {},
                    onSelectLegs = {},
                    onSelectTime = {},
                    onNudgeWeight = { _, _ -> },
                    onConfirmTailored = {},
                    onStartRawTemplate = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tailor_rationale_box").assertIsDisplayed()
    }

    /**
     * Verifies `ActiveStrengthWorkoutCard` omits `active_session_focus_card` when `sessionFocusCue`
     * is blank (unactionable normal continuity).
     */
    @Test
    fun activeWorkout_hidesFocusBannerWhenCueIsBlank() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val normalPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = emptyList(),
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val emptyCueSession = ActiveWorkoutSession(
            sessionId = "active-blank-cue",
            sourceTemplateId = template.templateId,
            title = template.title,
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 120,
            startedAtEpochMillis = BASE_EPOCH_MILLIS,
            hasStructuralChanges = false,
            notes = "",
            exerciseGroups = emptyList(),
            isSessionOnlyTailoring = true,
            sessionFocusCue = "   ",
            sessionFocusBadge = normalPlan.focusBadge,
        )
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                ActiveStrengthWorkoutCard(session = emptyCueSession)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_session_focus_card").assertDoesNotExist()
    }

    /**
     * Mounts [StrengthHubScreen] inside [FitTheme] with the given [fontScale].
     *
     * @param viewState [StrengthHubViewState] driving template cards and continuity cards.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     */
    private fun renderStrengthHub(
        viewState: StrengthHubViewState,
        fontScale: Float,
        onOpenFeedback: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
            ) {
                FitTheme(darkTheme = false) {
                    StrengthHubScreen(
                        viewState = viewState,
                        callbacks = StrengthLoggerCallbacks(),
                        onOpenFeedback = onOpenFeedback,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        /** Default `1.0x` font-scale multiplier. */
        const val DEFAULT_FONT_SCALE = 1.0f

        /** Accessibility `1.3x` font-scale multiplier matching golden matrix checks. */
        const val LARGE_FONT_SCALE = 1.3f

        /** Minimum Material 3 accessibility touch target width and height in dp. */
        const val MIN_TOUCH_TARGET_DP = 48f

        /** Floating-point tolerance when converting px bounds back to dp. */
        const val BOUNDS_EPSILON_DP = 0.5f

        /** Deterministic reference epoch timestamp. */
        const val BASE_EPOCH_MILLIS = 1_764_000_000_000L

        /** One day duration in milliseconds. */
        const val ONE_DAY_MILLIS = 86_400_000L

        /** Sample completed workout duration in milliseconds. */
        const val WORKOUT_DURATION_MILLIS = 2_400_000L

        /** Sample completed workout duration in seconds. */
        const val WORKOUT_DURATION_SECONDS = 2400L

        /** Concise baseline rationale copy used when no prior session or modifiers exist. */
        const val CONCISE_BASELINE_RATIONALE = "Baseline routine loads ready."

        /** Legacy generic filler sentence removed by Issue `#98`. */
        const val REMOVED_FILLER_COPY =
            "Normal continuity loads anchored to your last same-template session."
    }
}
