package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.RestTimerState
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.ui.theme.FitTheme
import kotlin.math.roundToInt

/** Outer padding inside the root active strength workout card. */
private val ActiveCardPadding = 14.dp

/** Vertical spacing between major sections of the active workout logger. */
private val SectionSpacing = 14.dp

/** Internal padding inside each exercise group card. */
private val ExerciseCardPadding = 12.dp

/** Vertical spacing between items inside an exercise group card. */
private val ExerciseInnerSpacing = 10.dp

/** Internal padding inside an individual set row surface. */
private val SetRowPadding = 10.dp

/** Vertical spacing between controls inside an individual set row. */
private val SetRowSpacing = 8.dp

/** Compact vertical gap between paired titles and subtitles. */
private val CompactGap = 4.dp

/** Standard horizontal spacing between inline buttons and chips. */
private val InlineGap = 8.dp

/** Tight horizontal spacing inside compact stepper and RIR rows. */
private val TightGap = 6.dp

/** Corner radius for nested surfaces, banners, and set rows. */
private val NestedCornerRadius = 12.dp

/** Corner radius for movement-pattern badges. */
private val BadgeCornerRadius = 16.dp

/** Horizontal padding inside movement-pattern pill badges. */
private val BadgeHorizontalPadding = 10.dp

/** Vertical padding inside movement-pattern pill badges. */
private val BadgeVerticalPadding = 4.dp

/** Minimum touch width for compact stepper and action buttons. */
private val CompactButtonMinWidth = 38.dp

/** Minimum touch height for compact stepper and action buttons. */
private val CompactButtonMinHeight = 36.dp

/** Horizontal content padding inside compact stepper and reorder buttons. */
private val CompactButtonHorizontalPadding = 8.dp

/** Vertical content padding inside compact stepper and reorder buttons. */
private val CompactButtonVerticalPadding = 4.dp

/** Minimum width ensuring load and repetition labels stay aligned between steppers. */
private val StepperValueMinWidth = 52.dp

/** Full flexible weight for primary expanding columns and buttons. */
private const val FLEX_WEIGHT = 1f

/** Half-row weight used for 2-column grids and side-by-side steppers. */
private const val HALF_ROW_WEIGHT = 1f

/** Minimum normalized timer progress fraction (`0.0`). */
private const val MIN_PROGRESS_FRACTION = 0f

/** Maximum normalized timer progress fraction (`1.0`). */
private const val MAX_PROGRESS_FRACTION = 1f

/** Standard external load increment/decrement in pounds (`5.0 lb`). */
private const val WEIGHT_STEP_LBS = 5.0

/** Standard repetition or second increment/decrement step (`1`). */
private const val REP_OR_SECOND_STEP = 1

/** Minimum set count per exercise before the Remove Set button is shown. */
private const val MIN_SETS_PER_EXERCISE = 1

/** First 0-based exercise index used to guard upward reordering. */
private const val FIRST_EXERCISE_INDEX = 0

/** Single index offset used when reordering exercises up or down. */
private const val REORDER_INDEX_DELTA = 1

/** Sentinel value representing no expanded inline swap selector. */
private const val NO_SWAP_EXERCISE_OPEN = -1

/** Zero seconds threshold for validating timer durations. */
private const val ZERO_SECONDS = 0

/** Default timed-circuit work station duration in seconds (`45s`). */
private const val DEFAULT_CIRCUIT_WORK_SECONDS = 45

/** Default timed-circuit jump-rope / station transition duration in seconds (`30s`). */
private const val DEFAULT_CIRCUIT_TRANSITION_SECONDS = 30

/** Default timed-circuit between-round rest duration in seconds (`90s`). */
private const val DEFAULT_CIRCUIT_REST_SECONDS = 90

/** Default core finisher work interval duration in seconds (`20s`). */
private const val DEFAULT_CORE_FINISHER_SECONDS = 20

/** Quick `+15s` extension increment added to an active countdown timer. */
private const val QUICK_TIMER_ADD_SECONDS = 15

/** Maximum visible text lines for workout session notes. */
private const val SESSION_NOTES_MAX_LINES = 3

/** Fallback ghost label shown when an exercise has no prior logged history. */
private const val FIRST_SESSION_GHOST_FALLBACK = "First session — establish baseline"

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Preview workout start timestamp in epoch milliseconds. */
private const val PREVIEW_STARTED_EPOCH_MILLIS = 1_795_640_000_000L

/** Preview standard rest duration in seconds. */
private const val PREVIEW_REST_SECONDS = 120

