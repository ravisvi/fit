package com.ravi.fit.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database persisting offline-first run annotations, AI Coach chat threads, and
 * autoregulated strength templates/sessions/sets using explicit non-destructive migrations.
 */
@Database(
    entities = [
        RunAnnotationEntity::class,
        CoachMessageEntity::class,
        ExerciseEntity::class,
        WorkoutTemplateEntity::class,
        WorkoutSessionEntity::class,
        SessionSetEntity::class,
        CoachingCueEntity::class,
    ],
    version = FitDatabase.SCHEMA_VERSION,
    exportSchema = false,
)
abstract class FitDatabase : RoomDatabase() {
    /**
     * Provides the [RunAnnotationDao] for reading and writing run tags and qualitative notes.
     */
    abstract fun runAnnotationDao(): RunAnnotationDao

    /**
     * Provides the [CoachMessageDao] for observing and storing per-workout AI Coach conversations.
     */
    abstract fun coachMessageDao(): CoachMessageDao

    /**
     * Provides the [StrengthDao] for exercise library, templates, live sessions, and sets.
     */
    abstract fun strengthDao(): StrengthDao

    /**
     * Provides the [CoachingCueDao] for closed-loop coaching cues, body notes, and tailoring cache.
     */
    abstract fun coachingCueDao(): CoachingCueDao

    /**
     * Schema migrations and process-wide singleton holder for [FitDatabase].
     */
    companion object {
        /** Current Room schema version (`5`: adds `targetRir`, `isSessionOnlyTailoring`, and `coaching_cues`). */
        const val SCHEMA_VERSION: Int = 5

        /** Initial Room schema version shipped in Phases 1–2 (`run_annotations`). */
        const val VERSION_1: Int = 1

        /** Phase 4 Room schema version (`coach_messages`). */
        const val VERSION_2: Int = 2

        /** Phase 5 Room schema version (`exercises`, `workout_templates`, `workout_sessions`, `session_sets`). */
        const val VERSION_3: Int = 3

        /** Phase 6 Room schema version (`isArchived` on `workout_templates`). */
        const val VERSION_4: Int = 4

        /** SQLite database filename stored inside the application's private databases directory. */
        const val DATABASE_NAME: String = "fit_database.db"

        /**
         * Non-destructive migration from [VERSION_1] to [VERSION_2] adding `coach_messages`.
         */
        val MIGRATION_1_2: Migration = object : Migration(VERSION_1, VERSION_2) {
            /**
             * Creates `coach_messages` and its `workoutKey` index on [db].
             *
             * @param db Open [SupportSQLiteDatabase] migrating from v1 to v2.
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                createCoachMessagesTable(db)
            }
        }

        /**
         * Non-destructive migration from [VERSION_2] to [VERSION_3] adding the four
         * Phase 5 Strength tables while preserving all `run_annotations` and `coach_messages` rows.
         */
        val MIGRATION_2_3: Migration = object : Migration(VERSION_2, VERSION_3) {
            /**
             * Creates `exercises`, `workout_templates`, `workout_sessions`, and `session_sets` on [db].
             *
             * @param db Open [SupportSQLiteDatabase] migrating from v2 to v3.
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                createStrengthCatalogTables(db)
                createWorkoutSessionsTable(db)
                createSessionSetsTable(db)
            }
        }

        /**
         * Non-destructive migration from [VERSION_3] to [VERSION_4] adding `isArchived`
         * to `workout_templates` while preserving all existing templates, sessions, sets, and notes.
         */
        val MIGRATION_3_4: Migration = object : Migration(VERSION_3, VERSION_4) {
            /**
             * Appends the non-null `isArchived` column defaulting to `0` (`false`) on [db].
             *
             * @param db Open [SupportSQLiteDatabase] migrating from v3 to v4.
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `workout_templates` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Non-destructive migration from [VERSION_4] to [SCHEMA_VERSION] (`5`) adding `targetRir`
         * to `session_sets`, `isSessionOnlyTailoring` to `workout_sessions`, and `coaching_cues`.
         */
        val MIGRATION_4_5: Migration = object : Migration(VERSION_4, SCHEMA_VERSION) {
            /**
             * Appends Phase 8 columns and creates `coaching_cues` on [db].
             *
             * @param db Open [SupportSQLiteDatabase] migrating from v4 to v5.
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `session_sets` ADD COLUMN `targetRir` INTEGER")
                db.execSQL(
                    "ALTER TABLE `workout_sessions` ADD COLUMN `isSessionOnlyTailoring` INTEGER NOT NULL DEFAULT 0",
                )
                createCoachingCuesTable(db)
            }
        }

        @Volatile
        private var cachedInstance: FitDatabase? = null

        /**
         * Returns the process-wide [FitDatabase] instance, building it lazily on first access.
         *
         * @param context Android [Context] from which the application context is resolved.
         */
        fun getInstance(context: Context): FitDatabase {
            return cachedInstance ?: synchronized(this) {
                cachedInstance ?: buildDatabase(context).also { created ->
                    cachedInstance = created
                }
            }
        }

        /**
         * Constructs the disk-backed [FitDatabase] with migrations `1 -> 2 -> 3 -> 4 -> 5`.
         *
         * @param context Android [Context] used to locate the database directory.
         */
        private fun buildDatabase(context: Context): FitDatabase {
            val appContext = context.applicationContext ?: context
            return Room.databaseBuilder(appContext, FitDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
        }

        /**
         * Executes DDL creating `coaching_cues`.
         *
         * @param db Target [SupportSQLiteDatabase].
         */
        private fun createCoachingCuesTable(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `coaching_cues` (
                    `cueKey` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `payloadJson` TEXT NOT NULL,
                    `sourceWorkoutKey` TEXT NOT NULL,
                    `updatedAtEpochMillis` INTEGER NOT NULL,
                    `expiresAtEpochMillis` INTEGER,
                    `isDismissed` INTEGER NOT NULL,
                    PRIMARY KEY(`cueKey`)
                )
                """.trimIndent(),
            )
        }

        /**
         * Executes DDL creating `coach_messages` and its `workoutKey` index.
         *
         * @param db Target [SupportSQLiteDatabase].
         */
        private fun createCoachMessagesTable(db: SupportSQLiteDatabase) {
            db.execSQL(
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
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_messages_workoutKey` ON `coach_messages` (`workoutKey`)")
        }

        /**
         * Executes DDL creating `exercises` and `workout_templates`.
         *
         * @param db Target [SupportSQLiteDatabase].
         */
        private fun createStrengthCatalogTables(db: SupportSQLiteDatabase) {
            db.execSQL(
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
            db.execSQL(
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
        }

        /**
         * Executes DDL creating `workout_sessions` and its `status` index.
         *
         * @param db Target [SupportSQLiteDatabase].
         */
        private fun createWorkoutSessionsTable(db: SupportSQLiteDatabase) {
            db.execSQL(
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
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)")
        }

        /**
         * Executes DDL creating `session_sets` and its `sessionId` / `exerciseId` indices.
         *
         * @param db Target [SupportSQLiteDatabase].
         */
        private fun createSessionSetsTable(db: SupportSQLiteDatabase) {
            db.execSQL(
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
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_sets_sessionId` ON `session_sets` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_sets_exerciseId` ON `session_sets` (`exerciseId`)")
        }
    }
}
