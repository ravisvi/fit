package com.ravi.fit.ui.coach

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachWorkoutKind
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.coach.WorkoutCoachContext
import com.ravi.fit.ui.theme.FitTheme

private val CardInnerPadding = 16.dp
private val ItemSpacing = 12.dp
private val CompactGap = 4.dp
private val InlineGap = 8.dp
private val BubbleCornerRadius = 12.dp
private val BubblePadding = 12.dp
private val PillRadius = 16.dp
private val PillHPad = 10.dp
private val PillVPad = 4.dp
private val ChipVPad = 6.dp
private val TouchTargetMinHeight = 48.dp
private const val CLEAN_ANALYZE_BUBBLE_TEXT = "Analyze this workout"
private const val FLEX_WEIGHT = 1f
private const val QUESTION_MAX_LINES = 3
private const val PREVIEW_WIDTH_DP = 411
private const val PREVIEW_DURATION_SEC = 2040L
private const val PREVIEW_DISTANCE_M = 4100.0
private const val PREVIEW_PACE_SEC = 498
private const val PREVIEW_AVG_BPM = 138
private const val PREVIEW_MAX_BPM = 146
private const val PREVIEW_Z2_SEC = 1680L
private const val PREVIEW_ABOVE_SEC = 240L
private const val PREVIEW_BELOW_SEC = 120L
private const val PREVIEW_RUN_SEC = 1440L
private const val PREVIEW_WALK_SEC = 600L
private const val PREVIEW_RUN_PCT = 71
private const val PREVIEW_WALK_PCT = 29
private const val PREVIEW_WALK_BREAKS = 2
private const val PREVIEW_FLOOR_BPM = 126
private const val PREVIEW_CEILING_BPM = 144
private const val PREVIEW_STRENGTH_WEIGHT = 185.0
private const val PREVIEW_STRENGTH_REPS = 5
private const val PREVIEW_STRENGTH_RIR = 2
private const val PREVIEW_STRENGTH_1RM = 216.0
private const val PREVIEW_RUN_START_MILLIS = 1_795_640_000_000L
private const val PREVIEW_RUN_EF = 0.87
private const val PREVIEW_KM_METERS = 1000.0
private const val PREVIEW_SPLIT_ONE_INDEX = 1
private const val PREVIEW_SPLIT_ONE_SEC = 450L
private const val PREVIEW_SPLIT_ONE_PACE = 450
private const val PREVIEW_SPLIT_ONE_BPM = 134
private const val PREVIEW_SPLIT_ONE_MAX_BPM = 140
private const val PREVIEW_SPLIT_ONE_Z2 = 95
private const val PREVIEW_SPLIT_ONE_SPM = 166
private const val PREVIEW_SPLIT_ONE_RUN_PCT = 100
private const val PREVIEW_SPLIT_FOUR_INDEX = 4
private const val PREVIEW_SPLIT_FOUR_SEC = 565L
private const val PREVIEW_SPLIT_FOUR_PACE = 565
private const val PREVIEW_SPLIT_FOUR_BPM = 142
private const val PREVIEW_SPLIT_FOUR_MAX_BPM = 146
private const val PREVIEW_SPLIT_FOUR_Z2 = 78
private const val PREVIEW_SPLIT_FOUR_SPM = 132
private const val PREVIEW_SPLIT_FOUR_RUN_PCT = 45
private const val PREVIEW_FIRST_SET_NUM = 1
private const val PREVIEW_MSG_ID = 1L
private const val PREVIEW_MSG_EPOCH = 1L

