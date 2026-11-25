package com.ravi.fit.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.ui.theme.FitTheme

/** Outer screen padding for the Today hub. */
private val ScreenPadding = 16.dp

/** Vertical gap between top-level cards on Today. */
private val SectionSpacing = 14.dp

/** Internal padding inside Today summary and quick-launch cards. */
private val CardPadding = 16.dp

/** Vertical spacing between elements inside a card. */
private val CardItemSpacing = 10.dp

/** Compact vertical gap between paired titles and subtitles. */
private val TextPairSpacing = 4.dp

/** Horizontal spacing between inline pill icons and labels. */
private val InlineSpacing = 8.dp

/** Corner radius for the Active Zone 2 summary pill. */
private val PillCornerRadius = 24.dp

/** Horizontal padding inside the Active Zone 2 summary pill. */
private val PillHorizontalPadding = 14.dp

/** Vertical padding inside the Active Zone 2 summary pill. */
private val PillVerticalPadding = 8.dp

/** Compact horizontal padding inside the latest-run tag pill. */
private val TagPillHorizontalPadding = 10.dp

/** Compact vertical padding inside the latest-run tag pill. */
private val TagPillVerticalPadding = 4.dp

/** Default zero workout count when no sessions are logged in the current week. */
private const val DEFAULT_COMPLETED_WORKOUTS = 0

/** Minimum clamped weekly adherence progress fraction. */
private const val MIN_ADHERENCE_PROGRESS = 0f

/** Maximum clamped weekly adherence progress fraction. */
private const val MAX_ADHERENCE_PROGRESS = 1f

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

/** Sample completed workouts rendered in the dark-mode preview. */
private const val PREVIEW_DARK_COMPLETED_WORKOUTS = 2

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
 * Today Hybrid Command Center displaying the active Zone 2 heart-rate pill, weekly hybrid
 * workout adherence card, 1-tap Nike Run Club launchpad, latest synced run summary card,
 * and quick navigation cards into Runs and Strength.
 *
 * @param settings Current [UserSettings] providing Zone 2 BPM bounds and weekly workout target.
 * @param onNavigateToRuns Callback invoked when the user taps `"Go to Runs"`.
 * @param onNavigateToStrength Callback invoked when the user taps `"Go to Strength"`.
 * @param completedWorkoutsThisWeek Count of workouts completed in the current Monday–Sunday week.
 * @param latestRun Most recent synced [AnalyzedRun] to preview on Today, or `null` if none.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 * @param modifier Optional [Modifier] applied to the scrollable screen container.
 */
@Composable
fun TodayScreen(
    settings: UserSettings,
    onNavigateToRuns: () -> Unit,
    onNavigateToStrength: () -> Unit,
    completedWorkoutsThisWeek: Int = DEFAULT_COMPLETED_WORKOUTS,
    latestRun: AnalyzedRun? = null,
    onLaunchNrc: () -> Unit = {},
    onOpenRunDetail: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        TodayHeaderSection(settings = settings)
        WeeklyHybridTargetCard(
            settings = settings,
            completedWorkoutsThisWeek = completedWorkoutsThisWeek,
        )
        TodayNrcLaunchCard(
            settings = settings,
            onLaunchNrc = onLaunchNrc,
        )
        if (latestRun != null) {
            LatestSyncedRunCard(
                run = latestRun,
                onClick = { onOpenRunDetail(latestRun.sessionId) },
            )
        }
        TodayQuickNavigationSection(
            runningStage = settings.runningStage,
            onNavigateToRuns = onNavigateToRuns,
            onNavigateToStrength = onNavigateToStrength,
        )
    }
}

/**
 * Renders the Runs and Strength quick-navigation cards at the bottom of [TodayScreen].
 *
 * @param runningStage Active [RunningStage] mode summarized on the Runs card.
 * @param onNavigateToRuns Callback invoked when `"Go to Runs"` is tapped.
 * @param onNavigateToStrength Callback invoked when `"Go to Strength"` is tapped.
 */
@Composable
private fun TodayQuickNavigationSection(
    runningStage: RunningStage,
    onNavigateToRuns: () -> Unit,
    onNavigateToStrength: () -> Unit,
) {
    QuickNavigationCard(
        title = "Aerobic Engine & NRC Runs",
        subtitle = formatStageSummary(runningStage),
        actionLabel = "Go to Runs",
        icon = Icons.Default.PlayArrow,
        actionTestTag = "today_go_to_runs",
        onActionClick = onNavigateToRuns,
    )
    QuickNavigationCard(
        title = "Autoregulated Strength & Circuits",
        subtitle = "4 personal routines: Benchpress, Squat, Deadlift, and Home Timed Circuit.",
        actionLabel = "Go to Strength",
        icon = Icons.Default.Star,
        actionTestTag = "today_go_to_strength",
        onActionClick = onNavigateToStrength,
    )
}

