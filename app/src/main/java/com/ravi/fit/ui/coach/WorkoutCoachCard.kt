package com.ravi.fit.ui.coach

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachFollowUpEnvelope
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachWorkoutKind
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ParsedCoachTurn
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.coach.StructuredCoachDebrief
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.coach.WorkoutCoachContext
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

private val CardInnerPadding = 16.dp
private val ItemSpacing = 12.dp
private val CompactGap = 4.dp
private val InlineGap = 8.dp
private val HairlineCardRadius = 16.dp
private val HairlineBorderWidth = 1.dp
private val GlowBorderWidth = 2.dp
private val GlowInnerHaloWidth = 5.dp
private val GlowOuterHaloWidth = 10.dp
private val ZeroCardElevation = 0.dp
private val BubbleCornerRadius = 12.dp
private val BubblePadding = 12.dp
private val PillRadius = 16.dp
private val PillHPad = 10.dp
private val PillVPad = 4.dp
private val ChipVPad = 6.dp
private val AccentBarWidth = 4.dp
private val AccentBarCorner = 2.dp
private val TouchTargetMinHeight = 48.dp
private val GeminiSkyGlowColor = Color(0xFF38BDF8)
private const val GLOW_ROTATION_DURATION_MS = 2200
private const val GLOW_PULSE_DURATION_MS = 1100
private const val ZERO_DEGREES = 0f
private const val FULL_ROTATION_DEGREES = 360f
private const val GLOW_HALO_MIN_ALPHA = 0.14f
private const val GLOW_HALO_MAX_ALPHA = 0.34f
private const val GLOW_REDUCED_MOTION_ALPHA = 0.22f
private const val GLOW_OUTER_HALO_ALPHA_FACTOR = 0.42f
private const val DEFAULT_ANIMATOR_DURATION_SCALE = 1f
private const val ZERO_ANIMATOR_DURATION_SCALE = 0f
private const val SINGLE_LINE_LIMIT = 1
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
 * Resolution status for an inline Coach follow-up delta confirmation card.
 */
private enum class DeltaActionState {
    PENDING,
    ACCEPTED,
    DISMISSED,
}

/**
 * Reusable Cloud Gemini AI Performance Coach card supporting **both** Running split/drift analysis
 * (`RunCoachContext`) and Strength set/RIR analysis (`StrengthCoachContext`), with structured JSON
 * debrief rendering, inline follow-up delta confirmation, multi-turn Q&A, and 1-tap Gemini share.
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
 * @param onRetryLastPrompt Optional callback re-sending the last attempted prompt when an error banner is shown.
 * @param onDismissError Optional callback dismissing any transient error banner for this workout.
 * @param onAcceptProposedRunFocus Callback invoked when the athlete confirms a proposed run cue update.
 * @param onAcceptProposedStrengthSwap Callback invoked when the athlete confirms a proposed exercise swap.
 * @param onSaveBodyNote Callback invoked when the athlete confirms saving a 7-day cross-modal body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], used to mark debrief focus badges and reload delta states.
 * @param strengthFocusByTemplateId Currently active [NextStrengthFocusCue]s keyed by normalized template ID.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], used to reload body-note delta states.
 * @param isRunCueDismissed `true` when the athlete dismissed the active pre-run cue on Today/Runs.
 * @param activeModelLabel Optional dynamic model display label fetched from backend settings (overrides preset label).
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
    onRetryLastPrompt: (() -> Unit)? = null,
    onDismissError: (() -> Unit)? = null,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit = {},
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit = {},
    onSaveBodyNote: (CrossModalBodyNote) -> Unit = {},
    activeRunFocusCue: NextRunFocusCue? = null,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue> = emptyMap(),
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap> = emptyMap(),
    activeBodyNote: CrossModalBodyNote? = null,
    isRunCueDismissed: Boolean = false,
    activeModelLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val latestOnDismissError by rememberUpdatedState(onDismissError)
    DisposableEffect(context.workoutKey) {
        onDispose {
            latestOnDismissError?.invoke()
        }
    }
    GeminiThinkingGlowContainer(
        isThinking = isLoading,
        modifier = modifier.fillMaxWidth(),
    ) { glowCardModifier ->
        Card(
            modifier = glowCardModifier
                .fillMaxWidth()
                .semantics {
                    stateDescription = if (isLoading) "Gemini Coach Thinking" else "Gemini Coach Ready"
                }
                .testTag("workout_coach_card"),
            shape = RoundedCornerShape(HairlineCardRadius),
            border = if (isLoading) {
                null
            } else {
                BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant)
            },
            elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(
                modifier = Modifier.padding(CardInnerPadding),
                verticalArrangement = Arrangement.spacedBy(ItemSpacing),
            ) {
                CoachCardHeader(
                    context = context,
                    activeModel = activeModel,
                    activeModelLabel = activeModelLabel,
                    apiKeyStatus = apiKeyStatus,
                )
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
                    context = context,
                    messages = messages,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    showSettingsAction = !apiKeyStatus.isConfigured,
                    onOpenSettings = onOpenSettings,
                    onRetryLastPrompt = onRetryLastPrompt,
                    onDismissError = onDismissError,
                    onAskCoach = onAskCoach,
                    onAcceptProposedRunFocus = onAcceptProposedRunFocus,
                    onAcceptProposedStrengthSwap = onAcceptProposedStrengthSwap,
                    onSaveBodyNote = onSaveBodyNote,
                    activeRunFocusCue = activeRunFocusCue,
                    strengthFocusByTemplateId = strengthFocusByTemplateId,
                    acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
                    activeBodyNote = activeBodyNote,
                    isRunCueDismissed = isRunCueDismissed,
                )
            }
        }
    }
}

/**
 * Wraps [content] with an animated Cobalt→Sky→Emerald `Brush.sweepGradient` border and subtle
 * ambient halo while [isThinking] is `true`, honoring the Android system animator duration scale
 * (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) for reduced-motion accessibility.
 *
 * @param isThinking `true` while awaiting a Cloud Gemini API response.
 * @param modifier [Modifier] applied to the outer halo container.
 * @param content Inner card receiving the animated foreground border modifier when [isThinking] is `true`.
 */
