package com.ravi.fit.ui.strength

import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.TailorSheetUiState
import com.ravi.fit.domain.strength.TailoredCircuitSpec
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

/** Horizontal padding inside [TailorWorkoutSheet]. */
private val SheetHorizontalPadding = 16.dp

/** Bottom padding inside [TailorWorkoutSheet]. */
private val SheetBottomPadding = 24.dp

/** Vertical gap between primary sections inside [TailorWorkoutSheet]. */
private val SectionSpacing = 12.dp

/** Compact vertical gap inside cards and rationale blocks. */
private val InnerSpacing = 8.dp

/** Tight horizontal gap between chips and `±2.5` nudge buttons. */
private val TightSpacing = 6.dp

/** Minimum touch-target height (`48.dp`) across chips and CTAs. */
private val TouchTargetMinHeight = 48.dp

/** Corner radius for pills inside the tailor sheet. */
private val PillCornerRadius = 16.dp

/** Corner radius for rationale and diff cards inside the tailor sheet. */
private val CardCornerRadius = 12.dp

/** Standard hairline border stroke (`1.dp`) for rationale and diff cards. */
private val HairlineBorderWidth = 1.dp

/** Active Coach thinking border stroke (`1.5.dp`) for the Cobalt→Emerald glow. */
private val ThinkingGlowBorderWidth = 1.5.dp

/** Subtle outer aura stroke width (`4.dp`) drawn behind the rationale card while thinking. */
private val ThinkingGlowAuraWidth = 4.dp

/** Horizontal padding inside pills and badges. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside pills and badges. */
private val PillVerticalPadding = 4.dp

/** Internal padding inside rationale and prescription diff cards. */
private val CardInnerPadding = 12.dp

/** Compact padding inside `−2.5` / `+2.5` micro-nudge buttons. */
private val NudgeButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)

/** Leading check icon size inside selected readiness and time [FilterChip] pills. */
private val ChipCheckIconSize = 16.dp

/** Border width applied to readiness and time [FilterChip] pills. */
private val SelectedChipBorderWidth = 1.dp

/** Zero elevation (`0.dp`) preserving flat hairline card layering. */
private val ZeroElevation = 0.dp

private const val WEIGHT_NUDGE_LBS = 2.5
private const val FLEX_WEIGHT = 1f
private const val SINGLE_LINE = 1
private const val DIFF_ARROW_TOKEN = " → "
private const val PREVIEW_WIDTH_DP = 411
private const val THINKING_GLOW_DURATION_MS = 1_400
private const val THINKING_GLOW_PHASE_START = 0f
private const val THINKING_GLOW_PHASE_END = 1f
private const val THINKING_CONTAINER_BLEND_MAX = 0.35f
private const val THINKING_STATIC_CONTAINER_BLEND = 0.2f
private const val THINKING_AURA_ALPHA = 0.18f
private const val IDLE_RATIONALE_BORDER_ALPHA = 0.55f
private const val DEFAULT_ANIMATOR_SCALE = 1f
private const val ZERO_ANIMATOR_SCALE = 0f

