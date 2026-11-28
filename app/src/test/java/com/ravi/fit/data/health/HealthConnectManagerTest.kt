package com.ravi.fit.data.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * JVM unit tests covering [HealthConnectPermissions], [HealthPermissionState], and [HealthConnectManager].
 */
class HealthConnectManagerTest {

    /**
     * Verifies that [HealthConnectPermissions.REQUIRED_PERMISSIONS] contains the exact 7 read/write permissions.
     */
    @Test
    fun requiredPermissions_containsExactSevenReadAndWriteHealthPermissions() {
        val expectedReadExercise = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
        val expectedReadHeartRate = HealthPermission.getReadPermission(HeartRateRecord::class)
        val expectedReadDistance = HealthPermission.getReadPermission(DistanceRecord::class)
        val expectedReadSpeed = HealthPermission.getReadPermission(SpeedRecord::class)
        val expectedReadSteps = HealthPermission.getReadPermission(StepsCadenceRecord::class)
        val expectedReadElevation = HealthPermission.getReadPermission(ElevationGainedRecord::class)
        val expectedWriteExercise = HealthPermission.getWritePermission(ExerciseSessionRecord::class)

        assertEquals(expectedReadExercise, HealthConnectPermissions.READ_EXERCISE)
        assertEquals(expectedReadHeartRate, HealthConnectPermissions.READ_HEART_RATE)
        assertEquals(expectedReadDistance, HealthConnectPermissions.READ_DISTANCE)
        assertEquals(expectedReadSpeed, HealthConnectPermissions.READ_SPEED)
        assertEquals(expectedReadSteps, HealthConnectPermissions.READ_STEPS)
        assertEquals(expectedReadElevation, HealthConnectPermissions.READ_ELEVATION_GAINED)
        assertEquals(expectedWriteExercise, HealthConnectPermissions.WRITE_EXERCISE)

        val expectedSet = setOf(
            expectedReadExercise,
            expectedReadHeartRate,
            expectedReadDistance,
            expectedReadSpeed,
            expectedReadSteps,
            expectedReadElevation,
            expectedWriteExercise,
        )
        assertEquals(EXPECTED_REQUIRED_PERMISSION_COUNT, HealthConnectPermissions.REQUIRED_PERMISSIONS.size)
        assertEquals(expectedSet, HealthConnectPermissions.REQUIRED_PERMISSIONS)
    }

    /**
     * Verifies default [HealthPermissionState] flags when Health Connect is [HealthConnectAvailability.NOT_SUPPORTED].
     */
    @Test
    fun permissionState_defaultNotSupported_reportsUnavailableAndAllPermissionsMissing() {
        val state = HealthPermissionState()

        assertStateSnapshot(
            state = state,
            expectedAvailability = HealthConnectAvailability.NOT_SUPPORTED,
            expectedGranted = emptySet(),
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthPermissionState] flags when [HealthConnectAvailability.UPDATE_REQUIRED] has partial permissions.
     */
    @Test
    fun permissionState_updateRequiredWithPartialPermissions_reportsUnavailableAndComputesMissing() {
        val state = HealthPermissionState(
            availability = HealthConnectAvailability.UPDATE_REQUIRED,
            grantedPermissions = SAMPLE_PARTIAL_PERMISSIONS,
        )

        assertStateSnapshot(
            state = state,
            expectedAvailability = HealthConnectAvailability.UPDATE_REQUIRED,
            expectedGranted = SAMPLE_PARTIAL_PERMISSIONS,
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = SAMPLE_MISSING_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthPermissionState] flags when [HealthConnectAvailability.AVAILABLE] has partial permissions.
     */
    @Test
    fun permissionState_availableWithPartialPermissions_reportsAvailableButNotAllGranted() {
        val state = HealthPermissionState(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = SAMPLE_PARTIAL_PERMISSIONS,
        )

        assertStateSnapshot(
            state = state,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = SAMPLE_PARTIAL_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = SAMPLE_MISSING_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthPermissionState] flags when [HealthConnectAvailability.AVAILABLE] has all required permissions.
     */
    @Test
    fun permissionState_availableWithAllRequiredPermissions_reportsAvailableAndAllGranted() {
        val state = HealthPermissionState(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )

        assertStateSnapshot(
            state = state,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = true,
            expectedMissing = emptySet(),
        )
    }

    /**
     * Verifies [HealthPermissionState.allPermissionsGranted] stays false whenever availability is not `AVAILABLE`.
     */
    @Test
    fun permissionState_unavailableEvenWithAllRequiredPermissions_reportsAllPermissionsGrantedFalse() {
        val notSupportedWithAllGrants = HealthPermissionState(
            availability = HealthConnectAvailability.NOT_SUPPORTED,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
        val updateRequiredWithAllGrants = HealthPermissionState(
            availability = HealthConnectAvailability.UPDATE_REQUIRED,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )

        assertStateSnapshot(
            state = notSupportedWithAllGrants,
            expectedAvailability = HealthConnectAvailability.NOT_SUPPORTED,
            expectedGranted = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = emptySet(),
        )
        assertStateSnapshot(
            state = updateRequiredWithAllGrants,
            expectedAvailability = HealthConnectAvailability.UPDATE_REQUIRED,
            expectedGranted = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = emptySet(),
        )
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] updates state for partial and full grants when available.
     */
    @Test
    fun refreshPermissionState_whenAvailableWithPartialThenFullPermissions_updatesStateAccurately() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = SAMPLE_PARTIAL_PERMISSIONS,
        )
        val manager = HealthConnectManager(gateway)

        val partialState = manager.refreshPermissionState()
        assertManagerState(
            manager = manager,
            returnedState = partialState,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = SAMPLE_PARTIAL_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = SAMPLE_MISSING_PERMISSIONS,
        )

        gateway.grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS
        val fullState = manager.refreshPermissionState()
        assertManagerState(
            manager = manager,
            returnedState = fullState,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = true,
            expectedMissing = emptySet(),
        )
        assertEquals(2, gateway.getGrantedPermissionsCallCount)
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] clears grants without querying permissions when unsupported.
     */
    @Test
    fun refreshPermissionState_whenNotSupported_clearsGrantedPermissionsWithoutQueryingGateway() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.NOT_SUPPORTED,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            permissionsFailure = IllegalStateException("Permissions must not be queried when unsupported"),
        )
        val manager = HealthConnectManager(gateway)
        manager.onPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)