@Composable
private fun GeminiThinkingGlowContainer(
    isThinking: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (cardModifier: Modifier) -> Unit,
) {
    if (!isThinking) {
        Box(modifier = modifier) {
            content(Modifier)
        }
        return
    }
    val semantic = FitThemeTokens.semanticColors
    val glowColors = remember(semantic.coachAccent, semantic.zoneAccent) {
        listOf(semantic.coachAccent, GeminiSkyGlowColor, semantic.zoneAccent, semantic.coachAccent)
    }
    val reducedMotion = rememberIsReducedMotionEnabled()
    val glowRotation: Float
    val haloAlpha: Float
    if (reducedMotion) {
        glowRotation = ZERO_DEGREES
        haloAlpha = GLOW_REDUCED_MOTION_ALPHA
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "gemini_thinking_glow")
        val animatedRotation by infiniteTransition.animateFloat(
            initialValue = ZERO_DEGREES,
            targetValue = FULL_ROTATION_DEGREES,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = GLOW_ROTATION_DURATION_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "gemini_glow_rotation",
        )
        val animatedHaloAlpha by infiniteTransition.animateFloat(
            initialValue = GLOW_HALO_MIN_ALPHA,
            targetValue = GLOW_HALO_MAX_ALPHA,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = GLOW_PULSE_DURATION_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "gemini_glow_halo_alpha",
        )
        glowRotation = animatedRotation
        haloAlpha = animatedHaloAlpha
    }

    val haloModifier = modifier
        .testTag("coach_thinking_glow")
        .drawBehind {
            val radiusPx = HairlineCardRadius.toPx()
            val sweepBrush = Brush.sweepGradient(colors = glowColors, center = center)
            rotate(degrees = glowRotation, pivot = center) {
                drawRoundRect(
                    brush = sweepBrush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    alpha = haloAlpha * GLOW_OUTER_HALO_ALPHA_FACTOR,
                    style = Stroke(width = GlowOuterHaloWidth.toPx()),
                )
                drawRoundRect(
                    brush = sweepBrush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    alpha = haloAlpha,
                    style = Stroke(width = GlowInnerHaloWidth.toPx()),
                )
            }
        }
    val borderModifier = Modifier.drawWithContent {
        drawContent()
        val strokePx = GlowBorderWidth.toPx()
        val halfStroke = strokePx / 2f
        val radiusPx = (HairlineCardRadius.toPx() - halfStroke).coerceAtLeast(0f)
        val sweepBrush = Brush.sweepGradient(colors = glowColors, center = center)
        rotate(degrees = glowRotation, pivot = center) {
            drawRoundRect(
                brush = sweepBrush,
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(
                    width = (size.width - strokePx).coerceAtLeast(0f),
                    height = (size.height - strokePx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx),
            )
        }
    }
    Box(modifier = haloModifier) {
        content(borderModifier)
    }
}

/**
 * Checks Android's system animator duration scale so [GeminiThinkingGlowContainer] omits infinite
 * motion when the user enabled reduced animations (`ANIMATOR_DURATION_SCALE == 0f`).
 */
@Composable
private fun rememberIsReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                DEFAULT_ANIMATOR_DURATION_SCALE,
            ) == ZERO_ANIMATOR_DURATION_SCALE
        }.getOrDefault(false)
    }
}

/**
 * Renders loading progress, error feedback or friendly key setup guidance, persisted message bubbles,
 * and the follow-up input row.
 *
 * @param context Active [WorkoutCoachContext] scoping draft follow-up text and reply parsing.
 * @param messages Chronological [CoachChatMessage] turns for this workout.
 * @param isLoading Whether a Gemini API request is active.
 * @param errorMessage Optional actionable error message.
 * @param showSettingsAction Whether to surface Settings key setup actions when no API key is configured.
 * @param onOpenSettings Optional callback opening Settings.
 * @param onRetryLastPrompt Optional callback re-sending the last attempted prompt for this workout.
 * @param onDismissError Optional callback dismissing the active error banner.
 * @param onAskCoach Callback invoked when submitting a follow-up question.
 * @param onAcceptProposedRunFocus Callback invoked when confirming a proposed run cue update.
 * @param onAcceptProposedStrengthSwap Callback invoked when confirming a proposed exercise swap.
 * @param onSaveBodyNote Callback invoked when confirming a 7-day cross-modal body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param strengthFocusByTemplateId Currently active [NextStrengthFocusCue]s keyed by normalized template ID.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], if any.
 * @param isRunCueDismissed `true` when the active pre-run cue has been dismissed.
 */
