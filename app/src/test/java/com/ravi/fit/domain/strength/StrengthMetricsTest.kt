package com.ravi.fit.domain.strength

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying [StrengthMetrics] Epley 1RM estimation, early `RIR 0` autoregulation
 * fatigue detection, ghost string formatting, tonnage, and [StrengthCoachContext] lower-body hints.
 */
class StrengthMetricsTest {

    /**
     * Verifies [StrengthMetrics.computeEpleyOneRepMaxLbs] returns exact load for `1` rep, Epley
     * estimate for `2..20` reps, and `null` for bodyweight (`0 lb`), timed sets, or `> 20` reps.
     */
    @Test
    fun computeEpleyOneRepMaxLbs_handlesSingleRepMultiRepTimedAndHighRepBounds() {
        val oneRepMax = StrengthMetrics.computeEpleyOneRepMaxLbs(SQUAT_TOP_WEIGHT_LBS, SINGLE_REP, false)
        assertEquals(SQUAT_TOP_WEIGHT_LBS, oneRepMax ?: 0.0, FLOAT_DELTA)

        val fiveRepMax = StrengthMetrics.computeEpleyOneRepMaxLbs(SQUAT_TOP_WEIGHT_LBS, FIVE_REPS, false)
        assertNotNull(fiveRepMax)
        assertEquals(EXPECTED_180_X_5_EPLEY_1RM, fiveRepMax ?: 0.0, FLOAT_DELTA)

        assertNull(StrengthMetrics.computeEpleyOneRepMaxLbs(0.0, FIVE_REPS, false))
        assertNull(StrengthMetrics.computeEpleyOneRepMaxLbs(SQUAT_TOP_WEIGHT_LBS, TIMED_HOLD_SECONDS, true))
        assertNull(StrengthMetrics.computeEpleyOneRepMaxLbs(SQUAT_TOP_WEIGHT_LBS, TWENTY_FIVE_REPS, false))
    }

    /**
     * Verifies [StrengthMetrics.shouldShowEarlyRirZeroHint] triggers only when an early non-warmup
     * set hits `RIR 0` with uncompleted working sets remaining.
     */
    @Test
    fun shouldShowEarlyRirZeroHint_triggersOnlyWhenRemainingWorkingSetsAreUncompleted() {
        val warmup = LoggedStrengthSet(1L, 1, SetType.WARMUP, WARMUP_WEIGHT_LBS, FIVE_REPS, false, null, true, null)
        val topRirZero = LoggedStrengthSet(2L, 2, SetType.TOP, SQUAT_TOP_WEIGHT_LBS, FIVE_REPS, false, ZERO_RIR, true, EXPECTED_180_X_5_EPLEY_1RM)
        val pendingWorking = LoggedStrengthSet(3L, 3, SetType.WORKING, BACKOFF_WEIGHT_LBS, EIGHT_REPS, false, TARGET_RIR_TWO, false, null)

        assertTrue(StrengthMetrics.shouldShowEarlyRirZeroHint(listOf(warmup, topRirZero, pendingWorking)))

        val allCompleted = listOf(warmup, topRirZero, pendingWorking.copy(isCompleted = true))
        assertFalse(StrengthMetrics.shouldShowEarlyRirZeroHint(allCompleted))

        val productiveTop = listOf(warmup, topRirZero.copy(rir = TARGET_RIR_TWO), pendingWorking)
        assertFalse(StrengthMetrics.shouldShowEarlyRirZeroHint(productiveTop))
    }

