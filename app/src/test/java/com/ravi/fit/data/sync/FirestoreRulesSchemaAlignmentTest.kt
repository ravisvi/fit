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
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachWorkoutKind
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression tests verifying that `firestore.rules` aligns with every path, root metadata field,
 * sync envelope key, domain payload key, and cue category emitted by [RoomFirestoreSyncEngine].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FirestoreRulesSchemaAlignmentTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: FitDatabase
    private lateinit var settingsRepository: DataStoreSettingsRepository
    private lateinit var rulesText: String

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dataStoreScope = TestScope(UnconfinedTestDispatcher())
        val prefsFile: File = tempFolder.newFile("rules_alignment_settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { prefsFile },
        )
        settingsRepository = DataStoreSettingsRepository(dataStore)
        rulesText = loadFirestoreRulesFile().readText()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firestoreRules_matchesAllSyncCollectionsAndRejectsLegacySettingsPath() {
        for (collection in SyncCollection.entries) {
            assertTrue(
                "Expected firestore.rules to declare match /${collection.collectionName}/",
                rulesText.contains("match /${collection.collectionName}/{"),
            )
        }
        assertFalse(
            "firestore.rules must not use legacy /settings/ path instead of /user_settings/",
            rulesText.contains("match /settings/{"),
        )
    }

    @Test
    fun firestoreRules_declaresEnvelopeHelpersRootSeedFieldAndAllCueCategories() {
        assertTrue(rulesText.contains("function isValidSyncEnvelope("))
        assertTrue(rulesText.contains("function mapHasRequiredFields("))
        assertTrue(rulesText.contains("function mapHasOnlyAllowedFields("))
        assertTrue(rulesText.contains("'${RoomFirestoreSyncEngine.FIELD_SEEDED_AT_EPOCH_MILLIS}'"))
        assertTrue(rulesText.contains("'${RoomFirestoreSyncEngine.FIELD_LAST_SYNCED_AT_EPOCH_MILLIS}'"))
        assertTrue(rulesText.contains("'${RoomFirestoreSyncEngine.FIELD_SCHEMA_VERSION}'"))

        val expectedCategories = listOf(
            CoachingCueKeys.CATEGORY_RUN_FOCUS,
            CoachingCueKeys.CATEGORY_STRENGTH_FOCUS,
            CoachingCueKeys.CATEGORY_BODY_NOTE,
            CoachingCueKeys.CATEGORY_STRENGTH_SWAP,
            CoachingCueKeys.CATEGORY_TAILORED_VARIANTS,
            CoachingCueKeys.CATEGORY_EXERCISE_NOTES,
            CoachingCueKeys.CATEGORY_RUN_THREAD_META,
        )
        for (category in expectedCategories) {
            assertTrue(
                "Expected firestore.rules isValidCoachingCue to allow category '$category'",
                rulesText.contains("'$category'"),
            )
        }
    }

    @Test
    fun firestoreRules_sessionSetsUpdateAllowsCrossDeviceSetIdWhileKeepingIdentityImmutable() {
        val sessionSetsMatchBlock = extractMatchBlock(rulesText, "match /session_sets/{setId} {")
        val updateSection = sessionSetsMatchBlock.substringAfter("allow update:")
            .substringBefore("allow delete:")
        val immutableClause = updateSection.substringAfter("arePayloadFieldsUnchanged([")
            .substringBefore("])")

        assertFalse(
            "session_sets allow update must not lock device-local payload.setId as immutable",
            immutableClause.contains("'setId'"),
        )
        assertTrue(immutableClause.contains("'sessionId'"))
        assertTrue(immutableClause.contains("'exerciseOrder'"))
        assertTrue(immutableClause.contains("'setNumber'"))
    }

    @Test
    fun initialSync_emittedRootMetadataAndEnvelopesMatchFirestoreRulesContract() = runTest {
        seedAllTablesWithAllCueCategories()
        val recordingStore = RecordingCloudSyncStore()
        val engine = RoomFirestoreSyncEngine(
            database = database,
            settingsRepository = settingsRepository,
            cloudSyncStore = recordingStore,
            authSessionProvider = object : AuthSessionProvider {
                override val currentUserId: String = TEST_UID
            },
            isCloudAvailable = { true },
            clockMillis = { TEST_EPOCH_MILLIS },
        )

        val result = engine.syncNow()
        assertTrue("Expected SyncState.Synced, got $result", result is SyncState.Synced)

        val rootKeys = recordingStore.rootWrites.flatMap { it.keys }.toSet()
        val allowedRootKeys = setOf(
            RoomFirestoreSyncEngine.FIELD_LAST_SYNCED_AT_EPOCH_MILLIS,
            RoomFirestoreSyncEngine.FIELD_SEEDED_AT_EPOCH_MILLIS,
            RoomFirestoreSyncEngine.FIELD_SCHEMA_VERSION,
        )
        assertTrue("Unexpected root keys: $rootKeys", allowedRootKeys.containsAll(rootKeys))

        val expectedEnvelopeKeys = setOf(
            FirestoreSyncPaths.FIELD_DOC_ID,
            FirestoreSyncPaths.FIELD_UPDATED_AT_EPOCH_MILLIS,
            FirestoreSyncPaths.FIELD_IS_DELETED,
            FirestoreSyncPaths.FIELD_PAYLOAD,
        )
        val expectedCollections = SyncCollection.entries.toSet()
        assertEquals(expectedCollections, recordingStore.uploadedEnvelopes.map { it.first }.toSet())

        for ((collection, rawEnvelope) in recordingStore.uploadedEnvelopes) {
            assertEquals(
                "Envelope keys mismatch for $collection",
                expectedEnvelopeKeys,
                rawEnvelope.keys,
            )
            @Suppress("UNCHECKED_CAST")
            val payload = rawEnvelope[FirestoreSyncPaths.FIELD_PAYLOAD] as Map<String, Any?>
            val expectedPayloadKeys = EXPECTED_PAYLOAD_KEYS_BY_COLLECTION.getValue(collection)
            assertEquals(
                "Payload keys mismatch for $collection",
                expectedPayloadKeys,
                payload.keys,
            )
        }
    }

    private suspend fun seedAllTablesWithAllCueCategories() {
        database.runAnnotationDao().upsertAnnotation(
            RunAnnotationEntity(
                sessionId = "hc-run-1",
                runTagName = RunTag.EASY_Z2.name,
                notes = "Smooth aerobic base",
                updatedAtEpochMillis = 1_000L,
            ),
        )
        database.coachMessageDao().insertMessage(
            CoachMessageEntity(
                id = 1L,
                workoutKey = "run:hc-run-1",
                workoutKind = CoachWorkoutKind.RUN.name,
                role = CoachRole.USER.name,
                content = "How was my Zone 2 drift?",
                createdAtEpochMillis = 1_100L,
            ),
        )
        database.strengthDao().upsertExercises(
            listOf(
                ExerciseEntity(
                    exerciseId = "barbell_squat",
                    name = "Barbell Squat",
                    movementPattern = MovementPattern.SQUAT.name,
                    isTimedDefault = false,
                ),
            ),
        )
        database.strengthDao().upsertTemplates(
            listOf(
                WorkoutTemplateEntity(
                    templateId = "heavy_squat",
                    sortOrder = 0,
                    title = "Heavy Squat",
                    focusBadge = "Lower Squat",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 180,
                    roundsCount = 1,
                    slotsJson = "[]",
                    isArchived = false,
                ),
            ),
        )
        database.strengthDao().upsertSession(
            WorkoutSessionEntity(
                sessionId = "sess-1",
                sourceTemplateId = "heavy_squat",
                title = "Heavy Squat",
                isTimedCircuit = false,
                workSeconds = 0,
                transitionSeconds = 0,
                restSeconds = 180,
                status = "COMPLETED",
                startedAtEpochMillis = 2_000L,
                completedAtEpochMillis = 4_000L,
                hasStructuralChanges = false,
                healthConnectSessionId = "hc-str-1",
                notes = "Crisp reps",
                isSessionOnlyTailoring = false,
            ),
        )
        database.strengthDao().insertSets(
            listOf(
                SessionSetEntity(
                    setId = 10L,
                    sessionId = "sess-1",
                    exerciseOrder = 0,
                    exerciseId = "barbell_squat",
                    exerciseName = "Barbell Squat",
                    movementPattern = MovementPattern.SQUAT.name,
                    setNumber = 1,
                    setType = SetType.TOP.name,
                    weightLbs = 225.0,
                    repsOrSeconds = 5,
                    isTimedSet = false,
                    rir = 2,
                    isCompleted = true,
                    completedAtEpochMillis = 3_500L,
                    targetRir = 2,
                ),
            ),
        )
        val categories = listOf(
            CoachingCueKeys.CATEGORY_RUN_FOCUS to CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS,
            CoachingCueKeys.CATEGORY_STRENGTH_FOCUS to CoachingCueKeys.strengthFocusKey("heavy_squat"),
            CoachingCueKeys.CATEGORY_BODY_NOTE to CoachingCueKeys.KEY_ACTIVE_BODY_NOTE,
            CoachingCueKeys.CATEGORY_STRENGTH_SWAP to CoachingCueKeys.strengthSwapKey("heavy_squat"),
            CoachingCueKeys.CATEGORY_TAILORED_VARIANTS to CoachingCueKeys.tailoredVariantsKey(
                templateId = "heavy_squat",
                lastSessionId = "sess-1",
                dateKey = "2026-12-21",
            ),
            CoachingCueKeys.CATEGORY_EXERCISE_NOTES to CoachingCueKeys.exerciseNotesKey("barbell_squat"),
            CoachingCueKeys.CATEGORY_RUN_THREAD_META to CoachingCueKeys.runThreadMetaKey("hc-run-1"),
        )
        for ((category, key) in categories) {
            database.coachingCueDao().upsertCue(
                CoachingCueEntity(
                    cueKey = key,
                    category = category,
                    payloadJson = "{}",
                    sourceWorkoutKey = "run:hc-run-1",
                    updatedAtEpochMillis = 2_500L,
                    expiresAtEpochMillis = null,
                    isDismissed = false,
                ),
            )
        }
        settingsRepository.updateRunningStage(RunningStage.BASE_BUILDER_60M)
        settingsRepository.updateCoachModel(GeminiCoachModel.GEMINI_2_5_PRO)
        settingsRepository.updateGymExperienceMode(GymExperienceMode.BEGINNER)
    }

    /**
     * Extracts a balanced `{ ... }` block starting at [matchHeader] from [source].
     *
     * @param source Full `firestore.rules` text.
     * @param matchHeader Opening line fragment ending with `{`.
     */
    private fun extractMatchBlock(source: String, matchHeader: String): String {
        val startIndex = source.indexOf(matchHeader)
        assertTrue("Missing '$matchHeader' in firestore.rules", startIndex >= 0)
        val openBraceIndex = startIndex + matchHeader.lastIndexOf('{')
        var depth = 0
        for (index in openBraceIndex until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return source.substring(startIndex, index + 1)
                    }
                }
            }
        }
        error("Unclosed block for '$matchHeader'")
    }

    private fun loadFirestoreRulesFile(): File {
        val candidates = listOf(
            File("firestore.rules"),
            File("../firestore.rules"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate firestore.rules from working directory ${File(".").absolutePath}")
    }

    private class RecordingCloudSyncStore : CloudSyncStore {
        val rootWrites = mutableListOf<Map<String, Any?>>()
        val uploadedEnvelopes = mutableListOf<Pair<SyncCollection, Map<String, Any?>>>()

        override suspend fun readUserRoot(userId: String): Map<String, Any?>? = null

        override suspend fun writeUserRoot(userId: String, data: Map<String, Any?>) {
            rootWrites += data
        }

        override suspend fun fetchCollection(
            userId: String,
            collection: SyncCollection,
        ): List<FirestoreSyncRecord> = emptyList()

        override suspend fun upsertDocument(
            userId: String,
            collection: SyncCollection,
            record: FirestoreSyncRecord,
        ) {
            uploadedEnvelopes += collection to record.toEnvelopeMap()
        }

        override suspend fun deleteDocument(
            userId: String,
            collection: SyncCollection,
            docId: String,
        ) = Unit
    }

    private companion object {
        const val TEST_UID = "rules-alignment-uid"
        const val TEST_EPOCH_MILLIS = 1_734_800_000_000L

        val EXPECTED_PAYLOAD_KEYS_BY_COLLECTION: Map<SyncCollection, Set<String>> = mapOf(
            SyncCollection.RUN_ANNOTATIONS to setOf(
                "sessionId",
                "runTagName",
                "notes",
                "updatedAtEpochMillis",
            ),
            SyncCollection.COACH_MESSAGES to setOf(
                "id",
                "workoutKey",
                "workoutKind",
                "role",
                "content",
                "createdAtEpochMillis",
            ),
            SyncCollection.EXERCISES to setOf(
                "exerciseId",
                "name",
                "movementPattern",
                "isTimedDefault",
            ),
            SyncCollection.WORKOUT_TEMPLATES to setOf(
                "templateId",
                "sortOrder",
                "title",
                "focusBadge",
                "isTimedCircuit",
                "workSeconds",
                "transitionSeconds",
                "restSeconds",
                "roundsCount",
                "slotsJson",
                "isArchived",
            ),
            SyncCollection.WORKOUT_SESSIONS to setOf(
                "sessionId",
                "sourceTemplateId",
                "title",
                "isTimedCircuit",
                "workSeconds",
                "transitionSeconds",
                "restSeconds",
                "status",
                "startedAtEpochMillis",
                "completedAtEpochMillis",
                "hasStructuralChanges",
                "healthConnectSessionId",
                "notes",
                "isSessionOnlyTailoring",
            ),
            SyncCollection.SESSION_SETS to setOf(
                "setId",
                "sessionId",
                "exerciseOrder",
                "exerciseId",
                "exerciseName",
                "movementPattern",
                "setNumber",
                "setType",
                "weightLbs",
                "repsOrSeconds",
                "isTimedSet",
                "rir",
                "isCompleted",
                "completedAtEpochMillis",
                "targetRir",
            ),
            SyncCollection.COACHING_CUES to setOf(
                "cueKey",
                "category",
                "payloadJson",
                "sourceWorkoutKey",
                "updatedAtEpochMillis",
                "expiresAtEpochMillis",
                "isDismissed",
            ),
            SyncCollection.USER_SETTINGS to setOf(
                RoomSyncMapper.KEY_ZONE2_FLOOR_BPM,
                RoomSyncMapper.KEY_ZONE2_CEILING_BPM,
                RoomSyncMapper.KEY_WEEKLY_GOAL_SESSIONS,
                RoomSyncMapper.KEY_RUNNING_STAGE,
                RoomSyncMapper.KEY_COACH_MODEL,
                RoomSyncMapper.KEY_ATHLETE_PROFILE_SUMMARY,
                RoomSyncMapper.KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED,
                RoomSyncMapper.KEY_GYM_EXPERIENCE_MODE,
            ),
        )
    }
}
