package com.ravi.fit.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.tooling.preview.devices.WearDevices
import com.ravi.fit.wear.domain.StrengthCalorieEstimator
import com.ravi.fit.wear.model.WearCompanionState

private val WatchBackground = Color(0xFF09090B)
private val WatchCardSurface = Color(0xFF18181B)
private val WatchCobalt = Color(0xFF60A5FA)
private val WatchEmerald = Color(0xFF34D399)
private val WatchAmber = Color(0xFFFBBF24)
private val WatchCoral = Color(0xFFFB7185)
private val WatchTextMuted = Color(0xFFA1A1AA)

private val OuterRoundPadding = 16.dp
private val BottomRoundPadding = 28.dp
private val TopTimePadding = 24.dp
private val SectionGap = 8.dp
private val TimerButtonTopGap = 6.dp
private val TimerButtonRowInset = 14.dp
private val TimerButtonHeight = 36.dp
private val RowGap = 6.dp
private val CardPaddingHorizontal = 10.dp
private val CardPaddingVertical = 6.dp
private val CardCornerRadius = 14.dp
private val ButtonVerticalPadding = 6.dp
private val ButtonHorizontalPadding = 10.dp
private val TimerButtonHorizontalPadding = 8.dp
private val ButtonHeightMin = 40.dp
private val IndicatorStrokeWidth = 5.dp

private const val QUICK_REST_60S = 60
private const val QUICK_REST_90S = 90
private const val FULL_WEIGHT = 1f
private const val SINGLE_LINE = 1

/**
 * Primary Wear OS screen for SimplyFit Strength sessions.
 *
 * When a rest or circuit timeout is active (`state.isTimerRunning`), shows a full-screen circular
 * countdown with `+15s` and `Skip` controls. When no timeout is active, shows live wrist Heart Rate,
 * active Calories burned (`cal`), and Elapsed Time Spent (`mm:ss`) plus quick `60s`/`90s` wrist rest triggers.
 *
 * @param state Current [WearCompanionState] snapshot.
 * @param onStartTimer Callback starting a wrist rest timer of `seconds` duration.
 * @param onAdd15Seconds Callback extending the active countdown by `+15s`.
 * @param onSkipTimer Callback cancelling/skipping the active countdown.
 * @param onStartStandalone Callback starting a standalone gym session on the watch.
 * @param onStopStandalone Callback ending a standalone watch gym session.
 * @param onRequestSensorPermission Callback prompting `BODY_SENSORS` permission on the watch.
 * @param modifier Optional [Modifier] for the watch screen container.
 */
@Composable
fun WearStrengthScreen(
    state: WearCompanionState,
    onStartTimer: (Int) -> Unit,
    onAdd15Seconds: () -> Unit,
    onSkipTimer: () -> Unit,
    onStartStandalone: () -> Unit,
    onStopStandalone: () -> Unit,
    onRequestSensorPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialTheme {
        AppScaffold(
            timeText = { TimeText() },
            modifier = modifier.background(WatchBackground),
        ) {
            ScreenScaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WatchBackground),
            ) {
                if (state.isTimerRunning) {
                    WearRestTimeoutScreen(
                        state = state,
                        onAdd15Seconds = onAdd15Seconds,
                        onSkipTimer = onSkipTimer,
                    )
                } else {
                    WearGymMainMetricsScreen(
                        state = state,
                        onStartTimer = onStartTimer,
                        onStartStandalone = onStartStandalone,
                        onStopStandalone = onStopStandalone,
                        onRequestSensorPermission = onRequestSensorPermission,
                    )
                }
            }
        }
    }
}

/**
 * Watch main screen shown whenever no rest timeout is active, highlighting Heart Rate,
 * Calories (`cal`), and Time Spent (`mm:ss`) alongside quick `60s`/`90s` rest triggers.
 *
 * @param state Current [WearCompanionState].
 * @param onStartTimer Callback starting a `60s` or `90s` wrist rest countdown.
 * @param onStartStandalone Callback starting a standalone gym timer session.
 * @param onStopStandalone Callback stopping a standalone watch session.
 * @param onRequestSensorPermission Callback requesting `BODY_SENSORS` when not yet granted.
 */
