package com.ravi.fit.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.ravi.fit.domain.coach.NextRunFocusEngine
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.domain.hybrid.HybridTodaySummary
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.TemplateContinuityStatus
import com.ravi.fit.domain.strength.WorkoutTemplate
import com.ravi.fit.ui.theme.FitHairlineCard
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import com.ravi.fit.ui.theme.HairlineBorderWidth

/** Horizontal screen margin for the compact Today hub. */
private val ScreenHorizontalPadding = 16.dp

/** Vertical screen margin keeping Today hero and secondary rows inside the `411×891dp` fold. */
private val ScreenVerticalPadding = 10.dp

/** Vertical gap between top-level sections on Today. */
private val SectionSpacing = 10.dp

/** Compact internal padding (`12.dp`) inside Today hairline cards and rows. */
private val CompactCardPadding = 12.dp

/** Compact vertical padding (`10.dp`) inside the quiet Latest Synced Run hairline row. */
private val QuietRowVerticalPadding = 10.dp

/** Vertical spacing between elements inside a Today card. */
private val CardItemSpacing = 8.dp

/** Compact vertical gap between paired labels and subtitles. */
private val TextPairSpacing = 2.dp

/** Horizontal spacing between inline pill icons, chips, and action buttons. */
private val InlineSpacing = 8.dp

/** Compact gap (`4.dp`) between the top-right weekly share pill and feedback trigger. */
private val HeaderActionGap = 4.dp

/** Compact horizontal/vertical gap between focus strip and metadata chips. */
private val ChipSpacing = 6.dp

/** Corner radius for pills, cap boxes, and focus chips. */
private val PillCornerRadius = 18.dp

/** Outer corner radius for the `Run Today` / `Lift Today` segmented toggle track. */
private val SegmentedTrackCornerRadius = 22.dp

/** Inner corner radius for the active `Run Today` / `Lift Today` segmented pill. */
private val SegmentedThumbCornerRadius = 18.dp

/** Padding between the segmented toggle track and its two pill options. */
private val SegmentedTrackPadding = 4.dp

/** Horizontal padding inside each segmented toggle pill. */
private val SegmentedItemHorizontalPadding = 10.dp

/** Vertical padding inside each segmented toggle pill. */
private val SegmentedItemVerticalPadding = 8.dp

/** Icon size (`16.dp`) inside the `Run Today` / `Lift Today` segmented toggle options. */
private val SegmentedIconSize = 16.dp

/** Spacing between icon and label inside each segmented toggle option. */
private val SegmentedIconGap = 6.dp

/** Corner radius for the single whole-run BPM cap callout box. */
private val CapBoxCornerRadius = 10.dp

/** Horizontal padding inside the Active Zone 2 and Weekly Share header pills. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside the Active Zone 2 and Weekly Share header pills. */
private val PillVerticalPadding = 4.dp

/** Compact horizontal padding inside status, cap, and focus chips. */
private val TagPillHorizontalPadding = 8.dp

/** Compact vertical padding inside status, cap, and focus chips. */
private val TagPillVerticalPadding = 3.dp

/** Internal horizontal padding inside the whole-run cap callout box. */
private val CapBoxHorizontalPadding = 10.dp

/** Vertical padding inside the whole-run cap callout box. */
private val CapBoxVerticalPadding = 6.dp

/** Minimum accessible touch target height (`48.dp`) for primary, tonal, and header controls. */
private val TouchTargetMinHeight = 48.dp

/** Compact horizontal padding (`16.dp`) inside Next Lift and secondary tonal action buttons. */
private val ActionButtonHorizontalPadding = 16.dp

/** Compact vertical padding (`10.dp`) inside action buttons preserving `48.dp` height. */
private val ActionButtonVerticalPadding = 10.dp

/** Compact gap (`6.dp`) between the dumbbell icon and primary Next Lift CTA label. */
private val NextLiftIconSpacing = 6.dp

/** Default zero workout count when no sessions are logged in the current week. */
private const val DEFAULT_COMPLETED_WORKOUTS = 0

/** Singular item count used for single-line text truncation. */
private const val SINGLE_LINE_LIMIT = 1

/** Singular week count (`1`) used for `"1 wk"` vs `"N wks"` streak pluralization. */
private const val SINGULAR_WEEK_COUNT = 1

/** Two-line cap for focus cues so coaching instructions remain readable without crowding the fold. */
private const val FOCUS_LINE_MAX_LINES = 2

/** Font-scale threshold above which Next Lift CTAs stack vertically to prevent label truncation. */
private const val LARGE_FONT_SCALE_THRESHOLD = 1.15f

/** Template index used for the dark-mode Next Recommended Lift preview. */
private const val PREVIEW_NEXT_TEMPLATE_INDEX = 1

/** Full layout weight for flexible header titles and equal-width action rows. */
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
 * Primary session focus selected via the `Run Today` / `Lift Today` segmented toggle on [TodayScreen].
 *
 * @property label Athlete-facing segment label.
 */
private enum class TodayHeroMode(val label: String) {
    RUN("Run Today"),
    LIFT("Lift Today"),
}

