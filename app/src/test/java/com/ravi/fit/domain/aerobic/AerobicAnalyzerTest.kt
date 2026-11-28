package com.ravi.fit.domain.aerobic

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive JVM unit tests verifying [RunTag], [ZoneBreakdown], and [AerobicAnalyzer]
 * sports-science calculations across Zone 2 adherence, Efficiency Factor, Cardiac Drift
 * (`Pa:HR %`), Stage A 60-minute milestone progression, and Stage B 80/20 polarization.
 */
class AerobicAnalyzerTest {

    /**
     * Verifies that [RunTag.fromStoredName] resolves all valid enum names (including case/whitespace
     * variations) and preserves expected `isHardEffort` flags.
     */
    @Test
    fun runTagFromStoredName_withValidNames_resolvesEnumAndHardEffortFlag() {
        assertEquals(RunTag.EASY_Z2, RunTag.fromStoredName("EASY_Z2"))
        assertEquals(RunTag.NRC_SPEED, RunTag.fromStoredName("NRC_SPEED"))
        assertEquals(RunTag.NRC_LONG, RunTag.fromStoredName("NRC_LONG"))
        assertEquals(RunTag.RECOVERY, RunTag.fromStoredName("RECOVERY"))
        assertEquals(RunTag.NRC_SPEED, RunTag.fromStoredName("  nrc_speed  "))
        assertFalse(RunTag.EASY_Z2.isHardEffort)
        assertTrue(RunTag.NRC_SPEED.isHardEffort)
        assertFalse(RunTag.NRC_LONG.isHardEffort)
        assertFalse(RunTag.RECOVERY.isHardEffort)
    }

    /**
     * Verifies that [RunTag.fromStoredName] safely defaults to [RunTag.EASY_Z2] when the persisted
     * value is `null`, blank, or unrecognized.
     */
    @Test
    fun runTagFromStoredName_withNullBlankOrUnknown_defaultsToEasyZone2() {
        assertEquals(RunTag.EASY_Z2, RunTag.fromStoredName(null))
        assertEquals(RunTag.EASY_Z2, RunTag.fromStoredName(""))
        assertEquals(RunTag.EASY_Z2, RunTag.fromStoredName("   "))
        assertEquals(RunTag.EASY_Z2, RunTag.fromStoredName("UNKNOWN_WORKOUT_TAG"))
    }

    /**
     * Verifies that [ZoneBreakdown] reports `0 / 0 / 0` percentages when total tracked seconds
     * are zero or negative.
     */
    @Test
    fun zoneBreakdown_withZeroOrNegativeSeconds_returnsZeroPercents() {
        val empty = ZoneBreakdown(belowZoneSeconds = 0L, inZone2Seconds = 0L, aboveZoneSeconds = 0L)
        val clamped = ZoneBreakdown(belowZoneSeconds = -10L, inZone2Seconds = 0L, aboveZoneSeconds = -5L)

        assertEquals(0L, empty.totalTrackedSeconds)
        assertZonePercents(empty, expectedBelow = 0, expectedInZone2 = 0, expectedAbove = 0)
        assertEquals(0L, clamped.totalTrackedSeconds)
        assertZonePercents(clamped, expectedBelow = 0, expectedInZone2 = 0, expectedAbove = 0)
    }

    /**
     * Verifies that [ZoneBreakdown] largest-remainder rounding sums to `100` on uneven `1 / 1 / 1`
     * splits and reports `0 / 100 / 0` for pure Zone 2 sessions.
     */
    @Test
    fun zoneBreakdown_withUnevenAndPureZone2Splits_normalizesToHundredPercent() {
        val uneven = ZoneBreakdown(belowZoneSeconds = 1L, inZone2Seconds = 1L, aboveZoneSeconds = 1L)
        val pureZone2 = ZoneBreakdown(belowZoneSeconds = 0L, inZone2Seconds = 1800L, aboveZoneSeconds = 0L)

        assertEquals(100, uneven.belowZonePercent + uneven.inZone2Percent + uneven.aboveZonePercent)
        assertZonePercents(uneven, expectedBelow = 33, expectedInZone2 = 34, expectedAbove = 33)
        assertZonePercents(pureZone2, expectedBelow = 0, expectedInZone2 = 100, expectedAbove = 0)
    }

