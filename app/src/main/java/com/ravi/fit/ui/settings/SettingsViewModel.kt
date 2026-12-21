package com.ravi.fit.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.GeminiModelsResult
import com.ravi.fit.data.feedback.GitHubTokenVault
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.sync.CLOUD_SYNC_UNAVAILABLE_MESSAGE
import com.ravi.fit.data.sync.CloudAuthGateway
import com.ravi.fit.data.sync.GoogleSignInResult
import com.ravi.fit.data.sync.RoomFirestoreSyncEngine
import com.ravi.fit.data.sync.SyncState
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Testable sync boundary consumed by [SettingsViewModel] so cloud sign-in and sync state
 * transitions can be verified in pure JVM unit tests without constructing Room or Firestore.
 */
interface CloudSyncCoordinator {
    /** Observable [SyncState] emitted by the backing replica engine. */
    val syncState: StateFlow<SyncState>

    /** Executes a single bidirectional sync pass for [userId]. */
    suspend fun syncNow(userId: String?): SyncState
}

/**
 * Presentation snapshot for the optional Firebase Cloud Sync Settings card.
 *
 * @property isAvailable `true` when Firebase is initialized and runtime OAuth config is present.
 * @property isSignedIn `true` when a Google/Firebase user session is active.
 * @property accountLabel Masked display label for the signed-in account, or `null` when signed out.
 * @property syncState Current [SyncState] reported by the background Firestore replica engine.
 * @property isSigningIn `true` while a Credential Manager sign-in request is in flight.
 * @property statusMessage Optional safe status or error message shown inline in the card.
 */
