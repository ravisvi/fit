package com.ravi.fit.ui.strength

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regression suite for Issue #120 verifying that `SetLoadAndRepsStepperRow` never clips
 * `"40 lb assist"` (or extra-wide load labels) at `1.3x` accessibility font scale while
 * maintaining `>= 48.dp` touch targets, non-overlapping bounds, and compact side-by-side layout
 * when standard loads fit cleanly.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AssistedStepperFontScaleTest {

    /** Compose UI rule hosting [ActiveStrengthWorkoutCard] under `1.3x` accessibility font scale. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root host [View] used for density conversion in touch-target assertions. */
    private var hostView: View? = null

    /**
     * Verifies `Assisted Pull-ups` at `"40 lb assist"` and `1.3x` font scale stacks load and
     * repetition steppers vertically without text clipping, overlap, or sub-`48.dp` touch targets,
     * and emits a deterministic Skia verification screenshot.
     */
    @Test
    fun assistedLoadStepper_atLargeFontScale_stacksWithoutClippingOrOverlap() {
        val session = buildSession(
            groups = listOf(
                ActiveExerciseGroup(
                    exerciseOrder = FIRST_ORDER,
                    exerciseId = ASSISTED_PULL_UPS_ID,
                    exerciseName = "Assisted Pull-ups",
                    movementPattern = MovementPattern.VERTICAL_PULL,
                    ghostLastPerformance = "Last: 40 lb assist × 8 @ RIR 2",
                    sets = listOf(
                        LoggedStrengthSet(
                            setId = ASSISTED_SET_ID,
                            setNumber = SET_ONE_NUMBER,
                            setType = SetType.WORKING,
                            weightLbs = ASSISTED_LOAD_LBS,
                            repsOrSeconds = ASSISTED_REPS,
                            isTimedSet = false,
                            rir = null,
                            isCompleted = false,
                            estimatedOneRepMaxLbs = null,
                            targetRir = TARGET_RIR,
                        ),
                    ),
                    showEarlyRirZeroHint = false,
                ),
            ),
        )
        mountCardAtLargeFontScale(session)

        composeRule.onNodeWithText(EXPECTED_ASSISTED_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText(EXPECTED_ASSISTED_REPS_LABEL).assertIsDisplayed()

        assertLabelNotClipped(EXPECTED_ASSISTED_LABEL)
        assertLabelNotClipped(EXPECTED_ASSISTED_REPS_LABEL)
        assertStepperTouchTargetsAndNonOverlap(setId = ASSISTED_SET_ID)

        val weightBounds = composeRule.onNodeWithTag("weight_cell_$ASSISTED_SET_ID").getUnclippedBoundsInRoot()
        val repsBounds = composeRule.onNodeWithTag("reps_cell_$ASSISTED_SET_ID").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected stacked weight stepper above reps stepper, weight=$weightBounds, reps=$repsBounds",
            weightBounds.bottom < repsBounds.top,
        )

        val outputFile = File(CHECK_OUTPUT_DIR, ASSISTED_CHECK_FILENAME)
        captureScreenRoboImage(
            file = outputFile,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                reportOptions = RoborazziOptions.ReportOptions(
                    captureResultReporter = NoOpReporter,
                ),
            ),
        )
        assertNonBlankImage(outputFile)
    }

    /**
     * Verifies standard loads (`"167.5 lb"`) stay side-by-side at `1.3x` font scale when they fit,
     * while extra-wide non-assisted loads (`"1225.5 lb"`) stack automatically with zero clipping.
     */
    @Test
    fun standardLoadStepper_atLargeFontScale_staysSideBySideWhenFitting_andStacksWideLoads() {
        val session = buildSession(
            groups = listOf(
                ActiveExerciseGroup(
                    exerciseOrder = FIRST_ORDER,
                    exerciseId = BARBELL_SQUAT_ID,
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT,
                    ghostLastPerformance = "Last: 165 lb × 5 @ RIR 2",
                    sets = listOf(
                        LoggedStrengthSet(
                            setId = STANDARD_SET_ID,
                            setNumber = SET_ONE_NUMBER,
                            setType = SetType.TOP,
                            weightLbs = STANDARD_LOAD_LBS,
                            repsOrSeconds = STANDARD_REPS,
                            isTimedSet = false,
                            rir = null,
                            isCompleted = false,
                            estimatedOneRepMaxLbs = STANDARD_ONE_RM_LBS,
                            targetRir = TARGET_RIR,
                        ),
                        LoggedStrengthSet(
                            setId = WIDE_SET_ID,
                            setNumber = SET_TWO_NUMBER,
                            setType = SetType.WORKING,
                            weightLbs = EXTRA_WIDE_LOAD_LBS,
                            repsOrSeconds = STANDARD_REPS,
                            isTimedSet = false,
                            rir = null,
                            isCompleted = false,
                            estimatedOneRepMaxLbs = WIDE_ONE_RM_LBS,
                            targetRir = TARGET_RIR,
                        ),
                    ),
                    showEarlyRirZeroHint = false,
                ),
            ),
        )
        mountCardAtLargeFontScale(session)

        assertLabelNotClipped(EXPECTED_STANDARD_LABEL)
        assertLabelNotClipped(EXPECTED_WIDE_LABEL)
        assertStepperTouchTargetsAndNonOverlap(setId = STANDARD_SET_ID)
        assertStepperTouchTargetsAndNonOverlap(setId = WIDE_SET_ID)

        val standardWeightBounds = composeRule.onNodeWithTag("weight_cell_$STANDARD_SET_ID").getUnclippedBoundsInRoot()
        val standardRepsBounds = composeRule.onNodeWithTag("reps_cell_$STANDARD_SET_ID").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected standard load and reps side-by-side, weight=$standardWeightBounds, reps=$standardRepsBounds",
            kotlin.math.abs((standardWeightBounds.top - standardRepsBounds.top).value) <= ROW_ALIGNMENT_TOLERANCE_DP,
        )

        val wideWeightBounds = composeRule.onNodeWithTag("weight_cell_$WIDE_SET_ID").getUnclippedBoundsInRoot()
        val wideRepsBounds = composeRule.onNodeWithTag("reps_cell_$WIDE_SET_ID").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected extra-wide load to stack above reps, weight=$wideWeightBounds, reps=$wideRepsBounds",
            wideWeightBounds.bottom < wideRepsBounds.top,
        )
    }

    /**
     * Mounts [ActiveStrengthWorkoutCard] inside `16.dp` horizontal padding matching
     * `ActiveStrengthScreen` at `1.3x` font scale.
     *
     * @param session Active workout fixture rendered in the logger card.
     */
    private fun mountCardAtLargeFontScale(session: ActiveWorkoutSession) {
        composeRule.setContent {
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = LARGE_FONT_SCALE),
            ) {
                FitTheme(darkTheme = false) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(SCREEN_PADDING),
                        ) {
                            ActiveStrengthWorkoutCard(
                                session = session,
                                showInlineRestBanner = false,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Asserts the text node matching [label] has no visual overflow or line clipping.
     *
     * @param label Exact text string rendered inside a stepper cell.
     */
    private fun assertLabelNotClipped(label: String) {
        val node = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult on '$label'", action?.action?.invoke(results) == true)
        assertTrue("Expected non-empty TextLayoutResult on '$label'", results.isNotEmpty())
        results.forEach { result ->
            val lineWidths = (0 until result.lineCount).map { line ->
                result.getLineRight(line) - result.getLineLeft(line)
            }
            val details = "didOverflowWidth=${result.didOverflowWidth}, didOverflowHeight=${result.didOverflowHeight}, " +
                "lineCount=${result.lineCount}, size=${result.size.width}x${result.size.height}, " +
                "lineEnd0=${result.getLineEnd(0)}, len=${label.length}, lineWidths=$lineWidths"
            assertTrue("Expected no vertical overflow on '$label' ($details)", !result.didOverflowHeight)
            assertTrue("Expected all characters rendered on line 0 for '$label' ($details)", result.getLineEnd(0) == label.length)
            lineWidths.forEachIndexed { line, renderedWidth ->
                assertTrue(
                    "Expected '$label' line $line width ($renderedWidth) <= layout width (${result.size.width}) [$details]",
                    renderedWidth - result.size.width <= TEXT_CLIP_EPSILON_PX,
                )
            }
        }
    }

    /**
     * Asserts all 6 stepper controls for [setId] satisfy `>= 48.dp` touch targets and do not overlap.
     *
     * @param setId Set identifier scoping stepper test tags.
     */
    private fun assertStepperTouchTargetsAndNonOverlap(setId: Long) {
        val tags = listOf(
            "weight_minus_$setId",
            "weight_cell_$setId",
            "weight_plus_$setId",
            "reps_minus_$setId",
            "reps_cell_$setId",
            "reps_plus_$setId",
        )
        val nodes = tags.map { tag -> tag to composeRule.onNodeWithTag(tag).fetchSemanticsNode() }
        nodes.forEach { (tag, node) ->
            val touch = node.touchBoundsInRoot
            assertTrue("Expected width >= 48.dp on $tag, got ${pxToDp(touch.width)}", pxToDp(touch.width) >= MIN_TOUCH_DP)
            assertTrue("Expected height >= 48.dp on $tag, got ${pxToDp(touch.height)}", pxToDp(touch.height) >= MIN_TOUCH_DP)
        }
        assertPairwiseNonOverlapping(nodes)
    }

    /**
     * Asserts no two sibling controls in [nodes] overlap in root bounds beyond [OVERLAP_EPSILON_PX].
     *
     * @param nodes Tag-to-[SemanticsNode] pairs for all stepper controls of a single set.
     */
    private fun assertPairwiseNonOverlapping(nodes: List<Pair<String, SemanticsNode>>) {
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val (tagA, nodeA) = nodes[i]
                val (tagB, nodeB) = nodes[j]
                val a = nodeA.boundsInRoot
                val b = nodeB.boundsInRoot
                val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertTrue(
                    "Unexpected overlap between $tagA and $tagB (${overlapX}x${overlapY}px)",
                    overlapX <= OVERLAP_EPSILON_PX || overlapY <= OVERLAP_EPSILON_PX,
                )
            }
        }
    }

    /**
     * Converts [px] to density-independent pixels using the active host [View].
     *
     * @param px Pixel coordinate or dimension.
     */
    private fun pxToDp(px: Float): Dp {
        val density = hostView?.resources?.displayMetrics?.density ?: FALLBACK_DENSITY
        return (px / density).dp
    }

    /**
     * Verifies [file] exists and decodes to a non-empty PNG containing multiple distinct colors.
     *
     * @param file Rendered Roborazzi PNG output file.
     */
    private fun assertNonBlankImage(file: File) {
        assertTrue("Expected screenshot file to exist: ${file.path}", file.isFile)
        val bitmap: Bitmap? = BitmapFactory.decodeFile(file.absolutePath)
        assertNotNull("Expected decodable PNG bitmap", bitmap)
        val decoded = requireNotNull(bitmap)
        try {
            val colors = HashSet<Int>()
            for (y in 0 until decoded.height step PIXEL_SAMPLE_STEP) {
                for (x in 0 until decoded.width step PIXEL_SAMPLE_STEP) {
                    val pixel = decoded.getPixel(x, y)
                    if (Color.alpha(pixel) > ZERO_ALPHA) colors.add(pixel)
                    if (colors.size >= MIN_DISTINCT_COLORS) return
                }
            }
            assertTrue("Expected non-blank screenshot, found ${colors.size} colors", colors.size >= MIN_DISTINCT_COLORS)
        } finally {
            decoded.recycle()
        }
    }

    /**
     * Builds a deterministic [ActiveWorkoutSession] wrapping [groups].
     *
     * @param groups Exercise groups included in the fixture session.
     */
    private fun buildSession(groups: List<ActiveExerciseGroup>): ActiveWorkoutSession = ActiveWorkoutSession(
        sessionId = "issue-120-assisted-stepper-session",
        sourceTemplateId = "heavy_squat",
        title = "Heavy Squat Based",
        isTimedCircuit = false,
        workSeconds = ZERO_SECONDS,
        transitionSeconds = ZERO_SECONDS,
        restSeconds = DEFAULT_REST_SECONDS,
        startedAtEpochMillis = FIXED_STARTED_MILLIS,
        hasStructuralChanges = false,
        notes = "",
        exerciseGroups = groups,
    )

    /** No-op Roborazzi reporter keeping verification check PNGs out of golden summaries. */
    private object NoOpReporter : RoborazziOptions.CaptureResultReporter {
        override fun report(
            captureResult: com.github.takahirom.roborazzi.CaptureResult,
            roborazziTaskType: RoborazziTaskType,
        ) = Unit
    }

    /** Deterministic fixture, font-scale, layout, and screenshot constants for [AssistedStepperFontScaleTest]. */
    companion object {
        private val SCREEN_PADDING = 16.dp
        private val MIN_TOUCH_DP = 47.5.dp
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val FALLBACK_DENSITY: Float = 3.0f
        private const val TEXT_CLIP_EPSILON_PX: Float = 1.5f
        private const val OVERLAP_EPSILON_PX: Float = 2.0f
        private const val ROW_ALIGNMENT_TOLERANCE_DP: Float = 2.0f

        private const val FIRST_ORDER: Int = 0
        private const val SET_ONE_NUMBER: Int = 1
        private const val SET_TWO_NUMBER: Int = 2
        private const val ZERO_SECONDS: Int = 0
        private const val DEFAULT_REST_SECONDS: Int = 150
        private const val TARGET_RIR: Int = 2
        private const val FIXED_STARTED_MILLIS: Long = 1_796_000_000_000L

        private const val ASSISTED_PULL_UPS_ID: String = "assisted_pull_ups"
        private const val BARBELL_SQUAT_ID: String = "barbell_back_squat"
        private const val ASSISTED_SET_ID: Long = 101L
        private const val STANDARD_SET_ID: Long = 201L
        private const val WIDE_SET_ID: Long = 202L

        private const val ASSISTED_LOAD_LBS: Double = 40.0
        private const val ASSISTED_REPS: Int = 8
        private const val STANDARD_LOAD_LBS: Double = 167.5
        private const val STANDARD_REPS: Int = 5
        private const val STANDARD_ONE_RM_LBS: Double = 195.0
        private const val EXTRA_WIDE_LOAD_LBS: Double = 12345.5
        private const val WIDE_ONE_RM_LBS: Double = 14400.0

        private const val EXPECTED_ASSISTED_LABEL: String = "40 lb assist"
        private const val EXPECTED_ASSISTED_REPS_LABEL: String = "8 reps"
        private const val EXPECTED_STANDARD_LABEL: String = "167.5 lb"
        private const val EXPECTED_WIDE_LABEL: String = "12345.5 lb"

        private const val CHECK_OUTPUT_DIR: String = "build/outputs/assisted-stepper-check"
        private const val ASSISTED_CHECK_FILENAME: String = "assisted_pullups_130font.png"
        private const val PIXEL_SAMPLE_STEP: Int = 16
        private const val ZERO_ALPHA: Int = 0
        private const val MIN_DISTINCT_COLORS: Int = 2
    }
}