/**
 * Reusable Cloud Gemini AI Performance Coach card supporting **both** Running split/drift analysis
 * (`RunCoachContext`) and Strength set/RIR analysis (`StrengthCoachContext`), with multi-turn Q&A
 * and a 1-tap share bridge to the personal Google Gemini app.
 *
 * @param context Active [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
 * @param messages Chronological [CoachChatMessage] turns persisted for this workout.
 * @param isLoading `true` while awaiting a Cloud Gemini API response.
 * @param errorMessage Optional actionable error message from the last request.
 * @param apiKeyStatus Current [ApiKeyVaultStatus] indicating whether an API key is ready.
 * @param activeModel Selected [GeminiCoachModel] shown in the header pill.
 * @param onAskCoach Callback invoked with a prompt string to send to Gemini.
 * @param onShareToGeminiApp Callback invoked with a formatted plain-text workout brief for `ACTION_SEND`.
 * @param onOpenSettings Optional callback navigating to Settings when the user needs to add an API key.
 * @param onClearThread Callback invoked to reset the persisted chat thread for this workout.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun WorkoutCoachCard(
    context: WorkoutCoachContext,
    messages: List<CoachChatMessage>,
    isLoading: Boolean,
    errorMessage: String?,
    apiKeyStatus: ApiKeyVaultStatus,
    activeModel: GeminiCoachModel = GeminiCoachModel.GEMINI_2_5_PRO,
    onAskCoach: (String) -> Unit,
    onShareToGeminiApp: (String) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    onClearThread: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag("workout_coach_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(ItemSpacing),
        ) {
            CoachCardHeader(context = context, activeModel = activeModel, apiKeyStatus = apiKeyStatus)
            QuickCoachPromptRow(workoutKind = context.workoutKind, enabled = !isLoading, onSelectPrompt = onAskCoach)
            CoachPrimaryActionsRow(
                workoutKind = context.workoutKind,
                hasMessages = messages.isNotEmpty(),
                isLoading = isLoading,
                onAnalyzeClick = { onAskCoach(CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT) },
                onShareClick = { onShareToGeminiApp(CoachPromptBuilder.buildShareableGeminiAppPrompt(context)) },
                onClearClick = onClearThread,
            )
            CoachStatusAndThreadBody(
                workoutKey = context.workoutKey,
                messages = messages,
                isLoading = isLoading,
                errorMessage = errorMessage,
                showSettingsAction = !apiKeyStatus.isConfigured,
                onOpenSettings = onOpenSettings,
                onAskCoach = onAskCoach,
            )
        }
    }
}

/**
 * Renders loading progress, error feedback, persisted message bubbles, and the follow-up input row.
 *
 * @param workoutKey Scoped key preserving draft question state per workout.
 * @param messages Chronological [CoachChatMessage] turns for this workout.
 * @param isLoading Whether a Gemini API request is active.
 * @param errorMessage Optional actionable error message.
 * @param showSettingsAction Whether to surface `"Open Settings → AI Coach"` inside errors.
 * @param onOpenSettings Optional callback opening Settings.
 * @param onAskCoach Callback invoked when submitting a follow-up question.
 */
@Composable
private fun CoachStatusAndThreadBody(
    workoutKey: String,
    messages: List<CoachChatMessage>,
    isLoading: Boolean,
    errorMessage: String?,
    showSettingsAction: Boolean,
    onOpenSettings: (() -> Unit)?,
    onAskCoach: (String) -> Unit,
) {
    var questionDraft by rememberSaveable(workoutKey) { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("coach_loading_indicator"))
    }
    if (errorMessage != null) {
        CoachErrorBanner(errorMessage = errorMessage, showSettingsAction = showSettingsAction, onOpenSettings = onOpenSettings)
    }
    if (messages.isNotEmpty()) {
        CoachConversationSection(messages = messages)
    }
    CoachFollowUpInputRow(
        questionDraft = questionDraft,
        isLoading = isLoading,
        onDraftChange = { updated -> questionDraft = updated },
        onSendClick = {
            focusManager.clearFocus()
            onAskCoach(questionDraft.trim())
            questionDraft = ""
        },
    )
}