@Composable
private fun CoachStatusAndThreadBody(
    context: WorkoutCoachContext,
    messages: List<CoachChatMessage>,
    isLoading: Boolean,
    errorMessage: String?,
    showSettingsAction: Boolean,
    onOpenSettings: (() -> Unit)?,
    onRetryLastPrompt: (() -> Unit)?,
    onDismissError: (() -> Unit)?,
    onAskCoach: (String) -> Unit,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit,
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit,
    onSaveBodyNote: (CrossModalBodyNote) -> Unit,
    activeRunFocusCue: NextRunFocusCue?,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue>,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
    isRunCueDismissed: Boolean,
) {
    var questionDraft by rememberSaveable(context.workoutKey) { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("coach_loading_indicator"))
    }
    if (errorMessage != null) {
        CoachErrorBanner(
            errorMessage = errorMessage,
            showSettingsAction = showSettingsAction,
            isLoading = isLoading,
            onOpenSettings = onOpenSettings,
            onRetry = onRetryLastPrompt,
            onDismiss = onDismissError,
        )
    } else if (showSettingsAction) {
        CoachKeySetupInfoCard(onOpenSettings = onOpenSettings)
    }
    if (messages.isNotEmpty()) {
        CoachConversationSection(
            context = context,
            messages = messages,
            onAcceptProposedRunFocus = onAcceptProposedRunFocus,
            onAcceptProposedStrengthSwap = onAcceptProposedStrengthSwap,
            onSaveBodyNote = onSaveBodyNote,
            activeRunFocusCue = activeRunFocusCue,
            strengthFocusByTemplateId = strengthFocusByTemplateId,
            acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
            activeBodyNote = activeBodyNote,
            isRunCueDismissed = isRunCueDismissed,
        )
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
 * Calm informational setup card shown when no Gemini API key is configured and no error banner is active.
 *
 * @param onOpenSettings Optional callback navigating directly to Settings to add an API key.
 */
@Composable
private fun CoachKeySetupInfoCard(
    onOpenSettings: (() -> Unit)?,
) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(BubbleCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("coach_setup_key_info_card"),
    ) {
        Column(
            modifier = Modifier.padding(BubblePadding),
            verticalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Text(
                text = "Add a Gemini API key in Settings to enable AI workout coaching",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.onCoachContainer,
            )
            if (onOpenSettings != null) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("coach_setup_key_info_button"),
                ) {
                    Text(text = "Set up AI Coach")
                }
            }
        }
    }
}

/**
 * Header row displaying the AI Coach title, modality subtitle, and active Gemini model badge.
 *
 * @param context Active [WorkoutCoachContext] describing the workout modality.
 * @param activeModel Currently selected [GeminiCoachModel].
 * @param activeModelLabel Optional dynamic model label fetched from backend settings.
 * @param apiKeyStatus Current [ApiKeyVaultStatus] indicating whether the encrypted key is ready.
 */
@Composable
private fun CoachCardHeader(
    context: WorkoutCoachContext,
    activeModel: GeminiCoachModel,
    activeModelLabel: String?,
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
                tint = FitThemeTokens.semanticColors.coachAccent,
            )
            Text(
                text = "Gemini AI Performance Coach",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(FLEX_WEIGHT),
            )
            ModelStatusBadge(
                label = resolveModelStatusBadgeLabel(
                    activeModel = activeModel,
                    activeModelLabel = activeModelLabel,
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
 * Resolves the active dynamic Gemini model display label or key-setup prompt for [ModelStatusBadge].
 *
 * @param activeModel Currently selected [GeminiCoachModel] fallback preset.
 * @param activeModelLabel Optional dynamic backend model label from Settings.
 * @param isConfigured Whether an API key is available on device.
 */
private fun resolveModelStatusBadgeLabel(
    activeModel: GeminiCoachModel,
    activeModelLabel: String?,
    isConfigured: Boolean,
): String {
    if (!isConfigured) return "Setup Key"
    val dynamicLabel = activeModelLabel?.trim().orEmpty()
    val rawLabel = dynamicLabel.ifEmpty { activeModel.displayLabel }
    return formatConciseModelBadgeLabel(rawLabel)
}

/**
 * Formats a model display label into a concise pill string, preserving `"Auto (Latest)"` while
 * stripping verbose parenthetical descriptions like `" (Deep Coach)"`.
 *
 * @param rawLabel Full model display label string.
 */
private fun formatConciseModelBadgeLabel(rawLabel: String): String {
    val trimmed = rawLabel.trim()
    if (trimmed.equals("Auto (Latest)", ignoreCase = true)) return "Auto (Latest)"
    return trimmed.substringBefore(" (").trim().ifEmpty { trimmed }
}

/**
 * Compact Cobalt hairline badge highlighting the active Gemini model or key setup prompt.
 *
 * @param label Short pill text.
 */
@Composable
private fun ModelStatusBadge(label: String) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        border = BorderStroke(HairlineBorderWidth, semantic.coachAccent.copy(alpha = 0.28f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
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
 * @param showSettingsAction Whether to show a direct `"Open Settings → AI Coach"` button.
 * @param isLoading `true` while a retry request is actively running.
 * @param onOpenSettings Optional callback opening the Settings tab.
 * @param onRetry Optional callback re-sending the last attempted prompt when a key is configured.
 * @param onDismiss Optional callback dismissing the transient error banner.
 */
@Composable
private fun CoachErrorBanner(
    errorMessage: String,
    showSettingsAction: Boolean,
    isLoading: Boolean,
    onOpenSettings: (() -> Unit)?,
    onRetry: (() -> Unit)?,
    onDismiss: (() -> Unit)?,
) {
    val semantic = FitThemeTokens.semanticColors
    val bannerModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(BubbleCornerRadius))
        .background(semantic.alertContainer)
        .padding(BubblePadding)
        .testTag("coach_error_banner")
    Column(modifier = bannerModifier, verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        CoachErrorMessageRow(errorMessage = errorMessage, textColor = semantic.onAlertContainer)
        if (showSettingsAction && onOpenSettings != null) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("coach_open_settings_button"),
            ) {
                Text(text = "Open Settings → AI Coach")
            }
        } else if (!showSettingsAction && (onRetry != null || onDismiss != null)) {
            CoachErrorRecoveryRow(
                enabled = !isLoading,
                textColor = semantic.onAlertContainer,
                onRetry = onRetry,
                onDismiss = onDismiss,
            )
        }
    }
}

/**
 * Recovery action row inside [CoachErrorBanner] providing 48dp Retry and Dismiss targets when
 * an API key is already configured.
 *
 * @param enabled Whether actions can be triggered (`false` while a request is in flight).
 * @param textColor High-contrast ink [Color] matching `alertContainer`.
 * @param onRetry Optional callback re-sending the last attempted prompt.
 * @param onDismiss Optional callback clearing the active error banner.
 */
@Composable
private fun CoachErrorRecoveryRow(
    enabled: Boolean,
    textColor: Color,
    onRetry: (() -> Unit)?,
    onDismiss: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        if (onRetry != null) {
            OutlinedButton(
                onClick = onRetry,
                enabled = enabled,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
                modifier = Modifier
                    .weight(FLEX_WEIGHT)
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("coach_retry_button"),
            ) {
                Text(text = "Retry")
            }
        }
        if (onDismiss != null) {
            TextButton(
                onClick = onDismiss,
                enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = textColor),
                modifier = Modifier
                    .weight(FLEX_WEIGHT)
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("coach_dismiss_error_button"),
            ) {
                Text(text = "Dismiss")
            }
        }
    }
}

