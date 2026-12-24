package com.ravi.fit.ui.strength

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.WorkoutTemplate
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Outer padding around the scrollable Strength Hub screen. */
private val ScreenPadding = 16.dp

/** Vertical gap between routine cards and sections on the Strength Hub screen. */
private val CardSpacing = 12.dp

/** Internal padding inside the highlighted `"Up Next"` routine and completed session cards. */
private val CardPadding = 16.dp

/** Compact internal padding inside secondary hairline routine cards. */
private val CompactCardPadding = 14.dp

/** Vertical spacing between items inside a highlighted routine or session card. */
private val CardInnerSpacing = 10.dp

/** Tighter vertical spacing inside compact secondary hairline routine cards. */
private val CompactCardInnerSpacing = 8.dp

/** Compact vertical gap between header title and subtitle lines. */
private val HeaderTextSpacing = 4.dp

/** Horizontal gap between leading icons, labels, and action buttons. */
private val InlineSpacing = 8.dp

/** Corner radius for movement-focus and continuity pill badges. */
private val BadgeCornerRadius = 16.dp

/** Corner radius for hairline routine and session cards. */
private val HairlineCardCornerRadius = 16.dp

/** Standard hairline border stroke width (`1.dp`) for secondary cards. */
private val HairlineBorderWidth = 1.dp

/** Emphasized hairline border stroke width (`1.5.dp`) for the `"Up Next"` Cobalt routine card. */
private val UpNextBorderWidth = 1.5.dp

/** Horizontal padding inside movement-focus and continuity badge pills. */
private val BadgeHorizontalPadding = 10.dp

/** Vertical padding inside movement-focus and continuity badge pills. */
private val BadgeVerticalPadding = 4.dp

/** Horizontal padding inside the compact `"Coach Review"` button. */
private val ReviewButtonHorizontalPadding = 12.dp

/** Vertical padding inside the compact `"Coach Review"` button. */
private val ReviewButtonVerticalPadding = 6.dp

/** Horizontal padding inside the compact header `"+ New"` button. */
private val HeaderNewButtonHorizontalPadding = 14.dp

/** Vertical padding inside the compact header `"+ New"` button. */
private val HeaderNewButtonVerticalPadding = 6.dp

/** Compact horizontal/vertical gap between action controls and badges. */
private val CompactActionGap = 4.dp

/** Minimum height (`48.dp`) for primary and management action touch targets. */
private val TouchTargetMinHeight = 48.dp

/** Maximum elapsed age (`24h`) during which a completed workout can be reopened directly. */
private const val RECENT_RESUME_WINDOW_MILLIS = 86_400_000L

/** Full layout weight assigned to expanding summary text columns. */
private const val FLEX_TEXT_WEIGHT = 1f

/** First 0-based index among active templates. */
private const val FIRST_TEMPLATE_INDEX = 0

/** Relative reorder offset (`-1` up, `+1` down). */
private const val TEMPLATE_REORDER_STEP = 1

/** Single-line constraint preventing compact button labels from wrapping on `411dp`. */
private const val SINGLE_LINE = 1

/** Maximum movement summary lines rendered on compact secondary routine cards. */
private const val COMPACT_MOVEMENTS_MAX_LINES = 2

/** Single completed-set count threshold used for singular vs. plural grammar. */
private const val SINGLE_SET_COUNT = 1

/** Initial Y scroll offset (`0 px`) recorded before the AI Coach section is laid out. */
private const val INITIAL_COACH_OFFSET_Y = 0

/** Zero shadow elevation (`0.dp`) preserving calm flat hairline card hierarchy. */
private val ZeroCardElevation = 0.dp

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Immutable Phase 1 summary of one personal strength or timed-circuit template from the PRD,
 * retained as a zero-state fallback for 0-argument Previews and legacy UI tests.
 *
 * @property title Canonical template name displayed on the routine card.
 * @property focusBadge Short biomechanical or format tag shown above the title.
 * @property movementsSummary Concise list of exercises and set/timer structure.
 */
internal data class StrengthRoutineSummary(
    val title: String,
    val focusBadge: String,
    val movementsSummary: String,
)

/**
 * Pre-seeded personal strength routines defined in `docs/PRD.md` (§3 Phase 5).
 */
private val DefaultStrengthRoutines: List<StrengthRoutineSummary> = listOf(
    StrengthRoutineSummary(
        title = "Heavy Benchpress Based",
        focusBadge = "Horizontal Push + Hinge",
        movementsSummary = "Bench Press (ramping), RDLs / Single-Leg RDLs, Face Pulls, " +
            "Dips / Single-Arm Pulldowns, Leg Raises.",
    ),
    StrengthRoutineSummary(
        title = "Heavy Squat Based",
        focusBadge = "Quad Squat + Vertical Pull",
        movementsSummary = "Squat (ramping), Assisted Pull-ups, Face Pulls, " +
            "Bulgarian Split Squats, Hollow Body Hold.",
    ),
    StrengthRoutineSummary(
        title = "Heavy Deadlift Based",
        focusBadge = "Posterior Hinge + Overhead Press",
        movementsSummary = "Deadlift / RDLs (ramping), Overhead Press, Seated Cable / DB Rows, " +
            "Dips, Farmer's Carries.",
    ),
    StrengthRoutineSummary(
        title = "Home Full Body (Timed Circuit)",
        focusBadge = "45s / 30s / 90s × 3 + Core",
        movementsSummary = "Pull-up + Negatives, Goblet Squats, Neutral Grip Press, Kickstand RDLs, " +
            "DB Floor Press + 20s / 10s × 2 Core Finisher (Haptics-Only Timers).",
    ),
)

