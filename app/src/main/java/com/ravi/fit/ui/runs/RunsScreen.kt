package com.ravi.fit.ui.runs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.PolarizationSummary
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.NextRunFocusEngine
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

/** Outer padding around the scrollable Runs screen. */
private val ScreenPadding = 16.dp

/** Vertical gap between top-level sections on the Runs screen. */
private val SectionSpacing = 12.dp

/** Internal padding inside Runs cards. */
private val CardPadding = 14.dp

/** Vertical spacing between items inside a card. */
private val CardInnerSpacing = 8.dp

/** Compact vertical gap between paired titles and captions. */
private val CompactSpacing = 4.dp

/** Spacing between inline stage toggle buttons, pills, and icons. */
private val InlineSpacing = 8.dp

/** Horizontal padding inside header stage toggle buttons. */
private val ToggleHorizontalPadding = 10.dp

/** Vertical padding inside header stage toggle buttons. */
private val ToggleVerticalPadding = 10.dp

/** Compact horizontal padding inside the pre-run briefing cap pill. */
private val CapPillHorizontalPadding = 8.dp

/** Compact vertical padding inside the pre-run briefing cap pill. */
private val CapPillVerticalPadding = 2.dp

/** Corner radius for tag and deload status pills. */
private val PillCornerRadius = 16.dp

/** Horizontal padding inside compact status and tag pills. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside compact status and tag pills. */
private val PillVerticalPadding = 4.dp

/** Horizontal padding inside the compact Zone 2 target pill. */
private val ZonePillHorizontalPadding = 12.dp

/** Vertical padding inside the compact Zone 2 target pill. */
private val ZonePillVerticalPadding = 6.dp

/** Vertical padding inside the compact 1-tap NRC launchpad card. */
private val CompactLaunchVerticalPadding = 10.dp

/** Minimum accessible touch target height for primary CTA buttons. */
private val TouchTargetMinHeight = 48.dp

/** Equal width weight for side-by-side buttons and metric cards. */
private const val HALF_ROW_WEIGHT = 1f

/** Full width weight for flexible header titles in horizontal rows. */
private const val TITLE_FILL_WEIGHT = 1f

/** Single-line cap for compact header subtitles and metric tile headings. */
private const val SINGLE_LINE_LIMIT = 1

/** Minimum clamped progress value for linear progress indicators. */
private const val MIN_PROGRESS = 0f

/** Maximum clamped progress value for linear progress indicators. */
private const val MAX_PROGRESS = 1f

/** Percentage divisor converting `0..100` integer percents into `0f..1f` ratios. */
private const val PERCENT_DIVISOR = 100f

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/** Sample run timestamp (`2026-11-24T14:30:00Z`) for Compose Previews. */
private const val PREVIEW_RUN_ONE_START_MILLIS = 1_795_530_600_000L

/** Sample earlier run timestamp (`2026-11-21T15:00:00Z`) for Compose Previews. */
private const val PREVIEW_RUN_TWO_START_MILLIS = 1_795_273_200_000L

/** Sample 42-minute duration in seconds for Preview Run 1. */
private const val PREVIEW_RUN_ONE_DURATION_SECONDS = 2_520L

/** Sample 6,250-meter distance for Preview Run 1. */
private const val PREVIEW_RUN_ONE_DISTANCE_METERS = 6_250.0

/** Sample 403 sec/km (`6:43 /km`) pace for Preview Run 1. */
private const val PREVIEW_RUN_ONE_PACE_SEC_PER_KM = 403

/** Sample average heart rate in BPM for Preview Run 1. */
private const val PREVIEW_RUN_ONE_AVG_BPM = 136

/** Sample peak heart rate in BPM for Preview Run 1. */
private const val PREVIEW_RUN_ONE_MAX_BPM = 143

/** Sample below-zone seconds for Preview Run 1. */
private const val PREVIEW_RUN_ONE_BELOW_SEC = 180L

/** Sample in-Zone-2 seconds for Preview Run 1. */
private const val PREVIEW_RUN_ONE_IN_ZONE_SEC = 2_220L

/** Sample above-zone seconds for Preview Run 1. */
private const val PREVIEW_RUN_ONE_ABOVE_SEC = 120L

/** Sample Efficiency Factor for Preview Run 1. */
private const val PREVIEW_RUN_ONE_EF = 1.09

/** Sample first-half Efficiency Factor for Preview Run 1 cardiac drift. */
private const val PREVIEW_RUN_ONE_FIRST_EF = 1.11

/** Sample second-half Efficiency Factor for Preview Run 1 cardiac drift. */
private const val PREVIEW_RUN_ONE_SECOND_EF = 1.07

/** Sample first-half average BPM for Preview Run 1 cardiac drift. */
private const val PREVIEW_RUN_ONE_FIRST_BPM = 134

/** Sample second-half average BPM for Preview Run 1 cardiac drift. */
private const val PREVIEW_RUN_ONE_SECOND_BPM = 138

/** Sample cardiac drift percentage for Preview Run 1. */
private const val PREVIEW_RUN_ONE_DRIFT_PERCENT = 3.6

/** Sample running seconds for Preview Run 1 durability (`38:15`). */
private const val PREVIEW_RUN_ONE_RUNNING_SEC = 2_295L

/** Sample walking seconds for Preview Run 1 durability (`3:45`). */
private const val PREVIEW_RUN_ONE_WALKING_SEC = 225L

/** Sample running percentage (`91%`) for Preview Run 1 durability. */
private const val PREVIEW_RUN_ONE_RUNNING_PERCENT = 91

/** Sample walking percentage (`9%`) for Preview Run 1 durability. */
private const val PREVIEW_RUN_ONE_WALKING_PERCENT = 9

