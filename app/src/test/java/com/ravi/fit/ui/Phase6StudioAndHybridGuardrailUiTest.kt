package com.ravi.fit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.hybrid.HybridTodaySummary
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.today.TodayScreen
import java.io.File
import java.io.FileOutputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 * End-to-end Robolectric + Compose UI regression and Pixel (`411dp × 891dp`, `xxhdpi`, API 34)
 * Skia screenshot suite covering Phase 6 (`V0-06`): full-screen `TemplateStudioScreen`, modal
 * `ExercisePickerSheet` + custom exercise creation, archive/restore, decluttered `TodayScreen`
 * with adherence ring + streak + `24–36h` fatigue guardrail above NRC + `"Start Next Lift"`,
 * and above-the-fold `RunsScreen` sync list.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase6StudioAndHybridGuardrailUiTest {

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
     * Verifies full-screen `TemplateStudioScreen` hides bottom navigation, supports `ExercisePickerSheet`
     * filtering and custom movement-pattern exercise creation, saves a new routine, archives it,
     * and restores it back to active templates while capturing `p6_template_studio_light.png`.
     */
    @Test
    fun templateStudio_hidesBottomNav_createsCustomExercise_savesArchivesAndRestoresLight() {
        val fixture = createPhase6Fixture(rawRuns = emptyList())
        mountPhase6FitApp(fixture = fixture, darkTheme = false)
        openTemplateStudioFromStrength(fixture = fixture)

        composeRule.onNodeWithTag("studio_title_input").performTextInput(STUDIO_ROUTINE_TITLE)
        pickGobletSquatFromSheet()
        createCustomCoreExerciseFromSheet(fixture = fixture)
        composeRule.onNodeWithTag("studio_rest_plus").performScrollTo().performClick()
        captureArtifactScreenshot(SHOT_TEMPLATE_STUDIO_LIGHT)

        composeRule.onNodeWithTag("save_template_studio_button").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.studioDraft == null &&
                fixture.strengthViewModel.uiState.value.templates.any { it.title == STUDIO_ROUTINE_TITLE }
        }
        composeRule.onNodeWithTag("nav_strength").assertIsDisplayed()
        composeRule.onNodeWithTag("template_card_$STUDIO_ROUTINE_SLUG").performScrollTo().assertIsDisplayed()

        verifyArchiveAndRestoreRoutine(fixture = fixture)
    }

    /**
     * Verifies end-to-end Hybrid Today integration: synced runs + completed `heavy_squat` lift
     * drive `today_adherence_ring`, combined `Runs + Strength` count, `today_streak_badge`,
     * `today_fatigue_guardrail_card` (`"Cap ≤ 139 BPM"`) strictly above `today_open_nrc_button`,
     * and 1-tap `today_start_next_lift_button` rotating to `Heavy Deadlift Based`.
     */
    @Test
    fun hybridToday_rendersRingStreakGuardrailAboveNrc_andStartsNextLiftLight() {
        val nowMillis = FIXED_WEDNESDAY_NOW_MILLIS
        val rawRuns = buildCurrentAndPriorWeeksRuns(nowMillis = nowMillis)
        val fixture = createPhase6Fixture(rawRuns = rawRuns, initialClockMillis = nowMillis)
        seedCompletedHeavySquatSession(fixture = fixture, nowMillis = nowMillis)

        mountPhase6FitApp(fixture = fixture, darkTheme = false)
        awaitCondition {
            fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() &&
                fixture.strengthViewModel.uiState.value.completedSessions.isNotEmpty() &&
                fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT
        }

        assertHybridTodayCardAndGuardrailOrder()
        captureArtifactScreenshot(SHOT_TODAY_GUARDRAIL_LIGHT)

        composeRule.onNodeWithTag("today_start_next_lift_button").performScrollTo().performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession != null }
        composeRule.onNodeWithTag("active_workout_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_strength").assertDoesNotExist()
        composeRule.onNodeWithText(TITLE_HEAVY_DEADLIFT).assertIsDisplayed()
    }

    /**
     * Regression test for Issue #42: verifies at `1.3x` font scale on `411dp x 891dp` that
     * `today_run_coach_focus_line` and Next Lift CTAs (`Start Next Lift`, `Start Re-Entry`,
     * `Start Ramp-Back`, and `✨ Customize`) render with zero visual text overflow, maintain
     * `>= 48.dp` touch targets, and keep `today_open_nrc_button` and `today_start_next_lift_button`
     * above the `891.dp` fold without scrolling.
     */
    @Test
    fun todayScreen_largeFontScale_rendersUnclippedFocusAndNextLiftCtasAcrossLayoffTiers() {
        val template = StrengthSeedCatalog.defaultTemplates()[NEXT_LIFT_TEMPLATE_INDEX]
        var activeTier by mutableStateOf(LayoffTier.NORMAL_1_10D)
        val briefing = PreRunBriefing(
            wholeRunCapBpm = RECOVERY_CAP_BPM,
            capReasonLine = "Why: Heavy Squat Based 25h ago",
            sourceBadge = "Auto cue · Sat, Nov 28",
            openingPaceChip = "Open Km 1–2 ~8:05/km",
            durabilityGoalChip = "Goal: 46m continuous",
            summaryLine = "Strong aerobic control last run; nudge continuous Zone 2 time toward 46m.",
            isPeakSoreness = true,
        )
        val summary = HybridTodaySummary(
            currentWeekRuns = TWO_SLOTS,
            currentWeekStrengthSessions = SINGLE_STEP,
            weeklyGoalSessions = WEEKLY_GOAL_THREE,
            consecutiveGoalWeeks = SINGLE_STEP,
            fatigueWarning = LowerBodyFatigueWarning(
                triggerWorkoutTitle = "Heavy Squat Based",
                hoursSinceLift = TWENTY_FIVE_HOURS_INT,
                isPeakSorenessWindow = true,
                suggestedRecoveryCeilingBpm = RECOVERY_CAP_BPM,
                guidanceMessage = "Cap easy run near $RECOVERY_CAP_BPM BPM.",
            ),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = LARGE_FONT_SCALE),
            ) {
                FitTheme(darkTheme = false) {
                    Surface {
                        TodayScreen(
                            settings = UserSettings(),
                            onNavigateToRuns = {},
                            onNavigateToStrength = {},
                            hybridSummary = summary,
                            preRunBriefing = briefing,
                            nextRecommendedTemplate = template,
                            nextLiftStatus = buildTestContinuityStatus(template.templateId, template.title, activeTier),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("today_run_coach_focus_line").assertIsDisplayed()
        assertNoTextVisualOverflow("today_run_coach_focus_line")
        val initialNrcBounds = composeRule.onNodeWithTag("today_open_nrc_button").getUnclippedBoundsInRoot()
        val secondaryStartBounds = composeRule.onNodeWithTag("today_start_next_lift_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected >= 48.dp height on secondary lift CTA, was ${secondaryStartBounds.bottom - secondaryStartBounds.top}",
            (secondaryStartBounds.bottom - secondaryStartBounds.top) >= MIN_TOUCH_TARGET_DP,
        )
        assertTrue("Expected NRC CTA above 891.dp fold, bottom=${initialNrcBounds.bottom}", initialNrcBounds.bottom <= VIEWPORT_HEIGHT_DP.dp)

        composeRule.onNodeWithTag("today_mode_lift_button").performClick()
        composeRule.waitForIdle()

        val tierExpectations = listOf(
            LayoffTier.NORMAL_1_10D to "Start Next Lift",
            LayoffTier.RE_ENTRY_11_20D to "Start Re-Entry",
            LayoffTier.RAMP_BACK_21D_PLUS to "Start Ramp-Back",
        )
        tierExpectations.forEach { (tier, expectedLabel) ->
            activeTier = tier
            composeRule.waitForIdle()
            composeRule.onNodeWithText(expectedLabel).assertIsDisplayed()
            assertNoTextVisualOverflow("today_start_next_lift_button", expectedMaxLines = SINGLE_STEP)
            assertNoTextVisualOverflow("today_customize_next_lift_button", expectedMaxLines = SINGLE_STEP)

            val nrcBounds = composeRule.onNodeWithTag("today_open_nrc_button").getUnclippedBoundsInRoot()
            val startBounds = composeRule.onNodeWithTag("today_start_next_lift_button").getUnclippedBoundsInRoot()
            val customizeBounds = composeRule.onNodeWithTag("today_customize_next_lift_button").getUnclippedBoundsInRoot()

            assertTrue(
                "Expected >= 48.dp height on start CTA for $tier, was ${startBounds.bottom - startBounds.top}",
                (startBounds.bottom - startBounds.top) >= MIN_TOUCH_TARGET_DP,
            )
            assertTrue(
                "Expected >= 48.dp height on customize CTA for $tier, was ${customizeBounds.bottom - customizeBounds.top}",
                (customizeBounds.bottom - customizeBounds.top) >= MIN_TOUCH_TARGET_DP,
            )
            assertTrue("Expected NRC CTA above 891.dp fold, bottom=${nrcBounds.bottom}", nrcBounds.bottom <= VIEWPORT_HEIGHT_DP.dp)
            assertTrue("Expected Lift CTA above 891.dp fold for $tier, bottom=${startBounds.bottom}", startBounds.bottom <= VIEWPORT_HEIGHT_DP.dp)
        }
    }

    /**
     * Verifies on `RunsScreen` (with all permissions granted) that `runs_hc_sync_card` is hidden
     * and the first synced run card starts above the `891dp` fold without scrolling, plus captures
     * dark-mode `RunsScreen` and `ExercisePickerSheet` screenshots.
     */
    @Test
    fun runsScreen_hidesSyncCardAndShowsFirstRunAboveFold_andCapturesPickerDark() {
        val nowMillis = System.currentTimeMillis()
        val rawRuns = listOf(buildSimpleRunRecord(PRIMARY_RUN_ID, "Morning Zone 2 Loop", nowMillis - TWO_HOURS_MILLIS))
        val fixture = createPhase6Fixture(rawRuns = rawRuns, initialClockMillis = nowMillis)
        mountPhase6FitApp(fixture = fixture, darkTheme = true)
        awaitCondition {
            fixture.runsViewModel.uiState.value.analyzedRuns.isNotEmpty() &&
                fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT
        }

        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("runs_hc_sync_card").assertDoesNotExist()
        composeRule.onNodeWithTag("run_card_$PRIMARY_RUN_ID").assertIsDisplayed()
        val firstRunBounds = composeRule.onNodeWithTag("run_card_$PRIMARY_RUN_ID").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected first synced run card top (${firstRunBounds.top}) above 891dp fold.",
            firstRunBounds.top < VIEWPORT_HEIGHT_DP.dp,
        )
        captureArtifactScreenshot(SHOT_RUNS_ABOVE_FOLD_DARK)

        openExercisePickerSheetInDarkMode(fixture = fixture)
        captureArtifactScreenshot(SHOT_EXERCISE_PICKER_DARK)
    }

    /**
     * Navigates to `Strength`, opens `TemplateStudioScreen`, and verifies `nav_strength` is hidden.
     *
     * @param fixture Active [Phase6UiFixture] holding [StrengthViewModel].
     */
    private fun openTemplateStudioFromStrength(fixture: Phase6UiFixture) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.templates.size == SEEDED_TEMPLATE_COUNT &&
                fixture.strengthViewModel.uiState.value.exercises.isNotEmpty()
        }
        composeRule.onNodeWithTag("open_new_template_studio_button").performClick()
        composeRule.onNodeWithTag("template_studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_strength").assertDoesNotExist()
    }

    /**
     * Opens `ExercisePickerSheet`, filters by `SQUAT`, searches `"Goblet"`, and adds `goblet_squats`.
     */
    private fun pickGobletSquatFromSheet() {
        composeRule.onNodeWithTag("studio_open_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("exercise_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_picker_filter_SQUAT").performClick()
        composeRule.onNodeWithTag("exercise_picker_search_input").performTextInput("Goblet")
        composeRule.onNodeWithTag("exercise_picker_option_goblet_squats").performClick()
        composeRule.onNodeWithTag("studio_slot_0").assertIsDisplayed()
    }

    /**
     * Opens `ExercisePickerSheet`, expands custom creator, and submits a new `CORE` exercise.
     *
     * @param fixture Active [Phase6UiFixture] tracking Room exercise & draft state.
     */
    private fun createCustomCoreExerciseFromSheet(fixture: Phase6UiFixture) {
        composeRule.onNodeWithTag("studio_open_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("studio_toggle_custom_exercise_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("custom_exercise_creator_panel").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("custom_exercise_name_input").performTextInput(CUSTOM_EXERCISE_NAME)
        composeRule.onNodeWithTag("custom_exercise_pattern_CORE").performClick()
        composeRule.onNodeWithTag("create_custom_exercise_submit_button").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.exercises.any { it.name == CUSTOM_EXERCISE_NAME } &&
                fixture.strengthViewModel.uiState.value.studioDraft?.slots?.size == TWO_SLOTS
        }
        composeRule.onNodeWithTag("studio_slot_1").performScrollTo().assertIsDisplayed()
    }

    /**
     * Archives [STUDIO_ROUTINE_SLUG], confirms it appears in `archived_templates_section`, and restores it.
     *
     * @param fixture Active [Phase6UiFixture] tracking Room template streams.
     */
    private fun verifyArchiveAndRestoreRoutine(fixture: Phase6UiFixture) {
        composeRule.onNodeWithTag("template_menu_$STUDIO_ROUTINE_SLUG").performScrollTo().performClick()
        composeRule.onNodeWithTag("archive_template_$STUDIO_ROUTINE_SLUG").performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.archivedTemplates.any {
                it.templateId == STUDIO_ROUTINE_SLUG
            }
        }
        composeRule.onNodeWithTag("archived_templates_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("template_card_$STUDIO_ROUTINE_SLUG").assertDoesNotExist()

        composeRule.onNodeWithTag("restore_template_$STUDIO_ROUTINE_SLUG").performScrollTo().performClick()
        awaitCondition {
            fixture.strengthViewModel.uiState.value.archivedTemplates.isEmpty() &&
                fixture.strengthViewModel.uiState.value.templates.any { it.templateId == STUDIO_ROUTINE_SLUG }
        }
        composeRule.onNodeWithTag("template_card_$STUDIO_ROUTINE_SLUG").performScrollTo().assertIsDisplayed()
    }

    /**
     * Asserts `today_adherence_ring`, `2 / 3 Workouts This Week`, `today_streak_badge`,
     * `today_fatigue_guardrail_card` strictly above `today_open_nrc_button`, and `Heavy Deadlift Based`.
     */
    private fun assertHybridTodayCardAndGuardrailOrder() {
        composeRule.onNodeWithTag("today_share_weekly_snapshot_card").assertIsDisplayed()
        composeRule.onNodeWithText("2/3 · Share ↗").assertIsDisplayed()
        composeRule.onNodeWithTag("today_streak_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Streak: 2 wks • Gate 2/3").assertIsDisplayed()
        composeRule.onNodeWithTag("today_fatigue_guardrail_card").assertIsDisplayed()
        composeRule.onNodeWithText("Cap ≤ 139 BPM").assertIsDisplayed()
        composeRule.onNodeWithText(TITLE_HEAVY_DEADLIFT).performScrollTo().assertIsDisplayed()

        val guardrailBounds = composeRule.onNodeWithTag("today_fatigue_guardrail_card").getUnclippedBoundsInRoot()
        val nrcButtonBounds = composeRule.onNodeWithTag("today_open_nrc_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected fatigue guardrail (${guardrailBounds.bottom}) above NRC button (${nrcButtonBounds.top}).",
            guardrailBounds.bottom <= nrcButtonBounds.top,
        )
    }

    /**
     * Opens `Strength` -> `TemplateStudioScreen` -> `ExercisePickerSheet` in dark mode for inspection.
     *
     * @param fixture Active [Phase6UiFixture] driving navigation and studio state.
     */
    private fun openExercisePickerSheetInDarkMode(fixture: Phase6UiFixture) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.exercises.isNotEmpty() }
        composeRule.onNodeWithTag("open_new_template_studio_button").performClick()
        composeRule.onNodeWithTag("studio_open_picker_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("exercise_picker_sheet").assertIsDisplayed()
    }

    /**
     * Seeds and finishes a `heavy_squat` session within the active ISO week and `<= 36h` window.
     *
     * @param fixture Active [Phase6UiFixture] exposing [OfflineFirstStrengthRepository].
     * @param nowMillis Reference wall-clock UTC epoch timestamp.
     */
    private fun seedCompletedHeavySquatSession(
        fixture: Phase6UiFixture,
        nowMillis: Long,
    ) {
        val mondayStartMillis = resolveCurrentIsoMondayMillis(nowMillis)
        val twentyFiveHoursAgo = nowMillis - TWENTY_FIVE_HOURS_MILLIS
        val squatTimestamp = maxOf(twentyFiveHoursAgo, mondayStartMillis + ONE_HOUR_MILLIS)
        fixture.clockMillis = squatTimestamp - TWENTY_MINUTES_MILLIS
        runBlocking {
            fixture.strengthRepository.ensureSeeded()
            val sessionId = checkNotNull(
                fixture.strengthRepository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT),
            )
            val topSet = fixture.strengthRepository.activeSessionFlow.first()!!
                .exerciseGroups.first().sets[SECOND_SET_INDEX]
            fixture.strengthRepository.toggleSetCompleted(topSet.setId)
            fixture.clockMillis = squatTimestamp
            fixture.strengthRepository.finishSession(sessionId, updateMasterTemplate = false)
        }
        fixture.clockMillis = nowMillis
    }

    /**
     * Builds 1 run in the current ISO week plus 3 runs in each of the 2 preceding ISO weeks so
     * `today_streak_badge` displays `Streak: 2 wks • Gate 2/3`.
     *
     * @param nowMillis Reference wall-clock UTC epoch timestamp.
     */
    private fun buildCurrentAndPriorWeeksRuns(nowMillis: Long): List<RawRunRecord> {
        val mondayMillis = resolveCurrentIsoMondayMillis(nowMillis)
        val currentWeekRun = buildSimpleRunRecord(PRIMARY_RUN_ID, "Current Week Z2 Run", mondayMillis + TWO_HOURS_MILLIS)
        val weekMinusOne = (0 until WEEKLY_GOAL_THREE).map { index ->
            val start = mondayMillis - ONE_WEEK_MILLIS + (index + 1) * FOUR_HOURS_MILLIS
            buildSimpleRunRecord("prev-w1-$index", "Prior W1 Run $index", start)
        }
        val weekMinusTwo = (0 until WEEKLY_GOAL_THREE).map { index ->
            val start = mondayMillis - TWO_WEEKS_MILLIS + (index + 1) * FOUR_HOURS_MILLIS
            buildSimpleRunRecord("prev-w2-$index", "Prior W2 Run $index", start)
        }
        return listOf(currentWeekRun) + weekMinusOne + weekMinusTwo
    }

    /**
     * Resolves the UTC epoch millisecond start (`00:00` local) of the current Monday–Sunday ISO week.
     *
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private fun resolveCurrentIsoMondayMillis(nowMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(nowMillis)
            .atZone(zone)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * Creates a minimal valid [RawRunRecord] with Zone 2 HR and steady speed telemetry.
     *
     * @param sessionId Canonical Health Connect session ID.
     * @param title Run display title.
     * @param startEpochMillis Session start UTC epoch milliseconds.
     */
    private fun buildSimpleRunRecord(
        sessionId: String,
        title: String,
        startEpochMillis: Long,
    ): RawRunRecord {
        val hrSamples = List(TEN_SAMPLES) { idx ->
            HeartRateSamplePoint(startEpochMillis + idx * ONE_MINUTE_MILLIS, ZONE2_HR_BPM)
        }
        val speedSamples = List(TEN_SAMPLES) { idx ->
            SpeedSamplePoint(startEpochMillis + idx * ONE_MINUTE_MILLIS, STEADY_SPEED_MPS)
        }
        return RawRunRecord(
            sessionId = sessionId,
            title = title,
            startTimeEpochMillis = startEpochMillis,
            endTimeEpochMillis = startEpochMillis + TEN_MINUTES_MILLIS,
            distanceMeters = SHORT_RUN_DISTANCE_METERS,
            heartRateSamples = hrSamples,
            speedSamples = speedSamples,
        )
    }

    /**
     * Constructs an isolated [Phase6UiFixture] wired to Room, repositories, and real ViewModels.
     *
     * @param rawRuns Seeded Health Connect running records returned by [FakePhase6RunSource].
     * @param initialClockMillis Initial deterministic clock timestamp in milliseconds.
     */
    private fun createPhase6Fixture(
        rawRuns: List<RawRunRecord>,
        initialClockMillis: Long = System.currentTimeMillis(),
    ): Phase6UiFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = db
        val store = ViewModelStore()
        activeViewModelStore = store
        val fixtureClock = ClockHolder(initialClockMillis)
        val settingsRepo = InMemoryPhase6SettingsRepository()
        val settingsVm = ViewModelProvider(
            store,
            viewModelFactory { initializer { createGrantedSettingsViewModel(settingsRepo) } },
        )[SettingsViewModel::class.java]
        val runRepo = OfflineFirstRunRepository(FakePhase6RunSource(rawRuns), InMemoryPhase6AnnotationDao()) {
            fixtureClock.nowMillis
        }
        val runsVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    RunsViewModel(runRepo, settingsRepo, { fixtureClock.nowMillis }).also { vm -> vm.syncRuns() }
                }
            },
        )[RunsViewModel::class.java]
        val strengthRepo = OfflineFirstStrengthRepository(
            strengthDao = db.strengthDao(),
            healthConnectGateway = RecordingPhase6StrengthGateway(),
            clockMillis = { fixtureClock.nowMillis },
            sessionIdGenerator = { "p6-session-${fixtureClock.nextSessionIndex++}" },
        )
        val strengthVm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    StrengthViewModel(
                        repository = strengthRepo,
                        hapticCueEmitter = HapticCueEmitter {},
                        tickDelayMillis = MANUAL_TICK_DISABLED,
                        clockMillis = { fixtureClock.nowMillis },
                    )
                }
            },
        )[StrengthViewModel::class.java]
        return Phase6UiFixture(settingsVm, runsVm, strengthRepo, strengthVm, fixtureClock)
    }

    /**
     * Creates a [SettingsViewModel] with all 7 Health Connect scopes granted.
     *
     * @param settingsRepository Backing [SettingsRepository] double.
     */
    private fun createGrantedSettingsViewModel(settingsRepository: SettingsRepository): SettingsViewModel {
        val gateway = object : HealthConnectGateway {
            /** Reports Health Connect SDK as installed and available. */
            override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

            /** Returns all 7 required Health Connect read/write permission scopes. */
            override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
        }
        return SettingsViewModel(settingsRepository, HealthConnectManager(gateway)).also { vm ->
            vm.refreshHealthPermissions()
        }
    }

    /**
     * Mounts [FitApp] inside [FitTheme] connected to [fixture] and records `hostView`.
     *
     * @param fixture Active [Phase6UiFixture] wiring ViewModels.
     * @param darkTheme Whether dark Material 3 theme tokens are applied.
     */
    private fun mountPhase6FitApp(
        fixture: Phase6UiFixture,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            FitTheme(darkTheme = darkTheme) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    runsViewModel = fixture.runsViewModel,
                    strengthViewModel = fixture.strengthViewModel,
                    clockMillis = { fixture.clockMillis },
                )
            }
        }
    }

    /**
     * Pumps the Robolectric main looper until [predicate] becomes `true` or fails on timeout.
     *
     * @param predicate Condition inspected after each looper idle cycle.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MILLIS
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(AWAIT_POLL_MILLIS)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for Phase 6 UI/Room state.", predicate())
    }

    /**
     * Renders `hostView` (and any open `ModalBottomSheet` dialog overlay) synchronously to
     * `/Users/ravi/.gemini/antigravity/brain/014ae953-260f-4ae9-811b-1ef675f48f1f/[pngFileName]`.
     *
     * @param pngFileName Target PNG filename inside the conversation artifact directory.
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
     * @param bitmap Synchronously drawn [Bitmap] to inspect.
     * @param pngFileName Output filename for failure diagnostics.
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
     * Mutable deterministic clock and session counter shared across repositories and fixtures.
     *
     * @property nowMillis Current UTC epoch timestamp in milliseconds.
     * @property nextSessionIndex Monotonically increasing synthetic session suffix.
     */
    private class ClockHolder(
        var nowMillis: Long,
        var nextSessionIndex: Int = SINGLE_STEP,
    )

    /**
     * Bundles real ViewModels, Room-backed [OfflineFirstStrengthRepository], and [ClockHolder].
     *
     * @property settingsViewModel Real [SettingsViewModel] instance.
     * @property runsViewModel Real [RunsViewModel] instance.
     * @property strengthRepository Real Room-backed [OfflineFirstStrengthRepository].
     * @property strengthViewModel Real [StrengthViewModel] instance.
     * @property clockHolder Shared [ClockHolder] controlling deterministic timestamps.
     */
    private class Phase6UiFixture(
        val settingsViewModel: SettingsViewModel,
        val runsViewModel: RunsViewModel,
        val strengthRepository: OfflineFirstStrengthRepository,
        val strengthViewModel: StrengthViewModel,
        private val clockHolder: ClockHolder,
    ) {
        /** Current deterministic UTC epoch timestamp in milliseconds. */
        var clockMillis: Long
            get() = clockHolder.nowMillis
            set(value) {
                clockHolder.nowMillis = value
            }
    }

    /**
     * In-memory [HealthConnectRunSource] filtering [runs] by `[startTimeMillis, endTimeMillis]`.
     *
     * @property runs Seeded Health Connect [RawRunRecord] list.
     */
    private class FakePhase6RunSource(
        private val runs: List<RawRunRecord>,
    ) : HealthConnectRunSource {
        /**
         * Returns seeded runs falling inside `[startTimeMillis, endTimeMillis]`.
         *
         * @param startTimeMillis Inclusive lower epoch bound.
         * @param endTimeMillis Inclusive upper epoch bound.
         */
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runs.filter { run ->
            run.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    /**
     * In-memory [RunAnnotationDao] double for Phase 6 UI verification.
     */
    private class InMemoryPhase6AnnotationDao : RunAnnotationDao {
        private val mapFlow = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())

        /** Emits all stored [RunAnnotationEntity] rows. */
        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> = mapFlow.map { it.values.toList() }

        /**
         * Returns the [RunAnnotationEntity] matching [sessionId], or `null` when absent.
         *
         * @param sessionId Health Connect session identifier.
         */
        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? = mapFlow.value[sessionId]

        /**
         * Inserts or replaces [entity] keyed by `entity.sessionId`.
         *
         * @param entity [RunAnnotationEntity] to store.
         */
        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            mapFlow.value = mapFlow.value + (entity.sessionId to entity)
        }
    }

    /**
     * In-memory [HealthConnectStrengthGateway] returning deterministic `"hc-<id>"` identifiers.
     */
    private class RecordingPhase6StrengthGateway : HealthConnectStrengthGateway {
        /**
         * Records a completed strength workout write and returns `"hc-$clientRecordId"`.
         *
         * @param clientRecordId Local session ID.
         * @param title Routine display title.
         * @param startTimeEpochMillis Start UTC epoch milliseconds.
         * @param endTimeEpochMillis End UTC epoch milliseconds.
         * @param notes Workout notes text.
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
     * Asserts that every [TextLayoutResult] exposed by the node tagged [testTag] renders without
     * ellipsization, vertical overflow, or horizontal glyph clipping.
     *
     * @param testTag Semantics `testTag` of the target text or button node.
     * @param expectedMaxLines Optional upper bound on rendered line count.
     */
    private fun assertNoTextVisualOverflow(
        testTag: String,
        expectedMaxLines: Int? = null,
    ) {
        val node = composeRule.onNodeWithTag(testTag).fetchSemanticsNode()
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult action on $testTag", action != null)
        assertTrue("Expected TextLayoutResult populated for $testTag", action?.action?.invoke(layoutResults) == true)
        assertTrue("Expected non-empty TextLayoutResult list for $testTag", layoutResults.isNotEmpty())
        layoutResults.forEach { result ->
            val labelText = result.layoutInput.text.text
            val isEllipsized = (ZERO_INT until result.lineCount).any(result::isLineEllipsized)
            val isHorizontallyClipped = (ZERO_INT until result.lineCount).any { line ->
                (result.getLineRight(line) - result.getLineLeft(line)) - result.size.width > TEXT_CLIP_EPSILON_PX
            }
            assertFalse("Expected zero ellipsization on '$testTag' ('$labelText')", isEllipsized)
            assertFalse("Expected zero vertical overflow on '$testTag' ('$labelText')", result.didOverflowHeight)
            assertFalse("Expected zero horizontal clipping on '$testTag' ('$labelText')", isHorizontallyClipped)
            if (expectedMaxLines != null) {
                assertTrue(
                    "Expected <= $expectedMaxLines lines on '$testTag' ('$labelText'), was ${result.lineCount}",
                    result.lineCount <= expectedMaxLines,
                )
            }
        }
    }

    /**
     * Builds a deterministic [TemplateContinuityStatus] for [layoffTier] UI CTA verification.
     *
     * @param templateId Target template identifier.
     * @param templateTitle Display title of the template.
     * @param layoffTier Continuity [LayoffTier] controlling the primary CTA label.
     */
    private fun buildTestContinuityStatus(
        templateId: String,
        templateTitle: String,
        layoffTier: LayoffTier,
    ): TemplateContinuityStatus = TemplateContinuityStatus(
        templateId = templateId,
        layoffTier = layoffTier,
        daysSinceSameTemplate = FIVE_DAYS_INT,
        badgeLabel = "Last: 5d ago",
        lastSummaryLine = "Posterior Hinge + Overhead Press",
        defaultSafePlan = TailoredWorkoutPlan(
            templateId = templateId,
            templateTitle = templateTitle,
            isTimedCircuit = false,
            layoffTier = layoffTier,
            daysSinceSameTemplate = FIVE_DAYS_INT,
            contextPillText = "Last: 5d ago",
            rationale = "Continuity check",
            focusBadge = "Steady",
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = emptyList(),
        ),
    )

    /**
     * In-memory [SettingsRepository] supporting Phase 6 Today, Runs, and Settings UI tests.
     *
     * @property initialSettings Starting [UserSettings] snapshot.
     */
    private class InMemoryPhase6SettingsRepository(
        initialSettings: UserSettings = UserSettings(),
    ) : SettingsRepository {
        private val state = MutableStateFlow(initialSettings)

        /** Stream of [UserSettings] updates. */
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

        /**
         * Adjusts Zone 2 floor BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateFloorBpm(deltaBpm: Int) {
            state.update { adjustFloorBpm(it, deltaBpm) }
        }

        /**
         * Adjusts Zone 2 ceiling BPM by [deltaBpm].
         *
         * @param deltaBpm Signed BPM delta.
         */
        override suspend fun updateCeilingBpm(deltaBpm: Int) {
            state.update { adjustCeilingBpm(it, deltaBpm) }
        }

        /** Restores Zone 2 bounds to `126–144 BPM`. */
        override suspend fun resetZoneToDefault() {
            state.update { it.copy(zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM, zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM) }
        }

        /**
         * Adjusts weekly hybrid goal by [deltaSessions].
         *
         * @param deltaSessions Signed session delta.
         */
        override suspend fun updateWeeklyGoal(deltaSessions: Int) {
            state.update { adjustWeeklyGoal(it, deltaSessions) }
        }

        /**
         * Updates [RunningStage] to [stage].
         *
         * @param stage Target [RunningStage].
         */
        override suspend fun updateRunningStage(stage: RunningStage) {
            state.update { it.copy(runningStage = stage) }
        }

        /**
         * Updates [GeminiCoachModel] to [model].
         *
         * @param model Selected [GeminiCoachModel].
         */
        override suspend fun updateCoachModel(model: GeminiCoachModel) {
            state.update { it.copy(coachModel = model) }
        }

        /**
         * Updates athlete profile context to [profileSummary].
         *
         * @param profileSummary Athlete profile text.
         */
        override suspend fun updateAthleteProfileSummary(profileSummary: String) {
            val clean = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
            state.update { it.copy(athleteProfileSummary = clean) }
        }
    }

    /**
     * Constants for Phase 6 Compose UI regression checks and artifact screenshot rendering.
     */
    companion object {
        private const val ARTIFACT_SCREENSHOT_DIR: String =
            "build/reports/phase6_screenshots"
        private const val SHOT_TEMPLATE_STUDIO_LIGHT: String = "p6_template_studio_light.png"
        private const val SHOT_TODAY_GUARDRAIL_LIGHT: String = "p6_today_guardrail_light.png"
        private const val SHOT_RUNS_ABOVE_FOLD_DARK: String = "p6_runs_above_fold_dark.png"
        private const val SHOT_EXERCISE_PICKER_DARK: String = "p6_exercise_picker_dark.png"

        private const val STUDIO_ROUTINE_TITLE: String = "Runner Mobility & Squat"
        private const val STUDIO_ROUTINE_SLUG: String = "runner_mobility_squat"
        private const val CUSTOM_EXERCISE_NAME: String = "Split Stance Calf Raise"
        private const val TITLE_HEAVY_DEADLIFT: String = "Heavy Deadlift Based"
        private const val PRIMARY_RUN_ID: String = "p6-primary-run"

        private const val SEEDED_TEMPLATE_COUNT: Int = 4
        private const val TWO_SLOTS: Int = 2
        private const val SECOND_SET_INDEX: Int = 1
        private const val WEEKLY_GOAL_THREE: Int = 3
        private const val VIEWPORT_HEIGHT_DP: Int = 891
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val AWAIT_TIMEOUT_MILLIS: Long = 6_000L
        private const val AWAIT_POLL_MILLIS: Long = 15L
        private val FIXED_WEDNESDAY_NOW_MILLIS: Long = Instant.parse("2026-11-25T16:00:00Z").toEpochMilli()

        private const val ONE_MINUTE_MILLIS: Long = 60_000L
        private const val TEN_MINUTES_MILLIS: Long = 600_000L
        private const val TWENTY_MINUTES_MILLIS: Long = 1_200_000L
        private const val ONE_HOUR_MILLIS: Long = 3_600_000L
        private const val TWO_HOURS_MILLIS: Long = 7_200_000L
        private const val FOUR_HOURS_MILLIS: Long = 14_400_000L
        private const val TWENTY_FIVE_HOURS_MILLIS: Long = 90_000_000L
        private const val ONE_WEEK_MILLIS: Long = 604_800_000L
        private const val TWO_WEEKS_MILLIS: Long = 1_209_600_000L

        private const val TEN_SAMPLES: Int = 10
        private const val ZONE2_HR_BPM: Int = 135
        private const val STEADY_SPEED_MPS: Double = 2.4
        private const val SHORT_RUN_DISTANCE_METERS: Double = 1_440.0

        private const val FULL_PNG_QUALITY: Int = 100
        private const val PIXEL_GRID_SAMPLES: Int = 16
        private const val MIN_DISTINCT_COLORS: Int = 4
        private const val SINGLE_STEP: Int = 1
        private const val ZERO_INT: Int = 0
        private const val ZERO_LONG: Long = 0L
        private const val NEXT_LIFT_TEMPLATE_INDEX: Int = 1
        private const val RECOVERY_CAP_BPM: Int = 139
        private const val TWENTY_FIVE_HOURS_INT: Int = 25
        private const val FIVE_DAYS_INT: Int = 5
        private const val LARGE_FONT_SCALE: Float = 1.3f
        private const val TEXT_CLIP_EPSILON_PX: Float = 2f
        private val MIN_TOUCH_TARGET_DP = 48.dp
    }
}
