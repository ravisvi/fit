package com.ravi.fit.domain.aerobic

/**
 * Training-intent classification applied to an imported run for 80/20 polarization tracking
 * and NRC companion logging.
 *
 * @property displayLabel Human-readable label shown on run cards and filter chips.
 * @property isHardEffort Whether this run counts toward the ~20% high-intensity bucket (`true`)
 * or the ~80% aerobic/easy bucket (`false`).
 */
enum class RunTag(
    val displayLabel: String,
    val isHardEffort: Boolean,
) {
    /** Easy aerobic Zone 2 base-building run. */
    EASY_Z2("Easy Z2", false),

    /** High-intensity NRC Speed, Tempo, or Interval session. */
    NRC_SPEED("NRC Speed", true),

    /** Extended aerobic endurance NRC Long Run. */
    NRC_LONG("NRC Long", false),

    /** Low-intensity recovery jog or walk-jog session. */
    RECOVERY("Recovery", false),
    ;

    /**
     * Lookup helpers for persisted [RunTag] enum names.
     */
    companion object {
        /**
         * Resolves a [RunTag] from a persisted string name, defaulting safely to [EASY_Z2]
         * when [rawName] is null, blank, or unrecognized.
         *
         * @param rawName Persisted enum identifier from Room or preferences, if any.
         */
        fun fromStoredName(rawName: String?): RunTag {
            if (rawName.isNullOrBlank()) return EASY_Z2
            val trimmed = rawName.trim()
            return entries.firstOrNull { entry -> entry.name.equals(trimmed, ignoreCase = true) }
                ?: EASY_Z2
        }
    }
}

/**
 * Single instantaneous heart-rate sample captured during a run session.
 *
 * @property timestampEpochMillis UTC epoch timestamp of the measurement in milliseconds.
 * @property bpm Instantaneous heart rate in beats per minute.
 */
data class HeartRateSamplePoint(
    val timestampEpochMillis: Long,
    val bpm: Int,
)

/**
 * Single instantaneous speed sample captured during a run session.
 *
 * @property timestampEpochMillis UTC epoch timestamp of the measurement in milliseconds.
 * @property metersPerSecond Instantaneous running speed in meters per second.
 */
data class SpeedSamplePoint(
    val timestampEpochMillis: Long,
    val metersPerSecond: Double,
)

/**
 * Raw Health Connect run session payload prior to sports-science aerobic analysis.
 *
 * @property sessionId Unique Health Connect exercise session identifier.
 * @property title Optional user- or app-supplied workout title from Health Connect.
 * @property startTimeEpochMillis Session start UTC timestamp in milliseconds.
 * @property endTimeEpochMillis Session end UTC timestamp in milliseconds.
 * @property distanceMeters Total recorded session distance in meters, or `null` when unavailable.
 * @property heartRateSamples Raw heart-rate stream associated with the session time window.
 * @property speedSamples Raw GPS/sensor speed stream associated with the session time window.
 */
data class RawRunRecord(
    val sessionId: String,
    val title: String?,
    val startTimeEpochMillis: Long,
    val endTimeEpochMillis: Long,
    val distanceMeters: Double?,
    val heartRateSamples: List<HeartRateSamplePoint>,
    val speedSamples: List<SpeedSamplePoint>,
)

/**
 * Time-in-zone distribution relative to the athlete's configured Zone 2 heart-rate window,
 * exposing normalized integer percentages (`0..100`) that sum to `100` whenever tracked time `> 0`.
 *
 * @property belowZoneSeconds Seconds spent strictly below the Zone 2 floor BPM.
 * @property inZone2Seconds Seconds spent inclusively within `[floorBpm, ceilingBpm]`.
 * @property aboveZoneSeconds Seconds spent strictly above the Zone 2 ceiling BPM.
 */