/** Sample continuous opening run duration (`31:00`) before first walk break for Preview Run 1. */
private const val PREVIEW_RUN_ONE_BEFORE_WALK_SEC = 1_860L

/** Sample walk break count for Preview Run 1 durability. */
private const val PREVIEW_RUN_ONE_WALK_BREAKS = 1

/** Sample 28-minute duration in seconds for Preview Run 2. */
private const val PREVIEW_RUN_TWO_DURATION_SECONDS = 1_680L

/** Sample 4,800-meter distance for Preview Run 2. */
private const val PREVIEW_RUN_TWO_DISTANCE_METERS = 4_800.0

/** Sample 350 sec/km (`5:50 /km`) pace for Preview Run 2. */
private const val PREVIEW_RUN_TWO_PACE_SEC_PER_KM = 350

/** Sample average heart rate in BPM for Preview Run 2. */
private const val PREVIEW_RUN_TWO_AVG_BPM = 161

/** Sample peak heart rate in BPM for Preview Run 2. */
private const val PREVIEW_RUN_TWO_MAX_BPM = 176

/** Sample below-zone seconds for Preview Run 2. */
private const val PREVIEW_RUN_TWO_BELOW_SEC = 120L

/** Sample in-Zone-2 seconds for Preview Run 2. */
private const val PREVIEW_RUN_TWO_IN_ZONE_SEC = 360L

/** Sample above-zone seconds for Preview Run 2. */
private const val PREVIEW_RUN_TWO_ABOVE_SEC = 1_200L

/** Sample Efficiency Factor for Preview Run 2. */
private const val PREVIEW_RUN_TWO_EF = 1.06

/** Sample longest Zone 2 streak in minutes for Base-Builder preview. */
private const val PREVIEW_LONGEST_Z2_MINUTES = 42

/** Sample suggested next long run in minutes for Base-Builder preview. */
private const val PREVIEW_NEXT_LONG_RUN_MINUTES = 46

/** Sample weekly Zone 2 minutes for Base-Builder preview. */
private const val PREVIEW_WEEKLY_Z2_MINUTES = 80

/** Sample weekly easy minutes for NRC 80/20 preview. */
private const val PREVIEW_EASY_MINUTES = 92

/** Sample weekly hard minutes for NRC 80/20 preview. */
private const val PREVIEW_HARD_MINUTES = 23

/** Sample weekly easy percentage for NRC 80/20 preview. */
private const val PREVIEW_EASY_PERCENT = 80

/** Sample weekly hard percentage for NRC 80/20 preview. */
private const val PREVIEW_HARD_PERCENT = 20

/** Sample weekly run count for Compose Previews. */
private const val PREVIEW_WEEK_RUN_COUNT = 2

/**
 * Runs hub combining the two-stage mode toggle (`1. Base → 60m Z2` vs. `2. NRC Plan Mode`),
 * compact Zone 2 target pill, stage progression hero card, Efficiency Factor & Cardiac Drift
 * summary tiles, conditional Health Connect prompt when permissions are missing, compact
 * 1-tap Nike Run Club launchpad, and synced Fitbit Health Connect run feed inside a pull-to-refresh box.
 *
 * @param settings Current [UserSettings] governing Zone 2 BPM bounds and [RunningStage].
 * @param healthPermissions Current [HealthPermissionState] for Fitbit Exercise Health Connect sync.
 * @param onSelectRunningStage Callback invoked when the user switches running stage from the header.
 * @param onHealthConnectAction Callback invoked when the user taps the Health Connect action button.
 * @param runsUiState Reactive [RunsUiState] containing analyzed runs and progression summaries.
 * @param onLaunchNrc Callback invoked when the user taps `"Open NRC"`.
 * @param onSyncRuns Callback invoked when the user pulls to refresh or taps `"Sync"`.
 * @param onOpenRunDetail Callback invoked with a `sessionId` when a synced run card is tapped.
 * @param preRunBriefing Optional reconciled [PreRunBriefing] displayed inside the compact NRC launchpad.
 * @param coachNotesBySessionId Optional saved AI Coach takeaway snippets indexed by run `sessionId`.
 * @param modifier Optional [Modifier] applied to the pull-to-refresh root container.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunsScreen(
    settings: UserSettings,
    healthPermissions: HealthPermissionState,
    onSelectRunningStage: (RunningStage) -> Unit,
    onHealthConnectAction: () -> Unit,
    runsUiState: RunsUiState = RunsUiState(),
    onLaunchNrc: () -> Unit = {},
    onSyncRuns: () -> Unit = {},
    onOpenRunDetail: (String) -> Unit = {},
    preRunBriefing: PreRunBriefing? = null,
    coachNotesBySessionId: Map<String, String> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    PullToRefreshBox(
        isRefreshing = runsUiState.isSyncing,
        onRefresh = onSyncRuns,
        modifier = modifier
            .fillMaxSize()
            .testTag("runs_pull_refresh"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            RunsHeaderSection(
                settings = settings,
                activeStage = settings.runningStage,
                onSelectRunningStage = onSelectRunningStage,
            )
            RunsTopNextFocusCard(
                latestRun = runsUiState.analyzedRuns.firstOrNull(),
                briefing = resolveRunsTopBriefing(
                    providedBriefing = preRunBriefing,
                    latestRun = runsUiState.analyzedRuns.firstOrNull(),
                    settings = settings,
                ),
                zone2CeilingBpm = settings.zone2CeilingBpm,
                onLaunchNrc = onLaunchNrc,
            )
            StageHeroProgressCard(
                runningStage = settings.runningStage,
                runsUiState = runsUiState,
            )
            AerobicMetricsSummaryRow(runsUiState = runsUiState)
            if (!healthPermissions.allPermissionsGranted) {
                FitbitSyncStatusCard(
                    healthPermissions = healthPermissions,
                    onHealthConnectAction = onHealthConnectAction,
                )
            }
            SyncedFitbitRunsSection(
                runsUiState = runsUiState,
                coachNotesBySessionId = coachNotesBySessionId,
                onSyncRuns = onSyncRuns,
                onOpenRunDetail = onOpenRunDetail,
            )
        }
    }
}

/**
 * Runs screen title paired with an inline Zone 2 BPM target pill, single-line subtitle, and
 * two-stage mode toggle bar.
 *
 * @param settings Current [UserSettings] supplying the Zone 2 heart-rate window.
 * @param activeStage Currently persisted [RunningStage].
 * @param onSelectRunningStage Callback invoked when either stage toggle button is tapped.
 */