/**
 * Leading warning icon paired with [errorMessage] inside [CoachErrorBanner].
 *
 * @param errorMessage Safe diagnostic string shown to the athlete.
 * @param textColor Semantic foreground ink [Color] matching the error banner surface.
 */
@Composable
private fun CoachErrorMessageRow(
    errorMessage: String,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = textColor)
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            modifier = Modifier.weight(FLEX_WEIGHT),
        )
    }
}

/**
 * Renders persisted chronological [CoachChatMessage] bubbles inside `WorkoutCoachCard`.
 *
 * @param context Active [WorkoutCoachContext] used for fallback IDs during reply parsing.
 * @param messages Ordered list of user questions and coach responses.
 * @param onAcceptProposedRunFocus Callback invoked when accepting a follow-up run cue proposal.
 * @param onAcceptProposedStrengthSwap Callback invoked when accepting a follow-up swap proposal.
 * @param onSaveBodyNote Callback invoked when accepting a 7-day cross-modal body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param strengthFocusByTemplateId Currently active [NextStrengthFocusCue]s keyed by normalized template ID.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], if any.
 * @param isRunCueDismissed `true` when the active pre-run cue has been dismissed.
 */
@Composable
private fun CoachConversationSection(
    context: WorkoutCoachContext,
    messages: List<CoachChatMessage>,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit,
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit,
    onSaveBodyNote: (CrossModalBodyNote) -> Unit,
    activeRunFocusCue: NextRunFocusCue?,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue>,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
    isRunCueDismissed: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("coach_messages_list"),
        verticalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        HorizontalDivider()
        messages.forEachIndexed { index, message ->
            CoachMessageBubble(
                context = context,
                message = message,
                index = index,
                onAcceptProposedRunFocus = onAcceptProposedRunFocus,
                onAcceptProposedStrengthSwap = onAcceptProposedStrengthSwap,
                onSaveBodyNote = onSaveBodyNote,
                activeRunFocusCue = activeRunFocusCue,
                strengthFocusByTemplateId = strengthFocusByTemplateId,
                acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
                activeBodyNote = activeBodyNote,
                isRunCueDismissed = isRunCueDismissed,
            )
        }
    }
}

/**
 * Single conversation bubble distinguishing athlete questions from Cloud Gemini Coach replies,
 * rendering structured debrief cards or conversational follow-ups with inline delta confirmations.
 *
 * @param context Active [WorkoutCoachContext] scoping reply parsing.
 * @param message [CoachChatMessage] turn to render.
 * @param index 0-based turn index used for deterministic test tags.
 * @param onAcceptProposedRunFocus Callback invoked when confirming a proposed run cue update.
 * @param onAcceptProposedStrengthSwap Callback invoked when confirming a proposed swap.
 * @param onSaveBodyNote Callback invoked when confirming a 7-day body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param strengthFocusByTemplateId Currently active [NextStrengthFocusCue]s keyed by normalized template ID.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], if any.
 * @param isRunCueDismissed `true` when the active pre-run cue has been dismissed.
 */
@Composable
private fun CoachMessageBubble(
    context: WorkoutCoachContext,
    message: CoachChatMessage,
    index: Int,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit,
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit,
    onSaveBodyNote: (CrossModalBodyNote) -> Unit,
    activeRunFocusCue: NextRunFocusCue?,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue>,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
    isRunCueDismissed: Boolean,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(BubbleCornerRadius))
            .background(bgColor)
            .padding(BubblePadding)
            .testTag("coach_message_$index"),
        verticalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Text(
            text = authorLabel,
            style = MaterialTheme.typography.labelSmall,
            color = FitThemeTokens.semanticColors.coachAccent,
        )
        if (isUser) {
            val displayText = if (message.content == CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT) {
                CLEAN_ANALYZE_BUBBLE_TEXT
            } else {
                message.content
            }
            Text(
                text = CoachMarkdownFormatter.format(displayText),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
            )
        } else {
            val parsedTurn = parseCoachReplyForContext(context = context, message = message)
            when (parsedTurn) {
                is ParsedCoachTurn.Debrief -> StructuredDebriefBody(
                    debrief = parsedTurn.debrief,
                    textColor = textColor,
                    index = index,
                    activeRunFocusCue = activeRunFocusCue,
                    strengthFocusByTemplateId = strengthFocusByTemplateId,
                    isRunCueDismissed = isRunCueDismissed,
                )
                is ParsedCoachTurn.FollowUp -> FollowUpMessageBody(
                    messageKey = "${message.id}_${message.createdAtEpochMillis}",
                    envelope = parsedTurn.envelope,
                    textColor = textColor,
                    onAcceptProposedRunFocus = onAcceptProposedRunFocus,
                    onAcceptProposedStrengthSwap = onAcceptProposedStrengthSwap,
                    onSaveBodyNote = onSaveBodyNote,
                    activeRunFocusCue = activeRunFocusCue,
                    acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
                    activeBodyNote = activeBodyNote,
                )
            }
        }
    }
}

