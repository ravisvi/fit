package com.ravi.fit.data.strength

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachHttpTransport
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.OfflineFirstCoachRepository
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.adjustCeilingBpm
import com.ravi.fit.data.settings.adjustFloorBpm
import com.ravi.fit.data.settings.adjustWeeklyGoal
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * End-to-end Room + repository + [StrengthViewModel] unit test suite verifying Phase 5 (`V0-05`)
 * and Phase 6 (`V0-06`): 4 personal templates, live session cloning, RIR 0 autoregulation hints,
 * swaps/reorders, *"Keep Original vs. Update Template"* finish behavior, Health Connect writes,
 * ghost carry-forward, haptics-only countdowns, Program & Template Studio CRUD, template
 * duplication/reordering/archiving/restoring, and collision-safe custom exercise creation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StrengthRepositoryAndViewModelTest {
    private lateinit var database: FitDatabase
    private lateinit var hcGateway: RecordingStrengthGateway
    private lateinit var repository: OfflineFirstStrengthRepository
    private lateinit var viewModelStore: ViewModelStore
    private val createdViewModels: MutableList<StrengthViewModel> = mutableListOf()
    private var nextViewModelKey: Int = 1
    private var nowMillis: Long = START_CLOCK_MILLIS
    private var nextSessionCounter: Int = 1

    /**
     * Initializes an isolated in-memory Room [FitDatabase] and [OfflineFirstStrengthRepository].
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        hcGateway = RecordingStrengthGateway()
        repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = hcGateway,
            clockMillis = { nowMillis },
            sessionIdGenerator = { "strength-session-${nextSessionCounter++}" },
        )
        viewModelStore = ViewModelStore()
        createdViewModels.clear()
        nextViewModelKey = 1
    }

    /**
     * Cancels all tracked [StrengthViewModel] coroutines (Room `Flow` collectors) and drains
     * pending main-looper work before closing the in-memory [FitDatabase].
     */
    @After
    fun tearDown() {
        viewModelStore.clear()
        awaitCondition {
            createdViewModels.all { vm ->
                vm.viewModelScope.coroutineContext[Job]?.isCompleted != false
            }
        }
        createdViewModels.clear()
        database.close()
    }

    /**
     * Verifies `ensureSeeded` populates all 4 personal templates + 8 movement patterns, clones a
     * mutable session, triggers `RIR 0` fatigue hints, writes to Health Connect on Finish, and
     * carries ghost `"Last: ..."` performance into the next session while keeping the master
     * template unchanged when `updateMasterTemplate = false`.
     */
    @Test
    fun templateCloning_rirZeroHint_keepOriginalTemplate_andGhostHistoryCarryForward() = runTest {
        repository.ensureSeeded()
        val templates = repository.templatesFlow.first()
        assertEquals(EXPECTED_FOUR_TEMPLATES, templates.size)

        val sessionId = repository.startSessionFromTemplate("heavy_squat")
        assertNotNull(sessionId)
        val initialSession = repository.activeSessionFlow.first()!!
        val squatSets = initialSession.exerciseGroups.first().sets
        assertEquals(SetType.WARMUP, squatSets[0].setType)
        assertEquals(SetType.TOP, squatSets[1].setType)

        repository.adjustSetWeight(squatSets[1].setId, PLUS_TWENTY_LBS)
        repository.selectSetRir(squatSets[1].setId, ZERO_RIR)
        repository.toggleSetCompleted(squatSets[1].setId)

        val afterTopSet = repository.activeSessionFlow.first()!!
        assertTrue(afterTopSet.exerciseGroups.first().showEarlyRirZeroHint)

        repository.addSetToExercise(sessionId!!, FIRST_GROUP_ORDER)
        assertTrue(repository.activeSessionFlow.first()!!.hasStructuralChanges)

        nowMillis += WORKOUT_DURATION_MILLIS
        val summary = repository.finishSession(sessionId, updateMasterTemplate = false)
        assertNotNull(summary)
        assertEquals(SINGLE_CALL, hcGateway.writeCount)
        assertNull(repository.activeSessionFlow.first())

        val templateUnchanged = repository.templatesFlow.first().first { it.templateId == "heavy_squat" }
        assertEquals(ORIGINAL_SQUAT_TARGET_SETS, templateUnchanged.slots.first().targetSets)

        repository.startSessionFromTemplate("heavy_squat")
        val secondSession = repository.activeSessionFlow.first()!!
        assertEquals("Last: 185 lb × 5 @ RIR 0", secondSession.exerciseGroups.first().ghostLastPerformance)
    }

    /**
     * Verifies mid-workout exercise swap (`⇄`), reorder (`↑`/`↓`), and choosing `"Update Template"`
     * evolves the master `WorkoutTemplate` while leaving unchecked sets non-blocking.
     */
    @Test
    fun swapAndReorder_withUpdateMasterTemplate_evolvesMasterBlueprintCleanly() = runTest {
        repository.ensureSeeded()
        val exercises = repository.exercisesFlow.first()
        val frontSquat = exercises.first { it.movementPattern == MovementPattern.SQUAT && it.exerciseId != "barbell_back_squat" }

        val sessionId = repository.startSessionFromTemplate("heavy_squat")!!
        repository.swapExercise(sessionId, FIRST_GROUP_ORDER, frontSquat)
        repository.moveExercise(sessionId, FIRST_GROUP_ORDER, MOVE_DOWN_DELTA)

        val adaptedSession = repository.activeSessionFlow.first()!!
        assertTrue(adaptedSession.hasStructuralChanges)
        assertEquals(frontSquat.exerciseId, adaptedSession.exerciseGroups[SECOND_GROUP_ORDER].exerciseId)

        nowMillis += WORKOUT_DURATION_MILLIS
        repository.finishSession(sessionId, updateMasterTemplate = true)

        val updatedTemplate = repository.templatesFlow.first().first { it.templateId == "heavy_squat" }
        assertEquals(frontSquat.exerciseId, updatedTemplate.slots[SECOND_GROUP_ORDER].exerciseId)
    }

    /**
     * Verifies [StrengthViewModel] haptics-only countdown timer ticks down and buzzes
     * [HapticCueEmitter] strictly at `0s` without audio focus.
     */
    @Test
    fun strengthViewModel_hapticsOnlyTimer_countsDownAndBuzzesExactlyOnCompletion() = runTest {
        var buzzCount = 0
        val emitter = HapticCueEmitter { buzzCount += 1 }
        val viewModel = createTrackedViewModel(hapticCueEmitter = emitter)

        viewModel.startQuickTimer("45s Work", TWO_SECOND_TEST_TIMER)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(viewModel.uiState.value.restTimer.isRunning)
        assertEquals(TWO_SECOND_TEST_TIMER, viewModel.uiState.value.restTimer.remainingSeconds)

        viewModel.stepTimerDownOneSecond()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, buzzCount)
        assertEquals(ONE_SECOND_LEFT, viewModel.uiState.value.restTimer.remainingSeconds)

        viewModel.stepTimerDownOneSecond()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(viewModel.uiState.value.restTimer.isRunning)
        assertEquals(SINGLE_CALL, buzzCount)
    }

    /**
     * Verifies creating a brand-new routine through [StrengthViewModel]'s Template Studio draft
     * lifecycle persists the routine into `templatesFlow` and clears `studioDraft`.
     */
    @Test
    fun templateStudio_createNewRoutineViaViewModel_persistsInTemplatesFlow() = runTest {
        val viewModel = createSeededViewModel()
        val gobletSquat = viewModel.uiState.value.exercises.first { it.exerciseId == "goblet_squats" }
        val plank = viewModel.uiState.value.exercises.first { it.exerciseId == "plank_reach_outs" }

        viewModel.openNewTemplateStudio()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(viewModel.uiState.value.studioDraft)
        assertFalse(viewModel.uiState.value.studioDraft!!.canSave)

        viewModel.updateStudioTitle(CUSTOM_ROUTINE_TITLE)
        viewModel.updateStudioFocusBadge(CUSTOM_ROUTINE_BADGE)
        viewModel.adjustStudioRestSeconds(THIRTY_SECOND_STEP)
        viewModel.addExerciseToStudioDraft(gobletSquat)
        viewModel.addExerciseToStudioDraft(plank)
        viewModel.adjustStudioSlotSets(FIRST_GROUP_ORDER, ONE_SET_DELTA)
        viewModel.adjustStudioSlotWeight(FIRST_GROUP_ORDER, PLUS_TWENTY_LBS)
        viewModel.toggleStudioSlotWarmup(FIRST_GROUP_ORDER)
        viewModel.toggleStudioSlotTopSet(FIRST_GROUP_ORDER)
        awaitCondition { viewModel.uiState.value.studioDraft?.canSave == true }

        viewModel.saveStudioTemplate()
        awaitCondition {
            viewModel.uiState.value.studioDraft == null &&
                viewModel.uiState.value.templates.size == EXPECTED_FIVE_TEMPLATES
        }

        val saved = repository.templatesFlow.first().first { it.title == CUSTOM_ROUTINE_TITLE }
        assertEquals(CUSTOM_ROUTINE_BADGE, saved.focusBadge)
        assertEquals(STUDIO_REST_150_SECONDS, saved.restSeconds)
        assertEquals(TWO_SLOTS, saved.slots.size)
        assertEquals(ORIGINAL_SQUAT_TARGET_SETS, saved.slots.first().targetSets)
        assertEquals(PLUS_TWENTY_LBS, saved.slots.first().defaultWeightLbs, WEIGHT_DELTA)
        assertTrue(saved.slots.first().includeWarmupSet)
        assertTrue(saved.slots.first().includeTopSet)
    }

    /**
     * Verifies editing an existing routine, duplicating (`"(Copy)"`), reordering (`moveTemplate`),
     * archiving (`archiveTemplate` -> `archivedTemplatesFlow`), and restoring (`restoreTemplate`).
     */
    @Test
    fun templateStudio_editDuplicateReorderArchiveAndRestore_updatesCatalogCleanly() = runTest {
        val viewModel = createSeededViewModel()

        viewModel.openEditTemplateStudio(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        viewModel.updateStudioTitle(EDITED_BENCH_TITLE)
        viewModel.saveStudioTemplate()
        awaitCondition {
            viewModel.uiState.value.studioDraft == null &&
                viewModel.uiState.value.templates.any { it.title == EDITED_BENCH_TITLE }
        }

        viewModel.duplicateTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { viewModel.uiState.value.templates.size == EXPECTED_FIVE_TEMPLATES }
        assertTrue(viewModel.uiState.value.templates.any { it.title == "$EDITED_BENCH_TITLE (Copy)" })

        viewModel.moveTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH, MOVE_DOWN_DELTA)
        awaitCondition {
            viewModel.uiState.value.templates.indexOfFirst {
                it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH
            } == SECOND_GROUP_ORDER
        }

        viewModel.archiveTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition {
            viewModel.uiState.value.archivedTemplates.any {
                it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH
            }
        }
        assertFalse(
            viewModel.uiState.value.templates.any { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH },
        )

        viewModel.restoreTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition {
            viewModel.uiState.value.archivedTemplates.isEmpty() &&
                viewModel.uiState.value.templates.any { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH }
        }
    }

    /**
     * Verifies [StrengthViewModel.createCustomExercise] generates collision-safe slugs, persists
     * entries into `exercisesFlow`, and only appends to an open studio draft when requested.
     */
    @Test
    fun createCustomExercise_generatesCollisionSafeSlugsAndAppearsInExercisesFlow() = runTest {
        val viewModel = createSeededViewModel()
        val initialExerciseCount = viewModel.uiState.value.exercises.size
        viewModel.openNewTemplateStudio()

        createCustomExerciseAndAwait(viewModel, CUSTOM_EXERCISE_NAME, MovementPattern.VERTICAL_PUSH, CUSTOM_EXERCISE_SLUG, appendToDraft = true)
        assertEquals(SINGLE_CALL, viewModel.uiState.value.studioDraft?.slots?.size)

        createCustomExerciseAndAwait(viewModel, CUSTOM_EXERCISE_NAME, MovementPattern.VERTICAL_PUSH, CUSTOM_EXERCISE_COLLISION_SLUG, appendToDraft = false)
        assertEquals(SINGLE_CALL, viewModel.uiState.value.studioDraft?.slots?.size)

        createCustomExerciseAndAwait(viewModel, SEEDED_COLLISION_NAME, MovementPattern.SQUAT, SEEDED_COLLISION_SLUG, appendToDraft = false)

        val persistedExercises = repository.exercisesFlow.first()
        assertEquals(initialExerciseCount + THREE_CUSTOM_EXERCISES, persistedExercises.size)
        assertTrue(persistedExercises.any { it.exerciseId == CUSTOM_EXERCISE_SLUG })
        assertTrue(persistedExercises.any { it.exerciseId == CUSTOM_EXERCISE_COLLISION_SLUG })
        assertTrue(persistedExercises.any { it.exerciseId == SEEDED_COLLISION_SLUG })
    }

    /**
     * B1: Verifies stale/unmatched Coach swaps do not hijack `startWorkout` into a tailored session,
     * while matched swaps launch a tailored session and clear from `coaching_cues` on completion.
     */
    @Test
    fun startWorkout_ignoresUnmatchedSwap_andClearsMatchedSwapAfterCompletion() = runTest {
        val transport = RecordingTestCoachTransport()
        val coachRepo = createCoachRepository(transport)
        val viewModel = createTrackedViewModel(coachRepository = coachRepo)
        awaitCondition { viewModel.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES }

        coachRepo.acceptProposedStrengthSwap(
            ProposedStrengthSwap(
                templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
                fromExerciseId = "nonexistent_exercise",
                toExerciseId = "front_squat",
                reason = "Unmatched stale swap",
                createdAtEpochMillis = nowMillis,
            ),
        )
        assertNotNull(
            database.coachingCueDao().getCue(CoachingCueKeys.strengthSwapKey(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)),
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        awaitCondition { viewModel.uiState.value.activeSession != null }
        val unmatchedSession = viewModel.uiState.value.activeSession!!
        assertFalse(unmatchedSession.isSessionOnlyTailoring)
        assertEquals("barbell_back_squat", unmatchedSession.exerciseGroups.first().exerciseId)
        viewModel.discardActiveWorkout()
        awaitCondition { viewModel.uiState.value.activeSession == null }

        coachRepo.acceptProposedStrengthSwap(
            ProposedStrengthSwap(
                templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
                fromExerciseId = "barbell_back_squat",
                toExerciseId = "front_squat",
                reason = "Swap barbell squat to front squat today",
                createdAtEpochMillis = nowMillis,
            ),
        )
        awaitCondition {
            viewModel.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
                ?.defaultSafePlan?.exerciseDiffs?.any { !it.swappedFromExerciseName.isNullOrBlank() } == true
        }

        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        awaitCondition { viewModel.uiState.value.activeSession != null }
        val swappedSession = viewModel.uiState.value.activeSession!!
        assertTrue(swappedSession.isSessionOnlyTailoring)
        assertEquals("front_squat", swappedSession.exerciseGroups.first().exerciseId)

        nowMillis += WORKOUT_DURATION_MILLIS
        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                viewModel.uiState.value.selectedCoachSessionId != null
        }
        assertNull(
            database.coachingCueDao().getCue(CoachingCueKeys.strengthSwapKey(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)),
        )
    }

    /**
     * Verifies accepted Coach swaps remain active before the 7-day [CoachingCueKeys.BODY_NOTE_TTL_MILLIS]
     * boundary and are deterministically dropped from `continuityByTemplateId` once `nowMillis`
     * reaches or exceeds expiry.
     */
    @Test
    fun acceptedStrengthSwap_expiresDeterministicallyAfterBodyNoteTtl() = runTest {
        val coachRepo = createCoachRepository(RecordingTestCoachTransport())
        coachRepo.acceptProposedStrengthSwap(
            ProposedStrengthSwap(
                templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
                fromExerciseId = "barbell_back_squat",
                toExerciseId = "front_squat",
                reason = "Swap barbell squat to front squat for today",
                createdAtEpochMillis = nowMillis,
            ),
        )

        val activeVm = createTrackedViewModel(coachRepository = coachRepo)
        awaitCondition {
            activeVm.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
                ?.defaultSafePlan?.exerciseDiffs?.any { !it.swappedFromExerciseName.isNullOrBlank() } == true
        }

        nowMillis += CoachingCueKeys.BODY_NOTE_TTL_MILLIS
        val expiredVm = createTrackedViewModel(coachRepository = coachRepo)
        awaitCondition { expiredVm.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES }

        assertNotNull(
            database.coachingCueDao().getCue(CoachingCueKeys.strengthSwapKey(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)),
        )
        val expiredContinuity = expiredVm.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
        assertNotNull(expiredContinuity)
        assertTrue(
            expiredContinuity!!.defaultSafePlan.exerciseDiffs.none { !it.swappedFromExerciseName.isNullOrBlank() },
        )

        expiredVm.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        awaitCondition { expiredVm.uiState.value.activeSession != null }
        val startedSession = expiredVm.uiState.value.activeSession!!
        assertFalse(startedSession.isSessionOnlyTailoring)
        assertEquals("barbell_back_squat", startedSession.exerciseGroups.first().exerciseId)
    }

    /**
     * B2: Verifies `applyTailoredPlanToActiveSession` preserves manually swapped exercises instead of
     * overwriting by slot index, applies explicit Coach swaps onto uncompleted sets with updated
     * exercise metadata, and avoids colliding when duplicate exercises appear in the same workout.
     */
    @Test
    fun applyTailoredPlanToActiveSession_respectsManualSwaps_appliesCoachSwaps_andHandlesDuplicates() = runTest {
        repository.ensureSeeded()
        val exercises = repository.exercisesFlow.first()
        val inclinePress = exercises.first { it.exerciseId == "incline_dumbbell_bench_press" }
        val frontSquat = exercises.first { it.exerciseId == "front_squat" }

        val sessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)!!
        repository.swapExercise(sessionId, FIRST_GROUP_ORDER, inclinePress)
        val beforeTailor = repository.activeSessionFlow.first()!!
        val manualOriginalWeight = beforeTailor.exerciseGroups.first().sets.first().weightLbs

        val mismatchedPlan = TailoredWorkoutPlan(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
            templateTitle = "Heavy Benchpress Based",
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = null,
            contextPillText = "Normal",
            rationale = "Test",
            focusBadge = "Tailored",
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = listOf(
                TailoredExerciseDiff(
                    slotIndex = FIRST_GROUP_ORDER,
                    exerciseId = "barbell_bench_press",
                    exerciseName = "Barbell Bench Press",
                    movementPattern = MovementPattern.HORIZONTAL_PUSH,
                    isAssistedMovement = false,
                    previousTopWeightLbs = null,
                    prescribedSets = listOf(
                        PrescribedSetSpec(1, SetType.TOP, 225.0, 5, false, 2),
                    ),
                    summaryBeforeAfter = "225 lb × 5",
                ),
            ),
        )
        repository.applyTailoredPlanToActiveSession(mismatchedPlan)
        val afterManualGuard = repository.activeSessionFlow.first()!!
        assertEquals("incline_dumbbell_bench_press", afterManualGuard.exerciseGroups.first().exerciseId)
        assertEquals(manualOriginalWeight, afterManualGuard.exerciseGroups.first().sets.first().weightLbs, WEIGHT_DELTA)
        repository.discardSession(sessionId)

        val squatSessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val coachSwapPlan = TailoredWorkoutPlan(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            templateTitle = "Heavy Squat Based",
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = null,
            contextPillText = "Normal",
            rationale = "Coach swap",
            focusBadge = "Tailored",
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = listOf(
                TailoredExerciseDiff(
                    slotIndex = FIRST_GROUP_ORDER,
                    exerciseId = frontSquat.exerciseId,
                    exerciseName = frontSquat.name,
                    movementPattern = frontSquat.movementPattern,
                    isAssistedMovement = false,
                    previousTopWeightLbs = null,
                    prescribedSets = listOf(
                        PrescribedSetSpec(1, SetType.WORKING, 115.0, 6, false, 2),
                    ),
                    summaryBeforeAfter = "115 lb × 6",
                    swappedFromExerciseName = "Barbell Back Squat",
                ),
            ),
        )
        repository.applyTailoredPlanToActiveSession(coachSwapPlan)
        val afterCoachSwap = repository.activeSessionFlow.first()!!
        assertEquals(frontSquat.exerciseId, afterCoachSwap.exerciseGroups.first().exerciseId)
        assertEquals(frontSquat.name, afterCoachSwap.exerciseGroups.first().exerciseName)
        assertEquals(115.0, afterCoachSwap.exerciseGroups.first().sets.first().weightLbs, WEIGHT_DELTA)
        repository.discardSession(squatSessionId)

        val dupSessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val squatDef = exercises.first { it.exerciseId == "barbell_back_squat" }
        repository.addExerciseToSession(dupSessionId, squatDef)
        val dupSession = repository.activeSessionFlow.first()!!
        val duplicateGroupOrder = dupSession.exerciseGroups.last().exerciseOrder
        val dupPlan = TailoredWorkoutPlan(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            templateTitle = "Heavy Squat Based",
            isTimedCircuit = false,
            layoffTier = LayoffTier.NORMAL_1_10D,
            daysSinceSameTemplate = null,
            contextPillText = "Normal",
            rationale = "Duplicate test",
            focusBadge = "Tailored",
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            exerciseDiffs = listOf(
                TailoredExerciseDiff(
                    slotIndex = FIRST_GROUP_ORDER,
                    exerciseId = "barbell_back_squat",
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT,
                    isAssistedMovement = false,
                    previousTopWeightLbs = null,
                    prescribedSets = listOf(PrescribedSetSpec(1, SetType.WORKING, 155.0, 5, false, 2)),
                    summaryBeforeAfter = "155 lb × 5",
                ),
                TailoredExerciseDiff(
                    slotIndex = duplicateGroupOrder,
                    exerciseId = "barbell_back_squat",
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT,
                    isAssistedMovement = false,
                    previousTopWeightLbs = null,
                    prescribedSets = listOf(PrescribedSetSpec(1, SetType.WORKING, 95.0, 10, false, 3)),
                    summaryBeforeAfter = "95 lb × 10",
                ),
            ),
        )
        repository.applyTailoredPlanToActiveSession(dupPlan)
        val afterDup = repository.activeSessionFlow.first()!!
        assertEquals(155.0, afterDup.exerciseGroups.first().sets.first().weightLbs, WEIGHT_DELTA)
        assertEquals(95.0, afterDup.exerciseGroups.last().sets.first().weightLbs, WEIGHT_DELTA)
    }

    /**
     * B4 & B12c: Verifies `openTailorSheet` skips Gemini refinement when no API key is configured,
     * and forwards Settings `coachModel` + `athleteProfileSummary` when an API key is ready.
     */
    @Test
    fun openTailorSheet_gatesOnApiKey_andForwardsSettingsModelAndProfile() = runTest {
        val transport = RecordingTestCoachTransport()
        val unconfiguredVault = InMemoryTestApiKeyVault(null)
        val customProfile = "Marathon Zone 2 builder targeting 45m continuous easy effort."
        val settingsRepo = InMemoryTestSettingsRepository(
            UserSettings(
                coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
                athleteProfileSummary = customProfile,
            ),
        )
        val coachRepo = OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(apiKeyVault = unconfiguredVault, transport = transport),
            clockMillis = { nowMillis },
            coachingCueDao = database.coachingCueDao(),
        )
        val unconfiguredVm = createTrackedViewModel(
            coachRepository = coachRepo,
            settingsRepository = settingsRepo,
            apiKeyVault = unconfiguredVault,
        )
        awaitCondition { unconfiguredVm.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES }

        unconfiguredVm.openTailorSheet(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(unconfiguredVm.uiState.value.tailorSheet.isOpen)
        assertFalse(unconfiguredVm.uiState.value.tailorSheet.isRefiningWithCoach)
        assertEquals(0, transport.callCount)
        unconfiguredVm.closeTailorSheet()

        val configuredVault = InMemoryTestApiKeyVault("test-token-1234")
        val configuredCoachRepo = OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(apiKeyVault = configuredVault, transport = transport),
            clockMillis = { nowMillis },
            coachingCueDao = database.coachingCueDao(),
        )
        val configuredVm = createTrackedViewModel(
            coachRepository = configuredCoachRepo,
            settingsRepository = settingsRepo,
            apiKeyVault = configuredVault,
        )
        awaitCondition { configuredVm.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES }

        configuredVm.openTailorSheet(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { !configuredVm.uiState.value.tailorSheet.isRefiningWithCoach && transport.callCount == SINGLE_CALL }
        assertTrue(transport.lastEndpointUrl.contains(GeminiCoachModel.GEMINI_2_5_FLASH.modelId))
        assertTrue(transport.lastRequestJsonBody.contains(customProfile))
    }

    /**
     * B11: Verifies `nudgeTailorSlotWeight` never accumulates negative drift past the `0.0 lb` floor
     * and preserves the exact clamped delta across readiness chip switches.
     */
    @Test
    fun nudgeTailorSlotWeight_clampsAtZeroWithoutNegativeDrift() = runTest {
        val viewModel = createSeededViewModel()
        viewModel.openTailorSheet(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { viewModel.uiState.value.tailorSheet.isOpen }

        // Slot 2 is Face Pulls (35.0 lb default). Nudge down 16 times (-40.0 requested -> clamped at -35.0).
        val facePullSlotIndex = 2
        repeat(16) {
            viewModel.nudgeTailorSlotWeight(facePullSlotIndex, -2.5)
        }
        awaitCondition {
            viewModel.uiState.value.tailorSheet.activePlan!!.exerciseDiffs[facePullSlotIndex]
                .prescribedSets.first().weightLbs == 0.0
        }

        // Single +2.5 lb nudge must rise immediately to 2.5 lb (no accumulated -5.0 debt).
        viewModel.nudgeTailorSlotWeight(facePullSlotIndex, 2.5)
        awaitCondition {
            viewModel.uiState.value.tailorSheet.activePlan!!.exerciseDiffs[facePullSlotIndex]
                .prescribedSets.first().weightLbs == 2.5
        }

        viewModel.selectTailorLegsReadiness(LegsReadiness.SORE_PROTECT_RUN)
        awaitCondition {
            viewModel.uiState.value.tailorSheet.legsReadiness == LegsReadiness.SORE_PROTECT_RUN
        }
        assertEquals(
            2.5,
            viewModel.uiState.value.tailorSheet.activePlan!!.exerciseDiffs[facePullSlotIndex]
                .prescribedSets.first().weightLbs,
            WEIGHT_DELTA,
        )
    }

    /**
     * B14 & B15: Verifies guided circuit transitions out of `WORK` auto-complete the pending set in
     * Room, and skipping a phase while paused preserves `isPaused = true`.
     */
    @Test
    fun guidedCircuit_autoCompletesWorkSetOnTransition_andPreservesPausedOnSkip() = runTest {
        val viewModel = createSeededViewModel()
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT)
        awaitCondition { viewModel.uiState.value.activeSession != null }
        val stationZeroSetZeroId = viewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().setId

        viewModel.startGuidedCircuit()
        awaitCondition { viewModel.uiState.value.circuitPlayer.isActive }
        val workSeconds = viewModel.uiState.value.circuitPlayer.remainingSeconds
        repeat(workSeconds) {
            viewModel.stepGuidedCircuitDownOneSecond()
        }
        awaitCondition {
            viewModel.uiState.value.circuitPlayer.phase == CircuitPhase.TRANSITION &&
                viewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().isCompleted
        }
        assertEquals(stationZeroSetZeroId, viewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().setId)

        viewModel.togglePauseGuidedCircuit()
        awaitCondition { viewModel.uiState.value.circuitPlayer.isPaused }
        viewModel.skipGuidedCircuitPhase()
        awaitCondition { viewModel.uiState.value.circuitPlayer.phase == CircuitPhase.WORK }
        assertTrue(viewModel.uiState.value.circuitPlayer.isPaused)
    }

    /**
     * B17: Verifies an exercise skipped (0 completed sets) in the newest session for a template
     * falls back to the prior completed session's weight rather than resetting to template defaults.
     */
    @Test
    fun startSessionFromTemplate_skippedExerciseFallsBackToPriorCompletedSession() = runTest {
        repository.ensureSeeded()
        val s1Id = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)!!
        val s1 = repository.activeSessionFlow.first()!!
        val s1FacePullSet = s1.exerciseGroups.last().sets.first()
        repository.setExactWeight(s1FacePullSet.setId, 55.0)
        repository.toggleSetCompleted(s1FacePullSet.setId)
        nowMillis += WORKOUT_DURATION_MILLIS
        repository.finishSession(s1Id, updateMasterTemplate = false)

        // Session 2: complete Bench Press only; skip Face Pulls (0 completed sets).
        val s2Id = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)!!
        val s2 = repository.activeSessionFlow.first()!!
        repository.toggleSetCompleted(s2.exerciseGroups.first().sets.first().setId)
        nowMillis += WORKOUT_DURATION_MILLIS
        repository.finishSession(s2Id, updateMasterTemplate = false)

        // Session 3: Face Pulls must fall back to Session 1's 55.0 lb, not seed 35.0 lb.
        repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)!!
        val s3 = repository.activeSessionFlow.first()!!
        assertEquals(55.0, s3.exerciseGroups.last().sets.first().weightLbs, WEIGHT_DELTA)
    }

    /**
     * B18: Verifies concurrent `startSessionFromTemplate` calls serialize through `sessionStartMutex`
     * and return a single shared `sessionId` without inserting duplicate `ACTIVE` sessions.
     */
    @Test
    fun startSessionFromTemplate_concurrentCallsReturnSingleActiveSession() = runTest {
        repository.ensureSeeded()
        val firstCall = async { repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT) }
        val secondCall = async { repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT) }
        val firstId = firstCall.await()
        val secondId = secondCall.await()
        assertNotNull(firstId)
        assertEquals(firstId, secondId)
    }

    /**
     * B22: Verifies checking off a set or selecting RIR in a timed-circuit session does not
     * auto-start the straight-set rest timer.
     */
    @Test
    fun timedCircuitSetCompletion_doesNotAutoStartRestTimer() = runTest {
        val viewModel = createSeededViewModel()
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT)
        awaitCondition { viewModel.uiState.value.activeSession?.isTimedCircuit == true }

        val firstSetId = viewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().setId
        viewModel.toggleSetCompleted(firstSetId)
        awaitCondition {
            viewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().isCompleted
        }
        assertFalse(viewModel.uiState.value.restTimer.isRunning)

        val secondSetId = viewModel.uiState.value.activeSession!!.exerciseGroups[1].sets.first().setId
        viewModel.selectRir(secondSetId, 2)
        awaitCondition {
            viewModel.uiState.value.activeSession!!.exerciseGroups[1].sets.first().isCompleted
        }
        assertFalse(viewModel.uiState.value.restTimer.isRunning)
    }

    /**
     * B24: Verifies `matchStrengthFocusCue` matches persisted cues keyed by display title
     * (e.g., `"Heavy Squat Based"`) to the canonical `"heavy_squat"` template via normalization.
     */
    @Test
    fun matchStrengthFocusCue_normalizesTitleCasedTemplateId() = runTest {
        val coachRepo = createCoachRepository(RecordingTestCoachTransport())
        val viewModel = createTrackedViewModel(coachRepository = coachRepo)
        awaitCondition { viewModel.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES }

        val cue = NextStrengthFocusCue(
            templateId = "Heavy Squat Based",
            sourceSessionId = "prior-squat-1",
            headline = "Pause bottom reps cleanly",
            loadAdjustmentHint = "Hold 185 lb × 5 @ RIR 2",
            createdAtEpochMillis = nowMillis,
        )
        database.coachingCueDao().upsertCue(
            CoachingCueEntity(
                cueKey = CoachingCueKeys.strengthFocusKey("heavy_squat"),
                category = CoachingCueKeys.CATEGORY_STRENGTH_FOCUS,
                payloadJson = StructuredCoachJsonCodec.encodeNextStrengthFocus(cue),
                sourceWorkoutKey = "strength:prior-squat-1",
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = null,
                isDismissed = false,
            ),
        )
        awaitCondition {
            viewModel.uiState.value.continuityByTemplateId[StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT]
                ?.lastSummaryLine == "Hold 185 lb × 5 @ RIR 2"
        }
    }

    /**
     * Verifies mid-session tailoring does not swap an exercise group that already has completed sets
     * when `diff.swappedFromExerciseName` matches that completed exercise.
     */
    @Test
    fun applyTailoredPlanToActiveSession_blocksSwapWhenExerciseHasCompletedSets() = runTest {
        repository.ensureSeeded()
        val sessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val initial = repository.activeSessionFlow.first()!!
        val squatGroup = initial.exerciseGroups.first()
        repository.toggleSetCompleted(squatGroup.sets.first().setId)

        val templates = repository.templatesFlow.first()
        val squatTemplate = templates.first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val basePlan = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = emptyList(),
            nowEpochMillis = nowMillis,
        )
        val swappedDiff = basePlan.exerciseDiffs.first().copy(
            exerciseId = "leg_press",
            exerciseName = "Leg Press",
            swappedFromExerciseName = squatGroup.exerciseName,
        )
        val planWithSwap = basePlan.copy(
            exerciseDiffs = listOf(swappedDiff) + basePlan.exerciseDiffs.drop(1),
        )

        repository.applyTailoredPlanToActiveSession(planWithSwap)
        val updated = repository.activeSessionFlow.first()!!
        assertEquals(squatGroup.exerciseId, updated.exerciseGroups.first().exerciseId)
        assertEquals(squatGroup.exerciseName, updated.exerciseGroups.first().exerciseName)
    }

    private fun createCoachRepository(transport: CoachHttpTransport): OfflineFirstCoachRepository =
        OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = GeminiCoachClient(
                apiKeyVault = InMemoryTestApiKeyVault("test-token-1234"),
                transport = transport,
            ),
            clockMillis = { nowMillis },
            coachingCueDao = database.coachingCueDao(),
        )

    /**
     * Invokes [StrengthViewModel.createCustomExercise] and awaits persistence of [expectedSlug].
     *
     * @param viewModel Active [StrengthViewModel] under test.
     * @param name Custom exercise display name.
     * @param pattern Target [MovementPattern].
     * @param expectedSlug Expected collision-safe slug in `exercises`.
     * @param appendToDraft Whether the created exercise should append to `studioDraft`.
     */
    private fun createCustomExerciseAndAwait(
        viewModel: StrengthViewModel,
        name: String,
        pattern: MovementPattern,
        expectedSlug: String,
        appendToDraft: Boolean,
    ) {
        viewModel.createCustomExercise(name, pattern, isTimedDefault = false, appendToStudioDraft = appendToDraft)
        awaitCondition { viewModel.uiState.value.exercises.any { it.exerciseId == expectedSlug } }
    }

    /**
     * Constructs [StrengthViewModel] registered in [viewModelStore] so [tearDown] cancels its
     * `viewModelScope` and Room `Flow` collectors before closing [database].
     */
    private fun createTrackedViewModel(
        hapticCueEmitter: HapticCueEmitter = HapticCueEmitter {},
        coachRepository: OfflineFirstCoachRepository? = null,
        settingsRepository: SettingsRepository? = null,
        apiKeyVault: ApiKeyVault? = null,
    ): StrengthViewModel {
        val key = "strength-vm-${nextViewModelKey++}"
        val viewModel = ViewModelProvider(
            viewModelStore,
            viewModelFactory {
                initializer {
                    StrengthViewModel(
                        repository = repository,
                        hapticCueEmitter = hapticCueEmitter,
                        tickDelayMillis = MANUAL_TICK_DISABLED,
                        coachRepository = coachRepository,
                        settingsRepository = settingsRepository,
                        apiKeyVault = apiKeyVault,
                        clockMillis = { nowMillis },
                    )
                }
            },
        )[key, StrengthViewModel::class.java]
        createdViewModels += viewModel
        return viewModel
    }

    /**
     * Constructs [StrengthViewModel] and waits until initial Room seeding completes.
     */
    private fun createSeededViewModel(): StrengthViewModel {
        val viewModel = createTrackedViewModel()
        awaitCondition {
            viewModel.uiState.value.templates.size == EXPECTED_FOUR_TEMPLATES &&
                viewModel.uiState.value.exercises.isNotEmpty()
        }
        return viewModel
    }

    /**
     * Pumps the Robolectric main looper until [predicate] returns `true` or times out.
     *
     * @param predicate Condition checked after each looper idle cycle.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MILLIS
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(AWAIT_POLL_MILLIS)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for async Room/ViewModel state update.", predicate())
    }

    /**
     * Deterministic test constants for [StrengthRepositoryAndViewModelTest].
     */
    companion object {
        private const val START_CLOCK_MILLIS: Long = 1_795_700_000_000L
        private const val WORKOUT_DURATION_MILLIS: Long = 2_400_000L
        private const val EXPECTED_FOUR_TEMPLATES: Int = 4
        private const val EXPECTED_FIVE_TEMPLATES: Int = 5
        private const val ORIGINAL_SQUAT_TARGET_SETS: Int = 4
        private const val FIRST_GROUP_ORDER: Int = 0
        private const val SECOND_GROUP_ORDER: Int = 1
        private const val MOVE_DOWN_DELTA: Int = 1
        private const val ONE_SET_DELTA: Int = 1
        private const val THIRTY_SECOND_STEP: Int = 30
        private const val STUDIO_REST_150_SECONDS: Int = 150
        private const val TWO_SLOTS: Int = 2
        private const val PLUS_TWENTY_LBS: Double = 20.0
        private const val WEIGHT_DELTA: Double = 0.01
        private const val ZERO_RIR: Int = 0
        private const val SINGLE_CALL: Int = 1
        private const val THREE_CUSTOM_EXERCISES: Int = 3
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val TWO_SECOND_TEST_TIMER: Int = 2
        private const val ONE_SECOND_LEFT: Int = 1
        private const val AWAIT_TIMEOUT_MILLIS: Long = 5_000L
        private const val AWAIT_POLL_MILLIS: Long = 15L
        private const val CUSTOM_ROUTINE_TITLE: String = "Zone 2 Runner Strength"
        private const val CUSTOM_ROUTINE_BADGE: String = "Squat + Core"
        private const val EDITED_BENCH_TITLE: String = "Heavy Bench v2"
        private const val CUSTOM_EXERCISE_NAME: String = "Landmine Press"
        private const val CUSTOM_EXERCISE_SLUG: String = "landmine_press"
        private const val CUSTOM_EXERCISE_COLLISION_SLUG: String = "landmine_press_2"
        private const val SEEDED_COLLISION_NAME: String = "Front Squat"
        private const val SEEDED_COLLISION_SLUG: String = "front_squat_2"
    }
}