@Composable
private fun RunsHeaderSection(
    settings: UserSettings,
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CardInnerSpacing)) {
        Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                Text(
                    text = "Runs",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Zone2TargetPill(settings = settings)
            }
            Text(
                text = "Fitbit Watch Sensor + NRC Audio",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RunningStageHeaderToggle(
            activeStage = activeStage,
            onSelectRunningStage = onSelectRunningStage,
        )
    }
}

/**
 * Two-option segmented row letting the user toggle between `1. Base → 60m Z2` and `2. NRC Plan Mode`.
 *
 * @param activeStage Currently selected [RunningStage].
 * @param onSelectRunningStage Callback invoked when a stage button is clicked.
 */
@Composable
private fun RunningStageHeaderToggle(
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        StageToggleOptionButton(
            label = "1. Base → 60m Z2",
            selected = activeStage == RunningStage.BASE_BUILDER_60M,
            testTag = "runs_stage_base",
            onClick = { onSelectRunningStage(RunningStage.BASE_BUILDER_60M) },
            modifier = Modifier.weight(HALF_ROW_WEIGHT),
        )
        StageToggleOptionButton(
            label = "2. NRC Plan Mode",
            selected = activeStage == RunningStage.NRC_PLAN_LOG,
            testTag = "runs_stage_nrc",
            onClick = { onSelectRunningStage(RunningStage.NRC_PLAN_LOG) },
            modifier = Modifier.weight(HALF_ROW_WEIGHT),
        )
    }
}

/**
 * Individual stage toggle button styled as filled when active and outlined when inactive.
 *
 * @param label Concise stage label (`"1. Base → 60m Z2"` or `"2. NRC Plan Mode"`).
 * @param selected Whether this stage is currently active.
 * @param testTag Deterministic Compose UI test tag.
 * @param onClick Callback invoked when tapped.
 * @param modifier [Modifier] controlling row weight and sizing.
 */
@Composable
private fun StageToggleOptionButton(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonPadding = PaddingValues(
        horizontal = ToggleHorizontalPadding,
        vertical = ToggleVerticalPadding,
    )
    if (selected) {
        Button(
            onClick = onClick,
            contentPadding = buttonPadding,
            modifier = modifier.testTag(testTag),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            contentPadding = buttonPadding,
            modifier = modifier.testTag(testTag),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Compact single-row Emerald pill highlighting the athlete's active Zone 2 heart-rate window.
 *
 * @param settings Current [UserSettings] containing Zone 2 floor and ceiling BPM.
 */
@Composable
private fun Zone2TargetPill(settings: UserSettings) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = semantic.zoneContainer,
        contentColor = semantic.onZoneContainer,
        modifier = Modifier.testTag("runs_zone2_target_pill"),
    ) {
        Text(
            text = "Zone 2: ${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM",
            style = MaterialTheme.typography.labelMedium,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = PillHorizontalPadding,
                vertical = PillVerticalPadding,
            ),
        )
    }
}

/**
 * Dispatches the Stage Hero Progress Card based on [runningStage].
 *
 * @param runningStage Active [RunningStage] mode selected by the athlete.
 * @param runsUiState Current [RunsUiState] supplying Base-Builder or 80/20 metrics.
 */
@Composable
private fun StageHeroProgressCard(
    runningStage: RunningStage,
    runsUiState: RunsUiState,
) {
    when (runningStage) {
        RunningStage.BASE_BUILDER_60M -> BaseBuilderMilestoneCard(
            progress = runsUiState.baseBuilderProgress,
        )
        RunningStage.NRC_PLAN_LOG -> NrcPolarizationCard(
            summary = runsUiState.polarizationSummary,
        )
    }
}

/**
 * Stage A hero card displaying 60-minute continuous Zone 2 milestone progress and next long-run guidance.
 *
 * @param progress Current [BaseBuilderProgress] snapshot.
 */
@Composable
private fun BaseBuilderMilestoneCard(progress: BaseBuilderProgress) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            BaseBuilderHeaderRow(progress = progress)
            Text(
                text = "${progress.longestZone2Minutes} / ${progress.milestoneTargetMinutes} min",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LinearProgressIndicator(
                progress = { computeMilestoneProgress(progress) },
                color = FitThemeTokens.semanticColors.zoneAccent,
                modifier = Modifier.fillMaxWidth(),
            )
            BaseBuilderGuidanceFooter(progress = progress)
        }
    }
}

/**
 * Title row inside [BaseBuilderMilestoneCard] with optional deload or milestone status pill.
 *
 * @param progress Current [BaseBuilderProgress] snapshot.
 */