/**
 * Redesigned hairline Today Hybrid Command Center featuring:
 * - A clean single-row header with a sleek top-right `M/N · Share ↗` weekly pill opening
 *   [WeeklySnapshotSheet] and a muted top-right feedback trigger (`global_feedback_trigger`).
 * - A compact Zone 2 + streak metadata strip.
 * - A `Run Today` / `Lift Today` segmented toggle elevating ONE hero hairline card with a single
 *   primary Cobalt CTA while demoting the secondary modality to a sleek hairline row with tonal `Start`.
 * - A quiet [LatestSyncedRunCard] hairline row for 1-tap navigation to Run Detail.
 *
 * @param settings Current [UserSettings] providing Zone 2 BPM bounds and weekly workout target.
 * @param onNavigateToRuns Callback retained for legacy callers when navigating to Runs.
 * @param onNavigateToStrength Callback invoked when opening the Strength Hub fallback CTA.
 * @param completedWorkoutsThisWeek Fallback weekly workout count when [hybridSummary] is omitted.
 * @param latestRun Most recent synced [AnalyzedRun] to preview on Today, or `null` if none.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` or secondary Run `"Start"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 * @param hybridSummary Optional [HybridTodaySummary] combining runs, strength, streak, and fatigue.
 * @param nextRecommendedTemplate Optional next [WorkoutTemplate] queued in the Strength rotation.
 * @param onStartNextLift Callback invoked with `templateId` when a Next Lift start CTA is tapped.
 * @param isSyncingRuns Whether Health Connect run ingestion is currently refreshing.
 * @param onSyncRuns Callback invoked when the user pulls to refresh Today.
 * @param preRunBriefing Optional reconciled [PreRunBriefing] uniting auto cues, Coach upgrades, fatigue, and body notes.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] supplying layoff tier badge and last-session summary.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param activeWorkoutTitle Optional title of an in-progress strength session to resume directly from Today.
 * @param onResumeActiveWorkout Callback invoked when `"Resume"` / `"Resume Workout"` is tapped while a session is active.
 * @param analyzedRuns Deduplicated Health Connect runs powering the Weekly Wrapped snapshot sheet.
 * @param completedStrengthSessions Completed Room strength sessions powering the Weekly Wrapped snapshot sheet.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 * @param onShareWeeklySnapshot Optional callback override for Weekly Wrapped share payloads.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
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
    preRunBriefing: PreRunBriefing? = null,
    nextLiftStatus: TemplateContinuityStatus? = null,
    onCustomizeNextLift: (String) -> Unit = {},
    onDismissRunCue: (String) -> Unit = {},
    activeWorkoutTitle: String? = null,
    onResumeActiveWorkout: () -> Unit = {},
    analyzedRuns: List<AnalyzedRun> = emptyList(),
    completedStrengthSessions: List<CompletedStrengthWorkoutSummary> = emptyList(),
    clockMillis: () -> Long = System::currentTimeMillis,
    onShareWeeklySnapshot: ((WeeklySnapshotSharePayload) -> Unit)? = null,
    onOpenFeedback: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isWeeklySnapshotOpen by rememberSaveable { mutableStateOf(false) }
    val effectiveSummary = resolveEffectiveSummary(
        hybridSummary = hybridSummary,
        completedWorkoutsThisWeek = completedWorkoutsThisWeek,
        weeklyGoalSessions = settings.weeklyGoalSessions,
    )
    val effectiveBriefing = resolveEffectivePreRunBriefing(
        providedBriefing = preRunBriefing,
        latestRun = latestRun,
        fatigueWarning = effectiveSummary.fatigueWarning,
        settings = settings,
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
            effectiveBriefing = effectiveBriefing,
            latestRun = latestRun,
            nextRecommendedTemplate = nextRecommendedTemplate,
            nextLiftStatus = nextLiftStatus,
            onLaunchNrc = onLaunchNrc,
            onStartNextLift = onStartNextLift,
            onCustomizeNextLift = onCustomizeNextLift,
            onDismissRunCue = onDismissRunCue,
            onNavigateToStrength = onNavigateToStrength,
            onOpenRunDetail = onOpenRunDetail,
            activeWorkoutTitle = activeWorkoutTitle,
            onResumeActiveWorkout = onResumeActiveWorkout,
            onOpenWeeklySnapshot = { isWeeklySnapshotOpen = true },
            onOpenFeedback = onOpenFeedback,
        )
    }
    if (isWeeklySnapshotOpen) {
        WeeklySnapshotSheet(
            runs = analyzedRuns.ifEmpty { listOfNotNull(latestRun) },
            completedStrengthSessions = completedStrengthSessions,
            settings = settings,
            clockMillis = clockMillis,
            onDismiss = { isWeeklySnapshotOpen = false },
            onSharePayload = onShareWeeklySnapshot,
        )
    }
}

/**
 * Scrollable vertical stack of compact hairline Today sections fitting cleanly above the `891dp` fold.
 *
 * @param settings Current [UserSettings] snapshot.
 * @param effectiveSummary Resolved [HybridTodaySummary] powering weekly count, streak, and fatigue cap.
 * @param effectiveBriefing Reconciled [PreRunBriefing] powering `"Before You Run"`.
 * @param latestRun Most recent synced [AnalyzedRun], or `null` if none.
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate] for 1-tap launch, or `null`.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] for the queued template.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` or secondary Run `"Start"` is tapped.
 * @param onStartNextLift Callback invoked with `templateId` when a Next Lift start CTA is tapped.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` or fallback `"Start"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 * @param activeWorkoutTitle Optional title of an active in-progress strength session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume"` / `"Resume Workout"` is tapped.
 * @param onOpenWeeklySnapshot Callback opening [WeeklySnapshotSheet] from the top-right share pill.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun TodayContentColumn(
    settings: UserSettings,
    effectiveSummary: HybridTodaySummary,
    effectiveBriefing: PreRunBriefing,
    latestRun: AnalyzedRun?,
    nextRecommendedTemplate: WorkoutTemplate?,
    nextLiftStatus: TemplateContinuityStatus?,
    onLaunchNrc: () -> Unit,
    onStartNextLift: (String) -> Unit,
    onCustomizeNextLift: (String) -> Unit,
    onDismissRunCue: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
    onOpenRunDetail: (String) -> Unit,
    activeWorkoutTitle: String?,
    onResumeActiveWorkout: () -> Unit,
    onOpenWeeklySnapshot: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
) {
    var selectedMode by rememberSaveable { mutableStateOf(TodayHeroMode.RUN) }
    val safeCompleted = effectiveSummary.completedWorkoutsThisWeek.coerceAtLeast(DEFAULT_COMPLETED_WORKOUTS)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ScreenHorizontalPadding, vertical = ScreenVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        TodayHeaderSection(
            completedWorkouts = safeCompleted,
            weeklyGoalSessions = settings.weeklyGoalSessions,
            onOpenWeeklySnapshot = onOpenWeeklySnapshot,
            onOpenFeedback = onOpenFeedback,
        )
        TodaySubHeaderStrip(
            floorBpm = settings.zone2FloorBpm,
            ceilingBpm = settings.zone2CeilingBpm,
            consecutiveGoalWeeks = effectiveSummary.consecutiveGoalWeeks,
            gateTargetWeeks = effectiveSummary.gateTargetWeeks,
        )
        TodayModeSegmentedToggle(
            selectedMode = selectedMode,
            onSelectMode = { selectedMode = it },
        )
        TodayHeroAndSecondarySection(
            selectedMode = selectedMode,
            settings = settings,
            effectiveSummary = effectiveSummary,
            effectiveBriefing = effectiveBriefing,
            latestRun = latestRun,
            nextRecommendedTemplate = nextRecommendedTemplate,
            nextLiftStatus = nextLiftStatus,
            onLaunchNrc = onLaunchNrc,
            onStartNextLift = onStartNextLift,
            onCustomizeNextLift = onCustomizeNextLift,
            onDismissRunCue = onDismissRunCue,
            onNavigateToStrength = onNavigateToStrength,
            activeWorkoutTitle = activeWorkoutTitle,
            onResumeActiveWorkout = onResumeActiveWorkout,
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
 * Top header row pairing `"Today"`, a sleek top-right `"M/N · Share ↗"` weekly snapshot pill, and
 * a muted top-right feedback icon button (`global_feedback_trigger`).
 *
 * @param completedWorkouts Completed hybrid sessions in the active ISO week.
 * @param weeklyGoalSessions Configured weekly hybrid session goal.
 * @param onOpenWeeklySnapshot Callback opening [WeeklySnapshotSheet].
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun TodayHeaderSection(
    completedWorkouts: Int,
    weeklyGoalSessions: Int,
    onOpenWeeklySnapshot: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HeaderActionGap),
    ) {
        Text(
            text = "Today",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        TodayWeeklySharePill(
            completedWorkouts = completedWorkouts,
            weeklyGoalSessions = weeklyGoalSessions,
            onClick = onOpenWeeklySnapshot,
        )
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
}

/**
 * Sleek top-right `"3/4 · Share ↗"` pill opening [WeeklySnapshotSheet] while preserving a full
 * `48.dp` accessible tap region around the compact pill chrome.
 *
 * @param completedWorkouts Completed workouts in the current ISO week.
 * @param weeklyGoalSessions Weekly hybrid target count.
 * @param onClick Callback invoked when the pill is tapped.
 */
