package com.ravi.fit.ui.settings

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.sync.CLOUD_SYNC_UNAVAILABLE_MESSAGE
import com.ravi.fit.data.sync.CloudAuthGateway
import com.ravi.fit.data.sync.DEFAULT_SIGNED_IN_ACCOUNT_LABEL
import com.ravi.fit.data.sync.GoogleSignInResult
import com.ravi.fit.data.sync.SyncState
import com.ravi.fit.data.sync.maskAccountEmail
import com.ravi.fit.data.sync.resolveDefaultWebClientId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Unit tests verifying [SettingsViewModel] Cloud Sync state transitions, local-first seed
 * invocation on Google Sign-In, graceful degradation without Firebase config, and sign-out safety.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsCloudSyncTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun missingFirebaseConfig_degradesGracefullyWithoutCrash() {
        val gateway = FakeCloudAuthGateway(isAvailable = false)
        val coordinator = FakeCloudSyncCoordinator()
        val viewModel = SettingsViewModel(
            settingsRepository = FakeSettingsRepository(),
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            cloudAuthGateway = gateway,
            cloudSyncCoordinator = coordinator,
        )

        val initial = viewModel.uiState.value.cloudSync
        assertFalse(initial.isAvailable)
        assertFalse(initial.isSignedIn)
        assertEquals(CLOUD_SYNC_UNAVAILABLE_MESSAGE, initial.statusMessage)
        assertEquals(SyncState.SignedOut, initial.syncState)

        viewModel.signInWithGoogle(context)
        viewModel.syncCloudNow()

        assertEquals(0, gateway.signInCalls)
        assertTrue(coordinator.syncUserIds.isEmpty())
        assertEquals(CLOUD_SYNC_UNAVAILABLE_MESSAGE, viewModel.uiState.value.cloudSync.statusMessage)
        val unconfiguredContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context? = null
            override fun getPackageName(): String = "com.ravi.simplyfit.unconfigured"
        }
        assertNull(resolveDefaultWebClientId(unconfiguredContext))
    }

    @Test
    fun signInSuccess_updatesUiStateAndImmediatelyTriggersSyncNowWithUid() {
        val gateway = FakeCloudAuthGateway(
            isAvailable = true,
            nextSignInResult = GoogleSignInResult.Success(
                userId = "uid-athlete-42",
                accountLabel = "r•••@gmail.com",
            ),
        )
        val coordinator = FakeCloudSyncCoordinator()
        val viewModel = SettingsViewModel(
            settingsRepository = FakeSettingsRepository(),
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            cloudAuthGateway = gateway,
            cloudSyncCoordinator = coordinator,
        )

        assertTrue(viewModel.uiState.value.cloudSync.isAvailable)
        assertFalse(viewModel.uiState.value.cloudSync.isSignedIn)

        viewModel.signInWithGoogle(context)

        val afterSignIn = viewModel.uiState.value.cloudSync
        assertTrue(afterSignIn.isSignedIn)
        assertFalse(afterSignIn.isSigningIn)
        assertEquals("r•••@gmail.com", afterSignIn.accountLabel)
        assertNull(afterSignIn.statusMessage)
        assertEquals(listOf("uid-athlete-42"), coordinator.syncUserIds)
        assertTrue(afterSignIn.syncState is SyncState.Synced)
    }

    @Test
    fun signOut_clearsSignedInStateWithoutWipingLocalData() {
        val gateway = FakeCloudAuthGateway(
            isAvailable = true,
            currentUserId = "uid-athlete-42",
            currentAccountLabel = "r•••@gmail.com",
        )
        val coordinator = FakeCloudSyncCoordinator(
            initialState = SyncState.Synced(
                syncedAtEpochMillis = 1_700_000_000_000L,
                uploadedCount = 4,
                downloadedCount = 0,
            ),
        )
        val settingsRepository = FakeSettingsRepository()
        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            cloudAuthGateway = gateway,
            cloudSyncCoordinator = coordinator,
        )
        viewModel.adjustFloorBpm(deltaBpm = 2)
        val floorBeforeSignOut = viewModel.uiState.value.settings.zone2FloorBpm

        assertTrue(viewModel.uiState.value.cloudSync.isSignedIn)

        viewModel.signOutFromCloud()

        val afterSignOut = viewModel.uiState.value.cloudSync
        assertEquals(1, gateway.signOutCalls)
        assertFalse(afterSignOut.isSignedIn)
        assertNull(afterSignOut.accountLabel)
        assertEquals(SyncState.SignedOut, afterSignOut.syncState)
        assertEquals(listOf<String?>(null), coordinator.syncUserIds)
        assertEquals(floorBeforeSignOut, viewModel.uiState.value.settings.zone2FloorBpm)
    }

    @Test
    fun signInCancelled_resetsSigningInFlagWithoutError() {
        val gateway = FakeCloudAuthGateway(
            isAvailable = true,
            nextSignInResult = GoogleSignInResult.Cancelled,
        )
        val coordinator = FakeCloudSyncCoordinator()
        val viewModel = SettingsViewModel(
            settingsRepository = FakeSettingsRepository(),
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            cloudAuthGateway = gateway,
            cloudSyncCoordinator = coordinator,
        )

        viewModel.signInWithGoogle(context)

        val state = viewModel.uiState.value.cloudSync
        assertFalse(state.isSignedIn)
        assertFalse(state.isSigningIn)
        assertNull(state.statusMessage)
        assertTrue(coordinator.syncUserIds.isEmpty())
    }

    @Test
    fun maskAccountEmail_masksPrefixAndFallsBackSafely() {
        assertEquals("r•••@gmail.com", maskAccountEmail("ravitejasvi@gmail.com"))
        assertEquals(DEFAULT_SIGNED_IN_ACCOUNT_LABEL, maskAccountEmail(null))
        assertEquals(DEFAULT_SIGNED_IN_ACCOUNT_LABEL, maskAccountEmail("   "))
        assertEquals(DEFAULT_SIGNED_IN_ACCOUNT_LABEL, maskAccountEmail("@gmail.com"))
    }
}

private class FakeCloudAuthGateway(
    override val isAvailable: Boolean,
    override var currentUserId: String? = null,
    override var currentAccountLabel: String? = null,
    var nextSignInResult: GoogleSignInResult = GoogleSignInResult.Unavailable,
) : CloudAuthGateway {
    var signInCalls: Int = 0
    var signOutCalls: Int = 0

    override suspend fun signInWithGoogle(activityContext: Context): GoogleSignInResult {
        signInCalls++
        if (nextSignInResult is GoogleSignInResult.Success) {
            val success = nextSignInResult as GoogleSignInResult.Success
            currentUserId = success.userId
            currentAccountLabel = success.accountLabel
        }
        return nextSignInResult
    }

    override suspend fun signOut() {
        signOutCalls++
        currentUserId = null
        currentAccountLabel = null
    }
}

private class FakeCloudSyncCoordinator(
    initialState: SyncState = SyncState.SignedOut,
) : CloudSyncCoordinator {
    private val mutableSyncState = MutableStateFlow(initialState)
    override val syncState: StateFlow<SyncState> = mutableSyncState.asStateFlow()

    val syncUserIds: MutableList<String?> = mutableListOf()

    override suspend fun syncNow(userId: String?): SyncState {
        syncUserIds.add(userId)
        val next = if (userId.isNullOrBlank()) {
            SyncState.SignedOut
        } else {
            SyncState.Synced(
                syncedAtEpochMillis = 1_700_000_000_000L,
                uploadedCount = 1,
                downloadedCount = 0,
            )
        }
        mutableSyncState.value = next
        return next
    }
}
