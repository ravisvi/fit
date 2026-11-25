package com.ravi.fit.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity storing user-curated run metadata keyed by the Health Connect exercise session ID.
 *
 * @property sessionId Unique Health Connect `ExerciseSessionRecord` identifier (`metadata.id`).
 * @property runTagName Serialized enum entry name of the assigned `RunTag`.
 * @property notes User-entered post-run qualitative notes (e.g., NRC Guided Run title or perceived feel).
 * @property updatedAtEpochMillis Epoch timestamp in milliseconds when this annotation was last saved.
 */
@Entity(tableName = "run_annotations")
data class RunAnnotationEntity(
    @PrimaryKey val sessionId: String,
    val runTagName: String,
    val notes: String,
    val updatedAtEpochMillis: Long,
)
