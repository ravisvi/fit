package com.ravi.fit.data.ai

import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.WorkoutCoachContext
import java.io.BufferedReader
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Outcome of a single Cloud Gemini Coach generation call.
 */
sealed interface GeminiCoachResult {
    /**
     * Successful response containing the assistant's coaching reply text.
     *
     * @property replyText Trimmed markdown/plain reply returned by the Gemini model.
     */
    data class Success(val replyText: String) : GeminiCoachResult

    /**
     * Actionable failure returned when the API key is missing, quota is exceeded, or network fails.
     *
     * @property userMessage Safe, human-readable error message (guaranteed free of API key secrets).
     */
    data class Failure(val userMessage: String) : GeminiCoachResult
}

/**
 * Low-level HTTP transport boundary for executing Gemini `generateContent` POST calls, enabling
 * deterministic unit tests without live network sockets.
 */
interface CoachHttpTransport {
    /**
     * Executes an HTTPS POST against [endpointUrl] passing [apiKey] strictly via request header.
     *
     * @param endpointUrl Full HTTPS endpoint URL without query-string secrets.
     * @param apiKey Active Gemini API key sent in `x-goog-api-key`.
     * @param requestJsonBody UTF-8 JSON request payload string.
     * @return Pair of `(httpStatusCode, responseBodyText)`.
     */
    suspend fun postGenerateContent(
        endpointUrl: String,
        apiKey: String,
        requestJsonBody: String,
    ): Pair<Int, String>
}

/**
 * Production [CoachHttpTransport] backed by Android's native [HttpsURLConnection] with zero
 * third-party networking dependencies and zero API keys in URLs.
 *
 * @property ioDispatcher Coroutine dispatcher executing blocking socket I/O.
 */
