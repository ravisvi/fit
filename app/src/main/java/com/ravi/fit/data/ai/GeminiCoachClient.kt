package com.ravi.fit.data.ai

import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.WorkoutCoachContext
import java.io.BufferedReader
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
 */
class GeminiCoachClient(
    private val apiKeyVault: ApiKeyVault,
    private val transport: CoachHttpTransport = HttpsUrlConnectionCoachTransport(),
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
     * model returns `404` (retired), `429` (quota exhausted), or `503` (transient high demand).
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
        var lastFailure: GeminiCoachResult = GeminiCoachResult.Failure(DEFAULT_NETWORK_ERROR)
        for (candidateModel in candidateModels) {
            val endpointUrl = "$GEMINI_API_BASE_URL/$candidateModel:generateContent"
            val (outcome, shouldFailover) = executeSingleModelAttempt(endpointUrl, apiKey, requestBody)
            if (outcome is GeminiCoachResult.Success || !shouldFailover) {
                return outcome
            }
            lastFailure = outcome
        }
        return lastFailure
    }

    /**
     * Executes one HTTPS POST attempt against [endpointUrl] and flags whether failover applies.
     *
     * @param endpointUrl Full HTTPS Gemini `generateContent` URL.
     * @param apiKey Active Gemini API key.
     * @param requestBody Serialized JSON request payload.
     */
    private suspend fun executeSingleModelAttempt(
        endpointUrl: String,
        apiKey: String,
        requestBody: String,
    ): Pair<GeminiCoachResult, Boolean> {
        return try {
            val (statusCode, rawBody) = transport.postGenerateContent(
                endpointUrl = endpointUrl,
                apiKey = apiKey,
                requestJsonBody = requestBody,
            )
            val outcome = parseHttpOutcome(statusCode = statusCode, rawBody = rawBody, apiKey = apiKey)
            val retryNextModel = statusCode in FAILOVER_HTTP_STATUS_CODES
            outcome to retryNextModel
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            val scrubbed = scrubSecret(exception.message, apiKey)
            val message = if (scrubbed.isBlank()) {
                DEFAULT_NETWORK_ERROR
            } else {
                "Network error calling Gemini Coach: $scrubbed"
            }
            GeminiCoachResult.Failure(message) to false
        }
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
     * Parses a Gemini HTTP response into [GeminiCoachResult.Success] or [GeminiCoachResult.Failure].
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
        val extractedText = extractCandidateText(rawBody)
        if (extractedText.isBlank()) {
            return GeminiCoachResult.Failure(EMPTY_CANDIDATE_MESSAGE)
        }
        return GeminiCoachResult.Success(extractedText)
    }

    /**
     * Extracts concatenated text parts from `candidates[0].content.parts`.
     *
     * @param rawBody Raw HTTP 200 JSON payload from Gemini.
     */
    private fun extractCandidateText(rawBody: String): String {
        return try {
            val candidates = JSONObject(rawBody).optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts") ?: return ""
            buildString {
                for (index in 0 until parts.length()) {
                    append(parts.getJSONObject(index).optString("text", ""))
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
                "Gemini API quota/rate limit reached (HTTP 429). Try switching model to Gemini 2.5 Flash in Settings."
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
        private const val API_ROLE_USER: String = "user"
        private const val API_ROLE_MODEL: String = "model"
        private const val RESPONSE_MIME_TYPE_JSON: String = "application/json"
        private const val COACH_TEMPERATURE: Double = 0.35
        private const val MAX_OUTPUT_TOKENS: Int = 4096
        private const val HTTP_OK_START: Int = 200
        private const val HTTP_OK_END: Int = 299
        private const val HTTP_UNAUTHORIZED: Int = 401
        private const val HTTP_FORBIDDEN: Int = 403
        private const val HTTP_RATE_LIMITED: Int = 429
        private const val DEFAULT_NETWORK_ERROR: String =
            "Unable to reach Gemini API. Check your internet connection and try again."
        private const val EMPTY_CANDIDATE_MESSAGE: String =
            "Gemini returned an empty response. Try asking again or switching models in Settings."
    }
}