/**
 * Header row displaying the AI Coach title, modality subtitle, and active Gemini model badge.
 *
 * @param context Active [WorkoutCoachContext] describing the workout modality.
 * @param activeModel Currently selected [GeminiCoachModel].
 * @param apiKeyStatus Current [ApiKeyVaultStatus] indicating whether the encrypted key is ready.
 */
@Composable
private fun CoachCardHeader(
    context: WorkoutCoachContext,
    activeModel: GeminiCoachModel,
    apiKeyStatus: ApiKeyVaultStatus,
) {
    val subtitle = when (context.workoutKind) {
        CoachWorkoutKind.RUN ->
            "Analyzes splits, Pa:HR drift & late-run walking to build continuous Zone 2 running"
        CoachWorkoutKind.STRENGTH ->
            "Analyzes Weight × Reps @ RIR, Epley 1RM progression & hybrid leg-fatigue recovery"
    }
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_coach_sparkle_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Gemini AI Performance Coach",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(FLEX_WEIGHT),
            )
            ModelStatusBadge(
                label = resolveModelStatusBadgeLabel(
                    activeModel = activeModel,
                    isConfigured = apiKeyStatus.isConfigured,
                ),
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Maps the active [GeminiCoachModel] and vault configuration state to a concise athlete-facing pill label.
 *
 * @param activeModel Currently selected [GeminiCoachModel].
 * @param isConfigured Whether an API key is available on device.
 * @return Short pill text (`"Pro Coach"`, `"Fast Coach"`, or `"Setup Key"`).
 */
private fun resolveModelStatusBadgeLabel(
    activeModel: GeminiCoachModel,
    isConfigured: Boolean,
): String {
    if (!isConfigured) return "Setup Key"
    return when (activeModel) {
        GeminiCoachModel.GEMINI_2_5_PRO -> "Pro Coach"
        GeminiCoachModel.GEMINI_2_5_FLASH -> "Fast Coach"
    }
}

/**
 * Compact rounded badge highlighting the active Gemini model ID or key setup prompt.
 *
 * @param label Short badge text.
 */
@Composable
private fun ModelStatusBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(PillRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = PillHPad, vertical = PillVPad),
        )
    }
}

/**
 * Horizontally scrollable 1-tap question chips tailored to Running splits/drift or Strength sets/RIR.
 *
 * @param workoutKind Modality [CoachWorkoutKind] selecting run vs. strength prompts.
 * @param enabled Whether chips can be clicked (`false` while loading).
 * @param onSelectPrompt Callback invoked with the full coaching question when a chip is tapped.
 */
