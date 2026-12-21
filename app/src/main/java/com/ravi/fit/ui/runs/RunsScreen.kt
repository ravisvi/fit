package com.ravi.fit.ui.runs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

/** Outer padding around the scrollable Runs screen. */
private val ScreenPadding = 16.dp

/** Vertical gap between top-level sections on the Runs screen. */
private val SectionSpacing = 12.dp

/** Internal padding inside hairline Runs cards. */
private val CardPadding = 14.dp

/** Vertical spacing between items inside a card. */
private val CardInnerSpacing = 8.dp

/** Compact vertical gap between paired titles and captions. */
private val CompactSpacing = 4.dp

/** Spacing between inline stage pills, stats, and icons. */
private val InlineSpacing = 8.dp

/** Corner radius for hairline cards across the Runs hub. */
private val HairlineCardRadius = 16.dp

/** Hairline border stroke thickness (`1.dp`). */
private val HairlineBorderWidth = 1.dp

/** Zero elevation matching the flat hairline surface hierarchy. */
private val ZeroCardElevation = 0.dp

/** Corner radius for tag, stage dropdown, and status pills. */
private val PillCornerRadius = 16.dp

/** Horizontal padding inside compact status and tag pills. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside compact status and tag pills. */
private val PillVerticalPadding = 4.dp

/** Horizontal padding inside the compact stage dropdown pill. */
private val StagePillHorizontalPadding = 12.dp

/** Vertical padding inside the compact stage dropdown pill. */
private val StagePillVerticalPadding = 8.dp

/** Vertical padding inside coach snippet banners. */
private val SnippetVerticalPadding = 6.dp

/** Height of the Aerobic Engine milestone/polarization bar and mini run Zone 2 bar. */
private val MiniZoneBarHeight = 6.dp

/** Corner radius for mini horizontal Zone 2 bars. */
private val MiniZoneBarCornerRadius = 4.dp

/** Size of compact inline icons inside pills and subtle external links. */
private val InlineIconSize = 16.dp

/** Minimum accessible touch target height for primary controls (`48.dp`). */
private val TouchTargetMinHeight = 48.dp

/** Equal width weight for 3-stat strip columns. */
private const val EQUAL_COLUMN_WEIGHT = 1f

/** Full width weight for flexible header titles in horizontal rows. */
private const val TITLE_FILL_WEIGHT = 1f

/** Single-line cap for compact pills and metric labels. */
private const val SINGLE_LINE_LIMIT = 1

/** Minimum clamped progress value for linear progress indicators. */
private const val MIN_PROGRESS = 0f

/** Maximum clamped progress value for linear progress indicators. */
private const val MAX_PROGRESS = 1f

/** Percentage divisor converting `0..100` integer percents into `0f..1f` ratios. */
private const val PERCENT_DIVISOR = 100f

/** Subtle alpha applied to hairline card inner dividers and progress tracks. */
private const val SUBTLE_DIVIDER_ALPHA = 0.55f

