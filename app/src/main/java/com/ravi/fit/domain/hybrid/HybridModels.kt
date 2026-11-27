package com.ravi.fit.domain.hybrid

/**
 * Sports-science lower-body interference warning surfaced on `TodayScreen` whenever a Heavy Squat
 * or Heavy Deadlift workout was completed within the preceding `0..36h` window.
 *
 * @property triggerWorkoutTitle Name of the recent lower-body strength session causing residual fatigue.
 * @property hoursSinceLift Whole hours elapsed since the lower-body strength workout completed.
 * @property isPeakSorenessWindow `true` when [hoursSinceLift] falls inside the `24–36h` (or `24–48h` re-entry) peak DOMS window.
 * @property suggestedRecoveryCeilingBpm Conservative Zone 2 ceiling (`ceilingBpm - 5`) recommended today.
 * @property guidanceMessage Actionable aerobic pacing advice protecting Zone 2 cardiac stability.
 * @property isExtendedReEntryWindow `true` when the lower-body session followed an `11d+` layoff gap, extending recovery to `48h`.
 */
data class LowerBodyFatigueWarning(
    val triggerWorkoutTitle: String,
    val hoursSinceLift: Int,
    val isPeakSorenessWindow: Boolean,
    val suggestedRecoveryCeilingBpm: Int,
    val guidanceMessage: String,
    val isExtendedReEntryWindow: Boolean = false,
)

/**
 * Unified Phase 6 (`V0-06`) hybrid training readiness snapshot combining deduplicated Health Connect
 * runs and Room strength sessions for the `TodayScreen` command center.
 *
 * @property currentWeekRuns Number of running sessions completed in the active Monday–Sunday ISO week.
 * @property currentWeekStrengthSessions Number of deduplicated strength sessions completed this ISO week.
 * @property weeklyGoalSessions Configured weekly hybrid workout target (`3..6+` sessions/week).
 * @property consecutiveGoalWeeks Count of contiguous ISO weeks meeting or exceeding [weeklyGoalSessions].
 * @property gateTargetWeeks Milestone streak target (`3` consecutive weeks).
 * @property currentWeekGoalMet `true` when `completedWorkoutsThisWeek >= weeklyGoalSessions`.
 * @property fatigueWarning Optional [LowerBodyFatigueWarning] active within `36h` of Heavy Squat/Deadlift.
 */
data class HybridTodaySummary(
    val currentWeekRuns: Int = 0,
    val currentWeekStrengthSessions: Int = 0,
    val weeklyGoalSessions: Int = 3,
    val consecutiveGoalWeeks: Int = 0,
    val gateTargetWeeks: Int = DEFAULT_GATE_TARGET_WEEKS,
    val currentWeekGoalMet: Boolean = false,
    val fatigueWarning: LowerBodyFatigueWarning? = null,
) {
    /** Total hybrid workouts (`Runs + Strength`) completed in the active Monday–Sunday ISO week. */
    val completedWorkoutsThisWeek: Int get() = currentWeekRuns + currentWeekStrengthSessions

    /** Clamped `0.0f..1.0f` progress fraction rendered by the Today Weekly Adherence Ring. */
    val adherenceProgress: Float
        get() {
            if (weeklyGoalSessions <= 0) return MIN_PROGRESS
            return (completedWorkoutsThisWeek.toFloat() / weeklyGoalSessions.toFloat())
                .coerceIn(MIN_PROGRESS, MAX_PROGRESS)
        }

    /** Whole-number adherence percentage (`0..100+`) displayed inside the Weekly Adherence Ring. */
    val adherencePercent: Int
        get() {
            if (weeklyGoalSessions <= 0) return 0
            return ((completedWorkoutsThisWeek * PERCENT_MULTIPLIER) / weeklyGoalSessions)
                .coerceAtLeast(0)
        }

    /**
     * Constants for [HybridTodaySummary] progress calculations and streak targets.
     */
    companion object {
        /** Default 3-week consecutive consistency milestone gate. */
        const val DEFAULT_GATE_TARGET_WEEKS: Int = 3

        private const val MIN_PROGRESS: Float = 0f
        private const val MAX_PROGRESS: Float = 1f
        private const val PERCENT_MULTIPLIER: Int = 100
    }
}
