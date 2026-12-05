package com.ravi.fit.domain.aerobic

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin analyzer computing per-kilometer running splits, average step cadence, and
 * session-level run-vs-walk durability metrics from Health Connect telemetry streams.
 */
object SplitAnalyzer {
    /** Speeds strictly below `1.95 m/s` (~`8:33 /km`) classify as walking rather than running. */
    const val WALKING_SPEED_THRESHOLD_MPS: Double = 1.95

    /** Cadence strictly below `145.0 spm` classifies as walking when speed samples are unavailable. */
    const val WALKING_CADENCE_THRESHOLD_SPM: Double = 145.0

    /** Minimum physiologically valid step cadence accepted from Health Connect (`spm`). */
    const val MIN_VALID_CADENCE_SPM: Double = 40.0

    /** Maximum physiologically valid step cadence accepted from Health Connect (`spm`). */
    const val MAX_VALID_CADENCE_SPM: Double = 260.0

    /** Minimum contiguous walking duration (`15s`) required to count as a sustained walk break. */
    const val MIN_SUSTAINED_WALK_BREAK_SECONDS: Long = 15L

    /** Exact distance in meters covered by each full kilometer split. */
    const val METERS_PER_KILOMETER: Double = 1000.0

    /** Minimum trailing distance (`50.0m`) required to emit a final partial kilometer split. */
    const val MIN_PARTIAL_SPLIT_METERS: Double = 50.0

    /** Maximum active duration (`60s`) credited to a single movement sample across sensor gaps. */
    const val MAX_MOVEMENT_INTERVAL_SECONDS: Long = 60L

    private const val MILLIS_PER_SECOND: Long = 1000L
    private const val MILLIS_PER_SECOND_DOUBLE: Double = 1000.0
    private const val MIN_TAIL_CREDIT_SECONDS: Long = 1L
    private const val MIN_TAIL_CREDIT_MILLIS: Long = MIN_TAIL_CREDIT_SECONDS * MILLIS_PER_SECOND
    private const val MAX_MOVEMENT_INTERVAL_MILLIS: Long = MAX_MOVEMENT_INTERVAL_SECONDS * MILLIS_PER_SECOND
    private const val MIN_SUSTAINED_WALK_BREAK_MILLIS: Long = MIN_SUSTAINED_WALK_BREAK_SECONDS * MILLIS_PER_SECOND
    private const val ZERO_SECONDS: Long = 0L
    private const val ZERO_MILLIS: Long = 0L
    private const val ZERO_METERS: Double = 0.0
    private const val ZERO_FRACTION: Double = 0.0
    private const val UNIT_FRACTION: Double = 1.0
    private const val SPLIT_BOUNDARY_EPSILON_METERS: Double = 1e-6
    private const val MAX_LAP_GAP_SPEED_MPS: Double = 6.5
    private const val PERCENT_SCALE_DOUBLE: Double = 100.0
    private const val ZERO_PERCENT_INT: Int = 0
    private const val FULL_PERCENT_INT: Int = 100
    private const val ZERO_WALK_BREAKS: Int = 0
    private const val FIRST_KILOMETER_INDEX: Int = 1
    private const val SINGLE_SAMPLE_COUNT: Int = 1
    private const val MISSING_INDEX: Int = -1

    /**
     * Instantaneous movement sample classified as either walking or running.
     *
     * @property timestampEpochMillis UTC timestamp of the sample in milliseconds.
     * @property isWalking `true` when speed or cadence falls strictly below the walking threshold.
     */
    private data class MovementSample(
        val timestampEpochMillis: Long,
        val isWalking: Boolean,
    )

    /**
     * Bounded time interval credited to a single [MovementSample].
     *
     * @property startEpochMillis UTC start timestamp of the credited interval in milliseconds.
     * @property durationMillis Credited duration in milliseconds, clamped to session and gap limits.
     * @property isWalking `true` when this interval represents walking movement.
     */
    private data class MovementInterval(
        val startEpochMillis: Long,
        val durationMillis: Long,
        val isWalking: Boolean,
    )

    /**
     * Aggregated running/walking millisecond totals and sustained walk-break detections.
     *
     * @property runningMillis Total active milliseconds spent running.
     * @property walkingMillis Total active milliseconds spent walking.
     * @property walkBreaksCount Count of contiguous walking streaks lasting at least [MIN_SUSTAINED_WALK_BREAK_SECONDS].
     * @property firstSustainedWalkStartMillis UTC start timestamp of the first sustained walk streak, or `null` if none.
     */
    private data class WalkStreakSummary(
        val runningMillis: Long,
        val walkingMillis: Long,
        val walkBreaksCount: Int,
        val firstSustainedWalkStartMillis: Long?,
    )

    /**
     * Contiguous time span covering a non-negative incremental distance in meters.
     *
     * @property startEpochMillis Segment start UTC timestamp in milliseconds.
     * @property endEpochMillis Segment end UTC timestamp in milliseconds.
     * @property distanceMeters Distance covered across this segment in meters.
     */
    private data class DistanceSegment(
        val startEpochMillis: Long,
        val endEpochMillis: Long,
        val distanceMeters: Double,
    )

    /**
     * Interpolated start/end time window for a single full or partial kilometer split.
     *
     * @property kilometerIndex 1-based kilometer split index.
     * @property startEpochMillis Split start UTC timestamp in milliseconds.
     * @property endEpochMillis Split end UTC timestamp in milliseconds.
     * @property distanceMeters Split distance in meters (`1000.0` for full splits).
     * @property isPartialSplit `true` when this window represents a trailing partial kilometer.
     */
    private data class SplitWindow(
        val kilometerIndex: Int,
        val startEpochMillis: Long,
        val endEpochMillis: Long,
        val distanceMeters: Double,
        val isPartialSplit: Boolean,
    )

    /**
     * Heart-rate summary metrics computed for a single [SplitWindow].
     *
     * @property avgHeartRateBpm Rounded mean heart rate in BPM during the split, or `null`.
     * @property maxHeartRateBpm Peak heart rate in BPM during the split, or `null`.
     * @property inZone2Percent Integer percentage (`0..100`) of split HR time spent in Zone 2.
     */
    private data class SplitHeartRateMetrics(
        val avgHeartRateBpm: Int?,
        val maxHeartRateBpm: Int?,
        val inZone2Percent: Int,
    )

    /**
     * Computes the rounded mean step cadence (`spm`) across valid cadence samples inside the
     * session time window, or `null` when no valid cadence samples exist.
     *
     * @param raw Raw run session payload containing unfiltered cadence samples.
     */
    fun computeAverageCadenceSpm(raw: RawRunRecord): Int? {
        val validCadenceSamples = filterValidCadenceSamples(raw)
        if (validCadenceSamples.isEmpty()) return null
        return validCadenceSamples.map { sample -> sample.stepsPerMinute }.average().roundToInt()
    }

