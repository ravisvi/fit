package com.ravi.fit.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for persisted [CoachingCueEntity] records powering closed-loop
 * pre-run briefings, strength focus hints, cross-modal body notes, and cached tailoring variants.
 */
@Dao
interface CoachingCueDao {
    /**
     * Streams all persisted [CoachingCueEntity] records ordered newest first.
     */
    @Query("SELECT * FROM coaching_cues ORDER BY updatedAtEpochMillis DESC")
    fun observeAllCues(): Flow<List<CoachingCueEntity>>

    /**
     * Fetches all persisted [CoachingCueEntity] rows ordered by `cueKey` for backup export.
     */
    @Query("SELECT * FROM coaching_cues ORDER BY cueKey ASC")
    suspend fun getAllCues(): List<CoachingCueEntity>

    /**
     * Inserts or replaces a batch of [CoachingCueEntity] rows during backup restore.
     *
     * @param entities Coaching cue entities to persist.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCues(entities: List<CoachingCueEntity>)

    /**
     * Fetches a single [CoachingCueEntity] by [cueKey], or `null` when absent.
     *
     * @param cueKey Unique coaching cue primary key.
     */
    @Query("SELECT * FROM coaching_cues WHERE cueKey = :cueKey LIMIT 1")
    suspend fun getCue(cueKey: String): CoachingCueEntity?

    /**
     * Inserts or replaces a [CoachingCueEntity] keyed by `cueKey`.
     *
     * @param entity Coaching cue entity to persist.
     */
    @Upsert
    suspend fun upsertCue(entity: CoachingCueEntity)

    /**
     * Permanently deletes the coaching cue matching [cueKey].
     *
     * @param cueKey Unique coaching cue primary key to remove.
     */
    @Query("DELETE FROM coaching_cues WHERE cueKey = :cueKey")
    suspend fun deleteCue(cueKey: String)

    /**
     * Deletes all coaching cues and cached tailoring variants whose `expiresAtEpochMillis` has
     * elapsed at or before [nowMillis].
     *
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    @Query("DELETE FROM coaching_cues WHERE expiresAtEpochMillis IS NOT NULL AND expiresAtEpochMillis <= :nowMillis")
    suspend fun deleteExpiredCues(nowMillis: Long)
}
