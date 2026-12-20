package com.ravi.fit.data.backup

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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config

/**
 * Robolectric integration tests for [BackupRepository] backed by real in-memory Room ([FitDatabase])
 * and temporary Preferences DataStore files.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRepositoryTest {

    /** Temporary folder storing isolated DataStore files per test case. */
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    /** In-memory [FitDatabase] recreated fresh per test. */
    private lateinit var database: FitDatabase

    /** Backing DataStore settings repository recreated fresh per test. */
    private lateinit var settingsRepository: DataStoreSettingsRepository

    /**
     * Initializes an isolated in-memory Room database and temporary Preferences DataStore.
     */
    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FitDatabase::class.java,
        ).allowMainThreadQueries().build()
        val dataStore = PreferenceDataStoreFactory.create {
            tempFolder.newFile("settings_${UUID.randomUUID()}.preferences_pb")
        }
        settingsRepository = DataStoreSettingsRepository(dataStore)
    }

    /**
     * Closes the in-memory Room database after every test.
     */
    @After
    fun tearDown() {
        database.close()
    }

    /**
     * Verifies full export -> wipe -> restore round-trips all 7 Room tables (preserving explicit IDs
     * and custom exercises) and all 8 DataStore settings.
     */
    @Test
    fun exportWipeRestore_preservesAllTablesIdsCustomExercisesAndSettings() = runTest {
        val nowMillis = 1_735_000_000_000L
        val repository = BackupRepository(
            database = database,
            settingsRepository = settingsRepository,
            nowEpochMillis = { nowMillis },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        seedSampleData(nowMillis = nowMillis, includeExpiredCue = false)
        val expectedSettings = UserSettings(
            zone2FloorBpm = 130,
            zone2CeilingBpm = 148,
            weeklyGoalSessions = 4,
            runningStage = RunningStage.NRC_PLAN_LOG,
            coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
            athleteProfileSummary = "Hybrid runner building toward 10K",
            timerFiveSecondAudioCueEnabled = true,
            gymExperienceMode = GymExperienceMode.ADVANCED,
        )
        settingsRepository.replaceSettings(expectedSettings)

        val buffer = ByteArrayOutputStream()
        val exportResult = repository.exportBackup(buffer, "my-secret-passphrase")
        assertTrue(exportResult is BackupExportResult.Success)
        assertEquals(7, (exportResult as BackupExportResult.Success).totalRowCount)

        database.clearAllTables()
        settingsRepository.replaceSettings(UserSettings())

        val restoreResult = repository.restoreBackup(
            inputStream = ByteArrayInputStream(buffer.toByteArray()),
            passphrase = "my-secret-passphrase",
            isActiveWorkoutInProgress = false,
        )
        assertTrue(restoreResult is BackupRestoreResult.Success)
        assertEquals(7, (restoreResult as BackupRestoreResult.Success).restoredRowCount)

        assertEquals(expectedSettings, settingsRepository.settingsFlow.first())
        assertEquals(1, database.runAnnotationDao().observeAllAnnotations().first().size)
        assertEquals(101L, database.coachMessageDao().observeAllMessages().first().single().id)
        assertEquals("custom_zercher_squat", database.strengthDao().getAllExercises().single().exerciseId)
        assertTrue(database.strengthDao().getAllTemplates().single().isArchived)
        assertEquals("sess-1", database.strengthDao().getAllSessions().single().sessionId)
        assertEquals(202L, database.strengthDao().getAllSessionSets().single().setId)
        assertEquals("active_cue", database.coachingCueDao().getAllCues().single().cueKey)
    }

    /**
     * Verifies decrypting with a wrong passphrase fails cleanly and leaves existing Room/DataStore
     * data completely untouched.
     */
    @Test
    fun restoreBackup_withWrongPassphrase_leavesExistingDataUntouched() = runTest {
        val nowMillis = 1_735_000_000_000L
        val repository = BackupRepository(
            database = database,
            settingsRepository = settingsRepository,
            nowEpochMillis = { nowMillis },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        seedSampleData(nowMillis = nowMillis, includeExpiredCue = false)
        val initialSettings = UserSettings(zone2FloorBpm = 132, zone2CeilingBpm = 150)
        settingsRepository.replaceSettings(initialSettings)

        val backupBytes = ByteArrayOutputStream().also { out ->
            repository.exportBackup(out, "correct-passphrase")
        }.toByteArray()

        // Mutate existing DB and settings before attempting a bad restore.
        database.runAnnotationDao().upsertAnnotation(
            RunAnnotationEntity("keep-me", "LONG_RUN", "Should survive", nowMillis),
        )

        val result = repository.restoreBackup(
            inputStream = ByteArrayInputStream(backupBytes),
            passphrase = "wrong-passphrase",
            isActiveWorkoutInProgress = false,
        )

        assertTrue(result is BackupRestoreResult.Failure)
        assertEquals(
            BackupRestoreErrorReason.WRONG_PASSPHRASE_OR_CORRUPT,
            (result as BackupRestoreResult.Failure).reason,
        )
        assertEquals(2, database.runAnnotationDao().observeAllAnnotations().first().size)
        assertEquals(initialSettings, settingsRepository.settingsFlow.first())
    }

    /**
     * Verifies restore is refused immediately when an active workout session is in progress.
     */
    @Test
    fun restoreBackup_whenActiveWorkoutInProgress_isBlocked() = runTest {
        val repository = BackupRepository(
            database = database,
            settingsRepository = settingsRepository,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        val result = repository.restoreBackup(
            inputStream = ByteArrayInputStream(byteArrayOf()),
            passphrase = "pass",
            isActiveWorkoutInProgress = true,
        )

        assertTrue(result is BackupRestoreResult.Failure)
        assertEquals(
            BackupRestoreErrorReason.ACTIVE_WORKOUT_IN_PROGRESS,
            (result as BackupRestoreResult.Failure).reason,
        )
    }

    /**
     * Verifies expired `coaching_cues` rows are omitted during export while active and non-expiring
     * cues are preserved.
     */
    @Test
    fun exportBackup_skipsExpiredCoachingCues() = runTest {
        val nowMillis = 1_735_000_000_000L
        val repository = BackupRepository(
            database = database,
            settingsRepository = settingsRepository,
            nowEpochMillis = { nowMillis },
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        seedSampleData(nowMillis = nowMillis, includeExpiredCue = true)

        val buffer = ByteArrayOutputStream()
        val exportResult = repository.exportBackup(buffer, "passphrase-123")
        assertTrue(exportResult is BackupExportResult.Success)
        assertEquals(7, (exportResult as BackupExportResult.Success).totalRowCount)

        database.clearAllTables()
        val restoreResult = repository.restoreBackup(
            inputStream = ByteArrayInputStream(buffer.toByteArray()),
            passphrase = "passphrase-123",
            isActiveWorkoutInProgress = false,
        )
        assertTrue(restoreResult is BackupRestoreResult.Success)
        val restoredCues = database.coachingCueDao().getAllCues()
        assertEquals(1, restoredCues.size)
        assertEquals("active_cue", restoredCues.single().cueKey)
    }

    /**
     * Verifies backup production files never reference secret stores or diagnostic log buffers.
     */
    @Test
    fun backupPackage_neverReferencesSecretStoresOrDiagnostics() {
        val backupDir = File("src/main/java/com/ravi/fit/data/backup")
        assertTrue("Expected backup source dir at ${backupDir.absolutePath}", backupDir.isDirectory)
        val forbiddenTokens = listOf(
            "SecureApiKeyStore",
            "SecureGitHubTokenStore",
            "DiagnosticLogBuffer",
            "GEMINI_API_KEY",
            "GITHUB_FEEDBACK_TOKEN",
        )
        backupDir.listFiles { file -> file.extension == "kt" }.orEmpty().forEach { file ->
            val codeLines = file.readLines().filterNot { line ->
                val trimmed = line.trim()
                trimmed.startsWith("*") || trimmed.startsWith("/**") || trimmed.startsWith("//")
            }.joinToString("\n")
            forbiddenTokens.forEach { token ->
                assertFalse(
                    "${file.name} must not reference $token",
                    codeLines.contains(token),
                )
            }
        }
    }

    /**
     * Seeds one representative row in each of the 7 Room tables, optionally adding an expired cue.
     */
    private suspend fun seedSampleData(nowMillis: Long, includeExpiredCue: Boolean) {
        database.runAnnotationDao().upsertAnnotation(
            RunAnnotationEntity("hc-run-1", "EASY_Z2", "Easy loop", nowMillis),
        )
        database.coachMessageDao().insertMessage(
            CoachMessageEntity(
                id = 101L,
                workoutKey = "run:hc-run-1",
                workoutKind = "RUN",
                role = "USER",
                content = "How was my drift?",
                createdAtEpochMillis = nowMillis,
            ),
        )
        database.strengthDao().upsertExercises(
            listOf(ExerciseEntity("custom_zercher_squat", "Zercher Squat", "SQUAT", false)),
        )
        database.strengthDao().upsertTemplates(
            listOf(
                WorkoutTemplateEntity(
                    templateId = "tmpl-1",
                    sortOrder = 0,
                    title = "Lower A",
                    focusBadge = "Squat",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 120,
                    roundsCount = 1,
                    slotsJson = "[]",
                    isArchived = true,
                ),
            ),
        )
        database.strengthDao().upsertSession(
            WorkoutSessionEntity(
                sessionId = "sess-1",
                sourceTemplateId = "tmpl-1",
                title = "Lower A",
                isTimedCircuit = false,
                workSeconds = 0,
                transitionSeconds = 0,
                restSeconds = 120,
                status = "COMPLETED",
                startedAtEpochMillis = nowMillis - 3_600_000L,
                completedAtEpochMillis = nowMillis,
                hasStructuralChanges = false,
                healthConnectSessionId = "hc-str-1",
                notes = "Solid session",
                isSessionOnlyTailoring = false,
            ),
        )
        database.strengthDao().insertSets(
            listOf(
                SessionSetEntity(
                    setId = 202L,
                    sessionId = "sess-1",
                    exerciseOrder = 0,
                    exerciseId = "custom_zercher_squat",
                    exerciseName = "Zercher Squat",
                    movementPattern = "SQUAT",
                    setNumber = 1,
                    setType = "TOP",
                    weightLbs = 185.0,
                    repsOrSeconds = 5,
                    isTimedSet = false,
                    rir = 2,
                    isCompleted = true,
                    completedAtEpochMillis = nowMillis,
                    targetRir = 2,
                ),
            ),
        )
        database.coachingCueDao().upsertCue(
            CoachingCueEntity(
                cueKey = "active_cue",
                category = "RUN_FOCUS",
                payloadJson = "{}",
                sourceWorkoutKey = "run:hc-run-1",
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = nowMillis + 60_000L,
                isDismissed = false,
            ),
        )
        if (includeExpiredCue) {
            database.coachingCueDao().upsertCue(
                CoachingCueEntity(
                    cueKey = "expired_cue",
                    category = "TAILORED_VARIANTS",
                    payloadJson = "{}",
                    sourceWorkoutKey = "strength:sess-1",
                    updatedAtEpochMillis = nowMillis - 10_000L,
                    expiresAtEpochMillis = nowMillis,
                    isDismissed = false,
                ),
            )
        }
    }
}