/**
 * Calm hairline Strength & Timed-Circuit Hub surfacing a single `"Up Next"` Cobalt-bordered
 * routine card (without duplicating a separate focus card), compact hairline cards for remaining
 * routines with `⋮` overflow CRUD menus, recent completed sessions, and the Strength AI Coach.
 *
 * @param viewState Unidirectional [StrengthHubViewState] driving templates, active session status, and history.
 * @param callbacks [StrengthLoggerCallbacks] dispatching logger, timer, template, and coach actions.
 * @param coachContent Optional composable slot rendering the unified Strength AI Coach card.
 * @param onResumeActiveWorkout Callback opening the full-screen active workout route when resuming.
 * @param onReopenCompletedWorkout Callback reopening a recently completed session by `sessionId`.
 * @param coachNotesBySessionId Optional saved AI Coach takeaway snippets indexed by strength `sessionId`.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param modifier Optional [Modifier] applied to the scrollable root container.
 */
@Composable
fun StrengthHubScreen(
    viewState: StrengthHubViewState = StrengthHubViewState(),
    callbacks: StrengthLoggerCallbacks = StrengthLoggerCallbacks(),
    coachContent: (@Composable () -> Unit)? = null,
    onResumeActiveWorkout: () -> Unit = {},
    onReopenCompletedWorkout: (String) -> Unit = {},
    coachNotesBySessionId: Map<String, String> = emptyMap(),
    onOpenFeedback: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var coachSectionOffsetY by remember { mutableIntStateOf(INITIAL_COACH_OFFSET_Y) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .imePadding()
            .padding(ScreenPadding)
            .testTag("strength_hub_scroll_column"),
        verticalArrangement = Arrangement.spacedBy(CardSpacing),
    ) {
        StrengthHubHeader(
            onOpenNewTemplate = callbacks.studioCallbacks.onOpenNewTemplate,
            onOpenFeedback = onOpenFeedback,
        )
        StrengthPrimaryContent(
            viewState = viewState,
            callbacks = callbacks,
            onResumeActiveWorkout = onResumeActiveWorkout,
        )
        if (viewState.completedSessions.isNotEmpty()) {
            CompletedStrengthSessionsSection(
                sessions = viewState.completedSessions,
                selectedCoachSessionId = viewState.selectedCoachSessionId,
                hasActiveSession = viewState.activeSession != null,
                coachNotesBySessionId = coachNotesBySessionId,
                onSelectForCoach = { sessionId ->
                    callbacks.onSelectCompletedSessionForCoach(sessionId)
                    if (coachContent != null) {
                        coroutineScope.launch {
                            scrollState.animateScrollTo(coachSectionOffsetY)
                        }
                    }
                },
                onReopenCompletedWorkout = onReopenCompletedWorkout,
            )
        }
        if (coachContent != null) {
            CoachSectionAnchor(
                onOffsetChanged = { offsetY -> coachSectionOffsetY = offsetY },
                coachContent = coachContent,
            )
        }
        StrengthAutoregulationBanner()
    }

    if (viewState.tailorSheet.isOpen && !viewState.tailorSheet.isApplyToActiveSession) {
        TailorWorkoutSheet(
            sheetState = viewState.tailorSheet,
            onDismiss = callbacks.onCloseTailorSheet,
            onSelectLegs = callbacks.onSelectTailorLegs,
            onSelectTime = callbacks.onSelectTailorTime,
            onNudgeWeight = callbacks.onNudgeTailorWeight,
            onConfirmTailored = callbacks.onConfirmTailoredWorkout,
            onStartRawTemplate = callbacks.onStartRawTemplate,
        )
    }
}

/**
 * Clean single-row Strength Hub header pairing the `"Strength"` title with a compact `"+ New"`
 * template studio trigger and optional muted top-right feedback icon.
 *
 * @param onOpenNewTemplate Callback opening `TemplateStudioScreen` for a new routine.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun StrengthHubHeader(
    onOpenNewTemplate: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "Strength",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT).testTag("strength_hub_title"),
        )
        FilledTonalButton(
            onClick = onOpenNewTemplate,
            contentPadding = PaddingValues(
                horizontal = HeaderNewButtonHorizontalPadding,
                vertical = HeaderNewButtonVerticalPadding,
            ),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("open_new_template_studio_button"),
        ) {
            Text(text = "+ New", maxLines = SINGLE_LINE)
        }
        if (onOpenFeedback != null) {
            IconButton(
                onClick = onOpenFeedback,
                modifier = Modifier
                    .defaultMinSize(TouchTargetMinHeight, TouchTargetMinHeight)
                    .testTag("global_feedback_trigger"),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_sf_feedback),
                    contentDescription = "Send feedback or report bug",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Positioning anchor wrapping the optional Strength AI Coach card so tapping `"Coach Review"`
 * can smoothly scroll directly to the coach section.
 *
 * @param onOffsetChanged Callback receiving the vertical pixel offset within the scroll container.
 * @param coachContent Composable slot rendering the unified Strength AI Coach card.
 */
@Composable
private fun CoachSectionAnchor(
    onOffsetChanged: (Int) -> Unit,
    coachContent: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                onOffsetChanged(coords.positionInParent().y.roundToInt())
            }
            .testTag("strength_coach_section_anchor"),
    ) {
        coachContent()
    }
}

