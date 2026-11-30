package com.ravi.fit.domain.aerobic

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin sports-science engine that computes Zone 2 adherence, Aerobic Efficiency Factor
 * (`EF = Speed ÷ HR`), Cardiac Drift (`Pa:HR %`), Stage A 60-minute milestone progression, and
 * Stage B weekly 80/20 polarization balance.
 */
object AerobicAnalyzer {
    /** Minimum physiologically valid heart-rate reading accepted from optical/chest sensors. */
    const val MIN_VALID_BPM: Int = 30

    /** Maximum physiologically valid heart-rate reading accepted from optical/chest sensors. */
    const val MAX_VALID_BPM: Int = 240

    /** Maximum seconds credited to a single heart-rate sample interval across sensor dropouts. */
    const val MAX_SAMPLE_INTERVAL_SECONDS: Long = 60L

    /** Minimum total run duration (20 minutes) required to evaluate Cardiac Drift (`Pa:HR %`). */
    const val MIN_DRIFT_RUN_SECONDS: Long = 1200L

    /** Initial warm-up duration (5 minutes) excluded before splitting halves for Cardiac Drift. */
    const val WARMUP_EXCLUSION_SECONDS: Long = 300L

    /** Exclusive upper bound (`< 5.0%`) on `Pa:HR` decoupling considered aerobically coupled. */
    const val STABLE_DRIFT_THRESHOLD_PERCENT: Double = 5.0

    /** Continuous Zone 2 duration (60 minutes) required to unlock the Stage A base milestone. */
    const val MILESTONE_TARGET_SECONDS: Long = 3600L

    /** Weekly long-run duration growth factor (`+10%`) applied during build weeks. */
    const val PROGRESSION_MULTIPLIER: Double = 1.10

    /** Weekly long-run duration reduction factor (`-20%`) applied during deload weeks. */
    const val DELOAD_MULTIPLIER: Double = 0.80

    /** Number of consecutive active running weeks per mesocycle before triggering a deload. */
    const val DELOAD_WEEK_CADENCE: Int = 4

    private const val MILLIS_PER_SECOND: Long = 1000L
    private const val MILLIS_PER_SECOND_DOUBLE: Double = 1000.0
    private const val MAX_SAMPLE_INTERVAL_MILLIS: Long = MAX_SAMPLE_INTERVAL_SECONDS * MILLIS_PER_SECOND
    private const val SECONDS_PER_MINUTE: Long = 60L
    private const val SECONDS_PER_MINUTE_DOUBLE: Double = 60.0
    private const val METERS_PER_KILOMETER: Double = 1000.0
    private const val MIN_TAIL_SAMPLE_CREDIT_SECONDS: Long = 1L
    private const val MIN_TAIL_SAMPLE_CREDIT_MILLIS: Long = MIN_TAIL_SAMPLE_CREDIT_SECONDS * MILLIS_PER_SECOND
    private const val MIN_HALF_HR_SAMPLES: Int = 2
    private const val HALF_DIVISOR: Long = 2L
    private const val PERCENT_MULTIPLIER: Double = 100.0
    private const val FULL_PERCENT_INT: Int = 100
    private const val RECENT_PROGRESSION_WEEKS: Long = 4L
    private const val MIN_SUGGESTED_LONG_RUN_MINUTES: Int = 20
    private const val MAX_SUGGESTED_LONG_RUN_MINUTES: Int = 60
    private const val MIN_POLARIZED_EASY_PERCENT: Int = 75
    private const val ZERO_ELEVATION_METERS: Double = 0.0
    private const val DEFAULT_RUN_TITLE: String = "Outdoor Run"

    /**
     * Internal holder pairing time-in-zone totals with the longest unbroken Zone 2 streak.
     *
     * @property zoneBreakdown Aggregated seconds spent below, inside, and above Zone 2.
     * @property longestContinuousZone2Seconds Longest consecutive run of Zone 2 sample intervals.
     */
    private data class ZoneAnalysisResult(
        val zoneBreakdown: ZoneBreakdown,
        val longestContinuousZone2Seconds: Long,
    )

