package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.coach.ExerciseCoachNote
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.LiveHeartRateStatus
import com.ravi.fit.domain.strength.LiveStrengthHeartRateState
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Outer padding inside the scrollable body of [ActiveStrengthScreen]. */
private val ScreenPadding = 16.dp

/** Horizontal padding inside the sticky top header bar. */
private val TopBarHorizontalPadding = 4.dp

/** Vertical padding inside the sticky top header bar. */
private val TopBarVerticalPadding = 8.dp

/** Flat elevation (`0.dp`) preserving crisp hairline separation under the sticky top bar. */
private val TopBarElevation = 0.dp

/** Horizontal gap between top bar controls and titles. */
private val TopBarGap = 4.dp

/** Corner radius for the elapsed workout duration badge. */
private val ElapsedBadgeCornerRadius = 10.dp

/** Horizontal padding inside the elapsed workout duration badge. */
private val ElapsedBadgeHorizontalPadding = 8.dp

/** Vertical padding inside the elapsed workout duration badge. */
private val ElapsedBadgeVerticalPadding = 2.dp

/** Vertical padding around the sticky pinned rest timer bar. */
private val StickyTimerVerticalPadding = 8.dp

/** Minimum touch height and width (`48.dp`) for sticky top bar actions. */
private val TouchTargetMinSize = 48.dp

/** Horizontal padding inside the compact `"✨"` Tailor sticky bar button. */
private val TailorButtonHorizontalPadding = 10.dp

/** Vertical padding inside the compact `"✨"` Tailor sticky bar button. */
private val TailorButtonVerticalPadding = 4.dp

/** Horizontal padding inside the sticky `"Finish"` button to preserve title room on narrow screens. */
private val FinishButtonHorizontalPadding = 12.dp

/** Vertical padding inside the sticky `"Finish"` button. */
private val FinishButtonVerticalPadding = 4.dp

/** Corner radius for the collapsed `"🎯 ..."` focus pill in the sticky top bar. */
private val FocusPillCornerRadius = 10.dp

/** Horizontal separation between `"✨"` Tailor, `"Finish"`, and `"⋮"` to prevent mis-taps. */
private val TopBarActionSpacing = 6.dp

/** Vertical gap between action row and full-width title/badge block in expanded top bar mode. */
private val TopBarExpandedRowSpacing = 4.dp

/** Vertical spacing between explanatory copy and buttons inside [FinishTemplateChoiceDialog]. */
private val FinishDialogSpacing = 12.dp

private const val FULL_WEIGHT = 1f
private const val SINGLE_LINE = 1
private const val TITLE_MAX_LINES = 2
private const val LARGE_FONT_SCALE_THRESHOLD = 1.15f
private const val MILLIS_PER_SECOND = 1_000L
private const val ZERO_SECONDS = 0L
private const val TICK_DELAY_MILLIS = 1_000L
private const val PREVIEW_WIDTH_DP = 411
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Dedicated full-screen active workout route hiding bottom navigation so athletes get maximum
 * gym-floor visibility, a sleek sticky minimize/elapsed/live-HR/tailor/finish/overflow top bar,
 * mid-workout `"✨ Tailor"` sheet, and a sticky pinned rest timer bar that stays visible while scrolling.
 *
 * @param session Live mutable [ActiveWorkoutSession] being logged.
 * @param viewState Parent [StrengthHubViewState] supplying rest timer, circuit player, library, and finish prompt.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set, timer, circuit, tailor, and finish actions.
 * @param onBack Callback minimizing the workout back to the Strength Hub without discarding it.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds for elapsed time display.
 * @param gymExperienceMode Active [GymExperienceMode] controlling `⇄ Swap` breadth.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param exerciseCoachNotesByExerciseId Historical [ExerciseCoachNote] entries keyed by normalized `exerciseId`.
 * @param modifier Optional [Modifier] applied to the full-screen root container.
 */