/**
 * Renders the optional [ResumeActiveWorkoutCard] above reusable workout templates and the
 * archived routines drawer.
 *
 * @param viewState Current [StrengthHubViewState] snapshot.
 * @param callbacks [StrengthLoggerCallbacks] forwarding logger, studio, tailor, and template actions.
 * @param onResumeActiveWorkout Callback opening the full-screen active workout route.
 */
@Composable
private fun StrengthPrimaryContent(
    viewState: StrengthHubViewState,
    callbacks: StrengthLoggerCallbacks,
    onResumeActiveWorkout: () -> Unit,
) {
    viewState.activeSession?.let { activeSession ->
        ResumeActiveWorkoutCard(
            session = activeSession,
            onResume = onResumeActiveWorkout,
        )
    }
    StrengthTemplatesSection(
        templates = viewState.templates,
        completedSessions = viewState.completedSessions,
        continuityByTemplateId = viewState.continuityByTemplateId,
        callbacks = callbacks,
    )
    if (viewState.archivedTemplates.isNotEmpty()) {
        ArchivedTemplatesSection(
            archivedTemplates = viewState.archivedTemplates,
            onRestoreTemplate = callbacks.studioCallbacks.onRestoreTemplate,
        )
    }
}

/**
 * Selects the next queued [WorkoutTemplate] by advancing one slot past the most recently completed
 * session's template, wrapping around to the first template when none have been logged.
 *
 * @param templates Ordered active [WorkoutTemplate] routines.
 * @param completedSessions Completed workout summaries ordered newest first.
 */
private fun selectNextQueuedTemplate(
    templates: List<WorkoutTemplate>,
    completedSessions: List<CompletedStrengthWorkoutSummary>,
): WorkoutTemplate? {
    if (templates.isEmpty()) return null
    val lastTemplateId = completedSessions.firstOrNull()?.sourceTemplateId ?: return templates.first()
    val lastIndex = templates.indexOfFirst { it.templateId == lastTemplateId }
    if (lastIndex < 0) return templates.first()
    return templates[(lastIndex + TEMPLATE_REORDER_STEP) % templates.size]
}

/**
 * Builds the primary actionable focus sentence shown inside the highlighted `"Up Next"` routine card.
 *
 * When no prior session exists for the routine, strips the generic baseline-load rationale so the
 * focus line falls back to actionable movement/RIR guidance instead of repeating the recap line.
 *
 * @param template Next queued [WorkoutTemplate].
 * @param status Optional [TemplateContinuityStatus] carrying Coach headline and load/RIR plan.
 */
private fun resolveStrengthTopFocusLine(
    template: WorkoutTemplate,
    status: TemplateContinuityStatus?,
): String {
    val headline = status?.coachFocusHeadline
    val summary = status?.lastSummaryLine?.takeIf { it.isNotBlank() }
    val hasPriorSession = !status?.lastWorkoutRecapLine.isNullOrBlank()
    val actionableRationale = extractActionableUpNextRationale(
        rationale = status?.defaultSafePlan?.rationale,
        hasPriorSession = hasPriorSession,
    )
    return when {
        !headline.isNullOrBlank() && summary != null -> "$headline · $summary"
        !headline.isNullOrBlank() -> headline
        actionableRationale != null -> actionableRationale
        template.isTimedCircuit -> "Focus: ${template.focusBadge} — keep steady round pacing."
        else -> "Focus: ${template.focusBadge} — aim for RIR 1–2 on working sets."
    }
}

/**
 * Extracts non-redundant continuity rationale for the `"Up Next"` focus line.
 *
 * @param rationale Raw [TailoredWorkoutPlan.rationale] text, if present.
 * @param hasPriorSession `true` when the routine already displays a prior-session recap line.
 */
private fun extractActionableUpNextRationale(
    rationale: String?,
    hasPriorSession: Boolean,
): String? {
    val trimmed = rationale?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val deduplicated = if (hasPriorSession) {
        trimmed
    } else {
        trimmed.removePrefix(StrengthContinuityEngine.BASELINE_ROUTINE_RATIONALE).trim()
    }
    return deduplicated.takeIf { it.isNotEmpty() }
}

/**
 * High-emphasis hairline card shown at the top of [StrengthHubScreen] when an active workout has
 * been minimized, offering a 1-tap `"Resume Workout"` shortcut back into the full-screen logger.
 *
 * @param session Currently active [ActiveWorkoutSession] running in the background.
 * @param onResume Callback navigating back to the full-screen active workout route.
 */
@Composable
private fun ResumeActiveWorkoutCard(
    session: ActiveWorkoutSession,
    onResume: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    val totalSets = session.exerciseGroups.sumOf { group -> group.sets.size }
    val completedSets = session.exerciseGroups.sumOf { group ->
        group.sets.count { set -> set.isCompleted }
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("resume_active_workout_card"),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(UpNextBorderWidth, semantics.zoneAccent),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Column(modifier = Modifier.padding(CardPadding), verticalArrangement = Arrangement.spacedBy(CardInnerSpacing)) {
            RoutineFocusBadge(focusBadge = "Workout in Progress")
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$completedSets of $totalSets sets logged",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onResume,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("resume_active_workout_button"),
            ) {
                Text(text = "Resume Workout")
            }
        }
    }
}