    /**
     * Verifies that [AerobicAnalyzer.analyzeRun] discards optical PPG spikes (`< 30` or `> 240` BPM)
     * and samples falling outside `[startTimeEpochMillis, endTimeEpochMillis]`.
     */
    @Test
    fun analyzeRun_filtersOpticalPpgSpikesAndOutOfWindowSamples() {
        val samples = listOf(
            hrPoint(offsetSeconds = -5L, bpm = 135),
            hrPoint(offsetSeconds = 0L, bpm = 29),
            hrPoint(offsetSeconds = 10L, bpm = 241),
            hrPoint(offsetSeconds = 40L, bpm = 140),
            hrPoint(offsetSeconds = 20L, bpm = 130),
            hrPoint(offsetSeconds = 65L, bpm = 185),
        )
        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 60L, hrSamples = samples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(135, analyzed.avgHeartRateBpm)
        assertEquals(140, analyzed.maxHeartRateBpm)
        assertEquals(ZoneBreakdown(0L, 40L, 0L), analyzed.zoneBreakdown)
    }

    /**
     * Verifies that [AerobicAnalyzer.analyzeRun] credits Below (`< 126`), In Zone 2 (`126..144`),
     * and Above (`> 144`) intervals accurately while capping sensor dropout gaps at `60s`.
     */
    @Test
    fun analyzeRun_creditsZonesAcrossBoundsAndCapsDropoutGapsAtSixtySeconds() {
        val samples = listOf(
            hrPoint(offsetSeconds = 0L, bpm = 125),
            hrPoint(offsetSeconds = 30L, bpm = 126),
            hrPoint(offsetSeconds = 150L, bpm = 144),
            hrPoint(offsetSeconds = 170L, bpm = 145),
        )
        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 200L, hrSamples = samples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(30L, analyzed.zoneBreakdown.belowZoneSeconds)
        assertEquals(80L, analyzed.zoneBreakdown.inZone2Seconds)
        assertEquals(30L, analyzed.zoneBreakdown.aboveZoneSeconds)
        assertTrue(analyzed.zoneBreakdown.totalTrackedSeconds <= analyzed.durationSeconds)
    }

    /**
     * Verifies that [AerobicAnalyzer.analyzeRun] clamps total credited zone seconds so they never
     * exceed whole-second `durationSeconds` even when sub-second session bounds truncate budget.
     */
    @Test
    fun analyzeRun_clampsTotalTrackedZoneSecondsToSessionDurationBudget() {
        val raw = RawRunRecord(
            sessionId = "clamp-session",
            title = null,
            startTimeEpochMillis = BASE_START_MILLIS + 500L,
            endTimeEpochMillis = BASE_START_MILLIS + 3_400L,
            distanceMeters = null,
            heartRateSamples = listOf(
                HeartRateSamplePoint(BASE_START_MILLIS + 500L, 134),
                HeartRateSamplePoint(BASE_START_MILLIS + 1_500L, 136),
                HeartRateSamplePoint(BASE_START_MILLIS + 2_500L, 150),
            ),
            speedSamples = emptyList(),
        )

        val analyzed = AerobicAnalyzer.analyzeRun(raw, DEFAULT_FLOOR_BPM, DEFAULT_CEILING_BPM)

        assertEquals("Outdoor Run", analyzed.displayTitle)
        assertEquals(2L, analyzed.durationSeconds)
        assertEquals(2L, analyzed.zoneBreakdown.totalTrackedSeconds)
        assertEquals(ZoneBreakdown(0L, 2L, 0L), analyzed.zoneBreakdown)
    }

