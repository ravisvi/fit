package com.ravi.fit.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.hybrid.HybridTodaySummary
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import com.ravi.fit.domain.strength.WorkoutTemplate
import com.ravi.fit.ui.theme.FitTheme

/** Outer screen padding for the Today hub. */
private val ScreenPadding = 16.dp

/** Vertical gap between top-level cards on Today. */
private val SectionSpacing = 14.dp

/** Internal padding inside Today summary and quick-launch cards. */
private val CardPadding = 16.dp

/** Vertical spacing between elements inside a card. */
private val CardItemSpacing = 10.dp

/** Horizontal spacing inside the Weekly Adherence Ring + metrics row. */
private val AdherenceRowSpacing = 16.dp

/** Compact vertical gap between paired titles and subtitles. */
private val TextPairSpacing = 4.dp

/** Horizontal spacing between inline pill icons and labels. */
private val InlineSpacing = 8.dp

/** Corner radius for the Active Zone 2 summary pill and badges. */
private val PillCornerRadius = 24.dp

/** Horizontal padding inside the Active Zone 2 summary pill. */
private val PillHorizontalPadding = 14.dp

/** Vertical padding inside the Active Zone 2 summary pill. */
private val PillVerticalPadding = 8.dp

/** Compact horizontal padding inside status and tag pills. */
private val TagPillHorizontalPadding = 10.dp

/** Compact vertical padding inside status and tag pills. */
private val TagPillVerticalPadding = 4.dp

/** Diameter of the circular Weekly Hybrid Adherence Ring. */
private val AdherenceRingSize = 68.dp

/** Stroke thickness of the circular Weekly Hybrid Adherence Ring. */
private val AdherenceRingStrokeWidth = 7.dp

/** Minimum accessible touch target height for primary CTA buttons. */
private val TouchTargetMinHeight = 48.dp

/** Default zero workout count when no sessions are logged in the current week. */
private const val DEFAULT_COMPLETED_WORKOUTS = 0

/** Singular count constant used for workout breakdown pluralization. */
private const val SINGLE_ITEM_COUNT = 1

/** Minimum adherence progress threshold above which the active ring arc is drawn. */
private const val MIN_ADHERENCE_PROGRESS = 0f

/** Template index used for the dark-mode Next Recommended Lift preview. */
private const val PREVIEW_NEXT_TEMPLATE_INDEX = 1

/** Start angle in degrees (`12 o'clock`) for the circular adherence arc. */
private const val RING_START_ANGLE_DEGREES = -90f

/** Full circle sweep angle in degrees (`360°`). */
private const val RING_FULL_SWEEP_DEGREES = 360f

/** Alpha applied to the circular adherence background track. */
private const val RING_TRACK_ALPHA = 0.2f

/** Full layout weight for flexible header titles in horizontal rows. */
private const val TITLE_FILL_WEIGHT = 1f

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/** Custom Zone 2 floor BPM rendered in the dark-mode preview. */
private const val PREVIEW_DARK_FLOOR_BPM = 128

/** Custom Zone 2 ceiling BPM rendered in the dark-mode preview. */
private const val PREVIEW_DARK_CEILING_BPM = 146

/** Custom weekly hybrid goal rendered in the dark-mode preview. */
private const val PREVIEW_DARK_WEEKLY_GOAL = 4

/** Sample completed runs rendered in the dark-mode preview. */
private const val PREVIEW_DARK_RUNS = 2

/** Sample completed strength sessions rendered in the dark-mode preview. */
private const val PREVIEW_DARK_STRENGTH = 1

/** Sample streak weeks rendered in the dark-mode preview. */
private const val PREVIEW_DARK_STREAK_WEEKS = 2

/** Sample hours elapsed since Heavy Squat in the dark-mode preview. */
private const val PREVIEW_DARK_FATIGUE_HOURS = 26

/** Sample conservative recovery ceiling BPM rendered in the dark-mode preview. */
private const val PREVIEW_DARK_RECOVERY_CAP_BPM = 141

/** Sample run start epoch millis for the dark-mode preview. */
private const val PREVIEW_RUN_START_MILLIS = 1_795_530_600_000L

/** Sample run duration in seconds for the dark-mode preview. */
private const val PREVIEW_RUN_DURATION_SECONDS = 2_400L

/** Sample run distance in meters for the dark-mode preview. */
private const val PREVIEW_RUN_DISTANCE_METERS = 5_800.0