/**
 * Renders the highlighted `"Up Next"` [WorkoutTemplate] card with Cobalt hairline framing first,
 * followed by compact hairline cards for remaining routines (or [DefaultStrengthRoutines] fallback).
 *
 * @param templates Master [WorkoutTemplate] list loaded from persistence in rotation order.
 * @param completedSessions Completed workout summaries ordered newest first.
 * @param continuityByTemplateId Pre-computed [TemplateContinuityStatus] map keyed by `templateId`.
 * @param callbacks [StrengthLoggerCallbacks] handling launch, safe-default, tailor, and studio actions.
 */
@Composable
private fun StrengthTemplatesSection(
    templates: List<WorkoutTemplate>,
    completedSessions: List<CompletedStrengthWorkoutSummary>,
    continuityByTemplateId: Map<String, TemplateContinuityStatus>,
    callbacks: StrengthLoggerCallbacks,
) {
    if (templates.isEmpty()) {
        DefaultStrengthRoutines.forEachIndexed { index, routine ->
            StrengthRoutineCard(
                routine = routine,
                isUpNext = index == FIRST_TEMPLATE_INDEX,
            )
        }
        return
    }
    val nextTemplate = selectNextQueuedTemplate(
        templates = templates,
        completedSessions = completedSessions,
    )
    val orderedTemplates = if (nextTemplate != null) {
        listOf(nextTemplate) + templates.filter { it.templateId != nextTemplate.templateId }
    } else {
        templates
    }
    val lastTemplateIndex = templates.lastIndex
    orderedTemplates.forEach { template ->
        val masterIndex = templates.indexOfFirst { it.templateId == template.templateId }
            .coerceAtLeast(FIRST_TEMPLATE_INDEX)
        val isUpNext = template.templateId == nextTemplate?.templateId
        WorkoutTemplateCard(
            template = template,
            continuityStatus = continuityByTemplateId[template.templateId],
            isUpNext = isUpNext,
            templateIndex = masterIndex,
            lastTemplateIndex = lastTemplateIndex,
            callbacks = callbacks,
        )
    }
}

/**
 * Hairline routine card presenting a persisted [WorkoutTemplate] with `"Up Next"` Cobalt highlight
 * when queued next, a top-right `⋮` overflow menu housing `↑`, `↓`, `Edit`, `Copy`, `Archive`,
 * and primary `"Start Workout"` / `"✨ Customize"` actions.
 *
 * @param template Master [WorkoutTemplate] blueprint to render.
 * @param continuityStatus Optional [TemplateContinuityStatus] evaluating layoff tier and last session.
 * @param isUpNext `true` when this routine is next in the athlete's rotation and highlighted with Cobalt framing.
 * @param templateIndex 0-based order of [template] in the master active templates list.
 * @param lastTemplateIndex Last 0-based index in the master active templates list.
 * @param callbacks [StrengthLoggerCallbacks] dispatching start, tailor, and studio actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutTemplateCard(
    template: WorkoutTemplate,
    continuityStatus: TemplateContinuityStatus?,
    isUpNext: Boolean,
    templateIndex: Int,
    lastTemplateIndex: Int,
    callbacks: StrengthLoggerCallbacks,
) {
    val semantic = FitThemeTokens.semanticColors
    val borderStroke = if (isUpNext) {
        BorderStroke(UpNextBorderWidth, semantic.coachAccent)
    } else {
        BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant)
    }
    val innerPadding = if (isUpNext) CardPadding else CompactCardPadding
    val innerSpacing = if (isUpNext) CardInnerSpacing else CompactCardInnerSpacing

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("template_card_${template.templateId}"),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Column(
            modifier = Modifier.padding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(innerSpacing),
        ) {
            TemplateCardTopBadgeAndMenuRow(
                template = template,
                continuityStatus = continuityStatus,
                isUpNext = isUpNext,
                templateIndex = templateIndex,
                lastTemplateIndex = lastTemplateIndex,
                studioCallbacks = callbacks.studioCallbacks,
            )
            if (isUpNext) {
                RoutineTitleRow(title = template.title)
                UpNextRecapAndFocusBlock(
                    template = template,
                    continuityStatus = continuityStatus,
                )
            } else {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val summaryLine = continuityStatus?.lastSummaryLine?.trim()
                if (!summaryLine.isNullOrEmpty() && !summaryLine.equals(template.focusBadge.trim(), ignoreCase = true)) {
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = formatTemplateMovementsSummary(template),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isUpNext) Int.MAX_VALUE else COMPACT_MOVEMENTS_MAX_LINES,
                overflow = if (isUpNext) TextOverflow.Clip else TextOverflow.Ellipsis,
            )
            TemplatePrimaryActionRow(
                templateId = template.templateId,
                isUpNext = isUpNext,
                continuityStatus = continuityStatus,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Top header strip inside [WorkoutTemplateCard] pairing wrapped semantic badges (`"Up Next"`,
 * movement focus, optional Coach cue / layoff badge) with the top-right `⋮` overflow menu.
 *
 * @param template Target [WorkoutTemplate] supplying title/focus tags and ID.
 * @param continuityStatus Optional [TemplateContinuityStatus] driving continuity badges.
 * @param isUpNext `true` when this routine is highlighted as `"Up Next"`.
 * @param templateIndex 0-based order of [template] in the master templates list.
 * @param lastTemplateIndex Last 0-based index in the master templates list.
 * @param studioCallbacks [TemplateStudioCallbacks] dispatching reorder, edit, copy, and archive actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateCardTopBadgeAndMenuRow(
    template: WorkoutTemplate,
    continuityStatus: TemplateContinuityStatus?,
    isUpNext: Boolean,
    templateIndex: Int,
    lastTemplateIndex: Int,
    studioCallbacks: TemplateStudioCallbacks,
) {
    val hasCoachCue = !continuityStatus?.coachFocusHeadline.isNullOrBlank()
    val showContinuityBadge = continuityStatus != null &&
        (continuityStatus.layoffTier != LayoffTier.NORMAL_1_10D || continuityStatus.daysSinceSameTemplate != null)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        FlowRow(
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            verticalArrangement = Arrangement.spacedBy(CompactActionGap),
        ) {
            if (isUpNext) {
                UpNextPillBadge()
            }
            RoutineFocusBadge(focusBadge = template.focusBadge)
            if (isUpNext && hasCoachCue) {
                CoachCuePillBadge()
            } else if (showContinuityBadge) {
                ContinuityStatusBadge(status = checkNotNull(continuityStatus))
            }
        }
        TemplateOverflowMenuButton(
            templateId = template.templateId,
            templateIndex = templateIndex,
            lastTemplateIndex = lastTemplateIndex,
            studioCallbacks = studioCallbacks,
        )
    }
}

/**
 * Cobalt `"Up Next"` pill badge identifying the next queued strength routine in rotation.
 */
