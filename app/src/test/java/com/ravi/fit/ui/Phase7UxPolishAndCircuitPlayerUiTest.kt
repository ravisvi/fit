package com.ravi.fit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.adjustCeilingBpm
import com.ravi.fit.data.settings.adjustFloorBpm
import com.ravi.fit.data.settings.adjustWeeklyGoal
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * End-to-end Robolectric + Compose UI and deterministic Pixel (`411dp × 891dp`, `xxhdpi`, API 34)
 * Skia screenshot suite covering Phase 7 (`V0-07` UX & Gym-Floor Polish Sprint):
 * - Full-screen `ActiveStrengthScreen` hiding bottom navigation + sticky pinned `ActiveRestTimerBanner`.
 * - Warm-up `1RM ~` suppression, `2.5 lb` micro-loading & exact decimal keypad, and `>= 48.dp` touch targets.
 * - `Discard` confirmation dialog canceling safely vs. discarding back to `Strength`.
 * - Guided auto-advancing haptics-only Circuit Player + bodyweight `0 lb` hiding (`"Bodyweight"` + `"+ Load"`).
 * - Clean AI Coach user prompt bubble + bold markdown coach reply + `"Pro Coach"` badge.
 * - Collapsible Settings cards (`"Manage"`, `"Change Key"`, `"Guide"`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase7UxPolishAndCircuitPlayerUiTest {

    /** Compose test rule hosting composables inside a Robolectric-backed activity. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Root Android host view captured inside `setContent` for synchronous Skia bitmap rendering. */
    private var hostView: View? = null

    /** In-memory Room [FitDatabase] closed deterministically after each test. */
    private var activeDatabase: FitDatabase? = null

    /** [ViewModelStore] cleared before closing [activeDatabase] so `viewModelScope` cancels cleanly. */
    private var activeViewModelStore: ViewModelStore? = null

    /**
     * Cancels active ViewModels, drains the main looper, and releases the in-memory [FitDatabase].
     */
    @After
    fun tearDown() {
        activeViewModelStore?.clear()
        activeViewModelStore = null
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activeDatabase?.close()
        activeDatabase = null
        hostView = null
    }

    /**
     * Verifies Light Mode active strength UX polish: full-screen route hiding bottom nav, warm-up
     * 1RM suppression, `2.5 lb` micro-loading & exact decimal keypad (`187.5 lb`), sticky rest
     * timer remaining visible while scrolled to `Finish`, `>= 48.dp` completion target, and
     * `Discard` confirmation dialog cancel vs. confirm behavior while saving `p7_active_lift_light.png`.
     */
    @Test
    fun activeStrengthLight_microLoadingStickyTimerWarmupSuppressionAndDiscardDialog() {
        val fixture = createPhase7Fixture()
        mountPhase7FitApp(fixture = fixture, darkTheme = false)

        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.size == EXPECTED_TEMPLATE_COUNT }
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT &&
                active.exerciseGroups.isNotEmpty()
        }

        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_strength").assertDoesNotExist()

        val squatSets = activeGroup(fixture, FIRST_GROUP_ORDER).sets
        val warmupSet = squatSets.first { it.setType == SetType.WARMUP }
        val topSet = squatSets.first { it.setType == SetType.TOP }
        assertNull(warmupSet.estimatedOneRepMaxLbs)
        composeRule.onAllNodes(hasText(INITIAL_SQUAT_ONE_RM_LABEL)).assertCountEquals(NON_WARMUP_SQUAT_SETS)

        verifyMicroLoadingAndExactDecimalInput(fixture = fixture, topSetId = topSet.setId)

        val completeBounds = composeRule.onNodeWithTag("complete_set_${topSet.setId}").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected >= 48.dp touch height on complete_set_${topSet.setId}, got ${completeBounds.bottom - completeBounds.top}",
            (completeBounds.bottom - completeBounds.top) >= MIN_TOUCH_TARGET_DP.dp,
        )

        composeRule.onNodeWithTag("complete_set_${topSet.setId}").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.restTimer.isRunning }

        composeRule.onNodeWithTag("finish_strength_workout_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()

        composeRule.onNodeWithTag("exercise_group_$FIRST_GROUP_ORDER").performScrollTo()
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()
        captureArtifactScreenshot(SHOT_ACTIVE_LIFT_LIGHT)

        verifyDiscardConfirmationDialog(fixture = fixture)
    }

    /**
     * Verifies Dark Mode guided circuit player, bodyweight `0 lb` hiding, Strength AI Coach
     * markdown formatting + clean user bubble + `"Pro Coach"` badge, and compact collapsible
     * Settings cards (`"Manage"`, `"Change Key"`, `"Guide"`), saving 3 dark-mode screenshots.
     */
    @Test
    fun darkModeGuidedCircuit_strengthCoachMarkdown_andCompactSettings() {
        val fixture = createPhase7Fixture()
        mountPhase7FitApp(fixture = fixture, darkTheme = true)

        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.size == EXPECTED_TEMPLATE_COUNT }
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT &&
                active.exerciseGroups.isNotEmpty()
        }

        verifyGuidedCircuitAndBodyweightHidingDark(fixture = fixture)

        composeRule.onNodeWithTag("active_workout_back_button").performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()
        composeRule.onNodeWithTag("resume_active_workout_card").performScrollTo().assertIsDisplayed()

        verifyStrengthCoachCleanBubbleAndMarkdownDark(fixture = fixture)

        composeRule.onNodeWithTag("nav_settings").performClick()
        verifyCompactCollapsibleSettingsDark()
    }

    /**
     * Opens the inline exact-set editor for [topSetId], increments by `+2.5 lb`, then enters
     * `187.5 lb` via the decimal keypad and verifies `187.5 lb` and `1RM ~219 lb` render.
     *
     * @param fixture Active [Phase7UiFixture].
     * @param topSetId Room primary key of the `Barbell Back Squat` Top set.
     */
    private fun verifyMicroLoadingAndExactDecimalInput(
        fixture: Phase7UiFixture,
        topSetId: Long,
    ) {
        composeRule.onNodeWithTag("weight_cell_$topSetId").performClick()
        composeRule.onNodeWithTag("inline_set_editor_$topSetId").assertIsDisplayed()
        composeRule.onNodeWithTag("weight_micro_plus_$topSetId").performClick()
        awaitCondition { activeSet(fixture, topSetId).weightLbs == EXPECTED_MICRO_PLUS_LBS }

        composeRule.onNodeWithTag("weight_input_$topSetId").performTextReplacement(EXACT_MICRO_LOAD_TEXT)
        composeRule.onNodeWithTag("apply_exact_set_$topSetId").performClick()
        awaitCondition { activeSet(fixture, topSetId).weightLbs == EXACT_MICRO_LOAD_LBS }

        composeRule.onNodeWithText(EXACT_MICRO_LOAD_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText(EXPECTED_MICRO_LOAD_ONE_RM_LABEL).assertIsDisplayed()
    }

    /**
     * Opens the `Discard` confirmation dialog, verifies `"Keep Lifting"` retains the active session,
     * and then confirms `"Discard Workout"` returns cleanly to `Strength`.
     *
     * @param fixture Active [Phase7UiFixture].
     */
    private fun verifyDiscardConfirmationDialog(fixture: Phase7UiFixture) {
        composeRule.onNodeWithTag("discard_strength_workout_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("discard_workout_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_discard_workout_button").performClick()
        composeRule.onNodeWithTag("discard_workout_confirm_dialog").assertDoesNotExist()
        assertNotNull(fixture.strengthViewModel.uiState.value.activeSession)

        composeRule.onNodeWithTag("discard_strength_workout_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm_discard_workout_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()
    }

    /**
     * Verifies `guided_circuit_player_card`, bodyweight `0 lb` hiding on `Pull-ups + Negatives`,
     * advancing to `"Jump Rope / Transition"` (capturing `p7_guided_circuit_dark.png`), and
     * ticking down to trigger a haptics-only buzz (`buzzCount >= 1`, zero audio focus).
     *
     * @param fixture Active [Phase7UiFixture].
     */
    private fun verifyGuidedCircuitAndBodyweightHidingDark(fixture: Phase7UiFixture) {
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("guided_circuit_player_card").assertIsDisplayed()

        val firstBodyweightSetId = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first().setId
        composeRule.onNodeWithTag("add_load_toggle_$firstBodyweightSetId").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(BODYWEIGHT_LABEL)).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_minus_$firstBodyweightSetId").assertDoesNotExist()

        composeRule.onNodeWithTag("circuit_start_guided_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("circuit_current_station").assertIsDisplayed()
        composeRule.onNodeWithTag("circuit_countdown_text").assertIsDisplayed()
        composeRule.onNodeWithTag("circuit_skip_phase_button").assertIsDisplayed().performClick()

        composeRule.onNodeWithText(TRANSITION_STATION_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText(TRANSITION_COUNTDOWN_TEXT).assertIsDisplayed()
        captureArtifactScreenshot(SHOT_GUIDED_CIRCUIT_DARK)

        val initialBuzzCount = fixture.hapticEmitter.buzzCount
        composeRule.runOnIdle {
            repeat(CIRCUIT_TRANSITION_SECONDS) {
                fixture.strengthViewModel.stepGuidedCircuitDownOneSecond()
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "Expected haptic buzz on guided phase transition without audio focus.",
            fixture.hapticEmitter.buzzCount > initialBuzzCount,
        )
    }

    /**
     * Verifies `"Analyze Lift & RIR"` + `"Pro Coach"` badge, triggers analysis, asserts the concise
     * `"Analyze this workout"` user bubble and stripped bold markdown reply, and captures
     * `p7_strength_coach_dark.png`.
     *
     * @param fixture Active [Phase7UiFixture].
     */
    private fun verifyStrengthCoachCleanBubbleAndMarkdownDark(fixture: Phase7UiFixture) {
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(PRO_COACH_BADGE_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText(ANALYZE_LIFT_LABEL).assertIsDisplayed()
        composeRule.onNodeWithTag("coach_analyze_button").performClick()

        awaitCondition {
            fixture.coachViewModel.uiState.value.threadsByWorkoutKey.values.any { messages ->
                messages.size >= EXPECTED_COACH_MESSAGES
            } && fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }

        composeRule.onNodeWithTag("coach_message_$USER_BUBBLE_INDEX").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(CONCISE_ANALYZE_USER_BUBBLE).assertIsDisplayed()
        composeRule.onNodeWithTag("coach_message_$MODEL_BUBBLE_INDEX").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(FORMATTED_COACH_REPLY_SNIPPET, substring = true).assertIsDisplayed()
        assertEquals(ZERO_INT, composeRule.onAllNodes(hasText(RAW_BOLD_SYNTAX, substring = true)).fetchSemanticsNodes().size)
        captureArtifactScreenshot(SHOT_STRENGTH_COACH_DARK)
    }

    /**
     * Verifies the 3 hairline-grouped Settings sections and 1-line status rows, captures
     * `p7_settings_compact_dark.png`, and verifies opening the AI Coach and Watch Setup sheets.
     */
    private fun verifyCompactCollapsibleSettingsDark() {
        composeRule.onNodeWithTag("settings_group_training_targets").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_group_gym_timers").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_group_connections_setup").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_row_health_connect").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_row_watch_setup").performScrollTo().assertIsDisplayed()
        captureArtifactScreenshot(SHOT_SETTINGS_COMPACT_DARK)

        composeRule.onNodeWithTag("settings_row_ai_coach").performClick()
        composeRule.onNodeWithTag("ai_coach_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_api_key_editor_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("gemini_api_key_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_model_dropdown_trigger").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()

        composeRule.onNodeWithTag("settings_row_watch_setup").performScrollTo().performClick()
        composeRule.onNodeWithTag("watch_setup_sheet").assertIsDisplayed()
        composeRule.onNodeWithText(WATCH_CHECKLIST_STEP_ONE, substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sheet_close_button").performClick()
    }

    /**
     * Resolves the [ActiveExerciseGroup] at [order] from the active session.
     *
     * @param fixture Active [Phase7UiFixture].
     * @param order 0-based exercise order.
     */
    private fun activeGroup(
        fixture: Phase7UiFixture,
        order: Int,
    ): ActiveExerciseGroup = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        .exerciseGroups
        .first { group -> group.exerciseOrder == order }

    /**
     * Resolves a [LoggedStrengthSet] matching [setId] from the active session.
     *
     * @param fixture Active [Phase7UiFixture].
     * @param setId Room primary key of the target set.
     */
    private fun activeSet(
        fixture: Phase7UiFixture,
        setId: Long,
    ): LoggedStrengthSet = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        .exerciseGroups
        .flatMap { group -> group.sets }
        .first { set -> set.setId == setId }

    /**
     * Pumps Compose and Robolectric main queues until [condition] holds.
     *
     * @param condition Predicate polling reactive Room / ViewModel state.
     */
    private fun awaitCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = ASYNC_WAIT_TIMEOUT_MILLIS) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        composeRule.waitForIdle()
    }

    /**
     * Builds an isolated [Phase7UiFixture] backed by Room, [OfflineFirstStrengthRepository],
     * [StrengthViewModel], [OfflineFirstCoachRepository], and [CoachViewModel].
     */
    private fun createPhase7Fixture(): Phase7UiFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = database
        val store = ViewModelStore()
        activeViewModelStore = store
        var clockMillis = System.currentTimeMillis()
        val settingsRepository = InMemoryPhase7SettingsRepository()
        val apiKeyVault = InMemoryPhase7ApiKeyVault(initialKey = FAKE_API_KEY)
        val settingsViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    SettingsViewModel(
                        settingsRepository = settingsRepository,
                        healthConnectManager = HealthConnectManager(gateway = FakeGrantedPhase7HealthGateway()),
                        apiKeyVault = apiKeyVault,
                    ).also { vm -> vm.refreshHealthPermissions() }
                }
            },
        )[SettingsViewModel::class.java]

        var sessionCounter = SINGLE_STEP
        val strengthRepository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = RecordingPhase7StrengthGateway(),
            clockMillis = { clockMillis },
            sessionIdGenerator = { "p7-session-${sessionCounter++}" },
        )
        val hapticEmitter = RecordingPhase7HapticCueEmitter()
        val strengthViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    StrengthViewModel(
                        repository = strengthRepository,
                        hapticCueEmitter = hapticEmitter,
                        tickDelayMillis = MANUAL_TIMER_TICK_DISABLED,
                    )
                }
            },
        )[StrengthViewModel::class.java]
        val coachRepository = OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(
                apiKeyVault = apiKeyVault,
                transport = FakeMarkdownCoachTransport(),
            ),
            clockMillis = {
                clockMillis += MILLIS_PER_SECOND
                clockMillis
            },
        )
        val coachViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    CoachViewModel(
                        coachRepository = coachRepository,
                        settingsRepository = settingsRepository,
                        apiKeyVault = apiKeyVault,
                    )
                }
            },
        )[CoachViewModel::class.java]
        return Phase7UiFixture(
            settingsViewModel = settingsViewModel,
            strengthViewModel = strengthViewModel,
            coachViewModel = coachViewModel,
            hapticEmitter = hapticEmitter,
        )
    }

    /**
     * Mounts [FitApp] inside [FitTheme] connected to [fixture] and captures `hostView`.
     *
     * @param fixture Configured [Phase7UiFixture].
     * @param darkTheme Whether dark Material 3 theme tokens are applied.
     */
    private fun mountPhase7FitApp(
        fixture: Phase7UiFixture,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    coachViewModel = fixture.coachViewModel,
                    strengthViewModel = fixture.strengthViewModel,
                )
            }
        }
    }

    /**
     * Renders `hostView` synchronously via `Canvas` to the conversation artifact directory as
     * a full `411dp × 891dp` (`xxhdpi`) PNG screenshot.
     *
     * @param pngFileName Target `.png` filename inside [ARTIFACT_SCREENSHOT_DIR].
     */
    private fun captureArtifactScreenshot(pngFileName: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView) { "Expected captured hostView for $pngFileName" }
        assertTrue("Expected positive hostView width for $pngFileName", view.width > ZERO_INT)
        assertTrue("Expected positive hostView height for $pngFileName", view.height > ZERO_INT)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        val activeDialog = ShadowDialog.getLatestDialog()?.takeIf { dialog -> dialog.isShowing }
        activeDialog?.window?.decorView?.let { dialogView ->
            dialogView.measure(
                View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
            )
            dialogView.layout(ZERO_INT, ZERO_INT, view.width, view.height)
            dialogView.draw(canvas)
        }
        assertNonBlankRenderedBitmap(bitmap, pngFileName)

        val outFile = File(ARTIFACT_SCREENSHOT_DIR, pngFileName)
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        assertTrue("Expected non-empty PNG output at ${outFile.absolutePath}", outFile.isFile && outFile.length() > ZERO_LONG)
    }

    /**
     * Verifies [bitmap] contains multiple distinct opaque colors across a sample grid.
     *
     * @param bitmap Rendered Skia [Bitmap] to inspect.
     * @param pngFileName Screenshot filename included in diagnostics.
     */
    private fun assertNonBlankRenderedBitmap(
        bitmap: Bitmap,
        pngFileName: String,
    ) {
        val distinctColors = HashSet<Int>()
        var opaqueCount = ZERO_INT
        for (gx in ZERO_INT until PIXEL_GRID_SAMPLES) {
            val x = (gx * (bitmap.width - SINGLE_STEP)) / (PIXEL_GRID_SAMPLES - SINGLE_STEP)
            for (gy in ZERO_INT until PIXEL_GRID_SAMPLES) {
                val y = (gy * (bitmap.height - SINGLE_STEP)) / (PIXEL_GRID_SAMPLES - SINGLE_STEP)
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) > ZERO_INT) {
                    opaqueCount += SINGLE_STEP
                    distinctColors.add(pixel)
                }
            }
        }
        assertTrue("Expected opaque pixels in $pngFileName", opaqueCount > ZERO_INT)
        assertTrue("Expected >= $MIN_DISTINCT_COLORS colors in $pngFileName", distinctColors.size >= MIN_DISTINCT_COLORS)
    }

    /**
     * Bundles real Phase 7 ViewModels alongside the recording [RecordingPhase7HapticCueEmitter].
     *
     * @property settingsViewModel Real [SettingsViewModel].
     * @property strengthViewModel Real [StrengthViewModel].
     * @property coachViewModel Real [CoachViewModel].
     * @property hapticEmitter Recording haptics-only [RecordingPhase7HapticCueEmitter].
     */
    private class Phase7UiFixture(
        val settingsViewModel: SettingsViewModel,
        val strengthViewModel: StrengthViewModel,
        val coachViewModel: CoachViewModel,
        val hapticEmitter: RecordingPhase7HapticCueEmitter,
    )

    /**
     * Recording [HapticCueEmitter] verifying guided circuit phase transitions buzz without audio focus.
     */
    private class RecordingPhase7HapticCueEmitter : HapticCueEmitter {
        /** Total tactile completion buzzes emitted. */
        var buzzCount: Int = ZERO_INT

        /** Increments [buzzCount] on timer or guided phase transitions. */
        override fun triggerTimerCompletedBuzz() {
            buzzCount += SINGLE_STEP
        }
    }

    /**
     * In-memory [HealthConnectStrengthGateway] returning synthetic Health Connect IDs.
     */
    private class RecordingPhase7StrengthGateway : HealthConnectStrengthGateway {
        /**
         * Returns `"hc-$clientRecordId"` for completed workout persistence.
         */
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String = "hc-$clientRecordId"
    }

    /**
     * In-memory [HealthConnectGateway] reporting all Health Connect permissions granted.
     */
    private class FakeGrantedPhase7HealthGateway : HealthConnectGateway {
        /** Reports [HealthConnectAvailability.AVAILABLE]. */
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

        /** Returns all required Health Connect permission scopes. */
        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * In-memory [SettingsRepository] supporting Phase 7 Strength, Coach, and Settings UI flows.
     *
     * @param initialSettings Initial [UserSettings] snapshot.
     */
    private class InMemoryPhase7SettingsRepository(
        initialSettings: UserSettings = UserSettings(),
    ) : SettingsRepository {
        private val state = MutableStateFlow(initialSettings)

        /** Stream of [UserSettings] updates. */
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

        /** Adjusts Zone 2 floor BPM by [deltaBpm]. */
        override suspend fun updateFloorBpm(deltaBpm: Int) {
            state.update { adjustFloorBpm(it, deltaBpm) }
        }

        /** Adjusts Zone 2 ceiling BPM by [deltaBpm]. */
        override suspend fun updateCeilingBpm(deltaBpm: Int) {
            state.update { adjustCeilingBpm(it, deltaBpm) }
        }

        /** Restores Zone 2 defaults (`126–144 BPM`). */
        override suspend fun resetZoneToDefault() {
            state.update { it.copy(zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM, zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM) }
        }

        /** Adjusts weekly hybrid goal by [deltaSessions]. */
        override suspend fun updateWeeklyGoal(deltaSessions: Int) {
            state.update { adjustWeeklyGoal(it, deltaSessions) }
        }

        /** Updates [RunningStage] to [stage]. */
        override suspend fun updateRunningStage(stage: RunningStage) {
            state.update { it.copy(runningStage = stage) }
        }

        /** Updates active [GeminiCoachModel] to [model]. */
        override suspend fun updateCoachModel(model: GeminiCoachModel) {
            state.update { it.copy(coachModel = model) }
        }

        /** Updates persisted athlete profile context to [profileSummary]. */
        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val clean = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { it.copy(athleteProfileSummary = clean) }
        }
    }

    /**
     * In-memory [ApiKeyVault] double emitting [ApiKeySource.ENCRYPTED_ON_DEVICE] status.
     *
     * @param initialKey Optional pre-configured test key string.
     */
    private class InMemoryPhase7ApiKeyVault(
        initialKey: String?,
    ) : ApiKeyVault {
        private var storedKey: String? = initialKey
        private val mutableStatus = MutableStateFlow(computeStatus())

        /** Reactive [ApiKeyVaultStatus] stream. */
        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

        /** Returns the active key or `null` when unconfigured. */
        override fun resolveActiveApiKey(): String? = storedKey

        /** Stores [rawApiKey] in memory and updates [statusFlow]. */
        override fun saveUserApiKey(rawApiKey: String) {
            storedKey = rawApiKey.trim().takeIf(String::isNotEmpty)
            mutableStatus.value = computeStatus()
        }

        /** Clears the in-memory key and updates [statusFlow]. */
        override fun clearUserApiKey() {
            storedKey = null
            mutableStatus.value = computeStatus()
        }

        /** Computes masked [ApiKeyVaultStatus] from [storedKey]. */
        private fun computeStatus(): ApiKeyVaultStatus {
            val key = storedKey ?: return ApiKeyVaultStatus()
            return ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
        }
    }

    /**
     * Fake [CoachHttpTransport] returning formatted markdown coach prose with `**bold**` spans
     * and `- ` list bullets so UI tests verify stripped tokens and bullet rendering.
     */
    private class FakeMarkdownCoachTransport : CoachHttpTransport {
        /**
         * Returns a synthetic HTTP 200 Gemini JSON candidate reply.
         */
        override suspend fun postGenerateContent(
            endpointUrl: String,
            apiKey: String,
            requestJsonBody: String,
        ): Pair<Int, String> {
            val part = JSONObject().put("text", COACH_MARKDOWN_REPLY)
            val content = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
            val candidate = JSONObject().put("content", content)
            val body = JSONObject().put("candidates", JSONArray().put(candidate)).toString()
            return HTTP_OK to body
        }
    }

    /**
     * Deterministic test tags, physiological assertions, and artifact output paths for Phase 7.
     */
    companion object {
        private const val ARTIFACT_SCREENSHOT_DIR: String =
            "build/reports/phase7_screenshots"
        private const val SHOT_ACTIVE_LIFT_LIGHT: String = "p7_active_lift_light.png"
        private const val SHOT_GUIDED_CIRCUIT_DARK: String = "p7_guided_circuit_dark.png"
        private const val SHOT_STRENGTH_COACH_DARK: String = "p7_strength_coach_dark.png"
        private const val SHOT_SETTINGS_COMPACT_DARK: String = "p7_settings_compact_dark.png"

        private const val EXPECTED_TEMPLATE_COUNT: Int = 4
        private const val FIRST_GROUP_ORDER: Int = 0
        private const val NON_WARMUP_SQUAT_SETS: Int = 3
        private const val MIN_TOUCH_TARGET_DP: Int = 48
        private const val EXPECTED_MICRO_PLUS_LBS: Double = 167.5
        private const val EXACT_MICRO_LOAD_TEXT: String = "187.5"
        private const val EXACT_MICRO_LOAD_LBS: Double = 187.5
        private const val EXACT_MICRO_LOAD_LABEL: String = "187.5 lb"
        private const val EXPECTED_MICRO_LOAD_ONE_RM_LABEL: String = "1RM ~219 lb"
        private const val INITIAL_SQUAT_ONE_RM_LABEL: String = "1RM ~193 lb"

        private const val BODYWEIGHT_LABEL: String = "Bodyweight"
        private const val TRANSITION_STATION_LABEL: String = "Jump Rope / Transition"
        private const val TRANSITION_COUNTDOWN_TEXT: String = "00:30"
        private const val CIRCUIT_TRANSITION_SECONDS: Int = 30

        private const val PRO_COACH_BADGE_LABEL: String = "Gemini 4 Hydrogen"
        private const val ANALYZE_LIFT_LABEL: String = "Analyze Lift & RIR"
        private const val CONCISE_ANALYZE_USER_BUBBLE: String = "Analyze this workout"
        private const val EXPECTED_COACH_MESSAGES: Int = 2
        private const val USER_BUBBLE_INDEX: Int = 0
        private const val MODEL_BUBBLE_INDEX: Int = 1
        private const val RAW_BOLD_SYNTAX: String = "**"
        private const val FORMATTED_COACH_REPLY_SNIPPET: String =
            "Top Set Diagnosis: Keep RIR 1–2 on your working sets"
        private const val COACH_MARKDOWN_REPLY: String =
            "**Top Set Diagnosis:** Keep RIR 1–2 on your working sets and cap tomorrow's Zone 2 run at 139 BPM.\n" +
                "- Progress **Barbell Back Squat** by **2.5 lb** once all working sets finish at RIR 2+.\n" +
                "- Keep **Jump Rope** transitions relaxed to protect aerobic cadence."

        private const val WATCH_CHECKLIST_STEP_ONE: String = "1. Fitbit Exercise (Pixel Watch 3)"
        private const val FAKE_API_KEY: String = "test_local_vault_key_7B2E"
        private const val HTTP_OK: Int = 200
        private const val ASYNC_WAIT_TIMEOUT_MILLIS: Long = 6_000L
        private const val MANUAL_TIMER_TICK_DISABLED: Long = 0L
        private const val MILLIS_PER_SECOND: Long = 1_000L

        private const val FULL_PNG_QUALITY: Int = 100
        private const val PIXEL_GRID_SAMPLES: Int = 16
        private const val MIN_DISTINCT_COLORS: Int = 4
        private const val SINGLE_STEP: Int = 1
        private const val ZERO_INT: Int = 0
        private const val ZERO_LONG: Long = 0L
    }
}
