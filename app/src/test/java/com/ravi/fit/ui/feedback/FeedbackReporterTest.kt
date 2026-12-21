package com.ravi.fit.ui.feedback

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.feedback.DiagnosticLogBuffer
import com.ravi.fit.data.feedback.FeedbackHttpTransport
import com.ravi.fit.data.feedback.GitHubFeedbackClient
import com.ravi.fit.data.feedback.GitHubTokenVault
import com.ravi.fit.data.feedback.SecureGitHubTokenStore
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationDao
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.runs.HealthConnectRunSource
import com.ravi.fit.data.runs.OfflineFirstRunRepository
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.CadenceSamplePoint
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.feedback.DiagnosticRedactor
import com.ravi.fit.domain.feedback.FeedbackAppContext
import com.ravi.fit.domain.feedback.FeedbackBundleBuilder
import com.ravi.fit.domain.feedback.FeedbackCategory
import com.ravi.fit.domain.feedback.FeedbackDraft
import com.ravi.fit.domain.feedback.FeedbackSubmitResult
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Unit and Robolectric Compose UI test suite for Issue #19: diagnostic secret redaction, ring
 * buffer eviction, encrypted GitHub PAT storage, native GitHub REST submission with opt-in
 * screenshot upload + 403/offline fallbacks, and workout-safe `FeedbackSheet` UI lifecycle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FeedbackReporterTest {

    /** Compose UI rule exercising `FitApp` + `ActiveStrengthScreen` + `FeedbackSheet`. */
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: FitDatabase
    private lateinit var viewModelStore: ViewModelStore

    /**
     * Initializes an isolated in-memory Room database and [ViewModelStore] per test.
     */
    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        viewModelStore = ViewModelStore()
    }

    /**
     * Clears active ViewModels before closing the in-memory Room database.
     */
    @After
    fun tearDown() {
        viewModelStore.clear()
        drainMainLooper()
        Thread.sleep(TEARDOWN_SETTLE_MILLIS)
        drainMainLooper()
        database.close()
    }

    /**
     * Verifies [DiagnosticRedactor] scrubs Gemini keys, GitHub PATs, Authorization/Bearer headers,
     * `x-goog-api-key`, and key-value token fields while preserving normal diagnostic text.
     */
    @Test
    fun diagnosticRedactor_scrubsAllSecretPrefixesAndAuthHeaders() {
        val fakeGoogleKey = "AIza" + "SyDummyTestKey1234567890ABCD"
        val fakeAqKey = "AQ." + "Ab8RN6DummyTokenValue123456"
        val fakeGhp = "ghp_" + "1234567890abcdef1234567890"
        val fakeFinePat = "github_pat_" + "11AAAAABBBBBCCCCCDDDDD"
        val fakeGho = "gho_" + "9876543210fedcba9876543210"
        val raw = """
            Sync failed on route=runs
            key=$fakeGoogleKey
            alt=$fakeAqKey
            pat=$fakeGhp
            fine=$fakeFinePat
            oauth=$fakeGho
            Authorization: Bearer secret_bearer_token_999
            x-goog-api-key: another_secret_value
            {"token":"inline_json_secret"}
        """.trimIndent()

        val redacted = DiagnosticRedactor.redact(raw)

        assertTrue(redacted.contains("Sync failed on route=runs"))
        assertFalse(redacted.contains(fakeGoogleKey))
        assertFalse(redacted.contains(fakeAqKey))
        assertFalse(redacted.contains(fakeGhp))
        assertFalse(redacted.contains(fakeFinePat))
        assertFalse(redacted.contains(fakeGho))
        assertFalse(redacted.contains("secret_bearer_token_999"))
        assertFalse(redacted.contains("another_secret_value"))
        assertFalse(redacted.contains("inline_json_secret"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    /**
     * Verifies [DiagnosticLogBuffer] bounds retained entries to `maxEntries` (FIFO eviction) and
     * redacts secrets on ingestion.
     */
    @Test
    fun diagnosticLogBuffer_enforcesRingCapacityAndRedactsAtIngestion() {
        var clock = INITIAL_CLOCK_MILLIS
        val buffer = DiagnosticLogBuffer(maxEntries = 3, clockMillis = { clock++ })
        val secretPat = "ghp_" + "SecretTokenValue1234567890"

        buffer.record("nav", "first")
        buffer.record("nav", "second with $secretPat")
        buffer.record("sync", "third")
        buffer.record("strength", "fourth")

        val snapshot = buffer.snapshot()
        assertEquals(3, snapshot.size)
        assertEquals(listOf("second with [REDACTED]", "third", "fourth"), snapshot.map { it.message })
        assertFalse(snapshot.any { event -> event.message.contains(secretPat) })
    }

    /**
     * Verifies [FeedbackBundleBuilder] produces sanitized title, metadata, workout summary, and
     * optional `?raw=true` screenshot Markdown.
     */
    @Test
    fun bundleBuilder_formatsStructuredDiagnosticsAndOptionalScreenshotEmbed() {
        val secret = "github_pat_" + "SensitiveLeak9876543210"
        val draft = FeedbackDraft(
            category = FeedbackCategory.BUG,
            notes = "Timer flickered with $secret on bench press",
            includeScreenshot = true,
            screenshotPngBytes = SAMPLE_PNG_BYTES,
            context = sampleAppContext(),
        )
        val title = FeedbackBundleBuilder.buildIssueTitle(draft)
        val body = FeedbackBundleBuilder.buildIssueBody(
            draft = draft,
            uploadedScreenshotUrl = "https://github.com/ravisvi/fit/blob/tinyteam-artifacts/feedback/2026-11/test.png?raw=true",
        )

        assertTrue(title.startsWith("[In-App Bug]"))
        assertFalse(title.contains(secret))
        assertFalse(body.contains(secret))
        assertTrue(body.contains("![In-App Screenshot](https://github.com/ravisvi/fit/blob/tinyteam-artifacts/feedback/2026-11/test.png?raw=true)"))
        assertTrue(body.contains("Heavy Benchpress Based (2/10 sets, rest 45s)"))
        assertTrue(body.contains("API `34`"))
    }

    /**
     * Verifies [SecureGitHubTokenStore] encrypts and decrypts PAT blobs inside `noBackupFilesDir`,
     * never stores plaintext bytes on disk, and updates masked [ApiKeyVaultStatus].
     */
    @Test
    fun secureGitHubTokenStore_encryptsRoundTripAndMasksTail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakePat = "test_github_token_value_9X2Q"
        val store = SecureGitHubTokenStore(
            context = context,
            defaultBuildConfigToken = "",
            encryptBlob = { plain ->
                ByteArray(12) { 0x07 } to plain.encodeToByteArray().map { b -> (b.toInt() xor 0x5A).toByte() }.toByteArray()
            },
            decryptBlob = { _, cipher ->
                cipher.map { b -> (b.toInt() xor 0x5A).toByte() }.toByteArray().decodeToString()
            },
        )
        store.clearUserToken()
        assertEquals(ApiKeySource.NOT_CONFIGURED, store.statusFlow.value.source)
        assertNull(store.resolveActiveToken())

        store.saveUserToken(fakePat)
        assertEquals(ApiKeySource.ENCRYPTED_ON_DEVICE, store.statusFlow.value.source)
        assertEquals("••••9X2Q", store.statusFlow.value.maskedTail)
        assertEquals(fakePat, store.resolveActiveToken())

        store.clearUserToken()
        assertEquals(ApiKeySource.NOT_CONFIGURED, store.statusFlow.value.source)
    }

    /**
     * Verifies [GitHubFeedbackClient] uploads opt-in PNGs to `tinyteam-artifacts`, embeds `?raw=true`
     * in the issue body, degrades gracefully when Contents returns `403`, and returns
     * [FeedbackSubmitResult.FallbackRequired] when PAT is absent or network fails.
     */
    @Test
    fun gitHubFeedbackClient_uploadsScreenshotHandles403AndOfflineFallback() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val configuredVault = InMemoryTokenVault("configured_token_1234")
        val calls = mutableListOf<Triple<String, String, JSONObject>>()

        // 1. Happy path: PUT contents on tinyteam-artifacts (201) -> POST issue (201) with ?raw=true embed.
        val happyClient = GitHubFeedbackClient(
            tokenVault = configuredVault,
            repositorySlug = "ravisvi/fit",
            transport = FeedbackHttpTransport { method, url, _, body ->
                calls.add(Triple(method, url, JSONObject(body)))
                if (method == "PUT") {
                    201 to """{"content":{"path":"feedback/2026-11/snap.png"}}"""
                } else {
                    201 to """{"number":99,"html_url":"https://github.com/ravisvi/fit/issues/99"}"""
                }
            },
            ioDispatcher = dispatcher,
            clockMillis = { INITIAL_CLOCK_MILLIS },
            shortIdProvider = { "abcd1234" },
            base64Encoder = { "FAKEBASE64" },
        )
        val draftWithShot = FeedbackDraft(
            category = FeedbackCategory.BUG,
            notes = "Swap chip clipped",
            includeScreenshot = true,
            screenshotPngBytes = SAMPLE_PNG_BYTES,
            context = sampleAppContext(),
        )
        val created = happyClient.submitFeedback(draftWithShot) as FeedbackSubmitResult.GitHubIssueCreated
        assertEquals(99, created.issueNumber)
        assertTrue(created.screenshotUploaded)
        assertNull(created.screenshotFallbackMessage)
        assertEquals("PUT", calls[0].first)
        assertEquals("tinyteam-artifacts", calls[0].third.getString("branch"))
        assertEquals("POST", calls[1].first)
        assertTrue(calls[1].third.getString("body").contains("blob/tinyteam-artifacts/feedback/"))
        assertTrue(calls[1].third.getString("body").contains("?raw=true"))

        // 2. Partial fallback: PUT returns 403 -> issue still created without screenshot + clear notice.
        val partialClient = GitHubFeedbackClient(
            tokenVault = configuredVault,
            repositorySlug = "ravisvi/fit",
            transport = FeedbackHttpTransport { method, _, _, _ ->
                if (method == "PUT") 403 to """{"message":"Resource not accessible"}"""
                else 201 to """{"number":100,"html_url":"https://github.com/ravisvi/fit/issues/100"}"""
            },
            ioDispatcher = dispatcher,
            base64Encoder = { "FAKEBASE64" },
        )
        val partialResult = partialClient.submitFeedback(draftWithShot) as FeedbackSubmitResult.GitHubIssueCreated
        assertEquals(100, partialResult.issueNumber)
        assertFalse(partialResult.screenshotUploaded)
        assertTrue(partialResult.screenshotFallbackMessage?.contains("Contents") == true)

        // 3. Unconfigured PAT fallback.
        val unconfiguredClient = GitHubFeedbackClient(
            tokenVault = InMemoryTokenVault(null),
            ioDispatcher = dispatcher,
        )
        assertTrue(unconfiguredClient.submitFeedback(draftWithShot) is FeedbackSubmitResult.FallbackRequired)

        // 4. Offline network failure fallback.
        val offlineClient = GitHubFeedbackClient(
            tokenVault = configuredVault,
            transport = FeedbackHttpTransport { _, _, _, _ -> throw IOException("Offline") },
            ioDispatcher = dispatcher,
            base64Encoder = { "FAKEBASE64" },
        )
        assertTrue(offlineClient.submitFeedback(draftWithShot) is FeedbackSubmitResult.FallbackRequired)
    }

    /**
     * Verifies opening `FeedbackSheet` from an active strength workout with a running rest timer,
     * entering notes, toggling opt-in screenshot preview, and dismissing the sheet NEVER resets
     * the running rest timer or drops active workout sets.
     */
    @Test
    fun activeStrengthScreen_openingAndDismissingFeedbackSheetPreservesWorkoutAndTimerState() {
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = StubStrengthGateway,
        )
        val settingsViewModel = ViewModelProvider(
            viewModelStore,
            SettingsViewModel.factory(
                settingsRepository = FakeSettingsRepo(),
                healthConnectManager = HealthConnectManager(StubHcGateway),
                gitHubTokenVault = InMemoryTokenVault(null),
            ),
        )[SettingsViewModel::class.java]
        val strengthViewModel = ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = StrengthViewModel(
                    repository = repository,
                    tickDelayMillis = 0L,
                ) as T
            },
        )[StrengthViewModel::class.java]
        val logBuffer = DiagnosticLogBuffer()
        var sharedBundleText: String? = null

        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FitApp(
                    viewModel = settingsViewModel,
                    onRequestHealthPermissions = {},
                    strengthViewModel = strengthViewModel,
                    diagnosticLogBuffer = logBuffer,
                    onShareFeedbackBundle = { text, _ -> sharedBundleText = text },
                )
            }
        }

        awaitCondition { strengthViewModel.uiState.value.templates.isNotEmpty() }
        strengthViewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { strengthViewModel.uiState.value.activeSession != null }
        val activeSessionId = strengthViewModel.uiState.value.activeSession!!.sessionId
        val firstSetId = strengthViewModel.uiState.value.activeSession!!.exerciseGroups.first().sets.first().setId
        strengthViewModel.startQuickTimer(label = "Rest Timer", durationSeconds = 90)
        awaitCondition { strengthViewModel.uiState.value.restTimer.isRunning }

        // Open sticky FeedbackSheet from ActiveStrengthScreen top-bar overflow menu without scrolling or bottom footer.
        composeRule.onNodeWithText("Report Bug / Send Feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("active_workout_overflow_button").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithTag("global_feedback_trigger").assertCountEquals(1)
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()

        // Enter notes, inspect redacted diagnostics, check opt-in screenshot default OFF, then share bundle.
        composeRule.onNodeWithTag("feedback_notes_input").performTextInput("Bench timer test note")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOff()
        composeRule.onNodeWithTag("feedback_toggle_diagnostics_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_diagnostics_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_share_fallback_button").performScrollTo().performClick()

        assertTrue(sharedBundleText?.contains("Bench timer test note") == true)
        assertTrue(sharedBundleText?.contains("Heavy Benchpress Based") == true)

        // Dismiss sheet and verify active workout + running 90s rest timer are 100% untouched.
        composeRule.onNodeWithTag("feedback_dismiss_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feedback_sheet").assertDoesNotExist()
        assertEquals(activeSessionId, strengthViewModel.uiState.value.activeSession?.sessionId)
        assertEquals(firstSetId, strengthViewModel.uiState.value.activeSession?.exerciseGroups?.first()?.sets?.first()?.setId)
        assertTrue(strengthViewModel.uiState.value.restTimer.isRunning)
        assertEquals(90, strengthViewModel.uiState.value.restTimer.remainingSeconds)
    }

    /**
     * Regression test for Issue #45: verifies scrolling to the bottom of `RunDetailScreen`
     * (`run_detail/{sessionId}`) keeps both `run_detail_back_button` and `global_feedback_trigger`
     * pinned and visible, and captures an opt-in screenshot of the scrolled lower screen.
     */
    @Test
    fun runDetailScreen_scrolledToBottom_keepsFeedbackAndBackButtonsStickyAndCapturesScreenshot() {
        val settingsRepo = FakeSettingsRepo()
        val settingsViewModel = ViewModelProvider(
            viewModelStore,
            SettingsViewModel.factory(
                settingsRepository = settingsRepo,
                healthConnectManager = HealthConnectManager(StubHcGateway),
                gitHubTokenVault = InMemoryTokenVault(null),
            ),
        )[SettingsViewModel::class.java]
        val runId = "sticky-run-1"
        val runRepository = OfflineFirstRunRepository(
            runSource = FakeRunSource(listOf(buildSeededLongRun(runId))),
            annotationDao = InMemoryAnnotationDao(),
            clockMillis = { INITIAL_CLOCK_MILLIS },
        )
        val runsViewModel = ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = RunsViewModel(
                    runRepository = runRepository,
                    settingsRepository = settingsRepo,
                    clockMillis = { INITIAL_CLOCK_MILLIS },
                    zoneId = ZoneOffset.UTC,
                ) as T
            },
        )[RunsViewModel::class.java]
        runsViewModel.syncRuns()

        var sharedBundleText: String? = null
        var sharedScreenshotPng: ByteArray? = null
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FitApp(
                    viewModel = settingsViewModel,
                    onRequestHealthPermissions = {},
                    runsViewModel = runsViewModel,
                    onShareFeedbackBundle = { text, png ->
                        sharedBundleText = text
                        sharedScreenshotPng = png
                    },
                )
            }
        }

        awaitCondition { runsViewModel.uiState.value.analyzedRuns.isNotEmpty() }
        composeRule.onNodeWithTag("nav_runs").performClick()
        composeRule.onNodeWithTag("run_card_$runId").performScrollTo().performClick()
        composeRule.onNodeWithTag("run_detail_scroll_column").assertIsDisplayed()

        // Scroll all the way to the bottom notes card and verify sticky header actions stay visible.
        composeRule.onNodeWithTag("save_run_notes_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("run_detail_scroll_column").performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("run_detail_back_button").assertIsDisplayed()
        composeRule.onAllNodesWithTag("global_feedback_trigger").assertCountEquals(1)
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_notes_input").performTextInput("Lower splits capture check")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOn()
        composeRule.onNodeWithTag("feedback_share_fallback_button").performScrollTo().performClick()

        assertTrue(sharedBundleText?.contains("run_detail/{sessionId}") == true)
        assertTrue(sharedBundleText?.contains("Lower splits capture check") == true)
        assertTrue((sharedScreenshotPng?.size ?: 0) > 0)
    }

    /**
     * Regression test for Issue #45: verifies `TemplateStudioScreen` and timed-circuit
     * `ActiveStrengthScreen` (`GuidedCircuitPlayerCard`) each expose a single sticky
     * `global_feedback_trigger` outside their scroll containers even when scrolled to the bottom.
     */
    @Test
    fun templateStudioAndTimedCircuit_scrolledToBottom_keepSingleFeedbackTriggerSticky() {
        val repository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = StubStrengthGateway,
        )
        val settingsViewModel = ViewModelProvider(
            viewModelStore,
            SettingsViewModel.factory(
                settingsRepository = FakeSettingsRepo(),
                healthConnectManager = HealthConnectManager(StubHcGateway),
                gitHubTokenVault = InMemoryTokenVault(null),
            ),
        )[SettingsViewModel::class.java]
        val strengthViewModel = ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = StrengthViewModel(
                    repository = repository,
                    tickDelayMillis = 0L,
                ) as T
            },
        )[StrengthViewModel::class.java]

        composeRule.setContent {
            FitTheme(darkTheme = false) {
                FitApp(
                    viewModel = settingsViewModel,
                    onRequestHealthPermissions = {},
                    strengthViewModel = strengthViewModel,
                )
            }
        }

        awaitCondition { strengthViewModel.uiState.value.templates.isNotEmpty() }
        composeRule.onNodeWithTag("nav_strength").performClick()

        // 1. TemplateStudioScreen: scroll to bottom button and open top-bar feedback trigger (no bottom bar).
        composeRule.onNodeWithTag("open_new_template_studio_button").performClick()
        composeRule.onNodeWithTag("template_studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_open_picker_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Report Bug / Send Feedback").assertDoesNotExist()
        composeRule.onAllNodesWithTag("global_feedback_trigger").assertCountEquals(1)
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_dismiss_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("studio_back_button").performClick()

        // 2. ActiveStrengthScreen (GuidedCircuitPlayerCard): scroll to bottom notes and open top-bar trigger.
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT}")
            .performScrollTo()
            .performClick()
        awaitCondition { strengthViewModel.uiState.value.activeSession != null }
        composeRule.onNodeWithTag("guided_circuit_player_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("strength_session_notes_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Report Bug / Send Feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("active_workout_overflow_button").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithTag("global_feedback_trigger").assertCountEquals(1)
        composeRule.onNodeWithTag("global_feedback_trigger").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("feedback_sheet").assertIsDisplayed()
    }

    /**
     * Builds a deterministic 40-minute multi-kilometer [RawRunRecord] for sticky Run Detail tests.
     *
     * @param sessionId Stable session identifier.
     */
    private fun buildSeededLongRun(sessionId: String): RawRunRecord {
        val durationMinutes = 40
        val startEpochMillis = INITIAL_CLOCK_MILLIS - 7_200_000L
        val endEpochMillis = startEpochMillis + durationMinutes * 60_000L
        val hrSamples = (0 until durationMinutes).map { minute ->
            HeartRateSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * 60_000L,
                bpm = 134 + (minute % 3),
            )
        }
        val speedSamples = (0 until durationMinutes).map { minute ->
            SpeedSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * 60_000L,
                metersPerSecond = 2.1,
            )
        }
        val cadenceSamples = (0 until durationMinutes).map { minute ->
            CadenceSamplePoint(
                timestampEpochMillis = startEpochMillis + minute * 60_000L,
                stepsPerMinute = 168.0,
            )
        }
        return RawRunRecord(
            sessionId = sessionId,
            title = "Morning Zone 2 Build",
            startTimeEpochMillis = startEpochMillis,
            endTimeEpochMillis = endEpochMillis,
            distanceMeters = 5_040.0,
            heartRateSamples = hrSamples,
            speedSamples = speedSamples,
            dataOriginPackage = "com.fitbit.FitbitMobile",
            cadenceSamples = cadenceSamples,
            elevationGainMeters = 42.0,
        )
    }

    private class FakeRunSource(
        private val runs: List<RawRunRecord>,
    ) : HealthConnectRunSource {
        override suspend fun readRuns(
            startTimeMillis: Long,
            endTimeMillis: Long,
        ): List<RawRunRecord> = runs.filter { run ->
            run.startTimeEpochMillis in startTimeMillis..endTimeMillis
        }
    }

    private class InMemoryAnnotationDao : RunAnnotationDao {
        private val mapFlow = MutableStateFlow<Map<String, RunAnnotationEntity>>(emptyMap())
        override fun observeAllAnnotations(): Flow<List<RunAnnotationEntity>> = mapFlow.map { it.values.toList() }
        override suspend fun getAnnotation(sessionId: String): RunAnnotationEntity? = mapFlow.value[sessionId]
        override suspend fun upsertAnnotation(entity: RunAnnotationEntity) {
            mapFlow.value = mapFlow.value + (entity.sessionId to entity)
        }
    }

    /**
     * Verifies successful GitHub issue creation clears notes, resets opt-in screenshot toggle and
     * preview, collapses diagnostics preview, disables duplicate submission, keeps the created
     * banner visible until new notes are typed, and enables consecutive reporting.
     */
    @Test
    fun feedbackSheet_gitHubIssueCreatedClearsFormAndKeepsBannerUntilNewInput() {
        val pngBytes = buildValidPngBytes()
        val submittedDrafts = mutableListOf<FeedbackDraft>()
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FeedbackSheet(
                    appContext = sampleAppContext(),
                    tokenVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••1234"),
                    preCapturedScreenshotPng = pngBytes,
                    onSubmitToGitHub = { draft ->
                        submittedDrafts.add(draft)
                        FeedbackSubmitResult.GitHubIssueCreated(
                            issueNumber = 48,
                            issueUrl = "https://github.com/ravisvi/fit/issues/48",
                            screenshotUploaded = true,
                        )
                    },
                    onShareFallback = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("feedback_submit_github_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("feedback_notes_input").performTextInput("Timer flickered during rest")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOn()
        composeRule.onNodeWithTag("feedback_screenshot_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_toggle_diagnostics_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_diagnostics_preview").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("feedback_submit_github_button").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(1, submittedDrafts.size)
        assertEquals("Timer flickered during rest", submittedDrafts.single().notes)
        assertEditableTextEquals("feedback_notes_input", "")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOff()
        composeRule.onNodeWithTag("feedback_screenshot_preview").assertDoesNotExist()
        composeRule.onNodeWithTag("feedback_diagnostics_preview").assertDoesNotExist()
        composeRule.onNodeWithTag("feedback_submit_github_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("feedback_submit_result_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Filed GitHub Issue #48").assertIsDisplayed()

        // Starting a second consecutive report clears the stale banner and re-enables Submit.
        composeRule.onNodeWithTag("feedback_notes_input").performScrollTo().performTextInput("Second issue")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feedback_submit_result_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("feedback_submit_github_button").assertIsEnabled()
    }

    /**
     * Verifies failed submission (`FallbackRequired`) preserves typed notes, opt-in screenshot
     * selection, and diagnostics preview so the athlete never loses their draft.
     */
    @Test
    fun feedbackSheet_fallbackRequiredPreservesUserDraftAndControls() {
        val pngBytes = buildValidPngBytes()
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FeedbackSheet(
                    appContext = sampleAppContext(),
                    tokenVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••1234"),
                    preCapturedScreenshotPng = pngBytes,
                    onSubmitToGitHub = {
                        FeedbackSubmitResult.FallbackRequired(
                            reason = "Network unavailable — tap Share Bundle to send your notes and diagnostics offline.",
                        )
                    },
                    onShareFallback = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("feedback_notes_input").performTextInput("Offline crash on runs tab")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_toggle_diagnostics_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_submit_github_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("feedback_submit_result_banner").performScrollTo().assertIsDisplayed()
        assertEditableTextEquals("feedback_notes_input", "Offline crash on runs tab")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOn()
        composeRule.onNodeWithTag("feedback_screenshot_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_diagnostics_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_submit_github_button").assertIsEnabled()
    }

    /**
     * Verifies partial screenshot fallback (`GitHubIssueCreated` with non-null
     * `screenshotFallbackMessage`) clears visible form controls while retaining the submitted draft
     * for 1-tap PNG sharing via `feedback_share_fallback_button` until new notes are entered.
     */
    @Test
    fun feedbackSheet_partialScreenshotFallbackRetainsShareBundleUntilNewNotes() {
        val pngBytes = buildValidPngBytes()
        val sharedCalls = mutableListOf<Pair<String, ByteArray?>>()
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                FeedbackSheet(
                    appContext = sampleAppContext(),
                    tokenVaultStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••1234"),
                    preCapturedScreenshotPng = pngBytes,
                    onSubmitToGitHub = {
                        FeedbackSubmitResult.GitHubIssueCreated(
                            issueNumber = 100,
                            issueUrl = "https://github.com/ravisvi/fit/issues/100",
                            screenshotUploaded = false,
                            screenshotFallbackMessage = "Issue submitted without screenshot (token lacks Contents write access) — tap Share Bundle to attach the PNG.",
                        )
                    },
                    onShareFallback = { text, bytes -> sharedCalls.add(text to bytes) },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("feedback_notes_input").performTextInput("Contents 403 partial fallback")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_submit_github_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEditableTextEquals("feedback_notes_input", "")
        composeRule.onNodeWithTag("feedback_include_screenshot_switch").assertIsOff()
        composeRule.onNodeWithTag("feedback_submit_github_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("feedback_submit_result_banner").performScrollTo().assertIsDisplayed()

        // Tapping Share Diagnostic Bundle while blank shares the retained draft and PNG bytes.
        composeRule.onNodeWithTag("feedback_share_fallback_button").performScrollTo().performClick()
        assertEquals(1, sharedCalls.size)
        assertTrue(sharedCalls[0].first.contains("Contents 403 partial fallback"))
        assertTrue(sharedCalls[0].second?.contentEquals(pngBytes) == true)

        // Typing a fresh report clears the retained fallback draft and shares only the new report.
        composeRule.onNodeWithTag("feedback_notes_input").performScrollTo().performTextInput("Fresh follow-up")
        composeRule.onNodeWithTag("feedback_share_fallback_button").performScrollTo().performClick()
        assertEquals(2, sharedCalls.size)
        assertTrue(sharedCalls[1].first.contains("Fresh follow-up"))
        assertNull(sharedCalls[1].second)
    }

    /**
     * Asserts the `EditableText` semantics property of node [testTag] equals [expectedText].
     *
     * @param testTag Compose test tag identifying the `OutlinedTextField`.
     * @param expectedText Expected editable text contents.
     */
    private fun assertEditableTextEquals(
        testTag: String,
        expectedText: String,
    ) {
        composeRule.onNodeWithTag(testTag).assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString(expectedText),
            ),
        )
    }

    /**
     * Encodes a valid 1x1 PNG bitmap so [android.graphics.BitmapFactory] decodes the opt-in
     * screenshot preview inside Robolectric tests.
     */
    private fun buildValidPngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)
            out.toByteArray()
        }
    }

    /**
     * Builds a deterministic [FeedbackAppContext] for payload and redaction unit tests.
     */
    private fun sampleAppContext(): FeedbackAppContext = FeedbackAppContext(
        appVersionName = "0.2.0",
        appVersionCode = 2,
        androidApiLevel = 34,
        deviceModel = "Google Pixel 11 Pro",
        activeRoute = "active_workout",
        healthConnectSummary = "AVAILABLE (7/7 required granted)",
        activeWorkoutSummary = "Heavy Benchpress Based (2/10 sets, rest 45s)",
    )

    private fun drainMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitCondition(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_NANOS
        while (!predicate() && System.nanoTime() < deadlineNanos) {
            drainMainLooper()
            Thread.sleep(POLL_SLEEP_MILLIS)
        }
        assertTrue("Timed out awaiting expected feedback/workout state", predicate())
    }

    private class InMemoryTokenVault(initialToken: String?) : GitHubTokenVault {
        private var token: String? = initialToken
        private val flow = MutableStateFlow(statusFor(initialToken))
        override val statusFlow: StateFlow<ApiKeyVaultStatus> = flow.asStateFlow()
        override fun resolveActiveToken(): String? = token
        override fun saveUserToken(rawToken: String) {
            token = rawToken.trim().ifEmpty { null }
            flow.value = statusFor(token)
        }
        override fun clearUserToken() {
            token = null
            flow.value = statusFor(null)
        }
        private fun statusFor(raw: String?): ApiKeyVaultStatus = if (raw.isNullOrBlank()) {
            ApiKeyVaultStatus(ApiKeySource.NOT_CONFIGURED, "")
        } else {
            ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••${raw.takeLast(4)}")
        }
    }

    private class FakeSettingsRepo : SettingsRepository {
        private val state = MutableStateFlow(UserSettings())
        override val settingsFlow: Flow<UserSettings> = state.asStateFlow()
        override suspend fun updateFloorBpm(deltaBpm: Int) = Unit
        override suspend fun updateCeilingBpm(deltaBpm: Int) = Unit
        override suspend fun resetZoneToDefault() = Unit
        override suspend fun updateWeeklyGoal(deltaSessions: Int) = Unit
        override suspend fun updateRunningStage(stage: RunningStage) = Unit
    }

    private object StubHcGateway : HealthConnectGateway {
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE
        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    private object StubStrengthGateway : HealthConnectStrengthGateway {
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String? = null
    }

    companion object {
        private const val INITIAL_CLOCK_MILLIS: Long = 1_764_000_000_000L
        private const val AWAIT_TIMEOUT_NANOS: Long = 5_000_000_000L
        private const val POLL_SLEEP_MILLIS: Long = 10L
        private const val TEARDOWN_SETTLE_MILLIS: Long = 50L
        private const val PNG_QUALITY: Int = 100
        private val SAMPLE_PNG_BYTES: ByteArray = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
    }
}