    /**
     * Computes session-level run-vs-walk durability metrics from valid speed samples (falling back
     * to valid cadence samples when speed samples are unavailable), or `null` when ineligible.
     *
     * @param raw Raw run session payload containing speed and cadence sample streams.
     * @param durationSeconds Total non-negative session duration in whole seconds.
     */
    fun computeRunWalkDurability(
        raw: RawRunRecord,
        durationSeconds: Long,
    ): RunWalkDurability? {
        if (durationSeconds <= ZERO_SECONDS || raw.endTimeEpochMillis <= raw.startTimeEpochMillis) return null
        val movementSamples = resolveSessionMovementSamples(
            validSpeedSamples = filterValidSpeedSamples(raw),
            validCadenceSamples = filterValidCadenceSamples(raw),
        )
        if (movementSamples.isEmpty()) return null
        val intervals = buildMovementIntervals(
            samples = movementSamples,
            windowEndMillis = raw.endTimeEpochMillis,
            maxBudgetMillis = durationSeconds * MILLIS_PER_SECOND,
        )
        val streakSummary = summarizeWalkStreaks(intervals)
        val (runningSeconds, walkingSeconds) = resolveMovementSecondsPair(
            runningMillis = streakSummary.runningMillis,
            walkingMillis = streakSummary.walkingMillis,
            durationSeconds = durationSeconds,
        ) ?: return null
        return buildRunWalkDurability(raw.startTimeEpochMillis, durationSeconds, runningSeconds, walkingSeconds, streakSummary)
    }

    /**
     * Slices [raw] into chronological `1000.0m` kilometer splits (plus a trailing partial split
     * when `>= 50.0m`), combining pace, heart rate, Zone 2 %, cadence, and running percentage.
     *
     * @param raw Raw run session payload containing distance and sensor streams.
     * @param floorBpm Lower inclusive BPM bound of the athlete's Zone 2 window.
     * @param ceilingBpm Upper inclusive BPM bound of the athlete's Zone 2 window.
     */
    fun computeKilometerSplits(
        raw: RawRunRecord,
        floorBpm: Int,
        ceilingBpm: Int,
    ): List<KilometerSplit> {
        if (raw.endTimeEpochMillis <= raw.startTimeEpochMillis) return emptyList()
        val safeFloorBpm = minOf(floorBpm, ceilingBpm)
        val safeCeilingBpm = maxOf(floorBpm, ceilingBpm)
        val validSpeedSamples = filterValidSpeedSamples(raw)
        val validCadenceSamples = filterValidCadenceSamples(raw)
        val validHrSamples = filterValidHeartRateSamples(raw)
        val officialDistanceMeters = raw.distanceMeters?.takeIf { meters -> meters.isFinite() && meters > ZERO_METERS }
        val segments = resolveSplitSegments(raw, validSpeedSamples, officialDistanceMeters)
        val windowEndMillis = segments.lastOrNull()?.endEpochMillis ?: raw.endTimeEpochMillis
        val windows = sliceSegmentsIntoSplitWindows(segments, windowEndMillis)
        if (windows.isEmpty()) return emptyList()
        val sessionMovementSamples = resolveSessionMovementSamples(validSpeedSamples, validCadenceSamples)
        return windows.mapIndexed { index, window ->
            buildKilometerSplit(
                window = window,
                isFinalSplit = index == windows.lastIndex,
                floorBpm = safeFloorBpm,
                ceilingBpm = safeCeilingBpm,
                validHrSamples = validHrSamples,
                validCadenceSamples = validCadenceSamples,
                sessionMovementSamples = sessionMovementSamples,
            )
        }
    }

    /**
     * Filters finite cadence samples within `[MIN_VALID_CADENCE_SPM, MAX_VALID_CADENCE_SPM]` and
     * session timestamp bounds, sorted chronologically.
     *
     * @param raw Raw run session payload containing unfiltered cadence samples.
     */
    private fun filterValidCadenceSamples(raw: RawRunRecord): List<CadenceSamplePoint> {
        if (raw.endTimeEpochMillis < raw.startTimeEpochMillis) return emptyList()
        return raw.cadenceSamples
            .filter { sample ->
                sample.stepsPerMinute.isFinite() &&
                    sample.stepsPerMinute in MIN_VALID_CADENCE_SPM..MAX_VALID_CADENCE_SPM &&
                    sample.timestampEpochMillis in raw.startTimeEpochMillis..raw.endTimeEpochMillis
            }
            .sortedBy { sample -> sample.timestampEpochMillis }
    }

    /**
     * Filters finite non-negative speed samples within session bounds, sorted chronologically.
     *
     * @param raw Raw run session payload containing unfiltered speed samples.
     */
    private fun filterValidSpeedSamples(raw: RawRunRecord): List<SpeedSamplePoint> {
        if (raw.endTimeEpochMillis < raw.startTimeEpochMillis) return emptyList()
        return raw.speedSamples
            .filter { sample ->
                sample.metersPerSecond.isFinite() &&
                    sample.metersPerSecond >= ZERO_METERS &&
                    sample.timestampEpochMillis in raw.startTimeEpochMillis..raw.endTimeEpochMillis
            }
            .sortedBy { sample -> sample.timestampEpochMillis }
    }

    /**
     * Filters physiologically valid heart-rate samples within session bounds, sorted chronologically.
     *
     * @param raw Raw run session payload containing unfiltered heart-rate samples.
     */
    private fun filterValidHeartRateSamples(raw: RawRunRecord): List<HeartRateSamplePoint> {
        if (raw.endTimeEpochMillis < raw.startTimeEpochMillis) return emptyList()
        return raw.heartRateSamples
            .filter { sample ->
                sample.bpm in AerobicAnalyzer.MIN_VALID_BPM..AerobicAnalyzer.MAX_VALID_BPM &&
                    sample.timestampEpochMillis in raw.startTimeEpochMillis..raw.endTimeEpochMillis
            }
            .sortedBy { sample -> sample.timestampEpochMillis }
    }

    /**
     * Builds classified [MovementSample] points from [validSpeedSamples] when present, or falls
     * back to [validCadenceSamples] when speed samples are unavailable.
     *
     * @param validSpeedSamples Chronologically sorted valid speed samples.
     * @param validCadenceSamples Chronologically sorted valid cadence samples.
     */
    private fun resolveSessionMovementSamples(
        validSpeedSamples: List<SpeedSamplePoint>,
        validCadenceSamples: List<CadenceSamplePoint>,
    ): List<MovementSample> {
        if (validSpeedSamples.isNotEmpty()) {
            return validSpeedSamples.map { sample ->
                MovementSample(
                    timestampEpochMillis = sample.timestampEpochMillis,
                    isWalking = sample.metersPerSecond < WALKING_SPEED_THRESHOLD_MPS,
                )
            }
        }
        return validCadenceSamples.map { sample ->
            MovementSample(
                timestampEpochMillis = sample.timestampEpochMillis,
                isWalking = sample.stepsPerMinute < WALKING_CADENCE_THRESHOLD_SPM,
            )
        }
    }

