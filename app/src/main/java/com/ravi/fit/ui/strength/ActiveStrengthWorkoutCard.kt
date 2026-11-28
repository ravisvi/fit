package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CircuitPlayerState
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import kotlin.math.roundToInt

/** Outer padding inside the root active strength workout card. */
private val ActiveCardPadding = 12.dp

/** Vertical spacing between major sections of the active workout logger. */
private val SectionSpacing = 14.dp

/** Internal padding inside each exercise group card. */
private val ExerciseCardPadding = 12.dp

/** Vertical spacing between items inside an exercise group card. */
private val ExerciseInnerSpacing = 10.dp

/** Vertical padding around each flat tabular set strip. */
private val SetStripVerticalPadding = 8.dp

/** Horizontal padding inside each flat tabular set strip. */
private val SetStripHorizontalPadding = 4.dp

/** Vertical spacing between controls inside an individual set strip. */
private val SetRowSpacing = 8.dp

/** Compact vertical gap between paired titles and subtitles. */
private val CompactGap = 4.dp

/** Standard horizontal spacing between inline buttons and chips. */
private val InlineGap = 8.dp

/** Tight horizontal spacing inside compact stepper and RIR rows. */
private val TightGap = 4.dp

/** Corner radius for nested surfaces, banners, and inline editors. */
private val NestedCornerRadius = 12.dp

/** Corner radius for movement-pattern badges. */
private val BadgeCornerRadius = 16.dp

/** Horizontal padding inside movement-pattern pill badges. */
private val BadgeHorizontalPadding = 10.dp

/** Vertical padding inside movement-pattern pill badges. */
private val BadgeVerticalPadding = 4.dp

/** Minimum touch width and height (`48.dp`) for accessible gym-floor tap targets. */
private val TouchTargetMinSize = 48.dp

/** Minimum width for compact reorder buttons fitting alongside swap controls. */
private val CompactReorderMinWidth = 42.dp

/** Horizontal content padding inside compact stepper and reorder buttons. */
private val CompactButtonHorizontalPadding = 4.dp

/** Vertical content padding inside compact stepper and reorder buttons. */
private val CompactButtonVerticalPadding = 4.dp

/** Minimum width keeping load and repetition labels centered between steppers. */
private val StepperValueMinWidth = 48.dp

/** Maximum height for the scrollable `"🎯 Today's Focus"` banner before Set 1 completes. */
private val FocusCardMaxHeight = 140.dp

/** Corner radius for `RIR` target dashed outlines matching M3 FilterChip corners. */
private val RirChipCornerRadius = 8.dp

/** Stroke width for the Cobalt dashed outline on the target `RIR` chip. */
private val RirDashedStrokeWidth = 2.dp

/** Dash and gap segment length for the Cobalt dashed outline on the target `RIR` chip. */
private val RirDashLength = 6.dp

/** Inset padding keeping the dashed outline cleanly inside chip bounds. */
private val RirDashInset = 1.dp

private const val FLEX_WEIGHT = 1f
private const val HALF_ROW_WEIGHT = 1f
private const val MIN_PROGRESS_FRACTION = 0f
private const val MAX_PROGRESS_FRACTION = 1f
private const val WEIGHT_STEP_LBS = 5.0
private const val MICRO_WEIGHT_STEP_LBS = 2.5
private const val REP_OR_SECOND_STEP = 1
private const val MIN_SETS_PER_EXERCISE = 1
private const val FIRST_EXERCISE_INDEX = 0
private const val REORDER_INDEX_DELTA = 1
private const val NO_SWAP_EXERCISE_OPEN = -1
private const val ZERO_SECONDS = 0
private const val ZERO_WEIGHT_LBS = 0.0
private const val DEFAULT_CIRCUIT_WORK_SECONDS = 45
private const val DEFAULT_CIRCUIT_TRANSITION_SECONDS = 30
private const val DEFAULT_CIRCUIT_REST_SECONDS = 90
private const val DEFAULT_CORE_FINISHER_SECONDS = 20
private const val QUICK_TIMER_ADD_SECONDS = 15
private const val SESSION_NOTES_MAX_LINES = 3
private const val SINGLE_LINE = 1
private const val FIRST_SESSION_GHOST_FALLBACK = "First session — establish baseline"

private val BODYWEIGHT_ID_TOKENS: List<String> = listOf(
    "pull_up",
    "push_up",
    "dip",
    "leg_raise",
    "knee_raise",
    "hollow_body",
    "plank",
    "dead_bug",
)

private const val PREVIEW_WIDTH_DP = 411
private const val PREVIEW_STARTED_EPOCH_MILLIS = 1_795_640_000_000L
private const val PREVIEW_REST_SECONDS = 120
private const val PREVIEW_REMAINING_SECONDS = 75
private const val PREVIEW_SET_ONE_ID = 101L
private const val PREVIEW_SET_TWO_ID = 102L
private const val PREVIEW_SET_ONE_NUMBER = 1
private const val PREVIEW_SET_TWO_NUMBER = 2
private const val PREVIEW_TOP_WEIGHT_LBS = 185.0
private const val PREVIEW_BACKOFF_WEIGHT_LBS = 165.0
private const val PREVIEW_TOP_REPS = 5
private const val PREVIEW_BACKOFF_REPS = 8
private const val PREVIEW_TOP_ONE_RM_LBS = 215.8
private const val PREVIEW_BACKOFF_ONE_RM_LBS = 209.0

/**
 * Unidirectional UI callback bundle for the Strength & Timed-Circuit logger, Guided Circuit
 * Player, and Template Studio, defaulted to no-ops so Compose Previews stay concise.
 *
 * @property onStartTemplate Clones and starts a new live workout from the given `templateId`.
 * @property onAdjustWeight Adjusts `setId` load by a signed pound delta (`-5.0`, `-2.5`, `+2.5`, `+5.0`).
 * @property onAdjustRepsOrSeconds Adjusts `setId` reps or seconds by a signed integer delta.
 * @property onSetExactWeight Sets an exact load in pounds on `setId` from direct keypad input.
 * @property onSetExactRepsOrSeconds Sets exact reps or seconds on `setId` from direct keypad input.
 * @property onSelectRir Assigns Reps-in-Reserve (`0..4`) to `setId`.
 * @property onCycleSetType Cycles `setId` through `WARMUP -> TOP -> WORKING`.
 * @property onToggleSetCompleted Marks `setId` completed or uncompleted (triggering rest timer on check).
 * @property onAddSet Appends a new working set to the exercise at `exerciseOrder`.
 * @property onRemoveSet Deletes `setId` when more than one set exists in its exercise group.
 * @property onMoveExercise Reorders an exercise from `fromOrder` by signed `deltaOrder` (`-1` up, `+1` down).
 * @property onSwapExercise Replaces the exercise at `exerciseOrder` with an equivalent [ExerciseDefinition].
 * @property onAddExercise Appends a new [ExerciseDefinition] group to the bottom of the live session.
 * @property onUpdateNotes Updates qualitative session notes for the active workout.
 * @property onStartQuickTimer Starts a haptics-only countdown with `(label, durationSeconds)`.
 * @property onAddTimerSeconds Adds extra seconds (`+15s`) to the running countdown timer.
 * @property onSkipTimer Cancels and dismisses the active countdown timer immediately.
 * @property onStartGuidedCircuit Starts the guided auto-advancing timed-circuit player.
 * @property onTogglePauseGuidedCircuit Pauses or resumes the guided circuit player.
 * @property onAddGuidedCircuitSeconds Adds extra seconds (`+15s`) to the active guided phase.
 * @property onSkipGuidedCircuitPhase Advances immediately to the next guided circuit phase.
 * @property onStopGuidedCircuit Stops and resets the guided circuit player.
 * @property onRequestFinish Initiates workout completion (or prompts if structural changes occurred).
 * @property onConfirmFinishKeepTemplate Completes the workout while keeping the master template unchanged.
 * @property onConfirmFinishUpdateTemplate Completes the workout and saves structural edits to the template.
 * @property onDismissFinishPrompt Dismisses the end-of-workout template update choice prompt.
 * @property onDiscardSession Discards the in-progress workout session without saving to history.
 * @property onSelectCompletedSessionForCoach Focuses a completed `sessionId` inside the Strength AI Coach.
 * @property onStartSafeDefaultTemplate Starts a protective re-entry/ramp-back session or normal template.
 * @property onStartRawTemplate Starts a raw session with exact prior loads without progression or tailoring.
 * @property onOpenTailorSheet Opens `TailorWorkoutSheet` for `(templateId, applyToActiveSession)`.
 * @property onCloseTailorSheet Closes `TailorWorkoutSheet` without modifying template or session.
 * @property onSelectTailorLegs Selects [LegsReadiness] inside `TailorWorkoutSheet`.
 * @property onSelectTailorTime Selects [TimeBudget] inside `TailorWorkoutSheet`.
 * @property onNudgeTailorWeight Nudges weight by `±2.5 lb` on `(slotIndex, deltaLbs)` in `TailorWorkoutSheet`.
 * @property onConfirmTailoredWorkout Confirms and starts or applies the active tailored workout plan.
 * @property studioCallbacks [TemplateStudioCallbacks] dispatching Program & Template Studio actions.
 */
