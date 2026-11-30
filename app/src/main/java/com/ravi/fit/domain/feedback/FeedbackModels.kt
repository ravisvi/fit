package com.ravi.fit.domain.feedback

/**
 * Feedback classification chosen by the athlete inside `FeedbackSheet`.
 *
 * @property displayLabel Human-readable chip label displayed in the UI.
 * @property githubLabel GitHub issue label applied when creating the remote issue.
 */
enum class FeedbackCategory(
    val displayLabel: String,
    val githubLabel: String,
) {
    /** Defect or unexpected behavior encountered while training or syncing. */
    BUG(displayLabel = "Bug", githubLabel = "type:bug"),

    /** Product suggestion, ergonomic polish idea, or general athlete feedback. */
    FEEDBACK(displayLabel = "Feedback / Idea", githubLabel = "type:feature-request"),
}

/**
 * Single sanitized application diagnostic event stored inside the bounded in-memory ring buffer.
 *
 * @property timestampEpochMillis UTC epoch timestamp in milliseconds when the event was recorded.
 * @property tag Short subsystem label (e.g., `"nav"`, `"strength"`, `"sync"`, `"coach"`).
 * @property message Sanitized, PII-free diagnostic summary line.
 */
data class DiagnosticEvent(
    val timestampEpochMillis: Long,
    val tag: String,
    val message: String,
)

/**
 * Structured non-PII diagnostic snapshot attached automatically to feedback and bug reports.
 *
 * @property appVersionName Application `VERSION_NAME` string (e.g., `"0.2.0"`).
 * @property appVersionCode Monotonic application `VERSION_CODE`.
 * @property androidApiLevel Android `Build.VERSION.SDK_INT` level.
 * @property deviceModel Sanitized device manufacturer and model string.
 * @property activeRoute Active Compose Navigation route when the athlete opened feedback.
 * @property healthConnectSummary Summary of Health Connect availability and granted permission count.
 * @property activeWorkoutSummary Optional non-PII summary of an active strength workout, or `null`.
 * @property recentEvents Bounded chronological list of recent redacted [DiagnosticEvent] records.
 */
data class FeedbackAppContext(
    val appVersionName: String,
    val appVersionCode: Int,
    val androidApiLevel: Int,
    val deviceModel: String,
    val activeRoute: String,
    val healthConnectSummary: String,
    val activeWorkoutSummary: String? = null,
    val recentEvents: List<DiagnosticEvent> = emptyList(),
)

/**
 * Athlete-authored feedback draft assembled by `FeedbackSheet` before submission or fallback share.
 *
 * @property category Selected [FeedbackCategory] (`BUG` vs. `FEEDBACK`).
 * @property notes Athlete summary and reproduction notes.
 * @property includeScreenshot Whether the athlete explicitly opted in to attach a screenshot.
 * @property screenshotPngBytes Optional encoded PNG bytes captured only when [includeScreenshot] is `true`.
 * @property context Sanitized [FeedbackAppContext] snapshot captured at sheet open time.
 */
data class FeedbackDraft(
    val category: FeedbackCategory,
    val notes: String,
    val includeScreenshot: Boolean,
    val screenshotPngBytes: ByteArray?,
    val context: FeedbackAppContext,
)

/**
 * Result returned by `GitHubFeedbackClient.submitFeedback`.
 */
sealed interface FeedbackSubmitResult {
    /**
     * Issue was created cleanly via GitHub REST API.
     *
     * @property issueNumber Created GitHub issue number.
     * @property issueUrl Canonical HTML URL of the created GitHub issue.
     * @property screenshotUploaded `true` when an opt-in screenshot was uploaded and embedded.
     * @property screenshotFallbackMessage Optional notice when issue succeeded but screenshot upload needs manual share.
     */
    data class GitHubIssueCreated(
        val issueNumber: Int,
        val issueUrl: String,
        val screenshotUploaded: Boolean,
        val screenshotFallbackMessage: String? = null,
    ) : FeedbackSubmitResult

    /**
     * Direct GitHub submission could not complete (unconfigured PAT or offline/network error);
     * caller should present the 1-tap Android Share Sheet diagnostic bundle fallback.
     *
     * @property reason Athlete-friendly explanation without exposing raw tokens or stack traces.
     */
    data class FallbackRequired(
        val reason: String,
    ) : FeedbackSubmitResult
}