    /**
     * Converts sorted [MovementSample] points into gap-capped [MovementInterval] slices whose total
     * duration never exceeds [maxBudgetMillis].
     *
     * @param samples Sorted movement samples inside the target time window.
     * @param windowEndMillis End UTC timestamp of the target window in milliseconds.
     * @param maxBudgetMillis Maximum cumulative milliseconds available to allocate.
     */
    private fun buildMovementIntervals(
        samples: List<MovementSample>,
        windowEndMillis: Long,
        maxBudgetMillis: Long,
    ): List<MovementInterval> {
        if (samples.isEmpty() || maxBudgetMillis <= ZERO_MILLIS) return emptyList()
        val timestampsMillis = samples.map { sample -> sample.timestampEpochMillis }
        val intervals = mutableListOf<MovementInterval>()
        var remainingMillis = maxBudgetMillis
        for (index in samples.indices) {
            val creditMillis = computeTimestampCreditMillis(timestampsMillis, index, windowEndMillis, remainingMillis)
            remainingMillis -= creditMillis
            if (creditMillis > ZERO_MILLIS) {
                intervals += MovementInterval(
                    startEpochMillis = samples[index].timestampEpochMillis,
                    durationMillis = creditMillis,
                    isWalking = samples[index].isWalking,
                )
            }
        }
        return intervals
    }

    /**
     * Computes milliseconds credited to `timestampsMillis[index]`, capping individual gaps at
     * [MAX_MOVEMENT_INTERVAL_MILLIS] and bounding total credit by [remainingMillis].
     *
     * @param timestampsMillis Sorted sample timestamps in milliseconds.
     * @param index Index of the current timestamp in [timestampsMillis].
     * @param windowEndMillis End UTC timestamp of the enclosing window in milliseconds.
     * @param remainingMillis Remaining unallocated duration budget in milliseconds.
     */
    private fun computeTimestampCreditMillis(
        timestampsMillis: List<Long>,
        index: Int,
        windowEndMillis: Long,
        remainingMillis: Long,
    ): Long {
        if (remainingMillis <= ZERO_MILLIS) return ZERO_MILLIS
        val currentMillis = timestampsMillis[index]
        if (index < timestampsMillis.lastIndex) {
            val rawDeltaMillis = timestampsMillis[index + 1] - currentMillis
            return rawDeltaMillis.coerceIn(ZERO_MILLIS, MAX_MOVEMENT_INTERVAL_MILLIS).coerceAtMost(remainingMillis)
        }
        val tailGapMillis = windowEndMillis - currentMillis
        if (timestampsMillis.size > SINGLE_SAMPLE_COUNT && tailGapMillis <= ZERO_MILLIS) return ZERO_MILLIS
        val cappedTailMillis = tailGapMillis.coerceIn(MIN_TAIL_CREDIT_MILLIS, MAX_MOVEMENT_INTERVAL_MILLIS)
        return cappedTailMillis.coerceAtMost(remainingMillis)
    }

    /**
     * Accumulates total running and walking milliseconds while detecting contiguous walking streaks
     * lasting at least [MIN_SUSTAINED_WALK_BREAK_MILLIS].
     *
     * @param intervals Chronological positive-duration movement intervals.
     */
    private fun summarizeWalkStreaks(intervals: List<MovementInterval>): WalkStreakSummary {
        var runningMillis = ZERO_MILLIS
        var walkingMillis = ZERO_MILLIS
        var currentWalkStreakMillis = ZERO_MILLIS
        var currentWalkStreakStartMillis = ZERO_MILLIS
        var currentStreakCounted = false
        var walkBreaksCount = ZERO_WALK_BREAKS
        var firstSustainedWalkStartMillis: Long? = null
        for (interval in intervals) {
            if (interval.isWalking) {
                if (currentWalkStreakMillis == ZERO_MILLIS) currentWalkStreakStartMillis = interval.startEpochMillis
                walkingMillis += interval.durationMillis
                currentWalkStreakMillis += interval.durationMillis
                if (!currentStreakCounted && currentWalkStreakMillis >= MIN_SUSTAINED_WALK_BREAK_MILLIS) {
                    currentStreakCounted = true
                    walkBreaksCount += SINGLE_SAMPLE_COUNT
                    if (firstSustainedWalkStartMillis == null) firstSustainedWalkStartMillis = currentWalkStreakStartMillis
                }
            } else {
                runningMillis += interval.durationMillis
                currentWalkStreakMillis = ZERO_MILLIS
                currentStreakCounted = false
            }
        }
        return WalkStreakSummary(runningMillis, walkingMillis, walkBreaksCount, firstSustainedWalkStartMillis)
    }

    /**
     * Converts accumulated running and walking milliseconds into whole-second totals bounded by
     * [durationSeconds], or `null` when total tracked movement is zero.
     *
     * @param runningMillis Total active milliseconds spent running.
     * @param walkingMillis Total active milliseconds spent walking.
     * @param durationSeconds Total session duration in whole seconds.
     */
    private fun resolveMovementSecondsPair(
        runningMillis: Long,
        walkingMillis: Long,
        durationSeconds: Long,
    ): Pair<Long, Long>? {
        val totalMillis = runningMillis + walkingMillis
        if (totalMillis <= ZERO_MILLIS) return null
        val totalTrackedSeconds = (totalMillis / MILLIS_PER_SECOND_DOUBLE)
            .roundToLong()
            .coerceIn(MIN_TAIL_CREDIT_SECONDS, durationSeconds)
        if (walkingMillis == ZERO_MILLIS) return totalTrackedSeconds to ZERO_SECONDS
        if (runningMillis == ZERO_MILLIS) return ZERO_SECONDS to totalTrackedSeconds
        val walkingSeconds = ((walkingMillis.toDouble() / totalMillis) * totalTrackedSeconds)
            .roundToLong()
            .coerceIn(ZERO_SECONDS, totalTrackedSeconds)
        return (totalTrackedSeconds - walkingSeconds) to walkingSeconds
    }

