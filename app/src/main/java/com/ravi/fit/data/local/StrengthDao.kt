package com.ravi.fit.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for the Movement-Pattern Exercise Library, master workout templates,
 * mutable live strength sessions, and logged sets.
 */
@Dao
interface StrengthDao {
    /**
     * Streams all exercises ordered alphabetically by name.
     */
    @Query("SELECT * FROM exercises ORDER BY name ASC")
    fun observeAllExercises(): Flow<List<ExerciseEntity>>

    /**
     * Fetches all [ExerciseEntity] definitions ordered by `exerciseId` for backup export.
     */
    @Query("SELECT * FROM exercises ORDER BY exerciseId ASC")
    suspend fun getAllExercises(): List<ExerciseEntity>

    /**
     * Counts persisted exercises so initial catalog seeding runs once idempotently.
     */
    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun countExercises(): Int

    /**
     * Inserts or updates a batch of [ExerciseEntity] definitions.
     *
     * @param entities Exercise definitions to persist.
     */
    @Upsert
    suspend fun upsertExercises(entities: List<ExerciseEntity>)

    /**
     * Streams all active (non-archived) master workout templates ordered by `sortOrder`.
     */
    @Query("SELECT * FROM workout_templates WHERE isArchived = 0 ORDER BY sortOrder ASC, templateId ASC")
    fun observeAllTemplates(): Flow<List<WorkoutTemplateEntity>>

    /**
     * Streams archived master workout templates ordered by `sortOrder`.
     */
    @Query("SELECT * FROM workout_templates WHERE isArchived = 1 ORDER BY sortOrder ASC, templateId ASC")
    fun observeArchivedTemplates(): Flow<List<WorkoutTemplateEntity>>

    /**
     * Fetches all active (non-archived) master workout templates synchronously for reordering.
     */
    @Query("SELECT * FROM workout_templates WHERE isArchived = 0 ORDER BY sortOrder ASC, templateId ASC")
    suspend fun getActiveTemplates(): List<WorkoutTemplateEntity>

    /**
     * Fetches all [WorkoutTemplateEntity] rows (active and archived) ordered by `sortOrder` for backup export.
     */
    @Query("SELECT * FROM workout_templates ORDER BY sortOrder ASC, templateId ASC")
    suspend fun getAllTemplates(): List<WorkoutTemplateEntity>

    /**
     * Counts persisted exercises by [exerciseId] to prevent duplicate custom slugs.
     *
     * @param exerciseId Candidate exercise identifier.
     */
    @Query("SELECT COUNT(*) FROM exercises WHERE exerciseId = :exerciseId")
    suspend fun countExerciseById(exerciseId: String): Int

    /**
     * Counts persisted workout templates so the 4 personal routines seed once on first launch.
     */
    @Query("SELECT COUNT(*) FROM workout_templates")
    suspend fun countTemplates(): Int

    /**
     * Fetches a single [WorkoutTemplateEntity] by [templateId], or `null` when absent.
     *
     * @param templateId Unique template slug.
     */
    @Query("SELECT * FROM workout_templates WHERE templateId = :templateId LIMIT 1")
    suspend fun getTemplateById(templateId: String): WorkoutTemplateEntity?

    /**
     * Inserts or updates a batch of [WorkoutTemplateEntity] records.
     *
     * @param templates Workout templates to persist.
     */
    @Upsert
    suspend fun upsertTemplates(templates: List<WorkoutTemplateEntity>)

    /**
     * Inserts or updates a single [WorkoutTemplateEntity] (used when choosing `"Update Template"`).
     *
     * @param template Updated master template.
     */
    @Upsert
    suspend fun upsertTemplate(template: WorkoutTemplateEntity)

    /**
     * Streams the current `"ACTIVE"` [WorkoutSessionEntity], or `null` when no workout is in progress.
     */
    @Query("SELECT * FROM workout_sessions WHERE status = 'ACTIVE' ORDER BY startedAtEpochMillis DESC LIMIT 1")
    fun observeActiveSession(): Flow<WorkoutSessionEntity?>

    /**
     * Streams completed [WorkoutSessionEntity] records ordered newest first.
     */
    @Query("SELECT * FROM workout_sessions WHERE status = 'COMPLETED' ORDER BY completedAtEpochMillis DESC")
    fun observeCompletedSessions(): Flow<List<WorkoutSessionEntity>>

    /**
     * Fetches all [WorkoutSessionEntity] rows ordered chronologically for backup export.
     */
    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMillis ASC, sessionId ASC")
    suspend fun getAllSessions(): List<WorkoutSessionEntity>

