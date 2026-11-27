package com.ravi.fit.domain.hybrid

import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.MovementPattern
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Pure sports-science analyzer computing the Phase 6 (`V0-06`) Today Weekly Adherence Ring,
 * multi-week consistency streak, app-written session deduplication, and `24–36h` Heavy Squat /
 * Deadlift lower-body fatigue guardrail.
 */
object HybridReadinessAnalyzer {
    /** Upper bound (`36` hours) during which post-Squat/Deadlift DOMS & CNS fatigue elevates running HR. */
    const val FATIGUE_GUARDRAIL_MAX_HOURS: Long = 36L

    /** Extended upper bound (`48` hours) after a first Heavy Squat/Deadlift session following an `11d+` layoff. */
    const val EXTENDED_REENTRY_GUARDRAIL_MAX_HOURS: Long = 48L

    /** Minimum prior layoff gap (`11` days) that extends the lower-body soreness guardrail to `48h`. */
    const val REENTRY_GAP_THRESHOLD_DAYS: Long = 11L

    /** Start (`24` hours) of the peak delayed-onset muscle soreness (`24–36h` / `24–48h`) window. */
    const val PEAK_SORENESS_START_HOURS: Int = 24

    /** Conservative BPM reduction (`-5 BPM`) suggested when running within `36–48h` of heavy lower body. */
    const val RECOVERY_CEILING_OFFSET_BPM: Int = 5

    private const val MIN_ZONE_BAND_SPAN_BPM: Int = 5
    private const val MILLIS_PER_HOUR: Long = 3_600_000L
    private const val MILLIS_PER_DAY: Long = 86_400_000L
    private const val MAX_STREAK_LOOKBACK_WEEKS: Int = 52
    private const val ONE_WEEK_STEP: Long = 1L
    private const val MIN_HEAVY_LOWER_WORKING_SETS: Int = 2
    private const val HEAVY_COMPOUND_LOAD_THRESHOLD_LBS: Double = 95.0

    /**
     * Evaluates weekly hybrid adherence, consecutive qualifying weeks, and lower-body running
     * fatigue interference from [runs], [completedStrengthSessions], and [settings].
     *
     * @param runs Deduplicated [AnalyzedRun] records synced from Health Connect.
     * @param completedStrengthSessions Completed Room [CompletedStrengthWorkoutSummary] records.
     * @param settings Active [UserSettings] supplying weekly goal and Zone 2 BPM bounds.
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     * @param zoneId Athlete's local [ZoneId] anchoring Monday–Sunday ISO weeks.
     */
    fun evaluate(
        runs: List<AnalyzedRun>,
        completedStrengthSessions: List<CompletedStrengthWorkoutSummary>,
        settings: UserSettings,
        nowEpochMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): HybridTodaySummary {
        val uniqueStrength = deduplicateStrengthSessions(completedStrengthSessions)
        val strengthIds = collectStrengthSessionIdentifiers(uniqueStrength)
        val nonOverlappingRuns = filterOutStrengthAliasedRuns(runs, strengthIds)
        val currentMonday = resolveIsoMonday(nowEpochMillis, zoneId)
        val weekRuns = nonOverlappingRuns.count { run ->
            resolveIsoMonday(run.startTimeEpochMillis, zoneId) == currentMonday
        }
        val weekStrength = uniqueStrength.count { session ->
            resolveIsoMonday(session.completedAtEpochMillis, zoneId) == currentMonday
        }
        val weeklyCountsByMonday = buildWeeklySessionCounts(nonOverlappingRuns, uniqueStrength, zoneId)
        val streakWeeks = computeConsecutiveStreakWeeks(
            currentMonday = currentMonday,
            weeklyCountsByMonday = weeklyCountsByMonday,
            weeklyGoal = settings.weeklyGoalSessions,
        )
        val fatigueWarning = detectLowerBodyFatigueWarning(
            completedStrengthSessions = uniqueStrength,
            settings = settings,
            nowEpochMillis = nowEpochMillis,
        )
        return HybridTodaySummary(
            currentWeekRuns = weekRuns,
            currentWeekStrengthSessions = weekStrength,
            weeklyGoalSessions = settings.weeklyGoalSessions,
            consecutiveGoalWeeks = streakWeeks,
            currentWeekGoalMet = (weekRuns + weekStrength) >= settings.weeklyGoalSessions,
            fatigueWarning = fatigueWarning,
        )
    }