    /**
     * Assembles [RunWalkDurability] from resolved movement seconds and [WalkStreakSummary].
     *
     * @param sessionStartMillis Session start UTC timestamp in milliseconds.
     * @param durationSeconds Total session duration in whole seconds.
     * @param runningSeconds Estimated active seconds spent running.
     * @param walkingSeconds Estimated active seconds spent walking.
     * @param streakSummary Detected sustained walk-break count and first walk-break start timestamp.
     */
    private fun buildRunWalkDurability(
        sessionStartMillis: Long,
        durationSeconds: Long,
        runningSeconds: Long,
        walkingSeconds: Long,
        streakSummary: WalkStreakSummary,
    ): RunWalkDurability? {
        val totalMovementSeconds = runningSeconds + walkingSeconds
        if (totalMovementSeconds <= ZERO_SECONDS) return null
        val runningPercent = ((runningSeconds * PERCENT_SCALE_DOUBLE) / totalMovementSeconds)
            .roundToInt()
            .coerceIn(ZERO_PERCENT_INT, FULL_PERCENT_INT)
        val walkingPercent = FULL_PERCENT_INT - runningPercent
        val continuousRunBeforeFirstWalkSeconds = if (
            streakSummary.walkBreaksCount == ZERO_WALK_BREAKS || streakSummary.firstSustainedWalkStartMillis == null
        ) {
            durationSeconds
        } else {
            ((streakSummary.firstSustainedWalkStartMillis - sessionStartMillis) / MILLIS_PER_SECOND)
                .coerceIn(ZERO_SECONDS, durationSeconds)
        }
        return RunWalkDurability(
            runningSeconds = runningSeconds,
            walkingSeconds = walkingSeconds,
            runningPercent = runningPercent,
            walkingPercent = walkingPercent,
            continuousRunBeforeFirstWalkSeconds = continuousRunBeforeFirstWalkSeconds,
            walkBreaksCount = streakSummary.walkBreaksCount,
        )
    }

    /**
     * Filters, clamps, and chronologically orders [RawRunRecord.laps] inside `[startTimeEpochMillis, endTimeEpochMillis]`,
     * discarding invalid/non-positive intervals and trimming overlapping boundaries.
     *
     * @param raw Raw run session payload containing device-recorded [LapInterval] entries.
     * @return Sanitized, non-overlapping chronological list of [LapInterval] segments.
     */
    fun sanitizeSessionLaps(raw: RawRunRecord): List<LapInterval> {
        if (raw.endTimeEpochMillis <= raw.startTimeEpochMillis || raw.laps.isEmpty()) return emptyList()
        val bounded = raw.laps
            .mapNotNull { lap -> clampLapToSession(lap, raw.startTimeEpochMillis, raw.endTimeEpochMillis) }
            .sortedWith(compareBy<LapInterval>({ it.startTimeEpochMillis }, { it.endTimeEpochMillis }))
        return trimOverlappingLaps(bounded)
    }

    /**
     * Clamps a single [LapInterval] into `[sessionStartMillis, sessionEndMillis]` and validates
     * positive duration and finite positive length.
     *
     * @param lap Candidate device lap interval.
     * @param sessionStartMillis Inclusive session start UTC timestamp in milliseconds.
     * @param sessionEndMillis Inclusive session end UTC timestamp in milliseconds.
     */
    private fun clampLapToSession(
        lap: LapInterval,
        sessionStartMillis: Long,
        sessionEndMillis: Long,
    ): LapInterval? {
        if (lap.endTimeEpochMillis <= lap.startTimeEpochMillis) return null
        val clampedStart = lap.startTimeEpochMillis.coerceIn(sessionStartMillis, sessionEndMillis)
        val clampedEnd = lap.endTimeEpochMillis.coerceIn(sessionStartMillis, sessionEndMillis)
        if (clampedEnd <= clampedStart) return null
        val validLength = lap.lengthMeters?.takeIf { meters -> meters.isFinite() && meters > ZERO_METERS }
        val originalDuration = (lap.endTimeEpochMillis - lap.startTimeEpochMillis).toDouble()
        val clampedLength = validLength?.let { meters ->
            meters * ((clampedEnd - clampedStart).toDouble() / originalDuration)
        }
        return LapInterval(
            startTimeEpochMillis = clampedStart,
            endTimeEpochMillis = clampedEnd,
            lengthMeters = clampedLength,
        )
    }

    /**
     * Removes or trims overlapping lap intervals so downstream segment slicing remains monotonic.
     *
     * @param sortedLaps Chronologically sorted valid [LapInterval] list within session bounds.
     */
    private fun trimOverlappingLaps(sortedLaps: List<LapInterval>): List<LapInterval> {
        val result = mutableListOf<LapInterval>()
        var lastEndMillis = Long.MIN_VALUE
        for (lap in sortedLaps) {
            val adjustedStart = maxOf(lap.startTimeEpochMillis, lastEndMillis)
            if (lap.endTimeEpochMillis <= adjustedStart) continue
            val adjustedLength = if (adjustedStart > lap.startTimeEpochMillis && lap.lengthMeters != null) {
                val originalDuration = (lap.endTimeEpochMillis - lap.startTimeEpochMillis).toDouble()
                lap.lengthMeters * ((lap.endTimeEpochMillis - adjustedStart).toDouble() / originalDuration)
            } else {
                lap.lengthMeters
            }
            result += LapInterval(adjustedStart, lap.endTimeEpochMillis, adjustedLength)
            lastEndMillis = lap.endTimeEpochMillis
        }
        return result
    }

    /**
     * Resolves chronological [DistanceSegment] intervals via speed-stream integration when
     * positive speed distance exists, otherwise via sanitized device-recorded laps, or finally
     * falls back to uniform session distance partitioning.
     *
     * @param raw Raw run session payload providing start and end timestamps and optional laps.
     * @param validSpeedSamples Chronologically sorted valid speed samples.
     * @param officialDistanceMeters Positive finite session distance in meters, if recorded.
     */
    private fun resolveSplitSegments(
        raw: RawRunRecord,
        validSpeedSamples: List<SpeedSamplePoint>,
        officialDistanceMeters: Double?,
    ): List<DistanceSegment> {
        val speedSegments = buildScaledSpeedSegments(
            startEpochMillis = raw.startTimeEpochMillis,
            endEpochMillis = raw.endTimeEpochMillis,
            validSpeedSamples = validSpeedSamples,
            officialDistanceMeters = officialDistanceMeters,
        )
        if (speedSegments.isNotEmpty()) return speedSegments
        val lapSegments = buildLapDistanceSegments(
            laps = sanitizeSessionLaps(raw),
            sessionStartMillis = raw.startTimeEpochMillis,
            sessionEndMillis = raw.endTimeEpochMillis,
            officialDistanceMeters = officialDistanceMeters,
        )
        if (lapSegments.isNotEmpty()) return lapSegments
        if (officialDistanceMeters == null || officialDistanceMeters < MIN_PARTIAL_SPLIT_METERS) return emptyList()
        return listOf(
            DistanceSegment(
                startEpochMillis = raw.startTimeEpochMillis,
                endEpochMillis = raw.endTimeEpochMillis,
                distanceMeters = officialDistanceMeters,
            ),
        )
    }