@Composable
private fun BaseBuilderHeaderRow(progress: BaseBuilderProgress) {
    val semantic = FitThemeTokens.semanticColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "60-Min Continuous Zone 2",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        if (progress.isMilestoneUnlocked) {
            StatusPill(
                label = "Unlocked",
                containerColor = semantic.zoneContainer,
                contentColor = semantic.onZoneContainer,
            )
        } else if (progress.isDeloadWeek) {
            StatusPill(
                label = "Deload Week",
                containerColor = semantic.cautionContainer,
                contentColor = semantic.onCautionContainer,
            )
        }
    }
}

/**
 * Footer lines inside [BaseBuilderMilestoneCard] showing next long-run suggestion and weekly Z2 volume.
 *
 * @param progress Current [BaseBuilderProgress] snapshot.
 */
@Composable
private fun BaseBuilderGuidanceFooter(progress: BaseBuilderProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
        Text(
            text = "Suggested next long run: ${progress.suggestedNextLongRunMinutes} min",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (progress.isDeloadWeek) {
            Text(
                text = "Deload week active: -20% long-run volume to shed cumulative fatigue.",
                style = MaterialTheme.typography.bodySmall,
                color = FitThemeTokens.semanticColors.cautionAccent,
            )
        }
        Text(
            text = "This week: ${progress.currentWeekZone2Minutes} Zone 2 min",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Computes clamped `0f..1f` progress toward the 60-minute continuous Zone 2 milestone.
 *
 * @param progress Current [BaseBuilderProgress] snapshot.
 * @return Clamped progress fraction between [MIN_PROGRESS] and [MAX_PROGRESS].
 */
private fun computeMilestoneProgress(progress: BaseBuilderProgress): Float {
    if (progress.milestoneTargetMinutes <= 0) return MIN_PROGRESS
    return (progress.longestZone2Minutes.toFloat() / progress.milestoneTargetMinutes.toFloat())
        .coerceIn(MIN_PROGRESS, MAX_PROGRESS)
}

/**
 * Stage B hero card displaying weekly NRC 80/20 easy-vs-hard intensity distribution.
 *
 * @param summary Current [PolarizationSummary] snapshot for the ISO week.
 */
@Composable
private fun NrcPolarizationCard(summary: PolarizationSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "NRC Plan 80/20 Balance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text = "${summary.easyPercent}% Easy / ${summary.hardPercent}% Hard",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LinearProgressIndicator(
                progress = { (summary.easyPercent / PERCENT_DIVISOR).coerceIn(MIN_PROGRESS, MAX_PROGRESS) },
                modifier = Modifier.fillMaxWidth(),
            )
            NrcPolarizationFooter(summary = summary)
        }
    }
}

/**
 * Weekly easy/hard minute totals and status caption inside [NrcPolarizationCard].
 *
 * @param summary Weekly [PolarizationSummary] snapshot.
 */