/** Sample run pace in sec/km for the dark-mode preview. */
private const val PREVIEW_RUN_PACE_SEC_PER_KM = 414

/** Sample run average BPM for the dark-mode preview. */
private const val PREVIEW_RUN_AVG_BPM = 137

/** Sample run max BPM for the dark-mode preview. */
private const val PREVIEW_RUN_MAX_BPM = 144

/** Sample below-zone seconds for the dark-mode preview. */
private const val PREVIEW_RUN_BELOW_SEC = 180L

/** Sample in-Zone-2 seconds for the dark-mode preview. */
private const val PREVIEW_RUN_IN_ZONE_SEC = 2_100L

/** Sample above-zone seconds for the dark-mode preview. */
private const val PREVIEW_RUN_ABOVE_SEC = 120L

/** Sample Efficiency Factor for the dark-mode preview. */
private const val PREVIEW_RUN_EF = 1.06

/** Sample first-half Efficiency Factor for the dark-mode preview. */
private const val PREVIEW_RUN_FIRST_EF = 1.08

/** Sample second-half Efficiency Factor for the dark-mode preview. */
private const val PREVIEW_RUN_SECOND_EF = 1.04

/** Sample cardiac drift percent for the dark-mode preview. */
private const val PREVIEW_RUN_DRIFT_PERCENT = 3.7

/**
 * Decluttered Today Hybrid Command Center displaying the active Zone 2 heart-rate pill,
 * circular Weekly Adherence Ring + consistency streak, optional `24–36h` Heavy Squat/Deadlift
 * lower-body fatigue guardrail, 1-tap Nike Run Club launchpad, 1-tap Next Recommended Lift card,
 * and latest synced run summary card inside a pull-to-refresh container.
 *
 * @param settings Current [UserSettings] providing Zone 2 BPM bounds and weekly workout target.
 * @param onNavigateToRuns Callback retained for legacy callers when navigating to Runs.
 * @param onNavigateToStrength Callback invoked when opening the Strength Hub fallback CTA.
 * @param completedWorkoutsThisWeek Fallback weekly workout count when [hybridSummary] is omitted.
 * @param latestRun Most recent synced [AnalyzedRun] to preview on Today, or `null` if none.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 * @param hybridSummary Optional [HybridTodaySummary] combining runs, strength, streak, and fatigue.
 * @param nextRecommendedTemplate Optional next [WorkoutTemplate] queued in the Strength rotation.
 * @param onStartNextLift Callback invoked with `templateId` when `"Start Next Lift"` is tapped.
 * @param isSyncingRuns Whether Health Connect run ingestion is currently refreshing.
 * @param onSyncRuns Callback invoked when the user pulls to refresh Today.
 * @param modifier Optional [Modifier] applied to the pull-to-refresh root container.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("UNUSED_PARAMETER")
@Composable
fun TodayScreen(
    settings: UserSettings,
    onNavigateToRuns: () -> Unit,
    onNavigateToStrength: () -> Unit,
    completedWorkoutsThisWeek: Int = DEFAULT_COMPLETED_WORKOUTS,
    latestRun: AnalyzedRun? = null,
    onLaunchNrc: () -> Unit = {},
    onOpenRunDetail: (String) -> Unit = {},
    hybridSummary: HybridTodaySummary? = null,
    nextRecommendedTemplate: WorkoutTemplate? = null,
    onStartNextLift: (String) -> Unit = {},
    isSyncingRuns: Boolean = false,
    onSyncRuns: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val effectiveSummary = resolveEffectiveSummary(
        hybridSummary = hybridSummary,
        completedWorkoutsThisWeek = completedWorkoutsThisWeek,
        weeklyGoalSessions = settings.weeklyGoalSessions,
    )
    PullToRefreshBox(
        isRefreshing = isSyncingRuns,
        onRefresh = onSyncRuns,
        modifier = modifier
            .fillMaxSize()
            .testTag("today_pull_refresh"),
    ) {
        TodayContentColumn(
            settings = settings,
            effectiveSummary = effectiveSummary,
            latestRun = latestRun,
            nextRecommendedTemplate = nextRecommendedTemplate,
            onLaunchNrc = onLaunchNrc,
            onStartNextLift = onStartNextLift,
            onNavigateToStrength = onNavigateToStrength,
            onOpenRunDetail = onOpenRunDetail,
        )
    }
}

/**
 * Scrollable vertical stack of Today command-center cards.
 *
 * @param settings Current [UserSettings] snapshot.
 * @param effectiveSummary Resolved [HybridTodaySummary] powering adherence, streak, and guardrail.
 * @param latestRun Most recent synced [AnalyzedRun], or `null` if none.
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate] for 1-tap launch, or `null`.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is tapped.
 * @param onStartNextLift Callback invoked with `templateId` when `"Start Next Lift"` is tapped.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 */