/** Tabular figure font feature setting for aligned KPI numbers. */
private const val TABULAR_FIGURES = "tnum"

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
 * Hairline Runs hub combining a compact header with a stage dropdown pill (`Base → 60m Z2 ▾` /
 * `NRC Plan ▾`), optional top-right feedback icon, subtle `Open NRC ↗` link, unified Aerobic
 * Engine hairline card (`42/60 min` bar + 3-stat strip `Z2 Pace · Drift · Week Z2`), conditional
 * Health Connect permission prompt, and above-the-fold synced Fitbit runs with mini Zone 2 bars.
 *
 * @param settings Current [UserSettings] governing Zone 2 BPM bounds and [RunningStage].
 * @param healthPermissions Current [HealthPermissionState] for Fitbit Exercise Health Connect sync.
 * @param onSelectRunningStage Callback invoked when the user switches running stage from the dropdown.
 * @param onHealthConnectAction Callback invoked when the user taps the Health Connect action button.
 * @param runsUiState Reactive [RunsUiState] containing analyzed runs and progression summaries.
 * @param onLaunchNrc Callback invoked when the user taps `"Open NRC ↗"`.
 * @param onSyncRuns Callback invoked when the user pulls to refresh or taps `"Sync"`.
 * @param onOpenRunDetail Callback invoked with a `sessionId` when a synced run card is tapped.
 * @param preRunBriefing Optional [PreRunBriefing] retained for caller compatibility; Today owns the primary briefing card.
 * @param coachNotesBySessionId Optional saved AI Coach takeaway snippets indexed by run `sessionId`.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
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
    @Suppress("UNUSED_PARAMETER") preRunBriefing: PreRunBriefing? = null,
    coachNotesBySessionId: Map<String, String> = emptyMap(),
    onOpenFeedback: (() -> Unit)? = null,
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
                onLaunchNrc = onLaunchNrc,
                onOpenFeedback = onOpenFeedback,
            )
            AerobicEngineHairlineCard(
                runningStage = settings.runningStage,
                runsUiState = runsUiState,
            )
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
 * Compact header pairing the `"Runs"` title, interactive [RunningStageDropdownPill], optional
 * muted top-right feedback trigger, Zone 2 target pill, and subtle `"Open NRC ↗"` action link.
 *
 * @param settings Current [UserSettings] supplying the Zone 2 heart-rate window.
 * @param activeStage Currently persisted [RunningStage].
 * @param onSelectRunningStage Callback invoked when a stage is selected from the dropdown menu.
 * @param onLaunchNrc Callback invoked when `"Open NRC ↗"` is tapped.
 * @param onOpenFeedback Optional callback opening the global feedback reporter sheet.
 */
@Composable
private fun RunsHeaderSection(
    settings: UserSettings,
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
    onLaunchNrc: () -> Unit,
    onOpenFeedback: (() -> Unit)? = null,
) {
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
            RunningStageDropdownPill(
                activeStage = activeStage,
                onSelectRunningStage = onSelectRunningStage,
            )
            Spacer(modifier = Modifier.weight(TITLE_FILL_WEIGHT))
            if (onOpenFeedback != null) {
                IconButton(
                    onClick = onOpenFeedback,
                    modifier = Modifier
                        .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                        .testTag("global_feedback_trigger"),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_sf_feedback),
                        contentDescription = "Send feedback or report bug",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Zone2TargetPill(settings = settings)
            Spacer(modifier = Modifier.weight(TITLE_FILL_WEIGHT))
            OpenNrcTextLink(onLaunchNrc = onLaunchNrc)
        }
    }
}

/**
 * Compact hairline dropdown pill switching between `Base → 60m Z2 ▾` and `NRC Plan ▾`.
 *
 * @param activeStage Currently active [RunningStage].
 * @param onSelectRunningStage Callback invoked when a dropdown item is selected.
 */
@Composable
private fun RunningStageDropdownPill(
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val pillLabel = when (activeStage) {
        RunningStage.BASE_BUILDER_60M -> "Base → 60m Z2"
        RunningStage.NRC_PLAN_LOG -> "NRC Plan"
    }
    Box {
        Surface(
            onClick = { menuExpanded = true },
            shape = RoundedCornerShape(PillCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("runs_stage_dropdown_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CompactSpacing),
                modifier = Modifier.padding(
                    horizontal = StagePillHorizontalPadding,
                    vertical = StagePillVerticalPadding,
                ),
            ) {
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Switch running stage",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(InlineIconSize),
                )
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            StageDropdownOption(
                label = "Base → 60m Z2",
                selected = activeStage == RunningStage.BASE_BUILDER_60M,
                testTag = "runs_stage_base",
                onClick = {
                    menuExpanded = false
                    onSelectRunningStage(RunningStage.BASE_BUILDER_60M)
                },
            )
            StageDropdownOption(
                label = "NRC Plan Mode",
                selected = activeStage == RunningStage.NRC_PLAN_LOG,
                testTag = "runs_stage_nrc",
                onClick = {
                    menuExpanded = false
                    onSelectRunningStage(RunningStage.NRC_PLAN_LOG)
                },
            )
        }
    }
}

/**
 * Single selectable row inside the stage dropdown menu.
 *
 * @param label Human-readable stage name.
 * @param selected Whether this stage is currently active.
 * @param testTag Deterministic Compose test tag.
 * @param onClick Callback executed when tapped.
 */
@Composable
private fun StageDropdownOption(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(InlineIconSize),
                )
            }
        } else {
            null
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
    )
}