/**
 * `0ms` offline-first [ModalBottomSheet] allowing the athlete to tailor a strength workout or timed
 * circuit for today's lower-body readiness and time budget without mutating the master template.
 *
 * @param sheetState Reactive [TailorSheetUiState] containing the active [TailoredWorkoutPlan].
 * @param onDismiss Callback closing the sheet without starting or applying changes.
 * @param onSelectLegs Callback invoked with [LegsReadiness] when a Legs chip is selected.
 * @param onSelectTime Callback invoked with [TimeBudget] when a Time chip is selected.
 * @param onNudgeWeight Callback invoked with `(slotIndex, deltaLbs)` for `±2.5 lb` micro-adjustments.
 * @param onConfirmTailored Callback confirming and starting/applying the tailored workout.
 * @param onStartRawTemplate Callback starting the raw template with previous loads instead.
 * @param modifier Optional [Modifier] applied to the [ModalBottomSheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TailorWorkoutSheet(
    sheetState: TailorSheetUiState,
    onDismiss: () -> Unit,
    onSelectLegs: (LegsReadiness) -> Unit,
    onSelectTime: (TimeBudget) -> Unit,
    onNudgeWeight: (Int, Double) -> Unit,
    onConfirmTailored: () -> Unit,
    onStartRawTemplate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val plan = sheetState.activePlan ?: return
    val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = modalState,
        modifier = modifier,
    ) {
        TailorWorkoutSheetBody(
            sheetState = sheetState,
            plan = plan,
            onDismiss = onDismiss,
            onSelectLegs = onSelectLegs,
            onSelectTime = onSelectTime,
            onNudgeWeight = onNudgeWeight,
            onConfirmTailored = onConfirmTailored,
            onStartRawTemplate = onStartRawTemplate,
        )
    }
}

/**
 * Root column inside [ModalBottomSheet] separating the fixed readiness/rationale header,
 * scrollable prescription diffs, and sticky bottom CTA row.
 *
 * @param sheetState Current [TailorSheetUiState].
 * @param plan Active [TailoredWorkoutPlan] displayed in the sheet.
 * @param onDismiss Callback closing the sheet.
 * @param onSelectLegs Callback selecting [LegsReadiness].
 * @param onSelectTime Callback selecting [TimeBudget].
 * @param onNudgeWeight Callback nudging slot load by `±2.5 lb`.
 * @param onConfirmTailored Callback confirming the tailored prescription.
 * @param onStartRawTemplate Callback launching the raw template without tailoring.
 */
@Composable
internal fun TailorWorkoutSheetBody(
    sheetState: TailorSheetUiState,
    plan: TailoredWorkoutPlan,
    onDismiss: () -> Unit,
    onSelectLegs: (LegsReadiness) -> Unit,
    onSelectTime: (TimeBudget) -> Unit,
    onNudgeWeight: (Int, Double) -> Unit,
    onConfirmTailored: () -> Unit,
    onStartRawTemplate: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(start = SheetHorizontalPadding, end = SheetHorizontalPadding, bottom = SheetBottomPadding)
            .testTag("tailor_workout_sheet"),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        TailorSheetHeader(plan = plan, isApplyToActiveSession = sheetState.isApplyToActiveSession)
        TailorFilterChipsSection(
            legsReadiness = sheetState.legsReadiness,
            timeBudget = sheetState.timeBudget,
            onSelectLegs = onSelectLegs,
            onSelectTime = onSelectTime,
        )
        TailorRationaleBox(
            plan = plan,
            isRefiningWithCoach = sheetState.isRefiningWithCoach,
            coachAdjustedCount = sheetState.coachAdjustedCount,
        )
        Column(
            modifier = Modifier
                .weight(FLEX_WEIGHT, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(InnerSpacing),
        ) {
            TailorPrescriptionBody(plan = plan, onNudgeWeight = onNudgeWeight)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TailorStickyBottomActions(
            isApplyToActiveSession = sheetState.isApplyToActiveSession,
            onConfirmTailored = onConfirmTailored,
            onStartRawTemplate = {
                onDismiss()
                onStartRawTemplate(plan.templateId)
            },
        )
    }
}

/**
 * Header displaying the tailored routine title, continuity context pill, and non-destructive
 * scope captions.
 *
 * @param plan Active [TailoredWorkoutPlan].
 * @param isApplyToActiveSession `true` when editing uncompleted sets of an in-progress workout.
 */
@Composable
private fun TailorSheetHeader(
    plan: TailoredWorkoutPlan,
    isApplyToActiveSession: Boolean,
) {
    val semantics = FitThemeTokens.semanticColors
    val isLayoff = plan.layoffTier != LayoffTier.NORMAL_1_10D
    val pillContainer = if (isLayoff) semantics.cautionContainer else semantics.coachContainer
    val pillContent = if (isLayoff) semantics.onCautionContainer else semantics.onCoachContainer

    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        Text(
            text = "Tailor ${plan.templateTitle}",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = pillContainer,
            contentColor = pillContent,
        ) {
            Text(
                text = plan.contextPillText,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
            )
        }
        Text(
            text = "Today only · routine unchanged",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isApplyToActiveSession) {
            Text(
                text = "Updates uncompleted sets only — completed sets stay untouched.",
                style = MaterialTheme.typography.labelSmall,
                color = semantics.coachAccent,
            )
        }
    }
}