@Composable
private fun TodayWeeklySharePill(
    completedWorkouts: Int,
    weeklyGoalSessions: Int,
    onClick: () -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("today_share_weekly_snapshot_card"),
    ) {
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = semantic.coachContainer,
            contentColor = semantic.onCoachContainer,
            border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = "$completedWorkouts/$weeklyGoalSessions · Share ↗",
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
}

/**
 * Quiet wrap-friendly metadata strip directly beneath [TodayHeaderSection] displaying the active
 * Zone 2 BPM window and multi-week consistency streak badge without boxed card weight.
 *
 * @param floorBpm Lower Zone 2 heart-rate bound in BPM.
 * @param ceilingBpm Upper Zone 2 heart-rate bound in BPM.
 * @param consecutiveGoalWeeks Number of contiguous qualifying ISO weeks.
 * @param gateTargetWeeks Milestone target (`3` weeks) for the consistency gate.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodaySubHeaderStrip(
    floorBpm: Int,
    ceilingBpm: Int,
    consecutiveGoalWeeks: Int,
    gateTargetWeeks: Int,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        verticalArrangement = Arrangement.spacedBy(ChipSpacing),
    ) {
        ActiveZoneBandPill(floorBpm = floorBpm, ceilingBpm = ceilingBpm)
        WeeklyStreakBadge(
            consecutiveGoalWeeks = consecutiveGoalWeeks,
            gateTargetWeeks = gateTargetWeeks,
        )
    }
}

/**
 * Compact Emerald pill highlighting the athlete's active Zone 2 BPM window.
 *
 * @param floorBpm Lower Zone 2 heart-rate bound in beats per minute.
 * @param ceilingBpm Upper Zone 2 heart-rate bound in beats per minute.
 */
@Composable
private fun ActiveZoneBandPill(
    floorBpm: Int,
    ceilingBpm: Int,
) {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = semantic.zoneContainer,
        contentColor = semantic.onZoneContainer,
    ) {
        Text(
            text = "Zone 2: $floorBpm–$ceilingBpm BPM",
            style = MaterialTheme.typography.labelSmall,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        )
    }
}

/**
 * Compact multi-week consistency streak badge rendered inside [TodaySubHeaderStrip], styled neutral
 * at `0` weeks and Emerald once an active weekly streak begins.
 *
 * @param consecutiveGoalWeeks Number of contiguous qualifying ISO weeks.
 * @param gateTargetWeeks Milestone target (`3` weeks) for the consistency gate.
 */
