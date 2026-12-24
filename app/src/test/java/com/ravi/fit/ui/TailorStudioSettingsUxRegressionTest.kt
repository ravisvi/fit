package com.ravi.fit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.TailorSheetUiState
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.settings.AvailableModelsUiState
import com.ravi.fit.ui.settings.CloudSyncUiState
import com.ravi.fit.ui.settings.SettingsScreen
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.strength.TailorWorkoutSheetBody
import com.ravi.fit.ui.strength.TemplateStudioCallbacks
import com.ravi.fit.ui.strength.TemplateStudioScreen
import com.ravi.fit.ui.theme.FitTheme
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
 * Regression tests for Issue #100 covering `TailorWorkoutSheet` assisted zero-load copy and
 * compact chip/rationale density, `TemplateStudioScreen` disabled Save state, and `SettingsScreen`
 * `1.3x` single-line button labels and above-the-fold Health Connect visibility.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TailorStudioSettingsUxRegressionTest {

    /** Compose UI test rule driving screens inside Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root host Android [View] for measuring viewport height in fold-visibility checks. */
    private var hostView: View? = null

    /**
     * Verifies `TailorWorkoutSheetBody` renders `"Bodyweight / Set assist × 8"` instead of
     * `"0 lb assist × 8"` when baseline assist is zero, displays compact `"Sore"` chip copy,
     * and shows the shortened `"Matched to your last session."` normal-continuity rationale.
     */
    @Test
    fun tailorWorkoutSheet_hidesZeroLbAssist_andUsesCompactChipAndRationaleCopy() {
        val template = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val assistedSet = PrescribedSetSpec(
            setNumber = 1,
            setType = SetType.WORKING,
            weightLbs = 0.0,
            repsOrSeconds = 8,
            isTimedSet = false,
            targetRir = 2,
        )
        val assistedDiff = TailoredExerciseDiff(
            slotIndex = 0,
            exerciseId = "assisted_pull_ups",
            exerciseName = "Assisted Pull-ups",
            movementPattern = MovementPattern.VERTICAL_PULL,
            isAssistedMovement = true,
            previousTopWeightLbs = null,
            prescribedSets = listOf(assistedSet),
            summaryBeforeAfter = StrengthContinuityEngine.formatExerciseDiffSummary(
                previousTopWeightLbs = null,
                prescribedSets = listOf(assistedSet),
                isAssistedMovement = true,
            ),
        )
        val plan = TailoredWorkoutPlan(
            templateId = template.templateId,
            templateTitle = template.title,
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = 2,
            contextPillText = "2d ago",
            rationale = "Matched to your last session.",
            focusBadge = template.focusBadge,
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = listOf(assistedDiff),
        )
        val state = TailorSheetUiState(isOpen = true, template = template, activePlan = plan)

        composeRule.setContent {
            FitTheme(darkTheme = true) {
                TailorWorkoutSheetBody(
                    sheetState = state,
                    plan = plan,
                    onDismiss = {},
                    onSelectLegs = {},
                    onSelectTime = {},
                    onNudgeWeight = { _, _ -> },
                    onConfirmTailored = {},
                    onStartRawTemplate = {},
                )
            }
        }

        composeRule.onNodeWithText("Bodyweight / Set assist × 8").assertIsDisplayed()
        composeRule.onNodeWithText("0 lb assist", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Sore").assertIsDisplayed()
        composeRule.onNodeWithText("Matched to your last session.").assertIsDisplayed()
    }

    /**
     * Verifies `TailorRationaleBox` activates `"Thinking glow active"` when `isRefiningWithCoach`
     * is `true` and degrades safely to `"Thinking static"` when system reduced motion is enabled.
     */
    @Test
    fun tailorWorkoutSheet_thinkingGlow_respectsReducedMotion() {
        val template = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val plan = TailoredWorkoutPlan(
            templateId = template.templateId,
            templateTitle = template.title,
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = 2,
            contextPillText = "2d ago",
            rationale = "Checking coach recommendations.",
            focusBadge = template.focusBadge,
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = emptyList(),
        )
        val refiningState = TailorSheetUiState(
            isOpen = true,
            template = template,
            activePlan = plan,
            isRefiningWithCoach = true,
        )
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        try {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
            composeRule.setContent {
                FitTheme(darkTheme = true) {
                    TailorWorkoutSheetBody(
                        sheetState = refiningState,
                        plan = plan,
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
            val activeNode = composeRule.onNodeWithTag("tailor_rationale_box").assertIsDisplayed().fetchSemanticsNode()
            assertEquals("Thinking glow active", activeNode.config.getOrNull(SemanticsProperties.StateDescription))
            composeRule.onNodeWithText("Refining with Coach...").assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                previousScale,
            )
        }
    }

    /**
     * Verifies `TailorRationaleBox` enters reduced-motion static thinking mode when
     * `ANIMATOR_DURATION_SCALE` is `0f`.
     */
    @Test
    fun tailorWorkoutSheet_thinkingGlow_reducedMotionShowsStaticState() {
        val template = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val plan = TailoredWorkoutPlan(
            templateId = template.templateId,
            templateTitle = template.title,
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = 2,
            contextPillText = "2d ago",
            rationale = "Checking coach recommendations.",
            focusBadge = template.focusBadge,
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = emptyList(),
        )
        val refiningState = TailorSheetUiState(
            isOpen = true,
            template = template,
            activePlan = plan,
            isRefiningWithCoach = true,
        )
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        try {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                0f,
            )
            composeRule.setContent {
                FitTheme(darkTheme = true) {
                    TailorWorkoutSheetBody(
                        sheetState = refiningState,
                        plan = plan,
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
            val staticNode = composeRule.onNodeWithTag("tailor_rationale_box").assertIsDisplayed().fetchSemanticsNode()
            assertEquals("Thinking static", staticNode.config.getOrNull(SemanticsProperties.StateDescription))
            composeRule.onNodeWithText("Refining with Coach...").assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                previousScale,
            )
        }
    }

    /**
     * Verifies `TemplateStudioScreen` keeps the `"Save"` action disabled when slots are empty
     * while remaining displayed for accessible rendering.
     */
    @Test
    fun templateStudioScreen_disabledSaveButtonRemainsDisplayedWhenCannotSave() {
        val draft = TemplateStudioDraft(title = "Hybrid Pull & Core", slots = emptyList())
        assertFalse(draft.canSave)

        composeRule.setContent {
            FitTheme(darkTheme = true) {
                TemplateStudioScreen(
                    draft = draft,
                    availableExercises = StrengthSeedCatalog.defaultExercises(),
                    callbacks = TemplateStudioCallbacks(),
                )
            }
        }

        composeRule.onNodeWithTag("save_template_studio_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
    }

    /**
     * Verifies shortened `SettingsScreen` action labels stay on a single line without clipping at
     * `1.3x` accessibility font scale.
     */
    @Test
    fun settingsScreen_keepsShortButtonLabelsSingleLineAt130Font() {
        mountSettingsScreen(darkTheme = false, fontScale = LARGE_FONT_SCALE)
        assertSingleLineWithoutClipping("Reset (126–144 BPM)")
        assertSingleLineWithoutClipping("1. Base Builder (→ 60m Z2)")
        assertSingleLineWithoutClipping("2. NRC Plan (80/20 Run Log)")
    }

    /**
     * Verifies the 3 hairline-grouped sections (`Training Targets`, `Gym & Timers`,
     * `Connections & Setup`), top-right feedback icon, and 1-line `Health Connect` status row
     * opening its drill-down sheet in dark mode.
     */
    @Test
    fun settingsScreen_surfacesHealthConnectAboveFoldInDarkMode() {
        mountSettingsScreen(darkTheme = true, fontScale = DEFAULT_FONT_SCALE)

        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_group_training_targets").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_group_gym_timers").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_group_connections_setup").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_row_health_connect").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Health Connect").assertIsDisplayed()
        composeRule.onNodeWithText("7/7 ✓").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_row_health_connect").performClick()
        composeRule.onNodeWithTag("health_connect_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Health Connect (7/7 Granted)").assertIsDisplayed()
    }

    /**
     * Verifies `Connections & Setup` drill-down modal sheets for AI Coach (Google Sign-In status,
     * dynamic `/v1beta/models` Refresh + dropdown selection, Paste/Save/Clear) and GitHub Feedback
     * PAT (Paste/Save/Clear), plus top-right and row feedback triggers.
     */
    @Test
    fun settingsScreen_drillDownSheetsSupportDynamicModelsRefreshAndPasteClearSecrets() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("token", "fake_clipboard_secret_4321"))

        var refreshCount = 0
        var feedbackClicks = 0
        var savedGeminiKey = ""
        var savedGitHubToken = ""
        var uiState by mutableStateOf(
            SettingsUiState(
                settings = UserSettings(),
                healthPermissions = HealthPermissionState(
                    availability = HealthConnectAvailability.AVAILABLE,
                    grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                ),
                cloudSync = CloudSyncUiState(
                    isAvailable = true,
                    isSignedIn = true,
                    accountLabel = "r•••@gmail.com",
                ),
            ),
        )

        composeRule.setContent {
            FitTheme(darkTheme = true) {
                SettingsScreen(
                    uiState = uiState,
                    onAdjustFloorBpm = {},
                    onAdjustCeilingBpm = {},
                    onResetZoneToDefault = {},
                    onSelectRunningStage = {},
                    onAdjustWeeklyGoal = {},
                    onHealthConnectAction = {},
                    onSaveGeminiApiKey = { key ->
                        savedGeminiKey = key
                        uiState = uiState.copy(
                            apiKeyVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••4321"),
                        )
                    },
                    onClearGeminiApiKey = {
                        savedGeminiKey = ""
                        uiState = uiState.copy(apiKeyVaultStatus = ApiKeyVaultStatus())
                    },
                    onSaveGitHubFeedbackToken = { token ->
                        savedGitHubToken = token
                        uiState = uiState.copy(
                            gitHubTokenVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••4321"),
                        )
                    },
                    onClearGitHubFeedbackToken = {
                        savedGitHubToken = ""
                        uiState = uiState.copy(gitHubTokenVaultStatus = ApiKeyVaultStatus())
                    },
                    onSelectCoachModelId = { modelId ->
                        uiState = uiState.copy(
                            settings = uiState.settings.copy(selectedCoachModelId = modelId),
                            availableModels = uiState.availableModels.copy(selectedModelId = modelId),
                        )
                    },
                    onRefreshAvailableModels = {
                        refreshCount += 1
                        val liveModels = listOf(
                            GeminiModelOption.AUTO,
                            GeminiModelOption("gemini-3.1-pro-preview", "Gemini 3.1 Pro Preview"),
                            GeminiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash"),
                        )
                        uiState = uiState.copy(
                            settings = uiState.settings.copy(cachedCoachModels = liveModels.drop(1)),
                            availableModels = AvailableModelsUiState(
                                options = liveModels,
                                selectedModelId = uiState.availableModels.selectedModelId,
                                statusMessage = "Loaded 2 Gemini models",
                            ),
                        )
                    },
                    onOpenFeedback = { feedbackClicks += 1 },
                )
            }
        }

        // Top-right feedback icon + Send Feedback row
        composeRule.onNodeWithTag("global_feedback_trigger").performClick()
        composeRule.onNodeWithTag("settings_row_send_feedback").performScrollTo().performClick()
        assertEquals(2, feedbackClicks)

        // AI Coach sheet: Google Sign-In status, Paste/Save key, Refresh models, select dynamic model
        composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().performClick()
        composeRule.onNodeWithTag("ai_coach_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_google_auth_status_label").assertTextContains("r•••@gmail.com", substring = true)

        composeRule.onNodeWithTag("paste_gemini_key_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("save_gemini_key_button").performScrollTo().performClick()
        assertEquals("fake_clipboard_secret_4321", savedGeminiKey)
        composeRule.onNodeWithTag("clear_gemini_key_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("refresh_models_button").performScrollTo().performClick()
        assertEquals(1, refreshCount)
        composeRule.onNodeWithTag("models_refresh_status_label").assertTextContains("Loaded 2 Gemini models")

        composeRule.onNodeWithTag("coach_model_dropdown_trigger").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_model_option_gemini-3.1-pro-preview").performClick()
        assertEquals("gemini-3.1-pro-preview", uiState.settings.selectedCoachModelId)
        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()

        // GitHub Feedback PAT sheet: Paste/Save/Clear
        composeRule.onNodeWithTag("settings_row_github_feedback").performScrollTo().performClick()
        composeRule.onNodeWithTag("github_feedback_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("paste_github_feedback_token_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("save_github_feedback_token_button").performScrollTo().performClick()
        assertEquals("fake_clipboard_secret_4321", savedGitHubToken)
        composeRule.onNodeWithTag("clear_github_feedback_token_button").performScrollTo().performClick()
        assertEquals("", savedGitHubToken)
        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()
    }

    /**
     * Verifies AI Coach (`Paste`, `Save Key`, `Clear`, `Cancel`) and GitHub Feedback PAT (`Paste`,
     * `Save Encrypted PAT`, `Clear`) action rows wrap cleanly at `1.3x` font scale when encrypted
     * keys are saved so no Save button label is squeezed, ellipsized, or clipped and all controls
     * meet `>= 48.dp` touch height.
     */
    @Test
    fun settingsScreen_aiCoachAndGitHubSheetsKeepKeyActionLabelsSingleLineAndTouchSizedAt130Font() {
        val configuredState = SettingsUiState(
            settings = UserSettings(),
            healthPermissions = HealthPermissionState(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            ),
            apiKeyVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••4321"),
            gitHubTokenVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••9876"),
        )
        mountSettingsScreen(darkTheme = true, fontScale = LARGE_FONT_SCALE, uiState = configuredState)

        composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().performClick()
        composeRule.onNodeWithTag("ai_coach_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_api_key_editor_button").performScrollTo().performClick()

        assertActionButtonSingleLineAndTouchSized("paste_gemini_key_button", "Paste")
        assertActionButtonSingleLineAndTouchSized("save_gemini_key_button", "Save Key")
        assertActionButtonSingleLineAndTouchSized("clear_gemini_key_button", "Clear")
        assertActionButtonSingleLineAndTouchSized("cancel_api_key_editor_button", "Cancel")
        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()

        composeRule.onNodeWithTag("settings_row_github_feedback").performScrollTo().performClick()
        composeRule.onNodeWithTag("github_feedback_sheet").assertIsDisplayed()

        assertActionButtonSingleLineAndTouchSized("paste_github_feedback_token_button", "Paste")
        assertActionButtonSingleLineAndTouchSized("save_github_feedback_token_button", "Save Encrypted PAT")
        assertActionButtonSingleLineAndTouchSized("clear_github_feedback_token_button", "Clear")
    }

    /**
     * Mounts [SettingsScreen] with granted Health Connect permissions, [darkTheme], and [fontScale].
     *
     * @param darkTheme Whether dark Material 3 color tokens are active.
     * @param fontScale Accessibility font-scale multiplier applied via [LocalDensity].
     * @param uiState Optional [SettingsUiState] override for testing configured secret vaults.
     */
    private fun mountSettingsScreen(
        darkTheme: Boolean,
        fontScale: Float,
        uiState: SettingsUiState = SettingsUiState(
            settings = UserSettings(),
            healthPermissions = HealthPermissionState(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            ),
        ),
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
            ) {
                FitTheme(darkTheme = darkTheme) {
                    SettingsScreen(
                        uiState = uiState,
                        onAdjustFloorBpm = {},
                        onAdjustCeilingBpm = {},
                        onResetZoneToDefault = {},
                        onSelectRunningStage = {},
                        onAdjustWeeklyGoal = {},
                        onHealthConnectAction = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Asserts that a text node matching [label] renders on one line without ellipsis or glyph clipping.
     *
     * @param label Exact visible text of the control label to verify.
     */
    private fun assertSingleLineWithoutClipping(label: String) {
        val node = composeRule.onNodeWithText(label, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult action on '$label'", action?.action?.invoke(layoutResults) == true)
        val layout = layoutResults.firstOrNull()
        assertTrue("Expected TextLayoutResult for '$label'", layout != null)
        val resolvedLayout = requireNotNull(layout)
        assertEquals("Expected single line for '$label'", SINGLE_LINE_COUNT, resolvedLayout.lineCount)
        assertFalse("Expected no ellipsis for '$label'", resolvedLayout.isLineEllipsized(FIRST_LINE_INDEX))
        val renderedWidth = resolvedLayout.getLineRight(FIRST_LINE_INDEX) - resolvedLayout.getLineLeft(FIRST_LINE_INDEX)
        assertTrue(
            "Expected no horizontal clipping for '$label' ($renderedWidth vs ${resolvedLayout.size.width})",
            renderedWidth - resolvedLayout.size.width <= TEXT_CLIP_EPSILON_PX,
        )
        val nodeText = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        assertEquals(label, nodeText)
    }

    /**
     * Scrolls to the button identified by [tag], verifies it meets `48.dp` minimum touch height,
     * and checks its [label] renders on a single line without ellipsis or horizontal clipping.
     *
     * @param tag Test tag applied to the action button.
     * @param label Exact visible button label text.
     */
    private fun assertActionButtonSingleLineAndTouchSized(
        tag: String,
        label: String,
    ) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(TOUCH_TARGET_MIN_DP.dp)
        assertSingleLineWithoutClipping(label)
    }

    /**
     * Shared constants for [TailorStudioSettingsUxRegressionTest].
     */
    companion object {
        private const val DEFAULT_FONT_SCALE: Float = 1.0f
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val TOUCH_TARGET_MIN_DP: Int = 48
        private const val SINGLE_LINE_COUNT: Int = 1
        private const val FIRST_LINE_INDEX: Int = 0
        private const val TEXT_CLIP_EPSILON_PX: Float = 2f
    }
}