/**
 * Subtle `48.dp`-accessible `"Open NRC ↗"` action link launching Nike Run Club without heavy chrome.
 *
 * @param onLaunchNrc Callback invoked when tapped.
 */
@Composable
private fun OpenNrcTextLink(onLaunchNrc: () -> Unit) {
    TextButton(
        onClick = onLaunchNrc,
        contentPadding = PaddingValues(horizontal = InlineSpacing, vertical = CompactSpacing),
        modifier = Modifier
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("runs_open_nrc_button"),
    ) {
        Text(
            text = "Open NRC ↗",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = SINGLE_LINE_LIMIT,
        )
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
 * Unified Aerobic Engine hairline card combining the active [runningStage] progress bar
 * (`42 / 60 min` or `80/20 Balance`) with a crisp 3-stat strip (`Z2 Pace · Drift · Week Z2`).
 *
 * @param runningStage Active [RunningStage] mode selected by the athlete.
 * @param runsUiState Current [RunsUiState] supplying progression and latest-run telemetry.
 */
@Composable
private fun AerobicEngineHairlineCard(
    runningStage: RunningStage,
    runsUiState: RunsUiState,
) {
    val semantic = FitThemeTokens.semanticColors
    HairlineRunsCard(modifier = Modifier.testTag("runs_aerobic_engine_card")) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            when (runningStage) {
                RunningStage.BASE_BUILDER_60M -> BaseBuilderProgressBody(progress = runsUiState.baseBuilderProgress)
                RunningStage.NRC_PLAN_LOG -> NrcPolarizationProgressBody(summary = runsUiState.polarizationSummary)
            }
            HorizontalDivider(
                thickness = HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            )
            AerobicThreeStatStrip(
                zone2PaceLabel = runsUiState.latestZone2PaceLabel,
                driftLabel = runsUiState.latestDriftLabel,
                driftColor = resolveDriftStatColor(runsUiState.latestRun?.cardiacDrift, semantic),
                weeklyZone2Minutes = runsUiState.baseBuilderProgress.currentWeekZone2Minutes,
            )
        }
    }
}

/**
 * Stage A body inside [AerobicEngineHairlineCard] showing `42 / 60 min` continuous Zone 2 progress.
 *
 * @param progress Current [BaseBuilderProgress] snapshot.
 */