data class ZoneBreakdown(
    val belowZoneSeconds: Long,
    val inZone2Seconds: Long,
    val aboveZoneSeconds: Long,
) {
    /** Total non-negative seconds tracked across all three heart-rate zones. */
    val totalTrackedSeconds: Long =
        belowZoneSeconds.coerceAtLeast(0L) +
            inZone2Seconds.coerceAtLeast(0L) +
            aboveZoneSeconds.coerceAtLeast(0L)

    private val normalizedPercents: IntArray = computeNormalizedPercents(
        belowSeconds = belowZoneSeconds.coerceAtLeast(0L),
        inZoneSeconds = inZone2Seconds.coerceAtLeast(0L),
        aboveSeconds = aboveZoneSeconds.coerceAtLeast(0L),
        totalSeconds = totalTrackedSeconds,
    )

    /** Integer percentage (`0..100`) of tracked time spent below Zone 2. */
    val belowZonePercent: Int
        get() = normalizedPercents[BELOW_INDEX]

    /** Integer percentage (`0..100`) of tracked time spent in Zone 2. */
    val inZone2Percent: Int
        get() = normalizedPercents[IN_ZONE_2_INDEX]

    /** Integer percentage (`0..100`) of tracked time spent above Zone 2. */
    val aboveZonePercent: Int
        get() = normalizedPercents[ABOVE_INDEX]

    /**
     * Largest-remainder percentage normalization helpers for [ZoneBreakdown].
     */
    companion object {
        private const val PERCENT_SCALE: Long = 100L
        private const val BUCKET_COUNT: Int = 3
        private const val BELOW_INDEX: Int = 0
        private const val IN_ZONE_2_INDEX: Int = 1
        private const val ABOVE_INDEX: Int = 2

        /**
         * Computes integer percentages (`0..100`) across the three HR buckets using exact integer
         * largest-remainder rounding so non-zero totals always sum to `100`.
         *
         * @param belowSeconds Clamped non-negative seconds below Zone 2.
         * @param inZoneSeconds Clamped non-negative seconds inside Zone 2.
         * @param aboveSeconds Clamped non-negative seconds above Zone 2.
         * @param totalSeconds Sum of tracked seconds across all three buckets.
         */
        private fun computeNormalizedPercents(
            belowSeconds: Long,
            inZoneSeconds: Long,
            aboveSeconds: Long,
            totalSeconds: Long,
        ): IntArray {
            if (totalSeconds <= 0L) return IntArray(BUCKET_COUNT)
            val scaled = longArrayOf(
                belowSeconds * PERCENT_SCALE,
                inZoneSeconds * PERCENT_SCALE,
                aboveSeconds * PERCENT_SCALE,
            )
            val percents = IntArray(BUCKET_COUNT) { index -> (scaled[index] / totalSeconds).toInt() }
            val remainders = LongArray(BUCKET_COUNT) { index -> scaled[index] % totalSeconds }
            distributeRemainderPoints(percents, remainders)
            return percents
        }

        /**
         * Assigns leftover percentage points (`0..2`) to the buckets with the largest division
         * remainders, prioritizing Zone 2 on exact ties.
         *
         * @param percents Mutable array of floor integer percentages to adjust in place.
         * @param remainders Exact modulo remainders corresponding to each bucket in [percents].
         */
        private fun distributeRemainderPoints(
            percents: IntArray,
            remainders: LongArray,
        ) {
            val remainderPoints = PERCENT_SCALE.toInt() - percents.sum()
            if (remainderPoints <= 0) return
            val priorityOrder = listOf(IN_ZONE_2_INDEX, BELOW_INDEX, ABOVE_INDEX)
                .sortedByDescending { index -> remainders[index] }
            for (step in 0 until remainderPoints) {
                percents[priorityOrder[step]] += 1
            }
        }
    }
}

/**
 * Aerobic decoupling (`Pa:HR %`) comparison between the first and second halves of a run
 * after excluding the initial warm-up window.
 *
 * @property firstHalfEf Efficiency Factor (`m/min ÷ avg BPM`) during the post-warmup first half.
 * @property secondHalfEf Efficiency Factor (`m/min ÷ avg BPM`) during the post-warmup second half.
 * @property firstHalfAvgBpm Rounded mean heart rate in BPM during the first half.
 * @property secondHalfAvgBpm Rounded mean heart rate in BPM during the second half.
 * @property firstHalfPaceSecondsPerKm Mean pace in seconds per kilometer in the first half, if known.
 * @property secondHalfPaceSecondsPerKm Mean pace in seconds per kilometer in the second half, if known.
 * @property driftPercent Percentage drop in Efficiency Factor from first half to second half.
 * @property isAerobicallyStable `true` when [driftPercent] is strictly under the `5.0%` threshold.
 */
data class CardiacDriftResult(
    val firstHalfEf: Double,
    val secondHalfEf: Double,
    val firstHalfAvgBpm: Int,
    val secondHalfAvgBpm: Int,
    val firstHalfPaceSecondsPerKm: Int?,
    val secondHalfPaceSecondsPerKm: Int?,
    val driftPercent: Double,
    val isAerobicallyStable: Boolean,
)