@Composable
private fun QuickCoachPromptRow(
    workoutKind: CoachWorkoutKind,
    enabled: Boolean,
    onSelectPrompt: (String) -> Unit,
) {
    val prompts = when (workoutKind) {
        CoachWorkoutKind.RUN -> listOf(
            "Stop Late Walking" to "Looking at my splits and HR, why did I need to walk late in this run and how do I run the whole distance continuously in Zone 2?",
            "Split Pacing" to "Which kilometer split triggered my heart-rate drift, and what exact opening pace should I hold next run?",
            "Next Run Plan" to "Give me a specific duration, Zone 2 BPM ceiling, and run/walk target for my very next run.",
        )
        CoachWorkoutKind.STRENGTH -> listOf(
            "RIR & Fatigue" to "Did my working sets stay in the productive RIR 1–3 hypertrophy/strength zone or accumulate excess fatigue?",
            "Next Lift Loads" to "Based on today's Weight × Reps @ RIR and Epley 1RM, what exact weights/reps should I target next session?",
            "Tomorrow's Run" to "Given today's lower-body volume, how should I adjust my Zone 2 BPM ceiling for my next run?",
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        prompts.forEachIndexed { index, (chipLabel, fullPrompt) ->
            OutlinedButton(
                onClick = { onSelectPrompt(fullPrompt) },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = PillHPad, vertical = ChipVPad),
                modifier = Modifier.testTag("coach_chip_$index"),
            ) {
                Text(text = chipLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * Primary action buttons for triggering Cloud Gemini analysis, sharing to the personal Gemini app,
 * or resetting an existing thread.
 *
 * @param workoutKind Active [CoachWorkoutKind] tailoring the analyze button label.
 * @param hasMessages Whether at least one message already exists in the workout thread.
 * @param isLoading Whether a Gemini API request is currently in flight.
 * @param onAnalyzeClick Callback invoked when the primary analyze CTA is pressed.
 * @param onShareClick Callback invoked when `"Share Brief to Gemini App"` is pressed.
 * @param onClearClick Callback invoked when reset is pressed.
 */
@Composable
private fun CoachPrimaryActionsRow(
    workoutKind: CoachWorkoutKind,
    hasMessages: Boolean,
    isLoading: Boolean,
    onAnalyzeClick: () -> Unit,
    onShareClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        Button(
            onClick = onAnalyzeClick,
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_analyze_button"),
        ) {
            Text(text = resolveAnalyzeButtonLabel(workoutKind = workoutKind, hasMessages = hasMessages))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            OutlinedButton(
                onClick = onShareClick,
                modifier = Modifier
                    .weight(FLEX_WEIGHT)
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("coach_share_gemini_button"),
            ) {
                Icon(imageVector = Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(CompactGap))
                Text(text = "Share Brief to Gemini App", style = MaterialTheme.typography.labelMedium)
            }
            if (hasMessages) {
                OutlinedButton(
                    onClick = onClearClick,
                    enabled = !isLoading,
                    modifier = Modifier
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("coach_clear_button"),
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reset chat")
                }
            }
        }
    }
}

/**
 * Resolves the modality-specific primary action button label for [CoachPrimaryActionsRow].
 *
 * @param workoutKind Active [CoachWorkoutKind].
 * @param hasMessages Whether a coaching thread already has messages.
 * @return Concise action label tailored to Strength or Running analysis.
 */
private fun resolveAnalyzeButtonLabel(
    workoutKind: CoachWorkoutKind,
    hasMessages: Boolean,
): String = when (workoutKind) {
    CoachWorkoutKind.STRENGTH ->
        if (hasMessages) "Re-Analyze Lift & RIR" else "Analyze Lift & RIR"
    CoachWorkoutKind.RUN ->
        if (hasMessages) "Re-Analyze Splits & Pace" else "Analyze Splits & Pace"
}

/**
 * Error banner surfaced when the API key is unconfigured or a network/quota failure occurs.
 *
 * @param errorMessage Safe diagnostic string explaining how to recover.
 * @param showSettingsAction Whether to show a direct `"Configure Key"` button.
 * @param onOpenSettings Optional callback opening the Settings tab.
 */
@Composable
private fun CoachErrorBanner(
    errorMessage: String,
    showSettingsAction: Boolean,
    onOpenSettings: (() -> Unit)?,
) {
    val bannerModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(BubbleCornerRadius))
        .background(MaterialTheme.colorScheme.errorContainer)
        .padding(BubblePadding)
        .testTag("coach_error_banner")
    Column(modifier = bannerModifier, verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        CoachErrorMessageRow(errorMessage = errorMessage)
        if (showSettingsAction && onOpenSettings != null) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth().testTag("coach_open_settings_button"),
            ) {
                Text(text = "Open Settings → AI Coach")
            }
        }
    }
}

/**
 * Leading warning icon paired with [errorMessage] inside [CoachErrorBanner].
 *
 * @param errorMessage Safe diagnostic string shown to the athlete.
 */
@Composable
private fun CoachErrorMessageRow(errorMessage: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(FLEX_WEIGHT),
        )
    }
}

/**
 * Renders persisted chronological [CoachChatMessage] bubbles inside `WorkoutCoachCard`.
 *
 * @param messages Ordered list of user questions and coach responses.
 */
