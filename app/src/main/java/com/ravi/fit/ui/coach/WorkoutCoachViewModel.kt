package com.ravi.fit.ui.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachRepository
import com.ravi.fit.data.ai.GeminiCoachResult
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.WorkoutCoachContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Unidirectional UI state snapshot for the unified Running + Strength Cloud Gemini Coach.
 *
 * @property threadsByWorkoutKey Persisted coach messages indexed by `workoutKey`.
 * @property loadingWorkoutKeys Set of `workoutKey`s currently awaiting a Gemini API response.
 * @property errorsByWorkoutKey Latest actionable error message per `workoutKey`, if any.
 * @property apiKeyStatus Non-sensitive readiness status of the Gemini API key vault.
 * @property activeModel Selected [GeminiCoachModel] from user settings.
 * @property athleteProfileSummary Persisted personal goal/context summary passed into coach prompts.
 */
data class CoachUiState(
    val threadsByWorkoutKey: Map<String, List<CoachChatMessage>> = emptyMap(),
    val loadingWorkoutKeys: Set<String> = emptySet(),
    val errorsByWorkoutKey: Map<String, String> = emptyMap(),
    val apiKeyStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
    val activeModel: GeminiCoachModel = GeminiCoachModel.GEMINI_2_5_PRO,
    val athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
) {
    /**
     * Resolves chronological messages for [context], merging any alias session keys for deduplicated runs.
     *
     * @param context Target [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     */
    fun messagesFor(context: WorkoutCoachContext): List<CoachChatMessage> {
        val keys = when (context) {
            is RunCoachContext -> context.candidateWorkoutKeys
            else -> listOf(context.workoutKey)
        }
        return keys
            .flatMap { key -> threadsByWorkoutKey[key].orEmpty() }
            .distinctBy { msg -> msg.id to msg.createdAtEpochMillis }
            .sortedWith(compareBy<CoachChatMessage> { it.createdAtEpochMillis }.thenBy { it.id })
    }

    /**
     * Returns `true` when [context]'s workout thread is actively awaiting a Gemini response.
     *
     * @param context Target [WorkoutCoachContext].
     */
    fun isLoading(context: WorkoutCoachContext): Boolean = context.workoutKey in loadingWorkoutKeys

    /**
     * Returns the latest error message for [context], or `null` when healthy.
     *
     * @param context Target [WorkoutCoachContext].
     */
    fun errorFor(context: WorkoutCoachContext): String? = errorsByWorkoutKey[context.workoutKey]
}

/**
 * Presentation state holder orchestrating Cloud Gemini workout analysis and multi-turn Q&A chat
 * across both Running (`RunCoachContext`) and Strength (`StrengthCoachContext`) sessions.
 *
 * @property coachRepository Repository managing persisted Room threads and Gemini HTTPS calls.
 * @property settingsRepository Repository supplying the selected [GeminiCoachModel] and athlete profile.
 * @property apiKeyVault Vault exposing reactive [ApiKeyVaultStatus].
 */
class CoachViewModel(
    private val coachRepository: CoachRepository,
    private val settingsRepository: SettingsRepository,
    private val apiKeyVault: ApiKeyVault,
) : ViewModel() {

    private val loadingKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    private val errorsMapFlow = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Reactive [CoachUiState] stream observed by `WorkoutCoachCard` on Run and Strength screens. */
    val uiState: StateFlow<CoachUiState> = combine(
        coachRepository.observeThreadsByWorkoutKey(),
        loadingKeysFlow,
        errorsMapFlow,
        apiKeyVault.statusFlow,
        settingsRepository.settingsFlow,
        ::assembleCoachUiState,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = CoachUiState(apiKeyStatus = apiKeyVault.statusFlow.value),
    )

    /**
     * Triggers an initial full-workout coaching diagnosis or sends a custom [prompt] for [context].
     *
     * @param context Active [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param prompt Custom follow-up question, or default initial workout analysis prompt.
     */
    fun askCoach(
        context: WorkoutCoachContext,
        prompt: String = CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT,
    ) {
        val key = context.workoutKey
        if (key in loadingKeysFlow.value) return
        loadingKeysFlow.update { current -> current + key }
        errorsMapFlow.update { current -> current - key }
        viewModelScope.launch {
            try {
                val modelId = uiState.value.activeModel.modelId
                val enrichedContext = applyAthleteProfile(context, uiState.value.athleteProfileSummary)
                val outcome = coachRepository.sendCoachPrompt(
                    context = enrichedContext,
                    userPrompt = prompt,
                    modelId = modelId,
                )
                if (outcome is GeminiCoachResult.Failure) {
                    errorsMapFlow.update { current -> current + (key to outcome.userMessage) }
                }
            } finally {
                loadingKeysFlow.update { current -> current - key }
            }
        }
    }

    /**
     * Clears persisted chat messages and any active error banner for [context].
     *
     * @param context Workout whose coach conversation should be reset.
     */
    fun clearThread(context: WorkoutCoachContext) {
        errorsMapFlow.update { current -> current - context.workoutKey }
        viewModelScope.launch {
            coachRepository.clearWorkoutThread(context)
        }
    }

    /**
     * Copies the user's persisted [athleteProfile] into [context] prior to prompt construction.
     *
     * @param context Base [WorkoutCoachContext] from the screen.
     * @param athleteProfile Active athlete profile summary from [UserSettings].
     */
    private fun applyAthleteProfile(
        context: WorkoutCoachContext,
        athleteProfile: String,
    ): WorkoutCoachContext = when (context) {
        is RunCoachContext -> context.copy(athleteProfileSummary = athleteProfile)
        is StrengthCoachContext -> context.copy(athleteProfileSummary = athleteProfile)
    }

    /**
     * Combines Room threads, in-flight loading flags, errors, vault status, and settings into [CoachUiState].
     *
     * @param threads Persisted threads keyed by `workoutKey`.
     * @param loadingKeys Set of `workoutKey`s with active requests.
     * @param errors Error messages keyed by `workoutKey`.
     * @param apiKeyStatus Current [ApiKeyVaultStatus] snapshot.
     * @param settings Current [UserSettings] supplying model and athlete profile.
     */
    private fun assembleCoachUiState(
        threads: Map<String, List<CoachChatMessage>>,
        loadingKeys: Set<String>,
        errors: Map<String, String>,
        apiKeyStatus: ApiKeyVaultStatus,
        settings: UserSettings,
    ): CoachUiState = CoachUiState(
        threadsByWorkoutKey = threads,
        loadingWorkoutKeys = loadingKeys,
        errorsByWorkoutKey = errors,
        apiKeyStatus = apiKeyStatus,
        activeModel = settings.coachModel,
        athleteProfileSummary = settings.athleteProfileSummary,
    )

    /**
     * Factory builder for constructing [CoachViewModel] without reflection or DI frameworks.
     */
    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] wired to [coachRepository], [settingsRepository], and [apiKeyVault].
         *
         * @param coachRepository Repository handling persisted coach chats and Gemini calls.
         * @param settingsRepository Repository providing model and athlete profile settings.
         * @param apiKeyVault Encrypted API key vault exposing readiness status.
         */
        fun factory(
            coachRepository: CoachRepository,
            settingsRepository: SettingsRepository,
            apiKeyVault: ApiKeyVault,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CoachViewModel(
                    coachRepository = coachRepository,
                    settingsRepository = settingsRepository,
                    apiKeyVault = apiKeyVault,
                )
            }
        }
    }
}