@Composable
fun ActiveStrengthScreen(
    session: ActiveWorkoutSession,
    viewState: StrengthHubViewState,
    callbacks: StrengthLoggerCallbacks,
    onBack: () -> Unit,
    clockMillis: () -> Long = System::currentTimeMillis,
    gymExperienceMode: GymExperienceMode = GymExperienceMode.BEGINNER,
    onOpenFeedback: (() -> Unit)? = null,
    exerciseCoachNotesByExerciseId: Map<String, List<ExerciseCoachNote>> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val elapsedSeconds = rememberElapsedWorkoutSeconds(
        startedAtEpochMillis = session.startedAtEpochMillis,
        clockMillis = clockMillis,
    )
    val anySetCompleted = session.exerciseGroups.any { group ->
        group.sets.any { set -> set.isCompleted }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag("active_workout_screen"),
    ) {
        ActiveWorkoutStickyTopBar(
            title = session.title,
            elapsedSeconds = elapsedSeconds,
            liveHeartRate = viewState.liveHeartRate,
            focusBadge = session.sessionFocusBadge,
            showCollapsedFocusBadge = anySetCompleted,
            finishButtonEnabled = !viewState.showFinishTemplatePrompt,
            onBack = onBack,
            onOpenFeedback = onOpenFeedback,
            onOpenTailor = { callbacks.onOpenTailorSheet(session.sourceTemplateId, true) },
            onFinish = callbacks.onRequestFinish,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (viewState.restTimer.isRunning) {
            ActiveRestTimerBanner(
                restTimer = viewState.restTimer,
                onAddTimerSeconds = callbacks.onAddTimerSeconds,
                onSkipTimer = callbacks.onSkipTimer,
                modifier = Modifier.padding(horizontal = ScreenPadding, vertical = StickyTimerVerticalPadding),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        Box(
            modifier = Modifier
                .weight(FULL_WEIGHT)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(ScreenPadding),
            ) {
                ActiveStrengthWorkoutCard(
                    session = session,
                    restTimer = viewState.restTimer,
                    availableExercises = viewState.exercises,
                    showFinishTemplatePrompt = viewState.showFinishTemplatePrompt,
                    callbacks = callbacks,
                    circuitPlayer = viewState.circuitPlayer,
                    showInlineRestBanner = false,
                    gymExperienceMode = gymExperienceMode,
                    exerciseCoachNotesByExerciseId = exerciseCoachNotesByExerciseId,
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(ScreenPadding),
            )
        }
    }

    if (viewState.tailorSheet.isOpen && viewState.tailorSheet.isApplyToActiveSession) {
        TailorWorkoutSheet(
            sheetState = viewState.tailorSheet,
            onDismiss = callbacks.onCloseTailorSheet,
            onSelectLegs = callbacks.onSelectTailorLegs,
            onSelectTime = callbacks.onSelectTailorTime,
            onNudgeWeight = callbacks.onNudgeTailorWeight,
            onConfirmTailored = {
                callbacks.onConfirmTailoredWorkout()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Updated remaining sets")
                }
            },
            onStartRawTemplate = callbacks.onStartRawTemplate,
        )
    }

    if (viewState.showFinishTemplatePrompt) {
        FinishTemplateChoiceDialog(callbacks = callbacks)
    }
}

/**
 * Compact `48.dp` top-bar icon button opening the global in-app Feedback & Bug Reporter sheet
 * on full-screen routes such as `TemplateStudioScreen` without consuming scrolling space.
 *
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param modifier Optional [Modifier] applied to the icon button.
 */
@Composable
internal fun TopBarFeedbackIconButton(
    onOpenFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onOpenFeedback,
        modifier = modifier
            .defaultMinSize(TouchTargetMinSize, TouchTargetMinSize)
            .testTag("global_feedback_trigger"),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_sf_feedback),
            contentDescription = "Send feedback or report bug",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Modal confirmation dialog hosted at the screen level when structural mid-workout changes exist,
 * ensuring tapping sticky or bottom `"Finish"` always presents clear completion choices regardless
 * of scroll offset.
 *
 * @param callbacks [StrengthLoggerCallbacks] dispatching Keep Original, Update Template, or Keep Lifting.
 */
@Composable
private fun FinishTemplateChoiceDialog(
    callbacks: StrengthLoggerCallbacks,
) {
    AlertDialog(
        onDismissRequest = callbacks.onDismissFinishPrompt,
        title = { Text(text = "Finish Workout?") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FinishDialogSpacing),
            ) {
                Text(
                    text = "You adapted exercises or sets during this workout. Save changes to your master template?",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = callbacks.onConfirmFinishKeepTemplate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinSize)
                        .testTag("finish_keep_template_button"),
                ) {
                    Text(text = "Finish & Keep Original Template")
                }
                OutlinedButton(
                    onClick = callbacks.onConfirmFinishUpdateTemplate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinSize)
                        .testTag("finish_update_template_button"),
                ) {
                    Text(text = "Finish & Update Template")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = callbacks.onDismissFinishPrompt,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinSize)
                    .testTag("finish_dismiss_prompt_button"),
            ) {
                Text(text = "Keep Lifting")
            }
        },
        modifier = Modifier.testTag("finish_template_choice_prompt"),
    )
}

