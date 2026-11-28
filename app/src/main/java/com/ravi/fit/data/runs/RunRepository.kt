package com.ravi.fit.data.runs

import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reactive repository coordinating Health Connect run ingestion and local Room run annotations.
 *
 * @property rawRunsFlow Latest synced list of [RawRunRecord] sessions ordered newest first.
 * @property isSyncingFlow Emits `true` while a Health Connect run sync is actively running.
 * @property syncErrorFlow Latest human-readable sync failure message, or `null` when healthy.
 */
interface RunRepository {
    /** Latest synced list of [RawRunRecord] sessions ordered newest first. */
    val rawRunsFlow: StateFlow<List<RawRunRecord>>

    /** Emits `true` while a Health Connect run sync is actively executing. */
    val isSyncingFlow: StateFlow<Boolean>

    /** Latest human-readable sync failure message, or `null` when the last sync succeeded. */
    val syncErrorFlow: StateFlow<String?>

    /**
     * Continuously observes persisted [RunAnnotationEntity] rows keyed by Health Connect `sessionId`.
     */
    fun observeAnnotationsMap(): Flow<Map<String, RunAnnotationEntity>>

    /**
     * Refreshes [rawRunsFlow] from Health Connect covering the trailing [lookbackDays] window.
     *
     * @param lookbackDays Number of trailing days of run history to query from Health Connect.
     */
    suspend fun syncRecentRuns(lookbackDays: Long = DEFAULT_LOOKBACK_DAYS)

    /**
     * Saves or updates the [RunTag] classification and qualitative [notes] for [sessionId].
     *
     * @param sessionId Unique Health Connect exercise session identifier to annotate.
     * @param runTag Selected [RunTag] classification for 80/20 intensity tracking.
     * @param notes Post-run qualitative notes (e.g., NRC Guided Run name or perceived effort).
     */
    suspend fun saveRunAnnotation(
        sessionId: String,
        runTag: RunTag,
        notes: String,
    )

    /**
     * Shared default constants for [RunRepository] lookback windows.
     */
    companion object {
        /** Default 12-week (84-day) lookback window supporting longitudinal aerobic trend & streak views. */
        const val DEFAULT_LOOKBACK_DAYS: Long = 84L
    }
}

/**
 * Offline-first [RunRepository] combining [HealthConnectRunSource] telemetry with [RunAnnotationDao].
 *
 * @property runSource Boundary used to read running sessions and telemetry from Health Connect.
 * @property annotationDao Room DAO used to observe and upsert user run tags and notes.
 * @property clockMillis Clock provider returning current epoch milliseconds for deterministic testing.
 */
class OfflineFirstRunRepository(
    private val runSource: HealthConnectRunSource,
    private val annotationDao: RunAnnotationDao,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : RunRepository {

    private val _rawRunsFlow = MutableStateFlow<List<RawRunRecord>>(emptyList())

    /** Latest synced list of [RawRunRecord] sessions ordered newest first. */
    override val rawRunsFlow: StateFlow<List<RawRunRecord>> = _rawRunsFlow.asStateFlow()

    private val _isSyncingFlow = MutableStateFlow(false)

    /** Emits `true` while [syncRecentRuns] is actively reading from [runSource]. */
    override val isSyncingFlow: StateFlow<Boolean> = _isSyncingFlow.asStateFlow()

    private val _syncErrorFlow = MutableStateFlow<String?>(null)

    /** Latest human-readable sync failure message, or `null` when no sync error is active. */
    override val syncErrorFlow: StateFlow<String?> = _syncErrorFlow.asStateFlow()

    /** Serializes Health Connect syncs so concurrent triggers cannot overlap or overwrite newer runs. */
    private val syncMutex = Mutex()

    /**
     * Maps [RunAnnotationDao.observeAllAnnotations] into an `O(1)` lookup map keyed by `sessionId`.
     */
    override fun observeAnnotationsMap(): Flow<Map<String, RunAnnotationEntity>> {
        return annotationDao.observeAllAnnotations().map { entities ->
            entities.associateBy { entity -> entity.sessionId }
        }
    }

    /**
     * Queries [runSource] over the trailing [lookbackDays] window, updating [rawRunsFlow],
     * [isSyncingFlow], and [syncErrorFlow] safely under [syncMutex] without swallowing cancellation.
     *
     * @param lookbackDays Number of trailing days of run history to load (clamped to at least `1`).
     */
    override suspend fun syncRecentRuns(lookbackDays: Long) {
        val sanitizedDays = lookbackDays.coerceAtLeast(MIN_LOOKBACK_DAYS)
        syncMutex.withLock {
            val endTimeMillis = clockMillis()
            val startTimeMillis = (endTimeMillis - TimeUnit.DAYS.toMillis(sanitizedDays))
                .coerceAtLeast(MIN_EPOCH_MILLIS)

            _isSyncingFlow.value = true
            _syncErrorFlow.value = null
            try {
                val fetchedRuns = runSource.readRuns(
                    startTimeMillis = startTimeMillis,
                    endTimeMillis = endTimeMillis,
                )
                _rawRunsFlow.value = fetchedRuns.sortedByDescending { run -> run.startTimeEpochMillis }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                _syncErrorFlow.value = resolveSyncErrorMessage(exception)
            } finally {
                _isSyncingFlow.value = false
            }
        }
    }

    /**
     * Trims [notes] and upserts a [RunAnnotationEntity] for [sessionId] stamped with [clockMillis].
     *
     * @param sessionId Unique Health Connect exercise session identifier to annotate.
     * @param runTag Selected [RunTag] classification to persist by enum entry name.
     * @param notes Post-run qualitative notes to trim and store.
     */
    override suspend fun saveRunAnnotation(
        sessionId: String,
        runTag: RunTag,
        notes: String,
    ) {
        val normalizedSessionId = sessionId.trim()
        if (normalizedSessionId.isEmpty()) {
            return
        }
        val entity = RunAnnotationEntity(
            sessionId = normalizedSessionId,
            runTagName = runTag.name,
            notes = notes.trim(),
            updatedAtEpochMillis = clockMillis(),
        )
        annotationDao.upsertAnnotation(entity)
    }

    /**
     * Extracts a clean, non-blank message from [exception] or falls back to [DEFAULT_SYNC_ERROR_MESSAGE].
     *
     * @param exception Failure thrown while querying [runSource].
     */
    private fun resolveSyncErrorMessage(exception: Exception): String {
        val candidateMessage = exception.message?.trim()
        if (!candidateMessage.isNullOrEmpty()) {
            return candidateMessage
        }
        return DEFAULT_SYNC_ERROR_MESSAGE
    }

    /**
     * Internal validation bounds and fallback copy for [OfflineFirstRunRepository].
     */
    companion object {
        /** Minimum lookback duration in days accepted by [syncRecentRuns]. */
        private const val MIN_LOOKBACK_DAYS: Long = 1L

        /** Lower bound for epoch timestamps in milliseconds. */
        private const val MIN_EPOCH_MILLIS: Long = 0L

        /** Fallback error message emitted when an exception carries no detail string. */
        private const val DEFAULT_SYNC_ERROR_MESSAGE: String =
            "Unable to sync runs from Health Connect."
    }
}