    /**
     * Builds chronological [DistanceSegment] intervals from sanitized [laps].
     *
     * When [officialDistanceMeters] is present (`>= MIN_PARTIAL_SPLIT_METERS`), [laps] is expanded
     * into a monotonic full-session partition across `[sessionStartMillis, sessionEndMillis]` so
     * un-lapped leading/internal/trailing windows preserve full-session telemetry and realistic paces.
     * When [officialDistanceMeters] is absent, only laps with positive `lengthMeters` are emitted.
     *
     * @param laps Sanitized chronological [LapInterval] entries within session bounds.
     * @param sessionStartMillis Session start UTC timestamp in milliseconds.
     * @param sessionEndMillis Session end UTC timestamp in milliseconds.
     * @param officialDistanceMeters Optional positive official session distance in meters.
     */
    private fun buildLapDistanceSegments(
        laps: List<LapInterval>,
        sessionStartMillis: Long,
        sessionEndMillis: Long,
        officialDistanceMeters: Double?,
    ): List<DistanceSegment> {
        if (laps.isEmpty()) return emptyList()
        if (officialDistanceMeters == null) return buildUnscaledMeasuredLapSegments(laps)
        if (officialDistanceMeters < MIN_PARTIAL_SPLIT_METERS) return emptyList()
        val partition = expandLapsToFullSessionPartition(laps, sessionStartMillis, sessionEndMillis)
        if (partition.isEmpty()) return emptyList()
        return buildPartitionedLapSegments(partition, officialDistanceMeters)
    }

    /**
     * Emits unscaled [DistanceSegment]s solely from laps carrying positive `lengthMeters` when
     * session-level [RawRunRecord.distanceMeters] is absent, provided total distance meets
     * [MIN_PARTIAL_SPLIT_METERS].
     *
     * @param laps Sanitized chronological [LapInterval] entries within session bounds.
     */
    private fun buildUnscaledMeasuredLapSegments(laps: List<LapInterval>): List<DistanceSegment> {
        val measuredLaps = laps.filter { lap -> (lap.lengthMeters ?: ZERO_METERS) > ZERO_METERS }
        val totalMeasuredMeters = measuredLaps.sumOf { lap -> lap.lengthMeters ?: ZERO_METERS }
        if (!totalMeasuredMeters.isFinite() || totalMeasuredMeters < MIN_PARTIAL_SPLIT_METERS) return emptyList()
        return measuredLaps.map { lap ->
            DistanceSegment(lap.startTimeEpochMillis, lap.endTimeEpochMillis, lap.lengthMeters ?: ZERO_METERS)
        }
    }

    /**
     * Expands sanitized [laps] into a monotonic full-session partition covering
     * `[sessionStartMillis, sessionEndMillis]` by inserting unmeasured (`lengthMeters = null`)
     * gap intervals for any uncovered positive-duration leading, internal, or trailing windows.
     *
     * @param laps Non-empty sanitized chronological [LapInterval] list.
     * @param sessionStartMillis Session start UTC timestamp in milliseconds.
     * @param sessionEndMillis Session end UTC timestamp in milliseconds.
     */
    private fun expandLapsToFullSessionPartition(
        laps: List<LapInterval>,
        sessionStartMillis: Long,
        sessionEndMillis: Long,
    ): List<LapInterval> {
        if (sessionEndMillis <= sessionStartMillis || laps.isEmpty()) return emptyList()
        val partition = mutableListOf<LapInterval>()
        var cursorMillis = sessionStartMillis
        for (lap in laps) {
            if (lap.startTimeEpochMillis > cursorMillis) {
                partition += LapInterval(cursorMillis, lap.startTimeEpochMillis, null)
            }
            partition += lap
            cursorMillis = lap.endTimeEpochMillis
        }
        if (cursorMillis < sessionEndMillis) {
            partition += LapInterval(cursorMillis, sessionEndMillis, null)
        }
        return partition
    }

    /**
     * Allocates [officialDistanceMeters] across a full-session [partition] of measured laps and
     * unmeasured gap intervals.
     *
     * @param partition Monotonic full-session [LapInterval] partition.
     * @param officialDistanceMeters Positive official session distance in meters (`>= MIN_PARTIAL_SPLIT_METERS`).
     */
    private fun buildPartitionedLapSegments(
        partition: List<LapInterval>,
        officialDistanceMeters: Double,
    ): List<DistanceSegment> {
        val knownMeters = partition.sumOf { interval -> interval.lengthMeters ?: ZERO_METERS }
        val unmeasuredDurationMillis = partition
            .filter { interval -> interval.lengthMeters == null }
            .sumOf { interval -> interval.endTimeEpochMillis - interval.startTimeEpochMillis }
        return when {
            unmeasuredDurationMillis == ZERO_MILLIS ->
                buildScaledPartitionSegments(partition, officialDistanceMeters, knownMeters)
            knownMeters <= ZERO_METERS ->
                buildDurationDistributedPartitionSegments(partition, officialDistanceMeters)
            else ->
                allocateMixedLapPartition(partition, officialDistanceMeters, knownMeters, unmeasuredDurationMillis)
        }
    }

    /**
     * Scales a fully measured [partition] proportionally so segment distances sum to [officialDistanceMeters].
     *
     * @param partition Full-session [LapInterval] list where every interval has positive `lengthMeters`.
     * @param officialDistanceMeters Positive official session distance in meters.
     * @param knownMeters Sum of measured lap distances across [partition].
     */
    private fun buildScaledPartitionSegments(
        partition: List<LapInterval>,
        officialDistanceMeters: Double,
        knownMeters: Double,
    ): List<DistanceSegment> {
        if (!knownMeters.isFinite() || knownMeters <= ZERO_METERS) return emptyList()
        val scale = officialDistanceMeters / knownMeters
        return partition.map { interval ->
            DistanceSegment(
                startEpochMillis = interval.startTimeEpochMillis,
                endEpochMillis = interval.endTimeEpochMillis,
                distanceMeters = (interval.lengthMeters ?: ZERO_METERS) * scale,
            )
        }
    }

    /**
     * Distributes [officialDistanceMeters] proportionally by duration across an unmeasured [partition].
     *
     * @param partition Full-session [LapInterval] list with no measured lap distances.
     * @param officialDistanceMeters Positive official session distance in meters.
     */
    private fun buildDurationDistributedPartitionSegments(
        partition: List<LapInterval>,
        officialDistanceMeters: Double,
    ): List<DistanceSegment> {
        val totalDurationMillis = partition.sumOf { interval -> interval.endTimeEpochMillis - interval.startTimeEpochMillis }
        if (totalDurationMillis <= ZERO_MILLIS) return emptyList()
        return partition.map { interval ->
            val fraction = (interval.endTimeEpochMillis - interval.startTimeEpochMillis).toDouble() / totalDurationMillis
            DistanceSegment(interval.startTimeEpochMillis, interval.endTimeEpochMillis, officialDistanceMeters * fraction)
        }
    }