/**
 * Parses a stored assistant [CoachChatMessage] using metadata from [context] for fallback IDs.
 *
 * @param context Active [WorkoutCoachContext] providing session and template metadata.
 * @param message Assistant [CoachChatMessage] turn to parse.
 */
private fun parseCoachReplyForContext(
    context: WorkoutCoachContext,
    message: CoachChatMessage,
): ParsedCoachTurn {
    val sessionId = when (context) {
        is RunCoachContext -> context.run.sessionId
        is StrengthCoachContext -> context.sessionId
    }
    val templateSlug = when (context) {
        is RunCoachContext -> ""
        is StrengthCoachContext -> CoachingCueKeys.normalizeTemplateId(
            context.sourceTemplateId.ifBlank { context.templateTitle },
        )
    }
    return StructuredCoachJsonCodec.parseModelReply(
        rawContent = message.content,
        sourceSessionId = sessionId,
        templateId = templateSlug,
        nowEpochMillis = message.createdAtEpochMillis,
    )
}

/**
 * Renders a [StructuredCoachDebrief] using Emerald (`✓ What Went Well`), Amber (`▲ Diagnosis`),
 * and Cobalt (`🎯 Next Run Focus` / `🎯 Next Lift Focus`) left accent bars.
 *
 * @param debrief Parsed [StructuredCoachDebrief] sections to render.
 * @param textColor Base foreground text [Color] for body copy.
 * @param index Turn index appended to the deterministic test tag.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param strengthFocusByTemplateId Currently active [NextStrengthFocusCue]s keyed by normalized template ID.
 * @param isRunCueDismissed `true` when the active pre-run cue has been dismissed.
 */
@Composable
private fun StructuredDebriefBody(
    debrief: StructuredCoachDebrief,
    textColor: Color,
    index: Int,
    activeRunFocusCue: NextRunFocusCue?,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue>,
    isRunCueDismissed: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("coach_structured_debrief_$index"),
        verticalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Text(
            text = CoachMarkdownFormatter.format(debrief.headline),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
        )
        if (debrief.whatWentWell.isNotEmpty()) {
            DebriefAccentSection(
                title = "✓ What Went Well",
                accentColor = semantic.zoneAccent,
                bullets = debrief.whatWentWell,
                textColor = textColor,
            )
        }
        if (debrief.diagnosis.isNotEmpty()) {
            DebriefAccentSection(
                title = "▲ Diagnosis",
                accentColor = semantic.cautionAccent,
                bullets = debrief.diagnosis,
                textColor = textColor,
            )
        }
        debrief.nextRunFocus?.let { runFocus ->
            val isActive = isRunFocusActive(
                runFocus = runFocus,
                activeRunFocusCue = activeRunFocusCue,
                isRunCueDismissed = isRunCueDismissed,
            )
            NextRunFocusDebriefBlock(runFocus = runFocus, textColor = textColor, isActive = isActive)
        }
        debrief.nextStrengthFocus?.let { strengthFocus ->
            val isActive = isStrengthFocusActive(
                strengthFocus = strengthFocus,
                strengthFocusByTemplateId = strengthFocusByTemplateId,
            )
            NextStrengthFocusDebriefBlock(
                strengthFocus = strengthFocus,
                textColor = textColor,
                isActive = isActive,
            )
        }
    }
}

/**
 * Left-accented vertical bar block rendering a structured debrief section title and bullet items.
 *
 * @param title Section heading label (e.g., `"✓ What Went Well"`).
 * @param accentColor Semantic [Color] for the `4.dp` accent bar and heading text.
 * @param bullets Ordered list of bullet takeaways inside this section.
 * @param textColor Foreground text [Color] for bullet copy.
 */
@Composable
private fun DebriefAccentSection(
    title: String,
    accentColor: Color,
    bullets: List<String>,
    textColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Box(
            modifier = Modifier
                .width(AccentBarWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(AccentBarCorner))
                .background(accentColor),
        )
        Column(
            modifier = Modifier.weight(FLEX_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactGap),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
            )
            bullets.forEach { bullet ->
                Text(
                    text = CoachMarkdownFormatter.format("• $bullet"),
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                )
            }
        }
    }
}