@Composable
private fun WeeklyStreakBadge(
    consecutiveGoalWeeks: Int,
    gateTargetWeeks: Int,
) {
    val semantic = FitThemeTokens.semanticColors
    val hasActiveStreak = consecutiveGoalWeeks >= 1
    val containerColor = if (hasActiveStreak) {
        semantic.zoneContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (hasActiveStreak) {
        semantic.onZoneContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.testTag("today_streak_badge"),
    ) {
        Text(
            text = formatWeeklyStreakLabel(
                consecutiveGoalWeeks = consecutiveGoalWeeks,
                gateTargetWeeks = gateTargetWeeks,
            ),
            style = MaterialTheme.typography.labelSmall,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        )
    }
}

/**
 * Hairline segmented toggle switching between `Run Today` and `Lift Today` so exactly one hero
 * card leads with a primary Cobalt CTA while the other session stays a compact secondary row.
 *
 * @param selectedMode Currently active [TodayHeroMode].
 * @param onSelectMode Callback invoked when either segment is tapped.
 */
@Composable
private fun TodayModeSegmentedToggle(
    selectedMode: TodayHeroMode,
    onSelectMode: (TodayHeroMode) -> Unit,
) {
    FitHairlineCard(
        shape = RoundedCornerShape(SegmentedTrackCornerRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_mode_toggle"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SegmentedTrackPadding),
            horizontalArrangement = Arrangement.spacedBy(SegmentedTrackPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TodayModeSegmentOption(
                mode = TodayHeroMode.RUN,
                iconRes = R.drawable.ic_run_24,
                selected = selectedMode == TodayHeroMode.RUN,
                testTag = "today_mode_run_button",
                onClick = { onSelectMode(TodayHeroMode.RUN) },
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
            TodayModeSegmentOption(
                mode = TodayHeroMode.LIFT,
                iconRes = R.drawable.ic_dumbbell_24,
                selected = selectedMode == TodayHeroMode.LIFT,
                testTag = "today_mode_lift_button",
                onClick = { onSelectMode(TodayHeroMode.LIFT) },
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
        }
    }
}

/**
 * Individual `48.dp`-touch-target pill option inside [TodayModeSegmentedToggle].
 *
 * @param mode [TodayHeroMode] represented by this segment.
 * @param iconRes Drawable resource rendered beside the segment label.
 * @param selected Whether [mode] is currently active.
 * @param testTag Deterministic Compose UI test tag for this segment.
 * @param onClick Callback invoked when tapped.
 * @param modifier Layout [Modifier] controlling equal horizontal weight.
 */
@Composable
private fun TodayModeSegmentOption(
    mode: TodayHeroMode,
    iconRes: Int,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (selected) {
        BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.primary)
    } else {
        null
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTag),
    ) {
        Surface(
            shape = RoundedCornerShape(SegmentedThumbCornerRadius),
            color = containerColor,
            contentColor = contentColor,
            border = border,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = SegmentedItemHorizontalPadding,
                    vertical = SegmentedItemVerticalPadding,
                ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(SegmentedIconSize),
                )
                Spacer(modifier = Modifier.width(SegmentedIconGap))
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Renders the single active hero hairline card followed by the demoted secondary hairline row with
 * a tonal `Start` action based on [selectedMode].
 *
 * @param selectedMode Active [TodayHeroMode] (`RUN` or `LIFT`).
 * @param settings Current [UserSettings] supplying Zone 2 ceiling BPM.
 * @param effectiveSummary Resolved [HybridTodaySummary] carrying any active fatigue guardrail.
 * @param effectiveBriefing Reconciled [PreRunBriefing] rendered inside `"Before You Run"`.
 * @param latestRun Optional most recent synced [AnalyzedRun] for a concise 1-line last-run recap.
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate], or `null`.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] for [nextRecommendedTemplate].
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` or secondary Run `"Start"` is pressed.
 * @param onStartNextLift Callback invoked with `templateId` when Next Lift start is pressed.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is pressed.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` or fallback `"Start"` is pressed.
 * @param activeWorkoutTitle Optional title of an active in-progress strength session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume"` / `"Resume Workout"` is pressed.
 */
@Composable
private fun TodayHeroAndSecondarySection(
    selectedMode: TodayHeroMode,
    settings: UserSettings,
    effectiveSummary: HybridTodaySummary,
    effectiveBriefing: PreRunBriefing,
    latestRun: AnalyzedRun?,
    nextRecommendedTemplate: WorkoutTemplate?,
    nextLiftStatus: TemplateContinuityStatus?,
    onLaunchNrc: () -> Unit,
    onStartNextLift: (String) -> Unit,
    onCustomizeNextLift: (String) -> Unit,
    onDismissRunCue: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
    activeWorkoutTitle: String?,
    onResumeActiveWorkout: () -> Unit,
) {
    val hasFatigueWarning = effectiveSummary.fatigueWarning != null
    when (selectedMode) {
        TodayHeroMode.RUN -> {
            TodayBeforeYouRunCard(
                briefing = effectiveBriefing,
                latestRun = latestRun,
                hasFatigueWarning = hasFatigueWarning,
                zone2CeilingBpm = settings.zone2CeilingBpm,
                onLaunchNrc = onLaunchNrc,
                onDismissRunCue = onDismissRunCue,
            )
            TodaySecondaryLiftRow(
                nextRecommendedTemplate = nextRecommendedTemplate,
                nextLiftStatus = nextLiftStatus,
                onStartNextLift = onStartNextLift,
                onNavigateToStrength = onNavigateToStrength,
                activeWorkoutTitle = activeWorkoutTitle,
                onResumeActiveWorkout = onResumeActiveWorkout,
            )
        }
        TodayHeroMode.LIFT -> {
            TodayNextLiftCard(
                nextRecommendedTemplate = nextRecommendedTemplate,
                nextLiftStatus = nextLiftStatus,
                onStartNextLift = onStartNextLift,
                onCustomizeNextLift = onCustomizeNextLift,
                onNavigateToStrength = onNavigateToStrength,
                activeWorkoutTitle = activeWorkoutTitle,
                onResumeActiveWorkout = onResumeActiveWorkout,
            )
            TodaySecondaryRunRow(
                briefing = effectiveBriefing,
                hasFatigueWarning = hasFatigueWarning,
                zone2CeilingBpm = settings.zone2CeilingBpm,
                onLaunchNrc = onLaunchNrc,
            )
        }
    }
}

/**
 * Formats the weekly consistency streak label with singular/plural week units (`"1 wk"` vs `"N wks"`).
 *
 * @param consecutiveGoalWeeks Number of contiguous qualifying ISO weeks.
 * @param gateTargetWeeks Milestone target (`3` weeks) for the consistency gate.
 */
private fun formatWeeklyStreakLabel(
    consecutiveGoalWeeks: Int,
    gateTargetWeeks: Int,
): String {
    val weekUnit = if (consecutiveGoalWeeks == SINGULAR_WEEK_COUNT) "wk" else "wks"
    return "Streak: $consecutiveGoalWeeks $weekUnit • Gate $consecutiveGoalWeeks/$gateTargetWeeks"
}

/**
 * Unified `"Before You Run"` hero hairline card merging provenance badge, single reconciled
 * whole-run HR cap callout (`today_fatigue_guardrail_card` when leg fatigue is active), opening
 * pace / durability focus chips, optional body note badge, and 1-tap Cobalt `"Open Nike Run Club"` CTA.
 *
 * @param briefing Reconciled [PreRunBriefing] for the upcoming easy run.
 * @param latestRun Optional most recent synced [AnalyzedRun] for a 1-line last-run recap.
 * @param hasFatigueWarning `true` when an active Heavy Squat/Deadlift recovery guardrail exists.
 * @param zone2CeilingBpm Configured Zone 2 ceiling BPM used to color buffered caps in Amber.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is tapped.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 */
@Composable
private fun TodayBeforeYouRunCard(
    briefing: PreRunBriefing,
    latestRun: AnalyzedRun? = null,
    hasFatigueWarning: Boolean,
    zone2CeilingBpm: Int,
    onLaunchNrc: () -> Unit,
    onDismissRunCue: (String) -> Unit,
) {
    FitHairlineCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_before_you_run_card"),
    ) {
        Column(
            modifier = Modifier.padding(CompactCardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            BeforeYouRunHeaderRow(
                sourceBadge = briefing.sourceBadge,
                sourceSessionId = briefing.sourceSessionId,
                isCoachUpgraded = briefing.isCoachUpgraded,
                onDismissRunCue = onDismissRunCue,
            )
            latestRun?.let { run ->
                Text(
                    text = formatLastRunRecapLine(run),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("today_last_run_recap_line"),
                )
            }
            if (briefing.summaryLine.isNotBlank()) {
                Text(
                    text = "Focus: ${briefing.summaryLine}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = FOCUS_LINE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("today_run_coach_focus_line"),
                )
            }
            WholeRunCapCalloutBox(
                briefing = briefing,
                hasFatigueWarning = hasFatigueWarning,
                zone2CeilingBpm = zone2CeilingBpm,
            )
            RunFocusChipStrip(briefing = briefing)
            Button(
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
 * Demoted sleek hairline row surfacing the queued Strength workout when `Run Today` is active,
 * pairing routine metadata with a single trailing tonal `Start` (or `Resume`) action.
 *
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate] in rotation, or `null`.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] supplying continuity/layoff badge and recap.
 * @param onStartNextLift Callback invoked with `templateId` when tonal `"Start"` is tapped.
 * @param onNavigateToStrength Callback invoked when no template exists and `"Start"` opens Strength Hub.
 * @param activeWorkoutTitle Optional title of an in-progress strength session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume"` is tapped for an active lift.
 */
@Composable
private fun TodaySecondaryLiftRow(
    nextRecommendedTemplate: WorkoutTemplate?,
    nextLiftStatus: TemplateContinuityStatus?,
    onStartNextLift: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
    activeWorkoutTitle: String?,
    onResumeActiveWorkout: () -> Unit,
) {
    val isInProgress = activeWorkoutTitle != null
    val titleText = when {
        activeWorkoutTitle != null -> activeWorkoutTitle
        nextRecommendedTemplate != null -> nextRecommendedTemplate.title
        else -> "Strength & Circuits"
    }
    val subtitleText = when {
        activeWorkoutTitle != null -> "Workout in progress"
        nextLiftStatus?.lastWorkoutRecapLine?.isNotBlank() == true -> nextLiftStatus.lastWorkoutRecapLine
        nextLiftStatus?.lastSummaryLine?.isNotBlank() == true -> nextLiftStatus.lastSummaryLine
        nextRecommendedTemplate != null -> nextRecommendedTemplate.focusBadge
        else -> "Build or restore a lifting routine"
    }
    val badgeText = when {
        isInProgress -> "In Progress"
        else -> nextLiftStatus?.badgeLabel ?: nextRecommendedTemplate?.focusBadge
    }

    FitHairlineCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_next_lift_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CompactCardPadding, vertical = QuietRowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Column(
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                verticalArrangement = Arrangement.spacedBy(TextPairSpacing),
            ) {
                SecondaryRowEyebrow(
                    eyebrow = "Next Lift",
                    badgeText = badgeText,
                    layoffTier = nextLiftStatus?.layoffTier,
                    isInProgress = isInProgress,
                )
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitleText.isNullOrBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = SINGLE_LINE_LIMIT,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("today_next_lift_focus_line"),
                    )
                }
            }
            SecondaryTonalStartButton(
                label = if (isInProgress) "Resume" else "Start",
                testTag = when {
                    isInProgress -> "today_resume_workout_button"
                    nextRecommendedTemplate != null -> "today_start_next_lift_button"
                    else -> "today_open_strength_hub_button"
                },
                onClick = {
                    when {
                        isInProgress -> onResumeActiveWorkout()
                        nextRecommendedTemplate != null -> onStartNextLift(nextRecommendedTemplate.templateId)
                        else -> onNavigateToStrength()
                    }
                },
            )
        }
    }
}