/**
 * Sleek sticky top bar outside the scroll container showing a minimize/back button, workout title,
 * live `mm:ss` elapsed badge, optional live watch HR pill, optional collapsed `🎯` focus pill,
 * `"✨"` Tailor, `"Finish"`, and a `⋮` overflow menu holding Feedback so `global_feedback_trigger`
 * remains reachable without crowding the bar. Adapts to a two-row layout when `fontScale > 1.15f`
 * or when both Live HR and the collapsed focus pill are shown simultaneously.
 *
 * @param title Active workout title.
 * @param elapsedSeconds Live elapsed duration in whole seconds.
 * @param liveHeartRate Strength-only [LiveStrengthHeartRateState] streamed from the Pixel Watch companion.
 * @param focusBadge Optional focus badge text displayed once a set is completed.
 * @param showCollapsedFocusBadge `true` once Set 1 is completed and the inline focus card collapses.
 * @param finishButtonEnabled Whether the sticky `"Finish"` button accepts taps (disabled while modal is open).
 * @param onBack Callback popping back to the Strength Hub while keeping the workout active.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param onOpenTailor Callback opening [TailorWorkoutSheet] to adjust remaining uncompleted sets.
 * @param onFinish Callback initiating workout completion.
 */
@Composable
private fun ActiveWorkoutStickyTopBar(
    title: String,
    elapsedSeconds: Long,
    liveHeartRate: LiveStrengthHeartRateState,
    focusBadge: String?,
    showCollapsedFocusBadge: Boolean,
    finishButtonEnabled: Boolean,
    onBack: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
    onOpenTailor: () -> Unit,
    onFinish: () -> Unit,
) {
    val hasLiveHeartRate = liveHeartRate.shouldShowBadge && liveHeartRate.bpm != null
    val hasFocusChip = showCollapsedFocusBadge && focusBadge != null
    val fontScale = LocalDensity.current.fontScale
    val useExpandedLayout = fontScale > LARGE_FONT_SCALE_THRESHOLD || (hasLiveHeartRate && hasFocusChip)

    Surface(
        tonalElevation = TopBarElevation,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val containerModifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TopBarHorizontalPadding, vertical = TopBarVerticalPadding)
        if (useExpandedLayout) {
            ExpandedStickyTopBarContent(
                title = title,
                elapsedSeconds = elapsedSeconds,
                liveHeartRate = liveHeartRate,
                focusBadge = focusBadge,
                showCollapsedFocusBadge = showCollapsedFocusBadge,
                finishButtonEnabled = finishButtonEnabled,
                onBack = onBack,
                onOpenFeedback = onOpenFeedback,
                onOpenTailor = onOpenTailor,
                onFinish = onFinish,
                modifier = containerModifier,
            )
        } else {
            CompactStickyTopBarContent(
                title = title,
                elapsedSeconds = elapsedSeconds,
                liveHeartRate = liveHeartRate,
                focusBadge = focusBadge,
                showCollapsedFocusBadge = showCollapsedFocusBadge,
                finishButtonEnabled = finishButtonEnabled,
                onBack = onBack,
                onOpenFeedback = onOpenFeedback,
                onOpenTailor = onOpenTailor,
                onFinish = onFinish,
                modifier = containerModifier,
            )
        }
    }
}

