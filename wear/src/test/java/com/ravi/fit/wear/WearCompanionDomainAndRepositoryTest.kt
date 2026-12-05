package com.ravi.fit.wear

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.wear.comms.WearPhoneActionSender
import com.ravi.fit.wear.data.WearCompanionRepository
import com.ravi.fit.wear.domain.StrengthCalorieEstimator
import com.ravi.fit.wear.haptics.WearHapticCueEmitter
import com.ravi.fit.wear.model.PhoneCompanionSnapshot
import com.ravi.fit.wear.model.WatchTimerAction
import com.ravi.fit.wear.model.WearCompanionCodec
import com.ravi.fit.wear.model.WearCompanionState
import com.ravi.fit.wear.tile.StrengthCompanionTileService
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests verifying calorie/time estimation, [WearCompanionRepository] countdown/haptics/sync,
 * [StrengthCompanionTileService] layout & click handling, and Zero Audio Focus compliance across `:wear`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WearCompanionDomainAndRepositoryTest {

    /** Verifies calorie estimation scales with HR/duration when active and returns `0.0` when idle. */
    @Test
    fun calorieEstimator_calculatesActiveHrAndMetFallbackAndFormatsTimes() {
        assertEquals(0.0, StrengthCalorieEstimator.estimateDeltaKcal(false, 130, 60L), 0.001)
        val hrKcal = StrengthCalorieEstimator.estimateDeltaKcal(true, 140, 60L)
        assertTrue("Expected positive HR-based kcal/min, got $hrKcal", hrKcal in 5.0..18.0)

        val fallbackKcal = StrengthCalorieEstimator.estimateDeltaKcal(true, null, 60L)
        assertTrue("Expected positive MET fallback kcal/min, got $fallbackKcal", fallbackKcal in 3.0..10.0)

        assertEquals("00:00", StrengthCalorieEstimator.formatElapsedTime(0L))
        assertEquals("18:45", StrengthCalorieEstimator.formatElapsedTime(1125L))
        assertEquals("1:04:10", StrengthCalorieEstimator.formatElapsedTime(3850L))
        assertEquals("1:30", StrengthCalorieEstimator.formatCountdown(90))
        assertEquals("0:05", StrengthCalorieEstimator.formatCountdown(5))
    }

    /**
     * Verifies phone snapshot reconciliation, elapsed/calorie accumulation, haptic completion buzz,
     * deduplicated phone buzz, and `+15s`/`Skip` action forwarding.
     */
    @Test
    fun repository_reconcilesPhoneSnapshotAccumulatesCaloriesAndDeduplicatesBuzzes() {
        var nowMillis = START_EPOCH_MILLIS
        var buzzCount = 0
        val sentActions = mutableListOf<Pair<WatchTimerAction, Int>>()
        var tileRefreshCount = 0

        val repo = WearCompanionRepository(
            hapticEmitter = WearHapticCueEmitter { buzzCount += 1 },
            phoneActionSender = object : WearPhoneActionSender {
                override fun sendTimerAction(action: WatchTimerAction, seconds: Int) {
                    sentActions.add(action to seconds)
                }
            },
            requestTileRefresh = { tileRefreshCount += 1 },
            clockMillis = { nowMillis },
        )

        repo.updateHeartRate(heartRateBpm = 134, hasPermission = true)
        repo.applyPhoneSnapshot(
            PhoneCompanionSnapshot(
                isWorkoutActive = true,
                workoutTitle = "Heavy Squat",
                startedAtEpochMillis = START_EPOCH_MILLIS - 600_000L,
                isTimerRunning = true,
                timerLabel = "Rest Timer",
                timerRemainingSeconds = 10,
                timerTotalSeconds = 90,
                updatedAtEpochMillis = START_EPOCH_MILLIS - 2_000L,
            ),
        )
        val initial = repo.state.value
        assertTrue(initial.isWorkoutActive)
        assertTrue(initial.isTimerRunning)
        assertEquals(8, initial.timerRemainingSeconds)
        assertEquals(600L, initial.elapsedSeconds)
        assertEquals(1, tileRefreshCount)

        // Extend by +15s and verify phone forwarding.
        repo.addTimerSeconds(15)
        assertEquals(23, repo.state.value.timerRemainingSeconds)
        assertEquals(listOf(WatchTimerAction.ADD_15S to 15), sentActions)

        // Advance clock past countdown end -> local wrist buzz fires once and calories accumulate.
        nowMillis += 24_000L
        repo.recomputeFromClock()
        assertFalse(repo.state.value.isTimerRunning)
        assertEquals(624L, repo.state.value.elapsedSeconds)
        assertTrue("Expected positive calories after 24s active", repo.state.value.caloriesKcal > 0)
        assertEquals(1, buzzCount)

        // Concurrent phone buzz inside 3s dedup window must not double-buzz.
        nowMillis += 1_000L
        repo.handlePhoneTimerBuzz()
        assertEquals(1, buzzCount)

        // Skip forwards cleanly when phone-synced.
        repo.startRestTimer(60)
        repo.skipTimer()
        assertFalse(repo.state.value.isTimerRunning)
        assertEquals(WatchTimerAction.SKIP, sentActions.last().first)
    }

    /** Verifies [StrengthCompanionTileService] builds both main-metrics and active-timer tiles and handles clicks. */
    @Test
    fun tileService_buildsMetricsAndActiveTimerTilesAndHandlesClicks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(StrengthCompanionTileService::class.java).create()
        val service = controller.get()

        val idleTile = service.buildTileSnapshot(
            state = WearCompanionState(
                isWorkoutActive = true,
                workoutTitle = "Heavy Benchpress",
                heartRateBpm = 128,
                caloriesKcal = 92,
                elapsedSeconds = 845L,
                isTimerRunning = false,
            ),
            packageName = context.packageName,
        )
        assertEquals(1, idleTile.tileTimeline?.timelineEntries?.size)
        assertEquals(15_000L, idleTile.freshnessIntervalMillis)

        val activeTile = service.buildTileSnapshot(
            state = WearCompanionState(
                isWorkoutActive = true,
                heartRateBpm = 136,
                isTimerRunning = true,
                timerLabel = "Rest Timer",
                timerRemainingSeconds = 45,
                timerTotalSeconds = 90,
                timerEndEpochMillis = START_EPOCH_MILLIS + 45_000L,
            ),
            packageName = context.packageName,
            nowMillis = START_EPOCH_MILLIS,
        )
        assertEquals(2, activeTile.tileTimeline?.timelineEntries?.size)
        val firstEntry = activeTile.tileTimeline?.timelineEntries?.get(0)
        val secondEntry = activeTile.tileTimeline?.timelineEntries?.get(1)
        assertEquals(START_EPOCH_MILLIS + 45_000L, firstEntry?.validity?.endMillis)
        assertEquals(START_EPOCH_MILLIS + 45_000L, secondEntry?.validity?.startMillis)
        assertEquals(15_000L, activeTile.freshnessIntervalMillis)

        val repo = WearCompanionRepository(hapticEmitter = WearHapticCueEmitter {})
        service.handleTileClick(repo, StrengthCompanionTileService.ACTION_START_90S)
        assertTrue(repo.state.value.isTimerRunning)
        assertEquals(90, repo.state.value.timerRemainingSeconds)

        service.handleTileClick(repo, StrengthCompanionTileService.ACTION_ADD_15S)
        assertEquals(105, repo.state.value.timerRemainingSeconds)

        service.handleTileClick(repo, StrengthCompanionTileService.ACTION_SKIP_TIMER)
        assertFalse(repo.state.value.isTimerRunning)
    }

    /**
     * Verifies the process-scoped deadline coroutine fires the wrist buzz when a standalone/Tile
     * timer hits `0:00`, while long-expired timers clear silently without a phantom late buzz.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun repository_deadlineCoroutineFiresAmbientBuzzAndStaleTimersClearSilently() = runTest {
        var ambientBuzzCount = 0
        val ambientRepo = WearCompanionRepository(
            hapticEmitter = WearHapticCueEmitter { ambientBuzzCount += 1 },
            clockMillis = { START_EPOCH_MILLIS + testScheduler.currentTime },
            coroutineScope = this,
        )

        ambientRepo.startRestTimer(60)
        assertTrue(ambientRepo.state.value.isTimerRunning)
        advanceTimeBy(60_000L)
        runCurrent()

        assertEquals(1, ambientBuzzCount)
        assertFalse(ambientRepo.state.value.isTimerRunning)
        assertEquals(0L, ambientRepo.state.value.timerEndEpochMillis)

        // Long-expired timer (> 5s past deadline) must clear silently without a late phantom buzz.
        var staleNowMillis = START_EPOCH_MILLIS
        var staleBuzzCount = 0
        val staleRepo = WearCompanionRepository(
            hapticEmitter = WearHapticCueEmitter { staleBuzzCount += 1 },
            clockMillis = { staleNowMillis },
        )
        staleRepo.startRestTimer(60)
        staleNowMillis += 180_000L
        val snapshot = staleRepo.currentSnapshot()
        assertFalse(snapshot.isTimerRunning)
        assertEquals(0L, snapshot.timerEndEpochMillis)
        assertEquals(0, staleBuzzCount)
    }

    /**
     * Verifies `handlePhoneTimerBuzz(isTimerStillRunning = true)` does not wipe out a follow-on
     * circuit phase countdown even when `TIMER_BUZZ_PATH` is processed after `SNAPSHOT_PATH`.
     */
    @Test
    fun repository_phoneTimerBuzzPreservesFollowOnCircuitPhaseAndHandlesOutOfOrderRace() {
        var buzzCount = 0
        val repo = WearCompanionRepository(
            hapticEmitter = WearHapticCueEmitter { buzzCount += 1 },
            clockMillis = { START_EPOCH_MILLIS },
        )

        val decodedFollowOn = WearCompanionCodec.decodeTimerBuzz(
            """{"label":"Push-ups","isTimerStillRunning":true}""".toByteArray(),
        )
        assertTrue(decodedFollowOn.isTimerStillRunning)
        assertEquals("Push-ups", decodedFollowOn.label)
        assertFalse(WearCompanionCodec.decodeTimerBuzz(ByteArray(0)).isTimerStillRunning)

        // Next circuit phase snapshot arrives first, then previous phase's buzz arrives after.
        repo.applyPhoneSnapshot(
            PhoneCompanionSnapshot(
                isWorkoutActive = true,
                workoutTitle = "Home Circuit",
                startedAtEpochMillis = START_EPOCH_MILLIS - 30_000L,
                isTimerRunning = true,
                timerLabel = "Jump Rope",
                timerRemainingSeconds = 30,
                timerTotalSeconds = 30,
                updatedAtEpochMillis = START_EPOCH_MILLIS,
            ),
        )
        repo.handlePhoneTimerBuzz(isTimerStillRunning = decodedFollowOn.isTimerStillRunning)

        assertEquals(1, buzzCount)
        assertTrue(repo.state.value.isTimerRunning)
        assertEquals("Jump Rope", repo.state.value.timerLabel)
        assertEquals(30, repo.state.value.timerRemainingSeconds)
        assertNotNull(repo.state.value.timerEndEpochMillis)
    }

    /**
     * Verifies [WearHrRuntime.bridgeStatusToRepository] forwards live `MeasureClient` HR samples
     * straight to [WearCompanionRepository] even when `WearCompanionActivity` has not been opened.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun wearHrRuntime_bridgesLeaseStatusUpdatesToCompanionRepository() = runTest {
        val repo = WearCompanionRepository(
            hapticEmitter = WearHapticCueEmitter {},
            clockMillis = { START_EPOCH_MILLIS },
        )
        val leaseManager = StrengthHeartRateLeaseManager(
            sensorGateway = object : WearHeartRateSensorGateway {
                override fun registerHeartRateCallback(onHeartRateSample: (Int, Long) -> Unit): Boolean = true
                override fun unregisterHeartRateCallback() = Unit
            },
            phoneSender = object : PhoneHeartRateSender {
                override fun sendMessage(nodeId: String, path: String, payload: ByteArray) = Unit
            },
            scope = this,
            clockMillis = { START_EPOCH_MILLIS },
        )

        val bridgeJob = WearHrRuntime.bridgeStatusToRepository(
            manager = leaseManager,
            repository = repo,
            hasPermissionCheck = { true },
            scope = this,
        )
        leaseManager.onStartOrRenewLease("phone-node-1")
        leaseManager.onHeartRateSample(bpm = 142, recordedAtEpochMillis = START_EPOCH_MILLIS)
        runCurrent()

        assertEquals(142, repo.state.value.heartRateBpm)
        assertTrue(repo.state.value.hasSensorPermission)
        bridgeJob.cancel()
        leaseManager.onStopLease()
    }

    /** Enforces Zero Audio Focus and Zero sound/media playback across `:wear/src/main/java`. */
    @Test
    fun wearMainSources_strictlyObeyZeroSoundAndAudioPolicy() {
        val repoRoot = resolveRepoRoot()
        val wearMainDir = File(repoRoot, "wear/src/main/java")
        val kotlinFiles = wearMainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(kotlinFiles.isNotEmpty())

        val forbiddenTokens = listOf(
            "AudioManager",
            "AudioFocusRequest",
            "requestAudioFocus",
            "abandonAudioFocus",
            "MediaPlayer",
            "MediaSession",
            "SoundPool",
            "ToneGenerator",
            "TextToSpeech",
            "AudioTrack",
        )
        val violations = mutableListOf<String>()
        kotlinFiles.forEach { file ->
            val text = file.readText()
            forbiddenTokens.forEach { token ->
                if (text.contains(token)) {
                    violations.add("${file.relativeTo(repoRoot).path}: $token")
                }
            }
        }
        assertTrue("Zero Audio Focus violation(s) in :wear: $violations", violations.isEmpty())
    }

    /** Resolves canonical repository root containing `settings.gradle.kts`. */
    private fun resolveRepoRoot(): File {
        val startDir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return generateSequence(startDir) { dir -> dir.parentFile }
            .firstOrNull { dir -> File(dir, "settings.gradle.kts").isFile }
            ?: startDir
    }

    private companion object {
        const val START_EPOCH_MILLIS = 1_760_000_000_000L
    }
}
