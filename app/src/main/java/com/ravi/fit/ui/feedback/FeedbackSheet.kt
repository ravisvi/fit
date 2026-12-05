package com.ravi.fit.ui.feedback

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.feedback.FeedbackAppContext
import com.ravi.fit.domain.feedback.FeedbackBundleBuilder
import com.ravi.fit.domain.feedback.FeedbackCategory
import com.ravi.fit.domain.feedback.FeedbackDraft
import com.ravi.fit.domain.feedback.FeedbackSubmitResult
import com.ravi.fit.ui.theme.FitThemeTokens
import kotlinx.coroutines.launch

/**
 * Workout-safe global [ModalBottomSheet] hoisted at the `FitAppShell` level so athletes can file a
 * Bug or Feedback report from any screen (including mid-workout) without resetting active timers or
 * losing unsaved set inputs.
 *
 * @param appContext Sanitized [FeedbackAppContext] snapshot captured when opening the sheet.
 * @param tokenVaultStatus Non-sensitive [ApiKeyVaultStatus] indicating whether GitHub PAT is configured.
 * @param preCapturedScreenshotPng Optional PNG bytes captured cleanly right before the sheet opened.
 * @param onSubmitToGitHub Suspending callback submitting a [FeedbackDraft] via GitHub REST API.
 * @param onShareFallback Callback launching Android Share Sheet with sanitized text and optional PNG.
 * @param onDismiss Callback closing the feedback sheet cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackSheet(
    appContext: FeedbackAppContext,
    tokenVaultStatus: ApiKeyVaultStatus,
    preCapturedScreenshotPng: ByteArray?,
    onSubmitToGitHub: suspend (FeedbackDraft) -> FeedbackSubmitResult,
    onShareFallback: (String, ByteArray?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()
    var category by rememberSaveable { mutableStateOf(FeedbackCategory.BUG) }
    var notes by rememberSaveable { mutableStateOf("") }
    var includeScreenshot by rememberSaveable { mutableStateOf(false) }
    var showDiagnosticsPreview by rememberSaveable { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitResult by remember { mutableStateOf<FeedbackSubmitResult?>(null) }
    var lastSubmittedDraft by remember { mutableStateOf<FeedbackDraft?>(null) }

    val diagnosticsMarkdown = remember(appContext) {
        FeedbackBundleBuilder.buildDiagnosticsMarkdown(appContext)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("feedback_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SheetHorizontalPadding, vertical = SheetVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            FeedbackSheetHeader(activeRoute = appContext.activeRoute, onDismiss = onDismiss)
            FeedbackCategorySelector(selected = category, onSelect = { category = it })
            OutlinedTextField(
                value = notes,
                onValueChange = { updatedNotes ->
                    notes = updatedNotes
                    if (updatedNotes.isNotEmpty()) {
                        lastSubmittedDraft = null
                        if (submitResult is FeedbackSubmitResult.GitHubIssueCreated) {
                            submitResult = null
                        }
                    }
                },
                label = { Text(text = "What happened or what would help?") },
                placeholder = { Text(text = "Short summary, steps, or gym-floor friction…") },
                minLines = NOTES_MIN_LINES,
                maxLines = NOTES_MAX_LINES,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feedback_notes_input"),
            )
            OptInScreenshotToggleCard(
                includeScreenshot = includeScreenshot,
                screenshotPngBytes = preCapturedScreenshotPng,
                onToggle = { enabled ->
                    includeScreenshot = enabled
                    if (enabled) {
                        lastSubmittedDraft = null
                    }
                },
            )
            SanitizedDiagnosticsPreviewCard(
                diagnosticsMarkdown = diagnosticsMarkdown,
                expanded = showDiagnosticsPreview,
                onToggleExpanded = { showDiagnosticsPreview = !showDiagnosticsPreview },
            )
            submitResult?.let { result ->
                FeedbackSubmitBanner(result = result)
            }
            FeedbackActionButtons(
                isSubmitting = isSubmitting,
                isGitHubConfigured = tokenVaultStatus.isConfigured,
                canSubmit = notes.isNotBlank() && !isSubmitting,
                onSubmitGitHub = {
                    val draft = buildDraft(category, notes, includeScreenshot, preCapturedScreenshotPng, appContext)
                    isSubmitting = true
                    submitResult = null
                    lastSubmittedDraft = null
                    coroutineScope.launch {
                        val result = onSubmitToGitHub(draft)
                        submitResult = result
                        isSubmitting = false
                        if (result is FeedbackSubmitResult.GitHubIssueCreated) {
                            notes = ""
                            includeScreenshot = false
                            showDiagnosticsPreview = false
                            lastSubmittedDraft = if (result.screenshotFallbackMessage != null) draft else null
                        }
                    }
                },
                onShareBundle = {
                    val shareDraft = resolveShareDraft(
                        notes = notes,
                        includeScreenshot = includeScreenshot,
                        lastSubmittedDraft = lastSubmittedDraft,
                        category = category,
                        screenshotPngBytes = preCapturedScreenshotPng,
                        appContext = appContext,
                    )
                    val bundleText = FeedbackBundleBuilder.buildShareFallbackText(shareDraft)
                    onShareFallback(bundleText, shareDraft.screenshotPngBytes)
                },
            )
        }
    }
}

/**
 * Header row displaying the sheet title, active screen badge, and `"Close"` dismiss button.
 *
 * @param activeRoute Current navigation route captured when opening feedback.
 * @param onDismiss Callback closing [FeedbackSheet].
 */
