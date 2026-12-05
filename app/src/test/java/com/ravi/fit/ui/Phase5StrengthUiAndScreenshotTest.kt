package com.ravi.fit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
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
import com.ravi.fit.domain.coach.StrengthCoachContext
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
import java.time.Instant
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
 * End-to-end Robolectric + Compose UI regression, semantics, and deterministic Pixel (`411dp × 891dp`,
 * `xxhdpi`, API 34) Skia screenshot suite covering Phase 5 (`V0-05`: Autoregulated Strength &
 * Timed-Circuit Logger + Live Strength AI Coach).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase5StrengthUiAndScreenshotTest {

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
     * Verifies light-theme Phase 5 Heavy Squat flow end-to-end: 4 personal templates, live session
     * cloning, `+5 lb` weight stepper, early `RIR 0` fatigue hint & rest timer, `+ Add Set` +
     * movement-pattern swap, *"Keep Original vs. Update Template"* prompt, Health Connect strength
     * write, and Live Cloud Gemini Strength AI Coach analyzing `Barbell Back Squat` + `24–36h` recovery.
     */
    @Test
    fun heavySquatSession_triggersEarlyRirZeroHint_swapsAndAddsSet_updatesTemplate_andCoachesLight() {
        val fixture = createPhase5Fixture()
        mountPhase5FitApp(fixture = fixture, darkTheme = false)

        navigateToStrengthVerifyFourTemplatesAndCapture(fixture = fixture)
        startHeavySquatLogRirZeroTopSetAddSetAndCapture(fixture = fixture)
        swapAccessoryMovementAndOpenFinishPromptLight(fixture = fixture)
        confirmUpdateTemplateVerifyHistoryAndStrengthCoachLight(fixture = fixture)
    }

    /**
     * Verifies dark-theme Phase 5 Home Full Body Timed Circuit flow end-to-end: haptics-only
     * `"45s Work"`, `"30s Jump Rope"`, `"90s Rest"`, and `"20s Core"` quick timers, `"+15s"` live
     * extension, Dark Mode Skia screenshot, and tactile completion buzz with zero audio focus.
     */
    @Test
    fun homeFullBodyTimedCircuit_rendersHapticsOnlyStationTimers_extendsCountdown_andCapturesDark() {
        val fixture = createPhase5Fixture()
        mountPhase5FitApp(fixture = fixture, darkTheme = true)

        navigateToStrengthAndStartTimedCircuitDark(fixture = fixture)
        verifyCircuitQuickTimersTriggerWorkPlus15sAndCaptureDark(fixture = fixture)
        verifyHapticsOnlyTimerCompletionBuzzesWithoutAudioFocus(fixture = fixture)
    }

    /**
     * Navigates to `Strength`, verifies all 4 personal routines render with `"Start Workout"`
     * buttons, scrolls back to the top header, and captures `01_phase5_strength_templates_light.png`.
     *
     * @param fixture Active [Phase5UiFixture] exposing Room-backed [StrengthViewModel].
     */
    private fun navigateToStrengthVerifyFourTemplatesAndCapture(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsSelected()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.templates.size == EXPECTED_TEMPLATE_COUNT &&
                fixture.strengthViewModel.uiState.value.exercises.isNotEmpty()
        }
        assertTemplateCardDisplayedWithStartButton(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH, TITLE_HEAVY_BENCH)
        assertTemplateCardDisplayedWithStartButton(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT, TITLE_HEAVY_SQUAT)
        assertTemplateCardDisplayedWithStartButton(StrengthSeedCatalog.TEMPLATE_HEAVY_DEADLIFT, TITLE_HEAVY_DEADLIFT)
        assertTemplateCardDisplayedWithStartButton(StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT, TITLE_HOME_CIRCUIT)
        composeRule.onNodeWithTag("template_card_${StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH}").performScrollTo()
        capturePixelScreenshot(SHOT_01_STRENGTH_TEMPLATES_LIGHT)
    }

    /**
     * Scrolls to `template_card_[templateId]` and verifies both [expectedTitle] and `"Start Workout"` render.
     *
     * @param templateId Stable [StrengthSeedCatalog] template identifier.
     * @param expectedTitle Human-readable routine card title.
     */
    private fun assertTemplateCardDisplayedWithStartButton(
        templateId: String,
        expectedTitle: String,
    ) {
        composeRule.onNodeWithTag("template_card_$templateId").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(expectedTitle).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("start_template_$templateId")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals(START_WORKOUT_LABEL)
    }

    /**
     * Starts `heavy_squat`, adjusts Top set `+5 lb`, logs `RIR 0` and completes it, verifies the
     * rest timer and `rir_zero_hint_0` banner appear, clicks `+ Add Set`, and captures screenshot `02`.
     *
     * @param fixture Active [Phase5UiFixture] tracking Room session and timer state.
     */
    private fun startHeavySquatLogRirZeroTopSetAddSetAndCapture(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT &&
                active.exerciseGroups.isNotEmpty()
        }
        composeRule.onNodeWithTag("active_strength_workout_card").assertIsDisplayed()
        val topSetId = activeSquatTopSet(fixture).setId
        adjustAndCompleteTopSquatSetAtRirZero(fixture = fixture, topSetId = topSetId)

        composeRule.onNodeWithTag("add_set_$FIRST_EXERCISE_ORDER").performScrollTo().performClick()
        awaitCondition {
            activeExerciseGroup(fixture, FIRST_EXERCISE_ORDER).sets.size == EXPECTED_UPDATED_SQUAT_SETS &&
                fixture.strengthViewModel.uiState.value.activeSession?.hasStructuralChanges == true
        }
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("rir_zero_hint_$FIRST_EXERCISE_ORDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(EARLY_RIR_ZERO_SNIPPET, substring = true).assertIsDisplayed()
        capturePixelScreenshot(SHOT_02_ACTIVE_SQUAT_RIR0_TIMER_LIGHT)
    }

    /**
     * Increments [topSetId] by `+5 lb` (`170 lb`), selects `RIR 0`, marks it done, and verifies
     * Epley 1RM, `active_rest_timer_banner`, and `rir_zero_hint_0` update reactively.
     *
     * @param fixture Active [Phase5UiFixture] exposing [StrengthViewModel].
     * @param topSetId Room primary key of the `Barbell Back Squat` Top set.
     */
    private fun adjustAndCompleteTopSquatSetAtRirZero(
        fixture: Phase5UiFixture,
        topSetId: Long,
    ) {
        composeRule.onNodeWithTag("weight_plus_$topSetId").performScrollTo().performClick()
        awaitCondition { activeSquatTopSet(fixture).weightLbs == EXPECTED_TOP_SQUAT_WEIGHT_LBS }
        composeRule.onNodeWithText(EXPECTED_TOP_SQUAT_WEIGHT_LABEL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(EXPECTED_TOP_SQUAT_ONE_RM_LABEL).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("rir_${topSetId}_$ZERO_RIR").performScrollTo().performClick()
        awaitCondition {
            activeSquatTopSet(fixture).rir == ZERO_RIR &&
                activeSquatTopSet(fixture).isCompleted &&
                fixture.strengthViewModel.uiState.value.restTimer.isRunning &&
                activeExerciseGroup(fixture, FIRST_EXERCISE_ORDER).showEarlyRirZeroHint
        }
        composeRule.onNodeWithTag("complete_set_$topSetId").performScrollTo().assertIsDisplayed()
    }

    /**
     * Swaps `exercise_group_1` within `Vertical Pull`, clicks `finish_strength_workout_button`,
     * verifies `finish_template_choice_prompt`, and captures `03_phase5_finish_template_prompt_light.png`.
     *
     * @param fixture Active [Phase5UiFixture] managing workout clock and state.
     */
    private fun swapAccessoryMovementAndOpenFinishPromptLight(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("swap_exercise_$SECOND_EXERCISE_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_picker_$SECOND_EXERCISE_ORDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("swap_option_${SECOND_EXERCISE_ORDER}_$SWAPPED_VERTICAL_PULL_ID")
            .performScrollTo()
            .performClick()
        awaitCondition {
            activeExerciseGroup(fixture, SECOND_EXERCISE_ORDER).exerciseId == SWAPPED_VERTICAL_PULL_ID
        }

        fixture.advanceClock(WORKOUT_DURATION_MILLIS)
        composeRule.onNodeWithTag("finish_strength_workout_button").performScrollTo().performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.showFinishTemplatePrompt }
        composeRule.onNodeWithTag("finish_template_choice_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_keep_template_button")
            .assertIsDisplayed()
            .assertTextEquals(KEEP_ORIGINAL_TEMPLATE_LABEL)
        composeRule.onNodeWithTag("finish_update_template_button")
            .assertIsDisplayed()
            .assertTextEquals(UPDATE_TEMPLATE_LABEL)
        capturePixelScreenshot(SHOT_03_FINISH_TEMPLATE_PROMPT_LIGHT)
    }

    /**
     * Clicks `finish_update_template_button`, verifies template evolution + Health Connect write +
     * `completed_strength_sessions_section`, triggers `coach_analyze_button`, and captures screenshot `04`.
     *
     * @param fixture Active [Phase5UiFixture] holding Strength and Coach ViewModels.
     */
    private fun confirmUpdateTemplateVerifyHistoryAndStrengthCoachLight(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("finish_update_template_button").performClick()
        awaitCondition {
            val state = fixture.strengthViewModel.uiState.value
            val squatTemplate = state.templates.firstOrNull { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
            state.activeSession == null &&
                state.completedSessions.size == SINGLE_COUNT &&
                squatTemplate?.slots?.firstOrNull()?.targetSets == EXPECTED_UPDATED_SQUAT_SETS
        }
        val updatedSquat = fixture.strengthViewModel.uiState.value.templates
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        assertEquals(SWAPPED_VERTICAL_PULL_ID, updatedSquat.slots[SECOND_EXERCISE_ORDER].exerciseId)
        assertEquals(SINGLE_COUNT, fixture.hcStrengthGateway.writeCount)

        composeRule.onNodeWithTag("completed_strength_sessions_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(ACTIVE_IN_COACH_LABEL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_analyze_button").performScrollTo().performClick()
        assertStrengthCoachTelemetryAndReplyAndCapture(fixture = fixture)
    }

    /**
     * Waits for the Room-persisted Strength AI Coach reply, verifies outbound telemetry contains
     * `Barbell Back Squat` sets + `24–36h` run recovery hint, and captures screenshot `04`.
     *
     * @param fixture Active [Phase5UiFixture] recording outbound Gemini JSON payloads.
     */
    private fun assertStrengthCoachTelemetryAndReplyAndCapture(fixture: Phase5UiFixture) {
        val completedId = fixture.strengthViewModel.uiState.value.completedSessions.single().sessionId
        val workoutKey = "${StrengthCoachContext.STRENGTH_KEY_PREFIX}$completedId"
        awaitCondition {
            (fixture.coachViewModel.uiState.value.threadsByWorkoutKey[workoutKey]?.size ?: ZERO_INT) >=
                EXPECTED_COACH_TURN_MESSAGES &&
                fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }
        assertEquals(SINGLE_COUNT, fixture.coachTransport.callCount)
        assertFalse(fixture.coachTransport.lastEndpointUrl.contains(FAKE_VAULT_API_KEY))
        assertTrue(fixture.coachTransport.lastRequestJsonBody.contains(SQUAT_EXERCISE_NAME))
        assertTrue(fixture.coachTransport.lastRequestJsonBody.contains(EXPECTED_SQUAT_PROMPT_SET_LINE))
        assertTrue(fixture.coachTransport.lastRequestJsonBody.contains(LOWER_BODY_RECOVERY_WINDOW))

        composeRule.onNodeWithTag("coach_message_$MODEL_REPLY_BUBBLE_INDEX").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(STRENGTH_COACH_DIAGNOSIS_PHRASE, substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(STRENGTH_COACH_RECOVERY_PHRASE, substring = true).assertIsDisplayed()
        capturePixelScreenshot(SHOT_04_COMPLETED_STRENGTH_COACH_LIGHT)
    }

    /**
     * Navigates to `Strength` in dark mode, starts `home_full_body_circuit`, and verifies the
     * Zero Audio Focus timed-circuit logger card opens.
     *
     * @param fixture Active [Phase5UiFixture] exposing [StrengthViewModel].
     */
    private fun navigateToStrengthAndStartTimedCircuitDark(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("nav_strength").assertIsSelected()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.templates.size == EXPECTED_TEMPLATE_COUNT
        }
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT &&
                active.exerciseGroups.isNotEmpty()
        }
        composeRule.onNodeWithTag("active_strength_workout_card").assertIsDisplayed()
        composeRule.onNodeWithText(ZERO_AUDIO_FOCUS_SUBTITLE).performScrollTo().assertIsDisplayed()
    }

    /**
     * Verifies `"45s Work"`, `"30s Jump Rope"`, `"90s Rest"`, and `"20s Core"` buttons render,
     * triggers `"45s Work"` + `"+15s"` (`60s`), and captures `05_phase5_timed_circuit_dark.png`.
     *
     * @param fixture Active [Phase5UiFixture] exposing [StrengthViewModel] timer state.
     */
    private fun verifyCircuitQuickTimersTriggerWorkPlus15sAndCaptureDark(fixture: Phase5UiFixture) {
        composeRule.onNodeWithTag("timer_work_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals(LABEL_TIMER_WORK)
        composeRule.onNodeWithTag("timer_transition_button")
            .assertIsDisplayed()
            .assertTextEquals(LABEL_TIMER_TRANSITION)
        composeRule.onNodeWithTag("timer_rest_button")
            .assertIsDisplayed()
            .assertTextEquals(LABEL_TIMER_REST)
        composeRule.onNodeWithTag("timer_core_button")
            .assertIsDisplayed()
            .assertTextEquals(LABEL_TIMER_CORE)

        composeRule.onNodeWithTag("timer_work_button").performClick()
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()
        composeRule.onNodeWithText(INITIAL_WORK_BANNER_TEXT).assertIsDisplayed()

        composeRule.onNodeWithTag("timer_add_15s_button").performClick()
        assertEquals(EXTENDED_WORK_TIMER_SECONDS, fixture.strengthViewModel.uiState.value.restTimer.remainingSeconds)
        composeRule.onNodeWithText(EXTENDED_WORK_BANNER_TEXT).assertIsDisplayed()
        capturePixelScreenshot(SHOT_05_TIMED_CIRCUIT_DARK)
    }

    /**
     * Verifies ticking a station timer down to `0s` triggers [RecordingHapticCueEmitter] cleanly
     * without requesting Android audio focus.
     *
     * @param fixture Active [Phase5UiFixture] holding [StrengthViewModel] and [RecordingHapticCueEmitter].
     */
    private fun verifyHapticsOnlyTimerCompletionBuzzesWithoutAudioFocus(fixture: Phase5UiFixture) {
        assertEquals(ZERO_INT, fixture.hapticEmitter.buzzCount)
        composeRule.runOnIdle {
            fixture.strengthViewModel.startQuickTimer(LABEL_TIMER_CORE, SINGLE_SECOND_TIMER)
            fixture.strengthViewModel.stepTimerDownOneSecond()
        }
        composeRule.waitForIdle()
        assertFalse(fixture.strengthViewModel.uiState.value.restTimer.isRunning)
        assertEquals(SINGLE_COUNT, fixture.hapticEmitter.buzzCount)
    }

    /**
     * Resolves the [ActiveExerciseGroup] at [exerciseOrder] from [fixture]'s active workout session.
     *
     * @param fixture Active [Phase5UiFixture].
     * @param exerciseOrder 0-based exercise order within the active session.
     * @return Matching [ActiveExerciseGroup].
     */
    private fun activeExerciseGroup(
        fixture: Phase5UiFixture,
        exerciseOrder: Int,
    ): ActiveExerciseGroup = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        .exerciseGroups
        .first { group -> group.exerciseOrder == exerciseOrder }

    /**
     * Resolves the `SetType.TOP` [LoggedStrengthSet] for `Barbell Back Squat` (`exerciseOrder = 0`).
     *
     * @param fixture Active [Phase5UiFixture].
     * @return Primary heavy [LoggedStrengthSet] row.
     */
    private fun activeSquatTopSet(fixture: Phase5UiFixture): LoggedStrengthSet =
        activeExerciseGroup(fixture, FIRST_EXERCISE_ORDER).sets.first { set -> set.setType == SetType.TOP }

    /**
     * Pumps Compose and Robolectric main queues until [condition] holds, then settles idle state.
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
     * Builds an isolated [Phase5UiFixture] wired to a real in-memory Room [FitDatabase],
     * [OfflineFirstStrengthRepository], [StrengthViewModel], [OfflineFirstCoachRepository], and [CoachViewModel].
     *
     * @return Configured [Phase5UiFixture] ready for Compose UI mounting.
     */
    private fun createPhase5Fixture(): Phase5UiFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = database
        val store = ViewModelStore()
        activeViewModelStore = store
        var clockMillis = INITIAL_EPOCH_MILLIS
        val settingsRepository = InMemoryPhase5SettingsRepository()
        val apiKeyVault = InMemoryApiKeyVault(initialKey = FAKE_VAULT_API_KEY)
        val settingsViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    createGrantedSettingsViewModel(settingsRepository, apiKeyVault)
                }
            },
        )[SettingsViewModel::class.java]
        val hcStrengthGateway = RecordingStrengthGateway()
        val hapticEmitter = RecordingHapticCueEmitter()
        val strengthViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    createStrengthViewModel(database, hcStrengthGateway, hapticEmitter) { clockMillis }
                }
            },
        )[StrengthViewModel::class.java]
        val coachTransport = FakeStrengthCoachHttpTransport()
        val coachViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    createCoachViewModel(database, settingsRepository, apiKeyVault, coachTransport) {
                        clockMillis += MILLIS_PER_SECOND
                        clockMillis
                    }
                }
            },
        )[CoachViewModel::class.java]
        return Phase5UiFixture(
            settingsViewModel = settingsViewModel,
            strengthViewModel = strengthViewModel,
            coachViewModel = coachViewModel,
            hcStrengthGateway = hcStrengthGateway,
            hapticEmitter = hapticEmitter,
            coachTransport = coachTransport,
            onAdvanceClock = { delta -> clockMillis += delta },
        )
    }

    /**
     * Constructs [StrengthViewModel] backed by [OfflineFirstStrengthRepository] and deterministic
     * manual timer ticking (`tickDelayMillis = 0L`) so countdown assertions never race wall clocks.
     *
     * @param database Real in-memory [FitDatabase] supplying `strengthDao()`.
     * @param hcGateway Recording [HealthConnectStrengthGateway] double.
     * @param hapticEmitter Recording [HapticCueEmitter] double.
     * @param clockProvider UTC epoch-millisecond clock lambda.
     * @return Real [StrengthViewModel] instance.
     */
    private fun createStrengthViewModel(
        database: FitDatabase,
        hcGateway: RecordingStrengthGateway,
        hapticEmitter: RecordingHapticCueEmitter,
        clockProvider: () -> Long,
    ): StrengthViewModel {
        var sessionCounter = SINGLE_COUNT
        val strengthRepository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = hcGateway,
            clockMillis = clockProvider,
            sessionIdGenerator = { "strength-session-${sessionCounter++}" },
        )
        return StrengthViewModel(
            repository = strengthRepository,
            hapticCueEmitter = hapticEmitter,
            tickDelayMillis = MANUAL_TIMER_TICK_DISABLED,
            clockMillis = clockProvider,
        )
    }

    /**
     * Constructs [CoachViewModel] backed by real Room `database.coachMessageDao()`,
     * [OfflineFirstCoachRepository], and [GeminiCoachClient].
     *
     * @param database Real in-memory [FitDatabase] supplying `coachMessageDao()`.
     * @param settingsRepository In-memory [SettingsRepository] providing model and profile context.
     * @param apiKeyVault Pre-configured [ApiKeyVault] supplying the test API key.
     * @param coachTransport Fake [CoachHttpTransport] returning Strength AI Coach JSON replies.
     * @param clockProvider Monotonically advancing UTC millisecond clock.
     * @return Real [CoachViewModel] instance.
     */
    private fun createCoachViewModel(
        database: FitDatabase,
        settingsRepository: SettingsRepository,
        apiKeyVault: ApiKeyVault,
        coachTransport: FakeStrengthCoachHttpTransport,
        clockProvider: () -> Long,
    ): CoachViewModel {
        val coachRepository = OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(apiKeyVault = apiKeyVault, transport = coachTransport),
            clockMillis = clockProvider,
        )
        return CoachViewModel(
            coachRepository = coachRepository,
            settingsRepository = settingsRepository,
            apiKeyVault = apiKeyVault,
        )
    }

    /**
     * Creates a [SettingsViewModel] with all Health Connect permissions granted so `hc_banner` stays hidden.
     *
     * @param settingsRepository In-memory [SettingsRepository].
     * @param apiKeyVault Shared [ApiKeyVault] instance.
     * @return Configured [SettingsViewModel].
     */
    private fun createGrantedSettingsViewModel(
        settingsRepository: SettingsRepository,
        apiKeyVault: ApiKeyVault,
    ): SettingsViewModel = SettingsViewModel(
        settingsRepository = settingsRepository,
        healthConnectManager = HealthConnectManager(gateway = FakeGrantedHealthConnectGateway()),
        apiKeyVault = apiKeyVault,
    ).also { vm -> vm.refreshHealthPermissions() }

    /**
     * Mounts [FitApp] inside [FitTheme] connected to [fixture]'s real ViewModels and captures `hostView`.
     *
     * @param fixture Backing [Phase5UiFixture] providing ViewModels.
     * @param darkTheme Whether dark Material 3 color tokens should be rendered.
     */
    private fun mountPhase5FitApp(
        fixture: Phase5UiFixture,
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
     * Renders `hostView` synchronously via `hostView.draw(Canvas(bitmap))` into
     * `build/reports/phase5_screenshots/[pngFileName]` and dumps the Compose semantics tree alongside it.
     *
     * @param pngFileName Target `.png` filename inside `build/reports/phase5_screenshots/`.
     */
    private fun capturePixelScreenshot(pngFileName: String) {
        composeRule.waitForIdle()
        val view = checkNotNull(hostView) { "Expected captured hostView for $pngFileName" }
        assertTrue("Expected non-zero hostView width for $pngFileName", view.width > ZERO_INT)
        assertTrue("Expected non-zero hostView height for $pngFileName", view.height > ZERO_INT)

        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        ShadowDialog.getLatestDialog()?.takeIf { dialog -> dialog.isShowing }?.window?.decorView?.let { dialogView ->
            dialogView.measure(
                View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.AT_MOST),
            )
            val dialogWidth = dialogView.measuredWidth.coerceAtLeast(SINGLE_COUNT)
            val dialogHeight = dialogView.measuredHeight.coerceAtLeast(SINGLE_COUNT)
            dialogView.layout(ZERO_INT, ZERO_INT, dialogWidth, dialogHeight)
            if (dialogWidth < view.width || dialogHeight < view.height) {
                canvas.drawColor(DIALOG_SCRIM_ARGB)
            }
            val offsetX = ((view.width - dialogWidth) / 2f).coerceAtLeast(0f)
            val offsetY = ((view.height - dialogHeight) / 2f).coerceAtLeast(0f)
            canvas.save()
            canvas.translate(offsetX, offsetY)
            dialogView.draw(canvas)
            canvas.restore()
        }
        assertNonBlankRenderedBitmap(bitmap = bitmap, pngFileName = pngFileName)

        val reportDir = File(SCREENSHOT_REPORT_DIR_PATH).apply { mkdirs() }
        val pngFile = File(reportDir, pngFileName)
        FileOutputStream(pngFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        assertTrue("Expected non-empty PNG output for $pngFileName", pngFile.isFile && pngFile.length() > ZERO_LONG)
        val semanticsFile = File(reportDir, pngFileName.removeSuffix(PNG_SUFFIX) + SEMANTICS_SUFFIX)
        val roots = composeRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val semanticsDump = List(roots.size) { index ->
            composeRule.onAllNodes(isRoot())[index].printToString()
        }.joinToString(separator = "\n--- ROOT ---\n")
        semanticsFile.writeText(semanticsDump)
    }

    /**
     * Verifies [bitmap] has positive Pixel dimensions and contains multiple distinct opaque rendered colors.
     *
     * @param bitmap Synchronously drawn Skia [Bitmap] to inspect.
     * @param pngFileName Screenshot filename included in failure diagnostics.
     */
    private fun assertNonBlankRenderedBitmap(
        bitmap: Bitmap,
        pngFileName: String,
    ) {
        assertTrue("Bitmap width must be positive for $pngFileName", bitmap.width > ZERO_INT)
        assertTrue("Bitmap height must be positive for $pngFileName", bitmap.height > ZERO_INT)
        val distinctColors = HashSet<Int>()
        var opaquePixelCount = ZERO_INT
        for (gridX in ZERO_INT until PIXEL_GRID_SAMPLES) {
            val x = (gridX * (bitmap.width - SINGLE_COUNT)) / (PIXEL_GRID_SAMPLES - SINGLE_COUNT)
            for (gridY in ZERO_INT until PIXEL_GRID_SAMPLES) {
                val y = (gridY * (bitmap.height - SINGLE_COUNT)) / (PIXEL_GRID_SAMPLES - SINGLE_COUNT)
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) > ZERO_INT) {
                    opaquePixelCount += SINGLE_COUNT
                    distinctColors.add(color)
                }
            }
        }
        assertTrue("Expected opaque rendered pixels in $pngFileName", opaquePixelCount > ZERO_INT)
        assertTrue(
            "Expected non-blank UI with >= $MIN_DISTINCT_COLORS colors in $pngFileName, got ${distinctColors.size}",
            distinctColors.size >= MIN_DISTINCT_COLORS,
        )
    }

    /**
     * Bundles real Phase 5 ViewModels alongside Health Connect, haptic, HTTP, and clock test doubles.
     *
     * @property settingsViewModel Real [SettingsViewModel] managing preferences, Health Connect, and key vault.
     * @property strengthViewModel Real [StrengthViewModel] driving Room-backed templates, sessions, and timers.
     * @property coachViewModel Real [CoachViewModel] driving Room-backed Cloud Gemini Strength coaching.
     * @property hcStrengthGateway Recording [RecordingStrengthGateway] verifying Health Connect writes.
     * @property hapticEmitter Recording [RecordingHapticCueEmitter] verifying haptics-only buzzes.
     * @property coachTransport Fake [FakeStrengthCoachHttpTransport] capturing Gemini REST payloads.
     * @property onAdvanceClock Callback advancing the shared deterministic UTC clock in milliseconds.
     */
    private class Phase5UiFixture(
        val settingsViewModel: SettingsViewModel,
        val strengthViewModel: StrengthViewModel,
        val coachViewModel: CoachViewModel,
        val hcStrengthGateway: RecordingStrengthGateway,
        val hapticEmitter: RecordingHapticCueEmitter,
        val coachTransport: FakeStrengthCoachHttpTransport,
        private val onAdvanceClock: (Long) -> Unit,
    ) {
        /**
         * Advances the deterministic workout clock by [deltaMillis].
         *
         * @param deltaMillis Positive elapsed duration in milliseconds.
         */
        fun advanceClock(deltaMillis: Long) {
            onAdvanceClock(deltaMillis)
        }
    }

    /**
     * In-memory [HealthConnectStrengthGateway] recording `EXERCISE_TYPE_STRENGTH_TRAINING` writes.
     */
    private class RecordingStrengthGateway : HealthConnectStrengthGateway {
        /** Total completed strength workouts written to Health Connect. */
        var writeCount: Int = ZERO_INT

        /**
         * Records the workout session write and returns a deterministic Health Connect record ID.
         *
         * @param clientRecordId Stable local workout `sessionId`.
         * @param title Workout routine title.
         * @param startTimeEpochMillis Session start UTC epoch milliseconds.
         * @param endTimeEpochMillis Session completion UTC epoch milliseconds.
         * @param notes Formatted workout summary notes.
         * @return Deterministic Health Connect record identifier.
         */
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String {
            writeCount += SINGLE_COUNT
            return "hc-$clientRecordId"
        }
    }

    /**
     * Haptics-only [HapticCueEmitter] double counting tactile completion buzzes (zero audio focus).
     */
    private class RecordingHapticCueEmitter : HapticCueEmitter {
        /** Total timer-completion vibration buzzes triggered. */
        var buzzCount: Int = ZERO_INT

        /** Increments [buzzCount] when a rest or circuit interval reaches zero. */
        override fun triggerTimerCompletedBuzz() {
            buzzCount += SINGLE_COUNT
        }
    }

    /**
     * In-memory [SettingsRepository] supporting Zone 2 bounds, running stage, weekly goal, and AI Coach settings.
     *
     * @param initialSettings Starting [UserSettings] snapshot.
     */
    private class InMemoryPhase5SettingsRepository(
        initialSettings: UserSettings = UserSettings(),
    ) : SettingsRepository {
        private val state = MutableStateFlow(initialSettings)

        /** Continuous stream of [UserSettings] updates. */
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

        /**
         * Adjusts Zone 2 floor BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateFloorBpm(deltaBpm: Int) {
            state.update { current -> adjustFloorBpm(current, deltaBpm) }
        }

        /**
         * Adjusts Zone 2 ceiling BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateCeilingBpm(deltaBpm: Int) {
            state.update { current -> adjustCeilingBpm(current, deltaBpm) }
        }

        /** Restores Zone 2 bounds to `126–144 BPM`. */
        override suspend fun resetZoneToDefault() {
            state.update { current ->
                current.copy(
                    zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM,
                    zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM,
                )
            }
        }

        /**
         * Adjusts weekly workout goal by [deltaSessions].
         *
         * @param deltaSessions Signed session delta.
         */
        override suspend fun updateWeeklyGoal(deltaSessions: Int) {
            state.update { current -> adjustWeeklyGoal(current, deltaSessions) }
        }

        /**
         * Updates active [RunningStage] to [stage].
         *
         * @param stage Selected [RunningStage].
         */
        override suspend fun updateRunningStage(stage: RunningStage) {
            state.update { current -> current.copy(runningStage = stage) }
        }

        /**
         * Updates active [GeminiCoachModel] preset to [model].
         *
         * @param model Selected [GeminiCoachModel].
         */
        override suspend fun updateCoachModel(model: GeminiCoachModel) {
            state.update { current -> current.copy(coachModel = model) }
        }

        /**
         * Updates persisted athlete profile context to [profileSummary].
         *
         * @param profileSummary Athlete profile summary text.
         */
        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val sanitized = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { current -> current.copy(athleteProfileSummary = sanitized) }
        }
    }

    /**
     * In-memory [HealthConnectGateway] reporting `AVAILABLE` with all required permissions granted.
     */
    private class FakeGrantedHealthConnectGateway : HealthConnectGateway {
        /** Reports [HealthConnectAvailability.AVAILABLE]. */
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

        /** Returns all required Health Connect permissions. */
        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * In-memory [ApiKeyVault] double tracking key configuration and masked suffix reactively.
     *
     * @param initialKey Optional initial API key string, or `null` when unconfigured.
     */
    private class InMemoryApiKeyVault(
        initialKey: String?,
    ) : ApiKeyVault {
        private var storedKey: String? = initialKey
        private val mutableStatus = MutableStateFlow(computeStatus())

        /** Reactive [ApiKeyVaultStatus] observed by Settings and Coach ViewModels. */
        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

        /** Returns the active trimmed API key, or `null` when unconfigured. */
        override fun resolveActiveApiKey(): String? = storedKey

        /**
         * Stores [rawApiKey] in memory and emits [ApiKeySource.ENCRYPTED_ON_DEVICE] status.
         *
         * @param rawApiKey Raw key string entered in Settings.
         */
        override fun saveUserApiKey(rawApiKey: String) {
            storedKey = rawApiKey.trim().takeIf(String::isNotEmpty)
            mutableStatus.value = computeStatus()
        }

        /** Clears any stored key and reverts to [ApiKeySource.NOT_CONFIGURED]. */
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
     * Deterministic [CoachHttpTransport] capturing outbound Strength telemetry JSON and returning
     * an evidence-based `Barbell Back Squat` + `24–36h` hybrid recovery Gemini response.
     */
    private class FakeStrengthCoachHttpTransport : CoachHttpTransport {
        /** Total HTTPS POST invocations received. */
        var callCount: Int = ZERO_INT

        /** Most recent endpoint URL passed to [postGenerateContent]. */
        var lastEndpointUrl: String = ""

        /** Most recent serialized JSON request payload sent to Gemini. */
        var lastRequestJsonBody: String = ""

        /**
         * Records outbound request details and returns an HTTP 200 Gemini JSON candidate reply.
         *
         * @param endpointUrl Sanitized Gemini endpoint URL.
         * @param apiKey Secret key transmitted via header.
         * @param requestJsonBody Serialized `generateContent` JSON body.
         * @return Pair of `(200, responseJson)`.
         */
        override suspend fun postGenerateContent(
            endpointUrl: String,
            apiKey: String,
            requestJsonBody: String,
        ): Pair<Int, String> {
            callCount += SINGLE_COUNT
            lastEndpointUrl = endpointUrl
            lastRequestJsonBody = requestJsonBody
            return HTTP_STATUS_OK to wrapGeminiCandidateJson(STRENGTH_COACH_FULL_REPLY)
        }

        /**
         * Serializes [replyText] into a valid Gemini `candidates[0].content.parts[0].text` JSON string.
         *
         * @param replyText Assistant coaching response text.
         * @return Formatted JSON response string.
         */
        private fun wrapGeminiCandidateJson(replyText: String): String {
            val part = JSONObject().put("text", replyText)
            val content = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
            val candidate = JSONObject().put("content", content)
            return JSONObject().put("candidates", JSONArray().put(candidate)).toString()
        }
    }

    /**
     * Deterministic screenshot paths, template labels, physiological loads, and coach fixtures for Phase 5.
     */
    companion object {
        private const val SCREENSHOT_REPORT_DIR_PATH = "build/reports/phase5_screenshots"
        private const val PNG_SUFFIX = ".png"
        private const val SEMANTICS_SUFFIX = ".semantics.txt"
        private const val FULL_PNG_QUALITY = 100
        private const val DIALOG_SCRIM_ARGB = 0x52000000
        private const val PIXEL_GRID_SAMPLES = 24
        private const val MIN_DISTINCT_COLORS = 2
        private const val ZERO_INT = 0
        private const val ZERO_LONG = 0L
        private const val SINGLE_COUNT = 1
        private const val HTTP_STATUS_OK = 200
        private const val ASYNC_WAIT_TIMEOUT_MILLIS = 5_000L
        private const val MANUAL_TIMER_TICK_DISABLED = 0L
        private const val MILLIS_PER_SECOND = 1_000L
        private const val WORKOUT_DURATION_MILLIS = 2_520_000L
        private val INITIAL_EPOCH_MILLIS: Long = Instant.parse("2026-11-26T16:00:00Z").toEpochMilli()

        private const val SHOT_01_STRENGTH_TEMPLATES_LIGHT = "01_phase5_strength_templates_light.png"
        private const val SHOT_02_ACTIVE_SQUAT_RIR0_TIMER_LIGHT = "02_phase5_active_squat_rir0_timer_light.png"
        private const val SHOT_03_FINISH_TEMPLATE_PROMPT_LIGHT = "03_phase5_finish_template_prompt_light.png"
        private const val SHOT_04_COMPLETED_STRENGTH_COACH_LIGHT = "04_phase5_completed_strength_coach_light.png"
        private const val SHOT_05_TIMED_CIRCUIT_DARK = "05_phase5_timed_circuit_dark.png"

        private const val EXPECTED_TEMPLATE_COUNT = 4
        private const val FIRST_EXERCISE_ORDER = 0
        private const val SECOND_EXERCISE_ORDER = 1
        private const val ZERO_RIR = 0
        private const val EXPECTED_UPDATED_SQUAT_SETS = 5
        private const val EXPECTED_TOP_SQUAT_WEIGHT_LBS = 170.0
        private const val EXPECTED_TOP_SQUAT_WEIGHT_LABEL = "170 lb"
        private const val EXPECTED_TOP_SQUAT_ONE_RM_LABEL = "1RM ~198 lb"
        private const val SWAPPED_VERTICAL_PULL_ID = "single_arm_lat_pulldowns"
        private const val EXPECTED_COACH_TURN_MESSAGES = 2
        private const val MODEL_REPLY_BUBBLE_INDEX = 1
        private const val SINGLE_SECOND_TIMER = 1
        private const val EXTENDED_WORK_TIMER_SECONDS = 60

        private const val TITLE_HEAVY_BENCH = "Heavy Benchpress Based"
        private const val TITLE_HEAVY_SQUAT = "Heavy Squat Based"
        private const val TITLE_HEAVY_DEADLIFT = "Heavy Deadlift Based"
        private const val TITLE_HOME_CIRCUIT = "Home Full Body (Timed Circuit)"
        private const val START_WORKOUT_LABEL = "Start Workout"
        private const val EARLY_RIR_ZERO_SNIPPET = "RIR 0 hit early"
        private const val KEEP_ORIGINAL_TEMPLATE_LABEL = "Finish & Keep Original Template"
        private const val UPDATE_TEMPLATE_LABEL = "Finish & Update Template"
        private const val ACTIVE_IN_COACH_LABEL = "Active in AI Coach ✓"
        private const val ZERO_AUDIO_FOCUS_SUBTITLE = "Haptics-Only Timer • Zero Audio Focus"

        private const val LABEL_TIMER_WORK = "45s Work"
        private const val LABEL_TIMER_TRANSITION = "30s Jump Rope"
        private const val LABEL_TIMER_REST = "90s Rest"
        private const val LABEL_TIMER_CORE = "20s Core"
        private const val INITIAL_WORK_BANNER_TEXT = "Circuit Work: 45s"
        private const val EXTENDED_WORK_BANNER_TEXT = "Circuit Work: 60s"

        private const val FAKE_VAULT_API_KEY = "test_local_vault_key_5A9C"
        private const val SQUAT_EXERCISE_NAME = "Barbell Back Squat"
        private const val EXPECTED_SQUAT_PROMPT_SET_LINE = "170.0 lb × 5 @ RIR 0"
        private const val LOWER_BODY_RECOVERY_WINDOW = "24–36h"
        private const val STRENGTH_COACH_DIAGNOSIS_PHRASE =
            "Set & RIR Diagnosis: Barbell Back Squat 170 lb × 5 hit RIR 0"
        private const val STRENGTH_COACH_RECOVERY_PHRASE =
            "cap Zone 2 runs at 139 BPM (-5 BPM) for the next 24–36h"
        private const val STRENGTH_COACH_FULL_REPLY =
            "What Went Well: Solid Heavy Squat top set establishing an estimated 198 lb 1RM.\n" +
                "Set & RIR Diagnosis: Barbell Back Squat 170 lb × 5 hit RIR 0 early, so holding back-off sets at 155 lb @ RIR 2 protects CNS recovery.\n" +
                "Next Lift & Run Plan: Repeat 170 lb × 5 aiming for RIR 1–2 next Squat day, and cap Zone 2 runs at 139 BPM (-5 BPM) for the next 24–36h."
    }
}