data class StrengthLoggerCallbacks(
    val onStartTemplate: (String) -> Unit = {},
    val onAdjustWeight: (Long, Double) -> Unit = { _, _ -> },
    val onAdjustRepsOrSeconds: (Long, Int) -> Unit = { _, _ -> },
    val onSetExactWeight: (Long, Double) -> Unit = { _, _ -> },
    val onSetExactRepsOrSeconds: (Long, Int) -> Unit = { _, _ -> },
    val onSelectRir: (Long, Int) -> Unit = { _, _ -> },
    val onCycleSetType: (Long) -> Unit = {},
    val onToggleSetCompleted: (Long) -> Unit = {},
    val onAddSet: (Int) -> Unit = {},
    val onRemoveSet: (Long) -> Unit = {},
    val onMoveExercise: (Int, Int) -> Unit = { _, _ -> },
    val onSwapExercise: (Int, ExerciseDefinition) -> Unit = { _, _ -> },
    val onAddExercise: (ExerciseDefinition) -> Unit = {},
    val onUpdateNotes: (String) -> Unit = {},
    val onStartQuickTimer: (String, Int) -> Unit = { _, _ -> },
    val onAddTimerSeconds: (Int) -> Unit = {},
    val onSkipTimer: () -> Unit = {},
    val onStartGuidedCircuit: () -> Unit = {},
    val onTogglePauseGuidedCircuit: () -> Unit = {},
    val onAddGuidedCircuitSeconds: (Int) -> Unit = {},
    val onSkipGuidedCircuitPhase: () -> Unit = {},
    val onStopGuidedCircuit: () -> Unit = {},
    val onRequestFinish: () -> Unit = {},
    val onConfirmFinishKeepTemplate: () -> Unit = {},
    val onConfirmFinishUpdateTemplate: () -> Unit = {},
    val onDismissFinishPrompt: () -> Unit = {},
    val onDiscardSession: () -> Unit = {},
    val onSelectCompletedSessionForCoach: (String) -> Unit = {},
    val onStartSafeDefaultTemplate: (String) -> Unit = {},
    val onStartRawTemplate: (String) -> Unit = {},
    val onOpenTailorSheet: (String, Boolean) -> Unit = { _, _ -> },
    val onCloseTailorSheet: () -> Unit = {},
    val onSelectTailorLegs: (LegsReadiness) -> Unit = {},
    val onSelectTailorTime: (TimeBudget) -> Unit = {},
    val onNudgeTailorWeight: (Int, Double) -> Unit = { _, _ -> },
    val onConfirmTailoredWorkout: () -> Unit = {},
    val studioCallbacks: TemplateStudioCallbacks = TemplateStudioCallbacks(),
)

/**
 * Interactive card rendering the live mutable [ActiveWorkoutSession] with haptics-only interval
 * timers, guided timed-circuit player, `2.5 lb` micro-loading keypad, bodyweight `0 lb` hiding,
 * warm-up 1RM suppression, high-contrast RIR chips, movement swaps, and discard confirmation.
 *
 * @param session Active mutable [ActiveWorkoutSession] being logged.
 * @param restTimer Current haptics-only [RestTimerState] countdown snapshot.
 * @param availableExercises Movement-Pattern Exercise Library entries available for swaps and additions.
 * @param showFinishTemplatePrompt Whether to display the Keep vs. Update Template confirmation card.
 * @param callbacks [StrengthLoggerCallbacks] dispatching user actions to the ViewModel.
 * @param modifier Optional [Modifier] applied to the outer card.
 * @param circuitPlayer Current [CircuitPlayerState] driving [GuidedCircuitPlayerCard] on circuits.
 * @param showInlineRestBanner Whether to render [ActiveRestTimerBanner] inline inside this card.
 */
@Composable
fun ActiveStrengthWorkoutCard(
    session: ActiveWorkoutSession,
    restTimer: RestTimerState = RestTimerState(),
    availableExercises: List<ExerciseDefinition> = emptyList(),
    showFinishTemplatePrompt: Boolean = false,
    callbacks: StrengthLoggerCallbacks = StrengthLoggerCallbacks(),
    modifier: Modifier = Modifier,
    circuitPlayer: CircuitPlayerState = CircuitPlayerState(),
    showInlineRestBanner: Boolean = true,
) {
    var openSwapOrder by rememberSaveable(session.sessionId) { mutableStateOf(NO_SWAP_EXERCISE_OPEN) }
    var showAddPicker by rememberSaveable(session.sessionId) { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable(session.sessionId) { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth().testTag("active_strength_workout_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(ActiveCardPadding), verticalArrangement = Arrangement.spacedBy(SectionSpacing)) {
            ActiveWorkoutHeaderSection(
                session = session,
                restTimer = restTimer,
                circuitPlayer = circuitPlayer,
                showInlineRestBanner = showInlineRestBanner,
                callbacks = callbacks,
            )
            ActiveExerciseGroupsList(
                session = session,
                availableExercises = availableExercises,
                openSwapOrder = openSwapOrder,
                onToggleSwap = { order -> openSwapOrder = if (openSwapOrder == order) NO_SWAP_EXERCISE_OPEN else order },
                callbacks = callbacks,
            )
            ActiveSessionBottomControls(
                sessionId = session.sessionId,
                notes = session.notes,
                availableExercises = availableExercises,
                showAddPicker = showAddPicker,
                onOpenAddPicker = { showAddPicker = true },
                onDismissAddPicker = { showAddPicker = false },
                showFinishTemplatePrompt = showFinishTemplatePrompt,
                onRequestDiscard = { showDiscardConfirm = true },
                callbacks = callbacks,
            )
        }
    }

    if (showDiscardConfirm) {
        DiscardWorkoutConfirmDialog(
            onConfirmDiscard = {
                showDiscardConfirm = false
                callbacks.onDiscardSession()
            },
            onDismiss = { showDiscardConfirm = false },
        )
    }
}

/**
 * Confirmation dialog preventing accidental loss of an in-progress strength session.
 *
 * @param onConfirmDiscard Callback executed when the athlete confirms discarding the workout.
 * @param onDismiss Callback closing the dialog and returning to the active workout.
 */
@Composable
private fun DiscardWorkoutConfirmDialog(
    onConfirmDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Discard Workout?") },
        text = { Text(text = "Your logged sets for this session will be deleted without saving to history.") },
        confirmButton = {
            Button(
                onClick = onConfirmDiscard,
                modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("confirm_discard_workout_button"),
            ) {
                Text(text = "Discard Workout")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("cancel_discard_workout_button"),
            ) {
                Text(text = "Keep Lifting")
            }
        },
        modifier = Modifier.testTag("discard_workout_confirm_dialog"),
    )
}

