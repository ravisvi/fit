package com.ravi.fit.ui.strength

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.aggregate.AggregationResultGroupedByPeriod
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.response.ChangesResponse
import androidx.health.connect.client.response.InsertRecordsResponse
import androidx.health.connect.client.response.ReadRecordResponse
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.strength.AndroidHealthConnectStrengthGateway
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthHeartRateSource
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.LiveHeartRateSample
import com.ravi.fit.domain.strength.LiveHeartRateStatus
import com.ravi.fit.domain.strength.LiveStrengthHeartRateState
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthHeartRateProtocol
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.ui.theme.FitTheme
import java.time.Instant
import java.time.ZoneOffset
import java.util.IdentityHashMap
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Unit and Robolectric Compose UI test suite for Issue #24: strength-only live Pixel Watch Heart
 * Rate protocol, active-session lease lifecycle, staleness transition, optional Health Connect
 * `HeartRateRecord` construction, and `ActiveWorkoutStickyTopBar` layout at `1.0x` and `1.3x` font scale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StrengthLiveHeartRateTest {

    /** Compose UI test rule verifying top-bar HR badge rendering and `1.3x` touch-target bounds. */
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: FitDatabase
    private lateinit var viewModelStore: ViewModelStore
    private var fakeWallClockMillis: Long = INITIAL_WALL_CLOCK_MILLIS

    /**
     * Initializes an isolated in-memory Room database and [ViewModelStore] before each test.
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        viewModelStore = ViewModelStore()
        fakeWallClockMillis = INITIAL_WALL_CLOCK_MILLIS
    }

    /**
     * Clears active ViewModels before closing the in-memory Room database.
     */
    @After
    fun tearDown() {
        viewModelStore.clear()
        drainMainLooper()
        Thread.sleep(TEARDOWN_SETTLE_MILLIS)
        drainMainLooper()
        database.close()
    }

    /**
     * Verifies [StrengthHeartRateProtocol] encodes/decodes valid BPM payloads cleanly and rejects
     * malformed or out-of-range BPM readings.
     */
    @Test
    fun protocolCodec_roundTripsValidSamplesAndRejectsMalformedPayloads() {
        val original = LiveHeartRateSample(bpm = 136, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS)
        val encoded = StrengthHeartRateProtocol.encodeSample(original)
        val decoded = StrengthHeartRateProtocol.decodeSample(encoded)
        assertEquals(original, decoded)

        assertNull(StrengthHeartRateProtocol.decodeSample("".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("abc:123".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("10:$INITIAL_WALL_CLOCK_MILLIS".encodeToByteArray()))
        assertNull(StrengthHeartRateProtocol.decodeSample("280:$INITIAL_WALL_CLOCK_MILLIS".encodeToByteArray()))
    }

    /**
     * Verifies active strength sessions start the watch lease, display live BPM, transition to
     * `STALE` after `> 15s`, write optional Health Connect HR samples on Finish, and stop the lease
     * immediately on completion or discard.
     */
    @Test
    fun strengthViewModel_scopesHeartRateLeaseToActiveSessionTransitionsStaleAndWritesOnFinish() {
        val heartRateSource = FakeStrengthHeartRateSource()
        val gateway = RecordingStrengthGateway()
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = gateway,
        )
        val viewModel = createViewModel(repository, heartRateSource, gateway)
        awaitCondition { viewModel.uiState.value.templates.isNotEmpty() }

        // Idle state: zero watch leases started.
        assertTrue(heartRateSource.startedSessionIds.isEmpty())
        assertEquals(LiveHeartRateStatus.DISCONNECTED, viewModel.uiState.value.liveHeartRate.status)

        // Starting a lift initiates the strength-only lease.
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.isNotEmpty() }
        val activeSessionId = viewModel.uiState.value.activeSession!!.sessionId
        assertEquals(listOf(activeSessionId), heartRateSource.startedSessionIds)

        // Incoming watch sample updates top-bar state to LIVE.
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 132, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition {
            viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.LIVE &&
                viewModel.uiState.value.liveHeartRate.bpm == 132
        }

        // Advancing clock > 15s marks badge STALE while preserving last BPM.
        fakeWallClockMillis += TWENTY_SECONDS_MILLIS
        viewModel.refreshLiveHeartRateFreshness()
        awaitCondition { viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.STALE }
        assertEquals(132, viewModel.uiState.value.liveHeartRate.bpm)

        // Fresh sample restores LIVE state.
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 141, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition {
            viewModel.uiState.value.liveHeartRate.status == LiveHeartRateStatus.LIVE &&
                viewModel.uiState.value.liveHeartRate.bpm == 141
        }

        // Completing the lift immediately stops the watch lease and writes Strength HR samples.
        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession.containsKey(activeSessionId)
        }
        assertTrue(activeSessionId in heartRateSource.stoppedSessionIds)
        assertEquals(LiveHeartRateStatus.DISCONNECTED, viewModel.uiState.value.liveHeartRate.status)
        assertEquals(listOf(132, 141), gateway.writtenHeartRateSamplesBySession[activeSessionId]?.map { it.bpm })
    }

    /**
     * Verifies reopening a finished strength workout preserves original watch HR samples across
     * `completeWorkout -> reopenCompletedWorkout -> completeWorkout`, merging and deduplicating
     * post-reopen readings rather than overwriting prior samples.
     */
    @Test
    fun strengthViewModel_reopenAndRefinish_preservesOriginalHeartRateSamples() {
        val heartRateSource = FakeStrengthHeartRateSource()
        val gateway = RecordingStrengthGateway()
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = gateway,
        )
        val viewModel = createViewModel(repository, heartRateSource, gateway)
        awaitCondition { viewModel.uiState.value.templates.isNotEmpty() }

        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition {
            viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.size == 1
        }
        val sessionId = viewModel.uiState.value.activeSession!!.sessionId

        heartRateSource.emitSample(LiveHeartRateSample(bpm = 124, recordedAtEpochMillis = fakeWallClockMillis))
        fakeWallClockMillis += TEN_SECONDS_MILLIS
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 136, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition { viewModel.uiState.value.liveHeartRate.bpm == 136 }

        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession[sessionId]?.size == 2
        }

        // Reopen the completed workout: live badge resets until fresh watch samples arrive,
        // while prior HR samples remain preserved for re-finish.
        viewModel.reopenCompletedWorkout(sessionId)
        awaitCondition {
            viewModel.uiState.value.activeSession?.sessionId == sessionId &&
                heartRateSource.startedSessionIds.size == 2
        }
        assertEquals(LiveHeartRateStatus.DISCONNECTED, viewModel.uiState.value.liveHeartRate.status)

        fakeWallClockMillis += TWENTY_SECONDS_MILLIS
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 148, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition { viewModel.uiState.value.liveHeartRate.bpm == 148 }

        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession[sessionId]?.size == 3
        }
        assertEquals(
            listOf(124, 136, 148),
            gateway.writtenHeartRateSamplesBySession[sessionId]?.map(LiveHeartRateSample::bpm),
        )
    }

    /**
     * Verifies discarding a reopened workout cleans up Health Connect exercise + HR records,
     * cleans up orphaned HR records even when `WRITE_EXERCISE` failed (`healthConnectSessionId == null`),
     * and never calls Health Connect delete on brand-new never-completed sessions.
     */
    @Test
    fun strengthViewModel_reopenAndDiscard_cleansUpHeartRateAndSkipsFreshSessions() {
        val heartRateSource = FakeStrengthHeartRateSource()
        val gateway = RecordingStrengthGateway()
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = gateway,
        )
        val viewModel = createViewModel(repository, heartRateSource, gateway)
        awaitCondition { viewModel.uiState.value.templates.isNotEmpty() }

        // 1. Fresh never-completed session with live HR discarded -> zero Health Connect deletes.
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition {
            viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.size == 1
        }
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 128, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition { viewModel.uiState.value.liveHeartRate.bpm == 128 }
        viewModel.discardActiveWorkout()
        awaitCondition { viewModel.uiState.value.activeSession == null }
        assertTrue(gateway.deletedSessionIds.isEmpty())
        assertTrue(gateway.deletedHeartRateSessionIds.isEmpty())

        // 2. Completed session with WRITE_EXERCISE succeeded -> reopen -> discard calls deleteStrengthSession.
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition {
            viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.size == 2
        }
        val syncedSessionId = viewModel.uiState.value.activeSession!!.sessionId
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 132, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition { viewModel.uiState.value.liveHeartRate.bpm == 132 }
        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession.containsKey(syncedSessionId)
        }
        viewModel.reopenCompletedWorkout(syncedSessionId)
        awaitCondition {
            viewModel.uiState.value.activeSession?.sessionId == syncedSessionId &&
                heartRateSource.startedSessionIds.size == 3
        }
        viewModel.discardActiveWorkout()
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                syncedSessionId in gateway.deletedSessionIds
        }
        assertEquals(listOf(syncedSessionId), gateway.deletedSessionIds)

        // 3. Completed session where WRITE_EXERCISE returned null (ungranted) while HR was written ->
        // reopen -> discard still invokes HR-only cleanup without calling deleteStrengthSession.
        gateway.failExerciseWrite = true
        viewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT)
        awaitCondition {
            viewModel.uiState.value.activeSession != null && heartRateSource.startedSessionIds.size == 4
        }
        val hrOnlySessionId = viewModel.uiState.value.activeSession!!.sessionId
        fakeWallClockMillis += TEN_SECONDS_MILLIS
        heartRateSource.emitSample(LiveHeartRateSample(bpm = 140, recordedAtEpochMillis = fakeWallClockMillis))
        awaitCondition { viewModel.uiState.value.liveHeartRate.bpm == 140 }
        viewModel.completeWorkout(updateMasterTemplate = false)
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                gateway.writtenHeartRateSamplesBySession.containsKey(hrOnlySessionId)
        }
        viewModel.reopenCompletedWorkout(hrOnlySessionId)
        awaitCondition {
            viewModel.uiState.value.activeSession?.sessionId == hrOnlySessionId &&
                heartRateSource.startedSessionIds.size == 5
        }
        viewModel.discardActiveWorkout()
        awaitCondition {
            viewModel.uiState.value.activeSession == null &&
                hrOnlySessionId in gateway.deletedHeartRateSessionIds
        }
        assertFalse(hrOnlySessionId in gateway.deletedSessionIds)
    }

    /**
     * Verifies [AndroidHealthConnectStrengthGateway.deleteStrengthSession] deletes both
     * `ExerciseSessionRecord` (`clientRecordId`) and `HeartRateRecord` (`"$clientRecordId:hr"`)
     * in independent `try/catch` blocks so missing permission for one never skips the other.
     */
    @Test
    fun healthConnectGateway_deleteStrengthSession_independentlyDeletesExerciseAndHeartRate() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = FakeHealthConnectClient(appPackageName = context.packageName)
        val gateway = AndroidHealthConnectStrengthGateway(
            context = context,
            zoneId = ZoneOffset.UTC,
            clientProvider = { client },
        )

        // Case A: Both records exist and both permissions granted -> both deleted.
        gateway.writeCompletedStrengthSession(
            clientRecordId = "sess-delete-both",
            title = "Upper",
            startTimeEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
            endTimeEpochMillis = INITIAL_WALL_CLOCK_MILLIS + TWENTY_SECONDS_MILLIS,
            notes = "Done",
        )
        gateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-delete-both",
            samples = listOf(LiveHeartRateSample(bpm = 130, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS)),
        )
        assertEquals(1, client.exerciseRecords.size)
        assertEquals(1, client.heartRateRecords.size)
        gateway.deleteStrengthSession("sess-delete-both")
        assertTrue(client.exerciseRecords.isEmpty())
        assertTrue(client.heartRateRecords.isEmpty())

        // Case B: ExerciseSessionRecord delete throws SecurityException -> HeartRateRecord still deleted.
        gateway.writeCompletedStrengthSession(
            clientRecordId = "sess-exercise-fail",
            title = "Upper",
            startTimeEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
            endTimeEpochMillis = INITIAL_WALL_CLOCK_MILLIS + TWENTY_SECONDS_MILLIS,
            notes = "Done",
        )
        gateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-exercise-fail",
            samples = listOf(LiveHeartRateSample(bpm = 134, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS)),
        )
        client.throwOnDeleteExercise = true
        gateway.deleteStrengthSession("sess-exercise-fail")
        assertEquals(1, client.exerciseRecords.size)
        assertTrue(client.heartRateRecords.isEmpty())

        // Case C: HeartRateRecord delete throws SecurityException -> ExerciseSessionRecord still deleted.
        client.throwOnDeleteExercise = false
        client.throwOnDeleteHeartRate = true
        gateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-exercise-fail",
            samples = listOf(LiveHeartRateSample(bpm = 134, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS)),
        )
        gateway.deleteStrengthSession("sess-exercise-fail")
        assertTrue(client.exerciseRecords.isEmpty())
        assertEquals(1, client.heartRateRecords.size)
    }

    /**
     * Verifies [AndroidHealthConnectStrengthGateway.writeStrengthHeartRateSamples] reads and
     * merges any existing app-origin `HeartRateRecord` across ViewModel recreation, ignores
     * third-party records, deduplicates by timestamp, and degrades gracefully if `READ_HEART_RATE`
     * is ungranted.
     */
    @Test
    fun healthConnectGateway_writeStrengthHeartRateSamples_mergesExistingRecordAcrossRecreation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = FakeHealthConnectClient(appPackageName = context.packageName)
        val firstGateway = AndroidHealthConnectStrengthGateway(
            context = context,
            zoneId = ZoneOffset.UTC,
            clientProvider = { client },
        )

        val sessionStart = INITIAL_WALL_CLOCK_MILLIS
        firstGateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-reopen-merge",
            samples = listOf(
                LiveHeartRateSample(bpm = 118, recordedAtEpochMillis = sessionStart + 1_000L),
                LiveHeartRateSample(bpm = 126, recordedAtEpochMillis = sessionStart + 10_000L),
            ),
            sessionStartEpochMillis = sessionStart,
        )
        // Third-party record in the same time window must never be merged into our session HR.
        client.insertForeignRecord(
            originPackage = "com.fitbit.FitbitMobile",
            record = HeartRateRecord(
                startTime = Instant.ofEpochMilli(sessionStart),
                startZoneOffset = ZoneOffset.UTC,
                endTime = Instant.ofEpochMilli(sessionStart + 15_000L),
                endZoneOffset = ZoneOffset.UTC,
                samples = listOf(
                    HeartRateRecord.Sample(
                        time = Instant.ofEpochMilli(sessionStart + 5_000L),
                        beatsPerMinute = 199L,
                    ),
                ),
                metadata = Metadata.activelyRecorded(
                    device = Device(type = Device.TYPE_WATCH),
                    clientRecordId = "sess-reopen-merge:hr",
                    clientRecordVersion = 1L,
                ),
            ),
        )
        val initialVersion = client.recordsForOrigin(context.packageName)
            .single()
            .metadata.clientRecordVersion

        // Recreate gateway (simulating process/ViewModel recreation) and write post-reopen samples.
        val recreatedGateway = AndroidHealthConnectStrengthGateway(
            context = context,
            zoneId = ZoneOffset.UTC,
            clientProvider = { client },
        )
        recreatedGateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-reopen-merge",
            samples = listOf(
                LiveHeartRateSample(bpm = 128, recordedAtEpochMillis = sessionStart + 10_000L),
                LiveHeartRateSample(bpm = 144, recordedAtEpochMillis = sessionStart + 30_000L),
            ),
            sessionStartEpochMillis = sessionStart,
        )

        val appRecord = client.recordsForOrigin(context.packageName).single()
        assertEquals(listOf(118L, 128L, 144L), appRecord.samples.map { it.beatsPerMinute })
        assertTrue(appRecord.metadata.clientRecordVersion > initialVersion)

        // Missing READ_HEART_RATE permission must still write incoming samples gracefully.
        client.throwOnReadHeartRate = true
        recreatedGateway.writeStrengthHeartRateSamples(
            clientRecordId = "sess-no-read-perm",
            samples = listOf(LiveHeartRateSample(bpm = 135, recordedAtEpochMillis = sessionStart + 2_000L)),
            sessionStartEpochMillis = sessionStart,
        )
        val noReadRecord = client.heartRateRecords
            .single { it.metadata.clientRecordId == "sess-no-read-perm:hr" }
        assertEquals(listOf(135L), noReadRecord.samples.map { it.beatsPerMinute })
    }

    /**
     * Verifies [AndroidHealthConnectStrengthGateway.buildStrengthHeartRateRecord] produces a valid
     * watch-sourced `HeartRateRecord` scoped to the strength session window.
     */
    @Test
    fun healthConnectGateway_buildsValidStrengthHeartRateRecord() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val gateway = AndroidHealthConnectStrengthGateway(context)
        val samples = listOf(
            LiveHeartRateSample(bpm = 128, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS + 10_000L),
            LiveHeartRateSample(bpm = 114, recordedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS),
        )
        val record = gateway.buildStrengthHeartRateRecord(clientRecordId = "sess-42", samples = samples)
        assertNotNull(record)
        assertEquals(2, record!!.samples.size)
        assertEquals(114L, record.samples.first().beatsPerMinute)
        assertEquals(128L, record.samples.last().beatsPerMinute)
        assertEquals("sess-42:hr", record.metadata.clientRecordId)
    }

    /**
     * Verifies `ElapsedTimeBadge`, `LiveHeartRateBadge` (`"♥ 132"`), `CollapsedFocusChip`
     * (`"🎯 Express 30m"`), workout title, `"✨ Tailor"`, and `"Finish"` render at `1.3x` font
     * scale on a `411dp` Pixel viewport with non-overlapping bounds, `>= 64.dp` focus chip width,
     * zero text clipping/ellipsization, and `>= 48.dp` interactive touch heights.
     */
    @Test
    fun activeStrengthTopBar_rendersLiveHeartRateBadgeCleanlyAt130FontScale() {
        mountTopBarWithLiveHrAndCollapsedFocus(fontScale = FONT_SCALE_130, darkTheme = true)
        assertTopBarLiveHrAndFocusChipIntegrity()
    }

    /**
     * Verifies `ElapsedTimeBadge`, `LiveHeartRateBadge`, and `CollapsedFocusChip` also adapt
     * cleanly at `1.0x` font scale when both Watch HR and the collapsed focus pill are active.
     */
    @Test
    fun activeStrengthTopBar_rendersLiveHeartRateAndFocusChipWithoutCrushingAt100FontScale() {
        mountTopBarWithLiveHrAndCollapsedFocus(fontScale = FONT_SCALE_100, darkTheme = false)
        assertTopBarLiveHrAndFocusChipIntegrity()
    }

    /**
     * Mounts [ActiveStrengthScreen] on a `411dp x 891dp` viewport with `LiveHeartRateStatus.LIVE`
     * (`132` BPM) and Set 1 completed (`showCollapsedFocusBadge = true`).
     *
     * @param fontScale Accessibility font scale applied via [LocalDensity].
     * @param darkTheme Whether dark theme tokens are active.
     */
    private fun mountTopBarWithLiveHrAndCollapsedFocus(
        fontScale: Float,
        darkTheme: Boolean,
    ) {
        val session = buildSampleSession()
        val viewState = StrengthHubViewState(
            activeSession = session,
            liveHeartRate = LiveStrengthHeartRateState(
                bpm = 132,
                lastUpdatedEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
                status = LiveHeartRateStatus.LIVE,
            ),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
            ) {
                FitTheme(darkTheme = darkTheme) {
                    Box(modifier = Modifier.size(width = PIXEL_WIDTH_DP.dp, height = PIXEL_HEIGHT_DP.dp)) {
                        ActiveStrengthScreen(
                            session = session,
                            viewState = viewState,
                            callbacks = StrengthLoggerCallbacks(),
                            onBack = {},
                        )
                    }
                }
            }
        }
    }

    /**
     * Asserts title, elapsed badge, Live HR pill, collapsed focus chip, and action buttons render
     * without overlap, text clipping, or sub-`48.dp` touch targets.
     */
    private fun assertTopBarLiveHrAndFocusChipIntegrity() {
        composeRule.onNodeWithText("Heavy Benchpress Based").assertIsDisplayed()
        composeRule.onNodeWithTag("active_elapsed_time_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("active_live_heart_rate_badge").assertIsDisplayed()
        composeRule.onNodeWithText("♥ 132").assertIsDisplayed()
        composeRule.onNodeWithTag("active_collapsed_focus_chip").assertIsDisplayed()
        composeRule.onNodeWithText("🎯 Express 30m").assertIsDisplayed()

        val boundsByLabel = linkedMapOf(
            "back" to composeRule.onNodeWithTag("active_workout_back_button").getUnclippedBoundsInRoot(),
            "elapsed" to composeRule.onNodeWithTag("active_elapsed_time_badge").getUnclippedBoundsInRoot(),
            "hr" to composeRule.onNodeWithTag("active_live_heart_rate_badge").getUnclippedBoundsInRoot(),
            "focusChip" to composeRule.onNodeWithTag("active_collapsed_focus_chip").getUnclippedBoundsInRoot(),
            "tailor" to composeRule.onNodeWithTag("active_tailor_button").getUnclippedBoundsInRoot(),
            "finish" to composeRule.onNodeWithTag("top_finish_workout_button").getUnclippedBoundsInRoot(),
        )
        assertBoundsDoNotOverlap(boundsByLabel)

        val focusChipBounds = boundsByLabel.getValue("focusChip")
        val focusChipWidth = focusChipBounds.right - focusChipBounds.left
        assertTrue("Expected CollapsedFocusChip width >= 64.dp, got $focusChipWidth", focusChipWidth >= MIN_FOCUS_CHIP_WIDTH_DP.dp)
        assertTextNotClippedOrEllipsized(composeRule.onNodeWithText("Heavy Benchpress Based").fetchSemanticsNode())
        assertTextNotClippedOrEllipsized(composeRule.onNodeWithText("🎯 Express 30m", useUnmergedTree = true).fetchSemanticsNode())

        val backBounds = boundsByLabel.getValue("back")
        val tailorBounds = boundsByLabel.getValue("tailor")
        val finishBounds = boundsByLabel.getValue("finish")
        assertTrue("Expected Tailor strictly left of Finish button", tailorBounds.right <= finishBounds.left + 1.dp)
        assertTrue("Expected >= 48.dp Back touch height", (backBounds.bottom - backBounds.top) >= MIN_TOUCH_TARGET_DP.dp)
        assertTrue("Expected >= 48.dp Tailor touch height", (tailorBounds.bottom - tailorBounds.top) >= MIN_TOUCH_TARGET_DP.dp)
        assertTrue("Expected >= 48.dp Finish touch height", (finishBounds.bottom - finishBounds.top) >= MIN_TOUCH_TARGET_DP.dp)
    }

    /**
     * Verifies every pair of top-bar element bounds in [boundsByLabel] has zero 2D overlap.
     *
     * @param boundsByLabel Ordered map of semantic element labels to root [DpRect] bounds.
     */
    private fun assertBoundsDoNotOverlap(boundsByLabel: Map<String, DpRect>) {
        val entries = boundsByLabel.entries.toList()
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val first = entries[i]
                val second = entries[j]
                val overlapX = minOf(first.value.right, second.value.right) - maxOf(first.value.left, second.value.left)
                val overlapY = minOf(first.value.bottom, second.value.bottom) - maxOf(first.value.top, second.value.top)
                assertFalse(
                    "Unexpected overlap between '${first.key}' (${first.value}) and '${second.key}' (${second.value})",
                    overlapX > OVERLAP_EPSILON_DP.dp && overlapY > OVERLAP_EPSILON_DP.dp,
                )
            }
        }
    }

    /**
     * Verifies [node] text renders without ellipsization or horizontal glyph clipping.
     *
     * @param node Target text [SemanticsNode] inspected via `GetTextLayoutResult`.
     */
    private fun assertTextNotClippedOrEllipsized(node: SemanticsNode) {
        val layoutResults = mutableListOf<TextLayoutResult>()
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue("Expected GetTextLayoutResult action on text node", action?.action?.invoke(layoutResults) == true)
        assertTrue("Expected non-empty TextLayoutResult", layoutResults.isNotEmpty())
        layoutResults.forEach { result ->
            assertFalse("Expected zero ellipsized lines", (0 until result.lineCount).any(result::isLineEllipsized))
            val lineClipped = (0 until result.lineCount).any { line ->
                val renderedLineWidth = result.getLineRight(line) - result.getLineLeft(line)
                renderedLineWidth - result.size.width > TEXT_CLIP_EPSILON_PX
            }
            assertFalse("Expected zero clipped line glyphs", lineClipped)
        }
    }

    /**
     * Verifies `LiveHeartRateBadge` stays hidden when the watch companion is `DISCONNECTED`.
     */
    @Test
    fun activeStrengthTopBar_hidesHeartRateBadgeWhenDisconnected() {
        val session = buildSampleSession()
        val viewState = StrengthHubViewState(
            activeSession = session,
            liveHeartRate = LiveStrengthHeartRateState(status = LiveHeartRateStatus.DISCONNECTED),
        )
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                ActiveStrengthScreen(
                    session = session,
                    viewState = viewState,
                    callbacks = StrengthLoggerCallbacks(),
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("active_live_heart_rate_badge").assertDoesNotExist()
        assertFalse(viewState.liveHeartRate.shouldShowBadge)
    }

    /**
     * Builds a realistic [ActiveWorkoutSession] with Set 1 completed so both `LiveHeartRateBadge`
     * and `CollapsedFocusChip` render simultaneously in the sticky top bar.
     */
    private fun buildSampleSession(): ActiveWorkoutSession = ActiveWorkoutSession(
        sessionId = "live-hr-ui-test",
        sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
        title = "Heavy Benchpress Based",
        isTimedCircuit = false,
        workSeconds = 0,
        transitionSeconds = 0,
        restSeconds = 120,
        startedAtEpochMillis = INITIAL_WALL_CLOCK_MILLIS,
        hasStructuralChanges = false,
        notes = "",
        sessionFocusBadge = "Express 30m",
        exerciseGroups = listOf(
            ActiveExerciseGroup(
                exerciseOrder = 0,
                exerciseId = "barbell_bench_press",
                exerciseName = "Barbell Bench Press",
                movementPattern = MovementPattern.HORIZONTAL_PUSH,
                ghostLastPerformance = "Last: 185 lb × 5 @ RIR 2",
                sets = listOf(
                    LoggedStrengthSet(
                        setId = 1L,
                        setNumber = 1,
                        setType = SetType.TOP,
                        weightLbs = 185.0,
                        repsOrSeconds = 5,
                        isTimedSet = false,
                        rir = 2,
                        isCompleted = true,
                        estimatedOneRepMaxLbs = 215.8,
                    ),
                ),
                showEarlyRirZeroHint = false,
            ),
        ),
    )

    /**
     * Creates a [StrengthViewModel] scoped to [viewModelStore] for clean test teardown.
     *
     * @param repository In-memory Room [OfflineFirstStrengthRepository].
     * @param heartRateSource Test [StrengthHeartRateSource] double.
     * @param gateway Recording [HealthConnectStrengthGateway] double.
     */
    private fun createViewModel(
        repository: OfflineFirstStrengthRepository,
        heartRateSource: StrengthHeartRateSource,
        gateway: HealthConnectStrengthGateway,
    ): StrengthViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StrengthViewModel(
                repository = repository,
                tickDelayMillis = MANUAL_TICK_DISABLED,
                clockMillis = { fakeWallClockMillis },
                heartRateSource = heartRateSource,
                healthConnectStrengthGateway = gateway,
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)[StrengthViewModel::class.java]
    }

    /**
     * Drains Robolectric main-looper work synchronously.
     */
    private fun drainMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Awaits [predicate] while pumping the Robolectric main looper within a bounded timeout.
     *
     * @param predicate Expected state condition.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_NANOS
        while (!predicate() && System.nanoTime() < deadlineNanos) {
            drainMainLooper()
            Thread.sleep(POLL_SLEEP_MILLIS)
        }
        assertTrue("Timed out awaiting expected strength HR state", predicate())
    }

    /**
     * In-memory [StrengthHeartRateSource] test double recording lease calls and emitting samples.
     */
    private class FakeStrengthHeartRateSource : StrengthHeartRateSource {
        private val flow = MutableSharedFlow<LiveHeartRateSample>(extraBufferCapacity = 16)

        /** Session IDs for which `startStrengthSessionLease` was invoked. */
        val startedSessionIds: MutableList<String> = mutableListOf()

        /** Session IDs for which `stopStrengthSessionLease` was invoked. */
        val stoppedSessionIds: MutableList<String> = mutableListOf()

        override val samplesFlow: Flow<LiveHeartRateSample> = flow.asSharedFlow()

        override suspend fun startStrengthSessionLease(sessionId: String) {
            startedSessionIds.add(sessionId)
        }

        override suspend fun renewStrengthSessionLease(sessionId: String) = Unit

        override suspend fun stopStrengthSessionLease(sessionId: String) {
            stoppedSessionIds.add(sessionId)
        }

        /**
         * Emits [sample] to active collectors.
         *
         * @param sample Synthetic watch [LiveHeartRateSample].
         */
        fun emitSample(sample: LiveHeartRateSample) {
            flow.tryEmit(sample)
        }
    }

    /**
     * Recording [HealthConnectStrengthGateway] capturing written strength HR sample batches and deletes.
     */
    private class RecordingStrengthGateway : HealthConnectStrengthGateway {
        /** When `true`, [writeCompletedStrengthSession] returns `null` to simulate missing `WRITE_EXERCISE`. */
        var failExerciseWrite: Boolean = false

        /** Map of `sessionId` to recorded watch HR samples written on workout completion. */
        val writtenHeartRateSamplesBySession: MutableMap<String, List<LiveHeartRateSample>> = mutableMapOf()

        /** Session IDs passed to [deleteStrengthSession]. */
        val deletedSessionIds: MutableList<String> = mutableListOf()

        /** Session IDs passed to [deleteStrengthHeartRateSamples]. */
        val deletedHeartRateSessionIds: MutableList<String> = mutableListOf()

        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String? = if (failExerciseWrite) null else "hc-$clientRecordId"

        override suspend fun deleteStrengthSession(clientRecordId: String) {
            deletedSessionIds.add(clientRecordId)
        }

        override suspend fun deleteStrengthHeartRateSamples(clientRecordId: String) {
            deletedHeartRateSessionIds.add(clientRecordId)
        }

        override suspend fun writeStrengthHeartRateSamples(
            clientRecordId: String,
            samples: List<LiveHeartRateSample>,
        ) {
            writtenHeartRateSamplesBySession[clientRecordId] = samples
        }
    }

    /**
     * In-memory [HealthConnectClient] fake implementing upsert, client-ID delete, and time-range read
     * semantics for testing [AndroidHealthConnectStrengthGateway] without platform IPC.
     *
     * @property appPackageName Calling app package name stamped on inserted records.
     */
    private class FakeHealthConnectClient(
        private val appPackageName: String,
    ) : HealthConnectClient {
        val exerciseRecords: MutableList<ExerciseSessionRecord> = mutableListOf()
        val heartRateRecords: MutableList<HeartRateRecord> = mutableListOf()
        private val originByRecord: IdentityHashMap<Record, DataOrigin> = IdentityHashMap()
        var throwOnDeleteExercise: Boolean = false
        var throwOnDeleteHeartRate: Boolean = false
        var throwOnReadHeartRate: Boolean = false

        override val permissionController: PermissionController
            get() = throw UnsupportedOperationException("Not used in gateway unit tests")

        fun insertForeignRecord(
            originPackage: String,
            record: HeartRateRecord,
        ) {
            originByRecord[record] = DataOrigin(originPackage)
            heartRateRecords.add(record)
        }

        fun recordsForOrigin(packageName: String): List<HeartRateRecord> =
            heartRateRecords.filter { originByRecord[it]?.packageName == packageName }

        override suspend fun insertRecords(records: List<Record>): InsertRecordsResponse {
            val ids = mutableListOf<String>()
            val origin = DataOrigin(appPackageName)
            records.forEach { record ->
                originByRecord[record] = origin
                when (record) {
                    is ExerciseSessionRecord -> {
                        upsertByClientId(exerciseRecords, record, origin, record.metadata.clientRecordId)
                        ids.add("hc-${record.metadata.clientRecordId}")
                    }
                    is HeartRateRecord -> {
                        upsertByClientId(heartRateRecords, record, origin, record.metadata.clientRecordId)
                        ids.add("hc-${record.metadata.clientRecordId}")
                    }
                }
            }
            return InsertRecordsResponse(ids)
        }

        override suspend fun deleteRecords(
            recordType: KClass<out Record>,
            recordIdsList: List<String>,
            clientRecordIdsList: List<String>,
        ) {
            when (recordType) {
                ExerciseSessionRecord::class -> {
                    if (throwOnDeleteExercise) throw SecurityException("Missing WRITE_EXERCISE")
                    exerciseRecords.removeAll { it.metadata.clientRecordId in clientRecordIdsList }
                }
                HeartRateRecord::class -> {
                    if (throwOnDeleteHeartRate) throw SecurityException("Missing WRITE_HEART_RATE")
                    heartRateRecords.removeAll { it.metadata.clientRecordId in clientRecordIdsList }
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T : Record> readRecords(request: ReadRecordsRequest<T>): ReadRecordsResponse<T> {
            if (request.recordType == HeartRateRecord::class) {
                if (throwOnReadHeartRate) throw SecurityException("Missing READ_HEART_RATE")
                val filterStart = request.timeRangeFilter.startTime
                val filterEnd = request.timeRangeFilter.endTime
                val origins = request.dataOriginFilter
                val matched = heartRateRecords.filter { record ->
                    val recordOrigin = originByRecord[record]
                    val originMatch = origins.isEmpty() || recordOrigin in origins
                    val startMatch = filterStart == null || !record.endTime.isBefore(filterStart)
                    val endMatch = filterEnd == null || !record.startTime.isAfter(filterEnd)
                    originMatch && startMatch && endMatch
                }
                return ReadRecordsResponse(matched as List<T>, pageToken = null)
            }
            return ReadRecordsResponse(emptyList(), pageToken = null)
        }

        private fun <T : Record> upsertByClientId(
            list: MutableList<T>,
            record: T,
            origin: DataOrigin,
            clientId: String?,
        ) {
            if (clientId != null) {
                list.removeAll { existing ->
                    existing.metadata.clientRecordId == clientId && originByRecord[existing] == origin
                }
            }
            list.add(record)
        }

        override suspend fun updateRecords(records: List<Record>) = Unit
        override suspend fun deleteRecords(recordType: KClass<out Record>, timeRangeFilter: TimeRangeFilter) = Unit
        override suspend fun <T : Record> readRecord(recordType: KClass<T>, recordId: String): ReadRecordResponse<T> =
            throw UnsupportedOperationException()
        override suspend fun aggregate(request: AggregateRequest): AggregationResult =
            throw UnsupportedOperationException()
        override suspend fun aggregateGroupByDuration(
            request: AggregateGroupByDurationRequest,
        ): List<AggregationResultGroupedByDuration> = emptyList()
        override suspend fun aggregateGroupByPeriod(
            request: AggregateGroupByPeriodRequest,
        ): List<AggregationResultGroupedByPeriod> = emptyList()
        override suspend fun getChangesToken(request: ChangesTokenRequest): String = ""
        override suspend fun getChanges(changesToken: String): ChangesResponse =
            throw UnsupportedOperationException()
    }

    companion object {
        private const val INITIAL_WALL_CLOCK_MILLIS: Long = 1_760_000_000_000L
        private const val TEN_SECONDS_MILLIS: Long = 10_000L
        private const val TWENTY_SECONDS_MILLIS: Long = 20_000L
        private const val MANUAL_TICK_DISABLED: Long = 0L
        private const val FONT_SCALE_100: Float = 1.0f
        private const val FONT_SCALE_130: Float = 1.3f
        private const val PIXEL_WIDTH_DP: Int = 411
        private const val PIXEL_HEIGHT_DP: Int = 891
        private const val MIN_FOCUS_CHIP_WIDTH_DP: Float = 64f
        private const val MIN_TOUCH_TARGET_DP: Float = 47.9f
        private const val OVERLAP_EPSILON_DP: Float = 1f
        private const val TEXT_CLIP_EPSILON_PX: Float = 2f
        private const val AWAIT_TIMEOUT_NANOS: Long = 5_000_000_000L
        private const val POLL_SLEEP_MILLIS: Long = 10L
        private const val TEARDOWN_SETTLE_MILLIS: Long = 50L
    }
}
