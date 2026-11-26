package com.ravi.fit.domain.hybrid

import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.MovementPattern
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests verifying [HybridReadinessAnalyzer] weekly adherence merging, duplicate and
 * app-written Health Connect strength deduplication, multi-week consistency streak calculation, and
 * the `24–36h` Heavy Squat / Deadlift lower-body running fatigue guardrail.
 */
class HybridReadinessAnalyzerTest {

    /**
     * Verifies runs and strength sessions inside the active Monday–Sunday ISO week merge into
     * `completedWorkoutsThisWeek`, `adherenceProgress`, `adherencePercent`, and `currentWeekGoalMet`,
     * ignoring prior-week sessions and clamping `adherenceProgress` at `1.0f` when exceeding goal.
     */
    @Test
    fun evaluate_mergesCurrentIsoWeekRunsAndStrengthIntoAdherenceProgressAndPercent() {
        val settings = UserSettings(weeklyGoalSessions = WEEKLY_GOAL_THREE)
        val priorSundayRun = buildRun("run-prior-sun", PRIOR_SUNDAY_MILLIS)
        val mondayRun = buildRun("run-mon", CURRENT_MONDAY_MILLIS)
        val tuesdayStrength = buildUpperStrengthSummary("str-tue", CURRENT_TUESDAY_MILLIS)

        val partialSummary = HybridReadinessAnalyzer.evaluate(
            runs = listOf(priorSundayRun, mondayRun),
            completedStrengthSessions = listOf(tuesdayStrength),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(SINGLE_COUNT, partialSummary.currentWeekRuns)
        assertEquals(SINGLE_COUNT, partialSummary.currentWeekStrengthSessions)
        assertEquals(TWO_WORKOUTS, partialSummary.completedWorkoutsThisWeek)
        assertEquals(TWO_THIRDS_PROGRESS, partialSummary.adherenceProgress, FLOAT_DELTA)
        assertEquals(TWO_THIRDS_PERCENT, partialSummary.adherencePercent)
        assertFalse(partialSummary.currentWeekGoalMet)

        val extraRun = buildRun("run-wed", CURRENT_WEDNESDAY_MORNING_MILLIS)
        val extraStrength = buildUpperStrengthSummary("str-wed", CURRENT_WEDNESDAY_NOON_MILLIS - MILLIS_PER_HOUR)
        val exceededSummary = HybridReadinessAnalyzer.evaluate(
            runs = listOf(mondayRun, extraRun),
            completedStrengthSessions = listOf(tuesdayStrength, extraStrength),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(FOUR_WORKOUTS, exceededSummary.completedWorkoutsThisWeek)
        assertEquals(FULL_PROGRESS, exceededSummary.adherenceProgress, FLOAT_DELTA)
        assertEquals(FOUR_OF_THREE_PERCENT, exceededSummary.adherencePercent)
        assertTrue(exceededSummary.currentWeekGoalMet)
    }

    /**
     * Verifies [HybridTodaySummary] handles a zero `weeklyGoalSessions` safely without division by zero.
     */
    @Test
    fun hybridTodaySummary_zeroWeeklyGoal_returnsZeroAdherenceSafely() {
        val summary = HybridTodaySummary(
            currentWeekRuns = SINGLE_COUNT,
            currentWeekStrengthSessions = SINGLE_COUNT,
            weeklyGoalSessions = ZERO_COUNT,
        )
        assertEquals(ZERO_PROGRESS, summary.adherenceProgress, FLOAT_DELTA)
        assertEquals(ZERO_COUNT, summary.adherencePercent)
    }

    /**
     * Verifies duplicate [CompletedStrengthWorkoutSummary] rows are deduplicated by `sessionId` and
     * any [AnalyzedRun] matching `sessionId`, `"hc-$sessionId"`, or `aliasSessionIds` is filtered out.
     */
    @Test
    fun evaluate_deduplicatesStrengthSessionsAndFiltersStrengthAliasedRuns() {
        val strengthPrimary = buildUpperStrengthSummary("strength-1", CURRENT_TUESDAY_MILLIS)
        val strengthDuplicate = strengthPrimary.copy(notes = "Duplicate snapshot")
        val directIdCollision = buildRun("strength-1", CURRENT_TUESDAY_MILLIS)
        val hcPrefixCollision = buildRun("hc-strength-1", CURRENT_TUESDAY_MILLIS)
        val aliasCollision = buildRun(
            sessionId = "external-hc-uuid",
            startTimeEpochMillis = CURRENT_TUESDAY_MILLIS,
            aliasSessionIds = listOf("other-alias", "hc-strength-1"),
        )
        val genuineRun = buildRun("run-real-1", CURRENT_MONDAY_MILLIS)

        val summary = HybridReadinessAnalyzer.evaluate(
            runs = listOf(directIdCollision, hcPrefixCollision, aliasCollision, genuineRun),
            completedStrengthSessions = listOf(strengthPrimary, strengthDuplicate),
            settings = UserSettings(weeklyGoalSessions = WEEKLY_GOAL_THREE),
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(SINGLE_COUNT, summary.currentWeekRuns)
        assertEquals(SINGLE_COUNT, summary.currentWeekStrengthSessions)
        assertEquals(TWO_WORKOUTS, summary.completedWorkoutsThisWeek)
    }

    /**
     * Verifies `consecutiveGoalWeeks` preserves contiguous prior qualifying weeks while the current
     * week is still in progress, increments immediately once the current week hits goal, and stops
     * at any gap week.
     */
    @Test
    fun evaluate_multiWeekStreak_preservesInProgressWeek_incrementsOnGoal_andStopsAtGap() {
        val settings = UserSettings(weeklyGoalSessions = WEEKLY_GOAL_THREE)
        val historicalRuns = buildQualifyingWeekRuns("w1", weekOffset = ONE_WEEK_AGO, count = WEEKLY_GOAL_THREE) +
            buildQualifyingWeekRuns("w2", weekOffset = TWO_WEEKS_AGO, count = FOUR_WORKOUTS) +
            buildQualifyingWeekRuns("w3-gap", weekOffset = THREE_WEEKS_AGO, count = TWO_WORKOUTS) +
            buildQualifyingWeekRuns("w4-older", weekOffset = FOUR_WEEKS_AGO, count = WEEKLY_GOAL_THREE)
        val currentWeekOneRun = listOf(buildRun("curr-1", CURRENT_MONDAY_MILLIS))

        val inProgress = HybridReadinessAnalyzer.evaluate(
            runs = historicalRuns + currentWeekOneRun,
            completedStrengthSessions = emptyList(),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(TWO_WEEK_STREAK, inProgress.consecutiveGoalWeeks)
        assertFalse(inProgress.currentWeekGoalMet)

        val completedGoalNow = HybridReadinessAnalyzer.evaluate(
            runs = historicalRuns + currentWeekOneRun + listOf(
                buildRun("curr-2", CURRENT_TUESDAY_MILLIS),
                buildRun("curr-3", CURRENT_WEDNESDAY_MORNING_MILLIS),
            ),
            completedStrengthSessions = emptyList(),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(THREE_WEEK_STREAK, completedGoalNow.consecutiveGoalWeeks)
        assertTrue(completedGoalNow.currentWeekGoalMet)

        val brokenLastWeek = HybridReadinessAnalyzer.evaluate(
            runs = buildQualifyingWeekRuns("w2-only", weekOffset = TWO_WEEKS_AGO, count = WEEKLY_GOAL_THREE) +
                currentWeekOneRun,
            completedStrengthSessions = emptyList(),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(ZERO_COUNT, brokenLastWeek.consecutiveGoalWeeks)
    }

    /**
     * Verifies the `24–36h` Heavy Squat / Deadlift guardrail activates within `0..36h`, sets
     * `isPeakSorenessWindow = true` at `24..36h` with `suggestedRecoveryCeilingBpm = ceiling - 5`,
     * and expires cleanly once `elapsed > 36h`.
     */
    @Test
    fun evaluate_heavySquatAndDeadliftGuardrail_activatesWithin36h_peaksAt24To36h_andExpiresAt37h() {
        val settings = UserSettings(zone2FloorBpm = FLOOR_BPM_126, zone2CeilingBpm = CEILING_BPM_144)

        val earlyWarning = evaluateSingleLowerSession(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            title = TITLE_HEAVY_SQUAT,
            hoursAgo = HOURS_10,
            settings = settings,
        )
        assertNotNull(earlyWarning)
        assertEquals(HOURS_10, earlyWarning?.hoursSinceLift)
        assertFalse(earlyWarning?.isPeakSorenessWindow ?: true)
        assertEquals(EXPECTED_RECOVERY_CEILING_139, earlyWarning?.suggestedRecoveryCeilingBpm)

        val peakStartWarning = evaluateSingleLowerSession(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_DEADLIFT,
            title = TITLE_HEAVY_DEADLIFT,
            hoursAgo = HOURS_24,
            settings = settings,
        )
        assertNotNull(peakStartWarning)
        assertEquals(HOURS_24, peakStartWarning?.hoursSinceLift)
        assertTrue(peakStartWarning?.isPeakSorenessWindow ?: false)
        assertEquals(EXPECTED_RECOVERY_CEILING_139, peakStartWarning?.suggestedRecoveryCeilingBpm)

        val peakEndWarning = evaluateSingleLowerSession(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            title = TITLE_HEAVY_SQUAT,
            hoursAgo = HOURS_36,
            settings = settings,
        )
        assertNotNull(peakEndWarning)
        assertTrue(peakEndWarning?.isPeakSorenessWindow ?: false)

        val expiredWarning = evaluateSingleLowerSession(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            title = TITLE_HEAVY_SQUAT,
            hoursAgo = HOURS_37,
            settings = settings,
        )
        assertNull(expiredWarning)
    }

    /**
     * Verifies the fatigue guardrail does NOT false-trigger on timed circuits, upper-body-only, or
     * light accessory workouts, while detecting custom routines with heavy squat/hinge sets.
     */
    @Test
    fun evaluate_lowerBodyGuardrail_ignoresTimedCircuitsAndUpperBody_butDetectsCustomHeavySquat() {
        val settings = UserSettings(zone2FloorBpm = FLOOR_BPM_126, zone2CeilingBpm = CEILING_BPM_144)
        val hours10Ago = CURRENT_WEDNESDAY_NOON_MILLIS - HOURS_10 * MILLIS_PER_HOUR
        val nonTriggeringSessions = listOf(
            buildLowerBodySummary("circuit-recent", StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT, "Home Full Body (Timed Circuit)", true, hours10Ago, "Goblet Squats", MovementPattern.SQUAT, "Working", LIGHT_CIRCUIT_LOAD_LBS),
            buildUpperStrengthSummary("upper-recent", hours10Ago),
            buildLowerBodySummary("light-hinge", "mobility_hinge", "Light Posterior Mobility", false, hours10Ago, "Romanian Deadlift (RDL)", MovementPattern.HINGE, "Working", LIGHT_CIRCUIT_LOAD_LBS),
        )
        val cleanResult = HybridReadinessAnalyzer.evaluate(emptyList(), nonTriggeringSessions, settings, CURRENT_WEDNESDAY_NOON_MILLIS, ZoneOffset.UTC)
        assertNull(cleanResult.fatigueWarning)

        val customHeavyLegDay = buildLowerBodySummary("custom-heavy-legs", "custom_legs", "Custom Lower Strength", false, CURRENT_WEDNESDAY_NOON_MILLIS - HOURS_26 * MILLIS_PER_HOUR, "Front Squat", MovementPattern.SQUAT, "Top", HEAVY_SQUAT_LOAD_LBS)
        val customResult = HybridReadinessAnalyzer.evaluate(emptyList(), listOf(customHeavyLegDay), settings, CURRENT_WEDNESDAY_NOON_MILLIS, ZoneOffset.UTC)
        assertNotNull(customResult.fatigueWarning)
        assertTrue(customResult.fatigueWarning?.isPeakSorenessWindow ?: false)
    }

    /**
     * Evaluates a single heavy lower-body workout completed [hoursAgo] before [CURRENT_WEDNESDAY_NOON_MILLIS].
     *
     * @param templateId Master template slug.
     * @param title Workout display title.
     * @param hoursAgo Whole hours elapsed before evaluation time.
     * @param settings Active [UserSettings] for Zone 2 ceiling resolution.
     */
    private fun evaluateSingleLowerSession(
        templateId: String,
        title: String,
        hoursAgo: Int,
        settings: UserSettings,
    ): LowerBodyFatigueWarning? {
        val completedAt = CURRENT_WEDNESDAY_NOON_MILLIS - hoursAgo * MILLIS_PER_HOUR
        val session = buildLowerBodySummary(
            sessionId = "lower-$templateId-$hoursAgo",
            templateId = templateId,
            title = title,
            isTimedCircuit = false,
            completedAtEpochMillis = completedAt,
            exerciseName = "Barbell Back Squat",
            pattern = MovementPattern.SQUAT,
            setTypeLabel = "Top",
            weightLbs = HEAVY_SQUAT_LOAD_LBS,
        )
        return HybridReadinessAnalyzer.evaluate(
            runs = emptyList(),
            completedStrengthSessions = listOf(session),
            settings = settings,
            nowEpochMillis = CURRENT_WEDNESDAY_NOON_MILLIS,
            zoneId = ZoneOffset.UTC,
        ).fatigueWarning
    }

    /**
     * Builds [count] synthetic [AnalyzedRun] entries anchored inside [weekOffset] weeks before current Monday.
     *
     * @param prefix Unique ID prefix for the week's runs.
     * @param weekOffset Number of whole ISO weeks prior to the current week.
     * @param count Number of runs to generate inside that week.
     */
    private fun buildQualifyingWeekRuns(
        prefix: String,
        weekOffset: Long,
        count: Int,
    ): List<AnalyzedRun> {
        val weekMondayMillis = CURRENT_MONDAY_MILLIS - weekOffset * DAYS_PER_WEEK * MILLIS_PER_DAY
        return (0 until count).map { dayOffset ->
            buildRun(
                sessionId = "$prefix-$dayOffset",
                startTimeEpochMillis = weekMondayMillis + dayOffset * MILLIS_PER_DAY,
            )
        }
    }

    /**
     * Creates a minimal valid [AnalyzedRun] fixture for hybrid adherence and deduplication tests.
     *
     * @param sessionId Canonical run session ID.
     * @param startTimeEpochMillis UTC start timestamp in milliseconds.
     * @param aliasSessionIds Optional merged duplicate session IDs.
     */
    private fun buildRun(
        sessionId: String,
        startTimeEpochMillis: Long,
        aliasSessionIds: List<String> = emptyList(),
    ): AnalyzedRun = AnalyzedRun(
        sessionId = sessionId,
        displayTitle = "Zone 2 Run",
        startTimeEpochMillis = startTimeEpochMillis,
        durationSeconds = RUN_DURATION_SECONDS,
        distanceMeters = RUN_DISTANCE_METERS,
        avgPaceSecondsPerKm = RUN_PACE_SECONDS_PER_KM,
        avgHeartRateBpm = RUN_AVG_BPM,
        maxHeartRateBpm = RUN_MAX_BPM,
        zoneBreakdown = ZoneBreakdown(ZERO_SECONDS, RUN_DURATION_SECONDS, ZERO_SECONDS),
        efficiencyFactor = RUN_EF,
        cardiacDrift = null,
        longestContinuousZone2Seconds = RUN_DURATION_SECONDS,
        runTag = RunTag.EASY_Z2,
        notes = "",
        aliasSessionIds = aliasSessionIds,
    )

    /**
     * Creates an upper-body-only [CompletedStrengthWorkoutSummary] that should not trigger leg fatigue.
     *
     * @param sessionId Unique completed session ID.
     * @param completedAtEpochMillis Completion UTC timestamp in milliseconds.
     */
    private fun buildUpperStrengthSummary(
        sessionId: String,
        completedAtEpochMillis: Long,
    ): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = sessionId,
        sourceTemplateId = "custom_upper",
        title = "Upper Push & Pull",
        isTimedCircuit = false,
        startedAtEpochMillis = completedAtEpochMillis - STRENGTH_DURATION_MILLIS,
        completedAtEpochMillis = completedAtEpochMillis,
        durationSeconds = STRENGTH_DURATION_SECONDS,
        completedSetCount = TWO_SETS,
        totalVolumeLbs = UPPER_VOLUME_LBS,
        notes = "",
        coachContext = StrengthCoachContext(
            sessionId = sessionId,
            templateTitle = "Upper Push & Pull",
            durationSeconds = STRENGTH_DURATION_SECONDS,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Bench Press",
                    movementPattern = MovementPattern.HORIZONTAL_PUSH.displayLabel,
                    sets = listOf(
                        StrengthSetCoachSummary(FIRST_SET, "Top", BENCH_LOAD_LBS, FIVE_REPS, TWO_RIR),
                    ),
                ),
            ),
        ),
    )

    /**
     * Creates a lower-body [CompletedStrengthWorkoutSummary] with configurable circuit, load, and set type.
     *
     * @param sessionId Unique completed session ID.
     * @param templateId Source template ID.
     * @param title Routine display title.
     * @param isTimedCircuit Whether the workout was a timed interval circuit.
     * @param completedAtEpochMillis Completion UTC timestamp in milliseconds.
     * @param exerciseName Logged lower-body exercise name.
     * @param pattern Biomechanical [MovementPattern].
     * @param setTypeLabel Set intent label (`"Top"` or `"Working"`).
     * @param weightLbs External load in pounds.
     */
    private fun buildLowerBodySummary(
        sessionId: String,
        templateId: String,
        title: String,
        isTimedCircuit: Boolean,
        completedAtEpochMillis: Long,
        exerciseName: String,
        pattern: MovementPattern,
        setTypeLabel: String,
        weightLbs: Double,
    ): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = sessionId,
        sourceTemplateId = templateId,
        title = title,
        isTimedCircuit = isTimedCircuit,
        startedAtEpochMillis = completedAtEpochMillis - STRENGTH_DURATION_MILLIS,
        completedAtEpochMillis = completedAtEpochMillis,
        durationSeconds = STRENGTH_DURATION_SECONDS,
        completedSetCount = TWO_SETS,
        totalVolumeLbs = weightLbs * TEN_REPS,
        notes = "",
        coachContext = StrengthCoachContext(
            sessionId = sessionId,
            templateTitle = title,
            durationSeconds = STRENGTH_DURATION_SECONDS,
            isTimedCircuit = isTimedCircuit,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = exerciseName,
                    movementPattern = pattern.displayLabel,
                    sets = listOf(
                        StrengthSetCoachSummary(FIRST_SET, setTypeLabel, weightLbs, FIVE_REPS, TWO_RIR),
                        StrengthSetCoachSummary(SECOND_SET, "Working", weightLbs, FIVE_REPS, TWO_RIR),
                    ),
                ),
            ),
        ),
    )