@Composable
private fun FeedbackSheetHeader(
    activeRoute: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Column(modifier = Modifier.weight(FLEX_WEIGHT)) {
            Text(text = "Send Feedback / Report Bug", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Screen: $activeRoute · Active timers stay untouched",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("feedback_dismiss_button"),
        ) {
            Text(text = "Close")
        }
    }
}

/**
 * Row of selectable category chips toggling between `Bug` and `Feedback / Idea`.
 *
 * @param selected Currently active [FeedbackCategory].
 * @param onSelect Callback updating the chosen [FeedbackCategory].
 */
@Composable
private fun FeedbackCategorySelector(
    selected: FeedbackCategory,
    onSelect: (FeedbackCategory) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        FeedbackCategory.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(text = option.displayLabel) },
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("feedback_category_${option.name.lowercase()}"),
            )
        }
    }
}

/**
 * Explicit opt-in consent toggle for attaching a screenshot of the current screen, displaying a
 * thumbnail preview strictly after the athlete enables the switch.
 *
 * @param includeScreenshot Current opt-in switch state (defaults to `false`).
 * @param screenshotPngBytes Captured PNG bytes ready for preview and upload when permitted.
 * @param onToggle Callback invoked when the athlete toggles screenshot consent.
 */
@Composable
private fun OptInScreenshotToggleCard(
    includeScreenshot: Boolean,
    screenshotPngBytes: ByteArray?,
    onToggle: (Boolean) -> Unit,
) {
    val previewBitmap = remember(includeScreenshot, screenshotPngBytes) {
        if (includeScreenshot && screenshotPngBytes != null && screenshotPngBytes.isNotEmpty()) {
            runCatching {
                BitmapFactory.decodeByteArray(screenshotPngBytes, 0, screenshotPngBytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }
    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                Column(modifier = Modifier.weight(FLEX_WEIGHT)) {
                    Text(
                        text = "Include screenshot of current screen",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (screenshotPngBytes != null) {
                            "Opt-in only — preview before sending."
                        } else {
                            "Screenshot preview unavailable on this surface."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = includeScreenshot,
                    onCheckedChange = onToggle,
                    enabled = screenshotPngBytes != null,
                    modifier = Modifier
                        .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                        .testTag("feedback_include_screenshot_switch"),
                )
            }
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = "Opt-in screenshot preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = ScreenshotPreviewMaxHeight)
                        .clip(RoundedCornerShape(PreviewCornerRadius))
                        .testTag("feedback_screenshot_preview"),
                )
            }
        }
    }
}

/**
 * Collapsible container allowing the athlete to verify the exact redacted diagnostic metadata
 * attached to the report before submitting.
 *
 * @param diagnosticsMarkdown Redacted Markdown diagnostics block.
 * @param expanded Whether the preview block is expanded.
 * @param onToggleExpanded Callback toggling preview visibility.
 */
@Composable
private fun SanitizedDiagnosticsPreviewCard(
    diagnosticsMarkdown: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Sanitized Diagnostics (Keys Redacted)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(FLEX_WEIGHT),
                )
                TextButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("feedback_toggle_diagnostics_button"),
                ) {
                    Text(text = if (expanded) "Hide" else "Inspect")
                }
            }
            if (expanded) {
                Text(
                    text = diagnosticsMarkdown,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("feedback_diagnostics_preview"),
                )
            }
        }
    }
}

/**
 * Status banner showing either the created GitHub issue number/URL or an actionable fallback notice.
 *
 * @param result Latest [FeedbackSubmitResult] returned from submission.
 */
