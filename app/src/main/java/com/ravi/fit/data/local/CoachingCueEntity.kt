package com.ravi.fit.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity persisting active AI Coach focus cues, 7-day cross-modal body notes,
 * and same-day cached workout tailoring variants across runs and strength templates.
 *
 * @property cueKey Unique stable identifier (e.g., `"run_focus_active"`, `"strength_focus:heavy_squat"`).
 * @property category Cue category discriminator (`"RUN_FOCUS"`, `"STRENGTH_FOCUS"`, `"BODY_NOTE"`, `"TAILORED_VARIANTS"`).
 * @property payloadJson Serialized JSON payload decoded by `StructuredCoachJsonCodec`.
 * @property sourceWorkoutKey Origin workout key (`"run:<sessionId>"` or `"strength:<sessionId>"`).
 * @property updatedAtEpochMillis UTC epoch timestamp in milliseconds when last written.
 * @property expiresAtEpochMillis Optional UTC expiration timestamp in milliseconds, or `null`.
 * @property isDismissed `true` when explicitly dismissed by the athlete.
 */
@Entity(tableName = "coaching_cues")
data class CoachingCueEntity(
    @PrimaryKey val cueKey: String,
    val category: String,
    val payloadJson: String,
    val sourceWorkoutKey: String,
    val updatedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long? = null,
    val isDismissed: Boolean = false,
)
