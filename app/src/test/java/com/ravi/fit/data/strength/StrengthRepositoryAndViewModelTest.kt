package com.ravi.fit.data.strength

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
    }

    /**
     * Closes the in-memory [FitDatabase] after each test.
     */
    @After
    fun tearDown() {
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
        val viewModel = StrengthViewModel(repository, emitter, tickDelayMillis = MANUAL_TICK_DISABLED)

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
     * Constructs [StrengthViewModel] and waits until initial Room seeding completes.
     */
    private fun createSeededViewModel(): StrengthViewModel {
        val viewModel = StrengthViewModel(
            repository = repository,
            hapticCueEmitter = HapticCueEmitter {},
            tickDelayMillis = MANUAL_TICK_DISABLED,
        )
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