@Composable
private fun FeedbackSubmitBanner(result: FeedbackSubmitResult) {
    val semantics = FitThemeTokens.semanticColors
    val isSuccess = result is FeedbackSubmitResult.GitHubIssueCreated
    val containerColor = if (isSuccess) semantics.zoneContainer else semantics.cautionContainer
    val contentColor = if (isSuccess) semantics.onZoneContainer else semantics.onCautionContainer
    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("feedback_submit_result_banner"),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            when (result) {
                is FeedbackSubmitResult.GitHubIssueCreated -> {
                    Text(
                        text = "Filed GitHub Issue #${result.issueNumber}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (result.issueUrl.isNotBlank()) {
                        Text(text = result.issueUrl, style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.screenshotUploaded) {
                        Text(
                            text = "Opt-in screenshot attached cleanly.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    result.screenshotFallbackMessage?.let { fallback ->
                        Text(text = fallback, style = MaterialTheme.typography.bodySmall)
                    }
                }
                is FeedbackSubmitResult.FallbackRequired -> {
                    Text(text = result.reason, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/**
 * Primary `"Submit to GitHub"` action paired with the always-available `"Share Bundle"` offline
 * fallback button (`>= 48.dp` touch targets).
 *
 * @param isSubmitting Whether a network submission is currently in flight.
 * @param isGitHubConfigured Whether an encrypted GitHub PAT is configured on device.
 * @param canSubmit Whether notes are non-blank and no request is currently running.
 * @param onSubmitGitHub Callback invoking direct GitHub REST API submission.
 * @param onShareBundle Callback launching Android Share Sheet with diagnostic bundle + optional PNG.
 */
@Composable
private fun FeedbackActionButtons(
    isSubmitting: Boolean,
    isGitHubConfigured: Boolean,
    canSubmit: Boolean,
    onSubmitGitHub: () -> Unit,
    onShareBundle: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Button(
            onClick = onSubmitGitHub,
            enabled = canSubmit && isGitHubConfigured,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("feedback_submit_github_button"),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    strokeWidth = ProgressStrokeWidth,
                    modifier = Modifier.size(ProgressIndicatorSize),
                )
            } else {
                Text(
                    text = if (isGitHubConfigured) {
                        "Submit to GitHub"
                    } else {
                        "Add GitHub Token in Settings to Submit Directly"
                    },
                )
            }
        }
        OutlinedButton(
            onClick = onShareBundle,
            enabled = !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("feedback_share_fallback_button"),
        ) {
            Text(text = "Share Diagnostic Bundle")
        }
    }
}

/**
 * Resolves the [FeedbackDraft] passed to the Android Share Sheet, preserving [lastSubmittedDraft]
 * when a created issue still requires manual screenshot sharing before new notes are typed.
 *
 * @param notes Current notes input text.
 * @param includeScreenshot Current opt-in screenshot toggle state.
 * @param lastSubmittedDraft Most recent submitted draft retained for partial screenshot fallback.
 * @param category Currently selected [FeedbackCategory].
 * @param screenshotPngBytes Pre-captured screenshot PNG bytes, if available.
 * @param appContext Sanitized [FeedbackAppContext] snapshot.
 */
private fun resolveShareDraft(
    notes: String,
    includeScreenshot: Boolean,
    lastSubmittedDraft: FeedbackDraft?,
    category: FeedbackCategory,
    screenshotPngBytes: ByteArray?,
    appContext: FeedbackAppContext,
): FeedbackDraft = if (notes.isBlank() && !includeScreenshot && lastSubmittedDraft != null) {
    lastSubmittedDraft
} else {
    buildDraft(
        category = category,
        notes = notes,
        includeScreenshot = includeScreenshot,
        screenshotPngBytes = screenshotPngBytes,
        appContext = appContext,
    )
}

/**
 * Assembles an immutable [FeedbackDraft] from the current sheet inputs.
 *
 * @param category Selected [FeedbackCategory].
 * @param notes Athlete summary/notes text.
 * @param includeScreenshot Opt-in screenshot toggle state.
 * @param screenshotPngBytes Captured screenshot PNG bytes, if available.
 * @param appContext Sanitized [FeedbackAppContext] snapshot.
 */
private fun buildDraft(
    category: FeedbackCategory,
    notes: String,
    includeScreenshot: Boolean,
    screenshotPngBytes: ByteArray?,
    appContext: FeedbackAppContext,
): FeedbackDraft = FeedbackDraft(
    category = category,
    notes = notes,
    includeScreenshot = includeScreenshot,
    screenshotPngBytes = if (includeScreenshot) screenshotPngBytes else null,
    context = appContext,
)

private val SheetHorizontalPadding = 16.dp
private val SheetVerticalPadding = 12.dp
private val SectionSpacing = 12.dp
private val CardPadding = 12.dp
private val InlineSpacing = 8.dp
private val CompactSpacing = 4.dp
private val CardCornerRadius = 12.dp
private val PreviewCornerRadius = 8.dp
private val TouchTargetMinHeight = 48.dp
private val ScreenshotPreviewMaxHeight = 160.dp
private val ProgressIndicatorSize = 18.dp
private val ProgressStrokeWidth = 2.dp
private const val FLEX_WEIGHT = 1f
private const val NOTES_MIN_LINES = 3
private const val NOTES_MAX_LINES = 6
