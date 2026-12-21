package com.ravi.fit.ui.settings

import androidx.lifecycle.viewmodel.CreationExtras
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachHttpTransport
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.adjustCeilingBpm
import com.ravi.fit.data.settings.adjustFloorBpm
import com.ravi.fit.data.settings.adjustWeeklyGoal
import com.ravi.fit.data.settings.sanitizeDynamicModelId
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JUnit rule substituting [Dispatchers.Main] with an [UnconfinedTestDispatcher] for deterministic ViewModel tests.
 *
 * @property testDispatcher Coroutine [TestDispatcher] installed as [Dispatchers.Main] during each test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {

    /**
     * Installs [testDispatcher] as [Dispatchers.Main] prior to test execution.
     *
     * @param description JUnit metadata describing the starting test method.
     */
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    /**
     * Restores the original [Dispatchers.Main] after test completion.
     *
     * @param description JUnit metadata describing the finished test method.
     */
    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

/**
 * JVM unit tests verifying [SettingsViewModel] state combination, preference mutations,
 * Health Connect permission updates, and `ViewModelProvider.Factory` construction.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsViewModelTest {

    /** Installs an [UnconfinedTestDispatcher] as `Dispatchers.Main` for `viewModelScope` launches. */
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /**
     * Verifies initial [SettingsViewModel.uiState] combines default `126–144 BPM` settings and ungranted permissions.
     */
    @Test
    fun initialUiState_combinesDefaultUserSettingsAndHealthPermissionState() {
        val fixture = createFixture()

        val state = fixture.viewModel.uiState.value
        assertEquals(126, state.settings.zone2FloorBpm)
        assertEquals(144, state.settings.zone2CeilingBpm)
        assertEquals(3, state.settings.weeklyGoalSessions)
        assertEquals(RunningStage.BASE_BUILDER_60M, state.settings.runningStage)
        assertEquals(HealthConnectAvailability.NOT_SUPPORTED, state.healthPermissions.availability)
        assertEquals(emptySet<String>(), state.healthPermissions.grantedPermissions)
        assertFalse(state.healthPermissions.allPermissionsGranted)
    }

    /**
     * Verifies [SettingsViewModel.adjustFloorBpm] and [SettingsViewModel.adjustCeilingBpm] update and clamp BPM bounds.
     */
    @Test
    fun adjustFloorBpm_andAdjustCeilingBpm_updateZoneBoundsWithinPhysiologicalLimits() {
        val fixture = createFixture()

        fixture.viewModel.adjustFloorBpm(deltaBpm = 2)
        fixture.viewModel.adjustCeilingBpm(deltaBpm = 3)
        assertEquals(128, fixture.viewModel.uiState.value.settings.zone2FloorBpm)
        assertEquals(147, fixture.viewModel.uiState.value.settings.zone2CeilingBpm)

        fixture.viewModel.adjustFloorBpm(deltaBpm = 50)
        assertEquals(137, fixture.viewModel.uiState.value.settings.zone2FloorBpm)
    }

    /**
     * Verifies [SettingsViewModel.resetZoneToDefault] restores `126–144 BPM` without altering weekly goal or stage.
     */
    @Test
    fun resetZoneToDefault_restoresDefaultZoneBoundsWhilePreservingStageAndGoal() {
        val fixture = createFixture()
        fixture.viewModel.adjustFloorBpm(deltaBpm = 4)
        fixture.viewModel.adjustCeilingBpm(deltaBpm = 6)
        fixture.viewModel.adjustWeeklyGoal(deltaSessions = 2)
        fixture.viewModel.selectRunningStage(RunningStage.NRC_PLAN_LOG)

        fixture.viewModel.resetZoneToDefault()

        val settings = fixture.viewModel.uiState.value.settings
        assertEquals(UserSettings.DEFAULT_FLOOR_BPM, settings.zone2FloorBpm)
        assertEquals(UserSettings.DEFAULT_CEILING_BPM, settings.zone2CeilingBpm)
        assertEquals(5, settings.weeklyGoalSessions)
        assertEquals(RunningStage.NRC_PLAN_LOG, settings.runningStage)
    }

    /**
     * Verifies [SettingsViewModel.adjustWeeklyGoal] updates and clamps sessions within `3..6`.
     */
    @Test
    fun adjustWeeklyGoal_updatesAndClampsSessionsBetweenThreeAndSix() {
        val fixture = createFixture()

        fixture.viewModel.adjustWeeklyGoal(deltaSessions = 1)
        assertEquals(4, fixture.viewModel.uiState.value.settings.weeklyGoalSessions)

        fixture.viewModel.adjustWeeklyGoal(deltaSessions = 10)
        assertEquals(UserSettings.MAX_WEEKLY_GOAL, fixture.viewModel.uiState.value.settings.weeklyGoalSessions)

        fixture.viewModel.adjustWeeklyGoal(deltaSessions = -10)
        assertEquals(UserSettings.MIN_WEEKLY_GOAL, fixture.viewModel.uiState.value.settings.weeklyGoalSessions)
    }

    /**
     * Verifies [SettingsViewModel.selectRunningStage] switches between Stage 1 and Stage 2 modes.
     */
    @Test
    fun selectRunningStage_switchesBetweenBaseBuilderAndNrcPlanLog() {
        val fixture = createFixture()

        fixture.viewModel.selectRunningStage(RunningStage.NRC_PLAN_LOG)
        assertEquals(RunningStage.NRC_PLAN_LOG, fixture.viewModel.uiState.value.settings.runningStage)

        fixture.viewModel.selectRunningStage(RunningStage.BASE_BUILDER_60M)
        assertEquals(RunningStage.BASE_BUILDER_60M, fixture.viewModel.uiState.value.settings.runningStage)
    }

    /**
     * Verifies [SettingsViewModel.refreshHealthPermissions] queries the gateway and updates `uiState.value.healthPermissions`.
     */
    @Test
    fun refreshHealthPermissions_queriesGatewayAndUpdatesUiState() {
        val partialGrants = setOf(HealthConnectPermissions.READ_EXERCISE)
        val fixture = createFixture(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = partialGrants,
        )

        fixture.viewModel.refreshHealthPermissions()
        assertEquals(HealthConnectAvailability.AVAILABLE, fixture.viewModel.uiState.value.healthPermissions.availability)
        assertEquals(partialGrants, fixture.viewModel.uiState.value.healthPermissions.grantedPermissions)
        assertFalse(fixture.viewModel.uiState.value.healthPermissions.allPermissionsGranted)

        fixture.gateway.grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS
        fixture.viewModel.refreshHealthPermissions()
        assertTrue(fixture.viewModel.uiState.value.healthPermissions.allPermissionsGranted)
    }

    /**
     * Verifies [SettingsViewModel.onHealthPermissionsResult] immediately updates `uiState.value.healthPermissions`.
     */
    @Test
    fun onHealthPermissionsResult_updatesHealthPermissionsImmediately() {
        val fixture = createFixture(availability = HealthConnectAvailability.UPDATE_REQUIRED)

        fixture.viewModel.onHealthPermissionsResult(HealthConnectPermissions.REQUIRED_PERMISSIONS)

        val permissions = fixture.viewModel.uiState.value.healthPermissions
        assertEquals(HealthConnectAvailability.AVAILABLE, permissions.availability)
        assertEquals(HealthConnectPermissions.REQUIRED_PERMISSIONS, permissions.grantedPermissions)
        assertTrue(permissions.allPermissionsGranted)
    }

    /**
     * Verifies [SettingsViewModel.factory] constructs a working [SettingsViewModel] connected to its collaborators.
     */
    @Test
    fun factory_instantiatesFunctionalSettingsViewModel() {
        val repository = FakeSettingsRepository()
        val gateway = FakeSettingsHealthConnectGateway(
            availability = HealthConnectAvailability.AVAILABLE,
            grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
        )
        val manager = HealthConnectManager(gateway)
        val factory = SettingsViewModel.factory(
            settingsRepository = repository,
            healthConnectManager = manager,
        )

        val viewModel = factory.create(SettingsViewModel::class.java, CreationExtras.Empty)
        viewModel.adjustFloorBpm(deltaBpm = 3)
        viewModel.refreshHealthPermissions()

        assertEquals(129, viewModel.uiState.value.settings.zone2FloorBpm)
        assertTrue(viewModel.uiState.value.healthPermissions.allPermissionsGranted)
    }

    /**
     * Verifies [SettingsViewModel.saveGeminiApiKey] and [SettingsViewModel.clearGeminiApiKey] run
     * on `ioDispatcher` and update [SettingsUiState.apiKeyVaultStatus].
     */
    @Test
    fun saveAndClearGeminiApiKey_executeOnIoDispatcherAndRefreshVaultStatus() {
        val ioDispatcher = StandardTestDispatcher()
        val vault = FakeSettingsApiKeyVault()
        val viewModel = SettingsViewModel(
            settingsRepository = FakeSettingsRepository(),
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            apiKeyVault = vault,
            ioDispatcher = ioDispatcher,
        )

        viewModel.saveGeminiApiKey("fake_settings_token_7890")
        assertFalse(viewModel.uiState.value.apiKeyVaultStatus.isConfigured)

        ioDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value.apiKeyVaultStatus.isConfigured)
        assertEquals("••••7890", viewModel.uiState.value.apiKeyVaultStatus.maskedTail)

        viewModel.clearGeminiApiKey()
        assertTrue(viewModel.uiState.value.apiKeyVaultStatus.isConfigured)

        ioDispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.uiState.value.apiKeyVaultStatus.isConfigured)
        assertEquals(ApiKeySource.NOT_CONFIGURED, viewModel.uiState.value.apiKeyVaultStatus.source)
    }

    /**
     * Verifies [SettingsViewModel.saveGeminiApiKey] and [SettingsViewModel.clearGeminiApiKey]
     * safely catch keystore/I/O failures on `ioDispatcher` without crashing the UI scope.
     */
    @Test
    fun saveAndClearGeminiApiKey_whenVaultThrows_doNotCrashViewModel() {
        val vault = FakeSettingsApiKeyVault(shouldThrow = true)
        val viewModel = SettingsViewModel(
            settingsRepository = FakeSettingsRepository(),
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            apiKeyVault = vault,
            ioDispatcher = mainDispatcherRule.testDispatcher,
        )

        viewModel.saveGeminiApiKey("fake_settings_token_1111")
        viewModel.clearGeminiApiKey()

        assertFalse(viewModel.uiState.value.apiKeyVaultStatus.isConfigured)
    }

    /**
     * Verifies [SettingsViewModel.refreshAvailableModels] updates cached options from `/v1beta/models`,
     * [SettingsViewModel.selectCoachModelId] persists arbitrary dynamic model IDs, and missing key
     * or offline error degrades gracefully without clearing defaults.
     */
    @Test
    fun refreshAvailableModels_andSelectCoachModelId_updateStateAndDegradeGracefully() {
        val vault = FakeSettingsApiKeyVault()
        val transport = object : CoachHttpTransport {
            var response: Pair<Int, String> = 200 to """
                {
                  "models": [
                    {"name": "models/gemini-2.5-pro", "displayName": "Gemini 2.5 Pro", "supportedGenerationMethods": ["generateContent"]},
                    {"name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "supportedGenerationMethods": ["generateContent"]}
                  ]
                }
            """.trimIndent()

            override suspend fun postGenerateContent(endpointUrl: String, apiKey: String, requestJsonBody: String) = 200 to "{}"
            override suspend fun getJson(endpointUrl: String, apiKey: String): Pair<Int, String> = response
        }
        val repository = FakeSettingsRepository()
        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            apiKeyVault = vault,
            ioDispatcher = mainDispatcherRule.testDispatcher,
            geminiCoachClient = GeminiCoachClient(apiKeyVault = vault, transport = transport),
        )

        // Unconfigured key: shows friendly notice and keeps defaults
        viewModel.refreshAvailableModels()
        assertFalse(viewModel.uiState.value.availableModels.isRefreshing)
        assertTrue(viewModel.uiState.value.availableModels.statusMessage?.contains("API key") == true)
        assertEquals(GeminiModelOption.AUTO_MODEL_ID, viewModel.uiState.value.availableModels.selectedModelId)

        // Configure key & refresh: populates live models + persists cache
        vault.saveUserApiKey("fake_models_refresh_key_4321")
        viewModel.refreshAvailableModels()
        val afterRefresh = viewModel.uiState.value.availableModels
        assertFalse(afterRefresh.isRefreshing)
        assertEquals(
            listOf(GeminiModelOption.AUTO_MODEL_ID, "gemini-2.5-pro", "gemini-2.5-flash"),
            afterRefresh.options.map { it.modelId },
        )
        assertTrue(afterRefresh.statusMessage?.contains("2") == true)

        viewModel.selectCoachModelId("gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", viewModel.uiState.value.settings.selectedCoachModelId)
        assertEquals("gemini-2.5-flash", viewModel.uiState.value.availableModels.selectedModelId)

        // Server error preserves existing cached models while surfacing safe notice
        transport.response = 503 to "{}"
        viewModel.refreshAvailableModels()
        assertEquals(
            listOf(GeminiModelOption.AUTO_MODEL_ID, "gemini-2.5-pro", "gemini-2.5-flash"),
            viewModel.uiState.value.availableModels.options.map { it.modelId },
        )
        assertTrue(viewModel.uiState.value.availableModels.statusMessage?.contains("503") == true)
    }

    /**
     * Builds an isolated [ViewModelFixture] for a single unit test scenario.
     *
     * @param initialSettings Starting [UserSettings] emitted by [FakeSettingsRepository].
     * @param availability Starting [HealthConnectAvailability] reported by [FakeSettingsHealthConnectGateway].
     * @param grantedPermissions Starting permission set reported by [FakeSettingsHealthConnectGateway].
     * @return Assembled [ViewModelFixture] containing the [SettingsViewModel] and its fakes.
     */
    private fun createFixture(
        initialSettings: UserSettings = UserSettings(),
        availability: HealthConnectAvailability = HealthConnectAvailability.AVAILABLE,
        grantedPermissions: Set<String> = emptySet(),
    ): ViewModelFixture {
        val repository = FakeSettingsRepository(initialSettings = initialSettings)
        val gateway = FakeSettingsHealthConnectGateway(
            availability = availability,
            grantedPermissions = grantedPermissions,
        )
        val manager = HealthConnectManager(gateway = gateway)
        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            healthConnectManager = manager,
        )
        return ViewModelFixture(
            viewModel = viewModel,
            repository = repository,
            gateway = gateway,
            manager = manager,
        )
    }

    /**
     * Bundles a [SettingsViewModel] with its in-memory test doubles for concise assertions.
     *
     * @property viewModel System under test.
     * @property repository In-memory [FakeSettingsRepository] backing user preferences.
     * @property gateway Configurable [FakeSettingsHealthConnectGateway] backing Health Connect queries.
     * @property manager Real [HealthConnectManager] coordinating permission state.
     */
    private data class ViewModelFixture(
        val viewModel: SettingsViewModel,
        val repository: FakeSettingsRepository,
        val gateway: FakeSettingsHealthConnectGateway,
        val manager: HealthConnectManager,
    )
}