/**
 * Two orthogonal `48.dp` [FilterChip] rows selecting [LegsReadiness] and [TimeBudget] in `0ms`.
 *
 * @param legsReadiness Currently selected [LegsReadiness].
 * @param timeBudget Currently selected [TimeBudget].
 * @param onSelectLegs Callback invoked when a Legs chip is clicked.
 * @param onSelectTime Callback invoked when a Time chip is clicked.
 */
@Composable
private fun TailorFilterChipsSection(
    legsReadiness: LegsReadiness,
    timeBudget: TimeBudget,
    onSelectLegs: (LegsReadiness) -> Unit,
    onSelectTime: (TimeBudget) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InnerSpacing),
        ) {
            Text(text = "Legs", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ReadinessFilterChip("Fresh", legsReadiness == LegsReadiness.FRESH, "tailor_legs_FRESH") {
                onSelectLegs(LegsReadiness.FRESH)
            }
            ReadinessFilterChip("Normal", legsReadiness == LegsReadiness.NORMAL, "tailor_legs_NORMAL") {
                onSelectLegs(LegsReadiness.NORMAL)
            }
            ReadinessFilterChip("Sore", legsReadiness == LegsReadiness.SORE_PROTECT_RUN, "tailor_legs_SORE_PROTECT_RUN") {
                onSelectLegs(LegsReadiness.SORE_PROTECT_RUN)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InnerSpacing),
        ) {
            Text(text = "Time", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ReadinessFilterChip("Full", timeBudget == TimeBudget.FULL, "tailor_time_FULL") {
                onSelectTime(TimeBudget.FULL)
            }
            ReadinessFilterChip("30-Min Express", timeBudget == TimeBudget.EXPRESS_30M, "tailor_time_EXPRESS_30M") {
                onSelectTime(TimeBudget.EXPRESS_30M)
            }
        }
    }
}

/**
 * Accessible `48.dp` [FilterChip] used for readiness and time-budget options.
 *
 * @param label Visible chip text.
 * @param selected Whether this option is currently active.
 * @param tag Deterministic Compose `testTag`.
 * @param onClick Callback invoked when tapped.
 */
@Composable
private fun ReadinessFilterChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(ChipCheckIconSize),
                )
            }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = semantics.coachContainer,
            selectedLabelColor = semantics.onCoachContainer,
            selectedLeadingIconColor = semantics.coachAccent,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = semantics.coachAccent,
            selectedBorderWidth = SelectedChipBorderWidth,
        ),
        label = { Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE) },
        modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinHeight).testTag(tag),
    )
}

/**
 * Checks whether system animator settings allow continuous UI animations so the Cobalt→Emerald
 * Coach thinking glow automatically degrades to a calm static frame under reduced motion.
 */
@Composable
private fun isMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                DEFAULT_ANIMATOR_SCALE,
            )
        }.getOrDefault(DEFAULT_ANIMATOR_SCALE)
        ValueAnimator.areAnimatorsEnabled() && scale > ZERO_ANIMATOR_SCALE
    }
}

/**
 * Cobalt hairline rationale surface explaining why loads, sets, or circuit intervals were adjusted,
 * animating a subtle reduced-motion-safe Cobalt→Emerald thinking glow while [isRefiningWithCoach]
 * is `true`.
 *
 * @param plan Active [TailoredWorkoutPlan].
 * @param isRefiningWithCoach `true` while the background Gemini multi-variant request is in flight.
 * @param coachAdjustedCount Number of exercise/circuit values adjusted by Gemini.
 */
