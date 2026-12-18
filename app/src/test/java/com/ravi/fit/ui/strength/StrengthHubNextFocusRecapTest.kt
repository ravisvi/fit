package com.ravi.fit.ui.strength

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.theme.FitTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric Compose UI regression tests for GitHub Issue #82 verifying that
 * `StrengthTopNextFocusCard`'s last-session recap line (`strength_top_last_recap_line`)
 * wraps cleanly without truncation or glyph clipping at `1.3x` accessibility font scale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StrengthHubNextFocusRecapTest {

    /** Compose UI test rule hosting [StrengthHubScreen] inside a Pixel-sized viewport. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies the no-prior-session fallback recap line wraps across multiple lines without
     * ellipsis truncation at `1.3x` font scale.
     */
    @Test
    fun nextLiftFocusRecap_noPriorSessionFallback_wrapsWithoutTruncationAtLargeFontScale() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val viewState = StrengthHubViewState(
            templates = listOf(template),
            continuityByTemplateId = emptyMap(),
        )

        renderStrengthHubAtLargeFontScale(viewState = viewState)

        composeRule.onNodeWithTag(RECAP_LINE_TAG)
            .assertIsDisplayed()
            .assertTextEquals(NO_PRIOR_SESSION_FALLBACK)
        assertRecapLineWrapsWithoutClipping()
    }

    /**
     * Verifies a long populated `lastWorkoutRecapLine` wraps cleanly without ellipsis truncation
     * or horizontal glyph clipping at `1.3x` font scale.
     */
    @Test
    fun nextLiftFocusRecap_longPriorSessionRecap_wrapsWithoutTruncationAtLargeFontScale() {
        val template = StrengthSeedCatalog.defaultTemplates().first()
        val status = TemplateContinuityStatus(
            templateId = template.templateId,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = PRIOR_DAYS_AGO,
            badgeLabel = "Last: ${PRIOR_DAYS_AGO}d ago",
            lastSummaryLine = "Last Bench Press: 185 lb × 5 @ RIR 2",
            defaultSafePlan = TailoredWorkoutPlan(
                templateId = template.templateId,
                templateTitle = template.title,
                isTimedCircuit = false,
                layoffTier = LayoffTier.NORMAL_1_10D,
                daysSinceSameTemplate = PRIOR_DAYS_AGO,
                contextPillText = "Normal continuity",
                rationale = "Normal continuity loads anchored to your last same-template session.",
                focusBadge = template.focusBadge,
                legsReadiness = LegsReadiness.NORMAL,
                timeBudget = TimeBudget.FULL,
                exerciseDiffs = emptyList(),
            ),
            lastWorkoutRecapLine = LONG_RECAP_FIXTURE,
        )
        val viewState = StrengthHubViewState(
            templates = listOf(template),
            continuityByTemplateId = mapOf(template.templateId to status),
        )

        renderStrengthHubAtLargeFontScale(viewState = viewState)

        composeRule.onNodeWithTag(RECAP_LINE_TAG)
            .assertIsDisplayed()
            .assertTextEquals(LONG_RECAP_FIXTURE)
        assertRecapLineWrapsWithoutClipping()
    }

    /**
     * Mounts [StrengthHubScreen] inside [FitTheme] with [LARGE_FONT_SCALE] applied to [LocalDensity].
     *
     * @param viewState Pre-populated [StrengthHubViewState] driving the hub card content.
     */
    private fun renderStrengthHubAtLargeFontScale(viewState: StrengthHubViewState) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = LARGE_FONT_SCALE,
                ),
            ) {
                FitTheme(darkTheme = false) {
                    StrengthHubScreen(
                        viewState = viewState,
                        callbacks = StrengthLoggerCallbacks(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Reads [TextLayoutResult] from [RECAP_LINE_TAG] and asserts multi-line wrapping with zero
     * ellipsized lines and zero horizontal glyph clipping past the measured text box.
     */
    private fun assertRecapLineWrapsWithoutClipping() {
        val node = composeRule.onNodeWithTag(RECAP_LINE_TAG).fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val resolved = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(layoutResults) == true
        assertTrue("Expected TextLayoutResult on $RECAP_LINE_TAG", resolved)
        assertTrue("Expected at least one TextLayoutResult", layoutResults.isNotEmpty())
        val layout = layoutResults.first()
        assertTrue(
            "Expected recap text to wrap onto >= $MIN_WRAPPED_LINES lines at ${LARGE_FONT_SCALE}x font scale, got ${layout.lineCount}",
            layout.lineCount >= MIN_WRAPPED_LINES,
        )
        for (line in 0 until layout.lineCount) {
            assertFalse(
                "Expected line $line of $RECAP_LINE_TAG not to be ellipsized",
                layout.isLineEllipsized(line),
            )
            val renderedLineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue(
                "Expected line $line width ($renderedLineWidth) to fit within layout width (${layout.size.width})",
                renderedLineWidth - layout.size.width <= TEXT_CLIP_EPSILON_PX,
            )
        }
    }

    private companion object {
        /** Test tag applied to the last-session recap text inside `StrengthTopNextFocusCard`. */
        const val RECAP_LINE_TAG = "strength_top_last_recap_line"

        /** Accessibility font-scale multiplier (`1.3x`) matching the golden matrix sweep. */
        const val LARGE_FONT_SCALE = 1.3f

        /** Minimum wrapped line count expected for full recap strings at `1.3x` on `411dp`. */
        const val MIN_WRAPPED_LINES = 2

        /** Sub-pixel tolerance allowed when comparing rendered line width to layout box width. */
        const val TEXT_CLIP_EPSILON_PX = 2f

        /** Sample prior session recency in days for populated continuity status testing. */
        const val PRIOR_DAYS_AGO = 3

        /** Canonical zero-history fallback copy rendered inside `StrengthTopNextFocusCard`. */
        const val NO_PRIOR_SESSION_FALLBACK =
            "No prior session for this routine yet — baseline loads ready."

        /** Realistic long prior-session recap line exceeding one line at `1.3x` font scale. */
        const val LONG_RECAP_FIXTURE =
            "Last (3d ago): Bulgarian Split Squat (DB) 45 lb × 10 @ RIR 2"
    }
}
