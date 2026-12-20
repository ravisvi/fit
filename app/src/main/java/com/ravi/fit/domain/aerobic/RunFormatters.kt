package com.ravi.fit.domain.aerobic

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure presentation formatters converting raw sports-science run metrics into concise,
 * locale-stable UI labels for cards, detail sheets, and trend headers.
 */
object RunFormatters {
    private const val SECONDS_PER_MINUTE: Long = 60L
    private const val SECONDS_PER_HOUR: Long = 3600L
    private const val SECONDS_PER_MINUTE_INT: Int = 60
    private const val METERS_PER_KILOMETER: Double = 1000.0
    private const val ZERO_ELEVATION_METERS: Double = 0.0
    private const val ZERO_CADENCE_SPM: Int = 0
    private const val ZERO_DRIFT_PERCENT: Double = 0.0
    private const val DRIFT_ZERO_NORMALIZATION_THRESHOLD: Double = 0.05

    private const val PLACEHOLDER_VALUE: String = "--"
    private const val PLACEHOLDER_DISTANCE_KM: String = "-- km"
    private const val PLACEHOLDER_PACE_KM: String = "-- /km"
    private const val PLACEHOLDER_CADENCE_SPM: String = "-- spm"
    private const val PLACEHOLDER_ELEVATION_METERS: String = "-- m"

    private const val DURATION_MM_SS_PATTERN: String = "%d:%02d"
    private const val DURATION_HH_MM_SS_PATTERN: String = "%d:%02d:%02d"
    private const val DISTANCE_KM_PATTERN: String = "%.2f km"
    private const val PACE_MIN_PER_KM_PATTERN: String = "%d:%02d /km"
    private const val CADENCE_SPM_PATTERN: String = "%d spm"
    private const val ELEVATION_GAIN_METERS_PATTERN: String = "+%d m"
    private const val FULL_SPLIT_LABEL_PATTERN: String = "Km %d"
    private const val PARTIAL_SPLIT_LABEL_PATTERN: String = "Km %d (%.2f km)"
    private const val EFFICIENCY_FACTOR_PATTERN: String = "%.2f"
    private const val DRIFT_PERCENT_PATTERN: String = "%.1f%%"
    private const val RUN_DATE_PATTERN: String = "EEE, MMM d"

    private val RUN_DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern(RUN_DATE_PATTERN, Locale.US)

    /**
     * Formats a run duration in seconds as `"mm:ss"` under one hour (e.g., `"38:00"`) or
     * `"h:mm:ss"` at or above one hour (e.g., `"1:02:15"`).
     *
     * @param durationSeconds Total run duration in seconds (negative values clamp to `0`).
     */
    fun formatDuration(durationSeconds: Long): String {
        val safeSeconds = durationSeconds.coerceAtLeast(0L)
        if (safeSeconds >= SECONDS_PER_HOUR) {
            val hours = safeSeconds / SECONDS_PER_HOUR
            val minutes = (safeSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
            val seconds = safeSeconds % SECONDS_PER_MINUTE
            return String.format(Locale.US, DURATION_HH_MM_SS_PATTERN, hours, minutes, seconds)
        }
        val minutes = safeSeconds / SECONDS_PER_MINUTE
        val seconds = safeSeconds % SECONDS_PER_MINUTE
        return String.format(Locale.US, DURATION_MM_SS_PATTERN, minutes, seconds)
    }

    /**
     * Formats a distance in meters as kilometers to two decimal places (e.g., `"5.32 km"`),
     * or `"-- km"` when [distanceMeters] is null or non-positive.
     *
     * @param distanceMeters Total run distance in meters, or `null` if unrecorded.
     */
    fun formatDistanceKm(distanceMeters: Double?): String {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters <= 0.0) {
            return PLACEHOLDER_DISTANCE_KM
        }
        val kilometers = distanceMeters / METERS_PER_KILOMETER
        return String.format(Locale.US, DISTANCE_KM_PATTERN, kilometers)
    }

    /**
     * Formats running pace in seconds per kilometer as `"m:ss /km"` (e.g., `"7:05 /km"`),
     * or `"-- /km"` when [paceSecondsPerKm] is null or non-positive.
     *
     * @param paceSecondsPerKm Mean pace in seconds per kilometer, or `null` if unavailable.
     */
    fun formatPaceMinPerKm(paceSecondsPerKm: Int?): String {
        if (paceSecondsPerKm == null || paceSecondsPerKm <= 0) {
            return PLACEHOLDER_PACE_KM
        }
        val minutes = paceSecondsPerKm / SECONDS_PER_MINUTE_INT
        val seconds = paceSecondsPerKm % SECONDS_PER_MINUTE_INT
        return String.format(Locale.US, PACE_MIN_PER_KM_PATTERN, minutes, seconds)
    }