    /**
     * Analyzes a raw Health Connect run session into Zone 2 adherence, pace, Efficiency Factor,
     * post-warmup Cardiac Drift, per-kilometer splits, cadence, elevation, and run-walk durability.
     *
     * @param raw Raw run session boundaries, distance, and sensor sample streams.
     * @param floorBpm Lower inclusive BPM bound of the athlete's Zone 2 window.
     * @param ceilingBpm Upper inclusive BPM bound of the athlete's Zone 2 window.
     * @param runTag Athlete-assigned [RunTag] classification (defaults to [RunTag.EASY_Z2]).
     * @param notes Optional athlete notes attached to the session.
     */
    fun analyzeRun(
        raw: RawRunRecord,
        floorBpm: Int,
        ceilingBpm: Int,
        runTag: RunTag = RunTag.EASY_Z2,
        notes: String = "",
    ): AnalyzedRun {
        val safeFloorBpm = minOf(floorBpm, ceilingBpm)
        val safeCeilingBpm = maxOf(floorBpm, ceilingBpm)
        val durationSeconds = computeDurationSeconds(raw.startTimeEpochMillis, raw.endTimeEpochMillis)
        val validHrSamples = filterValidHeartRateSamples(raw)
        val validSpeedSamples = filterValidSpeedSamples(raw)
        val avgHeartRateBpm = computeAverageBpm(validHrSamples)
        val distanceSpeedMetersPerMin = computeDistanceSpeedMetersPerMinute(raw.distanceMeters, durationSeconds)
        val overallSpeedMetersPerMin = distanceSpeedMetersPerMin ?: computeMeanSpeedMetersPerMinute(validSpeedSamples)
        val zoneResult = computeZoneAnalysis(validHrSamples, raw.endTimeEpochMillis, durationSeconds, safeFloorBpm, safeCeilingBpm)
        return AnalyzedRun(
            sessionId = raw.sessionId,
            displayTitle = resolveDisplayTitle(raw.title),
            startTimeEpochMillis = raw.startTimeEpochMillis,
            durationSeconds = durationSeconds,
            distanceMeters = raw.distanceMeters,
            avgPaceSecondsPerKm = computeAveragePaceSecondsPerKm(raw.distanceMeters, durationSeconds),
            avgHeartRateBpm = avgHeartRateBpm,
            maxHeartRateBpm = validHrSamples.maxOfOrNull { sample -> sample.bpm },
            zoneBreakdown = zoneResult.zoneBreakdown,
            efficiencyFactor = computeEfficiencyFactor(overallSpeedMetersPerMin, avgHeartRateBpm),
            cardiacDrift = computeCardiacDrift(raw, durationSeconds, validHrSamples, validSpeedSamples, distanceSpeedMetersPerMin),
            longestContinuousZone2Seconds = zoneResult.longestContinuousZone2Seconds,
            runTag = runTag,
            notes = notes,
            aliasSessionIds = raw.aliasSessionIds,
            dataOriginPackage = raw.dataOriginPackage,
            elevationGainMeters = sanitizeElevationGainMeters(raw.elevationGainMeters),
            avgCadenceSpm = SplitAnalyzer.computeAverageCadenceSpm(raw),
            splits = SplitAnalyzer.computeKilometerSplits(raw, safeFloorBpm, safeCeilingBpm),
            runWalkDurability = SplitAnalyzer.computeRunWalkDurability(raw, durationSeconds),
            laps = SplitAnalyzer.sanitizeSessionLaps(raw),
        )
    }

    /**
     * Computes Stage A Base-Builder progression toward the 60-minute continuous Zone 2 milestone,
     * including weekly Zone 2 volume, 4th-week deload detection, and next long-run target duration.
     *
     * @param runs Historical analyzed runs in any chronological order.
     * @param nowEpochMillis Current reference UTC timestamp in milliseconds.
     * @param zoneId Local time zone used to resolve Monday–Sunday ISO weeks.
     */
    fun computeBaseBuilderProgress(
        runs: List<AnalyzedRun>,
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): BaseBuilderProgress {
        val currentWeekMonday = isoWeekStartDate(nowEpochMillis, zoneId)
        val priorConsecutiveActiveWeeks = countConsecutivePriorActiveWeeks(runs, currentWeekMonday, zoneId)
        val isDeloadWeek = priorConsecutiveActiveWeeks > 0 &&
            (priorConsecutiveActiveWeeks + 1) % DELOAD_WEEK_CADENCE == 0
        val longestZone2Minutes = runs.maxOfOrNull { run ->
            (run.longestContinuousZone2Seconds / SECONDS_PER_MINUTE).toInt()
        } ?: 0
        return BaseBuilderProgress(
            longestZone2Minutes = longestZone2Minutes,
            milestoneTargetMinutes = BaseBuilderProgress.MILESTONE_TARGET_MINUTES,
            isMilestoneUnlocked = isSixtyMinuteMilestoneUnlocked(runs),
            suggestedNextLongRunMinutes = computeSuggestedLongRunMinutes(runs, currentWeekMonday, zoneId, isDeloadWeek),
            isDeloadWeek = isDeloadWeek,
            currentWeekZone2Minutes = computeCurrentWeekZone2Minutes(runs, currentWeekMonday, zoneId),
        )
    }

