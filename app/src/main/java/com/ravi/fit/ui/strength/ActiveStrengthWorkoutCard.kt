package com.ravi.fit.ui.strength

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.ExerciseCoachNote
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

/** Standard hairline border stroke (`1.dp`) used on flat banners, panels, and active set cards. */
private val HairlineBorderWidth = 1.dp

/** Zero elevation (`0.dp`) preserving calm flat canvas layering. */
private val ZeroElevation = 0.dp

/** Alpha for quiet Emerald completed-set Done pill tint. */
private const val COMPLETED_DONE_CONTAINER_ALPHA = 0.45f

/** Alpha for active-set Cobalt hairline border emphasis. */
private const val ACTIVE_SET_BORDER_ALPHA = 0.5f

/** Outer padding inside the standalone active strength workout container. */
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

/** Diameter of the Cobalt target indicator dot rendered below the target `RIR` digit. */
private val RirTargetDotSize = 5.dp

/** Vertical spacing between the `RIR` digit and its target dot indicator. */
private val RirLabelDotSpacing = 2.dp

private const val FLEX_WEIGHT = 1f
private const val HALF_ROW_WEIGHT = 1f
private const val STEPPER_COLUMN_COUNT = 2
private const val HORIZONTAL_PADDING_SIDES = 2
private const val WEIGHT_MINUS_LABEL = "−5"
private const val WEIGHT_PLUS_LABEL = "+5"
private const val REPS_MINUS_LABEL = "−1"
private const val REPS_PLUS_LABEL = "+1"
private const val STANDARD_WEIGHT_UNIT = "lb"
private const val ASSISTED_WEIGHT_UNIT = "lb assist"
private const val BODYWEIGHT_CELL_LABEL = "Bodyweight"
private const val ADD_LOAD_BUTTON_LABEL = "+ Load"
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
private const val COACH_NOTE_COLLAPSED_MAX_LINES = 3
private const val SINGLE_COACH_NOTE_COUNT = 1
private const val FIRST_NOTE_INDEX = 0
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
 * @property onSelectRirWithDraft Optional draft-flushing variant of [onSelectRir] committing open inline edits first.
 * @property onCycleSetType Cycles `setId` through `WARMUP -> TOP -> WORKING`.
 * @property onToggleSetCompleted Marks `setId` completed or uncompleted (triggering rest timer on check).
 * @property onToggleSetCompletedWithDraft Optional draft-flushing variant of [onToggleSetCompleted] committing open inline edits first.
 * @property onAddSet Appends a new working set to the exercise at `exerciseOrder`.
 * @property onAddSetWithDraft Optional draft-flushing variant of [onAddSet] committing open inline edits first.
 * @property onRemoveSet Deletes `setId` when more than one set exists in its exercise group.
 * @property onMoveExercise Reorders an exercise from `fromOrder` by signed `deltaOrder` (`-1` up, `+1` down).
 * @property onSwapExercise Replaces the exercise at `exerciseOrder` with an equivalent [ExerciseDefinition].
 * @property onCreateAndSwapCustomExercise Creates a custom exercise and immediately swaps `exerciseOrder` to it.
 * @property onAddExercise Appends a new [ExerciseDefinition] group to the bottom of the live session.
 * @property onCreateAndAddCustomExercise Creates a custom exercise and immediately appends it to the live session.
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
    val onSelectRirWithDraft: ((Long, Int, PendingInlineSetEdit?) -> Unit)? = null,
    val onCycleSetType: (Long) -> Unit = {},
    val onToggleSetCompleted: (Long) -> Unit = {},
    val onToggleSetCompletedWithDraft: ((Long, PendingInlineSetEdit?) -> Unit)? = null,
    val onAddSet: (Int) -> Unit = {},
    val onAddSetWithDraft: ((Int, PendingInlineSetEdit?) -> Unit)? = null,
    val onRemoveSet: (Long) -> Unit = {},
    val onMoveExercise: (Int, Int) -> Unit = { _, _ -> },
    val onSwapExercise: (Int, ExerciseDefinition) -> Unit = { _, _ -> },
    val onCreateAndSwapCustomExercise: (Int, String, MovementPattern, Boolean) -> Unit = { _, _, _, _ -> },
    val onAddExercise: (ExerciseDefinition) -> Unit = {},
    val onCreateAndAddCustomExercise: (String, MovementPattern, Boolean) -> Unit = { _, _, _ -> },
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
 * @param showFinishTemplatePrompt Whether the screen-level finish template prompt is open, disabling the bottom finish button.
 * @param callbacks [StrengthLoggerCallbacks] dispatching user actions to the ViewModel.
 * @param modifier Optional [Modifier] applied to the outer card.
 * @param circuitPlayer Current [CircuitPlayerState] driving [GuidedCircuitPlayerCard] on circuits.
 * @param showInlineRestBanner Whether to render [ActiveRestTimerBanner] inline inside this card.
 * @param gymExperienceMode Active [GymExperienceMode] controlling beginner vs. advanced swap scope.
 * @param exerciseCoachNotesByExerciseId Historical [ExerciseCoachNote] entries keyed by normalized `exerciseId`.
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
    gymExperienceMode: GymExperienceMode = GymExperienceMode.BEGINNER,
    exerciseCoachNotesByExerciseId: Map<String, List<ExerciseCoachNote>> = emptyMap(),
) {
    var openSwapOrder by rememberSaveable(session.sessionId) { mutableStateOf(NO_SWAP_EXERCISE_OPEN) }
    var showAddPicker by rememberSaveable(session.sessionId) { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable(session.sessionId) { mutableStateOf(false) }

    val rootModifier = if (showInlineRestBanner) {
        modifier.fillMaxWidth().padding(ActiveCardPadding)
    } else {
        modifier.fillMaxWidth()
    }
    Column(
        modifier = rootModifier.testTag("active_strength_workout_card"),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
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
            gymExperienceMode = gymExperienceMode,
            exerciseCoachNotesByExerciseId = exerciseCoachNotesByExerciseId,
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
 * Renders the optional focus cue banner, optional inline title, guided circuit player & quick
 * interval buttons, and optional inline rest countdown banner.
 *
 * @param session Active [ActiveWorkoutSession] supplying title and interval defaults.
 * @param restTimer Current [RestTimerState] driving the active countdown banner.
 * @param circuitPlayer Current [CircuitPlayerState] driving [GuidedCircuitPlayerCard].
 * @param showInlineRestBanner `true` to show inline title and [ActiveRestTimerBanner]; `false` when sticky in parent.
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
        if (!session.sessionFocusCue.isNullOrBlank() && !anySetCompleted) {
            ActiveSessionFocusBanner(
                focusCue = session.sessionFocusCue,
                focusBadge = session.sessionFocusBadge,
            )
        }
        if (showInlineRestBanner) {
            Text(text = session.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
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
        border = BorderStroke(HairlineBorderWidth, semantics.coachAccent.copy(alpha = ACTIVE_SET_BORDER_ALPHA)),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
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
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.primary.copy(alpha = ACTIVE_SET_BORDER_ALPHA)),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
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
 * @param gymExperienceMode Active [GymExperienceMode] controlling beginner vs. advanced swap scope.
 * @param exerciseCoachNotesByExerciseId Historical [ExerciseCoachNote] entries keyed by normalized `exerciseId`.
 * @param openSwapOrder Currently expanded `exerciseOrder` for inline swap selection, or `-1`.
 * @param onToggleSwap Callback toggling the inline swap selector for a given `exerciseOrder`.
 * @param callbacks [StrengthLoggerCallbacks] forwarding set, reorder, and swap actions.
 */
@Composable
private fun ActiveExerciseGroupsList(
    session: ActiveWorkoutSession,
    availableExercises: List<ExerciseDefinition>,
    gymExperienceMode: GymExperienceMode,
    exerciseCoachNotesByExerciseId: Map<String, List<ExerciseCoachNote>>,
    openSwapOrder: Int,
    onToggleSwap: (Int) -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val lastExerciseIndex = session.exerciseGroups.lastIndex
    Column(verticalArrangement = Arrangement.spacedBy(SectionSpacing)) {
        session.exerciseGroups.forEachIndexed { index, group ->
            if (index > FIRST_EXERCISE_INDEX) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val normalizedExerciseId = CoachingCueKeys.normalizeExerciseId(group.exerciseId.ifBlank { group.exerciseName })
            ExerciseGroupCard(
                group = group,
                isTimedCircuit = session.isTimedCircuit,
                lastExerciseIndex = lastExerciseIndex,
                availableExercises = availableExercises,
                gymExperienceMode = gymExperienceMode,
                historicalCoachNotes = exerciseCoachNotesByExerciseId[normalizedExerciseId].orEmpty(),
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
 * @param gymExperienceMode Active [GymExperienceMode] controlling beginner vs. advanced swap scope.
 * @param historicalCoachNotes Ordered historical [ExerciseCoachNote] items for this exercise.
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
    gymExperienceMode: GymExperienceMode,
    historicalCoachNotes: List<ExerciseCoachNote>,
    isSwapOpen: Boolean,
    onToggleSwap: () -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val isBodyweightGroup = isTimedCircuit || isBodyweightExerciseId(group.exerciseId)
    var editingSetId by rememberSaveable(group.exerciseOrder, group.exerciseId) { mutableStateOf<Long?>(null) }
    var weightDraft by rememberSaveable(group.exerciseOrder, group.exerciseId) { mutableStateOf("") }
    var repsDraft by rememberSaveable(group.exerciseOrder, group.exerciseId) { mutableStateOf("") }
    var revealedLoadSetIds by remember(group.exerciseOrder, group.exerciseId) { mutableStateOf(emptySet<Long>()) }
    val editingSet = remember(group.sets, editingSetId) {
        editingSetId?.let { id -> group.sets.firstOrNull { set -> set.setId == id } }
    }
    LaunchedEffect(editingSetId, editingSet?.setId) {
        if (editingSetId != null && editingSet == null) editingSetId = null
    }
    LaunchedEffect(editingSet?.setId, editingSet?.weightLbs) {
        editingSet?.let { set -> weightDraft = StrengthMetrics.formatWeightLabel(set.weightLbs) }
    }
    LaunchedEffect(editingSet?.setId, editingSet?.repsOrSeconds) {
        editingSet?.let { set -> repsDraft = set.repsOrSeconds.toString() }
    }
    val currentPendingEdit = {
        val hideZero = editingSet != null && isSetLoadHidden(editingSet, isBodyweightGroup, revealedLoadSetIds)
        buildPendingInlineSetEdit(editingSet, hideZero, weightDraft, repsDraft)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("exercise_group_${group.exerciseOrder}"),
        verticalArrangement = Arrangement.spacedBy(ExerciseInnerSpacing),
    ) {
        ExerciseGroupHeader(
            group = group,
            lastExerciseIndex = lastExerciseIndex,
            historicalCoachNotes = historicalCoachNotes,
            onToggleSwap = onToggleSwap,
            onMoveExercise = callbacks.onMoveExercise,
        )
        if (isSwapOpen) {
            EquivalentSwapPicker(
                group = group,
                availableExercises = availableExercises,
                gymExperienceMode = gymExperienceMode,
                onSelectSwap = { chosen ->
                    callbacks.onSwapExercise(group.exerciseOrder, chosen)
                    onToggleSwap()
                },
                onCreateAndSwapCustomExercise = { name, pattern, isTimed ->
                    callbacks.onCreateAndSwapCustomExercise(group.exerciseOrder, name, pattern, isTimed)
                    onToggleSwap()
                },
            )
        }
        if (group.showEarlyRirZeroHint) {
            EarlyRirZeroBanner(exerciseOrder = group.exerciseOrder)
        }
        ExerciseSetsColumn(
            group = group,
            isBodyweightGroup = isBodyweightGroup,
            editingSetId = editingSetId,
            weightDraft = weightDraft,
            repsDraft = repsDraft,
            revealedLoadSetIds = revealedLoadSetIds,
            onWeightDraftChange = { weightDraft = it },
            onRepsDraftChange = { repsDraft = it },
            onRevealLoad = { setId -> revealedLoadSetIds = revealedLoadSetIds + setId },
            onToggleInlineEditor = { targetSet ->
                if (editingSetId == targetSet.setId) {
                    editingSetId = null
                } else {
                    flushPendingInlineEditFallback(currentPendingEdit(), callbacks)
                    weightDraft = StrengthMetrics.formatWeightLabel(targetSet.weightLbs)
                    repsDraft = targetSet.repsOrSeconds.toString()
                    editingSetId = targetSet.setId
                }
            },
            onApplyInlineEditor = {
                flushPendingInlineEditFallback(currentPendingEdit(), callbacks)
                editingSetId = null
            },
            onToggleSetCompleted = { setId ->
                val pending = currentPendingEdit()
                editingSetId = null
                dispatchToggleCompletedWithPending(setId, pending, callbacks)
            },
            onSelectRir = { setId, rir ->
                val pending = currentPendingEdit()
                editingSetId = null
                dispatchSelectRirWithPending(setId, rir, pending, callbacks)
            },
            callbacks = callbacks,
        )
        OutlinedButton(
            onClick = {
                val pending = currentPendingEdit()
                editingSetId = null
                dispatchAddSetWithPending(group.exerciseOrder, pending, callbacks)
            },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("add_set_${group.exerciseOrder}"),
        ) {
            Text(text = "+ Add Set", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Header block of an [ExerciseGroupCard] showing movement-pattern badge, reorder/swap buttons,
 * exercise name, ghost reference from the athlete's previous session, and any saved historical
 * exercise-level AI Coach notes.
 *
 * @param group [ActiveExerciseGroup] metadata to display.
 * @param lastExerciseIndex Last 0-based exercise index in the session.
 * @param historicalCoachNotes Ordered historical [ExerciseCoachNote] entries for this exercise.
 * @param onToggleSwap Callback invoked when `"⇄ Swap"` is clicked.
 * @param onMoveExercise Callback invoked with `(fromOrder, deltaOrder)` when `"↑"` or `"↓"` is clicked.
 */
@Composable
private fun ExerciseGroupHeader(
    group: ActiveExerciseGroup,
    lastExerciseIndex: Int,
    historicalCoachNotes: List<ExerciseCoachNote>,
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
        if (historicalCoachNotes.isNotEmpty()) {
            ExerciseHistoricalCoachNotesStrip(
                exerciseId = group.exerciseId,
                notes = historicalCoachNotes,
            )
        }
    }
}

/**
 * Compact Cobalt-tinted strip rendered directly beneath the `"Last: ..."` line of an exercise card,
 * surfacing the latest saved AI Coach note with a 1-tap toggle to expand truncated single notes or
 * prior historical notes.
 *
 * @param exerciseId Canonical exercise identifier used for deterministic Compose test tags.
 * @param notes Ordered historical [ExerciseCoachNote] entries (newest first).
 */
@Composable
private fun ExerciseHistoricalCoachNotesStrip(
    exerciseId: String,
    notes: List<ExerciseCoachNote>,
) {
    val semantics = FitThemeTokens.semanticColors
    var expanded by rememberSaveable(exerciseId) { mutableStateOf(false) }
    val latestNote = notes.firstOrNull()
    var isLatestNoteTruncated by rememberSaveable(
        exerciseId,
        latestNote?.note,
        latestNote?.createdAtEpochMillis,
    ) {
        mutableStateOf(false)
    }
    val visibleNotes = if (expanded) notes else listOf(notes.first())
    val showToggle = notes.size > SINGLE_COACH_NOTE_COUNT || isLatestNoteTruncated || expanded
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = semantics.coachContainer,
        contentColor = semantics.onCoachContainer,
        border = BorderStroke(HairlineBorderWidth, semantics.coachAccent.copy(alpha = ACTIVE_SET_BORDER_ALPHA)),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("exercise_coach_note_$exerciseId"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = BadgeHorizontalPadding, vertical = SetStripVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(CompactGap),
        ) {
            ExerciseCoachNotesHeaderRow(
                exerciseId = exerciseId,
                noteCount = notes.size,
                expanded = expanded,
                showToggle = showToggle,
                onToggleExpanded = { expanded = !expanded },
            )
            visibleNotes.forEachIndexed { index, entry ->
                Text(
                    text = formatExerciseCoachNoteLine(entry),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (expanded) Int.MAX_VALUE else COACH_NOTE_COLLAPSED_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (index == FIRST_NOTE_INDEX && !expanded) {
                            isLatestNoteTruncated = hasNoteLineOverflow(result)
                        }
                    },
                )
            }
        }
    }
}

/**
 * Header row for [ExerciseHistoricalCoachNotesStrip] displaying the `"✨ Coach Notes"` label and
 * an accessible `48.dp` toggle button when multiple notes or a truncated single note exist.
 *
 * @param exerciseId Canonical exercise identifier used for deterministic Compose test tags.
 * @param noteCount Total number of historical [ExerciseCoachNote] entries for this exercise.
 * @param expanded Whether full note text and older history entries are currently visible.
 * @param showToggle Whether the expand/collapse toggle button should be displayed.
 * @param onToggleExpanded Callback invoked when the toggle button is tapped.
 */
@Composable
private fun ExerciseCoachNotesHeaderRow(
    exerciseId: String,
    noteCount: Int,
    expanded: Boolean,
    showToggle: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "✨ Coach Notes",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = semantics.coachAccent,
            modifier = Modifier.weight(FLEX_WEIGHT, fill = false),
        )
        if (showToggle) {
            TextButton(
                onClick = onToggleExpanded,
                contentPadding = PaddingValues(
                    horizontal = CompactButtonHorizontalPadding,
                    vertical = CompactButtonVerticalPadding,
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = TouchTargetMinSize, minHeight = TouchTargetMinSize)
                    .testTag("exercise_coach_note_toggle_$exerciseId"),
            ) {
                Text(
                    text = resolveCoachNotesToggleLabel(noteCount = noteCount, expanded = expanded),
                    style = MaterialTheme.typography.labelSmall,
                    color = semantics.coachAccent,
                )
            }
        }
    }
}

/**
 * Resolves the toggle button label for [ExerciseHistoricalCoachNotesStrip].
 *
 * @param noteCount Total number of historical [ExerciseCoachNote] entries for the exercise.
 * @param expanded Whether full note text and older history entries are currently visible.
 */
private fun resolveCoachNotesToggleLabel(
    noteCount: Int,
    expanded: Boolean,
): String = when {
    noteCount > SINGLE_COACH_NOTE_COUNT -> if (expanded) "Hide" else "History ($noteCount)"
    expanded -> "Show less"
    else -> "Read more"
}

/**
 * Returns `true` when [layoutResult] clipped or ellipsized lines under the collapsed line limit.
 *
 * @param layoutResult Measured [TextLayoutResult] of the collapsed latest coach note.
 */
private fun hasNoteLineOverflow(layoutResult: TextLayoutResult): Boolean =
    layoutResult.hasVisualOverflow || (0 until layoutResult.lineCount).any(layoutResult::isLineEllipsized)

/**
 * Formats a single [ExerciseCoachNote] with its optional short date prefix.
 *
 * @param entry Historical [ExerciseCoachNote] to format.
 */
private fun formatExerciseCoachNoteLine(entry: ExerciseCoachNote): String {
    if (entry.createdAtEpochMillis <= ZERO_SECONDS) return entry.note
    val dateLabel = RunFormatters.formatRunDateLabel(entry.createdAtEpochMillis)
    return "$dateLabel · ${entry.note}"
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
 * Inline selector listing curated equivalents in [GymExperienceMode.BEGINNER], or unlocking
 * cross-pattern substitutes, full-library search (`ExercisePickerSheet`), and inline custom
 * exercise creation in [GymExperienceMode.ADVANCED].
 *
 * @param group Active [ActiveExerciseGroup] being swapped.
 * @param availableExercises Complete Movement-Pattern Exercise Library.
 * @param gymExperienceMode Active [GymExperienceMode] governing swap scope.
 * @param onSelectSwap Callback invoked with the chosen replacement [ExerciseDefinition].
 * @param onCreateAndSwapCustomExercise Callback creating `(name, pattern, isTimed)` and swapping immediately.
 */
@Composable
private fun EquivalentSwapPicker(
    group: ActiveExerciseGroup,
    availableExercises: List<ExerciseDefinition>,
    gymExperienceMode: GymExperienceMode,
    onSelectSwap: (ExerciseDefinition) -> Unit,
    onCreateAndSwapCustomExercise: (String, MovementPattern, Boolean) -> Unit,
) {
    val swapOptions = remember(group.exerciseId, group.movementPattern, availableExercises, gymExperienceMode) {
        StrengthSeedCatalog.resolveSwapCandidates(
            currentExerciseId = group.exerciseId,
            currentPattern = group.movementPattern,
            availableExercises = availableExercises,
            mode = gymExperienceMode,
        )
    }
    var showFullLibrarySheet by rememberSaveable(group.exerciseOrder) { mutableStateOf(false) }
    var showInlineCustomCreator by rememberSaveable(group.exerciseOrder) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier.fillMaxWidth().testTag("swap_picker_${group.exerciseOrder}"),
    ) {
        Column(modifier = Modifier.padding(SetStripVerticalPadding), verticalArrangement = Arrangement.spacedBy(TightGap)) {
            SwapPickerHeader(movementLabel = group.movementPattern.displayLabel, mode = gymExperienceMode)
            SwapCandidateButtonList(
                exerciseOrder = group.exerciseOrder,
                currentPattern = group.movementPattern,
                candidates = swapOptions.curatedSubstitutes,
                emptyMessage = "No alternate ${group.movementPattern.displayLabel} exercises available.",
                onSelectSwap = onSelectSwap,
            )
            if (gymExperienceMode == GymExperienceMode.ADVANCED) {
                AdvancedSwapExtensionsSection(
                    group = group,
                    extendedCandidates = swapOptions.extendedSubstitutes,
                    onOpenFullLibrary = { showFullLibrarySheet = true },
                    onSelectSwap = onSelectSwap,
                )
            }
            InlineCustomSwapSection(
                group = group,
                showInlineCustomCreator = showInlineCustomCreator,
                onToggleInlineCustom = { showInlineCustomCreator = !showInlineCustomCreator },
                onCreateAndSwapCustomExercise = { name, pattern, isTimed ->
                    showInlineCustomCreator = false
                    onCreateAndSwapCustomExercise(name, pattern, isTimed)
                },
            )
        }
    }
    if (showFullLibrarySheet) {
        SwapFullLibraryPickerSheet(
            group = group,
            availableExercises = availableExercises,
            onSelectSwap = { chosen ->
                showFullLibrarySheet = false
                onSelectSwap(chosen)
            },
            onCreateAndSwap = { name, pattern, isTimed ->
                showFullLibrarySheet = false
                onCreateAndSwapCustomExercise(name, pattern, isTimed)
            },
            onDismiss = { showFullLibrarySheet = false },
        )
    }
}

/**
 * Modal [ExercisePickerSheet] scoped to swapping [group] across the full exercise catalog.
 *
 * @param group Active [ActiveExerciseGroup] being replaced.
 * @param availableExercises Complete Movement-Pattern Exercise Library.
 * @param onSelectSwap Callback invoked when an existing exercise is chosen.
 * @param onCreateAndSwap Callback creating and immediately swapping a custom exercise.
 * @param onDismiss Callback dismissing the picker sheet.
 */
@Composable
private fun SwapFullLibraryPickerSheet(
    group: ActiveExerciseGroup,
    availableExercises: List<ExerciseDefinition>,
    onSelectSwap: (ExerciseDefinition) -> Unit,
    onCreateAndSwap: (String, MovementPattern, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ExercisePickerSheet(
        availableExercises = availableExercises.filter { it.exerciseId != group.exerciseId },
        title = "Swap ${group.exerciseName}",
        customSubmitLabel = "Create & Swap",
        onSelectExercise = onSelectSwap,
        onDismiss = onDismiss,
        onCreateCustomExercise = onCreateAndSwap,
    )
}

/**
 * Header text inside [EquivalentSwapPicker] explaining whether Beginner or Advanced swap scope is active.
 *
 * @param movementLabel Display name of the current exercise's [MovementPattern].
 * @param mode Active [GymExperienceMode] governing available substitute sections.
 */
@Composable
private fun SwapPickerHeader(
    movementLabel: String,
    mode: GymExperienceMode,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        Text(
            text = if (mode == GymExperienceMode.ADVANCED) {
                "Extended Exercise Substitute ($movementLabel)"
            } else {
                "Swap $movementLabel Movement"
            },
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = if (mode == GymExperienceMode.ADVANCED) {
                "Advanced mode · Curated, cross-pattern, full search & custom"
            } else {
                "Beginner mode · Curated equivalents & custom"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Renders clickable `48.dp` min-height substitute buttons for [candidates], tagging cross-pattern
 * options with their [MovementPattern] label for clarity.
 *
 * @param exerciseOrder 0-based order of the exercise block being swapped.
 * @param currentPattern Active slot's [MovementPattern] used to detect cross-pattern substitutes.
 * @param candidates Ordered substitute [ExerciseDefinition] items to render.
 * @param emptyMessage Optional guidance text shown when [candidates] is empty.
 * @param onSelectSwap Callback invoked when a candidate button is tapped.
 */
@Composable
private fun SwapCandidateButtonList(
    exerciseOrder: Int,
    currentPattern: MovementPattern,
    candidates: List<ExerciseDefinition>,
    emptyMessage: String?,
    onSelectSwap: (ExerciseDefinition) -> Unit,
) {
    if (candidates.isEmpty()) {
        if (emptyMessage != null) {
            Text(text = emptyMessage, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    candidates.forEach { candidate ->
        OutlinedButton(
            onClick = { onSelectSwap(candidate) },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("swap_option_${exerciseOrder}_${candidate.exerciseId}"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineGap),
            ) {
                Text(
                    text = candidate.name,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(FLEX_WEIGHT),
                )
                if (candidate.movementPattern != currentPattern) {
                    Text(
                        text = candidate.movementPattern.displayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Advanced-mode extension section inside [EquivalentSwapPicker] rendering cross-pattern substitutes
 * and `"Browse & Search Full Library"`.
 *
 * @param group Active [ActiveExerciseGroup] being replaced.
 * @param extendedCandidates Broader cross-pattern [ExerciseDefinition] options.
 * @param onOpenFullLibrary Callback opening [ExercisePickerSheet].
 * @param onSelectSwap Callback selecting an existing substitute [ExerciseDefinition].
 */
@Composable
private fun AdvancedSwapExtensionsSection(
    group: ActiveExerciseGroup,
    extendedCandidates: List<ExerciseDefinition>,
    onOpenFullLibrary: () -> Unit,
    onSelectSwap: (ExerciseDefinition) -> Unit,
) {
    if (extendedCandidates.isNotEmpty()) {
        HorizontalDivider()
        Text(text = "Cross-Pattern Muscle Substitutes", style = MaterialTheme.typography.labelMedium)
        SwapCandidateButtonList(
            exerciseOrder = group.exerciseOrder,
            currentPattern = group.movementPattern,
            candidates = extendedCandidates,
            emptyMessage = null,
            onSelectSwap = onSelectSwap,
        )
    }
    HorizontalDivider()
    OutlinedButton(
        onClick = onOpenFullLibrary,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinSize)
            .testTag("swap_browse_library_${group.exerciseOrder}"),
    ) { Text(text = "Browse & Search Full Library", style = MaterialTheme.typography.labelLarge) }
}

/**
 * Always-available inline custom exercise toggle and creation form inside [EquivalentSwapPicker]
 * so both Beginner and Advanced athletes can add an unlisted movement with category during a swap.
 *
 * @param group Active [ActiveExerciseGroup] being replaced.
 * @param showInlineCustomCreator Whether the inline custom-exercise form is expanded.
 * @param onToggleInlineCustom Callback toggling [showInlineCustomCreator].
 * @param onCreateAndSwapCustomExercise Callback creating and swapping to a custom exercise.
 */
@Composable
private fun InlineCustomSwapSection(
    group: ActiveExerciseGroup,
    showInlineCustomCreator: Boolean,
    onToggleInlineCustom: () -> Unit,
    onCreateAndSwapCustomExercise: (String, MovementPattern, Boolean) -> Unit,
) {
    HorizontalDivider()
    OutlinedButton(
        onClick = onToggleInlineCustom,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinSize)
            .testTag("swap_toggle_custom_${group.exerciseOrder}"),
    ) {
        Text(
            text = if (showInlineCustomCreator) "Hide Custom Swap" else "+ Create Custom & Swap",
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (showInlineCustomCreator) {
        InlineCustomSwapForm(
            exerciseOrder = group.exerciseOrder,
            initialPattern = group.movementPattern,
            onSubmit = onCreateAndSwapCustomExercise,
        )
    }
}

/**
 * Compact inline custom exercise creator inside [AdvancedSwapExtensionsSection] enabling athletes
 * to name, tag, and swap directly without leaving the active card.
 *
 * @param exerciseOrder 0-based order of the active exercise group being replaced.
 * @param initialPattern Default [MovementPattern] pre-selected from the swapped group.
 * @param onSubmit Callback invoked with `(name, movementPattern, isTimedDefault)` on submit.
 */
@Composable
private fun InlineCustomSwapForm(
    exerciseOrder: Int,
    initialPattern: MovementPattern,
    onSubmit: (String, MovementPattern, Boolean) -> Unit,
) {
    var customName by rememberSaveable(exerciseOrder, initialPattern) { mutableStateOf("") }
    var selectedPattern by rememberSaveable(exerciseOrder, initialPattern) { mutableStateOf(initialPattern) }
    var isTimed by rememberSaveable(exerciseOrder, initialPattern) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag("swap_custom_form_$exerciseOrder"),
    ) {
        Column(modifier = Modifier.padding(InlineGap), verticalArrangement = Arrangement.spacedBy(InlineGap)) {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                label = { Text("Custom Exercise Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("swap_custom_name_input_$exerciseOrder"),
            )
            InlineCustomSwapPatternStrip(
                exerciseOrder = exerciseOrder,
                selectedPattern = selectedPattern,
                onSelectPattern = { selectedPattern = it },
            )
            InlineCustomSwapSubmitRow(
                exerciseOrder = exerciseOrder,
                customName = customName,
                isTimed = isTimed,
                onToggleTimed = { isTimed = !isTimed },
                onSubmit = {
                    val submittedName = customName
                    customName = ""
                    onSubmit(submittedName, selectedPattern, isTimed)
                },
            )
        }
    }
}

/**
 * Horizontally scrollable [MovementPattern] selector chips inside [InlineCustomSwapForm].
 *
 * @param exerciseOrder 0-based exercise order used to scope test tags.
 * @param selectedPattern Currently selected [MovementPattern].
 * @param onSelectPattern Callback invoked when a pattern chip is tapped.
 */
@Composable
private fun InlineCustomSwapPatternStrip(
    exerciseOrder: Int,
    selectedPattern: MovementPattern,
    onSelectPattern: (MovementPattern) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        MovementPattern.entries.forEach { pattern ->
            FilterChip(
                selected = selectedPattern == pattern,
                onClick = { onSelectPattern(pattern) },
                label = { Text(pattern.displayLabel) },
                modifier = Modifier.testTag("swap_custom_pattern_${exerciseOrder}_${pattern.name}"),
            )
        }
    }
}

/**
 * Timed-mode chip and `"Create & Swap"` primary submit button inside [InlineCustomSwapForm].
 *
 * @param exerciseOrder 0-based exercise order used to scope test tags.
 * @param customName Current entered exercise name controlling button enablement.
 * @param isTimed Whether the custom exercise defaults to timed intervals.
 * @param onToggleTimed Callback toggling [isTimed].
 * @param onSubmit Callback invoked when `"Create & Swap"` is clicked.
 */
@Composable
private fun InlineCustomSwapSubmitRow(
    exerciseOrder: Int,
    customName: String,
    isTimed: Boolean,
    onToggleTimed: () -> Unit,
    onSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        FilterChip(
            selected = isTimed,
            onClick = onToggleTimed,
            label = { Text(if (isTimed) "Timed (sec)" else "Reps") },
            modifier = Modifier.testTag("swap_custom_timed_chip_$exerciseOrder"),
        )
        Spacer(modifier = Modifier.weight(FLEX_WEIGHT))
        Button(
            onClick = onSubmit,
            enabled = customName.isNotBlank(),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("swap_custom_submit_$exerciseOrder"),
        ) { Text(text = "Create & Swap") }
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
        border = BorderStroke(HairlineBorderWidth, semantics.alertAccent.copy(alpha = ACTIVE_SET_BORDER_ALPHA)),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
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
 * @param isBodyweightGroup `true` when sets collapse `0 lb` into a bodyweight toggle chip by default.
 * @param editingSetId Primary key of the set row whose inline keypad is open, or `null`.
 * @param weightDraft Current text draft inside the open inline weight field.
 * @param repsDraft Current text draft inside the open inline reps/seconds field.
 * @param revealedLoadSetIds Set IDs whose load stepper has been explicitly revealed via `+ Load`.
 * @param onWeightDraftChange Callback updating [weightDraft] when typed.
 * @param onRepsDraftChange Callback updating [repsDraft] when typed.
 * @param onRevealLoad Callback revealing load controls for a bodyweight set ID.
 * @param onToggleInlineEditor Callback opening or closing the inline editor for a target set.
 * @param onApplyInlineEditor Callback committing pending inline edits and closing the editor.
 * @param onToggleSetCompleted Callback flushing pending inline edits and toggling set completion.
 * @param onSelectRir Callback flushing pending inline edits and recording/completing RIR.
 * @param callbacks [StrengthLoggerCallbacks] handling remaining set mutations.
 */
@Composable
private fun ExerciseSetsColumn(
    group: ActiveExerciseGroup,
    isBodyweightGroup: Boolean,
    editingSetId: Long?,
    weightDraft: String,
    repsDraft: String,
    revealedLoadSetIds: Set<Long>,
    onWeightDraftChange: (String) -> Unit,
    onRepsDraftChange: (String) -> Unit,
    onRevealLoad: (Long) -> Unit,
    onToggleInlineEditor: (LoggedStrengthSet) -> Unit,
    onApplyInlineEditor: () -> Unit,
    onToggleSetCompleted: (Long) -> Unit,
    onSelectRir: (Long, Int) -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val canRemoveSet = group.sets.size > MIN_SETS_PER_EXERCISE
    val isAssisted = StrengthContinuityEngine.isAssistedMovement(group.exerciseId, group.exerciseName)
    val activeRirSetId = remember(group.sets) {
        group.sets.firstOrNull { !it.isCompleted && !it.isTimedSet && it.setType != SetType.WARMUP }?.setId
    }
    var expandedCompletedRirSetId by remember(group.exerciseOrder, group.exerciseId) {
        mutableStateOf<Long?>(null)
    }

    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        group.sets.forEachIndexed { index, set ->
            if (index > FIRST_EXERCISE_INDEX) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val hideZeroWeight = isSetLoadHidden(set, isBodyweightGroup, revealedLoadSetIds)
            val isActiveRirSet = !set.isCompleted && set.setId == activeRirSetId
            val isCompletedRirExpanded = set.isCompleted && expandedCompletedRirSetId == set.setId
            StrengthSetRow(
                set = set,
                canRemoveSet = canRemoveSet,
                hideZeroWeight = hideZeroWeight,
                isAssisted = isAssisted,
                isActiveRirSet = isActiveRirSet,
                isCompletedRirExpanded = isCompletedRirExpanded,
                isInlineEditorOpen = editingSetId == set.setId,
                weightDraft = weightDraft,
                repsDraft = repsDraft,
                onWeightDraftChange = onWeightDraftChange,
                onRepsDraftChange = onRepsDraftChange,
                onRevealLoad = { onRevealLoad(set.setId) },
                onToggleInlineEditor = { onToggleInlineEditor(set) },
                onApplyInlineEditor = onApplyInlineEditor,
                onToggleCompletedRir = {
                    expandedCompletedRirSetId = if (expandedCompletedRirSetId == set.setId) null else set.setId
                },
                onToggleSetCompleted = { setId ->
                    if (expandedCompletedRirSetId == setId) {
                        expandedCompletedRirSetId = null
                    }
                    onToggleSetCompleted(setId)
                },
                onSelectRir = { setId, rir ->
                    if (expandedCompletedRirSetId == setId) {
                        expandedCompletedRirSetId = null
                    }
                    onSelectRir(setId, rir)
                },
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Returns `true` when [set] should hide its `0 lb` load stepper behind a `"Bodyweight"` + `"+ Load"` chip.
 *
 * @param set Target [LoggedStrengthSet] row.
 * @param isBodyweightGroup `true` when the parent exercise or circuit defaults to bodyweight.
 * @param revealedLoadSetIds Set IDs whose load stepper has been explicitly revealed.
 */
private fun isSetLoadHidden(
    set: LoggedStrengthSet,
    isBodyweightGroup: Boolean,
    revealedLoadSetIds: Set<Long>,
): Boolean {
    val isLoadRevealed = set.setId in revealedLoadSetIds || set.weightLbs > ZERO_WEIGHT_LBS
    return set.weightLbs == ZERO_WEIGHT_LBS && (isBodyweightGroup || set.isTimedSet) && !isLoadRevealed
}

/**
 * Builds a [PendingInlineSetEdit] from [weightDraft] and [repsDraft] when [editingSet] has valid
 * modified values, returning `null` if nothing changed or no editor is open.
 *
 * @param editingSet Currently edited [LoggedStrengthSet], or `null`.
 * @param hideZeroWeight `true` when weight input is hidden for a bodyweight movement.
 * @param weightDraft Text currently entered in the inline weight input field.
 * @param repsDraft Text currently entered in the inline reps/seconds input field.
 */
private fun buildPendingInlineSetEdit(
    editingSet: LoggedStrengthSet?,
    hideZeroWeight: Boolean,
    weightDraft: String,
    repsDraft: String,
): PendingInlineSetEdit? {
    if (editingSet == null) return null
    val pendingWeight = if (hideZeroWeight) {
        null
    } else {
        weightDraft.trim().toDoubleOrNull()?.takeIf { exact ->
            exact.isFinite() && exact != editingSet.weightLbs
        }
    }
    val pendingReps = repsDraft.trim().toIntOrNull()?.takeIf { exact ->
        exact != editingSet.repsOrSeconds
    }
    if (pendingWeight == null && pendingReps == null) return null
    return PendingInlineSetEdit(
        setId = editingSet.setId,
        weightLbs = pendingWeight,
        repsOrSeconds = pendingReps,
    )
}

/**
 * Commits non-null fields of [pendingEdit] through [StrengthLoggerCallbacks.onSetExactWeight] and
 * [StrengthLoggerCallbacks.onSetExactRepsOrSeconds] for standalone preview/test callers.
 *
 * @param pendingEdit Pending inline keypad edits, or `null` when nothing changed.
 * @param callbacks [StrengthLoggerCallbacks] dispatching exact set field updates.
 */
private fun flushPendingInlineEditFallback(
    pendingEdit: PendingInlineSetEdit?,
    callbacks: StrengthLoggerCallbacks,
) {
    if (pendingEdit == null) return
    pendingEdit.weightLbs?.let { exactLbs -> callbacks.onSetExactWeight(pendingEdit.setId, exactLbs) }
    pendingEdit.repsOrSeconds?.let { exactReps ->
        callbacks.onSetExactRepsOrSeconds(pendingEdit.setId, exactReps)
    }
}

/**
 * Dispatches set completion through the sequential draft-aware ViewModel callback when available,
 * falling back to flushing exact edits before [StrengthLoggerCallbacks.onToggleSetCompleted].
 *
 * @param setId Primary key of the set being marked done/undone.
 * @param pendingEdit Unapplied inline keypad edits to commit sequentially beforehand.
 * @param callbacks [StrengthLoggerCallbacks] supplying completion and exact-edit handlers.
 */
private fun dispatchToggleCompletedWithPending(
    setId: Long,
    pendingEdit: PendingInlineSetEdit?,
    callbacks: StrengthLoggerCallbacks,
) {
    val draftAware = callbacks.onToggleSetCompletedWithDraft
    if (draftAware != null) {
        draftAware(setId, pendingEdit)
    } else {
        flushPendingInlineEditFallback(pendingEdit, callbacks)
        callbacks.onToggleSetCompleted(setId)
    }
}

/**
 * Dispatches 1-tap RIR selection through the sequential draft-aware ViewModel callback when
 * available, falling back to flushing exact edits before [StrengthLoggerCallbacks.onSelectRir].
 *
 * @param setId Primary key of the rated set.
 * @param rir Selected Reps-in-Reserve (`0..4`).
 * @param pendingEdit Unapplied inline keypad edits to commit sequentially beforehand.
 * @param callbacks [StrengthLoggerCallbacks] supplying RIR and exact-edit handlers.
 */
private fun dispatchSelectRirWithPending(
    setId: Long,
    rir: Int,
    pendingEdit: PendingInlineSetEdit?,
    callbacks: StrengthLoggerCallbacks,
) {
    val draftAware = callbacks.onSelectRirWithDraft
    if (draftAware != null) {
        draftAware(setId, rir, pendingEdit)
    } else {
        flushPendingInlineEditFallback(pendingEdit, callbacks)
        callbacks.onSelectRir(setId, rir)
    }
}

/**
 * Dispatches `+ Add Set` through the sequential draft-aware ViewModel callback when available,
 * falling back to flushing exact edits before [StrengthLoggerCallbacks.onAddSet].
 *
 * @param exerciseOrder 0-based exercise block index receiving the new set.
 * @param pendingEdit Unapplied inline keypad edits to commit sequentially beforehand.
 * @param callbacks [StrengthLoggerCallbacks] supplying add-set and exact-edit handlers.
 */
private fun dispatchAddSetWithPending(
    exerciseOrder: Int,
    pendingEdit: PendingInlineSetEdit?,
    callbacks: StrengthLoggerCallbacks,
) {
    val draftAware = callbacks.onAddSetWithDraft
    if (draftAware != null) {
        draftAware(exerciseOrder, pendingEdit)
    } else {
        flushPendingInlineEditFallback(pendingEdit, callbacks)
        callbacks.onAddSet(exerciseOrder)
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
 * quiet scannable completed rows, and an expanded `Reps left` (`0..4`) strip strictly on the
 * active/current set (or when explicitly opened for editing).
 *
 * @param set [LoggedStrengthSet] state for this row.
 * @param canRemoveSet `true` when the parent exercise has more than one set.
 * @param hideZeroWeight `true` when `0 lb` should collapse into a `"Bodyweight"` + `"+ Load"` chip.
 * @param isAssisted `true` when the exercise uses counterweight assistance (`"lb assist"`).
 * @param isActiveRirSet `true` when this uncompleted working/top set is the current active set.
 * @param isCompletedRirExpanded `true` when a completed set's RIR chip strip was tapped open.
 * @param isInlineEditorOpen `true` when the direct keypad & `±2.5 lb` micro-load editor is expanded.
 * @param weightDraft Current text draft inside the open inline weight field.
 * @param repsDraft Current text draft inside the open inline reps/seconds field.
 * @param onWeightDraftChange Callback updating [weightDraft] when typed.
 * @param onRepsDraftChange Callback updating [repsDraft] when typed.
 * @param onRevealLoad Callback revealing weight controls for a bodyweight set.
 * @param onToggleInlineEditor Callback toggling the direct keypad editor for this set.
 * @param onApplyInlineEditor Callback committing pending edits and closing the direct keypad editor.
 * @param onToggleCompletedRir Callback toggling the RIR strip on a completed set for edits.
 * @param onToggleSetCompleted Callback flushing open inline drafts and toggling completion.
 * @param onSelectRir Callback flushing open inline drafts and assigning/completing RIR.
 * @param callbacks [StrengthLoggerCallbacks] dispatching remaining set interactions.
 */
@Composable
private fun StrengthSetRow(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    hideZeroWeight: Boolean,
    isAssisted: Boolean,
    isActiveRirSet: Boolean,
    isCompletedRirExpanded: Boolean,
    isInlineEditorOpen: Boolean,
    weightDraft: String,
    repsDraft: String,
    onWeightDraftChange: (String) -> Unit,
    onRepsDraftChange: (String) -> Unit,
    onRevealLoad: () -> Unit,
    onToggleInlineEditor: () -> Unit,
    onApplyInlineEditor: () -> Unit,
    onToggleCompletedRir: () -> Unit,
    onToggleSetCompleted: (Long) -> Unit,
    onSelectRir: (Long, Int) -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val semantics = FitThemeTokens.semanticColors
    val isQuietCompleted = set.isCompleted && !isInlineEditorOpen
    val rowContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SetStripHorizontalPadding, vertical = SetStripVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(SetRowSpacing),
        ) {
            if (isQuietCompleted) {
                QuietCompletedSetTabularContent(
                    set = set,
                    canRemoveSet = canRemoveSet,
                    hideZeroWeight = hideZeroWeight,
                    isAssisted = isAssisted,
                    isCompletedRirExpanded = isCompletedRirExpanded,
                    onRevealLoad = onRevealLoad,
                    onToggleInlineEditor = onToggleInlineEditor,
                    onToggleCompletedRir = onToggleCompletedRir,
                    onToggleSetCompleted = onToggleSetCompleted,
                    onSelectRir = onSelectRir,
                    callbacks = callbacks,
                )
            } else {
                SetHeaderAndCompletionRow(
                    set = set,
                    canRemoveSet = canRemoveSet,
                    onToggleSetCompleted = onToggleSetCompleted,
                    callbacks = callbacks,
                )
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
                        weightDraft = weightDraft,
                        repsDraft = repsDraft,
                        onWeightDraftChange = onWeightDraftChange,
                        onRepsDraftChange = onRepsDraftChange,
                        onAdjustWeight = callbacks.onAdjustWeight,
                        onApply = onApplyInlineEditor,
                    )
                }
                if (!set.isTimedSet && set.setType != SetType.WARMUP) {
                    if (isActiveRirSet || isInlineEditorOpen) {
                        SetRirSelectorRow(
                            setId = set.setId,
                            selectedRir = set.rir,
                            targetRir = set.targetRir,
                            isCompleted = set.isCompleted,
                            onSelectRir = onSelectRir,
                        )
                    } else if (set.targetRir != null) {
                        Text(
                            text = "Target: RIR ${set.targetRir}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("rir_queued_target_${set.setId}"),
                        )
                    }
                }
            }
        }
    }

    if (isActiveRirSet) {
        Surface(
            shape = RoundedCornerShape(NestedCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(HairlineBorderWidth, semantics.coachAccent.copy(alpha = ACTIVE_SET_BORDER_ALPHA)),
            tonalElevation = ZeroElevation,
            shadowElevation = ZeroElevation,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.padding(horizontal = SetStripHorizontalPadding)) {
                rowContent()
            }
        }
    } else {
        rowContent()
    }
}

/**
 * Quiet, scannable tabular row for a completed [LoggedStrengthSet] collapsing steppers and the
 * 5-chip RIR strip while keeping load, reps, RIR, and `Done ✓` tappable at `48.dp` targets.
 *
 * @param set Completed [LoggedStrengthSet] to display.
 * @param canRemoveSet Whether `"remove_set_${set.setId}"` should be shown.
 * @param hideZeroWeight `true` when `0 lb` should render `"Bodyweight"` + `"+ Load"`.
 * @param isAssisted `true` when counterweight assistance applies (`"lb assist"`).
 * @param isCompletedRirExpanded `true` when the athlete tapped the RIR chip to adjust RIR.
 * @param onRevealLoad Callback revealing load controls for a bodyweight set.
 * @param onToggleInlineEditor Callback opening the direct keypad editor.
 * @param onToggleCompletedRir Callback toggling the expanded RIR strip on this completed set.
 * @param onToggleSetCompleted Callback toggling set completion.
 * @param onSelectRir Callback assigning RIR on this set.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set-type and remove actions.
 */
@Composable
private fun QuietCompletedSetTabularContent(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    hideZeroWeight: Boolean,
    isAssisted: Boolean,
    isCompletedRirExpanded: Boolean,
    onRevealLoad: () -> Unit,
    onToggleInlineEditor: () -> Unit,
    onToggleCompletedRir: () -> Unit,
    onToggleSetCompleted: (Long) -> Unit,
    onSelectRir: (Long, Int) -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    val semantics = FitThemeTokens.semanticColors
    val weightUnit = if (isAssisted) "lb assist" else "lb"
    val weightText = "${StrengthMetrics.formatWeightLabel(set.weightLbs)} $weightUnit"
    val targetText = if (set.isTimedSet) "${set.repsOrSeconds}s" else "${set.repsOrSeconds} reps"

    SetHeaderAndCompletionRow(
        set = set,
        canRemoveSet = canRemoveSet,
        onToggleSetCompleted = onToggleSetCompleted,
        callbacks = callbacks,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        if (hideZeroWeight) {
            BodyweightLoadToggleCell(
                setId = set.setId,
                onRevealLoad = onRevealLoad,
            )
        } else {
            Surface(
                onClick = onToggleInlineEditor,
                shape = RoundedCornerShape(NestedCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinSize)
                    .testTag("weight_cell_${set.setId}"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = BadgeHorizontalPadding),
                ) {
                    Text(
                        text = weightText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = SINGLE_LINE,
                    )
                }
            }
        }
        Text(
            text = "×",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            onClick = onToggleInlineEditor,
            shape = RoundedCornerShape(NestedCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("reps_cell_${set.setId}"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = BadgeHorizontalPadding),
            ) {
                Text(
                    text = targetText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = SINGLE_LINE,
                )
            }
        }
        Spacer(modifier = Modifier.weight(FLEX_WEIGHT))
        if (!set.isTimedSet && set.setType != SetType.WARMUP) {
            val rirLabel = set.rir?.let { "RIR $it" } ?: "Set RIR"
            val rirContainer = when (set.rir) {
                StrengthMetrics.MIN_RIR -> semantics.alertContainer
                null -> MaterialTheme.colorScheme.surfaceContainerLow
                else -> semantics.zoneContainer
            }
            val rirContent = when (set.rir) {
                StrengthMetrics.MIN_RIR -> semantics.onAlertContainer
                null -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> semantics.onZoneContainer
            }
            Surface(
                onClick = onToggleCompletedRir,
                shape = RoundedCornerShape(BadgeCornerRadius),
                color = rirContainer,
                contentColor = rirContent,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinSize)
                    .testTag("completed_rir_badge_${set.setId}"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = BadgeHorizontalPadding),
                ) {
                    Text(
                        text = rirLabel,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = SINGLE_LINE,
                    )
                }
            }
        }
    }
    if (isCompletedRirExpanded && !set.isTimedSet && set.setType != SetType.WARMUP) {
        SetRirSelectorRow(
            setId = set.setId,
            selectedRir = set.rir,
            targetRir = set.targetRir,
            isCompleted = set.isCompleted,
            onSelectRir = onSelectRir,
        )
    }
}

/**
 * Top line of a [StrengthSetRow] containing the `W/T/B` cycle chip, set label, suppressed warm-up
 * 1RM caption, completion toggle button, and conditional remove button.
 *
 * @param set [LoggedStrengthSet] rendered on this row.
 * @param canRemoveSet Whether `"remove_set_${set.setId}"` should be shown.
 * @param onToggleSetCompleted Callback flushing open inline drafts and toggling set completion.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set-type and remove events.
 */
@Composable
private fun SetHeaderAndCompletionRow(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    onToggleSetCompleted: (Long) -> Unit,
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
        SetCompletionAndRemoveButtons(set, canRemoveSet, onToggleSetCompleted, callbacks.onRemoveSet)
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
        OutlinedButton(
            onClick = { onToggleCompleted(set.setId) },
            contentPadding = compactPadding,
            border = BorderStroke(HairlineBorderWidth, semantics.zoneAccent),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = semantics.zoneContainer.copy(alpha = COMPLETED_DONE_CONTAINER_ALPHA),
                contentColor = semantics.onZoneContainer,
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
    val weightUnit = if (isAssisted) ASSISTED_WEIGHT_UNIT else STANDARD_WEIGHT_UNIT
    val weightText = "${StrengthMetrics.formatWeightLabel(set.weightLbs)} $weightUnit"
    val targetText = if (set.isTimedSet) "${set.repsOrSeconds}s" else "${set.repsOrSeconds} reps"
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackVertically = shouldStackLoadAndRepsSteppers(
            availableWidth = maxWidth,
            hideZeroWeight = hideZeroWeight,
            isAssisted = isAssisted,
            weightText = weightText,
            targetText = targetText,
        )
        if (stackVertically) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SetRowSpacing),
            ) {
                LoadControlCell(
                    setId = set.setId,
                    weightText = weightText,
                    hideZeroWeight = hideZeroWeight,
                    onRevealLoad = onRevealLoad,
                    onToggleInlineEditor = onToggleInlineEditor,
                    onAdjustWeight = onAdjustWeight,
                    modifier = Modifier.fillMaxWidth(),
                )
                RepsStepperCell(
                    setId = set.setId,
                    targetText = targetText,
                    onToggleInlineEditor = onToggleInlineEditor,
                    onAdjustRepsOrSeconds = onAdjustRepsOrSeconds,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TightGap),
            ) {
                LoadControlCell(
                    setId = set.setId,
                    weightText = weightText,
                    hideZeroWeight = hideZeroWeight,
                    onRevealLoad = onRevealLoad,
                    onToggleInlineEditor = onToggleInlineEditor,
                    onAdjustWeight = onAdjustWeight,
                    modifier = Modifier.weight(HALF_ROW_WEIGHT),
                )
                RepsStepperCell(
                    setId = set.setId,
                    targetText = targetText,
                    onToggleInlineEditor = onToggleInlineEditor,
                    onAdjustRepsOrSeconds = onAdjustRepsOrSeconds,
                    modifier = Modifier.weight(HALF_ROW_WEIGHT),
                )
            }
        }
    }
}

/**
 * Returns `true` when [SetLoadAndRepsStepperRow] should stack load and repetition controls into
 * two full-width rows instead of a 50/50 split row. Assisted counterweight labels (`"lb assist"`)
 * always stack so tapping `±5` never jumps rows mid-adjustment and the full unit remains readable,
 * while non-assisted rows stack dynamically whenever measured text exceeds half-row stepper bounds.
 *
 * @param availableWidth Maximum horizontal [Dp] allotted to [SetLoadAndRepsStepperRow].
 * @param hideZeroWeight `true` when the load cell renders `"Bodyweight"` + `"+ Load"`.
 * @param isAssisted `true` when the exercise uses counterweight assistance (`"lb assist"`).
 * @param weightText Formatted load label (`"40 lb assist"` or `"167.5 lb"`).
 * @param targetText Formatted repetition or duration label (`"8 reps"` or `"45s"`).
 */
@Composable
private fun shouldStackLoadAndRepsSteppers(
    availableWidth: Dp,
    hideZeroWeight: Boolean,
    isAssisted: Boolean,
    weightText: String,
    targetText: String,
): Boolean {
    if (isAssisted) return true
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val buttonStyle = MaterialTheme.typography.labelMedium
    val valueStyle = buttonStyle.copy(fontWeight = FontWeight.SemiBold)
    val halfRowPx = with(density) { ((availableWidth - TightGap) / STEPPER_COLUMN_COUNT).toPx() }
    val leftFits = if (hideZeroWeight) {
        val labelWidth = textMeasurer.measure(BODYWEIGHT_CELL_LABEL, buttonStyle).size.width
        val buttonTextWidth = textMeasurer.measure(ADD_LOAD_BUTTON_LABEL, buttonStyle).size.width
        val addButtonWidth = buttonTextWidth + with(density) { InlineGap.toPx() * HORIZONTAL_PADDING_SIDES }
        val totalLeftPx = labelWidth + with(density) { TightGap.toPx() } + addButtonWidth
        totalLeftPx <= halfRowPx
    } else {
        doesStepperFitWidth(
            textMeasurer = textMeasurer,
            density = density,
            minusLabel = WEIGHT_MINUS_LABEL,
            valueLabel = weightText,
            plusLabel = WEIGHT_PLUS_LABEL,
            buttonStyle = buttonStyle,
            valueStyle = valueStyle,
            maxWidthPx = halfRowPx,
        )
    }
    val rightFits = doesStepperFitWidth(
        textMeasurer = textMeasurer,
        density = density,
        minusLabel = REPS_MINUS_LABEL,
        valueLabel = targetText,
        plusLabel = REPS_PLUS_LABEL,
        buttonStyle = buttonStyle,
        valueStyle = valueStyle,
        maxWidthPx = halfRowPx,
    )
    return !leftFits || !rightFits
}

/**
 * Measures whether a [CompactMetricStepper] with [minusLabel], [valueLabel], and [plusLabel]
 * fits inside [maxWidthPx] without clipping [valueLabel].
 *
 * @param textMeasurer Compose [TextMeasurer] configured for current font scale and density.
 * @param density Active [Density] converting `dp` chrome dimensions to pixels.
 * @param minusLabel Decrement button text (`"−5"` or `"−1"`).
 * @param valueLabel Center value text (`"167.5 lb"` or `"8 reps"`).
 * @param plusLabel Increment button text (`"+5"` or `"+1"`).
 * @param buttonStyle Typography style applied to decrement and increment button labels.
 * @param valueStyle Typography style applied to the center value label.
 * @param maxWidthPx Maximum horizontal pixel budget for the stepper.
 */
private fun doesStepperFitWidth(
    textMeasurer: TextMeasurer,
    density: Density,
    minusLabel: String,
    valueLabel: String,
    plusLabel: String,
    buttonStyle: TextStyle,
    valueStyle: TextStyle,
    maxWidthPx: Float,
): Boolean {
    val minTouchPx = with(density) { TouchTargetMinSize.toPx() }
    val compactPadTotalPx = with(density) { CompactButtonHorizontalPadding.toPx() * HORIZONTAL_PADDING_SIDES }
    val tightGapTotalPx = with(density) { TightGap.toPx() * HORIZONTAL_PADDING_SIDES }
    val minusWidthPx = maxOf(minTouchPx, textMeasurer.measure(minusLabel, buttonStyle).size.width + compactPadTotalPx)
    val plusWidthPx = maxOf(minTouchPx, textMeasurer.measure(plusLabel, buttonStyle).size.width + compactPadTotalPx)
    val valueTextWidthPx = textMeasurer.measure(valueLabel, valueStyle).size.width.toFloat()
    val requiredPx = minusWidthPx + plusWidthPx + tightGapTotalPx + compactPadTotalPx + valueTextWidthPx
    return requiredPx <= maxWidthPx
}

/**
 * Renders either [BodyweightLoadToggleCell] or the `±5 lb` load [CompactMetricStepper] for a set.
 *
 * @param setId Unique identifier of the set row.
 * @param weightText Formatted load label (`"40 lb assist"` or `"167.5 lb"`).
 * @param hideZeroWeight `true` to collapse `0 lb` behind `"Bodyweight"` + `"+ Load"`.
 * @param onRevealLoad Callback revealing the load stepper for a bodyweight movement.
 * @param onToggleInlineEditor Callback opening or closing the direct keypad & `±2.5 lb` row.
 * @param onAdjustWeight Callback invoked with `(setId, deltaLbs)`.
 * @param modifier [Modifier] sizing this cell within a row or stacked column.
 */
@Composable
private fun LoadControlCell(
    setId: Long,
    weightText: String,
    hideZeroWeight: Boolean,
    onRevealLoad: () -> Unit,
    onToggleInlineEditor: () -> Unit,
    onAdjustWeight: (Long, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hideZeroWeight) {
        BodyweightLoadToggleCell(
            setId = setId,
            onRevealLoad = onRevealLoad,
            modifier = modifier,
        )
    } else {
        CompactMetricStepper(
            minusLabel = WEIGHT_MINUS_LABEL,
            valueLabel = weightText,
            plusLabel = WEIGHT_PLUS_LABEL,
            minusTag = "weight_minus_$setId",
            valueTag = "weight_cell_$setId",
            plusTag = "weight_plus_$setId",
            onMinus = { onAdjustWeight(setId, -WEIGHT_STEP_LBS) },
            onValueClick = onToggleInlineEditor,
            onPlus = { onAdjustWeight(setId, WEIGHT_STEP_LBS) },
            modifier = modifier,
        )
    }
}

/**
 * Renders the `±1` repetition or duration [CompactMetricStepper] for a set.
 *
 * @param setId Unique identifier of the set row.
 * @param targetText Formatted repetition or duration label (`"8 reps"` or `"45s"`).
 * @param onToggleInlineEditor Callback opening or closing the direct keypad & `±2.5 lb` row.
 * @param onAdjustRepsOrSeconds Callback invoked with `(setId, deltaCount)`.
 * @param modifier [Modifier] sizing this cell within a row or stacked column.
 */
@Composable
private fun RepsStepperCell(
    setId: Long,
    targetText: String,
    onToggleInlineEditor: () -> Unit,
    onAdjustRepsOrSeconds: (Long, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompactMetricStepper(
        minusLabel = REPS_MINUS_LABEL,
        valueLabel = targetText,
        plusLabel = REPS_PLUS_LABEL,
        minusTag = "reps_minus_$setId",
        valueTag = "reps_cell_$setId",
        plusTag = "reps_plus_$setId",
        onMinus = { onAdjustRepsOrSeconds(setId, -REP_OR_SECOND_STEP) },
        onValueClick = onToggleInlineEditor,
        onPlus = { onAdjustRepsOrSeconds(setId, REP_OR_SECOND_STEP) },
        modifier = modifier,
    )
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
            text = BODYWEIGHT_CELL_LABEL,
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
            Text(text = ADD_LOAD_BUTTON_LABEL, style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE)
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
                    softWrap = false,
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
 * @param weightDraft Current text draft inside the weight input field.
 * @param repsDraft Current text draft inside the reps/seconds input field.
 * @param onWeightDraftChange Callback updating [weightDraft] when typed.
 * @param onRepsDraftChange Callback updating [repsDraft] when typed.
 * @param onAdjustWeight Callback adjusting load by `±2.5 lb`.
 * @param onApply Callback committing pending edits and closing the inline editor.
 */
@Composable
private fun InlineExactSetEditorRow(
    set: LoggedStrengthSet,
    hideZeroWeight: Boolean,
    weightDraft: String,
    repsDraft: String,
    onWeightDraftChange: (String) -> Unit,
    onRepsDraftChange: (String) -> Unit,
    onAdjustWeight: (Long, Double) -> Unit,
    onApply: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier.fillMaxWidth().testTag("inline_set_editor_${set.setId}"),
    ) {
        Column(modifier = Modifier.padding(InlineGap), verticalArrangement = Arrangement.spacedBy(InlineGap)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
                if (!hideZeroWeight) {
                    OutlinedTextField(
                        value = weightDraft,
                        onValueChange = onWeightDraftChange,
                        label = { Text("Weight (lb)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(FLEX_WEIGHT).testTag("weight_input_${set.setId}"),
                    )
                }
                OutlinedTextField(
                    value = repsDraft,
                    onValueChange = onRepsDraftChange,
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
                    onClick = onApply,
                    modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("apply_exact_set_${set.setId}"),
                ) { Text(text = "Apply", maxLines = SINGLE_LINE) }
            }
        }
    }
}

/**
 * Compact high-contrast `Reps left` (`0..4`) chip selector rendered for non-timed working and top
 * sets, showing a Cobalt dashed outline and centered target dot beneath [targetRir] only while
 * uncompleted and [selectedRir] is `null`, Coral on logged `RIR 0`, and Emerald on logged `RIR 1..4`.
 *
 * @param setId Unique identifier of the set row.
 * @param selectedRir Currently logged RIR (`0..4`), or `null` if unset.
 * @param targetRir Optional prescribed target Reps-in-Reserve (`0..4`) highlighted with a dashed outline and target dot.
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
                val targetSemanticsModifier = if (isTargetHighlight) {
                    Modifier.semantics { stateDescription = "Target" }
                } else {
                    Modifier
                }
                FilterChip(
                    selected = selectedRir == rir,
                    onClick = { onSelectRir(setId, rir) },
                    colors = chipColors,
                    border = chipBorder,
                    label = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(RirLabelDotSpacing),
                        ) {
                            Text(
                                text = rir.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isTargetHighlight || selectedRir == rir) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Medium
                                },
                                maxLines = SINGLE_LINE,
                                softWrap = false,
                                textAlign = TextAlign.Center,
                            )
                            if (isTargetHighlight) {
                                Box(
                                    modifier = Modifier
                                        .size(RirTargetDotSize)
                                        .clip(CircleShape)
                                        .background(semantics.coachAccent)
                                        .testTag("rir_target_dot_${setId}_$rir"),
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(FLEX_WEIGHT)
                        .defaultMinSize(minHeight = TouchTargetMinSize)
                        .then(dashedBorderModifier)
                        .then(targetSemanticsModifier)
                        .testTag("rir_${setId}_$rir"),
                )
            }
        }
    }
}

/**
 * Bottom controls of [ActiveStrengthWorkoutCard] containing `+ Add Exercise`, session notes input,
 * and Finish / Discard buttons.
 *
 * @param sessionId Stable session identifier scoping local IME draft state across sessions.
 * @param notes Current workout session notes text.
 * @param availableExercises Exercise library shown inside [ExercisePickerSheet] when [showAddPicker] is `true`.
 * @param showAddPicker Whether the modal [ExercisePickerSheet] is open.
 * @param onOpenAddPicker Callback opening [ExercisePickerSheet].
 * @param onDismissAddPicker Callback closing [ExercisePickerSheet].
 * @param showFinishTemplatePrompt Whether the screen-level finish template dialog is open.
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
                onCreateCustomExercise = { name, pattern, isTimed ->
                    callbacks.onCreateAndAddCustomExercise(name, pattern, isTimed)
                    onDismissAddPicker()
                },
                customSubmitLabel = "Create & Add",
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
        SessionFinishAndDiscardRow(
            finishEnabled = !showFinishTemplatePrompt,
            onRequestFinish = callbacks.onRequestFinish,
            onRequestDiscard = onRequestDiscard,
        )
    }
}

/**
 * Primary `"Finish Workout"` and secondary `"Discard"` action row at the bottom of the logger.
 *
 * @param finishEnabled Whether `"Finish Workout"` accepts taps (disabled while the finish modal is open).
 * @param onRequestFinish Callback invoked when `"Finish Workout"` is clicked.
 * @param onRequestDiscard Callback invoked when `"Discard"` is clicked to open confirmation.
 */
@Composable
private fun SessionFinishAndDiscardRow(
    finishEnabled: Boolean,
    onRequestFinish: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
        Button(
            onClick = onRequestFinish,
            enabled = finishEnabled,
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
                showFinishTemplatePrompt = false,
            )
        }
    }
}
