package com.ravi.fit.ui.strength

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.ui.theme.FitTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Regression suite for Issue #49 covering intra-exercise set weight prefilling across set
 * completion (`Done` and 1-tap `RIR`), `+ Add Set`, mid-workout `⇄ Swap`, and deterministic
 * flushing of open `InlineExactSetEditorRow` drafts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SetWeightPrefillRegressionTest {

    /** Compose UI rule hosting [ActiveStrengthWorkoutCard] against Room and [StrengthViewModel]. */
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: FitDatabase
    private lateinit var repository: OfflineFirstStrengthRepository
    private lateinit var viewModelStore: ViewModelStore
    private var nowMillis: Long = INITIAL_CLOCK_MILLIS
    private var nextSessionCounter: Int = 1

    /**
     * Initializes an isolated in-memory Room database and [OfflineFirstStrengthRepository].
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = NoOpStrengthHcGateway(),
            clockMillis = { nowMillis },
            sessionIdGenerator = { "prefill-session-${nextSessionCounter++}" },
        )
        viewModelStore = ViewModelStore()
        nowMillis = INITIAL_CLOCK_MILLIS
        nextSessionCounter = 1
    }

    /**
     * Releases ViewModels and closes the in-memory [FitDatabase] after each test.
     */
    @After
    fun tearDown() {
        viewModelStore.clear()
        drainMainLooper()
        database.close()
    }

    /**
     * Verifies completing `Set 1` at a non-zero load prefills downstream `0 lb` sets on both
     * `Done` (`toggleSetCompleted`) and 1-tap `RIR` (`completeSetWithRir`), while leaving pure
     * bodyweight `0 lb` sets untouched.
     */
    @Test
    fun completingZeroWeightSet_viaDoneAndOneTapRir_prefillsDownstream_andKeepsBodyweightZero() = runBlocking {
        repository.ensureSeeded()
        val sessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val inclineBench = repository.exercisesFlow.first().first { it.exerciseId == INCLINE_DB_BENCH_ID }
        repository.addExerciseToSession(sessionId, inclineBench)

        val initialSession = repository.activeSessionFlow.first()!!
        val pullUpSets = initialSession.exerciseGroups[SECOND_GROUP_ORDER].sets
        assertEquals(ZERO_WEIGHT_LBS, pullUpSets[FIRST_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(ZERO_WEIGHT_LBS, pullUpSets[SECOND_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(ZERO_WEIGHT_LBS, pullUpSets[THIRD_INDEX].weightLbs, WEIGHT_DELTA)

        repository.setExactWeight(pullUpSets[FIRST_INDEX].setId, ASSIST_LOAD_LBS)
        assertTrue(repository.toggleSetCompleted(pullUpSets[FIRST_INDEX].setId))

        val afterDone = repository.activeSessionFlow.first()!!.exerciseGroups[SECOND_GROUP_ORDER].sets
        assertEquals(ASSIST_LOAD_LBS, afterDone[SECOND_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(ASSIST_LOAD_LBS, afterDone[THIRD_INDEX].weightLbs, WEIGHT_DELTA)
        assertFalse(afterDone[SECOND_INDEX].isCompleted)

        val addedGroupIndex = initialSession.exerciseGroups.lastIndex
        val addedSets = initialSession.exerciseGroups[addedGroupIndex].sets
        repository.setExactWeight(addedSets[FIRST_INDEX].setId, DUMBBELL_LOAD_LBS)
        assertTrue(repository.completeSetWithRir(addedSets[FIRST_INDEX].setId, DEFAULT_TEST_RIR))

        val afterRir = repository.activeSessionFlow.first()!!.exerciseGroups[addedGroupIndex].sets
        assertEquals(DUMBBELL_LOAD_LBS, afterRir[SECOND_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(DUMBBELL_LOAD_LBS, afterRir[THIRD_INDEX].weightLbs, WEIGHT_DELTA)

        repository.finishSession(sessionId, updateMasterTemplate = false)
        val benchSessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)!!
        val dipsSets = repository.activeSessionFlow.first()!!.exerciseGroups[DIPS_GROUP_ORDER].sets
        assertTrue(repository.toggleSetCompleted(dipsSets[FIRST_INDEX].setId))

        val afterBodyweightDone = repository.activeSessionFlow.first()!!.exerciseGroups[DIPS_GROUP_ORDER].sets
        assertEquals(ZERO_WEIGHT_LBS, afterBodyweightDone[SECOND_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(ZERO_WEIGHT_LBS, afterBodyweightDone[THIRD_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(benchSessionId, repository.activeSessionFlow.first()!!.sessionId)
    }

    /**
     * Verifies adjusting a `WORKING` set's load propagates forward to uncompleted `WORKING` sets
     * without overwriting already-completed sets or clobbering `WARMUP -> TOP -> WORKING` steps.
     */
    @Test
    fun completingAdjustedWorkingSet_updatesSameTypeDownstream_withoutClobberingWarmupTopOrCompleted() = runBlocking {
        repository.ensureSeeded()
        val sessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val squatSets = repository.activeSessionFlow.first()!!.exerciseGroups[FIRST_GROUP_ORDER].sets
        val warmupSet = squatSets.first { it.setType == SetType.WARMUP }
        val topSet = squatSets.first { it.setType == SetType.TOP }
        val workingSetOne = squatSets.filter { it.setType == SetType.WORKING }[FIRST_INDEX]
        val workingSetTwo = squatSets.filter { it.setType == SetType.WORKING }[SECOND_INDEX]

        val initialTopWeight = topSet.weightLbs
        val initialWorkingWeight = workingSetOne.weightLbs

        assertTrue(repository.toggleSetCompleted(warmupSet.setId))
        repository.setExactWeight(topSet.setId, BUMPED_TOP_LOAD_LBS)
        assertTrue(repository.completeSetWithRir(topSet.setId, ONE_RIR))

        val afterTop = repository.activeSessionFlow.first()!!.exerciseGroups[FIRST_GROUP_ORDER].sets
        assertEquals(initialWorkingWeight, afterTop.first { it.setId == workingSetOne.setId }.weightLbs, WEIGHT_DELTA)
        assertEquals(initialWorkingWeight, afterTop.first { it.setId == workingSetTwo.setId }.weightLbs, WEIGHT_DELTA)
        assertTrue(initialTopWeight < BUMPED_TOP_LOAD_LBS)

        repository.setExactWeight(workingSetOne.setId, ADJUSTED_BACKOFF_LOAD_LBS)
        assertTrue(repository.toggleSetCompleted(workingSetOne.setId))

        val afterWorkingOne = repository.activeSessionFlow.first()!!.exerciseGroups[FIRST_GROUP_ORDER].sets
        assertEquals(ADJUSTED_BACKOFF_LOAD_LBS, afterWorkingOne.first { it.setId == workingSetTwo.setId }.weightLbs, WEIGHT_DELTA)
        assertEquals(BUMPED_TOP_LOAD_LBS, afterWorkingOne.first { it.setId == topSet.setId }.weightLbs, WEIGHT_DELTA)

        val facePullSets = repository.activeSessionFlow.first()!!.exerciseGroups[THIRD_GROUP_ORDER].sets
        assertTrue(repository.toggleSetCompleted(facePullSets[FIRST_INDEX].setId))
        val firstCompletedWeight = facePullSets[FIRST_INDEX].weightLbs
        repository.setExactWeight(facePullSets[SECOND_INDEX].setId, BUMPED_ACCESSORY_LOAD_LBS)
        assertTrue(repository.toggleSetCompleted(facePullSets[SECOND_INDEX].setId))

        val afterFacePulls = repository.activeSessionFlow.first()!!.exerciseGroups[THIRD_GROUP_ORDER].sets
        assertEquals(firstCompletedWeight, afterFacePulls[FIRST_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(BUMPED_ACCESSORY_LOAD_LBS, afterFacePulls[THIRD_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(sessionId, repository.activeSessionFlow.first()!!.sessionId)
    }

    /**
     * Verifies `+ Add Set` inherits the latest non-zero weight when the trailing set sits at `0 lb`,
     * and `⇄ Swap` prefills uncompleted sets from ghost history while clearing incompatible prior loads.
     */
    @Test
    fun addSet_inheritsLatestNonZeroWeight_andSwapPrefillsFromGhostHistory() = runBlocking {
        repository.ensureSeeded()
        val exercises = repository.exercisesFlow.first()
        val singleArmPulldown = exercises.first { it.exerciseId == SINGLE_ARM_PULLDOWN_ID }
        val frontSquat = exercises.first { it.exerciseId == FRONT_SQUAT_ID }

        val seedHistorySessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        repository.swapExercise(seedHistorySessionId, SECOND_GROUP_ORDER, singleArmPulldown)
        val ghostSourceSet = repository.activeSessionFlow.first()!!.exerciseGroups[SECOND_GROUP_ORDER].sets.first()
        repository.setExactWeight(ghostSourceSet.setId, GHOST_PULLDOWN_LOAD_LBS)
        repository.completeSetWithRir(ghostSourceSet.setId, DEFAULT_TEST_RIR)
        nowMillis += WORKOUT_DURATION_MILLIS
        repository.finishSession(seedHistorySessionId, updateMasterTemplate = false)

        val activeSessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)!!
        val pullUpSets = repository.activeSessionFlow.first()!!.exerciseGroups[SECOND_GROUP_ORDER].sets
        repository.setExactWeight(pullUpSets[FIRST_INDEX].setId, ASSIST_LOAD_LBS)
        repository.toggleSetCompleted(pullUpSets[FIRST_INDEX].setId)
        repository.setExactWeight(pullUpSets[THIRD_INDEX].setId, ZERO_WEIGHT_LBS)
        repository.addSetToExercise(activeSessionId, SECOND_GROUP_ORDER)

        val afterAddSet = repository.activeSessionFlow.first()!!.exerciseGroups[SECOND_GROUP_ORDER].sets
        assertEquals(FOUR_SETS, afterAddSet.size)
        assertEquals(ASSIST_LOAD_LBS, afterAddSet.last().weightLbs, WEIGHT_DELTA)

        val squatSets = repository.activeSessionFlow.first()!!.exerciseGroups[FIRST_GROUP_ORDER].sets
        val completedSquatWarmupId = squatSets[FIRST_INDEX].setId
        val completedWarmupWeight = squatSets[FIRST_INDEX].weightLbs
        repository.toggleSetCompleted(completedSquatWarmupId)
        repository.swapExercise(activeSessionId, FIRST_GROUP_ORDER, frontSquat)

        val afterFrontSquatSwap = repository.activeSessionFlow.first()!!.exerciseGroups[FIRST_GROUP_ORDER].sets
        assertEquals(completedWarmupWeight, afterFrontSquatSwap[FIRST_INDEX].weightLbs, WEIGHT_DELTA)
        assertTrue(afterFrontSquatSwap[FIRST_INDEX].isCompleted)
        assertEquals(ZERO_WEIGHT_LBS, afterFrontSquatSwap[SECOND_INDEX].weightLbs, WEIGHT_DELTA)

        repository.swapExercise(activeSessionId, SECOND_GROUP_ORDER, singleArmPulldown)
        val afterGhostSwap = repository.activeSessionFlow.first()!!.exerciseGroups[SECOND_GROUP_ORDER]
        assertEquals("Last: 55 lb × 8 @ RIR 2", afterGhostSwap.ghostLastPerformance)
        assertEquals(ASSIST_LOAD_LBS, afterGhostSwap.sets[FIRST_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(GHOST_PULLDOWN_LOAD_LBS, afterGhostSwap.sets[SECOND_INDEX].weightLbs, WEIGHT_DELTA)
        assertEquals(GHOST_PULLDOWN_LOAD_LBS, afterGhostSwap.sets[THIRD_INDEX].weightLbs, WEIGHT_DELTA)
    }

    /**
     * Verifies in Compose UI that typing a weight inside `InlineExactSetEditorRow` and immediately
     * tapping `Done`, 1-tap `RIR`, or `+ Add Set` (without tapping `Apply`) commits the typed load
     * sequentially in Room, closes the inline editor, and prefills downstream/appended sets.
     */
    @Test
    fun inlineKeypadDraft_flushesSequentiallyOnDoneRirAndAddSet_andPrefillsNextSets() {
        runBlocking { repository.ensureSeeded() }
        val viewModel = StrengthViewModel(
            repository = repository,
            hapticCueEmitter = HapticCueEmitter {},
            tickDelayMillis = MANUAL_TICK_DISABLED,
            clockMillis = { nowMillis },
        )
        mountActiveWorkoutCard(viewModel)

        runBlocking { repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT) }
        awaitCondition {
            viewModel.uiState.value.activeSession?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT
        }

        val pullUpSets = viewModel.uiState.value.activeSession!!.exerciseGroups[SECOND_GROUP_ORDER].sets
        val pullUpSetOneId = pullUpSets[FIRST_INDEX].setId
        val pullUpSetTwoId = pullUpSets[SECOND_INDEX].setId
        val pullUpSetThreeId = pullUpSets[THIRD_INDEX].setId

        composeRule.onNodeWithTag("weight_cell_$pullUpSetOneId").performScrollTo().performClick()
        composeRule.onNodeWithTag("inline_set_editor_$pullUpSetOneId").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weight_input_$pullUpSetOneId").performScrollTo().performTextReplacement(TYPED_ASSIST_LOAD)
        composeRule.onNodeWithTag("complete_set_$pullUpSetOneId").performScrollTo().performClick()

        awaitCondition {
            val updated = viewModel.uiState.value.activeSession?.exerciseGroups
                ?.getOrNull(SECOND_GROUP_ORDER)?.sets
            updated != null &&
                updated.first { it.setId == pullUpSetOneId }.isCompleted &&
                updated.first { it.setId == pullUpSetOneId }.weightLbs == ASSIST_LOAD_LBS &&
                updated.first { it.setId == pullUpSetTwoId }.weightLbs == ASSIST_LOAD_LBS &&
                updated.first { it.setId == pullUpSetThreeId }.weightLbs == ASSIST_LOAD_LBS
        }
        composeRule.onNodeWithTag("inline_set_editor_$pullUpSetOneId").assertDoesNotExist()

        composeRule.onNodeWithTag("weight_cell_$pullUpSetThreeId").performScrollTo().performClick()
        composeRule.onNodeWithTag("weight_input_$pullUpSetThreeId").performScrollTo().performTextReplacement(TYPED_BUMPED_LOAD)
        composeRule.onNodeWithTag("add_set_$SECOND_GROUP_ORDER").performScrollTo().performClick()

        awaitCondition {
            val updated = viewModel.uiState.value.activeSession?.exerciseGroups
                ?.getOrNull(SECOND_GROUP_ORDER)?.sets
            updated != null &&
                updated.size == FOUR_SETS &&
                updated.first { it.setId == pullUpSetThreeId }.weightLbs == BUMPED_ASSIST_LOAD_LBS &&
                updated.last().weightLbs == BUMPED_ASSIST_LOAD_LBS
        }
        composeRule.onNodeWithTag("inline_set_editor_$pullUpSetThreeId").assertDoesNotExist()

        runBlocking {
            val currentId = viewModel.uiState.value.activeSession!!.sessionId
            repository.finishSession(currentId, updateMasterTemplate = false)
            repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        }
        awaitCondition {
            viewModel.uiState.value.activeSession?.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH
        }

        val dipsSets = viewModel.uiState.value.activeSession!!.exerciseGroups[DIPS_GROUP_ORDER].sets
        val dipsSetOneId = dipsSets[FIRST_INDEX].setId
        val dipsSetTwoId = dipsSets[SECOND_INDEX].setId

        composeRule.onNodeWithTag("add_load_toggle_$dipsSetOneId").performScrollTo().performClick()
        composeRule.onNodeWithTag("weight_cell_$dipsSetOneId").performScrollTo().performClick()
        composeRule.onNodeWithTag("weight_input_$dipsSetOneId").performScrollTo().performTextReplacement(TYPED_DIPS_LOAD)
        composeRule.onNodeWithTag("rir_${dipsSetOneId}_$DEFAULT_TEST_RIR").performScrollTo().performClick()

        awaitCondition {
            val updated = viewModel.uiState.value.activeSession?.exerciseGroups
                ?.getOrNull(DIPS_GROUP_ORDER)?.sets
            updated != null &&
                updated.first { it.setId == dipsSetOneId }.isCompleted &&
                updated.first { it.setId == dipsSetOneId }.rir == DEFAULT_TEST_RIR &&
                updated.first { it.setId == dipsSetOneId }.weightLbs == DIPS_LOAD_LBS &&
                updated.first { it.setId == dipsSetTwoId }.weightLbs == DIPS_LOAD_LBS
        }
        composeRule.onNodeWithTag("inline_set_editor_$dipsSetOneId").assertDoesNotExist()
        composeRule.onNodeWithTag("weight_cell_$dipsSetTwoId").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(DIPS_LOAD_LABEL).fetchSemanticsNodes().isNotEmpty())
    }

    /**
     * Mounts [ActiveStrengthWorkoutCard] inside [FitTheme] wired to [viewModel] with the exact
     * draft-flushing callbacks used in `FitAppShell`.
     *
     * @param viewModel [StrengthViewModel] driving active session state and Room mutations.
     */
    private fun mountActiveWorkoutCard(viewModel: StrengthViewModel) {
        val callbacks = StrengthLoggerCallbacks(
            onAdjustWeight = viewModel::adjustWeight,
            onAdjustRepsOrSeconds = viewModel::adjustRepsOrSeconds,
            onSetExactWeight = viewModel::setExactWeight,
            onSetExactRepsOrSeconds = viewModel::setExactRepsOrSeconds,
            onSelectRir = viewModel::selectRir,
            onSelectRirWithDraft = viewModel::selectRir,
            onCycleSetType = viewModel::cycleSetType,
            onToggleSetCompleted = viewModel::toggleSetCompleted,
            onToggleSetCompletedWithDraft = viewModel::toggleSetCompleted,
            onAddSet = viewModel::addSet,
            onAddSetWithDraft = viewModel::addSet,
            onRemoveSet = viewModel::removeSet,
            onSwapExercise = viewModel::swapExercise,
        )
        composeRule.setContent {
            FitTheme {
                val uiState by viewModel.uiState.collectAsState()
                val activeSession: ActiveWorkoutSession? = uiState.activeSession
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (activeSession != null) {
                        ActiveStrengthWorkoutCard(
                            session = activeSession,
                            restTimer = uiState.restTimer,
                            availableExercises = uiState.exercises,
                            callbacks = callbacks,
                        )
                    }
                }
            }
        }
    }

    /**
     * Advances Compose clocks and drains main looper until [predicate] holds or timeout expires.
     *
     * @param predicate Condition checked repeatedly after each looper/Compose settle pass.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + ASYNC_TIMEOUT_MILLIS
        while (!predicate()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for async Room/Compose state condition.")
            }
            drainMainLooper()
            composeRule.waitForIdle()
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        drainMainLooper()
        composeRule.waitForIdle()
    }

    /**
     * Drains pending tasks on Android's main [Looper].
     */
    private fun drainMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Minimal no-op [HealthConnectStrengthGateway] used for repository unit and UI tests.
     */
    private class NoOpStrengthHcGateway : HealthConnectStrengthGateway {
        /** Always succeeds without touching system Health Connect APIs. */
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String? = "hc-noop-id"
    }

    /**
     * Deterministic test constants for Issue #49 weight prefill regression scenarios.
     */
    companion object {
        private const val INITIAL_CLOCK_MILLIS: Long = 1_796_000_000_000L
        private const val WORKOUT_DURATION_MILLIS: Long = 2_400_000L
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val ASYNC_TIMEOUT_MILLIS: Long = 6_000L
        private const val POLL_INTERVAL_MILLIS: Long = 20L
        private const val WEIGHT_DELTA: Double = 0.01

        private const val FIRST_GROUP_ORDER: Int = 0
        private const val SECOND_GROUP_ORDER: Int = 1
        private const val THIRD_GROUP_ORDER: Int = 2
        private const val DIPS_GROUP_ORDER: Int = 3
        private const val FIRST_INDEX: Int = 0
        private const val SECOND_INDEX: Int = 1
        private const val THIRD_INDEX: Int = 2
        private const val FOUR_SETS: Int = 4

        private const val ZERO_WEIGHT_LBS: Double = 0.0
        private const val ASSIST_LOAD_LBS: Double = 45.0
        private const val BUMPED_ASSIST_LOAD_LBS: Double = 60.0
        private const val DUMBBELL_LOAD_LBS: Double = 50.0
        private const val DIPS_LOAD_LBS: Double = 25.0
        private const val BUMPED_TOP_LOAD_LBS: Double = 190.0
        private const val ADJUSTED_BACKOFF_LOAD_LBS: Double = 170.0
        private const val BUMPED_ACCESSORY_LOAD_LBS: Double = 42.5
        private const val GHOST_PULLDOWN_LOAD_LBS: Double = 55.0

        private const val TYPED_ASSIST_LOAD: String = "45"
        private const val TYPED_BUMPED_LOAD: String = "60"
        private const val TYPED_DIPS_LOAD: String = "25"
        private const val DIPS_LOAD_LABEL: String = "25 lb"

        private const val ONE_RIR: Int = 1
        private const val DEFAULT_TEST_RIR: Int = 2

        private const val INCLINE_DB_BENCH_ID: String = "incline_dumbbell_bench_press"
        private const val SINGLE_ARM_PULLDOWN_ID: String = "single_arm_lat_pulldowns"
        private const val FRONT_SQUAT_ID: String = "front_squat"
    }
}
