package com.ravi.fit.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for observing, appending, and clearing per-workout AI Coach messages.
 */
@Dao
interface CoachMessageDao {
    /**
     * Continuously streams all persisted [CoachMessageEntity] turns across all workouts, ordered oldest first.
     */
    @Query("SELECT * FROM coach_messages ORDER BY createdAtEpochMillis ASC, id ASC")
    fun observeAllMessages(): Flow<List<CoachMessageEntity>>

    /**
     * Continuously streams persisted [CoachMessageEntity] turns for [workoutKey], ordered oldest first.
     *
     * @param workoutKey Scoped workout identifier (e.g., `"run:<sessionId>"` or `"strength:<sessionId>"`).
     */
    @Query("SELECT * FROM coach_messages WHERE workoutKey = :workoutKey ORDER BY createdAtEpochMillis ASC, id ASC")
    fun observeMessagesForWorkout(workoutKey: String): Flow<List<CoachMessageEntity>>

    /**
     * Returns all persisted [CoachMessageEntity] turns matching any key in [workoutKeys], ordered oldest first.
     *
     * @param workoutKeys Candidate workout keys (including canonical and merged alias session keys).
     */
    @Query("SELECT * FROM coach_messages WHERE workoutKey IN (:workoutKeys) ORDER BY createdAtEpochMillis ASC, id ASC")
    suspend fun getMessagesForWorkoutKeys(workoutKeys: List<String>): List<CoachMessageEntity>

    /**
     * Appends a single [CoachMessageEntity] turn to the `coach_messages` table.
     *
     * @param entity Message turn to persist.
     * @return Newly inserted SQLite row ID.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(entity: CoachMessageEntity): Long

    /**
     * Deletes all persisted coaching messages associated with any key in [workoutKeys].
     *
     * @param workoutKeys Workout keys whose conversation thread should be cleared.
     */
    @Query("DELETE FROM coach_messages WHERE workoutKey IN (:workoutKeys)")
    suspend fun deleteMessagesForWorkoutKeys(workoutKeys: List<String>)
}
