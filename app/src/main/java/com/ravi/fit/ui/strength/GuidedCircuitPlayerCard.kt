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
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CircuitPhase
import com.ravi.fit.domain.strength.CircuitPlayerState
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import com.ravi.fit.ui.theme.OnAmberCautionContainerLight
import java.util.Locale

/** Outer corner radius for the guided circuit player surface. */
private val PlayerCornerRadius = 16.dp

/** Corner radius for the circuit phase indicator pill. */
private val PhasePillCornerRadius = 12.dp

/** Internal padding inside [GuidedCircuitPlayerCard]. */
private val PlayerPadding = 14.dp

/** Vertical spacing between major blocks inside [GuidedCircuitPlayerCard]. */
private val PlayerSectionSpacing = 10.dp

/** Horizontal spacing between phase controls and chips. */
private val ControlRowSpacing = 8.dp

/** Horizontal padding inside the phase pill. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside the phase pill. */
private val PillVerticalPadding = 4.dp

/** Minimum touch height (`48.dp`) enforced on all guided circuit player buttons. */
private val TouchTargetMinHeight = 48.dp

/** Compact horizontal padding inside active circuit action buttons. */
private val CompactActionHorizontalPadding = 8.dp

/** Compact vertical padding inside active circuit action buttons. */
private val CompactActionVerticalPadding = 4.dp

private const val FULL_WEIGHT = 1f
private const val SINGLE_LINE = 1
private const val SECONDS_PER_MINUTE = 60
private const val DEFAULT_WORK_SECONDS = 45
private const val FIRST_ROUND = 1
private const val MIN_ROUNDS = 1
private const val NEXT_STATION_OFFSET = 1
private const val QUICK_ADD_SECONDS = 15
private const val ZERO_SECONDS = 0
private const val MIN_PROGRESS = 0f
private const val MAX_PROGRESS = 1f
private const val PREVIEW_WIDTH_DP = 411

/**
 * Guided auto-advancing haptics-only timed-circuit player rendered at the top of timed-circuit
 * workouts. Displays round progression, current station, `"Up Next: ..."`, giant `mm:ss`
 * countdown, progress bar, and `48.dp` accessible controls.
 *
 * @param session Active timed-circuit [ActiveWorkoutSession] supplying rounds and station defaults.
 * @param circuitState Reactive [CircuitPlayerState] driven by [StrengthViewModel].
 * @param onStart Callback starting the guided circuit player from Round 1, Station 0.
 * @param onTogglePause Callback toggling pause/resume on the active guided circuit.
 * @param onAddSeconds Callback adding `+15s` to the current guided phase.
 * @param onSkipPhase Callback advancing immediately to the next guided circuit phase.
 * @param onStop Callback stopping and resetting the guided circuit player.
 * @param modifier Optional [Modifier] applied to the card surface.
 */
@Composable
fun GuidedCircuitPlayerCard(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
    onStart: () -> Unit,
    onTogglePause: () -> Unit,
    onAddSeconds: (Int) -> Unit,
    onSkipPhase: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = resolvePlayerContainerColor(circuitState)
    val contentColor = resolvePlayerContentColor(circuitState)
    Surface(
        shape = RoundedCornerShape(PlayerCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth().testTag("guided_circuit_player_card"),
    ) {
        Column(
            modifier = Modifier.padding(PlayerPadding),
            verticalArrangement = Arrangement.spacedBy(PlayerSectionSpacing),
        ) {
            CircuitPlayerTopHeaderRow(session = session, circuitState = circuitState)
            CircuitStationAndCountdownBlock(session = session, circuitState = circuitState)
            CircuitProgressBar(circuitState = circuitState)
            CircuitPlayerControlsRow(
                circuitState = circuitState,
                onStart = onStart,
                onTogglePause = onTogglePause,
                onAddSeconds = onAddSeconds,
                onSkipPhase = onSkipPhase,
                onStop = onStop,
            )
        }
    }
}

/**
 * Top header row showing `"Round X / Y"` alongside the current [CircuitPhase] status pill.
 *
 * @param session Active timed-circuit [ActiveWorkoutSession].
 * @param circuitState Reactive [CircuitPlayerState].
 */
@Composable
private fun CircuitPlayerTopHeaderRow(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
) {
    val totalRounds = if (circuitState.isActive) {
        circuitState.totalRounds
    } else {
        session.roundsCount.coerceAtLeast(MIN_ROUNDS)
    }
    val currentRound = if (circuitState.isActive) circuitState.currentRound else FIRST_ROUND
    val phaseLabel = if (circuitState.isActive) circuitState.phase.displayLabel else "Guided Circuit"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlRowSpacing),
    ) {
        Text(
            text = "Round $currentRound / $totalRounds",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.weight(FULL_WEIGHT))
        CircuitPhasePill(label = phaseLabel, phase = circuitState.phase, isActive = circuitState.isActive)
    }
}

