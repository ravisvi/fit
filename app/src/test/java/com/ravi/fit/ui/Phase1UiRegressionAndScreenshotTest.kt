package com.ravi.fit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import com.ravi.fit.PermissionsRationaleScreen
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.navigation.FitAppShell
import com.ravi.fit.ui.settings.FakeSettingsHealthConnectGateway
import com.ravi.fit.ui.settings.FakeSettingsRepository
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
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
 * Robolectric + Compose UI interactive regression and screenshot inspection suite for Phase 1 (`V0-01`)
 * rendered on a Pixel phone viewport (`411dp × 891dp`, `xxhdpi`, API 34).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase1UiRegressionAndScreenshotTest {

    /** Compose test rule hosting composables inside a Robolectric-backed activity. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root Android host view captured during composition for synchronous Skia bitmap drawing. */
    private var hostView: View? = null

    /**
     * Verifies 4-tab bottom navigation, Today quick-launch cards, top Health Connect banner visibility,
     * and light-theme visual captures across `Today`, `Runs`, `Strength`, and `Settings`.
     */
    @Test
    fun bottomNavigation_switchesAcrossAllFourTabsAndQuickCardsWork() {
        val viewModel = createTestViewModel()
        mountFitApp(viewModel = viewModel, darkTheme = false)

        composeRule.onNodeWithTag("nav_today").assertIsSelected()
        composeRule.onNodeWithTag("hc_banner").assertIsDisplayed()
        saveScreenInspection("01_today_light_ungranted")

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("nav_runs").assertIsSelected()
        composeRule.onNodeWithTag("runs_zone2_target_pill").assertIsDisplayed()
        saveScreenInspection("02_runs_base_light")

        navigateViaTodayToStrengthAndVerifyRoutines()
        saveScreenInspection("03_strength_hub_light")

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("nav_settings").assertIsSelected()
        composeRule.onNodeWithText("Training & Sync Settings").assertIsDisplayed()
        saveScreenInspection("04_settings_light")
    }

    /**
     * Verifies `"hc_banner"` disappears once all 7 Health Connect permissions are granted and exports
     * dark-theme screenshots across all four primary destinations.
     */
    @Test
    fun healthConnectBanner_hidesWhenAllPermissionsGranted_andRendersDarkThemeScreens() {
        mountGrantedDarkShell()

        composeRule.onNodeWithTag("hc_banner").assertDoesNotExist()
        saveScreenInspection("05_today_dark_granted")

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("runs_hc_sync_card").assertDoesNotExist()
        composeRule.onNodeWithTag("runs_zone2_target_pill").assertIsDisplayed()
        saveScreenInspection("06_runs_dark_granted")

        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("strength_hub_title").assertIsDisplayed()
        saveScreenInspection("07_strength_dark")

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("settings_row_health_connect").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Health Connect").assertIsDisplayed()
        composeRule.onNodeWithText("7/7 ✓").assertIsDisplayed()
        saveScreenInspection("08_settings_dark_granted")
    }

    /**
     * Verifies interactive Zone 2 BPM steppers, default reset, Stage 2 selection, and weekly goal
     * adjustments propagate live from `Settings` back to the `Today` dashboard.
     */
    @Test
    fun settingsSteppersAndStageToggles_updateStateLiveAcrossTabs() {
        val viewModel = createTestViewModel()
        mountFitApp(viewModel = viewModel, darkTheme = false)

        composeRule.onNodeWithTag("nav_settings").performClick()
        adjustAndResetZoneBoundsInSettings()
        selectNrcStageAndIncrementGoalInSettings(viewModel)

        composeRule.onNodeWithTag("nav_today").performClick()
        composeRule.onNodeWithText("0/4 · Share ↗").assertIsDisplayed()
        composeRule.onNodeWithTag("today_share_weekly_snapshot_card").assertIsDisplayed()
        composeRule.onNodeWithTag("today_streak_badge").assertIsDisplayed()
    }

    /**
     * Verifies [PermissionsRationaleScreen] renders all privacy sections, exports its inspection
     * screenshot, and invokes `onClose` when `"Got It"` is clicked.
     */
    @Test
    fun permissionsRationaleScreen_rendersAllSectionsAndInvokesOnClose() {
        var closed = false
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = false) {
                PermissionsRationaleScreen(onClose = { closed = true })
            }
        }

        assertRationaleSectionsDisplayed()
        saveScreenInspection("09_permissions_rationale_light")

        assertFalse(closed)
        composeRule.onNodeWithText("Got It").performClick()
        assertTrue(closed)
    }

    /**
     * Creates a [SettingsViewModel] wired to an available [FakeSettingsHealthConnectGateway] with no initial grants.
     *
     * @return Configured [SettingsViewModel] ready for interactive UI testing.
     */
    private fun createTestViewModel(): SettingsViewModel {
        val repository = FakeSettingsRepository()
        val gateway = FakeSettingsHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = emptySet(),
        )
        val manager = HealthConnectManager(gateway = gateway)
        return SettingsViewModel(
            settingsRepository = repository,
            healthConnectManager = manager,
        ).also { viewModel ->
            viewModel.refreshHealthPermissions()
        }
    }

    /**
     * Mounts [FitApp] inside [FitTheme] with [viewModel] and the requested [darkTheme] flag.
     *
     * @param viewModel Backing [SettingsViewModel] driving unidirectional UI state.
     * @param darkTheme Whether dark Material 3 color tokens should be applied.
     */
    private fun mountFitApp(
        viewModel: SettingsViewModel,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = viewModel,
                    onRequestHealthPermissions = {},
                )
            }
        }
    }

    /**
     * Mounts [FitAppShell] in dark mode with `AVAILABLE` status and all 5 Health Connect permissions granted.
     */
    private fun mountGrantedDarkShell() {
        val grantedState = SettingsUiState(
            healthPermissions = HealthPermissionState(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            ),
        )
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = true) {
                FitAppShell(uiState = grantedState)
            }
        }
    }

    /**
     * Returns to `Today`, launches `Strength` via `"today_open_strength_hub_button"`, and verifies all 4 routines exist.
     */
    private fun navigateViaTodayToStrengthAndVerifyRoutines() {
        composeRule.onNodeWithTag("nav_today").performClick()
        composeRule.onNodeWithTag("today_open_strength_hub_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsSelected()
        composeRule.onNodeWithTag("strength_hub_title").assertIsDisplayed()
        EXPECTED_STRENGTH_ROUTINES.forEach { routineTitle ->
            composeRule.onNodeWithText(routineTitle).assertExists()
        }
    }

    /**
     * Exercises Zone 2 floor/ceiling `+1` steppers (`126–144` -> `128–145`) and verifies reset restores `126–144 BPM`.
     */
    private fun adjustAndResetZoneBoundsInSettings() {
        composeRule.onNodeWithTag("floor_plus").performScrollTo().performClick()
        composeRule.onNodeWithTag("floor_plus").performClick()
        composeRule.onNodeWithTag("ceiling_plus").performScrollTo().performClick()
        composeRule.onNodeWithText("Active window: 128–145 BPM", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("reset_zone_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Active window: 126–144 BPM", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /**
     * Scrolls to Stage 2 (`"stage_nrc_button"`) and `"goal_plus"` in Settings and verifies updated state.
     *
     * @param viewModel Active [SettingsViewModel] verified after tapping Stage 2.
     */
    private fun selectNrcStageAndIncrementGoalInSettings(viewModel: SettingsViewModel) {
        composeRule.onNodeWithTag("stage_nrc_button").performScrollTo().performClick()
        assertEquals(RunningStage.NRC_PLAN_LOG, viewModel.uiState.value.settings.runningStage)

        composeRule.onNodeWithTag("goal_plus").performScrollTo().performClick()
        composeRule.onNodeWithText("4 Workouts / Week").performScrollTo().assertIsDisplayed()
    }

    /**
     * Asserts the header and all three privacy/guarantee cards are displayed on [PermissionsRationaleScreen].
     */
    private fun assertRationaleSectionsDisplayed() {
        composeRule.onNodeWithText("Health Connect Privacy").assertIsDisplayed()
        composeRule.onNodeWithText("Read Exercise, Heart Rate, Distance & Speed").assertIsDisplayed()
        composeRule.onNodeWithText("Write Strength & Circuit Workouts").assertIsDisplayed()
        composeRule.onNodeWithText("Local-Only & Zero Audio Interruption").assertIsDisplayed()
    }

    /**
     * Captures the root Compose surface PNG and semantics dump under `build/ui_inspection/phase1/`.
     *
     * @param name Base file stem (without extension) for the exported `.png` and `.semantics.txt` artifacts.
     */
    private fun saveScreenInspection(name: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView?.rootView ?: hostView) { "Host view missing for $name" }
        assertTrue("Expected positive view width for $name", view.width > 0)
        assertTrue("Expected positive view height for $name", view.height > 0)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))

        val pngFile = File("$INSPECTION_DIR_PATH/$name.png")
        pngFile.parentFile?.mkdirs()
        FileOutputStream(pngFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        val semanticsFile = File("$INSPECTION_DIR_PATH/$name.semantics.txt")
        semanticsFile.writeText(composeRule.onRoot().printToString())
    }

    /**
     * Constants shared across Phase 1 UI regression and screenshot inspection tests.
     */
    companion object {
        /** Relative directory under `:app` where Phase 1 PNG screenshots and semantics trees are written. */
        private const val INSPECTION_DIR_PATH = "build/ui_inspection/phase1"

        /** Lossless PNG compression quality parameter passed to [Bitmap.compress]. */
        private const val FULL_PNG_QUALITY = 100

        /** Canonical titles of all four pre-seeded Phase 1 strength & timed-circuit routines. */
        private val EXPECTED_STRENGTH_ROUTINES = listOf(
            "Heavy Benchpress Based",
            "Heavy Squat Based",
            "Heavy Deadlift Based",
            "Home Full Body (Timed Circuit)",
        )
    }
}
