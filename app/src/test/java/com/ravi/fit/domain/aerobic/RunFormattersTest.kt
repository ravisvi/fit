package com.ravi.fit.domain.aerobic

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM unit tests verifying [RunFormatters] presentation formatting across durations, distances,
 * paces, Efficiency Factor, Cardiac Drift (`Pa:HR %`), and timezone-aware run date labels.
 */
class RunFormattersTest {

    /**
     * Verifies [RunFormatters.formatDuration] under one hour (`"mm:ss"`), at/above one hour
     * (`"h:mm:ss"`), and clamping negative durations to `"0:00"`.
     */
    @Test
    fun formatDuration_handlesZeroSubMinuteMinutesHoursAndNegativeClamping() {
        assertEquals("0:00", RunFormatters.formatDuration(-15L))
        assertEquals("0:00", RunFormatters.formatDuration(0L))
        assertEquals("0:05", RunFormatters.formatDuration(5L))
        assertEquals("0:45", RunFormatters.formatDuration(45L))
        assertEquals("38:00", RunFormatters.formatDuration(2_280L))
        assertEquals("59:59", RunFormatters.formatDuration(3_599L))
        assertEquals("1:00:00", RunFormatters.formatDuration(3_600L))
        assertEquals("1:02:15", RunFormatters.formatDuration(3_735L))
    }

    /**
     * Verifies [RunFormatters.formatDistanceKm] for positive meter distances and placeholder
     * fallback (`"-- km"`) on `null`, zero, negative, or non-finite inputs.
     */
    @Test
    fun formatDistanceKm_formatsPositiveMetersAndFallsBackOnInvalidValues() {
        assertEquals("5.32 km", RunFormatters.formatDistanceKm(5_320.0))
        assertEquals("10.00 km", RunFormatters.formatDistanceKm(10_000.0))
        assertEquals("0.42 km", RunFormatters.formatDistanceKm(424.0))
        assertEquals("-- km", RunFormatters.formatDistanceKm(null))
        assertEquals("-- km", RunFormatters.formatDistanceKm(0.0))
        assertEquals("-- km", RunFormatters.formatDistanceKm(-250.0))
        assertEquals("-- km", RunFormatters.formatDistanceKm(Double.NaN))
        assertEquals("-- km", RunFormatters.formatDistanceKm(Double.POSITIVE_INFINITY))
    }

    /**
     * Verifies [RunFormatters.formatPaceMinPerKm] zero-padded seconds formatting and placeholder
     * fallback (`"-- /km"`) on `null` or non-positive paces.
     */
    @Test
    fun formatPaceMinPerKm_formatsMinutesAndPaddedSecondsOrPlaceholder() {
        assertEquals("7:05 /km", RunFormatters.formatPaceMinPerKm(425))
        assertEquals("6:00 /km", RunFormatters.formatPaceMinPerKm(360))
        assertEquals("4:59 /km", RunFormatters.formatPaceMinPerKm(299))
        assertEquals("-- /km", RunFormatters.formatPaceMinPerKm(null))
        assertEquals("-- /km", RunFormatters.formatPaceMinPerKm(0))
        assertEquals("-- /km", RunFormatters.formatPaceMinPerKm(-180))
    }

    /**
     * Verifies [RunFormatters.formatEfficiencyFactor] two-decimal rounding and `"--"` fallback
     * on `null`, non-positive, or non-finite values.
     */
    @Test
    fun formatEfficiencyFactor_formatsTwoDecimalsOrPlaceholder() {
        assertEquals("1.42", RunFormatters.formatEfficiencyFactor(1.423))
        assertEquals("1.50", RunFormatters.formatEfficiencyFactor(1.5))
        assertEquals("--", RunFormatters.formatEfficiencyFactor(null))
        assertEquals("--", RunFormatters.formatEfficiencyFactor(0.0))
        assertEquals("--", RunFormatters.formatEfficiencyFactor(-1.1))
        assertEquals("--", RunFormatters.formatEfficiencyFactor(Double.NaN))
        assertEquals("--", RunFormatters.formatEfficiencyFactor(Double.POSITIVE_INFINITY))
    }

    /**
     * Verifies [RunFormatters.formatDriftPercent] single-decimal percent formatting (including
     * zero and negative coupling gains) and `"--"` fallback on `null` or non-finite values.
     */
    @Test
    fun formatDriftPercent_formatsPositiveZeroAndNegativeDriftOrPlaceholder() {
        assertEquals("3.8%", RunFormatters.formatDriftPercent(3.84))
        assertEquals("0.0%", RunFormatters.formatDriftPercent(0.0))
        assertEquals("0.0%", RunFormatters.formatDriftPercent(-0.0))
        assertEquals("0.0%", RunFormatters.formatDriftPercent(-0.04))
        assertEquals("0.0%", RunFormatters.formatDriftPercent(0.04))
        assertEquals("-0.1%", RunFormatters.formatDriftPercent(-0.05))
        assertEquals("-1.2%", RunFormatters.formatDriftPercent(-1.24))
        assertEquals("--", RunFormatters.formatDriftPercent(null))
        assertEquals("--", RunFormatters.formatDriftPercent(Double.NaN))
        assertEquals("--", RunFormatters.formatDriftPercent(Double.NEGATIVE_INFINITY))
    }

    /**
     * Verifies [RunFormatters.formatRunDateLabel] with explicit [ZoneId.of] `"UTC"` and across a
     * UTC midnight timezone boundary.
     */
    @Test
    fun formatRunDateLabel_withExplicitUtcZone_formatsShortWeekdayAndMonthDay() {
        val tuesdayAfternoonUtc = parseIsoEpochMillis("2026-11-24T14:30:00Z")
        val wednesdayEarlyUtc = parseIsoEpochMillis("2026-11-25T01:30:00Z")

        assertEquals("Tue, Nov 24", RunFormatters.formatRunDateLabel(tuesdayAfternoonUtc, UTC_ZONE))
        assertEquals("Wed, Nov 25", RunFormatters.formatRunDateLabel(wednesdayEarlyUtc, UTC_ZONE))
        assertEquals("Tue, Nov 24", RunFormatters.formatRunDateLabel(wednesdayEarlyUtc, PACIFIC_ZONE))
    }

    /**
     * Parses an ISO-8601 instant string (e.g., `"2026-11-24T14:30:00Z"`) into UTC epoch milliseconds.
     *
     * @param isoInstant ISO-8601 UTC timestamp string.
     */
    private fun parseIsoEpochMillis(isoInstant: String): Long =
        Instant.parse(isoInstant).toEpochMilli()

    /**
     * Deterministic [ZoneId] constants for [RunFormattersTest].
     */
    companion object {
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")
        private val PACIFIC_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
    }
}