    /**
     * Deduplicates [sessions] by `sessionId` and `coachContext.sessionId` so app-written Health
     * Connect strength records or repeated sync snapshots never double-count.
     *
     * @param sessions Raw completed strength workout summaries.
     */
    internal fun deduplicateStrengthSessions(
        sessions: List<CompletedStrengthWorkoutSummary>,
    ): List<CompletedStrengthWorkoutSummary> {
        val seenKeys = HashSet<String>()
        return sessions
            .sortedByDescending(CompletedStrengthWorkoutSummary::completedAtEpochMillis)
            .filter { summary ->
                val canonicalKey = summary.sessionId.trim().ifEmpty { summary.coachContext.sessionId.trim() }
                canonicalKey.isNotEmpty() && seenKeys.add(canonicalKey)
            }
    }

    /**
     * Collects all local and Health Connect identifiers associated with [strengthSessions].
     *
     * @param strengthSessions Deduplicated strength workout summaries.
     */
    private fun collectStrengthSessionIdentifiers(
        strengthSessions: List<CompletedStrengthWorkoutSummary>,
    ): Set<String> = buildSet {
        strengthSessions.forEach { session ->
            add(session.sessionId)
            add("hc-${session.sessionId}")
            add(session.coachContext.sessionId)
        }
    }

    /**
     * Filters out any [runs] entry whose canonical or alias IDs collide with [strengthIds].
     *
     * @param runs Analyzed Health Connect run sessions.
     * @param strengthIds Known app-written strength session identifiers.
     */
    private fun filterOutStrengthAliasedRuns(
        runs: List<AnalyzedRun>,
        strengthIds: Set<String>,
    ): List<AnalyzedRun> = runs.filter { run ->
        run.sessionId !in strengthIds && run.aliasSessionIds.none { alias -> alias in strengthIds }
    }

    /**
     * Aggregates total completed workouts (`Runs + Strength`) per ISO-week Monday.
     *
     * @param runs Deduplicated run sessions.
     * @param strengthSessions Deduplicated strength sessions.
     * @param zoneId Local [ZoneId] for Monday week resolution.
     */
    private fun buildWeeklySessionCounts(
        runs: List<AnalyzedRun>,
        strengthSessions: List<CompletedStrengthWorkoutSummary>,
        zoneId: ZoneId,
    ): Map<LocalDate, Int> {
        val counts = HashMap<LocalDate, Int>()
        runs.forEach { run ->
            val monday = resolveIsoMonday(run.startTimeEpochMillis, zoneId)
            counts[monday] = (counts[monday] ?: 0) + 1
        }
        strengthSessions.forEach { session ->
            val monday = resolveIsoMonday(session.completedAtEpochMillis, zoneId)
            counts[monday] = (counts[monday] ?: 0) + 1
        }
        return counts
    }

    /**
     * Counts contiguous qualifying weeks (`count >= weeklyGoal`). If the current week has not yet
     * reached [weeklyGoal], preserves the streak accumulated up through last week (`currentMonday - 1w`).
     *
     * @param currentMonday Monday [LocalDate] of the active week.
     * @param weeklyCountsByMonday Total hybrid sessions keyed by week Monday.
     * @param weeklyGoal Required workouts per week.
     */
    internal fun computeConsecutiveStreakWeeks(
        currentMonday: LocalDate,
        weeklyCountsByMonday: Map<LocalDate, Int>,
        weeklyGoal: Int,
    ): Int {
        if (weeklyGoal <= 0) return 0
        val currentMet = (weeklyCountsByMonday[currentMonday] ?: 0) >= weeklyGoal
        var cursor = if (currentMet) currentMonday else currentMonday.minusWeeks(ONE_WEEK_STEP)
        var streak = 0
        while (streak < MAX_STREAK_LOOKBACK_WEEKS) {
            val count = weeklyCountsByMonday[cursor] ?: 0
            if (count < weeklyGoal) break
            streak += 1
            cursor = cursor.minusWeeks(ONE_WEEK_STEP)
        }
        return streak
    }