/**
 * Lightweight in-memory [SettingsRepository] applying domain validation functions for fast unit and UI tests.
 *
 * @param initialSettings Initial [UserSettings] snapshot seeded into [settingsFlow].
 */
internal class FakeSettingsRepository(
    initialSettings: UserSettings = UserSettings(),
) : SettingsRepository {

    private val state = MutableStateFlow(initialSettings)

    /** Reactive stream of current in-memory [UserSettings]. */
    override val settingsFlow: Flow<UserSettings> = state.asStateFlow()

    /**
     * Adjusts the in-memory Zone 2 floor BPM by [deltaBpm] using domain clamping rules.
     *
     * @param deltaBpm Signed heart-rate step in beats per minute.
     */
    override suspend fun updateFloorBpm(deltaBpm: Int) {
        state.update { current -> adjustFloorBpm(current = current, deltaBpm = deltaBpm) }
    }

    /**
     * Adjusts the in-memory Zone 2 ceiling BPM by [deltaBpm] using domain clamping rules.
     *
     * @param deltaBpm Signed heart-rate step in beats per minute.
     */
    override suspend fun updateCeilingBpm(deltaBpm: Int) {
        state.update { current -> adjustCeilingBpm(current = current, deltaBpm = deltaBpm) }
    }

    /**
     * Resets Zone 2 floor and ceiling bounds to `126–144 BPM` while preserving weekly goal and stage.
     */
    override suspend fun resetZoneToDefault() {
        state.update { current ->
            current.copy(
                zone2FloorBpm = UserSettings.DEFAULT_FLOOR_BPM,
                zone2CeilingBpm = UserSettings.DEFAULT_CEILING_BPM,
            )
        }
    }

    /**
     * Adjusts the in-memory weekly workout goal by [deltaSessions] within `3..6`.
     *
     * @param deltaSessions Signed weekly session count delta.
     */
    override suspend fun updateWeeklyGoal(deltaSessions: Int) {
        state.update { current -> adjustWeeklyGoal(current = current, deltaSessions = deltaSessions) }
    }

    /**
     * Updates the active [RunningStage] in memory.
     *
     * @param stage Target [RunningStage] mode to store.
     */
    override suspend fun updateRunningStage(stage: RunningStage) {
        state.update { current -> current.copy(runningStage = stage) }
    }

    override suspend fun updateCoachModel(model: GeminiCoachModel) {
        state.update { current ->
            current.copy(coachModel = model, selectedCoachModelId = model.modelId)
        }
    }

    override suspend fun updateSelectedCoachModelId(modelId: String) {
        val cleaned = sanitizeDynamicModelId(modelId)
        state.update { current ->
            current.copy(
                selectedCoachModelId = cleaned,
                coachModel = GeminiCoachModel.fromModelId(cleaned),
            )
        }
    }

    override suspend fun updateCachedCoachModels(models: List<GeminiModelOption>) {
        val filtered = models.filterNot { it.isAuto }.distinctBy { it.modelId }
        state.update { current -> current.copy(cachedCoachModels = filtered) }
    }
}