/** Preview remaining countdown seconds shown in the timer banner preview. */
private const val PREVIEW_REMAINING_SECONDS = 75

/** Preview first set primary key. */
private const val PREVIEW_SET_ONE_ID = 101L

/** Preview second set primary key. */
private const val PREVIEW_SET_TWO_ID = 102L

/** Preview first set ordinal. */
private const val PREVIEW_SET_ONE_NUMBER = 1

/** Preview second set ordinal. */
private const val PREVIEW_SET_TWO_NUMBER = 2

/** Preview heavy top-set weight in pounds. */
private const val PREVIEW_TOP_WEIGHT_LBS = 185.0

/** Preview back-off working weight in pounds. */
private const val PREVIEW_BACKOFF_WEIGHT_LBS = 165.0

/** Preview top-set repetition target. */
private const val PREVIEW_TOP_REPS = 5

/** Preview back-off repetition target. */
private const val PREVIEW_BACKOFF_REPS = 8

/** Preview top-set estimated Epley 1RM in pounds. */
private const val PREVIEW_TOP_ONE_RM_LBS = 215.8

/** Preview back-off estimated Epley 1RM in pounds. */
private const val PREVIEW_BACKOFF_ONE_RM_LBS = 209.0

/**
 * Unidirectional UI callback bundle for the Phase 5 Strength & Timed-Circuit logger, defaulted to
 * no-ops so Compose Previews and legacy call sites stay concise.
 *
 * @property onStartTemplate Clones and starts a new live workout from the given `templateId`.
 * @property onAdjustWeight Adjusts `setId` load by a signed pound delta (`-5.0` or `+5.0`).
 * @property onAdjustRepsOrSeconds Adjusts `setId` reps or seconds by a signed integer delta.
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
 * @property onRequestFinish Initiates workout completion (or prompts if structural changes occurred).
 * @property onConfirmFinishKeepTemplate Completes the workout while keeping the master template unchanged.
 * @property onConfirmFinishUpdateTemplate Completes the workout and saves structural edits to the template.
 * @property onDismissFinishPrompt Dismisses the end-of-workout template update choice prompt.
 * @property onDiscardSession Discards the in-progress workout session without saving to history.
 * @property onSelectCompletedSessionForCoach Focuses a completed `sessionId` inside the Strength AI Coach.
 */
data class StrengthLoggerCallbacks(
    val onStartTemplate: (String) -> Unit = {},
    val onAdjustWeight: (Long, Double) -> Unit = { _, _ -> },
    val onAdjustRepsOrSeconds: (Long, Int) -> Unit = { _, _ -> },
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
    val onRequestFinish: () -> Unit = {},
    val onConfirmFinishKeepTemplate: () -> Unit = {},
    val onConfirmFinishUpdateTemplate: () -> Unit = {},
    val onDismissFinishPrompt: () -> Unit = {},
    val onDiscardSession: () -> Unit = {},
    val onSelectCompletedSessionForCoach: (String) -> Unit = {},
)

/**
 * Interactive card rendering the live mutable [ActiveWorkoutSession] with haptics-only interval
 * timers, set/load/RIR steppers, live Epley 1RM estimates, movement-pattern swaps, and finish controls.
 *
 * @param session Active mutable [ActiveWorkoutSession] being logged.
 * @param restTimer Current haptics-only [RestTimerState] countdown snapshot.
 * @param availableExercises Movement-Pattern Exercise Library entries available for swaps and additions.
 * @param showFinishTemplatePrompt Whether to display the Keep vs. Update Template confirmation card.
 * @param callbacks [StrengthLoggerCallbacks] dispatching user actions to the ViewModel.
 * @param modifier Optional [Modifier] applied to the outer card.
 */
