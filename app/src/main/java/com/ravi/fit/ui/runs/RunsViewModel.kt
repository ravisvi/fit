package com.ravi.fit.ui.runs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.RunDeduplicator
import com.ravi.fit.data.runs.RunRepository
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AerobicAnalyzer
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.PolarizationSummary
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Unidirectional UI state snapshot for the Phase 2 Runs experience, combining analyzed Health
 * Connect sessions, Stage A Base-Builder progression, Stage B 80/20 polarization, and sync status.
 *
 * @property analyzedRuns Health Connect runs analyzed against Zone 2 bounds, ordered newest first.
 * @property baseBuilderProgress Stage A 60-minute continuous Zone 2 milestone progression summary.
 * @property polarizationSummary Stage B weekly easy-vs-hard minute distribution summary.
 * @property currentWeekRunCount Number of runs recorded in the current Monday–Sunday ISO week.
 * @property isSyncing `true` while Health Connect run ingestion is actively executing.
 * @property syncErrorMessage Human-readable error message from the most recent sync, or `null`.
 */
data class RunsUiState(
    val analyzedRuns: List<AnalyzedRun> = emptyList(),
    val baseBuilderProgress: BaseBuilderProgress = BaseBuilderProgress(),
    val polarizationSummary: PolarizationSummary = PolarizationSummary(),
    val currentWeekRunCount: Int = 0,
    val isSyncing: Boolean = false,
    val syncErrorMessage: String? = null,
) {
    /** Most recent analyzed run session, or `null` when no runs have been synced. */
    val latestRun: AnalyzedRun? get() = analyzedRuns.firstOrNull()

    /** Formatted average pace label (`"m:ss /km"` or `"-- /km"`) for [latestRun]. */
    val latestZone2PaceLabel: String get() = RunFormatters.formatPaceMinPerKm(latestRun?.avgPaceSecondsPerKm)

    /** Formatted Efficiency Factor label (`"1.42"` or `"--"`) for [latestRun]. */
    val latestEfficiencyFactorLabel: String get() = RunFormatters.formatEfficiencyFactor(latestRun?.efficiencyFactor)

    /** Formatted Cardiac Drift percentage label (`"3.8%"` or `"--"`) for [latestRun]. */
    val latestDriftLabel: String get() = RunFormatters.formatDriftPercent(latestRun?.cardiacDrift?.driftPercent)
}

/**
 * Precomputed aerobic analysis snapshot produced off the main thread by [RunsViewModel].
 *
 * @property analyzedRuns Deduplicated, analyzed runs ordered newest first.
 * @property baseBuilderProgress Stage A 60-minute continuous Zone 2 milestone progression summary.
 * @property polarizationSummary Stage B weekly easy-vs-hard minute distribution summary.
 * @property currentWeekRunCount Number of runs recorded in the current Monday–Sunday ISO week.
 */
private data class AnalyzedRunsSnapshot(
    val analyzedRuns: List<AnalyzedRun> = emptyList(),
    val baseBuilderProgress: BaseBuilderProgress = BaseBuilderProgress(),
    val polarizationSummary: PolarizationSummary = PolarizationSummary(),
    val currentWeekRunCount: Int = 0,
)

/**
 * Presentation state holder orchestrating Health Connect run syncing, local [RunTag] / note
 * annotations, and reactive sports-science analysis via [AerobicAnalyzer].
 *
 * @property runRepository Repository supplying raw Health Connect runs and persisted annotations.
 * @property settingsRepository Repository supplying the athlete's configured Zone 2 BPM bounds.
 * @property clockMillis Clock provider returning current UTC epoch milliseconds for week calculations.
 * @property zoneId Local [ZoneId] used to resolve Monday–Sunday ISO training weeks.
 * @property computeDispatcher Background [CoroutineDispatcher] executing deduplication and [AerobicAnalyzer] work.
 */
