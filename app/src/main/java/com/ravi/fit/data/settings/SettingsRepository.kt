package com.ravi.fit.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Reactive repository contract for reading and mutating user training preferences.
 *
 * @property settingsFlow Continuous stream of validated [UserSettings] snapshots.
 */
interface SettingsRepository {
    /** Emits the latest validated [UserSettings] whenever underlying preferences change. */
    val settingsFlow: Flow<UserSettings>

    /**
     * Adjusts the persisted Zone 2 floor heart rate by [deltaBpm] within valid bounds.
     *
     * @param deltaBpm Signed change in beats per minute to apply to the Zone 2 floor.
     */
    suspend fun updateFloorBpm(deltaBpm: Int)

    /**
     * Adjusts the persisted Zone 2 ceiling heart rate by [deltaBpm] within valid bounds.
     *
     * @param deltaBpm Signed change in beats per minute to apply to the Zone 2 ceiling.
     */
    suspend fun updateCeilingBpm(deltaBpm: Int)

    /**
     * Restores both Zone 2 floor and ceiling heart-rate bounds to their default values.
     */
    suspend fun resetZoneToDefault()

    /**
     * Adjusts the persisted weekly hybrid training session goal by [deltaSessions].
     *
     * @param deltaSessions Signed change in weekly sessions to apply to the adherence goal.
     */
    suspend fun updateWeeklyGoal(deltaSessions: Int)

    /**
     * Updates the active aerobic running progression stage to [stage].
     *
     * @param stage Target [RunningStage] mode to persist.
     */
    suspend fun updateRunningStage(stage: RunningStage)

    /**
     * Updates the preferred Cloud Gemini model preset used by the AI Performance Coach.
     *
     * @param model Target [GeminiCoachModel] preset to persist.
     */
    suspend fun updateCoachModel(model: GeminiCoachModel) {}

    /**
     * Updates the personal athlete background and goal context sent in AI Coach prompts.
     *
     * @param profileSummary Athlete profile description (restores default if blank).
     */
    suspend fun updateAthleteProfileSummary(profileSummary: String) {}

    /**
     * Persists whether the opt-in non-focus-stealing 5-second rest/circuit audio cue is enabled.
     *
     * @param enabled `true` to emit a lightweight 5-second countdown chime without interrupting music.
     */
    suspend fun updateTimerFiveSecondAudioCueEnabled(enabled: Boolean) {}

    /**
     * Updates the persisted [GymExperienceMode] governing exercise substitution breadth.
     *
     * @param mode Target [GymExperienceMode] (`BEGINNER` or `ADVANCED`) to persist.
     */
    suspend fun updateGymExperienceMode(mode: GymExperienceMode) {}

    /**
     * Atomically replaces all persisted user training preferences with a sanitized copy of [settings].
     *
     * @param settings Target [UserSettings] snapshot to validate and persist.
     */
    suspend fun replaceSettings(settings: UserSettings) {}
}