    /**
     * Allocates `(officialDistanceMeters - knownMeters).coerceAtLeast(0.0)` across unmeasured gap
     * intervals capped at [MAX_LAP_GAP_SPEED_MPS], then normalizes positive-distance intervals to sum
     * to [officialDistanceMeters] (omitting `0.0 m` intervals).
     *
     * @param partition Monotonic full-session [LapInterval] partition mixing measured and unmeasured spans.
     * @param officialDistanceMeters Positive official session distance in meters.
     * @param knownMeters Positive sum of measured lap distances in [partition].
     * @param unmeasuredDurationMillis Positive total duration of unmeasured intervals in milliseconds.
     */
    private fun allocateMixedLapPartition(
        partition: List<LapInterval>,
        officialDistanceMeters: Double,
        knownMeters: Double,
        unmeasuredDurationMillis: Long,
    ): List<DistanceSegment> {
        val rawGapMeters = (officialDistanceMeters - knownMeters).coerceAtLeast(ZERO_METERS)
        val maxPlausibleGapMeters = (unmeasuredDurationMillis / MILLIS_PER_SECOND_DOUBLE) * MAX_LAP_GAP_SPEED_MPS
        val totalUnmeasuredMeters = minOf(rawGapMeters, maxPlausibleGapMeters)
        val rawDistances = partition.map { interval ->
            interval.lengthMeters ?: (totalUnmeasuredMeters *
                ((interval.endTimeEpochMillis - interval.startTimeEpochMillis).toDouble() / unmeasuredDurationMillis))
        }
        val positiveSum = rawDistances.filter { meters -> meters > ZERO_METERS }.sum()
        if (!positiveSum.isFinite() || positiveSum <= ZERO_METERS) return emptyList()
        val scale = officialDistanceMeters / positiveSum
        return partition.mapIndexedNotNull { index, interval ->
            val rawMeters = rawDistances[index]
            if (rawMeters <= ZERO_METERS) {
                null
            } else {
                DistanceSegment(interval.startTimeEpochMillis, interval.endTimeEpochMillis, rawMeters * scale)
            }
        }
    }

    /**
     * Integrates incremental distance across [validSpeedSamples] over `[startEpochMillis, endEpochMillis]`
     * and scales segments to match [officialDistanceMeters] when supplied.
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param endEpochMillis Session end UTC timestamp in milliseconds.
     * @param validSpeedSamples Chronologically sorted valid speed samples.
     * @param officialDistanceMeters Optional positive official session distance in meters.
     */
    private fun buildScaledSpeedSegments(
        startEpochMillis: Long,
        endEpochMillis: Long,
        validSpeedSamples: List<SpeedSamplePoint>,
        officialDistanceMeters: Double?,
    ): List<DistanceSegment> {
        if (validSpeedSamples.isEmpty()) return emptyList()
        val rawSegments = buildRawSpeedSegments(startEpochMillis, endEpochMillis, validSpeedSamples)
        val rawIntegratedMeters = rawSegments.sumOf { segment -> segment.distanceMeters }
        if (!rawIntegratedMeters.isFinite() || rawIntegratedMeters <= ZERO_METERS) return emptyList()
        val scale = if (officialDistanceMeters != null) officialDistanceMeters / rawIntegratedMeters else UNIT_FRACTION
        return rawSegments.map { segment ->
            segment.copy(distanceMeters = segment.distanceMeters * scale)
        }
    }

    /**
     * Builds unscaled piecewise-constant [DistanceSegment] intervals spanning `[startEpochMillis, endEpochMillis]`.
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param endEpochMillis Session end UTC timestamp in milliseconds.
     * @param validSpeedSamples Non-empty chronologically sorted valid speed samples.
     */
    private fun buildRawSpeedSegments(
        startEpochMillis: Long,
        endEpochMillis: Long,
        validSpeedSamples: List<SpeedSamplePoint>,
    ): List<DistanceSegment> {
        val segments = mutableListOf<DistanceSegment>()
        val firstSample = validSpeedSamples.first()
        if (firstSample.timestampEpochMillis > startEpochMillis) {
            segments += createSpeedDistanceSegment(startEpochMillis, firstSample.timestampEpochMillis, firstSample.metersPerSecond)
        }
        for (index in 0 until validSpeedSamples.lastIndex) {
            val current = validSpeedSamples[index]
            val next = validSpeedSamples[index + 1]
            if (next.timestampEpochMillis > current.timestampEpochMillis) {
                segments += createSpeedDistanceSegment(current.timestampEpochMillis, next.timestampEpochMillis, current.metersPerSecond)
            }
        }
        val lastSample = validSpeedSamples.last()
        if (lastSample.timestampEpochMillis < endEpochMillis) {
            segments += createSpeedDistanceSegment(lastSample.timestampEpochMillis, endEpochMillis, lastSample.metersPerSecond)
        }
        return segments
    }

    /**
     * Creates a single [DistanceSegment] from millisecond bounds and constant speed in `m/s`.
     *
     * @param startMillis Segment start UTC timestamp in milliseconds.
     * @param endMillis Segment end UTC timestamp in milliseconds.
     * @param metersPerSecond Non-negative speed across the segment in meters per second.
     */
    private fun createSpeedDistanceSegment(
        startMillis: Long,
        endMillis: Long,
        metersPerSecond: Double,
    ): DistanceSegment {
        val elapsedSeconds = (endMillis - startMillis) / MILLIS_PER_SECOND_DOUBLE
        return DistanceSegment(
            startEpochMillis = startMillis,
            endEpochMillis = endMillis,
            distanceMeters = (metersPerSecond * elapsedSeconds).coerceAtLeast(ZERO_METERS),
        )
    }

    /**
     * Slices contiguous [DistanceSegment] intervals into exact [METERS_PER_KILOMETER] windows plus
     * an optional trailing partial window when remaining distance meets [MIN_PARTIAL_SPLIT_METERS].
     *
     * @param segments Chronological non-negative distance segments spanning the session.
     * @param sessionEndMillis Session end UTC timestamp in milliseconds for any trailing partial split.
     */
    private fun sliceSegmentsIntoSplitWindows(
        segments: List<DistanceSegment>,
        sessionEndMillis: Long,
    ): List<SplitWindow> {
        if (segments.isEmpty()) return emptyList()
        val windows = mutableListOf<SplitWindow>()
        var splitStartMillis = segments.first().startEpochMillis.toDouble()
        var accumulatedMeters = ZERO_METERS
        for (segment in segments) {
            var cursorMillis = segment.startEpochMillis.toDouble()
            val segEndMillis = segment.endEpochMillis.toDouble()
            var remainingMeters = segment.distanceMeters
            while (accumulatedMeters + remainingMeters >= METERS_PER_KILOMETER - SPLIT_BOUNDARY_EPSILON_METERS) {
                val neededMeters = (METERS_PER_KILOMETER - accumulatedMeters).coerceAtLeast(ZERO_METERS)
                val fraction = computeInterpolationFraction(neededMeters, remainingMeters)
                val crossingMillis = cursorMillis + ((segEndMillis - cursorMillis) * fraction)
                windows += SplitWindow(
                    kilometerIndex = windows.size + FIRST_KILOMETER_INDEX,
                    startEpochMillis = splitStartMillis.roundToLong(),
                    endEpochMillis = crossingMillis.roundToLong(),
                    distanceMeters = METERS_PER_KILOMETER,
                    isPartialSplit = false,
                )
                cursorMillis = crossingMillis
                splitStartMillis = crossingMillis
                remainingMeters = (remainingMeters - neededMeters).coerceAtLeast(ZERO_METERS)
                accumulatedMeters = ZERO_METERS
            }
            accumulatedMeters += remainingMeters
        }
        appendTrailingPartialWindowIfEligible(windows, splitStartMillis, sessionEndMillis, accumulatedMeters)
        return windows
    }