    /**
     * Computes the current Monday–Sunday ISO week's easy-vs-hard minute distribution for
     * Stage B 80/20 polarized run tracking.
     *
     * @param runs Historical analyzed runs in any chronological order.
     * @param nowEpochMillis Current reference UTC timestamp in milliseconds.
     * @param zoneId Local time zone used to resolve the current Monday–Sunday ISO week.
     */
    fun computeWeeklyPolarization(
        runs: List<AnalyzedRun>,
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PolarizationSummary {
        val currentWeekMonday = isoWeekStartDate(nowEpochMillis, zoneId)
        val currentWeekRuns = runs.filter { run ->
            isoWeekStartDate(run.startTimeEpochMillis, zoneId) == currentWeekMonday
        }
        val easyMinutes = currentWeekRuns
            .filterNot { run -> run.runTag.isHardEffort }
            .sumOf { run -> (run.durationSeconds / SECONDS_PER_MINUTE).toInt() }
        val hardMinutes = currentWeekRuns
            .filter { run -> run.runTag.isHardEffort }
            .sumOf { run -> (run.durationSeconds / SECONDS_PER_MINUTE).toInt() }
        val totalMinutes = easyMinutes + hardMinutes
        if (totalMinutes <= 0) return PolarizationSummary()
        val easyPercent = ((easyMinutes * PERCENT_MULTIPLIER) / totalMinutes)
            .roundToInt()
            .coerceIn(0, FULL_PERCENT_INT)
        val hardPercent = FULL_PERCENT_INT - easyPercent
        return PolarizationSummary(
            easyMinutes = easyMinutes,
            hardMinutes = hardMinutes,
            easyPercent = easyPercent,
            hardPercent = hardPercent,
            isOnTarget8020 = easyPercent >= MIN_POLARIZED_EASY_PERCENT,
        )
    }

    /**
     * Returns a trimmed non-empty workout title or falls back to [DEFAULT_RUN_TITLE].
     *
     * @param rawTitle Optional raw session title from Health Connect.
     */
    private fun resolveDisplayTitle(rawTitle: String?): String =
        rawTitle?.trim()?.takeIf { title -> title.isNotEmpty() } ?: DEFAULT_RUN_TITLE

    /**
     * Retains finite non-negative elevation gain readings in meters, returning `null` otherwise.
     *
     * @param elevationGainMeters Optional raw elevation gain in meters from Health Connect.
     */
    private fun sanitizeElevationGainMeters(elevationGainMeters: Double?): Double? =
        elevationGainMeters?.takeIf { meters -> meters.isFinite() && meters >= ZERO_ELEVATION_METERS }

    /**
     * Computes non-negative run duration in whole seconds from epoch millisecond bounds.
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param endEpochMillis Session end UTC timestamp in milliseconds.
     */
    private fun computeDurationSeconds(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): Long = ((endEpochMillis - startEpochMillis) / MILLIS_PER_SECOND).coerceAtLeast(0L)

    /**
     * Filters physiologically valid heart-rate samples (`30..240 BPM`) within session bounds
     * and sorts them chronologically.
     *
     * @param raw Raw run record containing unfiltered heart-rate samples.
     */
    private fun filterValidHeartRateSamples(raw: RawRunRecord): List<HeartRateSamplePoint> {
        if (raw.endTimeEpochMillis < raw.startTimeEpochMillis) return emptyList()
        return raw.heartRateSamples
            .filter { sample ->
                sample.bpm in MIN_VALID_BPM..MAX_VALID_BPM &&
                    sample.timestampEpochMillis in raw.startTimeEpochMillis..raw.endTimeEpochMillis
            }
            .sortedBy { sample -> sample.timestampEpochMillis }
    }

    /**
     * Filters finite non-negative speed samples within session bounds and sorts them chronologically.
     *
     * @param raw Raw run record containing unfiltered speed samples.
     */
    private fun filterValidSpeedSamples(raw: RawRunRecord): List<SpeedSamplePoint> {
        if (raw.endTimeEpochMillis < raw.startTimeEpochMillis) return emptyList()
        return raw.speedSamples
            .filter { sample ->
                sample.metersPerSecond.isFinite() &&
                    sample.metersPerSecond >= 0.0 &&
                    sample.timestampEpochMillis in raw.startTimeEpochMillis..raw.endTimeEpochMillis
            }
            .sortedBy { sample -> sample.timestampEpochMillis }
    }

    /**
     * Computes the rounded arithmetic mean BPM of [samples], or `null` when [samples] is empty.
     *
     * @param samples Chronologically sorted valid heart-rate samples.
     */
    private fun computeAverageBpm(samples: List<HeartRateSamplePoint>): Int? {
        if (samples.isEmpty()) return null
        return samples.map { sample -> sample.bpm }.average().roundToInt()
    }

    /**
     * Computes overall pace in seconds per kilometer when both distance and duration are positive.
     *
     * @param distanceMeters Total session distance in meters, if recorded.
     * @param durationSeconds Total session duration in seconds.
     */
    private fun computeAveragePaceSecondsPerKm(
        distanceMeters: Double?,
        durationSeconds: Long,
    ): Int? {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters <= 0.0) return null
        if (durationSeconds <= 0L) return null
        return ((durationSeconds * METERS_PER_KILOMETER) / distanceMeters).roundToInt()
    }