/**
 * Jetpack DataStore Preferences implementation of [SettingsRepository].
 *
 * @property dataStore Backing Preferences [DataStore] used to read and persist settings.
 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    /**
     * Streams sanitized [UserSettings] from [dataStore], falling back to defaults on [IOException].
     */
    override val settingsFlow: Flow<UserSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map(::mapPreferencesToSettings)

    /**
     * Atomically adjusts the Zone 2 floor heart rate by [deltaBpm] and persists the clamped value.
     *
     * @param deltaBpm Signed change in beats per minute to apply to the current Zone 2 floor.
     */
    override suspend fun updateFloorBpm(deltaBpm: Int) {
        dataStore.edit { preferences ->
            val current = mapPreferencesToSettings(preferences)
            val updated = adjustFloorBpm(current = current, deltaBpm = deltaBpm)
            preferences[KEY_ZONE2_FLOOR_BPM] = updated.zone2FloorBpm
            preferences[KEY_ZONE2_CEILING_BPM] = updated.zone2CeilingBpm
        }
    }

    /**
     * Atomically adjusts the Zone 2 ceiling heart rate by [deltaBpm] and persists the clamped value.
     *
     * @param deltaBpm Signed change in beats per minute to apply to the current Zone 2 ceiling.
     */
    override suspend fun updateCeilingBpm(deltaBpm: Int) {
        dataStore.edit { preferences ->
            val current = mapPreferencesToSettings(preferences)
            val updated = adjustCeilingBpm(current = current, deltaBpm = deltaBpm)
            preferences[KEY_ZONE2_FLOOR_BPM] = updated.zone2FloorBpm
            preferences[KEY_ZONE2_CEILING_BPM] = updated.zone2CeilingBpm
        }
    }

    /**
     * Resets Zone 2 floor and ceiling heart rates to [UserSettings.DEFAULT_FLOOR_BPM] and
     * [UserSettings.DEFAULT_CEILING_BPM] while preserving weekly goal and running stage.
     */
    override suspend fun resetZoneToDefault() {
        dataStore.edit { preferences ->
            preferences[KEY_ZONE2_FLOOR_BPM] = UserSettings.DEFAULT_FLOOR_BPM
            preferences[KEY_ZONE2_CEILING_BPM] = UserSettings.DEFAULT_CEILING_BPM
        }
    }

    /**
     * Atomically adjusts the weekly hybrid session target by [deltaSessions] within valid bounds.
     *
     * @param deltaSessions Signed change in weekly sessions to apply to the current goal.
     */
    override suspend fun updateWeeklyGoal(deltaSessions: Int) {
        dataStore.edit { preferences ->
            val current = mapPreferencesToSettings(preferences)
            val updated = adjustWeeklyGoal(current = current, deltaSessions = deltaSessions)
            preferences[KEY_WEEKLY_GOAL_SESSIONS] = updated.weeklyGoalSessions
        }
    }

    /**
     * Persists the selected [RunningStage] by its enum entry name.
     *
     * @param stage Target [RunningStage] mode to store.
     */
    override suspend fun updateRunningStage(stage: RunningStage) {
        dataStore.edit { preferences ->
            preferences[KEY_RUNNING_STAGE] = stage.name
        }
    }

    /**
     * Persists the selected [GeminiCoachModel] by its enum entry name.
     *
     * @param model Target [GeminiCoachModel] preset to store.
     */
    override suspend fun updateCoachModel(model: GeminiCoachModel) {
        dataStore.edit { preferences ->
            preferences[KEY_COACH_MODEL] = model.name
        }
    }

    /**
     * Persists a trimmed athlete profile summary, falling back to [RunCoachContext.DEFAULT_ATHLETE_PROFILE]
     * when [profileSummary] is blank.
     *
     * @param profileSummary User-supplied athlete profile context string.
     */
    override suspend fun updateAthleteProfileSummary(profileSummary: String) {
        val sanitized = profileSummary.trim().ifEmpty { RunCoachContext.DEFAULT_ATHLETE_PROFILE }
        dataStore.edit { preferences ->
            preferences[KEY_ATHLETE_PROFILE_SUMMARY] = sanitized
        }
    }

    /**
     * Persists the opt-in 5-second timer countdown audio cue preference in [dataStore].
     *
     * @param enabled `true` to enable the non-focus-stealing 5-second countdown chime.
     */
    override suspend fun updateTimerFiveSecondAudioCueEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED] = enabled
        }
    }

    /**
     * Persists the selected [GymExperienceMode] by its enum entry name.
     *
     * @param mode Target [GymExperienceMode] to store.
     */
    override suspend fun updateGymExperienceMode(mode: GymExperienceMode) {
        dataStore.edit { preferences ->
            preferences[KEY_GYM_EXPERIENCE_MODE] = mode.name
        }
    }

    /**
     * Atomically writes all 8 validated [UserSettings] fields to [dataStore] in a single edit.
     *
     * @param settings Target [UserSettings] snapshot to sanitize and persist.
     */
    override suspend fun replaceSettings(settings: UserSettings) {
        val sanitized = sanitizeSettings(
            rawFloorBpm = settings.zone2FloorBpm,
            rawCeilingBpm = settings.zone2CeilingBpm,
            rawWeeklyGoal = settings.weeklyGoalSessions,
            stage = settings.runningStage,
            coachModel = settings.coachModel,
            athleteProfileSummary = settings.athleteProfileSummary,
            timerFiveSecondAudioCueEnabled = settings.timerFiveSecondAudioCueEnabled,
            gymExperienceMode = settings.gymExperienceMode,
        )
        dataStore.edit { preferences ->
            preferences[KEY_ZONE2_FLOOR_BPM] = sanitized.zone2FloorBpm
            preferences[KEY_ZONE2_CEILING_BPM] = sanitized.zone2CeilingBpm
            preferences[KEY_WEEKLY_GOAL_SESSIONS] = sanitized.weeklyGoalSessions
            preferences[KEY_RUNNING_STAGE] = sanitized.runningStage.name
            preferences[KEY_COACH_MODEL] = sanitized.coachModel.name
            preferences[KEY_ATHLETE_PROFILE_SUMMARY] = sanitized.athleteProfileSummary
            preferences[KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED] = sanitized.timerFiveSecondAudioCueEnabled
            preferences[KEY_GYM_EXPERIENCE_MODE] = sanitized.gymExperienceMode.name
        }
    }

    /**
     * Converts raw [Preferences] entries into a validated [UserSettings] instance.
     *
     * @param preferences Snapshot of stored DataStore [Preferences] keys and values.
     * @return Sanitized [UserSettings] with defaults applied for any unset keys.
     */
    private fun mapPreferencesToSettings(preferences: Preferences): UserSettings {
        val rawFloor = preferences[KEY_ZONE2_FLOOR_BPM] ?: UserSettings.DEFAULT_FLOOR_BPM
        val rawCeiling = preferences[KEY_ZONE2_CEILING_BPM] ?: UserSettings.DEFAULT_CEILING_BPM
        val rawWeeklyGoal = preferences[KEY_WEEKLY_GOAL_SESSIONS] ?: UserSettings.DEFAULT_WEEKLY_GOAL
        val stage = parseRunningStage(preferences[KEY_RUNNING_STAGE])
        val coachModel = GeminiCoachModel.fromStoredValue(preferences[KEY_COACH_MODEL])
        val profile = preferences[KEY_ATHLETE_PROFILE_SUMMARY] ?: RunCoachContext.DEFAULT_ATHLETE_PROFILE
        val fiveSecondCueEnabled = preferences[KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED] ?: false
        val gymMode = parseGymExperienceMode(preferences[KEY_GYM_EXPERIENCE_MODE])
        return sanitizeSettings(
            rawFloorBpm = rawFloor,
            rawCeilingBpm = rawCeiling,
            rawWeeklyGoal = rawWeeklyGoal,
            stage = stage,
            coachModel = coachModel,
            athleteProfileSummary = profile,
            timerFiveSecondAudioCueEnabled = fiveSecondCueEnabled,
            gymExperienceMode = gymMode,
        )
    }

    /**
     * Safely resolves a persisted [RunningStage] string, defaulting to
     * [RunningStage.BASE_BUILDER_60M] when absent or unrecognized.
     *
     * @param rawStage Stored enum name or `null` if not yet written.
     * @return Matching [RunningStage] entry or [RunningStage.BASE_BUILDER_60M].
     */
    private fun parseRunningStage(rawStage: String?): RunningStage {
        if (rawStage == null) return RunningStage.BASE_BUILDER_60M
        return RunningStage.entries.firstOrNull { it.name == rawStage }
            ?: RunningStage.BASE_BUILDER_60M
    }

    /**
     * Safely resolves a persisted [GymExperienceMode] string, defaulting to
     * [GymExperienceMode.BEGINNER] when absent or unrecognized.
     *
     * @param rawMode Stored enum name or `null` if not yet written.
     * @return Matching [GymExperienceMode] entry or [GymExperienceMode.BEGINNER].
     */
    private fun parseGymExperienceMode(rawMode: String?): GymExperienceMode {
        if (rawMode == null) return GymExperienceMode.BEGINNER
        return GymExperienceMode.entries.firstOrNull { it.name == rawMode }
            ?: GymExperienceMode.BEGINNER
    }

    /**
     * Preference key definitions and [DataStore] factory helper for [DataStoreSettingsRepository].
     */
    companion object {
        /** Base Preferences DataStore name resolving to `fit_user_settings.preferences_pb`. */
        const val DATASTORE_FILE_NAME = "fit_user_settings"

        /** Preferences key storing the Zone 2 lower heart-rate bound in BPM. */
        private val KEY_ZONE2_FLOOR_BPM = intPreferencesKey("zone2_floor_bpm")

        /** Preferences key storing the Zone 2 upper heart-rate bound in BPM. */
        private val KEY_ZONE2_CEILING_BPM = intPreferencesKey("zone2_ceiling_bpm")

        /** Preferences key storing the target weekly hybrid session count. */
        private val KEY_WEEKLY_GOAL_SESSIONS = intPreferencesKey("weekly_goal_sessions")

        /** Preferences key storing the serialized [RunningStage] enum entry name. */
        private val KEY_RUNNING_STAGE = stringPreferencesKey("running_stage")

        /** Preferences key storing the selected [GeminiCoachModel] enum entry name. */
        private val KEY_COACH_MODEL = stringPreferencesKey("gemini_coach_model")

        /** Preferences key storing the athlete profile & goal context passed to the AI Coach. */
        private val KEY_ATHLETE_PROFILE_SUMMARY = stringPreferencesKey("athlete_profile_summary")

        /** Preferences key storing whether the opt-in 5-second timer countdown audio cue is enabled. */
        private val KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED =
            booleanPreferencesKey("timer_five_second_audio_cue_enabled")

        /** Preferences key storing the serialized [GymExperienceMode] enum entry name. */
        private val KEY_GYM_EXPERIENCE_MODE = stringPreferencesKey("gym_experience_mode")

        /**
         * Creates a Preferences [DataStore] backed by `fit_user_settings.preferences_pb` in the
         * application's datastore directory.
         *
         * @param context Android [Context] used to resolve the application datastore file path.
         * @return Configured [DataStore] of [Preferences] for user training settings.
         */
        fun createDataStore(context: Context): DataStore<Preferences> {
            val appContext = context.applicationContext ?: context
            return PreferenceDataStoreFactory.create {
                appContext.preferencesDataStoreFile(DATASTORE_FILE_NAME)
            }
        }
    }
}
