package com.ravi.fit.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.feedback.GitHubTokenVault
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Unidirectional UI state snapshot combining persisted training settings, Health Connect status,
 * and non-sensitive AI Coach key-vault status.
 *
 * @property settings Current validated [UserSettings] for Zone 2 bounds, weekly goal, stage, and AI Coach model.
 * @property healthPermissions Current [HealthPermissionState] reflecting SDK readiness and granted scopes.
 * @property apiKeyVaultStatus Non-sensitive [ApiKeyVaultStatus] showing whether a Gemini key is configured.
 * @property gitHubTokenVaultStatus Non-sensitive [ApiKeyVaultStatus] showing whether a feedback GitHub PAT is configured.
 */
data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val healthPermissions: HealthPermissionState = HealthPermissionState(),
    val apiKeyVaultStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
    val gitHubTokenVaultStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
)

/**
 * Presentation state holder coordinating training settings updates, Health Connect permissions,
 * encrypted on-device Gemini API key management, and encrypted feedback GitHub PAT storage.
 *
 * @property settingsRepository Repository backing persisted Zone 2, weekly goal, stage, and coach preferences.
 * @property healthConnectManager Coordinator managing Health Connect availability and permission state.
 * @property apiKeyVault Optional encrypted [ApiKeyVault] storing the Gemini API key on device.
 * @property gitHubTokenVault Optional encrypted [GitHubTokenVault] storing the feedback GitHub PAT on device.
 * @property ioDispatcher Coroutine dispatcher executing blocking AndroidKeyStore vault operations.
 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val healthConnectManager: HealthConnectManager,
    private val apiKeyVault: ApiKeyVault? = null,
    private val gitHubTokenVault: GitHubTokenVault? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val fallbackVaultFlow = MutableStateFlow(ApiKeyVaultStatus())
    private val fallbackGitHubVaultFlow = MutableStateFlow(ApiKeyVaultStatus())

    /** Combined stream of [SettingsUiState] observed by the app shell and feature screens. */
    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        healthConnectManager.permissionState,
        apiKeyVault?.statusFlow ?: fallbackVaultFlow,
        gitHubTokenVault?.statusFlow ?: fallbackGitHubVaultFlow,
    ) { settings, healthPermissions, vaultStatus, gitHubVaultStatus ->
        SettingsUiState(
            settings = settings,
            healthPermissions = healthPermissions,
            apiKeyVaultStatus = vaultStatus,
            gitHubTokenVaultStatus = gitHubVaultStatus,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            healthPermissions = healthConnectManager.permissionState.value,
            apiKeyVaultStatus = apiKeyVault?.statusFlow?.value ?: ApiKeyVaultStatus(),
            gitHubTokenVaultStatus = gitHubTokenVault?.statusFlow?.value ?: ApiKeyVaultStatus(),
        ),
    )

    /**
     * Adjusts the Zone 2 floor heart rate by [deltaBpm] beats per minute.
     *
     * @param deltaBpm Signed heart-rate step to apply to the Zone 2 floor bound.
     */
    fun adjustFloorBpm(deltaBpm: Int) {
        viewModelScope.launch {
            settingsRepository.updateFloorBpm(deltaBpm)
        }
    }

    /**
     * Adjusts the Zone 2 ceiling heart rate by [deltaBpm] beats per minute.
     *
     * @param deltaBpm Signed heart-rate step to apply to the Zone 2 ceiling bound.
     */
    fun adjustCeilingBpm(deltaBpm: Int) {
        viewModelScope.launch {
            settingsRepository.updateCeilingBpm(deltaBpm)
        }
    }

    /**
     * Restores both Zone 2 floor and ceiling heart-rate bounds to default physiological values.
     */
    fun resetZoneToDefault() {
        viewModelScope.launch {
            settingsRepository.resetZoneToDefault()
        }
    }

    /**
     * Adjusts the weekly hybrid training session target by [deltaSessions].
     *
     * @param deltaSessions Signed session count step to apply to the weekly adherence goal.
     */
    fun adjustWeeklyGoal(deltaSessions: Int) {
        viewModelScope.launch {
            settingsRepository.updateWeeklyGoal(deltaSessions)
        }
    }

    /**
     * Persists [stage] as the active two-stage aerobic running mode.
     *
     * @param stage Target [RunningStage] selected by the user.
     */
    fun selectRunningStage(stage: RunningStage) {
        viewModelScope.launch {
            settingsRepository.updateRunningStage(stage)
        }
    }

    /**
     * Persists [model] as the active Cloud Gemini model preset for workout analysis.
     *
     * @param model Target [GeminiCoachModel] preset selected by the user.
     */
    fun selectCoachModel(model: GeminiCoachModel) {
        viewModelScope.launch {
            settingsRepository.updateCoachModel(model)
        }
    }

    /**
     * Persists [profileSummary] as the athlete background & goal context sent in coach prompts.
     *
     * @param profileSummary Athlete profile description entered in Settings.
     */
    fun saveAthleteProfile(profileSummary: String) {
        viewModelScope.launch {
            settingsRepository.updateAthleteProfileSummary(profileSummary)
        }
    }

    /**
     * Persists whether the opt-in 5-second timer countdown audio cue is enabled.
     *
     * @param enabled `true` to enable the non-focus-stealing 5-second countdown cue.
     */
    fun setTimerFiveSecondAudioCueEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateTimerFiveSecondAudioCueEnabled(enabled)
        }
    }

    /**
     * Persists [mode] as the active strength exercise substitution experience level.
     *
     * @param mode Target [GymExperienceMode] (`BEGINNER` or `ADVANCED`) selected by the user.
     */
    fun selectGymExperienceMode(mode: GymExperienceMode) {
        viewModelScope.launch {
            settingsRepository.updateGymExperienceMode(mode)
        }
    }

    /**
     * Encrypts and stores [rawApiKey] in [apiKeyVault] off the main thread without writing to DataStore or logs.
     *
     * @param rawApiKey Raw Gemini API key pasted by the user.
     */
    fun saveGeminiApiKey(rawApiKey: String) {
        val vault = apiKeyVault ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { vault.saveUserApiKey(rawApiKey) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                }
        }
    }

    /**
     * Deletes any user-saved encrypted Gemini API key from [apiKeyVault] off the main thread.
     */
    fun clearGeminiApiKey() {
        val vault = apiKeyVault ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { vault.clearUserApiKey() }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                }
        }
    }

    /**
     * Encrypts and stores [rawToken] in [gitHubTokenVault] off the main thread for direct feedback
     * GitHub issue submission without writing plaintext secrets to DataStore or logs.
     *
     * @param rawToken Fine-grained GitHub Personal Access Token pasted in Settings.
     */
    fun saveGitHubFeedbackToken(rawToken: String) {
        val vault = gitHubTokenVault ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { vault.saveUserToken(rawToken) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                }
        }
    }

    /**
     * Deletes any user-saved encrypted GitHub feedback token from [gitHubTokenVault].
     */
    fun clearGitHubFeedbackToken() {
        val vault = gitHubTokenVault ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { vault.clearUserToken() }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                }
        }
    }

    /**
     * Re-queries Health Connect SDK availability and currently granted permissions.
     */
    fun refreshHealthPermissions() {
        viewModelScope.launch {
            healthConnectManager.refreshPermissionState()
        }
    }

    /**
     * Records the updated set of [granted] Health Connect permissions after a runtime dialog result.
     *
     * @param granted Set of Health Connect permission strings granted by the user.
     */
    fun onHealthPermissionsResult(granted: Set<String>) {
        healthConnectManager.onPermissionsResult(granted)
    }

    /**
     * Factory builder for constructing [SettingsViewModel] without reflection or DI frameworks.
     */
    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] wired to [settingsRepository], [healthConnectManager],
         * optional [apiKeyVault], and optional [gitHubTokenVault].
         *
         * @param settingsRepository Repository providing persisted [UserSettings].
         * @param healthConnectManager Coordinator providing [HealthPermissionState] updates.
         * @param apiKeyVault Optional encrypted [ApiKeyVault] for Gemini API key storage.
         * @param gitHubTokenVault Optional encrypted [GitHubTokenVault] for GitHub feedback PAT storage.
         * @return Configured [ViewModelProvider.Factory] for [SettingsViewModel].
         */
        fun factory(
            settingsRepository: SettingsRepository,
            healthConnectManager: HealthConnectManager,
            apiKeyVault: ApiKeyVault? = null,
            gitHubTokenVault: GitHubTokenVault? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    healthConnectManager = healthConnectManager,
                    apiKeyVault = apiKeyVault,
                    gitHubTokenVault = gitHubTokenVault,
                )
            }
        }
    }
}