/**
 * Single-row sticky top bar layout used at standard font scales when at most one secondary badge
 * accompanies the elapsed timer, permitting a 2-line title so longer circuit names stay readable.
 *
 * @param title Active workout title.
 * @param elapsedSeconds Live elapsed duration in whole seconds.
 * @param liveHeartRate Strength-only [LiveStrengthHeartRateState] streamed from the watch companion.
 * @param focusBadge Optional focus badge text displayed once a set is completed.
 * @param showCollapsedFocusBadge `true` once Set 1 is completed.
 * @param finishButtonEnabled Whether `"Finish"` accepts taps.
 * @param onBack Callback popping back to the Strength Hub.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param onOpenTailor Callback opening [TailorWorkoutSheet].
 * @param onFinish Callback initiating workout completion.
 * @param modifier [Modifier] providing width and outer bar padding.
 */
@Composable
private fun CompactStickyTopBarContent(
    title: String,
    elapsedSeconds: Long,
    liveHeartRate: LiveStrengthHeartRateState,
    focusBadge: String?,
    showCollapsedFocusBadge: Boolean,
    finishButtonEnabled: Boolean,
    onBack: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
    onOpenTailor: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TopBarGap),
    ) {
        StickyTopBarBackButton(onBack = onBack)
        Column(
            modifier = Modifier.weight(FULL_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(ElapsedBadgeVerticalPadding),
        ) {
            StickyTopBarTitle(title = title, maxLines = TITLE_MAX_LINES)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TopBarGap),
            ) {
                StickyTopBarBadgeItems(
                    elapsedSeconds = elapsedSeconds,
                    liveHeartRate = liveHeartRate,
                    focusBadge = focusBadge,
                    showCollapsedFocusBadge = showCollapsedFocusBadge,
                    focusChipModifier = Modifier.weight(FULL_WEIGHT, fill = false),
                )
            }
        }
        StickyTopBarActions(
            finishButtonEnabled = finishButtonEnabled,
            onOpenFeedback = onOpenFeedback,
            onOpenTailor = onOpenTailor,
            onFinish = onFinish,
        )
    }
}

/**
 * Two-row adaptive sticky top bar used at `> 1.15x` font scale or when both Live HR and the
 * collapsed focus badge are shown simultaneously, keeping actions on Row 1 and giving the title
 * plus wrap-friendly status pills full width on Row 2.
 *
 * @param title Active workout title.
 * @param elapsedSeconds Live elapsed duration in whole seconds.
 * @param liveHeartRate Strength-only [LiveStrengthHeartRateState] streamed from the watch companion.
 * @param focusBadge Optional focus badge text displayed once a set is completed.
 * @param showCollapsedFocusBadge `true` once Set 1 is completed.
 * @param finishButtonEnabled Whether `"Finish"` accepts taps.
 * @param onBack Callback popping back to the Strength Hub.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param onOpenTailor Callback opening [TailorWorkoutSheet].
 * @param onFinish Callback initiating workout completion.
 * @param modifier [Modifier] providing width and outer bar padding.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedStickyTopBarContent(
    title: String,
    elapsedSeconds: Long,
    liveHeartRate: LiveStrengthHeartRateState,
    focusBadge: String?,
    showCollapsedFocusBadge: Boolean,
    finishButtonEnabled: Boolean,
    onBack: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
    onOpenTailor: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TopBarExpandedRowSpacing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TopBarGap),
        ) {
            StickyTopBarBackButton(onBack = onBack)
            Spacer(modifier = Modifier.weight(FULL_WEIGHT))
            StickyTopBarActions(
                finishButtonEnabled = finishButtonEnabled,
                onOpenFeedback = onOpenFeedback,
                onOpenTailor = onOpenTailor,
                onFinish = onFinish,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TopBarGap),
            verticalArrangement = Arrangement.spacedBy(ElapsedBadgeVerticalPadding),
        ) {
            StickyTopBarTitle(title = title, maxLines = TITLE_MAX_LINES)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TopBarGap),
                verticalArrangement = Arrangement.spacedBy(ElapsedBadgeVerticalPadding),
            ) {
                StickyTopBarBadgeItems(
                    elapsedSeconds = elapsedSeconds,
                    liveHeartRate = liveHeartRate,
                    focusBadge = focusBadge,
                    showCollapsedFocusBadge = showCollapsedFocusBadge,
                    itemModifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

/**
 * Minimize/back button preserving a `>= 48.dp` touch target in the sticky top bar.
 *
 * @param onBack Callback minimizing the workout back to the Strength Hub.
 */