@Composable
fun ActiveStrengthWorkoutCard(
    session: ActiveWorkoutSession,
    restTimer: RestTimerState = RestTimerState(),
    availableExercises: List<ExerciseDefinition> = emptyList(),
    showFinishTemplatePrompt: Boolean = false,
    callbacks: StrengthLoggerCallbacks = StrengthLoggerCallbacks(),
    modifier: Modifier = Modifier,
) {
    var openSwapOrder by rememberSaveable(session.sessionId) { mutableStateOf(NO_SWAP_EXERCISE_OPEN) }
    var showAddPicker by rememberSaveable(session.sessionId) { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth().testTag("active_strength_workout_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(ActiveCardPadding), verticalArrangement = Arrangement.spacedBy(SectionSpacing)) {
            ActiveWorkoutHeaderSection(session = session, restTimer = restTimer, callbacks = callbacks)
            ActiveExerciseGroupsList(
                session = session,
                availableExercises = availableExercises,
                openSwapOrder = openSwapOrder,
                onToggleSwap = { order -> openSwapOrder = if (openSwapOrder == order) NO_SWAP_EXERCISE_OPEN else order },
                callbacks = callbacks,
            )
            ActiveSessionBottomControls(
                notes = session.notes,
                availableExercises = availableExercises,
                showAddPicker = showAddPicker,
                onToggleAddPicker = { showAddPicker = !showAddPicker },
                showFinishTemplatePrompt = showFinishTemplatePrompt,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Renders the active workout title, Zero Audio Focus caption, quick interval buttons, and live
 * countdown banner when [restTimer] is running.
 *
 * @param session Active [ActiveWorkoutSession] supplying title and interval defaults.
 * @param restTimer Current [RestTimerState] driving the active countdown banner.
 * @param callbacks [StrengthLoggerCallbacks] handling quick-timer start, `+15s`, and skip actions.
 */
@Composable
private fun ActiveWorkoutHeaderSection(
    session: ActiveWorkoutSession,
    restTimer: RestTimerState,
    callbacks: StrengthLoggerCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
            Text(text = session.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "Haptics-Only Timer • Zero Audio Focus",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (session.isTimedCircuit) {
            TimedCircuitQuickTimerGrid(session = session, onStartQuickTimer = callbacks.onStartQuickTimer)
        } else {
            StandardRestTimerButton(restSeconds = session.restSeconds, onStartQuickTimer = callbacks.onStartQuickTimer)
        }
        if (restTimer.isRunning) {
            ActiveRestTimerBanner(
                restTimer = restTimer,
                onAddTimerSeconds = callbacks.onAddTimerSeconds,
                onSkipTimer = callbacks.onSkipTimer,
            )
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
        modifier = modifier.defaultMinSize(minHeight = CompactButtonMinHeight).testTag(tag),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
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
 *
 * @param restTimer Active [RestTimerState] containing label, remaining seconds, and total seconds.
 * @param onAddTimerSeconds Callback invoked when `"+15s"` is tapped.
 * @param onSkipTimer Callback invoked when `"Skip"` is tapped.
 */
@Composable
private fun ActiveRestTimerBanner(
    restTimer: RestTimerState,
    onAddTimerSeconds: (Int) -> Unit,
    onSkipTimer: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("active_rest_timer_banner"),
    ) {
        Column(modifier = Modifier.padding(SetRowPadding), verticalArrangement = Arrangement.spacedBy(TightGap)) {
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
 * Renders a single exercise card with movement badge, ghost performance, reorder/swap controls,
 * optional early `RIR 0` fatigue banner, mutable set rows, and `+ Add Set`.
 *
 * @param group [ActiveExerciseGroup] model for this exercise slot.
 * @param lastExerciseIndex Last 0-based index in the session used to enable/disable downward reorder.
 * @param availableExercises Exercise library filtered when [isSwapOpen] is `true`.
 * @param isSwapOpen Whether the equivalent movement-pattern swap picker is currently expanded.
 * @param onToggleSwap Callback toggling the inline swap picker for this exercise.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set and exercise mutations.
 */
@Composable
private fun ExerciseGroupCard(
    group: ActiveExerciseGroup,
    lastExerciseIndex: Int,
    availableExercises: List<ExerciseDefinition>,
    isSwapOpen: Boolean,
    onToggleSwap: () -> Unit,
    callbacks: StrengthLoggerCallbacks,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("exercise_group_${group.exerciseOrder}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
            ExerciseSetsColumn(group = group, callbacks = callbacks)
            OutlinedButton(
                onClick = { callbacks.onAddSet(group.exerciseOrder) },
                modifier = Modifier.fillMaxWidth().testTag("add_set_${group.exerciseOrder}"),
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
 * Compact `"↑"`, `"↓"`, and `"⇄ Swap"` control strip on an exercise card header.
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
            modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag("move_up_$exerciseOrder"),
        ) { Text(text = "↑", style = MaterialTheme.typography.labelMedium) }
        OutlinedButton(
            onClick = { onMoveExercise(exerciseOrder, REORDER_INDEX_DELTA) },
            enabled = exerciseOrder < lastExerciseIndex,
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag("move_down_$exerciseOrder"),
        ) { Text(text = "↓", style = MaterialTheme.typography.labelMedium) }
        OutlinedButton(
            onClick = onToggleSwap,
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(minHeight = CompactButtonMinHeight).testTag("swap_exercise_$exerciseOrder"),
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
        Column(modifier = Modifier.padding(SetRowPadding), verticalArrangement = Arrangement.spacedBy(TightGap)) {
            Text(text = "Swap ${group.movementPattern.displayLabel} Movement", style = MaterialTheme.typography.labelMedium)
            if (equivalents.isEmpty()) {
                Text(text = "No alternate ${group.movementPattern.displayLabel} exercises available.", style = MaterialTheme.typography.bodySmall)
            }
            equivalents.forEach { candidate ->
                OutlinedButton(
                    onClick = { onSelectSwap(candidate) },
                    modifier = Modifier.fillMaxWidth().testTag("swap_option_${group.exerciseOrder}_${candidate.exerciseId}"),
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
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("rir_zero_hint_$exerciseOrder"),
    ) {
        Row(
            modifier = Modifier.padding(SetRowPadding),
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
 * Renders the ordered list of [LoggedStrengthSet] rows inside [group].
 *
 * @param group Parent [ActiveExerciseGroup] containing the sets.
 * @param callbacks [StrengthLoggerCallbacks] handling set edits, completion, and removal.
 */
@Composable
private fun ExerciseSetsColumn(
    group: ActiveExerciseGroup,
    callbacks: StrengthLoggerCallbacks,
) {
    val canRemoveSet = group.sets.size > MIN_SETS_PER_EXERCISE
    Column(verticalArrangement = Arrangement.spacedBy(SetRowSpacing)) {
        group.sets.forEach { set ->
            StrengthSetRow(set = set, canRemoveSet = canRemoveSet, callbacks = callbacks)
        }
    }
}

/**
 * Renders a single mutable [LoggedStrengthSet] container with set-type badge, Epley 1RM estimate,
 * completion toggle, remove action, `±5 lb` / `±1 rep|sec` steppers, and `RIR 0..4` chips.
 *
 * @param set [LoggedStrengthSet] state for this set row.
 * @param canRemoveSet `true` when the parent exercise has more than one set.
 * @param callbacks [StrengthLoggerCallbacks] dispatching set interactions.
 */
@Composable
private fun StrengthSetRow(
    set: LoggedStrengthSet,
    canRemoveSet: Boolean,
    callbacks: StrengthLoggerCallbacks,
) {
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(SetRowPadding), verticalArrangement = Arrangement.spacedBy(SetRowSpacing)) {
            SetHeaderAndCompletionRow(set = set, canRemoveSet = canRemoveSet, callbacks = callbacks)
            SetLoadAndRepsStepperRow(
                set = set,
                onAdjustWeight = callbacks.onAdjustWeight,
                onAdjustRepsOrSeconds = callbacks.onAdjustRepsOrSeconds,
            )
            if (!set.isTimedSet && set.setType != SetType.WARMUP) {
                SetRirSelectorRow(setId = set.setId, selectedRir = set.rir, onSelectRir = callbacks.onSelectRir)
            }
        }
    }
}

/**
 * Top line of a [StrengthSetRow] containing the `W/T/B` cycle chip, set label, live Epley 1RM
 * caption, completion toggle button, and conditional remove button.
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
            set.estimatedOneRepMaxLbs?.let { oneRm ->
                Text(
                    text = "1RM ~${oneRm.roundToInt()} lb",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        SetCompletionAndRemoveButtons(set, canRemoveSet, callbacks.onToggleSetCompleted, callbacks.onRemoveSet)
    }
}

/**
 * Compact button displaying `set.setType.shortBadge` (`"W"`, `"T"`, `"B"`) that cycles set intent.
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
        modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag("set_type_$setId"),
    ) {
        Text(text = shortBadge, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Check/Done completion button paired with an optional Remove Set button when [canRemoveSet] is true.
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
    val compactPadding = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding)
    if (set.isCompleted) {
        Button(
            onClick = { onToggleCompleted(set.setId) },
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(minHeight = CompactButtonMinHeight).testTag("complete_set_${set.setId}"),
        ) { Text(text = "Done ✓", style = MaterialTheme.typography.labelMedium) }
    } else {
        OutlinedButton(
            onClick = { onToggleCompleted(set.setId) },
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(minHeight = CompactButtonMinHeight).testTag("complete_set_${set.setId}"),
        ) { Text(text = "Done", style = MaterialTheme.typography.labelMedium) }
    }
    if (canRemoveSet) {
        OutlinedButton(
            onClick = { onRemoveSet(set.setId) },
            contentPadding = compactPadding,
            modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag("remove_set_${set.setId}"),
        ) { Text(text = "✕", style = MaterialTheme.typography.labelMedium) }
    }
}

/**
 * Side-by-side `±5 lb` weight steppers and `±1` rep/second steppers for a [LoggedStrengthSet].
 *
 * @param set [LoggedStrengthSet] supplying load, reps/seconds, and `isTimedSet`.
 * @param onAdjustWeight Callback invoked with `(setId, deltaLbs)`.
 * @param onAdjustRepsOrSeconds Callback invoked with `(setId, deltaCount)`.
 */
@Composable
private fun SetLoadAndRepsStepperRow(
    set: LoggedStrengthSet,
    onAdjustWeight: (Long, Double) -> Unit,
    onAdjustRepsOrSeconds: (Long, Int) -> Unit,
) {
    val weightText = "${StrengthMetrics.formatWeightLabel(set.weightLbs)} lb"
    val targetText = if (set.isTimedSet) "${set.repsOrSeconds}s" else "${set.repsOrSeconds} reps"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        CompactMetricStepper(
            minusLabel = "−5",
            valueLabel = weightText,
            plusLabel = "+5",
            minusTag = "weight_minus_${set.setId}",
            plusTag = "weight_plus_${set.setId}",
            onMinus = { onAdjustWeight(set.setId, -WEIGHT_STEP_LBS) },
            onPlus = { onAdjustWeight(set.setId, WEIGHT_STEP_LBS) },
            modifier = Modifier.weight(HALF_ROW_WEIGHT),
        )
        CompactMetricStepper(
            minusLabel = "−1",
            valueLabel = targetText,
            plusLabel = "+1",
            minusTag = "reps_minus_${set.setId}",
            plusTag = "reps_plus_${set.setId}",
            onMinus = { onAdjustRepsOrSeconds(set.setId, -REP_OR_SECOND_STEP) },
            onPlus = { onAdjustRepsOrSeconds(set.setId, REP_OR_SECOND_STEP) },
            modifier = Modifier.weight(HALF_ROW_WEIGHT),
        )
    }
}

/**
 * Reusable compact `[minus] value [plus]` control group fitted to a `411dp` Pixel phone row.
 *
 * @param minusLabel Decrement button text (`"−5"` or `"−1"`).
 * @param valueLabel Formatted current metric label between buttons.
 * @param plusLabel Increment button text (`"+5"` or `"+1"`).
 * @param minusTag Compose `testTag` for the decrement button.
 * @param plusTag Compose `testTag` for the increment button.
 * @param onMinus Callback invoked when the decrement button is pressed.
 * @param onPlus Callback invoked when the increment button is pressed.
 * @param modifier [Modifier] applied to the outer row.
 */
@Composable
private fun CompactMetricStepper(
    minusLabel: String,
    valueLabel: String,
    plusLabel: String,
    minusTag: String,
    plusTag: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = PaddingValues(horizontal = CompactButtonHorizontalPadding, vertical = CompactButtonVerticalPadding)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(onClick = onMinus, contentPadding = pad, modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag(minusTag)) {
            Text(text = minusLabel, style = MaterialTheme.typography.labelMedium)
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = REP_OR_SECOND_STEP,
            modifier = Modifier.defaultMinSize(minWidth = StepperValueMinWidth),
        )
        OutlinedButton(onClick = onPlus, contentPadding = pad, modifier = Modifier.defaultMinSize(CompactButtonMinWidth, CompactButtonMinHeight).testTag(plusTag)) {
            Text(text = plusLabel, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Compact `RIR 0..4` chip selector rendered for non-timed working and top sets.
 *
 * @param setId Unique identifier of the set row.
 * @param selectedRir Currently logged RIR (`0..4`), or `null` if unset.
 * @param onSelectRir Callback invoked with `(setId, rir)` when an RIR chip is tapped.
 */
@Composable
private fun SetRirSelectorRow(
    setId: Long,
    selectedRir: Int?,
    onSelectRir: (Long, Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        Text(text = "RIR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        (StrengthMetrics.MIN_RIR..StrengthMetrics.MAX_RIR).forEach { rir ->
            FilterChip(
                selected = selectedRir == rir,
                onClick = { onSelectRir(setId, rir) },
                label = { Text(text = rir.toString(), style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(FLEX_WEIGHT).testTag("rir_${setId}_$rir"),
            )
        }
    }
}

/**
 * Bottom controls of [ActiveStrengthWorkoutCard] containing `+ Add Exercise`, session notes input,
 * the conditional structural-change template prompt, and Finish / Discard buttons.
 *
 * @param notes Current workout session notes text.
 * @param availableExercises Exercise library shown when [showAddPicker] is `true`.
 * @param showAddPicker Whether the inline exercise picker is expanded.
 * @param onToggleAddPicker Callback toggling the inline exercise picker.
 * @param showFinishTemplatePrompt Whether to show the Keep vs. Update Template choice card.
 * @param callbacks [StrengthLoggerCallbacks] dispatching add-exercise, notes, finish, and discard actions.
 */
@Composable
private fun ActiveSessionBottomControls(
    notes: String,
    availableExercises: List<ExerciseDefinition>,
    showAddPicker: Boolean,
    onToggleAddPicker: () -> Unit,
    showFinishTemplatePrompt: Boolean,
    callbacks: StrengthLoggerCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ExerciseInnerSpacing)) {
        HorizontalDivider()
        OutlinedButton(onClick = onToggleAddPicker, modifier = Modifier.fillMaxWidth().testTag("add_exercise_button")) {
            Text(text = "+ Add Exercise")
        }
        if (showAddPicker) {
            AddExerciseLibraryPicker(availableExercises) { definition ->
                callbacks.onAddExercise(definition)
                onToggleAddPicker()
            }
        }
        OutlinedTextField(
            value = notes,
            onValueChange = callbacks.onUpdateNotes,
            label = { Text(text = "Session Notes") },
            maxLines = SESSION_NOTES_MAX_LINES,
            modifier = Modifier.fillMaxWidth().testTag("strength_session_notes_input"),
        )
        if (showFinishTemplatePrompt) {
            FinishTemplateChoicePromptCard(callbacks = callbacks)
        }
        SessionFinishAndDiscardRow(onRequestFinish = callbacks.onRequestFinish, onDiscardSession = callbacks.onDiscardSession)
    }
}

/**
 * Inline exercise picker listing entries from [availableExercises] to append to the active workout.
 *
 * @param availableExercises Movement-Pattern Exercise Library entries.
 * @param onSelectExercise Callback invoked when an [ExerciseDefinition] is chosen.
 */
@Composable
private fun AddExerciseLibraryPicker(
    availableExercises: List<ExerciseDefinition>,
    onSelectExercise: (ExerciseDefinition) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(NestedCornerRadius),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().testTag("add_exercise_picker"),
    ) {
        Column(modifier = Modifier.padding(SetRowPadding), verticalArrangement = Arrangement.spacedBy(TightGap)) {
            Text(text = "Select Exercise to Add", style = MaterialTheme.typography.labelMedium)
            availableExercises.forEach { exercise ->
                OutlinedButton(
                    onClick = { onSelectExercise(exercise) },
                    modifier = Modifier.fillMaxWidth().testTag("add_exercise_option_${exercise.exerciseId}"),
                ) {
                    Text(text = exercise.name, modifier = Modifier.weight(FLEX_WEIGHT))
                    Text(text = exercise.movementPattern.displayLabel, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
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
                modifier = Modifier.fillMaxWidth().testTag("finish_keep_template_button"),
            ) { Text(text = "Keep Original Template") }
            Button(
                onClick = callbacks.onConfirmFinishUpdateTemplate,
                modifier = Modifier.fillMaxWidth().testTag("finish_update_template_button"),
            ) { Text(text = "Update Template") }
            TextButton(
                onClick = callbacks.onDismissFinishPrompt,
                modifier = Modifier.align(Alignment.End).testTag("finish_dismiss_prompt_button"),
            ) { Text(text = "Cancel") }
        }
    }
}

/**
 * Primary `"Finish Workout"` and secondary `"Discard"` action row at the bottom of the logger.
 *
 * @param onRequestFinish Callback invoked when `"Finish Workout"` is clicked.
 * @param onDiscardSession Callback invoked when `"Discard"` is clicked.
 */
@Composable
private fun SessionFinishAndDiscardRow(
    onRequestFinish: () -> Unit,
    onDiscardSession: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
        Button(
            onClick = onRequestFinish,
            modifier = Modifier.weight(FLEX_WEIGHT).testTag("finish_strength_workout_button"),
        ) {
            Text(text = "Finish Workout")
        }
        OutlinedButton(
            onClick = onDiscardSession,
            modifier = Modifier.testTag("discard_strength_workout_button"),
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