@Composable
private fun NrcPolarizationFooter(summary: PolarizationSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
        Text(
            text = "${summary.easyMinutes} min Easy • ${summary.hardMinutes} min Hard this week",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = formatPolarizationStatus(summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Formats the coaching status caption for [NrcPolarizationCard] based on [summary].
 *
 * @param summary Weekly [PolarizationSummary] snapshot.
 * @return Human-readable 80/20 intensity status string.
 */
private fun formatPolarizationStatus(summary: PolarizationSummary): String {
    val totalMinutes = summary.easyMinutes + summary.hardMinutes
    if (totalMinutes <= 0) {
        return "Sync a run this week to track your 80/20 easy-to-speed balance."
    }
    if (summary.isOnTarget8020) {
        return "On 80/20 target: aerobic easy volume is protecting recovery."
    }
    return "Hard share elevated: make your next session Easy Z2 or Recovery."
}

/**
 * Side-by-side equal-weight and equal-height summary tiles for Zone 2 Pace (Efficiency) and Cardiac Drift.
 *
 * @param runsUiState Current [RunsUiState] providing formatted latest-run aerobic labels.
 */
@Composable
private fun AerobicMetricsSummaryRow(runsUiState: RunsUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        AerobicMetricTile(
            title = "Z2 Pace",
            primaryValue = runsUiState.latestZone2PaceLabel,
            subtitle = "EF ${runsUiState.latestEfficiencyFactorLabel}",
            modifier = Modifier
                .weight(HALF_ROW_WEIGHT)
                .fillMaxHeight(),
        )
        AerobicMetricTile(
            title = "Cardiac Drift",
            primaryValue = runsUiState.latestDriftLabel,
            subtitle = formatDriftStabilitySubtitle(runsUiState.latestRun?.cardiacDrift),
            modifier = Modifier
                .weight(HALF_ROW_WEIGHT)
                .fillMaxHeight(),
        )
    }
}

/**
 * Compact metric summary card displaying a physiological KPI label, headline value, and subtitle.
 *
 * @param title Short metric category heading.
 * @param primaryValue Prominent formatted metric value.
 * @param subtitle Supporting context or stability threshold note.
 * @param modifier [Modifier] controlling row weight and layout sizing.
 */
@Composable
private fun AerobicMetricTile(
    title: String,
    primaryValue: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = primaryValue,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Formats the stability subtitle under the Cardiac Drift metric tile.
 *
 * @param cardiacDrift Latest run's [CardiacDriftResult], or `null` when unavailable.
 * @return Concise aerobic decoupling interpretation string.
 */
private fun formatDriftStabilitySubtitle(cardiacDrift: CardiacDriftResult?): String {
    if (cardiacDrift == null) {
        return "Needs >= 20m steady HR"
    }
    return if (cardiacDrift.isAerobicallyStable) {
        "Stable (< 5% Pa:HR)"
    } else {
        "Elevated (>= 5% Pa:HR)"
    }
}

/**
 * Conditional Health Connect permission prompt card shown only when Fitbit sync permissions are missing.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @param onHealthConnectAction Callback invoked when the user taps the permission/settings CTA.
 */
@Composable
private fun FitbitSyncStatusCard(
    healthPermissions: HealthPermissionState,
    onHealthConnectAction: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("runs_hc_sync_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            FitbitSyncHeaderRow()
            Text(
                text = formatFitbitSyncDetail(healthPermissions),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onHealthConnectAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("runs_hc_action_button"),
            ) {
                Text(text = "Connect Health Connect")
            }
        }
    }
}

/**
 * Title row inside [FitbitSyncStatusCard] alerting the athlete that Fitbit sync permissions are incomplete.
 */
@Composable
private fun FitbitSyncHeaderRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text = "Fitbit Sync Needs Permissions", style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * Formats the detailed Health Connect sync explanation for [FitbitSyncStatusCard].
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @return Human-readable status description for Fitbit Exercise run sync.
 */
private fun formatFitbitSyncDetail(healthPermissions: HealthPermissionState): String {
    return when (healthPermissions.availability) {
        HealthConnectAvailability.UPDATE_REQUIRED ->
            "Update Android Health Connect from Google Play to import Pixel Watch 3 runs."
        HealthConnectAvailability.NOT_SUPPORTED ->
            "Android Health Connect is not yet installed or supported on this device."
        HealthConnectAvailability.AVAILABLE ->
            "Grant Health Connect read permissions (${healthPermissions.grantedPermissions.size}/${healthPermissions.requiredPermissions.size} granted) to analyze Fitbit Zone 2 runs."
    }
}

/**
 * Resolves the [PreRunBriefing] shown at the top of [RunsScreen], falling back to a deterministic
 * auto-cue from [latestRun] and [settings] when no persisted Coach briefing was supplied.
 *
 * @param providedBriefing Optional reconciled [PreRunBriefing] from ViewModels.
 * @param latestRun Most recent synced [AnalyzedRun], or `null` if none.
 * @param settings Current [UserSettings] supplying Zone 2 BPM bounds.
 */
private fun resolveRunsTopBriefing(
    providedBriefing: PreRunBriefing?,
    latestRun: AnalyzedRun?,
    settings: UserSettings,
): PreRunBriefing {
    if (providedBriefing != null) return providedBriefing
    val autoCue = latestRun?.let { run ->
        NextRunFocusEngine.buildAutoCue(
            runs = listOf(run),
            zone2FloorBpm = settings.zone2FloorBpm,
            zone2CeilingBpm = settings.zone2CeilingBpm,
            runningStage = settings.runningStage,
        )
    }
    return NextRunFocusEngine.resolvePreRunBriefing(
        autoCue = autoCue,
        coachCue = null,
        latestQualifyingRun = latestRun,
        fatigueWarning = null,
        bodyNote = null,
        zone2FloorBpm = settings.zone2FloorBpm,
        zone2CeilingBpm = settings.zone2CeilingBpm,
    )
}

/**
 * Top-of-tab Run Focus, Last-Run Recap, and 1-tap Nike Run Club launch card surfacing the athlete's
 * previous run summary and actionable Coach/auto instructions immediately upon opening the Runs tab.
 *
 * @param latestRun Most recent synced [AnalyzedRun], or `null` if no run has synced yet.
 * @param briefing Reconciled [PreRunBriefing] supplying HR cap, pace chip, and Coach summary line.
 * @param zone2CeilingBpm Configured Zone 2 ceiling BPM for semantic caution coloring.
 * @param onLaunchNrc Callback invoked when `"Open NRC"` is pressed.
 */
@Composable
private fun RunsTopNextFocusCard(
    latestRun: AnalyzedRun?,
    briefing: PreRunBriefing,
    zone2CeilingBpm: Int,
    onLaunchNrc: () -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    val badgeBg = if (briefing.isCoachUpgraded) semantic.coachContainer else semantic.zoneContainer
    val badgeFg = if (briefing.isCoachUpgraded) semantic.onCoachContainer else semantic.onZoneContainer
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("runs_top_next_focus_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = CardPadding, vertical = CompactLaunchVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                Text(
                    text = "Next Run Focus",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                )
                Surface(
                    shape = RoundedCornerShape(PillCornerRadius),
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Text(
                        text = briefing.sourceBadge,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            horizontal = PillHorizontalPadding,
                            vertical = CapPillVerticalPadding,
                        ),
                    )
                }
            }
            Text(
                text = formatRunsLastRecap(latestRun),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("runs_top_last_recap_line"),
            )
            if (briefing.summaryLine.isNotBlank()) {
                Text(
                    text = briefing.summaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("runs_top_focus_instruction"),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                RunsPreRunBriefingStrip(
                    preRunBriefing = briefing,
                    zone2CeilingBpm = zone2CeilingBpm,
                    stripTestTag = "runs_pre_run_briefing_strip",
                    modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                )
                Button(
                    onClick = onLaunchNrc,
                    modifier = Modifier
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("runs_open_nrc_button"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_open_external_24),
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(CompactSpacing))
                    Text(text = "Open NRC")
                }
            }
        }
    }
}

/**
 * Formats a concise 1-line summary of [latestRun] for [RunsTopNextFocusCard].
 *
 * @param latestRun Most recent synced [AnalyzedRun], or `null` when no runs exist yet.
 */
