package com.ravi.fit.data.ai

import com.ravi.fit.data.local.CoachMessageDao
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.RunCoachContext
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals("••••2345", SecureApiKeyStore.maskApiKeyTail(fakeSecret))
    }

    /**
     * Wraps [text] inside a valid Gemini `generateContent` JSON candidate envelope.
     *
     * @param text Assistant reply text.
     */
    private fun buildGeminiJsonReply(text: String): String =
        """{"candidates":[{"content":{"role":"model","parts":[{"text":"$text"}]}}]}"""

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
        private const val HTTP_TOO_MANY_REQUESTS: Int = 429
        private const val FIXED_CLOCK_MILLIS: Long = 1_795_650_000_000L
        private const val SAMPLE_DURATION_SEC: Long = 1_800L
        private const val SAMPLE_DISTANCE_METERS: Double = 3_600.0
        private const val SAMPLE_PACE_SEC: Int = 500
        private const val SAMPLE_BPM: Int = 136
        private const val SAMPLE_MAX_BPM: Int = 142
        private const val FLOOR_BPM: Int = 126
        private const val CEILING_BPM: Int = 144
        private const val EXPECTED_THREE_TURNS_IN_SECOND_CALL: Int = 3
        private const val EXPECTED_FOUR_PERSISTED_MESSAGES: Int = 4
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
