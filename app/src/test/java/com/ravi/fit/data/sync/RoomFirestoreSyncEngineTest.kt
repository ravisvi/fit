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
import com.ravi.fit.domain.coach.GeminiModelOption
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
    private lateinit var syncMetadataStore: InMemorySyncMetadataStore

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
        syncMetadataStore = InMemorySyncMetadataStore()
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

    @Test
    fun crossDeviceSync_withCollidingAutoIncrementPrimaryKeys_preservesBothSessionsSetsAndCoachMessages() = runTest {
        // Device A (using `database` & `settingsRepository`) logs sess-A with setId=1L and id=1L.
        insertStrengthSessionAndMessage(
            db = database,
            sessionId = "sess-A",
            startedAtMillis = 900L,
            weightLbs = 225.0,
            completedAtMillis = 1_000L,
            messageContent = "Squat top set felt solid at RIR 2.",
        )
        val engineA = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = settingsRepository,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            isCloudAvailable = { true },
            localSettingsUpdatedAtMillis = { 1_500L },
            clockMillis = { 1_500L },
        )
        assertTrue(engineA.syncNow() is SyncState.Synced)

        // Device B (fresh install / pre-sync offline session) also gets SQLite AUTOINCREMENT id=1L & setId=1L.
        val databaseB = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsB = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("sync_test_settings_b.preferences_pb") },
        )
        val settingsRepoB = DataStoreSettingsRepository(prefsB)
        try {
            insertStrengthSessionAndMessage(
                db = databaseB,
                sessionId = "sess-B",
                startedAtMillis = 1_900L,
                weightLbs = 135.0,
                completedAtMillis = 2_000L,
                messageContent = "Bench volume felt snappy.",
            )
            val engineB = RoomFirestoreSyncEngine(
                database = databaseB,
                settingsRepository = settingsRepoB,
                cloudSyncStore = fakeStore,
                authSessionProvider = object : AuthSessionProvider {
                    override val currentUserId: String = TEST_UID
                },
                isCloudAvailable = { true },
                localSettingsUpdatedAtMillis = { 1_500L },
                clockMillis = { 2_500L },
            )

            assertTrue(engineB.syncNow() is SyncState.Synced)
            assertTrue(engineA.syncNow() is SyncState.Synced)

            // Both devices must retain both sess-A and sess-B sets and coach messages intact.
            listOf(database, databaseB).forEach { db ->
                val setsA = db.strengthDao().getSetsForSession("sess-A")
                val setsB = db.strengthDao().getSetsForSession("sess-B")
                assertEquals(1, setsA.size)
                assertEquals(225.0, setsA.first().weightLbs, 0.001)
                assertEquals(1, setsB.size)
                assertEquals(135.0, setsB.first().weightLbs, 0.001)
                assertEquals(2, db.strengthDao().observeAllSessionSets().first().size)

                val msgsA = db.coachMessageDao().getMessagesForWorkoutKeys(listOf("strength:sess-A"))
                val msgsB = db.coachMessageDao().getMessagesForWorkoutKeys(listOf("strength:sess-B"))
                assertEquals(1, msgsA.size)
                assertEquals("Squat top set felt solid at RIR 2.", msgsA.first().content)
                assertEquals(1, msgsB.size)
                assertEquals("Bench volume felt snappy.", msgsB.first().content)
                assertEquals(2, db.coachMessageDao().observeAllMessages().first().size)
            }

            // Re-syncing must be idempotent (0 uploads, 0 downloads).
            val secondSyncA = engineA.syncNow() as SyncState.Synced
            assertEquals(0, secondSyncA.uploadedCount)
            assertEquals(0, secondSyncA.downloadedCount)

            // Updating sess-A's set on Device B (where its local setId != 1L) must update in place on Device A.
            val deviceBSetsForA = databaseB.strengthDao().getSetsForSession("sess-A")
            val remoteSetBeforeUpdate = fakeStore.fetchCollection(TEST_UID, SyncCollection.SESSION_SETS)
                .single { it.payload["sessionId"] == "sess-A" }
            assertFalse(deviceBSetsForA.first().setId == remoteSetBeforeUpdate.payload["setId"])
            databaseB.strengthDao().upsertSet(
                deviceBSetsForA.first().copy(weightLbs = 235.0, completedAtEpochMillis = 5_000L),
            )
            assertTrue(engineB.syncNow() is SyncState.Synced)
            val remoteSetAfterUpdate = fakeStore.fetchCollection(TEST_UID, SyncCollection.SESSION_SETS)
                .single { it.payload["sessionId"] == "sess-A" }
            assertEquals(remoteSetBeforeUpdate.docId, remoteSetAfterUpdate.docId)
            assertEquals(deviceBSetsForA.first().setId, remoteSetAfterUpdate.payload["setId"])
            assertEquals(remoteSetBeforeUpdate.payload["exerciseOrder"], remoteSetAfterUpdate.payload["exerciseOrder"])
            assertEquals(remoteSetBeforeUpdate.payload["setNumber"], remoteSetAfterUpdate.payload["setNumber"])
            assertTrue(engineA.syncNow() is SyncState.Synced)

            val updatedAOnDeviceA = database.strengthDao().getSetsForSession("sess-A")
            assertEquals(1, updatedAOnDeviceA.size)
            assertEquals(235.0, updatedAOnDeviceA.first().weightLbs, 0.001)
            assertEquals(2, database.strengthDao().observeAllSessionSets().first().size)
            assertEquals(135.0, database.strengthDao().getSetsForSession("sess-B").first().weightLbs, 0.001)
        } finally {
            databaseB.close()
        }
    }

    @Test
    fun crossDeviceSync_sameWorkoutKeyCoachMessagesWithCollidingIds_preservesAllTurns() = runTest {
        database.coachMessageDao().insertMessage(
            CoachMessageEntity(
                workoutKey = "run:hc-run-shared",
                workoutKind = "RUN",
                role = "USER",
                content = "Device A question",
                createdAtEpochMillis = 1_000L,
            ),
        )
        val engineA = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = settingsRepository,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            isCloudAvailable = { true },
            localSettingsUpdatedAtMillis = { 1_500L },
            clockMillis = { 1_500L },
        )
        assertTrue(engineA.syncNow() is SyncState.Synced)

        val databaseB = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsB = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("sync_test_settings_shared_run_b.preferences_pb") },
        )
        try {
            databaseB.coachMessageDao().insertMessage(
                CoachMessageEntity(
                    workoutKey = "run:hc-run-shared",
                    workoutKind = "RUN",
                    role = "USER",
                    content = "Device B question",
                    createdAtEpochMillis = 2_000L,
                ),
            )
            val engineB = RoomFirestoreSyncEngine(
                database = databaseB,
                settingsRepository = DataStoreSettingsRepository(prefsB),
                cloudSyncStore = fakeStore,
                authSessionProvider = object : AuthSessionProvider {
                    override val currentUserId: String = TEST_UID
                },
                isCloudAvailable = { true },
                localSettingsUpdatedAtMillis = { 1_500L },
                clockMillis = { 2_500L },
            )

            assertTrue(engineB.syncNow() is SyncState.Synced)
            assertTrue(engineA.syncNow() is SyncState.Synced)

            val msgsOnA = database.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:hc-run-shared"))
            val msgsOnB = databaseB.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:hc-run-shared"))
            assertEquals(listOf("Device A question", "Device B question"), msgsOnA.map { it.content })
            assertEquals(listOf("Device A question", "Device B question"), msgsOnB.map { it.content })
        } finally {
            databaseB.close()
        }
    }

    @Test
    fun incrementalSync_withLegacyNumericRemoteDocIds_doesNotDuplicateAndMigratesToCanonicalDocIds() = runTest {
        insertStrengthSessionAndMessage(
            db = database,
            sessionId = "sess-legacy",
            startedAtMillis = 900L,
            weightLbs = 185.0,
            completedAtMillis = 1_000L,
            messageContent = "Legacy coach note",
        )
        val localMsg = database.coachMessageDao().observeAllMessages().first().single()
        val localSet = database.strengthDao().observeAllSessionSets().first().single()

        fakeStore.writeUserRoot(TEST_UID, mapOf("seededAtEpochMillis" to 500L))
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.COACH_MESSAGES,
            FirestoreSyncRecord(
                docId = localMsg.id.toString(),
                updatedAtEpochMillis = localMsg.createdAtEpochMillis,
                payload = RoomSyncMapper.toMap(localMsg),
            ),
        )
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.SESSION_SETS,
            FirestoreSyncRecord(
                docId = localSet.setId.toString(),
                updatedAtEpochMillis = localSet.completedAtEpochMillis!!,
                payload = RoomSyncMapper.toMap(localSet),
            ),
        )

        val engine = createEngine(uid = TEST_UID, nowMillis = 2_000L)
        val result = engine.syncNow() as SyncState.Synced
        assertEquals(0, result.downloadedCount)
        assertEquals(1, database.coachMessageDao().observeAllMessages().first().size)
        assertEquals(1, database.strengthDao().observeAllSessionSets().first().size)

        val remoteSetDocIds = fakeStore.fetchCollection(TEST_UID, SyncCollection.SESSION_SETS).map { it.docId }
        val remoteMsgDocIds = fakeStore.fetchCollection(TEST_UID, SyncCollection.COACH_MESSAGES).map { it.docId }
        assertTrue(RoomSyncMapper.sessionSetDocId(localSet) in remoteSetDocIds)
        assertTrue(RoomSyncMapper.coachMessageDocId(localMsg) in remoteMsgDocIds)
    }

    @Test
    fun incrementalSync_preservesLocalSettingsAndTemplateEditsAcrossSyncPasses() = runTest {
        val heavySquat = WorkoutTemplateEntity(
            templateId = "heavy_squat",
            sortOrder = 0,
            title = "Heavy Squat",
            focusBadge = "SQUAT",
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 180,
            roundsCount = 1,
            slotsJson = "[]",
            isArchived = false,
        )
        database.strengthDao().upsertTemplates(listOf(heavySquat))
        database.strengthDao().upsertExercises(
            listOf(
                ExerciseEntity(
                    exerciseId = "barbell_squat",
                    name = "Barbell Squat",
                    movementPattern = "SQUAT",
                    isTimedDefault = false,
                ),
            ),
        )

        val seedResult = createEngine(uid = TEST_UID, nowMillis = 5_000L).syncNow()
        assertTrue(seedResult is SyncState.Synced)

        // Mutate UserSettings and WorkoutTemplateEntity locally (exact #108 repro).
        settingsRepository.updateCeilingBpm(4) // 144 -> 148
        database.strengthDao().upsertTemplate(heavySquat.copy(restSeconds = 120))

        val incremental = createEngine(uid = TEST_UID, nowMillis = 10_000L).syncNow()
        assertTrue(incremental is SyncState.Synced)
        val synced = incremental as SyncState.Synced
        assertEquals(2, synced.uploadedCount)
        assertEquals(0, synced.downloadedCount)

        // Local edits must remain intact and propagate to Firestore.
        assertEquals(148, settingsRepository.settingsFlow.first().zone2CeilingBpm)
        assertEquals(120, database.strengthDao().getTemplateById("heavy_squat")?.restSeconds)

        val remoteTemplate = fakeStore.fetchCollection(TEST_UID, SyncCollection.WORKOUT_TEMPLATES)
            .first { it.docId == "heavy_squat" }
        assertEquals(120L, (remoteTemplate.payload["restSeconds"] as Number).toLong())
        assertEquals(10_000L, remoteTemplate.updatedAtEpochMillis)

        val remoteSettings = fakeStore.fetchCollection(TEST_UID, SyncCollection.USER_SETTINGS).single()
        assertEquals(148L, (remoteSettings.payload[RoomSyncMapper.KEY_ZONE2_CEILING_BPM] as Number).toLong())
    }

    @Test
    fun incrementalSync_withNoChanges_performsZeroUploadsAndDownloads() = runTest {
        seedFullLocalDatabase()
        val seedResult = createEngine(uid = TEST_UID, nowMillis = 5_000L).syncNow()
        assertTrue(seedResult is SyncState.Synced)

        val secondResult = createEngine(uid = TEST_UID, nowMillis = 10_000L).syncNow()
        assertTrue(secondResult is SyncState.Synced)
        val synced = secondResult as SyncState.Synced
        assertEquals(0, synced.uploadedCount)
        assertEquals(0, synced.downloadedCount)
    }

    @Test
    fun incrementalSync_whenRemoteTemplateAndSettingsAreNewer_updatesLocalAndPersistsBaseline() = runTest {
        seedFullLocalDatabase()
        createEngine(uid = TEST_UID, nowMillis = 5_000L).syncNow()

        // Simulate Device B editing template and settings in Firestore at t = 8_000L.
        val remoteTemplate = WorkoutTemplateEntity(
            templateId = "lower_a",
            sortOrder = 0,
            title = "Lower A",
            focusBadge = "STRENGTH",
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 60,
            roundsCount = 1,
            slotsJson = "[]",
            isArchived = false,
        )
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.WORKOUT_TEMPLATES,
            RoomSyncMapper.toSyncRecord(remoteTemplate, updatedAtEpochMillis = 8_000L),
        )
        val remoteSettings = UserSettings(zone2FloorBpm = 130, zone2CeilingBpm = 150)
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.USER_SETTINGS,
            RoomSyncMapper.toSyncRecord(remoteSettings, updatedAtEpochMillis = 8_000L),
        )

        val pullResult = createEngine(uid = TEST_UID, nowMillis = 10_000L).syncNow() as SyncState.Synced
        assertEquals(0, pullResult.uploadedCount)
        assertEquals(2, pullResult.downloadedCount)
        assertEquals(60, database.strengthDao().getTemplateById("lower_a")?.restSeconds)
        assertEquals(150, settingsRepository.settingsFlow.first().zone2CeilingBpm)

        // Follow-up sync with no new edits must be a clean no-op.
        val noopResult = createEngine(uid = TEST_UID, nowMillis = 12_000L).syncNow() as SyncState.Synced
        assertEquals(0, noopResult.uploadedCount)
        assertEquals(0, noopResult.downloadedCount)
    }

    @Test
    fun incrementalSync_withDataStoreSyncMetadataStore_survivesEngineRecreation() = runTest {
        val metadataFile = tempFolder.newFile("sync_metadata_test.preferences_pb")
        val metadataDataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { metadataFile },
        )
        val persistentStore = DataStoreSyncMetadataStore(metadataDataStore)
        val settingsClockValues = ArrayDeque(listOf(6_000L, 8_000L))
        val timedSettingsRepo = DataStoreSettingsRepository(
            dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { tempFolder.newFile("timed_settings.preferences_pb") },
            ),
            clockMillis = { settingsClockValues.removeFirstOrNull() ?: 9_000L },
        )

        seedFullLocalDatabase()
        RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = timedSettingsRepo,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            clockMillis = { 5_000L },
            syncMetadataStore = persistentStore,
        ).syncNow()

        timedSettingsRepo.updateCeilingBpm(4) // stamps 6_000L
        database.strengthDao().upsertTemplate(
            database.strengthDao().getTemplateById("lower_a")!!.copy(restSeconds = 150),
        )

        // Recreate engine + DataStoreSyncMetadataStore backed by the same metadata file.
        val recreatedStore = DataStoreSyncMetadataStore(metadataDataStore)
        val secondPass = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = timedSettingsRepo,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            clockMillis = { 10_000L },
            syncMetadataStore = recreatedStore,
        ).syncNow() as SyncState.Synced

        assertEquals(2, secondPass.uploadedCount)
        assertEquals(0, secondPass.downloadedCount)
        assertEquals(148, timedSettingsRepo.settingsFlow.first().zone2CeilingBpm)
        assertEquals(150, database.strengthDao().getTemplateById("lower_a")?.restSeconds)
    }

    @Test
    fun incrementalSync_whenRemoteCoachModelIsNewer_clearsStaleLocalSelectedCoachModelId() = runTest {
        val timedPrefsFile = tempFolder.newFile("sync_coach_model_${System.nanoTime()}.preferences_pb")
        val localSettingsRepo = DataStoreSettingsRepository(
            dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { timedPrefsFile },
            ),
            clockMillis = { 1_000L },
        )
        localSettingsRepo.updateSelectedCoachModelId("gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", localSettingsRepo.settingsFlow.first().selectedCoachModelId)

        fakeStore.writeUserRoot(TEST_UID, mapOf("seededAtEpochMillis" to 500L))
        val remoteSettings = UserSettings(coachModel = GeminiCoachModel.GEMINI_2_5_PRO)
        fakeStore.upsertDocument(
            TEST_UID,
            SyncCollection.USER_SETTINGS,
            RoomSyncMapper.toSyncRecord(remoteSettings, updatedAtEpochMillis = 10_000L),
        )

        val engine = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = localSettingsRepo,
            cloudSyncStore = fakeStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            clockMillis = { 12_000L },
        )

        val result = engine.syncNow() as SyncState.Synced
        assertEquals(1, result.downloadedCount)
        val synced = localSettingsRepo.settingsFlow.first()
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO, synced.coachModel)
        assertEquals(GeminiModelOption.AUTO_MODEL_ID, synced.selectedCoachModelId)
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO.modelId, synced.resolveEffectiveCoachModelId())
    }

    private suspend fun insertStrengthSessionAndMessage(
        db: FitDatabase,
        sessionId: String,
        startedAtMillis: Long,
        weightLbs: Double,
        completedAtMillis: Long,
        messageContent: String,
    ) {
        db.strengthDao().upsertSession(
            WorkoutSessionEntity(
                sessionId = sessionId,
                sourceTemplateId = "heavy_squat",
                title = "Heavy Squat",
                isTimedCircuit = false,
                workSeconds = 0,
                transitionSeconds = 0,
                restSeconds = 150,
                status = "COMPLETED",
                startedAtEpochMillis = startedAtMillis,
                completedAtEpochMillis = completedAtMillis,
                hasStructuralChanges = false,
                healthConnectSessionId = null,
                notes = "",
            ),
        )
        db.strengthDao().insertSets(
            listOf(
                SessionSetEntity(
                    sessionId = sessionId,
                    exerciseOrder = 0,
                    exerciseId = "barbell_squat",
                    exerciseName = "Barbell Squat",
                    movementPattern = "SQUAT",
                    setNumber = 1,
                    setType = "TOP",
                    weightLbs = weightLbs,
                    repsOrSeconds = 5,
                    isTimedSet = false,
                    rir = 2,
                    isCompleted = true,
                    completedAtEpochMillis = completedAtMillis,
                ),
            ),
        )
        db.coachMessageDao().insertMessage(
            CoachMessageEntity(
                workoutKey = "strength:$sessionId",
                workoutKind = "STRENGTH",
                role = "MODEL",
                content = messageContent,
                createdAtEpochMillis = completedAtMillis,
            ),
        )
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
            syncMetadataStore = syncMetadataStore,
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
