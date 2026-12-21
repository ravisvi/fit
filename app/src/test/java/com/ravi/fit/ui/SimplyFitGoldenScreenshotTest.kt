package com.ravi.fit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Looper
import android.view.View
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.fetchRobolectricWindowRoots
import com.github.takahirom.roborazzi.provideRoborazziContext
import com.github.takahirom.roborazzi.roborazziSystemPropertyTaskType
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachHttpTransport
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.OfflineFirstCoachRepository
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.HealthConnectRunSource
import com.ravi.fit.data.runs.OfflineFirstRunRepository
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.adjustCeilingBpm
import com.ravi.fit.data.settings.adjustFloorBpm
import com.ravi.fit.data.settings.adjustWeeklyGoal
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.CadenceSamplePoint
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * TinyTeam golden visual-diff and accessibility semantics regression suite for SimplyFit (`sf`).
 *
 * Uses Roborazzi (`captureScreenRoboImage`) on Robolectric Native Graphics to cover all 9 core
 * screens (`Today`, `Runs`, `RunDetail`, `Strength`, `ActiveWorkout`, `CircuitPlayer`,
 * `TailorSheet`, `TemplateStudio`, `Settings`) at both default (`1.0x`, dark) and accessibility
 * (`1.3x`, light) font scales, compositing secondary overlay windows (`ModalBottomSheet`,
 * `AlertDialog`, `Popup`) deterministically without manual `View.draw(Canvas)` or `ShadowDialog`
 * hacks while enforcing `>= 48dp` interactive touch targets, non-overlapping bounds, and
 * non-clipped labels.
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

    /** Root host Android [View] used for viewport bounds and density conversion in semantics checks. */
    private var hostView: View? = null

    /** In-memory Room [FitDatabase] closed deterministically after each test. */
    private var activeDatabase: FitDatabase? = null

    /** [ViewModelStore] cleared before closing [activeDatabase] so coroutines cancel cleanly. */
    private var activeViewModelStore: ViewModelStore? = null

    /** Original JVM default [TimeZone] restored after each test. */
    private var previousTimeZone: TimeZone? = null
    /**
     * Locks the JVM default timezone to UTC so date labels match across local and CI runners.
     */
    @Before
    fun setUpTimezone() {
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(UTC_ZONE_ID))
    }

    /**
     * Cancels active ViewModels, drains the main looper, releases Room, and restores [TimeZone].
     */
    @After
    fun tearDown() {
        activeViewModelStore?.clear()
        activeViewModelStore = null
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activeDatabase?.close()
        activeDatabase = null
        hostView = null
        previousTimeZone?.let(TimeZone::setDefault)
        previousTimeZone = null
    }

    /**
     * Captures all 9 core SimplyFit screens in dark theme at `1.0x` font scale and asserts
     * `>= 48dp` touch targets, non-overlapping bounds, and non-clipped labels on each screen.
     */
    @Test
    fun goldenSnapshots_allNineCoreScreens_darkThemeDefaultFontScale() {
        runFullNineScreenMatrix(
            darkTheme = true,
            fontScale = DEFAULT_FONT_SCALE,
            snapshotSuffix = SUFFIX_DARK_100,
        )
    }

    /**
     * Captures all 9 core SimplyFit screens in light theme at `1.3x` accessibility font scale and
     * asserts `>= 48dp` touch targets, non-overlapping bounds, and non-clipped labels on each screen.
     */
    @Test
    fun goldenSnapshots_allNineCoreScreens_lightThemeLargeFontScale() {
        runFullNineScreenMatrix(
            darkTheme = false,
            fontScale = LARGE_FONT_SCALE,
            snapshotSuffix = SUFFIX_LIGHT_130,
        )
    }

    /** Accumulated semantics violations across the 9-screen sweep so every screen is audited in one pass. */
    private val collectedSemanticsViolations = mutableListOf<String>()

    /**
     * Walks all 9 core destinations on a seeded deterministic [GoldenUiFixture], validates
     * accessibility semantics invariants, and saves each rendered PNG snapshot.
     *
     * @param darkTheme Whether dark Material 3 tokens are active.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     * @param snapshotSuffix Filename suffix distinguishing `1.0x` dark vs. `1.3x` light goldens.
     */
    private fun runFullNineScreenMatrix(
        darkTheme: Boolean,
        fontScale: Float,
        snapshotSuffix: String,
    ) {
        collectedSemanticsViolations.clear()
        val fixture = createSeededGoldenFixture()
        mountSeededFitApp(fixture = fixture, darkTheme = darkTheme, fontScale = fontScale)
        awaitSeededDataLoaded(fixture)

        captureTodayAndRunsAndDetail(fixture = fixture, snapshotSuffix = snapshotSuffix)
        captureStrengthStudioTailorActiveCircuitAndSettings(fixture = fixture, snapshotSuffix = snapshotSuffix)
        assertTrue(
            "Semantics violations detected:\n${collectedSemanticsViolations.joinToString("\n")}",
            collectedSemanticsViolations.isEmpty(),
        )
    }

    /**
     * Captures `Today`, `Runs`, and `RunDetail` screens with semantics validation, then navigates back.
     *
     * @param fixture Active seeded [GoldenUiFixture].
     * @param snapshotSuffix Filename suffix for the theme/font-scale variant.
     */
    private fun captureTodayAndRunsAndDetail(
        fixture: GoldenUiFixture,
        snapshotSuffix: String,
    ) {
        composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
        composeRule.onNodeWithTag("today_run_coach_focus_line").assertIsDisplayed()
        assertScreenSemanticsInvariants("Today ($snapshotSuffix)")
        captureSnapshot("sf_today_$snapshotSuffix")

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("runs_stage_dropdown_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_zone2_target_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("runs_aerobic_engine_card").assertIsDisplayed()
        assertScreenSemanticsInvariants("Runs ($snapshotSuffix)")
        captureSnapshot("sf_runs_$snapshotSuffix")

        composeRule.onNodeWithTag("run_card_$PRIMARY_RUN_ID").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_scroll_column").assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_segmented_tabs").assertIsDisplayed()
        assertScreenSemanticsInvariants("RunDetail ($snapshotSuffix)")
        captureSnapshot("sf_run_detail_$snapshotSuffix")

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() }
    }

    /**
     * Captures `Strength`, `TemplateStudio`, `TailorSheet`, `ActiveWorkout`, `CircuitPlayer`, and
     * `Settings` screens with semantics validation.
     *
     * @param fixture Active seeded [GoldenUiFixture].
     * @param snapshotSuffix Filename suffix for the theme/font-scale variant.
     */
    private fun captureStrengthStudioTailorActiveCircuitAndSettings(
        fixture: GoldenUiFixture,
        snapshotSuffix: String,
    ) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithText("Strength & Circuits").assertIsDisplayed()
        composeRule.onNodeWithTag("strength_top_next_focus_card").assertIsDisplayed()
        assertScreenSemanticsInvariants("Strength ($snapshotSuffix)")
        captureSnapshot("sf_strength_$snapshotSuffix")

        composeRule.onNodeWithTag("open_new_template_studio_button").performClick()
        composeRule.onNodeWithTag("template_studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_title_input").performTextInput(STUDIO_TITLE_FIXTURE)
        assertScreenSemanticsInvariants("TemplateStudio ($snapshotSuffix)")
        captureSnapshot("sf_template_studio_$snapshotSuffix")
        composeRule.onNodeWithTag("studio_back_button").performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()

        composeRule.onNodeWithTag("customize_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("tailor_workout_sheet").assertIsDisplayed()
        assertScreenSemanticsInvariants("TailorSheet ($snapshotSuffix)", isModalDialog = true)
        captureSnapshot("sf_tailor_sheet_$snapshotSuffix")

        composeRule.onNodeWithTag("start_tailored_workout_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession?.exerciseGroups?.isNotEmpty() == true }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        assertScreenSemanticsInvariants("ActiveWorkout ($snapshotSuffix)")
        captureSnapshot("sf_active_workout_$snapshotSuffix")

        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_early_confirm_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(SNACKBAR_AUTO_DISMISS_MILLIS)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.activeSession?.sourceTemplateId ==
                StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT
        }
        composeRule.onNodeWithTag("circuit_start_guided_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("guided_circuit_player_card").assertIsDisplayed()
        assertScreenSemanticsInvariants("CircuitPlayer ($snapshotSuffix)")
        captureSnapshot("sf_circuit_player_$snapshotSuffix")

        composeRule.onNodeWithTag("active_workout_back_button").performClick()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithText("Training & Sync Settings").assertIsDisplayed()
        assertScreenSemanticsInvariants("Settings ($snapshotSuffix)")
        captureSnapshot("sf_settings_$snapshotSuffix")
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
     * Mounts [FitApp] with seeded ViewModels, frozen [FIXED_NOW_MILLIS] clock, [darkTheme], and [fontScale].
     *
     * @param fixture Active [GoldenUiFixture] providing Room-backed ViewModels.
     * @param darkTheme Whether dark color tokens are active.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     */
    private fun mountSeededFitApp(
        fixture: GoldenUiFixture,
        darkTheme: Boolean,
        fontScale: Float,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
                LocalRippleConfiguration provides null,
            ) {
                FitTheme(darkTheme = darkTheme) {
                    FitApp(
                        viewModel = fixture.settingsViewModel,
                        onRequestHealthPermissions = {},
                        runsViewModel = fixture.runsViewModel,
                        coachViewModel = fixture.coachViewModel,
                        strengthViewModel = fixture.strengthViewModel,
                        clockMillis = { FIXED_NOW_MILLIS },
                    )
                }
            }
        }
    }

    /**
     * Waits until seeded runs, templates, and completed strength sessions are emitted to UI state.
     *
     * @param fixture Active [GoldenUiFixture].
     */
    private fun awaitSeededDataLoaded(fixture: GoldenUiFixture) {
        awaitCondition {
            fixture.runsViewModel.uiState.value.analyzedRuns.size == EXPECTED_SEEDED_RUNS &&
                fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT &&
                fixture.strengthViewModel.uiState.value.completedSessions.isNotEmpty()
        }
    }

    /**
     * Asserts accessibility semantics invariants across the currently visible screen or modal dialog:
     * 1. Every visible clickable control meets `>= 48.dp` width and height.
     * 2. No two unrelated visible clickable controls overlap in root coordinates.
     * 3. No visible text label overflows or clips (`hasVisualOverflow == false`).
     *
     * @param screenLabel Human-readable screen and variant identifier for clear assertion failures.
     * @param isModalDialog `true` when asserting inside an open `ModalBottomSheet` dialog window.
     */
    private fun assertScreenSemanticsInvariants(
        screenLabel: String,
        isModalDialog: Boolean = false,
    ) {
        composeRule.waitForIdle()
        val windowMatcher = if (isModalDialog) {
            hasAnyAncestor(hasTestTag("tailor_workout_sheet"))
        } else {
            !hasAnyAncestor(isDialog())
        }
        val clickableNodes = composeRule
            .onAllNodes(hasClickAction() and windowMatcher, useUnmergedTree = false)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .filter(::isFullyInsideViewport)
        val rootBounds = resolveRootBounds(isModalDialog = isModalDialog)

        assertTouchTargetsAtLeast48Dp(screenLabel = screenLabel, clickableNodes = clickableNodes)
        assertNoOverlappingInteractiveBounds(screenLabel = screenLabel, clickableNodes = clickableNodes)
        assertNoClippedVisibleLabels(
            screenLabel = screenLabel,
            windowMatcher = windowMatcher,
            rootBounds = rootBounds,
        )
    }

    /**
     * Verifies primary interactive controls meet Material 3 `48.dp` touch targets via
     * `touchBoundsInRoot` (which reflects `minimumInteractiveComponentSize` expansion).
     *
     * @param screenLabel Screen identifier used in assertion failure messages.
     * @param clickableNodes Fully visible clickable [SemanticsNode] list in the active window.
     */
    private fun assertTouchTargetsAtLeast48Dp(
        screenLabel: String,
        clickableNodes: List<SemanticsNode>,
    ) {
        clickableNodes.forEach { node ->
            val touchBounds = node.touchBoundsInRoot
            val tag = describeNode(node)
            if (pxToDp(touchBounds.width) < MIN_TOUCH_TARGET_DP - TOUCH_EPSILON_DP) {
                collectedSemanticsViolations.add(
                    "[$screenLabel] touch width < 48.dp on $tag: ${pxToDp(touchBounds.width)}",
                )
            }
            if (pxToDp(touchBounds.height) < MIN_TOUCH_TARGET_DP - TOUCH_EPSILON_DP) {
                collectedSemanticsViolations.add(
                    "[$screenLabel] touch height < 48.dp on $tag: ${pxToDp(touchBounds.height)}",
                )
            }
        }
    }

    /**
     * Verifies no two unrelated visible clickable controls overlap beyond [OVERLAP_EPSILON_PX].
     *
     * @param screenLabel Screen identifier used in assertion failure messages.
     * @param clickableNodes Visible clickable [SemanticsNode] list in the active window.
     */
    private fun assertNoOverlappingInteractiveBounds(
        screenLabel: String,
        clickableNodes: List<SemanticsNode>,
    ) {
        for (i in clickableNodes.indices) {
            for (j in i + 1 until clickableNodes.size) {
                val first = clickableNodes[i]
                val second = clickableNodes[j]
                if (isAncestorOrDescendant(first, second)) continue
                val a = first.boundsInRoot
                val b = second.boundsInRoot
                val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                if (overlapX > OVERLAP_EPSILON_PX && overlapY > OVERLAP_EPSILON_PX) {
                    collectedSemanticsViolations.add(
                        "[$screenLabel] Overlap: ${describeNode(first)} vs ${describeNode(second)} (${overlapX}x${overlapY}px)",
                    )
                }
            }
        }
    }

    /**
     * Verifies visible text nodes in the active window neither clip glyphs past their layout box
     * nor spill horizontally outside the rendered viewport.
     *
     * @param screenLabel Screen identifier used in assertion failure messages.
     * @param windowMatcher Matcher scoping nodes to the active window or modal sheet.
     * @param rootBounds Viewport bounds in root coordinates.
     */
    private fun assertNoClippedVisibleLabels(
        screenLabel: String,
        windowMatcher: SemanticsMatcher,
        rootBounds: DpRect?,
    ) {
        val textMatcher = SemanticsMatcher("hasText") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true
        }
        val textNodes = composeRule
            .onAllNodes(textMatcher and windowMatcher, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .filter(::isVisibleInViewport)

        textNodes.forEach { node ->
            val layoutResults = mutableListOf<TextLayoutResult>()
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
            if (action?.action?.invoke(layoutResults) == true) {
                layoutResults.forEach { result ->
                    val isDeliberatelyEllipsized = result.layoutInput.overflow == TextOverflow.Ellipsis &&
                        (0 until result.lineCount).any(result::isLineEllipsized)
                    if (!isDeliberatelyEllipsized) {
                        val lineClipped = (0 until result.lineCount).any { line ->
                            val renderedLineWidth = result.getLineRight(line) - result.getLineLeft(line)
                            renderedLineWidth - result.size.width > TEXT_CLIP_EPSILON_PX
                        }
                        if (lineClipped) {
                            collectedSemanticsViolations.add(
                                "[$screenLabel] Clipped text '${describeNode(node)}' " +
                                    "(size=${result.size.width}x${result.size.height})",
                            )
                        }
                    }
                }
            }
            if (rootBounds != null) {
                val leftDp = pxToDp(node.boundsInRoot.left)
                val rightDp = pxToDp(node.boundsInRoot.right)
                if (leftDp < -TOUCH_EPSILON_DP || rightDp > rootBounds.right + TOUCH_EPSILON_DP) {
                    collectedSemanticsViolations.add(
                        "[$screenLabel] Horizontal spill '${describeNode(node)}': left=$leftDp, right=$rightDp, rootRight=${rootBounds.right}",
                    )
                }
            }
        }
    }

    /**
     * Resolves the root viewport [DpRect] for the active screen or modal dialog.
     *
     * @param isModalDialog `true` when checking inside a `ModalBottomSheet` dialog.
     */
    private fun resolveRootBounds(isModalDialog: Boolean): DpRect? {
        if (isModalDialog) return null
        val view = hostView ?: return null
        return DpRect(
            left = 0.dp,
            top = 0.dp,
            right = pxToDp(view.width.toFloat()),
            bottom = pxToDp(view.height.toFloat()),
        )
    }

    /**
     * Returns `true` when [node] has positive area and lies at least partially inside the viewport.
     *
     * @param node Candidate [SemanticsNode] inspected for visibility.
     */
    private fun isVisibleInViewport(node: SemanticsNode): Boolean {
        val view = hostView ?: return false
        val b = node.boundsInRoot
        if (b.width <= ZERO_FLOAT || b.height <= ZERO_FLOAT) return false
        if (b.bottom <= ZERO_FLOAT || b.top >= view.height.toFloat()) return false
        if (b.right <= ZERO_FLOAT || b.left >= view.width.toFloat()) return false
        return node.boundsInWindow.width > ZERO_FLOAT && node.boundsInWindow.height > ZERO_FLOAT
    }

    /**
     * Returns `true` when [node] lies completely inside the vertical viewport and inside every
     * scrollable ancestor's clip bounds (not partially scrolled off a scroll container boundary).
     *
     * @param node Candidate [SemanticsNode] inspected for unclipped bounds.
     */
    private fun isFullyInsideViewport(node: SemanticsNode): Boolean {
        val view = hostView ?: return false
        if (!isVisibleInViewport(node)) return false
        val b = node.boundsInRoot
        if (b.top <= VIEWPORT_EDGE_MARGIN_PX || b.bottom >= view.height.toFloat() - VIEWPORT_EDGE_MARGIN_PX) {
            return false
        }
        var ancestor = node.parent
        while (ancestor != null) {
            val isVerticalScroller = ancestor.config.contains(SemanticsProperties.VerticalScrollAxisRange)
            if (isVerticalScroller) {
                val sb = ancestor.boundsInRoot
                if (b.top <= sb.top + VIEWPORT_EDGE_MARGIN_PX ||
                    b.bottom >= sb.bottom - VIEWPORT_EDGE_MARGIN_PX
                ) {
                    return false
                }
            }
            ancestor = ancestor.parent
        }
        return true
    }

    /**
     * Returns `true` when [first] and [second] share an ancestor-descendant hierarchy.
     *
     * @param first First [SemanticsNode].
     * @param second Second [SemanticsNode].
     */
    private fun isAncestorOrDescendant(
        first: SemanticsNode,
        second: SemanticsNode,
    ): Boolean = isAncestor(first, second) || isAncestor(second, first)

    /**
     * Returns `true` when [candidateAncestor] appears on the parent chain of [node].
     *
     * @param candidateAncestor Potential ancestor [SemanticsNode].
     * @param node Target [SemanticsNode].
     */
    private fun isAncestor(
        candidateAncestor: SemanticsNode,
        node: SemanticsNode,
    ): Boolean {
        var current = node.parent
        while (current != null) {
            if (current.id == candidateAncestor.id) return true
            current = current.parent
        }
        return false
    }

    /**
     * Produces a concise identifier for [node] using its `testTag` or visible text.
     *
     * @param node Target [SemanticsNode].
     */
    private fun describeNode(node: SemanticsNode): String {
        val tag = node.config.getOrNull(SemanticsProperties.TestTag)
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        return listOfNotNull(tag, text).joinToString(" / ").ifBlank { "node#${node.id}" }
    }

    /**
     * Converts raw pixels [px] into [Dp] using the mounted [hostView] display density.
     *
     * @param px Pixel coordinate or dimension.
     */
    private fun pxToDp(px: Float): Dp {
        val density = hostView?.resources?.displayMetrics?.density ?: FALLBACK_DENSITY
        return (px / density).dp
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
     * Pumps Compose and Robolectric main queues until [condition] holds.
     *
     * @param condition Predicate polling ViewModel and Room state.
     */
    private fun awaitCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = AWAIT_TIMEOUT_MILLIS) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        composeRule.waitForIdle()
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
     * Creates a fully seeded deterministic [GoldenUiFixture] backed by an in-memory [FitDatabase].
     */
    private fun createSeededGoldenFixture(): GoldenUiFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = database
        val store = ViewModelStore()
        activeViewModelStore = store

        val clockHolder = ClockHolder(FIXED_NOW_MILLIS)
        val settingsRepo = InMemoryGoldenSettingsRepository()
        val apiKeyVault = InMemoryGoldenApiKeyVault()
        val settingsVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    SettingsViewModel(
                        settingsRepository = settingsRepo,
                        healthConnectManager = HealthConnectManager(FakeGrantedGoldenHealthGateway()),
                        apiKeyVault = apiKeyVault,
                    ).also { vm -> vm.refreshHealthPermissions() }
                }
            },
        )[SettingsViewModel::class.java]

        val rawRuns = buildDeterministicSeededRuns()
        val runRepo = OfflineFirstRunRepository(FakeGoldenRunSource(rawRuns), InMemoryGoldenAnnotationDao()) {
            clockHolder.nowMillis
        }
        val runsVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    RunsViewModel(
                        runRepository = runRepo,
                        settingsRepository = settingsRepo,
                        clockMillis = { clockHolder.nowMillis },
                        zoneId = ZoneOffset.UTC,
                    ).also { vm -> vm.syncRuns() }
                }
            },
        )[RunsViewModel::class.java]

        val coachRepo = OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(apiKeyVault = apiKeyVault, transport = NoOpGoldenCoachTransport()),
            clockMillis = { clockHolder.nowMillis },
            coachingCueDao = database.coachingCueDao(),
        )
        val coachVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    CoachViewModel(
                        coachRepository = coachRepo,
                        settingsRepository = settingsRepo,
                        apiKeyVault = apiKeyVault,
                        clockMillis = { clockHolder.nowMillis },
                    )
                }
            },
        )[CoachViewModel::class.java]

        val strengthRepo = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = RecordingGoldenStrengthGateway(),
            clockMillis = { clockHolder.nowMillis },
            sessionIdGenerator = { "golden-strength-${clockHolder.nextSessionIndex++}" },
        )
        seedCompletedHeavySquatSession(strengthRepository = strengthRepo, clockHolder = clockHolder)
        val strengthVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    StrengthViewModel(
                        repository = strengthRepo,
                        hapticCueEmitter = HapticCueEmitter {},
                        tickDelayMillis = MANUAL_TICK_DISABLED,
                        coachRepository = coachRepo,
                        clockMillis = { clockHolder.nowMillis },
                    )
                }
            },
        )[StrengthViewModel::class.java]

        return GoldenUiFixture(
            settingsViewModel = settingsVm,
            runsViewModel = runsVm,
            coachViewModel = coachVm,
            strengthViewModel = strengthVm,
        )
    }

    /**
     * Seeds one completed `Heavy Squat Based` lift 25 hours before [FIXED_NOW_MILLIS] so
     * lower-body fatigue guardrails, continuity labels, and adherence ring render deterministically.
     *
     * @param strengthRepository Backing [OfflineFirstStrengthRepository] writing to Room.
     * @param clockHolder Mutable [ClockHolder] temporarily shifted back 25h for historical completion.
     */
    private fun seedCompletedHeavySquatSession(
        strengthRepository: OfflineFirstStrengthRepository,
        clockHolder: ClockHolder,
    ) {
        val originalClock = clockHolder.nowMillis
        val completedAtMillis = FIXED_NOW_MILLIS - TWENTY_FIVE_HOURS_MILLIS
        clockHolder.nowMillis = completedAtMillis - THIRTY_MINUTES_MILLIS
        runBlocking {
            strengthRepository.ensureSeeded()
            val sessionId = checkNotNull(
                strengthRepository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT),
            )
            val sets = strengthRepository.activeSessionFlow.first()!!.exerciseGroups.first().sets
            sets.filter { set -> set.setType != SetType.WARMUP }.forEach { set ->
                strengthRepository.completeSetWithRir(set.setId, SEEDED_SQUAT_RIR)
            }
            clockHolder.nowMillis = completedAtMillis
            strengthRepository.finishSession(sessionId, updateMasterTemplate = false)
        }
        clockHolder.nowMillis = originalClock
    }

    /**
     * Builds two deterministic Zone 2 runs inside the `FIXED_NOW_MILLIS` training week with
     * heart rate, speed, and cadence samples for split & durability rendering.
     */
    private fun buildDeterministicSeededRuns(): List<RawRunRecord> = listOf(
        buildRunWithTelemetry(
            sessionId = PRIMARY_RUN_ID,
            title = "Morning Zone 2 Build",
            startEpochMillis = FIXED_NOW_MILLIS - TWO_HOURS_MILLIS,
            durationMinutes = PRIMARY_RUN_MINUTES,
            distanceMeters = PRIMARY_RUN_METERS,
            avgHrBpm = PRIMARY_RUN_AVG_HR,
        ),
        buildRunWithTelemetry(
            sessionId = SECONDARY_RUN_ID,
            title = "Midweek Aerobic Base",
            startEpochMillis = FIXED_NOW_MILLIS - TWO_DAYS_MILLIS,
            durationMinutes = SECONDARY_RUN_MINUTES,
            distanceMeters = SECONDARY_RUN_METERS,
            avgHrBpm = SECONDARY_RUN_AVG_HR,
        ),
    )

    /**
     * Builds a deterministic [RawRunRecord] with minute-by-minute HR, speed, and cadence samples.
     *
     * @param sessionId Stable session identifier.
     * @param title Display title of the run.
     * @param startEpochMillis UTC start timestamp in milliseconds.
     * @param durationMinutes Total duration in whole minutes.
     * @param distanceMeters Total covered distance in meters.
     * @param avgHrBpm Baseline heart rate in BPM.
     */
    private fun buildRunWithTelemetry(
        sessionId: String,
        title: String,
        startEpochMillis: Long,
        durationMinutes: Int,
        distanceMeters: Double,
        avgHrBpm: Int,
    ): RawRunRecord {
        val endEpochMillis = startEpochMillis + durationMinutes * ONE_MINUTE_MILLIS
        val speedMps = distanceMeters / (durationMinutes * SECONDS_PER_MINUTE)
        val hrSamples = (0 until durationMinutes).map { minute ->
            HeartRateSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * ONE_MINUTE_MILLIS,
                bpm = avgHrBpm + (minute % THREE_STEP),
            )
        }
        val speedSamples = (0 until durationMinutes).map { minute ->
            SpeedSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * ONE_MINUTE_MILLIS,
                metersPerSecond = speedMps,
            )
        }
        val cadenceSamples = (0 until durationMinutes).map { minute ->
            CadenceSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * ONE_MINUTE_MILLIS,
                stepsPerMinute = SEEDED_CADENCE_SPM,
            )
        }
        return RawRunRecord(
            sessionId = sessionId,
            title = title,
            startTimeEpochMillis = startEpochMillis,
            endTimeEpochMillis = endEpochMillis,
            distanceMeters = distanceMeters,
            heartRateSamples = hrSamples,
            speedSamples = speedSamples,
            dataOriginPackage = FITBIT_PACKAGE,
            cadenceSamples = cadenceSamples,
            elevationGainMeters = SEEDED_ELEVATION_METERS,
        )
    }

    /**
     * Mutable test clock and deterministic session index counter shared across repositories.
     *
     * @property nowMillis Current simulated UTC epoch timestamp in milliseconds.
     * @property nextSessionIndex Monotonic counter generating deterministic workout session IDs.
     */
    private class ClockHolder(
        var nowMillis: Long,
        var nextSessionIndex: Int = INITIAL_SESSION_INDEX,
    )

    /**
     * Holds the seeded ViewModels driving [FitApp] during golden snapshot verification.
     *
     * @property settingsViewModel Active [SettingsViewModel].
     * @property runsViewModel Active [RunsViewModel].
     * @property coachViewModel Active [CoachViewModel].
     * @property strengthViewModel Active [StrengthViewModel].
     */
    private class GoldenUiFixture(
        val settingsViewModel: SettingsViewModel,
        val runsViewModel: RunsViewModel,
        val coachViewModel: CoachViewModel,
        val strengthViewModel: StrengthViewModel,
    )

    /** In-memory [SettingsRepository] double configured with Base-Builder Zone 2 defaults. */
    private class InMemoryGoldenSettingsRepository : SettingsRepository {
        private val state = MutableStateFlow(
            UserSettings(
                zone2FloorBpm = DEFAULT_FLOOR_BPM,
                zone2CeilingBpm = DEFAULT_CEILING_BPM,
                runningStage = RunningStage.BASE_BUILDER_60M,
                weeklyGoalSessions = DEFAULT_WEEKLY_GOAL,
                coachModel = GeminiCoachModel.GEMINI_2_5_PRO,
                athleteProfileSummary = "Building aerobic base toward 60m Zone 2 and 2x/wk compound lifts.",
            ),
        )
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()
        override suspend fun updateFloorBpm(deltaBpm: Int) = state.update { adjustFloorBpm(it, deltaBpm) }
        override suspend fun updateCeilingBpm(deltaBpm: Int) = state.update { adjustCeilingBpm(it, deltaBpm) }
        override suspend fun resetZoneToDefault() = state.update {
            it.copy(zone2FloorBpm = DEFAULT_FLOOR_BPM, zone2CeilingBpm = DEFAULT_CEILING_BPM)
        }
        override suspend fun updateRunningStage(stage: RunningStage) = state.update { it.copy(runningStage = stage) }
        override suspend fun updateWeeklyGoal(deltaSessions: Int) = state.update { adjustWeeklyGoal(it, deltaSessions) }
        override suspend fun updateCoachModel(model: GeminiCoachModel) = state.update { it.copy(coachModel = model) }
        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val clean = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { it.copy(athleteProfileSummary = clean) }
        }
    }

    /** Granted [HealthConnectGateway] double for golden UI rendering. */
    private class FakeGrantedGoldenHealthGateway : HealthConnectGateway {
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE
        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * Static [HealthConnectRunSource] double returning seeded [RawRunRecord] sessions.
     *
     * @property runs Seeded [RawRunRecord] fixtures.
     */
    private class FakeGoldenRunSource(
        private val runs: List<RawRunRecord>,
    ) : HealthConnectRunSource {
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runs.filter { run ->
            run.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    /** In-memory [RunAnnotationDao] double retaining annotations within each test. */
    private class InMemoryGoldenAnnotationDao : RunAnnotationDao {
        private val mapFlow = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())
        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> = mapFlow.map { it.values.toList() }
        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? = mapFlow.value[sessionId]
        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            mapFlow.value = mapFlow.value + (entity.sessionId to entity)
        }
    }

    /** In-memory [ApiKeyVault] double simulating an encrypted key configured in Settings. */
    private class InMemoryGoldenApiKeyVault : ApiKeyVault {
        private val mutableStatus = MutableStateFlow(
            ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(FAKE_API_KEY)),
        )
        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()
        override fun resolveActiveApiKey(): String = FAKE_API_KEY
        override fun saveUserApiKey(rawApiKey: String) = Unit
        override fun clearUserApiKey() = Unit
    }

    /** Offline [CoachHttpTransport] double ensuring zero outbound network calls in golden tests. */
    private class NoOpGoldenCoachTransport : CoachHttpTransport {
        override suspend fun postGenerateContent(
            endpointUrl: String,
            apiKey: String,
            requestJsonBody: String,
        ): Pair<Int, String> = HTTP_OK to "{}"
    }

    /** No-op [HealthConnectStrengthGateway] double recording strength sessions in memory. */
    private class RecordingGoldenStrengthGateway : HealthConnectStrengthGateway {
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String = "hc-$clientRecordId"
    }

    /**
     * Deterministic rendering, fixture, comparison, and semantics constants for [SimplyFitGoldenScreenshotTest].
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
        private const val SUFFIX_DARK_100: String = "dark"
        private const val SUFFIX_LIGHT_130: String = "light_130font"
        private const val UTC_ZONE_ID: String = "UTC"
        private val FIXED_NOW_MILLIS: Long = Instant.parse("2026-11-28T16:00:00Z").toEpochMilli()
        private const val ONE_MINUTE_MILLIS: Long = 60_000L
        private const val THIRTY_MINUTES_MILLIS: Long = 30L * ONE_MINUTE_MILLIS
        private const val TWO_HOURS_MILLIS: Long = 7_200_000L
        private const val TWENTY_FIVE_HOURS_MILLIS: Long = 90_000_000L
        private const val TWO_DAYS_MILLIS: Long = 172_800_000L
        private const val SECONDS_PER_MINUTE: Int = 60
        private const val THREE_STEP: Int = 3
        private const val PRIMARY_RUN_ID: String = "golden-run-1"
        private const val SECONDARY_RUN_ID: String = "golden-run-2"
        private const val FITBIT_PACKAGE: String = "com.fitbit.FitbitMobile"
        private const val PRIMARY_RUN_MINUTES: Int = 42
        private const val PRIMARY_RUN_METERS: Double = 5_200.0
        private const val PRIMARY_RUN_AVG_HR: Int = 134
        private const val SECONDARY_RUN_MINUTES: Int = 36
        private const val SECONDARY_RUN_METERS: Double = 4_500.0
        private const val SECONDARY_RUN_AVG_HR: Int = 132
        private const val SEEDED_CADENCE_SPM: Double = 168.0
        private const val SEEDED_ELEVATION_METERS: Double = 42.0
        private const val SEEDED_SQUAT_RIR: Int = 2
        private const val STUDIO_TITLE_FIXTURE: String = "Hybrid Pull & Core"
        private const val DEFAULT_FLOOR_BPM: Int = 126
        private const val DEFAULT_CEILING_BPM: Int = 144
        private const val DEFAULT_WEEKLY_GOAL: Int = 3
        private const val SEEDED_TEMPLATE_COUNT: Int = 4
        private const val EXPECTED_SEEDED_RUNS: Int = 2
        private const val INITIAL_SESSION_INDEX: Int = 1
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val AWAIT_TIMEOUT_MILLIS: Long = 5_000L
        private const val SNACKBAR_AUTO_DISMISS_MILLIS: Long = 5_000L
        private const val HTTP_OK: Int = 200
        private const val ZERO_PX: Int = 0
        private const val ZERO_FLOAT: Float = 0f
        private const val FALLBACK_DENSITY: Float = 3f
        private const val PIXEL_SAMPLE_STEP: Int = 12
        private const val MIN_DISTINCT_COLORS: Int = 4
        private const val MIN_MULTI_WINDOW_ROOTS: Int = 2
        private const val COMPARE_CHANGE_THRESHOLD: Float = 0.0025f
        private const val COMPARE_MAX_DISTANCE: Float = 0.01f
        private const val COMPARE_SHIFT_PX: Int = 1
        private const val OVERLAP_EPSILON_PX: Float = 2f
        private const val TEXT_CLIP_EPSILON_PX: Float = 2f
        private const val VIEWPORT_EDGE_MARGIN_PX: Float = 2f
        private val MIN_TOUCH_TARGET_DP: Dp = 48.dp
        private val TOUCH_EPSILON_DP: Dp = 0.5.dp
        private const val FAKE_API_KEY: String = "test_local_golden_key_8A4F"
    }
}