class RunsViewModel(
    private val runRepository: RunRepository,
    private val settingsRepository: SettingsRepository,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    /** Heavy run deduplication and sports-science analysis pipeline decoupled from sync flags. */
    private val analysisFlow: Flow<AnalyzedRunsSnapshot> = combine(
        runRepository.rawRunsFlow,
        runRepository.observeAnnotationsMap(),
        settingsRepository.settingsFlow,
        ::buildAnalyzedRunsSnapshot,
    )
        .flowOn(computeDispatcher)
        .onStart { emit(AnalyzedRunsSnapshot()) }

    /** Continuous stream of [RunsUiState] observed by the Runs hub and run detail destination. */
    val uiState: StateFlow<RunsUiState> = combine(
        analysisFlow,
        runRepository.isSyncingFlow,
        runRepository.syncErrorFlow,
        ::assembleRunsUiState,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = RunsUiState(
            isSyncing = runRepository.isSyncingFlow.value,
            syncErrorMessage = runRepository.syncErrorFlow.value,
        ),
    )

    /**
     * Launches an asynchronous Health Connect run sync via [RunRepository.syncRecentRuns].
     */
    fun syncRuns() {
        viewModelScope.launch {
            runRepository.syncRecentRuns()
        }
    }

    /**
     * Persists [runTag] and [notes] for [sessionId] via [RunRepository.saveRunAnnotation].
     *
     * @param sessionId Unique Health Connect exercise session identifier to annotate.
     * @param runTag Selected [RunTag] classification for 80/20 training polarization.
     * @param notes Post-run qualitative notes entered by the athlete.
     */
    fun saveRunAnnotation(
        sessionId: String,
        runTag: RunTag,
        notes: String,
    ) {
        viewModelScope.launch {
            runRepository.saveRunAnnotation(
                sessionId = sessionId,
                runTag = runTag,
                notes = notes,
            )
        }
    }

    /**
     * Finds the [AnalyzedRun] matching [sessionId] (or any merged `aliasSessionIds` entry) in the
     * latest [uiState], returning `null` when [sessionId] is blank or not present.
     *
     * @param sessionId Canonical or duplicate Health Connect exercise session identifier to look up.
     */
    fun findRun(sessionId: String): AnalyzedRun? {
        val normalizedId = sessionId.trim()
        if (normalizedId.isEmpty()) return null
        return uiState.value.analyzedRuns.firstOrNull { run ->
            run.sessionId == sessionId ||
                run.sessionId == normalizedId ||
                sessionId in run.aliasSessionIds ||
                normalizedId in run.aliasSessionIds
        }
    }

    /**
     * Deduplicates raw runs, resolves canonical/alias Room annotations, and builds [AnalyzedRunsSnapshot].
     *
     * @param rawRuns Unsorted or pre-sorted raw Health Connect run sessions.
     * @param annotationsBySessionId Persisted [RunAnnotationEntity] map keyed by `sessionId`.
     * @param settings Current [UserSettings] providing Zone 2 floor and ceiling BPM bounds.
     */
    private fun buildAnalyzedRunsSnapshot(
        rawRuns: List<RawRunRecord>,
        annotationsBySessionId: Map<String, RunAnnotationEntity>,
        settings: UserSettings,
    ): AnalyzedRunsSnapshot {
        val nowMillis = clockMillis()
        val deduplicatedRuns = RunDeduplicator.deduplicateRuns(rawRuns)
        val analyzedRuns = deduplicatedRuns.map { raw ->
            val annotation = resolveRunAnnotation(raw, annotationsBySessionId)
            analyzeSingleRun(raw, annotation, settings)
        }
        return AnalyzedRunsSnapshot(
            analyzedRuns = analyzedRuns,
            baseBuilderProgress = AerobicAnalyzer.computeBaseBuilderProgress(analyzedRuns, nowMillis, zoneId),
            polarizationSummary = AerobicAnalyzer.computeWeeklyPolarization(analyzedRuns, nowMillis, zoneId),
            currentWeekRunCount = countCurrentWeekRuns(analyzedRuns, nowMillis),
        )
    }

    /**
     * Combines precomputed [AnalyzedRunsSnapshot] metrics with reactive sync status and error flags.
     *
     * @param snapshot Precomputed [AnalyzedRunsSnapshot] from the background analysis pipeline.
     * @param isSyncing Whether a Health Connect run sync is currently in progress.
     * @param syncErrorMessage Optional error message emitted by the last sync attempt.
     */
    private fun assembleRunsUiState(
        snapshot: AnalyzedRunsSnapshot,
        isSyncing: Boolean,
        syncErrorMessage: String?,
    ): RunsUiState = RunsUiState(
        analyzedRuns = snapshot.analyzedRuns,
        baseBuilderProgress = snapshot.baseBuilderProgress,
        polarizationSummary = snapshot.polarizationSummary,
        currentWeekRunCount = snapshot.currentWeekRunCount,
        isSyncing = isSyncing,
        syncErrorMessage = syncErrorMessage,
    )

    /**
     * Resolves the most recently updated [RunAnnotationEntity] across `raw.sessionId` and all
     * merged `raw.aliasSessionIds`, preferring `raw.sessionId` on exact timestamp ties.
     *
     * @param raw Canonical deduplicated [RawRunRecord] carrying `sessionId` and `aliasSessionIds`.
     * @param annotationsBySessionId Persisted [RunAnnotationEntity] lookup map keyed by `sessionId`.
     */
    private fun resolveRunAnnotation(
        raw: RawRunRecord,
        annotationsBySessionId: Map<String, RunAnnotationEntity>,
    ): RunAnnotationEntity? {
        if (annotationsBySessionId.isEmpty()) return null
        val candidateIds = (listOf(raw.sessionId) + raw.aliasSessionIds).distinct()
        return candidateIds
            .mapNotNull { candidateId -> annotationsBySessionId[candidateId] }
            .maxWithOrNull(
                compareBy<RunAnnotationEntity> { entity -> entity.updatedAtEpochMillis }
                    .thenBy { entity -> entity.sessionId == raw.sessionId },
            )
    }

    /**
     * Evaluates a single [RawRunRecord] with its optional [annotation] against [settings].
     *
     * @param raw Raw Health Connect run record to analyze.
     * @param annotation Optional persisted [RunAnnotationEntity] resolved across canonical and alias IDs.
     * @param settings Active [UserSettings] defining the Zone 2 heart-rate window.
     */
    private fun analyzeSingleRun(
        raw: RawRunRecord,
        annotation: RunAnnotationEntity?,
        settings: UserSettings,
    ): AnalyzedRun {
        val analyzed = AerobicAnalyzer.analyzeRun(
            raw = raw,
            floorBpm = settings.zone2FloorBpm,
            ceilingBpm = settings.zone2CeilingBpm,
            runTag = RunTag.fromStoredName(annotation?.runTagName),
            notes = annotation?.notes.orEmpty(),
        )
        if (analyzed.aliasSessionIds.isEmpty() && raw.aliasSessionIds.isNotEmpty()) {
            return analyzed.copy(aliasSessionIds = raw.aliasSessionIds)
        }
        return analyzed
    }

    /**
     * Counts how many [runs] started within the current Monday–Sunday ISO week in [zoneId].
     *
     * @param runs Analyzed runs to filter against the current ISO week.
     * @param nowEpochMillis Current reference UTC epoch timestamp in milliseconds.
     */
    private fun countCurrentWeekRuns(
        runs: List<AnalyzedRun>,
        nowEpochMillis: Long,
    ): Int {
        val currentWeekMonday = resolveIsoWeekMonday(nowEpochMillis)
        return runs.count { run ->
            resolveIsoWeekMonday(run.startTimeEpochMillis) == currentWeekMonday
        }
    }

    /**
     * Resolves the Monday [LocalDate] anchoring the ISO week containing [epochMillis] in [zoneId].
     *
     * @param epochMillis UTC epoch timestamp in milliseconds.
     */
    private fun resolveIsoWeekMonday(epochMillis: Long): LocalDate =
        Instant.ofEpochMilli(epochMillis)
            .atZone(zoneId)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Factory builder for constructing [RunsViewModel] without reflection or DI frameworks.
     */
    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] wired to [runRepository] and [settingsRepository].
         *
         * @param runRepository Repository providing synced Health Connect runs and annotations.
         * @param settingsRepository Repository providing persisted Zone 2 and stage settings.
         * @param computeDispatcher Background [CoroutineDispatcher] running aerobic analysis off Main.
         */
        fun factory(
            runRepository: RunRepository,
            settingsRepository: SettingsRepository,
            computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RunsViewModel(
                    runRepository = runRepository,
                    settingsRepository = settingsRepository,
                    computeDispatcher = computeDispatcher,
                )
            }
        }
    }
}