@Composable
private fun CoachConversationSection(messages: List<CoachChatMessage>) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("coach_messages_list"),
        verticalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        HorizontalDivider()
        messages.forEachIndexed { index, message ->
            CoachMessageBubble(message = message, index = index)
        }
    }
}

/**
 * Single conversation bubble distinguishing athlete questions from Cloud Gemini Coach replies.
 *
 * @param message [CoachChatMessage] turn to render.
 * @param index 0-based turn index used for deterministic test tags.
 */
@Composable
private fun CoachMessageBubble(
    message: CoachChatMessage,
    index: Int,
) {
    val isUser = message.role == CoachRole.USER
    val bgColor = if (isUser) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = if (isUser) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val authorLabel = if (isUser) "You" else "Gemini Coach"
    val displayText = if (isUser && message.content == CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT) {
        CLEAN_ANALYZE_BUBBLE_TEXT
    } else {
        message.content
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(BubbleCornerRadius))
            .background(bgColor)
            .padding(BubblePadding)
            .testTag("coach_message_$index"),
        verticalArrangement = Arrangement.spacedBy(CompactGap),
    ) {
        Text(text = authorLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(
            text = CoachMarkdownFormatter.format(displayText),
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
        )
    }
}

/**
 * Follow-up text field and send button allowing multi-turn Q&A with the coach about splits or sets.
 *
 * @param questionDraft Current text in the follow-up input field.
 * @param isLoading Whether a Gemini request is currently running.
 * @param onDraftChange Callback invoked when the text field value changes.
 * @param onSendClick Callback invoked when the `"Send"` button is clicked.
 */
@Composable
private fun CoachFollowUpInputRow(
    questionDraft: String,
    isLoading: Boolean,
    onDraftChange: (String) -> Unit,
    onSendClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        OutlinedTextField(
            value = questionDraft,
            onValueChange = onDraftChange,
            label = { Text(text = "Ask Coach a follow-up...") },
            maxLines = QUESTION_MAX_LINES,
            modifier = Modifier.weight(FLEX_WEIGHT).testTag("coach_question_input"),
        )
        Button(
            onClick = onSendClick,
            enabled = !isLoading && questionDraft.trim().isNotEmpty(),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_send_button"),
        ) {
            Icon(imageVector = Icons.AutoMirrored.Filled.Send, contentDescription = "Ask Coach")
        }
    }
}

/**
 * Builds a sample [RunCoachContext] with late-run walking telemetry for Compose Previews.
 */
private fun sampleRunCoachPreviewContext(): RunCoachContext = RunCoachContext(
    run = AnalyzedRun(
        sessionId = "preview-run-1",
        displayTitle = "Afternoon Zone 2 Run",
        startTimeEpochMillis = PREVIEW_RUN_START_MILLIS,
        durationSeconds = PREVIEW_DURATION_SEC,
        distanceMeters = PREVIEW_DISTANCE_M,
        avgPaceSecondsPerKm = PREVIEW_PACE_SEC,
        avgHeartRateBpm = PREVIEW_AVG_BPM,
        maxHeartRateBpm = PREVIEW_MAX_BPM,
        zoneBreakdown = ZoneBreakdown(PREVIEW_BELOW_SEC, PREVIEW_Z2_SEC, PREVIEW_ABOVE_SEC),
        efficiencyFactor = PREVIEW_RUN_EF,
        cardiacDrift = null,
        longestContinuousZone2Seconds = PREVIEW_RUN_SEC,
        runTag = RunTag.EASY_Z2,
        notes = "Mostly walking towards the end to stay in Zone 2.",
        splits = listOf(
            KilometerSplit(PREVIEW_SPLIT_ONE_INDEX, PREVIEW_KM_METERS, PREVIEW_SPLIT_ONE_SEC, PREVIEW_SPLIT_ONE_PACE, PREVIEW_SPLIT_ONE_BPM, PREVIEW_SPLIT_ONE_MAX_BPM, PREVIEW_SPLIT_ONE_Z2, PREVIEW_SPLIT_ONE_SPM, PREVIEW_SPLIT_ONE_RUN_PCT),
            KilometerSplit(PREVIEW_SPLIT_FOUR_INDEX, PREVIEW_KM_METERS, PREVIEW_SPLIT_FOUR_SEC, PREVIEW_SPLIT_FOUR_PACE, PREVIEW_SPLIT_FOUR_BPM, PREVIEW_SPLIT_FOUR_MAX_BPM, PREVIEW_SPLIT_FOUR_Z2, PREVIEW_SPLIT_FOUR_SPM, PREVIEW_SPLIT_FOUR_RUN_PCT),
        ),
        runWalkDurability = RunWalkDurability(
            runningSeconds = PREVIEW_RUN_SEC,
            walkingSeconds = PREVIEW_WALK_SEC,
            runningPercent = PREVIEW_RUN_PCT,
            walkingPercent = PREVIEW_WALK_PCT,
            continuousRunBeforeFirstWalkSeconds = PREVIEW_RUN_SEC,
            walkBreaksCount = PREVIEW_WALK_BREAKS,
        ),
    ),
    zone2FloorBpm = PREVIEW_FLOOR_BPM,
    zone2CeilingBpm = PREVIEW_CEILING_BPM,
    runningStage = RunningStage.BASE_BUILDER_60M,
    baseBuilderProgress = BaseBuilderProgress(),
)