    /**
     * Computes mean session speed in meters per minute from total distance and duration.
     *
     * @param distanceMeters Total session distance in meters, if recorded.
     * @param durationSeconds Total session duration in seconds.
     */
    private fun computeDistanceSpeedMetersPerMinute(
        distanceMeters: Double?,
        durationSeconds: Long,
    ): Double? {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters <= 0.0) return null
        if (durationSeconds <= 0L) return null
        val durationMinutes = durationSeconds / SECONDS_PER_MINUTE_DOUBLE
        return distanceMeters / durationMinutes
    }

    /**
     * Computes positive mean speed in meters per minute from instantaneous [speedSamples].
     *
     * @param speedSamples Valid speed samples within a target window.
     */
    private fun computeMeanSpeedMetersPerMinute(speedSamples: List<SpeedSamplePoint>): Double? {
        if (speedSamples.isEmpty()) return null
        val meanMetersPerSecond = speedSamples.map { sample -> sample.metersPerSecond }.average()
        val metersPerMinute = meanMetersPerSecond * SECONDS_PER_MINUTE_DOUBLE
        return metersPerMinute.takeIf { speed -> speed.isFinite() && speed > 0.0 }
    }

    /**
     * Computes Aerobic Efficiency Factor (`speedMetersPerMinute / avgHeartRateBpm`), or `null`
     * when speed or heart rate is unavailable.
     *
     * @param speedMetersPerMinute Mean speed in meters per minute, if available.
     * @param avgHeartRateBpm Mean heart rate in BPM, if available.
     */
    private fun computeEfficiencyFactor(
        speedMetersPerMinute: Double?,
        avgHeartRateBpm: Int?,
    ): Double? {
        if (speedMetersPerMinute == null || speedMetersPerMinute <= 0.0) return null
        if (avgHeartRateBpm == null || avgHeartRateBpm <= 0) return null
        return speedMetersPerMinute / avgHeartRateBpm
    }

    /**
     * Iterates consecutive valid HR samples to accumulate millisecond time-in-zone buckets and
     * track the longest unbroken streak of Zone 2 intervals, resetting streaks across dropouts
     * exceeding [MAX_SAMPLE_INTERVAL_MILLIS] and clamping totals to [durationSeconds].
     *
     * @param samples Sorted valid heart-rate samples within the session window.
     * @param sessionEndMillis Session end UTC timestamp in milliseconds.
     * @param durationSeconds Total session duration in seconds.
     * @param floorBpm Lower inclusive Zone 2 BPM bound.
     * @param ceilingBpm Upper inclusive Zone 2 BPM bound.
     */
    private fun computeZoneAnalysis(
        samples: List<HeartRateSamplePoint>,
        sessionEndMillis: Long,
        durationSeconds: Long,
        floorBpm: Int,
        ceilingBpm: Int,
    ): ZoneAnalysisResult {
        if (samples.isEmpty() || durationSeconds <= 0L) {
            return ZoneAnalysisResult(ZoneBreakdown(0L, 0L, 0L), 0L)
        }
        var remainingMillis = durationSeconds * MILLIS_PER_SECOND
        var belowMillis = 0L
        var inZone2Millis = 0L
        var aboveMillis = 0L
        var currentZone2StreakMillis = 0L
        var longestZone2StreakMillis = 0L
        for (index in samples.indices) {
            val rawGapMillis = if (index < samples.lastIndex) {
                samples[index + 1].timestampEpochMillis - samples[index].timestampEpochMillis
            } else {
                0L
            }
            val creditMillis = computeSampleCreditMillis(samples, index, sessionEndMillis, remainingMillis)
            remainingMillis -= creditMillis
            val bpm = samples[index].bpm
            when {
                bpm < floorBpm -> {
                    belowMillis += creditMillis
                    currentZone2StreakMillis = 0L
                }
                bpm > ceilingBpm -> {
                    aboveMillis += creditMillis
                    currentZone2StreakMillis = 0L
                }
                else -> {
                    inZone2Millis += creditMillis
                    currentZone2StreakMillis += creditMillis
                    longestZone2StreakMillis = maxOf(longestZone2StreakMillis, currentZone2StreakMillis)
                    if (rawGapMillis > MAX_SAMPLE_INTERVAL_MILLIS) currentZone2StreakMillis = 0L
                }
            }
        }
        val zoneBreakdown = allocateZoneSeconds(belowMillis, inZone2Millis, aboveMillis, durationSeconds)
        val longestZone2Seconds = (longestZone2StreakMillis / MILLIS_PER_SECOND_DOUBLE)
            .roundToLong()
            .coerceIn(0L, zoneBreakdown.inZone2Seconds)
        return ZoneAnalysisResult(
            zoneBreakdown = zoneBreakdown,
            longestContinuousZone2Seconds = longestZone2Seconds,
        )
    }

    /**
     * Converts millisecond time-in-zone buckets into whole seconds using largest-remainder allocation
     * so total credited seconds never exceed [durationSeconds].
     *
     * @param belowMillis Accumulated milliseconds strictly below Zone 2.
     * @param inZone2Millis Accumulated milliseconds inside Zone 2.
     * @param aboveMillis Accumulated milliseconds strictly above Zone 2.
     * @param durationSeconds Total session duration budget in whole seconds.
     */
    private fun allocateZoneSeconds(
        belowMillis: Long,
        inZone2Millis: Long,
        aboveMillis: Long,
        durationSeconds: Long,
    ): ZoneBreakdown {
        val totalMillis = belowMillis + inZone2Millis + aboveMillis
        if (totalMillis <= 0L || durationSeconds <= 0L) return ZoneBreakdown(0L, 0L, 0L)
        val totalSeconds = (totalMillis / MILLIS_PER_SECOND_DOUBLE)
            .roundToLong()
            .coerceIn(0L, durationSeconds)
        if (totalSeconds <= 0L) return ZoneBreakdown(0L, 0L, 0L)
        val rawShares = longArrayOf(belowMillis, inZone2Millis, aboveMillis).map { bucketMillis ->
            (bucketMillis.toDouble() / totalMillis) * totalSeconds
        }
        val allocated = LongArray(rawShares.size) { idx -> rawShares[idx].toLong() }
        var remainder = totalSeconds - allocated.sum()
        val rankedIndices = rawShares.indices.sortedByDescending { idx -> rawShares[idx] - allocated[idx] }
        var cursor = 0
        while (remainder > 0L && cursor < rankedIndices.size) {
            allocated[rankedIndices[cursor]] += 1L
            remainder -= 1L
            cursor += 1
        }
        return ZoneBreakdown(allocated[0], allocated[1], allocated[2])
    }

    /**
     * Computes the duration in milliseconds credited to `samples[index]`, capping individual gaps
     * at [MAX_SAMPLE_INTERVAL_MILLIS] and ensuring total credited time never exceeds [remainingMillis].
     *
     * @param samples Sorted valid heart-rate samples.
     * @param index Index of the current sample in [samples].
     * @param sessionEndMillis Session end UTC timestamp in milliseconds.
     * @param remainingMillis Unallocated session duration budget remaining in milliseconds.
     */
    private fun computeSampleCreditMillis(
        samples: List<HeartRateSamplePoint>,
        index: Int,
        sessionEndMillis: Long,
        remainingMillis: Long,
    ): Long {
        if (remainingMillis <= 0L) return 0L
        val currentMillis = samples[index].timestampEpochMillis
        if (index < samples.lastIndex) {
            val nextMillis = samples[index + 1].timestampEpochMillis
            val rawDeltaMillis = nextMillis - currentMillis
            return rawDeltaMillis.coerceIn(0L, MAX_SAMPLE_INTERVAL_MILLIS).coerceAtMost(remainingMillis)
        }
        val tailGapMillis = sessionEndMillis - currentMillis
        if (samples.size > 1 && tailGapMillis <= 0L) return 0L
        val cappedTailMillis = tailGapMillis.coerceIn(MIN_TAIL_SAMPLE_CREDIT_MILLIS, MAX_SAMPLE_INTERVAL_MILLIS)
        return cappedTailMillis.coerceAtMost(remainingMillis)
    }

    /**
     * Evaluates post-warmup first-half vs. second-half Cardiac Drift (`Pa:HR %`) for runs lasting
     * at least [MIN_DRIFT_RUN_SECONDS].
     *
     * @param raw Raw run record providing session start and end timestamps.
     * @param durationSeconds Total session duration in seconds.
     * @param validHrSamples Sorted valid heart-rate samples across the session.
     * @param validSpeedSamples Sorted valid speed samples across the session.
     * @param fallbackDistanceSpeedMetersPerMin Overall distance-based speed (`m/min`) used only when speed stream is empty.
     */
    private fun computeCardiacDrift(
        raw: RawRunRecord,
        durationSeconds: Long,
        validHrSamples: List<HeartRateSamplePoint>,
        validSpeedSamples: List<SpeedSamplePoint>,
        fallbackDistanceSpeedMetersPerMin: Double?,
    ): CardiacDriftResult? {
        if (durationSeconds < MIN_DRIFT_RUN_SECONDS) return null
        val activeStartMillis = raw.startTimeEpochMillis + (WARMUP_EXCLUSION_SECONDS * MILLIS_PER_SECOND)
        if (activeStartMillis >= raw.endTimeEpochMillis) return null
        val midpointMillis = activeStartMillis + ((raw.endTimeEpochMillis - activeStartMillis) / HALF_DIVISOR)
        val firstHalfHr = validHrSamples.filter { sample ->
            sample.timestampEpochMillis in activeStartMillis until midpointMillis
        }
        val secondHalfHr = validHrSamples.filter { sample ->
            sample.timestampEpochMillis in midpointMillis..raw.endTimeEpochMillis
        }
        if (firstHalfHr.size < MIN_HALF_HR_SAMPLES || secondHalfHr.size < MIN_HALF_HR_SAMPLES) return null
        val halfSpeeds = resolveHalfSpeedsMetersPerMinute(
            validSpeedSamples = validSpeedSamples,
            activeStartMillis = activeStartMillis,
            midpointMillis = midpointMillis,
            endMillis = raw.endTimeEpochMillis,
            fallbackDistanceSpeedMetersPerMin = fallbackDistanceSpeedMetersPerMin,
        ) ?: return null
        return buildCardiacDriftResult(firstHalfHr, secondHalfHr, halfSpeeds.first, halfSpeeds.second)
    }

    /**
     * Resolves mean speed (`m/min`) in each post-warmup half from [validSpeedSamples], falling back
     * to [fallbackDistanceSpeedMetersPerMin] strictly when [validSpeedSamples] is empty.
     *
     * @param validSpeedSamples Sorted valid speed samples across the session.
     * @param activeStartMillis Post-warmup window start timestamp in milliseconds.
     * @param midpointMillis Midpoint timestamp splitting the first and second active halves.
     * @param endMillis Session end timestamp in milliseconds.
     * @param fallbackDistanceSpeedMetersPerMin Overall distance-derived speed (`m/min`), if available.
     */
    private fun resolveHalfSpeedsMetersPerMinute(
        validSpeedSamples: List<SpeedSamplePoint>,
        activeStartMillis: Long,
        midpointMillis: Long,
        endMillis: Long,
        fallbackDistanceSpeedMetersPerMin: Double?,
    ): Pair<Double, Double>? {
        if (validSpeedSamples.isEmpty()) {
            val fallback = fallbackDistanceSpeedMetersPerMin?.takeIf { speed -> speed > 0.0 } ?: return null
            return fallback to fallback
        }
        val firstHalfSpeed = computeMeanSpeedMetersPerMinute(
            validSpeedSamples.filter { sample -> sample.timestampEpochMillis in activeStartMillis until midpointMillis },
        ) ?: return null
        val secondHalfSpeed = computeMeanSpeedMetersPerMinute(
            validSpeedSamples.filter { sample -> sample.timestampEpochMillis in midpointMillis..endMillis },
        ) ?: return null
        return firstHalfSpeed to secondHalfSpeed
    }

    /**
     * Assembles [CardiacDriftResult] from validated first-half and second-half HR streams and speeds.
     *
     * @param firstHalfHr Valid heart-rate samples in the first post-warmup half.
     * @param secondHalfHr Valid heart-rate samples in the second post-warmup half.
     * @param firstHalfSpeedMetersPerMin Mean speed (`m/min`) in the first post-warmup half.
     * @param secondHalfSpeedMetersPerMin Mean speed (`m/min`) in the second post-warmup half.
     */
    private fun buildCardiacDriftResult(
        firstHalfHr: List<HeartRateSamplePoint>,
        secondHalfHr: List<HeartRateSamplePoint>,
        firstHalfSpeedMetersPerMin: Double,
        secondHalfSpeedMetersPerMin: Double,
    ): CardiacDriftResult? {
        val hr1Avg = firstHalfHr.map { sample -> sample.bpm }.average()
        val hr2Avg = secondHalfHr.map { sample -> sample.bpm }.average()
        if (hr1Avg <= 0.0 || hr2Avg <= 0.0) return null
        val firstHalfEf = firstHalfSpeedMetersPerMin / hr1Avg
        val secondHalfEf = secondHalfSpeedMetersPerMin / hr2Avg
        if (firstHalfEf <= 0.0) return null
        val driftPercent = ((firstHalfEf - secondHalfEf) / firstHalfEf) * PERCENT_MULTIPLIER
        return CardiacDriftResult(
            firstHalfEf = firstHalfEf,
            secondHalfEf = secondHalfEf,
            firstHalfAvgBpm = hr1Avg.roundToInt(),
            secondHalfAvgBpm = hr2Avg.roundToInt(),
            firstHalfPaceSecondsPerKm = speedMetersPerMinuteToPaceSecondsPerKm(firstHalfSpeedMetersPerMin),
            secondHalfPaceSecondsPerKm = speedMetersPerMinuteToPaceSecondsPerKm(secondHalfSpeedMetersPerMin),
            driftPercent = driftPercent,
            isAerobicallyStable = driftPercent < STABLE_DRIFT_THRESHOLD_PERCENT,
        )
    }

    /**
     * Converts a positive speed in meters per minute into pace in rounded seconds per kilometer.
     *
     * @param speedMetersPerMin Positive running speed in meters per minute.
     */
    private fun speedMetersPerMinuteToPaceSecondsPerKm(speedMetersPerMin: Double): Int? {
        if (!speedMetersPerMin.isFinite() || speedMetersPerMin <= 0.0) return null
        return ((SECONDS_PER_MINUTE_DOUBLE * METERS_PER_KILOMETER) / speedMetersPerMin).roundToInt()
    }

    /**
     * Resolves the Monday [LocalDate] of the ISO week containing [epochMillis] in [zoneId].
     *
     * @param epochMillis UTC timestamp in milliseconds.
     * @param zoneId Time zone used to determine local calendar dates.
     */
    private fun isoWeekStartDate(
        epochMillis: Long,
        zoneId: ZoneId,
    ): LocalDate =
        Instant.ofEpochMilli(epochMillis)
            .atZone(zoneId)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Sums Zone 2 minutes across all runs falling inside the ISO week starting on [currentWeekMonday].
     *
     * @param runs Analyzed runs to inspect.
     * @param currentWeekMonday Monday [LocalDate] of the current ISO week.
     * @param zoneId Time zone used to map run start timestamps into ISO weeks.
     */
    private fun computeCurrentWeekZone2Minutes(
        runs: List<AnalyzedRun>,
        currentWeekMonday: LocalDate,
        zoneId: ZoneId,
    ): Int =
        runs
            .filter { run -> isoWeekStartDate(run.startTimeEpochMillis, zoneId) == currentWeekMonday }
            .sumOf { run -> (run.zoneBreakdown.inZone2Seconds / SECONDS_PER_MINUTE).toInt() }

    /**
     * Checks whether any run achieved at least [MILESTONE_TARGET_SECONDS] of continuous Zone 2
     * with aerobically stable cardiac drift (`< 5%` when drift is present).
     *
     * @param runs Historical analyzed runs.
     */
    private fun isSixtyMinuteMilestoneUnlocked(runs: List<AnalyzedRun>): Boolean =
        runs.any { run ->
            run.longestContinuousZone2Seconds >= MILESTONE_TARGET_SECONDS &&
                (run.cardiacDrift == null || run.cardiacDrift.isAerobicallyStable)
        }

    /**
     * Counts consecutive completed ISO weeks strictly preceding [currentWeekMonday] that contain
     * at least one run, preventing the deload flag from flipping mid-week when a run is logged.
     *
     * @param runs Historical analyzed runs.
     * @param currentWeekMonday Monday [LocalDate] of the current ISO week.
     * @param zoneId Time zone used to map run start timestamps into ISO weeks.
     */
    private fun countConsecutivePriorActiveWeeks(
        runs: List<AnalyzedRun>,
        currentWeekMonday: LocalDate,
        zoneId: ZoneId,
    ): Int {
        if (runs.isEmpty()) return 0
        val activeWeeks = runs
            .map { run -> isoWeekStartDate(run.startTimeEpochMillis, zoneId) }
            .filter { weekMonday -> weekMonday.isBefore(currentWeekMonday) }
            .toSet()
        var cursorWeek = currentWeekMonday.minusWeeks(1)
        var streakWeeks = 0
        while (cursorWeek in activeWeeks) {
            streakWeeks += 1
            cursorWeek = cursorWeek.minusWeeks(1)
        }
        return streakWeeks
    }

    /**
     * Computes the suggested next long-run target in minutes (`25` when empty, otherwise longest
     * recent run scaled by `0.80` on deload weeks or `1.10` on build weeks, clamped to `20..60`).
     *
     * @param runs Historical analyzed runs.
     * @param currentWeekMonday Monday [LocalDate] of the current ISO week.
     * @param zoneId Time zone used to filter recent runs over the last 4 weeks.
     * @param isDeloadWeek Whether the athlete is currently in a 4th-week deload.
     */
    private fun computeSuggestedLongRunMinutes(
        runs: List<AnalyzedRun>,
        currentWeekMonday: LocalDate,
        zoneId: ZoneId,
        isDeloadWeek: Boolean,
    ): Int {
        if (runs.isEmpty()) return BaseBuilderProgress.DEFAULT_STARTING_LONG_RUN_MINUTES
        val oldestRecentWeekMonday = currentWeekMonday.minusWeeks(RECENT_PROGRESSION_WEEKS)
        val recentRuns = runs
            .filter { run -> !isoWeekStartDate(run.startTimeEpochMillis, zoneId).isBefore(oldestRecentWeekMonday) }
            .ifEmpty { runs }
        val longestDurationMinutes = recentRuns.maxOf { run -> run.durationSeconds / SECONDS_PER_MINUTE_DOUBLE }
        val multiplier = if (isDeloadWeek) DELOAD_MULTIPLIER else PROGRESSION_MULTIPLIER
        return (longestDurationMinutes * multiplier)
            .roundToInt()
            .coerceIn(MIN_SUGGESTED_LONG_RUN_MINUTES, MAX_SUGGESTED_LONG_RUN_MINUTES)
    }
}
