package com.ravi.fit.ui.runs

import androidx.lifecycle.viewmodel.CreationExtras
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.RunRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.ui.settings.FakeSettingsRepository
import com.ravi.fit.ui.settings.MainDispatcherRule
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * JVM unit tests verifying [RunsViewModel] initial state, Health Connect run ingestion sorting
 * and sports-science formatting, live Zone 2 boundary re-analysis, reactive run annotations and
 * 80/20 polarization updates, session lookup, error/loading propagation, and factory creation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RunsViewModelTest {

    /** Installs an `UnconfinedTestDispatcher` as `Dispatchers.Main` for deterministic `viewModelScope` execution. */
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /**
     * Verifies initial [RunsViewModel.uiState] exposes empty runs, placeholder metric labels,
     * a `25`-minute starting long-run suggestion, and zero current-week runs.
     */
    @Test
    fun initialUiState_exposesEmptyRunsPlaceholderLabelsAndDefaultBaseBuilderTarget() {
        val fixture = createFixture()

        val state = fixture.viewModel.uiState.value
        assertTrue(state.analyzedRuns.isEmpty())
        assertNull(state.latestRun)
        assertEquals("-- /km", state.latestZone2PaceLabel)
        assertEquals("--", state.latestEfficiencyFactorLabel)
        assertEquals("--", state.latestDriftLabel)
        assertEquals(
            BaseBuilderProgress.DEFAULT_STARTING_LONG_RUN_MINUTES,
            state.baseBuilderProgress.suggestedNextLongRunMinutes,
        )
        assertEquals(0, state.currentWeekRunCount)
        assertFalse(state.isSyncing)
        assertNull(state.syncErrorMessage)
    }

    /**
     * Verifies [RunsViewModel.syncRuns] loads runs from [RunRepository], sorts them newest-first,
     * computes [AnalyzedRun] pace/EF/drift labels, and counts runs in the UTC Monday–Sunday ISO week.
     */
    @Test
    fun syncRuns_sortsRunsNewestFirstComputesMetricsAndCountsCurrentIsoWeek() {
        val previousSundayRun = buildSteadyRun("run-prev-sun", "2026-05-10T08:00:00Z", durationMinutes = 30, distanceMeters = 4500.0, bpm = 134)
        val wednesdayLatestRun = buildThreePhaseDriftRun("run-wed-latest", "2026-05-13T07:00:00Z", distanceMeters = 6750.0, warmupBpm = 135, firstHalfBpm = 133, secondHalfBpm = 137)
        val mondayRun = buildSteadyRun("run-mon", "2026-05-11T07:00:00Z", durationMinutes = 30, distanceMeters = 4500.0, bpm = 136)
        val fixture = createFixture(syncedRuns = listOf(previousSundayRun, wednesdayLatestRun, mondayRun))

        fixture.viewModel.syncRuns()

        val state = fixture.viewModel.uiState.value
        val latest: AnalyzedRun? = state.latestRun
        assertEquals(listOf("run-wed-latest", "run-mon", "run-prev-sun"), state.analyzedRuns.map { run -> run.sessionId })
        assertEquals("run-wed-latest", latest?.sessionId)
        assertEquals(135, latest?.avgHeartRateBpm)
        assertEquals(2, state.currentWeekRunCount)
        assertEquals("6:40 /km", state.latestZone2PaceLabel)
        assertEquals("1.11", state.latestEfficiencyFactorLabel)
        assertEquals("2.9%", state.latestDriftLabel)
    }

    /**
     * Verifies updating Zone 2 ceiling or floor in `SettingsRepository` reactively re-analyzes
     * synced runs, updating `inZone2Percent` and `baseBuilderProgress` without re-syncing.
     */
    @Test
    fun zoneBoundsUpdate_recalculatesZoneBreakdownAndBaseBuilderProgressWithoutResync() =
        runTest(mainDispatcherRule.testDispatcher) {
            val sixtyMinuteRun = buildTwoPhaseRun(
                sessionId = "run-60m",
                startIsoUtc = "2026-05-13T07:00:00Z",
                firstHalfMinutes = 30,
                firstHalfBpm = 140,
                secondHalfMinutes = 30,
                secondHalfBpm = 146,
                distanceMeters = 9000.0,
            )
            val fixture = createFixture(syncedRuns = listOf(sixtyMinuteRun))
            fixture.viewModel.syncRuns()
            assertZone2Summary(fixture.viewModel.uiState.value, expectedZone2Percent = 50, expectedLongestMinutes = 30, expectedUnlocked = false)

            fixture.settingsRepository.updateCeilingBpm(deltaBpm = 11)
            assertZone2Summary(fixture.viewModel.uiState.value, expectedZone2Percent = 100, expectedLongestMinutes = 60, expectedUnlocked = true)

            fixture.settingsRepository.updateFloorBpm(deltaBpm = 16)
            assertZone2Summary(fixture.viewModel.uiState.value, expectedZone2Percent = 50, expectedLongestMinutes = 30, expectedUnlocked = false)
            assertEquals(50, fixture.viewModel.uiState.value.latestRun?.zoneBreakdown?.belowZonePercent)
            assertEquals(1, fixture.runRepository.syncCallCount)
        }

    /**
     * Verifies [RunsViewModel.saveRunAnnotation] updates the target run's [RunTag] and `notes`
     * while immediately recalculating weekly `polarizationSummary` (`easyPercent` vs `hardPercent`).
     */
    @Test
    fun saveRunAnnotation_updatesRunTagAndNotesAndRecalculatesPolarizationImmediately() {
        val easyRun = buildSteadyRun("run-easy", "2026-05-11T07:00:00Z", durationMinutes = 40, distanceMeters = 6000.0, bpm = 134)
        val intervalRun = buildSteadyRun("run-speed", "2026-05-13T07:00:00Z", durationMinutes = 10, distanceMeters = 2200.0, bpm = 168)
        val fixture = createFixture(syncedRuns = listOf(easyRun, intervalRun))
        fixture.viewModel.syncRuns()
        assertEquals(100, fixture.viewModel.uiState.value.polarizationSummary.easyPercent)
        assertEquals(0, fixture.viewModel.uiState.value.polarizationSummary.hardPercent)

        fixture.viewModel.saveRunAnnotation("run-speed", RunTag.NRC_SPEED, "NRC Interval Guided Run")

        val annotatedSpeedRun = fixture.viewModel.findRun("run-speed")
        assertEquals(RunTag.NRC_SPEED, annotatedSpeedRun?.runTag)
        assertEquals("NRC Interval Guided Run", annotatedSpeedRun?.notes)
        val balancedSummary = fixture.viewModel.uiState.value.polarizationSummary
        assertEquals(80, balancedSummary.easyPercent)
        assertEquals(20, balancedSummary.hardPercent)
        assertTrue(balancedSummary.isOnTarget8020)

        fixture.viewModel.saveRunAnnotation("run-easy", RunTag.NRC_SPEED, "Tempo progression")
        assertEquals(0, fixture.viewModel.uiState.value.polarizationSummary.easyPercent)
        assertEquals(100, fixture.viewModel.uiState.value.polarizationSummary.hardPercent)
        assertFalse(fixture.viewModel.uiState.value.polarizationSummary.isOnTarget8020)
    }

    /**
     * Verifies [RunsViewModel.findRun] resolves matching analyzed sessions by `sessionId`
     * and returns `null` when the identifier is unknown or blank.
     */
    @Test
    fun findRun_returnsMatchingAnalyzedRunOrNullWhenUnknownOrBlank() {
        val alphaRun = buildSteadyRun("run-alpha", "2026-05-11T07:00:00Z", durationMinutes = 25, distanceMeters = 3800.0, bpm = 133)
        val betaRun = buildSteadyRun("run-beta", "2026-05-13T07:00:00Z", durationMinutes = 35, distanceMeters = 5200.0, bpm = 136)
        val fixture = createFixture(syncedRuns = listOf(alphaRun, betaRun))
        fixture.viewModel.syncRuns()

        assertEquals("run-alpha", fixture.viewModel.findRun("run-alpha")?.sessionId)
        assertEquals("run-beta", fixture.viewModel.findRun("run-beta")?.sessionId)
        assertNull(fixture.viewModel.findRun("unknown-session"))
        assertNull(fixture.viewModel.findRun(""))
        assertNull(fixture.viewModel.findRun("   "))
    }

    /**
     * Verifies `isSyncing` and `syncErrorMessage` propagate reactively from [RunRepository] into [RunsUiState].
     */
    @Test
    fun syncStatusAndErrors_propagateReactivelyFromRunRepository() {
        val fixture = createFixture()

        fixture.runRepository.setSyncing(isSyncing = true)
        assertTrue(fixture.viewModel.uiState.value.isSyncing)

        fixture.runRepository.setSyncing(isSyncing = false)
        assertFalse(fixture.viewModel.uiState.value.isSyncing)

        fixture.runRepository.syncFailureMessage = "Health Connect permissions revoked"
        fixture.viewModel.syncRuns()
        assertEquals("Health Connect permissions revoked", fixture.viewModel.uiState.value.syncErrorMessage)
        assertFalse(fixture.viewModel.uiState.value.isSyncing)

        fixture.runRepository.syncFailureMessage = null
        fixture.runRepository.syncedRunsToLoad = listOf(
            buildSteadyRun("recovered-run", "2026-05-13T07:00:00Z", durationMinutes = 30, distanceMeters = 4500.0, bpm = 135),
        )
        fixture.viewModel.syncRuns()
        assertNull(fixture.viewModel.uiState.value.syncErrorMessage)
        assertEquals(1, fixture.viewModel.uiState.value.analyzedRuns.size)
    }

    /**
     * Verifies [RunsViewModel.factory] constructs a functional [RunsViewModel] wired to its repositories.
     */
    @Test
    fun factory_constructsFunctionalRunsViewModel() {
        val recentStartMillis = System.currentTimeMillis() - (35 * MILLIS_PER_MINUTE)
        val rawRun = RawRunRecord(
            sessionId = "factory-run",
            title = "Morning Aerobic Run",
            startTimeEpochMillis = recentStartMillis,
            endTimeEpochMillis = recentStartMillis + (30 * MILLIS_PER_MINUTE),
            distanceMeters = 4500.0,
            heartRateSamples = buildMinuteHeartRateSamples(recentStartMillis, List(30) { 135 }),
            speedSamples = emptyList(),
        )
        val runRepository = FakeRunRepository(syncedRunsToLoad = listOf(rawRun))
        val settingsRepository = FakeSettingsRepository()
        val viewModel = RunsViewModel.factory(
            runRepository = runRepository,
            settingsRepository = settingsRepository,
            computeDispatcher = mainDispatcherRule.testDispatcher,
        ).create(RunsViewModel::class.java, CreationExtras.Empty)

        viewModel.syncRuns()
        viewModel.saveRunAnnotation("factory-run", RunTag.NRC_LONG, "Easy Sunday Miles")

        val analyzed = viewModel.findRun("factory-run")
        assertNotNull(analyzed)
        assertEquals(RunTag.NRC_LONG, analyzed?.runTag)
        assertEquals("Easy Sunday Miles", analyzed?.notes)
    }

    /**
     * Verifies B28: heavy aerobic analysis executes on `computeDispatcher`, and toggling
     * `isSyncingFlow` or `syncErrorFlow` updates [RunsUiState] without re-running analysis.
     */
    @Test
    fun analysisPipeline_runsOnComputeDispatcherAndSkipsReanalysisOnSyncFlagChanges() =
        runTest(mainDispatcherRule.testDispatcher) {
            val runRepository = FakeRunRepository(
                syncedRunsToLoad = listOf(
                    buildSteadyRun("run-compute", "2026-05-13T07:00:00Z", durationMinutes = 30, distanceMeters = 4500.0, bpm = 135),
                ),
            )
            val settingsRepository = FakeSettingsRepository()
            val countingDispatcher = CountingCoroutineDispatcher(StandardTestDispatcher(testScheduler))
            var analysisClockCalls = 0
            val viewModel = RunsViewModel(
                runRepository = runRepository,
                settingsRepository = settingsRepository,
                clockMillis = {
                    analysisClockCalls += 1
                    FIXED_NOW_MILLIS
                },
                zoneId = UTC_ZONE,
                computeDispatcher = countingDispatcher,
            )

            viewModel.syncRuns()
            testScheduler.advanceUntilIdle()
            val clockCallsAfterSync = analysisClockCalls
            val dispatchesAfterSync = countingDispatcher.dispatchCount
            assertTrue(dispatchesAfterSync > 0)
            assertEquals(1, viewModel.uiState.value.analyzedRuns.size)

            runRepository.setSyncing(isSyncing = true)
            assertTrue(viewModel.uiState.value.isSyncing)
            runRepository.setSyncing(isSyncing = false)
            assertFalse(viewModel.uiState.value.isSyncing)

            runRepository.syncFailureMessage = "Temporary sync issue"
            viewModel.syncRuns()
            testScheduler.advanceUntilIdle()
            assertEquals("Temporary sync issue", viewModel.uiState.value.syncErrorMessage)

            assertEquals(clockCallsAfterSync, analysisClockCalls)
            assertEquals(dispatchesAfterSync, countingDispatcher.dispatchCount)
        }

    /**
     * Verifies B28: with a [StandardTestDispatcher] as `computeDispatcher`, `uiState` stays
     * responsive for sync flags and emits analyzed runs once compute work advances.
     */
    @Test
    fun uiState_withStandardTestDispatcher_emitsAnalyzedRunsOnceComputeAdvances() =
        runTest(mainDispatcherRule.testDispatcher) {
            val computeDispatcher = StandardTestDispatcher(testScheduler)
            val runRepository = FakeRunRepository(
                syncedRunsToLoad = listOf(
                    buildSteadyRun("run-std", "2026-05-13T07:00:00Z", durationMinutes = 30, distanceMeters = 4500.0, bpm = 135),
                ),
            )
            val viewModel = RunsViewModel(
                runRepository = runRepository,
                settingsRepository = FakeSettingsRepository(),
                clockMillis = { FIXED_NOW_MILLIS },
                zoneId = UTC_ZONE,
                computeDispatcher = computeDispatcher,
            )

            viewModel.syncRuns()
            runRepository.setSyncing(isSyncing = true)
            assertTrue(viewModel.uiState.value.isSyncing)

            computeDispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.analyzedRuns.size)
            assertEquals("run-std", viewModel.uiState.value.analyzedRuns.single().sessionId)
        }

    /**
     * Asserts Zone 2 percentage and Stage A Base-Builder progression fields on [state].
     *
     * @param state Snapshot of [RunsUiState] under verification.
     * @param expectedZone2Percent Expected `inZone2Percent` on `state.latestRun`.
     * @param expectedLongestMinutes Expected `longestZone2Minutes` and `currentWeekZone2Minutes`.
     * @param expectedUnlocked Expected `isMilestoneUnlocked` status.
     */
    private fun assertZone2Summary(
        state: RunsUiState,
        expectedZone2Percent: Int,
        expectedLongestMinutes: Int,
        expectedUnlocked: Boolean,
    ) {
        assertEquals(expectedZone2Percent, state.latestRun?.zoneBreakdown?.inZone2Percent)
        assertEquals(expectedLongestMinutes, state.baseBuilderProgress.longestZone2Minutes)
        assertEquals(expectedLongestMinutes, state.baseBuilderProgress.currentWeekZone2Minutes)
        assertEquals(expectedUnlocked, state.baseBuilderProgress.isMilestoneUnlocked)
    }

    /**
     * Creates an isolated [ViewModelFixture] anchored at [FIXED_NOW_MILLIS] in `UTC`.
     *
     * @param syncedRuns Raw runs that [FakeRunRepository.syncRecentRuns] will publish when invoked.
     * @param initialSettings Starting [UserSettings] seeded into [FakeSettingsRepository].
     * @return Configured [ViewModelFixture] bundling [RunsViewModel] and its in-memory fakes.
     */
    private fun createFixture(
        syncedRuns: List<RawRunRecord> = emptyList(),
        initialSettings: UserSettings = UserSettings(),
        computeDispatcher: CoroutineDispatcher = mainDispatcherRule.testDispatcher,
    ): ViewModelFixture {
        val runRepository = FakeRunRepository(syncedRunsToLoad = syncedRuns)
        val settingsRepository = FakeSettingsRepository(initialSettings = initialSettings)
        val viewModel = RunsViewModel(
            runRepository = runRepository,
            settingsRepository = settingsRepository,
            clockMillis = { FIXED_NOW_MILLIS },
            zoneId = UTC_ZONE,
            computeDispatcher = computeDispatcher,
        )
        return ViewModelFixture(
            viewModel = viewModel,
            runRepository = runRepository,
            settingsRepository = settingsRepository,
        )
    }

    /**
     * Builds a constant-BPM [RawRunRecord] sampled once per minute across [durationMinutes].
     *
     * @param sessionId Unique Health Connect session identifier.
     * @param startIsoUtc ISO-8601 UTC start timestamp string (e.g., `"2026-05-13T07:00:00Z"`).
     * @param durationMinutes Total session duration in whole minutes.
     * @param distanceMeters Total session distance in meters.
     * @param bpm Constant heart rate in beats per minute for every minute sample.
     * @return Constructed [RawRunRecord] ready for repository ingestion.
     */
    private fun buildSteadyRun(
        sessionId: String,
        startIsoUtc: String,
        durationMinutes: Int,
        distanceMeters: Double,
        bpm: Int,
    ): RawRunRecord {
        val startMillis = Instant.parse(startIsoUtc).toEpochMilli()
        return RawRunRecord(
            sessionId = sessionId,
            title = "Steady Run",
            startTimeEpochMillis = startMillis,
            endTimeEpochMillis = startMillis + (durationMinutes * MILLIS_PER_MINUTE),
            distanceMeters = distanceMeters,
            heartRateSamples = buildMinuteHeartRateSamples(startMillis, List(durationMinutes) { bpm }),
            speedSamples = emptyList(),
        )
    }

    /**
     * Builds a two-segment [RawRunRecord] to test Zone 2 boundary shifts across two distinct BPM plateaus.
     *
     * @param sessionId Unique Health Connect session identifier.
     * @param startIsoUtc ISO-8601 UTC start timestamp string.
     * @param firstHalfMinutes Duration in minutes for the initial [firstHalfBpm] plateau.
     * @param firstHalfBpm Heart rate in BPM across the first segment.
     * @param secondHalfMinutes Duration in minutes for the second [secondHalfBpm] plateau.
     * @param secondHalfBpm Heart rate in BPM across the second segment.
     * @param distanceMeters Total session distance in meters.
     * @return Constructed [RawRunRecord] spanning `firstHalfMinutes + secondHalfMinutes`.
     */
    private fun buildTwoPhaseRun(
        sessionId: String,
        startIsoUtc: String,
        firstHalfMinutes: Int,
        firstHalfBpm: Int,
        secondHalfMinutes: Int,
        secondHalfBpm: Int,
        distanceMeters: Double,
    ): RawRunRecord {
        val startMillis = Instant.parse(startIsoUtc).toEpochMilli()
        val bpmStream = List(firstHalfMinutes) { firstHalfBpm } + List(secondHalfMinutes) { secondHalfBpm }
        return RawRunRecord(
            sessionId = sessionId,
            title = "Progression Run",
            startTimeEpochMillis = startMillis,
            endTimeEpochMillis = startMillis + (bpmStream.size * MILLIS_PER_MINUTE),
            distanceMeters = distanceMeters,
            heartRateSamples = buildMinuteHeartRateSamples(startMillis, bpmStream),
            speedSamples = emptyList(),
        )
    }

    /**
     * Builds a 45-minute [RawRunRecord] (5m warm-up + 20m first half + 20m second half) for exact Cardiac Drift verification.
     *
     * @param sessionId Unique Health Connect session identifier.
     * @param startIsoUtc ISO-8601 UTC start timestamp string.
     * @param distanceMeters Total session distance in meters.
     * @param warmupBpm Heart rate in BPM during the initial 5-minute warm-up exclusion window.
     * @param firstHalfBpm Heart rate in BPM during the 20-minute post-warmup first half.
     * @param secondHalfBpm Heart rate in BPM during the 20-minute post-warmup second half.
     * @return Constructed 45-minute [RawRunRecord].
     */
    private fun buildThreePhaseDriftRun(
        sessionId: String,
        startIsoUtc: String,
        distanceMeters: Double,
        warmupBpm: Int,
        firstHalfBpm: Int,
        secondHalfBpm: Int,
    ): RawRunRecord {
        val startMillis = Instant.parse(startIsoUtc).toEpochMilli()
        val bpmStream = List(5) { warmupBpm } + List(20) { firstHalfBpm } + List(20) { secondHalfBpm }
        return RawRunRecord(
            sessionId = sessionId,
            title = "Zone 2 Aerobic Run",
            startTimeEpochMillis = startMillis,
            endTimeEpochMillis = startMillis + (bpmStream.size * MILLIS_PER_MINUTE),
            distanceMeters = distanceMeters,
            heartRateSamples = buildMinuteHeartRateSamples(startMillis, bpmStream),
            speedSamples = emptyList(),
        )
    }

    /**
     * Generates chronologically spaced [HeartRateSamplePoint] entries one minute apart from [startEpochMillis].
     *
     * @param startEpochMillis Session start UTC timestamp in milliseconds.
     * @param bpmByMinute Ordered BPM readings for each consecutive minute offset.
     * @return List of [HeartRateSamplePoint] entries spaced by `60_000` milliseconds.
     */
    private fun buildMinuteHeartRateSamples(
        startEpochMillis: Long,
        bpmByMinute: List<Int>,
    ): List<HeartRateSamplePoint> = bpmByMinute.mapIndexed { minuteIndex, bpm ->
        HeartRateSamplePoint(
            timestampEpochMillis = startEpochMillis + (minuteIndex * MILLIS_PER_MINUTE),
            bpm = bpm,
        )
    }

    /**
     * Bundles a [RunsViewModel] instance with its in-memory collaborator fakes for concise test assertions.
     *
     * @property viewModel System under test.
     * @property runRepository In-memory [FakeRunRepository] backing Health Connect runs and annotations.
     * @property settingsRepository In-memory [FakeSettingsRepository] backing Zone 2 heart-rate bounds.
     */
    private data class ViewModelFixture(
        val viewModel: RunsViewModel,
        val runRepository: FakeRunRepository,
        val settingsRepository: FakeSettingsRepository,
    )

    /**
     * Lightweight in-memory [RunRepository] fake supporting deterministic sync results, annotations, and error injection.
     *
     * @property syncedRunsToLoad Raw runs emitted into [rawRunsFlow] whenever [syncRecentRuns] succeeds.
     * @property syncFailureMessage Non-null error message to emit into [syncErrorFlow] instead of loading runs.
     * @property syncCallCount Number of times [syncRecentRuns] has been invoked.
     */
    private class FakeRunRepository(
        var syncedRunsToLoad: List<RawRunRecord> = emptyList(),
        var syncFailureMessage: String? = null,
        var syncCallCount: Int = 0,
    ) : RunRepository {

        /** Backing state flow holding the latest in-memory raw runs. */
        private val _rawRunsFlow = MutableStateFlow<List<RawRunRecord>>(emptyList())

        /** Stream of raw runs currently loaded in memory. */
        override val rawRunsFlow: StateFlow<List<RawRunRecord>> = _rawRunsFlow.asStateFlow()

        /** Backing state flow holding the active simulated sync indicator. */
        private val _isSyncingFlow = MutableStateFlow(false)

        /** Stream indicating whether a simulated sync is currently active. */
        override val isSyncingFlow: StateFlow<Boolean> = _isSyncingFlow.asStateFlow()

        /** Backing state flow holding the latest simulated sync failure message. */
        private val _syncErrorFlow = MutableStateFlow<String?>(null)

        /** Stream of the latest simulated sync error message, or `null`. */
        override val syncErrorFlow: StateFlow<String?> = _syncErrorFlow.asStateFlow()

        /** Backing state flow holding saved run annotations keyed by `sessionId`. */
        private val annotationsState = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())

        /**
         * Observes persisted [RunAnnotationEntity] entries keyed by `sessionId`.
         */
        override fun observeAnnotationsMap(): Flow<Map<String, RunAnnotationEntity>> =
            annotationsState.asStateFlow()

        /**
         * Publishes [syncedRunsToLoad] into [rawRunsFlow] or records [syncFailureMessage] on failure.
         *
         * @param lookbackDays Trailing days requested by the caller.
         */
        override suspend fun syncRecentRuns(lookbackDays: Long) {
            syncCallCount += 1
            _isSyncingFlow.value = true
            val failure = syncFailureMessage
            if (failure != null) {
                _syncErrorFlow.value = failure
            } else {
                _syncErrorFlow.value = null
                _rawRunsFlow.value = syncedRunsToLoad
            }
            _isSyncingFlow.value = false
        }

        /**
         * Upserts a [RunAnnotationEntity] in memory for [sessionId] with trimmed [notes].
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

        /**
         * Sets the in-memory [isSyncingFlow] state directly to verify loading-indicator propagation.
         *
         * @param isSyncing Whether a sync operation should appear active.
         */
        fun setSyncing(isSyncing: Boolean) {
            _isSyncingFlow.value = isSyncing
        }
    }

    /**
     * Test [CoroutineDispatcher] delegating to [delegate] while counting `dispatch` invocations.
     *
     * @property delegate Underlying [CoroutineDispatcher] executing dispatched blocks.
     */
    private class CountingCoroutineDispatcher(
        private val delegate: CoroutineDispatcher,
    ) : CoroutineDispatcher() {
        /** Number of times [dispatch] has been invoked on this dispatcher. */
        var dispatchCount: Int = 0
            private set

        /**
         * Increments [dispatchCount] and forwards [block] execution to [delegate].
         *
         * @param context Coroutine context for the dispatched continuation.
         * @param block Runnable work scheduled on this dispatcher.
         */
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatchCount += 1
            delegate.dispatch(context, block)
        }
    }

    /**
     * Deterministic UTC reference constants shared across [RunsViewModelTest] scenarios.
     */
    companion object {
        /** Reference UTC zone (`UTC`) used for deterministic Monday–Sunday ISO week resolution. */
        private val UTC_ZONE: ZoneId = ZoneId.of("UTC")

        /** Fixed reference clock (`Wednesday, 2026-05-13T18:00:00Z`) inside ISO week `2026-05-11..2026-05-17`. */
        private val FIXED_NOW_MILLIS: Long = Instant.parse("2026-05-13T18:00:00Z").toEpochMilli()

        /** Milliseconds per minute (`60_000`) used to space synthetic heart-rate samples. */
        private const val MILLIS_PER_MINUTE: Long = 60_000L
    }
}
