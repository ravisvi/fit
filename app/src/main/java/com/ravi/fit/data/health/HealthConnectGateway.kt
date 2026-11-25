package com.ravi.fit.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient

/**
 * Thin boundary over Android Health Connect SDK status and permission queries for testability.
 */
interface HealthConnectGateway {
    /**
     * Queries whether the Health Connect SDK is available, needs an update, or is unsupported.
     */
    fun checkAvailability(): HealthConnectAvailability

    /**
     * Returns the set of Health Connect permission strings currently granted to this application.
     */
    suspend fun getGrantedPermissions(): Set<String>
}

/**
 * Production [HealthConnectGateway] backed by [HealthConnectClient] on Android.
 *
 * @property context Android context used to resolve the Health Connect SDK status and client instance.
 */
class AndroidHealthConnectGateway(
    private val context: Context,
) : HealthConnectGateway {

    /**
     * Checks the current [HealthConnectClient] SDK status for [PROVIDER_PACKAGE_NAME].
     */
    override fun checkAvailability(): HealthConnectAvailability {
        val targetContext = context.applicationContext ?: context
        val sdkStatus = HealthConnectClient.getSdkStatus(targetContext, PROVIDER_PACKAGE_NAME)
        return mapSdkStatus(sdkStatus)
    }

    /**
     * Fetches the currently granted Health Connect permissions, or an empty set when unavailable.
     */
    override suspend fun getGrantedPermissions(): Set<String> {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            return emptySet()
        }
        val targetContext = context.applicationContext ?: context
        return HealthConnectClient.getOrCreate(targetContext)
            .permissionController
            .getGrantedPermissions()
    }

    /**
     * Maps raw [HealthConnectClient] status codes into domain [HealthConnectAvailability] values.
     *
     * @param sdkStatus Integer status constant returned by [HealthConnectClient.getSdkStatus].
     */
    private fun mapSdkStatus(sdkStatus: Int): HealthConnectAvailability {
        return when (sdkStatus) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                HealthConnectAvailability.UPDATE_REQUIRED
            }
            else -> HealthConnectAvailability.NOT_SUPPORTED
        }
    }

    /**
     * Shared provider constants for resolving the Google Health Connect system/Play package.
     */
    companion object {
        /** Package identifier of the Android Health Connect provider on Pixel devices. */
        const val PROVIDER_PACKAGE_NAME: String = "com.google.android.apps.healthdata"
    }
}
