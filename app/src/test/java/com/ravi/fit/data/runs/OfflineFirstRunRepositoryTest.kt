package com.ravi.fit.data.runs

import androidx.health.connect.client.HealthConnectClient
import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.RunTag
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pure JVM coroutine unit tests for [OfflineFirstRunRepository] using [FakeHealthConnectRunSource]
 * and [FakeRunAnnotationDao].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstRunRepositoryTest {

    /**
     * Verifies [OfflineFirstRunRepository.syncRecentRuns] computes the exact `[now - lookbackMillis, now]`
     * window, toggles [OfflineFirstRunRepository.isSyncingFlow], sorts [OfflineFirstRunRepository.rawRunsFlow]
     * newest-first, and clears any prior [OfflineFirstRunRepository.syncErrorFlow].
     */
    @Test
    fun syncRecentRuns_computesExactLookbackWindowTogglesSyncingPopulatesRunsAndClearsError() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)
        seedPriorSyncFailure(fixture)
        val olderRun = createRawRun("run-old", startMillis = 1_700_000_000_000L)
        val newerRun = createRawRun("run-new", startMillis = 1_700_086_400_000L)
        val readGate = CompletableDeferred<Unit>()
        fixture.runSource.runsToReturn = listOf(olderRun, newerRun)
        fixture.runSource.readGate = readGate

        val syncJob = launch { fixture.repository.syncRecentRuns(lookbackDays = 14L) }
        runCurrent()
        assertTrue(fixture.repository.isSyncingFlow.value)
        assertNull(fixture.repository.syncErrorFlow.value)

        readGate.complete(Unit)
        syncJob.join()

        assertFalse(fixture.repository.isSyncingFlow.value)
        assertNull(fixture.repository.syncErrorFlow.value)
        assertEquals(FIXED_NOW_MILLIS - TimeUnit.DAYS.toMillis(14L), fixture.runSource.lastStartTimeMillis)
        assertEquals(FIXED_NOW_MILLIS, fixture.runSource.lastEndTimeMillis)
        assertEquals(listOf(newerRun, olderRun), fixture.repository.rawRunsFlow.value)
    }

    /**
     * Verifies [OfflineFirstRunRepository.syncRecentRuns] applies the 84-day default window and clamps
     * non-positive `lookbackDays` to `1` day while clamping negative start timestamps to `0L`.
     */
    @Test
    fun syncRecentRuns_withDefaultAndClampedLookbackBounds_queriesExpectedEpochRanges() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)

        fixture.repository.syncRecentRuns()
        assertEquals(
            FIXED_NOW_MILLIS - TimeUnit.DAYS.toMillis(RunRepository.DEFAULT_LOOKBACK_DAYS),
            fixture.runSource.lastStartTimeMillis,
        )
        assertEquals(FIXED_NOW_MILLIS, fixture.runSource.lastEndTimeMillis)

        fixture.clockMillis = 10_000L
        fixture.repository.syncRecentRuns(lookbackDays = 0L)
        assertEquals(0L, fixture.runSource.lastStartTimeMillis)
        assertEquals(10_000L, fixture.runSource.lastEndTimeMillis)
    }

    /**
     * Verifies [OfflineFirstRunRepository.syncRecentRuns] catches runtime exceptions, trims or falls back
     * on [OfflineFirstRunRepository.syncErrorFlow], resets `isSyncingFlow = false`, and preserves prior runs.
     */
    @Test
    fun syncRecentRuns_whenRuntimeExceptionThrown_setsSyncErrorResetsSyncingAndKeepsPreviousRuns() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)
        val preservedRun = createRawRun("run-kept", startMillis = 1_700_050_000_000L)
        fixture.runSource.runsToReturn = listOf(preservedRun)
        fixture.repository.syncRecentRuns()

        fixture.runSource.failure = IllegalStateException("  Health Connect IPC unavailable  ")
        fixture.repository.syncRecentRuns()

        assertEquals("Health Connect IPC unavailable", fixture.repository.syncErrorFlow.value)
        assertFalse(fixture.repository.isSyncingFlow.value)
        assertEquals(listOf(preservedRun), fixture.repository.rawRunsFlow.value)

        fixture.runSource.failure = RuntimeException("   ")
        fixture.repository.syncRecentRuns()
        assertEquals("Unable to sync runs from Health Connect.", fixture.repository.syncErrorFlow.value)
    }

    /**
     * Verifies [OfflineFirstRunRepository.syncRecentRuns] rethrows [CancellationException] without recording
     * a user-facing sync error, while resetting `isSyncingFlow` and preserving previous runs.
     */
    @Test
    fun syncRecentRuns_whenCancellationExceptionThrown_rethrowsAndResetsSyncingCleanly() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)
        val preservedRun = createRawRun("run-kept", startMillis = 1_700_050_000_000L)
        fixture.runSource.runsToReturn = listOf(preservedRun)
        fixture.repository.syncRecentRuns()
        fixture.runSource.failure = CancellationException("Sync cancelled by caller")

        try {
            fixture.repository.syncRecentRuns()
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertEquals("Sync cancelled by caller", expected.message)
        }

        assertFalse(fixture.repository.isSyncingFlow.value)
        assertNull(fixture.repository.syncErrorFlow.value)
        assertEquals(listOf(preservedRun), fixture.repository.rawRunsFlow.value)
    }

    /**
     * Verifies B27: overlapping [OfflineFirstRunRepository.syncRecentRuns] calls serialize through
     * the repository `Mutex`, preventing early `isSyncingFlow` resets or stale overwrites.
     */
    @Test
    fun syncRecentRuns_serializesConcurrentCallsWithMutex() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)
        val staleRun = createRawRun("run-stale", startMillis = 1_700_000_000_000L)
        val newerRun = createRawRun("run-fresh", startMillis = 1_700_086_400_000L)
        val gate = CompletableDeferred<Unit>()
        fixture.runSource.runsToReturn = listOf(staleRun)
        fixture.runSource.readGate = gate

        val firstSync = launch { fixture.repository.syncRecentRuns(lookbackDays = 7L) }
        runCurrent()
        assertTrue(fixture.repository.isSyncingFlow.value)
        assertEquals(1, fixture.runSource.readCallCount)

        val secondSync = launch { fixture.repository.syncRecentRuns(lookbackDays = 14L) }
        runCurrent()
        assertEquals(1, fixture.runSource.readCallCount)
        assertTrue(fixture.repository.isSyncingFlow.value)

        fixture.runSource.runsToReturn = listOf(newerRun)
        fixture.runSource.readGate = null
        gate.complete(Unit)
        advanceUntilIdle()
        firstSync.join()
        secondSync.join()

        assertEquals(2, fixture.runSource.readCallCount)
        assertFalse(fixture.repository.isSyncingFlow.value)
        assertNull(fixture.repository.syncErrorFlow.value)
        assertEquals(listOf(newerRun), fixture.repository.rawRunsFlow.value)
    }

    /**
     * Verifies B32: [AndroidHealthConnectRunSource.ensureSdkAvailable] throws [IllegalStateException]
     * when Health Connect is unavailable so [OfflineFirstRunRepository] preserves cached runs.
     */
    @Test
    fun ensureSdkAvailable_whenSdkUnavailable_throwsIllegalStateExceptionAndRepositoryPreservesRuns() = runTest {
        AndroidHealthConnectRunSource.ensureSdkAvailable(HealthConnectClient.SDK_AVAILABLE)

        val unavailableStatuses = listOf(
            HealthConnectClient.SDK_UNAVAILABLE,
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED,
        )
        unavailableStatuses.forEach { status ->
            try {
                AndroidHealthConnectRunSource.ensureSdkAvailable(status)
                fail("Expected IllegalStateException for Health Connect status $status")
            } catch (expected: IllegalStateException) {
                assertEquals(AndroidHealthConnectRunSource.UNAVAILABLE_SDK_MESSAGE, expected.message)
            }
        }

        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)
        val cachedRun = createRawRun("cached-run", startMillis = 1_700_050_000_000L)
        fixture.runSource.runsToReturn = listOf(cachedRun)
        fixture.repository.syncRecentRuns()

        fixture.runSource.failure = IllegalStateException(AndroidHealthConnectRunSource.UNAVAILABLE_SDK_MESSAGE)
        fixture.repository.syncRecentRuns()

        assertEquals(AndroidHealthConnectRunSource.UNAVAILABLE_SDK_MESSAGE, fixture.repository.syncErrorFlow.value)
        assertEquals(listOf(cachedRun), fixture.repository.rawRunsFlow.value)
    }

    /**
     * Verifies [OfflineFirstRunRepository.saveRunAnnotation] trims `sessionId` and `notes`, stamps
     * `clockMillis()`, and emits updated maps through [OfflineFirstRunRepository.observeAnnotationsMap].
     */
    @Test
    fun saveRunAnnotation_trimsNotesStampsDeterministicClockAndEmitsUpdatedAnnotationsMap() = runTest {
        val fixture = createFixture(initialClockMillis = 1_710_000_000_000L)
        val observedMaps = mutableListOf<Map<String, RunAnnotationEntity>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            fixture.repository.observeAnnotationsMap().collect { map -> observedMaps.add(map) }
        }
        runCurrent()

        fixture.repository.saveRunAnnotation("  hc-1  ", RunTag.NRC_LONG, "  Sunday Long Run  ")
        fixture.clockMillis = 1_710_000_060_000L
        fixture.repository.saveRunAnnotation("hc-1", RunTag.NRC_SPEED, "  Track 400m Repeats  ")

        val expectedUpdated = RunAnnotationEntity(
            sessionId = "hc-1",
            runTagName = RunTag.NRC_SPEED.name,
            notes = "Track 400m Repeats",
            updatedAtEpochMillis = 1_710_000_060_000L,
        )
        assertEquals(3, observedMaps.size)
        assertEquals(emptyMap<String, RunAnnotationEntity>(), observedMaps[0])
        assertEquals("Sunday Long Run", observedMaps[1].getValue("hc-1").notes)
        assertEquals(mapOf("hc-1" to expectedUpdated), observedMaps[2])
    }

    /**
     * Verifies [OfflineFirstRunRepository.saveRunAnnotation] ignores blank `sessionId` inputs without
     * mutating [RunAnnotationDao].
     */
    @Test
    fun saveRunAnnotation_whenSessionIdIsBlank_skipsUpsert() = runTest {
        val fixture = createFixture(initialClockMillis = FIXED_NOW_MILLIS)

        fixture.repository.saveRunAnnotation("   ", RunTag.RECOVERY, "Should not persist")

        assertEquals(0, fixture.annotationDao.upsertCallCount)
        assertEquals(emptyMap<String, RunAnnotationEntity>(), fixture.repository.observeAnnotationsMap().first())
    }

    /**
     * Creates an isolated [RepositoryFixture] wired to a controllable millisecond clock.
     *
     * @param initialClockMillis Starting epoch timestamp returned by the repository clock.
     */
    private fun createFixture(initialClockMillis: Long): RepositoryFixture {
        val runSource = FakeHealthConnectRunSource()
        val annotationDao = FakeRunAnnotationDao()
        return RepositoryFixture(
            runSource = runSource,
            annotationDao = annotationDao,
            clockMillis = initialClockMillis,
        )
    }

    /**
     * Triggers one failed sync on [fixture] so `syncErrorFlow` holds a non-null error before recovery tests.
     *
     * @param fixture Active [RepositoryFixture] to prime with an initial error state.
     */
    private suspend fun seedPriorSyncFailure(fixture: RepositoryFixture) {
        fixture.runSource.failure = IllegalStateException("Initial transient failure")
        fixture.repository.syncRecentRuns()
        fixture.runSource.failure = null
    }

    /**
     * Builds a minimal [RawRunRecord] fixture at [startMillis] lasting 30 minutes.
     *
     * @param sessionId Unique Health Connect exercise session ID.
     * @param startMillis Session start UTC epoch timestamp in milliseconds.
     */
    private fun createRawRun(sessionId: String, startMillis: Long): RawRunRecord {
        return RawRunRecord(
            sessionId = sessionId,
            title = "Run $sessionId",
            startTimeEpochMillis = startMillis,
            endTimeEpochMillis = startMillis + TimeUnit.MINUTES.toMillis(30L),
            distanceMeters = 5_000.0,
            heartRateSamples = emptyList(),
            speedSamples = emptyList(),
        )
    }

    /**
     * Deterministic epoch constants shared across [OfflineFirstRunRepositoryTest].
     */
    companion object {
        /** Fixed reference timestamp (`2024-03-15T12:00:00Z` area) for lookback window assertions. */
        private const val FIXED_NOW_MILLIS: Long = 1_710_504_000_000L
    }
}

