package com.ravi.fit.domain.aerobic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests verifying [SplitAnalyzer] per-kilometer splits, step-cadence aggregation,
 * [RunWalkDurability] late-walking detection, `< 15s` GPS speed-dip immunity, cadence-only and
 * distance-only fallbacks, [AerobicAnalyzer.analyzeRun] split integration, and [RunFormatters]
 * Phase 3 presentation helpers.
 */
class SplitAnalyzerTest {

    /**
     * Verifies the Run #1 late-walking scenario (Km 1–2 running at `2.5 m/s` / `166 spm`, Km 3–4
     * plus `160m` partial split walking at `1.35 m/s` / `115 spm`) produces `5` splits with exact
     * paces, Zone 2 %, cadence, late-split `runningPercent` drop, and [RunWalkDurability] breakdown.
     */
    @Test
    fun computeSplitsAndDurability_lateWalkingScenario_verifiesSplitsPartialTailCadenceZone2AndDurability() {
        val raw = buildLateWalkingRunRecord()

        val splits = SplitAnalyzer.computeKilometerSplits(raw, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)
        val durability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(raw, LATE_WALK_TOTAL_SECONDS))

        assertEquals(EXPECTED_FIVE_SPLITS, splits.size)
        assertEarlyRunningSplits(km1 = splits[FIRST_SPLIT_INDEX], km2 = splits[SECOND_SPLIT_INDEX])
        assertLateWalkingSplits(
            km3 = splits[THIRD_SPLIT_INDEX],
            km4 = splits[FOURTH_SPLIT_INDEX],
            partialTail = splits[FIFTH_SPLIT_INDEX],
        )
        assertLateWalkingDurability(durability)
    }

    /**
     * Verifies a 100% continuous Zone 2 run reports `isContinuousRun == true`, `walkBreaksCount == 0`,
     * `walkingPercent == 0`, and `continuousRunBeforeFirstWalkSeconds == durationSeconds`.
     */
    @Test
    fun computeRunWalkDurability_continuousZone2Run_reportsFullContinuousRunAndZeroWalkBreaks() {
        val raw = buildContinuousZone2RunRecord()

        val durability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(raw, CONTINUOUS_RUN_SECONDS))
        val splits = SplitAnalyzer.computeKilometerSplits(raw, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)

        assertTrue(durability.isContinuousRun)
        assertEquals(ZERO_WALK_BREAKS, durability.walkBreaksCount)
        assertEquals(FULL_PERCENT, durability.runningPercent)
        assertEquals(ZERO_PERCENT, durability.walkingPercent)
        assertEquals(CONTINUOUS_RUN_SECONDS, durability.continuousRunBeforeFirstWalkSeconds)
        assertEquals(EXPECTED_FIVE_SPLITS, splits.size)
        assertTrue(splits.all { split -> split.runningPercent == FULL_PERCENT && split.inZone2Percent == FULL_PERCENT })
    }

    /**
     * Verifies brief `< 15s` GPS speed dips (`5s` and `14s`) do NOT register a sustained walk break
     * (`walkBreaksCount == 0`), whereas a `15s` walking interval triggers `walkBreaksCount == 1`.
     */
    @Test
    fun computeRunWalkDurability_subFifteenSecondGpsSpeedDip_ignoresGlitchUntilFifteenSecondThreshold() {
        val fiveSecondDipRun = buildSteadyRunWithSpeedDip(DIP_START_SECONDS, FIVE_SECOND_DIP)
        val fourteenSecondDipRun = buildSteadyRunWithSpeedDip(DIP_START_SECONDS, FOURTEEN_SECOND_DIP)
        val fifteenSecondWalkRun = buildSteadyRunWithSpeedDip(DIP_START_SECONDS, FIFTEEN_SECOND_WALK)

        val fiveSecDurability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(fiveSecondDipRun, CONTINUOUS_RUN_SECONDS))
        val fourteenSecDurability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(fourteenSecondDipRun, CONTINUOUS_RUN_SECONDS))
        val fifteenSecDurability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(fifteenSecondWalkRun, CONTINUOUS_RUN_SECONDS))

        assertTrue(fiveSecDurability.isContinuousRun)
        assertEquals(ZERO_WALK_BREAKS, fiveSecDurability.walkBreaksCount)
        assertEquals(ZERO_WALK_BREAKS, fourteenSecDurability.walkBreaksCount)
        assertEquals(CONTINUOUS_RUN_SECONDS, fourteenSecDurability.continuousRunBeforeFirstWalkSeconds)
        assertEquals(SINGLE_WALK_BREAK, fifteenSecDurability.walkBreaksCount)
        assertEquals(DIP_START_SECONDS, fifteenSecDurability.continuousRunBeforeFirstWalkSeconds)
    }

    /**
     * Verifies cadence-only fallback when `speedSamples` is empty: filters physiological outliers,
     * classifies `< 145 spm` as walking, and computes split cadence and `runningPercent`.
     */
    @Test
    fun computeSplitsAndDurability_cadenceOnlyFallbackWhenSpeedEmpty_usesCadenceThresholdAndFiltersSpikes() {
        val raw = buildCadenceOnlyFallbackRunRecord()

        val avgCadence = SplitAnalyzer.computeAverageCadenceSpm(raw)
        val durability = checkNotNull(SplitAnalyzer.computeRunWalkDurability(raw, CADENCE_FALLBACK_SECONDS))
        val splits = SplitAnalyzer.computeKilometerSplits(raw, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)

        assertEquals(EXPECTED_BLENDED_CADENCE_SPM, avgCadence)
        assertEquals(CADENCE_RUNNING_SECONDS, durability.runningSeconds)
        assertEquals(CADENCE_WALKING_SECONDS, durability.walkingSeconds)
        assertEquals(SIXTY_SEVEN_PERCENT, durability.runningPercent)
        assertEquals(THIRTY_THREE_PERCENT, durability.walkingPercent)
        assertEquals(CADENCE_RUNNING_SECONDS, durability.continuousRunBeforeFirstWalkSeconds)
        assertEquals(SINGLE_WALK_BREAK, durability.walkBreaksCount)
        assertFalse(durability.isContinuousRun)
        assertEquals(TWO_SPLITS_COUNT, splits.size)
        assertEquals(FULL_PERCENT, splits[FIRST_SPLIT_INDEX].runningPercent)
        assertEquals(THIRTY_THREE_PERCENT, splits[SECOND_SPLIT_INDEX].runningPercent)
        assertEquals(EXPECTED_SECOND_KM_CADENCE_SPM, splits[SECOND_SPLIT_INDEX].avgCadenceSpm)
    }

    /**
     * Verifies distance-only fallback ignores `< 50m` tail noise (`3049m` -> `3` full splits),
     * emits a partial split at `>= 50m` (`3050m` -> `4` splits), and returns empty for `< 50m` total.
     */
    @Test
    fun computeKilometerSplits_distanceOnlyFallback_ignoresSubFiftyMeterTailNoise() {
        val subFiftyTailRun = buildDistanceOnlyRunRecord(THREE_KM_PLUS_NOISE_METERS)
        val exactFiftyTailRun = buildDistanceOnlyRunRecord(THREE_KM_PLUS_FIFTY_METERS)
        val tinyTotalRun = buildDistanceOnlyRunRecord(SUB_FIFTY_NOISE_METERS)

        val subFiftySplits = SplitAnalyzer.computeKilometerSplits(subFiftyTailRun, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)
        val exactFiftySplits = SplitAnalyzer.computeKilometerSplits(exactFiftyTailRun, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)
        val tinySplits = SplitAnalyzer.computeKilometerSplits(tinyTotalRun, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)

        assertEquals(THREE_SPLITS_COUNT, subFiftySplits.size)
        assertFalse(subFiftySplits.any { split -> split.isPartialSplit })
        assertTrue(subFiftySplits.all { split -> split.runningPercent == FULL_PERCENT && split.avgCadenceSpm == null })
        assertNull(SplitAnalyzer.computeRunWalkDurability(subFiftyTailRun, DISTANCE_FALLBACK_SECONDS))
        assertEquals(FOUR_SPLITS_COUNT, exactFiftySplits.size)
        assertTrue(exactFiftySplits.last().isPartialSplit)
        assertEquals(SplitAnalyzer.MIN_PARTIAL_SPLIT_METERS, exactFiftySplits.last().distanceMeters, METERS_TOLERANCE)
        assertTrue(tinySplits.isEmpty())
    }

    /**
     * Verifies [RunFormatters.formatCadenceSpm], [RunFormatters.formatElevationGainMeters], and
     * [RunFormatters.formatSplitDistanceLabel] across valid and placeholder inputs.
     */
    @Test
    fun runFormatters_formatCadenceElevationAndSplitDistanceLabel_handlesValidAndPlaceholderInputs() {
        val fullSplit = createSplitFixture(index = THIRD_KM_NUMBER, meters = SplitAnalyzer.METERS_PER_KILOMETER, isPartial = false)
        val partialSplit = createSplitFixture(index = FIFTH_KM_NUMBER, meters = PARTIAL_LABEL_METERS, isPartial = true)

        assertEquals("166 spm", RunFormatters.formatCadenceSpm(EXPECTED_RUN_CADENCE_SPM))
        assertEquals("-- spm", RunFormatters.formatCadenceSpm(ZERO_CADENCE_SPM))
        assertEquals("-- spm", RunFormatters.formatCadenceSpm(NEGATIVE_CADENCE_SPM))
        assertEquals("-- spm", RunFormatters.formatCadenceSpm(null))

        assertEquals("+42 m", RunFormatters.formatElevationGainMeters(ROUND_DOWN_ELEVATION_METERS))
        assertEquals("+43 m", RunFormatters.formatElevationGainMeters(ROUND_UP_ELEVATION_METERS))
        assertEquals("+0 m", RunFormatters.formatElevationGainMeters(ZERO_ELEVATION_METERS))
        assertEquals("-- m", RunFormatters.formatElevationGainMeters(NEGATIVE_ELEVATION_METERS))
        assertEquals("-- m", RunFormatters.formatElevationGainMeters(Double.NaN))
        assertEquals("-- m", RunFormatters.formatElevationGainMeters(null))

        assertEquals("Km 3", RunFormatters.formatSplitDistanceLabel(fullSplit))
        assertEquals("Km 5 (0.42 km)", RunFormatters.formatSplitDistanceLabel(partialSplit))
    }

    /**
     * Verifies [AerobicAnalyzer.analyzeRun] wires `splits`, `avgCadenceSpm`, `runWalkDurability`,
     * and non-negative `elevationGainMeters` sanitization onto [AnalyzedRun].
     */
    @Test
    fun analyzeRun_populatesSplitsCadenceRunWalkDurabilityAndSanitizesNegativeElevation() {
        val validElevationRun = buildContinuousZone2RunRecord().copy(elevationGainMeters = ROUND_UP_ELEVATION_METERS)
        val negativeElevationRun = validElevationRun.copy(elevationGainMeters = NEGATIVE_ELEVATION_METERS)

        val analyzedValid = AerobicAnalyzer.analyzeRun(validElevationRun, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)
        val analyzedNegative = AerobicAnalyzer.analyzeRun(negativeElevationRun, ZONE2_FLOOR_BPM, ZONE2_CEILING_BPM)

        assertEquals(EXPECTED_FIVE_SPLITS, analyzedValid.splits.size)
        assertEquals(CONTINUOUS_CADENCE_SPM_INT, analyzedValid.avgCadenceSpm)
        assertEquals(ROUND_UP_ELEVATION_METERS, checkNotNull(analyzedValid.elevationGainMeters), METERS_TOLERANCE)
        assertTrue(checkNotNull(analyzedValid.runWalkDurability).isContinuousRun)
        assertNull(analyzedNegative.elevationGainMeters)
    }

    /**
     * Asserts Km 1 and Km 2 steady running telemetry on the late-walking scenario.
     *
     * @param km1 First kilometer split (`0..1000m`).
     * @param km2 Second kilometer split (`1000..2000m`).
     */
    private fun assertEarlyRunningSplits(
        km1: KilometerSplit,
        km2: KilometerSplit,
    ) {
        assertFalse(km1.isPartialSplit)
        assertFalse(km2.isPartialSplit)
        assertEquals(SplitAnalyzer.METERS_PER_KILOMETER, km1.distanceMeters, METERS_TOLERANCE)
        assertEquals(EXPECTED_RUNNING_PACE_SEC_PER_KM, km1.paceSecondsPerKm)
        assertEquals(EXPECTED_RUNNING_PACE_SEC_PER_KM, km2.paceSecondsPerKm)
        assertEquals(EXPECTED_RUN_CADENCE_SPM, km1.avgCadenceSpm)
        assertEquals(EXPECTED_RUN_CADENCE_SPM, km2.avgCadenceSpm)
        assertEquals(FULL_PERCENT, km1.inZone2Percent)
        assertEquals(HALF_PERCENT, km2.inZone2Percent)
        assertEquals(FULL_PERCENT, km1.runningPercent)
        assertEquals(FULL_PERCENT, km2.runningPercent)
    }

    /**
     * Asserts Km 3, Km 4, and trailing partial Km 5 walking telemetry on the late-walking scenario.
     *
     * @param km3 Third kilometer split (`2000..3000m`).
     * @param km4 Fourth kilometer split (`3000..4000m`).
     * @param partialTail Trailing partial split (`4000..4160m`).
     */
    private fun assertLateWalkingSplits(
        km3: KilometerSplit,
        km4: KilometerSplit,
        partialTail: KilometerSplit,
    ) {
        assertFalse(km3.isPartialSplit)
        assertFalse(km4.isPartialSplit)
        assertTrue(partialTail.isPartialSplit)
        assertEquals(EXPECTED_PARTIAL_TAIL_METERS, partialTail.distanceMeters, METERS_TOLERANCE)
        assertEquals(EXPECTED_WALKING_PACE_SEC_PER_KM, km3.paceSecondsPerKm)
        assertEquals(EXPECTED_WALKING_PACE_SEC_PER_KM, km4.paceSecondsPerKm)
        assertEquals(EXPECTED_WALKING_PACE_SEC_PER_KM, partialTail.paceSecondsPerKm)
        assertEquals(EXPECTED_WALK_CADENCE_SPM, km3.avgCadenceSpm)
        assertEquals(EXPECTED_WALK_CADENCE_SPM, partialTail.avgCadenceSpm)
        assertEquals(FULL_PERCENT, km3.inZone2Percent)
        assertEquals(ZERO_PERCENT, km3.runningPercent)
        assertEquals(ZERO_PERCENT, km4.runningPercent)
        assertEquals(ZERO_PERCENT, partialTail.runningPercent)
    }

    /**
     * Asserts session-level [RunWalkDurability] fields for the Run #1 late-walking scenario.
     *
     * @param durability Computed [RunWalkDurability] under verification.
     */
    private fun assertLateWalkingDurability(durability: RunWalkDurability) {
        assertFalse(durability.isContinuousRun)
        assertTrue(durability.walkBreaksCount >= SINGLE_WALK_BREAK)
        assertEquals(EARLY_RUNNING_SECONDS, durability.runningSeconds)
        assertEquals(LATE_WALKING_SECONDS, durability.walkingSeconds)
        assertEquals(THIRTY_THREE_PERCENT, durability.runningPercent)
        assertEquals(SIXTY_SEVEN_PERCENT, durability.walkingPercent)
        assertEquals(EARLY_RUNNING_SECONDS, durability.continuousRunBeforeFirstWalkSeconds)
    }

    /**
     * Builds the `4160m` (`40 min`) Run #1 late-walking [RawRunRecord]: `800s` at `2.5 m/s` (`166 spm`)
     * followed by `1600s` at `1.35 m/s` (`115 spm`).
     */
    private fun buildLateWalkingRunRecord(): RawRunRecord {
        val sampleOffsets = (ZERO_OFFSET_SECONDS until LATE_WALK_TOTAL_SECONDS step TEN_SECOND_STEP).toList()
        val speedSamples = sampleOffsets.map { sec ->
            val speed = if (sec < EARLY_RUNNING_SECONDS) STEADY_RUN_SPEED_MPS else WALKING_SPEED_MPS
            SpeedSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), speed)
        }
        val cadenceSamples = sampleOffsets.map { sec ->
            val cadence = if (sec < EARLY_RUNNING_SECONDS) RUNNING_CADENCE_SPM else WALKING_CADENCE_SPM
            CadenceSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), cadence)
        }
        val hrSamples = sampleOffsets.map { sec ->
            val bpm = if (sec in KM2_SURGE_START_SECONDS until EARLY_RUNNING_SECONDS) ABOVE_ZONE2_BPM else ZONE2_STEADY_BPM
            HeartRateSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), bpm)
        }
        return RawRunRecord(
            sessionId = "run-1-late-walking",
            title = "Zone 2 Base Run",
            startTimeEpochMillis = BASE_START_MILLIS,
            endTimeEpochMillis = BASE_START_MILLIS + (LATE_WALK_TOTAL_SECONDS * MILLIS_PER_SECOND),
            distanceMeters = LATE_WALK_TOTAL_METERS,
            heartRateSamples = hrSamples,
            speedSamples = speedSamples,
            cadenceSamples = cadenceSamples,
        )
    }

    /**
     * Builds a `4500m` (`30 min`) 100% continuous Zone 2 [RawRunRecord] at `2.5 m/s` and `168 spm`.
     */
    private fun buildContinuousZone2RunRecord(): RawRunRecord {
        val offsets = (ZERO_OFFSET_SECONDS until CONTINUOUS_RUN_SECONDS step TEN_SECOND_STEP).toList()
        return RawRunRecord(
            sessionId = "continuous-z2-run",
            title = "Steady Zone 2 Run",
            startTimeEpochMillis = BASE_START_MILLIS,
            endTimeEpochMillis = BASE_START_MILLIS + (CONTINUOUS_RUN_SECONDS * MILLIS_PER_SECOND),
            distanceMeters = CONTINUOUS_RUN_METERS,
            heartRateSamples = offsets.map { sec -> HeartRateSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), ZONE2_STEADY_BPM) },
            speedSamples = offsets.map { sec -> SpeedSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), STEADY_RUN_SPEED_MPS) },
            cadenceSamples = offsets.map { sec -> CadenceSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), CONTINUOUS_CADENCE_SPM) },
        )
    }

    /**
     * Builds an `1800s` steady running [RawRunRecord] interrupted by a single low-speed dip starting
     * at [dipStartSeconds] and lasting [dipDurationSeconds].
     *
     * @param dipStartSeconds Offset in seconds from session start when speed drops below walking threshold.
     * @param dipDurationSeconds Duration in seconds before speed recovers to running speed.
     */
    private fun buildSteadyRunWithSpeedDip(
        dipStartSeconds: Long,
        dipDurationSeconds: Long,
    ): RawRunRecord {
        val baseGrid = (ZERO_OFFSET_SECONDS until CONTINUOUS_RUN_SECONDS step THIRTY_SECOND_STEP)
            .filter { sec -> sec != dipStartSeconds }
            .map { sec -> SpeedSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), STEADY_RUN_SPEED_MPS) }
        val dipPair = listOf(
            SpeedSamplePoint(BASE_START_MILLIS + (dipStartSeconds * MILLIS_PER_SECOND), GPS_GLITCH_SPEED_MPS),
            SpeedSamplePoint(BASE_START_MILLIS + ((dipStartSeconds + dipDurationSeconds) * MILLIS_PER_SECOND), STEADY_RUN_SPEED_MPS),
        )
        return RawRunRecord(
            sessionId = "dip-$dipDurationSeconds",
            title = "GPS Dip Run",
            startTimeEpochMillis = BASE_START_MILLIS,
            endTimeEpochMillis = BASE_START_MILLIS + (CONTINUOUS_RUN_SECONDS * MILLIS_PER_SECOND),
            distanceMeters = CONTINUOUS_RUN_METERS,
            heartRateSamples = emptyList(),
            speedSamples = (baseGrid + dipPair).sortedBy { sample -> sample.timestampEpochMillis },
        )
    }

    /**
     * Builds a `2000m` (`900s`) [RawRunRecord] with `speedSamples = emptyList()`, `600s` of running
     * cadence (`165 spm`), `300s` of walking cadence (`112 spm`), and physiological spike outliers.
     */
    private fun buildCadenceOnlyFallbackRunRecord(): RawRunRecord {
        val validCadence = (ZERO_OFFSET_SECONDS until CADENCE_FALLBACK_SECONDS step TEN_SECOND_STEP).map { sec ->
            val spm = if (sec < CADENCE_RUNNING_SECONDS) FALLBACK_RUN_CADENCE_SPM else FALLBACK_WALK_CADENCE_SPM
            CadenceSamplePoint(BASE_START_MILLIS + (sec * MILLIS_PER_SECOND), spm)
        }
        val spikeOutliers = listOf(
            CadenceSamplePoint(BASE_START_MILLIS + (FIVE_SECOND_DIP * MILLIS_PER_SECOND), SUB_MIN_CADENCE_SPIKE_SPM),
            CadenceSamplePoint(BASE_START_MILLIS + (FIFTEEN_SECOND_WALK * MILLIS_PER_SECOND), ABOVE_MAX_CADENCE_SPIKE_SPM),
        )
        return RawRunRecord(
            sessionId = "cadence-only-run",
            title = "Cadence Fallback Run",
            startTimeEpochMillis = BASE_START_MILLIS,
            endTimeEpochMillis = BASE_START_MILLIS + (CADENCE_FALLBACK_SECONDS * MILLIS_PER_SECOND),
            distanceMeters = TWO_KILOMETERS_METERS,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
            cadenceSamples = validCadence + spikeOutliers,
        )
    }

    /**
     * Builds a distance-only [RawRunRecord] with empty speed and cadence streams.
     *
     * @param distanceMeters Total recorded session distance in meters.
     */
    private fun buildDistanceOnlyRunRecord(distanceMeters: Double): RawRunRecord = RawRunRecord(
        sessionId = "distance-only-$distanceMeters",
        title = "Distance Fallback Run",
        startTimeEpochMillis = BASE_START_MILLIS,
        endTimeEpochMillis = BASE_START_MILLIS + (DISTANCE_FALLBACK_SECONDS * MILLIS_PER_SECOND),
        distanceMeters = distanceMeters,
        heartRateSamples = emptyList(),
        speedSamples = emptyList(),
    )

    /**
     * Builds a lightweight [KilometerSplit] fixture for [RunFormatters.formatSplitDistanceLabel] tests.
     *
     * @param index 1-based kilometer split index.
     * @param meters Distance covered in this split in meters.
     * @param isPartial Whether this split is a trailing partial kilometer.
     */
    private fun createSplitFixture(
        index: Int,
        meters: Double,
        isPartial: Boolean,
    ): KilometerSplit = KilometerSplit(
        kilometerIndex = index,
        distanceMeters = meters,
        durationSeconds = SAMPLE_SPLIT_DURATION_SECONDS,
        paceSecondsPerKm = EXPECTED_RUNNING_PACE_SEC_PER_KM,
        avgHeartRateBpm = ZONE2_STEADY_BPM,
        maxHeartRateBpm = ZONE2_CEILING_BPM,
        inZone2Percent = FULL_PERCENT,
        avgCadenceSpm = EXPECTED_RUN_CADENCE_SPM,
        runningPercent = FULL_PERCENT,
        isPartialSplit = isPartial,
    )

    /**
     * Deterministic sports-science constants shared across [SplitAnalyzerTest].
     */
    companion object {
        private const val BASE_START_MILLIS: Long = 1_795_435_200_000L
        private const val MILLIS_PER_SECOND: Long = 1_000L

        private const val ZERO_OFFSET_SECONDS: Long = 0L
        private const val FIVE_SECOND_DIP: Long = 5L
        private const val TEN_SECOND_STEP: Long = 10L
        private const val FOURTEEN_SECOND_DIP: Long = 14L
        private const val FIFTEEN_SECOND_WALK: Long = 15L
        private const val THIRTY_SECOND_STEP: Long = 30L

        private const val SAMPLE_SPLIT_DURATION_SECONDS: Long = 400L
        private const val DIP_START_SECONDS: Long = 600L
        private const val KM2_SURGE_START_SECONDS: Long = 600L
        private const val EARLY_RUNNING_SECONDS: Long = 800L
        private const val CADENCE_RUNNING_SECONDS: Long = 600L
        private const val CADENCE_WALKING_SECONDS: Long = 300L
        private const val CADENCE_FALLBACK_SECONDS: Long = 900L
        private const val DISTANCE_FALLBACK_SECONDS: Long = 900L
        private const val LATE_WALKING_SECONDS: Long = 1_600L
        private const val CONTINUOUS_RUN_SECONDS: Long = 1_800L
        private const val LATE_WALK_TOTAL_SECONDS: Long = 2_400L

        private const val ZONE2_FLOOR_BPM: Int = 126
        private const val ZONE2_STEADY_BPM: Int = 136
        private const val ZONE2_CEILING_BPM: Int = 144
        private const val ABOVE_ZONE2_BPM: Int = 148

        private const val STEADY_RUN_SPEED_MPS: Double = 2.50
        private const val WALKING_SPEED_MPS: Double = 1.35
        private const val GPS_GLITCH_SPEED_MPS: Double = 1.20

        private const val RUNNING_CADENCE_SPM: Double = 166.0
        private const val CONTINUOUS_CADENCE_SPM: Double = 168.0
        private const val CONTINUOUS_CADENCE_SPM_INT: Int = 168
        private const val WALKING_CADENCE_SPM: Double = 115.0
        private const val FALLBACK_RUN_CADENCE_SPM: Double = 165.0
        private const val FALLBACK_WALK_CADENCE_SPM: Double = 112.0
        private const val SUB_MIN_CADENCE_SPIKE_SPM: Double = 25.0
        private const val ABOVE_MAX_CADENCE_SPIKE_SPM: Double = 290.0

        private const val ZERO_CADENCE_SPM: Int = 0
        private const val NEGATIVE_CADENCE_SPM: Int = -5
        private const val EXPECTED_WALK_CADENCE_SPM: Int = 115
        private const val EXPECTED_SECOND_KM_CADENCE_SPM: Int = 130
        private const val EXPECTED_BLENDED_CADENCE_SPM: Int = 147
        private const val EXPECTED_RUN_CADENCE_SPM: Int = 166

        private const val EXPECTED_RUNNING_PACE_SEC_PER_KM: Int = 400
        private const val EXPECTED_WALKING_PACE_SEC_PER_KM: Int = 741

        private const val SUB_FIFTY_NOISE_METERS: Double = 49.0
        private const val EXPECTED_PARTIAL_TAIL_METERS: Double = 160.0
        private const val PARTIAL_LABEL_METERS: Double = 420.0
        private const val TWO_KILOMETERS_METERS: Double = 2_000.0
        private const val THREE_KM_PLUS_NOISE_METERS: Double = 3_049.0
        private const val THREE_KM_PLUS_FIFTY_METERS: Double = 3_050.0
        private const val LATE_WALK_TOTAL_METERS: Double = 4_160.0
        private const val CONTINUOUS_RUN_METERS: Double = 4_500.0

        private const val ZERO_ELEVATION_METERS: Double = 0.0
        private const val NEGATIVE_ELEVATION_METERS: Double = -3.0
        private const val ROUND_DOWN_ELEVATION_METERS: Double = 42.4
        private const val ROUND_UP_ELEVATION_METERS: Double = 42.6
        private const val METERS_TOLERANCE: Double = 1e-2

        private const val FIRST_SPLIT_INDEX: Int = 0
        private const val SECOND_SPLIT_INDEX: Int = 1
        private const val THIRD_SPLIT_INDEX: Int = 2
        private const val FOURTH_SPLIT_INDEX: Int = 3
        private const val FIFTH_SPLIT_INDEX: Int = 4
        private const val THIRD_KM_NUMBER: Int = 3
        private const val FIFTH_KM_NUMBER: Int = 5

        private const val TWO_SPLITS_COUNT: Int = 2
        private const val THREE_SPLITS_COUNT: Int = 3
        private const val FOUR_SPLITS_COUNT: Int = 4
        private const val EXPECTED_FIVE_SPLITS: Int = 5

        private const val ZERO_WALK_BREAKS: Int = 0
        private const val SINGLE_WALK_BREAK: Int = 1
        private const val ZERO_PERCENT: Int = 0
        private const val THIRTY_THREE_PERCENT: Int = 33
        private const val HALF_PERCENT: Int = 50
        private const val SIXTY_SEVEN_PERCENT: Int = 67
        private const val FULL_PERCENT: Int = 100
    }
}