@Composable
private fun UpNextPillBadge() {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        modifier = Modifier.testTag("strength_up_next_badge"),
    ) {
        Text(
            text = "Up Next",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = SINGLE_LINE,
            modifier = Modifier.padding(horizontal = BadgeHorizontalPadding, vertical = BadgeVerticalPadding),
        )
    }
}

/**
 * Cobalt `"Coach cue ✨"` pill badge displayed on the `"Up Next"` routine when an accepted
 * Coach focus cue is active for this template.
 */
@Composable
private fun CoachCuePillBadge() {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
    ) {
        Text(
            text = "Coach cue ✨",
            style = MaterialTheme.typography.labelMedium,
            maxLines = SINGLE_LINE,
            modifier = Modifier.padding(horizontal = BadgeHorizontalPadding, vertical = BadgeVerticalPadding),
        )
    }
}

/**
 * Last-session recap and actionable Coach/continuity focus lines rendered directly inside the
 * highlighted `"Up Next"` routine card.
 *
 * @param template Next queued [WorkoutTemplate].
 * @param continuityStatus Optional [TemplateContinuityStatus] carrying prior recap and Coach cues.
 */
@Composable
private fun UpNextRecapAndFocusBlock(
    template: WorkoutTemplate,
    continuityStatus: TemplateContinuityStatus?,
) {
    val semantic = FitThemeTokens.semanticColors
    val hasCoachCue = !continuityStatus?.coachFocusHeadline.isNullOrBlank()
    Column(verticalArrangement = Arrangement.spacedBy(HeaderTextSpacing)) {
        Text(
            text = continuityStatus?.lastWorkoutRecapLine
                ?: "No prior session for this routine yet — baseline loads ready.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("strength_top_last_recap_line"),
        )
        Text(
            text = resolveStrengthTopFocusLine(template = template, status = continuityStatus),
            style = MaterialTheme.typography.bodySmall,
            color = if (hasCoachCue) semantic.coachAccent else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("strength_top_focus_instruction"),
        )
    }
}

/**
 * Top-right `48.dp` `⋮` overflow icon button and [DropdownMenu] tucking `Move Up`, `Move Down`,
 * `Edit`, `Copy`, and `Archive` actions cleanly off the routine card surface.
 *
 * @param templateId Identifier of the parent [WorkoutTemplate].
 * @param templateIndex 0-based index of the template in the master active list.
 * @param lastTemplateIndex Last 0-based index in the master active list.
 * @param studioCallbacks [TemplateStudioCallbacks] dispatching template mutations.
 */
@Composable
private fun TemplateOverflowMenuButton(
    templateId: String,
    templateIndex: Int,
    lastTemplateIndex: Int,
    studioCallbacks: TemplateStudioCallbacks,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier
                .defaultMinSize(TouchTargetMinHeight, TouchTargetMinHeight)
                .testTag("template_menu_$templateId"),
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Routine options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(text = "↑ Move Up") },
                enabled = templateIndex > FIRST_TEMPLATE_INDEX,
                onClick = {
                    menuExpanded = false
                    studioCallbacks.onMoveTemplate(templateId, -TEMPLATE_REORDER_STEP)
                },
                modifier = Modifier.testTag("move_template_up_$templateId"),
            )
            DropdownMenuItem(
                text = { Text(text = "↓ Move Down") },
                enabled = templateIndex < lastTemplateIndex,
                onClick = {
                    menuExpanded = false
                    studioCallbacks.onMoveTemplate(templateId, TEMPLATE_REORDER_STEP)
                },
                modifier = Modifier.testTag("move_template_down_$templateId"),
            )
            DropdownMenuItem(
                text = { Text(text = "Edit") },
                onClick = {
                    menuExpanded = false
                    studioCallbacks.onOpenEditTemplate(templateId)
                },
                modifier = Modifier.testTag("edit_template_$templateId"),
            )
            DropdownMenuItem(
                text = { Text(text = "Copy") },
                onClick = {
                    menuExpanded = false
                    studioCallbacks.onDuplicateTemplate(templateId)
                },
                modifier = Modifier.testTag("duplicate_template_$templateId"),
            )
            DropdownMenuItem(
                text = { Text(text = "Archive") },
                onClick = {
                    menuExpanded = false
                    studioCallbacks.onArchiveTemplate(templateId)
                },
                modifier = Modifier.testTag("archive_template_$templateId"),
            )
        }
    }
}

