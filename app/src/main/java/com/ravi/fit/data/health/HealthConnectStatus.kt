package com.ravi.fit.data.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord

/**
 * Represents the installation and readiness state of the Android Health Connect SDK on the device.
 */
enum class HealthConnectAvailability {
    /** Health Connect is installed, supported, and ready to read or write health records. */
    AVAILABLE,

    /** Health Connect is supported on this device, but the provider package requires an update or installation. */
    UPDATE_REQUIRED,

    /** Health Connect is not supported or unavailable on the current device profile. */
    NOT_SUPPORTED,
}

/**
 * Defines all Android Health Connect permission strings required by Fit in `v0`.
 */
object HealthConnectPermissions {
    /** Permission to read completed exercise sessions (such as Fitbit runs on Pixel Watch 3). */
    val READ_EXERCISE: String = HealthPermission.getReadPermission(ExerciseSessionRecord::class)

    /** Permission to read heart rate samples for Zone 2 time-in-zone and cardiac drift analysis. */
    val READ_HEART_RATE: String = HealthPermission.getReadPermission(HeartRateRecord::class)

    /** Permission to read run distance records synced to Health Connect. */
    val READ_DISTANCE: String = HealthPermission.getReadPermission(DistanceRecord::class)

    /** Permission to read speed samples for Aerobic Efficiency Factor (`Speed ÷ HR`) calculation. */
    val READ_SPEED: String = HealthPermission.getReadPermission(SpeedRecord::class)

    /** Permission to read step cadence samples for running form and run-vs-walk split analysis. */
    val READ_STEPS: String = HealthPermission.getReadPermission(StepsCadenceRecord::class)

    /** Permission to read elevation gain records so uphill effort is factored into drift analysis. */
    val READ_ELEVATION_GAINED: String = HealthPermission.getReadPermission(ElevationGainedRecord::class)

    /** Permission to write completed strength and timed-circuit workouts to Health Connect. */
    val WRITE_EXERCISE: String = HealthPermission.getWritePermission(ExerciseSessionRecord::class)

    /** Optional permission to write Strength-only watch HR samples alongside completed lifts. */
    val WRITE_HEART_RATE: String = HealthPermission.getWritePermission(HeartRateRecord::class)

    /** Complete set of Health Connect permissions requested during onboarding and settings checks. */
    val REQUIRED_PERMISSIONS: Set<String> = setOf(
        READ_EXERCISE,
        READ_HEART_RATE,
        READ_DISTANCE,
        READ_SPEED,
        READ_STEPS,
        READ_ELEVATION_GAINED,
        WRITE_EXERCISE,
    )
}

/**
 * Immutable UI and domain snapshot of Android Health Connect SDK availability and granted permissions.
 *
 * @property availability Current SDK installation and readiness status on the Pixel phone.
 * @property grantedPermissions Set of Health Connect permission strings currently granted by the user.
 * @property requiredPermissions Set of Health Connect permission strings required for full app functionality.
 */
data class HealthPermissionState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.NOT_SUPPORTED,
    val grantedPermissions: Set<String> = emptySet(),
    val requiredPermissions: Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS,
) {
    /** Indicates whether the Health Connect SDK is ready to service permission and record requests. */
    val isAvailable: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE

    /** Indicates whether Health Connect is available and every required permission has been granted. */
    val allPermissionsGranted: Boolean
        get() = isAvailable && grantedPermissions.containsAll(requiredPermissions)

    /** Computes the subset of [requiredPermissions] that have not yet been granted by the user. */
    val missingPermissions: Set<String>
        get() = requiredPermissions - grantedPermissions
}