/**
 * Renders the active workout title, Zero Audio Focus caption, guided circuit player & quick
 * interval buttons, and optional inline rest countdown banner.
 *
 * @param session Active [ActiveWorkoutSession] supplying title and interval defaults.
 * @param restTimer Current [RestTimerState] driving the active countdown banner.
 * @param circuitPlayer Current [CircuitPlayerState] driving [GuidedCircuitPlayerCard].
 * @param showInlineRestBanner `true` to show [ActiveRestTimerBanner] inline; `false` when sticky in parent.
 * @param callbacks [StrengthLoggerCallbacks] handling quick-timer and guided-circuit actions.
 */
@Composable
private fun ActiveWorkoutHeaderSection(
    session: ActiveWorkoutSession,
    restTimer: RestTimerState,
    circuitPlayer: CircuitPlayerState,
    showInlineRestBanner: Boolean,
    callbacks: StrengthLoggerCallbacks,
) {
    val anySetCompleted = session.exerciseGroups.any { group ->
        group.sets.any { set -> set.isCompleted }
    }
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        if (session.sessionFocusCue != null && !anySetCompleted) {
            ActiveSessionFocusBanner(
                focusCue = session.sessionFocusCue,
                focusBadge = session.sessionFocusBadge,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
            if (showInlineRestBanner) {
                Text(text = session.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                text = "Haptics-Only Timer • Zero Audio Focus",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (session.isTimedCircuit) {
            GuidedCircuitPlayerCard(
                session = session,
                circuitState = circuitPlayer,
                onStart = callbacks.onStartGuidedCircuit,
                onTogglePause = callbacks.onTogglePauseGuidedCircuit,
                onAddSeconds = callbacks.onAddGuidedCircuitSeconds,
                onSkipPhase = callbacks.onSkipGuidedCircuitPhase,
                onStop = callbacks.onStopGuidedCircuit,
            )
            TimedCircuitQuickTimerGrid(session = session, onStartQuickTimer = callbacks.onStartQuickTimer)
        } else {
            StandardRestTimerButton(restSeconds = session.restSeconds, onStartQuickTimer = callbacks.onStartQuickTimer)
        }
        if (showInlineRestBanner && restTimer.isRunning) {
            ActiveRestTimerBanner(
                restTimer = restTimer,
                onAddTimerSeconds = callbacks.onAddTimerSeconds,
                onSkipTimer = callbacks.onSkipTimer,
            )
        }
    }
}

/**
 * Scrollable Cobalt `"🎯 Today's Focus"` card displayed at the top of the active workout until
 * Set 1 is completed, when it automatically collapses into the sticky top bar chip.
 *
 * @param focusCue Coaching focus rationale text for this workout.
 * @param focusBadge Optional short badge tag (e.g., `"Re-entry"` or `"Express 30m"`).
 */
@Composable
private fun ActiveSessionFocusBanner(
    focusCue: String,
    focusBadge: String?,
) {
    val semantics = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = semantics.coachContainer,
        contentColor = semantics.onCoachContainer,
        modifier = Modifier.fillMaxWidth().testTag("active_session_focus_card"),
    ) {
        Column(
            modifier = Modifier
                .padding(ExerciseCardPadding)
                .heightIn(max = FocusCardMaxHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CompactGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "🎯 Today's Focus",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = semantics.coachAccent,
                )
                if (!focusBadge.isNullOrBlank()) {
                    Text(
                        text = focusBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantics.onCoachContainer,
                    )
                }
            }
            Text(text = focusCue, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Renders the 4 quick-start haptics-only station buttons (`Work`, `Jump Rope`, `Rest`, `Core`)
 * for timed-circuit workouts in a clean 2×2 Pixel-friendly grid.
 *
 * @param session Active [ActiveWorkoutSession] providing default circuit durations.
 * @param onStartQuickTimer Callback invoked with `(label, seconds)` when a station button is tapped.
 */
@Composable
private fun TimedCircuitQuickTimerGrid(
    session: ActiveWorkoutSession,
    onStartQuickTimer: (String, Int) -> Unit,
) {
    val workSec = if (session.workSeconds > ZERO_SECONDS) session.workSeconds else DEFAULT_CIRCUIT_WORK_SECONDS
    val transitionSec = if (session.transitionSeconds > ZERO_SECONDS) session.transitionSeconds else DEFAULT_CIRCUIT_TRANSITION_SECONDS
    val restSec = if (session.restSeconds > ZERO_SECONDS) session.restSeconds else DEFAULT_CIRCUIT_REST_SECONDS
    Column(verticalArrangement = Arrangement.spacedBy(TightGap)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
            QuickTimerButton("${workSec}s Work", "timer_work_button", { onStartQuickTimer("Circuit Work", workSec) }, Modifier.weight(HALF_ROW_WEIGHT))
            QuickTimerButton("${transitionSec}s Jump Rope", "timer_transition_button", { onStartQuickTimer("Jump Rope", transitionSec) }, Modifier.weight(HALF_ROW_WEIGHT))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
            QuickTimerButton("${restSec}s Rest", "timer_rest_button", { onStartQuickTimer("Circuit Rest", restSec) }, Modifier.weight(HALF_ROW_WEIGHT))
            QuickTimerButton("${DEFAULT_CORE_FINISHER_SECONDS}s Core", "timer_core_button", { onStartQuickTimer("Core Finisher", DEFAULT_CORE_FINISHER_SECONDS) }, Modifier.weight(HALF_ROW_WEIGHT))
        }
    }
}

/**
 * Compact outlined quick-timer button used across standard strength and timed-circuit headers.
 *
 * @param label Visible interval button caption (e.g., `"45s Work"`).
 * @param tag Deterministic Compose `testTag` identifier.
 * @param onClick Callback invoked when the timer button is pressed.
 * @param modifier Optional [Modifier] applied to the button.
 */
@Composable
private fun QuickTimerButton(
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding),
        modifier = modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag(tag),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
    }
}

/**
 * Single quick rest-timer trigger button shown during standard strength workouts.
 *
 * @param restSeconds Default rest duration in seconds configured on the active session.
 * @param onStartQuickTimer Callback invoked with `("Rest Timer", restSeconds)`.
 */
@Composable
private fun StandardRestTimerButton(
    restSeconds: Int,
    onStartQuickTimer: (String, Int) -> Unit,
) {
    QuickTimerButton(
        label = "${restSeconds}s Rest",
        tag = "timer_rest_button",
        onClick = { onStartQuickTimer("Rest Timer", restSeconds) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Prominent visual countdown bar displayed while a haptics-only rest or station timer is ticking.
 * Reused both inline (previews) and sticky-pinned in `ActiveStrengthScreen`.
 *
 * @param restTimer Active [RestTimerState] containing label, remaining seconds, and total seconds.
 * @param onAddTimerSeconds Callback invoked when `"+15s"` is tapped.
 * @param onSkipTimer Callback invoked when `"Skip"` is tapped.
 * @param modifier Optional [Modifier] applied to the outer surface.
 */
@Composable
fun ActiveRestTimerBanner(
    restTimer: RestTimerState,
    onAddTimerSeconds: (Int) -> Unit,
    onSkipTimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth().testTag("active_rest_timer_banner"),
    ) {
        Column(modifier = Modifier.padding(InlineGap), verticalArrangement = Arrangement.spacedBy(TightGap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TightGap)) {
                Text(
                    text = "${restTimer.label}: ${restTimer.remainingSeconds}s",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(FLEX_WEIGHT),
                )
                QuickTimerButton("+15s", "timer_add_15s_button", { onAddTimerSeconds(QUICK_TIMER_ADD_SECONDS) })
                QuickTimerButton("Skip", "timer_skip_button", onSkipTimer)
            }
            if (restTimer.totalSeconds > ZERO_SECONDS) {
                val progress = (restTimer.remainingSeconds.toFloat() / restTimer.totalSeconds.toFloat())
                    .coerceIn(MIN_PROGRESS_FRACTION, MAX_PROGRESS_FRACTION)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Renders all ordered [ActiveExerciseGroup] cards within the active workout session.
 *
 * @param session Active [ActiveWorkoutSession] containing ordered exercise groups.
 * @param availableExercises Exercise library used to populate movement-pattern swap options.
 * @param openSwapOrder Currently expanded `exerciseOrder` for inline swap selection, or `-1`.
 * @param onToggleSwap Callback toggling the inline swap selector for a given `exerciseOrder`.
 * @param callbacks [StrengthLoggerCallbacks] forwarding set, reorder, and swap actions.
 */
@Composable
private fun ActiveExerciseGroupsList(
    session: ActiveWorkoutSession,
    availableExercises: List<ExerciseDefinition>,
    openSwapOrder: Int,
    onToggleSwap: (Int) -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val lastExerciseIndex = session.exerciseGroups.lastIndex
    Column(verticalArrangement = Arrangement.spacedBy(ExerciseInnerSpacing)) {
        session.exerciseGroups.forEach { group ->
            ExerciseGroupCard(
                group = group,
                isTimedCircuit = session.isTimedCircuit,
                lastExerciseIndex = lastExerciseIndex,
                availableExercises = availableExercises,
                isSwapOpen = openSwapOrder == group.exerciseOrder,
                onToggleSwap = { onToggleSwap(group.exerciseOrder) },
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Renders a single `surfaceContainer` exercise card with movement badge, ghost performance,
 * reorder/swap controls, optional `RIR 0` fatigue banner, flat tabular set strips, and `+ Add Set`.
 *
 * @param group [ActiveExerciseGroup] model for this exercise slot.
 * @param isTimedCircuit `true` when the parent session is a timed circuit.
 * @param lastExerciseIndex Last 0-based index in the session used to enable/disable downward reorder.
 * @param availableExercises Exercise library filtered when [isSwapOpen] is `true`.
 * @param isSwapOpen Whether the equivalent movement-pattern swap picker is currently expanded.
 * @param onToggleSwap Callback toggling the inline swap picker for this exercise.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set and exercise mutations.
 */
@Composable
private fun ExerciseGroupCard(
    group: ActiveExerciseGroup,
    isTimedCircuit: Boolean,
    lastExerciseIndex: Int,
    availableExercises: List<ExerciseDefinition>,
    isSwapOpen: Boolean,
    onToggleSwap: () -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("exercise_group_${group.exerciseOrder}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(ExerciseCardPadding), verticalArrangement = Arrangement.spacedBy(ExerciseInnerSpacing)) {
            ExerciseGroupHeader(group, lastExerciseIndex, onToggleSwap, callbacks.onMoveExercise)
            if (isSwapOpen) {
                EquivalentSwapPicker(group, availableExercises) { chosen ->
                    callbacks.onSwapExercise(group.exerciseOrder, chosen)
                    onToggleSwap()
                }
            }
            if (group.showEarlyRirZeroHint) {
                EarlyRirZeroBanner(exerciseOrder = group.exerciseOrder)
            }
            ExerciseSetsColumn(group = group, isTimedCircuit = isTimedCircuit, callbacks = callbacks)
            OutlinedButton(
                onClick = { callbacks.onAddSet(group.exerciseOrder) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinSize)
                    .testTag("add_set_${group.exerciseOrder}"),
            ) {
                Text(text = "+ Add Set", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Header block of an [ExerciseGroupCard] showing movement-pattern badge, reorder/swap buttons,
 * exercise name, and ghost reference from the athlete's previous session.
 *
 * @param group [ActiveExerciseGroup] metadata to display.
 * @param lastExerciseIndex Last 0-based exercise index in the session.
 * @param onToggleSwap Callback invoked when `"⇄ Swap"` is clicked.
 * @param onMoveExercise Callback invoked with `(fromOrder, deltaOrder)` when `"↑"` or `"↓"` is clicked.
 */
@Composable
private fun ExerciseGroupHeader(
    group: ActiveExerciseGroup,
    lastExerciseIndex: Int,
    onToggleSwap: () -> Unit,
    onMoveExercise: (Int, Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TightGap),
        ) {
            MovementPatternBadge(label = group.movementPattern.displayLabel)
            Spacer(modifier = Modifier.weight(FLEX_WEIGHT))
            ExerciseReorderAndSwapRow(group.exerciseOrder, lastExerciseIndex, onMoveExercise, onToggleSwap)
        }
        Text(text = group.exerciseName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = group.ghostLastPerformance ?: FIRST_SESSION_GHOST_FALLBACK,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Pill badge displaying the biomechanical [MovementPattern] label on an exercise card.
 *
 * @param label Human-readable movement category text.
 */
@Composable
private fun MovementPatternBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = BadgeHorizontalPadding, vertical = BadgeVerticalPadding),
        )
    }
}

/**
 * Compact `"↑"`, `"↓"`, and `"⇄ Swap"` control strip on an exercise card header (`48.dp` min height).
 *
 * @param exerciseOrder 0-based order of this exercise group.
 * @param lastExerciseIndex Last 0-based order in the workout session.
 * @param onMoveExercise Callback invoked with `(fromOrder, deltaOrder)` to reorder exercises.
 * @param onToggleSwap Callback invoked to expand or collapse equivalent swap choices.
 */
@Composable
private fun ExerciseReorderAndSwapRow(
    exerciseOrder: Int,
    lastExerciseIndex: Int,
    onMoveExercise: (Int, Int) -> Unit,
    onToggleSwap: () -> Unit,
) {
    val compactPadding = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TightGap)) {
        OutlinedButton(
            onClick = { onMoveExercise(exerciseOrder, -REORDER_INDEX_DELTA) },
            enabled = exerciseOrder > FIRST_EXERCISE_INDEX,
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(CompactReorderMinWidth, TouchTargetMinSize).testTag("move_up_$exerciseOrder"),
        ) { Text(text = "↑", style = MaterialTheme.typography.labelMedium) }
        OutlinedButton(
            onClick = { onMoveExercise(exerciseOrder, REORDER_INDEX_DELTA) },
            enabled = exerciseOrder < lastExerciseIndex,
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(CompactReorderMinWidth, TouchTargetMinSize).testTag("move_down_$exerciseOrder"),
        ) { Text(text = "↓", style = MaterialTheme.typography.labelMedium) }
        OutlinedButton(
            onClick = onToggleSwap,
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("swap_exercise_$exerciseOrder"),
        ) { Text(text = "⇄ Swap", style = MaterialTheme.typography.labelMedium) }
    }
}

/**
 * Inline selector listing equivalent exercises matching [group]'s [MovementPattern] when gym
 * equipment is occupied.
 *
 * @param group Active [ActiveExerciseGroup] being swapped.
 * @param availableExercises Complete Movement-Pattern Exercise Library.
 * @param onSelectSwap Callback invoked with the chosen replacement [ExerciseDefinition].
 */
@Composable
private fun EquivalentSwapPicker(
    group: ActiveExerciseGroup,
    availableExercises: List<ExerciseDefinition>,
    onSelectSwap: (ExerciseDefinition) -> Unit,
) {
    val equivalents = availableExercises.filter { candidate ->
        candidate.movementPattern == group.movementPattern && candidate.exerciseId != group.exerciseId
    }
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("swap_picker_${group.exerciseOrder}"),
    ) {
        Column(modifier = Modifier.padding(SetStripVerticalPadding), verticalArrangement = Arrangement.spacedBy(TightGap)) {
            Text(text = "Swap ${group.movementPattern.displayLabel} Movement", style = MaterialTheme.typography.labelMedium)
            if (equivalents.isEmpty()) {
                Text(text = "No alternate ${group.movementPattern.displayLabel} exercises available.", style = MaterialTheme.typography.bodySmall)
            }
            equivalents.forEach { candidate ->
                OutlinedButton(
                    onClick = { onSelectSwap(candidate) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinSize)
                        .testTag("swap_option_${group.exerciseOrder}_${candidate.exerciseId}"),
                ) { Text(text = candidate.name, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

/**
 * Non-intrusive autoregulation banner shown when `RIR 0` is logged with working sets remaining.
 *
 * @param exerciseOrder 0-based exercise group index used for deterministic test tagging.
 */
@Composable
private fun EarlyRirZeroBanner(exerciseOrder: Int) {
    val semantics = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = semantics.alertContainer,
        contentColor = semantics.onAlertContainer,
        modifier = Modifier.fillMaxWidth().testTag("rir_zero_hint_$exerciseOrder"),
    ) {
        Row(
            modifier = Modifier.padding(InlineGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Icon(imageVector = Icons.Default.Warning, contentDescription = null)
            Text(
                text = "RIR 0 hit early — consider dropping load 5–10% or skipping the final set to manage CNS fatigue.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(FLEX_WEIGHT),
            )
        }
    }
}

/**
 * Renders flat tabular [LoggedStrengthSet] strips inside [group] separated by thin dividers.
 *
 * @param group Parent [ActiveExerciseGroup] containing the sets.
 * @param isTimedCircuit `true` when the parent session is a timed circuit.
 * @param callbacks [StrengthLoggerCallbacks] handling set edits, completion, and removal.
 */
@Composable
private fun ExerciseSetsColumn(
    group: ActiveExerciseGroup,
    isTimedCircuit: Boolean,
    callbacks: StrengthLoggerCallbacks,
) {
    val canRemoveSet = group.sets.size > MIN_SETS_PER_EXERCISE
    val isBodyweightGroup = isTimedCircuit || isBodyweightExerciseId(group.exerciseId)
    val isAssisted = StrengthContinuityEngine.isAssistedMovement(group.exerciseId, group.exerciseName)
    var editingSetId by rememberSaveable(group.exerciseOrder, group.exerciseId) { mutableStateOf<Long?>(null) }
    var revealedLoadSetIds by remember(group.exerciseOrder, group.exerciseId) { mutableStateOf(emptySet<Long>()) }

    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        group.sets.forEachIndexed { index, set ->
            if (index > FIRST_EXERCISE_INDEX) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val isLoadRevealed = set.setId in revealedLoadSetIds || set.weightLbs > ZERO_WEIGHT_LBS
            val hideZeroWeight = set.weightLbs == ZERO_WEIGHT_LBS &&
                (isBodyweightGroup || set.isTimedSet) &&
                !isLoadRevealed
            StrengthSetRow(
                set = set,
                canRemoveSet = canRemoveSet,
                hideZeroWeight = hideZeroWeight,
                isAssisted = isAssisted,
                isInlineEditorOpen = editingSetId == set.setId,
                onRevealLoad = { revealedLoadSetIds = revealedLoadSetIds + set.setId },
                onToggleInlineEditor = {
                    editingSetId = if (editingSetId == set.setId) null else set.setId
                },
                onCloseInlineEditor = { editingSetId = null },
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Checks whether [exerciseId] represents a bodyweight or core movement that should hide `0 lb`
 * by default until `+ Load` is tapped. Assisted counterweight machines return `false` so their
 * counterweight stepper (`"0 lb assist"` / `"40 lb assist"`) stays visible.
 *
 * @param exerciseId Canonical exercise slug identifier.
 */
internal fun isBodyweightExerciseId(exerciseId: String): Boolean {
    val normalized = exerciseId.lowercase()
    if (normalized.contains("assisted")) return false
    return BODYWEIGHT_ID_TOKENS.any { token -> normalized.contains(token) }
}

/**
 * Flat tabular strip for a single [LoggedStrengthSet] with `48.dp` touch targets, warm-up 1RM
 * suppression, optional bodyweight `0 lb` hiding, inline decimal keypad + `2.5 lb` micro-loading,
 * and high-contrast `Reps left` (`0..4`) chips.
 *
 * @param set [LoggedStrengthSet] state for this row.
 * @param canRemoveSet `true` when the parent exercise has more than one set.
 * @param hideZeroWeight `true` when `0 lb` should collapse into a `"Bodyweight"` + `"+ Load"` chip.
 * @param isAssisted `true` when the exercise uses counterweight assistance (`"lb assist"`).
 * @param isInlineEditorOpen `true` when the direct keypad & `±2.5 lb` micro-load editor is expanded.
 * @param onRevealLoad Callback revealing weight controls for a bodyweight set.
 * @param onToggleInlineEditor Callback toggling the direct keypad editor for this set.
 * @param onCloseInlineEditor Callback closing the direct keypad editor after applying.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set interactions.
 */
@Composable
private fun StrengthSetRow(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    hideZeroWeight: Boolean,
    isAssisted: Boolean,
    isInlineEditorOpen: Boolean,
    onRevealLoad: () -> Unit,
    onToggleInlineEditor: () -> Unit,
    onCloseInlineEditor: () -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SetStripHorizontalPadding, vertical = SetStripVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(SetRowSpacing),
    ) {
        SetHeaderAndCompletionRow(set = set, canRemoveSet = canRemoveSet, callbacks = callbacks)
        SetLoadAndRepsStepperRow(
            set = set,
            hideZeroWeight = hideZeroWeight,
            isAssisted = isAssisted,
            onRevealLoad = onRevealLoad,
            onToggleInlineEditor = onToggleInlineEditor,
            onAdjustWeight = callbacks.onAdjustWeight,
            onAdjustRepsOrSeconds = callbacks.onAdjustRepsOrSeconds,
        )
        if (isInlineEditorOpen) {
            InlineExactSetEditorRow(
                set = set,
                hideZeroWeight = hideZeroWeight,
                onAdjustWeight = callbacks.onAdjustWeight,
                onSetExactWeight = callbacks.onSetExactWeight,
                onSetExactRepsOrSeconds = callbacks.onSetExactRepsOrSeconds,
                onClose = onCloseInlineEditor,
            )
        }
        if (!set.isTimedSet && set.setType != SetType.WARMUP) {
            SetRirSelectorRow(
                setId = set.setId,
                selectedRir = set.rir,
                targetRir = set.targetRir,
                isCompleted = set.isCompleted,
                onSelectRir = callbacks.onSelectRir,
            )
        }
    }
}

/**
 * Top line of a [StrengthSetRow] containing the `W/T/B` cycle chip, set label, suppressed warm-up
 * 1RM caption, completion toggle button, and conditional remove button.
 *
 * @param set [LoggedStrengthSet] rendered on this row.
 * @param canRemoveSet Whether `"remove_set_${set.setId}"` should be shown.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set-type, completion, and remove events.
 */
@Composable
private fun SetHeaderAndCompletionRow(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    callbacks: StrengthLoggerCallbacks,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        SetTypeCycleButton(setId = set.setId, shortBadge = set.setType.shortBadge, onCycle = callbacks.onCycleSetType)
        Column(modifier = Modifier.weight(FLEX_WEIGHT)) {
            Text(text = "Set ${set.setNumber} • ${set.setType.displayLabel}", style = MaterialTheme.typography.labelMedium)
            if (set.setType != SetType.WARMUP) {
                set.estimatedOneRepMaxLbs?.let { oneRm ->
                    Text(
                        text = "1RM ~${oneRm.roundToInt()} lb",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        SetCompletionAndRemoveButtons(set, canRemoveSet, callbacks.onToggleSetCompleted, callbacks.onRemoveSet)
    }
}

/**
 * Accessible `48.dp` button displaying `set.setType.shortBadge` (`"W"`, `"T"`, `"B"`) that cycles
 * set intent.
 *
 * @param setId Unique identifier of the target set.
 * @param shortBadge Single-character badge label for the current [SetType].
 * @param onCycle Callback invoked with [setId] when tapped.
 */
@Composable
private fun SetTypeCycleButton(
    setId: Long,
    shortBadge: String,
    onCycle: (Long) -> Unit,
) {
    OutlinedButton(
        onClick = { onCycle(setId) },
        contentPadding = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding),
        modifier = Modifier.defaultMinSize(TouchTargetMinSize, TouchTargetMinSize).testTag("set_type_$setId"),
    ) {
        Text(text = shortBadge, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Check/Done completion button paired with an optional Remove Set button (`48.dp` touch targets).
 *
 * @param set [LoggedStrengthSet] providing `setId` and `isCompleted` state.
 * @param canRemoveSet Whether removing this set is allowed (`sets.size > 1`).
 * @param onToggleCompleted Callback invoked with `setId` to toggle set completion.
 * @param onRemoveSet Callback invoked with `setId` to delete the set row.
 */
@Composable
private fun SetCompletionAndRemoveButtons(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    onToggleCompleted: (Long) -> Unit,
    onRemoveSet: (Long) -> Unit,
) {
    val compactPadding = PaddingValues(horizontal = InlineGap, vertical = CompactButtonVerticalPadding)
    val semantics = FitThemeTokens.semanticColors
    if (set.isCompleted) {
        Button(
            onClick = { onToggleCompleted(set.setId) },
            contentPadding = compactPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = semantics.zoneAccent,
                contentColor = MaterialTheme.colorScheme.onTertiary,
            ),
            modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("complete_set_${set.setId}"),
        ) { Text(text = "Done ✓", style = MaterialTheme.typography.labelMedium) }
    } else {
        OutlinedButton(
            onClick = { onToggleCompleted(set.setId) },
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("complete_set_${set.setId}"),
        ) { Text(text = "Done", style = MaterialTheme.typography.labelMedium) }
    }
    if (canRemoveSet) {
        OutlinedButton(
            onClick = { onRemoveSet(set.setId) },
            contentPadding = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding),
            modifier = Modifier.defaultMinSize(TouchTargetMinSize, TouchTargetMinSize).testTag("remove_set_${set.setId}"),
        ) { Text(text = "✕", style = MaterialTheme.typography.labelMedium) }
    }
}

/**
 * Side-by-side `±5 lb` weight steppers (or `"Bodyweight"` + `"+ Load"` toggle when [hideZeroWeight])
 * and `±1` rep/second steppers with `48.dp` tappable value cells opening the direct keypad editor.
 *
 * @param set [LoggedStrengthSet] supplying load, reps/seconds, and `isTimedSet`.
 * @param hideZeroWeight `true` to hide `−5 / 0 lb / +5` behind a `"Bodyweight"` + `"+ Load"` chip.
 * @param isAssisted `true` when counterweight assistance applies (`"lb assist"`).
 * @param onRevealLoad Callback revealing the load stepper for a bodyweight movement.
 * @param onToggleInlineEditor Callback opening or closing the direct keypad & `±2.5 lb` row.
 * @param onAdjustWeight Callback invoked with `(setId, deltaLbs)`.
 * @param onAdjustRepsOrSeconds Callback invoked with `(setId, deltaCount)`.
 */
@Composable
private fun SetLoadAndRepsStepperRow(
    set: LoggedStrengthSet,
    hideZeroWeight: Boolean,
    isAssisted: Boolean,
    onRevealLoad: () -> Unit,
    onToggleInlineEditor: () -> Unit,
    onAdjustWeight: (Long, Double) -> Unit,
    onAdjustRepsOrSeconds: (Long, Int) -> Unit,
) {
    val weightUnit = if (isAssisted) "lb assist" else "lb"
    val weightText = "${StrengthMetrics.formatWeightLabel(set.weightLbs)} $weightUnit"
    val targetText = if (set.isTimedSet) "${set.repsOrSeconds}s" else "${set.repsOrSeconds} reps"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        if (hideZeroWeight) {
            BodyweightLoadToggleCell(
                setId = set.setId,
                onRevealLoad = onRevealLoad,
                modifier = Modifier.weight(HALF_ROW_WEIGHT),
            )
        } else {
            CompactMetricStepper(
                minusLabel = "−5",
                valueLabel = weightText,
                plusLabel = "+5",
                minusTag = "weight_minus_${set.setId}",
                valueTag = "weight_cell_${set.setId}",
                plusTag = "weight_plus_${set.setId}",
                onMinus = { onAdjustWeight(set.setId, -WEIGHT_STEP_LBS) },
                onValueClick = onToggleInlineEditor,
                onPlus = { onAdjustWeight(set.setId, WEIGHT_STEP_LBS) },
                modifier = Modifier.weight(HALF_ROW_WEIGHT),
            )
        }
        CompactMetricStepper(
            minusLabel = "−1",
            valueLabel = targetText,
            plusLabel = "+1",
            minusTag = "reps_minus_${set.setId}",
            valueTag = "reps_cell_${set.setId}",
            plusTag = "reps_plus_${set.setId}",
            onMinus = { onAdjustRepsOrSeconds(set.setId, -REP_OR_SECOND_STEP) },
            onValueClick = onToggleInlineEditor,
            onPlus = { onAdjustRepsOrSeconds(set.setId, REP_OR_SECOND_STEP) },
            modifier = Modifier.weight(HALF_ROW_WEIGHT),
        )
    }
}

/**
 * Clean `"Bodyweight"` caption paired with a `48.dp` `"+ Load"` chip that reveals weight controls.
 *
 * @param setId Unique identifier of the set row.
 * @param onRevealLoad Callback revealing the load stepper for this set.
 * @param modifier [Modifier] applied to the outer row.
 */
@Composable
private fun BodyweightLoadToggleCell(
    setId: Long,
    onRevealLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        Text(
            text = "Bodyweight",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = SINGLE_LINE,
        )
        OutlinedButton(
            onClick = onRevealLoad,
            contentPadding = PaddingValues(horizontal = InlineGap, vertical = CompactButtonVerticalPadding),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("add_load_toggle_$setId"),
        ) {
            Text(text = "+ Load", style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
        }
    }
}

/**
 * Reusable compact `[minus] [tappable value] [plus]` control group with `48.dp` touch targets.
 *
 * @param minusLabel Decrement button text (`"−5"` or `"−1"`).
 * @param valueLabel Formatted current metric label between buttons.
 * @param plusLabel Increment button text (`"+5"` or `"+1"`).
 * @param minusTag Compose `testTag` for the decrement button.
 * @param valueTag Compose `testTag` for the tappable center value surface.
 * @param plusTag Compose `testTag` for the increment button.
 * @param onMinus Callback invoked when the decrement button is pressed.
 * @param onValueClick Callback invoked when the center value surface is tapped.
 * @param onPlus Callback invoked when the increment button is pressed.
 * @param modifier [Modifier] applied to the outer row.
 */
@Composable
private fun CompactMetricStepper(
    minusLabel: String,
    valueLabel: String,
    plusLabel: String,
    minusTag: String,
    valueTag: String,
    plusTag: String,
    onMinus: () -> Unit,
    onValueClick: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(
            onClick = onMinus,
            contentPadding = pad,
            modifier = Modifier.defaultMinSize(TouchTargetMinSize, TouchTargetMinSize).testTag(minusTag),
        ) {
            Text(text = minusLabel, style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
        }
        Surface(
            onClick = onValueClick,
            shape = RoundedCornerShape(NestedCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .weight(FLEX_WEIGHT)
                .padding(horizontal = TightGap)
                .defaultMinSize(minWidth = StepperValueMinWidth, minHeight = TouchTargetMinSize)
                .testTag(valueTag),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = CompactButtonHorizontalPadding)) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = SINGLE_LINE,
                )
            }
        }
        OutlinedButton(
            onClick = onPlus,
            contentPadding = pad,
            modifier = Modifier.defaultMinSize(TouchTargetMinSize, TouchTargetMinSize).testTag(plusTag),
        ) {
            Text(text = plusLabel, style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
        }
    }
}

/**
 * Inline keypad and `2.5 lb` micro-loading editor expanded when tapping a weight or reps cell.
 *
 * @param set Current [LoggedStrengthSet] being edited.
 * @param hideZeroWeight `true` when external load controls are hidden for a bodyweight movement.
 * @param onAdjustWeight Callback adjusting load by `±2.5 lb`.
 * @param onSetExactWeight Callback committing typed decimal weight in pounds.
 * @param onSetExactRepsOrSeconds Callback committing typed integer reps or seconds.
 * @param onClose Callback closing the inline editor after applying edits.
 */
@Composable
private fun InlineExactSetEditorRow(
    set: LoggedStrengthSet,
    hideZeroWeight: Boolean,
    onAdjustWeight: (Long, Double) -> Unit,
    onSetExactWeight: (Long, Double) -> Unit,
    onSetExactRepsOrSeconds: (Long, Int) -> Unit,
    onClose: () -> Unit,
) {
    var weightDraft by remember(set.setId) { mutableStateOf(StrengthMetrics.formatWeightLabel(set.weightLbs)) }
    var repsDraft by remember(set.setId) { mutableStateOf(set.repsOrSeconds.toString()) }

    LaunchedEffect(set.weightLbs) {
        weightDraft = StrengthMetrics.formatWeightLabel(set.weightLbs)
    }
    LaunchedEffect(set.repsOrSeconds) {
        repsDraft = set.repsOrSeconds.toString()
    }

    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag("inline_set_editor_${set.setId}"),
    ) {
        Column(modifier = Modifier.padding(InlineGap), verticalArrangement = Arrangement.spacedBy(InlineGap)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
                if (!hideZeroWeight) {
                    OutlinedTextField(
                        value = weightDraft,
                        onValueChange = { weightDraft = it },
                        label = { Text("Weight (lb)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(FLEX_WEIGHT).testTag("weight_input_${set.setId}"),
                    )
                }
                OutlinedTextField(
                    value = repsDraft,
                    onValueChange = { repsDraft = it },
                    label = { Text(if (set.isTimedSet) "Seconds" else "Reps") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(FLEX_WEIGHT).testTag("reps_input_${set.setId}"),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TightGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!hideZeroWeight) {
                    OutlinedButton(
                        onClick = { onAdjustWeight(set.setId, -MICRO_WEIGHT_STEP_LBS) },
                        modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("weight_micro_minus_${set.setId}"),
                    ) { Text(text = "−2.5", maxLines = SINGLE_LINE) }
                    OutlinedButton(
                        onClick = { onAdjustWeight(set.setId, MICRO_WEIGHT_STEP_LBS) },
                        modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("weight_micro_plus_${set.setId}"),
                    ) { Text(text = "+2.5", maxLines = SINGLE_LINE) }
                }
                Spacer(modifier = Modifier.weight(FLEX_WEIGHT))
                Button(
                    onClick = {
                        if (!hideZeroWeight) {
                            weightDraft.trim().toDoubleOrNull()?.let { exactLbs ->
                                if (exactLbs != set.weightLbs) {
                                    onSetExactWeight(set.setId, exactLbs)
                                }
                            }
                        }
                        repsDraft.trim().toIntOrNull()?.let { exactReps ->
                            if (exactReps != set.repsOrSeconds) {
                                onSetExactRepsOrSeconds(set.setId, exactReps)
                            }
                        }
                        onClose()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("apply_exact_set_${set.setId}"),
                ) { Text(text = "Apply", maxLines = SINGLE_LINE) }
            }
        }
    }
}

/**
 * Compact high-contrast `Reps left` (`0..4`) chip selector rendered for non-timed working and top
 * sets, showing an honest `🎯` Cobalt dashed outline on [targetRir] only while uncompleted and
 * [selectedRir] is `null`, Coral on logged `RIR 0`, and Emerald on logged `RIR 1..4`.
 *
 * @param setId Unique identifier of the set row.
 * @param selectedRir Currently logged RIR (`0..4`), or `null` if unset.
 * @param targetRir Optional prescribed target Reps-in-Reserve (`0..4`) rendered as a dashed `🎯` hint.
 * @param isCompleted `true` once the set has been checked off (`Done ✓`).
 * @param onSelectRir Callback invoked with `(setId, rir)` when an RIR chip is tapped.
 */
@Composable
private fun SetRirSelectorRow(
    setId: Long,
    selectedRir: Int?,
    targetRir: Int?,
    isCompleted: Boolean,
    onSelectRir: (Long, Int) -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    val headerLabel = if (!isCompleted && selectedRir == null) {
        "Reps left in tank · tap = Done"
    } else {
        "Reps left in tank"
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CompactGap),
    ) {
        Text(
            text = headerLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = SINGLE_LINE,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TightGap),
        ) {
            (StrengthMetrics.MIN_RIR..StrengthMetrics.MAX_RIR).forEach { rir ->
                val isTargetHighlight = !isCompleted && selectedRir == null && targetRir == rir
                val chipColors = if (rir == StrengthMetrics.MIN_RIR) {
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = semantics.alertContainer,
                        selectedLabelColor = semantics.onAlertContainer,
                    )
                } else {
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = semantics.zoneContainer,
                        selectedLabelColor = semantics.onZoneContainer,
                    )
                }
                val dashedBorderModifier = if (isTargetHighlight) {
                    Modifier.drawBehind {
                        val strokePx = RirDashedStrokeWidth.toPx()
                        val dashPx = RirDashLength.toPx()
                        val insetPx = RirDashInset.toPx()
                        val radiusPx = RirChipCornerRadius.toPx()
                        drawRoundRect(
                            color = semantics.coachAccent,
                            topLeft = Offset(insetPx, insetPx),
                            size = Size(size.width - insetPx * 2f, size.height - insetPx * 2f),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(
                                width = strokePx,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, dashPx), 0f),
                            ),
                        )
                    }
                } else {
                    Modifier
                }
                val chipBorder = if (isTargetHighlight) {
                    FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = Color.Transparent,
                    )
                } else {
                    FilterChipDefaults.filterChipBorder(enabled = true, selected = selectedRir == rir)
                }
                FilterChip(
                    selected = selectedRir == rir,
                    onClick = { onSelectRir(setId, rir) },
                    colors = chipColors,
                    border = chipBorder,
                    label = {
                        Text(
                            text = if (isTargetHighlight) "🎯$rir" else rir.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = SINGLE_LINE,
                            softWrap = false,
                        )
                    },
                    modifier = Modifier
                        .weight(FLEX_WEIGHT)
                        .defaultMinSize(minHeight = TouchTargetMinSize)
                        .then(dashedBorderModifier)
                        .testTag("rir_${setId}_$rir"),
                )
            }
        }
    }
}

/**
 * Bottom controls of [ActiveStrengthWorkoutCard] containing `+ Add Exercise`, session notes input,
 * the conditional structural-change template prompt, and Finish / Discard buttons.
 *
 * @param sessionId Stable session identifier scoping local IME draft state across sessions.
 * @param notes Current workout session notes text.
 * @param availableExercises Exercise library shown inside [ExercisePickerSheet] when [showAddPicker] is `true`.
 * @param showAddPicker Whether the modal [ExercisePickerSheet] is open.
 * @param onOpenAddPicker Callback opening [ExercisePickerSheet].
 * @param onDismissAddPicker Callback closing [ExercisePickerSheet].
 * @param showFinishTemplatePrompt Whether to show the Keep vs. Update Template choice card.
 * @param onRequestDiscard Callback opening the discard confirmation dialog.
 * @param callbacks [StrengthLoggerCallbacks] dispatching add-exercise, notes, and finish actions.
 */
@Composable
private fun ActiveSessionBottomControls(
    sessionId: String,
    notes: String,
    availableExercises: List<ExerciseDefinition>,
    showAddPicker: Boolean,
    onOpenAddPicker: () -> Unit,
    onDismissAddPicker: () -> Unit,
    showFinishTemplatePrompt: Boolean,
    onRequestDiscard: () -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    var notesDraft by rememberSaveable(sessionId) { mutableStateOf(notes) }
    Column(verticalArrangement = Arrangement.spacedBy(ExerciseInnerSpacing)) {
        HorizontalDivider()
        OutlinedButton(
            onClick = onOpenAddPicker,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = TouchTargetMinSize).testTag("add_exercise_button"),
        ) {
            Text(text = "+ Add Exercise")
        }
        if (showAddPicker) {
            ExercisePickerSheet(
                availableExercises = availableExercises,
                onSelectExercise = { definition ->
                    callbacks.onAddExercise(definition)
                    onDismissAddPicker()
                },
                onDismiss = onDismissAddPicker,
            )
        }
        OutlinedTextField(
            value = notesDraft,
            onValueChange = { updated ->
                notesDraft = updated
                callbacks.onUpdateNotes(updated)
            },
            label = { Text(text = "Session Notes") },
            maxLines = SESSION_NOTES_MAX_LINES,
            modifier = Modifier.fillMaxWidth().testTag("strength_session_notes_input"),
        )
        if (showFinishTemplatePrompt) {
            FinishTemplateChoicePromptCard(callbacks = callbacks)
        }
        SessionFinishAndDiscardRow(onRequestFinish = callbacks.onRequestFinish, onRequestDiscard = onRequestDiscard)
    }
}

/**
 * Structural adaptation prompt asking whether mid-workout exercise/set changes should overwrite
 * the master template or keep the original template intact.
 *
 * @param callbacks [StrengthLoggerCallbacks] handling Keep Original, Update Template, and Cancel.
 */
@Composable
private fun FinishTemplateChoicePromptCard(callbacks: StrengthLoggerCallbacks) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("finish_template_choice_prompt"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(modifier = Modifier.padding(ExerciseCardPadding), verticalArrangement = Arrangement.spacedBy(InlineGap)) {
            Text(
                text = "You adapted exercises or sets during this workout. Save changes to your master template?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            OutlinedButton(
                onClick = callbacks.onConfirmFinishKeepTemplate,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = TouchTargetMinSize).testTag("finish_keep_template_button"),
            ) { Text(text = "Keep Original Template") }
            Button(
                onClick = callbacks.onConfirmFinishUpdateTemplate,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = TouchTargetMinSize).testTag("finish_update_template_button"),
            ) { Text(text = "Update Template") }
            TextButton(
                onClick = callbacks.onDismissFinishPrompt,
                modifier = Modifier.align(Alignment.End).defaultMinSize(minHeight = TouchTargetMinSize).testTag("finish_dismiss_prompt_button"),
            ) { Text(text = "Cancel") }
        }
    }
}

/**
 * Primary `"Finish Workout"` and secondary `"Discard"` action row at the bottom of the logger.
 *
 * @param onRequestFinish Callback invoked when `"Finish Workout"` is clicked.
 * @param onRequestDiscard Callback invoked when `"Discard"` is clicked to open confirmation.
 */
@Composable
private fun SessionFinishAndDiscardRow(
    onRequestFinish: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
        Button(
            onClick = onRequestFinish,
            modifier = Modifier
                .weight(FLEX_WEIGHT)
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("finish_strength_workout_button"),
        ) {
            Text(text = "Finish Workout")
        }
        OutlinedButton(
            onClick = onRequestDiscard,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("discard_strength_workout_button"),
        ) {
            Text(text = "Discard")
        }
    }
}

/**
 * Builds a sample [ActiveWorkoutSession] with early `RIR 0` fatigue hint for Compose Previews.
 */
private fun buildPreviewActiveSession(): ActiveWorkoutSession = ActiveWorkoutSession(
    sessionId = "preview-active-session",
    sourceTemplateId = "heavy_bench",
    title = "Heavy Benchpress Based",
    isTimedCircuit = false,
    workSeconds = ZERO_SECONDS,
    transitionSeconds = ZERO_SECONDS,
    restSeconds = PREVIEW_REST_SECONDS,
    startedAtEpochMillis = PREVIEW_STARTED_EPOCH_MILLIS,
    hasStructuralChanges = true,
    notes = "Shoulder felt smooth on warm-ups.",
    exerciseGroups = listOf(
        ActiveExerciseGroup(
            exerciseOrder = FIRST_EXERCISE_INDEX,
            exerciseId = "barbell_bench_press",
            exerciseName = "Barbell Bench Press",
            movementPattern = MovementPattern.HORIZONTAL_PUSH,
            ghostLastPerformance = "Last: 180 lb × 5 @ RIR 1",
            showEarlyRirZeroHint = true,
            sets = listOf(
                LoggedStrengthSet(PREVIEW_SET_ONE_ID, PREVIEW_SET_ONE_NUMBER, SetType.TOP, PREVIEW_TOP_WEIGHT_LBS, PREVIEW_TOP_REPS, false, StrengthMetrics.MIN_RIR, true, PREVIEW_TOP_ONE_RM_LBS),
                LoggedStrengthSet(PREVIEW_SET_TWO_ID, PREVIEW_SET_TWO_NUMBER, SetType.WORKING, PREVIEW_BACKOFF_WEIGHT_LBS, PREVIEW_BACKOFF_REPS, false, StrengthMetrics.DEFAULT_WORKING_RIR, false, PREVIEW_BACKOFF_ONE_RM_LBS),
            ),
        ),
    ),
)

/**
 * Light-mode Pixel phone Compose Preview for [ActiveStrengthWorkoutCard].
 */
@Preview(name = "Active Strength Logger - Light", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun ActiveStrengthWorkoutCardPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            ActiveStrengthWorkoutCard(
                session = buildPreviewActiveSession(),
                restTimer = RestTimerState(isRunning = true, label = "Rest Timer", remainingSeconds = PREVIEW_REMAINING_SECONDS, totalSeconds = PREVIEW_REST_SECONDS),
                showFinishTemplatePrompt = true,
            )
        }
    }
}
