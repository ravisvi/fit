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
 * Complete per-exercise summary inside a logged strength session covering both compounds and accessories.
 *
 * @property exerciseName Exercise display name (e.g., `"Barbell Back Squat"`, `"Face Pulls"`).
 * @property movementPattern Biomechanical movement pattern label (e.g., `"Squat"`, `"Pull"`).
 * @property setCount Number of completed working/top sets (or total sets if only warm-up/timed sets exist).
 * @property summaryLine Compact tabular load/reps/sets/RIR summary (e.g., `"35 lb × 15 × 3 · RIR 2"`).
 * @property isCompound `true` for primary compound movements or exercises containing a `"Top"` set.
 * @property estimatedOneRepMaxLbs Highest Epley 1RM among non-warm-up sets in pounds, or `null`.
 */
data class WeeklySessionExerciseBreakdown(
    val exerciseName: String,
    val movementPattern: String,
    val setCount: Int,
    val summaryLine: String,
    val isCompound: Boolean = false,
    val estimatedOneRepMaxLbs: Double? = null,
)

/**
 * Per-session strength breakdown preserving every performed exercise (compounds and accessories)
 * for trainer calibration and Story Deck rendering.
 *
 * @property sessionId Unique completed workout session ID.
 * @property sessionDateLabel Short weekday and date label (e.g., `"Wed Dec 2"`).
 * @property templateTitle Workout or template display title (e.g., `"Heavy Squat Based"`).
 * @property isTimedCircuit `true` when the session was executed as a timed circuit.
 * @property durationMinutes Rounded-down whole session duration in minutes.
 * @property totalSets Total completed sets logged across the session.
 * @property totalVolumeLbs Cumulative session tonnage (`weightLbs × reps`) in pounds.
 * @property exercises Ordered list of ALL performed exercises (compounds and accessories).
 * @property athleteNotes Optional athlete post-session notes.
 */
data class WeeklyStrengthSessionBreakdown(
    val sessionId: String,
    val sessionDateLabel: String,
    val templateTitle: String,
    val isTimedCircuit: Boolean,
    val durationMinutes: Int,
    val totalSets: Int,
    val totalVolumeLbs: Double,
    val exercises: List<WeeklySessionExerciseBreakdown>,
    val athleteNotes: String = "",
)

/**
 * Lower-body neuromuscular fatigue & recovery calibration timing relative to recent heavy Squat/Deadlift work.
 *
 * @property statusTitle Short headline status (e.g., `"24–36h Recovery Window"`, `"Legs Cleared"`).
 * @property detailSummary Full trainer-facing timing and Zone 2 cap recommendation.
 * @property triggerWorkoutTitle Most recent heavy lower-body workout title, if any.
 * @property hoursSinceLastHeavyLower Elapsed whole hours since the latest heavy lower-body session, or `null`.
 * @property suggestedRecoveryCeilingBpm Suggested easy-run HR ceiling in BPM.
 * @property isGuardrailActive `true` when the athlete is currently inside the `36h` (or `48h` re-entry) window.
 * @property isExtendedReentryWindow `true` when an `11d+` layoff extended the recovery guardrail to `48h`.
 */