data class CloudSyncUiState(
    val isAvailable: Boolean = false,
    val isSignedIn: Boolean = false,
    val accountLabel: String? = null,
    val syncState: SyncState = SyncState.SignedOut,
    val isSigningIn: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * Presentation snapshot for the dynamic Cloud Gemini model dropdown in Settings.
 *
 * @property options Ordered selectable [GeminiModelOption] list always headed by `Auto (Latest)`.
 * @property selectedModelId Active model ID (`"auto"` or concrete backend Gemini slug).
 * @property isRefreshing `true` while `GET /v1beta/models` is actively loading.
 * @property statusMessage Optional concise refresh result or offline fallback notice.
 */
data class AvailableModelsUiState(
    val options: List<GeminiModelOption> = GeminiModelOption.DEFAULT_FALLBACK_OPTIONS,
    val selectedModelId: String = GeminiModelOption.AUTO_MODEL_ID,
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * Unidirectional UI state snapshot combining persisted training settings, Health Connect status,
 * non-sensitive AI Coach key-vault status, dynamic available models, and optional Cloud Sync status.
 *
 * @property settings Current validated [UserSettings] for Zone 2 bounds, weekly goal, stage, and AI Coach model.
 * @property healthPermissions Current [HealthPermissionState] reflecting SDK readiness and granted scopes.
 * @property apiKeyVaultStatus Non-sensitive [ApiKeyVaultStatus] showing whether a Gemini key is configured.
 * @property gitHubTokenVaultStatus Non-sensitive [ApiKeyVaultStatus] showing whether a feedback GitHub PAT is configured.
 * @property cloudSync Current [CloudSyncUiState] for optional Firebase Google Sign-In & Firestore backup.
 * @property availableModels Current [AvailableModelsUiState] driving the dynamic Gemini model dropdown.
 */
data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val healthPermissions: HealthPermissionState = HealthPermissionState(),
    val apiKeyVaultStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
    val gitHubTokenVaultStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
    val cloudSync: CloudSyncUiState = CloudSyncUiState(),
    val availableModels: AvailableModelsUiState = AvailableModelsUiState(),
)

/**
 * Internal refresh state holder for dynamic Gemini model discovery.
 *
 * @property isRefreshing `true` while a network fetch is in flight.
 * @property statusMessage Latest user-facing status note or `null`.
 */
private data class ModelsRefreshState(
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * Presentation state holder coordinating training settings updates, Health Connect permissions,
 * encrypted on-device Gemini API key management, dynamic Gemini model discovery, encrypted feedback
 * GitHub PAT storage, and optional Firebase Cloud Sync.
 *
 * @property settingsRepository Repository backing persisted Zone 2, weekly goal, stage, and coach preferences.
 * @property healthConnectManager Coordinator managing Health Connect availability and permission state.
 * @property apiKeyVault Optional encrypted [ApiKeyVault] storing the Gemini API key on device.
 * @property gitHubTokenVault Optional encrypted [GitHubTokenVault] storing the feedback GitHub PAT on device.
 * @property cloudAuthGateway Optional [CloudAuthGateway] managing Google Sign-In and Firebase Auth.
 * @property cloudSyncCoordinator Optional [CloudSyncCoordinator] running local-first Firestore sync passes.
 * @property ioDispatcher Coroutine dispatcher executing blocking AndroidKeyStore vault operations.
 * @property geminiCoachClient Optional [GeminiCoachClient] querying `/v1beta/models` dynamically.
 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val healthConnectManager: HealthConnectManager,
    private val apiKeyVault: ApiKeyVault? = null,
    private val gitHubTokenVault: GitHubTokenVault? = null,
    private val cloudAuthGateway: CloudAuthGateway? = null,
    private val cloudSyncCoordinator: CloudSyncCoordinator? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val geminiCoachClient: GeminiCoachClient? = apiKeyVault?.let { GeminiCoachClient(it) },
) : ViewModel() {

    private val fallbackVaultFlow = MutableStateFlow(ApiKeyVaultStatus())
    private val fallbackGitHubVaultFlow = MutableStateFlow(ApiKeyVaultStatus())
    private val fallbackSyncStateFlow = MutableStateFlow<SyncState>(SyncState.SignedOut)

    private val cloudAuthState = MutableStateFlow(buildInitialCloudSyncState(cloudAuthGateway))
    private val modelsRefreshState = MutableStateFlow(ModelsRefreshState())

    /** Combined stream of [SettingsUiState] observed by the app shell and feature screens. */
    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        healthConnectManager.permissionState,
        apiKeyVault?.statusFlow ?: fallbackVaultFlow,
        gitHubTokenVault?.statusFlow ?: fallbackGitHubVaultFlow,
        combine(
            combine(
                cloudAuthState,
                cloudSyncCoordinator?.syncState ?: fallbackSyncStateFlow,
            ) { authState, engineSyncState ->
                authState.copy(
                    syncState = if (authState.isSignedIn) engineSyncState else SyncState.SignedOut,
                )
            },
            modelsRefreshState,
        ) { cloudSync, refreshState -> cloudSync to refreshState },
    ) { settings, healthPermissions, vaultStatus, gitHubVaultStatus, (cloudSync, refreshState) ->
        SettingsUiState(
            settings = settings,
            healthPermissions = healthPermissions,
            apiKeyVaultStatus = vaultStatus,
            gitHubTokenVaultStatus = gitHubVaultStatus,
            cloudSync = cloudSync,
            availableModels = buildAvailableModelsUiState(settings = settings, refreshState = refreshState),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            healthPermissions = healthConnectManager.permissionState.value,
            apiKeyVaultStatus = apiKeyVault?.statusFlow?.value ?: ApiKeyVaultStatus(),
            gitHubTokenVaultStatus = gitHubTokenVault?.statusFlow?.value ?: ApiKeyVaultStatus(),
            cloudSync = cloudAuthState.value.copy(
                syncState = if (cloudAuthState.value.isSignedIn) {
                    cloudSyncCoordinator?.syncState?.value ?: SyncState.Idle()
                } else {
                    SyncState.SignedOut
                },
            ),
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
     * Persists [modelId] (`"auto"` or any backend Gemini slug) as the active Cloud Gemini model.
     *
     * @param modelId Selected model identifier from the dynamic dropdown.
     */
    fun selectCoachModelId(modelId: String) {
        viewModelScope.launch {
            settingsRepository.updateSelectedCoachModelId(modelId)
        }
    }

    /**
     * Fetches live `generateContent`-capable Gemini models from `/v1beta/models` using the
     * active on-device API key and caches them locally in DataStore, degrading gracefully
     * when offline or unconfigured.
     */
    fun refreshAvailableModels() {
        if (modelsRefreshState.value.isRefreshing) return
        val client = geminiCoachClient
        if (client == null || apiKeyVault == null) {
            modelsRefreshState.value = ModelsRefreshState(
                isRefreshing = false,
                statusMessage = NO_KEY_REFRESH_MESSAGE,
            )
            return
        }
        modelsRefreshState.value = ModelsRefreshState(isRefreshing = true, statusMessage = null)
        viewModelScope.launch {
            val apiKey = runCatching {
                withContext(ioDispatcher) { apiKeyVault.resolveActiveApiKey().orEmpty() }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                ""
            }
            if (apiKey.isBlank()) {
                modelsRefreshState.value = ModelsRefreshState(
                    isRefreshing = false,
                    statusMessage = NO_KEY_REFRESH_MESSAGE,
                )
                return@launch
            }
            when (val result = client.fetchAvailableModels(apiKey)) {
                is GeminiModelsResult.Success -> {
                    val discoveredModels = result.models.filterNot { it.isAuto }
                    settingsRepository.updateCachedCoachModels(discoveredModels)
                    modelsRefreshState.value = ModelsRefreshState(
                        isRefreshing = false,
                        statusMessage = "Loaded ${discoveredModels.size} Gemini models",
                    )
                }
                is GeminiModelsResult.Fallback -> {
                    modelsRefreshState.value = ModelsRefreshState(
                        isRefreshing = false,
                        statusMessage = result.reason,
                    )
                }
            }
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
     * Launches Google Sign-In via Credential Manager using [activityContext] and immediately
     * triggers a local-first Firestore sync pass (`syncNow(uid)`) on success.
     *
     * Degrades cleanly with [CLOUD_SYNC_UNAVAILABLE_MESSAGE] when Firebase is not configured.
     *
     * @param activityContext Activity-scoped [Context] hosting the Google account picker.
     */
    fun signInWithGoogle(activityContext: Context) {
        val gateway = cloudAuthGateway
        if (gateway == null || !gateway.isAvailable) {
            cloudAuthState.update { state ->
                state.copy(
                    isAvailable = false,
                    isSigningIn = false,
                    statusMessage = CLOUD_SYNC_UNAVAILABLE_MESSAGE,
                )
            }
            return
        }
        cloudAuthState.update { state ->
            state.copy(isSigningIn = true, statusMessage = null)
        }
        viewModelScope.launch {
            when (val result = gateway.signInWithGoogle(activityContext)) {
                is GoogleSignInResult.Success -> {
                    cloudAuthState.update { state ->
                        state.copy(
                            isAvailable = true,
                            isSignedIn = true,
                            accountLabel = result.accountLabel,
                            isSigningIn = false,
                            statusMessage = null,
                        )
                    }
                    cloudSyncCoordinator?.syncNow(result.userId)
                }
                GoogleSignInResult.Unavailable -> {
                    cloudAuthState.update { state ->
                        state.copy(
                            isAvailable = false,
                            isSigningIn = false,
                            statusMessage = CLOUD_SYNC_UNAVAILABLE_MESSAGE,
                        )
                    }
                }
                GoogleSignInResult.Cancelled -> {
                    cloudAuthState.update { state ->
                        state.copy(isSigningIn = false, statusMessage = null)
                    }
                }
                is GoogleSignInResult.Error -> {
                    cloudAuthState.update { state ->
                        state.copy(
                            isSigningIn = false,
                            statusMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    /**
     * Triggers an immediate bidirectional Firestore sync pass for the active signed-in user.
     */
    fun syncCloudNow() {
        val gateway = cloudAuthGateway ?: return
        if (!gateway.isAvailable) return
        val uid = gateway.currentUserId ?: return
        viewModelScope.launch {
            cloudSyncCoordinator?.syncNow(uid)
        }
    }

    /**
     * Signs out of Firebase Auth and resets Cloud Sync UI state without wiping local Room data.
     */
    fun signOutFromCloud() {
        val gateway = cloudAuthGateway ?: return
        viewModelScope.launch {
            gateway.signOut()
            cloudAuthState.update { state ->
                state.copy(
                    isSignedIn = false,
                    accountLabel = null,
                    isSigningIn = false,
                    statusMessage = null,
                )
            }
            cloudSyncCoordinator?.syncNow(null)
        }
    }

    /**
     * Factory builder for constructing [SettingsViewModel] without reflection or DI frameworks.
     */
    companion object {
        private const val NO_KEY_REFRESH_MESSAGE: String =
            "Add a Gemini API key to load live models (showing defaults)."

        private fun buildAvailableModelsUiState(
            settings: UserSettings,
            refreshState: ModelsRefreshState,
        ): AvailableModelsUiState {
            val baseOptions = if (settings.cachedCoachModels.isNotEmpty()) {
                listOf(GeminiModelOption.AUTO) + settings.cachedCoachModels
            } else {
                GeminiModelOption.DEFAULT_FALLBACK_OPTIONS
            }
            val selectedId = settings.selectedCoachModelId.ifBlank { GeminiModelOption.AUTO_MODEL_ID }
            val resolvedOptions = if (baseOptions.any { it.modelId.equals(selectedId, ignoreCase = true) }) {
                baseOptions
            } else {
                baseOptions + GeminiModelOption(
                    modelId = selectedId,
                    displayLabel = selectedId,
                    description = "Selected model",
                    isAuto = false,
                )
            }
            return AvailableModelsUiState(
                options = resolvedOptions.distinctBy { it.modelId },
                selectedModelId = selectedId,
                isRefreshing = refreshState.isRefreshing,
                statusMessage = refreshState.statusMessage,
            )
        }

        private fun buildInitialCloudSyncState(gateway: CloudAuthGateway?): CloudSyncUiState {
            if (gateway == null || !gateway.isAvailable) {
                return CloudSyncUiState(
                    isAvailable = false,
                    statusMessage = CLOUD_SYNC_UNAVAILABLE_MESSAGE,
                )
            }
            val uid = gateway.currentUserId
            return CloudSyncUiState(
                isAvailable = true,
                isSignedIn = !uid.isNullOrBlank(),
                accountLabel = if (!uid.isNullOrBlank()) gateway.currentAccountLabel else null,
            )
        }

        /**
         * Creates a [ViewModelProvider.Factory] wired to [settingsRepository], [healthConnectManager],
         * optional [apiKeyVault], optional [gitHubTokenVault], and optional Firebase Cloud Sync collaborators.
         *
         * @param settingsRepository Repository providing persisted [UserSettings].
         * @param healthConnectManager Coordinator providing [HealthPermissionState] updates.
         * @param apiKeyVault Optional encrypted [ApiKeyVault] for Gemini API key storage.
         * @param gitHubTokenVault Optional encrypted [GitHubTokenVault] for GitHub feedback PAT storage.
         * @param cloudAuthGateway Optional [CloudAuthGateway] for Google Sign-In.
         * @param syncEngine Optional [RoomFirestoreSyncEngine] for offline-first Firestore sync.
         * @return Configured [ViewModelProvider.Factory] for [SettingsViewModel].
         */
        fun factory(
            settingsRepository: SettingsRepository,
            healthConnectManager: HealthConnectManager,
            apiKeyVault: ApiKeyVault? = null,
            gitHubTokenVault: GitHubTokenVault? = null,
            cloudAuthGateway: CloudAuthGateway? = null,
            syncEngine: RoomFirestoreSyncEngine? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val coordinator = syncEngine?.let { engine ->
                    object : CloudSyncCoordinator {
                        override val syncState: StateFlow<SyncState> = engine.syncState
                        override suspend fun syncNow(userId: String?): SyncState = engine.syncNow(userId)
                    }
                }
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    healthConnectManager = healthConnectManager,
                    apiKeyVault = apiKeyVault,
                    gitHubTokenVault = gitHubTokenVault,
                    cloudAuthGateway = cloudAuthGateway,
                    cloudSyncCoordinator = coordinator,
                )
            }
        }
    }
}