@Composable
private fun StickyTopBarBackButton(onBack: () -> Unit) {
    IconButton(
        onClick = onBack,
        modifier = Modifier
            .defaultMinSize(TouchTargetMinSize, TouchTargetMinSize)
            .testTag("active_workout_back_button"),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Minimize workout",
        )
    }
}

/**
 * Workout title text shared across compact and expanded sticky top bar layouts.
 *
 * @param title Active workout title.
 * @param maxLines Maximum line count allowed before ellipsis truncation.
 */
@Composable
private fun StickyTopBarTitle(
    title: String,
    maxLines: Int,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Compact `"✨"` Tailor button, `"Finish"` button, and `⋮` overflow menu housing Feedback
 * (`global_feedback_trigger`) so the sticky top bar stays clean and uncrowded at `48.dp` targets.
 *
 * @param finishButtonEnabled Whether `"Finish"` accepts taps.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param onOpenTailor Callback opening [TailorWorkoutSheet].
 * @param onFinish Callback initiating workout completion.
 */
@Composable
private fun StickyTopBarActions(
    finishButtonEnabled: Boolean,
    onOpenFeedback: (() -> Unit)?,
    onOpenTailor: () -> Unit,
    onFinish: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TopBarActionSpacing),
    ) {
        OutlinedButton(
            onClick = onOpenTailor,
            contentPadding = PaddingValues(horizontal = TailorButtonHorizontalPadding, vertical = TailorButtonVerticalPadding),
            modifier = Modifier
                .defaultMinSize(minWidth = TouchTargetMinSize, minHeight = TouchTargetMinSize)
                .semantics { contentDescription = "Tailor workout" }
                .testTag("active_tailor_button"),
        ) {
            Text(text = "✨", style = MaterialTheme.typography.labelLarge, maxLines = SINGLE_LINE)
        }
        Button(
            onClick = onFinish,
            enabled = finishButtonEnabled,
            contentPadding = PaddingValues(horizontal = FinishButtonHorizontalPadding, vertical = FinishButtonVerticalPadding),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("top_finish_workout_button"),
        ) {
            Text(text = "Finish", maxLines = SINGLE_LINE)
        }
        if (onOpenFeedback != null) {
            TopBarOverflowMenu(onOpenFeedback = onOpenFeedback)
        }
    }
}

/**
 * `48.dp` `⋮` overflow button and [DropdownMenu] exposing Feedback (`global_feedback_trigger`)
 * from the active workout top bar without consuming inline horizontal header width.
 *
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun TopBarOverflowMenu(
    onOpenFeedback: () -> Unit,
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { overflowExpanded = true },
            modifier = Modifier
                .defaultMinSize(TouchTargetMinSize, TouchTargetMinSize)
                .testTag("active_workout_overflow_button"),
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Workout options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = overflowExpanded,
            onDismissRequest = { overflowExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(text = "Send Feedback / Report Bug") },
                leadingIcon = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_sf_feedback),
                        contentDescription = null,
                    )
                },
                onClick = {
                    overflowExpanded = false
                    onOpenFeedback()
                },
                modifier = Modifier.testTag("global_feedback_trigger"),
            )
        }
    }
}

/**
 * Shared status pill cluster emitting [ElapsedTimeBadge], optional [LiveHeartRateBadge], and
 * optional [CollapsedFocusChip].
 *
 * @param elapsedSeconds Live elapsed duration in whole seconds.
 * @param liveHeartRate Strength-only [LiveStrengthHeartRateState] streamed from the watch companion.
 * @param focusBadge Optional focus badge text displayed once a set is completed.
 * @param showCollapsedFocusBadge `true` once Set 1 is completed.
 * @param itemModifier Optional [Modifier] applied to each status pill (e.g. vertical centering in `FlowRow`).
 * @param focusChipModifier Optional additional [Modifier] applied to [CollapsedFocusChip] (e.g. `weight`).
 */