    /**
     * Computes a clamped `[0.0, 1.0]` linear interpolation fraction for [neededMeters] out of [remainingMeters].
     *
     * @param neededMeters Distance remaining to complete the current full kilometer in meters.
     * @param remainingMeters Distance available inside the current segment in meters.
     */
    private fun computeInterpolationFraction(
        neededMeters: Double,
        remainingMeters: Double,
    ): Double =
        if (remainingMeters > ZERO_METERS) {
            (neededMeters / remainingMeters).coerceIn(ZERO_FRACTION, UNIT_FRACTION)
        } else {
            UNIT_FRACTION
        }

    /**
     * Appends a final partial [SplitWindow] when [remainingMeters] is at least [MIN_PARTIAL_SPLIT_METERS].
     *
     * @param windows Mutable split window list to append to.
     * @param splitStartMillis Start timestamp of the trailing split in milliseconds.
     * @param sessionEndMillis Session end UTC timestamp in milliseconds.
     * @param remainingMeters Unallocated distance remaining after the last full kilometer in meters.
     */
    private fun appendTrailingPartialWindowIfEligible(
        windows: MutableList<SplitWindow>,
        splitStartMillis: Double,
        sessionEndMillis: Long,
        remainingMeters: Double,
    ) {
        if (remainingMeters < MIN_PARTIAL_SPLIT_METERS - SPLIT_BOUNDARY_EPSILON_METERS) return
        val startMillis = splitStartMillis.roundToLong().coerceAtMost(sessionEndMillis)
        if (sessionEndMillis <= startMillis) return
        windows += SplitWindow(
            kilometerIndex = windows.size + FIRST_KILOMETER_INDEX,
            startEpochMillis = startMillis,
            endEpochMillis = sessionEndMillis,
            distanceMeters = remainingMeters.coerceAtMost(METERS_PER_KILOMETER),
            isPartialSplit = true,
        )
    }

    /**
     * Computes all [KilometerSplit] telemetry metrics for a single [SplitWindow].
     *
     * @param window Interpolated split time bounds and distance.
     * @param isFinalSplit `true` when [window] is the last split of the run (inclusive upper timestamp bound).
     * @param floorBpm Lower inclusive Zone 2 BPM bound.
     * @param ceilingBpm Upper inclusive Zone 2 BPM bound.
     * @param validHrSamples Sorted valid heart-rate samples across the session.
     * @param validCadenceSamples Sorted valid cadence samples across the session.
     * @param sessionMovementSamples Sorted classified movement samples across the session.
     */
    private fun buildKilometerSplit(
        window: SplitWindow,
        isFinalSplit: Boolean,
        floorBpm: Int,
        ceilingBpm: Int,
        validHrSamples: List<HeartRateSamplePoint>,
        validCadenceSamples: List<CadenceSamplePoint>,
        sessionMovementSamples: List<MovementSample>,
    ): KilometerSplit {
        val elapsedMillis = (window.endEpochMillis - window.startEpochMillis).coerceAtLeast(ZERO_MILLIS)
        val durationSeconds = (elapsedMillis / MILLIS_PER_SECOND_DOUBLE).roundToLong().coerceAtLeast(ZERO_SECONDS)
        val paceSecondsPerKm = computeSplitPaceSecondsPerKm(elapsedMillis, window.distanceMeters)
        val hrMetrics = resolveSplitHeartRateMetrics(window, isFinalSplit, floorBpm, ceilingBpm, validHrSamples)
        val windowCadence = validCadenceSamples.filter { sample ->
            isTimestampInSplitWindow(window.startEpochMillis, window.endEpochMillis, isFinalSplit, sample.timestampEpochMillis)
        }
        val avgCadenceSpm = if (windowCadence.isEmpty()) {
            null
        } else {
            windowCadence.map { sample -> sample.stepsPerMinute }.average().roundToInt()
        }
        return KilometerSplit(
            kilometerIndex = window.kilometerIndex,
            distanceMeters = window.distanceMeters,
            durationSeconds = durationSeconds,
            paceSecondsPerKm = paceSecondsPerKm,
            avgHeartRateBpm = hrMetrics.avgHeartRateBpm,
            maxHeartRateBpm = hrMetrics.maxHeartRateBpm,
            inZone2Percent = hrMetrics.inZone2Percent,
            avgCadenceSpm = avgCadenceSpm,
            runningPercent = computeSplitRunningPercent(window, isFinalSplit, sessionMovementSamples),
            isPartialSplit = window.isPartialSplit,
        )
    }

    /**
     * Computes split pace normalized to rounded seconds per kilometer, or `null` when non-positive.
     *
     * @param elapsedMillis Split duration in milliseconds.
     * @param distanceMeters Split distance in meters.
     */
    private fun computeSplitPaceSecondsPerKm(
        elapsedMillis: Long,
        distanceMeters: Double,
    ): Int? {
        if (elapsedMillis <= ZERO_MILLIS || !distanceMeters.isFinite() || distanceMeters <= ZERO_METERS) return null
        val elapsedSeconds = elapsedMillis / MILLIS_PER_SECOND_DOUBLE
        return ((elapsedSeconds * METERS_PER_KILOMETER) / distanceMeters).roundToInt()
    }

    /**
     * Checks whether [timestampMillis] falls inside `[startMillis, endMillis)` for intermediate
     * splits or `[startMillis, endMillis]` for the final split.
     *
     * @param startMillis Split start UTC timestamp in milliseconds.
     * @param endMillis Split end UTC timestamp in milliseconds.
     * @param isFinalSplit Whether this split is the final split in the session.
     * @param timestampMillis Candidate sample timestamp in milliseconds.
     */
    private fun isTimestampInSplitWindow(
        startMillis: Long,
        endMillis: Long,
        isFinalSplit: Boolean,
        timestampMillis: Long,
    ): Boolean =
        if (isFinalSplit) {
            timestampMillis in startMillis..endMillis
        } else {
            timestampMillis in startMillis until endMillis
        }