/**
 * Semantic continuity badge indicating layoff tier (`Re-entry`, `Ramp-back`) or recent
 * same-template cadence.
 *
 * @param status [TemplateContinuityStatus] evaluated for this template.
 */
@Composable
private fun ContinuityStatusBadge(status: TemplateContinuityStatus) {
    val semantics = FitThemeTokens.semanticColors
    val (containerColor, contentColor) = when {
        status.layoffTier != LayoffTier.NORMAL_1_10D -> semantics.cautionContainer to semantics.onCautionContainer
        status.daysSinceSameTemplate != null -> semantics.zoneContainer to semantics.onZoneContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = status.badgeLabel,
            style = MaterialTheme.typography.labelMedium,
            maxLines = SINGLE_LINE,
            modifier = Modifier.padding(horizontal = BadgeHorizontalPadding, vertical = BadgeVerticalPadding),
        )
    }
}

/**
 * Primary launch row pairing `"Start Workout"` / `"Start Re-Entry"` / `"Start Ramp-Back"` with
 * `"✨ Customize"` and an optional `"Use last loads"` action on layoff tiers.
 *
 * @param templateId Target [WorkoutTemplate] identifier.
 * @param isUpNext `true` when this card is the primary `"Up Next"` routine receiving solid primary fill.
 * @param continuityStatus Optional [TemplateContinuityStatus] determining layoff-aware primary CTA.
 * @param callbacks [StrengthLoggerCallbacks] dispatching start, safe-default, and tailor sheet actions.
 */
@Composable
private fun TemplatePrimaryActionRow(
    templateId: String,
    isUpNext: Boolean,
    continuityStatus: TemplateContinuityStatus?,
    callbacks: StrengthLoggerCallbacks,
) {
    val tier = continuityStatus?.layoffTier ?: LayoffTier.NORMAL_1_10D
    val primaryLabel = when (tier) {
        LayoffTier.NORMAL_1_10D -> "Start Workout"
        LayoffTier.RE_ENTRY_11_20D -> "Start Re-Entry"
        LayoffTier.RAMP_BACK_21D_PLUS -> "Start Ramp-Back"
    }
    val onPrimaryClick = {
        if (tier == LayoffTier.NORMAL_1_10D) {
            callbacks.onStartTemplate(templateId)
        } else {
            callbacks.onStartSafeDefaultTemplate(templateId)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(CompactActionGap)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isUpNext || tier != LayoffTier.NORMAL_1_10D) {
                Button(
                    onClick = onPrimaryClick,
                    modifier = Modifier
                        .weight(FLEX_TEXT_WEIGHT)
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("start_template_$templateId"),
                ) {
                    Text(text = primaryLabel, maxLines = SINGLE_LINE)
                }
            } else {
                FilledTonalButton(
                    onClick = onPrimaryClick,
                    modifier = Modifier
                        .weight(FLEX_TEXT_WEIGHT)
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("start_template_$templateId"),
                ) {
                    Text(text = primaryLabel, maxLines = SINGLE_LINE)
                }
            }
            OutlinedButton(
                onClick = { callbacks.onOpenTailorSheet(templateId, false) },
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("customize_template_$templateId"),
            ) {
                Text(text = "✨ Customize", maxLines = SINGLE_LINE)
            }
        }
        if (continuityStatus != null && tier != LayoffTier.NORMAL_1_10D) {
            TextButton(
                onClick = { callbacks.onStartRawTemplate(templateId) },
                modifier = Modifier
                    .align(Alignment.End)
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("use_last_loads_$templateId"),
            ) {
                Text(text = "Use last loads", style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
            }
        }
    }
}

/**
 * Archived templates drawer rendered beneath active templates with 1-tap `"Restore"` buttons.
 *
 * @param archivedTemplates List of archived [WorkoutTemplate] entries.
 * @param onRestoreTemplate Callback invoked with `templateId` to restore a routine.
 */
@Composable
private fun ArchivedTemplatesSection(
    archivedTemplates: List<WorkoutTemplate>,
    onRestoreTemplate: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("archived_templates_section"),
        verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
    ) {
        Text(
            text = "Archived Routines",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        archivedTemplates.forEach { template ->
            ArchivedTemplateCard(template = template, onRestore = { onRestoreTemplate(template.templateId) })
        }
    }
}

/**
 * Compact hairline card displaying an archived [WorkoutTemplate] paired with a `"Restore"` action.
 *
 * @param template Archived [WorkoutTemplate] snapshot.
 * @param onRestore Callback invoked when `"Restore"` is tapped.
 */
