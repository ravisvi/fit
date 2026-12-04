package com.ravi.fit.wear.model

import org.json.JSONObject

/**
 * Wear Data Layer message and data-item paths matching the `:app` Strength companion contract.
 */
object WearCompanionPaths {
    /** DataItem and Message path carrying serialized phone workout and rest-timer snapshots. */
    const val SNAPSHOT_PATH: String = "/simplyfit/strength/snapshot"

    /** Message path instructing the watch to emit a wrist haptic timer-completion buzz. */
    const val TIMER_BUZZ_PATH: String = "/simplyfit/strength/timer_buzz"

    /** Message path sending watch-triggered timer commands back to `:app`. */
    const val TIMER_ACTION_PATH: String = "/simplyfit/strength/timer_action"
}

/**
 * Watch-originated timer actions sent back to `:app` during an active workout.
 */
enum class WatchTimerAction {
    /** Extends the active rest or circuit countdown by `+15s`. */
    ADD_15S,

    /** Skips or advances past the active countdown. */
    SKIP,

    /** Starts a fresh quick wrist rest timer of `seconds` duration. */
    START_TIMER,
}

/**
 * Immutable snapshot received from `:app` over Wear Data Layer.
 *
 * @property isWorkoutActive `true` when an active strength workout is running on the phone.
 * @property workoutTitle Active strength routine title from the phone session.
 * @property startedAtEpochMillis UTC epoch millisecond workout start timestamp.
 * @property isTimerRunning `true` when a rest or circuit timer is running on the phone.
 * @property timerLabel Active timer phase label (e.g., `"Rest Timer"`).
 * @property timerRemainingSeconds Remaining countdown seconds at [updatedAtEpochMillis].
 * @property timerTotalSeconds Initial countdown duration in seconds.
 * @property updatedAtEpochMillis UTC epoch millisecond timestamp when [isTimerRunning] was emitted.
 */
data class PhoneCompanionSnapshot(
    val isWorkoutActive: Boolean = false,
    val workoutTitle: String = "",
    val startedAtEpochMillis: Long = 0L,
    val isTimerRunning: Boolean = false,
    val timerLabel: String = DEFAULT_TIMER_LABEL,
    val timerRemainingSeconds: Int = 0,
    val timerTotalSeconds: Int = 0,
    val updatedAtEpochMillis: Long = 0L,
) {
    /** Default label constant for [PhoneCompanionSnapshot]. */
    companion object {
        /** Default fallback timer label when none is provided. */
        const val DEFAULT_TIMER_LABEL: String = "Rest Timer"
    }
}

/**
 * Decoded timer completion buzz payload emitted from `:app` over [WearCompanionPaths.TIMER_BUZZ_PATH].
 *
 * @property label Short label identifying the completed timer phase.
 * @property isTimerStillRunning `true` when another countdown phase immediately follows (e.g., guided circuit).
 */
data class PhoneTimerBuzz(
    val label: String = "",
    val isTimerStillRunning: Boolean = false,
)

/**
 * Complete UI and tile presentation state for the SimplyFit Wear OS companion.
 *
 * @property isWorkoutActive `true` when a phone or standalone watch gym session is active.
 * @property isPhoneSynced `true` when [workoutTitle] and session timing originate from `:app`.
 * @property workoutTitle Active session title (e.g., `"Heavy Benchpress"` or `"Gym Session"`).
 * @property sessionStartedAtEpochMillis UTC epoch millisecond session start anchor.
 * @property heartRateBpm Latest live wrist heart rate in BPM, or `null` when unavailable.
 * @property caloriesKcal Accumulated estimated active strength calories in kcal.
 * @property elapsedSeconds Elapsed workout time spent in whole seconds.
 * @property isTimerRunning `true` while a rest or circuit countdown is active on the wrist.
 * @property timerLabel Short label describing the active countdown phase.
 * @property timerRemainingSeconds Remaining countdown seconds before wrist haptic buzz.
 * @property timerTotalSeconds Total duration in seconds of the active countdown.
 * @property timerEndEpochMillis UTC epoch millisecond deadline when the active countdown expires, or `0L`.
 * @property hasSensorPermission `true` when `BODY_SENSORS` has been granted on the watch.
 */
data class WearCompanionState(
    val isWorkoutActive: Boolean = false,
    val isPhoneSynced: Boolean = false,
    val workoutTitle: String = "",
    val sessionStartedAtEpochMillis: Long = 0L,
    val heartRateBpm: Int? = null,
    val caloriesKcal: Int = 0,
    val elapsedSeconds: Long = 0L,
    val isTimerRunning: Boolean = false,
    val timerLabel: String = PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL,
    val timerRemainingSeconds: Int = 0,
    val timerTotalSeconds: Int = 0,
    val timerEndEpochMillis: Long = 0L,
    val hasSensorPermission: Boolean = false,
)

/**
 * Dependency-free JSON codec matching `:app`'s `StrengthCompanionCodec` wire contract.
 */
object WearCompanionCodec {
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
    private const val DEFAULT_ACTION_SECONDS = 15

    /**
     * Parses [rawJson] emitted by `:app` into a [PhoneCompanionSnapshot], or `null` if invalid.
     *
     * @param rawJson UTF-8 JSON string received from Wear Data Layer or `SharedPreferences`.
     */
    fun decodePhoneSnapshot(rawJson: String): PhoneCompanionSnapshot? = runCatching {
        val json = JSONObject(rawJson)
        PhoneCompanionSnapshot(
            isWorkoutActive = json.optBoolean(KEY_WORKOUT_ACTIVE, false),
            workoutTitle = json.optString(KEY_WORKOUT_TITLE, ""),
            startedAtEpochMillis = json.optLong(KEY_STARTED_AT, 0L),
            isTimerRunning = json.optBoolean(KEY_TIMER_RUNNING, false),
            timerLabel = json.optString(KEY_TIMER_LABEL, PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL)
                .ifBlank { PhoneCompanionSnapshot.DEFAULT_TIMER_LABEL },
            timerRemainingSeconds = json.optInt(KEY_TIMER_REMAINING, 0).coerceAtLeast(0),
            timerTotalSeconds = json.optInt(KEY_TIMER_TOTAL, 0).coerceAtLeast(0),
            updatedAtEpochMillis = json.optLong(KEY_UPDATED_AT, 0L),
        )
    }.getOrNull()

    /**
     * Parses a timer completion buzz payload emitted by `:app`, falling back safely on empty payloads.
     *
     * @param bytes Raw UTF-8 JSON bytes from [WearCompanionPaths.TIMER_BUZZ_PATH].
     */
    fun decodeTimerBuzz(bytes: ByteArray): PhoneTimerBuzz {
        val raw = bytes.toString(Charsets.UTF_8)
        return runCatching {
            val json = JSONObject(raw)
            PhoneTimerBuzz(
                label = json.optString(KEY_BUZZ_LABEL, ""),
                isTimerStillRunning = json.optBoolean(KEY_TIMER_STILL_RUNNING, false),
            )
        }.getOrDefault(PhoneTimerBuzz())
    }

    /**
     * Serializes a [WatchTimerAction] command to send to `:app` over `MessageClient`.
     *
     * @param action Command type to execute on `:app`.
     * @param seconds Positive second delta or timer duration.
     */
    fun encodeWatchAction(
        action: WatchTimerAction,
        seconds: Int = DEFAULT_ACTION_SECONDS,
    ): ByteArray = JSONObject()
        .put(KEY_ACTION, action.name)
        .put(KEY_SECONDS, seconds.coerceAtLeast(1))
        .toString()
        .toByteArray(Charsets.UTF_8)
}
