package com.ravi.fit.data.wear

import org.json.JSONObject

/**
 * Wear Data Layer message and data-item path constants shared between `:app` and `:wear`.
 */
object StrengthCompanionPaths {
    /** DataItem and Message path carrying the serialized [StrengthCompanionSnapshot]. */
    const val SNAPSHOT_PATH: String = "/simplyfit/strength/snapshot"

    /** Message path notifying `:wear` to trigger a wrist haptic timer-completion buzz. */
    const val TIMER_BUZZ_PATH: String = "/simplyfit/strength/timer_buzz"

    /** Message path carrying watch-initiated timer commands back to `:app`. */
    const val TIMER_ACTION_PATH: String = "/simplyfit/strength/timer_action"
}

/**
 * Compact active-strength state snapshot synced from `:app` to `:wear` over Wear Data Layer.
 *
 * @property isWorkoutActive `true` when an active strength or timed-circuit workout is in progress.
 * @property workoutTitle Active strength routine title shown on the watch companion.
 * @property startedAtEpochMillis UTC epoch millisecond start timestamp for elapsed time computation.
 * @property isTimerRunning `true` when a rest or circuit phase countdown is currently running.
 * @property timerLabel Short label describing the active countdown phase.
 * @property timerRemainingSeconds Remaining countdown seconds at [updatedAtEpochMillis].
 * @property timerTotalSeconds Total duration in seconds of the active countdown.
 * @property updatedAtEpochMillis UTC epoch millisecond timestamp when this snapshot was emitted.
 */
data class StrengthCompanionSnapshot(
    val isWorkoutActive: Boolean = false,
    val workoutTitle: String = "",
    val startedAtEpochMillis: Long = 0L,
    val isTimerRunning: Boolean = false,
    val timerLabel: String = "Rest Timer",
    val timerRemainingSeconds: Int = 0,
    val timerTotalSeconds: Int = 0,
    val updatedAtEpochMillis: Long = 0L,
)

/**
 * Watch-originated timer commands forwarded from `:wear` to `:app` during an active workout.
 */
enum class WatchTimerAction {
    /** Extends the running rest or circuit countdown by `+15s` (or custom [WatchTimerActionPayload.seconds]). */
    ADD_15S,

    /** Cancels or advances past the currently active rest or circuit timer. */
    SKIP,

    /** Starts a fresh quick rest timer on the active workout session. */
    START_TIMER,
}

/**
 * Parsed command payload sent from `:wear` to `:app` over `MessageClient`.
 *
 * @property action Requested [WatchTimerAction] command.
 * @property seconds Positive duration/delta in seconds associated with [action].
 */
data class WatchTimerActionPayload(
    val action: WatchTimerAction,
    val seconds: Int = DEFAULT_DELTA_SECONDS,
) {
    /** Default second delta and start duration constants for [WatchTimerActionPayload]. */
    companion object {
        /** Default `+15s` extension applied when tapping `+15s` on the wrist companion. */
        const val DEFAULT_DELTA_SECONDS: Int = 15
    }
}

/**
 * Dependency-free JSON serializer and parser for [StrengthCompanionSnapshot], timer buzz
 * notifications, and [WatchTimerActionPayload] messages over Wear Data Layer.
 */
object StrengthCompanionCodec {
    private const val KEY_WORKOUT_ACTIVE = "isWorkoutActive"
    private const val KEY_WORKOUT_TITLE = "workoutTitle"
    private const val KEY_STARTED_AT = "startedAtEpochMillis"
    private const val KEY_TIMER_RUNNING = "isTimerRunning"
    private const val KEY_TIMER_LABEL = "timerLabel"
    private const val KEY_TIMER_REMAINING = "timerRemainingSeconds"
    private const val KEY_TIMER_TOTAL = "timerTotalSeconds"
    private const val KEY_UPDATED_AT = "updatedAtEpochMillis"
    private const val KEY_ACTION = "action"
    private const val KEY_SECONDS = "seconds"
    private const val KEY_BUZZ_LABEL = "label"
    private const val KEY_TIMER_STILL_RUNNING = "isTimerStillRunning"
    private const val DEFAULT_TIMER_LABEL = "Rest Timer"