    /**
     * Verifies `longestContinuousZone2Seconds` for an uninterrupted Zone 2 block versus a run
     * interrupted mid-session by an above-ceiling surge spike.
     */
    @Test
    fun analyzeRun_longestContinuousZone2_distinguishesInterruptedFromUninterruptedStreaks() {
        val continuousSamples = buildUniformHrStream(0L, 240L, stepSeconds = 30L, bpm = 135)
        val interruptedSamples = buildUniformHrStream(0L, 90L, stepSeconds = 30L, bpm = 135) +
            listOf(hrPoint(offsetSeconds = 120L, bpm = 152)) +
            buildUniformHrStream(150L, 300L, stepSeconds = 30L, bpm = 138)

        val continuousRun = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 270L, hrSamples = continuousSamples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )
        val interruptedRun = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 330L, hrSamples = interruptedSamples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(270L, continuousRun.longestContinuousZone2Seconds)
        assertEquals(300L, interruptedRun.zoneBreakdown.inZone2Seconds)
        assertEquals(30L, interruptedRun.zoneBreakdown.aboveZoneSeconds)
        assertEquals(180L, interruptedRun.longestContinuousZone2Seconds)
    }

    /**
     * Verifies B25: sub-second jittered ~1 Hz samples (`999 ms` gaps) accumulate in milliseconds so
     * a 60-minute Zone 2 run credits all `3600s` without losing fractional intervals.
     */
    @Test
    fun analyzeRun_withJitteredSubSecondIntervals_preservesMillisecondZone2Credit() {
        val sampleCount = 3600
        val jitteredSamples = (0 until sampleCount).map { idx ->
            HeartRateSamplePoint(
                timestampEpochMillis = BASE_START_MILLIS + (idx * 999L),
                bpm = 136,
            )
        }

        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 3600L, hrSamples = jitteredSamples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(3600L, analyzed.zoneBreakdown.inZone2Seconds)
        assertEquals(3600L, analyzed.longestContinuousZone2Seconds)
    }

    /**
     * Verifies B25: a sensor dropout exceeding `60s` caps interval credit at `60s` AND resets
     * the continuous Zone 2 streak so separate bouts are not stitched together.
     */
    @Test
    fun analyzeRun_whenDropoutExceedsSixtySeconds_resetsLongestContinuousZone2Streak() {
        val samples = buildUniformHrStream(0L, 120L, stepSeconds = 30L, bpm = 136) +
            buildUniformHrStream(240L, 300L, stepSeconds = 30L, bpm = 136)

        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 330L, hrSamples = samples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(270L, analyzed.zoneBreakdown.inZone2Seconds)
        assertEquals(180L, analyzed.longestContinuousZone2Seconds)
    }

    /**
     * Verifies Efficiency Factor (`Speed ÷ Avg HR`) and pace (`sec/km`) derived from `distanceMeters`,
     * and verifies EF fallback to `speedSamples` when `distanceMeters` is `null`.
     */
    @Test
    fun analyzeRun_efficiencyFactorAndPace_usesDistanceAndFallsBackToSpeedStream() {
        val hrStream = buildUniformHrStream(0L, 1770L, stepSeconds = 30L, bpm = 125)
        val distanceRun = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 1800L, distanceMeters = 6000.0, hrSamples = hrStream),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )
        val speedFallbackRun = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(
                durationSeconds = 1800L,
                distanceMeters = null,
                hrSamples = buildUniformHrStream(0L, 1770L, stepSeconds = 30L, bpm = 135),
                speedSamples = buildUniformSpeedStream(0L, 1770L, stepSeconds = 30L, metersPerSecond = 3.0),
            ),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        assertEquals(300, distanceRun.avgPaceSecondsPerKm)
        assertEquals(1.60, checkNotNull(distanceRun.efficiencyFactor), FLOAT_TOLERANCE)
        assertNull(speedFallbackRun.avgPaceSecondsPerKm)
        assertEquals(180.0 / 135.0, checkNotNull(speedFallbackRun.efficiencyFactor), FLOAT_TOLERANCE)
    }

    /**
     * Verifies that Cardiac Drift (`Pa:HR %`) is `null` when run duration is under 20 minutes (`1199s`).
     */
    @Test
    fun analyzeRun_cardiacDrift_returnsNullWhenDurationUnderTwentyMinutes() {
        val raw = createRawRun(
            durationSeconds = 1199L,
            distanceMeters = 3500.0,
            hrSamples = buildUniformHrStream(0L, 1170L, stepSeconds = 30L, bpm = 136),
            speedSamples = buildUniformSpeedStream(0L, 1170L, stepSeconds = 30L, metersPerSecond = 3.0),
        )

        val analyzed = AerobicAnalyzer.analyzeRun(raw, DEFAULT_FLOOR_BPM, DEFAULT_CEILING_BPM)

        assertNull(analyzed.cardiacDrift)
    }

    /**
     * Verifies that Cardiac Drift excludes the first 5 minutes (`300s`) warm-up window so low
     * initial warm-up HR and speed do not distort the first-half Efficiency Factor.
     */
    @Test
    fun analyzeRun_cardiacDrift_excludesFiveMinuteWarmupFromFirstHalfCalculation() {
        val hrSamples = buildUniformHrStream(0L, 270L, stepSeconds = 30L, bpm = 92) +
            buildUniformHrStream(300L, 1470L, stepSeconds = 30L, bpm = 135)
        val speedSamples = buildUniformSpeedStream(0L, 270L, stepSeconds = 30L, metersPerSecond = 1.6) +
            buildUniformSpeedStream(300L, 1470L, stepSeconds = 30L, metersPerSecond = 3.0)

        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 1500L, hrSamples = hrSamples, speedSamples = speedSamples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        val drift = checkNotNull(analyzed.cardiacDrift)
        assertEquals(135, drift.firstHalfAvgBpm)
        assertEquals(135, drift.secondHalfAvgBpm)
        assertEquals(0.0, drift.driftPercent, FLOAT_TOLERANCE)
        assertTrue(drift.isAerobicallyStable)
    }

    /**
     * Verifies that a steady coupled Zone 2 run with slight second-half HR rise computes `< 5.0%`
     * decoupling and marks `isAerobicallyStable = true`.
     */
    @Test
    fun analyzeRun_cardiacDrift_marksSteadyCoupledRunUnderFivePercentAsStable() {
        val hrSamples = buildUniformHrStream(0L, 1320L, stepSeconds = 30L, bpm = 135) +
            buildUniformHrStream(1350L, 2400L, stepSeconds = 30L, bpm = 139)
        val speedSamples = buildUniformSpeedStream(0L, 2400L, stepSeconds = 30L, metersPerSecond = 3.0)

        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = createRawRun(durationSeconds = 2400L, hrSamples = hrSamples, speedSamples = speedSamples),
            floorBpm = DEFAULT_FLOOR_BPM,
            ceilingBpm = DEFAULT_CEILING_BPM,
        )

        val drift = checkNotNull(analyzed.cardiacDrift)
        assertEquals((4.0 / 139.0) * 100.0, drift.driftPercent, FLOAT_TOLERANCE)
        assertTrue(drift.isAerobicallyStable)
    }

    /**
     * Verifies that Cardiac Drift flags `isAerobicallyStable = false` (`>= 5.0%`) when
     * second-half heart rate rises substantially at constant running speed.
     */
    @Test
    fun analyzeRun_cardiacDrift_flagsUnstableDecouplingWhenSecondHalfHeartRateRises() {
        val raw = createRawRun(
            durationSeconds = 2400L,
            hrSamples = buildUniformHrStream(0L, 1320L, 30L, 133) + buildUniformHrStream(1350L, 2400L, 30L, 145),
            speedSamples = buildUniformSpeedStream(0L, 2400L, 30L, 3.0),
        )

        val drift = checkNotNull(AerobicAnalyzer.analyzeRun(raw, DEFAULT_FLOOR_BPM, DEFAULT_CEILING_BPM).cardiacDrift)

        assertTrue(drift.driftPercent >= AerobicAnalyzer.STABLE_DRIFT_THRESHOLD_PERCENT)
        assertFalse(drift.isAerobicallyStable)
    }

    /**
     * Verifies that Cardiac Drift flags `isAerobicallyStable = false` (`>= 5.0%`) when
     * second-half speed drops at constant heart rate.
     */
    @Test
    fun analyzeRun_cardiacDrift_flagsUnstableDecouplingWhenSecondHalfSpeedDrops() {
        val raw = createRawRun(
            durationSeconds = 2400L,
            hrSamples = buildUniformHrStream(0L, 2400L, 30L, 140),
            speedSamples = buildUniformSpeedStream(0L, 1320L, 30L, 3.0) + buildUniformSpeedStream(1350L, 2400L, 30L, 2.7),
        )

        val drift = checkNotNull(AerobicAnalyzer.analyzeRun(raw, DEFAULT_FLOOR_BPM, DEFAULT_CEILING_BPM).cardiacDrift)

        assertEquals(10.0, drift.driftPercent, FLOAT_TOLERANCE)
        assertFalse(drift.isAerobicallyStable)
    }

    /**
     * Verifies that Cardiac Drift falls back to overall session distance speed when `speedSamples`
     * is empty and `distanceMeters > 0`.
     */
    @Test
    fun analyzeRun_cardiacDrift_fallsBackToSessionAverageSpeedWhenSpeedStreamEmpty() {
        val hrSamples = buildUniformHrStream(0L, 1320L, stepSeconds = 30L, bpm = 135) +
            buildUniformHrStream(1350L, 2400L, stepSeconds = 30L, bpm = 150)
        val raw = createRawRun(
            durationSeconds = 2400L,
            distanceMeters = 6000.0,
            hrSamples = hrSamples,
            speedSamples = emptyList(),
        )

        val drift = checkNotNull(AerobicAnalyzer.analyzeRun(raw, DEFAULT_FLOOR_BPM, DEFAULT_CEILING_BPM).cardiacDrift)

        assertNotNull(drift.firstHalfPaceSecondsPerKm)
        assertEquals(150.0 / 135.0, drift.firstHalfEf, FLOAT_TOLERANCE)
        assertEquals(1.0, drift.secondHalfEf, FLOAT_TOLERANCE)
        assertEquals(10.0, drift.driftPercent, FLOAT_TOLERANCE)
        assertFalse(drift.isAerobicallyStable)
    }

    /**
     * Verifies Stage A [AerobicAnalyzer.computeBaseBuilderProgress] defaults when no runs exist.
     */
    @Test
    fun computeBaseBuilderProgress_withEmptyRuns_returnsDefaultStartingTargets() {
        val progress = AerobicAnalyzer.computeBaseBuilderProgress(
            runs = emptyList(),
            nowEpochMillis = epochMillisOnUtcNoon(CURRENT_WEEK_WED),
            zoneId = UTC_ZONE,
        )

        assertEquals(0, progress.longestZone2Minutes)
        assertEquals(60, progress.milestoneTargetMinutes)
        assertEquals(25, progress.suggestedNextLongRunMinutes)
        assertFalse(progress.isMilestoneUnlocked)
        assertFalse(progress.isDeloadWeek)
        assertEquals(0, progress.currentWeekZone2Minutes)
    }

    /**
     * Verifies `+10%` weekly long-run growth (`38 min -> 42 min`) and upper clamping at `60 min`
     * during non-deload build weeks.
     */
    @Test
    fun computeBaseBuilderProgress_inBuildWeeks_growsByTenPercentAndClampsAtSixtyMinutes() {
        val thirtyEightMinProgress = AerobicAnalyzer.computeBaseBuilderProgress(
            runs = listOf(createAnalyzedRunFixture("r1", CURRENT_WEEK_MON, durationMinutes = 38, inZone2Minutes = 35)),
            nowEpochMillis = epochMillisOnUtcNoon(CURRENT_WEEK_WED),
            zoneId = UTC_ZONE,
        )
        val nearCapProgress = AerobicAnalyzer.computeBaseBuilderProgress(
            runs = listOf(createAnalyzedRunFixture("r2", CURRENT_WEEK_MON, durationMinutes = 58, inZone2Minutes = 55)),
            nowEpochMillis = epochMillisOnUtcNoon(CURRENT_WEEK_WED),
            zoneId = UTC_ZONE,
        )

        assertFalse(thirtyEightMinProgress.isDeloadWeek)
        assertEquals(42, thirtyEightMinProgress.suggestedNextLongRunMinutes)
        assertEquals(35, thirtyEightMinProgress.currentWeekZone2Minutes)
        assertEquals(60, nearCapProgress.suggestedNextLongRunMinutes)
    }

    /**
     * Verifies that the 4th consecutive active ISO week triggers a `-20%` deload (`40 min -> 32 min`).
     */
    @Test
    fun computeBaseBuilderProgress_onFourthConsecutiveActiveIsoWeek_triggersTwentyPercentDeload() {
        val fourWeekRuns = listOf(
            createAnalyzedRunFixture("w1", CURRENT_WEEK_MON.minusWeeks(3), durationMinutes = 30),
            createAnalyzedRunFixture("w2", CURRENT_WEEK_MON.minusWeeks(2), durationMinutes = 33),
            createAnalyzedRunFixture("w3", CURRENT_WEEK_MON.minusWeeks(1), durationMinutes = 36),
            createAnalyzedRunFixture("w4", CURRENT_WEEK_MON, durationMinutes = 40),
        )

        val progress = AerobicAnalyzer.computeBaseBuilderProgress(
            runs = fourWeekRuns,
            nowEpochMillis = epochMillisOnUtcNoon(CURRENT_WEEK_WED),
            zoneId = UTC_ZONE,
        )

        assertTrue(progress.isDeloadWeek)
        assertEquals(32, progress.suggestedNextLongRunMinutes)
    }

    /**
     * Verifies B26: `isDeloadWeek` depends on completed prior consecutive weeks so logging the first
     * run of Week 4 or Week 5 never flips a week between build and deload mid-week.
     */
    @Test
    fun computeBaseBuilderProgress_deloadFlagRemainsStableBeforeAndAfterFirstRunOfWeek() {
        val threePriorWeeks = listOf(
            createAnalyzedRunFixture("w1", CURRENT_WEEK_MON.minusWeeks(3), durationMinutes = 30),
            createAnalyzedRunFixture("w2", CURRENT_WEEK_MON.minusWeeks(2), durationMinutes = 33),
            createAnalyzedRunFixture("w3", CURRENT_WEEK_MON.minusWeeks(1), durationMinutes = 40),
        )
        val fourPriorWeeks = threePriorWeeks + createAnalyzedRunFixture("w4", CURRENT_WEEK_MON, durationMinutes = 32)
        val week4Now = epochMillisOnUtcNoon(CURRENT_WEEK_WED)
        val week5Now = epochMillisOnUtcNoon(CURRENT_WEEK_WED.plusWeeks(1))

        val week4BeforeRun = AerobicAnalyzer.computeBaseBuilderProgress(threePriorWeeks, week4Now, UTC_ZONE)
        val week4AfterRun = AerobicAnalyzer.computeBaseBuilderProgress(fourPriorWeeks, week4Now, UTC_ZONE)
        val week5BeforeRun = AerobicAnalyzer.computeBaseBuilderProgress(fourPriorWeeks, week5Now, UTC_ZONE)
        val week5AfterRun = AerobicAnalyzer.computeBaseBuilderProgress(
            runs = fourPriorWeeks + createAnalyzedRunFixture("w5", CURRENT_WEEK_MON.plusWeeks(1), durationMinutes = 40),
            nowEpochMillis = week5Now,
            zoneId = UTC_ZONE,
        )

        assertTrue(week4BeforeRun.isDeloadWeek)
        assertTrue(week4AfterRun.isDeloadWeek)
        assertFalse(week5BeforeRun.isDeloadWeek)
        assertFalse(week5AfterRun.isDeloadWeek)
    }

    /**
     * Verifies that the 60-minute continuous Zone 2 milestone remains locked when cardiac drift is
     * `7.5%` (`>= 5.0%`) and unlocks once a `>= 60 min` Zone 2 run achieves `< 5.0%` drift.
     */
    @Test
    fun computeBaseBuilderProgress_sixtyMinuteMilestone_requiresStableCardiacDrift() {
        val nowMillis = epochMillisOnUtcNoon(CURRENT_WEEK_WED)
        val highDriftSixtyMinRun = createAnalyzedRunFixture(
            "high-drift-60", CURRENT_WEEK_MON, durationMinutes = 65, inZone2Minutes = 60, driftPercent = 7.5,
        )
        val stableSixtyMinRun = createAnalyzedRunFixture(
            "stable-60", CURRENT_WEEK_WED, durationMinutes = 65, inZone2Minutes = 60, driftPercent = 3.4,
        )

        val locked = AerobicAnalyzer.computeBaseBuilderProgress(listOf(highDriftSixtyMinRun), nowMillis, UTC_ZONE)
        val unlocked = AerobicAnalyzer.computeBaseBuilderProgress(listOf(highDriftSixtyMinRun, stableSixtyMinRun), nowMillis, UTC_ZONE)

        assertEquals(60, locked.longestZone2Minutes)
        assertFalse(locked.isMilestoneUnlocked)
        assertTrue(unlocked.isMilestoneUnlocked)
    }

    /**
     * Verifies [AerobicAnalyzer.computeWeeklyPolarization] across an empty week, an on-target
     * `82% / 18%` week (filtering out prior-week runs and grouping `EASY_Z2`, `NRC_LONG`, and
     * `RECOVERY` as easy vs `NRC_SPEED` as hard), and an off-target `50% / 50%` week.
     */
    @Test
    fun computeWeeklyPolarization_filtersCurrentIsoWeekAndEvaluates8020Distribution() {
        val priorWeekHard = createAnalyzedRunFixture("old", CURRENT_WEEK_MON.minusDays(2), 90, runTag = RunTag.NRC_SPEED)
        val polarizedRuns = listOf(
            priorWeekHard,
            createAnalyzedRunFixture("e1", CURRENT_WEEK_MON, durationMinutes = 60, runTag = RunTag.EASY_Z2),
            createAnalyzedRunFixture("e2", CURRENT_WEEK_MON.plusDays(1), durationMinutes = 90, runTag = RunTag.NRC_LONG),
            createAnalyzedRunFixture("e3", CURRENT_WEEK_MON.plusDays(2), durationMinutes = 30, runTag = RunTag.RECOVERY),
            createAnalyzedRunFixture("h1", CURRENT_WEEK_MON.plusDays(3), durationMinutes = 40, runTag = RunTag.NRC_SPEED),
        )
        val fiftyFiftyRuns = listOf(
            createAnalyzedRunFixture("e50", CURRENT_WEEK_MON, durationMinutes = 40, runTag = RunTag.EASY_Z2),
            createAnalyzedRunFixture("h50", CURRENT_WEEK_WED, durationMinutes = 40, runTag = RunTag.NRC_SPEED),
        )

        val emptyWeek = AerobicAnalyzer.computeWeeklyPolarization(listOf(priorWeekHard), epochMillisOnUtcNoon(CURRENT_WEEK_WED), UTC_ZONE)
        val onTarget = AerobicAnalyzer.computeWeeklyPolarization(polarizedRuns, epochMillisOnUtcNoon(CURRENT_WEEK_WED), UTC_ZONE)
        val offTarget = AerobicAnalyzer.computeWeeklyPolarization(fiftyFiftyRuns, epochMillisOnUtcNoon(CURRENT_WEEK_WED), UTC_ZONE)

        assertEquals(PolarizationSummary(0, 0, 0, 0, isOnTarget8020 = false), emptyWeek)
        assertEquals(PolarizationSummary(180, 40, 82, 18, isOnTarget8020 = true), onTarget)
        assertEquals(PolarizationSummary(40, 40, 50, 50, isOnTarget8020 = false), offTarget)
    }

    /**
     * Asserts integer percentage values on [ZoneBreakdown].
     *
     * @param breakdown Target [ZoneBreakdown] under test.
     * @param expectedBelow Expected integer percentage below Zone 2.
     * @param expectedInZone2 Expected integer percentage inside Zone 2.
     * @param expectedAbove Expected integer percentage above Zone 2.
     */
    private fun assertZonePercents(
        breakdown: ZoneBreakdown,
        expectedBelow: Int,
        expectedInZone2: Int,
        expectedAbove: Int,
    ) {
        assertEquals(expectedBelow, breakdown.belowZonePercent)
        assertEquals(expectedInZone2, breakdown.inZone2Percent)
        assertEquals(expectedAbove, breakdown.aboveZonePercent)
    }

    /**
     * Creates a single [HeartRateSamplePoint] offset in seconds from [BASE_START_MILLIS].
     *
     * @param offsetSeconds Signed offset in seconds relative to [BASE_START_MILLIS].
     * @param bpm Heart-rate value in beats per minute.
     */
    private fun hrPoint(
        offsetSeconds: Long,
        bpm: Int,
    ): HeartRateSamplePoint = HeartRateSamplePoint(
        timestampEpochMillis = BASE_START_MILLIS + (offsetSeconds * MILLIS_PER_SECOND),
        bpm = bpm,
    )

    /**
     * Builds an evenly spaced stream of [HeartRateSamplePoint] readings at constant [bpm].
     *
     * @param startSeconds Inclusive start offset in seconds from [BASE_START_MILLIS].
     * @param endSecondsInclusive Inclusive end offset in seconds from [BASE_START_MILLIS].
     * @param stepSeconds Positive interval step in seconds between consecutive samples.
     * @param bpm Constant heart-rate value in beats per minute.
     */
    private fun buildUniformHrStream(
        startSeconds: Long,
        endSecondsInclusive: Long,
        stepSeconds: Long,
        bpm: Int,
    ): List<HeartRateSamplePoint> =
        (startSeconds..endSecondsInclusive step stepSeconds).map { sec -> hrPoint(sec, bpm) }

    /**
     * Builds an evenly spaced stream of [SpeedSamplePoint] readings at constant [metersPerSecond].
     *
     * @param startSeconds Inclusive start offset in seconds from [BASE_START_MILLIS].
     * @param endSecondsInclusive Inclusive end offset in seconds from [BASE_START_MILLIS].
     * @param stepSeconds Positive interval step in seconds between consecutive samples.
     * @param metersPerSecond Constant running speed in meters per second.
     */
    private fun buildUniformSpeedStream(
        startSeconds: Long,
        endSecondsInclusive: Long,
        stepSeconds: Long,
        metersPerSecond: Double,
    ): List<SpeedSamplePoint> =
        (startSeconds..endSecondsInclusive step stepSeconds).map { sec ->
            SpeedSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), metersPerSecond)
        }

    /**
     * Creates a [RawRunRecord] fixture anchored at [BASE_START_MILLIS].
     *
     * @param durationSeconds Total session duration in seconds.
     * @param distanceMeters Optional session distance in meters.
     * @param hrSamples Heart-rate sample stream for the session.
     * @param speedSamples Speed sample stream for the session.
     * @param title Optional session title.
     */
    private fun createRawRun(
        durationSeconds: Long,
        distanceMeters: Double? = null,
        hrSamples: List<HeartRateSamplePoint> = emptyList(),
        speedSamples: List<SpeedSamplePoint> = emptyList(),
        title: String? = "Morning Run",
    ): RawRunRecord = RawRunRecord(
        sessionId = "session-$durationSeconds",
        title = title,
        startTimeEpochMillis = BASE_START_MILLIS,
        endTimeEpochMillis = BASE_START_MILLIS + (durationSeconds * MILLIS_PER_SECOND),
        distanceMeters = distanceMeters,
        heartRateSamples = hrSamples,
        speedSamples = speedSamples,
    )

    /**
     * Creates an [AnalyzedRun] fixture on [startDate] at noon UTC for multi-week progression tests.
     *
     * @param sessionId Unique run identifier.
     * @param startDate Calendar date in UTC when the run started.
     * @param durationMinutes Total run duration in minutes.
     * @param inZone2Minutes Minutes spent inside Zone 2.
     * @param longestContinuousZone2Seconds Longest unbroken Zone 2 streak in seconds.
     * @param driftPercent Optional cardiac drift percentage (`null` when ineligible).
     * @param runTag Assigned [RunTag] classification.
     */
    private fun createAnalyzedRunFixture(
        sessionId: String,
        startDate: LocalDate,
        durationMinutes: Int,
        inZone2Minutes: Int = durationMinutes,
        longestContinuousZone2Seconds: Long = inZone2Minutes * 60L,
        driftPercent: Double? = 2.5,
        runTag: RunTag = RunTag.EASY_Z2,
    ): AnalyzedRun = AnalyzedRun(
        sessionId = sessionId,
        displayTitle = "Run $sessionId",
        startTimeEpochMillis = epochMillisOnUtcNoon(startDate),
        durationSeconds = durationMinutes * 60L,
        distanceMeters = durationMinutes * 180.0,
        avgPaceSecondsPerKm = 333,
        avgHeartRateBpm = 136,
        maxHeartRateBpm = 142,
        zoneBreakdown = ZoneBreakdown(0L, inZone2Minutes * 60L, 0L),
        efficiencyFactor = 1.32,
        cardiacDrift = driftPercent?.let { pct -> buildCardiacDriftFixture(pct) },
        longestContinuousZone2Seconds = longestContinuousZone2Seconds,
        runTag = runTag,
        notes = "",
    )

    /**
     * Creates a [CardiacDriftResult] fixture with stability derived from [driftPercent].
     *
     * @param driftPercent Percentage decoupling between first and second active halves.
     */
    private fun buildCardiacDriftFixture(driftPercent: Double): CardiacDriftResult =
        CardiacDriftResult(
            firstHalfEf = 1.35,
            secondHalfEf = 1.35 * (1.0 - driftPercent / 100.0),
            firstHalfAvgBpm = 135,
            secondHalfAvgBpm = 140,
            firstHalfPaceSecondsPerKm = 330,
            secondHalfPaceSecondsPerKm = 330,
            driftPercent = driftPercent,
            isAerobicallyStable = driftPercent < AerobicAnalyzer.STABLE_DRIFT_THRESHOLD_PERCENT,
        )

    /**
     * Converts [date] at `12:00` noon UTC into epoch milliseconds.
     *
     * @param date Target [LocalDate] in UTC.
     */
    private fun epochMillisOnUtcNoon(date: LocalDate): Long =
        ZonedDateTime.of(date, LocalTime.NOON, UTC_ZONE).toInstant().toEpochMilli()

    /**
     * Shared deterministic constants for [AerobicAnalyzerTest].
     */
    companion object {
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")
        private val CURRENT_WEEK_MON: LocalDate = LocalDate.of(2026, 11, 23)
        private val CURRENT_WEEK_WED: LocalDate = LocalDate.of(2026, 11, 25)
        private const val BASE_START_MILLIS: Long = 1_795_435_200_000L
        private const val MILLIS_PER_SECOND: Long = 1_000L
        private const val DEFAULT_FLOOR_BPM: Int = 126
        private const val DEFAULT_CEILING_BPM: Int = 144
        private const val FLOAT_TOLERANCE: Double = 1e-4
    }
}