@Composable
private fun ArchivedTemplateCard(
    template: WorkoutTemplate,
    onRestore: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(CompactCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Column(modifier = Modifier.weight(FLEX_TEXT_WEIGHT), verticalArrangement = Arrangement.spacedBy(HeaderTextSpacing)) {
                Text(text = template.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(text = template.focusBadge, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(
                onClick = onRestore,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("restore_template_${template.templateId}"),
            ) {
                Text(text = "Restore")
            }
        }
    }
}

/**
 * Formats a concise human-readable movement list from [template]'s ordered exercise slots.
 *
 * @param template [WorkoutTemplate] whose slots are summarized.
 */
private fun formatTemplateMovementsSummary(template: WorkoutTemplate): String =
    template.slots.joinToString(separator = ", ") { slot ->
        val unitSuffix = if (slot.isTimed) "s" else ""
        "${slot.exerciseName} (${slot.targetSets}×${slot.targetRepsOrSeconds}$unitSuffix)"
    }

/**
 * Leading dumbbell icon paired with a strength routine or template [title].
 *
 * @param title Display name of the routine or template.
 */
@Composable
private fun RoutineTitleRow(title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_dumbbell_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Section listing recent finished strength workouts with set counts, tonnage (`lb`), duration,
 * and 1-tap `"Coach Review"` selection.
 *
 * @param sessions Ordered list of [CompletedStrengthWorkoutSummary] entries.
 * @param selectedCoachSessionId Optional `sessionId` currently focused in the Strength AI Coach.
 * @param hasActiveSession `true` when another workout session is currently active (hides `"Resume Workout"`).
 * @param coachNotesBySessionId Saved AI Coach takeaway snippets indexed by strength `sessionId`.
 * @param onSelectForCoach Callback invoked with `sessionId` when `"Coach Review"` is pressed.
 * @param onReopenCompletedWorkout Callback invoked with `sessionId` when `"Resume Workout"` is pressed.
 */
@Composable
private fun CompletedStrengthSessionsSection(
    sessions: List<CompletedStrengthWorkoutSummary>,
    selectedCoachSessionId: String?,
    hasActiveSession: Boolean,
    coachNotesBySessionId: Map<String, String>,
    onSelectForCoach: (String) -> Unit,
    onReopenCompletedWorkout: (String) -> Unit,
) {
    val nowEpochMillis = System.currentTimeMillis()
    Column(
        modifier = Modifier.fillMaxWidth().testTag("completed_strength_sessions_section"),
        verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
    ) {
        Text(
            text = "Recent Logged Strength Sessions",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        sessions.forEach { summary ->
            CompletedStrengthSessionCard(
                summary = summary,
                isSelectedForCoach = summary.sessionId == selectedCoachSessionId,
                canResume = isRecentSessionEligibleForResume(summary, hasActiveSession, nowEpochMillis),
                coachNoteSnippet = coachNotesBySessionId[summary.sessionId],
                onSelectForCoach = onSelectForCoach,
                onReopenCompletedWorkout = onReopenCompletedWorkout,
            )
        }
    }
}

/**
 * Returns `true` when [summary] was completed within [RECENT_RESUME_WINDOW_MILLIS] and no
 * other active workout blocks resuming it.
 *
 * @param summary Completed workout summary candidate.
 * @param hasActiveSession Whether an `ACTIVE` workout already exists.
 * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
 */
private fun isRecentSessionEligibleForResume(
    summary: CompletedStrengthWorkoutSummary,
    hasActiveSession: Boolean,
    nowEpochMillis: Long,
): Boolean = !hasActiveSession && summary.completedAtEpochMillis >= nowEpochMillis - RECENT_RESUME_WINDOW_MILLIS

/**
 * Hairline summary card for a single [CompletedStrengthWorkoutSummary] displaying sets, volume,
 * duration, optional notes, `"Coach Review"`, and a `"Resume Workout"` action for recent lifts.
 *
 * @param summary Completed workout snapshot to render.
 * @param isSelectedForCoach `true` when this workout is currently active in the AI Coach card.
 * @param canResume `true` when this recent workout can be reopened as `ACTIVE`.
 * @param coachNoteSnippet Optional saved Gemini Coach takeaway snippet for this workout.
 * @param onSelectForCoach Callback invoked with `summary.sessionId` when `"Coach Review"` is clicked.
 * @param onReopenCompletedWorkout Callback invoked with `summary.sessionId` when `"Resume Workout"` is clicked.
 */
@Composable
private fun CompletedStrengthSessionCard(
    summary: CompletedStrengthWorkoutSummary,
    isSelectedForCoach: Boolean,
    canResume: Boolean,
    coachNoteSnippet: String? = null,
    onSelectForCoach: (String) -> Unit,
    onReopenCompletedWorkout: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("completed_session_${summary.sessionId}"),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Column(modifier = Modifier.padding(CardPadding), verticalArrangement = Arrangement.spacedBy(HeaderTextSpacing)) {
            CompletedSessionMainRow(
                summary = summary,
                isSelectedForCoach = isSelectedForCoach,
                onSelectForCoach = onSelectForCoach,
            )
            if (summary.notes.isNotBlank()) {
                Text(
                    text = summary.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!coachNoteSnippet.isNullOrBlank()) {
                StrengthCoachSnippetBanner(
                    sessionId = summary.sessionId,
                    snippet = coachNoteSnippet,
                )
            }
            if (canResume) {
                ResumeCompletedWorkoutButton(
                    sessionId = summary.sessionId,
                    onReopen = onReopenCompletedWorkout,
                )
            }
        }
    }
}

/**
 * Compact Cobalt-tinted hairline banner surfacing the saved AI Coach takeaway beneath a completed
 * strength card.
 *
 * @param sessionId Completed strength session ID used for deterministic test tagging.
 * @param snippet Saved Coach headline or takeaway line.
 */
@Composable
private fun StrengthCoachSnippetBanner(
    sessionId: String,
    snippet: String,
) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("strength_coach_note_$sessionId"),
    ) {
        Text(
            text = "✨ Coach: $snippet",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = BadgeHorizontalPadding,
                vertical = ReviewButtonVerticalPadding,
            ),
        )
    }
}

/**
 * Full-width `>= 48.dp` button reopening a recently finished session into the live logger.
 *
 * @param sessionId Unique completed workout session identifier.
 * @param onReopen Callback invoked with [sessionId] when clicked.
 */
@Composable
private fun ResumeCompletedWorkoutButton(
    sessionId: String,
    onReopen: (String) -> Unit,
) {
    FilledTonalButton(
        onClick = { onReopen(sessionId) },
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("resume_completed_session_$sessionId"),
    ) {
        Text(text = "Resume Workout", style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Horizontal row inside [CompletedStrengthSessionCard] pairing metrics with `"Coach Review"`.
 *
 * @param summary Completed workout metrics source.
 * @param isSelectedForCoach Whether this session is currently selected for coaching.
 * @param onSelectForCoach Callback invoked with `summary.sessionId` to focus AI Coach analysis.
 */
@Composable
private fun CompletedSessionMainRow(
    summary: CompletedStrengthWorkoutSummary,
    isSelectedForCoach: Boolean,
    onSelectForCoach: (String) -> Unit,
) {
    val setWord = if (summary.completedSetCount == SINGLE_SET_COUNT) "set" else "sets"
    val metricsLabel = "${summary.completedSetCount} $setWord • ${summary.totalVolumeLbs.roundToInt()} lb • " +
        RunFormatters.formatDuration(summary.durationSeconds)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Column(modifier = Modifier.weight(FLEX_TEXT_WEIGHT), verticalArrangement = Arrangement.spacedBy(HeaderTextSpacing)) {
            Text(text = summary.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = metricsLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isSelectedForCoach) {
                Text(text = "Active in AI Coach ✓", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        CoachReviewButton(sessionId = summary.sessionId, isSelected = isSelectedForCoach, onSelect = onSelectForCoach)
    }
}

/**
 * Compact `"Coach Review"` button rendered on each completed strength session card.
 *
 * @param sessionId Unique completed workout session ID.
 * @param isSelected Whether this session is currently selected in the AI Coach.
 * @param onSelect Callback invoked with [sessionId] when clicked.
 */
@Composable
private fun CoachReviewButton(
    sessionId: String,
    isSelected: Boolean,
    onSelect: (String) -> Unit,
) {
    val buttonPadding = PaddingValues(horizontal = ReviewButtonHorizontalPadding, vertical = ReviewButtonVerticalPadding)
    if (isSelected) {
        Button(
            onClick = { onSelect(sessionId) },
            contentPadding = buttonPadding,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_select_$sessionId"),
        ) { Text(text = "Coach Review", style = MaterialTheme.typography.labelMedium) }
    } else {
        OutlinedButton(
            onClick = { onSelect(sessionId) },
            contentPadding = buttonPadding,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("coach_select_$sessionId"),
        ) { Text(text = "Coach Review", style = MaterialTheme.typography.labelMedium) }
    }
}

/**
 * Hairline card presenting a static fallback [StrengthRoutineSummary] when no saved templates are supplied.
 *
 * @param routine Routine metadata and movement summary to render.
 * @param isUpNext `true` when this fallback routine is highlighted as `"Up Next"`.
 */
@Composable
private fun StrengthRoutineCard(
    routine: StrengthRoutineSummary,
    isUpNext: Boolean = false,
) {
    val semantic = FitThemeTokens.semanticColors
    val borderStroke = if (isUpNext) {
        BorderStroke(UpNextBorderWidth, semantic.coachAccent)
    } else {
        BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Column(
            modifier = Modifier.padding(if (isUpNext) CardPadding else CompactCardPadding),
            verticalArrangement = Arrangement.spacedBy(if (isUpNext) CardInnerSpacing else CompactCardInnerSpacing),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(InlineSpacing)) {
                if (isUpNext) {
                    UpNextPillBadge()
                }
                RoutineFocusBadge(focusBadge = routine.focusBadge)
            }
            RoutineTitleRow(title = routine.title)
            Text(
                text = routine.movementsSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Compact pill badge displaying the biomechanical movement focus for a strength template.
 *
 * @param focusBadge Short movement focus text.
 */
@Composable
private fun RoutineFocusBadge(focusBadge: String) {
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = focusBadge,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = BadgeHorizontalPadding,
                vertical = BadgeVerticalPadding,
            ),
        )
    }
}

/**
 * Informational hairline footer summarizing RIR autoregulation, movement swaps, Health Connect
 * writes, and the Zero Audio Focus guarantee.
 */
@Composable
private fun StrengthAutoregulationBanner() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
    ) {
        Row(
            modifier = Modifier.padding(CompactCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Live session cloning, RIR 0–4 autoregulation, movement swaps, and Health Connect " +
                    "writes — strictly zero audio focus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Light-mode Pixel phone Compose Preview for [StrengthHubScreen].
 */
@Preview(
    name = "Strength Hub - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun StrengthHubScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            StrengthHubScreen(onOpenFeedback = {})
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [StrengthHubScreen].
 */
@Preview(
    name = "Strength Hub - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun StrengthHubScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            StrengthHubScreen(onOpenFeedback = {})
        }
    }
}