/**
 * Demoted sleek hairline row surfacing the upcoming Run cap when `Lift Today` is active, pairing
 * the reconciled BPM cap and focus summary with a trailing tonal `Start` button launching NRC.
 *
 * @param briefing Reconciled [PreRunBriefing] supplying cap BPM and focus copy.
 * @param hasFatigueWarning `true` when an active lower-body fatigue guardrail exists.
 * @param zone2CeilingBpm Configured Zone 2 ceiling BPM.
 * @param onLaunchNrc Callback invoked when tonal `"Start"` is tapped.
 */
@Composable
private fun TodaySecondaryRunRow(
    briefing: PreRunBriefing,
    hasFatigueWarning: Boolean,
    zone2CeilingBpm: Int,
    onLaunchNrc: () -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    val capColor = when {
        briefing.isPeakSoreness -> semantic.alertAccent
        hasFatigueWarning || briefing.wholeRunCapBpm < zone2CeilingBpm -> semantic.cautionAccent
        else -> semantic.zoneAccent
    }
    val summaryText = briefing.summaryLine.ifBlank { briefing.capReasonLine }

    FitHairlineCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_before_you_run_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CompactCardPadding, vertical = QuietRowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Column(
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                verticalArrangement = Arrangement.spacedBy(TextPairSpacing),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
                ) {
                    Text(
                        text = "Before You Run",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = SINGLE_LINE_LIMIT,
                    )
                    Text(
                        text = "· Cap ≤ ${briefing.wholeRunCapBpm} BPM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = capColor,
                        maxLines = SINGLE_LINE_LIMIT,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("today_run_coach_focus_line"),
                )
            }
            SecondaryTonalStartButton(
                label = "Start",
                testTag = "today_open_nrc_button",
                onClick = onLaunchNrc,
            )
        }
    }
}

/**
 * Compact eyebrow row used inside [TodaySecondaryLiftRow] pairing `"Next Lift"` with a quiet
 * semantic status badge.
 *
 * @param eyebrow Primary modality label (`"Next Lift"`).
 * @param badgeText Optional continuity or progress badge text.
 * @param layoffTier Optional [LayoffTier] selecting caution vs. zone badge tinting.
 * @param isInProgress `true` when an active strength workout is running.
 */
