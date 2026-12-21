package com.ravi.fit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
import com.ravi.fit.data.strength.AndroidHealthConnectStrengthGateway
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
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunsViewModel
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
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
 * Skia screenshot suite verifying Phase 8 (`V0-08`):
 * - Above-the-fold `TodayScreen` pre-run briefing (`Auto cue` -> `Coach cue ✨`, single reconciled BPM cap).
 * - Structured JSON `WorkoutCoachCard` debrief + follow-up delta confirmation (`"Focus updated ✓"`).
 * - `0ms` offline-first `TailorWorkoutSheet` (layoff `"Start Re-Entry"`, `Legs`/`Time` chips, `±2.5 lb`
 *   nudges, interval-only circuit card, and session-only finish skipping template prompt).
 * - Honest `🎯` target RIR vs. `null` initial `rir`, `Done` preserving `rir == null`, and 1-tap RIR
 *   completion collapsing `active_session_focus_card` into `active_collapsed_focus_chip`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase8PaletteCoachAndTailorUiTest {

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
     * Test 1: Verifies `TodayScreen` fits both `today_open_nrc_button` and
     * `today_start_next_lift_button` above the `891dp` fold without scrolling, reconciles a single
     * authoritative BPM cap, upgrades `Auto cue` to `Coach cue ✨`, and captures `p8_today_briefing_dark.png`.
     */
    @Test
    fun todayScreen_rendersBriefingAndBothHeroCtasAboveFoldAndUpgradesToCoachCueDark() {
        val nowMillis = System.currentTimeMillis()
        val qualifyingRun = buildQualifyingRun(
            sessionId = QUALIFYING_RUN_ID,
            title = "Morning Zone 2 Build",
            startEpochMillis = nowMillis - TWO_HOURS_MILLIS,
        )
        val fixture = createPhase8Fixture(
            rawRuns = listOf(qualifyingRun),
            initialClockMillis = nowMillis,
        )
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - TWENTY_FIVE_HOURS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        awaitCondition {
            fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() &&
                fixture.strengthViewModel.uiState.value.completedSessions.isNotEmpty() &&
                fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT
        }

        composeRule.onNodeWithTag("today_open_nrc_button").assertIsDisplayed()
        composeRule.onNodeWithTag("today_start_next_lift_button").assertIsDisplayed()
        val nrcBounds = composeRule.onNodeWithTag("today_open_nrc_button").getUnclippedBoundsInRoot()
        val liftBounds = composeRule.onNodeWithTag("today_start_next_lift_button").getUnclippedBoundsInRoot()
        assertTrue("Expected NRC CTA above 891dp fold, bottom=${nrcBounds.bottom}", nrcBounds.bottom <= VIEWPORT_HEIGHT_DP.dp)
        assertTrue("Expected Lift CTA above 891dp fold, bottom=${liftBounds.bottom}", liftBounds.bottom <= VIEWPORT_HEIGHT_DP.dp)

        composeRule.onNodeWithText("Auto cue ·", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cap ≤ 139 BPM").assertIsDisplayed()

        fixture.coachViewModel.acceptProposedRunFocus(
            NextRunFocusCue(
                sourceSessionId = QUALIFYING_RUN_ID,
                sourceLabel = "Coach cue ✨",
                wholeRunCapBpm = 138,
                openingPaceChip = "Open Km 1–2 ~7:50/km",
                durabilityGoalChip = "Goal: 24m continuous",
                summaryLine = "Hold 138 BPM cap after Squat soreness.",
                createdAtEpochMillis = nowMillis,
                isCoachUpgraded = true,
            ),
        )
        awaitCondition { fixture.coachViewModel.uiState.value.activeRunFocusCue != null }

        composeRule.onNodeWithText("Coach cue ✨").assertIsDisplayed()
        composeRule.onNodeWithText("Cap ≤ 138 BPM").assertIsDisplayed()
        composeRule.onNodeWithText("Heavy Squat Based 25h ago · Coach ≤ 138 BPM", substring = true).assertIsDisplayed()
        capturePixelScreenshot(SHOT_TODAY_BRIEFING_DARK)
    }

    /**
     * Test 2: Verifies `WorkoutCoachCard` renders structured JSON debrief (`coach_structured_debrief_1`
     * with `✓ What Went Well`, `▲ Diagnosis`, `🎯 Next Run Focus`, `"Active on Today ✓"`, zero `**`),
     * inline follow-up delta confirmation with humanized `"Barbell Back Squat → Goblet Squats"`,
     * switches the earlier debrief badge to `"Superseded"` on acceptance (`P0-3`), captures
     * `p8_coach_structured_dark.png`, and verifies the accepted swap applies in `TailorWorkoutSheet` (`BUG-01`).
     */
    @Test
    fun workoutCoachCard_rendersStructuredDebriefAndFollowUpDeltaAcceptanceDark() {
        val nowMillis = System.currentTimeMillis()
        val qualifyingRun = buildQualifyingRun(
            sessionId = QUALIFYING_RUN_ID,
            title = "Evening Zone 2 Loop",
            startEpochMillis = nowMillis - TWO_HOURS_MILLIS,
        )
        val fixture = createPhase8Fixture(
            rawRuns = listOf(qualifyingRun),
            initialClockMillis = nowMillis,
            coachReplies = ArrayDeque(listOf(STRUCTURED_RUN_DEBRIEF_JSON, FOLLOWUP_DELTA_JSON)),
        )

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() }

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("run_card_$QUALIFYING_RUN_ID").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("coach_analyze_button").performClick()
        awaitCondition {
            val msgs = fixture.coachViewModel.uiState.value.threadsByWorkoutKey["run:$QUALIFYING_RUN_ID"].orEmpty()
            msgs.size >= TWO_MESSAGES && fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }

        composeRule.onNodeWithTag("coach_structured_debrief_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ What Went Well").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("▲ Diagnosis").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("🎯 Next Run Focus").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Active on Today ✓").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText(RAW_BOLD_STARS, substring = true)).assertCountEquals(ZERO_INT)

        composeRule.onNodeWithTag("coach_question_input").performScrollTo().performTextInput("Left knee felt tight at Km 4")
        composeRule.onNodeWithTag("coach_send_button").performClick()
        awaitCondition {
            val msgs = fixture.coachViewModel.uiState.value.threadsByWorkoutKey["run:$QUALIFYING_RUN_ID"].orEmpty()
            msgs.size >= FOUR_MESSAGES && fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }

        composeRule.onNodeWithTag("coach_followup_delta_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Barbell Back Squat → Goblet Squats", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_accept_delta_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Focus updated ✓").performScrollTo().assertIsDisplayed()
        awaitCondition {
            fixture.coachViewModel.uiState.value.activeBodyNote != null &&
                fixture.coachViewModel.uiState.value.acceptedSwapsByTemplateId.containsKey(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        }
        assertEquals("Left knee tight on Km 4", fixture.coachViewModel.uiState.value.activeBodyNote?.note)
        assertEquals(138, fixture.coachViewModel.uiState.value.activeRunFocusCue?.wholeRunCapBpm)
        composeRule.onNodeWithText("Superseded").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Active on Today ✓").assertDoesNotExist()
        capturePixelScreenshot(SHOT_COACH_STRUCTURED_DARK)

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("customize_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("tailor_workout_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Goblet Squats").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("🎯 Swapped from Barbell Back Squat").performScrollTo().assertIsDisplayed()
    }

    /**
     * Test 3: Verifies `TailorWorkoutSheet` `0ms` workflow: `14d` layoff `"Start Re-Entry"` on Strength
     * Hub, `"✨ Customize"` -> `tailor_workout_sheet`, `tailor_legs_SORE_PROTECT_RUN` &
     * `tailor_time_EXPRESS_30M` switching, `tailor_nudge_plus_0`, `p8_tailor_sheet_dark.png`,
     * finishing a tailored workout without `finish_template_choice_prompt`, and `home_full_body_circuit`
     * rendering `tailor_circuit_spec_card` with zero `" lb"` or `"RIR"` text.
     */
    @Test
    fun tailorWorkoutSheet_handlesLayoffChipsNudgeCircuitAndSessionOnlyFinishDark() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - FOURTEEN_DAYS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT &&
                fixture.strengthViewModel.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
                    ?.layoffTier == LayoffTier.RE_ENTRY_11_20D
        }

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Start Re-Entry").assertIsDisplayed()

        composeRule.onNodeWithTag("customize_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("tailor_workout_sheet").assertIsDisplayed()

        composeRule.onNodeWithTag("tailor_legs_SORE_PROTECT_RUN").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.tailorSheet.legsReadiness == LegsReadiness.SORE_PROTECT_RUN
        }
        composeRule.onNodeWithTag("tailor_time_EXPRESS_30M").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.tailorSheet.timeBudget == TimeBudget.EXPRESS_30M
        }

        val beforeNudgeWeight = fixture.strengthViewModel.uiState.value.tailorSheet.activePlan!!
            .exerciseDiffs.first().prescribedSets.first { it.setType == SetType.TOP }.weightLbs
        composeRule.onNodeWithTag("tailor_nudge_plus_0").performScrollTo().performClick()
        awaitCondition {
            val afterWeight = fixture.strengthViewModel.uiState.value.tailorSheet.activePlan!!
                .exerciseDiffs.first().prescribedSets.first { it.setType == SetType.TOP }.weightLbs
            afterWeight == beforeNudgeWeight + 2.5
        }
        capturePixelScreenshot(SHOT_TAILOR_SHEET_DARK)

        composeRule.onNodeWithTag("start_tailored_workout_button").performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null && active.exerciseGroups.isNotEmpty()
        }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_incomplete_sets_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_early_confirm_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }
        composeRule.onNodeWithTag("finish_template_choice_prompt").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(SNACKBAR_AUTO_DISMISS_MILLIS)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("customize_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("tailor_workout_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tailor_circuit_spec_card").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("tailor_circuit_spec_card")) and hasText(" lb", substring = true),
        ).assertCountEquals(ZERO_INT)
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("tailor_circuit_spec_card")) and hasText("RIR", substring = true),
        ).assertCountEquals(ZERO_INT)

        composeRule.onNodeWithTag("tailor_time_EXPRESS_30M").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.tailorSheet.timeBudget == TimeBudget.EXPRESS_30M
        }
        composeRule.onAllNodes(hasText("45s × 2")).onFirst().performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasText("20s × 1")).onFirst().performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("start_tailored_workout_button").performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null &&
                active.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT &&
                active.exerciseGroups.isNotEmpty()
        }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("guided_circuit_player_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Round 1 / 2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("circuit_start_guided_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Round 1 / 2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Work").performScrollTo().assertIsDisplayed()
        capturePixelScreenshot(SHOT_CIRCUIT_PLAYER_DARK)
    }

    /**
     * Test 4: Verifies `ActiveStrengthScreen` honest `🎯` target RIR vs. `null` initial `rir`:
     * tapping `Done` completes a set while preserving `rir == null`, collapsing
     * `active_session_focus_card` into `active_collapsed_focus_chip`, and starting
     * `active_rest_timer_banner`; tapping `rir_${setId}_2` on an uncompleted working set 1-tap
     * completes the set and restarts the rest timer. Captures `p8_active_rir_target_light.png`.
     */
    @Test
    fun activeStrengthScreen_honestTargetRirPreservesNullOnDoneAndOneTapRirCompletesLight() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - FOURTEEN_DAYS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = false)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
                ?.layoffTier == LayoffTier.RE_ENTRY_11_20D
        }

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null && active.exerciseGroups.isNotEmpty()
        }

        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("active_session_focus_card").assertIsDisplayed()
        composeRule.onNodeWithTag("active_collapsed_focus_chip").assertDoesNotExist()

        val initialGroup = activeGroup(fixture, FIRST_GROUP_ORDER)
        val topSet = initialGroup.sets.first { it.setType == SetType.TOP }
        val workingSet = initialGroup.sets.first { it.setType == SetType.WORKING }
        assertNull(topSet.rir)
        assertEquals(3, topSet.targetRir)
        assertNull(workingSet.rir)
        assertEquals(3, workingSet.targetRir)
        composeRule.onAllNodes(hasText("🎯3")).assertCountEquals(ZERO_INT)
        composeRule.onNodeWithTag("rir_${topSet.setId}_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rir_target_dot_${topSet.setId}_3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("rir_${workingSet.setId}_3").assertDoesNotExist()

        composeRule.onNodeWithTag("complete_set_${topSet.setId}").performScrollTo().performClick()
        awaitCondition {
            val updatedTop = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == topSet.setId }
            updatedTop.isCompleted && fixture.strengthViewModel.uiState.value.restTimer.isRunning
        }

        val completedTopAfterDone = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == topSet.setId }
        assertNull(completedTopAfterDone.rir)
        composeRule.onNodeWithTag("active_session_focus_card").assertDoesNotExist()
        composeRule.onNodeWithTag("active_collapsed_focus_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("rir_${topSet.setId}_3").assertDoesNotExist()
        composeRule.onNodeWithTag("completed_rir_badge_${topSet.setId}").assertIsDisplayed()
        composeRule.onNodeWithTag("rir_${workingSet.setId}_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rir_target_dot_${workingSet.setId}_3", useUnmergedTree = true).assertIsDisplayed()
        capturePixelScreenshot(SHOT_ACTIVE_RIR_TARGET_LIGHT)

        composeRule.onNodeWithTag("timer_skip_button").performClick()
        awaitCondition { !fixture.strengthViewModel.uiState.value.restTimer.isRunning }

        composeRule.onNodeWithTag("rir_${workingSet.setId}_2").performScrollTo().performClick()
        awaitCondition {
            val updatedWorking = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == workingSet.setId }
            updatedWorking.isCompleted &&
                updatedWorking.rir == 2 &&
                fixture.strengthViewModel.uiState.value.restTimer.isRunning
        }
        composeRule.onNodeWithTag("rir_${workingSet.setId}_2").assertDoesNotExist()
        composeRule.onNodeWithTag("completed_rir_badge_${workingSet.setId}").assertIsDisplayed()
        composeRule.onNodeWithTag("active_rest_timer_banner").assertIsDisplayed()
    }

    /**
     * Test 5: Verifies `BUG-05` and `P1-4`: dismissing the active pre-run cue from `TodayScreen`
     * hides the Run 2 auto cue behind `"Zone 2 target"` and presents an `"Undo"` snackbar that
     * restores the cue when tapped.
     */
    @Test
    fun todayScreen_dismissesRunCueWithUndoSnackbarAndRestoresCue() {
        val nowMillis = System.currentTimeMillis()
        val olderRun = buildQualifyingRun(
            sessionId = "p8-run-old",
            title = "Earlier Zone 2 Run",
            startEpochMillis = nowMillis - TWO_DAYS_MILLIS,
        )
        val newerRun = buildQualifyingRun(
            sessionId = QUALIFYING_RUN_ID,
            title = "Latest Zone 2 Run",
            startEpochMillis = nowMillis - TWO_HOURS_MILLIS,
        )
        val fixture = createPhase8Fixture(
            rawRuns = listOf(olderRun, newerRun),
            initialClockMillis = nowMillis,
        )

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.size == 2 }

        composeRule.onAllNodes(hasText("Auto cue ·", substring = true)).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("today_run_cue_menu_button").performClick()
        composeRule.onNodeWithText("Dismiss cue").performClick()

        awaitCondition { fixture.coachViewModel.uiState.value.isRunCueDismissed }
        composeRule.onNodeWithText("Zone 2 target").assertIsDisplayed()
        composeRule.onNodeWithText("Pre-run cue dismissed").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()

        awaitCondition { !fixture.coachViewModel.uiState.value.isRunCueDismissed }
        composeRule.onAllNodes(hasText("Auto cue ·", substring = true)).onFirst().assertIsDisplayed()
    }

    /**
     * Test 6: Verifies `BUG-04` and `BUG-08`: mid-workout `"✨ Tailor"` deletes excess uncompleted
     * sets while keeping completed sets untouched, shows the `"Updated remaining sets"` snackbar,
     * and finishing with `"Update Template"` preserves master `targetSets` (`3` on `assisted_pull_ups`)
     * despite the tailored session running fewer sets.
     */
    @Test
    fun activeStrengthScreen_midWorkoutTailorDeletesExcessSetsAndUpdateTemplatePreservesMasterTargets() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - TWO_DAYS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = false)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT }

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null && active.exerciseGroups.size >= 2
        }
        assertEquals(4, activeGroup(fixture, FIRST_GROUP_ORDER).sets.size)
        assertEquals(3, activeGroup(fixture, SECOND_GROUP_ORDER).sets.size)

        val firstSquatSet = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first()
        composeRule.onNodeWithTag("complete_set_${firstSquatSet.setId}").performScrollTo().performClick()
        awaitCondition { activeGroup(fixture, FIRST_GROUP_ORDER).sets.first().isCompleted }

        composeRule.onNodeWithTag("active_tailor_button").performClick()
        composeRule.onNodeWithTag("tailor_workout_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tailor_legs_SORE_PROTECT_RUN").performClick()
        composeRule.onNodeWithTag("tailor_time_EXPRESS_30M").performClick()
        awaitCondition {
            val sheet = fixture.strengthViewModel.uiState.value.tailorSheet
            sheet.legsReadiness == LegsReadiness.SORE_PROTECT_RUN &&
                sheet.timeBudget == TimeBudget.EXPRESS_30M
        }

        composeRule.onNodeWithTag("start_tailored_workout_button").performClick()
        awaitCondition {
            activeGroup(fixture, FIRST_GROUP_ORDER).sets.size == 3 &&
                activeGroup(fixture, SECOND_GROUP_ORDER).sets.size == 2
        }
        assertTrue(activeGroup(fixture, FIRST_GROUP_ORDER).sets.first().isCompleted)
        composeRule.onNodeWithText("Updated remaining sets").assertIsDisplayed()

        composeRule.onNodeWithTag("move_down_$SECOND_GROUP_ORDER").performScrollTo().performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession?.hasStructuralChanges == true }

        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_template_choice_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("top_finish_workout_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("finish_strength_workout_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("finish_dismiss_prompt_button").assertTextEquals("Keep Lifting").performClick()
        composeRule.onNodeWithTag("finish_template_choice_prompt").assertDoesNotExist()
        composeRule.onNodeWithTag("top_finish_workout_button").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("finish_template_choice_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_update_template_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }

        val updatedTemplate = fixture.strengthViewModel.uiState.value.templates
            .first { template -> template.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val assistedSlot = updatedTemplate.slots.first { slot -> slot.exerciseId == "assisted_pull_ups" }
        assertEquals(3, assistedSlot.targetSets)
    }

    /**
     * Test 6b: Verifies tapping sticky `"Finish"` while scrolled at the top with structural edits
     * immediately presents the modal finish dialog (`"Finish & Keep Original Template"` /
     * `"Finish & Update Template"` / `"Keep Lifting"`), disables underlying finish buttons, and
     * completes cleanly without mutating the master template when keeping the original.
     */
    @Test
    fun activeStrengthScreen_topFinishWithStructuralChangesOpensModalAndKeepOriginalLeavesTemplateUntouched() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        val initialBenchSets = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH }
            .slots
            .first()
            .targetSets

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT }

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH}")
            .performScrollTo()
            .performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession != null }

        composeRule.onNodeWithTag("add_set_$FIRST_GROUP_ORDER").performScrollTo().performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession?.hasStructuralChanges == true }

        // Scroll back to the top and tap sticky "Finish" without scrolling to the bottom.
        composeRule.onNodeWithTag("exercise_group_$FIRST_GROUP_ORDER").performScrollTo()
        composeRule.onNodeWithTag("top_finish_workout_button").performClick()

        composeRule.onNodeWithTag("finish_template_choice_prompt").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_keep_template_button")
            .assertIsDisplayed()
            .assertTextEquals("Finish & Keep Original Template")
        composeRule.onNodeWithTag("finish_update_template_button")
            .assertIsDisplayed()
            .assertTextEquals("Finish & Update Template")
        composeRule.onNodeWithTag("finish_dismiss_prompt_button")
            .assertIsDisplayed()
            .assertTextEquals("Keep Lifting")

        val keepBounds = composeRule.onNodeWithTag("finish_keep_template_button").getUnclippedBoundsInRoot()
        val updateBounds = composeRule.onNodeWithTag("finish_update_template_button").getUnclippedBoundsInRoot()
        val dismissBounds = composeRule.onNodeWithTag("finish_dismiss_prompt_button").getUnclippedBoundsInRoot()
        val keepHeight = keepBounds.bottom - keepBounds.top
        val updateHeight = updateBounds.bottom - updateBounds.top
        val dismissHeight = dismissBounds.bottom - dismissBounds.top
        assertTrue("Expected >= 48.dp touch height on Keep button, got $keepHeight", keepHeight >= 47.9.dp)
        assertTrue("Expected >= 48.dp touch height on Update button, got $updateHeight", updateHeight >= 47.9.dp)
        assertTrue("Expected >= 48.dp touch height on Dismiss button, got $dismissHeight", dismissHeight >= 47.9.dp)
        composeRule.onNodeWithTag("top_finish_workout_button").assertIsNotEnabled()
        capturePixelScreenshot(SHOT_FINISH_TEMPLATE_MODAL_DARK)

        composeRule.onNodeWithTag("finish_keep_template_button").performClick()
        awaitCondition {
            val state = fixture.strengthViewModel.uiState.value
            state.activeSession == null && state.completedSessions.size == 1
        }
        val unchangedTemplate = fixture.strengthViewModel.uiState.value.templates
            .first { template -> template.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH }
        assertEquals(initialBenchSets, unchangedTemplate.slots.first().targetSets)
        assertEquals(
            StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
            fixture.strengthViewModel.uiState.value.completedSessions.single().sourceTemplateId,
        )
    }

    /**
     * Test 7 (B6): Verifies dismissing a Strength-originated pre-run cue suppresses an older
     * qualifying run's `Auto cue` behind `"Zone 2 target"` until a newer qualifying run syncs.
     */
    @Test
    fun todayScreen_dismissingStrengthOriginatedRunCueSuppressesOlderAutoCueUntilNewerRunSyncs() {
        val nowMillis = System.currentTimeMillis()
        val olderRun = buildQualifyingRun(
            sessionId = "p8-older-run-b6",
            title = "Older Zone 2 Run",
            startEpochMillis = nowMillis - TWO_DAYS_MILLIS,
        )
        val runsFeed = mutableListOf(olderRun)
        val fixture = createPhase8Fixture(
            rawRuns = runsFeed,
            initialClockMillis = nowMillis,
        )

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.size == 1 }

        fixture.coachViewModel.acceptProposedRunFocus(
            NextRunFocusCue(
                sourceSessionId = "strength-session-b6",
                sourceLabel = "Coach cue ✨",
                wholeRunCapBpm = 138,
                openingPaceChip = "Open Km 1–2 ~7:50/km",
                durabilityGoalChip = "Goal: 24m continuous",
                summaryLine = "Keep HR capped after heavy lower-body work.",
                createdAtEpochMillis = nowMillis,
                isCoachUpgraded = true,
            ),
        )
        awaitCondition { fixture.coachViewModel.uiState.value.activeRunFocusCue != null }
        composeRule.onNodeWithText("Coach cue ✨").assertIsDisplayed()

        composeRule.onNodeWithTag("today_run_cue_menu_button").performClick()
        composeRule.onNodeWithText("Dismiss cue").performClick()
        awaitCondition { fixture.coachViewModel.uiState.value.isRunCueDismissed }

        composeRule.onNodeWithText("Zone 2 target").assertIsDisplayed()
        composeRule.onAllNodes(hasText("Auto cue ·", substring = true)).assertCountEquals(ZERO_INT)

        fixture.clockHolder.nowMillis += TWO_HOURS_MILLIS
        val newerRun = buildQualifyingRun(
            sessionId = "p8-newer-run-b6",
            title = "Newer Zone 2 Run",
            startEpochMillis = fixture.clockHolder.nowMillis - ONE_MINUTE_MILLIS,
        )
        runsFeed.add(newerRun)
        fixture.runsViewModel.syncRuns()
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.size == 2 }

        composeRule.onAllNodes(hasText("Auto cue ·", substring = true)).onFirst().assertIsDisplayed()
    }

    /**
     * Test 8 (B8): Verifies accepting a follow-up `bodyNote`-only delta persists `"Note saved ✓"`
     * across navigation reopen, and dismissing the active run cue marks the earlier run debrief
     * badge as `"Superseded"` instead of `"Active on Today ✓"`.
     */
    @Test
    fun workoutCoachCard_persistsBodyNoteBadgeAcrossReopenAndMarksDismissedDebriefSuperseded() {
        val nowMillis = System.currentTimeMillis()
        val qualifyingRun = buildQualifyingRun(
            sessionId = QUALIFYING_RUN_ID,
            title = "Evening Zone 2 Loop",
            startEpochMillis = nowMillis - TWO_HOURS_MILLIS,
        )
        val fixture = createPhase8Fixture(
            rawRuns = listOf(qualifyingRun),
            initialClockMillis = nowMillis,
            coachReplies = ArrayDeque(listOf(STRUCTURED_RUN_DEBRIEF_JSON, BODY_NOTE_ONLY_FOLLOWUP_JSON)),
        )

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        awaitCondition { fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() }

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("run_card_$QUALIFYING_RUN_ID").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithTag("coach_analyze_button").performScrollTo().performClick()
        awaitCondition {
            fixture.coachViewModel.uiState.value.threadsByWorkoutKey["run:$QUALIFYING_RUN_ID"].orEmpty().size >= TWO_MESSAGES &&
                fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }
        composeRule.onNodeWithText("Active on Today ✓").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("coach_question_input").performScrollTo().performTextInput("Calves feel tight today")
        composeRule.onNodeWithTag("coach_send_button").performClick()
        awaitCondition {
            fixture.coachViewModel.uiState.value.threadsByWorkoutKey["run:$QUALIFYING_RUN_ID"].orEmpty().size >= FOUR_MESSAGES &&
                fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }

        composeRule.onNodeWithText("Save Note").performScrollTo().performClick()
        composeRule.onNodeWithText("Note saved ✓").performScrollTo().assertIsDisplayed()
        awaitCondition { fixture.coachViewModel.uiState.value.activeBodyNote != null }

        composeRule.onNodeWithTag("run_detail_back_button").performClick()
        composeRule.onNodeWithTag("nav_today").performClick()
        composeRule.onNodeWithTag("today_run_cue_menu_button").performClick()
        composeRule.onNodeWithText("Dismiss cue").performClick()
        awaitCondition { fixture.coachViewModel.uiState.value.isRunCueDismissed }

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("run_card_$QUALIFYING_RUN_ID").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_tab_AI_COACH").performClick()
        composeRule.onNodeWithText("Note saved ✓").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Superseded").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Active on Today ✓").assertDoesNotExist()
    }

    /**
     * Test 6: Verifies `StrengthRepository.reopenSession` and `StrengthViewModel.reopenCompletedWorkout`
     * end-to-end (`finish -> reopen -> log additional set -> re-finish`), active-session guard,
     * preserved `startedAtEpochMillis`/sets/weights/RIRs/notes, and Health Connect delete on discard.
     */
    @Test
    fun repositoryAndViewModel_finishReopenLogSetRefinish_preservesHistoryAndGuardsActive() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        runBlocking { fixture.strengthRepository.ensureSeeded() }

        fixture.strengthViewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitConditionWithoutCompose {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null && active.exerciseGroups.isNotEmpty()
        }
        val initialSession = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        val originalStartedAt = initialSession.startedAtEpochMillis
        val firstSet = initialSession.exerciseGroups.first().sets.first()
        val secondSet = initialSession.exerciseGroups.first().sets[1]
        val workoutNotes = "Strong bench lockouts today"

        fixture.strengthViewModel.setExactWeight(firstSet.setId, 165.0)
        fixture.strengthViewModel.selectRir(firstSet.setId, 2)
        fixture.strengthViewModel.updateNotes(workoutNotes)
        awaitConditionWithoutCompose {
            val refreshed = activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == firstSet.setId }
            refreshed.isCompleted && refreshed.weightLbs == 165.0 && refreshed.rir == 2 &&
                fixture.strengthViewModel.uiState.value.activeSession?.notes == workoutNotes
        }

        fixture.clockHolder.nowMillis += THIRTY_MINUTES_MILLIS
        fixture.strengthViewModel.completeWorkout(updateMasterTemplate = false)
        awaitConditionWithoutCompose {
            fixture.strengthViewModel.uiState.value.activeSession == null &&
                fixture.strengthViewModel.uiState.value.completedSessions.size == SINGLE_STEP
        }
        val firstFinishSummary = fixture.strengthViewModel.uiState.value.completedSessions.single()
        assertEquals(initialSession.sessionId, firstFinishSummary.sessionId)
        assertEquals(originalStartedAt, firstFinishSummary.startedAtEpochMillis)
        assertEquals(SINGLE_STEP, firstFinishSummary.completedSetCount)
        assertEquals(workoutNotes, firstFinishSummary.notes)

        runBlocking {
            val blockingId = checkNotNull(
                fixture.strengthRepository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT),
            )
            assertFalse(fixture.strengthRepository.reopenSession(firstFinishSummary.sessionId))
            fixture.strengthRepository.discardSession(blockingId)
        }

        fixture.strengthViewModel.reopenCompletedWorkout(firstFinishSummary.sessionId)
        awaitConditionWithoutCompose {
            fixture.strengthViewModel.uiState.value.activeSession?.sessionId == firstFinishSummary.sessionId
        }
        val reopened = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        assertEquals(originalStartedAt, reopened.startedAtEpochMillis)
        assertEquals(workoutNotes, reopened.notes)
        assertTrue(fixture.strengthViewModel.uiState.value.completedSessions.isEmpty())
        val restoredFirstSet = reopened.exerciseGroups.first().sets.first { it.setId == firstSet.setId }
        assertTrue(restoredFirstSet.isCompleted)
        assertEquals(165.0, restoredFirstSet.weightLbs, 0.001)
        assertEquals(2, restoredFirstSet.rir)

        fixture.strengthViewModel.selectRir(secondSet.setId, 1)
        awaitConditionWithoutCompose {
            activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == secondSet.setId }.isCompleted
        }
        fixture.clockHolder.nowMillis += FIVE_MINUTES_MILLIS
        fixture.strengthViewModel.completeWorkout(updateMasterTemplate = false)
        awaitConditionWithoutCompose {
            fixture.strengthViewModel.uiState.value.activeSession == null &&
                fixture.strengthViewModel.uiState.value.completedSessions.size == SINGLE_STEP
        }

        val secondFinishSummary = fixture.strengthViewModel.uiState.value.completedSessions.single()
        assertEquals(initialSession.sessionId, secondFinishSummary.sessionId)
        assertEquals(originalStartedAt, secondFinishSummary.startedAtEpochMillis)
        assertEquals(TWO_MESSAGES, secondFinishSummary.completedSetCount)
        assertTrue(secondFinishSummary.totalVolumeLbs > firstFinishSummary.totalVolumeLbs)
        assertEquals(workoutNotes, secondFinishSummary.notes)

        assertEquals(TWO_MESSAGES, fixture.strengthGateway.writes.size)
        val firstWrite = fixture.strengthGateway.writes[0]
        val secondWrite = fixture.strengthGateway.writes[1]
        assertEquals(initialSession.sessionId, firstWrite.clientRecordId)
        assertEquals(initialSession.sessionId, secondWrite.clientRecordId)
        assertTrue(secondWrite.endTimeEpochMillis > firstWrite.endTimeEpochMillis)

        fixture.strengthViewModel.reopenCompletedWorkout(secondFinishSummary.sessionId)
        awaitConditionWithoutCompose {
            fixture.strengthViewModel.uiState.value.activeSession?.sessionId == secondFinishSummary.sessionId
        }
        fixture.strengthViewModel.discardActiveWorkout()
        awaitConditionWithoutCompose { fixture.strengthViewModel.uiState.value.activeSession == null }
        assertTrue(fixture.strengthViewModel.uiState.value.completedSessions.isEmpty())
        assertEquals(listOf(initialSession.sessionId), fixture.strengthGateway.deletedClientRecordIds)
    }

    /**
     * Test 7: Verifies [AndroidHealthConnectStrengthGateway.buildStrengthExerciseRecord] assigns
     * stable `clientRecordId` and monotonically increasing `clientRecordVersion` for clean upserts.
     */
    @Test
    fun healthConnectStrengthGateway_buildStrengthExerciseRecord_incrementsClientRecordVersion() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val gateway = AndroidHealthConnectStrengthGateway(context)
        val startMillis = 1_700_000_000_000L
        val firstEndMillis = startMillis + THIRTY_MINUTES_MILLIS
        val secondEndMillis = firstEndMillis + FIVE_MINUTES_MILLIS

        val firstRecord = gateway.buildStrengthExerciseRecord(
            clientRecordId = "session-hc-1",
            title = "Upper Strength",
            startMillis = startMillis,
            endMillis = firstEndMillis,
            notes = "4 sets completed",
        )
        val secondRecord = gateway.buildStrengthExerciseRecord(
            clientRecordId = "session-hc-1",
            title = "Upper Strength",
            startMillis = startMillis,
            endMillis = secondEndMillis,
            notes = "6 sets completed",
        )

        assertEquals("session-hc-1", firstRecord.metadata.clientRecordId)
        assertEquals("session-hc-1", secondRecord.metadata.clientRecordId)
        assertEquals(firstEndMillis, firstRecord.metadata.clientRecordVersion)
        assertEquals(secondEndMillis, secondRecord.metadata.clientRecordVersion)
        assertTrue(secondRecord.metadata.clientRecordVersion > firstRecord.metadata.clientRecordVersion)
        assertEquals("6 sets completed", secondRecord.notes)
    }

    /**
     * Test 8: Verifies the Compose UI incomplete-sets Finish dialog (`Keep Lifting` + `Finish Early`),
     * post-finish `"Undo"` snackbar reopening back into `ActiveStrengthScreen`, and `StrengthHubScreen`
     * `"Resume Workout"` action (`>= 48.dp` touch target, excluded on >24h sessions).
     */
    @Test
    fun finishGuardrailDialog_undoSnackbar_andResumeCompletedWorkout_workEndToEnd() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - TWENTY_FIVE_HOURS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.completedSessions.size == SINGLE_STEP }
        val staleSessionId = fixture.strengthViewModel.uiState.value.completedSessions.single().sessionId
        composeRule.onNodeWithTag("resume_completed_session_$staleSessionId").assertDoesNotExist()

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active != null && active.exerciseGroups.isNotEmpty()
        }
        val activeSession = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        val totalSets = activeSession.exerciseGroups.sumOf { it.sets.size }
        val firstSet = activeSession.exerciseGroups.first().sets.first()
        val secondSet = activeSession.exerciseGroups.first().sets[1]

        composeRule.onNodeWithTag("complete_set_${firstSet.setId}").performScrollTo().performClick()
        awaitCondition {
            activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == firstSet.setId }.isCompleted
        }

        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_incomplete_sets_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("1 of $totalSets sets completed — finish early or keep lifting?")
            .assertIsDisplayed()
        capturePixelScreenshot(SHOT_INCOMPLETE_FINISH_DIALOG_DARK)

        composeRule.onNodeWithTag("finish_incomplete_dismiss_button").performClick()
        composeRule.onNodeWithTag("finish_incomplete_sets_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_incomplete_sets_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_early_confirm_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }

        composeRule.onNodeWithText("Workout finished").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.activeSession?.sessionId == activeSession.sessionId
        }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("complete_set_${secondSet.setId}").performScrollTo().performClick()
        awaitCondition {
            activeGroup(fixture, FIRST_GROUP_ORDER).sets.first { it.setId == secondSet.setId }.isCompleted
        }
        composeRule.onNodeWithTag("top_finish_workout_button").performClick()
        composeRule.onNodeWithTag("finish_early_confirm_button").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession == null }

        composeRule.onNodeWithText("Workout finished").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(SNACKBAR_AUTO_DISMISS_MILLIS)
        composeRule.waitForIdle()

        val resumeTag = "resume_completed_session_${activeSession.sessionId}"
        composeRule.onNodeWithTag(resumeTag).performScrollTo().assertIsDisplayed()
        val resumeBounds = composeRule.onNodeWithTag(resumeTag).getUnclippedBoundsInRoot()
        assertTrue(
            "Expected Resume Workout height >= 48.dp, was ${resumeBounds.height}",
            resumeBounds.height >= 48.dp,
        )
        capturePixelScreenshot(SHOT_RESUME_COMPLETED_CARD_DARK)

        composeRule.onNodeWithTag(resumeTag).performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.activeSession?.sessionId == activeSession.sessionId
        }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        val resumedSets = activeGroup(fixture, FIRST_GROUP_ORDER).sets
        assertTrue(resumedSets.first { it.setId == firstSet.setId }.isCompleted)
        assertTrue(resumedSets.first { it.setId == secondSet.setId }.isCompleted)
    }

    /**
     * Test 9 (Issue #50): Verifies `StrengthHubScreen` -> `WorkoutCoachCard` renders an
     * array-wrapped Strength debrief (`[{"headline": "...", "whatWentWell": [...]}]`) as a
     * structured debrief (`✓ What Went Well`, `▲ Diagnosis`, `🎯 Next Lift Focus`, persisted
     * `strengthFocusByTemplateId` cue) and an alternate-key follow-up (`"reply"`) with zero raw
     * JSON tokens (`[`, `{`, `"headline":`, `"reply":`).
     */
    @Test
    fun workoutCoachCard_onStrengthHub_rendersArrayWrappedDebriefAndAlternateFollowUpWithoutRawJson() {
        val nowMillis = System.currentTimeMillis()
        val arrayWrappedStrengthDebrief = """
            [
              {
                "headline": "Strong vertical pull progression offset by premature failure on incline press.",
                "whatWentWell": ["Assisted Pull-ups moved smoothly with full control."],
                "diagnosis": ["Incline Dumbbell Press reached RIR 0 early on set 2."],
                "nextStrengthFocus": {
                  "headline": "Hold incline press load and aim for RIR 1–2",
                  "loadAdjustmentHint": "Keep 50 lb DBs on incline; add 1 rep on pull-ups."
                }
              }
            ]
        """.trimIndent()
        val alternateKeyFollowUp = """
            {"reply": "Doing great! Keep tomorrow's run easy under 138 BPM."}
        """.trimIndent()
        val fixture = createPhase8Fixture(
            rawRuns = emptyList(),
            initialClockMillis = nowMillis,
            coachReplies = ArrayDeque(listOf(arrayWrappedStrengthDebrief, alternateKeyFollowUp)),
        )
        seedCompletedHeavySquat(fixture = fixture, completedAtMillis = nowMillis - TWO_HOURS_MILLIS)

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.completedSessions.size == SINGLE_STEP }
        val strengthSessionId = fixture.strengthViewModel.uiState.value.completedSessions.single().sessionId
        val strengthWorkoutKey = "strength:$strengthSessionId"

        composeRule.onNodeWithTag("workout_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_question_input")
            .performScrollTo()
            .performTextInput("hey how's it going right now")
        composeRule.onNodeWithTag("coach_send_button").performClick()
        awaitCondition {
            val msgs = fixture.coachViewModel.uiState.value.threadsByWorkoutKey[strengthWorkoutKey].orEmpty()
            msgs.size >= TWO_MESSAGES && fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }

        composeRule.onNodeWithTag("coach_structured_debrief_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ What Went Well").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("▲ Diagnosis").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("🎯 Next Lift Focus").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Hold incline press load and aim for RIR 1–2").performScrollTo().assertIsDisplayed()
        awaitCondition {
            fixture.coachViewModel.uiState.value.strengthFocusByTemplateId.containsKey(
                StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            )
        }
        composeRule.onAllNodes(hasText("\"headline\":", substring = true)).assertCountEquals(ZERO_INT)
        composeRule.onAllNodes(hasText("[{", substring = true)).assertCountEquals(ZERO_INT)

        composeRule.onNodeWithTag("coach_question_input")
            .performScrollTo()
            .performTextInput("What about tomorrow's run?")
        composeRule.onNodeWithTag("coach_send_button").performClick()
        awaitCondition {
            val msgs = fixture.coachViewModel.uiState.value.threadsByWorkoutKey[strengthWorkoutKey].orEmpty()
            msgs.size >= FOUR_MESSAGES && fixture.coachViewModel.uiState.value.loadingWorkoutKeys.isEmpty()
        }
        composeRule.onNodeWithText("Doing great! Keep tomorrow's run easy under 138 BPM.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodes(hasText("\"reply\":", substring = true)).assertCountEquals(ZERO_INT)
    }

    /**
     * Regression test for Issue #99: verifies `CircuitPlayer` renders the full routine title
     * without ellipsization, omits the internal `"Haptics-Only Timer • Zero Audio Focus"` active
     * workout header, places `global_feedback_trigger` in the sticky top bar without a bottom
     * footer, and surfaces the haptics-only / zero audio focus explanation in `SettingsScreen`.
     */
    @Test
    fun circuitPlayerAndSettings_renderReadableTitleTopBarFeedbackAndSettingsTimerCopy() {
        val nowMillis = System.currentTimeMillis()
        val fixture = createPhase8Fixture(rawRuns = emptyList(), initialClockMillis = nowMillis)

        mountPhase8FitApp(fixture = fixture, darkTheme = true)
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.isNotEmpty() }

        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.activeSession?.sourceTemplateId ==
                StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT
        }

        composeRule.onNodeWithText("Home Full Body (Timed Circuit)").assertIsDisplayed()
        val titleNode = composeRule.onNodeWithText("Home Full Body (Timed Circuit)").fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = titleNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult on circuit title", action?.action?.invoke(layoutResults) == true)
        assertTrue("Expected non-empty TextLayoutResult", layoutResults.isNotEmpty())
        layoutResults.forEach { result ->
            assertFalse(
                "Expected circuit top-bar title not to ellipsize",
                (0 until result.lineCount).any(result::isLineEllipsized),
            )
        }

        composeRule.onNodeWithText("Haptics-Only Timer • Zero Audio Focus").assertDoesNotExist()
        composeRule.onNodeWithText("Report Bug / Send Feedback").assertDoesNotExist()

        val overflowBounds = composeRule.onNodeWithTag("active_workout_overflow_button").getUnclippedBoundsInRoot()
        val finishBounds = composeRule.onNodeWithTag("top_finish_workout_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected overflow trigger aligned in sticky top bar with Finish button",
            kotlin.math.abs((overflowBounds.top + overflowBounds.height / 2f).value -
                (finishBounds.top + finishBounds.height / 2f).value) <= 12f,
        )
        composeRule.onNodeWithTag("active_workout_overflow_button").performClick()
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_dismiss_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("active_workout_back_button").performClick()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("timer_alerts_settings_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "Haptics-Only Timer • Zero Audio Focus",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
    }

    private fun seedCompletedHeavySquat(
        fixture: Phase8UiFixture,
        completedAtMillis: Long,
    ) {
        val originalClock = fixture.clockHolder.nowMillis
        fixture.clockHolder.nowMillis = completedAtMillis - THIRTY_MINUTES_MILLIS
        runBlocking {
            fixture.strengthRepository.ensureSeeded()
            val sessionId = checkNotNull(
                fixture.strengthRepository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT),
            )
            val sets = fixture.strengthRepository.activeSessionFlow.first()!!.exerciseGroups.first().sets
            sets.filter { it.setType != SetType.WARMUP }.forEach { set ->
                fixture.strengthRepository.completeSetWithRir(set.setId, 2)
            }
            fixture.clockHolder.nowMillis = completedAtMillis
            fixture.strengthRepository.finishSession(sessionId, updateMasterTemplate = false)
        }
        fixture.clockHolder.nowMillis = originalClock
    }

    private fun buildQualifyingRun(
        sessionId: String,
        title: String,
        startEpochMillis: Long,
    ): RawRunRecord {
        val sampleCount = 32
        val hrSamples = List(sampleCount) { minute ->
            val bpm = if (minute < 16) 133 else 142
            HeartRateSamplePoint(startEpochMillis + minute * ONE_MINUTE_MILLIS, bpm)
        }
        val speedSamples = List(sampleCount) { minute ->
            val mps = if (minute < 24) 2.35 else 1.45
            SpeedSamplePoint(startEpochMillis + minute * ONE_MINUTE_MILLIS, mps)
        }
        val cadenceSamples = List(sampleCount) { minute ->
            val spm = if (minute < 24) 164.0 else 118.0
            CadenceSamplePoint(startEpochMillis + minute * ONE_MINUTE_MILLIS, spm)
        }
        return RawRunRecord(
            sessionId = sessionId,
            title = title,
            startTimeEpochMillis = startEpochMillis,
            endTimeEpochMillis = startEpochMillis + THIRTY_TWO_MINUTES_MILLIS,
            distanceMeters = 4_200.0,
            heartRateSamples = hrSamples,
            speedSamples = speedSamples,
            dataOriginPackage = "com.fitbit.FitbitMobile",
            cadenceSamples = cadenceSamples,
        )
    }

    private fun activeGroup(
        fixture: Phase8UiFixture,
        order: Int,
    ): ActiveExerciseGroup = checkNotNull(fixture.strengthViewModel.uiState.value.activeSession)
        .exerciseGroups
        .first { group -> group.exerciseOrder == order }

    private fun createPhase8Fixture(
        rawRuns: List<RawRunRecord>,
        initialClockMillis: Long,
        coachReplies: ArrayDeque<String> = ArrayDeque(),
    ): Phase8UiFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = db
        val store = ViewModelStore()
        activeViewModelStore = store
        val clockHolder = ClockHolder(initialClockMillis)
        val settingsRepo = InMemoryPhase8SettingsRepository()
        val apiKeyVault = InMemoryPhase8ApiKeyVault(
            initialKey = if (coachReplies.isEmpty()) null else FAKE_API_KEY,
        )
        val settingsVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    SettingsViewModel(
                        settingsRepository = settingsRepo,
                        healthConnectManager = HealthConnectManager(FakeGrantedPhase8HealthGateway()),
                        apiKeyVault = apiKeyVault,
                    ).also { vm -> vm.refreshHealthPermissions() }
                }
            },
        )[SettingsViewModel::class.java]

        val runRepo = OfflineFirstRunRepository(FakePhase8RunSource(rawRuns), InMemoryPhase8AnnotationDao()) {
            clockHolder.nowMillis
        }
        val runsVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    RunsViewModel(runRepo, settingsRepo, { clockHolder.nowMillis }).also { vm -> vm.syncRuns() }
                }
            },
        )[RunsViewModel::class.java]

        val coachRepo = OfflineFirstCoachRepository(
            coachMessageDao = db.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(
                apiKeyVault = apiKeyVault,
                transport = FakeQueueCoachTransport(coachReplies),
            ),
            clockMillis = {
                clockHolder.nowMillis += MILLIS_PER_SECOND
                clockHolder.nowMillis
            },
            coachingCueDao = db.coachingCueDao(),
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

        val strengthGateway = RecordingPhase8StrengthGateway()
        val strengthRepo = OfflineFirstStrengthRepository(
            strengthDao = db.strengthDao(),
            healthConnectGateway = strengthGateway,
            clockMillis = { clockHolder.nowMillis },
            sessionIdGenerator = { "p8-session-${clockHolder.nextSessionIndex++}" },
        )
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

        return Phase8UiFixture(
            settingsViewModel = settingsVm,
            runsViewModel = runsVm,
            coachViewModel = coachVm,
            strengthRepository = strengthRepo,
            strengthViewModel = strengthVm,
            strengthGateway = strengthGateway,
            clockHolder = clockHolder,
        )
    }

    private fun mountPhase8FitApp(
        fixture: Phase8UiFixture,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    runsViewModel = fixture.runsViewModel,
                    coachViewModel = fixture.coachViewModel,
                    strengthViewModel = fixture.strengthViewModel,
                )
            }
        }
    }

    private fun awaitCondition(predicate: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = AWAIT_TIMEOUT_MILLIS) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        composeRule.waitForIdle()
    }

    private fun awaitConditionWithoutCompose(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_MILLIS * NANOS_PER_MILLI
        while (!predicate()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() >= deadlineNanos) {
                throw AssertionError("Condition still not satisfied after $AWAIT_TIMEOUT_MILLIS ms")
            }
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
    }

    private fun capturePixelScreenshot(pngFileName: String) {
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
                View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.AT_MOST),
            )
            val dialogWidth = dialogView.measuredWidth.coerceAtLeast(SINGLE_STEP)
            val dialogHeight = dialogView.measuredHeight.coerceAtLeast(SINGLE_STEP)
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
        assertNonBlankRenderedBitmap(bitmap, pngFileName)

        val outFile = File(SCREENSHOT_REPORT_DIR, pngFileName)
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, FULL_PNG_QUALITY, stream)
        }
        assertTrue("Expected non-empty PNG output at ${outFile.absolutePath}", outFile.isFile && outFile.length() > ZERO_LONG)
    }

    /**
     * Asserts that [bitmap] contains non-transparent rendered pixels and at least [MIN_DISTINCT_COLORS] colors.
     *
     * @param bitmap Rendered Skia [Bitmap] captured from the host view.
     * @param pngFileName Target PNG filename for diagnostic failure messages.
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
     * Mutable test clock and deterministic session index counter shared across repositories.
     *
     * @property nowMillis Current simulated UTC epoch timestamp in milliseconds.
     * @property nextSessionIndex Monotonic counter generating deterministic workout session IDs.
     */
    private class ClockHolder(
        var nowMillis: Long,
        var nextSessionIndex: Int = SINGLE_STEP,
    )

    /**
     * Bundled ViewModels and repositories mounted inside [FitApp] during Phase 8 UI tests.
     *
     * @property settingsViewModel Active [SettingsViewModel] instance.
     * @property runsViewModel Active [RunsViewModel] instance.
     * @property coachViewModel Active [CoachViewModel] instance.
     * @property strengthRepository Room-backed [OfflineFirstStrengthRepository] instance.
     * @property strengthViewModel Active [StrengthViewModel] instance.
     * @property clockHolder Mutable [ClockHolder] controlling simulated timestamps.
     */
    private class Phase8UiFixture(
        val settingsViewModel: SettingsViewModel,
        val runsViewModel: RunsViewModel,
        val coachViewModel: CoachViewModel,
        val strengthRepository: OfflineFirstStrengthRepository,
        val strengthViewModel: StrengthViewModel,
        val strengthGateway: RecordingPhase8StrengthGateway,
        val clockHolder: ClockHolder,
    )

    /**
     * In-memory [HealthConnectRunSource] returning [runs] within the queried window.
     *
     * @property runs Seeded [RawRunRecord] fixtures.
     */
    private class FakePhase8RunSource(
        private val runs: List<RawRunRecord>,
    ) : HealthConnectRunSource {
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runs.filter { run ->
            run.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    /**
     * In-memory [RunAnnotationDao] implementation for deterministic UI tests.
     */
    private class InMemoryPhase8AnnotationDao : RunAnnotationDao {
        private val mapFlow = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())

        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> = mapFlow.map { it.values.toList() }

        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? = mapFlow.value[sessionId]

        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            mapFlow.value = mapFlow.value + (entity.sessionId to entity)
        }
    }

    /**
     * Recorded Health Connect write call captured by [RecordingPhase8StrengthGateway].
     *
     * @property clientRecordId Local workout `sessionId` passed as Health Connect client ID.
     * @property startTimeEpochMillis Session start UTC epoch milliseconds.
     * @property endTimeEpochMillis Session completion UTC epoch milliseconds.
     * @property notes Concise Health Connect workout summary.
     */
    private data class RecordedStrengthWrite(
        val clientRecordId: String,
        val startTimeEpochMillis: Long,
        val endTimeEpochMillis: Long,
        val notes: String,
    )

    /**
     * Fake [HealthConnectStrengthGateway] capturing write/delete calls and returning deterministic
     * Health Connect session IDs.
     */
    private class RecordingPhase8StrengthGateway : HealthConnectStrengthGateway {
        val writes = mutableListOf<RecordedStrengthWrite>()
        val deletedClientRecordIds = mutableListOf<String>()

        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String {
            writes.add(
                RecordedStrengthWrite(
                    clientRecordId = clientRecordId,
                    startTimeEpochMillis = startTimeEpochMillis,
                    endTimeEpochMillis = endTimeEpochMillis,
                    notes = notes,
                ),
            )
            return "hc-$clientRecordId"
        }

        override suspend fun deleteStrengthSession(clientRecordId: String) {
            deletedClientRecordIds.add(clientRecordId)
        }
    }

    /**
     * Fake [HealthConnectGateway] reporting all required Health Connect permissions granted.
     */
    private class FakeGrantedPhase8HealthGateway : HealthConnectGateway {
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * In-memory [SettingsRepository] backed by a [MutableStateFlow] for UI tests.
     *
     * @param initialSettings Initial [UserSettings] snapshot.
     */
    private class InMemoryPhase8SettingsRepository(
        initialSettings: UserSettings = UserSettings(),
    ) : SettingsRepository {
        private val state = MutableStateFlow(initialSettings)

        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

        override suspend fun updateFloorBpm(deltaBpm: Int) {
            state.update { adjustFloorBpm(it, deltaBpm) }
        }

        override suspend fun updateCeilingBpm(deltaBpm: Int) {
            state.update { adjustCeilingBpm(it, deltaBpm) }
        }

        override suspend fun resetZoneToDefault() {
            state.update { it.copy(zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM, zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM) }
        }

        override suspend fun updateWeeklyGoal(deltaSessions: Int) {
            state.update { adjustWeeklyGoal(it, deltaSessions) }
        }

        override suspend fun updateRunningStage(stage: RunningStage) {
            state.update { it.copy(runningStage = stage) }
        }

        override suspend fun updateCoachModel(model: GeminiCoachModel) {
            state.update { it.copy(coachModel = model) }
        }

        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val clean = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { it.copy(athleteProfileSummary = clean) }
        }
    }

    /**
     * In-memory [ApiKeyVault] supplying a non-secret test token without AndroidKeyStore hardware.
     *
     * @param initialKey Optional initial non-secret test token.
     */
    private class InMemoryPhase8ApiKeyVault(
        initialKey: String?,
    ) : ApiKeyVault {
        private var storedKey: String? = initialKey
        private val mutableStatus = MutableStateFlow(computeStatus())

        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

        override fun resolveActiveApiKey(): String? = storedKey

        override fun saveUserApiKey(rawApiKey: String) {
            storedKey = rawApiKey.trim().takeIf(String::isNotEmpty)
            mutableStatus.value = computeStatus()
        }

        override fun clearUserApiKey() {
            storedKey = null
            mutableStatus.value = computeStatus()
        }

        private fun computeStatus(): ApiKeyVaultStatus {
            val key = storedKey ?: return ApiKeyVaultStatus()
            return ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
        }
    }

    /**
     * Queue-backed fake [CoachHttpTransport] returning canned Gemini JSON replies in FIFO order.
     *
     * @property responses Mutable queue of JSON payload strings wrapped in Gemini candidate envelopes.
     */
    private class FakeQueueCoachTransport(
        private val responses: ArrayDeque<String>,
    ) : CoachHttpTransport {
        override suspend fun postGenerateContent(
            endpointUrl: String,
            apiKey: String,
            requestJsonBody: String,
        ): Pair<Int, String> {
            val reply = if (responses.isNotEmpty()) responses.removeFirst() else "{}"
            val part = JSONObject().put("text", reply)
            val content = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
            val candidate = JSONObject().put("content", content)
            val body = JSONObject().put("candidates", JSONArray().put(candidate)).toString()
            return HTTP_OK to body
        }
    }

    companion object {
        private const val SCREENSHOT_REPORT_DIR = "build/reports/phase8_screenshots"
        private const val SHOT_TODAY_BRIEFING_DARK = "p8_today_briefing_dark.png"
        private const val SHOT_COACH_STRUCTURED_DARK = "p8_coach_structured_dark.png"
        private const val SHOT_TAILOR_SHEET_DARK = "p8_tailor_sheet_dark.png"
        private const val SHOT_ACTIVE_RIR_TARGET_LIGHT = "p8_active_rir_target_light.png"
        private const val SHOT_CIRCUIT_PLAYER_DARK = "p8_circuit_player_dark.png"
        private const val SHOT_FINISH_TEMPLATE_MODAL_DARK = "p8_finish_template_modal_dark.png"
        private const val SHOT_INCOMPLETE_FINISH_DIALOG_DARK = "p8_incomplete_finish_dialog_dark.png"
        private const val SHOT_RESUME_COMPLETED_CARD_DARK = "p8_resume_completed_card_dark.png"

        private const val QUALIFYING_RUN_ID = "p8-run-1"
        private const val SEEDED_TEMPLATE_COUNT = 4
        private const val VIEWPORT_HEIGHT_DP = 891
        private const val FIRST_GROUP_ORDER = 0
        private const val SECOND_GROUP_ORDER = 1
        private const val TWO_MESSAGES = 2
        private const val FOUR_MESSAGES = 4
        private const val RAW_BOLD_STARS = "**"
        private const val FAKE_API_KEY = "test_local_vault_key_8A4F"
        private const val HTTP_OK = 200
        private const val MANUAL_TICK_DISABLED = 0L
        private const val AWAIT_TIMEOUT_MILLIS = 6_000L
        private const val SNACKBAR_AUTO_DISMISS_MILLIS = 5_000L
        private const val POLL_INTERVAL_MILLIS = 10L
        private const val NANOS_PER_MILLI = 1_000_000L

        private const val MILLIS_PER_SECOND = 1_000L
        private const val ONE_MINUTE_MILLIS = 60_000L
        private const val FIVE_MINUTES_MILLIS = 5L * ONE_MINUTE_MILLIS
        private const val THIRTY_MINUTES_MILLIS = 30L * ONE_MINUTE_MILLIS
        private const val THIRTY_TWO_MINUTES_MILLIS = 32L * ONE_MINUTE_MILLIS
        private const val TWO_HOURS_MILLIS = 7_200_000L
        private const val TWENTY_FIVE_HOURS_MILLIS = 90_000_000L
        private const val TWO_DAYS_MILLIS = 2L * 86_400_000L
        private const val FOURTEEN_DAYS_MILLIS = 14L * 86_400_000L

        private const val FULL_PNG_QUALITY = 100
        private const val DIALOG_SCRIM_ARGB = 0x52000000
        private const val PIXEL_GRID_SAMPLES = 16
        private const val MIN_DISTINCT_COLORS = 4
        private const val SINGLE_STEP = 1
        private const val ZERO_INT = 0
        private const val ZERO_LONG = 0L

        private val STRUCTURED_RUN_DEBRIEF_JSON = """
            {
              "headline": "84% Zone 2 control; ease Km 1 to eliminate late walking.",
              "whatWentWell": ["Held 136 BPM average across 24 minutes in Zone 2."],
              "diagnosis": ["Km 1 opened hot at 6:50/km, triggering drift and late walking."],
              "nextRunFocus": {
                "wholeRunCapBpm": 139,
                "openingPaceChip": "Open Km 1–2 ~7:30/km",
                "durabilityGoalChip": "Goal: 22m before walk",
                "summaryLine": "Keep early kilometers relaxed."
              }
            }
        """.trimIndent()

        private val FOLLOWUP_DELTA_JSON = """
            {
              "replyMarkdown": "Ease your Zone 2 cap by **-4 BPM** while your knee settles.",
              "proposedRunFocus": {
                "wholeRunCapBpm": 138,
                "openingPaceChip": "Open Km 1–2 ~7:45/km",
                "durabilityGoalChip": "Goal: 20m continuous",
                "summaryLine": "Protect left knee while staying aerobic."
              },
              "proposedStrengthSwap": {
                "templateId": "heavy_squat",
                "fromExerciseId": "barbell_back_squat",
                "toExerciseId": "goblet_squats",
                "reason": "Reduce axial knee shear this week."
              },
              "bodyNote": {
                "note": "Left knee tight on Km 4",
                "suggestedRunCapDeltaBpm": -4
              }
            }
        """.trimIndent()

        private val BODY_NOTE_ONLY_FOLLOWUP_JSON = """
            {
              "replyMarkdown": "Save a 7-day note to protect your calves this week.",
              "bodyNote": {
                "note": "Calves tight on Km 3",
                "suggestedRunCapDeltaBpm": -3
              }
            }
        """.trimIndent()
    }
}