@Composable
private fun StickyTopBarBadgeItems(
    elapsedSeconds: Long,
    liveHeartRate: LiveStrengthHeartRateState,
    focusBadge: String?,
    showCollapsedFocusBadge: Boolean,
    itemModifier: Modifier = Modifier,
    focusChipModifier: Modifier = Modifier,
) {
    ElapsedTimeBadge(
        elapsedSeconds = elapsedSeconds,
        modifier = itemModifier,
    )
    if (liveHeartRate.shouldShowBadge && liveHeartRate.bpm != null) {
        LiveHeartRateBadge(
            bpm = liveHeartRate.bpm,
            isStale = liveHeartRate.status == LiveHeartRateStatus.STALE,
            modifier = itemModifier,
        )
    }
    if (showCollapsedFocusBadge && focusBadge != null) {
        CollapsedFocusChip(
            focusBadge = focusBadge,
            modifier = itemModifier.then(focusChipModifier),
        )
    }
}

/**
 * Compact semantic pill rendering live Strength heart rate (`♥ 132`) beside [ElapsedTimeBadge]
 * without crowding `"✨"` or `"Finish"` at `1.3x` font scale.
 *
 * @param bpm Latest valid heart rate in beats per minute from the Pixel Watch companion.
 * @param isStale `true` when the reading is older than `15s` and rendered with muted emphasis.
 * @param modifier Optional [Modifier] applied to the badge container.
 */
@Composable
private fun LiveHeartRateBadge(
    bpm: Int,
    isStale: Boolean,
    modifier: Modifier = Modifier,
) {
    val semantics = FitThemeTokens.semanticColors
    val containerColor = if (isStale) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        semantics.alertContainer
    }
    val contentColor = if (isStale) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        semantics.onAlertContainer
    }
    Surface(
        shape = RoundedCornerShape(ElapsedBadgeCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.testTag("active_live_heart_rate_badge"),
    ) {
        Text(
            text = "♥ $bpm",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = SINGLE_LINE,
            modifier = Modifier.padding(
                horizontal = ElapsedBadgeHorizontalPadding,
                vertical = ElapsedBadgeVerticalPadding,
            ),
        )
    }
}

/**
 * Compact semantic pill displaying the active session focus badge in the top bar once Set 1 is
 * completed: Amber (`"▲ ..."`) for Re-entry/Ramp-back tiers, Cobalt (`"🎯 ..."`) otherwise.
 *
 * @param focusBadge Short focus tag (e.g., `"Re-entry"` or `"Express 30m"`).
 * @param modifier Optional [Modifier] applied to the chip container (supports constrained `weight`).
 */
@Composable
private fun CollapsedFocusChip(
    focusBadge: String,
    modifier: Modifier = Modifier,
) {
    val semantics = FitThemeTokens.semanticColors
    val isLayoffBadge = focusBadge.contains("Re-entry", ignoreCase = true) ||
        focusBadge.contains("Ramp", ignoreCase = true)
    val containerColor = if (isLayoffBadge) semantics.cautionContainer else semantics.coachContainer
    val contentColor = if (isLayoffBadge) semantics.onCautionContainer else semantics.onCoachContainer
    val prefix = if (isLayoffBadge) "▲" else "🎯"
    Surface(
        shape = RoundedCornerShape(FocusPillCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.testTag("active_collapsed_focus_chip"),
    ) {
        Text(
            text = "$prefix $focusBadge",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = SINGLE_LINE,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = ElapsedBadgeHorizontalPadding, vertical = ElapsedBadgeVerticalPadding),
        )
    }
}

/**
 * Compact `mm:ss` elapsed time pill displayed beneath the active workout title in the sticky bar.
 *
 * @param elapsedSeconds Elapsed workout seconds.
 * @param modifier Optional [Modifier] applied to the badge container.
 */
@Composable
private fun ElapsedTimeBadge(
    elapsedSeconds: Long,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(ElapsedBadgeCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.testTag("active_elapsed_time_badge"),
    ) {
        Text(
            text = formatElapsedMmSs(elapsedSeconds),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = ElapsedBadgeHorizontalPadding, vertical = ElapsedBadgeVerticalPadding),
        )
    }
}

