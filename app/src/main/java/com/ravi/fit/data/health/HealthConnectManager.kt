package com.ravi.fit.data.health

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

/**
 * Coordinates Health Connect availability checks, permission state updates, and system intents.
 *
 * @property gateway Underlying gateway used to query SDK readiness and granted permissions.
 */
class HealthConnectManager(
    private val gateway: HealthConnectGateway,
) {
    private val _permissionState = MutableStateFlow(HealthPermissionState())

    /** Reactive stream of the current [HealthPermissionState] observed by onboarding and settings UI. */
    val permissionState: StateFlow<HealthPermissionState> = _permissionState.asStateFlow()

    /**
     * Queries Health Connect availability and granted permissions safely, updating [permissionState].
     */
    suspend fun refreshPermissionState(): HealthPermissionState {
        val availability = resolveAvailabilitySafely()
        val granted = fetchGrantedPermissionsSafely(availability)
        return _permissionState.updateAndGet { current ->
            current.copy(
                availability = availability,
                grantedPermissions = granted,
            )
        }
    }

    /**
     * Applies the result of a runtime Health Connect permission request to [permissionState].
     *
     * Non-empty grants are unioned with existing grants so requesting only missing permissions does
     * not drop previously granted scopes; an empty result clears grants while preserving availability.
     *
     * @param grantedPermissions Newly granted Health Connect permission strings returned by the system dialog.
     */
    fun onPermissionsResult(grantedPermissions: Set<String>): HealthPermissionState {
        return _permissionState.updateAndGet { current ->
            val updatedAvailability = resolveAvailabilityFromResult(
                currentAvailability = current.availability,
                grantedPermissions = grantedPermissions,
            )
            val updatedGrants = if (grantedPermissions.isEmpty()) {
                emptySet()
            } else {
                current.grantedPermissions + grantedPermissions
            }
            current.copy(
                availability = updatedAvailability,
                grantedPermissions = updatedGrants,
            )
        }
    }

    /**
     * Resolves SDK availability without propagating unexpected IPC or provider lookup exceptions.
     */
    private fun resolveAvailabilitySafely(): HealthConnectAvailability {
        return try {
            gateway.checkAvailability()
        } catch (_: Exception) {
            HealthConnectAvailability.NOT_SUPPORTED
        }
    }

    /**
     * Queries granted permissions when [availability] is [HealthConnectAvailability.AVAILABLE], guarding against IPC errors.
     *
     * @param availability Verified Health Connect SDK readiness status.
     */
    private suspend fun fetchGrantedPermissionsSafely(
        availability: HealthConnectAvailability,
    ): Set<String> {
        if (availability != HealthConnectAvailability.AVAILABLE) {
            return emptySet()
        }
        return try {
            gateway.getGrantedPermissions()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            emptySet()
        }
    }

    /**
     * Preserves existing SDK availability unless a non-empty permission grant confirms [HealthConnectAvailability.AVAILABLE].
     *
     * @param currentAvailability Previously cached Health Connect SDK status.
     * @param grantedPermissions Permission strings returned from the permission request contract.
     */
    private fun resolveAvailabilityFromResult(
        currentAvailability: HealthConnectAvailability,
        grantedPermissions: Set<String>,
    ): HealthConnectAvailability {
        if (grantedPermissions.isNotEmpty()) {
            return HealthConnectAvailability.AVAILABLE
        }
        return currentAvailability
    }

    /**
     * Factory helpers for Health Connect permission contracts, system settings, and Play Store intents.
     */
    companion object {
        private const val PLAY_STORE_MARKET_URI_PREFIX: String = "market://details?id="

        /**
         * Creates the official [ActivityResultContract] for requesting a set of Health Connect permissions.
         */
        fun createPermissionRequestContract(): ActivityResultContract<Set<String>, Set<String>> {
            return PermissionController.createRequestPermissionResultContract()
        }

        /**
         * Builds an [Intent] that opens the Android Health Connect system settings screen.
         */
        fun buildHealthConnectSettingsIntent(): Intent {
            return Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        }

        /**
         * Builds an [Intent] directing the user to install or update Health Connect from Google Play.
         */
        fun buildPlayStoreInstallIntent(): Intent {
            val marketUri = Uri.parse(
                "$PLAY_STORE_MARKET_URI_PREFIX${AndroidHealthConnectGateway.PROVIDER_PACKAGE_NAME}",
            )
            return Intent(Intent.ACTION_VIEW, marketUri)
        }
    }
}
