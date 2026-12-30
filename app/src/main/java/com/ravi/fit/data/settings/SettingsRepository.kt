package com.ravi.fit.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.domain.coach.RunCoachContext
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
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
     * Updates the selected dynamic Cloud Gemini model ID (`"auto"` or concrete backend slug).
     *
     * @param modelId Target Gemini model identifier to persist.
     */
    suspend fun updateSelectedCoachModelId(modelId: String) {}

    /**
     * Caches backend-discovered [models] locally in DataStore for offline dropdown availability.
     * Never synced to Firestore.
     *
     * @param models Ordered [GeminiModelOption] list returned by Gemini `/v1beta/models`.
     */
    suspend fun updateCachedCoachModels(models: List<GeminiModelOption>) {}

    /**
     * Returns the UTC epoch millisecond timestamp of the latest local [UserSettings] edit,
     * or `0L` if settings have not been modified or synced locally.
     */
    suspend fun getSettingsUpdatedAtEpochMillis(): Long = 0L

    /**
     * Atomically applies a synced [UserSettings] snapshot from cloud backup together with its
     * [updatedAtEpochMillis] timestamp, returning `true` when persisted atomically.
     *
     * @param settings Validated [UserSettings] snapshot received from cloud backup.
     * @param updatedAtEpochMillis Remote modification timestamp in UTC epoch milliseconds.
     */
    suspend fun applySyncedSettings(
        settings: UserSettings,
        updatedAtEpochMillis: Long,
    ): Boolean = false
}

