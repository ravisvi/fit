package com.ravi.fit.domain.strength

import android.content.Context
import androidx.compose.ui.text.font.FontWeight
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.ui.coach.CoachMarkdownFormatter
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
import org.robolectric.annotation.Config

/**
 * Unit test suite verifying Phase 7 (`V0-07`) domain, repository, circuit state machine, and
 * coach markdown formatting invariants:
 * - Warm-up `1RM` suppression (`SetType.WARMUP` -> `null`, `TOP` / `WORKING` -> valid Epley 1RM).
 * - Exact decimal weight (`2.5 lb` micro-loading) & rep/second persistence in Room.
 * - Full [CircuitPlayerReducer] timed-circuit lifecycle (`WORK -> TRANSITION -> WORK -> ROUND_REST -> COMPLETED`).
 * - [CoachMarkdownFormatter] stripping raw `**` tokens, bolding spans, and normalizing bullets to `• `.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase7StrengthAndCoachUnitTest {
    private lateinit var database: FitDatabase
    private lateinit var repository: OfflineFirstStrengthRepository

    /**
     * Initializes an isolated in-memory Room [FitDatabase] and [OfflineFirstStrengthRepository].
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = NoOpStrengthGateway(),
            clockMillis = { INITIAL_EPOCH_MILLIS },
            sessionIdGenerator = { "phase7-session-1" },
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
     * Verifies [StrengthMetrics.computeEpleyOneRepMaxLbs] suppresses 1RM estimates on
     * [SetType.WARMUP] sets while computing accurate Epley estimates for [SetType.TOP] and
     * [SetType.WORKING] sets.
     */
    @Test
    fun computeEpleyOneRepMaxLbs_suppressesWarmups_andComputesForTopAndWorkingSets() {
        assertNull(
            StrengthMetrics.computeEpleyOneRepMaxLbs(
                weightLbs = TOP_LOAD_LBS,
                repsOrSeconds = FIVE_REPS,
                isTimedSet = false,
                setType = SetType.WARMUP,
            ),
        )

        val topOneRm = StrengthMetrics.computeEpleyOneRepMaxLbs(
            weightLbs = MICRO_LOAD_LBS,
            repsOrSeconds = FIVE_REPS,
            isTimedSet = false,
            setType = SetType.TOP,
        )
        assertNotNull(topOneRm)
        assertEquals(EXPECTED_187_5_X_5_ONE_RM, topOneRm ?: 0.0, FLOAT_DELTA)

        val workingOneRm = StrengthMetrics.computeEpleyOneRepMaxLbs(
            weightLbs = TOP_LOAD_LBS,
            repsOrSeconds = FIVE_REPS,
            isTimedSet = false,
            setType = SetType.WORKING,
        )
        assertNotNull(workingOneRm)
        assertEquals(EXPECTED_180_X_5_ONE_RM, workingOneRm ?: 0.0, FLOAT_DELTA)
    }

    /**
     * Verifies [OfflineFirstStrengthRepository.setExactWeight] (`187.5 lb` micro-loading) and
     * [OfflineFirstStrengthRepository.setExactRepsOrSeconds] (`12`) persist in Room, and that
     * warm-up sets inside an active session keep `estimatedOneRepMaxLbs == null`.
     */
    @Test
    fun repositoryExactWeightAndReps_persistMicroLoad_andSuppressWarmupOneRm() = runTest {
        repository.ensureSeeded()
        val sessionId = repository.startSessionFromTemplate(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        assertNotNull(sessionId)

        val initialSession = repository.activeSessionFlow.first()!!
        val squatSets = initialSession.exerciseGroups.first().sets
        val warmupSet = squatSets.first { it.setType == SetType.WARMUP }
        val topSet = squatSets.first { it.setType == SetType.TOP }

        assertNull(warmupSet.estimatedOneRepMaxLbs)
        assertNotNull(topSet.estimatedOneRepMaxLbs)

        repository.setExactWeight(topSet.setId, MICRO_LOAD_LBS)
        repository.setExactRepsOrSeconds(topSet.setId, TWELVE_REPS)

        val updatedSession = repository.activeSessionFlow.first()!!
        val updatedSquatSets = updatedSession.exerciseGroups.first().sets
        val updatedWarmup = updatedSquatSets.first { it.setId == warmupSet.setId }
        val updatedTop = updatedSquatSets.first { it.setId == topSet.setId }

        assertNull(updatedWarmup.estimatedOneRepMaxLbs)
        assertEquals(MICRO_LOAD_LBS, updatedTop.weightLbs, FLOAT_DELTA)
        assertEquals(TWELVE_REPS, updatedTop.repsOrSeconds)
        assertEquals(EXPECTED_187_5_X_12_ONE_RM, updatedTop.estimatedOneRepMaxLbs ?: 0.0, FLOAT_DELTA)
    }

    /**
     * Verifies the complete [CircuitPlayerReducer] state-machine lifecycle across rounds,
     * transitions, pauses, time extensions, forced phase skips, completion, and stop reset.
     */
    @Test
    fun circuitPlayerReducer_runsFullMultiRoundLifecycleWithPauseAddAdvanceAndStop() {
        val session = buildTwoRoundCircuitSession()

        var state = CircuitPlayerReducer.start(session)
        assertTrue(state.isActive)
        assertFalse(state.isPaused)
        assertEquals(CircuitPhase.WORK, state.phase)
        assertEquals(ROUND_ONE, state.currentRound)
        assertEquals(STATION_ZERO_INDEX, state.currentStationIndex)
        assertEquals(STATION_ONE_NAME, state.currentStationName)
        assertEquals(WORK_TWO_SECONDS, state.remainingSeconds)

        state = CircuitPlayerReducer.togglePause(state)
        assertTrue(state.isPaused)
        val pausedTick = CircuitPlayerReducer.stepOneSecond(state, session)
        assertFalse(pausedTick.didTransitionPhase)
        assertEquals(WORK_TWO_SECONDS, pausedTick.state.remainingSeconds)

        state = CircuitPlayerReducer.togglePause(pausedTick.state)
        assertFalse(state.isPaused)
        state = CircuitPlayerReducer.addSeconds(state, ADD_FIFTEEN_SECONDS)
        assertEquals(WORK_TWO_SECONDS + ADD_FIFTEEN_SECONDS, state.remainingSeconds)
        assertEquals(WORK_TWO_SECONDS + ADD_FIFTEEN_SECONDS, state.totalSeconds)

        repeat(WORK_TWO_SECONDS + ADD_FIFTEEN_SECONDS - ONE_SECOND) {
            val midTick = CircuitPlayerReducer.stepOneSecond(state, session)
            assertFalse(midTick.didTransitionPhase)
            state = midTick.state
        }
        assertEquals(ONE_SECOND, state.remainingSeconds)

        val transitionTick = CircuitPlayerReducer.stepOneSecond(state, session)
        assertTrue(transitionTick.didTransitionPhase)
        state = transitionTick.state
        assertEquals(CircuitPhase.TRANSITION, state.phase)
        assertEquals(TRANSITION_LABEL, state.currentStationName)
        assertEquals(TRANSITION_SECONDS, state.remainingSeconds)

        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.WORK, state.phase)
        assertEquals(STATION_ONE_INDEX, state.currentStationIndex)
        assertEquals(STATION_TWO_NAME, state.currentStationName)

        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.ROUND_REST, state.phase)
        assertEquals(ROUND_ONE, state.currentRound)
        assertEquals(ROUND_REST_SECONDS, state.remainingSeconds)
        assertEquals(STATION_ONE_NAME, state.nextStationName)

        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.WORK, state.phase)
        assertEquals(ROUND_TWO, state.currentRound)
        assertEquals(STATION_ZERO_INDEX, state.currentStationIndex)
        assertEquals(STATION_ONE_NAME, state.currentStationName)

        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.TRANSITION, state.phase)
        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.WORK, state.phase)
        assertEquals(STATION_TWO_NAME, state.currentStationName)

        state = CircuitPlayerReducer.advancePhase(state, session)
        assertEquals(CircuitPhase.COMPLETED, state.phase)
        assertEquals(ZERO_SECONDS, state.remainingSeconds)
        assertNull(state.nextStationName)

        val stopped = CircuitPlayerReducer.stop()
        assertFalse(stopped.isActive)
        assertEquals(ZERO_SECONDS, stopped.remainingSeconds)
    }

    /**
     * Verifies [CoachMarkdownFormatter.format] strips raw `**` markers, emits [FontWeight.Bold]
     * spans on bold phrases, and normalizes `- ` and `* ` bullets to `• `.
     */
    @Test
    fun coachMarkdownFormatter_stripsBoldDelimiters_appliesBoldSpans_andNormalizesBullets() {
        val raw = "**What Went Well:** Controlled tempo on squats.\n" +
            "- Hold **187.5 lb** for 5 reps next week.\n" +
            "  * Keep **RIR 1–2** on working sets."

        val formatted = CoachMarkdownFormatter.format(raw)
        assertFalse(formatted.text.contains("**"))
        assertTrue(formatted.text.contains("What Went Well: Controlled tempo on squats."))
        assertTrue(formatted.text.contains("• Hold 187.5 lb for 5 reps next week."))
        assertTrue(formatted.text.contains("  • Keep RIR 1–2 on working sets."))

        val boldPhrases = formatted.spanStyles
            .filter { range -> range.item.fontWeight == FontWeight.Bold }
            .map { range -> formatted.text.substring(range.start, range.end) }
        assertEquals(listOf("What Went Well:", "187.5 lb", "RIR 1–2"), boldPhrases)
    }

    /**
     * Builds a 2-station, 2-round timed-circuit [ActiveWorkoutSession] for deterministic reducer tests.
     */
    private fun buildTwoRoundCircuitSession(): ActiveWorkoutSession = ActiveWorkoutSession(
        sessionId = "circuit-test-1",
        sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT,
        title = "Home Full Body (Timed Circuit)",
        isTimedCircuit = true,
        workSeconds = WORK_TWO_SECONDS,
        transitionSeconds = TRANSITION_SECONDS,
        restSeconds = ROUND_REST_SECONDS,
        startedAtEpochMillis = INITIAL_EPOCH_MILLIS,
        hasStructuralChanges = false,
        notes = "",
        roundsCount = ROUND_TWO,
        exerciseGroups = listOf(
            ActiveExerciseGroup(
                exerciseOrder = STATION_ZERO_INDEX,
                exerciseId = "pull_ups_negatives",
                exerciseName = STATION_ONE_NAME,
                movementPattern = MovementPattern.VERTICAL_PULL,
                ghostLastPerformance = null,
                sets = emptyList(),
                showEarlyRirZeroHint = false,
            ),
            ActiveExerciseGroup(
                exerciseOrder = STATION_ONE_INDEX,
                exerciseId = "goblet_squats",
                exerciseName = STATION_TWO_NAME,
                movementPattern = MovementPattern.SQUAT,
                ghostLastPerformance = null,
                sets = emptyList(),
                showEarlyRirZeroHint = false,
            ),
        ),
    )

    /**
     * No-op [HealthConnectStrengthGateway] used for repository persistence unit tests.
     */
    private class NoOpStrengthGateway : HealthConnectStrengthGateway {
        /**
         * Returns a synthetic Health Connect ID without touching Android system APIs.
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
     * Deterministic physiological and timer test constants for [Phase7StrengthAndCoachUnitTest].
     */
    companion object {
        private const val INITIAL_EPOCH_MILLIS: Long = 1_795_800_000_000L
        private const val TOP_LOAD_LBS: Double = 180.0
        private const val MICRO_LOAD_LBS: Double = 187.5
        private const val EXPECTED_180_X_5_ONE_RM: Double = 210.0
        private const val EXPECTED_187_5_X_5_ONE_RM: Double = 218.75
        private const val EXPECTED_187_5_X_12_ONE_RM: Double = 262.5
        private const val FIVE_REPS: Int = 5
        private const val TWELVE_REPS: Int = 12
        private const val FLOAT_DELTA: Double = 0.01
        private const val WORK_TWO_SECONDS: Int = 2
        private const val TRANSITION_SECONDS: Int = 3
        private const val ROUND_REST_SECONDS: Int = 4
        private const val ADD_FIFTEEN_SECONDS: Int = 15
        private const val ONE_SECOND: Int = 1
        private const val ZERO_SECONDS: Int = 0
        private const val ROUND_ONE: Int = 1
        private const val ROUND_TWO: Int = 2
        private const val STATION_ZERO_INDEX: Int = 0
        private const val STATION_ONE_INDEX: Int = 1
        private const val STATION_ONE_NAME: String = "Pull-ups + Negatives"
        private const val STATION_TWO_NAME: String = "Goblet Squats"
        private const val TRANSITION_LABEL: String = "Jump Rope / Transition"
    }
}