/**
 * Compact status pill displaying the active [CircuitPhase] or `"Guided Circuit"` when idle.
 *
 * @param label Visible phase text.
 * @param phase Current [CircuitPhase].
 * @param isActive `true` while the guided circuit player is running or completed.
 */
@Composable
private fun CircuitPhasePill(
    label: String,
    phase: CircuitPhase,
    isActive: Boolean,
) {
    val semantics = FitThemeTokens.semanticColors
    val pillColor = when {
        !isActive -> MaterialTheme.colorScheme.secondaryContainer
        phase == CircuitPhase.WORK -> MaterialTheme.colorScheme.primary
        phase == CircuitPhase.TRANSITION -> semantics.cautionAccent
        phase == CircuitPhase.ROUND_REST -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val pillTextColor = when {
        !isActive -> MaterialTheme.colorScheme.onSecondaryContainer
        phase == CircuitPhase.WORK -> MaterialTheme.colorScheme.onPrimary
        phase == CircuitPhase.TRANSITION -> OnAmberCautionContainerLight
        phase == CircuitPhase.ROUND_REST -> MaterialTheme.colorScheme.onSecondary
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(shape = RoundedCornerShape(PhasePillCornerRadius), color = pillColor, contentColor = pillTextColor) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
        )
    }
}

/**
 * Renders the current station title, `"Up Next: ..."` preview, and giant `displayMedium` countdown.
 *
 * @param session Active timed-circuit [ActiveWorkoutSession].
 * @param circuitState Reactive [CircuitPlayerState].
 */
@Composable
private fun CircuitStationAndCountdownBlock(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
) {
    val currentStation = resolveCurrentStationLabel(session, circuitState)
    val upNextText = resolveUpNextLabel(session, circuitState)
    val displaySeconds = resolveDisplaySeconds(session, circuitState)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlRowSpacing),
    ) {
        Column(modifier = Modifier.weight(FULL_WEIGHT)) {
            Text(
                text = currentStation,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("circuit_current_station"),
            )
            Text(
                text = upNextText,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("circuit_next_station"),
            )
        }
        Text(
            text = formatCountdownMmSs(displaySeconds),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            maxLines = SINGLE_LINE,
            modifier = Modifier.testTag("circuit_countdown_text"),
        )
    }
}

/**
 * Linear countdown progress indicator beneath the guided station and clock row.
 *
 * @param circuitState Reactive [CircuitPlayerState].
 */
@Composable
private fun CircuitProgressBar(circuitState: CircuitPlayerState) {
    val progress = when {
        !circuitState.isActive -> MAX_PROGRESS
        circuitState.phase == CircuitPhase.COMPLETED -> MAX_PROGRESS
        circuitState.totalSeconds <= ZERO_SECONDS -> MIN_PROGRESS
        else -> (circuitState.remainingSeconds.toFloat() / circuitState.totalSeconds.toFloat())
            .coerceIn(MIN_PROGRESS, MAX_PROGRESS)
    }
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
}