@Composable
private fun TailorRationaleBox(
    plan: TailoredWorkoutPlan,
    isRefiningWithCoach: Boolean,
    coachAdjustedCount: Int,
) {
    val statusText = resolveCoachRefinementStatus(
        isRefiningWithCoach = isRefiningWithCoach,
        isCoachRefined = plan.isCoachRefined,
        coachAdjustedCount = coachAdjustedCount,
    )
    if (plan.rationale.isBlank() && statusText == null) return
    val semantics = FitThemeTokens.semanticColors
    val motionEnabled = isMotionEnabled()
    val glowPhase = if (isRefiningWithCoach && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "tailor_coach_thinking_glow")
        val animatedPhase by transition.animateFloat(
            initialValue = THINKING_GLOW_PHASE_START,
            targetValue = THINKING_GLOW_PHASE_END,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = THINKING_GLOW_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tailor_coach_thinking_phase",
        )
        animatedPhase
    } else {
        THINKING_GLOW_PHASE_START
    }

    val containerColor = when {
        isRefiningWithCoach && motionEnabled -> lerp(
            semantics.coachContainer,
            semantics.zoneContainer,
            glowPhase * THINKING_CONTAINER_BLEND_MAX,
        )
        isRefiningWithCoach -> lerp(
            semantics.coachContainer,
            semantics.zoneContainer,
            THINKING_STATIC_CONTAINER_BLEND,
        )
        else -> semantics.coachContainer
    }
    val borderBrush = if (isRefiningWithCoach) {
        val startColor = lerp(semantics.coachAccent, semantics.zoneAccent, glowPhase)
        val endColor = lerp(semantics.zoneAccent, semantics.coachAccent, glowPhase)
        Brush.linearGradient(colors = listOf(startColor, endColor))
    } else {
        null
    }
    val borderStroke = if (borderBrush != null) {
        BorderStroke(ThinkingGlowBorderWidth, borderBrush)
    } else {
        BorderStroke(HairlineBorderWidth, semantics.coachAccent.copy(alpha = IDLE_RATIONALE_BORDER_ALPHA))
    }
    val auraModifier = if (borderBrush != null) {
        Modifier.drawBehind {
            val radiusPx = CardCornerRadius.toPx()
            drawRoundRect(
                brush = borderBrush,
                topLeft = Offset.Zero,
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                alpha = THINKING_AURA_ALPHA,
                style = Stroke(width = ThinkingGlowAuraWidth.toPx()),
            )
        }
    } else {
        Modifier
    }
    val thinkingSemanticsModifier = if (isRefiningWithCoach) {
        Modifier.semantics {
            stateDescription = if (motionEnabled) "Thinking glow active" else "Thinking static"
        }
    } else {
        Modifier
    }

    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = containerColor,
        contentColor = semantics.onCoachContainer,
        border = borderStroke,
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier
            .fillMaxWidth()
            .then(auraModifier)
            .then(thinkingSemanticsModifier)
            .testTag("tailor_rationale_box"),
    ) {
        Column(modifier = Modifier.padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
            if (plan.rationale.isNotBlank()) {
                Text(text = plan.rationale, style = MaterialTheme.typography.bodySmall)
            }
            if (statusText != null) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isRefiningWithCoach) {
                        lerp(semantics.coachAccent, semantics.zoneAccent, glowPhase)
                    } else {
                        semantics.coachAccent
                    },
                )
            }
        }
    }
}

/**
 * Renders either the interval-only circuit card (zero `lb` or `RIR` text) or the strength
 * exercise before/after diff list with `🎯 RIR` badges and `±2.5` weight nudge buttons.
 *
 * @param plan Active [TailoredWorkoutPlan].
 * @param onNudgeWeight Callback invoked with `(slotIndex, deltaLbs)`.
 */