    /**
     * Inspects [completedStrengthSessions] within `0..36h` (or `0..48h` when that session followed
     * an `11d+` lower-body layoff gap) for Heavy Squat or Heavy Deadlift exposure.
     *
     * @param completedStrengthSessions Deduplicated strength sessions ordered newest first.
     * @param settings Current [UserSettings] supplying Zone 2 floor and ceiling BPM.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    internal fun detectLowerBodyFatigueWarning(
        completedStrengthSessions: List<CompletedStrengthWorkoutSummary>,
        settings: UserSettings,
        nowEpochMillis: Long,
    ): LowerBodyFatigueWarning? {
        val normalWindowMillis = FATIGUE_GUARDRAIL_MAX_HOURS * MILLIS_PER_HOUR
        val extendedWindowMillis = EXTENDED_REENTRY_GUARDRAIL_MAX_HOURS * MILLIS_PER_HOUR
        val recentHeavyLower = completedStrengthSessions.firstOrNull { session ->
            val elapsedMillis = nowEpochMillis - session.completedAtEpochMillis
            elapsedMillis in 0L..extendedWindowMillis && isHeavySquatOrDeadliftSession(session)
        } ?: return null

        val isExtendedReEntry = followedLayoffGapBefore(recentHeavyLower, completedStrengthSessions)
        val activeWindowMillis = if (isExtendedReEntry) extendedWindowMillis else normalWindowMillis
        val elapsedMillis = nowEpochMillis - recentHeavyLower.completedAtEpochMillis
        if (elapsedMillis !in 0L..activeWindowMillis) return null

        val elapsedHours = (elapsedMillis / MILLIS_PER_HOUR).toInt()
        val isPeakWindow = elapsedHours >= PEAK_SORENESS_START_HOURS
        val recoveryCeiling = (settings.zone2CeilingBpm - RECOVERY_CEILING_OFFSET_BPM)
            .coerceAtLeast(settings.zone2FloorBpm + MIN_ZONE_BAND_SPAN_BPM)
        return LowerBodyFatigueWarning(
            triggerWorkoutTitle = recentHeavyLower.title,
            hoursSinceLift = elapsedHours,
            isPeakSorenessWindow = isPeakWindow,
            suggestedRecoveryCeilingBpm = recoveryCeiling,
            guidanceMessage = buildFatigueGuidanceMessage(
                workoutTitle = recentHeavyLower.title,
                hoursSinceLift = elapsedHours,
                recoveryCeilingBpm = recoveryCeiling,
                isExtendedReEntry = isExtendedReEntry,
            ),
            isExtendedReEntryWindow = isExtendedReEntry,
        )
    }

    /**
     * Returns `true` when [session] was preceded by at least an `11`-day gap since the previous
     * heavy lower-body or same-template session.
     *
     * @param session Latest heavy lower-body workout.
     * @param allSessions Deduplicated completed strength sessions.
     */
    private fun followedLayoffGapBefore(
        session: CompletedStrengthWorkoutSummary,
        allSessions: List<CompletedStrengthWorkoutSummary>,
    ): Boolean {
        val priorComparable = allSessions
            .asSequence()
            .filter { prior ->
                prior.sessionId != session.sessionId &&
                    prior.completedAtEpochMillis < session.completedAtEpochMillis &&
                    (prior.sourceTemplateId == session.sourceTemplateId || isHeavySquatOrDeadliftSession(prior))
            }
            .maxByOrNull(CompletedStrengthWorkoutSummary::completedAtEpochMillis)
            ?: return false
        val gapMillis = session.completedAtEpochMillis - priorComparable.completedAtEpochMillis
        return gapMillis >= REENTRY_GAP_THRESHOLD_DAYS * MILLIS_PER_DAY
    }