/**
 * Cobalt left-accent block summarizing a persisted [NextRunFocusCue] inside a structured debrief.
 *
 * @param runFocus Persisted [NextRunFocusCue] extracted from the debrief.
 * @param textColor Foreground text [Color] for optional summary copy.
 * @param isActive `true` when this focus matches the active Today run cue, `false` when superseded.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextRunFocusDebriefBlock(
    runFocus: NextRunFocusCue,
    textColor: Color,
    isActive: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Box(
            modifier = Modifier
                .width(AccentBarWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(AccentBarCorner))
                .background(semantic.coachAccent),
        )
        Column(
            modifier = Modifier.weight(FLEX_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactGap),
        ) {
            FocusHeaderWithActiveBadge(
                title = "🎯 Next Run Focus",
                accentColor = semantic.coachAccent,
                badgeContainer = semantic.coachContainer,
                badgeContent = semantic.onCoachContainer,
                isActive = isActive,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(CompactGap),
                verticalArrangement = Arrangement.spacedBy(CompactGap),
            ) {
                FocusDetailChip(
                    label = runFocus.openingPaceChip,
                    containerColor = semantic.coachContainer,
                    contentColor = semantic.onCoachContainer,
                )
                FocusDetailChip(
                    label = runFocus.durabilityGoalChip,
                    containerColor = semantic.zoneContainer,
                    contentColor = semantic.onZoneContainer,
                )
                runFocus.wholeRunCapBpm?.let { cap ->
                    FocusDetailChip(
                        label = "Cap ≤ $cap BPM",
                        containerColor = semantic.cautionContainer,
                        contentColor = semantic.onCautionContainer,
                    )
                }
            }
            if (runFocus.summaryLine.isNotBlank()) {
                Text(
                    text = CoachMarkdownFormatter.format(runFocus.summaryLine),
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                )
            }
        }
    }
}

/**
 * Cobalt left-accent block summarizing a persisted [NextStrengthFocusCue] inside a structured debrief.
 *
 * @param strengthFocus Persisted [NextStrengthFocusCue] extracted from the debrief.
 * @param textColor Foreground text [Color] for the headline and load-adjustment hint.
 * @param isActive `true` when this focus matches the active cue for its template, `false` when superseded.
 */
@Composable
private fun NextStrengthFocusDebriefBlock(
    strengthFocus: NextStrengthFocusCue,
    textColor: Color,
    isActive: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Box(
            modifier = Modifier
                .width(AccentBarWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(AccentBarCorner))
                .background(semantic.coachAccent),
        )
        Column(
            modifier = Modifier.weight(FLEX_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactGap),
        ) {
            FocusHeaderWithActiveBadge(
                title = "🎯 Next Lift Focus",
                accentColor = semantic.coachAccent,
                badgeContainer = semantic.coachContainer,
                badgeContent = semantic.onCoachContainer,
                isActive = isActive,
            )
            Text(
                text = CoachMarkdownFormatter.format(strengthFocus.headline),
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
            )
            if (strengthFocus.loadAdjustmentHint.isNotBlank()) {
                Text(
                    text = CoachMarkdownFormatter.format(strengthFocus.loadAdjustmentHint),
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                )
            }
        }
    }
}

/**
 * Shared header row inside debrief focus blocks displaying `"🎯 Next ... Focus"` and either
 * `"Active on Today ✓"` or muted `"Superseded"` when a newer focus has replaced it.
 *
 * @param title Section heading label.
 * @param accentColor Semantic accent [Color] applied to [title].
 * @param badgeContainer Container background [Color] for `"Active on Today ✓"`.
 * @param badgeContent Foreground ink [Color] for `"Active on Today ✓"`.
 * @param isActive `true` when the focus block matches the currently active cue.
 */
@Composable
private fun FocusHeaderWithActiveBadge(
    title: String,
    accentColor: Color,
    badgeContainer: Color,
    badgeContent: Color,
    isActive: Boolean,
) {
    val pillContainer = if (isActive) badgeContainer else MaterialTheme.colorScheme.secondaryContainer
    val pillContent = if (isActive) badgeContent else MaterialTheme.colorScheme.onSecondaryContainer
    val pillLabel = if (isActive) "Active on Today ✓" else "Superseded"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
            modifier = Modifier.weight(FLEX_WEIGHT),
        )
        Surface(
            shape = RoundedCornerShape(PillRadius),
            color = pillContainer,
            contentColor = pillContent,
        ) {
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = PillHPad, vertical = PillVPad),
            )
        }
    }
}

/**
 * Returns `true` when [runFocus] matches [activeRunFocusCue] (or when no active cue filter was
 * supplied and [isRunCueDismissed] is `false`).
 *
 * @param runFocus Debrief [NextRunFocusCue] to evaluate.
 * @param activeRunFocusCue Active persisted [NextRunFocusCue], or `null` when omitted.
 * @param isRunCueDismissed `true` when the active pre-run cue has been dismissed.
 */
private fun isRunFocusActive(
    runFocus: NextRunFocusCue,
    activeRunFocusCue: NextRunFocusCue?,
    isRunCueDismissed: Boolean,
): Boolean {
    if (isRunCueDismissed) return false
    return activeRunFocusCue == null || (
        activeRunFocusCue.sourceSessionId == runFocus.sourceSessionId &&
            activeRunFocusCue.openingPaceChip == runFocus.openingPaceChip &&
            activeRunFocusCue.durabilityGoalChip == runFocus.durabilityGoalChip
        )
}

/**
 * Returns `true` when [strengthFocus] matches the active persisted cue for its normalized template.
 *
 * @param strengthFocus Debrief [NextStrengthFocusCue] to evaluate.
 * @param strengthFocusByTemplateId Active persisted cues keyed by normalized template ID.
 */
private fun isStrengthFocusActive(
    strengthFocus: NextStrengthFocusCue,
    strengthFocusByTemplateId: Map<String, NextStrengthFocusCue>,
): Boolean {
    if (strengthFocusByTemplateId.isEmpty()) return true
    val normalizedId = CoachingCueKeys.normalizeTemplateId(strengthFocus.templateId)
    return strengthFocusByTemplateId[normalizedId]?.headline == strengthFocus.headline
}

/**
 * Compact rounded chip displaying a pacing, durability, or heart-rate cap target inside debriefs.
 *
 * @param label Chip text label.
 * @param containerColor Semantic chip background [Color].
 * @param contentColor Semantic chip foreground [Color].
 */
@Composable
private fun FocusDetailChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(PillRadius),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = PillHPad, vertical = PillVPad),
        )
    }
}