/**
 * In-memory [HealthConnectStrengthGateway] recording completed strength workout writes.
 */
private class RecordingStrengthGateway : HealthConnectStrengthGateway {
    /** Total Health Connect strength sessions written. */
    var writeCount: Int = 0

    /**
     * Records the write and returns a deterministic Health Connect record ID.
     *
     * @param clientRecordId Local workout session ID.
     * @param title Routine title.
     * @param startTimeEpochMillis Start UTC epoch milliseconds.
     * @param endTimeEpochMillis End UTC epoch milliseconds.
     * @param notes Workout summary notes.
     */
    override suspend fun writeCompletedStrengthSession(
        clientRecordId: String,
        title: String,
        startTimeEpochMillis: Long,
        endTimeEpochMillis: Long,
        notes: String,
    ): String {
        writeCount += 1
        return "hc-$clientRecordId"
    }
}

/**
 * In-memory [SettingsRepository] for deterministic ViewModel tailoring unit tests.
 *
 * @param initialSettings Initial [UserSettings] snapshot.
 */
private class InMemoryTestSettingsRepository(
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
private class InMemoryTestApiKeyVault(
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
 * Recording [CoachHttpTransport] capturing outbound endpoint URLs and JSON payloads.
 */
private class RecordingTestCoachTransport : CoachHttpTransport {
    var callCount: Int = 0
    var lastEndpointUrl: String = ""
    var lastRequestJsonBody: String = ""

    override suspend fun postGenerateContent(
        endpointUrl: String,
        apiKey: String,
        requestJsonBody: String,
    ): Pair<Int, String> {
        callCount += 1
        lastEndpointUrl = endpointUrl
        lastRequestJsonBody = requestJsonBody
        val part = JSONObject().put("text", "{}")
        val content = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
        val candidate = JSONObject().put("content", content)
        val body = JSONObject().put("candidates", JSONArray().put(candidate)).toString()
        return HTTP_OK to body
    }

    companion object {
        private const val HTTP_OK: Int = 200
    }
}
