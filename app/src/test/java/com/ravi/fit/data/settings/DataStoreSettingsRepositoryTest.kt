package com.ravi.fit.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * End-to-end JVM integration tests for [DataStoreSettingsRepository] backed by real temporary
 * Preferences DataStore files.
 *
 * @property tempFolder JUnit rule managing isolated temporary `.preferences_pb` files per test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreSettingsRepositoryTest {

    /** JUnit temporary folder used to allocate isolated Preferences DataStore files. */
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    /**
     * Verifies that an uninitialized DataStore emits the default [UserSettings] snapshot.
     */
    @Test
    fun settingsFlow_whenDataStoreIsEmpty_emitsDefaultSettings() = runTest {
        val fixture = createFixture(backgroundScope)

        val initial = fixture.repository.settingsFlow.first()

        assertSettingsEquals(
            actual = initial,
            expectedFloorBpm = 126,
            expectedCeilingBpm = 144,
            expectedWeeklyGoal = 3,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
    }

    /**
     * Verifies that [DataStoreSettingsRepository.updateFloorBpm] persists deltas and clamps at
     * `80` BPM and `ceiling - 10` BPM.
     */
    @Test
    fun updateFloorBpm_persistsChangesAndClampsAtBounds() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateFloorBpm(deltaBpm = 4)
        assertEquals(130, fixture.repository.settingsFlow.first().zone2FloorBpm)

        fixture.repository.updateFloorBpm(deltaBpm = 20)
        assertEquals(134, fixture.repository.settingsFlow.first().zone2FloorBpm)

        fixture.repository.updateFloorBpm(deltaBpm = -100)
        assertEquals(80, fixture.repository.settingsFlow.first().zone2FloorBpm)
    }

    /**
     * Verifies that [DataStoreSettingsRepository.updateCeilingBpm] persists deltas and clamps at
     * `floor + 10` BPM and `210` BPM.
     */
    @Test
    fun updateCeilingBpm_persistsChangesAndClampsAtBounds() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateCeilingBpm(deltaBpm = 6)
        assertEquals(150, fixture.repository.settingsFlow.first().zone2CeilingBpm)

        fixture.repository.updateCeilingBpm(deltaBpm = -30)
        assertEquals(136, fixture.repository.settingsFlow.first().zone2CeilingBpm)

        fixture.repository.updateCeilingBpm(deltaBpm = 100)
        assertEquals(210, fixture.repository.settingsFlow.first().zone2CeilingBpm)
    }

    /**
     * Verifies that sequential floor and ceiling updates continuously enforce the 10 BPM spread.
     */
    @Test
    fun sequentialZoneUpdates_enforceDynamicTenBpmSpreadAcrossMutations() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateCeilingBpm(deltaBpm = 16) // Ceiling -> 160
        fixture.repository.updateFloorBpm(deltaBpm = 30) // Clamps floor at 150 (160 - 10)
        fixture.repository.updateCeilingBpm(deltaBpm = -15) // Clamps ceiling at 160 (150 + 10)

        val afterUpperSqueeze = fixture.repository.settingsFlow.first()
        assertEquals(150, afterUpperSqueeze.zone2FloorBpm)
        assertEquals(160, afterUpperSqueeze.zone2CeilingBpm)

        fixture.repository.updateFloorBpm(deltaBpm = -25) // Floor -> 125
        fixture.repository.updateCeilingBpm(deltaBpm = -25) // Ceiling -> 135 (125 + 10)

        val afterLowerShift = fixture.repository.settingsFlow.first()
        assertEquals(125, afterLowerShift.zone2FloorBpm)
        assertEquals(135, afterLowerShift.zone2CeilingBpm)
    }

    /**
     * Verifies that [DataStoreSettingsRepository.resetZoneToDefault] resets floor and ceiling to
     * `126/144` while leaving `weeklyGoalSessions` and `runningStage` intact.
     */
    @Test
    fun resetZoneToDefault_restoresDefaultHeartRateZoneWhilePreservingGoalAndStage() = runTest {
        val fixture = createFixture(backgroundScope)
        fixture.repository.updateFloorBpm(deltaBpm = 5)
        fixture.repository.updateCeilingBpm(deltaBpm = 10)
        fixture.repository.updateWeeklyGoal(deltaSessions = 2)
        fixture.repository.updateRunningStage(RunningStage.NRC_PLAN_LOG)

        fixture.repository.resetZoneToDefault()

        assertSettingsEquals(
            actual = fixture.repository.settingsFlow.first(),
            expectedFloorBpm = 126,
            expectedCeilingBpm = 144,
            expectedWeeklyGoal = 5,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [DataStoreSettingsRepository.updateWeeklyGoal] steps and clamps within `3..6`.
     */
    @Test
    fun updateWeeklyGoal_persistsStepsAndClampsBetweenThreeAndSix() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateWeeklyGoal(deltaSessions = 1)
        assertEquals(4, fixture.repository.settingsFlow.first().weeklyGoalSessions)

        fixture.repository.updateWeeklyGoal(deltaSessions = 5)
        assertEquals(6, fixture.repository.settingsFlow.first().weeklyGoalSessions)

        fixture.repository.updateWeeklyGoal(deltaSessions = -10)
        assertEquals(3, fixture.repository.settingsFlow.first().weeklyGoalSessions)
    }

    /**
     * Verifies that [DataStoreSettingsRepository.updateRunningStage] persists transitions between
     * [RunningStage.BASE_BUILDER_60M] and [RunningStage.NRC_PLAN_LOG].
     */
    @Test
    fun updateRunningStage_persistsSelectedProgressionMode() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateRunningStage(RunningStage.NRC_PLAN_LOG)
        assertEquals(RunningStage.NRC_PLAN_LOG, fixture.repository.settingsFlow.first().runningStage)

        fixture.repository.updateRunningStage(RunningStage.BASE_BUILDER_60M)
        assertEquals(
            RunningStage.BASE_BUILDER_60M,
            fixture.repository.settingsFlow.first().runningStage
        )
    }

    /**
     * Verifies that an unknown or corrupted `running_stage` string in DataStore safely falls back
     * to [RunningStage.BASE_BUILDER_60M] without losing valid numeric settings.
     */
    @Test
    fun settingsFlow_whenStoredStageStringIsCorruptedOrUnknown_fallsBackToBaseBuilder() = runTest {
        val fixture = createFixture(backgroundScope)
        seedRawPreferences(
            dataStore = fixture.dataStore,
            floorBpm = 130,
            ceilingBpm = 148,
            weeklyGoal = 5,
            rawStage = "UNKNOWN_CORRUPTED_STAGE_V99"
        )

        val recovered = fixture.repository.settingsFlow.first()

        assertSettingsEquals(
            actual = recovered,
            expectedFloorBpm = 130,
            expectedCeilingBpm = 148,
            expectedWeeklyGoal = 5,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
    }

    /**
     * Verifies that out-of-range raw integer preferences in DataStore are sanitized on read.
     */
    @Test
    fun settingsFlow_whenRawStoredNumbersExceedBounds_sanitizesEmittedSettings() = runTest {
        val fixture = createFixture(backgroundScope)
        seedRawPreferences(
            dataStore = fixture.dataStore,
            floorBpm = 50,
            ceilingBpm = 75,
            weeklyGoal = 12,
            rawStage = RunningStage.NRC_PLAN_LOG.name
        )

        val sanitized = fixture.repository.settingsFlow.first()

        assertSettingsEquals(
            actual = sanitized,
            expectedFloorBpm = 80,
            expectedCeilingBpm = 90,
            expectedWeeklyGoal = 6,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that an active collector on [DataStoreSettingsRepository.settingsFlow] receives
     * sequential updates in order as preferences mutate.
     */
    @Test
    fun settingsFlow_emitsSequentialSnapshotsToActiveCollector() = runTest {
        val fixture = createFixture(backgroundScope)
        val emissions = mutableListOf<UserSettings>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            fixture.repository.settingsFlow.collect { emissions.add(it) }
        }
        runCurrent()

        fixture.repository.updateFloorBpm(deltaBpm = 2)
        runCurrent()
        fixture.repository.updateRunningStage(RunningStage.NRC_PLAN_LOG)
        runCurrent()

        assertEquals(3, emissions.size)
        assertEquals(126, emissions[0].zone2FloorBpm)
        assertEquals(128, emissions[1].zone2FloorBpm)
        assertEquals(RunningStage.NRC_PLAN_LOG, emissions[2].runningStage)
    }

    /**
     * Verifies dynamic Gemini model IDs and cached `/v1beta/models` options persist across
     * DataStore mutations in pure JVM tests (including special characters and auto filtering).
     */
    @Test
    fun updateSelectedCoachModelId_andUpdateCachedCoachModels_persistRoundTripSafely() = runTest {
        val fixture = createFixture(backgroundScope)

        val discovered = listOf(
            GeminiModelOption.AUTO,
            GeminiModelOption(
                modelId = "gemini-3.1-pro-preview",
                displayLabel = "Gemini 3.1 Pro\tPreview",
                description = "Line 1\nLine 2 \\ slash",
            ),
            GeminiModelOption(
                modelId = "gemini-2.5-flash",
                displayLabel = "Gemini 2.5 Flash",
                description = "Fast model",
            ),
        )
        fixture.repository.updateCachedCoachModels(discovered)
        fixture.repository.updateSelectedCoachModelId("gemini-2.5-flash")

        val loaded = fixture.repository.settingsFlow.first()
        assertEquals("gemini-2.5-flash", loaded.selectedCoachModelId)
        assertEquals(GeminiCoachModel.GEMINI_2_5_FLASH, loaded.coachModel)
        assertEquals(2, loaded.cachedCoachModels.size)
        assertEquals("gemini-3.1-pro-preview", loaded.cachedCoachModels[0].modelId)
        assertEquals("Gemini 3.1 Pro\tPreview", loaded.cachedCoachModels[0].displayLabel)
        assertEquals("Line 1\nLine 2 \\ slash", loaded.cachedCoachModels[0].description)

        fixture.repository.updateSelectedCoachModelId(GeminiModelOption.AUTO_MODEL_ID)
        val afterAuto = fixture.repository.settingsFlow.first()
        assertEquals(GeminiModelOption.AUTO_MODEL_ID, afterAuto.selectedCoachModelId)
        assertEquals("gemini-3.1-pro-preview", afterAuto.resolveEffectiveCoachModelId())
    }

    /**
     * Verifies that local setting mutations record monotonic timestamps and [applySyncedSettings]
     * persists cloud snapshots atomically with their remote timestamp.
     */
    @Test
    fun settingsTimestamp_updatesOnMutationsAndPreservesSyncedRemoteTimestamp() = runTest {
        var now = 5_000L
        val datastoreFile = tempFolder.newFile("test_ts_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { datastoreFile }
        val repo = DataStoreSettingsRepository(dataStore = dataStore, clockMillis = { now })

        assertEquals(0L, repo.getSettingsUpdatedAtEpochMillis())

        repo.updateCeilingBpm(deltaBpm = 4)
        assertEquals(5_000L, repo.getSettingsUpdatedAtEpochMillis())

        now = 9_000L
        val remoteTarget = UserSettings(zone2FloorBpm = 130, zone2CeilingBpm = 150)
        val applied = repo.applySyncedSettings(remoteTarget, updatedAtEpochMillis = 7_500L)
        assertEquals(true, applied)
        assertEquals(7_500L, repo.getSettingsUpdatedAtEpochMillis())
        assertEquals(130, repo.settingsFlow.first().zone2FloorBpm)
        assertEquals(150, repo.settingsFlow.first().zone2CeilingBpm)
    }

    /**
     * Regression test for Issue #127: [DataStoreSettingsRepository.applySyncedSettings] must
     * update `KEY_SELECTED_COACH_MODEL_ID` alongside `KEY_COACH_MODEL` so stale local model
     * overrides do not shadow synced cloud settings, while preserving local cached models.
     */
    @Test
    fun applySyncedSettings_updatesSelectedCoachModelIdAndClearsStaleLocalOverride() = runTest {
        val fixture = createFixture(backgroundScope)

        fixture.repository.updateCachedCoachModels(
            listOf(
                GeminiModelOption(
                    modelId = "gemini-2.5-flash",
                    displayLabel = "Gemini 2.5 Flash",
                ),
            ),
        )
        fixture.repository.updateSelectedCoachModelId("gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", fixture.repository.settingsFlow.first().selectedCoachModelId)

        // Applying synced settings with default "auto" selectedCoachModelId clears the stale Flash override.
        val appliedAuto = fixture.repository.applySyncedSettings(
            settings = UserSettings(coachModel = GeminiCoachModel.GEMINI_2_5_PRO),
            updatedAtEpochMillis = 10_000L,
        )
        assertEquals(true, appliedAuto)

        val afterAutoSync = fixture.repository.settingsFlow.first()
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO, afterAutoSync.coachModel)
        assertEquals(GeminiModelOption.AUTO_MODEL_ID, afterAutoSync.selectedCoachModelId)
        assertEquals(listOf("gemini-2.5-flash"), afterAutoSync.cachedCoachModels.map { it.modelId })

        // Applying synced settings with an explicit selectedCoachModelId sanitizes and persists it.
        val appliedExplicit = fixture.repository.applySyncedSettings(
            settings = UserSettings(
                coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
                selectedCoachModelId = "models/gemini-2.5-flash",
            ),
            updatedAtEpochMillis = 12_000L,
        )
        assertEquals(true, appliedExplicit)

        val afterExplicitSync = fixture.repository.settingsFlow.first()
        assertEquals(GeminiCoachModel.GEMINI_2_5_FLASH, afterExplicitSync.coachModel)
        assertEquals("gemini-2.5-flash", afterExplicitSync.selectedCoachModelId)
        assertEquals("gemini-2.5-flash", afterExplicitSync.resolveEffectiveCoachModelId())
    }

    /**
     * Creates an isolated [RepositoryFixture] backed by a fresh `.preferences_pb` file in [tempFolder].
     *
     * @param scope Background [CoroutineScope] managing the DataStore actor during the test.
     * @return Fresh [RepositoryFixture] pairing [DataStoreSettingsRepository] and its [DataStore].
     */
    private fun createFixture(scope: CoroutineScope): RepositoryFixture {
        val datastoreFile = tempFolder.newFile("test_settings_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { datastoreFile }
        return RepositoryFixture(
            repository = DataStoreSettingsRepository(dataStore = dataStore),
            dataStore = dataStore
        )
    }

    /**
     * Writes raw unvalidated preference values directly into [dataStore] to simulate corrupted or
     * legacy persisted state.
     *
     * @param dataStore Target Preferences [DataStore] to mutate directly.
     * @param floorBpm Raw Zone 2 floor value to store under `zone2_floor_bpm`.
     * @param ceilingBpm Raw Zone 2 ceiling value to store under `zone2_ceiling_bpm`.
     * @param weeklyGoal Raw weekly goal value to store under `weekly_goal_sessions`.
     * @param rawStage Raw stage string to store under `running_stage`.
     */
    private suspend fun seedRawPreferences(
        dataStore: DataStore<Preferences>,
        floorBpm: Int,
        ceilingBpm: Int,
        weeklyGoal: Int,
        rawStage: String
    ) {
        dataStore.edit { preferences ->
            preferences[intPreferencesKey("zone2_floor_bpm")] = floorBpm
            preferences[intPreferencesKey("zone2_ceiling_bpm")] = ceilingBpm
            preferences[intPreferencesKey("weekly_goal_sessions")] = weeklyGoal
            preferences[stringPreferencesKey("running_stage")] = rawStage
        }
    }

    /**
     * Asserts that all properties of [actual] match the expected [UserSettings] values.
     *
     * @param actual Emitted [UserSettings] snapshot under verification.
     * @param expectedFloorBpm Expected Zone 2 lower heart-rate threshold in BPM.
     * @param expectedCeilingBpm Expected Zone 2 upper heart-rate threshold in BPM.
     * @param expectedWeeklyGoal Expected weekly session target.
     * @param expectedStage Expected [RunningStage] progression mode.
     */
    private fun assertSettingsEquals(
        actual: UserSettings,
        expectedFloorBpm: Int,
        expectedCeilingBpm: Int,
        expectedWeeklyGoal: Int,
        expectedStage: RunningStage
    ) {
        assertEquals(expectedFloorBpm, actual.zone2FloorBpm)
        assertEquals(expectedCeilingBpm, actual.zone2CeilingBpm)
        assertEquals(expectedWeeklyGoal, actual.weeklyGoalSessions)
        assertEquals(expectedStage, actual.runningStage)
    }

    /**
     * Pairs a [DataStoreSettingsRepository] under test with its backing [DataStore] instance.
     *
     * @property repository Real [DataStoreSettingsRepository] instance under test.
     * @property dataStore Backing Preferences [DataStore] used for raw preference seeding.
     */
    private data class RepositoryFixture(
        val repository: DataStoreSettingsRepository,
        val dataStore: DataStore<Preferences>
    )
}