/**
 * Renders a conversational [CoachFollowUpEnvelope] message body plus an optional inline Cobalt
 * delta confirmation card when Gemini proposes updating run focus, swapping an exercise, or saving
 * a 7-day cross-modal body note.
 *
 * @param messageKey Stable saveable key identifying this message turn.
 * @param envelope Parsed [CoachFollowUpEnvelope] containing reply markdown and optional deltas.
 * @param textColor Foreground text [Color] for reply prose.
 * @param onAcceptProposedRunFocus Callback invoked when accepting a proposed run focus update.
 * @param onAcceptProposedStrengthSwap Callback invoked when accepting a proposed swap.
 * @param onSaveBodyNote Callback invoked when saving a 7-day body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], if any.
 */
@Composable
private fun FollowUpMessageBody(
    messageKey: String,
    envelope: CoachFollowUpEnvelope,
    textColor: Color,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit,
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit,
    onSaveBodyNote: (CrossModalBodyNote) -> Unit,
    activeRunFocusCue: NextRunFocusCue?,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        CoachRichMessageBody(raw = envelope.replyMarkdown, textColor = textColor)
        val hasDelta = envelope.proposedRunFocus != null ||
            envelope.proposedStrengthSwap != null ||
            envelope.bodyNote != null
        if (hasDelta) {
            FollowUpDeltaConfirmationCard(
                messageKey = messageKey,
                envelope = envelope,
                onAcceptProposedRunFocus = onAcceptProposedRunFocus,
                onAcceptProposedStrengthSwap = onAcceptProposedStrengthSwap,
                onSaveBodyNote = onSaveBodyNote,
                activeRunFocusCue = activeRunFocusCue,
                acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
                activeBodyNote = activeBodyNote,
            )
        }
    }
}

/**
 * Inline Cobalt confirmation card allowing 1-tap promotion of Coach follow-up proposals.
 *
 * @param messageKey Stable saveable key persisting accepted/dismissed delta state across recomposition.
 * @param envelope Parsed [CoachFollowUpEnvelope] supplying proposed updates.
 * @param onAcceptProposedRunFocus Callback invoked when accepting a proposed run focus update.
 * @param onAcceptProposedStrengthSwap Callback invoked when accepting a proposed swap.
 * @param onSaveBodyNote Callback invoked when saving a 7-day body note.
 * @param activeRunFocusCue Currently active persisted [NextRunFocusCue], if any.
 * @param acceptedSwapsByTemplateId Currently persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Currently active 7-day [CrossModalBodyNote], if any.
 */
@Composable
private fun FollowUpDeltaConfirmationCard(
    messageKey: String,
    envelope: CoachFollowUpEnvelope,
    onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit,
    onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit,
    onSaveBodyNote: (CrossModalBodyNote) -> Unit,
    activeRunFocusCue: NextRunFocusCue?,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
) {
    var actionState by rememberSaveable(messageKey) { mutableStateOf(DeltaActionState.PENDING) }
    val alreadyPersisted = isDeltaAlreadyPersisted(
        envelope = envelope,
        activeRunFocusCue = activeRunFocusCue,
        acceptedSwapsByTemplateId = acceptedSwapsByTemplateId,
        activeBodyNote = activeBodyNote,
    )
    val effectiveState = if (actionState == DeltaActionState.PENDING && alreadyPersisted) {
        DeltaActionState.ACCEPTED
    } else {
        actionState
    }
    if (effectiveState == DeltaActionState.DISMISSED) return

    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(BubbleCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("coach_followup_delta_card"),
    ) {
        Column(
            modifier = Modifier.padding(BubblePadding),
            verticalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Text(
                text = "Suggested Plan Update",
                style = MaterialTheme.typography.labelLarge,
                color = semantic.coachAccent,
            )
            DeltaSummaryLines(envelope = envelope, textColor = semantic.onCoachContainer)
            if (effectiveState == DeltaActionState.ACCEPTED) {
                Text(
                    text = resolveDeltaAcceptedLabel(envelope),
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.zoneAccent,
                )
            } else {
                DeltaActionButtonsRow(
                    acceptLabel = resolveDeltaAcceptButtonLabel(envelope),
                    onAccept = {
                        envelope.proposedRunFocus?.let(onAcceptProposedRunFocus)
                        envelope.proposedStrengthSwap?.let(onAcceptProposedStrengthSwap)
                        envelope.bodyNote?.let(onSaveBodyNote)
                        actionState = DeltaActionState.ACCEPTED
                    },
                    onDismiss = { actionState = DeltaActionState.DISMISSED },
                )
            }
        }
    }
}

/**
 * Checks whether all non-null delta fields in [envelope] already match persisted [activeRunFocusCue],
 * [acceptedSwapsByTemplateId], and [activeBodyNote] so reopened threads retain their `"✓"` accepted badge.
 *
 * @param envelope Parsed [CoachFollowUpEnvelope] proposal payload.
 * @param activeRunFocusCue Active persisted [NextRunFocusCue], if any.
 * @param acceptedSwapsByTemplateId Persisted [ProposedStrengthSwap]s keyed by normalized template ID.
 * @param activeBodyNote Active persisted 7-day [CrossModalBodyNote], if any.
 */