    /**
     * Formats Aerobic Efficiency Factor (`m/min ÷ BPM`) to two decimal places (e.g., `"1.42"`),
     * or `"--"` when [efficiencyFactor] is null or non-positive.
     *
     * @param efficiencyFactor Computed Efficiency Factor value, or `null` if unavailable.
     */
    fun formatEfficiencyFactor(efficiencyFactor: Double?): String {
        if (efficiencyFactor == null || !efficiencyFactor.isFinite() || efficiencyFactor <= 0.0) {
            return PLACEHOLDER_VALUE
        }
        return String.format(Locale.US, EFFICIENCY_FACTOR_PATTERN, efficiencyFactor)
    }

    /**
     * Formats Cardiac Drift (`Pa:HR %`) to one decimal place with a percent sign (e.g., `"3.8%"`),
     * normalizing signed zero / near-zero values (`|driftPercent| < 0.05`) to `"0.0%"`, or `"--"`
     * when [driftPercent] is null or non-finite.
     *
     * @param driftPercent Computed cardiac drift decoupling percentage, or `null` if ineligible.
     */
    fun formatDriftPercent(driftPercent: Double?): String {
        if (driftPercent == null || !driftPercent.isFinite()) {
            return PLACEHOLDER_VALUE
        }
        val normalizedDrift = if (abs(driftPercent) < DRIFT_ZERO_NORMALIZATION_THRESHOLD) {
            ZERO_DRIFT_PERCENT
        } else {
            driftPercent
        }
        return String.format(Locale.US, DRIFT_PERCENT_PATTERN, normalizedDrift)
    }

    /**
     * Formats a UTC epoch timestamp into a short weekday-and-date label (e.g., `"Tue, Nov 24"`).
     *
     * @param epochMillis UTC timestamp of the run start in milliseconds.
     * @param zoneId Time zone used to resolve the local calendar date.
     */
    fun formatRunDateLabel(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(zoneId)
            .format(RUN_DATE_FORMATTER)

    /**
     * Formats rounded average step cadence as `"168 spm"`, or `"-- spm"` when [avgCadenceSpm] is
     * null or non-positive.
     *
     * @param avgCadenceSpm Rounded mean step cadence in steps per minute, or `null` if unavailable.
     */
    fun formatCadenceSpm(avgCadenceSpm: Int?): String {
        if (avgCadenceSpm == null || avgCadenceSpm <= ZERO_CADENCE_SPM) {
            return PLACEHOLDER_CADENCE_SPM
        }
        return String.format(Locale.US, CADENCE_SPM_PATTERN, avgCadenceSpm)
    }

    /**
     * Formats non-negative elevation gain rounded to whole meters with a leading plus sign
     * (e.g., `"+42 m"`), or `"-- m"` when [elevationGainMeters] is null, negative, or non-finite.
     *
     * @param elevationGainMeters Total elevation gained in meters, or `null` if unavailable.
     */
    fun formatElevationGainMeters(elevationGainMeters: Double?): String {
        if (elevationGainMeters == null || !elevationGainMeters.isFinite() || elevationGainMeters < ZERO_ELEVATION_METERS) {
            return PLACEHOLDER_ELEVATION_METERS
        }
        return String.format(Locale.US, ELEVATION_GAIN_METERS_PATTERN, elevationGainMeters.roundToLong())
    }

    /**
     * Formats a [KilometerSplit] header label as `"Km N"` for full kilometer splits or
     * `"Km N (0.42 km)"` for trailing partial splits.
     *
     * @param split Per-kilometer split whose index and partial distance label should be formatted.
     */
    fun formatSplitDistanceLabel(split: KilometerSplit): String {
        if (!split.isPartialSplit) {
            return String.format(Locale.US, FULL_SPLIT_LABEL_PATTERN, split.kilometerIndex)
        }
        val partialKilometers = split.distanceMeters.coerceAtLeast(ZERO_ELEVATION_METERS) / METERS_PER_KILOMETER
        return String.format(Locale.US, PARTIAL_SPLIT_LABEL_PATTERN, split.kilometerIndex, partialKilometers)
    }
}