/**
 * Simple in-memory [HealthConnectGateway] test double for ViewModel and UI tests.
 *
 * @property availability Current [HealthConnectAvailability] returned by [checkAvailability].
 * @property grantedPermissions Current set of permission strings returned by [getGrantedPermissions].
 */
internal class FakeSettingsHealthConnectGateway(
    var availability: HealthConnectAvailability = HealthConnectAvailability.AVAILABLE,
    var grantedPermissions: Set<String> = emptySet(),
) : HealthConnectGateway {

    /**
     * Returns the configured [availability] status.
     */
    override fun checkAvailability(): HealthConnectAvailability = availability

    /**
     * Returns the configured [grantedPermissions] set.
     */
    override suspend fun getGrantedPermissions(): Set<String> = grantedPermissions
}

/**
 * In-memory [ApiKeyVault] test double verifying background execution and exception resilience.
 *
 * @property shouldThrow When `true`, [saveUserApiKey] and [clearUserApiKey] throw [IllegalStateException].
 */
private class FakeSettingsApiKeyVault(
    private val shouldThrow: Boolean = false,
) : ApiKeyVault {
    private var storedKey: String? = null
    private val mutableStatus = MutableStateFlow(ApiKeyVaultStatus())

    override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

    override fun resolveActiveApiKey(): String? = storedKey

    override fun saveUserApiKey(rawApiKey: String) {
        if (shouldThrow) error("Simulated AndroidKeyStore failure")
        storedKey = rawApiKey.trim().takeIf { it.isNotEmpty() }
        mutableStatus.value = storedKey?.let { key ->
            ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
        } ?: ApiKeyVaultStatus()
    }

    override fun clearUserApiKey() {
        if (shouldThrow) error("Simulated AndroidKeyStore failure")
        storedKey = null
        mutableStatus.value = ApiKeyVaultStatus()
    }
}
