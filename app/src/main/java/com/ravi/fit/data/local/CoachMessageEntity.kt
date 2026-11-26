package com.ravi.fit.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity persisting a single user or AI trainer turn inside a per-workout coaching thread
 * (supporting both Health Connect runs and logged strength/circuit workouts).
 *
 * @property id Auto-generated primary key ordering messages chronologically.
 * @property workoutKey Scoped workout identifier (e.g., `"run:<sessionId>"` or `"strength:<sessionId>"`).
 * @property workoutKind Modality label (`"RUN"` or `"STRENGTH"`).
 * @property role Turn author role (`"USER"` or `"MODEL"`).
 * @property content Markdown/plain coaching message or athlete question text.
 * @property createdAtEpochMillis UTC epoch timestamp in milliseconds when this message was stored.
 */
@Entity(
    tableName = "coach_messages",
    indices = [Index(value = ["workoutKey"])],
)
data class CoachMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val workoutKey: String,
    val workoutKind: String,
    val role: String,
    val content: String,
    val createdAtEpochMillis: Long,
)
