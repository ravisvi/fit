package com.ravi.fit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.ui.navigation.FitAppShell
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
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
 * Renders SimplyFit's core destinations into `app/build/outputs/snapshots/` on every test run
 * (and updates baseline goldens in `app/src/test/snapshots/` when `-PrecordSnapshots=true`),
 * enabling zero-emulator pixel-diff inspection via `tinyteam/scripts/visual_diff.py`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SimplyFitGoldenScreenshotTest {

    /** Compose test rule hosting SimplyFit composables inside Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root host Android [View] captured for deterministic Skia bitmap rendering. */
    private var hostView: View? = null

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
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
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
     * Draws [hostView] into an ARGB_8888 PNG under `build/outputs/snapshots/` and optionally
     * updates the golden baseline under `src/test/snapshots/` when `-PrecordSnapshots=true`.
     *
     * @param screenName Stem name of the PNG file (without `.png` extension).
     */
    private fun captureSnapshot(screenName: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView) { "Expected mounted hostView for $screenName" }
        assertTrue("Expected positive width for $screenName", view.width > ZERO_PX)
        assertTrue("Expected positive height for $screenName", view.height > ZERO_PX)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        writePng(File(ACTUAL_SNAPSHOT_DIR, "$screenName.png"), bitmap)
        if (shouldRecordGoldens()) {
            writePng(File(GOLDEN_SNAPSHOT_DIR, "$screenName.png"), bitmap)
        }
        bitmap.recycle()
    }

    /**
     * Writes [bitmap] as a lossless PNG to [targetFile], creating parent directories if needed.
     *
     * @param targetFile Destination PNG [File].
     * @param bitmap Rendered ARGB_8888 [Bitmap] to encode.
     */
    private fun writePng(targetFile: File, bitmap: Bitmap) {
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { stream ->
            assertTrue(
                "Failed to encode PNG for ${targetFile.name}",
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_LOSSLESS_QUALITY, stream),
            )
        }
    }

    /**
     * Returns `true` when Gradle was invoked with `-PrecordSnapshots=true`.
     */
    private fun shouldRecordGoldens(): Boolean =
        System.getProperty(RECORD_PROPERTY_KEY, "false").equals("true", ignoreCase = true)

    /**
     * Deterministic rendering constants for [SimplyFitGoldenScreenshotTest].
     */
    companion object {
        private const val ACTUAL_SNAPSHOT_DIR: String = "build/outputs/snapshots"
        private const val GOLDEN_SNAPSHOT_DIR: String = "src/test/snapshots"
        private const val RECORD_PROPERTY_KEY: String = "tinyteam.recordSnapshots"
        private const val DEFAULT_FONT_SCALE: Float = 1.0f
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val PNG_LOSSLESS_QUALITY: Int = 100
        private const val ZERO_PX: Int = 0
        private val MIN_TOUCH_TARGET_DP = 48.dp
    }
}