private fun isDeltaAlreadyPersisted(
    envelope: CoachFollowUpEnvelope,
    activeRunFocusCue: NextRunFocusCue?,
    acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap>,
    activeBodyNote: CrossModalBodyNote?,
): Boolean {
    val hasAnyDelta = envelope.proposedRunFocus != null ||
        envelope.proposedStrengthSwap != null ||
        envelope.bodyNote != null
    if (!hasAnyDelta) return false
    val runMatches = envelope.proposedRunFocus?.let { proposed ->
        activeRunFocusCue != null &&
            activeRunFocusCue.sourceSessionId == proposed.sourceSessionId &&
            activeRunFocusCue.openingPaceChip == proposed.openingPaceChip &&
            activeRunFocusCue.durabilityGoalChip == proposed.durabilityGoalChip
    } ?: true
    val swapMatches = envelope.proposedStrengthSwap?.let { swap ->
        val normalizedId = CoachingCueKeys.normalizeTemplateId(swap.templateId)
        val persisted = acceptedSwapsByTemplateId[normalizedId]
        persisted != null &&
            persisted.fromExerciseId == swap.fromExerciseId &&
            persisted.toExerciseId == swap.toExerciseId
    } ?: true
    val bodyMatches = envelope.bodyNote?.let { note ->
        activeBodyNote?.note == note.note
    } ?: true
    return runMatches && swapMatches && bodyMatches
}

/**
 * Resolves the specific primary CTA button copy for [FollowUpDeltaConfirmationCard].
 *
 * @param envelope Parsed [CoachFollowUpEnvelope] determining which proposal types are present.
 */
private fun resolveDeltaAcceptButtonLabel(envelope: CoachFollowUpEnvelope): String = when {
    envelope.proposedStrengthSwap != null &&
        envelope.proposedRunFocus == null &&
        envelope.bodyNote == null -> "Apply Swap"
    envelope.bodyNote != null &&
        envelope.proposedRunFocus == null &&
        envelope.proposedStrengthSwap == null -> "Save Note"
    else -> "Update Focus"
}

/**
 * Resolves the specific confirmation label shown after accepting [envelope].
 *
 * @param envelope Parsed [CoachFollowUpEnvelope] determining the confirmation wording.
 */
private fun resolveDeltaAcceptedLabel(envelope: CoachFollowUpEnvelope): String = when {
    envelope.proposedRunFocus != null -> "Focus updated ✓"
    envelope.proposedStrengthSwap != null -> "Swap applied ✓"
    else -> "Note saved ✓"
}

/**
 * Summarizes proposed run focus, strength swap, and body-note deltas inside [FollowUpDeltaConfirmationCard].
 *
 * @param envelope Parsed [CoachFollowUpEnvelope] supplying non-null proposal fields.
 * @param textColor Foreground text [Color] matching the Cobalt delta card surface.
 */
@Composable
private fun DeltaSummaryLines(
    envelope: CoachFollowUpEnvelope,
    textColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        envelope.proposedRunFocus?.let { runFocus ->
            val capText = runFocus.wholeRunCapBpm?.let { " • Cap ≤ $it BPM" }.orEmpty()
            Text(
                text = "• Run Focus: ${runFocus.openingPaceChip} • ${runFocus.durabilityGoalChip}$capText",
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
            )
        }
        envelope.proposedStrengthSwap?.let { swap ->
            val fromLabel = formatExerciseSlugName(swap.fromExerciseId)
            val toLabel = formatExerciseSlugName(swap.toExerciseId)
            Text(
                text = "• Swap $fromLabel → $toLabel: ${swap.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
            )
        }
        envelope.bodyNote?.let { note ->
            val capDelta = if (note.suggestedRunCapDeltaBpm < 0) " (${note.suggestedRunCapDeltaBpm} BPM cap)" else ""
            Text(
                text = "• 7-Day Body Note: ${note.note}$capDelta",
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
            )
        }
    }
}

/**
 * Converts a snake-case exercise slug into its canonical catalog display name or Title Case words.
 *
 * @param exerciseId Raw exercise slug from Gemini or [StrengthSeedCatalog].
 */
private fun formatExerciseSlugName(exerciseId: String): String {
    val trimmed = exerciseId.trim()
    if (trimmed.isEmpty()) return "current movement"
    val catalogName = StrengthSeedCatalog.defaultExercises()
        .firstOrNull { exercise -> exercise.exerciseId == trimmed }
        ?.name
    if (catalogName != null) return catalogName
    return trimmed
        .split('_')
        .filter { word -> word.isNotBlank() }
        .joinToString(separator = " ") { word ->
            word.replaceFirstChar { ch -> ch.uppercaseChar() }
        }
        .ifBlank { "current movement" }
}

/**
 * Action buttons row inside [FollowUpDeltaConfirmationCard] offering a tailored accept CTA and `"Keep Current"`.
 *
 * @param acceptLabel Specific action button label (`"Apply Swap"`, `"Save Note"`, or `"Update Focus"`).
 * @param onAccept Callback invoked when the primary accept button is tapped.
 * @param onDismiss Callback invoked when `"Keep Current"` is tapped.
 */
@Composable
private fun DeltaActionButtonsRow(
    acceptLabel: String,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onAccept,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_accept_delta_button"),
        ) {
            Text(text = acceptLabel, style = MaterialTheme.typography.labelMedium)
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_dismiss_delta_button"),
        ) {
            Text(text = "Keep Current", style = MaterialTheme.typography.labelMedium)
        }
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
 * Light-mode Compose Preview of [WorkoutCoachCard] showing a structured JSON debrief.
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
                        content = """{"headline":"Strong 82% Zone 2 control; ease Km 1–2 opening pace.","whatWentWell":["Held 126–144 BPM across 28 minutes."],"diagnosis":["Km 1 opened at 7:30/km, pushing HR to 142 BPM by Km 3."],"nextRunFocus":{"wholeRunCapBpm":138,"openingPaceChip":"Open Km 1–2 ~7:55/km","durabilityGoalChip":"Goal: 28m continuous","summaryLine":"Keep opening kilometers relaxed."}}""",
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
