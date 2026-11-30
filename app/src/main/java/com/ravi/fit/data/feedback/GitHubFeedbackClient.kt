package com.ravi.fit.data.feedback

import android.util.Base64
import com.ravi.fit.BuildConfig
import com.ravi.fit.domain.feedback.FeedbackBundleBuilder
import com.ravi.fit.domain.feedback.FeedbackDraft
import com.ravi.fit.domain.feedback.FeedbackSubmitResult
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Injectable HTTPS transport contract for GitHub REST API calls so unit tests verify screenshot
 * upload, 403 partial fallback, and offline handling deterministically without live network I/O.
 */
fun interface FeedbackHttpTransport {
    /**
     * Executes an HTTPS request with [method] (`"POST"` or `"PUT"`) against [urlString],
     * authorizing with [token] and transmitting [jsonBody], returning `(httpCode, responseBody)`.
     *
     * @param method HTTP verb (`"POST"` or `"PUT"`).
     * @param urlString Fully qualified GitHub REST API URL.
     * @param token Fine-grained GitHub Personal Access Token sent via `Authorization: Bearer`.
     * @param jsonBody Serialized UTF-8 JSON request body.
     */
    fun execute(
        method: String,
        urlString: String,
        token: String,
        jsonBody: String,
    ): Pair<Int, String>
}

/**
 * Production native [FeedbackHttpTransport] backed strictly by [HttpsURLConnection] with zero
 * third-party networking libraries.
 */
object NativeGitHubHttpTransport : FeedbackHttpTransport {
    private const val CONNECT_TIMEOUT_MILLIS: Int = 15_000
    private const val READ_TIMEOUT_MILLIS: Int = 20_000
    private const val GITHUB_API_VERSION: String = "2022-11-28"
    private const val USER_AGENT: String = "SimplyFit-Android"

    /**
     * Executes [method] against [urlString] using [HttpsURLConnection] and returns `(statusCode, body)`.
     *
     * @param method HTTP verb (`"POST"` or `"PUT"`).
     * @param urlString Target GitHub REST endpoint URL.
     * @param token Fine-grained GitHub PAT used strictly in the `Authorization` header.
     * @param jsonBody UTF-8 JSON payload string.
     */
    override fun execute(
        method: String,
        urlString: String,
        token: String,
        jsonBody: String,
    ): Pair<Int, String> {
        val connection = (URL(urlString).openConnection() as HttpsURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MILLIS
            readTimeout = READ_TIMEOUT_MILLIS
            doOutput = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", GITHUB_API_VERSION)
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            connection.outputStream.use { out ->
                out.write(jsonBody.encodeToByteArray())
            }
            val statusCode = connection.responseCode
            val stream = if (statusCode in HTTP_OK_MIN..HTTP_OK_MAX) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            statusCode to body
        } finally {
            connection.disconnect()
        }
    }

    private const val HTTP_OK_MIN: Int = 200
    private const val HTTP_OK_MAX: Int = 299
}

/**
 * Native GitHub REST API client submitting sanitized in-app feedback & bug reports to the
 * configured repository and uploading opt-in screenshots to the orphan `tinyteam-artifacts` branch.
 *
 * @property tokenVault Hardware-backed [GitHubTokenVault] supplying the encrypted fine-grained PAT.
 * @property repositorySlug Target `<owner>/<repo>` GitHub repository (defaults to `ravisvi/fit`).
 * @property transport Injectable [FeedbackHttpTransport] executing HTTPS requests.
 * @property ioDispatcher Coroutine dispatcher executing blocking network I/O off the main thread.
 * @property clockMillis UTC epoch millisecond supplier naming uploaded screenshot artifacts.
 * @property shortIdProvider Short random identifier generator avoiding screenshot filename collisions.
 * @property base64Encoder Base64 encoder converting PNG bytes for the GitHub Contents API.
 */
