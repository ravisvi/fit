package com.ravi.fit.domain.feedback

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Builds sanitized GitHub Issue titles, structured Markdown bodies, and plain-text Share Sheet
 * diagnostic bundles from [FeedbackDraft] snapshots.
 */
object FeedbackBundleBuilder {
    private const val MAX_TITLE_SUMMARY_CHARS: Int = 72
    private const val MAX_INCLUDED_EVENTS: Int = 25
    private val ISO_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    /**
     * Generates a concise sanitized GitHub Issue title prefixed with `[Bug]` or `[Feedback]`.
     *
     * @param draft Athlete-authored [FeedbackDraft].
     */
    fun buildIssueTitle(draft: FeedbackDraft): String {
        val prefix = if (draft.category == FeedbackCategory.BUG) "[In-App Bug]" else "[In-App Feedback]"
        val firstLine = DiagnosticRedactor.redact(draft.notes)
            .lineSequence()
            .map(String::trim)
            .firstOrNull(String::isNotEmpty)
            ?: "Report from ${draft.context.activeRoute}"
        val clipped = if (firstLine.length > MAX_TITLE_SUMMARY_CHARS) {
            firstLine.take(MAX_TITLE_SUMMARY_CHARS - 1).trimEnd() + "…"
        } else {
            firstLine
        }
        return "$prefix $clipped"
    }

    /**
     * Formats the sanitized GitHub Issue Markdown body including athlete notes, structured
     * device/app/route/Health Connect/workout diagnostics, recent ring-buffer events, and optional
     * uploaded screenshot Markdown.
     *
     * @param draft Athlete-authored [FeedbackDraft].
     * @param uploadedScreenshotUrl Optional `?raw=true` URL of the uploaded opt-in screenshot.
     */
    fun buildIssueBody(
        draft: FeedbackDraft,
        uploadedScreenshotUrl: String? = null,
    ): String {
        val sanitizedNotes = DiagnosticRedactor.redact(draft.notes.trim())
            .ifEmpty { "_No additional notes entered._" }
        val diagnosticsBlock = buildDiagnosticsMarkdown(draft.context)
        return buildString {
            appendLine("### Athlete Notes (${draft.category.displayLabel})")
            appendLine(sanitizedNotes)
            appendLine()
            if (!uploadedScreenshotUrl.isNullOrBlank()) {
                appendLine("### Opt-In Screenshot")
                appendLine("![In-App Screenshot](${DiagnosticRedactor.redact(uploadedScreenshotUrl)})")
                appendLine()
            }
            appendLine("### Sanitized App & Device Diagnostics")
            append(diagnosticsBlock)
        }.trimEnd()
    }

    /**
     * Formats the sanitized diagnostics section for both preview inside `FeedbackSheet` and
     * outbound submission.
     *
     * @param context Sanitized [FeedbackAppContext] snapshot.
     */
    fun buildDiagnosticsMarkdown(context: FeedbackAppContext): String {
        val recent = context.recentEvents.takeLast(MAX_INCLUDED_EVENTS)
        val raw = buildString {
            appendLine("- **App Version:** `${context.appVersionName}` (code `${context.appVersionCode}`)")
            appendLine("- **Android / Device:** API `${context.androidApiLevel}` · `${context.deviceModel}`")
            appendLine("- **Active Route:** `${context.activeRoute}`")
            appendLine("- **Health Connect:** ${context.healthConnectSummary}")
            if (!context.activeWorkoutSummary.isNullOrBlank()) {
                appendLine("- **Active Workout:** ${context.activeWorkoutSummary}")
            }
            if (recent.isNotEmpty()) {
                appendLine()
                appendLine("#### Recent App Events (${recent.size})")
                appendLine("```text")
                recent.forEach { event ->
                    val isoTime = ISO_TIMESTAMP_FORMATTER.format(
                        Instant.ofEpochMilli(event.timestampEpochMillis).atOffset(ZoneOffset.UTC),
                    )
                    appendLine("[$isoTime] [${event.tag}] ${event.message}")
                }
                appendLine("```")
            }
        }
        return DiagnosticRedactor.redact(raw).trimEnd()
    }

    /**
     * Formats a complete plain-text diagnostic bundle for the Android Share Sheet offline/unconfigured fallback.
     *
     * @param draft Athlete-authored [FeedbackDraft].
     */
    fun buildShareFallbackText(draft: FeedbackDraft): String = buildString {
        appendLine(buildIssueTitle(draft))
        appendLine()
        appendLine(buildIssueBody(draft = draft, uploadedScreenshotUrl = null))
    }.trimEnd()
}