private fun formatRunsLastRecap(latestRun: AnalyzedRun?): String {
    val run = latestRun ?: return "No prior run synced yet — sync a Fitbit run for tailored pace & HR cues."
    val distanceText = RunFormatters.formatDistanceKm(run.distanceMeters)
    val durationText = RunFormatters.formatDuration(run.durationSeconds)
    val bpmText = run.avgHeartRateBpm?.let { "$it BPM" } ?: "-- BPM"
    return "Last run: $distanceText · $durationText · $bpmText · ${run.zoneBreakdown.inZone2Percent}% Z2"
}

/**
 * Wrap-friendly pre-run briefing strip pairing a semantically colored HR cap pill with the
 * opening Km 1–2 pace guidance inside [RunsTopNextFocusCard].
 *
 * @param preRunBriefing Reconciled [PreRunBriefing] supplying cap BPM and opening pace chip.
 * @param zone2CeilingBpm Configured Zone 2 ceiling BPM for semantic caution coloring.
 * @param stripTestTag Deterministic Compose test tag applied to the strip container.
 * @param modifier Layout [Modifier] applied to the wrapping strip container.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunsPreRunBriefingStrip(
    preRunBriefing: PreRunBriefing,
    zone2CeilingBpm: Int,
    stripTestTag: String = "runs_pre_run_briefing_strip",
    modifier: Modifier = Modifier,
) {
    val semantic = FitThemeTokens.semanticColors
    val (capContainer, capContent) = when {
        preRunBriefing.isPeakSoreness -> semantic.alertContainer to semantic.onAlertContainer
        preRunBriefing.wholeRunCapBpm < zone2CeilingBpm -> semantic.cautionContainer to semantic.onCautionContainer
        else -> semantic.zoneContainer to semantic.onZoneContainer
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(CompactSpacing),
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        modifier = modifier.testTag(stripTestTag),
    ) {
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = capContainer,
            contentColor = capContent,
            modifier = Modifier.align(Alignment.CenterVertically),
        ) {
            Text(
                text = "Cap ≤ ${preRunBriefing.wholeRunCapBpm} BPM",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                modifier = Modifier.padding(
                    horizontal = CapPillHorizontalPadding,
                    vertical = CapPillVerticalPadding,
                ),
            )
        }
        Text(
            text = preRunBriefing.openingPaceChip,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.coachAccent,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .testTag("runs_opening_pace_chip"),
        )
    }
}

/**
 * Section listing synced Health Connect runs with a manual `"Sync"` trigger, error banner, and empty state.
 *
 * @param runsUiState Current [RunsUiState] containing [AnalyzedRun] items and sync state.
 * @param coachNotesBySessionId Saved AI Coach takeaway snippets indexed by run `sessionId`.
 * @param onSyncRuns Callback invoked when `"runs_sync_button"` is tapped.
 * @param onOpenRunDetail Callback invoked with a run's `sessionId` when its summary card is tapped.
 */
@Composable
private fun SyncedFitbitRunsSection(
    runsUiState: RunsUiState,
    coachNotesBySessionId: Map<String, String>,
    onSyncRuns: () -> Unit,
    onOpenRunDetail: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CardInnerSpacing)) {
        SyncedRunsHeaderRow(
            isSyncing = runsUiState.isSyncing,
            onSyncRuns = onSyncRuns,
        )
        if (runsUiState.syncErrorMessage != null) {
            SyncErrorNoteCard(errorMessage = runsUiState.syncErrorMessage)
        }
        if (runsUiState.analyzedRuns.isEmpty()) {
            EmptySyncedRunsCard()
        } else {
            runsUiState.analyzedRuns.forEach { run ->
                SyncedRunSummaryCard(
                    run = run,
                    coachNoteSnippet = coachNotesBySessionId[run.sessionId],
                    onClick = { onOpenRunDetail(run.sessionId) },
                )
            }
        }
    }
}

/**
 * Header row for [SyncedFitbitRunsSection] pairing `"Synced Fitbit Runs"` with the `"Sync"` button.
 *
 * @param isSyncing Whether a Health Connect run query is currently in progress.
 * @param onSyncRuns Callback invoked when `"runs_sync_button"` is pressed.
 */
@Composable
private fun SyncedRunsHeaderRow(
    isSyncing: Boolean,
    onSyncRuns: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Text(
                text = "Synced Fitbit Runs",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
            OutlinedButton(
                onClick = onSyncRuns,
                modifier = Modifier.testTag("runs_sync_button"),
            ) {
                Text(text = "Sync")
            }
        }
        if (isSyncing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Compact error card shown when [RunsUiState.syncErrorMessage] is non-null.
 *
 * @param errorMessage Human-readable Health Connect sync error message.
 */
@Composable
private fun SyncErrorNoteCard(errorMessage: String) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = semantic.alertContainer,
        contentColor = semantic.onAlertContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Icon(imageVector = Icons.Default.Warning, contentDescription = null)
            Text(text = errorMessage, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Placeholder card rendered when no Health Connect running sessions have been synced yet.
 */
@Composable
private fun EmptySyncedRunsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            Text(
                text = "No synced Fitbit runs yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Record a run in Fitbit Exercise on Pixel Watch 3, then tap Sync to analyze Zone 2 time, Efficiency Factor, and Cardiac Drift.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Clickable run summary card displaying title, date, tag pill, duration, distance, Avg HR, Zone 2 %,
 * drift %, and an optional compact saved AI Coach takeaway snippet.
 *
 * @param run Analyzed [AnalyzedRun] model to render.
 * @param coachNoteSnippet Optional saved Gemini Coach takeaway snippet for [run].
 * @param onClick Callback invoked when the card is tapped to open Run Detail.
 */
@Composable
private fun SyncedRunSummaryCard(
    run: AnalyzedRun,
    coachNoteSnippet: String? = null,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_card_${run.sessionId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            SyncedRunTitleRow(run = run)
            Text(
                text = formatRunPrimaryMetricsLine(run),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = formatRunAerobicMetricsLine(run),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!coachNoteSnippet.isNullOrBlank()) {
                RunCoachSnippetBanner(
                    sessionId = run.sessionId,
                    snippet = coachNoteSnippet,
                )
            }
        }
    }
}

/**
 * Compact Cobalt-tinted banner showing the saved AI Coach takeaway beneath a synced run card.
 *
 * @param sessionId Run session identifier used to construct a deterministic test tag.
 * @param snippet Concise saved Coach headline or takeaway text.
 */
@Composable
private fun RunCoachSnippetBanner(
    sessionId: String,
    snippet: String,
) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_coach_note_$sessionId"),
    ) {
        Text(
            text = "✨ Coach: $snippet",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = PillHorizontalPadding,
                vertical = ZonePillVerticalPadding,
            ),
        )
    }
}

