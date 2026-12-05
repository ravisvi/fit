package com.ravi.fit.domain.hybrid

import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Selectable ISO Monday–Sunday week window. @property label Filter chip label. */
enum class WeeklySnapshotPeriod(val label: String) {
    /** Active Monday–Sunday week. */
    THIS_WEEK("This Week"),
    /** Immediately preceding Monday–Sunday week. */
    LAST_WEEK("Last Week"),
}

/**
 * Top weekly performance row for a single strength movement.
 * @property exerciseName Exercise display name.
 * @property bestSetSummary Formatted load × reps/seconds and optional RIR.
 * @property estimatedOneRepMaxLbs Best Epley 1RM in pounds, or `null`.
 */
data class WeeklyTopLiftHighlight(
    val exerciseName: String,
    val bestSetSummary: String,
    val estimatedOneRepMaxLbs: Double? = null,
)

/**
 * Card 1 ("Week Wrapped" — Emerald) hybrid adherence & streak metrics.
 * @property isoDateRangeLabel Monday–Sunday date span (e.g., `"Nov 30 – Dec 6"`).
 * @property completedWorkouts Total deduplicated workouts in the week.
 * @property weeklyGoalSessions Configured weekly workout target.
 * @property adherencePercent Whole-number adherence percentage (`0..100+`).
 * @property consecutiveGoalWeeks Contiguous qualifying weeks ending at or before this week.
 * @property gateTargetWeeks Consistency milestone target (`3` weeks).
 * @property totalActiveMinutes Combined run and strength minutes logged.
 * @property runCount Deduplicated aerobic runs in the week.
 * @property strengthCount Deduplicated strength sessions in the week.
 */
data class WeeklyConsistencyCardData(
    val isoDateRangeLabel: String,
    val completedWorkouts: Int,
    val weeklyGoalSessions: Int,
    val adherencePercent: Int,
    val consecutiveGoalWeeks: Int,
    val gateTargetWeeks: Int,
    val totalActiveMinutes: Int,
    val runCount: Int,
    val strengthCount: Int,
)

/**
 * Card 2 ("Aerobic Engine" — Cobalt) Zone 2, Efficiency Factor, durability, and drift metrics.
 * @property runCount Deduplicated runs completed in the week.
 * @property totalDistanceKm Total distance covered in kilometers.
 * @property totalDurationSeconds Total running duration in seconds.
 * @property totalZone2Minutes Cumulative Zone 2 minutes across the week's runs.
 * @property zone2PercentOfTracked Weighted integer percentage of tracked HR time inside Zone 2.
 * @property meanEfficiencyFactor Mean Efficiency Factor (`m/min ÷ BPM`), or `null`.
 * @property meanRunningPercent Mean run-vs-walk durability (`% Running`), or `null`.
 * @property bestContinuousZone2Minutes Longest unbroken Zone 2 streak in minutes.
 * @property meanDriftPercent Mean cardiac drift (`Pa:HR %`), or `null`.
 * @property zone2WindowLabel Formatted Zone 2 BPM window (e.g., `"126–144 BPM"`).
 */
data class WeeklyAerobicCardData(
    val runCount: Int,
    val totalDistanceKm: Double,
    val totalDurationSeconds: Long,
    val totalZone2Minutes: Int,
    val zone2PercentOfTracked: Int,
    val meanEfficiencyFactor: Double?,
    val meanRunningPercent: Int?,
    val bestContinuousZone2Minutes: Int,
    val meanDriftPercent: Double?,
    val zone2WindowLabel: String,
)

/**
 * Card 3 ("Strength & Overload" — Amber / Coral) volume, top lifts, and readiness note.
 * @property sessionCount Deduplicated strength or circuit sessions in the week.
 * @property totalWorkingSets Total checked-off sets across weekly strength sessions.
 * @property totalVolumeLbs Cumulative tonnage (`weightLbs × reps`) in pounds.
 * @property topHighlights Up to 3 top exercise performances ranked by Epley 1RM and load.
 * @property readinessNote Hybrid recovery note or empty-state guidance.
 */
data class WeeklyStrengthCardData(
    val sessionCount: Int,
    val totalWorkingSets: Int,
    val totalVolumeLbs: Double,
    val topHighlights: List<WeeklyTopLiftHighlight>,
    val readinessNote: String,
)