class HttpsUrlConnectionCoachTransport(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CoachHttpTransport {

    /**
     * Sends [requestJsonBody] via HTTPS POST to [endpointUrl] with `x-goog-api-key` header.
     *
     * @param endpointUrl Full HTTPS endpoint URL without query-string secrets.
     * @param apiKey Active Gemini API key sent in `x-goog-api-key`.
     * @param requestJsonBody UTF-8 JSON request payload string.
     */
    override suspend fun postGenerateContent(
        endpointUrl: String,
        apiKey: String,
        requestJsonBody: String,
    ): Pair<Int, String> = withContext(ioDispatcher) {
        val connection = (URL(endpointUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = HTTP_METHOD_POST
            connectTimeout = CONNECT_TIMEOUT_MILLIS
            readTimeout = READ_TIMEOUT_MILLIS
            useCaches = false
            doInput = true
            doOutput = true
            setRequestProperty(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON)
            setRequestProperty(HEADER_API_KEY, apiKey)
        }
        try {
            connection.outputStream.use { output ->
                output.write(requestJsonBody.encodeToByteArray())
            }
            val statusCode = connection.responseCode
            val stream = if (statusCode in HTTP_OK_START..HTTP_OK_END) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            statusCode to readUtf8Stream(stream)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Reads [stream] completely as UTF-8 text, returning an empty string if [stream] is `null`.
     *
     * @param stream Optional response or error [InputStream] from [HttpURLConnection].
     */
    private fun readUtf8Stream(stream: InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
    }

    /**
     * Socket timeout and HTTP header constants for Gemini REST requests.
     */
    companion object {
        private const val HTTP_METHOD_POST: String = "POST"
        private const val HEADER_CONTENT_TYPE: String = "Content-Type"
        private const val CONTENT_TYPE_JSON: String = "application/json; charset=utf-8"
        private const val HEADER_API_KEY: String = "x-goog-api-key"
        private const val CONNECT_TIMEOUT_MILLIS: Int = 15_000
        private const val READ_TIMEOUT_MILLIS: Int = 45_000
        private const val HTTP_OK_START: Int = 200
        private const val HTTP_OK_END: Int = 299
    }
}

/**
 * Cloud Gemini AI Performance Coach client supporting multi-turn analysis for both Running splits
 * and Strength workouts while keeping API keys strictly inside [ApiKeyVault].
 *
 * @property apiKeyVault Secure vault supplying the active Gemini API key.
 * @property transport HTTPS transport executing `generateContent` requests.
 * @property transientRetryDelayMillis Delay in milliseconds before retrying once on transient DNS/socket errors.
 */
class GeminiCoachClient(
    private val apiKeyVault: ApiKeyVault,
    private val transport: CoachHttpTransport = HttpsUrlConnectionCoachTransport(),
    private val transientRetryDelayMillis: Long = TRANSIENT_RETRY_DELAY_MILLIS,
) {

    /**
     * Sends [userPrompt] alongside [context] telemetry and prior [conversationHistory] to the
     * selected Gemini [modelId], returning a [GeminiCoachResult].
     *
     * @param context Unified [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param conversationHistory Prior persisted turns in chronological order (excluding [userPrompt]).
     * @param userPrompt New question or analysis prompt from the athlete.
     * @param modelId Target Gemini model identifier (e.g., `"gemini-2.5-pro"` or `"gemini-2.5-flash"`).
     */
    suspend fun generateCoachReply(
        context: WorkoutCoachContext,
        conversationHistory: List<CoachChatMessage>,
        userPrompt: String,
        modelId: String,
    ): GeminiCoachResult {
        val apiKey = apiKeyVault.resolveActiveApiKey()
            ?: return GeminiCoachResult.Failure(MISSING_API_KEY_MESSAGE)
        val requestBody = buildGenerateContentJson(
            context = context,
            conversationHistory = conversationHistory,
            userPrompt = userPrompt,
        )
        val candidateModels = buildFailoverModelChain(sanitizeModelId(modelId))
        return executeWithModelFailover(
            candidateModels = candidateModels,
            apiKey = apiKey,
            requestBody = requestBody,
        )
    }

    /**
     * Requests a single-turn structured JSON multi-variant strength tailoring payload for [prompt]
     * using [modelId] with automatic model failover.
     *
     * @param prompt Self-contained strength tailoring prompt built by `CoachPromptBuilder`.
     * @param modelId Target Gemini model identifier.
     */
    suspend fun generateTailoredStrengthVariants(
        prompt: String,
        modelId: String = DEFAULT_MODEL_ID,
    ): GeminiCoachResult {
        val apiKey = apiKeyVault.resolveActiveApiKey()
            ?: return GeminiCoachResult.Failure(MISSING_API_KEY_MESSAGE)
        val requestBody = JSONObject()
            .put("contents", JSONArray().put(buildRoleTurnJson(API_ROLE_USER, prompt)))
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", COACH_TEMPERATURE)
                    .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                    .put("responseMimeType", RESPONSE_MIME_TYPE_JSON),
            )
            .toString()
        val candidateModels = buildFailoverModelChain(sanitizeModelId(modelId))
        return executeWithModelFailover(
            candidateModels = candidateModels,
            apiKey = apiKey,
            requestBody = requestBody,
        )
    }

    /**
     * Tries each model in [candidateModels] sequentially, failing over automatically only when a
     * model times out or returns `404` (retired), `429` (quota exhausted), or `503` (transient high
     * demand), while retaining the most actionable failure (preferring `429` over secondary `404`).
     *
     * @param candidateModels Ordered distinct list of Gemini model IDs to attempt.
     * @param apiKey Active Gemini API key.
     * @param requestBody Serialized JSON request payload.
     */
    private suspend fun executeWithModelFailover(
        candidateModels: List<String>,
        apiKey: String,
        requestBody: String,
    ): GeminiCoachResult {
        var bestFailure: GeminiCoachResult? = null
        var bestFailurePriority = Int.MIN_VALUE
        for (candidateModel in candidateModels) {
            val endpointUrl = "$GEMINI_API_BASE_URL/$candidateModel:generateContent"
            val attempt = executeSingleModelAttempt(endpointUrl, apiKey, requestBody)
            if (attempt.result is GeminiCoachResult.Success || !attempt.shouldFailover) {
                return attempt.result
            }
            val priority = failurePriority(attempt.httpStatusCode)
            if (bestFailure == null || priority > bestFailurePriority) {
                bestFailure = attempt.result
                bestFailurePriority = priority
            }
        }
        return bestFailure ?: GeminiCoachResult.Failure(DEFAULT_NETWORK_ERROR)
    }

    /**
     * Executes one HTTPS POST attempt against [endpointUrl], performing one bounded retry after
     * [TRANSIENT_RETRY_DELAY_MILLIS] on transient DNS/socket setup errors, and flags whether
     * model failover applies.
     *
     * @param endpointUrl Full HTTPS Gemini `generateContent` URL.
     * @param apiKey Active Gemini API key.
     * @param requestBody Serialized JSON request payload.
     */
    private suspend fun executeSingleModelAttempt(
        endpointUrl: String,
        apiKey: String,
        requestBody: String,
    ): ModelAttemptOutcome {
        return try {
            val (statusCode, rawBody) = executeTransportWithTransientRetry(
                endpointUrl = endpointUrl,
                apiKey = apiKey,
                requestBody = requestBody,
            )
            val outcome = parseHttpOutcome(statusCode = statusCode, rawBody = rawBody, apiKey = apiKey)
            val retryNextModel = statusCode in FAILOVER_HTTP_STATUS_CODES
            ModelAttemptOutcome(
                result = outcome,
                shouldFailover = retryNextModel,
                httpStatusCode = statusCode,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            ModelAttemptOutcome(
                result = GeminiCoachResult.Failure(mapNetworkExceptionMessage(exception, apiKey)),
                shouldFailover = exception is SocketTimeoutException,
            )
        }
    }

    /**
     * Executes [CoachHttpTransport.postGenerateContent] and retries once after
     * [TRANSIENT_RETRY_DELAY_MILLIS] when a transient DNS or connection-setup error occurs.
     *
     * @param endpointUrl Full HTTPS Gemini `generateContent` URL.
     * @param apiKey Active Gemini API key.
     * @param requestBody Serialized JSON request payload.
     */
    private suspend fun executeTransportWithTransientRetry(
        endpointUrl: String,
        apiKey: String,
        requestBody: String,
    ): Pair<Int, String> {
        return try {
            transport.postGenerateContent(
                endpointUrl = endpointUrl,
                apiKey = apiKey,
                requestJsonBody = requestBody,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            if (!isTransientConnectionException(exception)) {
                throw exception
            }
            // Wait past Android's 2s negative InetAddress DNS cache during Wi-Fi/cellular handoff.
            delay(transientRetryDelayMillis)
            transport.postGenerateContent(
                endpointUrl = endpointUrl,
                apiKey = apiKey,
                requestJsonBody = requestBody,
            )
        }
    }

    /**
     * Returns `true` when [exception] represents a transient DNS resolution or socket-setup failure.
     *
     * @param exception Network exception thrown by [CoachHttpTransport].
     */
    private fun isTransientConnectionException(exception: Exception): Boolean =
        exception is UnknownHostException ||
            exception is ConnectException ||
            exception is NoRouteToHostException ||
            exception is SocketException

    /**
     * Maps [exception] to athlete-friendly guidance without leaking raw hostnames, libc strings, or
     * [apiKey] secrets.
     *
     * @param exception Network exception thrown during a Gemini request.
     * @param apiKey Active Gemini API key scrubbed defensively from generic messages.
     */
    private fun mapNetworkExceptionMessage(
        exception: Exception,
        apiKey: String,
    ): String {
        if (isTransientConnectionException(exception)) {
            return DEFAULT_NETWORK_ERROR
        }
        if (exception is SocketTimeoutException) {
            return TIMEOUT_NETWORK_ERROR
        }
        val scrubbed = scrubSecret(exception.message, apiKey)
        return if (scrubbed.isBlank()) {
            DEFAULT_NETWORK_ERROR
        } else {
            "Network error calling Gemini Coach: $scrubbed"
        }
    }

    /**
     * Ranks failover failure priority so an actionable primary `429` quota limit is preserved over
     * secondary `404` or socket timeout failures on fallback models.
     *
     * @param httpStatusCode HTTP status code from the attempt, or `null` on socket timeout.
     */
    private fun failurePriority(httpStatusCode: Int?): Int = when (httpStatusCode) {
        HTTP_RATE_LIMITED -> PRIORITY_RATE_LIMITED
        HTTP_SERVICE_UNAVAILABLE -> PRIORITY_TRANSIENT_SERVER
        null -> PRIORITY_NETWORK_FAILURE
        else -> PRIORITY_OTHER_HTTP
    }

    /**
     * Builds the ordered model failover list starting with [primaryModelId] followed by verified
     * live fallback models (`gemini-3-flash-preview` -> `gemini-3.1-flash-lite`).
     *
     * @param primaryModelId Sanitized model ID chosen by the user.
     */
    private fun buildFailoverModelChain(primaryModelId: String): List<String> =
        (listOf(primaryModelId) + FALLBACK_MODEL_IDS).distinct()

    /**
     * Builds the `generateContent` JSON body embedding `systemInstruction`, workout telemetry,
     * multi-turn `contents`, and `generationConfig`.
     *
     * @param context Active [WorkoutCoachContext] serialized into the opening turn.
     * @param conversationHistory Prior [CoachChatMessage] turns for multi-turn continuity.
     * @param userPrompt Latest athlete prompt to append as the final `"user"` turn.
     */
    internal fun buildGenerateContentJson(
        context: WorkoutCoachContext,
        conversationHistory: List<CoachChatMessage>,
        userPrompt: String,
    ): String {
        val root = JSONObject()
        root.put("systemInstruction", buildTextPartsObject(CoachPromptBuilder.buildSystemInstruction(context)))
        root.put("contents", buildContentsArray(context, conversationHistory, userPrompt))
        root.put(
            "generationConfig",
            JSONObject()
                .put("temperature", COACH_TEMPERATURE)
                .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                .put("responseMimeType", RESPONSE_MIME_TYPE_JSON),
        )
        return root.toString()
    }

    /**
     * Assembles the multi-turn `contents` array, anchoring the structured workout telemetry in the
     * first `"user"` turn so follow-up questions always retain full split/set context.
     *
     * @param context Active [WorkoutCoachContext] providing telemetry.
     * @param conversationHistory Existing chronological chat messages.
     * @param userPrompt Current user question or default analysis request.
     */
    private fun buildContentsArray(
        context: WorkoutCoachContext,
        conversationHistory: List<CoachChatMessage>,
        userPrompt: String,
    ): JSONArray {
        val contents = JSONArray()
        val telemetryBrief = CoachPromptBuilder.buildWorkoutTelemetryBrief(context)
        val effectivePrompt = userPrompt.trim().ifEmpty { CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT }
        if (conversationHistory.isEmpty()) {
            val combinedOpening = "$telemetryBrief\n\nAthlete Request: $effectivePrompt"
            contents.put(buildRoleTurnJson(API_ROLE_USER, combinedOpening))
            return contents
        }
        val firstTurn = conversationHistory.first()
        val anchoredFirstContent = "$telemetryBrief\n\nAthlete Request: ${firstTurn.content}"
        contents.put(buildRoleTurnJson(API_ROLE_USER, anchoredFirstContent))
        conversationHistory.drop(1).forEach { turn ->
            val apiRole = if (turn.role == CoachRole.USER) API_ROLE_USER else API_ROLE_MODEL
            contents.put(buildRoleTurnJson(apiRole, turn.content))
        }
        contents.put(buildRoleTurnJson(API_ROLE_USER, effectivePrompt))
        return contents
    }

    /**
     * Creates a single Gemini `contents` item (`{"role": role, "parts": [{"text": text}]}`).
     *
     * @param role Gemini API role (`"user"` or `"model"`).
     * @param text Turn text body.
     */
    private fun buildRoleTurnJson(
        role: String,
        text: String,
    ): JSONObject = buildTextPartsObject(text).put("role", role)

    /**
     * Creates a `{"parts": [{"text": text}]}` JSON structure.
     *
     * @param text Text string placed inside the first part.
     */
    private fun buildTextPartsObject(text: String): JSONObject =
        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))

    /**
     * Parses a Gemini HTTP response into [GeminiCoachResult.Success] or [GeminiCoachResult.Failure],
     * rejecting truncated (`MAX_TOKENS`) or policy-blocked (`SAFETY`, `RECITATION`) candidates.
     *
     * @param statusCode HTTP status code returned by `generativelanguage.googleapis.com`.
     * @param rawBody Raw UTF-8 JSON body text.
     * @param apiKey Active API key scrubbed defensively from any error string.
     */
    private fun parseHttpOutcome(
        statusCode: Int,
        rawBody: String,
        apiKey: String,
    ): GeminiCoachResult {
        if (statusCode !in HTTP_OK_START..HTTP_OK_END) {
            return GeminiCoachResult.Failure(extractApiErrorMessage(statusCode, rawBody, apiKey))
        }
        val finishReason = extractCandidateFinishReason(rawBody)
        if (finishReason in BLOCKED_FINISH_REASONS) {
            return GeminiCoachResult.Failure(buildBlockedFinishReasonMessage(finishReason))
        }
        val extractedText = extractCandidateText(rawBody)
        if (extractedText.isBlank()) {
            return GeminiCoachResult.Failure(EMPTY_CANDIDATE_MESSAGE)
        }
        return GeminiCoachResult.Success(extractedText)
    }

    /**
     * Extracts `candidates[0].finishReason` in uppercase, or `""` when absent.
     *
     * @param rawBody Raw HTTP 200 JSON payload from Gemini.
     */
    private fun extractCandidateFinishReason(rawBody: String): String {
        return try {
            val candidates = JSONObject(rawBody).optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            candidates.getJSONObject(0).optString("finishReason", "").trim().uppercase()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Maps [finishReason] (`MAX_TOKENS`, `SAFETY`, `RECITATION`) to an athlete-friendly error message.
     *
     * @param finishReason Normalized uppercase candidate `finishReason`.
     */
    private fun buildBlockedFinishReasonMessage(finishReason: String): String = when (finishReason) {
        FINISH_REASON_MAX_TOKENS ->
            "Gemini's reply was cut off at the token limit before finishing. Ask a shorter follow-up or try again."
        FINISH_REASON_SAFETY ->
            "Gemini withheld this reply due to safety filters. Try rephrasing your question."
        FINISH_REASON_RECITATION ->
            "Gemini withheld this reply due to recitation filters. Try rephrasing your question."
        else -> EMPTY_CANDIDATE_MESSAGE
    }

    /**
     * Extracts concatenated non-thought answer text parts from `candidates[0].content.parts`,
     * excluding internal reasoning parts marked `"thought": true` while retaining parts where
     * `"thought"` is omitted or `false` (including parts carrying `"thoughtSignature"`).
     *
     * @param rawBody Raw HTTP 200 JSON payload from Gemini.
     */
    private fun extractCandidateText(rawBody: String): String {
        return try {
            val candidates = JSONObject(rawBody).optJSONArray("candidates") ?: return ""
            val firstCandidate = candidates.optJSONObject(0) ?: return ""
            val parts = firstCandidate
                .optJSONObject("content")
                ?.optJSONArray("parts") ?: return ""
            buildString {
                for (index in 0 until parts.length()) {
                    val part = parts.optJSONObject(index) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    append(part.optString("text", ""))
                }
            }.trim()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Maps non-2xx Gemini API responses (`400`, `401/403`, `429`, `5xx`) into clear guidance.
     *
     * @param statusCode Non-2xx HTTP status code.
     * @param rawBody Optional JSON error payload.
     * @param apiKey Active API key scrubbed defensively.
     */
    private fun extractApiErrorMessage(
        statusCode: Int,
        rawBody: String,
        apiKey: String,
    ): String {
        val serverMessage = try {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        val cleanServerMessage = scrubSecret(serverMessage, apiKey)
        return when (statusCode) {
            HTTP_UNAUTHORIZED, HTTP_FORBIDDEN ->
                "Gemini API key rejected (HTTP $statusCode). Check your key in Settings → AI Coach."
            HTTP_RATE_LIMITED ->
                "Gemini API quota/rate limit reached (HTTP 429). Try switching model to Gemini 3 Flash in Settings."
            else -> if (cleanServerMessage.isNotEmpty()) {
                "Gemini Coach error (HTTP $statusCode): $cleanServerMessage"
            } else {
                "Gemini Coach request failed (HTTP $statusCode)."
            }
        }
    }

    /**
     * Sanitizes [rawModelId] to a safe path token, defaulting to [DEFAULT_MODEL_ID].
     *
     * @param rawModelId User-selected or persisted Gemini model identifier.
     */
    private fun sanitizeModelId(rawModelId: String): String {
        val cleaned = rawModelId.trim().removePrefix("models/")
        val isSafe = cleaned.isNotEmpty() && cleaned.all { ch ->
            ch.isLetterOrDigit() || ch == '-' || ch == '.' || ch == '_'
        }
        return if (isSafe) cleaned else DEFAULT_MODEL_ID
    }

    /**
     * Replaces any accidental occurrence of [apiKey] in [rawText] with `"[REDACTED]"`.
     *
     * @param rawText Candidate diagnostic string, if any.
     * @param apiKey Active secret string to scrub.
     */
    private fun scrubSecret(
        rawText: String?,
        apiKey: String,
    ): String {
        if (rawText.isNullOrBlank()) return ""
        if (apiKey.isBlank()) return rawText.trim()
        return rawText.replace(apiKey, "[REDACTED]").trim()
    }

    /**
     * Result of a single model invocation carrying failover eligibility and optional HTTP status code.
     *
     * @property result Parsed [GeminiCoachResult].
     * @property shouldFailover `true` when the next candidate model should be attempted.
     * @property httpStatusCode HTTP response status code, or `null` when an exception occurred.
     */
    private data class ModelAttemptOutcome(
        val result: GeminiCoachResult,
        val shouldFailover: Boolean,
        val httpStatusCode: Int? = null,
    )

    /**
     * Endpoint, model, and error-copy constants for [GeminiCoachClient].
     */
    companion object {
        /** Base HTTPS endpoint for Google AI Studio / Gemini REST v1beta models. */
        const val GEMINI_API_BASE_URL: String =
            "https://generativelanguage.googleapis.com/v1beta/models"

        /** Default reasoning model used when no custom model ID is provided. */
        const val DEFAULT_MODEL_ID: String = "gemini-4-hydrogen"

        /** Actionable message shown when no API key is configured yet. */
        const val MISSING_API_KEY_MESSAGE: String =
            "Add your Gemini API key in Settings → AI Coach (encrypted on-device, never uploaded to Git) " +
                "or tap \"Share Brief to Gemini App\" to open this workout in your Google Gemini app."

        private val FALLBACK_MODEL_IDS: List<String> = listOf(
            "gemini-3-flash-preview",
            "gemini-3.1-flash-lite",
        )
        private val FAILOVER_HTTP_STATUS_CODES: Set<Int> = setOf(404, 429, 503)
        private const val FINISH_REASON_MAX_TOKENS: String = "MAX_TOKENS"
        private const val FINISH_REASON_SAFETY: String = "SAFETY"
        private const val FINISH_REASON_RECITATION: String = "RECITATION"
        private val BLOCKED_FINISH_REASONS: Set<String> = setOf(
            FINISH_REASON_MAX_TOKENS,
            FINISH_REASON_SAFETY,
            FINISH_REASON_RECITATION,
        )
        private const val API_ROLE_USER: String = "user"
        private const val API_ROLE_MODEL: String = "model"
        private const val RESPONSE_MIME_TYPE_JSON: String = "application/json"
        private const val COACH_TEMPERATURE: Double = 0.35
        private const val MAX_OUTPUT_TOKENS: Int = 8192
        private const val HTTP_OK_START: Int = 200
        private const val HTTP_OK_END: Int = 299
        private const val HTTP_UNAUTHORIZED: Int = 401
        private const val HTTP_FORBIDDEN: Int = 403
        private const val HTTP_RATE_LIMITED: Int = 429
        private const val HTTP_SERVICE_UNAVAILABLE: Int = 503
        private const val PRIORITY_RATE_LIMITED: Int = 3
        private const val PRIORITY_TRANSIENT_SERVER: Int = 2
        private const val PRIORITY_OTHER_HTTP: Int = 1
        private const val PRIORITY_NETWORK_FAILURE: Int = 0
        private const val TRANSIENT_RETRY_DELAY_MILLIS: Long = 2_000L
        private const val DEFAULT_NETWORK_ERROR: String =
            "Unable to reach Gemini Coach right now. Check your internet connection and try again."
        private const val TIMEOUT_NETWORK_ERROR: String =
            "Gemini Coach timed out before finishing. Check your connection and tap Retry."
        private const val EMPTY_CANDIDATE_MESSAGE: String =
            "Gemini returned an empty response. Try asking again or switching models in Settings."
    }
}