    /**
     * Resolves average BPM, peak BPM, and Zone 2 percentage for [window], falling back to the
     * enclosing or nearest valid HR sample when the split window is sparse.
     *
     * @param window Target split window.
     * @param isFinalSplit Whether [window] is the final split of the session.
     * @param floorBpm Lower inclusive Zone 2 BPM bound.
     * @param ceilingBpm Upper inclusive Zone 2 BPM bound.
     * @param validHrSamples Sorted valid heart-rate samples across the session.
     */
    private fun resolveSplitHeartRateMetrics(
        window: SplitWindow,
        isFinalSplit: Boolean,
        floorBpm: Int,
        ceilingBpm: Int,
        validHrSamples: List<HeartRateSamplePoint>,
    ): SplitHeartRateMetrics {
        if (validHrSamples.isEmpty()) return SplitHeartRateMetrics(null, null, ZERO_PERCENT_INT)
        val windowHrSamples = validHrSamples.filter { sample ->
            isTimestampInSplitWindow(window.startEpochMillis, window.endEpochMillis, isFinalSplit, sample.timestampEpochMillis)
        }
        if (windowHrSamples.isNotEmpty()) {
            return SplitHeartRateMetrics(
                avgHeartRateBpm = windowHrSamples.map { sample -> sample.bpm }.average().roundToInt(),
                maxHeartRateBpm = windowHrSamples.maxOf { sample -> sample.bpm },
                inZone2Percent = computeWindowInZone2Percent(
                    windowHrSamples = windowHrSamples,
                    splitStartMillis = window.startEpochMillis,
                    splitEndMillis = window.endEpochMillis,
                    floorBpm = floorBpm,
                    ceilingBpm = ceilingBpm,
                ),
            )
        }
        val hrTimestamps = validHrSamples.map { sample -> sample.timestampEpochMillis }
        val fallbackIndex = findFallbackSampleIndex(hrTimestamps, window.startEpochMillis, window.endEpochMillis)
            ?: return SplitHeartRateMetrics(null, null, ZERO_PERCENT_INT)
        val fallbackBpm = validHrSamples[fallbackIndex].bpm
        val inZonePercent = if (fallbackBpm in floorBpm..ceilingBpm) FULL_PERCENT_INT else ZERO_PERCENT_INT
        return SplitHeartRateMetrics(fallbackBpm, fallbackBpm, inZonePercent)
    }

    /**
     * Computes the time-weighted integer percentage (`0..100`) of [windowHrSamples] spent inside
     * `[floorBpm, ceilingBpm]` across `[splitStartMillis, splitEndMillis]`.
     *
     * @param windowHrSamples Non-empty sorted valid heart-rate samples inside the split window.
     * @param splitStartMillis Split start UTC timestamp in milliseconds.
     * @param splitEndMillis Split end UTC timestamp in milliseconds.
     * @param floorBpm Lower inclusive Zone 2 BPM bound.
     * @param ceilingBpm Upper inclusive Zone 2 BPM bound.
     */
    private fun computeWindowInZone2Percent(
        windowHrSamples: List<HeartRateSamplePoint>,
        splitStartMillis: Long,
        splitEndMillis: Long,
        floorBpm: Int,
        ceilingBpm: Int,
    ): Int {
        val timestampsMillis = windowHrSamples.map { sample -> sample.timestampEpochMillis }
        var remainingMillis = (splitEndMillis - splitStartMillis).coerceAtLeast(MIN_TAIL_CREDIT_MILLIS)
        var inZoneMillis = ZERO_MILLIS
        var totalMillis = ZERO_MILLIS
        for (index in windowHrSamples.indices) {
            val creditMillis = computeTimestampCreditMillis(timestampsMillis, index, splitEndMillis, remainingMillis)
            remainingMillis -= creditMillis
            totalMillis += creditMillis
            if (windowHrSamples[index].bpm in floorBpm..ceilingBpm) {
                inZoneMillis += creditMillis
            }
        }
        if (totalMillis <= ZERO_MILLIS) return ZERO_PERCENT_INT
        return ((inZoneMillis * PERCENT_SCALE_DOUBLE) / totalMillis)
            .roundToInt()
            .coerceIn(ZERO_PERCENT_INT, FULL_PERCENT_INT)
    }

    /**
     * Computes the integer running percentage (`0..100`) inside [window] from speed or cadence
     * movement samples, defaulting to `100` when neither stream exists.
     *
     * @param window Target split window.
     * @param isFinalSplit Whether [window] is the final split of the session.
     * @param sessionMovementSamples Sorted movement samples across the session.
     */
    private fun computeSplitRunningPercent(
        window: SplitWindow,
        isFinalSplit: Boolean,
        sessionMovementSamples: List<MovementSample>,
    ): Int {
        if (sessionMovementSamples.isEmpty()) return FULL_PERCENT_INT
        val windowSamples = sessionMovementSamples.filter { sample ->
            isTimestampInSplitWindow(window.startEpochMillis, window.endEpochMillis, isFinalSplit, sample.timestampEpochMillis)
        }
        if (windowSamples.isNotEmpty()) {
            val maxBudgetMillis = (window.endEpochMillis - window.startEpochMillis).coerceAtLeast(MIN_TAIL_CREDIT_MILLIS)
            val intervals = buildMovementIntervals(windowSamples, window.endEpochMillis, maxBudgetMillis)
            val totalMillis = intervals.sumOf { interval -> interval.durationMillis }
            if (totalMillis > ZERO_MILLIS) {
                val runningMillis = intervals.filterNot { interval -> interval.isWalking }.sumOf { interval -> interval.durationMillis }
                return ((runningMillis * PERCENT_SCALE_DOUBLE) / totalMillis)
                    .roundToInt()
                    .coerceIn(ZERO_PERCENT_INT, FULL_PERCENT_INT)
            }
        }
        val timestampsMillis = sessionMovementSamples.map { sample -> sample.timestampEpochMillis }
        val fallbackIndex = findFallbackSampleIndex(timestampsMillis, window.startEpochMillis, window.endEpochMillis)
            ?: return FULL_PERCENT_INT
        return if (sessionMovementSamples[fallbackIndex].isWalking) ZERO_PERCENT_INT else FULL_PERCENT_INT
    }

    /**
     * Finds the index of the enclosing or nearest sample timestamp when a split window contains
     * zero samples directly inside its bounds.
     *
     * @param timestampsMillis Non-empty chronologically sorted sample timestamps in milliseconds.
     * @param splitStartMillis Split start UTC timestamp in milliseconds.
     * @param splitEndMillis Split end UTC timestamp in milliseconds.
     */
    private fun findFallbackSampleIndex(
        timestampsMillis: List<Long>,
        splitStartMillis: Long,
        splitEndMillis: Long,
    ): Int? {
        if (timestampsMillis.isEmpty()) return null
        val beforeIndex = timestampsMillis.indexOfLast { ts -> ts < splitStartMillis }
        val afterIndex = timestampsMillis.indexOfFirst { ts -> ts >= splitEndMillis }
        if (beforeIndex <= MISSING_INDEX) return afterIndex.takeIf { index -> index > MISSING_INDEX }
        if (afterIndex <= MISSING_INDEX) return beforeIndex
        val beforeGapMillis = splitStartMillis - timestampsMillis[beforeIndex]
        val afterGapMillis = (timestampsMillis[afterIndex] - splitEndMillis).coerceAtLeast(ZERO_MILLIS)
        return if (beforeGapMillis <= MAX_MOVEMENT_INTERVAL_MILLIS || beforeGapMillis <= afterGapMillis) {
            beforeIndex
        } else {
            afterIndex
        }
    }
}