/**
 * Complete 3-card weekly trainer snapshot plus plain-text caption for an ISO week.
 * @property period Selected [WeeklySnapshotPeriod].
 * @property weekStartDate Monday [LocalDate] anchoring the ISO week.
 * @property weekEndDate Sunday [LocalDate] closing the ISO week.
 * @property consistency Card 1 hybrid consistency payload.
 * @property aerobic Card 2 aerobic engine payload.
 * @property strength Card 3 strength overload payload.
 * @property trainerShareCaption Concise plain-text summary paired with exported PNG images.
 */
data class WeeklyHybridSnapshot(
    val period: WeeklySnapshotPeriod,
    val weekStartDate: LocalDate,
    val weekEndDate: LocalDate,
    val consistency: WeeklyConsistencyCardData,
    val aerobic: WeeklyAerobicCardData,
    val strength: WeeklyStrengthCardData,
    val trainerShareCaption: String,
)

/** Pure aggregator compiling deduplicated runs & strength sessions into Monday–Sunday Wrapped snapshots. */
object WeeklySnapshotAggregator {
    private const val DAYS_TO_WEEK_END = 6L
    private const val ONE_WEEK_STEP = 1L
    private const val SECONDS_PER_MINUTE = 60L
    private const val METERS_PER_KM = 1000.0
    private const val PERCENT_SCALE = 100
    private const val MAX_HIGHLIGHTS = 3
    private const val WEIGHT_EPSILON = 0.01
    private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    /**
     * Builds a [WeeklyHybridSnapshot] for [period] using deduplicated [runs] and [completedStrengthSessions].
     * @param runs Analyzed Health Connect runs.
     * @param completedStrengthSessions Completed Room strength sessions.
     * @param settings Current [UserSettings] providing weekly goal and Zone 2 BPM bounds.
     * @param period Target [WeeklySnapshotPeriod] (`THIS_WEEK` or `LAST_WEEK`).
     * @param nowEpochMillis Reference UTC epoch milliseconds.
     * @param zoneId Local [ZoneId] anchoring ISO Monday–Sunday weeks.
     */
    fun buildSnapshot(
        runs: List<AnalyzedRun>,
        completedStrengthSessions: List<CompletedStrengthWorkoutSummary>,
        settings: UserSettings,
        period: WeeklySnapshotPeriod,
        nowEpochMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WeeklyHybridSnapshot {
        val uniqueStrength = HybridReadinessAnalyzer.deduplicateStrengthSessions(completedStrengthSessions)
        val strengthIds = uniqueStrength.flatMap { listOf(it.sessionId, "hc-${it.sessionId}", it.coachContext.sessionId) }.toSet()
        val cleanRuns = runs.filter { r -> r.sessionId !in strengthIds && r.aliasSessionIds.none { it in strengthIds } }
        val currentMonday = resolveIsoMonday(nowEpochMillis, zoneId)
        val targetMonday = if (period == WeeklySnapshotPeriod.THIS_WEEK) currentMonday else currentMonday.minusWeeks(ONE_WEEK_STEP)
        val targetSunday = targetMonday.plusDays(DAYS_TO_WEEK_END)
        val weekRuns = cleanRuns.filter { resolveIsoMonday(it.startTimeEpochMillis, zoneId) == targetMonday }
        val weekStrength = uniqueStrength.filter { resolveIsoMonday(it.completedAtEpochMillis, zoneId) == targetMonday }
        val countsByMonday = buildWeeklyCounts(cleanRuns, uniqueStrength, zoneId)
        val streak = HybridReadinessAnalyzer.computeConsecutiveStreakWeeks(targetMonday, countsByMonday, settings.weeklyGoalSessions)
        val consistency = buildConsistency(targetMonday, targetSunday, weekRuns, weekStrength, settings, streak)
        val aerobic = buildAerobic(weekRuns, settings)
        val strength = buildStrength(period, weekStrength, weekRuns.size, uniqueStrength, settings, nowEpochMillis)
        return WeeklyHybridSnapshot(period, targetMonday, targetSunday, consistency, aerobic, strength, buildCaption(consistency, aerobic, strength))
    }

    /** Formats [pounds] cleanly without trailing `.0` when integral. @param pounds Weight or tonnage in lbs. */
    fun formatWholeOrHalfLbs(pounds: Double): String {
        if (!pounds.isFinite() || pounds <= 0.0) return "0"
        val rounded = pounds.roundToInt()
        return if (abs(pounds - rounded) < WEIGHT_EPSILON) String.format(Locale.US, "%,d", rounded) else String.format(Locale.US, "%,.1f", pounds)
    }

    /** Counts total workouts per ISO Monday across [runs] and [strength]. @param runs Deduplicated runs. @param strength Deduplicated strength. @param zoneId Zone. */
    private fun buildWeeklyCounts(runs: List<AnalyzedRun>, strength: List<CompletedStrengthWorkoutSummary>, zoneId: ZoneId): Map<LocalDate, Int> {
        val counts = HashMap<LocalDate, Int>()
        runs.forEach { val m = resolveIsoMonday(it.startTimeEpochMillis, zoneId); counts[m] = (counts[m] ?: 0) + 1 }
        strength.forEach { val m = resolveIsoMonday(it.completedAtEpochMillis, zoneId); counts[m] = (counts[m] ?: 0) + 1 }
        return counts
    }

    /** Assembles Card 1 metrics. @param start Week Monday. @param end Week Sunday. @param runs Week runs. @param strength Week lifts. @param settings Settings. @param streak Streak weeks. */
    private fun buildConsistency(start: LocalDate, end: LocalDate, runs: List<AnalyzedRun>, strength: List<CompletedStrengthWorkoutSummary>, settings: UserSettings, streak: Int): WeeklyConsistencyCardData {
        val completed = runs.size + strength.size
        val goal = settings.weeklyGoalSessions
        val adherence = if (goal > 0) ((completed * PERCENT_SCALE) / goal).coerceAtLeast(0) else 0
        val totalSec = runs.sumOf { it.durationSeconds.coerceAtLeast(0L) } + strength.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        return WeeklyConsistencyCardData(
            isoDateRangeLabel = "${start.format(DATE_FMT)} – ${end.format(DATE_FMT)}",
            completedWorkouts = completed, weeklyGoalSessions = goal, adherencePercent = adherence,
            consecutiveGoalWeeks = streak, gateTargetWeeks = HybridTodaySummary.DEFAULT_GATE_TARGET_WEEKS,
            totalActiveMinutes = (totalSec / SECONDS_PER_MINUTE).toInt(), runCount = runs.size, strengthCount = strength.size,
        )
    }

    /** Assembles Card 2 metrics. @param runs Week runs. @param settings User settings. */
    private fun buildAerobic(runs: List<AnalyzedRun>, settings: UserSettings): WeeklyAerobicCardData {
        val distKm = runs.sumOf { (it.distanceMeters ?: 0.0).coerceAtLeast(0.0) } / METERS_PER_KM
        val totalSec = runs.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val z2Sec = runs.sumOf { it.zoneBreakdown.inZone2Seconds.coerceAtLeast(0L) }
        val trackedSec = runs.sumOf { it.zoneBreakdown.totalTrackedSeconds.coerceAtLeast(0L) }
        val z2Pct = if (trackedSec > 0L) ((z2Sec * 100.0) / trackedSec).roundToInt().coerceIn(0, PERCENT_SCALE) else 0
        val efs = runs.mapNotNull { it.efficiencyFactor?.takeIf { ef -> ef.isFinite() && ef > 0.0 } }
        val runPcts = runs.mapNotNull { it.runWalkDurability?.runningPercent }
        val drifts = runs.mapNotNull { it.cardiacDrift?.driftPercent?.takeIf(Double::isFinite) }
        val bestZ2Sec = runs.maxOfOrNull { it.longestContinuousZone2Seconds } ?: 0L
        return WeeklyAerobicCardData(
            runCount = runs.size, totalDistanceKm = distKm, totalDurationSeconds = totalSec,
            totalZone2Minutes = (z2Sec / SECONDS_PER_MINUTE).toInt(), zone2PercentOfTracked = z2Pct,
            meanEfficiencyFactor = if (efs.isNotEmpty()) efs.average() else null,
            meanRunningPercent = if (runPcts.isNotEmpty()) runPcts.average().roundToInt() else null,
            bestContinuousZone2Minutes = (bestZ2Sec / SECONDS_PER_MINUTE).toInt(),
            meanDriftPercent = if (drifts.isNotEmpty()) drifts.average() else null,
            zone2WindowLabel = "${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM",
        )
    }

    /** Assembles Card 3 metrics. @param period Selected period. @param weekStrength Week lifts. @param weekRuns Week run count. @param allStrength All lifts. @param settings Settings. @param nowMillis Clock. */
    private fun buildStrength(period: WeeklySnapshotPeriod, weekStrength: List<CompletedStrengthWorkoutSummary>, weekRuns: Int, allStrength: List<CompletedStrengthWorkoutSummary>, settings: UserSettings, nowMillis: Long): WeeklyStrengthCardData {
        val sets = weekStrength.sumOf { it.completedSetCount.coerceAtLeast(0) }
        val volume = weekStrength.sumOf { it.totalVolumeLbs.coerceAtLeast(0.0) }
        val fatigue = if (period == WeeklySnapshotPeriod.THIS_WEEK) HybridReadinessAnalyzer.detectLowerBodyFatigueWarning(allStrength, settings, nowMillis) else null
        val note = when {
            fatigue != null -> "Recovery guardrail: ${fatigue.triggerWorkoutTitle} ${fatigue.hoursSinceLift}h ago (cap ≤ ${fatigue.suggestedRecoveryCeilingBpm} BPM)"
            weekStrength.isEmpty() -> "Log a strength or circuit session to populate sets, tonnage, and top lifts."
            weekRuns > 0 -> "Balanced hybrid week: ${weekStrength.size} lift + $weekRuns run sessions logged."
            else -> "$sets working sets completed across ${weekStrength.size} session(s)."
        }
        return WeeklyStrengthCardData(weekStrength.size, sets, volume, extractTopLifts(weekStrength), note)
    }

    /** Extracts top 3 exercise performances across [sessions]. @param sessions Week strength sessions. */
    private fun extractTopLifts(sessions: List<CompletedStrengthWorkoutSummary>): List<WeeklyTopLiftHighlight> {
        val best = LinkedHashMap<String, Pair<Double, WeeklyTopLiftHighlight>>()
        sessions.forEach { session ->
            session.coachContext.exercises.forEach { ex ->
                val scored = bestSetForExercise(ex) ?: return@forEach
                val prev = best[ex.exerciseName]
                if (prev == null || scored.first > prev.first) best[ex.exerciseName] = scored
            }
        }
        return best.values.sortedByDescending { it.first }.take(MAX_HIGHLIGHTS).map { it.second }
    }

    /** Selects the strongest set in [exercise] and returns its ranking score + highlight. @param exercise Logged exercise. */
    private fun bestSetForExercise(exercise: StrengthExerciseCoachSummary): Pair<Double, WeeklyTopLiftHighlight>? {
        val pool = exercise.sets.filterNot { it.setTypeLabel.equals("Warm-up", ignoreCase = true) }.ifEmpty { exercise.sets }
        val top = pool.maxByOrNull(::scoreSet) ?: return null
        return scoreSet(top) to WeeklyTopLiftHighlight(exercise.exerciseName, formatSetSummary(top), top.estimatedOneRepMaxLbs)
    }

    /** Computes deterministic ranking score for [set]. @param set Logged set summary. */
    private fun scoreSet(set: StrengthSetCoachSummary): Double =
        (set.estimatedOneRepMaxLbs ?: set.weightLbs) * 1_000.0 + set.weightLbs * 10.0 + set.repsOrSeconds

    /** Formats a set summary string (e.g., `"225 lb × 5 @ RIR 2"`). @param set Top logged set. */
    private fun formatSetSummary(set: StrengthSetCoachSummary): String {
        val rir = set.rir?.let { " @ RIR $it" }.orEmpty()
        if (set.isTimedSet == true) return if (set.weightLbs > 0.0) "${formatWholeOrHalfLbs(set.weightLbs)} lb × ${set.repsOrSeconds}s" else "${set.repsOrSeconds}s"
        return if (set.weightLbs <= 0.0) "BW × ${set.repsOrSeconds}$rir" else "${formatWholeOrHalfLbs(set.weightLbs)} lb × ${set.repsOrSeconds}$rir"
    }

    /** Builds concise plain-text caption for trainers. @param c Consistency. @param a Aerobic. @param s Strength. */
    private fun buildCaption(c: WeeklyConsistencyCardData, a: WeeklyAerobicCardData, s: WeeklyStrengthCardData): String {
        val dist = String.format(Locale.US, "%.1f km", a.totalDistanceKm)
        val ef = RunFormatters.formatEfficiencyFactor(a.meanEfficiencyFactor)
        return "SimplyFit Week Wrapped (${c.isoDateRangeLabel}): ${c.completedWorkouts}/${c.weeklyGoalSessions} workouts " +
            "(${c.adherencePercent}% · ${c.consecutiveGoalWeeks}w streak) | Runs: ${a.runCount} ($dist, ${a.zone2PercentOfTracked}% Z2, EF $ef) | " +
            "Strength: ${s.sessionCount} (${s.totalWorkingSets} sets, ${formatWholeOrHalfLbs(s.totalVolumeLbs)} lb)"
    }

    /** Resolves Monday anchoring the ISO week for [epochMillis] in [zoneId]. @param epochMillis Timestamp. @param zoneId Zone. */
    private fun resolveIsoMonday(epochMillis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