@Composable
private fun BaseBuilderProgressBody(progress: BaseBuilderProgress) {
    val semantic = FitThemeTokens.semanticColors
    Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Text(
                text = "60-Min Continuous Zone 2",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
            when {
                progress.isMilestoneUnlocked -> StatusPill(
                    label = "Unlocked",
                    containerColor = semantic.zoneContainer,
                    contentColor = semantic.onZoneContainer,
                )
                progress.isDeloadWeek -> StatusPill(
                    label = "Deload Week",
                    containerColor = semantic.cautionContainer,
                    contentColor = semantic.onCautionContainer,
                )
                else -> StatusPill(
                    label = "Next ${progress.suggestedNextLongRunMinutes}m",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = "${progress.longestZone2Minutes} / ${progress.milestoneTargetMinutes} min",
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurface,
        )
        LinearProgressIndicator(
            progress = { computeMilestoneProgress(progress) },
            color = semantic.zoneAccent,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(MiniZoneBarHeight),
        )
        if (progress.isDeloadWeek) {
            Text(
                text = "Deload week: -20% long-run volume to shed fatigue.",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.cautionAccent,
            )
        }
    }
}

/**
 * Stage B body inside [AerobicEngineHairlineCard] displaying weekly NRC 80/20 intensity balance.
 *
 * @param summary Weekly [PolarizationSummary] snapshot.
 */
@Composable
private fun NrcPolarizationProgressBody(summary: PolarizationSummary) {
    val semantic = FitThemeTokens.semanticColors
    val totalMinutes = summary.easyMinutes + summary.hardMinutes
    val (pillLabel, pillBg, pillFg) = when {
        totalMinutes <= 0 -> Triple(
            "NRC 80/20",
            MaterialTheme.colorScheme.surfaceContainerLow,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        summary.isOnTarget8020 -> Triple("On 80/20", semantic.zoneContainer, semantic.onZoneContainer)
        else -> Triple("Easy Next", semantic.cautionContainer, semantic.onCautionContainer)
    }
    Column(verticalArrangement = Arrangement.spacedBy(CompactSpacing)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Text(
                text = "NRC Plan 80/20 Balance",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
            StatusPill(label = pillLabel, containerColor = pillBg, contentColor = pillFg)
        }
        Text(
            text = "${summary.easyPercent}% Easy / ${summary.hardPercent}% Hard",
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurface,
        )
        LinearProgressIndicator(
            progress = { (summary.easyPercent / PERCENT_DIVISOR).coerceIn(MIN_PROGRESS, MAX_PROGRESS) },
            color = semantic.zoneAccent,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(MiniZoneBarHeight),
        )
        Text(
            text = "${summary.easyMinutes} min Easy • ${summary.hardMinutes} min Hard this week",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Three-column KPI strip inside [AerobicEngineHairlineCard] displaying `Z2 Pace`, `Drift`, and `Week Z2`.
 *
 * @param zone2PaceLabel Formatted latest-run Zone 2 pace (`"6:43 /km"` or `"-- /km"`).
 * @param driftLabel Formatted latest-run `Pa:HR` drift (`"3.6%"` or `"--"`).
 * @param driftColor Semantic tint for [driftLabel].
 * @param weeklyZone2Minutes Total Zone 2 running minutes accumulated this week.
 */
@Composable
private fun AerobicThreeStatStrip(
    zone2PaceLabel: String,
    driftLabel: String,
    driftColor: Color,
    weeklyZone2Minutes: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AerobicStatCell(
            label = "Z2 Pace",
            value = zone2PaceLabel,
            valueColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        VerticalDivider(
            thickness = HairlineBorderWidth,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            modifier = Modifier.fillMaxHeight(),
        )
        AerobicStatCell(
            label = "Drift",
            value = driftLabel,
            valueColor = driftColor,
            modifier = Modifier
                .weight(EQUAL_COLUMN_WEIGHT)
                .padding(horizontal = InlineSpacing),
        )
        VerticalDivider(
            thickness = HairlineBorderWidth,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            modifier = Modifier.fillMaxHeight(),
        )
        AerobicStatCell(
            label = "Week Z2",
            value = "${weeklyZone2Minutes}m",
            valueColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(EQUAL_COLUMN_WEIGHT)
                .padding(start = InlineSpacing),
        )
    }
}

/**
 * Individual KPI column inside [AerobicThreeStatStrip].
 *
 * @param label Short metric caption (`"Z2 Pace"`, `"Drift"`, `"Week Z2"`).
 * @param value Formatted tabular metric string.
 * @param valueColor Ink color for [value].
 * @param modifier [Modifier] controlling equal horizontal column weight and padding.
 */
@Composable
private fun AerobicStatCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = valueColor,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Resolves the semantic ink color for the `Drift` KPI in [AerobicThreeStatStrip].
 *
 * @param cardiacDrift Latest run's [CardiacDriftResult], or `null` when unavailable.
 * @param semantic Active theme [FitThemeTokens.semanticColors].
 */
@Composable
private fun resolveDriftStatColor(
    cardiacDrift: CardiacDriftResult?,
    semantic: com.ravi.fit.ui.theme.FitSemanticColors,
): Color = when {
    cardiacDrift == null -> MaterialTheme.colorScheme.onSurface
    cardiacDrift.isAerobicallyStable -> semantic.zoneAccent
    else -> semantic.alertAccent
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
    HairlineRunsCard(modifier = Modifier.testTag("runs_hc_sync_card")) {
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
 * Header row for [SyncedFitbitRunsSection] pairing `"Synced Fitbit Runs"` with a compact hairline `"Sync"` button.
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
                border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("runs_sync_button"),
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
 * Placeholder hairline card rendered when no Health Connect running sessions have been synced yet.
 */
@Composable
private fun EmptySyncedRunsCard() {
    HairlineRunsCard {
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
 * Clickable hairline run summary card displaying title, date, tag pill, duration/distance/HR,
 * a mini horizontal Zone 2 distribution bar, aerobic metrics, and an optional Coach snippet.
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
        shape = RoundedCornerShape(HairlineCardRadius),
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_card_${run.sessionId}"),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            SyncedRunTitleRow(run = run)
            Text(
                text = formatRunPrimaryMetricsLine(run),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = MaterialTheme.colorScheme.onSurface,
            )
            MiniZoneBreakdownBar(
                zoneBreakdown = run.zoneBreakdown,
                modifier = Modifier.testTag("run_mini_zone_bar_${run.sessionId}"),
            )
            Text(
                text = formatRunAerobicMetricsLine(run),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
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
 * Compact `6.dp` proportional horizontal Zone 2 bar summarizing below/in-Z2/above distribution
 * directly inside each synced run card, guarding against zero weights.
 *
 * @param zoneBreakdown Normalized [ZoneBreakdown] percentages to plot.
 * @param modifier [Modifier] applied to the bar container.
 */
@Composable
private fun MiniZoneBreakdownBar(
    zoneBreakdown: ZoneBreakdown,
    modifier: Modifier = Modifier,
) {
    val semantic = FitThemeTokens.semanticColors
    val below = zoneBreakdown.belowZonePercent
    val inZone2 = zoneBreakdown.inZone2Percent
    val above = zoneBreakdown.aboveZonePercent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(MiniZoneBarHeight)
            .clip(RoundedCornerShape(MiniZoneBarCornerRadius)),
    ) {
        if (below <= 0 && inZone2 <= 0 && above <= 0) {
            Box(
                modifier = Modifier
                    .weight(EQUAL_COLUMN_WEIGHT)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            return@Row
        }
        if (below > 0) {
            Box(
                modifier = Modifier
                    .weight(below.toFloat())
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.secondary),
            )
        }
        if (inZone2 > 0) {
            Box(
                modifier = Modifier
                    .weight(inZone2.toFloat())
                    .fillMaxHeight()
                    .background(semantic.zoneAccent),
            )
        }
        if (above > 0) {
            Box(
                modifier = Modifier
                    .weight(above.toFloat())
                    .fillMaxHeight()
                    .background(semantic.alertAccent),
            )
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
                vertical = SnippetVerticalPadding,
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
 * Reusable flat hairline card container (`1.dp` `outlineVariant` border, `0.dp` elevation).
 *
 * @param modifier Optional [Modifier] applied to the card.
 * @param content Inner composable hierarchy.
 */
@Composable
private fun HairlineRunsCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCardRadius),
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = ZeroCardElevation),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        content()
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
            maxLines = SINGLE_LINE_LIMIT,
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