/**
 * Jetpack DataStore Preferences implementation of [SettingsRepository].
 *
 * @property dataStore Backing Preferences [DataStore] used to read and persist settings.
 * @property clockMillis Clock provider returning current UTC epoch milliseconds for edit stamps.
 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val clockMillis: () -> Long = System::currentTimeMillis,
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
        editWithTimestamp { preferences ->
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
        editWithTimestamp { preferences ->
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
        editWithTimestamp { preferences ->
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
        editWithTimestamp { preferences ->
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
        editWithTimestamp { preferences ->
            preferences[KEY_RUNNING_STAGE] = stage.name
        }
    }

    /**
     * Persists the selected [GeminiCoachModel] by its enum entry name and syncs [KEY_SELECTED_COACH_MODEL_ID].
     *
     * @param model Target [GeminiCoachModel] preset to store.
     */
    override suspend fun updateCoachModel(model: GeminiCoachModel) {
        editWithTimestamp { preferences ->
            preferences[KEY_COACH_MODEL] = model.name
            preferences[KEY_SELECTED_COACH_MODEL_ID] = model.modelId
        }
    }

    /**
     * Persists the selected dynamic model ID (`"auto"` or any concrete backend Gemini slug) and
     * keeps [KEY_COACH_MODEL] aligned for backwards-compatible consumers.
     *
     * @param modelId Target Gemini model identifier to store.
     */
    override suspend fun updateSelectedCoachModelId(modelId: String) {
        val sanitizedId = sanitizeDynamicModelId(modelId)
        val mappedPreset = GeminiCoachModel.fromModelId(sanitizedId)
        editWithTimestamp { preferences ->
            preferences[KEY_SELECTED_COACH_MODEL_ID] = sanitizedId
            preferences[KEY_COACH_MODEL] = mappedPreset.name
        }
    }

    /**
     * Encodes and stores non-auto [models] locally in DataStore so the dynamic dropdown remains
     * populated offline across app restarts.
     *
     * @param models Ordered [GeminiModelOption] list fetched from `/v1beta/models`.
     */
    override suspend fun updateCachedCoachModels(models: List<GeminiModelOption>) {
        val encoded = encodeCachedModels(models)
        dataStore.edit { preferences ->
            if (encoded.isEmpty()) {
                preferences.remove(KEY_CACHED_COACH_MODELS)
            } else {
                preferences[KEY_CACHED_COACH_MODELS] = encoded
            }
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
        editWithTimestamp { preferences ->
            preferences[KEY_ATHLETE_PROFILE_SUMMARY] = sanitized
        }
    }

    /**
     * Persists the opt-in 5-second timer countdown audio cue preference in [dataStore].
     *
     * @param enabled `true` to enable the non-focus-stealing 5-second countdown chime.
     */
    override suspend fun updateTimerFiveSecondAudioCueEnabled(enabled: Boolean) {
        editWithTimestamp { preferences ->
            preferences[KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED] = enabled
        }
    }

    /**
     * Persists the selected [GymExperienceMode] by its enum entry name.
     *
     * @param mode Target [GymExperienceMode] to store.
     */
    override suspend fun updateGymExperienceMode(mode: GymExperienceMode) {
        editWithTimestamp { preferences ->
            preferences[KEY_GYM_EXPERIENCE_MODE] = mode.name
        }
    }

    /**
     * Reads the persisted UTC epoch millisecond timestamp of the latest local settings edit, or `0L`.
     */
    override suspend fun getSettingsUpdatedAtEpochMillis(): Long {
        val preferences = dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()
        return preferences[KEY_SETTINGS_UPDATED_AT_EPOCH_MILLIS] ?: DEFAULT_TIMESTAMP_MILLIS
    }

    /**
     * Atomically writes all synced [settings] fields (including [UserSettings.selectedCoachModelId])
     * together with [updatedAtEpochMillis] so restored cloud preferences are not treated as newer
     * local edits on subsequent syncs and stale local model overrides do not shadow synced settings.
     *
     * @param settings Sanitized [UserSettings] received from Firestore.
     * @param updatedAtEpochMillis Remote modification timestamp in UTC epoch milliseconds.
     */
    override suspend fun applySyncedSettings(
        settings: UserSettings,
        updatedAtEpochMillis: Long,
    ): Boolean {
        val sanitized = sanitizeSettings(
            rawFloorBpm = settings.zone2FloorBpm,
            rawCeilingBpm = settings.zone2CeilingBpm,
            rawWeeklyGoal = settings.weeklyGoalSessions,
            stage = settings.runningStage,
            coachModel = settings.coachModel,
            athleteProfileSummary = settings.athleteProfileSummary,
            timerFiveSecondAudioCueEnabled = settings.timerFiveSecondAudioCueEnabled,
            gymExperienceMode = settings.gymExperienceMode,
            selectedCoachModelId = settings.selectedCoachModelId,
        )
        dataStore.edit { preferences ->
            preferences[KEY_ZONE2_FLOOR_BPM] = sanitized.zone2FloorBpm
            preferences[KEY_ZONE2_CEILING_BPM] = sanitized.zone2CeilingBpm
            preferences[KEY_WEEKLY_GOAL_SESSIONS] = sanitized.weeklyGoalSessions
            preferences[KEY_RUNNING_STAGE] = sanitized.runningStage.name
            preferences[KEY_COACH_MODEL] = sanitized.coachModel.name
            preferences[KEY_SELECTED_COACH_MODEL_ID] = sanitized.selectedCoachModelId
            preferences[KEY_ATHLETE_PROFILE_SUMMARY] = sanitized.athleteProfileSummary
            preferences[KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED] = sanitized.timerFiveSecondAudioCueEnabled
            preferences[KEY_GYM_EXPERIENCE_MODE] = sanitized.gymExperienceMode.name
            preferences[KEY_SETTINGS_UPDATED_AT_EPOCH_MILLIS] =
                updatedAtEpochMillis.coerceAtLeast(DEFAULT_TIMESTAMP_MILLIS)
        }
        return true
    }

    /**
     * Applies [transform] to [dataStore] while stamping a monotonic local modification timestamp.
     *
     * @param transform Mutation block updating preference keys.
     */
    private suspend fun editWithTimestamp(transform: (MutablePreferences) -> Unit) {
        dataStore.edit { preferences ->
            transform(preferences)
            val previousTs = preferences[KEY_SETTINGS_UPDATED_AT_EPOCH_MILLIS] ?: DEFAULT_TIMESTAMP_MILLIS
            preferences[KEY_SETTINGS_UPDATED_AT_EPOCH_MILLIS] = maxOf(clockMillis(), previousTs + TIMESTAMP_STEP_MILLIS)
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
        val rawCoachModel = preferences[KEY_COACH_MODEL]
        val coachModel = GeminiCoachModel.fromStoredValue(rawCoachModel)
        val rawSelectedModelId = preferences[KEY_SELECTED_COACH_MODEL_ID]
        val selectedModelId = when {
            !rawSelectedModelId.isNullOrBlank() -> rawSelectedModelId
            !rawCoachModel.isNullOrBlank() && coachModel != GeminiCoachModel.GEMINI_2_5_PRO -> coachModel.modelId
            else -> GeminiModelOption.AUTO_MODEL_ID
        }
        val cachedModels = decodeCachedModels(preferences[KEY_CACHED_COACH_MODELS])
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
            selectedCoachModelId = selectedModelId,
            cachedCoachModels = cachedModels,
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

        /** Preferences key storing the selected dynamic Gemini model ID (`"auto"` or slug). */
        private val KEY_SELECTED_COACH_MODEL_ID = stringPreferencesKey("selected_coach_model_id")

        /** Preferences key storing escaped cached backend [GeminiModelOption] rows locally. */
        private val KEY_CACHED_COACH_MODELS = stringPreferencesKey("cached_coach_models")

        /** Preferences key storing the UTC epoch millis timestamp of the latest settings edit. */
        private val KEY_SETTINGS_UPDATED_AT_EPOCH_MILLIS =
            longPreferencesKey("settings_updated_at_epoch_millis")

        /** Default timestamp returned before any local edit or cloud settings sync occurs. */
        private const val DEFAULT_TIMESTAMP_MILLIS: Long = 0L

        /** Minimum 1ms increment keeping sequential edits strictly monotonic under fast clocks. */
        private const val TIMESTAMP_STEP_MILLIS: Long = 1L

        private const val MODEL_RECORD_SEPARATOR: String = "\n"
        private const val MODEL_FIELD_SEPARATOR: String = "\t"
        private const val ESCAPE_CHAR: String = "\\"
        private const val EXPECTED_MODEL_FIELDS: Int = 3

        /**
         * Encodes non-auto [models] into a pure-Kotlin delimited string for DataStore persistence
         * without relying on Android-only `org.json` in pure JVM unit tests.
         *
         * @param models List of [GeminiModelOption] entries to serialize.
         */
        internal fun encodeCachedModels(models: List<GeminiModelOption>): String {
            return models
                .asSequence()
                .filter { option -> !option.isAuto && isSafeDynamicModelId(option.modelId) }
                .distinctBy { option -> option.modelId }
                .joinToString(MODEL_RECORD_SEPARATOR) { option ->
                    listOf(
                        escapeField(option.modelId.trim().removePrefix("models/")),
                        escapeField(option.displayLabel.trim().ifEmpty { option.modelId }),
                        escapeField(option.description.trim()),
                    ).joinToString(MODEL_FIELD_SEPARATOR)
                }
        }

        /**
         * Decodes [rawEncoded] into a validated list of non-auto [GeminiModelOption]s.
         *
         * @param rawEncoded Serialized model cache string from DataStore, or `null`.
         */
        internal fun decodeCachedModels(rawEncoded: String?): List<GeminiModelOption> {
            if (rawEncoded.isNullOrBlank()) return emptyList()
            return rawEncoded
                .split(MODEL_RECORD_SEPARATOR)
                .mapNotNull { line ->
                    if (line.isBlank()) return@mapNotNull null
                    val fields = line.split(MODEL_FIELD_SEPARATOR)
                    if (fields.size < EXPECTED_MODEL_FIELDS) return@mapNotNull null
                    val modelId = unescapeField(fields[0]).trim()
                    if (!isSafeDynamicModelId(modelId) ||
                        modelId.equals(GeminiModelOption.AUTO_MODEL_ID, ignoreCase = true)
                    ) {
                        return@mapNotNull null
                    }
                    val displayLabel = unescapeField(fields[1]).trim().ifEmpty { modelId }
                    val description = unescapeField(fields[2]).trim()
                    GeminiModelOption(
                        modelId = modelId,
                        displayLabel = displayLabel,
                        description = description,
                        isAuto = false,
                    )
                }
                .distinctBy { option -> option.modelId }
        }

        private fun escapeField(value: String): String = value
            .replace(ESCAPE_CHAR, "\\\\")
            .replace(MODEL_FIELD_SEPARATOR, "\\t")
            .replace(MODEL_RECORD_SEPARATOR, "\\n")
            .replace("\r", "")

        private fun unescapeField(value: String): String {
            val result = StringBuilder(value.length)
            var index = 0
            while (index < value.length) {
                val current = value[index]
                if (current == '\\' && index + 1 < value.length) {
                    when (val next = value[index + 1]) {
                        '\\' -> {
                            result.append('\\')
                            index += 2
                            continue
                        }
                        't' -> {
                            result.append('\t')
                            index += 2
                            continue
                        }
                        'n' -> {
                            result.append('\n')
                            index += 2
                            continue
                        }
                        else -> result.append(current)
                    }
                } else {
                    result.append(current)
                }
                index++
            }
            return result.toString()
        }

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