        val refreshedState = manager.refreshPermissionState()

        assertEquals(0, gateway.getGrantedPermissionsCallCount)
        assertManagerState(
            manager = manager,
            returnedState = refreshedState,
            expectedAvailability = HealthConnectAvailability.NOT_SUPPORTED,
            expectedGranted = emptySet(),
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] clears grants without querying permissions when update required.
     */
    @Test
    fun refreshPermissionState_whenUpdateRequired_clearsGrantedPermissionsWithoutQueryingGateway() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.UPDATE_REQUIRED,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            permissionsFailure = IllegalStateException("Permissions must not be queried when update required"),
        )
        val manager = HealthConnectManager(gateway)
        manager.onPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)

        val refreshedState = manager.refreshPermissionState()

        assertEquals(0, gateway.getGrantedPermissionsCallCount)
        assertManagerState(
            manager = manager,
            returnedState = refreshedState,
            expectedAvailability = HealthConnectAvailability.UPDATE_REQUIRED,
            expectedGranted = emptySet(),
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] falls back to `NOT_SUPPORTED` if availability lookup throws.
     */
    @Test
    fun refreshPermissionState_whenAvailabilityLookupThrows_fallsBackToNotSupportedSafely() = runTest {
        val gateway = FakeHealthConnectGateway(
            availabilityFailure = SecurityException("Provider lookup failed"),
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
        val manager = HealthConnectManager(gateway)

        val refreshedState = manager.refreshPermissionState()

        assertEquals(1, gateway.checkAvailabilityCallCount)
        assertEquals(0, gateway.getGrantedPermissionsCallCount)
        assertManagerState(
            manager = manager,
            returnedState = refreshedState,
            expectedAvailability = HealthConnectAvailability.NOT_SUPPORTED,
            expectedGranted = emptySet(),
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] catches IPC/runtime exceptions and keeps `AVAILABLE` safely.
     */
    @Test
    fun refreshPermissionState_whenGetGrantedPermissionsThrowsRuntimeException_preservesAvailableWithEmptySet() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            permissionsFailure = IllegalStateException("Simulated Health Connect binder IPC failure"),
        )
        val manager = HealthConnectManager(gateway)
        manager.onPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)

        val refreshedState = manager.refreshPermissionState()

        assertEquals(1, gateway.getGrantedPermissionsCallCount)
        assertManagerState(
            manager = manager,
            returnedState = refreshedState,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = emptySet(),
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies [HealthConnectManager.refreshPermissionState] rethrows [CancellationException] without mutating state.
     */
    @Test
    fun refreshPermissionState_whenGetGrantedPermissionsThrowsCancellationException_rethrowsCancellation() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            permissionsFailure = CancellationException("Parent coroutine cancelled"),
        )
        val manager = HealthConnectManager(gateway)
        val priorState = manager.onPermissionsResult(SAMPLE_PARTIAL_PERMISSIONS)

        try {
            manager.refreshPermissionState()
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertEquals("Parent coroutine cancelled", expected.message)
        }

        assertEquals(priorState, manager.permissionState.value)
    }

    /**
     * Verifies [HealthConnectManager.onPermissionsResult] immediately promotes availability to `AVAILABLE` on non-empty grants.
     */
    @Test
    fun onPermissionsResult_withNonEmptyPermissions_promotesAvailabilityToAvailableImmediately() = runTest {
        val gateway = FakeHealthConnectGateway(availability = HealthConnectAvailability.UPDATE_REQUIRED)
        val manager = HealthConnectManager(gateway)
        manager.refreshPermissionState()

        val partialResultState = manager.onPermissionsResult(SAMPLE_PARTIAL_PERMISSIONS)
        assertManagerState(
            manager = manager,
            returnedState = partialResultState,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = SAMPLE_PARTIAL_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = SAMPLE_MISSING_PERMISSIONS,
        )

        val fullResultState = manager.onPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)
        assertManagerState(
            manager = manager,
            returnedState = fullResultState,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = HealthConnectPermissions.REQUIRED_PERMISSIONS,
            expectedIsAvailable = true,
            expectedAllGranted = true,
            expectedMissing = emptySet(),
        )
        assertEquals(0, gateway.getGrantedPermissionsCallCount)
    }

    /**
     * Verifies [HealthConnectManager.onPermissionsResult] preserves current availability when an empty set is returned.
     */
    @Test
    fun onPermissionsResult_withEmptyPermissions_clearsGrantsAndPreservesCurrentAvailability() = runTest {
        val gateway = FakeHealthConnectGateway(availability = HealthConnectAvailability.UPDATE_REQUIRED)
        val manager = HealthConnectManager(gateway)
        manager.refreshPermissionState()

        val stillUpdateRequired = manager.onPermissionsResult(emptySet())
        assertManagerState(
            manager = manager,
            returnedState = stillUpdateRequired,
            expectedAvailability = HealthConnectAvailability.UPDATE_REQUIRED,
            expectedGranted = emptySet(),
            expectedIsAvailable = false,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )

        manager.onPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)
        val revokedWhileAvailable = manager.onPermissionsResult(emptySet())
        assertManagerState(
            manager = manager,
            returnedState = revokedWhileAvailable,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = emptySet(),
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
    }

    /**
     * Verifies B30: a non-empty partial grant from requesting missing scopes unions with
     * previously granted permissions rather than dropping earlier grants.
     */
    @Test
    fun onPermissionsResult_withIncrementalPartialGrant_unionsWithExistingGrantedPermissions() = runTest {
        val gateway = FakeHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = setOf(HealthConnectPermissions.READ_EXERCISE),
        )
        val manager = HealthConnectManager(gateway)
        manager.refreshPermissionState()

        val updated = manager.onPermissionsResult(setOf(HealthConnectPermissions.READ_DISTANCE))

        val expectedGranted = setOf(
            HealthConnectPermissions.READ_EXERCISE,
            HealthConnectPermissions.READ_DISTANCE,
        )
        assertManagerState(
            manager = manager,
            returnedState = updated,
            expectedAvailability = HealthConnectAvailability.AVAILABLE,
            expectedGranted = expectedGranted,
            expectedIsAvailable = true,
            expectedAllGranted = false,
            expectedMissing = HealthConnectPermissions.REQUIRED_PERMISSIONS - expectedGranted,
        )
    }

    /**
     * Verifies that [returnedState] matches [manager]'s live [HealthConnectManager.permissionState] and expected flags.
     *
     * @param manager Manager holding the reactive [HealthPermissionState] stream.
     * @param returnedState Snapshot returned directly from a manager call.
     * @param expectedAvailability Expected [HealthConnectAvailability] status.
     * @param expectedGranted Expected set of granted Health Connect permission strings.
     * @param expectedIsAvailable Expected value of [HealthPermissionState.isAvailable].
     * @param expectedAllGranted Expected value of [HealthPermissionState.allPermissionsGranted].
     * @param expectedMissing Expected value of [HealthPermissionState.missingPermissions].
     */
    private fun assertManagerState(
        manager: HealthConnectManager,
        returnedState: HealthPermissionState,
        expectedAvailability: HealthConnectAvailability,
        expectedGranted: Set<String>,
        expectedIsAvailable: Boolean,
        expectedAllGranted: Boolean,
        expectedMissing: Set<String>,
    ) {
        assertEquals(returnedState, manager.permissionState.value)
        assertStateSnapshot(
            state = returnedState,
            expectedAvailability = expectedAvailability,
            expectedGranted = expectedGranted,
            expectedIsAvailable = expectedIsAvailable,
            expectedAllGranted = expectedAllGranted,
            expectedMissing = expectedMissing,
        )
    }

    /**
     * Verifies all computed flags and permission sets on a [HealthPermissionState] snapshot.
     *
     * @param state Snapshot under verification.
     * @param expectedAvailability Expected [HealthConnectAvailability] status.
     * @param expectedGranted Expected set of granted Health Connect permission strings.
     * @param expectedIsAvailable Expected value of [HealthPermissionState.isAvailable].
     * @param expectedAllGranted Expected value of [HealthPermissionState.allPermissionsGranted].
     * @param expectedMissing Expected value of [HealthPermissionState.missingPermissions].
     */
    private fun assertStateSnapshot(
        state: HealthPermissionState,
        expectedAvailability: HealthConnectAvailability,
        expectedGranted: Set<String>,
        expectedIsAvailable: Boolean,
        expectedAllGranted: Boolean,
        expectedMissing: Set<String>,
    ) {
        assertEquals(expectedAvailability, state.availability)
        assertEquals(expectedGranted, state.grantedPermissions)
        assertEquals(expectedIsAvailable, state.isAvailable)
        assertEquals(expectedAllGranted, state.allPermissionsGranted)
        assertEquals(expectedMissing, state.missingPermissions)
    }

    /**
     * Shared permission subsets used across [HealthConnectManagerTest] scenarios.
     */
    companion object {
        /** Expected total count of required Health Connect permissions in `v0`. */
        private const val EXPECTED_REQUIRED_PERMISSION_COUNT: Int = 7

        /** Partial subset of [HealthConnectPermissions.REQUIRED_PERMISSIONS] representing an incomplete grant. */
        private val SAMPLE_PARTIAL_PERMISSIONS: Set<String> = setOf(
            HealthConnectPermissions.READ_EXERCISE,
            HealthConnectPermissions.READ_HEART_RATE,
        )

        /** Complement of [SAMPLE_PARTIAL_PERMISSIONS] expected in [HealthPermissionState.missingPermissions]. */
        private val SAMPLE_MISSING_PERMISSIONS: Set<String> = setOf(
            HealthConnectPermissions.READ_DISTANCE,
            HealthConnectPermissions.READ_SPEED,
            HealthConnectPermissions.READ_STEPS,
            HealthConnectPermissions.READ_ELEVATION_GAINED,
            HealthConnectPermissions.WRITE_EXERCISE,
        )
    }
}

