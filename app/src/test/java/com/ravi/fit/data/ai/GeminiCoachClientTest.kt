package com.ravi.fit.data.ai

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.CoachMessageDao
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.domain.coach.ParsedCoachTurn
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.domain.strength.WorkoutTemplate
import com.ravi.fit.ui.coach.CoachMarkdownFormatter
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests covering [GeminiCoachClient], [OfflineFirstCoachRepository], key masking,
 * header-only key transmission, secret scrubbing, and multi-turn conversation assembly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiCoachClientTest {

    /**
     * Verifies [GeminiCoachClient.generateCoachReply] fails gracefully with setup guidance when no
     * API key is configured, without invoking the HTTP transport.
     */
    @Test
    fun generateCoachReply_whenVaultHasNoKey_returnsActionableFailureWithoutNetworkCall() = runTest {
        val vault = FakeApiKeyVault(activeKey = null)
        val transport = RecordingCoachHttpTransport()
        val client = GeminiCoachClient(apiKeyVault = vault, transport = transport)

        val result = client.generateCoachReply(
            context = sampleRunContext(),
            conversationHistory = emptyList(),
            userPrompt = "How were my splits?",
            modelId = "gemini-2.5-pro",
        )

        assertEquals(0, transport.callCount)
        assertTrue(result is GeminiCoachResult.Failure)
        assertTrue((result as GeminiCoachResult.Failure).userMessage.contains("Settings"))
    }

    /**
     * Verifies [GeminiCoachClient] never places the API key inside `endpointUrl`, sends multi-turn
     * `contents` with anchored workout telemetry, and persists both user and model turns in Room DAO.
     */
    @Test
    fun sendCoachPrompt_persistsMultiTurnConversationAndKeepsSecretOutOfEndpointUrl() = runTest {
        val fakeSecret = "test_secret_token_never_in_url_9876"
        val vault = FakeApiKeyVault(activeKey = fakeSecret)
        val transport = RecordingCoachHttpTransport(
            responseCode = HTTP_OK,
            responseBody = buildGeminiJsonReply("Start Km 1 slower at 8:00/km to avoid late walking."),
        )
        val dao = InMemoryCoachMessageDao()
        val repo = OfflineFirstCoachRepository(
            coachMessageDao = dao,
            geminiCoachClient = GeminiCoachClient(apiKeyVault = vault, transport = transport),
            clockMillis = { FIXED_CLOCK_MILLIS },
        )
        val context = sampleRunContext()

        val firstOutcome = repo.sendCoachPrompt(context, "Analyze my splits", "gemini-2.5-pro")
        assertTrue(firstOutcome is GeminiCoachResult.Success)
        assertFalse(transport.lastEndpointUrl.contains(fakeSecret))
        assertEquals(fakeSecret, transport.lastApiKeyHeader)

        transport.responseBody = buildGeminiJsonReply("Hold <= 136 BPM for the first 10 minutes.")
        val secondOutcome = repo.sendCoachPrompt(context, "What BPM cap in Km 1?", "gemini-2.5-pro")
        assertTrue(secondOutcome is GeminiCoachResult.Success)

        val secondJson = JSONObject(transport.lastRequestJson)
        assertEquals(EXPECTED_THREE_TURNS_IN_SECOND_CALL, secondJson.getJSONArray("contents").length())
        val persisted = repo.observeThreadsByWorkoutKey().first()[context.workoutKey].orEmpty()
        assertEquals(EXPECTED_FOUR_PERSISTED_MESSAGES, persisted.size)
        assertEquals(CoachRole.USER, persisted[0].role)
        assertEquals(CoachRole.MODEL, persisted[1].role)
    }

    /**
     * Verifies [GeminiCoachClient] scrubs any accidental secret echo from thrown network exceptions
     * and maps HTTP `429` to quota failover guidance.
     */
    @Test
    fun generateCoachReply_scrubsSecretsFromExceptions_andMapsHttp429Clearly() = runTest {
        val fakeSecret = "ephemeral_secret_value_12345"
        val vault = FakeApiKeyVault(activeKey = fakeSecret)
        val failingTransport = RecordingCoachHttpTransport(
            failure = IOException("Connection reset with token $fakeSecret"),
        )
        val client = GeminiCoachClient(apiKeyVault = vault, transport = failingTransport)

        val ioFailure = client.generateCoachReply(sampleRunContext(), emptyList(), "Help", "gemini-2.5-pro")
        assertTrue(ioFailure is GeminiCoachResult.Failure)
        val errorMsg = (ioFailure as GeminiCoachResult.Failure).userMessage
        assertFalse(errorMsg.contains(fakeSecret))
        assertTrue(errorMsg.contains("[REDACTED]"))

        val rateLimitedClient = GeminiCoachClient(
            apiKeyVault = vault,
            transport = RecordingCoachHttpTransport(responseCode = HTTP_TOO_MANY_REQUESTS, responseBody = "{}"),
        )
        val quotaResult = rateLimitedClient.generateCoachReply(sampleRunContext(), emptyList(), "Help", "gemini-2.5-pro")
        assertTrue((quotaResult as GeminiCoachResult.Failure).userMessage.contains("429"))
        assertTrue(quotaResult.userMessage.contains("Gemini 3 Flash"))
        assertEquals("••••2345", SecureApiKeyStore.maskApiKeyTail(fakeSecret))
    }

    /**
     * Verifies B36: `buildGenerateContentJson` sends `maxOutputTokens = 8192` and `generateCoachReply`
     * rejects `MAX_TOKENS`, `SAFETY`, and `RECITATION` candidates as failures rather than storing
     * truncated JSON as `Success`.
     */
    @Test
    fun generateCoachReply_sets8192TokenBudgetAndRejectsBlockedOrTruncatedFinishReasons() = runTest {
        val vault = FakeApiKeyVault(activeKey = "test_key_finish_reason_1234")
        val client = GeminiCoachClient(
            apiKeyVault = vault,
            transport = RecordingCoachHttpTransport(responseCode = HTTP_OK, responseBody = buildGeminiJsonReply("ok")),
        )
        val requestJson = JSONObject(
            client.buildGenerateContentJson(sampleRunContext(), emptyList(), "Analyze"),
        )
        assertEquals(8192, requestJson.getJSONObject("generationConfig").getInt("maxOutputTokens"))

        listOf("MAX_TOKENS", "SAFETY", "RECITATION").forEach { reason ->
            val transport = RecordingCoachHttpTransport(
                responseCode = HTTP_OK,
                responseBody = """{"candidates":[{"finishReason":"$reason","content":{"role":"model","parts":[{"text":"{\"headline\":\"partial"}]}}]}""",
            )
            val failingClient = GeminiCoachClient(apiKeyVault = vault, transport = transport)
            val outcome = failingClient.generateCoachReply(sampleRunContext(), emptyList(), "Analyze", "gemini-3-flash-preview")
            assertTrue("Expected failure for finishReason=$reason", outcome is GeminiCoachResult.Failure)
        }
    }

    /**
     * Verifies B37: `SocketTimeoutException` triggers failover to the next candidate model, and
     * a primary HTTP `429` failure is preserved over a secondary HTTP `404` during failover.
     */
    @Test
    fun generateCoachReply_failsOverOnSocketTimeoutAndPreserves429OverSecondary404() = runTest {
        val vault = FakeApiKeyVault(activeKey = "test_key_failover_5678")
        val timeoutThenSuccessTransport = SequencedCoachHttpTransport(
            outcomes = ArrayDeque(
                listOf(
                    Result.failure(SocketTimeoutException("Read timed out")),
                    Result.success(HTTP_OK to buildGeminiJsonReply("Recovered on fallback model.")),
                ),
            ),
        )
        val timeoutClient = GeminiCoachClient(apiKeyVault = vault, transport = timeoutThenSuccessTransport)
        val timeoutOutcome = timeoutClient.generateCoachReply(sampleRunContext(), emptyList(), "Help", "gemini-4-hydrogen")
        assertTrue(timeoutOutcome is GeminiCoachResult.Success)
        assertEquals(2, timeoutThenSuccessTransport.callCount)

        val rateLimitThen404Transport = SequencedCoachHttpTransport(
            outcomes = ArrayDeque(
                listOf(
                    Result.success(HTTP_TOO_MANY_REQUESTS to "{}"),
                    Result.success(HTTP_NOT_FOUND to "{}"),
                    Result.success(HTTP_NOT_FOUND to "{}"),
                ),
            ),
        )
        val failoverClient = GeminiCoachClient(apiKeyVault = vault, transport = rateLimitThen404Transport)
        val failoverOutcome = failoverClient.generateCoachReply(sampleRunContext(), emptyList(), "Help", "gemini-4-hydrogen")
        assertTrue(failoverOutcome is GeminiCoachResult.Failure)
        assertTrue((failoverOutcome as GeminiCoachResult.Failure).userMessage.contains("429"))
    }

    /**
     * Verifies issue #51: a transient [UnknownHostException] during DNS handoff retries once on
     * the primary model and succeeds without burning fallback models.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun generateCoachReply_retriesOnceOnTransientUnknownHostException_andSucceedsOnPrimaryModel() = runTest {
        val vault = FakeApiKeyVault(activeKey = "test_key_dns_retry_1234")
        val transport = SequencedCoachHttpTransport(
            outcomes = ArrayDeque(
                listOf(
                    Result.failure(
                        UnknownHostException(
                            "Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname",
                        ),
                    ),
                    Result.success(HTTP_OK to buildGeminiJsonReply("Recovered after DNS handoff.")),
                ),
            ),
        )
        val client = GeminiCoachClient(apiKeyVault = vault, transport = transport)

        val outcome = client.generateCoachReply(sampleRunContext(), emptyList(), "Analyze splits", "gemini-2.5-pro")

        assertTrue(outcome is GeminiCoachResult.Success)
        assertEquals("Recovered after DNS handoff.", (outcome as GeminiCoachResult.Success).replyText)
        assertEquals(2, transport.callCount)
        assertEquals(2_000L, testScheduler.currentTime)
        assertTrue(transport.lastEndpointUrl.endsWith("/gemini-2.5-pro:generateContent"))
    }

    /**
     * Verifies issue #51: persistent [UnknownHostException], [ConnectException],
     * [NoRouteToHostException], and [SocketTimeoutException] return athlete-friendly copy without
     * raw hostnames or libc jargon, and do not loop transient DNS retries across fallback models.
     */
    @Test
    fun generateCoachReply_mapsPersistentDnsAndSocketErrorsToFriendlyCopyWithoutRawHostname() = runTest {
        val vault = FakeApiKeyVault(activeKey = "test_key_dns_friendly_5678")
        val unknownHostTransport = SequencedCoachHttpTransport(
            outcomes = ArrayDeque(
                listOf(
                    Result.failure(
                        UnknownHostException(
                            "Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname",
                        ),
                    ),
                    Result.failure(
                        UnknownHostException(
                            "Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname",
                        ),
                    ),
                ),
            ),
        )
        val client = GeminiCoachClient(apiKeyVault = vault, transport = unknownHostTransport)
        val dnsFailure = client.generateCoachReply(sampleRunContext(), emptyList(), "Analyze", "gemini-2.5-pro")
        assertTrue(dnsFailure is GeminiCoachResult.Failure)
        val dnsMsg = (dnsFailure as GeminiCoachResult.Failure).userMessage
        assertEquals(2, unknownHostTransport.callCount)
        assertFalse(dnsMsg.contains("generativelanguage.googleapis.com"))
        assertFalse(dnsMsg.contains("No address associated with hostname"))
        assertTrue(dnsMsg.contains("Check your internet connection"))

        listOf(
            ConnectException("Failed to connect to generativelanguage.googleapis.com/142.250.0.1:443"),
            NoRouteToHostException("No route to host generativelanguage.googleapis.com"),
        ).forEach { networkException ->
            val transport = SequencedCoachHttpTransport(
                outcomes = ArrayDeque(listOf(Result.failure(networkException), Result.failure(networkException))),
            )
            val result = GeminiCoachClient(apiKeyVault = vault, transport = transport)
                .generateCoachReply(sampleRunContext(), emptyList(), "Analyze", "gemini-2.5-pro")
            assertTrue(result is GeminiCoachResult.Failure)
            val msg = (result as GeminiCoachResult.Failure).userMessage
            assertFalse(msg.contains("generativelanguage.googleapis.com"))
            assertTrue(msg.contains("Check your internet connection"))
        }

        val timeoutTransport = SequencedCoachHttpTransport(
            outcomes = ArrayDeque(
                listOf(
                    Result.failure(SocketTimeoutException("failed to connect to generativelanguage.googleapis.com")),
                    Result.failure(SocketTimeoutException("failed to connect to generativelanguage.googleapis.com")),
                    Result.failure(SocketTimeoutException("failed to connect to generativelanguage.googleapis.com")),
                ),
            ),
        )
        val timeoutResult = GeminiCoachClient(apiKeyVault = vault, transport = timeoutTransport)
            .generateCoachReply(sampleRunContext(), emptyList(), "Analyze", "gemini-2.5-pro")
        assertTrue(timeoutResult is GeminiCoachResult.Failure)
        val timeoutMsg = (timeoutResult as GeminiCoachResult.Failure).userMessage
        assertFalse(timeoutMsg.contains("generativelanguage.googleapis.com"))
        assertTrue(timeoutMsg.contains("timed out"))
    }

    /**
     * Verifies B34: [SecureApiKeyStore] writes atomically without leaving `.tmp` files, preserves the
     * encrypted key file across transient `IOException` failures, and deletes the blob + refreshes
     * `statusFlow` on unrecoverable crypto corruption (`AEADBadTagException`, etc.).
     */
    @Test
    fun secureApiKeyStore_writesAtomicallyPreservesTransientIoAndDeletesCorruptKeysRefreshingStatus() {
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val noBackupFile = File(appContext.noBackupFilesDir, "fit_gemini_api_key.enc")
        val tempFile = File(appContext.noBackupFilesDir, "fit_gemini_api_key.enc.tmp")
        noBackupFile.delete()
        tempFile.delete()

        var decryptError: Throwable? = null
        val store = SecureApiKeyStore(
            context = appContext,
            defaultBuildConfigKey = "",
            encryptBlob = { plain -> ByteArray(16) { 1 } to plain.encodeToByteArray() },
            decryptBlob = { _, cipher ->
                decryptError?.let { throw it }
                cipher.decodeToString()
            },
        )

        store.saveUserApiKey("test_secure_store_key_9999")
        assertTrue(noBackupFile.isFile)
        assertFalse(tempFile.exists())
        assertEquals(ApiKeySource.ENCRYPTED_ON_DEVICE, store.statusFlow.value.source)
        assertEquals("••••9999", store.statusFlow.value.maskedTail)

        decryptError = IOException("Transient filesystem stall")
        assertNull(store.resolveActiveApiKey())
        assertTrue("Transient IOException must not delete key file", noBackupFile.isFile)

        listOf(
            AEADBadTagException("Corrupt GCM tag"),
            KeyPermanentlyInvalidatedException("Biometric/lockscreen reset"),
            UnrecoverableKeyException("Missing alias"),
        ).forEach { corruption ->
            decryptError = null
            store.saveUserApiKey("test_secure_store_key_8888")
            assertEquals(ApiKeySource.ENCRYPTED_ON_DEVICE, store.statusFlow.value.source)

            decryptError = corruption
            assertNull(store.resolveActiveApiKey())
            assertFalse("Unrecoverable ${corruption::class.simpleName} must delete corrupt file", noBackupFile.isFile)
            assertEquals(ApiKeySource.NOT_CONFIGURED, store.statusFlow.value.source)
        }
    }

    /**
     * Verifies B1 & B9: `acceptProposedStrengthSwap` writes a 7-day expiry, `tailorWorkoutWithGemini`
     * invalidates cache when `modelId`, `activeBodyNote`, or baseline sets change, and
     * `CoachingCueDao.deleteExpiredCues` purges expired cache rows.
     */
    @Test
    fun coachRepository_setsSwapExpiryKeysTailorCacheByContextAndPurgesExpiredRows() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val cueDao = db.coachingCueDao()
            var nowMillis = FIXED_CLOCK_MILLIS
            val transport = RecordingCoachHttpTransport(
                responseCode = HTTP_OK,
                responseBody = buildGeminiJsonReply(TAILOR_VARIANTS_REPLY_JSON),
            )
            val repo = OfflineFirstCoachRepository(
                coachMessageDao = db.coachMessageDao(),
                geminiCoachClient = GeminiCoachClient(FakeApiKeyVault("test_tailor_key_4321"), transport),
                clockMillis = { nowMillis },
                coachingCueDao = cueDao,
            )

            repo.acceptProposedStrengthSwap(
                ProposedStrengthSwap(
                    templateId = "Heavy Squat Based",
                    fromExerciseId = "barbell_back_squat",
                    toExerciseId = "goblet_squats",
                    reason = "Protect knee",
                    createdAtEpochMillis = nowMillis,
                ),
            )
            val swapEntity = cueDao.getCue(CoachingCueKeys.strengthSwapKey(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT))
            assertNotNull(swapEntity)
            assertEquals(nowMillis + CoachingCueKeys.BODY_NOTE_TTL_MILLIS, swapEntity!!.expiresAtEpochMillis)

            val template = StrengthSeedCatalog.defaultTemplates().first()
            val baselineNormal = sampleTailoredPlan(template = template, topWeightLbs = 185.0, setCount = 2)
            val baselines = mapOf(
                TailoredVariantsBundle.KEY_FRESH to baselineNormal,
                TailoredVariantsBundle.KEY_NORMAL to baselineNormal,
                TailoredVariantsBundle.KEY_SORE to baselineNormal,
                TailoredVariantsBundle.KEY_EXPRESS_30M to baselineNormal,
            )

            assertNotNull(repo.tailorWorkoutWithGemini(template, baselines, "s1", "gemini-4-hydrogen"))
            assertEquals(1, transport.callCount)
            assertNotNull(repo.tailorWorkoutWithGemini(template, baselines, "s1", "gemini-4-hydrogen"))
            assertEquals(1, transport.callCount)

            // Model switch misses cache
            assertNotNull(repo.tailorWorkoutWithGemini(template, baselines, "s1", "gemini-3-flash-preview"))
            assertEquals(2, transport.callCount)

            // Body note change misses cache
            repo.saveBodyNote(
                CrossModalBodyNote(
                    note = "Left shoulder tight",
                    suggestedRunCapDeltaBpm = 0,
                    createdAtEpochMillis = nowMillis,
                    expiresAtEpochMillis = nowMillis + CoachingCueKeys.BODY_NOTE_TTL_MILLIS,
                ),
            )
            assertNotNull(repo.tailorWorkoutWithGemini(template, baselines, "s1", "gemini-3-flash-preview"))
            assertEquals(3, transport.callCount)

            // Baseline edit misses cache
            val editedNormal = sampleTailoredPlan(template = template, topWeightLbs = 195.0, setCount = 3)
            val editedBaselines = baselines + (TailoredVariantsBundle.KEY_NORMAL to editedNormal)
            assertNotNull(repo.tailorWorkoutWithGemini(template, editedBaselines, "s1", "gemini-3-flash-preview"))
            assertEquals(4, transport.callCount)

            // Advance past 24h TTL: expired cache rows are ignored and purged by deleteExpiredCues
            nowMillis += TWO_DAYS_MILLIS
            assertNotNull(repo.tailorWorkoutWithGemini(template, editedBaselines, "s1", "gemini-3-flash-preview"))
            assertEquals(5, transport.callCount)
            val remainingTailorRows = cueDao.observeAllCues().first().filter {
                it.category == CoachingCueKeys.CATEGORY_TAILORED_VARIANTS
            }
            assertEquals(1, remainingTailorRows.size)
        } finally {
            db.close()
        }
    }

    /**
     * Verifies B40: [CoachMarkdownFormatter.format] leaves `3*5 reps, 2*8` multiplication stars
     * intact and only strips stray `#` markers at line start rather than mid-chunk `#1` / `###`.
     */
    @Test
    fun coachMarkdownFormatter_preservesMultiplicationOperatorsAndMidLineHashes() {
        val raw = "Target **#1**: hit 3*5 reps, 2*8 back-off ### notes\n###"
        val formatted = CoachMarkdownFormatter.format(raw)
        assertTrue(formatted.text.contains("Target #1: hit 3*5 reps, 2*8 back-off ### notes"))
        assertFalse(formatted.text.trimEnd().endsWith("###"))
    }

    /**
     * Verifies Issue #50: [OfflineFirstCoachRepository.sendCoachPrompt] persists `nextStrengthFocus`
     * into `coaching_cues` even when Gemini wraps its debrief JSON inside a root `JSONArray`.
     */
    @Test
    fun coachRepository_persistsNextStrengthFocusWhenDebriefIsArrayWrapped() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val arrayWrappedDebrief = """
                [
                  {
                    "headline": "Strong vertical pull progression offset by premature failure on incline press.",
                    "whatWentWell": ["Assisted Pull-ups progressed cleanly."],
                    "diagnosis": ["Incline Dumbbell Press hit RIR 0 early."],
                    "nextStrengthFocus": {
                      "headline": "Hold incline press load and aim for RIR 1–2",
                      "loadAdjustmentHint": "Keep 50 lb DBs on incline next session."
                    }
                  }
                ]
            """.trimIndent()
            val transport = RecordingCoachHttpTransport(
                responseCode = HTTP_OK,
                responseBody = buildGeminiJsonReply(arrayWrappedDebrief),
            )
            val repo = OfflineFirstCoachRepository(
                coachMessageDao = db.coachMessageDao(),
                geminiCoachClient = GeminiCoachClient(FakeApiKeyVault("test_cue_persist_key_1111"), transport),
                clockMillis = { FIXED_CLOCK_MILLIS },
                coachingCueDao = db.coachingCueDao(),
            )
            val strengthContext = com.ravi.fit.domain.coach.StrengthCoachContext(
                sessionId = "strength-issue-50",
                sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
                templateTitle = "Heavy Benchpress Based",
                durationSeconds = SAMPLE_DURATION_SEC,
                exercises = emptyList(),
            )

            val outcome = repo.sendCoachPrompt(strengthContext, "Analyze this workout", "gemini-4-hydrogen")
            assertTrue(outcome is GeminiCoachResult.Success)
            val persistedCue = db.coachingCueDao().getCue(
                CoachingCueKeys.strengthFocusKey(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH),
            )
            assertNotNull(persistedCue)
            val decoded = StructuredCoachJsonCodec.decodeNextStrengthFocus(
                persistedCue!!.payloadJson,
            )
            assertEquals("Hold incline press load and aim for RIR 1–2", decoded?.headline)
            assertEquals("Keep 50 lb DBs on incline next session.", decoded?.loadAdjustmentHint)
        } finally {
            db.close()
        }
    }

    /**
     * Verifies Issue #53: [GeminiCoachClient.generateCoachReply] excludes `"thought": true`
     * reasoning parts (even when they contain draft `{...}` JSON), retains `"thoughtSignature"`
     * answer parts, and yields clean JSON parsed into [StructuredCoachDebrief].
     */
    @Test
    fun generateCoachReply_excludesThoughtPartsWithDraftJsonAndPreservesThoughtSignatureDebrief() = runTest {
        val thoughtText = """Internal reasoning {"headline":"draft","bad":1} before final answer."""
        val transport = RecordingCoachHttpTransport(
            responseCode = HTTP_OK,
            responseBody = buildGeminiPartsReply(
                JSONObject().put("thought", true).put("text", thoughtText),
                JSONObject()
                    .put("thought", false)
                    .put("thoughtSignature", "sig-debrief-001")
                    .put("text", SAMPLE_DEBRIEF_JSON),
            ),
        )
        val client = GeminiCoachClient(FakeApiKeyVault("test_thought_filter_1234"), transport)
        val runContext = sampleRunContext()

        val result = client.generateCoachReply(runContext, emptyList(), "Analyze my run", "gemini-4-hydrogen")
        assertTrue(result is GeminiCoachResult.Success)
        val replyText = (result as GeminiCoachResult.Success).replyText
        assertFalse(replyText.contains("Internal reasoning"))
        val parsed = StructuredCoachJsonCodec.parseModelReply(
            rawContent = replyText,
            sourceSessionId = runContext.run.sessionId,
            nowEpochMillis = FIXED_CLOCK_MILLIS,
        )
        assertTrue(parsed is ParsedCoachTurn.Debrief)
        val debrief = (parsed as ParsedCoachTurn.Debrief).debrief
        assertEquals("Steady aerobic control across 30 minutes.", debrief.headline)
        assertEquals(EXPECTED_DEBRIEF_CAP_BPM, debrief.nextRunFocus?.wholeRunCapBpm)
    }

    /**
     * Verifies Issue #53: [OfflineFirstCoachRepository.sendCoachPrompt] persists `nextRunFocus`
     * cues from thought-filtered replies without storing thought text in Room or echoing it in
     * subsequent multi-turn `contents` requests.
     */
    @Test
    fun sendCoachPrompt_neverPersistsOrEchoesThoughtTextAcrossMultiTurnHistory() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val transport = RecordingCoachHttpTransport(
                responseCode = HTTP_OK,
                responseBody = buildGeminiPartsReply(
                    JSONObject().put("thought", true).put("text", "Internal reasoning never stored."),
                    JSONObject().put("thoughtSignature", "sig-debrief-001").put("text", SAMPLE_DEBRIEF_JSON),
                ),
            )
            val repo = OfflineFirstCoachRepository(
                coachMessageDao = db.coachMessageDao(),
                geminiCoachClient = GeminiCoachClient(FakeApiKeyVault("test_thought_repo_1234"), transport),
                clockMillis = { FIXED_CLOCK_MILLIS },
                coachingCueDao = db.coachingCueDao(),
            )
            val runContext = sampleRunContext()

            assertTrue(repo.sendCoachPrompt(runContext, "Analyze my run", "gemini-4-hydrogen") is GeminiCoachResult.Success)
            val storedMessages = db.coachMessageDao().observeMessagesForWorkout(runContext.workoutKey).first()
            assertTrue(storedMessages.none { it.content.contains("Internal reasoning") })
            assertNotNull(db.coachingCueDao().getCue(CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS))

            transport.responseBody = buildGeminiPartsReply(
                JSONObject().put("thought", true).put("text", "Second turn hidden thought."),
                JSONObject().put("thoughtSignature", "sig-followup-002").put("text", """{"replyMarkdown":"Hold 136 BPM on hills."}"""),
            )
            assertTrue(repo.sendCoachPrompt(runContext, "What about hills?", "gemini-4-hydrogen") is GeminiCoachResult.Success)
            assertFalse(transport.lastRequestJson.contains("Internal reasoning"))
        } finally {
            db.close()
        }
    }

    /**
     * Verifies Issue #53: [GeminiCoachClient.generateTailoredStrengthVariants] and
     * [OfflineFirstCoachRepository.tailorWorkoutWithGemini] succeed when a `"thought": true`
     * reasoning part precedes the tailoring JSON payload.
     */
    @Test
    fun tailorWorkoutWithGemini_succeedsWhenThinkingPartPrecedesTailoringJson() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val transport = RecordingCoachHttpTransport(
                responseCode = HTTP_OK,
                responseBody = buildGeminiPartsReply(
                    JSONObject().put("thought", true).put("text", "Checking readiness: {\"variants\": incomplete"),
                    JSONObject().put("thoughtSignature", "sig-tailor-001").put("text", TAILOR_VARIANTS_REPLY_JSON),
                ),
            )
            val client = GeminiCoachClient(FakeApiKeyVault("test_tailor_thought_5678"), transport)
            val directOutcome = client.generateTailoredStrengthVariants("Tailor today's session", "gemini-4-hydrogen")
            assertTrue(directOutcome is GeminiCoachResult.Success)
            assertFalse((directOutcome as GeminiCoachResult.Success).replyText.contains("Checking readiness"))

            val repo = OfflineFirstCoachRepository(
                coachMessageDao = db.coachMessageDao(),
                geminiCoachClient = client,
                clockMillis = { FIXED_CLOCK_MILLIS },
                coachingCueDao = db.coachingCueDao(),
            )
            val template = StrengthSeedCatalog.defaultTemplates().first()
            val baselineNormal = sampleTailoredPlan(template = template, topWeightLbs = 185.0, setCount = 2)
            val baselines = mapOf(
                TailoredVariantsBundle.KEY_FRESH to baselineNormal,
                TailoredVariantsBundle.KEY_NORMAL to baselineNormal,
                TailoredVariantsBundle.KEY_SORE to baselineNormal,
                TailoredVariantsBundle.KEY_EXPRESS_30M to baselineNormal,
            )

            val bundle = repo.tailorWorkoutWithGemini(template, baselines, "s-thought-1", "gemini-4-hydrogen")
            assertNotNull(bundle)
            assertEquals("Hold loads smooth today.", bundle!!.rationale)
            assertEquals(EXPECTED_FRESH_TOP_WEIGHT_LBS, bundle.variants[TailoredVariantsBundle.KEY_FRESH]!!.exerciseDiffs.first().prescribedSets.first().weightLbs, 0.01)
        } finally {
            db.close()
        }
    }

    /**
     * Verifies Issue #53: a Gemini response containing only `"thought": true` parts and zero
     * answer parts resolves to [GeminiCoachResult.Failure] (`EMPTY_CANDIDATE_MESSAGE`) instead of
     * surfacing internal reasoning as a completed reply.
     */
    @Test
    fun generateCoachReply_whenCandidateContainsOnlyThoughtParts_returnsEmptyCandidateFailure() = runTest {
        val vault = FakeApiKeyVault("test_only_thought_9012")
        val transport = RecordingCoachHttpTransport(
            responseCode = HTTP_OK,
            responseBody = buildGeminiPartsReply(
                JSONObject().put("thought", true).put("text", "Only internal reasoning, no final output."),
                JSONObject().put("thought", true).put("text", "Still thinking..."),
            ),
        )
        val client = GeminiCoachClient(vault, transport)

        val coachOutcome = client.generateCoachReply(sampleRunContext(), emptyList(), "Analyze", "gemini-4-hydrogen")
        assertTrue(coachOutcome is GeminiCoachResult.Failure)
        assertTrue((coachOutcome as GeminiCoachResult.Failure).userMessage.contains("empty response"))

        val tailorOutcome = client.generateTailoredStrengthVariants("Tailor", "gemini-4-hydrogen")
        assertTrue(tailorOutcome is GeminiCoachResult.Failure)
        assertTrue((tailorOutcome as GeminiCoachResult.Failure).userMessage.contains("empty response"))
    }

    /**
     * Verifies [GeminiCoachClient.fetchAvailableModels] returns fallback options without network I/O
     * when [apiKey] is blank, and parses, filters (`generateContent` + Gemini only), and sorts
     * newest / Pro / Flash models first when `/v1beta/models` responds with 200 OK.
     */
    @Test
    fun fetchAvailableModels_filtersAndSortsGenerateContentGeminiModelsAndHandlesUnconfiguredFallback() = runTest {
        val vault = FakeApiKeyVault(activeKey = null)
        val offlineTransport = RecordingCoachHttpTransport()
        val offlineClient = GeminiCoachClient(apiKeyVault = vault, transport = offlineTransport)

        val unconfigured = offlineClient.fetchAvailableModels(apiKey = "")
        assertTrue(unconfigured is GeminiModelsResult.Fallback)
        assertEquals(0, offlineTransport.callCount)
        assertTrue(unconfigured.models.first().isAuto)

        val fakeSecret = "test_models_api_key_9012"
        val modelsPayload = """
            {
              "models": [
                {
                  "name": "models/embedding-001",
                  "displayName": "Embedding 001",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/aqa",
                  "displayName": "AQA",
                  "supportedGenerationMethods": ["generateAnswer"]
                },
                {
                  "name": "models/gemini-1.5-flash",
                  "displayName": "Gemini 1.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-2.5-pro",
                  "displayName": "Gemini 2.5 Pro",
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/gemini-3.1-pro-preview",
                  "displayName": "Gemini 3.1 Pro Preview",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3-flash-preview",
                  "displayName": "Gemini 3 Flash Preview",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()
        val transport = RecordingCoachHttpTransport(responseCode = HTTP_OK, responseBody = modelsPayload)
        val client = GeminiCoachClient(apiKeyVault = vault, transport = transport)

        val result = client.fetchAvailableModels(apiKey = fakeSecret)
        assertTrue(result is GeminiModelsResult.Success)
        assertEquals(GeminiCoachClient.GEMINI_API_BASE_URL, transport.lastEndpointUrl)
        assertEquals(fakeSecret, transport.lastApiKeyHeader)
        assertFalse(transport.lastEndpointUrl.contains(fakeSecret))

        val ids = result.models.map { it.modelId }
        assertEquals(
            listOf(
                GeminiModelOption.AUTO_MODEL_ID,
                "gemini-3.1-pro-preview",
                "gemini-3-flash-preview",
                "gemini-2.5-pro",
                "gemini-2.5-flash",
                "gemini-1.5-flash",
            ),
            ids,
        )
    }

    /**
     * Verifies [GeminiCoachClient.fetchAvailableModels] degrades gracefully when offline or rejected
     * without leaking secrets, and [GeminiCoachClient.generateCoachReply] supports arbitrary dynamic
     * model IDs while resolving `"auto"` to [GeminiCoachClient.DEFAULT_MODEL_ID].
     */
    @Test
    fun fetchAvailableModels_handlesOfflineFallbackAndSupportsDynamicAndAutoModelRequests() = runTest {
        val fakeSecret = "test_secret_models_offline_7777"
        val vault = FakeApiKeyVault(activeKey = fakeSecret)
        val failingTransport = RecordingCoachHttpTransport(
            failure = UnknownHostException("Unable to resolve host generativelanguage.googleapis.com with $fakeSecret"),
        )
        val failingClient = GeminiCoachClient(
            apiKeyVault = vault,
            transport = failingTransport,
            transientRetryDelayMillis = 0L,
        )

        val fallback = failingClient.fetchAvailableModels(apiKey = fakeSecret)
        assertTrue(fallback is GeminiModelsResult.Fallback)
        val reason = (fallback as GeminiModelsResult.Fallback).reason
        assertFalse(reason.contains(fakeSecret))
        assertTrue(fallback.models.first().isAuto)
        assertEquals(2, failingTransport.callCount)

        val dynamicTransport = RecordingCoachHttpTransport(
            responseCode = HTTP_OK,
            responseBody = buildGeminiJsonReply("Dynamic model ok"),
        )
        val dynamicClient = GeminiCoachClient(apiKeyVault = vault, transport = dynamicTransport)

        val dynamicResult = dynamicClient.generateCoachReply(
            context = sampleRunContext(),
            conversationHistory = emptyList(),
            userPrompt = "Check splits",
            modelId = "gemini-3.1-pro-preview",
        )
        assertTrue(dynamicResult is GeminiCoachResult.Success)
        assertTrue(dynamicTransport.lastEndpointUrl.endsWith("/gemini-3.1-pro-preview:generateContent"))

        val autoResult = dynamicClient.generateCoachReply(
            context = sampleRunContext(),
            conversationHistory = emptyList(),
            userPrompt = "Check splits",
            modelId = GeminiModelOption.AUTO_MODEL_ID,
        )
        assertTrue(autoResult is GeminiCoachResult.Success)
        assertTrue(dynamicTransport.lastEndpointUrl.endsWith("/${GeminiCoachClient.DEFAULT_MODEL_ID}:generateContent"))
    }

    /**
     * Wraps [text] inside a valid Gemini `generateContent` JSON candidate envelope.
     *
     * @param text Assistant reply text.
     */
    private fun buildGeminiJsonReply(text: String): String =
        """{"candidates":[{"content":{"role":"model","parts":[{"text":${JSONObject.quote(text)}}]}}]}"""

    /**
     * Wraps explicit candidate [parts] objects inside a Gemini `generateContent` JSON envelope.
     *
     * @param parts Ordered JSON part objects (`text`, optional `thought`, optional `thoughtSignature`).
     */
    private fun buildGeminiPartsReply(vararg parts: JSONObject): String {
        val partsArray = JSONArray().apply {
            parts.forEach { put(it) }
        }
        val content = JSONObject()
            .put("role", "model")
            .put("parts", partsArray)
        val candidate = JSONObject().put("content", content)
        return JSONObject().put("candidates", JSONArray().put(candidate)).toString()
    }

    /**
     * Builds a baseline [TailoredWorkoutPlan] fixture for tailoring cache-key tests.
     */
    private fun sampleTailoredPlan(
        template: WorkoutTemplate,
        topWeightLbs: Double,
        setCount: Int,
    ): TailoredWorkoutPlan = TailoredWorkoutPlan(
        templateId = template.templateId,
        templateTitle = template.title,
        isTimedCircuit = false,
        layoffTier = LayoffTier.NORMAL_1_10D,
        daysSinceSameTemplate = 4,
        contextPillText = "4d since Bench",
        rationale = "Baseline",
        focusBadge = "Normal",
        legsReadiness = LegsReadiness.NORMAL,
        timeBudget = TimeBudget.FULL,
        exerciseDiffs = listOf(
            TailoredExerciseDiff(
                slotIndex = 0,
                exerciseId = "barbell_bench_press",
                exerciseName = "Barbell Bench Press",
                movementPattern = MovementPattern.HORIZONTAL_PUSH,
                isAssistedMovement = false,
                previousTopWeightLbs = topWeightLbs,
                prescribedSets = List(setCount) { index ->
                    PrescribedSetSpec(
                        setNumber = index + 1,
                        setType = if (index == 0) SetType.TOP else SetType.WORKING,
                        weightLbs = topWeightLbs,
                        repsOrSeconds = 5,
                        isTimedSet = false,
                        targetRir = 2,
                    )
                },
                summaryBeforeAfter = "$topWeightLbs lb × 5",
            ),
        ),
    )

    /**
     * Creates a minimal [RunCoachContext] fixture for transport and repository tests.
     */
    private fun sampleRunContext(): RunCoachContext = RunCoachContext(
        run = AnalyzedRun(
            sessionId = "session-coach-1",
            displayTitle = "Morning Zone 2 Run",
            startTimeEpochMillis = FIXED_CLOCK_MILLIS,
            durationSeconds = SAMPLE_DURATION_SEC,
            distanceMeters = SAMPLE_DISTANCE_METERS,
            avgPaceSecondsPerKm = SAMPLE_PACE_SEC,
            avgHeartRateBpm = SAMPLE_BPM,
            maxHeartRateBpm = SAMPLE_MAX_BPM,
            zoneBreakdown = ZoneBreakdown(0L, SAMPLE_DURATION_SEC, 0L),
            efficiencyFactor = 1.0,
            cardiacDrift = null,
            longestContinuousZone2Seconds = SAMPLE_DURATION_SEC,
            runTag = RunTag.EASY_Z2,
            notes = "",
        ),
        zone2FloorBpm = FLOOR_BPM,
        zone2CeilingBpm = CEILING_BPM,
        runningStage = RunningStage.BASE_BUILDER_60M,
        baseBuilderProgress = BaseBuilderProgress(),
    )

    /**
     * Shared constants for [GeminiCoachClientTest].
     */
    companion object {
        private const val HTTP_OK: Int = 200
        private const val HTTP_NOT_FOUND: Int = 404
        private const val HTTP_TOO_MANY_REQUESTS: Int = 429
        private const val FIXED_CLOCK_MILLIS: Long = 1_795_650_000_000L
        private const val TWO_DAYS_MILLIS: Long = 2L * 86_400_000L
        private const val SAMPLE_DURATION_SEC: Long = 1_800L
        private const val SAMPLE_DISTANCE_METERS: Double = 3_600.0
        private const val SAMPLE_PACE_SEC: Int = 500
        private const val SAMPLE_BPM: Int = 136
        private const val SAMPLE_MAX_BPM: Int = 142
        private const val FLOOR_BPM: Int = 126
        private const val CEILING_BPM: Int = 144
        private const val EXPECTED_THREE_TURNS_IN_SECOND_CALL: Int = 3
        private const val EXPECTED_FOUR_PERSISTED_MESSAGES: Int = 4
        private const val EXPECTED_DEBRIEF_CAP_BPM: Int = 138
        private const val EXPECTED_FRESH_TOP_WEIGHT_LBS: Double = 190.0
        private val SAMPLE_DEBRIEF_JSON = """
            {
              "headline": "Steady aerobic control across 30 minutes.",
              "whatWentWell": ["Held 136 BPM average squarely inside Zone 2."],
              "diagnosis": ["No late-run cardiac drift observed."],
              "nextRunFocus": {
                "wholeRunCapBpm": 138,
                "openingPaceChip": "Open Km 1 ~8:10/km",
                "durabilityGoalChip": "Goal: 32m continuous",
                "summaryLine": "Keep early effort relaxed to build aerobic efficiency."
              }
            }
        """.trimIndent()
        private val TAILOR_VARIANTS_REPLY_JSON = """
            {
              "rationale": "Hold loads smooth today.",
              "variants": {
                "fresh": {"focusBadge": "Fresh", "exercises": [{"exerciseId": "barbell_bench_press", "topWeightLbs": 190.0, "targetRir": 2}]},
                "normal": {"focusBadge": "Normal", "exercises": [{"exerciseId": "barbell_bench_press", "topWeightLbs": 185.0, "targetRir": 2}]},
                "sore": {"focusBadge": "Protect Legs", "exercises": [{"exerciseId": "barbell_bench_press", "topWeightLbs": 180.0, "targetRir": 3}]},
                "express30": {"focusBadge": "Express 30m", "exercises": [{"exerciseId": "barbell_bench_press", "topWeightLbs": 185.0, "targetRir": 2}]}
              }
            }
        """.trimIndent()
    }
}

/**
 * Sequential [CoachHttpTransport] returning or throwing pre-configured outcomes in order.
 *
 * @property outcomes FIFO queue of [Result] pairs `(httpStatus, body)`.
 */
private class SequencedCoachHttpTransport(
    private val outcomes: ArrayDeque<Result<Pair<Int, String>>>,
) : CoachHttpTransport {
    /** Total requests received. */
    var callCount: Int = 0
    /** Most recent endpoint URL passed to [postGenerateContent]. */
    var lastEndpointUrl: String = ""

    override suspend fun postGenerateContent(
        endpointUrl: String,
        apiKey: String,
        requestJsonBody: String,
    ): Pair<Int, String> {
        callCount += 1
        lastEndpointUrl = endpointUrl
        val next = outcomes.removeFirst()
        return next.getOrThrow()
    }
}

/**
 * In-memory [ApiKeyVault] double for unit testing [GeminiCoachClient] without Android hardware keystore.
 *
 * @property activeKey Initial key string returned by [resolveActiveApiKey], or `null`.
 */
private class FakeApiKeyVault(
    private var activeKey: String?,
) : ApiKeyVault {
    private val mutableStatus = MutableStateFlow(computeStatus())

    /** Current masked status flow. */
    override val statusFlow: StateFlow<ApiKeyVaultStatus> = mutableStatus

    /** Returns [activeKey]. */
    override fun resolveActiveApiKey(): String? = activeKey

    /**
     * Updates [activeKey] in memory.
     *
     * @param rawApiKey Key string to store.
     */
    override fun saveUserApiKey(rawApiKey: String) {
        activeKey = rawApiKey.trim().takeIf { it.isNotEmpty() }
        mutableStatus.value = computeStatus()
    }

    /** Clears [activeKey]. */
    override fun clearUserApiKey() {
        activeKey = null
        mutableStatus.value = computeStatus()
    }

    /** Builds [ApiKeyVaultStatus] for [activeKey]. */
    private fun computeStatus(): ApiKeyVaultStatus {
        val key = activeKey ?: return ApiKeyVaultStatus()
        return ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, SecureApiKeyStore.maskApiKeyTail(key))
    }
}

/**
 * Recording [CoachHttpTransport] capturing outbound URL, key header, and JSON payload.
 *
 * @property responseCode HTTP status code returned when [failure] is `null`.
 * @property responseBody Raw body string returned when [failure] is `null`.
 * @property failure Optional exception thrown when [postGenerateContent] is invoked.
 */
private class RecordingCoachHttpTransport(
    var responseCode: Int = 200,
    var responseBody: String = "",
    var failure: Exception? = null,
) : CoachHttpTransport {
    /** Total requests received. */
    var callCount: Int = 0
    /** Last endpoint URL passed to [postGenerateContent]. */
    var lastEndpointUrl: String = ""
    /** Last `x-goog-api-key` value passed to [postGenerateContent]. */
    var lastApiKeyHeader: String = ""
    /** Last serialized JSON request body. */
    var lastRequestJson: String = ""

    /**
     * Records request parameters and returns `(responseCode, responseBody)` or throws [failure].
     *
     * @param endpointUrl Outbound Gemini endpoint URL.
     * @param apiKey Secret key header value.
     * @param requestJsonBody Serialized JSON body.
     */
    override suspend fun postGenerateContent(
        endpointUrl: String,
        apiKey: String,
        requestJsonBody: String,
    ): Pair<Int, String> {
        callCount += 1
        lastEndpointUrl = endpointUrl
        lastApiKeyHeader = apiKey
        lastRequestJson = requestJsonBody
        failure?.let { throw it }
        return responseCode to responseBody
    }

    override suspend fun getJson(
        endpointUrl: String,
        apiKey: String,
    ): Pair<Int, String> {
        callCount += 1
        lastEndpointUrl = endpointUrl
        lastApiKeyHeader = apiKey
        failure?.let { throw it }
        return responseCode to responseBody
    }
}

/**
 * In-memory [CoachMessageDao] test double supporting deterministic coroutine unit tests.
 */
private class InMemoryCoachMessageDao : CoachMessageDao {
    private var nextId: Long = 1L
    private val itemsFlow = MutableStateFlow<List<CoachMessageEntity>>(emptyList())

    /** Streams all stored [CoachMessageEntity] items. */
    override fun observeAllMessages(): Flow<List<CoachMessageEntity>> = itemsFlow

    /**
     * Streams messages matching [workoutKey].
     *
     * @param workoutKey Target workout key.
     */
    override fun observeMessagesForWorkout(workoutKey: String): Flow<List<CoachMessageEntity>> =
        MutableStateFlow(itemsFlow.value.filter { it.workoutKey == workoutKey })

    /**
     * Returns messages matching any key in [workoutKeys].
     *
     * @param workoutKeys Candidate workout keys.
     */
    override suspend fun getMessagesForWorkoutKeys(workoutKeys: List<String>): List<CoachMessageEntity> =
        itemsFlow.value.filter { it.workoutKey in workoutKeys }

    /**
     * Appends [entity] with an auto-incremented row ID.
     *
     * @param entity Message entity to store.
     */
    override suspend fun insertMessage(entity: CoachMessageEntity): Long {
        val assigned = entity.copy(id = nextId++)
        itemsFlow.value = itemsFlow.value + assigned
        return assigned.id
    }

    /**
     * Removes messages matching any key in [workoutKeys].
     *
     * @param workoutKeys Keys to delete.
     */
    override suspend fun deleteMessagesForWorkoutKeys(workoutKeys: List<String>) {
        itemsFlow.value = itemsFlow.value.filterNot { it.workoutKey in workoutKeys }
    }
}