@Composable
private fun TodayContentColumn(
    settings: UserSettings,
    effectiveSummary: HybridTodaySummary,
    latestRun: AnalyzedRun?,
    nextRecommendedTemplate: WorkoutTemplate?,
    onLaunchNrc: () -> Unit,
    onStartNextLift: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
    onOpenRunDetail: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        TodayHeaderSection(settings = settings)
        WeeklyHybridTargetCard(
            settings = settings,
            summary = effectiveSummary,
        )
        effectiveSummary.fatigueWarning?.let { warning ->
            LowerBodyFatigueGuardrailCard(warning = warning)
        }
        TodayNrcLaunchCard(onLaunchNrc = onLaunchNrc)
        TodayNextLiftCard(
            nextRecommendedTemplate = nextRecommendedTemplate,
            onStartNextLift = onStartNextLift,
            onNavigateToStrength = onNavigateToStrength,
        )
        if (latestRun != null) {
            LatestSyncedRunCard(
                run = latestRun,
                onClick = { onOpenRunDetail(latestRun.sessionId) },
            )
        }
    }
}

/**
 * Top greeting header paired with the single glanceable Active Zone 2 Band summary pill.
 *
 * @param settings Current [UserSettings] used to render the active BPM window.
 */
@Composable
private fun TodayHeaderSection(settings: UserSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(CardItemSpacing)) {
        Column(verticalArrangement = Arrangement.spacedBy(TextPairSpacing)) {
            Text(
                text = "Today",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Personal Hybrid Fitness Coach • Pixel Watch 3 + Phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ActiveZoneBandPill(
            floorBpm = settings.zone2FloorBpm,
            ceilingBpm = settings.zone2CeilingBpm,
        )
    }
}

/**
 * Rounded emerald pill highlighting the user's active Zone 2 BPM window.
 *
 * @param floorBpm Lower Zone 2 heart-rate bound in beats per minute.
 * @param ceilingBpm Upper Zone 2 heart-rate bound in beats per minute.
 */
@Composable
private fun ActiveZoneBandPill(
    floorBpm: Int,
    ceilingBpm: Int,
) {
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = PillHorizontalPadding,
                vertical = PillVerticalPadding,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Text(
                text = "Active Zone 2 Band: $floorBpm–$ceilingBpm BPM",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * Card displaying the Circular Weekly Adherence Ring, exact `M / N Workouts This Week` count,
 * athlete-friendly Fitbit + Strength breakdown, and multi-week consistency streak badge.
 *
 * @param settings Current [UserSettings] supplying [UserSettings.weeklyGoalSessions].
 * @param summary Unified [HybridTodaySummary] supplying adherence, breakdown, and streak state.
 */
@Composable
private fun WeeklyHybridTargetCard(
    settings: UserSettings,
    summary: HybridTodaySummary,
) {
    val safeCompleted = summary.completedWorkoutsThisWeek.coerceAtLeast(DEFAULT_COMPLETED_WORKOUTS)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            Text(
                text = "Weekly Hybrid Target",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AdherenceRowSpacing),
            ) {
                WeeklyAdherenceRing(
                    progress = summary.adherenceProgress,
                    percent = summary.adherencePercent,
                )
                Column(
                    modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                    verticalArrangement = Arrangement.spacedBy(TextPairSpacing),
                ) {
                    Text(
                        text = "$safeCompleted / ${settings.weeklyGoalSessions} Workouts This Week",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = formatWeeklyBreakdownSubtitle(
                            runCount = summary.currentWeekRuns,
                            strengthCount = summary.currentWeekStrengthSessions,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            WeeklyStreakBadge(
                consecutiveGoalWeeks = summary.consecutiveGoalWeeks,
                gateTargetWeeks = summary.gateTargetWeeks,
            )
        }
    }
}

/**
 * Crisp Material 3 `Canvas` circular progress ring displaying weekly adherence percentage inside.
 *
 * @param progress Clamped `0f..1f` adherence fraction.
 * @param percent Whole-number adherence percentage rendered in the center of the ring.
 */
@Composable
private fun WeeklyAdherenceRing(
    progress: Float,
    percent: Int,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = RING_TRACK_ALPHA)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AdherenceRingSize)
            .testTag("today_adherence_ring"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(
                width = AdherenceRingStrokeWidth.toPx(),
                cap = StrokeCap.Round,
            )
            drawArc(
                color = trackColor,
                startAngle = RING_START_ANGLE_DEGREES,
                sweepAngle = RING_FULL_SWEEP_DEGREES,
                useCenter = false,
                style = stroke,
            )
            if (progress > MIN_ADHERENCE_PROGRESS) {
                drawArc(
                    color = activeColor,
                    startAngle = RING_START_ANGLE_DEGREES,
                    sweepAngle = RING_FULL_SWEEP_DEGREES * progress,
                    useCenter = false,
                    style = stroke,
                )
            }
        }
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Multi-week consistency streak pill rendered inside [WeeklyHybridTargetCard].
 *
 * @param consecutiveGoalWeeks Number of contiguous qualifying ISO weeks.
 * @param gateTargetWeeks Milestone target (`3` weeks) for the consistency gate.
 */
@Composable
private fun WeeklyStreakBadge(
    consecutiveGoalWeeks: Int,
    gateTargetWeeks: Int,
) {
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.testTag("today_streak_badge"),
    ) {
        Text(
            text = "Streak: $consecutiveGoalWeeks wks • Gate $consecutiveGoalWeeks/$gateTargetWeeks",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        )
    }
}

/**
 * Sports-science lower-body interference guardrail card rendered directly above [TodayNrcLaunchCard]
 * whenever a Heavy Squat or Heavy Deadlift session occurred within `36` hours.
 *
 * @param warning Active [LowerBodyFatigueWarning] containing recovery cap and coaching guidance.
 */
@Composable
private fun LowerBodyFatigueGuardrailCard(warning: LowerBodyFatigueWarning) {
    val containerColor = if (warning.isPeakSorenessWindow) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (warning.isPeakSorenessWindow) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_fatigue_guardrail_card"),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            LowerBodyFatigueHeaderRow(suggestedCapBpm = warning.suggestedRecoveryCeilingBpm)
            Text(
                text = warning.guidanceMessage,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * Header row inside [LowerBodyFatigueGuardrailCard] pairing the guardrail title with its HR cap badge.
 *
 * @param suggestedCapBpm Conservative Zone 2 recovery ceiling in BPM.
 */
@Composable
private fun LowerBodyFatigueHeaderRow(suggestedCapBpm: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(imageVector = Icons.Default.Warning, contentDescription = null)
        Text(
            text = "Lower-Body Recovery Guardrail",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = "Cap ≤ $suggestedCapBpm BPM",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(
                    horizontal = TagPillHorizontalPadding,
                    vertical = TagPillVerticalPadding,
                ),
            )
        }
    }
}

/**
 * Pre-run Nike Run Club launch card reminding the athlete to verify their Pixel Watch 3 setup.
 *
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is pressed.
 */
@Composable
private fun TodayNrcLaunchCard(onLaunchNrc: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            Text(
                text = "1-Tap Nike Run Club Launchpad",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = "Watch check: Fitbit Run • Heart-Rate Zone 2 • Voice Cues OFF",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            OutlinedButton(
                onClick = onLaunchNrc,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("today_open_nrc_button"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_open_external_24),
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(InlineSpacing))
                Text(text = "Open Nike Run Club")
            }
        }
    }
}