/**
 * Top row of [SyncedRunSummaryCard] pairing the run title and date with its [RunTag] pill.
 *
 * @param run Analyzed [AnalyzedRun] supplying title, start timestamp, and tag.
 */
@Composable
private fun SyncedRunTitleRow(run: AnalyzedRun) {
    val semantic = FitThemeTokens.semanticColors
    val (pillContainer, pillContent) = when (run.runTag) {
        RunTag.EASY_Z2, RunTag.NRC_LONG -> semantic.zoneContainer to semantic.onZoneContainer
        RunTag.RECOVERY -> semantic.coachContainer to semantic.onCoachContainer
        RunTag.NRC_SPEED -> semantic.cautionContainer to semantic.onCautionContainer
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Column(
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            Text(
                text = run.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = RunFormatters.formatRunDateLabel(run.startTimeEpochMillis),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StatusPill(
            label = run.runTag.displayLabel,
            containerColor = pillContainer,
            contentColor = pillContent,
        )
    }
}

/**
 * Compact rounded pill used for [RunTag] labels and milestone/deload badges.
 *
 * @param label Short text rendered inside the pill.
 * @param containerColor Semantic container background [Color].
 * @param contentColor Semantic foreground ink [Color].
 */
@Composable
private fun StatusPill(
    label: String,
    containerColor: Color = FitThemeTokens.semanticColors.zoneContainer,
    contentColor: Color = FitThemeTokens.semanticColors.onZoneContainer,
) {
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = PillHorizontalPadding,
                vertical = PillVerticalPadding,
            ),
        )
    }
}

/**
 * Formats duration, distance, and average heart rate into a concise summary line for [SyncedRunSummaryCard].
 *
 * @param run [AnalyzedRun] to summarize.
 * @return Formatted `"duration • distance • avg HR"` string.
 */
private fun formatRunPrimaryMetricsLine(run: AnalyzedRun): String {
    val duration = RunFormatters.formatDuration(run.durationSeconds)
    val distance = RunFormatters.formatDistanceKm(run.distanceMeters)
    val avgHr = run.avgHeartRateBpm?.let { bpm -> "$bpm BPM" } ?: "-- BPM"
    return "$duration • $distance • Avg $avgHr"
}

/**
 * Formats Zone 2 adherence percentage, optional cardiac drift percentage, and optional
 * run-vs-walk running percentage for [SyncedRunSummaryCard].
 *
 * @param run [AnalyzedRun] to summarize.
 * @return Bullet-separated Zone 2 `%`, Pa:HR drift `%`, and running `%` string.
 */
private fun formatRunAerobicMetricsLine(run: AnalyzedRun): String {
    val metrics = buildList {
        add("${run.zoneBreakdown.inZone2Percent}% Zone 2")
        run.cardiacDrift?.let { drift ->
            add("Drift ${RunFormatters.formatDriftPercent(drift.driftPercent)}")
        }
        run.runWalkDurability?.let { durability ->
            add("${durability.runningPercent}% Run")
        }
    }
    return metrics.joinToString(separator = " • ")
}

/**
 * Builds sample [AnalyzedRun] items used by light and dark Compose Previews.
 *
 * @return Two representative [AnalyzedRun] records with complete telemetry.
 */
private fun buildPreviewRuns(): List<AnalyzedRun> {
    return listOf(buildPreviewEasyRun(), buildPreviewSpeedRun())
}

/**
 * Constructs a steady Zone 2 [AnalyzedRun] sample for Compose Previews.
 *
 * @return Sample easy aerobic [AnalyzedRun].
 */
private fun buildPreviewEasyRun(): AnalyzedRun = AnalyzedRun(
    sessionId = "preview_z2_run",
    displayTitle = "Morning Aerobic Run",
    startTimeEpochMillis = PREVIEW_RUN_ONE_START_MILLIS,
    durationSeconds = PREVIEW_RUN_ONE_DURATION_SECONDS,
    distanceMeters = PREVIEW_RUN_ONE_DISTANCE_METERS,
    avgPaceSecondsPerKm = PREVIEW_RUN_ONE_PACE_SEC_PER_KM,
    avgHeartRateBpm = PREVIEW_RUN_ONE_AVG_BPM,
    maxHeartRateBpm = PREVIEW_RUN_ONE_MAX_BPM,
    zoneBreakdown = ZoneBreakdown(
        belowZoneSeconds = PREVIEW_RUN_ONE_BELOW_SEC,
        inZone2Seconds = PREVIEW_RUN_ONE_IN_ZONE_SEC,
        aboveZoneSeconds = PREVIEW_RUN_ONE_ABOVE_SEC,
    ),
    efficiencyFactor = PREVIEW_RUN_ONE_EF,
    cardiacDrift = buildPreviewEasyRunDrift(),
    longestContinuousZone2Seconds = PREVIEW_RUN_ONE_IN_ZONE_SEC,
    runTag = RunTag.EASY_Z2,
    notes = "Relaxed nasal breathing alongside NRC Easy Run.",
    runWalkDurability = RunWalkDurability(
        runningSeconds = PREVIEW_RUN_ONE_RUNNING_SEC,
        walkingSeconds = PREVIEW_RUN_ONE_WALKING_SEC,
        runningPercent = PREVIEW_RUN_ONE_RUNNING_PERCENT,
        walkingPercent = PREVIEW_RUN_ONE_WALKING_PERCENT,
        continuousRunBeforeFirstWalkSeconds = PREVIEW_RUN_ONE_BEFORE_WALK_SEC,
        walkBreaksCount = PREVIEW_RUN_ONE_WALK_BREAKS,
    ),
)