class GitHubFeedbackClient(
    private val tokenVault: GitHubTokenVault,
    private val repositorySlug: String = BuildConfig.DEFAULT_GITHUB_FEEDBACK_REPO,
    private val transport: FeedbackHttpTransport = NativeGitHubHttpTransport,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val shortIdProvider: () -> String = { UUID.randomUUID().toString().take(SHORT_ID_LENGTH) },
    private val base64Encoder: (ByteArray) -> String = { bytes ->
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    },
) {
    /**
     * Submits [draft] to GitHub Issues, optionally uploading the opt-in screenshot to
     * `tinyteam-artifacts` first and gracefully falling back if PAT is missing, Contents upload
     * returns 403, or network is unavailable.
     *
     * @param draft Athlete-authored [FeedbackDraft] with sanitized context and optional PNG bytes.
     */
    suspend fun submitFeedback(draft: FeedbackDraft): FeedbackSubmitResult = withContext(ioDispatcher) {
        val token = tokenVault.resolveActiveToken()
        if (token.isNullOrBlank()) {
            return@withContext FeedbackSubmitResult.FallbackRequired(
                reason = "No GitHub token configured in Settings — use Share Bundle to send offline.",
            )
        }
        val cleanRepo = repositorySlug.trim().ifEmpty { DEFAULT_REPO_SLUG }
        val (screenshotUrl, screenshotFallbackNotice) = uploadScreenshotIfRequested(
            repoSlug = cleanRepo,
            token = token,
            draft = draft,
        )
        createGitHubIssue(
            repoSlug = cleanRepo,
            token = token,
            draft = draft,
            screenshotUrl = screenshotUrl,
            screenshotFallbackNotice = screenshotFallbackNotice,
        )
    }

    /**
     * Uploads opt-in PNG bytes to the orphan `tinyteam-artifacts` branch via GitHub Contents API,
     * returning `(rawEmbedUrl, fallbackNotice)` without ever failing issue creation if upload fails.
     *
     * @param repoSlug Target `<owner>/<repo>` slug.
     * @param token Active fine-grained GitHub PAT.
     * @param draft Active [FeedbackDraft] containing opt-in screenshot bytes.
     */
    private fun uploadScreenshotIfRequested(
        repoSlug: String,
        token: String,
        draft: FeedbackDraft,
    ): Pair<String?, String?> {
        val pngBytes = draft.screenshotPngBytes
        if (!draft.includeScreenshot || pngBytes == null || pngBytes.isEmpty()) {
            return null to null
        }
        val nowMillis = clockMillis()
        val yearMonth = YEAR_MONTH_FORMATTER.format(Instant.ofEpochMilli(nowMillis).atOffset(ZoneOffset.UTC))
        val artifactPath = "feedback/$yearMonth/$nowMillis-${shortIdProvider()}.png"
        val putUrl = "$GITHUB_API_BASE/repos/$repoSlug/contents/$artifactPath"
        val payload = JSONObject()
            .put("message", "chore(feedback): attach opt-in screenshot $artifactPath")
            .put("content", base64Encoder(pngBytes))
            .put("branch", ARTIFACTS_BRANCH)
            .toString()
        val outcome = runCatching { transport.execute("PUT", putUrl, token, payload) }
        val (statusCode, _) = outcome.getOrElse {
            return null to "Issue submitted without screenshot (upload failed) — tap Share Bundle to attach the PNG."
        }
        if (statusCode in HTTP_OK_MIN..HTTP_OK_MAX) {
            val embedUrl = "https://github.com/$repoSlug/blob/$ARTIFACTS_BRANCH/$artifactPath?raw=true"
            return embedUrl to null
        }
        val notice = if (statusCode == HTTP_FORBIDDEN || statusCode == HTTP_NOT_FOUND) {
            "Issue submitted without screenshot (token lacks Contents write access) — tap Share Bundle to attach the PNG."
        } else {
            "Issue submitted without screenshot (HTTP $statusCode) — tap Share Bundle to attach the PNG."
        }
        return null to notice
    }

    /**
     * Creates the remote GitHub Issue via `POST /repos/{owner}/{repo}/issues`.
     *
     * @param repoSlug Target `<owner>/<repo>` slug.
     * @param token Active fine-grained GitHub PAT.
     * @param draft Active [FeedbackDraft].
     * @param screenshotUrl Optional uploaded `?raw=true` screenshot URL.
     * @param screenshotFallbackNotice Optional warning surfaced when screenshot upload failed gracefully.
     */
    private fun createGitHubIssue(
        repoSlug: String,
        token: String,
        draft: FeedbackDraft,
        screenshotUrl: String?,
        screenshotFallbackNotice: String?,
    ): FeedbackSubmitResult {
        val title = FeedbackBundleBuilder.buildIssueTitle(draft)
        val body = FeedbackBundleBuilder.buildIssueBody(draft = draft, uploadedScreenshotUrl = screenshotUrl)
        val labels = JSONArray()
            .put(IN_APP_FEEDBACK_LABEL)
            .put(draft.category.githubLabel)
        val requestJson = JSONObject()
            .put("title", title)
            .put("body", body)
            .put("labels", labels)
            .toString()
        val issuesUrl = "$GITHUB_API_BASE/repos/$repoSlug/issues"
        val response = runCatching { transport.execute("POST", issuesUrl, token, requestJson) }
        val (statusCode, responseBody) = response.getOrElse {
            return FeedbackSubmitResult.FallbackRequired(
                reason = "Network unavailable — tap Share Bundle to send your notes and diagnostics offline.",
            )
        }
        if (statusCode !in HTTP_OK_MIN..HTTP_OK_MAX) {
            return FeedbackSubmitResult.FallbackRequired(
                reason = "GitHub returned HTTP $statusCode — verify your token in Settings or tap Share Bundle.",
            )
        }
        val parsed = runCatching { JSONObject(responseBody) }.getOrNull()
        val issueNumber = parsed?.optInt("number", 0) ?: 0
        val issueUrl = parsed?.optString("html_url").orEmpty()
        return FeedbackSubmitResult.GitHubIssueCreated(
            issueNumber = issueNumber,
            issueUrl = issueUrl,
            screenshotUploaded = screenshotUrl != null,
            screenshotFallbackMessage = screenshotFallbackNotice,
        )
    }

    /**
     * GitHub REST endpoints, branch targets, and HTTP status constants for [GitHubFeedbackClient].
     */
    companion object {
        private const val GITHUB_API_BASE: String = "https://api.github.com"
        private const val DEFAULT_REPO_SLUG: String = "ravisvi/fit"
        private const val ARTIFACTS_BRANCH: String = "tinyteam-artifacts"
        private const val IN_APP_FEEDBACK_LABEL: String = "in-app-feedback"
        private const val SHORT_ID_LENGTH: Int = 8
        private const val HTTP_OK_MIN: Int = 200
        private const val HTTP_OK_MAX: Int = 299
        private const val HTTP_FORBIDDEN: Int = 403
        private const val HTTP_NOT_FOUND: Int = 404
        private val YEAR_MONTH_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    }
}
