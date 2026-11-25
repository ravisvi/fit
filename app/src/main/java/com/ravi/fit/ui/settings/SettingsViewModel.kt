package com.ravi.fit.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Unidirectional UI state snapshot combining persisted training settings and Health Connect status.
 *
 * @property settings Current validated [UserSettings] for Zone 2 bounds, weekly goal, and running stage.
 * @property healthPermissions Current [HealthPermissionState] reflecting SDK readiness and granted scopes.
 */
data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val healthPermissions: HealthPermissionState = HealthPermissionState(),
)

/**
 * Presentation state holder coordinating training settings updates and Health Connect permissions.
 *
 * @property settingsRepository Repository backing persisted Zone 2, weekly goal, and stage preferences.
 * @property healthConnectManager Coordinator managing Health Connect availability and permission state.
 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val healthConnectManager: HealthConnectManager,
) : ViewModel() {

    /** Combined stream of [SettingsUiState] observed by the app shell and feature screens. */
    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        healthConnectManager.permissionState,
    ) { settings, healthPermissions ->
        SettingsUiState(
            settings = settings,
            healthPermissions = healthPermissions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            healthPermissions = healthConnectManager.permissionState.value,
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
         * Creates a [ViewModelProvider.Factory] wired to [settingsRepository] and [healthConnectManager].
         *
         * @param settingsRepository Repository providing persisted [UserSettings].
         * @param healthConnectManager Coordinator providing [HealthPermissionState] updates.
         * @return Configured [ViewModelProvider.Factory] for [SettingsViewModel].
         */
        fun factory(
            settingsRepository: SettingsRepository,
            healthConnectManager: HealthConnectManager,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    healthConnectManager = healthConnectManager,
                )
            }
        }
    }
}