/**
 * Bundles [OfflineFirstRunRepository] with its fake collaborators and mutable clock for tests.
 *
 * @property runSource Configurable [FakeHealthConnectRunSource] backing Health Connect reads.
 * @property annotationDao In-memory [FakeRunAnnotationDao] backing annotation persistence.
 * @property clockMillis Mutable current epoch millisecond value read by [repository].
 */
private class RepositoryFixture(
    val runSource: FakeHealthConnectRunSource,
    val annotationDao: FakeRunAnnotationDao,
    var clockMillis: Long,
) {
    /** Real [OfflineFirstRunRepository] instance under test. */
    val repository: OfflineFirstRunRepository = OfflineFirstRunRepository(
        runSource = runSource,
        annotationDao = annotationDao,
        clockMillis = { clockMillis },
    )
}

/**
 * In-memory [HealthConnectRunSource] fake recording query bounds, gating suspension, and simulating errors.
 *
 * @property runsToReturn Runs returned by [readRuns] when [failure] is `null`.
 * @property failure Optional throwable thrown inside [readRuns] to test error and cancellation paths.
 * @property readGate Optional deferred barrier awaited inside [readRuns] to inspect mid-sync state.
 */
private class FakeHealthConnectRunSource(
    var runsToReturn: List<RawRunRecord> = emptyList(),
    var failure: Throwable? = null,
    var readGate: CompletableDeferred<Unit>? = null,
) : HealthConnectRunSource {

    /** Most recent `startTimeMillis` passed to [readRuns], or `null` if never called. */
    var lastStartTimeMillis: Long? = null
        private set

    /** Most recent `endTimeMillis` passed to [readRuns], or `null` if never called. */
    var lastEndTimeMillis: Long? = null
        private set

    /** Total number of times [readRuns] was entered. */
    var readCallCount: Int = 0
        private set

    /**
     * Records `[startTimeMillis, endTimeMillis]`, awaits [readGate] if present, throws [failure] if set,
     * and otherwise returns [runsToReturn].
     *
     * @param startTimeMillis Inclusive lower epoch bound in milliseconds.
     * @param endTimeMillis Inclusive upper epoch bound in milliseconds.
     */
    override suspend fun readRuns(startTimeMillis: Long, endTimeMillis: Long): List<RawRunRecord> {
        readCallCount += 1
        lastStartTimeMillis = startTimeMillis
        lastEndTimeMillis = endTimeMillis
        readGate?.await()
        failure?.let { throw it }
        return runsToReturn
    }
}

/**
 * In-memory [RunAnnotationDao] fake backed by a [MutableStateFlow] for pure JVM repository tests.
 */
private class FakeRunAnnotationDao : RunAnnotationDao {

    /** Backing state map storing [RunAnnotationEntity] rows keyed by `sessionId`. */
    private val annotationsBySessionId = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())

    /** Total number of times [upsertAnnotation] was invoked. */
    var upsertCallCount: Int = 0
        private set

    /**
     * Emits all stored [RunAnnotationEntity] values whenever [annotationsBySessionId] changes.
     */
    override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> {
        return annotationsBySessionId.map { entries -> entries.values.toList() }
    }

    /**
     * Looks up the stored [RunAnnotationEntity] for [sessionId], or returns `null` when absent.
     *
     * @param sessionId Unique Health Connect exercise session identifier.
     */
    override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? {
        return annotationsBySessionId.value[sessionId]
    }

    /**
     * Inserts or replaces [entity] keyed by `entity.sessionId` and increments [upsertCallCount].
     *
     * @param entity Run annotation snapshot to store in memory.
     */
    override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
        upsertCallCount += 1
        annotationsBySessionId.value = annotationsBySessionId.value + (entity.sessionId to entity)
    }
}