/**
 * Bottom action row rendering `"Start Guided Circuit"` when idle or `"Pause"`/`"Resume"`, `"+15s"`,
 * `"Skip"`, and `"Reset"` (`48.dp` minimum height) when active.
 *
 * @param circuitState Reactive [CircuitPlayerState].
 * @param onStart Callback starting the guided circuit.
 * @param onTogglePause Callback toggling pause/resume.
 * @param onAddSeconds Callback adding `+15s`.
 * @param onSkipPhase Callback skipping to the next phase.
 * @param onStop Callback stopping and resetting the guided player.
 */
@Composable
private fun CircuitPlayerControlsRow(
    circuitState: CircuitPlayerState,
    onStart: () -> Unit,
    onTogglePause: () -> Unit,
    onAddSeconds: (Int) -> Unit,
    onSkipPhase: () -> Unit,
    onStop: () -> Unit,
) {
    if (!circuitState.isActive) {
        Button(
            onClick = onStart,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("circuit_start_guided_button"),
        ) {
            Text(text = "Start Guided Circuit")
        }
        return
    }
    val isIncomplete = circuitState.phase != CircuitPhase.COMPLETED
    val pad = PaddingValues(horizontal = CompactActionHorizontalPadding, vertical = CompactActionVerticalPadding)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlRowSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = onTogglePause,
            enabled = isIncomplete,
            contentPadding = pad,
            modifier = Modifier
                .weight(FULL_WEIGHT)
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("circuit_pause_resume_button"),
        ) {
            Text(text = if (circuitState.isPaused) "Resume" else "Pause", maxLines = SINGLE_LINE)
        }
        OutlinedButton(
            onClick = { onAddSeconds(QUICK_ADD_SECONDS) },
            enabled = isIncomplete,
            contentPadding = pad,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("circuit_add_15s_button"),
        ) {
            Text(text = "+15s", maxLines = SINGLE_LINE)
        }
        OutlinedButton(
            onClick = onSkipPhase,
            enabled = isIncomplete,
            contentPadding = pad,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("circuit_skip_phase_button"),
        ) {
            Text(text = "Skip", maxLines = SINGLE_LINE)
        }
        OutlinedButton(
            onClick = onStop,
            contentPadding = pad,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("circuit_stop_button"),
        ) {
            Text(text = "Reset", maxLines = SINGLE_LINE)
        }
    }
}

/**
 * Resolves the tonal container color matching the active [CircuitPhase] inside [circuitState].
 *
 * @param circuitState Reactive [CircuitPlayerState].
 * @return Material 3 container [androidx.compose.ui.graphics.Color].
 */
@Composable
private fun resolvePlayerContainerColor(circuitState: CircuitPlayerState) = when {
    !circuitState.isActive -> MaterialTheme.colorScheme.surfaceContainerHigh
    circuitState.phase == CircuitPhase.WORK -> MaterialTheme.colorScheme.primaryContainer
    circuitState.phase == CircuitPhase.TRANSITION -> FitThemeTokens.semanticColors.cautionContainer
    circuitState.phase == CircuitPhase.ROUND_REST -> MaterialTheme.colorScheme.secondaryContainer
    else -> MaterialTheme.colorScheme.surfaceContainerHighest
}

/**
 * Resolves the high-contrast foreground content color paired with [resolvePlayerContainerColor].
 *
 * @param circuitState Reactive [CircuitPlayerState].
 * @return Material 3 foreground [androidx.compose.ui.graphics.Color].
 */
@Composable
private fun resolvePlayerContentColor(circuitState: CircuitPlayerState) = when {
    !circuitState.isActive -> MaterialTheme.colorScheme.onSurface
    circuitState.phase == CircuitPhase.WORK -> MaterialTheme.colorScheme.onPrimaryContainer
    circuitState.phase == CircuitPhase.TRANSITION -> FitThemeTokens.semanticColors.onCautionContainer
    circuitState.phase == CircuitPhase.ROUND_REST -> MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.onSurface
}

/**
 * Resolves the primary station or phase heading displayed inside [CircuitStationAndCountdownBlock].
 *
 * @param session Active timed-circuit [ActiveWorkoutSession].
 * @param circuitState Reactive [CircuitPlayerState].
 * @return Active station/phase label, or the first exercise name when idle.
 */
