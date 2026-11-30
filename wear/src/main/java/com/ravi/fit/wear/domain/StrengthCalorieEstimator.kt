package com.ravi.fit.wear.domain

import kotlin.math.roundToInt

/**
 * Pure-Kotlin gym calorie estimator and watch display formatter.
 *
 * Uses live heart rate from Wear Health Services `MeasureClient` when available and falls back to
 * a moderate resistance-training MET estimate during active sessions without interfering with runs.
 */
object StrengthCalorieEstimator {
    private const val DEFAULT_WEIGHT_KG: Double = 75.0
    private const val DEFAULT_AGE_YEARS: Double = 32.0
    private const val KJ_PER_KCAL: Double = 4.184
    private const val SECONDS_PER_MINUTE: Double = 60.0
    private const val SECONDS_PER_HOUR: Double = 3600.0
    private const val KEYTEL_INTERCEPT: Double = -55.0969
    private const val KEYTEL_HR_COEFF: Double = 0.6309
    private const val KEYTEL_WEIGHT_COEFF: Double = 0.1988
    private const val KEYTEL_AGE_COEFF: Double = 0.2017
    private const val MIN_ACTIVE_KCAL_PER_MIN: Double = 1.5
    private const val FALLBACK_STRENGTH_MET: Double = 4.5
    private const val MIN_VALID_HR_BPM: Int = 40
    private const val MAX_VALID_HR_BPM: Int = 220
    private const val SECONDS_PER_MINUTE_INT: Long = 60L
    private const val MINUTES_PER_HOUR_INT: Long = 60L

    /**
     * Estimates incremental active calories burned over [deltaSeconds] during an active Strength
     * workout, returning `0.0` when [isWorkoutActive] is `false` or [deltaSeconds] `<= 0`.
     *
     * @param isWorkoutActive Whether an active gym session is running.
     * @param heartRateBpm Latest live BPM from `MeasureClient`, or `null` when unavailable.
     * @param deltaSeconds Positive elapsed interval in seconds since the prior tick.
     * @param bodyWeightKg Athlete weight in kilograms used for HR/MET scaling.
     * @return Incremental kilocalories burned during [deltaSeconds].
     */
    fun estimateDeltaKcal(
        isWorkoutActive: Boolean,
        heartRateBpm: Int?,
        deltaSeconds: Long,
        bodyWeightKg: Double = DEFAULT_WEIGHT_KG,
    ): Double {
        if (!isWorkoutActive || deltaSeconds <= 0L) return 0.0
        val kcalPerMinute = if (heartRateBpm != null && heartRateBpm in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM) {
            val kjPerMin = KEYTEL_INTERCEPT +
                (KEYTEL_HR_COEFF * heartRateBpm) +
                (KEYTEL_WEIGHT_COEFF * bodyWeightKg) +
                (KEYTEL_AGE_COEFF * DEFAULT_AGE_YEARS)
            (kjPerMin / KJ_PER_KCAL).coerceAtLeast(MIN_ACTIVE_KCAL_PER_MIN)
        } else {
            (FALLBACK_STRENGTH_MET * bodyWeightKg) / (SECONDS_PER_HOUR / SECONDS_PER_MINUTE)
        }
        return (kcalPerMinute / SECONDS_PER_MINUTE) * deltaSeconds.toDouble()
    }

    /**
     * Formats total [elapsedSeconds] into compact watch-friendly `mm:ss` or `h:mm:ss`.
     *
     * @param elapsedSeconds Non-negative elapsed workout duration in seconds.
     */
    fun formatElapsedTime(elapsedSeconds: Long): String {
        val safeSeconds = elapsedSeconds.coerceAtLeast(0L)
        val hours = safeSeconds / (SECONDS_PER_MINUTE_INT * MINUTES_PER_HOUR_INT)
        val minutes = (safeSeconds / SECONDS_PER_MINUTE_INT) % MINUTES_PER_HOUR_INT
        val seconds = safeSeconds % SECONDS_PER_MINUTE_INT
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    /**
     * Formats countdown [remainingSeconds] into `m:ss` (e.g., `1:30` or `0:09`).
     *
     * @param remainingSeconds Remaining rest timer seconds.
     */
    fun formatCountdown(remainingSeconds: Int): String {
        val safeSeconds = remainingSeconds.coerceAtLeast(0)
        val minutes = safeSeconds / SECONDS_PER_MINUTE_INT.toInt()
        val seconds = safeSeconds % SECONDS_PER_MINUTE_INT.toInt()
        return "%d:%02d".format(minutes, seconds)
    }

    /**
     * Formats accumulated [totalKcal] as a rounded integer calorie label for the watch screen.
     *
     * @param totalKcal Accumulated active workout kilocalories.
     */
    fun roundCalories(totalKcal: Double): Int = totalKcal.coerceAtLeast(0.0).roundToInt()
}