/**
 * Configurable in-memory [HealthConnectGateway] test double for [HealthConnectManagerTest].
 *
 * @property availability SDK readiness value returned by [checkAvailability] when [availabilityFailure] is null.
 * @property grantedPermissions Permission strings returned by [getGrantedPermissions] when [permissionsFailure] is null.
 * @property availabilityFailure Optional exception thrown when [checkAvailability] is invoked.
 * @property permissionsFailure Optional exception thrown when [getGrantedPermissions] is invoked.
 */
private class FakeHealthConnectGateway(
    var availability: HealthConnectAvailability = HealthConnectAvailability.AVAILABLE,
    var grantedPermissions: Set<String> = emptySet(),
    var availabilityFailure: Exception? = null,
    var permissionsFailure: Exception? = null,
) : HealthConnectGateway {

    /** Number of times [checkAvailability] has been invoked on this fake gateway. */
    var checkAvailabilityCallCount: Int = 0
        private set

    /** Number of times [getGrantedPermissions] has been invoked on this fake gateway. */
    var getGrantedPermissionsCallCount: Int = 0
        private set

    /**
     * Returns [availability] or throws [availabilityFailure] while incrementing [checkAvailabilityCallCount].
     */
    override fun checkAvailability(): HealthConnectAvailability {
        checkAvailabilityCallCount += 1
        availabilityFailure?.let { throw it }
        return availability
    }

    /**
     * Returns [grantedPermissions] or throws [permissionsFailure] while incrementing [getGrantedPermissionsCallCount].
     */
    override suspend fun getGrantedPermissions(): Set<String> {
        getGrantedPermissionsCallCount += 1
        permissionsFailure?.let { throw it }
        return grantedPermissions
    }
}