/**
 * Top greeting header paired with the glanceable Active Zone 2 Band summary pill.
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
 * Card displaying the user's weekly hybrid workout adherence target (`M / N Workouts This Week`).
 *
 * @param settings Current [UserSettings] supplying [UserSettings.weeklyGoalSessions].
 * @param completedWorkoutsThisWeek Number of sessions completed in the active ISO week.
 */
@Composable
private fun WeeklyHybridTargetCard(
    settings: UserSettings,
    completedWorkoutsThisWeek: Int,
) {
    val safeCompleted = completedWorkoutsThisWeek.coerceAtLeast(DEFAULT_COMPLETED_WORKOUTS)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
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
            Text(
                text = "$safeCompleted / ${settings.weeklyGoalSessions} Workouts This Week",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LinearProgressIndicator(
                progress = { computeWeeklyAdherenceProgress(safeCompleted, settings.weeklyGoalSessions) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Combines Health Connect runs from Fitbit Exercise and Room strength sessions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Computes clamped `0f..1f` weekly adherence progress for [WeeklyHybridTargetCard].
 *
 * @param completedWorkouts Non-negative completed workout count for the current week.
 * @param weeklyGoalSessions Target weekly workout count from [UserSettings].
 * @return Clamped progress ratio between [MIN_ADHERENCE_PROGRESS] and [MAX_ADHERENCE_PROGRESS].
 */
private fun computeWeeklyAdherenceProgress(
    completedWorkouts: Int,
    weeklyGoalSessions: Int,
): Float {
    if (weeklyGoalSessions <= 0) return MIN_ADHERENCE_PROGRESS
    return (completedWorkouts.toFloat() / weeklyGoalSessions.toFloat())
        .coerceIn(MIN_ADHERENCE_PROGRESS, MAX_ADHERENCE_PROGRESS)
}

/**
 * Pre-run Nike Run Club launch card reminding the athlete to verify their Pixel Watch 3 Zone 2 window.
 *
 * @param settings Current [UserSettings] providing Zone 2 floor and ceiling BPM.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is pressed.
 */
@Composable
private fun TodayNrcLaunchCard(
    settings: UserSettings,
    onLaunchNrc: () -> Unit,
) {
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
                text = "Watch check: Fitbit Run • ${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM Zone 2 • Voice Cues OFF",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            OutlinedButton(
                onClick = onLaunchNrc,
                modifier = Modifier.fillMaxWidth().testTag("today_open_nrc_button"),
            ) {
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(InlineSpacing))
                Text(text = "Open Nike Run Club")
            }
        }
    }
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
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
 * Quick-launch card routing the user directly to the Runs or Strength tab.
 *
 * @param title Prominent destination card title.
 * @param subtitle Short summary of what awaits inside the destination tab.
 * @param actionLabel CTA button text (for example, `"Go to Runs"`).
 * @param icon Leading Material icon from `material-icons-core`.
 * @param actionTestTag Compose UI test tag assigned to the navigation button.
 * @param onActionClick Callback invoked when the CTA button is pressed.
 */
@Composable
private fun QuickNavigationCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    icon: ImageVector,
    actionTestTag: String,
    onActionClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(text = title, style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onActionClick,
                modifier = Modifier.fillMaxWidth().testTag(actionTestTag),
            ) {
                Text(text = actionLabel)
                Spacer(modifier = Modifier.width(InlineSpacing))
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
            }
        }
    }
}

/**
 * Returns concise helper text describing [stage] for the Runs quick-launch card.
 *
 * @param stage Active [RunningStage] mode.
 * @return Summary string describing the current running focus.
 */
private fun formatStageSummary(stage: RunningStage): String {
    return when (stage) {
        RunningStage.BASE_BUILDER_60M ->
            "Stage 1 active: Building continuous Zone 2 durability toward 60 minutes (< 5% drift)."
        RunningStage.NRC_PLAN_LOG ->
            "Stage 2 active: Nike Run Club companion logging with 80/20 aerobic balance."
    }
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
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [TodayScreen] with a synced run.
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
                completedWorkoutsThisWeek = PREVIEW_DARK_COMPLETED_WORKOUTS,
                latestRun = buildPreviewLatestRun(),
            )
        }
    }
}