/**
 * Tracks live elapsed workout seconds from [startedAtEpochMillis] on a 1-second Compose ticker.
 *
 * @param startedAtEpochMillis UTC epoch timestamp when the workout began.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 * @return Non-negative elapsed workout duration in whole seconds.
 */
@Composable
private fun rememberElapsedWorkoutSeconds(
    startedAtEpochMillis: Long,
    clockMillis: () -> Long = System::currentTimeMillis,
): Long {
    var nowMillis by remember(startedAtEpochMillis) { mutableLongStateOf(clockMillis()) }
    LaunchedEffect(startedAtEpochMillis) {
        while (true) {
            nowMillis = clockMillis()
            delay(TICK_DELAY_MILLIS)
        }
    }
    return ((nowMillis - startedAtEpochMillis) / MILLIS_PER_SECOND).coerceAtLeast(ZERO_SECONDS)
}

/**
 * Formats [elapsedSeconds] into `mm:ss` (or `h:mm:ss` at `>= 1h`) for the sticky top bar.
 *
 * @param elapsedSeconds Non-negative elapsed workout duration in seconds.
 * @return Formatted elapsed duration string.
 */
private fun formatElapsedMmSs(elapsedSeconds: Long): String =
    RunFormatters.formatDuration(elapsedSeconds.coerceAtLeast(ZERO_SECONDS))

/**
 * Builds a sample [ActiveWorkoutSession] fixture for [ActiveStrengthScreen] Compose Previews.
 *
 * @return Sample Heavy Squat [ActiveWorkoutSession] with warm-up and top sets.
 */
private fun buildPreviewScreenSession(): ActiveWorkoutSession = ActiveWorkoutSession(
    sessionId = "preview-screen-session",
    sourceTemplateId = "heavy_squat",
    title = "Heavy Squat Based",
    isTimedCircuit = false,
    workSeconds = 0,
    transitionSeconds = 0,
    restSeconds = 150,
    startedAtEpochMillis = System.currentTimeMillis() - 750_000L,
    hasStructuralChanges = false,
    notes = "",
    exerciseGroups = listOf(
        ActiveExerciseGroup(
            exerciseOrder = 0,
            exerciseId = "barbell_back_squat",
            exerciseName = "Barbell Back Squat",
            movementPattern = MovementPattern.SQUAT,
            ghostLastPerformance = "Last: 185 lb × 5 @ RIR 1",
            showEarlyRirZeroHint = false,
            sets = listOf(
                LoggedStrengthSet(1L, 1, SetType.WARMUP, 135.0, 5, false, null, true, null),
                LoggedStrengthSet(2L, 2, SetType.TOP, 185.0, 5, false, StrengthMetrics.DEFAULT_WORKING_RIR, false, 215.8),
            ),
        ),
    ),
)

/**
 * Light-mode Pixel phone Compose Preview for [ActiveStrengthScreen] with sticky rest timer active.
 */
@Preview(name = "Active Strength Screen - Light", widthDp = PREVIEW_WIDTH_DP, heightDp = PREVIEW_HEIGHT_DP, showBackground = true)
@Composable
private fun ActiveStrengthScreenLightPreview() {
    val session = buildPreviewScreenSession()
    FitTheme(darkTheme = false) {
        Surface {
            ActiveStrengthScreen(
                session = session,
                viewState = StrengthHubViewState(
                    activeSession = session,
                    restTimer = RestTimerState(isRunning = true, label = "Rest Timer", remainingSeconds = 95, totalSeconds = 150),
                ),
                callbacks = StrengthLoggerCallbacks(),
                onBack = {},
                onOpenFeedback = {},
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [ActiveStrengthScreen].
 */
@Preview(name = "Active Strength Screen - Dark", widthDp = PREVIEW_WIDTH_DP, heightDp = PREVIEW_HEIGHT_DP, showBackground = true)
@Composable
private fun ActiveStrengthScreenDarkPreview() {
    val session = buildPreviewScreenSession()
    FitTheme(darkTheme = true) {
        Surface {
            ActiveStrengthScreen(
                session = session,
                viewState = StrengthHubViewState(activeSession = session),
                callbacks = StrengthLoggerCallbacks(),
                onBack = {},
                onOpenFeedback = {},
            )
        }
    }
}
