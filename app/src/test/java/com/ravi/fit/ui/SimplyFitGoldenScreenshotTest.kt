package com.ravi.fit.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.fetchRobolectricWindowRoots
import com.github.takahirom.roborazzi.provideRoborazziContext
import com.github.takahirom.roborazzi.roborazziSystemPropertyTaskType
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.ui.navigation.FitAppShell
import com.ravi.fit.ui.settings.SettingsUiState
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
 * TinyTeam golden visual-diff and accessibility semantics regression suite for SimplyFit (`sf`).
 *
 * Uses Roborazzi (`captureScreenRoboImage`) on Robolectric Native Graphics so both single-window
 * screens and secondary overlay windows (`ModalBottomSheet`, `AlertDialog`, `Popup`) are
 * composited deterministically without manual `View.draw(Canvas)` or `ShadowDialog` hacks.
 *
 * Dual-output contract:
 * 1. Every `./gradlew testDebugUnitTest` run emits freshly rendered 8-bit PNG actuals into
 *    `app/build/outputs/snapshots/` so `tinyteam/scripts/visual_diff.py` can generate
 *    `Before | After | Pixel Diff` composites on PRs without failing JUnit prematurely.
 * 2. `./gradlew recordRoborazziDebug` (or `-PrecordSnapshots=true`) updates baseline goldens in
 *    `app/src/test/snapshots/`, and `./gradlew verifyRoborazziDebug` verifies against them using
 *    [RoborazziOptions.CompareOptions] perceptual anti-aliasing tolerance.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalRoborazziApi::class,
    InternalRoborazziApi::class,
)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SimplyFitGoldenScreenshotTest {

    /** Compose test rule hosting SimplyFit composables inside Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Captures golden snapshots for `Today`, `Runs`, `Strength`, and `Settings` in dark theme
     * and asserts minimum `48dp` interactive touch-target heights on bottom navigation tabs.
     */
    @Test
    fun goldenSnapshots_darkThemeCoreTabsAndTouchTargets() {
        mountGrantedShell(darkTheme = true, fontScale = DEFAULT_FONT_SCALE)

        assertBottomNavTouchTargetsAtLeast48Dp()
        composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
        composeRule.onNodeWithTag("today_run_coach_focus_line").assertIsDisplayed()
        captureSnapshot("sf_today_dark")

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("runs_zone2_target_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_top_next_focus_card").assertIsDisplayed()
        captureSnapshot("sf_runs_dark")

        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithText("Strength & Circuits").assertIsDisplayed()
        composeRule.onNodeWithTag("strength_top_next_focus_card").assertIsDisplayed()
        captureSnapshot("sf_strength_dark")

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithText("Training & Sync Settings").assertIsDisplayed()
        captureSnapshot("sf_settings_dark")
    }

    /**
     * Captures the `Today` dashboard in light theme at `1.3x` accessibility font scaling to catch
     * text clipping and cramped layout regressions.
     */
    @Test
    fun goldenSnapshots_lightThemeLargeFontScaleToday() {
        mountGrantedShell(darkTheme = false, fontScale = LARGE_FONT_SCALE)
        composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
        captureSnapshot("sf_today_light_130font")
    }

    /**
     * Verifies Roborazzi's multi-window `captureScreenRoboImage` pipeline captures secondary
     * overlay windows (`AlertDialog` / `ModalBottomSheet`) on top of the host window without
     * `ShadowDialog` drawing workarounds.
     */
    @Test
    fun roborazzi_capturesSecondaryWindowOverlayWithoutShadowDialog() {
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Text(text = "Host Screen Backdrop")
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text(text = "Secondary Window Overlay") },
                        text = { Text(text = "Rendered in a separate Robolectric window root.") },
                        confirmButton = {
                            TextButton(onClick = {}) {
                                Text(text = "Confirm")
                            }
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Secondary Window Overlay").assertIsDisplayed()
        assertTrue(
            "Expected >= 2 Robolectric window roots for dialog overlay capture",
            fetchRobolectricWindowRoots().size >= MIN_MULTI_WINDOW_ROOTS,
        )

        val overlayCheckFile = File(OVERLAY_CHECK_DIR, OVERLAY_CHECK_FILE_NAME)
        captureScreenRoboImage(
            file = overlayCheckFile,
            roborazziOptions = actualSnapshotOptions(),
        )
        assertNonBlankRenderedFile(overlayCheckFile, "overlay_dialog_check")
    }

    /**
     * Mounts [FitAppShell] in a fully granted Health Connect state with configurable theme and scale.
     *
     * @param darkTheme Whether dark color tokens are active.
     * @param fontScale Accessibility font scale multiplier applied via [LocalDensity].
     */
    private fun mountGrantedShell(
        darkTheme: Boolean,
        fontScale: Float,
    ) {
        val grantedState = SettingsUiState(
            healthPermissions = HealthPermissionState(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            ),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
                LocalRippleConfiguration provides null,
            ) {
                FitTheme(darkTheme = darkTheme) {
                    FitAppShell(uiState = grantedState)
                }
            }
        }
    }

    /**
     * Asserts all four primary bottom navigation targets meet Material 3's `48dp` height minimum.
     */
    private fun assertBottomNavTouchTargetsAtLeast48Dp() {
        listOf("nav_today", "nav_runs", "nav_strength", "nav_settings").forEach { tag ->
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue(
                "Expected $tag height >= 48.dp, was ${bounds.height}",
                bounds.height >= MIN_TOUCH_TARGET_DP,
            )
        }
    }

    /**
     * Captures [screenName] via Roborazzi's multi-window `captureScreenRoboImage` API.
     *
     * Always writes the freshly rendered actual PNG under `build/outputs/snapshots/` for
     * `visual_diff.py` parity, and invokes Roborazzi's native golden task (`record` / `verify` /
     * `compare`) against `src/test/snapshots/` when a Roborazzi Gradle flag or `-PrecordSnapshots=true`
     * is active.
     *
     * @param screenName Stem name of the PNG file (without `.png` extension).
     */
    private fun captureSnapshot(screenName: String) {
        composeRule.waitForIdle()
        val actualFile = File(ACTUAL_SNAPSHOT_DIR, "$screenName.png")
        captureScreenRoboImage(
            file = actualFile,
            roborazziOptions = actualSnapshotOptions(),
        )
        assertNonBlankRenderedFile(actualFile, screenName)

        val roborazziTaskType = roborazziSystemPropertyTaskType()
        if (roborazziTaskType.isEnabled()) {
            val roborazziTarget = resolveRoborazziOutputFile(screenName)
            captureScreenRoboImage(
                file = roborazziTarget,
                roborazziOptions = goldenTaskOptions(roborazziTaskType),
            )
            val canonicalGolden = File(GOLDEN_SNAPSHOT_DIR, "$screenName.png")
            if (isTinyTeamRecordEnabled() && roborazziTarget.canonicalFile != canonicalGolden.canonicalFile) {
                captureScreenRoboImage(
                    file = canonicalGolden,
                    roborazziOptions = goldenTaskOptions(RoborazziTaskType.Record),
                )
            }
        } else if (isTinyTeamRecordEnabled()) {
            captureScreenRoboImage(
                file = File(GOLDEN_SNAPSHOT_DIR, "$screenName.png"),
                roborazziOptions = goldenTaskOptions(RoborazziTaskType.Record),
            )
        }
    }

    /**
     * Returns `true` when Gradle was invoked with `-PrecordSnapshots=true`.
     */
    private fun isTinyTeamRecordEnabled(): Boolean =
        System.getProperty(RECORD_PROPERTY_KEY, "false").equals("true", ignoreCase = true)

    /**
     * Resolves the golden baseline file under Roborazzi's active `outputDirectory` when a native
     * Roborazzi task (`recordRoborazziDebug` / `verifyRoborazziDebug` / `compareRoborazziDebug`) runs.
     *
     * @param screenName Snapshot stem name without `.png`.
     */
    private fun resolveRoborazziOutputFile(screenName: String): File {
        val outputDir = provideRoborazziContext().outputDirectory.ifBlank { GOLDEN_SNAPSHOT_DIR }
        return File(outputDir, "$screenName.png")
    }

    /**
     * Builds [RoborazziOptions] that always emit an actual PNG for TinyTeam `visual_diff.py`
     * without polluting Roborazzi's `verify` / `record` capture summary reports.
     */
    private fun actualSnapshotOptions(): RoborazziOptions = RoborazziOptions(
        taskType = RoborazziTaskType.Record,
        reportOptions = RoborazziOptions.ReportOptions(
            captureResultReporter = NoOpCaptureResultReporter,
        ),
    )

    /**
     * Builds [RoborazziOptions] for native `recordRoborazziDebug` / `verifyRoborazziDebug` /
     * `compareRoborazziDebug` runs with documented perceptual diff tolerance.
     *
     * @param taskType Active [RoborazziTaskType] resolved from Gradle/system properties.
     */
    private fun goldenTaskOptions(taskType: RoborazziTaskType): RoborazziOptions = RoborazziOptions(
        taskType = taskType,
        compareOptions = RoborazziOptions.CompareOptions(
            outputDirectoryPath = COMPARE_OUTPUT_DIR,
            changeThreshold = COMPARE_CHANGE_THRESHOLD,
            imageComparator = SimpleImageComparator(
                maxDistance = COMPARE_MAX_DISTANCE,
                hShift = COMPARE_SHIFT_PX,
                vShift = COMPARE_SHIFT_PX,
            ),
        ),
    )

    /**
     * Decodes [pngFile] and asserts it exists, has positive dimensions, and contains multiple
     * non-transparent colors.
     *
     * @param pngFile Rendered PNG file produced by Roborazzi.
     * @param screenName Snapshot stem name used in diagnostic failure messages.
     */
    private fun assertNonBlankRenderedFile(
        pngFile: File,
        screenName: String,
    ) {
        assertTrue("Expected rendered PNG to exist for $screenName: ${pngFile.path}", pngFile.isFile)
        val bitmap: Bitmap? = BitmapFactory.decodeFile(pngFile.absolutePath)
        assertNotNull("Expected valid PNG bitmap for $screenName", bitmap)
        val decoded = requireNotNull(bitmap)
        try {
            assertTrue("Expected positive width for $screenName", decoded.width > ZERO_PX)
            assertTrue("Expected positive height for $screenName", decoded.height > ZERO_PX)
            val distinctColors = HashSet<Int>()
            for (y in 0 until decoded.height step PIXEL_SAMPLE_STEP) {
                for (x in 0 until decoded.width step PIXEL_SAMPLE_STEP) {
                    val pixel = decoded.getPixel(x, y)
                    if (Color.alpha(pixel) > ZERO_PX) {
                        distinctColors.add(pixel)
                    }
                    if (distinctColors.size >= MIN_DISTINCT_COLORS) return
                }
            }
            assertTrue(
                "Expected non-blank screenshot for $screenName, found ${distinctColors.size} colors",
                distinctColors.size >= MIN_DISTINCT_COLORS,
            )
        } finally {
            decoded.recycle()
        }
    }

    /** No-op reporter preventing actual-output writes from appearing in Roborazzi verify reports. */
    private object NoOpCaptureResultReporter : RoborazziOptions.CaptureResultReporter {
        override fun report(
            captureResult: com.github.takahirom.roborazzi.CaptureResult,
            roborazziTaskType: RoborazziTaskType,
        ) = Unit
    }

    /**
     * Deterministic rendering, comparison, and semantics constants for [SimplyFitGoldenScreenshotTest].
     */
    companion object {
        private const val ACTUAL_SNAPSHOT_DIR: String = "build/outputs/snapshots"
        private const val GOLDEN_SNAPSHOT_DIR: String = "src/test/snapshots"
        private const val RECORD_PROPERTY_KEY: String = "tinyteam.recordSnapshots"
        private const val COMPARE_OUTPUT_DIR: String = "build/outputs/roborazzi-compare"
        private const val OVERLAY_CHECK_DIR: String = "build/outputs/roborazzi-overlay-check"
        private const val OVERLAY_CHECK_FILE_NAME: String = "overlay_dialog_check.png"
        private const val DEFAULT_FONT_SCALE: Float = 1.0f
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val ZERO_PX: Int = 0
        private const val PIXEL_SAMPLE_STEP: Int = 12
        private const val MIN_DISTINCT_COLORS: Int = 4
        private const val MIN_MULTI_WINDOW_ROOTS: Int = 2
        private const val COMPARE_CHANGE_THRESHOLD: Float = 0.0025f
        private const val COMPARE_MAX_DISTANCE: Float = 0.01f
        private const val COMPARE_SHIFT_PX: Int = 1
        private val MIN_TOUCH_TARGET_DP = 48.dp
    }
}