    /**
     * Inserts or replaces a batch of [WorkoutSessionEntity] rows during backup restore.
     *
     * @param sessions Workout session rows to persist.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSessions(sessions: List<WorkoutSessionEntity>)

    /**
     * Fetches a single [WorkoutSessionEntity] by [sessionId], or `null` when absent.
     *
     * @param sessionId Unique workout session identifier.
     */
    @Query("SELECT * FROM workout_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): WorkoutSessionEntity?

    /**
     * Inserts or updates a [WorkoutSessionEntity].
     *
     * @param session Workout session to persist.
     */
    @Upsert
    suspend fun upsertSession(session: WorkoutSessionEntity)

    /**
     * Atomically inserts [session] together with its initial [sets] inside a single Room
     * transaction so reactive observers never observe an active session with zero sets.
     *
     * @param session Newly created active [WorkoutSessionEntity].
     * @param sets Initial [SessionSetEntity] rows belonging to [session].
     */
    @Transaction
    suspend fun insertSessionWithSets(
        session: WorkoutSessionEntity,
        sets: List<SessionSetEntity>,
    ) {
        upsertSession(session)
        if (sets.isNotEmpty()) {
            insertSets(sets)
        }
    }

    /**
     * Atomically updates only `notes` on [sessionId] without clobbering concurrent status or interval edits.
     *
     * @param sessionId Target workout session identifier.
     * @param notes Updated athlete notes text.
     */
    @Query("UPDATE workout_sessions SET notes = :notes WHERE sessionId = :sessionId")
    suspend fun updateSessionNotes(sessionId: String, notes: String)

    /**
     * Atomically flags `hasStructuralChanges = 1` on [sessionId] when not already marked.
     *
     * @param sessionId Target workout session identifier.
     */
    @Query("UPDATE workout_sessions SET hasStructuralChanges = 1 WHERE sessionId = :sessionId AND hasStructuralChanges = 0")
    suspend fun markSessionStructuralChange(sessionId: String)

    /**
     * Atomically updates session-only interval overrides on [sessionId] without overwriting notes or status.
     *
     * @param sessionId Target workout session identifier.
     * @param workSeconds Updated work interval in seconds.
     * @param transitionSeconds Updated transition interval in seconds.
     * @param restSeconds Updated rest interval in seconds.
     * @param isSessionOnlyTailoring Whether session-only tailoring is active.
     */
    @Query(
        "UPDATE workout_sessions SET workSeconds = :workSeconds, transitionSeconds = :transitionSeconds, " +
            "restSeconds = :restSeconds, isSessionOnlyTailoring = :isSessionOnlyTailoring WHERE sessionId = :sessionId",
    )
    suspend fun updateSessionTailoredIntervals(
        sessionId: String,
        workSeconds: Int,
        transitionSeconds: Int,
        restSeconds: Int,
        isSessionOnlyTailoring: Boolean,
    )

    /**
     * Atomically marks [sessionId] completed with [status], [completedAtMillis], and optional [hcSessionId].
     *
     * @param sessionId Target workout session identifier.
     * @param status Completed status string.
     * @param completedAtMillis Completion UTC epoch milliseconds.
     * @param hcSessionId Optional Health Connect session ID to persist when non-null.
     */
    @Query(
        "UPDATE workout_sessions SET status = :status, completedAtEpochMillis = :completedAtMillis, " +
            "healthConnectSessionId = COALESCE(:hcSessionId, healthConnectSessionId) WHERE sessionId = :sessionId",
    )
    suspend fun markSessionCompleted(
        sessionId: String,
        status: String,
        completedAtMillis: Long,
        hcSessionId: String?,
    )

    /**
     * Deletes a [WorkoutSessionEntity] by [sessionId] (used when discarding an active session).
     *
     * @param sessionId Session identifier to remove.
     */
    @Query("DELETE FROM workout_sessions WHERE sessionId = :sessionId")
    suspend fun deleteSession(sessionId: String)

    /**
     * Streams all [SessionSetEntity] rows across all sessions ordered by `exerciseOrder` and `setNumber`.
     */
    @Query("SELECT * FROM session_sets ORDER BY exerciseOrder ASC, setNumber ASC, setId ASC")
    fun observeAllSessionSets(): Flow<List<SessionSetEntity>>

    /**
     * Fetches all [SessionSetEntity] rows ordered by `setId` for deterministic backup export.
     */
    @Query("SELECT * FROM session_sets ORDER BY setId ASC")
    suspend fun getAllSessionSets(): List<SessionSetEntity>

    /**
     * Fetches ordered [SessionSetEntity] rows belonging to [sessionId].
     *
     * @param sessionId Parent workout session identifier.
     */
    @Query("SELECT * FROM session_sets WHERE sessionId = :sessionId ORDER BY exerciseOrder ASC, setNumber ASC, setId ASC")
    suspend fun getSetsForSession(sessionId: String): List<SessionSetEntity>

    /**
     * Fetches a single [SessionSetEntity] by [setId], or `null` if deleted.
     *
     * @param setId Set primary key.
     */
    @Query("SELECT * FROM session_sets WHERE setId = :setId LIMIT 1")
    suspend fun getSetById(setId: Long): SessionSetEntity?

    /**
     * Inserts a batch of [SessionSetEntity] rows when cloning a template or adding sets.
     *
     * @param sets Set rows to insert.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSets(sets: List<SessionSetEntity>)

    /**
     * Inserts or updates a single [SessionSetEntity].
     *
     * @param set Set row to upsert.
     */
    @Upsert
    suspend fun upsertSet(set: SessionSetEntity)

    /**
     * Atomically updates only `weightLbs` on [setId] so concurrent rep/weight edits cannot clobber each other.
     *
     * @param setId Primary key of the set row.
     * @param weightLbs Clamped external load in pounds.
     */
    @Query("UPDATE session_sets SET weightLbs = :weightLbs WHERE setId = :setId")
    suspend fun updateSetWeight(setId: Long, weightLbs: Double)

    /**
     * Atomically updates only `repsOrSeconds` on [setId] so concurrent weight/rep edits cannot clobber each other.
     *
     * @param setId Primary key of the set row.
     * @param repsOrSeconds Clamped repetitions or timed duration in seconds.
     */
    @Query("UPDATE session_sets SET repsOrSeconds = :repsOrSeconds WHERE setId = :setId")
    suspend fun updateSetRepsOrSeconds(setId: Long, repsOrSeconds: Int)

    /**
     * Atomically records logged [rir], marks the set completed (`isCompleted = 1`), and stamps
     * [completedAtMillis] on [setId] in a single tap.
     *
     * @param setId Primary key of the set row.
     * @param rir Athlete-rated Reps-in-Reserve (`0..4`).
     * @param completedAtMillis Completion UTC epoch timestamp in milliseconds.
     */
    @Query("UPDATE session_sets SET rir = :rir, isCompleted = 1, completedAtEpochMillis = :completedAtMillis WHERE setId = :setId")
    suspend fun completeSetWithRir(setId: Long, rir: Int, completedAtMillis: Long)

    /**
     * Atomically marks [setId] completed (`isCompleted = 1`) only when it is still pending (`isCompleted = 0`),
     * returning the number of updated rows (`1` if transitioned, `0` otherwise).
     *
     * @param setId Primary key of the set row.
     * @param completedAtMillis Completion UTC epoch timestamp in milliseconds.
     */
    @Query("UPDATE session_sets SET isCompleted = 1, completedAtEpochMillis = :completedAtMillis WHERE setId = :setId AND isCompleted = 0")
    suspend fun markSetCompletedIfPending(setId: Long, completedAtMillis: Long): Int

    /**
     * Deletes a single [SessionSetEntity] by [setId].
     *
     * @param setId Primary key of the set to remove.
     */
    @Query("DELETE FROM session_sets WHERE setId = :setId")
    suspend fun deleteSetById(setId: Long)

    /**
     * Deletes all [SessionSetEntity] rows belonging to [sessionId].
     *
     * @param sessionId Parent session identifier whose sets should be deleted.
     */
    @Query("DELETE FROM session_sets WHERE sessionId = :sessionId")
    suspend fun deleteSetsForSession(sessionId: String)

    /**
     * Returns the most recently completed non-warmup set for [exerciseId] across finished sessions
     * to populate `"Last: weight × reps @ RIR"` ghost references.
     *
     * @param exerciseId Target exercise slug.
     * @param excludeSessionId Active session ID excluded from prior-session ghost lookup.
     */
    @Query(
        """
        SELECT s.* FROM session_sets s
        INNER JOIN workout_sessions ws ON ws.sessionId = s.sessionId
        WHERE s.exerciseId = :exerciseId
          AND s.sessionId != :excludeSessionId
          AND ws.status = 'COMPLETED'
          AND s.isCompleted = 1
          AND s.setType != 'WARMUP'
        ORDER BY COALESCE(s.completedAtEpochMillis, ws.completedAtEpochMillis, 0) DESC, s.weightLbs DESC
        LIMIT 1
        """,
    )
    suspend fun getLatestGhostSetForExercise(
        exerciseId: String,
        excludeSessionId: String,
    ): SessionSetEntity?
}