private fun resolveCurrentStationLabel(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
): String {
    if (circuitState.isActive && circuitState.currentStationName.isNotBlank()) {
        return circuitState.currentStationName
    }
    return session.exerciseGroups.firstOrNull()?.exerciseName ?: "Ready to Start"
}

/**
 * Formats the `"Up Next: ..."` subtitle previewing the upcoming station or round transition.
 *
 * @param session Active timed-circuit [ActiveWorkoutSession].
 * @param circuitState Reactive [CircuitPlayerState].
 * @return Formatted `"Up Next: ..."` caption.
 */
private fun resolveUpNextLabel(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
): String {
    if (circuitState.isActive) {
        if (circuitState.phase == CircuitPhase.COMPLETED) return "Up Next: All rounds complete"
        val next = circuitState.nextStationName ?: return "Up Next: Final station"
        return "Up Next: $next"
    }
    val nextGroup = session.exerciseGroups.getOrNull(NEXT_STATION_OFFSET)
    return if (nextGroup != null) "Up Next: ${nextGroup.exerciseName}" else "Up Next: Ready"
}

/**
 * Resolves the non-negative countdown seconds displayed in the guided player clock.
 *
 * @param session Active timed-circuit [ActiveWorkoutSession] supplying default work duration.
 * @param circuitState Reactive [CircuitPlayerState].
 * @return Seconds remaining to render as `mm:ss`.
 */
private fun resolveDisplaySeconds(
    session: ActiveWorkoutSession,
    circuitState: CircuitPlayerState,
): Int {
    if (circuitState.isActive) return circuitState.remainingSeconds.coerceAtLeast(ZERO_SECONDS)
    return if (session.workSeconds > ZERO_SECONDS) session.workSeconds else DEFAULT_WORK_SECONDS
}

/**
 * Formats [totalSeconds] into a zero-padded `mm:ss` countdown clock string.
 *
 * @param totalSeconds Non-negative countdown duration in seconds.
 * @return Zero-padded `mm:ss` string.
 */
private fun formatCountdownMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(ZERO_SECONDS)
    val mins = safe / SECONDS_PER_MINUTE
    val secs = safe % SECONDS_PER_MINUTE
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

/**
 * Light-mode Compose Preview of [GuidedCircuitPlayerCard] during an active `WORK` station.
 */
@Preview(name = "Guided Circuit Player - Active", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun GuidedCircuitPlayerCardActivePreview() {
    FitTheme(darkTheme = false) {
        Surface {
            GuidedCircuitPlayerCard(
                session = ActiveWorkoutSession(
                    sessionId = "preview",
                    sourceTemplateId = "home_full_body_circuit",
                    title = "Home Full Body (Timed Circuit)",
                    isTimedCircuit = true,
                    workSeconds = 45,
                    transitionSeconds = 30,
                    restSeconds = 90,
                    startedAtEpochMillis = 0L,
                    hasStructuralChanges = false,
                    notes = "",
                    roundsCount = 3,
                    exerciseGroups = listOf(
                        ActiveExerciseGroup(0, "pull_ups_negatives", "Pull-ups + Negatives", MovementPattern.VERTICAL_PULL, null, emptyList(), false),
                        ActiveExerciseGroup(1, "goblet_squats", "Goblet Squats", MovementPattern.SQUAT, null, emptyList(), false),
                    ),
                ),
                circuitState = CircuitPlayerState(
                    isActive = true,
                    phase = CircuitPhase.WORK,
                    currentRound = 1,
                    totalRounds = 3,
                    currentStationIndex = 0,
                    currentStationName = "Pull-ups + Negatives",
                    nextStationName = "Jump Rope / Transition • Goblet Squats",
                    remainingSeconds = 32,
                    totalSeconds = 45,
                ),
                onStart = {},
                onTogglePause = {},
                onAddSeconds = {},
                onSkipPhase = {},
                onStop = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