@Composable
private fun SecondaryRowEyebrow(
    eyebrow: String,
    badgeText: String?,
    layoffTier: LayoffTier?,
    isInProgress: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    val isCaution = isInProgress ||
        layoffTier == LayoffTier.RE_ENTRY_11_20D ||
        layoffTier == LayoffTier.RAMP_BACK_21D_PLUS
    val badgeColor = if (isCaution) semantic.cautionAccent else semantic.zoneAccent

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
    ) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = SINGLE_LINE_LIMIT,
        )
        if (!badgeText.isNullOrBlank()) {
            Text(
                text = "· $badgeText",
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact `48.dp`-height tonal button rendered on the trailing edge of secondary hairline rows.
 *
 * @param label Short single-line button text (`"Start"` or `"Resume"`).
 * @param testTag Deterministic Compose UI test tag.
 * @param onClick Callback invoked when tapped.
 */
@Composable
private fun SecondaryTonalStartButton(
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(
            horizontal = ActionButtonHorizontalPadding,
            vertical = ActionButtonVerticalPadding,
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Header row inside [TodayBeforeYouRunCard] showing `"Before You Run"`, provenance badge, and
 * an optional overflow menu allowing the athlete to dismiss a run-backed cue.
 *
 * @param sourceBadge Provenance string (`"Coach cue ✨"`, `"Auto cue · ..."`, or `"Zone 2 target"`).
 * @param sourceSessionId Health Connect session ID backing the cue, or `null` when default.
 * @param isCoachUpgraded `true` when produced or refined by the Cloud Gemini Coach.
 * @param onDismissRunCue Callback invoked when `"Dismiss cue"` is selected.
 */
@Composable
private fun BeforeYouRunHeaderRow(
    sourceBadge: String,
    sourceSessionId: String?,
    isCoachUpgraded: Boolean,
    onDismissRunCue: (String) -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    val badgeContainer = if (isCoachUpgraded) semantic.coachContainer else semantic.zoneContainer
    val badgeContent = if (isCoachUpgraded) semantic.onCoachContainer else semantic.onZoneContainer
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Before You Run",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        Spacer(modifier = Modifier.width(ChipSpacing))
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = badgeContainer,
            contentColor = badgeContent,
        ) {
            Text(
                text = sourceBadge,
                style = MaterialTheme.typography.labelSmall,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    horizontal = TagPillHorizontalPadding,
                    vertical = TagPillVerticalPadding,
                ),
            )
        }
        if (sourceSessionId != null) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                        .testTag("today_run_cue_menu_button"),
                ) {
                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Cue options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "Dismiss cue") },
                        onClick = {
                            menuExpanded = false
                            onDismissRunCue(sourceSessionId)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Single authoritative whole-run HR cap callout colored Coral (peak DOMS), Amber (buffered cap or
 * fatigue guardrail), or Emerald (standard Zone 2 ceiling), paired with a distinct leading glyph.
 *
 * @param briefing Reconciled [PreRunBriefing] supplying [PreRunBriefing.wholeRunCapBpm] and reason.
 * @param hasFatigueWarning `true` when lower-body fatigue warning is active (`today_fatigue_guardrail_card`).
 * @param zone2CeilingBpm Configured Zone 2 ceiling BPM from settings.
 */
@Composable
private fun WholeRunCapCalloutBox(
    briefing: PreRunBriefing,
    hasFatigueWarning: Boolean,
    zone2CeilingBpm: Int,
) {
    val (containerColor, contentColor) = resolveCapBoxColors(
        isPeakSoreness = briefing.isPeakSoreness,
        hasFatigueWarning = hasFatigueWarning,
        wholeRunCapBpm = briefing.wholeRunCapBpm,
        zone2CeilingBpm = zone2CeilingBpm,
    )
    val capGlyph = resolveCapBoxGlyph(
        isPeakSoreness = briefing.isPeakSoreness,
        hasFatigueWarning = hasFatigueWarning,
        wholeRunCapBpm = briefing.wholeRunCapBpm,
        zone2CeilingBpm = zone2CeilingBpm,
    )
    val boxTag = if (hasFatigueWarning) "today_fatigue_guardrail_card" else "today_run_cap_box"
    Surface(
        shape = RoundedCornerShape(CapBoxCornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(boxTag),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = CapBoxHorizontalPadding, vertical = CapBoxVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(TextPairSpacing),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
            ) {
                Text(
                    text = capGlyph,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Cap ≤ ${briefing.wholeRunCapBpm} BPM",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "Why: ${briefing.capReasonLine}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = SINGLE_LINE_LIMIT,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Selects the leading semantic status glyph (`"⬣"`, `"▲"`, or `"✓"`) for [WholeRunCapCalloutBox].
 *
 * @param isPeakSoreness `true` when soreness falls in the peak `24–48h` DOMS window.
 * @param hasFatigueWarning `true` when an active lower-body fatigue guardrail exists.
 * @param wholeRunCapBpm Reconciled BPM cap.
 * @param zone2CeilingBpm Baseline configured Zone 2 ceiling BPM.
 */
private fun resolveCapBoxGlyph(
    isPeakSoreness: Boolean,
    hasFatigueWarning: Boolean,
    wholeRunCapBpm: Int,
    zone2CeilingBpm: Int,
): String = when {
    isPeakSoreness -> "⬣"
    hasFatigueWarning || wholeRunCapBpm < zone2CeilingBpm -> "▲"
    else -> "✓"
}

/**
 * Selects semantic container/foreground colors for [WholeRunCapCalloutBox].
 *
 * @param isPeakSoreness `true` when soreness falls in the peak `24–48h` DOMS window.
 * @param hasFatigueWarning `true` when an active lower-body fatigue guardrail exists.
 * @param wholeRunCapBpm Reconciled BPM cap.
 * @param zone2CeilingBpm Baseline configured Zone 2 ceiling BPM.
 */
@Composable
private fun resolveCapBoxColors(
    isPeakSoreness: Boolean,
    hasFatigueWarning: Boolean,
    wholeRunCapBpm: Int,
    zone2CeilingBpm: Int,
): Pair<Color, Color> {
    val semantic = FitThemeTokens.semanticColors
    return when {
        isPeakSoreness -> semantic.alertContainer to semantic.onAlertContainer
        hasFatigueWarning || wholeRunCapBpm < zone2CeilingBpm ->
            semantic.cautionContainer to semantic.onCautionContainer
        else -> semantic.zoneContainer to semantic.onZoneContainer
    }
}

/**
 * Compact wrap-friendly focus chip strip showing Km 1–2 opening pace (Cobalt), continuous running
 * durability goal (Emerald), and optional 7-day cross-modal body note (Amber).
 *
 * @param briefing Reconciled [PreRunBriefing] supplying chips and optional body note label.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunFocusChipStrip(briefing: PreRunBriefing) {
    val semantic = FitThemeTokens.semanticColors
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_run_focus_strip"),
        horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
        verticalArrangement = Arrangement.spacedBy(ChipSpacing),
    ) {
        FocusStripPill(
            text = briefing.openingPaceChip,
            containerColor = semantic.coachContainer,
            contentColor = semantic.onCoachContainer,
        )
        FocusStripPill(
            text = briefing.durabilityGoalChip,
            containerColor = semantic.zoneContainer,
            contentColor = semantic.onZoneContainer,
        )
        briefing.bodyNoteLabel?.takeIf { it.isNotBlank() }?.let { note ->
            FocusStripPill(
                text = note,
                containerColor = semantic.cautionContainer,
                contentColor = semantic.onCautionContainer,
            )
        }
    }
}

/**
 * Compact pill chip used inside [RunFocusChipStrip].
 *
 * @param text Short guidance text rendered inside the chip.
 * @param containerColor Semantic container background [Color].
 * @param contentColor Semantic foreground ink [Color].
 */
@Composable
private fun FocusStripPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        )
    }
}

/**
 * Hero 1-tap Strength hairline launch card rendered when `Lift Today` is selected, displaying
 * active workout resume state (when in progress), continuity badge, queued routine title, optional
 * 1-line summary, primary Cobalt layoff-aware start button, and `"✨ Customize"` action.
 *
 * @param nextRecommendedTemplate Next [WorkoutTemplate] in rotation, or `null` if unavailable.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] supplying layoff tier and summary.
 * @param onStartNextLift Callback invoked with `templateId` when the primary CTA is tapped.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` is tapped.
 * @param activeWorkoutTitle Optional title of an active in-progress workout session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume Workout"` is tapped.
 */
@Composable
private fun TodayNextLiftCard(
    nextRecommendedTemplate: WorkoutTemplate?,
    nextLiftStatus: TemplateContinuityStatus?,
    onStartNextLift: (String) -> Unit,
    onCustomizeNextLift: (String) -> Unit,
    onNavigateToStrength: () -> Unit,
    activeWorkoutTitle: String? = null,
    onResumeActiveWorkout: () -> Unit = {},
) {
    val isInProgress = activeWorkoutTitle != null
    val isNewRoutine = nextLiftStatus == null || nextLiftStatus.daysSinceSameTemplate == null
    val headerBadge = if (isInProgress) {
        "Workout in Progress"
    } else {
        nextLiftStatus?.badgeLabel ?: nextRecommendedTemplate?.focusBadge
    }
    FitHairlineCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_next_lift_card"),
    ) {
        Column(
            modifier = Modifier.padding(CompactCardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            NextLiftHeaderRow(
                badgeLabel = headerBadge,
                layoffTier = nextLiftStatus?.layoffTier,
                isInProgress = isInProgress,
                isNewRoutine = isNewRoutine,
            )
            when {
                activeWorkoutTitle != null -> ActiveWorkoutResumeBody(
                    activeWorkoutTitle = activeWorkoutTitle,
                    onResumeActiveWorkout = onResumeActiveWorkout,
                )
                nextRecommendedTemplate != null -> NextLiftTemplateBody(
                    template = nextRecommendedTemplate,
                    lastWorkoutRecapLine = nextLiftStatus?.lastWorkoutRecapLine,
                    coachFocusHeadline = nextLiftStatus?.coachFocusHeadline,
                    lastSummaryLine = nextLiftStatus?.lastSummaryLine,
                    layoffTier = nextLiftStatus?.layoffTier,
                    onStartNextLift = onStartNextLift,
                    onCustomizeNextLift = onCustomizeNextLift,
                )
                else -> {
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
}

/**
 * Resume-workout body rendered inside [TodayNextLiftCard] when a strength session is active.
 *
 * @param activeWorkoutTitle Display title of the active in-progress workout session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume Workout"` is tapped.
 */
@Composable
private fun ActiveWorkoutResumeBody(
    activeWorkoutTitle: String,
    onResumeActiveWorkout: () -> Unit,
) {
    Text(
        text = activeWorkoutTitle,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = SINGLE_LINE_LIMIT,
        overflow = TextOverflow.Ellipsis,
    )
    Button(
        onClick = onResumeActiveWorkout,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("today_resume_workout_button"),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_dumbbell_24),
            contentDescription = null,
        )
        Spacer(modifier = Modifier.width(InlineSpacing))
        Text(text = "Resume Workout")
    }
}

/**
 * Inner body of [TodayNextLiftCard] when a recommended [WorkoutTemplate] is available.
 *
 * @param template Recommended [WorkoutTemplate] queued for today.
 * @param lastWorkoutRecapLine Optional 1-line recap of the previous session of [template].
 * @param coachFocusHeadline Optional persisted Coach focus headline for [template].
 * @param lastSummaryLine Optional 1-line summary of the previous session or Coach hint.
 * @param layoffTier Optional [LayoffTier] adapting the primary CTA label.
 * @param onStartNextLift Callback invoked with `templateId` when the primary CTA is tapped.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 */
@Composable
private fun NextLiftTemplateBody(
    template: WorkoutTemplate,
    lastWorkoutRecapLine: String?,
    coachFocusHeadline: String?,
    lastSummaryLine: String?,
    layoffTier: LayoffTier?,
    onStartNextLift: (String) -> Unit,
    onCustomizeNextLift: (String) -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    Text(
        text = template.title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = SINGLE_LINE_LIMIT,
        overflow = TextOverflow.Ellipsis,
    )
    if (!lastWorkoutRecapLine.isNullOrBlank() && lastWorkoutRecapLine != lastSummaryLine) {
        Text(
            text = lastWorkoutRecapLine,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("today_next_lift_recap_line"),
        )
    }
    val focusLine = when {
        !coachFocusHeadline.isNullOrBlank() && !lastSummaryLine.isNullOrBlank() ->
            "Coach: $coachFocusHeadline · $lastSummaryLine"
        !coachFocusHeadline.isNullOrBlank() -> "Coach: $coachFocusHeadline"
        !lastSummaryLine.isNullOrBlank() -> lastSummaryLine
        else -> null
    }
    if (!focusLine.isNullOrBlank()) {
        Text(
            text = focusLine,
            style = MaterialTheme.typography.bodySmall,
            color = if (!coachFocusHeadline.isNullOrBlank()) {
                semantic.coachAccent
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("today_next_lift_focus_line"),
        )
    }
    NextLiftActionRow(
        templateId = template.templateId,
        layoffTier = layoffTier,
        onStartNextLift = onStartNextLift,
        onCustomizeNextLift = onCustomizeNextLift,
    )
}

/**
 * Responsive action bar pairing the primary Next Lift start CTA with `"✨ Customize"`.
 *
 * Keeps both buttons side-by-side at default font scales and stacks them vertically when
 * `LocalDensity.current.fontScale > LARGE_FONT_SCALE_THRESHOLD` so CTA labels never clip.
 *
 * @param templateId Identifier of the recommended [WorkoutTemplate].
 * @param layoffTier Optional [LayoffTier] adapting the primary CTA label.
 * @param onStartNextLift Callback invoked with [templateId] when the primary CTA is tapped.
 * @param onCustomizeNextLift Callback invoked with [templateId] when `"✨ Customize"` is tapped.
 */
@Composable
private fun NextLiftActionRow(
    templateId: String,
    layoffTier: LayoffTier?,
    onStartNextLift: (String) -> Unit,
    onCustomizeNextLift: (String) -> Unit,
) {
    val shouldStack = LocalDensity.current.fontScale > LARGE_FONT_SCALE_THRESHOLD
    val maxLabelLines = if (shouldStack) FOCUS_LINE_MAX_LINES else SINGLE_LINE_LIMIT
    val buttonContentPadding = PaddingValues(
        horizontal = ActionButtonHorizontalPadding,
        vertical = ActionButtonVerticalPadding,
    )
    if (shouldStack) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            StartNextLiftButton(
                label = resolveNextLiftButtonLabel(layoffTier),
                maxLabelLines = maxLabelLines,
                contentPadding = buttonContentPadding,
                onClick = { onStartNextLift(templateId) },
                modifier = Modifier.fillMaxWidth(),
            )
            CustomizeNextLiftButton(
                maxLabelLines = maxLabelLines,
                contentPadding = buttonContentPadding,
                onClick = { onCustomizeNextLift(templateId) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StartNextLiftButton(
                label = resolveNextLiftButtonLabel(layoffTier),
                maxLabelLines = maxLabelLines,
                contentPadding = buttonContentPadding,
                onClick = { onStartNextLift(templateId) },
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
            )
            CustomizeNextLiftButton(
                maxLabelLines = maxLabelLines,
                contentPadding = buttonContentPadding,
                onClick = { onCustomizeNextLift(templateId) },
            )
        }
    }
}

/**
 * Primary filled CTA button launching the recommended strength routine from Today.
 *
 * @param label Resolved action text (`"Start Next Lift"`, `"Start Re-Entry"`, or `"Start Ramp-Back"`).
 * @param maxLabelLines Maximum text lines permitted before ellipsizing.
 * @param contentPadding Padding applied inside the button surface.
 * @param onClick Callback invoked when tapped.
 * @param modifier Layout [Modifier] controlling width or row weight.
 */
@Composable
private fun StartNextLiftButton(
    label: String,
    maxLabelLines: Int,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        contentPadding = contentPadding,
        modifier = modifier
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("today_start_next_lift_button"),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_dumbbell_24),
            contentDescription = null,
        )
        Spacer(modifier = Modifier.width(NextLiftIconSpacing))
        Text(
            text = label,
            maxLines = maxLabelLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Secondary outlined CTA button opening the Workout Tailor sheet for the queued template.
 *
 * @param maxLabelLines Maximum text lines permitted before ellipsizing.
 * @param contentPadding Padding applied inside the button surface.
 * @param onClick Callback invoked when tapped.
 * @param modifier Layout [Modifier] controlling width at large font scales.
 */
@Composable
private fun CustomizeNextLiftButton(
    maxLabelLines: Int,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = contentPadding,
        modifier = modifier
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("today_customize_next_lift_button"),
    ) {
        Text(
            text = "✨ Customize",
            maxLines = maxLabelLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Maps [layoffTier] to the athlete-facing Next Lift primary action label.
 *
 * @param layoffTier Evaluated [LayoffTier], or `null` when unavailable.
 */
private fun resolveNextLiftButtonLabel(layoffTier: LayoffTier?): String = when (layoffTier) {
    LayoffTier.RE_ENTRY_11_20D -> "Start Re-Entry"
    LayoffTier.RAMP_BACK_21D_PLUS -> "Start Ramp-Back"
    LayoffTier.NORMAL_1_10D, null -> "Start Next Lift"
}

/**
 * Formats a concise 1-line recap of [run] for the top of [TodayBeforeYouRunCard].
 *
 * @param run Most recent synced [AnalyzedRun].
 */
private fun formatLastRunRecapLine(run: AnalyzedRun): String {
    val distanceText = RunFormatters.formatDistanceKm(run.distanceMeters)
    val durationText = RunFormatters.formatDuration(run.durationSeconds)
    val bpmText = run.avgHeartRateBpm?.let { "$it BPM" } ?: "-- BPM"
    return "Last run: $distanceText · $durationText · $bpmText · ${run.zoneBreakdown.inZone2Percent}% Z2"
}

/**
 * Header row inside [TodayNextLiftCard] showing `"Next Lift"` and semantic continuity or progress badge.
 *
 * @param badgeLabel Continuity status, in-progress label, or routine focus pill label.
 * @param layoffTier Evaluated [LayoffTier] choosing Amber vs. Emerald pill coloring.
 * @param isInProgress `true` when an active strength workout can be resumed.
 * @param isNewRoutine `true` when the template has no prior completed session (`"New routine"` neutral pill).
 */
@Composable
private fun NextLiftHeaderRow(
    badgeLabel: String?,
    layoffTier: LayoffTier?,
    isInProgress: Boolean,
    isNewRoutine: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    val isCautionTier = layoffTier == LayoffTier.RE_ENTRY_11_20D || layoffTier == LayoffTier.RAMP_BACK_21D_PLUS
    val (pillContainer, pillContent) = when {
        isInProgress -> semantic.cautionContainer to semantic.onCautionContainer
        isCautionTier -> semantic.cautionContainer to semantic.onCautionContainer
        isNewRoutine -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> semantic.zoneContainer to semantic.onZoneContainer
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "Next Lift",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = SINGLE_LINE_LIMIT,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        if (!badgeLabel.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(PillCornerRadius),
                color = pillContainer,
                contentColor = pillContent,
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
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
 * Quiet clickable hairline row surfacing the athlete's latest synced Fitbit run directly on Today.
 *
 * @param run Most recent [AnalyzedRun] to display.
 * @param onClick Callback invoked when the row is tapped to open Run Detail.
 */
@Composable
private fun LatestSyncedRunCard(
    run: AnalyzedRun,
    onClick: () -> Unit,
) {
    val semantic = FitThemeTokens.semanticColors
    val (pillContainer, pillContent) = when (run.runTag) {
        RunTag.NRC_SPEED -> semantic.cautionContainer to semantic.onCautionContainer
        RunTag.EASY_Z2, RunTag.RECOVERY, RunTag.NRC_LONG -> semantic.zoneContainer to semantic.onZoneContainer
    }
    FitHairlineCard(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("today_latest_run_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CompactCardPadding, vertical = QuietRowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Column(
                modifier = Modifier.weight(TITLE_FILL_WEIGHT),
                verticalArrangement = Arrangement.spacedBy(TextPairSpacing),
            ) {
                Text(
                    text = "Latest Run · ${run.displayTitle}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatLatestRunMetrics(run),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = SINGLE_LINE_LIMIT,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(PillCornerRadius),
                color = pillContainer,
                contentColor = pillContent,
            ) {
                Text(
                    text = run.runTag.displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = SINGLE_LINE_LIMIT,
                    modifier = Modifier.padding(
                        horizontal = TagPillHorizontalPadding,
                        vertical = TagPillVerticalPadding,
                    ),
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Resolves [providedBriefing] when supplied, or builds a deterministic fallback [PreRunBriefing]
 * via [NextRunFocusEngine].
 *
 * @param providedBriefing Optional pre-resolved [PreRunBriefing] from the navigation shell.
 * @param latestRun Latest synced [AnalyzedRun], if any.
 * @param fatigueWarning Active post-lift [LowerBodyFatigueWarning], if any.
 * @param settings Current [UserSettings] supplying Zone 2 BPM bounds and stage.
 */
private fun resolveEffectivePreRunBriefing(
    providedBriefing: PreRunBriefing?,
    latestRun: AnalyzedRun?,
    fatigueWarning: LowerBodyFatigueWarning?,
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
        fatigueWarning = fatigueWarning,
        bodyNote = null,
        zone2FloorBpm = settings.zone2FloorBpm,
        zone2CeilingBpm = settings.zone2CeilingBpm,
    )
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
                onOpenFeedback = {},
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
                onOpenFeedback = {},
            )
        }
    }
}