    /**
     * Determines whether [session] represents a Heavy Squat or Heavy Deadlift lower-body stimulus
     * capable of elevating aerobic heart rate over the ensuing `24–36` hours.
     *
     * @param session Completed strength session to inspect.
     */
    internal fun isHeavySquatOrDeadliftSession(session: CompletedStrengthWorkoutSummary): Boolean {
        if (session.isTimedCircuit) return false
        if (session.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT ||
            session.sourceTemplateId == StrengthSeedCatalog.TEMPLATE_HEAVY_DEADLIFT
        ) {
            return session.completedSetCount > 0
        }
        val lowerTitle = session.title.lowercase()
        if (("squat" in lowerTitle || "deadlift" in lowerTitle) && session.completedSetCount > 0) {
            return true
        }
        return hasHeavySquatOrHingeExerciseBlock(session)
    }

    /**
     * Checks whether [session]'s logged exercises include a primary `Top` lower-body compound or
     * heavy multi-set `Squat`/`Hinge` block (`>= 95 lb` or primary squat/deadlift movement).
     *
     * @param session Completed strength workout summary.
     */
    private fun hasHeavySquatOrHingeExerciseBlock(session: CompletedStrengthWorkoutSummary): Boolean =
        session.coachContext.exercises.any { exercise ->
            val isLowerPattern = isLowerBodyPatternLabel(exercise.movementPattern)
            if (!isLowerPattern || exercise.sets.isEmpty()) return@any false
            val hasTopSet = exercise.sets.any { set -> set.setTypeLabel.equals("Top", ignoreCase = true) }
            val nameLower = exercise.exerciseName.lowercase()
            val isPrimaryBarbellLift = "squat" in nameLower || "deadlift" in nameLower
            val hasHeavyMultiSetLoad = exercise.sets.size >= MIN_HEAVY_LOWER_WORKING_SETS &&
                exercise.sets.any { set -> set.weightLbs >= HEAVY_COMPOUND_LOAD_THRESHOLD_LBS }
            hasTopSet || (isPrimaryBarbellLift && hasHeavyMultiSetLoad)
        }

    /**
     * Returns `true` if [patternLabel] maps to [MovementPattern.SQUAT] or [MovementPattern.HINGE].
     *
     * @param patternLabel Display label or enum name stored on `StrengthExerciseCoachSummary`.
     */
    private fun isLowerBodyPatternLabel(patternLabel: String): Boolean {
        val trimmed = patternLabel.trim()
        return trimmed.equals(MovementPattern.SQUAT.displayLabel, ignoreCase = true) ||
            trimmed.equals(MovementPattern.HINGE.displayLabel, ignoreCase = true) ||
            trimmed.equals(MovementPattern.SQUAT.name, ignoreCase = true) ||
            trimmed.equals(MovementPattern.HINGE.name, ignoreCase = true)
    }

    /**
     * Formats concise sports-science guidance for running after a heavy lower-body session.
     *
     * @param workoutTitle Title of the recent lower-body session.
     * @param hoursSinceLift Whole hours elapsed since completion.
     * @param recoveryCeilingBpm Suggested conservative HR ceiling in BPM.
     * @param isExtendedReEntry `true` when the lift followed an `11d+` layoff gap.
     */
    private fun buildFatigueGuidanceMessage(
        workoutTitle: String,
        hoursSinceLift: Int,
        recoveryCeilingBpm: Int,
        isExtendedReEntry: Boolean = false,
    ): String {
        val windowLine = if (isExtendedReEntry) {
            "First session back — soreness peaks later (24–48h recovery window)."
        } else {
            "24–36h lower-body recovery window."
        }
        return "$workoutTitle logged ${hoursSinceLift}h ago ($windowLine) " +
            "Residual quad/posterior fatigue can raise HR +3–5 BPM — use brisk walk breaks or cap today's " +
            "easy run near $recoveryCeilingBpm BPM."
    }

    /**
     * Resolves the Monday [LocalDate] anchoring the ISO week containing [epochMillis] in [zoneId].
     *
     * @param epochMillis UTC epoch timestamp in milliseconds.
     * @param zoneId Target [ZoneId].
     */
    private fun resolveIsoMonday(
        epochMillis: Long,
        zoneId: ZoneId,
    ): LocalDate = Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .toLocalDate()
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