@Composable
private fun WearGymMainMetricsScreen(
    state: WearCompanionState,
    onStartTimer: (Int) -> Unit,
    onStartStandalone: () -> Unit,
    onStopStandalone: () -> Unit,
    onRequestSensorPermission: () -> Unit,
) {
    val headerLabel = when {
        state.isPhoneSynced && state.workoutTitle.isNotBlank() -> state.workoutTitle
        state.isWorkoutActive -> state.workoutTitle.ifBlank { "Gym Session" }
        else -> "SimplyFit Gym"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = OuterRoundPadding,
                end = OuterRoundPadding,
                top = TopTimePadding,
                bottom = BottomRoundPadding,
            )
            .testTag("wear_main_metrics_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        Text(
            text = headerLabel,
            color = WatchCobalt,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = SINGLE_LINE,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("wear_header_title"),
        )
        MetricsSummaryTriad(state = state)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            FilledTonalButton(
                onClick = { onStartTimer(QUICK_REST_60S) },
                contentPadding = PaddingValues(horizontal = ButtonHorizontalPadding, vertical = ButtonVerticalPadding),
                modifier = Modifier
                    .weight(FULL_WEIGHT)
                    .height(ButtonHeightMin)
                    .testTag("wear_start_60s_button"),
            ) {
                Text(
                    text = "60s Rest",
                    fontSize = 12.sp,
                    maxLines = SINGLE_LINE,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FilledTonalButton(
                onClick = { onStartTimer(QUICK_REST_90S) },
                contentPadding = PaddingValues(horizontal = ButtonHorizontalPadding, vertical = ButtonVerticalPadding),
                modifier = Modifier
                    .weight(FULL_WEIGHT)
                    .height(ButtonHeightMin)
                    .testTag("wear_start_90s_button"),
            ) {
                Text(
                    text = "90s Rest",
                    fontSize = 12.sp,
                    maxLines = SINGLE_LINE,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (!state.hasSensorPermission) {
            OutlinedButton(
                onClick = onRequestSensorPermission,
                contentPadding = PaddingValues(horizontal = ButtonHorizontalPadding, vertical = ButtonVerticalPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ButtonHeightMin)
                    .testTag("wear_enable_hr_button"),
            ) {
                Text(
                    text = "Enable Wrist HR",
                    fontSize = 12.sp,
                    maxLines = SINGLE_LINE,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (!state.isPhoneSynced) {
            StandaloneSessionButton(
                isWorkoutActive = state.isWorkoutActive,
                onStartStandalone = onStartStandalone,
                onStopStandalone = onStopStandalone,
            )
        }
    }
}

/**
 * 3-card triad displaying live Heart Rate (BPM), Calories (`cal`), and Time Spent (`mm:ss`).
 *
 * @param state Current [WearCompanionState].
 */
@Composable
private fun MetricsSummaryTriad(state: WearCompanionState) {
    val hrValue = state.heartRateBpm?.let { bpm -> "$bpm" } ?: "--"
    val calValue = "${state.caloriesKcal}"
    val timeValue = StrengthCalorieEstimator.formatElapsedTime(state.elapsedSeconds)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(WatchCardSurface, RoundedCornerShape(CardCornerRadius))
            .padding(horizontal = CardPaddingHorizontal, vertical = CardPaddingVertical)
            .testTag("wear_metrics_triad"),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetricCell(
            label = "HR",
            value = hrValue,
            unit = "bpm",
            accent = WatchCoral,
            testTag = "wear_metric_hr",
        )
        MetricCell(
            label = "CAL",
            value = calValue,
            unit = "cal",
            accent = WatchAmber,
            testTag = "wear_metric_cal",
        )
        MetricCell(
            label = "TIME",
            value = timeValue,
            unit = "elapsed",
            accent = WatchEmerald,
            testTag = "wear_metric_time",
        )
    }
}

/**
 * Single vertical metric cell showing uppercase caption, bold numeric reading, and optional unit.
 *
 * @param label Metric caption (`HR`, `CAL`, `TIME`).
 * @param value Formatted primary value.
 * @param unit Compact unit caption (`bpm`, `cal`, `elapsed`).
 * @param accent Highlight color for [value].
 * @param testTag Compose test tag for deterministic assertions.
 */
@Composable
private fun MetricCell(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    testTag: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.testTag(testTag),
    ) {
        Text(
            text = label,
            color = WatchTextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = SINGLE_LINE,
        )
        Text(
            text = value,
            color = accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = SINGLE_LINE,
        )
        if (unit.isNotEmpty()) {
            Text(
                text = unit,
                color = WatchTextMuted,
                fontSize = 10.sp,
                maxLines = SINGLE_LINE,
            )
        }
    }
}

/**
 * Standalone Start/End gym timer toggle shown when the watch is not tethered to an active phone workout.
 *
 * @param isWorkoutActive `true` when a standalone watch session is running.
 * @param onStartStandalone Starts elapsed time & calorie tracking on the watch.
 * @param onStopStandalone Ends the standalone watch session.
 */
@Composable
private fun StandaloneSessionButton(
    isWorkoutActive: Boolean,
    onStartStandalone: () -> Unit,
    onStopStandalone: () -> Unit,
) {
    if (isWorkoutActive) {
        OutlinedButton(
            onClick = onStopStandalone,
            contentPadding = PaddingValues(horizontal = ButtonHorizontalPadding, vertical = ButtonVerticalPadding),
            modifier = Modifier
                .fillMaxWidth()
                .height(ButtonHeightMin)
                .testTag("wear_stop_session_button"),
        ) {
            Text(
                text = "End Gym Session",
                fontSize = 12.sp,
                maxLines = SINGLE_LINE,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Button(
            onClick = onStartStandalone,
            colors = ButtonDefaults.buttonColors(containerColor = WatchCobalt, contentColor = WatchBackground),
            contentPadding = PaddingValues(horizontal = ButtonHorizontalPadding, vertical = ButtonVerticalPadding),
            modifier = Modifier
                .fillMaxWidth()
                .height(ButtonHeightMin)
                .testTag("wear_start_session_button"),
        ) {
            Text(
                text = "Start Gym",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = SINGLE_LINE,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Full-screen circular countdown displayed whenever a rest or circuit timeout is active.
 *
 * @param state Active-timer [WearCompanionState].
 * @param onAdd15Seconds Extends the running countdown by `+15s`.
 * @param onSkipTimer Cancels or advances past the active countdown.
 */
@Composable
private fun WearRestTimeoutScreen(
    state: WearCompanionState,
    onAdd15Seconds: () -> Unit,
    onSkipTimer: () -> Unit,
) {
    val progressFraction = if (state.timerTotalSeconds > 0) {
        (state.timerRemainingSeconds.toFloat() / state.timerTotalSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("wear_rest_timeout_screen"),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progressFraction },
            colors = ProgressIndicatorDefaults.colors(
                indicatorColor = WatchCobalt,
                trackColor = WatchCardSurface,
            ),
            strokeWidth = IndicatorStrokeWidth,
            modifier = Modifier.fillMaxSize().padding(4.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = OuterRoundPadding, vertical = TopTimePadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = state.timerLabel,
                color = WatchCobalt,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = SINGLE_LINE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("wear_timer_label"),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = StrengthCalorieEstimator.formatCountdown(state.timerRemainingSeconds),
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                maxLines = SINGLE_LINE,
                modifier = Modifier.testTag("wear_timer_countdown"),
            )
            val hrBadge = state.heartRateBpm?.let { bpm -> "♥ $bpm bpm" } ?: "♥ -- bpm"
            Text(
                text = hrBadge,
                color = WatchCoral,
                fontSize = 12.sp,
                maxLines = SINGLE_LINE,
                modifier = Modifier.testTag("wear_timer_hr_pill"),
            )
            Spacer(modifier = Modifier.height(TimerButtonTopGap))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TimerButtonRowInset),
                horizontalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                FilledTonalButton(
                    onClick = onAdd15Seconds,
                    contentPadding = PaddingValues(
                        horizontal = TimerButtonHorizontalPadding,
                        vertical = ButtonVerticalPadding,
                    ),
                    modifier = Modifier
                        .weight(FULL_WEIGHT)
                        .height(TimerButtonHeight)
                        .testTag("wear_add_15s_button"),
                ) {
                    Text(
                        text = "+15s",
                        fontSize = 12.sp,
                        maxLines = SINGLE_LINE,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedButton(
                    onClick = onSkipTimer,
                    contentPadding = PaddingValues(
                        horizontal = TimerButtonHorizontalPadding,
                        vertical = ButtonVerticalPadding,
                    ),
                    modifier = Modifier
                        .weight(FULL_WEIGHT)
                        .height(TimerButtonHeight)
                        .testTag("wear_skip_timer_button"),
                ) {
                    Text(
                        text = "Skip",
                        fontSize = 12.sp,
                        maxLines = SINGLE_LINE,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * Preview of the main watch screen when no rest timeout is active (HR, calories, and time spent).
 */
@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun WearGymMainMetricsPreview() {
    WearStrengthScreen(
        state = WearCompanionState(
            isWorkoutActive = true,
            isPhoneSynced = true,
            workoutTitle = "Heavy Benchpress",
            heartRateBpm = 132,
            caloriesKcal = 148,
            elapsedSeconds = 1125L,
            isTimerRunning = false,
            hasSensorPermission = true,
        ),
        onStartTimer = {},
        onAdd15Seconds = {},
        onSkipTimer = {},
        onStartStandalone = {},
        onStopStandalone = {},
        onRequestSensorPermission = {},
    )
}

/**
 * Preview of the active wrist rest-timer countdown screen.
 */
@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun WearRestTimeoutPreview() {
    WearStrengthScreen(
        state = WearCompanionState(
            isWorkoutActive = true,
            isPhoneSynced = true,
            workoutTitle = "Heavy Benchpress",
            heartRateBpm = 138,
            caloriesKcal = 152,
            elapsedSeconds = 1160L,
            isTimerRunning = true,
            timerLabel = "Rest Timer",
            timerRemainingSeconds = 75,
            timerTotalSeconds = 90,
            hasSensorPermission = true,
        ),
        onStartTimer = {},
        onAdd15Seconds = {},
        onSkipTimer = {},
        onStartStandalone = {},
        onStopStandalone = {},
        onRequestSensorPermission = {},
    )
}