@Composable
private fun TailorPrescriptionBody(
    plan: TailoredWorkoutPlan,
    onNudgeWeight: (Int, Double) -> Unit,
) {
    val circuitSpec = plan.circuitSpec
    if (plan.isTimedCircuit && circuitSpec != null) {
        TailoredCircuitSpecCard(spec = circuitSpec, stations = plan.exerciseDiffs)
        return
    }
    plan.exerciseDiffs.forEach { diff ->
        TailoredStrengthDiffRow(diff = diff, onNudgeWeight = onNudgeWeight)
    }
}

/**
 * Interval-only hairline prescription card for timed circuits showing rounds, work/transition/rest
 * durations, estimated total minutes, and station names with zero `lb` or `RIR` text.
 *
 * @param spec [TailoredCircuitSpec] prescribing rounds and interval durations.
 * @param stations Ordered [TailoredExerciseDiff] stations belonging to the circuit.
 */
@Composable
private fun TailoredCircuitSpecCard(
    spec: TailoredCircuitSpec,
    stations: List<TailoredExerciseDiff>,
) {
    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier.fillMaxWidth().testTag("tailor_circuit_spec_card"),
    ) {
        Column(modifier = Modifier.padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
            Text(
                text = "Circuit Interval Prescription",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Rounds: ${spec.previousRounds} → ${spec.prescribedRounds} · " +
                    "Work: ${spec.previousWorkSeconds}s → ${spec.prescribedWorkSeconds}s",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Transition: ${spec.prescribedTransitionSeconds}s · Rest: ${spec.prescribedRestSeconds}s",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Est. ${spec.estimatedTotalMinutes} min total",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            stations.forEach { station ->
                val stationSeconds = station.prescribedSets.firstOrNull()?.repsOrSeconds ?: spec.prescribedWorkSeconds
                val stationSets = station.prescribedSets.size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = station.exerciseName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(FLEX_WEIGHT),
                    )
                    Text(
                        text = "${stationSeconds}s × $stationSets",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Single hairline exercise diff card showing exercise name, optional Cobalt Coach swap provenance
 * caption, styled before/after summary (strikethrough old load, bold new load, and set-count delta),
 * `🎯 RIR` Cobalt badge, and `48.dp` `−2.5` / `+2.5` buttons when untimed and weighted or assisted.
 *
 * @param diff [TailoredExerciseDiff] row to display.
 * @param onNudgeWeight Callback invoked with `(slotIndex, deltaLbs)` on nudge clicks.
 */
@Composable
private fun TailoredStrengthDiffRow(
    diff: TailoredExerciseDiff,
    onNudgeWeight: (Int, Double) -> Unit,
) {
    val targetRir = diff.prescribedSets.firstOrNull { it.targetRir != null }?.targetRir
    val canNudgeWeight = !diff.prescribedSets.firstOrNull().let { it == null || it.isTimedSet } &&
        (diff.isAssistedMovement || diff.prescribedSets.any { it.weightLbs > 0.0 })
    val semantics = FitThemeTokens.semanticColors
    val styledSummary = buildStyledDiffSummary(
        diff = diff,
        strikeColor = MaterialTheme.colorScheme.onSurfaceVariant,
        emphasisColor = MaterialTheme.colorScheme.onSurface,
    )

    Surface(
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = ZeroElevation,
        shadowElevation = ZeroElevation,
        modifier = Modifier.fillMaxWidth().testTag("tailor_diff_${diff.slotIndex}"),
    ) {
        Column(modifier = Modifier.padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InnerSpacing),
            ) {
                Text(
                    text = diff.exerciseName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(FLEX_WEIGHT),
                )
                if (targetRir != null) {
                    Surface(
                        shape = RoundedCornerShape(PillCornerRadius),
                        color = semantics.coachContainer,
                        contentColor = semantics.onCoachContainer,
                    ) {
                        Text(
                            text = "🎯 RIR $targetRir",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
                        )
                    }
                }
            }
            if (!diff.swappedFromExerciseName.isNullOrBlank()) {
                Text(
                    text = "🎯 Swapped from ${diff.swappedFromExerciseName}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = semantics.coachAccent,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TightSpacing),
            ) {
                Text(
                    text = styledSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(FLEX_WEIGHT),
                )
                if (canNudgeWeight) {
                    OutlinedButton(
                        onClick = { onNudgeWeight(diff.slotIndex, -WEIGHT_NUDGE_LBS) },
                        contentPadding = NudgeButtonPadding,
                        modifier = Modifier
                            .defaultMinSize(minHeight = TouchTargetMinHeight)
                            .testTag("tailor_nudge_minus_${diff.slotIndex}"),
                    ) { Text(text = "−2.5", style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE) }
                    OutlinedButton(
                        onClick = { onNudgeWeight(diff.slotIndex, WEIGHT_NUDGE_LBS) },
                        contentPadding = NudgeButtonPadding,
                        modifier = Modifier
                            .defaultMinSize(minHeight = TouchTargetMinHeight)
                            .testTag("tailor_nudge_plus_${diff.slotIndex}"),
                    ) { Text(text = "+2.5", style = MaterialTheme.typography.labelMedium, maxLines = SINGLE_LINE) }
                }
            }
        }
    }
}

/**
 * Formats [TailoredExerciseDiff.summaryBeforeAfter] with strikethrough styling on the prior load
 * before `" → "`, bold emphasis on the new prescribed load, and an optional `" · X→Y sets"` delta.
 *
 * @param diff Source [TailoredExerciseDiff] entry.
 * @param strikeColor Muted color applied to struck-through prior loads and set-count metadata.
 * @param emphasisColor High-contrast foreground color applied to the prescribed load.
 */
private fun buildStyledDiffSummary(
    diff: TailoredExerciseDiff,
    strikeColor: Color,
    emphasisColor: Color,
): AnnotatedString = buildAnnotatedString {
    val summary = diff.summaryBeforeAfter
    val arrowIndex = summary.indexOf(DIFF_ARROW_TOKEN)
    if (arrowIndex >= 0) {
        val oldPart = summary.substring(0, arrowIndex)
        val newPart = summary.substring(arrowIndex + DIFF_ARROW_TOKEN.length)
        withStyle(SpanStyle(color = strikeColor, textDecoration = TextDecoration.LineThrough)) {
            append(oldPart)
        }
        withStyle(SpanStyle(color = strikeColor)) {
            append(DIFF_ARROW_TOKEN)
        }
        withStyle(SpanStyle(color = emphasisColor, fontWeight = FontWeight.SemiBold)) {
            append(newPart)
        }
    } else {
        withStyle(SpanStyle(color = emphasisColor, fontWeight = FontWeight.SemiBold)) {
            append(summary)
        }
    }
    if (diff.previousSetCount != diff.prescribedSets.size) {
        withStyle(SpanStyle(color = strikeColor)) {
            append(" · ${diff.previousSetCount}→${diff.prescribedSets.size} sets")
        }
    }
}

/**
 * Sticky bottom CTA bar presenting the primary Cobalt tailored launch/apply button and an optional
 * `"Use last loads instead"` fallback action.
 *
 * @param isApplyToActiveSession `true` when applying mid-session rather than starting fresh.
 * @param onConfirmTailored Callback starting or applying the tailored workout.
 * @param onStartRawTemplate Callback starting the raw template with previous loads.
 */
@Composable
private fun TailorStickyBottomActions(
    isApplyToActiveSession: Boolean,
    onConfirmTailored: () -> Unit,
    onStartRawTemplate: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing), horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick = onConfirmTailored,
            colors = ButtonDefaults.buttonColors(
                containerColor = semantics.coachAccent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("start_tailored_workout_button"),
        ) {
            Text(
                text = if (isApplyToActiveSession) "Apply Tailored Loads" else "Start Tailored Workout",
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (!isApplyToActiveSession) {
            TextButton(
                onClick = onStartRawTemplate,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("tailor_start_raw_button"),
            ) {
                Text(text = "Use last loads instead", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * Resolves the subtle Gemini refinement status label inside the rationale box, or `null` when idle.
 *
 * @param isRefiningWithCoach `true` while Gemini tailoring is running in the background.
 * @param isCoachRefined `true` when the displayed plan carries Gemini refinements.
 * @param coachAdjustedCount Number of exercise or circuit values modified by Gemini.
 */
private fun resolveCoachRefinementStatus(
    isRefiningWithCoach: Boolean,
    isCoachRefined: Boolean,
    coachAdjustedCount: Int,
): String? = when {
    isRefiningWithCoach -> "Refining with Coach..."
    isCoachRefined && coachAdjustedCount > 0 -> "Coach adjusted $coachAdjustedCount values ✨"
    isCoachRefined -> "Coach refined ✨"
    else -> null
}

/**
 * Builds a sample [TailorSheetUiState] for Compose Previews.
 */
private fun buildPreviewTailorSheetState(isRefining: Boolean = false): TailorSheetUiState {
    val template = StrengthSeedCatalog.defaultTemplates()
        .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
    val diff0 = TailoredExerciseDiff(
        slotIndex = 0,
        exerciseId = "barbell_back_squat",
        exerciseName = "Barbell Back Squat",
        movementPattern = MovementPattern.SQUAT,
        isAssistedMovement = false,
        previousTopWeightLbs = 185.0,
        prescribedSets = listOf(
            PrescribedSetSpec(1, SetType.WARMUP, 120.0, 5, false, null),
            PrescribedSetSpec(2, SetType.TOP, 170.0, 5, false, 3),
        ),
        summaryBeforeAfter = StrengthContinuityEngine.formatExerciseDiffSummary(
            185.0,
            listOf(PrescribedSetSpec(2, SetType.TOP, 170.0, 5, false, 3)),
            false,
        ),
    )
    val plan = TailoredWorkoutPlan(
        templateId = template.templateId,
        templateTitle = template.title,
        isTimedCircuit = false,
        layoffTier = LayoffTier.RE_ENTRY_11_20D,
        daysSinceSameTemplate = 14,
        contextPillText = "14d gap · Re-entry",
        rationale = "11–20d gap detected: trimmed ~7.5% at 🎯 RIR 3 to avoid delayed soreness spikes.",
        focusBadge = "Re-entry",
        legsReadiness = LegsReadiness.NORMAL,
        timeBudget = TimeBudget.FULL,
        exerciseDiffs = listOf(diff0),
        isCoachRefined = !isRefining,
    )
    return TailorSheetUiState(
        isOpen = true,
        template = template,
        activePlan = plan,
        isRefiningWithCoach = isRefining,
        coachAdjustedCount = if (isRefining) 0 else 2,
    )
}

/**
 * Light-mode Compose Preview of [TailorWorkoutSheetBody].
 */
@Preview(name = "Tailor Workout Sheet - Light", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun TailorWorkoutSheetLightPreview() {
    val state = buildPreviewTailorSheetState()
    FitTheme(darkTheme = false) {
        Surface {
            TailorWorkoutSheetBody(
                sheetState = state,
                plan = state.activePlan!!,
                onDismiss = {},
                onSelectLegs = {},
                onSelectTime = {},
                onNudgeWeight = { _, _ -> },
                onConfirmTailored = {},
                onStartRawTemplate = {},
            )
        }
    }
}

/**
 * Dark-mode Compose Preview of [TailorWorkoutSheetBody] with active Coach thinking glow.
 */
@Preview(name = "Tailor Workout Sheet - Dark Thinking", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun TailorWorkoutSheetDarkPreview() {
    val state = buildPreviewTailorSheetState(isRefining = true)
    FitTheme(darkTheme = true) {
        Surface {
            TailorWorkoutSheetBody(
                sheetState = state,
                plan = state.activePlan!!,
                onDismiss = {},
                onSelectLegs = {},
                onSelectTime = {},
                onNudgeWeight = { _, _ -> },
                onConfirmTailored = {},
                onStartRawTemplate = {},
            )
        }
    }
}