/**
 * Light-mode Compose Preview of [WorkoutCoachCard] for a Run session with late-run walking diagnosis.
 */
@Preview(name = "Run Coach Card - Light", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun RunCoachCardPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            WorkoutCoachCard(
                context = sampleRunCoachPreviewContext(),
                messages = listOf(
                    CoachChatMessage(
                        id = PREVIEW_MSG_ID,
                        role = CoachRole.MODEL,
                        content = "**What Went Well:** 82% of your 34-min run stayed disciplined inside 126–144 BPM.\n" +
                            "**Split Diagnosis:** Km 1 opened at 7:30/km, nudging HR to 142 BPM by Km 3 so walking was needed in Km 4 (45% running).\n" +
                            "**Next Run Gameplan:** Start Km 1–2 at 8:00/km capped at 136 BPM to push continuous running from 24:00 to 28:00.",
                        createdAtEpochMillis = PREVIEW_MSG_EPOCH,
                    ),
                ),
                isLoading = false,
                errorMessage = null,
                apiKeyStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••8F2A"),
                onAskCoach = {},
            )
        }
    }
}

/**
 * Dark-mode Compose Preview of [WorkoutCoachCard] demonstrating Strength RIR coaching support.
 */
@Preview(name = "Strength Coach Card - Dark", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun StrengthCoachCardPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            WorkoutCoachCard(
                context = StrengthCoachContext(
                    sessionId = "preview-strength-1",
                    templateTitle = "Heavy Squat Based",
                    durationSeconds = PREVIEW_DURATION_SEC,
                    exercises = listOf(
                        StrengthExerciseCoachSummary(
                            exerciseName = "Barbell Squat",
                            movementPattern = "Squat",
                            sets = listOf(
                                StrengthSetCoachSummary(
                                    setNumber = PREVIEW_FIRST_SET_NUM,
                                    setTypeLabel = "Top",
                                    weightLbs = PREVIEW_STRENGTH_WEIGHT,
                                    repsOrSeconds = PREVIEW_STRENGTH_REPS,
                                    rir = PREVIEW_STRENGTH_RIR,
                                    estimatedOneRepMaxLbs = PREVIEW_STRENGTH_1RM,
                                ),
                            ),
                        ),
                    ),
                ),
                messages = emptyList(),
                isLoading = false,
                errorMessage = null,
                apiKeyStatus = ApiKeyVaultStatus(ApiKeySource.ENCRYPTED_ON_DEVICE, "••••8F2A"),
                onAskCoach = {},
            )
        }
    }
}