/**
 * 1-tap Strength launch card recommending the next [WorkoutTemplate] in the athlete's rotation,
 * or offering an `"Open Strength Hub"` fallback when no active templates exist.
 *
 * @param nextRecommendedTemplate Next [WorkoutTemplate] in rotation, or `null` if unavailable.
 * @param onStartNextLift Callback invoked with `templateId` when `"Start Next Lift"` is tapped.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` is tapped.
 */
@Composable
private fun TodayNextLiftCard(
    nextRecommendedTemplate: WorkoutTemplate?,
    onStartNextLift: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_next_lift_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            NextLiftHeaderRow(focusBadge = nextRecommendedTemplate?.focusBadge)
            if (nextRecommendedTemplate != null) {
                Text(
                    text = nextRecommendedTemplate.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Button(
                    onClick = { onStartNextLift(nextRecommendedTemplate.templateId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("today_start_next_lift_button"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dumbbell_24),
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(InlineSpacing))
                    Text(text = "Start Next Lift")
                }
            } else {
                Text(
                    text = "Build or restore a personal lifting routine in Strength.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onNavigateToStrength,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("today_open_strength_hub_button"),
                ) {
                    Text(text = "Open Strength Hub")
                }
            }
        }
    }
}

/**
 * Header row inside [TodayNextLiftCard] showing `"Next Lift"` and optional focus pill.
 *
 * @param focusBadge Optional biomechanical or circuit format badge from the queued template.
 */