/**
 * Fully analyzed run combining Health Connect sensor metrics, Zone 2 adherence, Efficiency Factor,
 * Cardiac Drift decoupling, and local athlete annotations.
 *
 * @property sessionId Unique Health Connect exercise session identifier.
 * @property displayTitle Clean display title shown in the Runs feed.
 * @property startTimeEpochMillis Session start UTC timestamp in milliseconds.
 * @property durationSeconds Total non-negative session duration in seconds.
 * @property distanceMeters Total distance in meters, or `null` when unavailable.
 * @property avgPaceSecondsPerKm Overall mean pace in seconds per kilometer, or `null` when unavailable.
 * @property avgHeartRateBpm Rounded average heart rate in BPM across valid samples, or `null`.
 * @property maxHeartRateBpm Peak heart rate in BPM across valid samples, or `null`.
 * @property zoneBreakdown Time-in-zone breakdown relative to the athlete's Zone 2 bounds.
 * @property efficiencyFactor Aerobic Efficiency Factor (`m/min ÷ avg BPM`), or `null` when unavailable.
 * @property cardiacDrift Post-warmup first-half vs. second-half decoupling analysis, or `null` if ineligible.
 * @property longestContinuousZone2Seconds Longest unbroken streak of Zone 2 intervals in seconds.
 * @property runTag Athlete-assigned [RunTag] classification.
 * @property notes Free-form athlete notes saved for this run.
 */
data class AnalyzedRun(
    val sessionId: String,
    val displayTitle: String,
    val startTimeEpochMillis: Long,
    val durationSeconds: Long,
    val distanceMeters: Double?,
    val avgPaceSecondsPerKm: Int?,
    val avgHeartRateBpm: Int?,
    val maxHeartRateBpm: Int?,
    val zoneBreakdown: ZoneBreakdown,
    val efficiencyFactor: Double?,
    val cardiacDrift: CardiacDriftResult?,
    val longestContinuousZone2Seconds: Long,
    val runTag: RunTag,
    val notes: String,
)

/**
 * Stage A Base-Builder progression state tracking the athlete's journey toward 60 minutes of
 * continuous, aerobically stable (`< 5%` drift) Zone 2 running.
 *
 * @property longestZone2Minutes Best continuous Zone 2 streak achieved in a single run, in minutes.
 * @property milestoneTargetMinutes Target continuous Zone 2 minutes required to unlock Stage B (`60`).
 * @property isMilestoneUnlocked `true` once a run achieves `>= 60` continuous Zone 2 minutes with stable drift.
 * @property suggestedNextLongRunMinutes Safe `+10%` (or `-20%` deload) next long-run target in minutes.
 * @property isDeloadWeek `true` on every 4th consecutive active running week to shed cumulative fatigue.
 * @property currentWeekZone2Minutes Total Zone 2 minutes accumulated in the current Monday–Sunday ISO week.
 */
data class BaseBuilderProgress(
    val longestZone2Minutes: Int = 0,
    val milestoneTargetMinutes: Int = MILESTONE_TARGET_MINUTES,
    val isMilestoneUnlocked: Boolean = false,
    val suggestedNextLongRunMinutes: Int = DEFAULT_STARTING_LONG_RUN_MINUTES,
    val isDeloadWeek: Boolean = false,
    val currentWeekZone2Minutes: Int = 0,
) {
    /**
     * Domain defaults for the Stage A 60-minute continuous Zone 2 progression model.
     */
    companion object {
        /** Continuous Zone 2 duration target (in minutes) that unlocks NRC Plan Mode. */
        const val MILESTONE_TARGET_MINUTES: Int = 60

        /** Default long-run starting duration (in minutes) before any runs are logged. */
        const val DEFAULT_STARTING_LONG_RUN_MINUTES: Int = 25
    }
}

/**
 * Weekly 80/20 training intensity distribution summary for Stage B NRC Plan / Log Mode.
 *
 * @property easyMinutes Total weekly duration (in minutes) across easy/aerobic runs.
 * @property hardMinutes Total weekly duration (in minutes) across hard/speed runs.
 * @property easyPercent Integer percentage (`0..100`) of weekly running minutes spent easy.
 * @property hardPercent Integer percentage (`0..100`) of weekly running minutes spent hard.
 * @property isOnTarget8020 `true` when weekly running volume is non-zero and easy share meets target.
 */
data class PolarizationSummary(
    val easyMinutes: Int = 0,
    val hardMinutes: Int = 0,
    val easyPercent: Int = 0,
    val hardPercent: Int = 0,
    val isOnTarget8020: Boolean = false,
)