    /**
     * Verifies ghost performance formatting, completed volume tonnage, and `24–36h` lower-body
     * Squat/Hinge recovery guidance in [StrengthMetrics.buildCompletedStrengthCoachContext].
     */
    @Test
    fun buildCompletedStrengthCoachContext_includesTonnageGhostReferenceAndLowerBodyRunHint() {
        assertEquals("Last: 180 lb × 5 @ RIR 2", StrengthMetrics.formatGhostPerformance(SQUAT_TOP_WEIGHT_LBS, FIVE_REPS, false, TARGET_RIR_TWO))
        assertEquals("Last: 45s", StrengthMetrics.formatGhostPerformance(0.0, TIMED_HOLD_SECONDS, true, null))

        val squatGroup = ActiveExerciseGroup(
            exerciseOrder = 0,
            exerciseId = "barbell_squat",
            exerciseName = "Barbell Back Squat",
            movementPattern = MovementPattern.SQUAT,
            ghostLastPerformance = "Last: 175 lb × 5 @ RIR 2",
            sets = listOf(
                LoggedStrengthSet(1L, 1, SetType.TOP, SQUAT_TOP_WEIGHT_LBS, FIVE_REPS, false, TARGET_RIR_TWO, true, EXPECTED_180_X_5_EPLEY_1RM),
                LoggedStrengthSet(2L, 2, SetType.WORKING, BACKOFF_WEIGHT_LBS, EIGHT_REPS, false, TARGET_RIR_TWO, false, null),
            ),
            showEarlyRirZeroHint = false,
        )

        assertEquals(EXPECTED_COMPLETED_VOLUME_LBS, StrengthMetrics.computeCompletedVolumeLbs(listOf(squatGroup)), FLOAT_DELTA)
        val coachContext = StrengthMetrics.buildCompletedStrengthCoachContext(
            sessionId = "session-1",
            title = "Heavy Squat Based",
            isTimedCircuit = false,
            durationSeconds = SAMPLE_DURATION_SECONDS,
            groups = listOf(squatGroup),
            notes = "Felt strong out of the hole.",
        )
        assertEquals(SINGLE_REP, coachContext.exercises.size)
        assertTrue(coachContext.hoursUntilNextRunHint.orEmpty().contains("24–36h"))
        assertEquals("barbell_squat", coachContext.exercises.single().exerciseId)
        assertEquals(false, coachContext.exercises.single().sets.single().isTimedSet)
    }

    /**
     * Verifies `B19`: assisted counterweight movements return `null` from
     * [StrengthMetrics.computeEpleyOneRepMaxLbs] and are excluded from
     * [StrengthMetrics.computeCompletedVolumeLbs].
     */
    @Test
    fun assistedMovements_suppressOneRm_andAreExcludedFromCompletedVolume() {
        assertNull(
            StrengthMetrics.computeEpleyOneRepMaxLbs(
                weightLbs = 40.0,
                repsOrSeconds = EIGHT_REPS,
                isTimedSet = false,
                setType = SetType.WORKING,
                isAssistedMovement = true,
            ),
        )

        val squatGroup = ActiveExerciseGroup(
            exerciseOrder = 0,
            exerciseId = "barbell_back_squat",
            exerciseName = "Barbell Back Squat",
            movementPattern = MovementPattern.SQUAT,
            ghostLastPerformance = null,
            sets = listOf(
                LoggedStrengthSet(1L, 1, SetType.TOP, SQUAT_TOP_WEIGHT_LBS, FIVE_REPS, false, TARGET_RIR_TWO, true, EXPECTED_180_X_5_EPLEY_1RM),
            ),
            showEarlyRirZeroHint = false,
        )
        val assistedGroup = ActiveExerciseGroup(
            exerciseOrder = 1,
            exerciseId = "assisted_pull_ups",
            exerciseName = "Assisted Pull-ups",
            movementPattern = MovementPattern.VERTICAL_PULL,
            ghostLastPerformance = null,
            sets = listOf(
                LoggedStrengthSet(2L, 1, SetType.WORKING, 40.0, EIGHT_REPS, false, TARGET_RIR_TWO, true, null),
            ),
            showEarlyRirZeroHint = false,
        )

        assertEquals(
            EXPECTED_COMPLETED_VOLUME_LBS,
            StrengthMetrics.computeCompletedVolumeLbs(listOf(squatGroup, assistedGroup)),
            FLOAT_DELTA,
        )
    }

    /**
     * Fixture constants for [StrengthMetricsTest].
     */
    companion object {
        private const val WARMUP_WEIGHT_LBS: Double = 135.0
        private const val SQUAT_TOP_WEIGHT_LBS: Double = 180.0
        private const val BACKOFF_WEIGHT_LBS: Double = 155.0
        private const val EXPECTED_180_X_5_EPLEY_1RM: Double = 210.0
        private const val EXPECTED_COMPLETED_VOLUME_LBS: Double = 900.0
        private const val SINGLE_REP: Int = 1
        private const val FIVE_REPS: Int = 5
        private const val EIGHT_REPS: Int = 8
        private const val TWENTY_FIVE_REPS: Int = 25
        private const val TIMED_HOLD_SECONDS: Int = 45
        private const val ZERO_RIR: Int = 0
        private const val TARGET_RIR_TWO: Int = 2
        private const val SAMPLE_DURATION_SECONDS: Long = 2_400L
        private const val FLOAT_DELTA: Double = 0.01
    }
}
