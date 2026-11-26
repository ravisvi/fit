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
 * End-to-end Room + repository + [StrengthViewModel] unit test suite verifying Phase 5 (`V0-05`):
 * 4 personal templates, live session cloning, RIR 0 autoregulation hints, swaps/reorders,
 * *"Keep Original vs. Update Template"* finish behavior, Health Connect strength writes, ghost
 * history carry-forward, and haptics-only countdown buzzes.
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
     * evolves the master [WorkoutTemplate] while leaving unchecked sets non-blocking.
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
     * Deterministic test constants for [StrengthRepositoryAndViewModelTest].
     */
    companion object {
        private const val START_CLOCK_MILLIS: Long = 1_795_700_000_000L
        private const val WORKOUT_DURATION_MILLIS: Long = 2_400_000L
        private const val EXPECTED_FOUR_TEMPLATES: Int = 4
        private const val ORIGINAL_SQUAT_TARGET_SETS: Int = 4
        private const val FIRST_GROUP_ORDER: Int = 0
        private const val SECOND_GROUP_ORDER: Int = 1
        private const val MOVE_DOWN_DELTA: Int = 1
        private const val PLUS_TWENTY_LBS: Double = 20.0
        private const val ZERO_RIR: Int = 0
        private const val SINGLE_CALL: Int = 1
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val TWO_SECOND_TEST_TIMER: Int = 2
        private const val ONE_SECOND_LEFT: Int = 1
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