@Composable
private fun NextLiftHeaderRow(focusBadge: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "Next Lift",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = SINGLE_ITEM_COUNT,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        if (!focusBadge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(PillCornerRadius),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = focusBadge,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(
                        horizontal = TagPillHorizontalPadding,
                        vertical = TagPillVerticalPadding,
                    ),
                )
            }
        }
    }
}

/**
 * Formats the weekly modality breakdown with grammatically clean singular/plural labels.
 *
 * @param runCount Count of deduplicated Fitbit runs logged in the active ISO week.
 * @param strengthCount Count of completed strength workouts logged in the active ISO week.
 * @return Formatted breakdown subtitle (e.g. `"1 Fitbit run • 2 strength sessions"`).
 */
private fun formatWeeklyBreakdownSubtitle(
    runCount: Int,
    strengthCount: Int,
): String {
    val runLabel = if (runCount == SINGLE_ITEM_COUNT) "1 Fitbit run" else "$runCount Fitbit runs"
    val strengthLabel = if (strengthCount == SINGLE_ITEM_COUNT) {
        "1 strength session"
    } else {
        "$strengthCount strength sessions"
    }
    return "$runLabel • $strengthLabel"
}

/**
 * Clickable summary card surfacing the athlete's latest synced Fitbit run directly on Today.
 *
 * @param run Most recent [AnalyzedRun] to display.
 * @param onClick Callback invoked when the card is tapped to open Run Detail.
 */
@Composable
private fun LatestSyncedRunCard(
    run: AnalyzedRun,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_latest_run_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            LatestRunHeaderRow(tagLabel = run.runTag.displayLabel)
            Text(
                text = run.displayTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = formatLatestRunMetrics(run),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Top header row inside [LatestSyncedRunCard] pairing `"Latest Synced Run"` with its [RunTag] pill.
 *
 * @param tagLabel Display label of the run's [RunTag].
 */
@Composable
private fun LatestRunHeaderRow(tagLabel: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "Latest Synced Run",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Text(
                text = tagLabel,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(
                    horizontal = TagPillHorizontalPadding,
                    vertical = TagPillVerticalPadding,
                ),
            )
        }
    }
}

/**
 * Returns [hybridSummary] when supplied, or builds a backwards-compatible [HybridTodaySummary]
 * from [completedWorkoutsThisWeek] and [weeklyGoalSessions].
 *
 * @param hybridSummary Optional pre-computed [HybridTodaySummary].
 * @param completedWorkoutsThisWeek Fallback weekly completed workout count.
 * @param weeklyGoalSessions Configured weekly hybrid goal target.
 */
private fun resolveEffectiveSummary(
    hybridSummary: HybridTodaySummary?,
    completedWorkoutsThisWeek: Int,
    weeklyGoalSessions: Int,
): HybridTodaySummary {
    if (hybridSummary != null) return hybridSummary
    val safeCompleted = completedWorkoutsThisWeek.coerceAtLeast(DEFAULT_COMPLETED_WORKOUTS)
    return HybridTodaySummary(
        currentWeekRuns = safeCompleted,
        currentWeekStrengthSessions = DEFAULT_COMPLETED_WORKOUTS,
        weeklyGoalSessions = weeklyGoalSessions,
        currentWeekGoalMet = safeCompleted >= weeklyGoalSessions,
    )
}

/**
 * Formats duration, Zone 2 percentage, and cardiac drift percentage for [LatestSyncedRunCard].
 *
 * @param run Latest [AnalyzedRun] to summarize.
 * @return Concise single-line run metrics string.
 */
private fun formatLatestRunMetrics(run: AnalyzedRun): String {
    val duration = RunFormatters.formatDuration(run.durationSeconds)
    val zone2Percent = "${run.zoneBreakdown.inZone2Percent}% Zone 2"
    val driftLabel = RunFormatters.formatDriftPercent(run.cardiacDrift?.driftPercent)
    return "$duration • $zone2Percent • Drift $driftLabel"
}

/**
 * Builds a sample [AnalyzedRun] for the dark-mode Today Compose Preview.
 *
 * @return Populated [AnalyzedRun] snapshot.
 */
