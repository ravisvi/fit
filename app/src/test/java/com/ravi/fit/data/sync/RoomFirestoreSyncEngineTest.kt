package com.ravi.fit.data.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.DataStoreSettingsRepository
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.coach.GeminiCoachModel
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RoomFirestoreSyncEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: FitDatabase
    private lateinit var settingsRepository: DataStoreSettingsRepository
    private lateinit var dataStoreScope: TestScope
    private lateinit var fakeStore: FakeCloudSyncStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = TestScope(UnconfinedTestDispatcher())
        val prefsFile: File = tempFolder.newFile("sync_test_settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { prefsFile },
        )
        settingsRepository = DataStoreSettingsRepository(dataStore)
        fakeStore = FakeCloudSyncStore()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firstSync_withExistingLocalHistoryAndEmptyCloud_preservesAndUploadsEverything() = runTest {
        seedFullLocalDatabase()
        settingsRepository.updateFloorBpm(2)
        settingsRepository.updateCeilingBpm(2)
        settingsRepository.updateWeeklyGoal(1)
        settingsRepository.updateRunningStage(RunningStage.NRC_PLAN_LOG)
        settingsRepository.updateCoachModel(GeminiCoachModel.GEMINI_2_5_FLASH)
        settingsRepository.updateAthleteProfileSummary("Half marathon base builder")
        settingsRepository.updateTimerFiveSecondAudioCueEnabled(true)
        settingsRepository.updateGymExperienceMode(GymExperienceMode.ADVANCED)

        val engine = createEngine(uid = TEST_UID, nowMillis = 5_000L)
        val result = engine.syncNow()

        assertTrue("Expected SyncState.Synced, got $result", result is SyncState.Synced)
        val synced = result as SyncState.Synced
        // 7 Room rows + 1 UserSettings doc = 8 uploads, 0 downloads.
        assertEquals(8, synced.uploadedCount)
        assertEquals(0, synced.downloadedCount)

        // Every local Room row must still exist untouched.
        assertEquals(1, database.runAnnotationDao().observeAllAnnotations().first().size)
        assertEquals(1, database.coachMessageDao().observeAllMessages().first().size)
        assertEquals(1, database.strengthDao().observeAllExercises().first().size)
        assertEquals(1, database.strengthDao().observeAllTemplates().first().size)
        assertEquals(1, database.strengthDao().observeCompletedSessions().first().size)
        assertEquals(1, database.strengthDao().observeAllSessionSets().first().size)
        assertEquals(1, database.coachingCueDao().observeAllCues().first().size)

        // Every collection must be uploaded to fake Firestore.
        for (collection in SyncCollection.entries) {
            val docs = fakeStore.fetchCollection(TEST_UID, collection)
            assertEquals("Expected 1 uploaded doc in $collection", 1, docs.size)
        }
        val root = fakeStore.readUserRoot(TEST_UID)
        assertNotNull(root)
        assertEquals(5_000L, root?.get(RoomFirestoreSyncEngine.FIELD_SEEDED_AT_EPOCH_MILLIS))
        assertEquals(5_000L, root?.get(RoomFirestoreSyncEngine.FIELD_LAST_SYNCED_AT_EPOCH_MILLIS))
    }

    @Test
    fun incrementalSync_whenRemoteDocIsNewer_updatesLocalRoomSafely() = runTest {
        val localAnnotation = RunAnnotationEntity(
            sessionId = "run-1",
            runTagName = "EASY",
            notes = "Old local note",
            updatedAtEpochMillis = 1_000L,
        )
        database.runAnnotationDao().upsertAnnotation(localAnnotation)

        val remoteAnnotation = RunAnnotationEntity(
            sessionId = "run-1",
            runTagName = "LONG_RUN",
            notes = "Newer cloud note",
            updatedAtEpochMillis = 3_000L,
        )
        fakeStore.writeUserRoot(TEST_UID, mapOf("seededAtEpochMillis" to 1_000L))
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.RUN_ANNOTATIONS,
            RoomSyncMapper.toSyncRecord(remoteAnnotation),
        )
        val remoteSettings = UserSettings(
            zone2FloorBpm = 130,
            zone2CeilingBpm = 148,
            weeklyGoalSessions = 5,
            runningStage = RunningStage.NRC_PLAN_LOG,
            coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
            athleteProfileSummary = "Cloud athlete profile",
            timerFiveSecondAudioCueEnabled = true,
            gymExperienceMode = GymExperienceMode.ADVANCED,
        )
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.USER_SETTINGS,
            RoomSyncMapper.toSyncRecord(remoteSettings, updatedAtEpochMillis = 3_000L),
        )

        val engine = createEngine(uid = TEST_UID, nowMillis = 4_000L)
        val result = engine.syncNow()

        assertTrue(result is SyncState.Synced)
        val persisted = database.runAnnotationDao().getAnnotation("run-1")
        assertEquals("LONG_RUN", persisted?.runTagName)
        assertEquals("Newer cloud note", persisted?.notes)
        assertEquals(3_000L, persisted?.updatedAtEpochMillis)

        val updatedSettings = settingsRepository.settingsFlow.first()
        assertEquals(130, updatedSettings.zone2FloorBpm)
        assertEquals(148, updatedSettings.zone2CeilingBpm)
        assertEquals(5, updatedSettings.weeklyGoalSessions)
        assertEquals(RunningStage.NRC_PLAN_LOG, updatedSettings.runningStage)
        assertEquals(GeminiCoachModel.GEMINI_2_5_FLASH, updatedSettings.coachModel)
        assertEquals("Cloud athlete profile", updatedSettings.athleteProfileSummary)
        assertTrue(updatedSettings.timerFiveSecondAudioCueEnabled)
        assertEquals(GymExperienceMode.ADVANCED, updatedSettings.gymExperienceMode)
    }

    @Test
    fun incrementalSync_whenLocalDocIsNewer_pushesLocalWithoutLosingEdits() = runTest {
        val localAnnotation = RunAnnotationEntity(
            sessionId = "run-2",
            runTagName = "TEMPO",
            notes = "Latest local edit",
            updatedAtEpochMillis = 9_000L,
        )
        database.runAnnotationDao().upsertAnnotation(localAnnotation)

        val olderRemote = RunAnnotationEntity(
            sessionId = "run-2",
            runTagName = "EASY",
            notes = "Stale cloud note",
            updatedAtEpochMillis = 2_000L,
        )
        fakeStore.writeUserRoot(TEST_UID, mapOf("seededAtEpochMillis" to 1_000L))
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.RUN_ANNOTATIONS,
            RoomSyncMapper.toSyncRecord(olderRemote),
        )

        val engine = createEngine(uid = TEST_UID, nowMillis = 10_000L)
        val result = engine.syncNow()

        assertTrue(result is SyncState.Synced)
        val remoteAfter = fakeStore.fetchCollection(TEST_UID, SyncCollection.RUN_ANNOTATIONS)
            .first { it.docId == "run-2" }
        assertEquals(9_000L, remoteAfter.updatedAtEpochMillis)
        assertEquals("Latest local edit", remoteAfter.payload["notes"])

        val localAfter = database.runAnnotationDao().getAnnotation("run-2")
        assertEquals("Latest local edit", localAfter?.notes)
    }

    @Test
    fun syncNow_whenFirebaseUnavailable_degradesGracefullyToIdle() = runTest {
        assertFalse(isFirebaseInitialized(context))
        val authProvider = FirebaseAuthSessionProvider(context)
        assertEquals(null, authProvider.currentUserId)

        val store = FirestoreCloudSyncStore(context)
        assertFalse(store.isAvailable)
        assertEquals(null, store.readUserRoot(TEST_UID))
        assertTrue(store.fetchCollection(TEST_UID, SyncCollection.RUN_ANNOTATIONS).isEmpty())

        val engine = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = settingsRepository,
            cloudSyncStore = store,
            authSessionProvider = authProvider,
            isCloudAvailable = { store.isAvailable },
        )

        val state = engine.syncNow(userId = TEST_UID)
        assertTrue("Expected SyncState.Idle, got $state", state is SyncState.Idle)
    }

    @Test
    fun firstSync_neverUploadsAnyForbiddenSecretKeys() = runTest {
        seedFullLocalDatabase()
        val engine = createEngine(uid = TEST_UID, nowMillis = 7_000L)
        val result = engine.syncNow()
        assertTrue(result is SyncState.Synced)

        val allUploadedDocs = fakeStore.allUploadedRecords()
        assertEquals(8, allUploadedDocs.size)
        for (record in allUploadedDocs) {
            RoomSyncMapper.requireNoSecretKeys(record.payload)
            assertTrue(
                record.payload.keys.none(RoomSyncMapper::isForbiddenSecretKey),
            )
        }
    }

    private suspend fun seedFullLocalDatabase() {
        database.runAnnotationDao().upsertAnnotation(
            RunAnnotationEntity(
                sessionId = "hc-run-100",
                runTagName = "EASY",
                notes = "Steady aerobic run",
                updatedAtEpochMillis = 1_500L,
            ),
        )
        database.coachMessageDao().insertMessage(
            CoachMessageEntity(
                id = 1L,
                workoutKey = "run:hc-run-100",
                workoutKind = "RUN",
                role = "USER",
                content = "How was my drift?",
                createdAtEpochMillis = 1_600L,
            ),
        )
        database.strengthDao().upsertExercises(
            listOf(
                ExerciseEntity(
                    exerciseId = "goblet_squat",
                    name = "Goblet Squat",
                    movementPattern = "SQUAT",
                    isTimedDefault = false,
                ),
            ),
        )
        database.strengthDao().upsertTemplates(
            listOf(
                WorkoutTemplateEntity(
                    templateId = "lower_a",
                    sortOrder = 0,
                    title = "Lower A",
                    focusBadge = "STRENGTH",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 90,
                    roundsCount = 1,
                    slotsJson = "[]",
                    isArchived = false,
                ),
            ),
        )
        database.strengthDao().upsertSession(
            WorkoutSessionEntity(
                sessionId = "session-1",
                sourceTemplateId = "lower_a",
                title = "Lower A",
                isTimedCircuit = false,
                workSeconds = 0,
                transitionSeconds = 0,
                restSeconds = 90,
                status = "COMPLETED",
                startedAtEpochMillis = 2_000L,
                completedAtEpochMillis = 4_000L,
                hasStructuralChanges = false,
                healthConnectSessionId = "hc-str-1",
                notes = "Strong finish",
                isSessionOnlyTailoring = false,
            ),
        )
        database.strengthDao().insertSets(
            listOf(
                SessionSetEntity(
                    setId = 10L,
                    sessionId = "session-1",
                    exerciseOrder = 0,
                    exerciseId = "goblet_squat",
                    exerciseName = "Goblet Squat",
                    movementPattern = "SQUAT",
                    setNumber = 1,
                    setType = "WORKING",
                    weightLbs = 50.0,
                    repsOrSeconds = 10,
                    isTimedSet = false,
                    rir = 2,
                    isCompleted = true,
                    completedAtEpochMillis = 3_500L,
                    targetRir = 2,
                ),
            ),
        )
        database.coachingCueDao().upsertCue(
            CoachingCueEntity(
                cueKey = "pre_run_next",
                category = "RUN_BRIEFING",
                payloadJson = "{\"cue\":\"Stay relaxed\"}",
                sourceWorkoutKey = "run:hc-run-100",
                updatedAtEpochMillis = 2_500L,
                expiresAtEpochMillis = null,
                isDismissed = false,
            ),
        )
    }

    private fun createEngine(uid: String?, nowMillis: Long): RoomFirestoreSyncEngine =
        RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = settingsRepository,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String? = uid
            },
            isCloudAvailable = { true },
            clockMillis = { nowMillis },
        )

    private class FakeCloudSyncStore : CloudSyncStore {
        private val userRoots = mutableMapOf<String, MutableMap<String, Any?>>()
        private val collections =
            mutableMapOf<Pair<String, SyncCollection>, MutableMap<String, FirestoreSyncRecord>>()

        override suspend fun readUserRoot(userId: String): Map<String, Any?>? =
            userRoots[userId]?.toMap()

        override suspend fun writeUserRoot(userId: String, data: Map<String, Any?>) {
            RoomSyncMapper.requireNoSecretKeys(data)
            val target = userRoots.getOrPut(userId) { mutableMapOf() }
            target.putAll(data)
        }

        override suspend fun fetchCollection(
            userId: String,
            collection: SyncCollection,
        ): List<FirestoreSyncRecord> = collections[userId to collection]?.values?.toList().orEmpty()

        override suspend fun upsertDocument(
            userId: String,
            collection: SyncCollection,
            record: FirestoreSyncRecord,
        ) {
            RoomSyncMapper.requireNoSecretKeys(record.payload)
            collections.getOrPut(userId to collection) { mutableMapOf() }[record.docId] = record
        }

        override suspend fun deleteDocument(
            userId: String,
            collection: SyncCollection,
            docId: String,
        ) {
            collections[userId to collection]?.remove(docId)
        }

        fun allUploadedRecords(): List<FirestoreSyncRecord> =
            collections.values.flatMap { it.values }
    }

    private companion object {
        const val TEST_UID = "test-user-uid-123"
    }
}