    /**
     * Serializes [snapshot] into a UTF-8 JSON byte array suitable for `MessageClient` / `DataMap`.
     *
     * @param snapshot Current phone strength companion snapshot.
     * @return UTF-8 JSON payload bytes.
     */
    fun encodeSnapshot(snapshot: StrengthCompanionSnapshot): ByteArray =
        encodeSnapshotJson(snapshot).toByteArray(Charsets.UTF_8)

    /**
     * Serializes [snapshot] into a compact JSON string.
     *
     * @param snapshot Current phone strength companion snapshot.
     * @return JSON string representation of [snapshot].
     */
    fun encodeSnapshotJson(snapshot: StrengthCompanionSnapshot): String = JSONObject().apply {
        put(KEY_WORKOUT_ACTIVE, snapshot.isWorkoutActive)
        put(KEY_WORKOUT_TITLE, snapshot.workoutTitle)
        put(KEY_STARTED_AT, snapshot.startedAtEpochMillis)
        put(KEY_TIMER_RUNNING, snapshot.isTimerRunning)
        put(KEY_TIMER_LABEL, snapshot.timerLabel)
        put(KEY_TIMER_REMAINING, snapshot.timerRemainingSeconds)
        put(KEY_TIMER_TOTAL, snapshot.timerTotalSeconds)
        put(KEY_UPDATED_AT, snapshot.updatedAtEpochMillis)
    }.toString()

    /**
     * Parses [bytes] into a [StrengthCompanionSnapshot], returning `null` if malformed.
     *
     * @param bytes UTF-8 JSON bytes received from Wear Data Layer.
     * @return Decoded [StrengthCompanionSnapshot], or `null` on invalid JSON.
     */
    fun decodeSnapshot(bytes: ByteArray): StrengthCompanionSnapshot? {
        val raw = bytes.toString(Charsets.UTF_8)
        return runCatching {
            val json = JSONObject(raw)
            StrengthCompanionSnapshot(
                isWorkoutActive = json.optBoolean(KEY_WORKOUT_ACTIVE, false),
                workoutTitle = json.optString(KEY_WORKOUT_TITLE, ""),
                startedAtEpochMillis = json.optLong(KEY_STARTED_AT, 0L),
                isTimerRunning = json.optBoolean(KEY_TIMER_RUNNING, false),
                timerLabel = json.optString(KEY_TIMER_LABEL, DEFAULT_TIMER_LABEL)
                    .ifBlank { DEFAULT_TIMER_LABEL },
                timerRemainingSeconds = json.optInt(KEY_TIMER_REMAINING, 0).coerceAtLeast(0),
                timerTotalSeconds = json.optInt(KEY_TIMER_TOTAL, 0).coerceAtLeast(0),
                updatedAtEpochMillis = json.optLong(KEY_UPDATED_AT, 0L),
            )
        }.getOrNull()
    }

    /**
     * Serializes a timer completion buzz notification with phase [label] and follow-on state.
     *
     * @param label Completed timer label for optional context on the watch.
     * @param isTimerStillRunning `true` when another countdown phase immediately follows (e.g., guided circuit).
     * @return UTF-8 JSON payload bytes.
     */
    fun encodeTimerBuzz(
        label: String,
        isTimerStillRunning: Boolean = false,
    ): ByteArray = JSONObject()
        .put(KEY_BUZZ_LABEL, label)
        .put(KEY_TIMER_STILL_RUNNING, isTimerStillRunning)
        .toString()
        .toByteArray(Charsets.UTF_8)

    /**
     * Parses a watch-originated [WatchTimerActionPayload] from UTF-8 JSON [bytes].
     *
     * @param bytes Raw UTF-8 JSON message payload from `:wear`.
     * @return Decoded [WatchTimerActionPayload], or `null` if invalid or unrecognized.
     */
    fun decodeWatchAction(bytes: ByteArray): WatchTimerActionPayload? {
        val raw = bytes.toString(Charsets.UTF_8)
        return runCatching {
            val json = JSONObject(raw)
            val actionName = json.optString(KEY_ACTION, "")
            val action = WatchTimerAction.entries.firstOrNull { entry -> entry.name == actionName }
                ?: return@runCatching null
            val seconds = json.optInt(KEY_SECONDS, WatchTimerActionPayload.DEFAULT_DELTA_SECONDS)
                .coerceAtLeast(1)
            WatchTimerActionPayload(action = action, seconds = seconds)
        }.getOrNull()
    }
}
