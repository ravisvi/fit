package com.ravi.fit.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric SQLite migration test verifying that [FitDatabase.MIGRATION_1_2] and
 * [FitDatabase.MIGRATION_2_3] upgrade real `version = 1` and `version = 2` databases to
 * `version = 3` without losing any `run_annotations` or `coach_messages` rows while enabling
 * all four Phase 5 Strength tables.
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
     * `version = 3` (`MIGRATION_1_2` + `MIGRATION_2_3`), and verifies notes, coach messages, and
     * strength DAO persistence all succeed.
     */
    @Test
    fun migration1To2To3_preservesRunAnnotationsAndEnablesCoachAndStrengthTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
        seedVersion1Database(context)

        val db = Room.databaseBuilder(context, FitDatabase::class.java, MIGRATION_TEST_DB_NAME)
            .addMigrations(FitDatabase.MIGRATION_1_2, FitDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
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
            listOf(ExerciseEntity("barbell_squat", "Barbell Back Squat", "SQUAT", false)),
        )
        assertEquals(EXPECTED_SINGLE_ROW, db.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:$REAL_RUN_ONE_SESSION_ID")).size)
        assertEquals(EXPECTED_SINGLE_ROW, db.strengthDao().countExercises())
    }

    /**
     * Seeds a genuine `version = 2` database (matching the state installed on Pixel 11 Pro after
     * Phase 4) and verifies `MIGRATION_2_3` preserves both `run_annotations` and `coach_messages`.
     */
    @Test
    fun migration2To3_preservesExistingCoachMessagesAndRunAnnotations() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(MIGRATION_TEST_DB_NAME)
        seedVersion2Database(context)

        val db = Room.databaseBuilder(context, FitDatabase::class.java, MIGRATION_TEST_DB_NAME)
            .addMigrations(FitDatabase.MIGRATION_1_2, FitDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        migratedDb = db

        assertEquals(REAL_RUN_ONE_NOTES, db.runAnnotationDao().getAnnotation(REAL_RUN_ONE_SESSION_ID)?.notes)
        val preservedCoach = db.coachMessageDao().getMessagesForWorkoutKeys(listOf("run:$REAL_RUN_ONE_SESSION_ID"))
        assertEquals(EXPECTED_SINGLE_ROW, preservedCoach.size)
        assertEquals("Keep Km 1 under 136 BPM.", preservedCoach.first().content)
        assertEquals(0, db.strengthDao().countTemplates())
    }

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
     * Fixture constants mirroring the athlete's real on-device `fit_database.db` rows.
     */
    companion object {
        private const val MIGRATION_TEST_DB_NAME: String = "migration_v1_v2_v3_test.db"
        private const val REAL_RUN_ONE_SESSION_ID: String = "6497f3ef-bcdc-376c-bb06-87cd629c9261"
        private const val REAL_RUN_ONE_NOTES: String =
            "mostly walking towards the end.\n\nneed to get to a place where I can run the whole thing without leaving the zone."
        private const val REAL_RUN_ONE_UPDATED_MILLIS: Long = 1_795_648_224_146L
        private const val EXPECTED_SINGLE_ROW: Int = 1
    }
}