/**
 * Constructs a stable [CardiacDriftResult] sample for [buildPreviewEasyRun].
 *
 * @return Sample [CardiacDriftResult] with `< 5%` decoupling.
 */
private fun buildPreviewEasyRunDrift(): CardiacDriftResult = CardiacDriftResult(
    firstHalfEf = PREVIEW_RUN_ONE_FIRST_EF,
    secondHalfEf = PREVIEW_RUN_ONE_SECOND_EF,
    firstHalfAvgBpm = PREVIEW_RUN_ONE_FIRST_BPM,
    secondHalfAvgBpm = PREVIEW_RUN_ONE_SECOND_BPM,
    firstHalfPaceSecondsPerKm = PREVIEW_RUN_ONE_PACE_SEC_PER_KM,
    secondHalfPaceSecondsPerKm = PREVIEW_RUN_ONE_PACE_SEC_PER_KM,
    driftPercent = PREVIEW_RUN_ONE_DRIFT_PERCENT,
    isAerobicallyStable = true,
)

/**
 * Constructs a high-intensity NRC speed [AnalyzedRun] sample for Compose Previews.
 *
 * @return Sample speed-interval [AnalyzedRun].
 */
private fun buildPreviewSpeedRun(): AnalyzedRun = AnalyzedRun(
    sessionId = "preview_speed_run",
    displayTitle = "NRC Fartlek Intervals",
    startTimeEpochMillis = PREVIEW_RUN_TWO_START_MILLIS,
    durationSeconds = PREVIEW_RUN_TWO_DURATION_SECONDS,
    distanceMeters = PREVIEW_RUN_TWO_DISTANCE_METERS,
    avgPaceSecondsPerKm = PREVIEW_RUN_TWO_PACE_SEC_PER_KM,
    avgHeartRateBpm = PREVIEW_RUN_TWO_AVG_BPM,
    maxHeartRateBpm = PREVIEW_RUN_TWO_MAX_BPM,
    zoneBreakdown = ZoneBreakdown(
        belowZoneSeconds = PREVIEW_RUN_TWO_BELOW_SEC,
        inZone2Seconds = PREVIEW_RUN_TWO_IN_ZONE_SEC,
        aboveZoneSeconds = PREVIEW_RUN_TWO_ABOVE_SEC,
    ),
    efficiencyFactor = PREVIEW_RUN_TWO_EF,
    cardiacDrift = null,
    longestContinuousZone2Seconds = PREVIEW_RUN_TWO_IN_ZONE_SEC,
    runTag = RunTag.NRC_SPEED,
    notes = "Coach Bennett 1-2-3 Fartlek.",
)

/**
 * Light-mode Pixel phone Compose Preview for [RunsScreen] in `BASE_BUILDER_60M` mode.
 */
@Preview(
    name = "Runs Screen - Light (Base Builder)",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun RunsScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            RunsScreen(
                settings = UserSettings(runningStage = RunningStage.BASE_BUILDER_60M),
                healthPermissions = HealthPermissionState(
                    availability = HealthConnectAvailability.AVAILABLE,
                    grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                ),
                onSelectRunningStage = {},
                onHealthConnectAction = {},
                runsUiState = RunsUiState(
                    analyzedRuns = buildPreviewRuns(),
                    baseBuilderProgress = BaseBuilderProgress(
                        longestZone2Minutes = PREVIEW_LONGEST_Z2_MINUTES,
                        suggestedNextLongRunMinutes = PREVIEW_NEXT_LONG_RUN_MINUTES,
                        currentWeekZone2Minutes = PREVIEW_WEEKLY_Z2_MINUTES,
                    ),
                    currentWeekRunCount = PREVIEW_WEEK_RUN_COUNT,
                ),
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [RunsScreen] in `NRC_PLAN_LOG` mode.
 */
@Preview(
    name = "Runs Screen - Dark (NRC Plan Mode)",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun RunsScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            RunsScreen(
                settings = UserSettings(runningStage = RunningStage.NRC_PLAN_LOG),
                healthPermissions = HealthPermissionState(
                    availability = HealthConnectAvailability.AVAILABLE,
                    grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                ),
                onSelectRunningStage = {},
                onHealthConnectAction = {},
                runsUiState = RunsUiState(
                    analyzedRuns = buildPreviewRuns(),
                    polarizationSummary = PolarizationSummary(
                        easyMinutes = PREVIEW_EASY_MINUTES,
                        hardMinutes = PREVIEW_HARD_MINUTES,
                        easyPercent = PREVIEW_EASY_PERCENT,
                        hardPercent = PREVIEW_HARD_PERCENT,
                        isOnTarget8020 = true,
                    ),
                    currentWeekRunCount = PREVIEW_WEEK_RUN_COUNT,
                ),
            )
        }
    }
}