    /**
     * Deterministic timestamps, counts, and sports-science constants for [HybridReadinessAnalyzerTest].
     */
    companion object {
        private val PRIOR_SUNDAY_MILLIS: Long = Instant.parse("2026-11-22T18:00:00Z").toEpochMilli()
        private val CURRENT_MONDAY_MILLIS: Long = Instant.parse("2026-11-23T08:00:00Z").toEpochMilli()
        private val CURRENT_TUESDAY_MILLIS: Long = Instant.parse("2026-11-24T08:00:00Z").toEpochMilli()
        private val CURRENT_WEDNESDAY_MORNING_MILLIS: Long = Instant.parse("2026-11-25T07:00:00Z").toEpochMilli()
        private val CURRENT_WEDNESDAY_NOON_MILLIS: Long = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()

        private const val MILLIS_PER_HOUR: Long = 3_600_000L
        private const val MILLIS_PER_DAY: Long = 86_400_000L
        private const val DAYS_PER_WEEK: Long = 7L
        private const val ONE_WEEK_AGO: Long = 1L
        private const val TWO_WEEKS_AGO: Long = 2L
        private const val THREE_WEEKS_AGO: Long = 3L
        private const val FOUR_WEEKS_AGO: Long = 4L

        private const val WEEKLY_GOAL_THREE: Int = 3
        private const val ZERO_COUNT: Int = 0
        private const val SINGLE_COUNT: Int = 1
        private const val TWO_WORKOUTS: Int = 2
        private const val FOUR_WORKOUTS: Int = 4
        private const val TWO_WEEK_STREAK: Int = 2
        private const val THREE_WEEK_STREAK: Int = 3

        private const val ZERO_PROGRESS: Float = 0f
        private const val TWO_THIRDS_PROGRESS: Float = 2f / 3f
        private const val FULL_PROGRESS: Float = 1f
        private const val FLOAT_DELTA: Float = 0.001f
        private const val TWO_THIRDS_PERCENT: Int = 66
        private const val FOUR_OF_THREE_PERCENT: Int = 133

        private const val FLOOR_BPM_126: Int = 126
        private const val CEILING_BPM_144: Int = 144
        private const val EXPECTED_RECOVERY_CEILING_139: Int = 139
        private const val HOURS_10: Int = 10
        private const val HOURS_24: Int = 24
        private const val HOURS_26: Int = 26
        private const val HOURS_36: Int = 36
        private const val HOURS_37: Int = 37

        private const val TITLE_HEAVY_SQUAT: String = "Heavy Squat Based"
        private const val TITLE_HEAVY_DEADLIFT: String = "Heavy Deadlift Based"
        private const val HEAVY_SQUAT_LOAD_LBS: Double = 185.0
        private const val LIGHT_CIRCUIT_LOAD_LBS: Double = 35.0
        private const val BENCH_LOAD_LBS: Double = 135.0
        private const val UPPER_VOLUME_LBS: Double = 1_350.0

        private const val RUN_DURATION_SECONDS: Long = 1_800L
        private const val ZERO_SECONDS: Long = 0L
        private const val RUN_DISTANCE_METERS: Double = 4_500.0
        private const val RUN_PACE_SECONDS_PER_KM: Int = 400
        private const val RUN_AVG_BPM: Int = 134
        private const val RUN_MAX_BPM: Int = 140
        private const val RUN_EF: Double = 1.12
        private const val STRENGTH_DURATION_SECONDS: Long = 2_400L
        private const val STRENGTH_DURATION_MILLIS: Long = 2_400_000L
        private const val TWO_SETS: Int = 2
        private const val FIRST_SET: Int = 1
        private const val SECOND_SET: Int = 2
        private const val FIVE_REPS: Int = 5
        private const val TEN_REPS: Int = 10
        private const val TWO_RIR: Int = 2
    }
}
