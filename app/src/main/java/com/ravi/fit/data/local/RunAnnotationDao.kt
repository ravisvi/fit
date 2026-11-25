package com.ravi.fit.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for observing, querying, and persisting [RunAnnotationEntity] records.
 */
@Dao
interface RunAnnotationDao {
    /**
     * Continuously emits all persisted run annotations whenever the `run_annotations` table changes.
     */
    @Query("SELECT * FROM run_annotations")
    fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>>

    /**
     * Fetches the persisted [RunAnnotationEntity] for [sessionId], or `null` when none exists.
     *
     * @param sessionId Unique Health Connect exercise session identifier to look up.
     */
    @Query("SELECT * FROM run_annotations WHERE sessionId = :sessionId")
    suspend fun getAnnotation(sessionId: String): RunAnnotationEntity?

    /**
     * Inserts a new [RunAnnotationEntity] or updates the existing row matching [entity]'s `sessionId`.
     *
     * @param entity Run annotation snapshot to insert or update in Room.
     */
    @Upsert
    suspend fun upsertAnnotation(entity: RunAnnotationEntity)
}