private fun buildPreviewLatestRun(): AnalyzedRun = AnalyzedRun(
    sessionId = "today_preview_run",
    displayTitle = "Easy Zone 2 Park Loop",
    startTimeEpochMillis = PREVIEW_RUN_START_MILLIS,
    durationSeconds = PREVIEW_RUN_DURATION_SECONDS,
    distanceMeters = PREVIEW_RUN_DISTANCE_METERS,
    avgPaceSecondsPerKm = PREVIEW_RUN_PACE_SEC_PER_KM,
    avgHeartRateBpm = PREVIEW_RUN_AVG_BPM,
    maxHeartRateBpm = PREVIEW_RUN_MAX_BPM,
    zoneBreakdown = ZoneBreakdown(
        belowZoneSeconds = PREVIEW_RUN_BELOW_SEC,
        inZone2Seconds = PREVIEW_RUN_IN_ZONE_SEC,
        aboveZoneSeconds = PREVIEW_RUN_ABOVE_SEC,
    ),
    efficiencyFactor = PREVIEW_RUN_EF,
    cardiacDrift = buildPreviewDrift(),
    longestContinuousZone2Seconds = PREVIEW_RUN_IN_ZONE_SEC,
    runTag = RunTag.EASY_Z2,
    notes = "Smooth cadence.",
)

/**
 * Builds a sample [CardiacDriftResult] for [buildPreviewLatestRun].
 *
 * @return Stable [CardiacDriftResult] snapshot.
 */
private fun buildPreviewDrift(): CardiacDriftResult = CardiacDriftResult(
    firstHalfEf = PREVIEW_RUN_FIRST_EF,
    secondHalfEf = PREVIEW_RUN_SECOND_EF,
    firstHalfAvgBpm = PREVIEW_RUN_AVG_BPM,
    secondHalfAvgBpm = PREVIEW_RUN_MAX_BPM,
    firstHalfPaceSecondsPerKm = PREVIEW_RUN_PACE_SEC_PER_KM,
    secondHalfPaceSecondsPerKm = PREVIEW_RUN_PACE_SEC_PER_KM,
    driftPercent = PREVIEW_RUN_DRIFT_PERCENT,
    isAerobicallyStable = true,
)

/**
 * Light-mode Pixel phone Compose Preview for [TodayScreen].
 */
@Preview(
    name = "Today Screen - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun TodayScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            TodayScreen(
                settings = UserSettings(),
                onNavigateToRuns = {},
                onNavigateToStrength = {},
                nextRecommendedTemplate = StrengthSeedCatalog.defaultTemplates().first(),
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [TodayScreen] with streak, fatigue guardrail, and run.
 */
@Preview(
    name = "Today Screen - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun TodayScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            TodayScreen(
                settings = UserSettings(
                    zone2FloorBpm = PREVIEW_DARK_FLOOR_BPM,
                    zone2CeilingBpm = PREVIEW_DARK_CEILING_BPM,
                    weeklyGoalSessions = PREVIEW_DARK_WEEKLY_GOAL,
                    runningStage = RunningStage.NRC_PLAN_LOG,
                ),
                onNavigateToRuns = {},
                onNavigateToStrength = {},
                latestRun = buildPreviewLatestRun(),
                hybridSummary = HybridTodaySummary(
                    currentWeekRuns = PREVIEW_DARK_RUNS,
                    currentWeekStrengthSessions = PREVIEW_DARK_STRENGTH,
                    weeklyGoalSessions = PREVIEW_DARK_WEEKLY_GOAL,
                    consecutiveGoalWeeks = PREVIEW_DARK_STREAK_WEEKS,
                    fatigueWarning = LowerBodyFatigueWarning(
                        triggerWorkoutTitle = "Heavy Squat Based",
                        hoursSinceLift = PREVIEW_DARK_FATIGUE_HOURS,
                        isPeakSorenessWindow = true,
                        suggestedRecoveryCeilingBpm = PREVIEW_DARK_RECOVERY_CAP_BPM,
                        guidanceMessage = "Heavy Squat Based logged ${PREVIEW_DARK_FATIGUE_HOURS}h ago " +
                            "(24–36h lower-body recovery window). Cap today's easy run near " +
                            "$PREVIEW_DARK_RECOVERY_CAP_BPM BPM.",
                    ),
                ),
                nextRecommendedTemplate = StrengthSeedCatalog.defaultTemplates()[PREVIEW_NEXT_TEMPLATE_INDEX],
            )
        }
    }
}