data class WeeklyLowerBodyReadiness(
    val statusTitle: String,
    val detailSummary: String,
    val triggerWorkoutTitle: String? = null,
    val hoursSinceLastHeavyLower: Int? = null,
    val suggestedRecoveryCeilingBpm: Int? = null,
    val isGuardrailActive: Boolean = false,
    val isExtendedReentryWindow: Boolean = false,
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
 * Card 3 ("Strength & Overload" — Amber / Coral) volume, top lifts, readiness, and full session ledger.
 * @property sessionCount Deduplicated strength or circuit sessions in the week.
 * @property totalWorkingSets Total checked-off sets across weekly strength sessions.
 * @property totalVolumeLbs Cumulative tonnage (`weightLbs × reps`) in pounds.
 * @property topHighlights Up to 3 top exercise performances ranked by Epley 1RM and load.
 * @property readinessNote Hybrid recovery note or empty-state guidance.
 * @property sessions Chronological per-session breakdowns containing ALL compound and accessory exercises.
 * @property lowerBodyReadiness Structured lower-body fatigue/readiness calibration timing, if evaluated.
 */
data class WeeklyStrengthCardData(
    val sessionCount: Int,
    val totalWorkingSets: Int,
    val totalVolumeLbs: Double,
    val topHighlights: List<WeeklyTopLiftHighlight>,
    val readinessNote: String,
    val sessions: List<WeeklyStrengthSessionBreakdown> = emptyList(),
    val lowerBodyReadiness: WeeklyLowerBodyReadiness? = null,
)

/**
 * Complete weekly trainer snapshot plus plain-text caption for an ISO week.
 * @property period Selected [WeeklySnapshotPeriod].
 * @property weekStartDate Monday [LocalDate] anchoring the ISO week.
 * @property weekEndDate Sunday [LocalDate] closing the ISO week.
 * @property consistency Card 1 hybrid consistency payload.
 * @property aerobic Card 2 aerobic engine payload.
 * @property strength Card 3 strength overload & full session breakdown payload.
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

/** Pure aggregator compiling deduplicated runs & strength sessions into Monday–Sunday Wrapped & Trainer Brief snapshots. */
object WeeklySnapshotAggregator {
    private const val DAYS_TO_WEEK_END = 6L
    private const val ONE_WEEK_STEP = 1L
    private const val SECONDS_PER_MINUTE = 60L
    private const val MILLIS_PER_HOUR = 3_600_000L
    private const val RECENT_LOWER_BODY_LOOKBACK_HOURS = 168
    private const val METERS_PER_KM = 1000.0
    private const val PERCENT_SCALE = 100
    private const val MAX_HIGHLIGHTS = 3
    private const val WEIGHT_EPSILON = 0.01
    private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val SESSION_DATE_FMT = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)

    private val ACCESSORY_TOKENS = listOf(
        "curl", "extension", "pushdown", "lateral raise", "calf", "face pull",
        "leg raise", "knee raise", "hollow", "plank", "twist", "carry", "carries",
    )
    private val COMPOUND_TOKENS = listOf(
        "squat", "deadlift", "rdl", "bench", "press", "dip", "pull-up", "pullup",
        "pulldown", "row",
    )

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
        val weekStrength = uniqueStrength
            .filter { resolveIsoMonday(it.completedAtEpochMillis, zoneId) == targetMonday }
            .sortedBy(CompletedStrengthWorkoutSummary::completedAtEpochMillis)
        val countsByMonday = buildWeeklyCounts(cleanRuns, uniqueStrength, zoneId)
        val streak = HybridReadinessAnalyzer.computeConsecutiveStreakWeeks(targetMonday, countsByMonday, settings.weeklyGoalSessions)
        val consistency = buildConsistency(targetMonday, targetSunday, weekRuns, weekStrength, settings, streak)
        val aerobic = buildAerobic(weekRuns, settings)
        val strength = buildStrength(period, weekStrength, weekRuns.size, uniqueStrength, settings, nowEpochMillis, zoneId)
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

    /** Assembles Card 3 metrics, readiness calibration, and full per-session exercise breakdowns. */
    private fun buildStrength(
        period: WeeklySnapshotPeriod,
        weekStrength: List<CompletedStrengthWorkoutSummary>,
        weekRuns: Int,
        allStrength: List<CompletedStrengthWorkoutSummary>,
        settings: UserSettings,
        nowMillis: Long,
        zoneId: ZoneId,
    ): WeeklyStrengthCardData {
        val sets = weekStrength.sumOf { it.completedSetCount.coerceAtLeast(0) }
        val volume = weekStrength.sumOf { it.totalVolumeLbs.coerceAtLeast(0.0) }
        val readiness = buildLowerBodyReadiness(period, allStrength, settings, nowMillis)
        val note = when {
            readiness.isGuardrailActive -> "Recovery guardrail: ${readiness.detailSummary}"
            weekStrength.isEmpty() -> "Log a strength or circuit session to populate sets, tonnage, and exercise breakdown."
            weekRuns > 0 -> "Balanced hybrid week: ${weekStrength.size} lift + $weekRuns run sessions logged."
            else -> "$sets working sets completed across ${weekStrength.size} session(s)."
        }
        val sessionBreakdowns = weekStrength.map { session -> buildSessionBreakdown(session, zoneId) }
        return WeeklyStrengthCardData(
            sessionCount = weekStrength.size,
            totalWorkingSets = sets,
            totalVolumeLbs = volume,
            topHighlights = extractTopLifts(weekStrength),
            readinessNote = note,
            sessions = sessionBreakdowns,
            lowerBodyReadiness = readiness,
        )
    }

    /** Computes lower-body fatigue/readiness timing for Friday trainer calibration. */
    private fun buildLowerBodyReadiness(
        period: WeeklySnapshotPeriod,
        allStrength: List<CompletedStrengthWorkoutSummary>,
        settings: UserSettings,
        nowMillis: Long,
    ): WeeklyLowerBodyReadiness {
        if (period == WeeklySnapshotPeriod.LAST_WEEK) {
            return WeeklyLowerBodyReadiness(
                statusTitle = "Archived Week Review",
                detailSummary = "Completed Mon–Sun block · Zone 2 window ${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM",
                suggestedRecoveryCeilingBpm = settings.zone2CeilingBpm,
            )
        }
        val fatigue = HybridReadinessAnalyzer.detectLowerBodyFatigueWarning(allStrength, settings, nowMillis)
        if (fatigue != null) {
            val windowLabel = if (fatigue.isExtendedReEntryWindow) "48h Re-entry Window" else "24–36h Recovery Window"
            return WeeklyLowerBodyReadiness(
                statusTitle = windowLabel,
                detailSummary = "${fatigue.triggerWorkoutTitle} ${fatigue.hoursSinceLift}h ago · Cap Easy Runs ≤ ${fatigue.suggestedRecoveryCeilingBpm} BPM",
                triggerWorkoutTitle = fatigue.triggerWorkoutTitle,
                hoursSinceLastHeavyLower = fatigue.hoursSinceLift,
                suggestedRecoveryCeilingBpm = fatigue.suggestedRecoveryCeilingBpm,
                isGuardrailActive = true,
                isExtendedReentryWindow = fatigue.isExtendedReEntryWindow,
            )
        }
        val recentHeavy = allStrength
            .filter { it.completedAtEpochMillis <= nowMillis && HybridReadinessAnalyzer.isHeavySquatOrDeadliftSession(it) }
            .maxByOrNull(CompletedStrengthWorkoutSummary::completedAtEpochMillis)
        val hoursSince = recentHeavy?.let { ((nowMillis - it.completedAtEpochMillis) / MILLIS_PER_HOUR).toInt() }
        return if (recentHeavy != null && hoursSince != null && hoursSince <= RECENT_LOWER_BODY_LOOKBACK_HOURS) {
            WeeklyLowerBodyReadiness(
                statusTitle = "Legs Cleared",
                detailSummary = "${recentHeavy.title} ${hoursSince}h ago · Recovery cleared (Z2 ≤ ${settings.zone2CeilingBpm} BPM)",
                triggerWorkoutTitle = recentHeavy.title,
                hoursSinceLastHeavyLower = hoursSince,
                suggestedRecoveryCeilingBpm = settings.zone2CeilingBpm,
                isGuardrailActive = false,
            )
        } else {
            WeeklyLowerBodyReadiness(
                statusTitle = "Legs Fresh",
                detailSummary = "No recent heavy Squat/Deadlift fatigue · Full Zone 2 ≤ ${settings.zone2CeilingBpm} BPM",
                suggestedRecoveryCeilingBpm = settings.zone2CeilingBpm,
                isGuardrailActive = false,
            )
        }
    }

    /** Maps a completed strength [session] into a [WeeklyStrengthSessionBreakdown] preserving all exercises. */
    private fun buildSessionBreakdown(
        session: CompletedStrengthWorkoutSummary,
        zoneId: ZoneId,
    ): WeeklyStrengthSessionBreakdown {
        val dateLabel = Instant.ofEpochMilli(session.completedAtEpochMillis)
            .atZone(zoneId)
            .toLocalDate()
            .format(SESSION_DATE_FMT)
        val exercises = session.coachContext.exercises.map(::buildExerciseBreakdown)
        return WeeklyStrengthSessionBreakdown(
            sessionId = session.sessionId,
            sessionDateLabel = dateLabel,
            templateTitle = session.title.ifBlank { session.coachContext.templateTitle },
            isTimedCircuit = session.isTimedCircuit,
            durationMinutes = (session.durationSeconds.coerceAtLeast(0L) / SECONDS_PER_MINUTE).toInt(),
            totalSets = session.completedSetCount.coerceAtLeast(0),
            totalVolumeLbs = session.totalVolumeLbs.coerceAtLeast(0.0),
            exercises = exercises,
            athleteNotes = session.notes.trim(),
        )
    }

    /** Builds a full [WeeklySessionExerciseBreakdown] row for [exercise] without truncating accessories. */
    private fun buildExerciseBreakdown(exercise: StrengthExerciseCoachSummary): WeeklySessionExerciseBreakdown {
        val workingSets = workingOrFallbackSets(exercise)
        val best1Rm = workingSets.mapNotNull { it.estimatedOneRepMaxLbs }.maxOrNull()
        return WeeklySessionExerciseBreakdown(
            exerciseName = exercise.exerciseName,
            movementPattern = exercise.movementPattern,
            setCount = workingSets.size,
            summaryLine = formatExerciseSetSummary(workingSets),
            isCompound = isCompoundExercise(exercise),
            estimatedOneRepMaxLbs = best1Rm,
        )
    }

    /** Returns non-warm-up sets when present, otherwise preserves warm-up/timed sets so no exercise vanishes. */
    private fun workingOrFallbackSets(exercise: StrengthExerciseCoachSummary): List<StrengthSetCoachSummary> =
        exercise.sets.filterNot { it.setTypeLabel.equals("Warm-up", ignoreCase = true) }.ifEmpty { exercise.sets }

    /** Classifies [exercise] as a compound lift vs. accessory movement for visual hierarchy. */
    private fun isCompoundExercise(exercise: StrengthExerciseCoachSummary): Boolean {
        if (exercise.sets.any { it.setTypeLabel.equals("Top", ignoreCase = true) }) return true
        val lowerName = exercise.exerciseName.lowercase(Locale.US)
        if (ACCESSORY_TOKENS.any { token -> token in lowerName }) return false
        return COMPOUND_TOKENS.any { token -> token in lowerName }
    }

    /**
     * Groups consecutive identical sets into compact tabular `weight × reps × sets · RIR` chunks
     * (e.g., `"35 lb × 15 × 3 · RIR 2"`, `"225 lb × 5 + 185 × 8 × 2 · RIR 2"`, `"45s × 3"`).
     */
    internal fun formatExerciseSetSummary(sets: List<StrengthSetCoachSummary>): String {
        if (sets.isEmpty()) return "--"
        data class SetCluster(
            val weightLbs: Double,
            val repsOrSeconds: Int,
            val isTimed: Boolean,
            val count: Int,
            val rirs: List<Int>,
        )
        val clusters = mutableListOf<SetCluster>()
        sets.forEach { set ->
            val timed = set.isTimedSet == true
            val prev = clusters.lastOrNull()
            if (prev != null &&
                prev.isTimed == timed &&
                prev.repsOrSeconds == set.repsOrSeconds &&
                abs(prev.weightLbs - set.weightLbs) < WEIGHT_EPSILON
            ) {
                clusters[clusters.lastIndex] = prev.copy(
                    count = prev.count + 1,
                    rirs = prev.rirs + listOfNotNull(set.rir),
                )
            } else {
                clusters += SetCluster(set.weightLbs, set.repsOrSeconds, timed, 1, listOfNotNull(set.rir))
            }
        }
        val allDistinctRirs = sets.mapNotNull { it.rir }.distinct()
        val sharedSingleRir = allDistinctRirs.singleOrNull()
        val parts = clusters.mapIndexed { idx, cluster ->
            val unitSuffix = if (idx == 0) " lb" else ""
            val repsToken = if (cluster.isTimed) "${cluster.repsOrSeconds}s" else "${cluster.repsOrSeconds}"
            val base = when {
                cluster.isTimed && cluster.weightLbs <= 0.0 -> repsToken
                cluster.weightLbs <= 0.0 -> "BW × $repsToken"
                else -> "${formatWholeOrHalfLbs(cluster.weightLbs)}$unitSuffix × $repsToken"
            }
            val countSuffix = if (cluster.count > 1) " × ${cluster.count}" else ""
            val clusterRirSuffix = if (sharedSingleRir == null && cluster.rirs.isNotEmpty()) {
                val distinct = cluster.rirs.distinct()
                if (distinct.size == 1) " · RIR ${distinct.first()}" else " · RIR ${distinct.min()}–${distinct.max()}"
            } else {
                ""
            }
            "$base$countSuffix$clusterRirSuffix"
        }
        val trailingRir = sharedSingleRir?.let { " · RIR $it" }.orEmpty()
        return parts.joinToString(" + ") + trailingRir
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
        val pool = workingOrFallbackSets(exercise)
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
        return "SimplyFit Trainer Brief (${c.isoDateRangeLabel}): ${c.completedWorkouts}/${c.weeklyGoalSessions} workouts " +
            "(${c.adherencePercent}% · ${c.consecutiveGoalWeeks}w streak) | Runs: ${a.runCount} ($dist, ${a.zone2PercentOfTracked}% Z2, EF $ef) | " +
            "Strength: ${s.sessionCount} (${s.totalWorkingSets} sets, ${formatWholeOrHalfLbs(s.totalVolumeLbs)} lb)"
    }

    /** Resolves Monday anchoring the ISO week for [epochMillis] in [zoneId]. @param epochMillis Timestamp. @param zoneId Zone. */
    private fun resolveIsoMonday(epochMillis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
