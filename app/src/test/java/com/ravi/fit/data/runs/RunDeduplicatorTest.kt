package com.ravi.fit.data.runs

import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.CadenceSamplePoint
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.LapInterval
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.FakeSettingsRepository
import com.ravi.fit.ui.settings.MainDispatcherRule
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

/**
 * JVM unit tests verifying [RunDeduplicator] multi-origin session clustering, canonical Fitbit
 * selection, non-summing metadata backfill, single-origin telemetry scoping, and [RunsViewModel]
 * alias-session annotation continuity.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RunDeduplicatorTest {

    /** Installs an `UnconfinedTestDispatcher` as `Dispatchers.Main` for deterministic `RunsViewModel` state flows. */
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /**
     * Verifies overlapping Fitbit (`com.fitbit.FitbitMobile`) and Nike Run Club (`com.nike.plusgps`)
     * sessions for the same ~34-minute run (`>= 50%` overlap) collapse into 1 canonical Fitbit
     * [RawRunRecord] with `aliasSessionIds` ordered canonical-first followed by the merged NRC ID.
     */
    @Test
    fun deduplicateRuns_overlappingFitbitAndNrcThirtyFourMinuteRun_collapsesIntoCanonicalFitbitWithAliasIds() {
        val nrcSibling = buildOriginRunRecord(
            sessionId = MERGED_NRC_SIBLING_ID,
            originPackage = RunDeduplicator.NRC_PACKAGE_NAME,
            startEpochMillis = MORNING_START_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = NRC_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
        )
        val fitbitCanonical = buildOriginRunRecord(
            sessionId = CANONICAL_FITBIT_ID,
            originPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            startEpochMillis = MORNING_START_MILLIS + TEN_SECONDS_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = FITBIT_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
        )

        val deduplicated = RunDeduplicator.deduplicateRuns(listOf(nrcSibling, fitbitCanonical))

        assertEquals(SINGLE_RUN_COUNT, deduplicated.size)
        val canonical = deduplicated.single()
        assertEquals(CANONICAL_FITBIT_ID, canonical.sessionId)
        assertEquals(RunDeduplicator.FITBIT_PACKAGE_NAME, canonical.dataOriginPackage)
        assertEquals(listOf(CANONICAL_FITBIT_ID, MERGED_NRC_SIBLING_ID), canonical.aliasSessionIds)
    }

    /**
     * Verifies `deduplicateRuns` backfills missing `title`, `elevationGainMeters`, `cadenceSamples`,
     * and `laps` from the merged sibling without summing `distanceMeters` or duplicating HR/speed streams.
     */
    @Test
    fun deduplicateRuns_missingCanonicalMetadata_backfillsOptionalFieldsWithoutSummingDistanceOrSamples() {
        val fitbitCanonical = buildOriginRunRecord(
            sessionId = CANONICAL_FITBIT_ID,
            originPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            startEpochMillis = MORNING_START_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = FITBIT_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
            title = BLANK_TITLE,
            elevationGainMeters = null,
        )
        val nrcRichSibling = buildRichSiblingRunRecord()

        val canonical = RunDeduplicator.deduplicateRuns(listOf(nrcRichSibling, fitbitCanonical)).single()

        assertEquals(NRC_GUIDED_TITLE, canonical.title)
        assertEquals(SIBLING_ELEVATION_METERS, checkNotNull(canonical.elevationGainMeters), DOUBLE_TOLERANCE)
        assertEquals(FITBIT_DISTANCE_METERS, checkNotNull(canonical.distanceMeters), DOUBLE_TOLERANCE)
        assertEquals(THIRTY_FOUR_SAMPLES, canonical.heartRateSamples.size)
        assertEquals(THIRTY_FOUR_SAMPLES, canonical.speedSamples.size)
        assertEquals(TWELVE_CADENCE_SAMPLES, canonical.cadenceSamples.size)
        assertEquals(SINGLE_RUN_COUNT, canonical.laps.size)
    }

    /**
     * Verifies non-overlapping morning and evening runs recorded on the same day remain distinct
     * (`2` runs) ordered newest-first, each carrying its own singleton `aliasSessionIds`.
     */
    @Test
    fun deduplicateRuns_nonOverlappingSameDaySessions_remainDistinctOrderedNewestFirst() {
        val morningRun = buildOriginRunRecord(
            sessionId = MORNING_RUN_ID,
            originPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            startEpochMillis = MORNING_START_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = FITBIT_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
        )
        val eveningRun = buildOriginRunRecord(
            sessionId = EVENING_RUN_ID,
            originPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            startEpochMillis = EVENING_START_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = FITBIT_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
        )

        val deduplicated = RunDeduplicator.deduplicateRuns(listOf(morningRun, eveningRun))

        assertEquals(TWO_DISTINCT_RUNS, deduplicated.size)
        assertEquals(listOf(EVENING_RUN_ID, MORNING_RUN_ID), deduplicated.map { run -> run.sessionId })
        assertEquals(listOf(EVENING_RUN_ID), deduplicated.first().aliasSessionIds)
        assertEquals(listOf(MORNING_RUN_ID), deduplicated.last().aliasSessionIds)
    }

    /**
     * Verifies sessions overlapping by strictly `< 50%` (`14 / 30 min = 46.7%`) remain `2` distinct
     * runs, while sessions overlapping by `>= 50%` (`15 / 30 min = 50.0%`) merge into `1` run.
     */
    @Test
    fun deduplicateRuns_overlapThresholdBoundary_keepsSubFiftyPercentDistinctAndMergesExactFiftyPercent() {
        val baselineStart = MORNING_START_MILLIS
        val firstWindowRun = buildOriginRunRecord(MORNING_RUN_ID, RunDeduplicator.FITBIT_PACKAGE_NAME, baselineStart, THIRTY_MINUTES, FITBIT_DISTANCE_METERS, THIRTY_SAMPLES)
        val underHalfOverlapRun = buildOriginRunRecord(
            sessionId = EVENING_RUN_ID,
            originPackage = RunDeduplicator.NRC_PACKAGE_NAME,
            startEpochMillis = baselineStart + (SIXTEEN_MINUTES * MILLIS_PER_MINUTE),
            durationMinutes = THIRTY_MINUTES,
            distanceMeters = NRC_DISTANCE_METERS,
            sampleCount = THIRTY_SAMPLES,
        )
        val exactHalfOverlapRun = underHalfOverlapRun.copy(
            startTimeEpochMillis = baselineStart + (FIFTEEN_MINUTES * MILLIS_PER_MINUTE),
            endTimeEpochMillis = baselineStart + (FORTY_FIVE_MINUTES * MILLIS_PER_MINUTE),
        )

        val underHalfResult = RunDeduplicator.deduplicateRuns(listOf(firstWindowRun, underHalfOverlapRun))
        val exactHalfResult = RunDeduplicator.deduplicateRuns(listOf(firstWindowRun, exactHalfOverlapRun))

        assertEquals(TWO_DISTINCT_RUNS, underHalfResult.size)
        assertEquals(SINGLE_RUN_COUNT, exactHalfResult.size)
        assertEquals(listOf(MORNING_RUN_ID, EVENING_RUN_ID), exactHalfResult.single().aliasSessionIds)
    }

    /**
     * Verifies [RunDeduplicator.selectSingleOriginRecords] selects `preferredOriginPackage` first,
     * preventing multi-app distance or elevation double-counting.
     */
    @Test
    fun selectSingleOriginRecords_withMatchingPreferredOrigin_scopesTelemetryToPreferredPackage() {
        val multiAppRecords = listOf(
            OriginTelemetryStub(RunDeduplicator.FITBIT_PACKAGE_NAME, HALF_FITBIT_DISTANCE_METERS, HIGH_SAMPLE_WEIGHT),
            OriginTelemetryStub(RunDeduplicator.FITBIT_PACKAGE_NAME, HALF_FITBIT_DISTANCE_METERS, HIGH_SAMPLE_WEIGHT),
            OriginTelemetryStub(RunDeduplicator.NRC_PACKAGE_NAME, NRC_DISTANCE_METERS, LOW_SAMPLE_WEIGHT),
        )

        val scoped = RunDeduplicator.selectSingleOriginRecords(
            records = multiAppRecords,
            preferredOriginPackage = "  ${RunDeduplicator.NRC_PACKAGE_NAME}  ",
            originSelector = { stub -> stub.originPackage },
            weightSelector = { stub -> stub.sampleWeight },
        )

        assertEquals(SINGLE_RUN_COUNT, scoped.size)
        assertEquals(NRC_DISTANCE_METERS, scoped.sumOf { stub -> stub.meters }, DOUBLE_TOLERANCE)
    }

    /**
     * Verifies [RunDeduplicator.selectSingleOriginRecords] falls back to [RunDeduplicator.FITBIT_PACKAGE_NAME]
     * when `preferredOriginPackage` is absent, and then to the highest total weight origin.
     */
    @Test
    fun selectSingleOriginRecords_withoutPreferredMatch_fallsBackToFitbitThenHighestWeightOrigin() {
        val fitbitAndThirdParty = listOf(
            OriginTelemetryStub(THIRD_PARTY_ORIGIN_PACKAGE, THIRD_PARTY_DISTANCE_METERS, HIGH_SAMPLE_WEIGHT),
            OriginTelemetryStub(RunDeduplicator.FITBIT_PACKAGE_NAME, FITBIT_DISTANCE_METERS, LOW_SAMPLE_WEIGHT),
        )
        val nonFitbitOrigins = listOf(
            OriginTelemetryStub(RunDeduplicator.NRC_PACKAGE_NAME, NRC_DISTANCE_METERS, LOW_SAMPLE_WEIGHT),
            OriginTelemetryStub(THIRD_PARTY_ORIGIN_PACKAGE, THIRD_PARTY_DISTANCE_METERS, HIGH_SAMPLE_WEIGHT),
        )

        val fitbitScoped = selectScopedTelemetry(fitbitAndThirdParty, preferredOriginPackage = UNMATCHED_ORIGIN_PACKAGE)
        val weightScoped = selectScopedTelemetry(nonFitbitOrigins, preferredOriginPackage = null)

        assertEquals(FITBIT_DISTANCE_METERS, fitbitScoped.sumOf { stub -> stub.meters }, DOUBLE_TOLERANCE)
        assertEquals(THIRD_PARTY_DISTANCE_METERS, weightScoped.sumOf { stub -> stub.meters }, DOUBLE_TOLERANCE)
    }

    /**
     * Verifies [RunsViewModel] attaches a [RunAnnotationEntity] saved under merged sibling ID
     * `"6497f3ef-bcdc-376c-bb06-87cd629c9261"` onto the deduplicated canonical Fitbit `AnalyzedRun`
     * and counts `currentWeekRunCount == 1`.
     */
    @Test
    fun runsViewModel_annotationSavedUnderMergedSiblingId_attachesNoteAndTagToCanonicalRunAndCountsOneRun() {
        val siblingAnnotation = RunAnnotationEntity(
            sessionId = MERGED_NRC_SIBLING_ID,
            runTagName = RunTag.NRC_LONG.name,
            notes = SIBLING_SAVED_NOTE,
            updatedAtEpochMillis = SIBLING_ANNOTATION_UPDATED_MILLIS,
        )
        val viewModel = createViewModelWithOverlappingRuns(initialAnnotations = mapOf(MERGED_NRC_SIBLING_ID to siblingAnnotation))

        viewModel.syncRuns()

        val state = viewModel.uiState.value
        assertEquals(SINGLE_RUN_COUNT, state.analyzedRuns.size)
        assertEquals(SINGLE_RUN_COUNT, state.currentWeekRunCount)
        val canonicalRun = state.analyzedRuns.single()
        assertEquals(CANONICAL_FITBIT_ID, canonicalRun.sessionId)
        assertEquals(listOf(CANONICAL_FITBIT_ID, MERGED_NRC_SIBLING_ID), canonicalRun.aliasSessionIds)
        assertEquals(RunTag.NRC_LONG, canonicalRun.runTag)
        assertEquals(SIBLING_SAVED_NOTE, canonicalRun.notes)
        assertNotNull(viewModel.findRun(MERGED_NRC_SIBLING_ID))
        assertEquals(CANONICAL_FITBIT_ID, viewModel.findRun(MERGED_NRC_SIBLING_ID)?.sessionId)
    }

    /**
     * Verifies saving a newer annotation on the canonical `sessionId` supersedes an older
     * annotation previously saved under a merged sibling `sessionId`.
     */
    @Test
    fun runsViewModel_savingNewerCanonicalAnnotation_supersedesOlderSiblingAnnotation() {
        val olderSiblingAnnotation = RunAnnotationEntity(
            sessionId = MERGED_NRC_SIBLING_ID,
            runTagName = RunTag.EASY_Z2.name,
            notes = SIBLING_SAVED_NOTE,
            updatedAtEpochMillis = SIBLING_ANNOTATION_UPDATED_MILLIS,
        )
        val viewModel = createViewModelWithOverlappingRuns(initialAnnotations = mapOf(MERGED_NRC_SIBLING_ID to olderSiblingAnnotation))
        viewModel.syncRuns()

        viewModel.saveRunAnnotation(
            sessionId = CANONICAL_FITBIT_ID,
            runTag = RunTag.RECOVERY,
            notes = UPDATED_CANONICAL_NOTE,
        )

        val canonicalRun = viewModel.uiState.value.analyzedRuns.single()
        assertEquals(RunTag.RECOVERY, canonicalRun.runTag)
        assertEquals(UPDATED_CANONICAL_NOTE, canonicalRun.notes)
    }

    /**
     * Invokes [RunDeduplicator.selectSingleOriginRecords] over [OriginTelemetryStub] fixtures.
     *
     * @param records Multi-origin telemetry stubs to arbitrate.
     * @param preferredOriginPackage Optional parent session origin package name.
     */
    private fun selectScopedTelemetry(
        records: List<OriginTelemetryStub>,
        preferredOriginPackage: String?,
    ): List<OriginTelemetryStub> = RunDeduplicator.selectSingleOriginRecords(
        records = records,
        preferredOriginPackage = preferredOriginPackage,
        originSelector = { stub -> stub.originPackage },
        weightSelector = { stub -> stub.sampleWeight },
    )

    /**
     * Constructs a [RunsViewModel] wired to overlapping ~34-minute Fitbit and NRC sessions in the
     * current UTC ISO week alongside [initialAnnotations].
     *
     * @param initialAnnotations Persisted [RunAnnotationEntity] map seeded prior to syncing.
     */
    private fun createViewModelWithOverlappingRuns(
        initialAnnotations: Map<String, RunAnnotationEntity>,
    ): RunsViewModel {
        val fitbitCanonical = buildOriginRunRecord(
            sessionId = CANONICAL_FITBIT_ID,
            originPackage = RunDeduplicator.FITBIT_PACKAGE_NAME,
            startEpochMillis = MORNING_START_MILLIS + TEN_SECONDS_MILLIS,
            durationMinutes = THIRTY_FOUR_MINUTES,
            distanceMeters = FITBIT_DISTANCE_METERS,
            sampleCount = THIRTY_FOUR_SAMPLES,
        )
        val nrcSibling = buildRichSiblingRunRecord()
        val runRepository = FakeDeduplicatingRunRepository(
            syncedRunsToLoad = listOf(nrcSibling, fitbitCanonical),
            initialAnnotations = initialAnnotations,
        )
        return RunsViewModel(
            runRepository = runRepository,
            settingsRepository = FakeSettingsRepository(UserSettings()),
            clockMillis = { FIXED_NOW_MILLIS },
            zoneId = UTC_ZONE,
            computeDispatcher = mainDispatcherRule.testDispatcher,
        )
    }

    /**
     * Builds an NRC sibling [RawRunRecord] carrying `title`, `elevationGainMeters`, `cadenceSamples`,
     * and `laps` for metadata backfill assertions.
     */
    private fun buildRichSiblingRunRecord(): RawRunRecord = buildOriginRunRecord(
        sessionId = MERGED_NRC_SIBLING_ID,
        originPackage = RunDeduplicator.NRC_PACKAGE_NAME,
        startEpochMillis = MORNING_START_MILLIS,
        durationMinutes = THIRTY_FOUR_MINUTES,
        distanceMeters = NRC_DISTANCE_METERS,
        sampleCount = TWENTY_SIBLING_SAMPLES,
        title = NRC_GUIDED_TITLE,
        elevationGainMeters = SIBLING_ELEVATION_METERS,
        cadenceSamples = List(TWELVE_CADENCE_SAMPLES) { index ->
            CadenceSamplePoint(MORNING_START_MILLIS + (index * MILLIS_PER_MINUTE), DEFAULT_CADENCE_SPM)
        },
        laps = listOf(LapInterval(MORNING_START_MILLIS, MORNING_START_MILLIS + MILLIS_PER_MINUTE, ONE_KILOMETER_METERS)),
    )

    /**
     * Builds a deterministic [RawRunRecord] for a given [originPackage] with minute-spaced HR and speed samples.
     *
     * @param sessionId Unique Health Connect exercise session identifier.
     * @param originPackage Android package name of the recording app.
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param durationMinutes Session duration in whole minutes.
     * @param distanceMeters Recorded session distance in meters.
     * @param sampleCount Number of minute-spaced HR and speed samples to attach.
     * @param title Optional workout title (`"Outdoor Run"` by default).
     * @param elevationGainMeters Optional elevation gain in meters.
     * @param cadenceSamples Optional step-cadence stream.
     * @param laps Optional device lap intervals.
     */
    private fun buildOriginRunRecord(
        sessionId: String,
        originPackage: String,
        startEpochMillis: Long,
        durationMinutes: Int,
        distanceMeters: Double,
        sampleCount: Int,
        title: String? = DEFAULT_FITBIT_TITLE,
        elevationGainMeters: Double? = null,
        cadenceSamples: List<CadenceSamplePoint> = emptyList(),
        laps: List<LapInterval> = emptyList(),
    ): RawRunRecord = RawRunRecord(
        sessionId = sessionId,
        title = title,
        startTimeEpochMillis = startEpochMillis,
        endTimeEpochMillis = startEpochMillis + (durationMinutes * MILLIS_PER_MINUTE),
        distanceMeters = distanceMeters,
        heartRateSamples = List(sampleCount) { idx -> HeartRateSamplePoint(startEpochMillis + (idx * MILLIS_PER_MINUTE), STEADY_ZONE2_BPM) },
        speedSamples = List(sampleCount) { idx -> SpeedSamplePoint(startEpochMillis + (idx * MILLIS_PER_MINUTE), STEADY_SPEED_MPS) },
        dataOriginPackage = originPackage,
        cadenceSamples = cadenceSamples,
        elevationGainMeters = elevationGainMeters,
        laps = laps,
    )

    /**
     * Lightweight telemetry record stub used to test [RunDeduplicator.selectSingleOriginRecords].
     *
     * @property originPackage Android `dataOrigin` package name attached to the record.
     * @property meters Distance or elevation contribution in meters for double-counting checks.
     * @property sampleWeight Sample-richness score returned to `weightSelector`.
     */
    private data class OriginTelemetryStub(
        val originPackage: String?,
        val meters: Double,
        val sampleWeight: Int,
    )

    /**
     * In-memory [RunRepository] test double supporting pre-seeded alias annotations and raw duplicate runs.
     *
     * @property syncedRunsToLoad Raw un-deduplicated runs emitted when [syncRecentRuns] runs.
     * @param initialAnnotations Initial [RunAnnotationEntity] map keyed by `sessionId`.
     */
    private class FakeDeduplicatingRunRepository(
        private val syncedRunsToLoad: List<RawRunRecord>,
        initialAnnotations: Map<String, RunAnnotationEntity> = emptyMap(),
    ) : RunRepository {

        private val _rawRunsFlow = MutableStateFlow<List<RawRunRecord>>(emptyList())

        /** Latest synced list of raw Health Connect run records. */
        override val rawRunsFlow: StateFlow<List<RawRunRecord>> = _rawRunsFlow.asStateFlow()

        private val _isSyncingFlow = MutableStateFlow(false)

        /** Emits `true` while a simulated sync is active. */
        override val isSyncingFlow: StateFlow<Boolean> = _isSyncingFlow.asStateFlow()

        private val _syncErrorFlow = MutableStateFlow<String?>(null)

        /** Latest simulated sync error message, or `null`. */
        override val syncErrorFlow: StateFlow<String?> = _syncErrorFlow.asStateFlow()

        private val annotationsState = MutableStateFlow(initialAnnotations)

        /**
         * Observes all persisted [RunAnnotationEntity] rows keyed by `sessionId`.
         */
        override fun observeAnnotationsMap(): Flow<Map<String, RunAnnotationEntity>> =
            annotationsState.asStateFlow()

        /**
         * Publishes [syncedRunsToLoad] into [rawRunsFlow].
         *
         * @param lookbackDays Trailing lookback window requested by the caller.
         */
        override suspend fun syncRecentRuns(lookbackDays: Long) {
            _rawRunsFlow.value = syncedRunsToLoad
        }

        /**
         * Upserts a [RunAnnotationEntity] stamped with [FIXED_NOW_MILLIS] for [sessionId].
         *
         * @param sessionId Unique Health Connect exercise session identifier to annotate.
         * @param runTag Selected [RunTag] classification to store.
         * @param notes Qualitative athlete notes to trim and store.
         */
        override suspend fun saveRunAnnotation(
            sessionId: String,
            runTag: RunTag,
            notes: String,
        ) {
            val trimmedId = sessionId.trim()
            if (trimmedId.isEmpty()) return
            val entity = RunAnnotationEntity(
                sessionId = trimmedId,
                runTagName = runTag.name,
                notes = notes.trim(),
                updatedAtEpochMillis = FIXED_NOW_MILLIS,
            )
            annotationsState.update { current -> current + (trimmedId to entity) }
        }
    }

    /**
     * Deterministic identifiers, timestamps, and telemetry constants for [RunDeduplicatorTest].
     */
    companion object {
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")
        private val MORNING_START_MILLIS: Long = Instant.parse("2026-11-24T07:00:00Z").toEpochMilli()
        private val EVENING_START_MILLIS: Long = Instant.parse("2026-11-24T17:30:00Z").toEpochMilli()
        private val SIBLING_ANNOTATION_UPDATED_MILLIS: Long = Instant.parse("2026-11-24T08:00:00Z").toEpochMilli()
        private val FIXED_NOW_MILLIS: Long = Instant.parse("2026-11-25T18:00:00Z").toEpochMilli()

        private const val CANONICAL_FITBIT_ID: String = "fitbit-canonical-session-01"
        private const val MERGED_NRC_SIBLING_ID: String = "6497f3ef-bcdc-376c-bb06-87cd629c9261"
        private const val MORNING_RUN_ID: String = "same-day-morning-run"
        private const val EVENING_RUN_ID: String = "same-day-evening-run"

        private const val THIRD_PARTY_ORIGIN_PACKAGE: String = "com.google.android.apps.fitness"
        private const val UNMATCHED_ORIGIN_PACKAGE: String = "com.example.unmatched"

        private const val DEFAULT_FITBIT_TITLE: String = "Fitbit Watch Run"
        private const val BLANK_TITLE: String = "   "
        private const val NRC_GUIDED_TITLE: String = "NRC First Easy Run"
        private const val SIBLING_SAVED_NOTE: String = "Controlled Zone 2 first half, walked hills in km 3-4"
        private const val UPDATED_CANONICAL_NOTE: String = "Updated post-merge canonical recovery note"

        private const val TEN_SECONDS_MILLIS: Long = 10_000L
        private const val MILLIS_PER_MINUTE: Long = 60_000L

        private const val FIFTEEN_MINUTES: Int = 15
        private const val SIXTEEN_MINUTES: Int = 16
        private const val THIRTY_MINUTES: Int = 30
        private const val THIRTY_FOUR_MINUTES: Int = 34
        private const val FORTY_FIVE_MINUTES: Int = 45

        private const val SINGLE_RUN_COUNT: Int = 1
        private const val TWO_DISTINCT_RUNS: Int = 2
        private const val TWELVE_CADENCE_SAMPLES: Int = 12
        private const val TWENTY_SIBLING_SAMPLES: Int = 20
        private const val THIRTY_SAMPLES: Int = 30
        private const val THIRTY_FOUR_SAMPLES: Int = 34
        private const val LOW_SAMPLE_WEIGHT: Int = 15
        private const val HIGH_SAMPLE_WEIGHT: Int = 40

        private const val STEADY_ZONE2_BPM: Int = 136
        private const val STEADY_SPEED_MPS: Double = 2.22
        private const val DEFAULT_CADENCE_SPM: Double = 166.0
        private const val ONE_KILOMETER_METERS: Double = 1_000.0
        private const val HALF_FITBIT_DISTANCE_METERS: Double = 2_260.0
        private const val FITBIT_DISTANCE_METERS: Double = 4_520.0
        private const val NRC_DISTANCE_METERS: Double = 4_580.0
        private const val THIRD_PARTY_DISTANCE_METERS: Double = 4_610.0
        private const val SIBLING_ELEVATION_METERS: Double = 42.5
        private const val DOUBLE_TOLERANCE: Double = 1e-4
    }
}
