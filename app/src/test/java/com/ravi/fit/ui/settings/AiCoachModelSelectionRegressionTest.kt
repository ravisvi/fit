package com.ravi.fit.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachHttpTransport
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.settings.DataStoreSettingsRepository
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.ui.theme.FitTheme
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end regression tests for Issue #125 verifying that selecting `Auto (Latest)` or any
 * dynamic Gemini model in [SettingsScreen] / [AiCoachSettingsSheetContent] persists
 * `selectedCoachModelId` in [DataStoreSettingsRepository] without being overwritten by the
 * legacy [GeminiCoachModel] fallback callback.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AiCoachModelSelectionRegressionTest {

    /** Replaces `Dispatchers.Main` with an unconfined test dispatcher. */
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    /** Temporary directory isolating DataStore files per test case. */
    @get:Rule
    val tempFolder = TemporaryFolder()

    /** Compose UI test rule driving Settings screens under Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Verifies that selecting `"gemini-2.5-flash"`, `"auto"`, and `"gemini-3.1-pro-preview"` in
     * the Settings AI Coach sheet persists the exact dynamic `selectedCoachModelId` in DataStore
     * even when both `onSelectCoachModel` and `onSelectCoachModelId` are wired as in `FitAppShell`.
     */
    @Test
    fun selectingAutoOrDynamicModel_withBothCallbacksWired_preservesSelectedCoachModelIdInDataStore() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fixture = createRealViewModelFixture(dataStoreScope = backgroundScope)

            composeRule.setContent {
                val uiState by fixture.viewModel.uiState.collectAsState()
                FitTheme {
                    SettingsScreen(
                        uiState = uiState,
                        onAdjustFloorBpm = fixture.viewModel::adjustFloorBpm,
                        onAdjustCeilingBpm = fixture.viewModel::adjustCeilingBpm,
                        onResetZoneToDefault = fixture.viewModel::resetZoneToDefault,
                        onSelectRunningStage = fixture.viewModel::selectRunningStage,
                        onAdjustWeeklyGoal = fixture.viewModel::adjustWeeklyGoal,
                        onHealthConnectAction = {},
                        onSelectCoachModel = fixture.viewModel::selectCoachModel,
                        onSaveGeminiApiKey = fixture.viewModel::saveGeminiApiKey,
                        onClearGeminiApiKey = fixture.viewModel::clearGeminiApiKey,
                        onSaveAthleteProfile = fixture.viewModel::saveAthleteProfile,
                        onSelectCoachModelId = fixture.viewModel::selectCoachModelId,
                        onRefreshAvailableModels = fixture.viewModel::refreshAvailableModels,
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_row_ai_coach").performScrollTo().performClick()
            composeRule.onNodeWithTag("ai_coach_sheet").assertIsDisplayed()

            composeRule.onNodeWithTag("refresh_models_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("models_refresh_status_label")
                .assertTextContains("Loaded 2 Gemini models")

            selectDropdownOption(modelId = DYNAMIC_FLASH_ID)
            assertPersistedSelection(
                fixture = fixture,
                expectedSelectedId = DYNAMIC_FLASH_ID,
                expectedEffectiveId = DYNAMIC_FLASH_ID,
                expectedLegacyPreset = GeminiCoachModel.GEMINI_2_5_FLASH,
            )

            selectDropdownOption(modelId = GeminiModelOption.AUTO_MODEL_ID)
            assertPersistedSelection(
                fixture = fixture,
                expectedSelectedId = GeminiModelOption.AUTO_MODEL_ID,
                expectedEffectiveId = DYNAMIC_PRO_ID,
                expectedLegacyPreset = GeminiCoachModel.GEMINI_2_5_PRO,
            )

            selectDropdownOption(modelId = DYNAMIC_PRO_ID)
            assertPersistedSelection(
                fixture = fixture,
                expectedSelectedId = DYNAMIC_PRO_ID,
                expectedEffectiveId = DYNAMIC_PRO_ID,
                expectedLegacyPreset = GeminiCoachModel.GEMINI_2_5_PRO,
            )
        }

    /**
     * Verifies legacy compatibility when [AiCoachSettingsSheetContent] is mounted without
     * [onSelectCoachModelId], falling back cleanly to [onSelectCoachModel].
     */
    @Test
    fun legacyCallerWithoutModelIdCallback_fallsBackToOnSelectCoachModel() {
        val selectedLegacyModels = mutableListOf<GeminiCoachModel>()
        val availableModels = AvailableModelsUiState(
            options = listOf(
                GeminiModelOption.AUTO,
                GeminiModelOption(DYNAMIC_PRO_ID, "Gemini 3.1 Pro Preview"),
                GeminiModelOption(DYNAMIC_FLASH_ID, "Gemini 2.5 Flash"),
            ),
            selectedModelId = GeminiModelOption.AUTO_MODEL_ID,
        )

        composeRule.setContent {
            FitTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AiCoachSettingsSheetContent(
                        vaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••4321"),
                        cloudSync = CloudSyncUiState(),
                        availableModels = availableModels,
                        athleteProfileSummary = "",
                        onSelectCoachModel = { model -> selectedLegacyModels += model },
                        onRefreshAvailableModels = {},
                        onSaveApiKey = {},
                        onClearApiKey = {},
                        onSaveAthleteProfile = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        selectDropdownOption(modelId = DYNAMIC_FLASH_ID)

        assertEquals(listOf(GeminiCoachModel.GEMINI_2_5_FLASH), selectedLegacyModels)
    }

    /**
     * Opens the dynamic Gemini model dropdown and clicks the item matching [modelId].
     *
     * @param modelId Target option identifier (`"auto"` or backend slug).
     */
    private fun selectDropdownOption(modelId: String) {
        composeRule.onNodeWithTag("coach_model_dropdown_trigger").performScrollTo().performClick()
        composeRule.onNodeWithTag("coach_model_option_$modelId").performClick()
        composeRule.waitForIdle()
    }

    /**
     * Asserts that ViewModel UI state and underlying DataStore preferences agree on the active
     * model selection without enum fallback overwrite.
     *
     * @param fixture Active [RealSettingsFixture] under test.
     * @param expectedSelectedId Expected persisted `selectedCoachModelId`.
     * @param expectedEffectiveId Expected concrete effective model ID sent to Gemini.
     * @param expectedLegacyPreset Expected mapped legacy [GeminiCoachModel] preset.
     */
    private suspend fun assertPersistedSelection(
        fixture: RealSettingsFixture,
        expectedSelectedId: String,
        expectedEffectiveId: String,
        expectedLegacyPreset: GeminiCoachModel,
    ) {
        val uiState = fixture.viewModel.uiState.value
        assertEquals(expectedSelectedId, uiState.settings.selectedCoachModelId)
        assertEquals(expectedSelectedId, uiState.availableModels.selectedModelId)
        assertEquals(expectedEffectiveId, uiState.settings.resolveEffectiveCoachModelId())
        assertEquals(expectedLegacyPreset, uiState.settings.coachModel)

        val persisted = fixture.repository.settingsFlow.first()
        assertEquals(expectedSelectedId, persisted.selectedCoachModelId)
        assertEquals(expectedEffectiveId, persisted.resolveEffectiveCoachModelId())
        assertEquals(expectedLegacyPreset, persisted.coachModel)
    }

    /**
     * Builds a real [DataStoreSettingsRepository] and [SettingsViewModel] backed by a fake
     * `/v1beta/models` HTTP transport.
     *
     * @param dataStoreScope Coroutine scope managing the temporary DataStore instance.
     */
    private fun createRealViewModelFixture(dataStoreScope: CoroutineScope): RealSettingsFixture {
        val datastoreFile = tempFolder.newFile("coach_model_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { datastoreFile }
        val repository = DataStoreSettingsRepository(dataStore = dataStore)
        val vault = InMemoryRegressionApiKeyVault(initialKey = FAKE_API_KEY)
        val transport = object : CoachHttpTransport {
            override suspend fun postGenerateContent(
                endpointUrl: String,
                apiKey: String,
                requestJsonBody: String,
            ): Pair<Int, String> = HTTP_OK to "{}"

            override suspend fun getJson(
                endpointUrl: String,
                apiKey: String,
            ): Pair<Int, String> = HTTP_OK to MODELS_RESPONSE_JSON
        }
        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            healthConnectManager = HealthConnectManager(FakeSettingsHealthConnectGateway()),
            apiKeyVault = vault,
            ioDispatcher = mainDispatcherRule.testDispatcher,
            geminiCoachClient = GeminiCoachClient(apiKeyVault = vault, transport = transport),
        )
        return RealSettingsFixture(repository = repository, viewModel = viewModel)
    }

    /**
     * Bundles the real [DataStoreSettingsRepository] and [SettingsViewModel] under test.
     *
     * @property repository Real DataStore-backed [DataStoreSettingsRepository].
     * @property viewModel Real [SettingsViewModel] coordinating state and model persistence.
     */
    private data class RealSettingsFixture(
        val repository: DataStoreSettingsRepository,
        val viewModel: SettingsViewModel,
    )

    /**
     * Lightweight in-memory [ApiKeyVault] for Robolectric Settings regression tests.
     *
     * @param initialKey Optional initial API key to seed into the vault.
     */
    private class InMemoryRegressionApiKeyVault(initialKey: String? = null) : ApiKeyVault {
        private var storedKey: String? = initialKey
        private val mutableStatus = MutableStateFlow(
            initialKey?.let { key ->
                ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
            } ?: ApiKeyVaultStatus(),
        )

        override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus.asStateFlow()

        override fun resolveActiveApiKey(): String? = storedKey

        override fun saveUserApiKey(rawApiKey: String) {
            storedKey = rawApiKey.trim().takeIf { it.isNotEmpty() }
            mutableStatus.value = storedKey?.let { key ->
                ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
            } ?: ApiKeyVaultStatus()
        }

        override fun clearUserApiKey() {
            storedKey = null
            mutableStatus.value = ApiKeyVaultStatus()
        }
    }

    /**
     * Constants for [AiCoachModelSelectionRegressionTest].
     */
    companion object {
        private const val DYNAMIC_PRO_ID: String = "gemini-3.1-pro-preview"
        private const val DYNAMIC_FLASH_ID: String = "gemini-2.5-flash"
        private const val FAKE_API_KEY: String = "fake_regression_key_4321"
        private const val HTTP_OK: Int = 200
        private val MODELS_RESPONSE_JSON: String = """
            {
              "models": [
                {
                  "name": "models/$DYNAMIC_PRO_ID",
                  "displayName": "Gemini 3.1 Pro Preview",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/$DYNAMIC_FLASH_ID",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()
    }
}
