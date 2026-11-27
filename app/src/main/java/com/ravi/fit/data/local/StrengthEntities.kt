package com.ravi.fit.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing an exercise in the Movement-Pattern Exercise Library.
 *
 * @property exerciseId Stable unique exercise slug (e.g., `"barbell_squat"`).
 * @property name Display name of the exercise.
 * @property movementPattern Serialized `MovementPattern` enum name.
 * @property isTimedDefault `true` when sets default to seconds rather than repetitions.
 */
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey val exerciseId: String,
    val name: String,
    val movementPattern: String,
    val isTimedDefault: Boolean,
)

/**
 * Room entity storing a reusable strength or timed-circuit workout template.
 *
 * @property templateId Stable unique template slug (e.g., `"heavy_bench"`).
 * @property sortOrder Display order in the Strength Hub (`0..N-1`).
 * @property title Routine display name.
 * @property focusBadge Short biomechanical or interval-format badge.
 * @property isTimedCircuit `true` when the routine is an interval circuit.
 * @property workSeconds Work interval in seconds for timed circuits.
 * @property transitionSeconds Jump-rope / station transition interval in seconds.
 * @property restSeconds Default rest timer duration in seconds.
 * @property roundsCount Number of circuit rounds.
 * @property slotsJson Deterministic JSON array of `TemplateExerciseSlot` items.
 * @property isArchived `true` when hidden from active routines in the Template Studio.
 */
@Entity(tableName = "workout_templates")
data class WorkoutTemplateEntity(
    @PrimaryKey val templateId: String,
    val sortOrder: Int,
    val title: String,
    val focusBadge: String,
    val isTimedCircuit: Boolean,
    val workSeconds: Int,
    val transitionSeconds: Int,
    val restSeconds: Int,
    val roundsCount: Int,
    val slotsJson: String,
    val isArchived: Boolean = false,
)

/**
 * Room entity representing an active or completed strength workout session cloned from a template.
 *
 * @property sessionId Unique UUID identifying this workout session.
 * @property sourceTemplateId Identifier of the source `WorkoutTemplateEntity`.
 * @property title Workout title snapshot.
 * @property isTimedCircuit `true` if cloned from a timed-circuit template.
 * @property workSeconds Work interval duration in seconds.
 * @property transitionSeconds Transition/jump-rope interval duration in seconds.
 * @property restSeconds Default rest duration in seconds.
 * @property status Session lifecycle state (`"ACTIVE"` or `"COMPLETED"`).
 * @property startedAtEpochMillis UTC epoch timestamp in milliseconds when started.
 * @property completedAtEpochMillis UTC epoch timestamp in milliseconds when finished, or `null`.
 * @property hasStructuralChanges `true` when mid-workout swaps, reorders, or set count edits occurred.
 * @property healthConnectSessionId Optional Health Connect client/record ID written on Finish.
 * @property notes Athlete workout notes.
 * @property isSessionOnlyTailoring `true` when cloned or adjusted for today only without altering master template prompts.
 */
@Entity(
    tableName = "workout_sessions",
    indices = [Index(value = ["status"])],
)
data class WorkoutSessionEntity(
    @PrimaryKey val sessionId: String,
    val sourceTemplateId: String,
    val title: String,
    val isTimedCircuit: Boolean,
    val workSeconds: Int,
    val transitionSeconds: Int,
    val restSeconds: Int,
    val status: String,
    val startedAtEpochMillis: Long,
    val completedAtEpochMillis: Long?,
    val hasStructuralChanges: Boolean,
    val healthConnectSessionId: String?,
    val notes: String,
    val isSessionOnlyTailoring: Boolean = false,
)

/**
 * Room entity storing a single mutable set inside a [WorkoutSessionEntity].
 *
 * @property setId Auto-generated primary key.
 * @property sessionId Parent [WorkoutSessionEntity] identifier.
 * @property exerciseOrder 0-based order of the exercise block inside the session.
 * @property exerciseId Exercise identifier from `exercises`.
 * @property exerciseName Cached display name of the exercise.
 * @property movementPattern Serialized `MovementPattern` enum name.
 * @property setNumber 1-based ordinal of this set within its exercise block.
 * @property setType Serialized `SetType` enum name (`"WARMUP"`, `"TOP"`, `"WORKING"`).
 * @property weightLbs Load in pounds (`0.0` for bodyweight).
 * @property repsOrSeconds Target/completed reps or duration in seconds.
 * @property isTimedSet `true` when [repsOrSeconds] represents seconds.
 * @property rir Logged Reps-in-Reserve (`0..4`), or `null` until rated by the athlete.
 * @property isCompleted `true` when checked off by the athlete.
 * @property completedAtEpochMillis UTC epoch timestamp in milliseconds when checked off, or `null`.
 * @property targetRir Optional prescribed target Reps-in-Reserve (`0..4`) shown as a coaching marker.
 */
@Entity(
    tableName = "session_sets",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["exerciseId"]),
    ],
)
data class SessionSetEntity(
    @PrimaryKey(autoGenerate = true) val setId: Long = 0L,
    val sessionId: String,
    val exerciseOrder: Int,
    val exerciseId: String,
    val exerciseName: String,
    val movementPattern: String,
    val setNumber: Int,
    val setType: String,
    val weightLbs: Double,
    val repsOrSeconds: Int,
    val isTimedSet: Boolean,
    val rir: Int?,
    val isCompleted: Boolean,
    val completedAtEpochMillis: Long?,
    val targetRir: Int? = null,
)
