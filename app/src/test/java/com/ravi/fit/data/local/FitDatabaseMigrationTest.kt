package com.ravi.fit.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.strength.TemplateCatalogMutator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric SQLite migration test verifying that [FitDatabase.MIGRATION_1_2],
 * [FitDatabase.MIGRATION_2_3], and [FitDatabase.MIGRATION_3_4] upgrade real `version = 1`,
 * `version = 2`, and `version = 3` databases to `version = 4` without losing `run_annotations`,
 * `coach_messages`, `workout_templates`, `workout_sessions`, or `session_sets`, while adding
 * `isArchived` to `workout_templates`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FitDatabaseMigrationTest {
    private var migratedDb: FitDatabase? = null

    /**
     * Closes any opened [FitDatabase] and deletes temporary migration test files.
     */
    @After
    fun tearDown() {
        migratedDb?.close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
    }

    /**
     * Seeds a genuine `version = 1` database containing Run #1's note, migrates all the way to
     * `version = 4` (`MIGRATION_1_2` + `MIGRATION_2_3` + `MIGRATION_3_4`), and verifies notes,
     * coach messages, and strength DAO persistence all succeed.
     */
    @Test
    fun migration1To2To3To4_preservesRunAnnotationsAndEnablesCoachAndStrengthTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
        seedVersion1Database(context)

        val db = buildMigratedDatabase(context)
        migratedDb = db

        val preservedAnnotation = db.runAnnotationDao().getAnnotation(REAL_RUN_ONE_SESSION_ID)
        assertNotNull(preservedAnnotation)
        assertEquals("EASY_Z2", preservedAnnotation?.runTagName)
        assertEquals(REAL_RUN_ONE_NOTES, preservedAnnotation?.notes)

        db.coachMessageDao().insertMessage(
            CoachMessageEntity(
                workoutKey = "run:$REAL_RUN_ONE_SESSION_ID",
                workoutKind = "RUN",
                role = "MODEL",
                content = "Extend continuous Zone 2 segment by 4 minutes next run.",
                createdAtEpochMillis = REAL_RUN_ONE_UPDATED_MILLIS,
            ),
        )
        db.strengthDao().upsertExercises(
            listOf(ExerciseEntity(REAL_EXERCISE_ID, REAL_EXERCISE_NAME, PATTERN_SQUAT, false)),
        )
        assertEquals(
            EXPECTED_SINGLE_ROW,
            db.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:$REAL_RUN_ONE_SESSION_ID")).size,
        )
        assertEquals(EXPECTED_SINGLE_ROW, db.strengthDao().countExercises())
    }

    /**
     * Seeds a genuine `version = 2` database (matching the state installed on Pixel after Phase 4)
     * and verifies `MIGRATION_2_3` + `MIGRATION_3_4` preserve `run_annotations` and `coach_messages`.
     */
    @Test
    fun migration2To3To4_preservesExistingCoachMessagesAndRunAnnotations() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
        seedVersion2Database(context)

        val db = buildMigratedDatabase(context)
        migratedDb = db

        assertEquals(REAL_RUN_ONE_NOTES, db.runAnnotationDao().getAnnotation(REAL_RUN_ONE_SESSION_ID)?.notes)
        val preservedCoach = db.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:$REAL_RUN_ONE_SESSION_ID"))
        assertEquals(EXPECTED_SINGLE_ROW, preservedCoach.size)
        assertEquals("Keep Km 1 under 136 BPM.", preservedCoach.first().content)
        assertEquals(ZERO_COUNT, db.strengthDao().countTemplates())
    }

    /**
     * Seeds a genuine `version = 3` database (without `isArchived` on `workout_templates`),
     * executes [FitDatabase.MIGRATION_3_4], and verifies all templates, sessions, sets, coach
     * threads, and annotations survive with `isArchived == false` and archive/restore works.
     */
    @Test
    fun migration3To4_preservesTemplatesSessionsAndAddsIsArchivedColumn() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
        seedVersion3Database(context)

        val db = buildMigratedDatabase(context)
        migratedDb = db

        assertPreservedVersion3Records(db)
        verifyTemplateArchiveAndRestoreAfterMigration(db.strengthDao())
    }

    /**
     * Asserts all pre-existing v3 annotations, coach messages, sessions, sets, and active
     * templates load intact after upgrading to v4.
     *
     * @param db Migrated v4 [FitDatabase] instance.
     */
    private suspend fun assertPreservedVersion3Records(db: FitDatabase) {
        assertEquals(REAL_RUN_ONE_NOTES, db.runAnnotationDao().getAnnotation(REAL_RUN_ONE_SESSION_ID)?.notes)
        assertEquals(
            EXPECTED_SINGLE_ROW,
            db.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:$REAL_RUN_ONE_SESSION_ID")).size,
        )
        val strengthDao = db.strengthDao()
        val preservedSession = strengthDao.getSessionById(REAL_SESSION_ID)
        assertNotNull(preservedSession)
        assertEquals(REAL_TEMPLATE_TITLE, preservedSession?.title)
        assertEquals(REAL_SESSION_NOTES, preservedSession?.notes)
        val preservedSets = strengthDao.getSetsForSession(REAL_SESSION_ID)
        assertEquals(EXPECTED_SINGLE_ROW, preservedSets.size)
        assertEquals(REAL_WEIGHT_LBS, preservedSets.first().weightLbs, WEIGHT_DELTA)
        val activeTemplates = strengthDao.getActiveTemplates()
        assertEquals(EXPECTED_SINGLE_ROW, activeTemplates.size)
        assertEquals(REAL_TEMPLATE_ID, activeTemplates.first().templateId)
        assertFalse(activeTemplates.first().isArchived)
    }

    /**
     * Verifies archiving and restoring a migrated template toggles `isArchived` across Room flows.
     *
     * @param strengthDao Target [StrengthDao] on the migrated v4 database.
     */
    private suspend fun verifyTemplateArchiveAndRestoreAfterMigration(strengthDao: StrengthDao) {
        TemplateCatalogMutator.setArchived(strengthDao, REAL_TEMPLATE_ID, archived = true)
        assertTrue(strengthDao.observeAllTemplates().first().isEmpty())
        val archived = strengthDao.observeArchivedTemplates().first()
        assertEquals(EXPECTED_SINGLE_ROW, archived.size)
        assertTrue(archived.first().isArchived)

        TemplateCatalogMutator.setArchived(strengthDao, REAL_TEMPLATE_ID, archived = false)
        assertTrue(strengthDao.observeArchivedTemplates().first().isEmpty())
        val restored = strengthDao.observeAllTemplates().first()
        assertEquals(EXPECTED_SINGLE_ROW, restored.size)
        assertFalse(restored.first().isArchived)
    }

    /**
     * Opens [MIGRATION_TEST_DB_NAME] with all explicit Room migrations (`1 -> 2 -> 3 -> 4`).
     *
     * @param context Android test [Context] resolving the database file path.
     */
    private fun buildMigratedDatabase(context: Context): FitDatabase =
        Room.databaseBuilder(context, FitDatabase::class.java, MIGRATION_TEST_DB_NAME)
            .addMigrations(
                FitDatabase.MIGRATION_1_2,
                FitDatabase.MIGRATION_2_3,
                FitDatabase.MIGRATION_3_4,
            )
            .allowMainThreadQueries()
            .build()

    /**
     * Seeds a raw SQLite database at user version `1` matching Phase 2's exact `run_annotations` DDL.
     *
     * @param context Android test [Context] resolving the database file path.
     */
    private fun seedVersion1Database(context: Context) {
        val dbFile = context.getDatabasePath(MIGRATION_TEST_DB_NAME)
        dbFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `run_annotations` (
                    `sessionId` TEXT NOT NULL,
                    `runTagName` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `updatedAtEpochMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`sessionId`)
                )
                """.trimIndent(),
            )
            sqlite.execSQL(
                "INSERT INTO `run_annotations` (`sessionId`, `runTagName`, `notes`, `updatedAtEpochMillis`) VALUES (?, ?, ?, ?)",
                arrayOf<Any>(REAL_RUN_ONE_SESSION_ID, "EASY_Z2", REAL_RUN_ONE_NOTES, REAL_RUN_ONE_UPDATED_MILLIS),
            )
            sqlite.version = FitDatabase.VERSION_1
        }
    }

    /**
     * Seeds a raw SQLite database at user version `2` containing both `run_annotations` and `coach_messages`.
     *
     * @param context Android test [Context] resolving the database file path.
     */
    private fun seedVersion2Database(context: Context) {
        seedVersion1Database(context)
        val dbFile = context.getDatabasePath(MIGRATION_TEST_DB_NAME)
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `coach_messages` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `workoutKey` TEXT NOT NULL,
                    `workoutKind` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `content` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_messages_workoutKey` ON `coach_messages` (`workoutKey`)")
            sqlite.execSQL(
                "INSERT INTO `coach_messages` (`workoutKey`, `workoutKind`, `role`, `content`, `createdAtEpochMillis`) VALUES (?, ?, ?, ?, ?)",
                arrayOf<Any>("run:$REAL_RUN_ONE_SESSION_ID", "RUN", "MODEL", "Keep Km 1 under 136 BPM.", REAL_RUN_ONE_UPDATED_MILLIS),
            )
            sqlite.version = FitDatabase.VERSION_2
        }
    }

    /**
     * Seeds a raw SQLite database at user version `3` containing Phase 5 strength tables without `isArchived`.
     *
     * @param context Android test [Context] resolving the database file path.
     */
    private fun seedVersion3Database(context: Context) {
        seedVersion2Database(context)
        val dbFile = context.getDatabasePath(MIGRATION_TEST_DB_NAME)
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            createVersion3StrengthTables(sqlite)
            insertVersion3StrengthFixtures(sqlite)
            sqlite.version = FitDatabase.VERSION_3
        }
    }

    /**
     * Executes the exact Phase 5 (`version = 3`) DDL for `exercises`, `workout_templates`,
     * `workout_sessions`, and `session_sets`.
     *
     * @param sqlite Open raw [SQLiteDatabase] handle.
     */
    private fun createVersion3StrengthTables(sqlite: SQLiteDatabase) {
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `exercises` (
                `exerciseId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `movementPattern` TEXT NOT NULL,
                `isTimedDefault` INTEGER NOT NULL,
                PRIMARY KEY(`exerciseId`)
            )
            """.trimIndent(),
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_templates` (
                `templateId` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `focusBadge` TEXT NOT NULL,
                `isTimedCircuit` INTEGER NOT NULL,
                `workSeconds` INTEGER NOT NULL,
                `transitionSeconds` INTEGER NOT NULL,
                `restSeconds` INTEGER NOT NULL,
                `roundsCount` INTEGER NOT NULL,
                `slotsJson` TEXT NOT NULL,
                PRIMARY KEY(`templateId`)
            )
            """.trimIndent(),
        )
        createVersion3SessionAndSetTables(sqlite)
    }

    /**
     * Creates `workout_sessions` and `session_sets` plus their indices at schema `version = 3`.
     *
     * @param sqlite Open raw [SQLiteDatabase] handle.
     */
    private fun createVersion3SessionAndSetTables(sqlite: SQLiteDatabase) {
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_sessions` (
                `sessionId` TEXT NOT NULL,
                `sourceTemplateId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `isTimedCircuit` INTEGER NOT NULL,
                `workSeconds` INTEGER NOT NULL,
                `transitionSeconds` INTEGER NOT NULL,
                `restSeconds` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `startedAtEpochMillis` INTEGER NOT NULL,
                `completedAtEpochMillis` INTEGER,
                `hasStructuralChanges` INTEGER NOT NULL,
                `healthConnectSessionId` TEXT,
                `notes` TEXT NOT NULL,
                PRIMARY KEY(`sessionId`)
            )
            """.trimIndent(),
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)")
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `session_sets` (
                `setId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` TEXT NOT NULL,
                `exerciseOrder` INTEGER NOT NULL,
                `exerciseId` TEXT NOT NULL,
                `exerciseName` TEXT NOT NULL,
                `movementPattern` TEXT NOT NULL,
                `setNumber` INTEGER NOT NULL,
                `setType` TEXT NOT NULL,
                `weightLbs` REAL NOT NULL,
                `repsOrSeconds` INTEGER NOT NULL,
                `isTimedSet` INTEGER NOT NULL,
                `rir` INTEGER,
                `isCompleted` INTEGER NOT NULL,
                `completedAtEpochMillis` INTEGER
            )
            """.trimIndent(),
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_session_sets_sessionId` ON `session_sets` (`sessionId`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_session_sets_exerciseId` ON `session_sets` (`exerciseId`)")
    }

    /**
     * Inserts representative exercise, template, completed session, and set rows into a v3 SQLite DB.
     *
     * @param sqlite Open raw [SQLiteDatabase] handle.
     */
    private fun insertVersion3StrengthFixtures(sqlite: SQLiteDatabase) {
        sqlite.execSQL(
            "INSERT INTO `exercises` (`exerciseId`, `name`, `movementPattern`, `isTimedDefault`) VALUES (?, ?, ?, ?)",
            arrayOf<Any>(REAL_EXERCISE_ID, REAL_EXERCISE_NAME, PATTERN_SQUAT, ZERO_INT),
        )
        sqlite.execSQL(
            """
            INSERT INTO `workout_templates` (
                `templateId`, `sortOrder`, `title`, `focusBadge`, `isTimedCircuit`,
                `workSeconds`, `transitionSeconds`, `restSeconds`, `roundsCount`, `slotsJson`
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(
                REAL_TEMPLATE_ID,
                ZERO_INT,
                REAL_TEMPLATE_TITLE,
                REAL_TEMPLATE_BADGE,
                ZERO_INT,
                ZERO_INT,
                ZERO_INT,
                REAL_REST_SECONDS,
                SINGLE_ROUND,
                REAL_SLOTS_JSON,
            ),
        )
        insertVersion3SessionAndSetFixtures(sqlite)
    }

    /**
     * Inserts one completed `workout_sessions` row and one completed `session_sets` row.
     *
     * @param sqlite Open raw [SQLiteDatabase] handle.
     */
    private fun insertVersion3SessionAndSetFixtures(sqlite: SQLiteDatabase) {
        sqlite.execSQL(
            """
            INSERT INTO `workout_sessions` (
                `sessionId`, `sourceTemplateId`, `title`, `isTimedCircuit`, `workSeconds`,
                `transitionSeconds`, `restSeconds`, `status`, `startedAtEpochMillis`,
                `completedAtEpochMillis`, `hasStructuralChanges`, `healthConnectSessionId`, `notes`
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(
                REAL_SESSION_ID,
                REAL_TEMPLATE_ID,
                REAL_TEMPLATE_TITLE,
                ZERO_INT,
                ZERO_INT,
                ZERO_INT,
                REAL_REST_SECONDS,
                "COMPLETED",
                SESSION_START_MILLIS,
                SESSION_END_MILLIS,
                ZERO_INT,
                "hc-$REAL_SESSION_ID",
                REAL_SESSION_NOTES,
            ),
        )
        sqlite.execSQL(
            """
            INSERT INTO `session_sets` (
                `sessionId`, `exerciseOrder`, `exerciseId`, `exerciseName`, `movementPattern`,
                `setNumber`, `setType`, `weightLbs`, `repsOrSeconds`, `isTimedSet`,
                `rir`, `isCompleted`, `completedAtEpochMillis`
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(
                REAL_SESSION_ID,
                ZERO_INT,
                REAL_EXERCISE_ID,
                REAL_EXERCISE_NAME,
                PATTERN_SQUAT,
                FIRST_SET_NUMBER,
                "TOP",
                REAL_WEIGHT_LBS,
                REAL_REPS,
                ZERO_INT,
                REAL_RIR,
                COMPLETED_FLAG,
                SESSION_END_MILLIS,
            ),
        )
    }

    /**
     * Fixture constants mirroring the athlete's real on-device `fit_database.db` rows.
     */
    companion object {
        private const val MIGRATION_TEST_DB_NAME: String = "migration_v1_v2_v3_v4_test.db"
        private const val REAL_RUN_ONE_SESSION_ID: String = "6497f3ef-bcdc-376c-bb06-87cd629c9261"
        private const val REAL_RUN_ONE_NOTES: String =
            "mostly walking towards the end.\n\nneed to get to a place where I can run the whole thing without leaving the zone."
        private const val REAL_RUN_ONE_UPDATED_MILLIS: Long = 1_795_648_224_146L
        private const val REAL_EXERCISE_ID: String = "barbell_back_squat"
        private const val REAL_EXERCISE_NAME: String = "Barbell Back Squat"
        private const val PATTERN_SQUAT: String = "SQUAT"
        private const val REAL_TEMPLATE_ID: String = "heavy_squat"
        private const val REAL_TEMPLATE_TITLE: String = "Heavy Squat Based"
        private const val REAL_TEMPLATE_BADGE: String = "Quad Squat + Vertical Pull"
        private const val REAL_SESSION_ID: String = "strength-session-v3"
        private const val REAL_SESSION_NOTES: String = "Depth felt crisp at RIR 1."
        private const val REAL_SLOTS_JSON: String =
            "[{\"exerciseId\":\"barbell_back_squat\",\"exerciseName\":\"Barbell Back Squat\"," +
                "\"movementPattern\":\"SQUAT\",\"targetSets\":4,\"targetRepsOrSeconds\":5," +
                "\"defaultWeightLbs\":165.0,\"isTimed\":false,\"includeWarmupSet\":true,\"includeTopSet\":true}]"
        private const val REAL_REST_SECONDS: Int = 150
        private const val SINGLE_ROUND: Int = 1
        private const val FIRST_SET_NUMBER: Int = 1
        private const val REAL_WEIGHT_LBS: Double = 185.0
        private const val WEIGHT_DELTA: Double = 0.01
        private const val REAL_REPS: Int = 5
        private const val REAL_RIR: Int = 1
        private const val COMPLETED_FLAG: Int = 1
        private const val SESSION_START_MILLIS: Long = 1_795_700_000_000L
        private const val SESSION_END_MILLIS: Long = 1_795_702_400_000L
        private const val EXPECTED_SINGLE_ROW: Int = 1
        private const val ZERO_COUNT: Int = 0
        private const val ZERO_INT: Int = 0
    }
}
