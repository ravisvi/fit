package com.ravi.fit.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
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
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

/** Horizontal screen margin for the compact Today hub. */
private val ScreenHorizontalPadding = 16.dp

/** Vertical screen margin keeping Today hero cards inside the `411×891dp` fold. */
private val ScreenVerticalPadding = 10.dp

/** Vertical gap between top-level cards on Today. */
private val SectionSpacing = 10.dp

/** Compact internal padding (`12.dp`) inside Today summary and launch cards. */
private val CompactCardPadding = 12.dp

/** Vertical spacing between elements inside a Today card. */
private val CardItemSpacing = 8.dp

/** Horizontal spacing inside the Weekly Adherence Ring + metrics row. */
private val AdherenceRowSpacing = 12.dp

/** Compact vertical gap between paired labels and subtitles. */
private val TextPairSpacing = 2.dp

/** Horizontal spacing between inline pill icons, chips, and action buttons. */
private val InlineSpacing = 8.dp

/** Compact horizontal/vertical gap between focus strip chips. */
private val ChipSpacing = 6.dp

/** Corner radius for pills, cap boxes, and focus chips. */
private val PillCornerRadius = 18.dp

/** Corner radius for the single whole-run BPM cap callout box. */
private val CapBoxCornerRadius = 10.dp

/** Horizontal padding inside the Active Zone 2 summary pill. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside the Active Zone 2 summary pill. */
private val PillVerticalPadding = 4.dp

/** Compact horizontal padding inside status, cap, and focus chips. */
private val TagPillHorizontalPadding = 8.dp

/** Compact vertical padding inside status, cap, and focus chips. */
private val TagPillVerticalPadding = 3.dp

/** Internal padding inside the whole-run cap callout box. */
private val CapBoxHorizontalPadding = 10.dp

/** Vertical padding inside the whole-run cap callout box. */
private val CapBoxVerticalPadding = 6.dp

/** Diameter (`44.dp`) of the compact circular Weekly Hybrid Adherence Ring. */
private val AdherenceRingSize = 44.dp

/** Stroke thickness of the circular Weekly Hybrid Adherence Ring. */
private val AdherenceRingStrokeWidth = 5.dp

/** Icon size inside the inline `"Wrapped"` share pill on [WeeklyHybridTargetCard]. */
private val WrappedShareIconSize = 12.dp

/** Gap between the share icon and `"Wrapped"` text inside [WeeklyWrappedPill]. */
private val WrappedPillSpacing = 4.dp

/** Minimum accessible touch target height (`48.dp`) for primary CTA buttons. */
private val TouchTargetMinHeight = 48.dp

/** Compact horizontal padding (`16.dp`) inside Next Lift action buttons. */
private val NextLiftButtonHorizontalPadding = 16.dp

/** Compact vertical padding (`10.dp`) inside Next Lift action buttons preserving `48.dp` height. */
private val NextLiftButtonVerticalPadding = 10.dp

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
 * Compact above-the-fold Today Hybrid Command Center displaying a single-row header with active
 * Zone 2 BPM pill and hero swap toggle, compact Weekly Adherence Ring + streak, unified `"Before You Run"`
 * pre-run briefing + whole-run cap + Nike Run Club CTA, compact `"Next Lift"` continuity card with
 * `"✨ Customize"`, and latest synced run summary card inside a pull-to-refresh container.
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
 * @param onStartNextLift Callback invoked with `templateId` when the primary Next Lift CTA is tapped.
 * @param isSyncingRuns Whether Health Connect run ingestion is currently refreshing.
 * @param onSyncRuns Callback invoked when the user pulls to refresh Today.
 * @param preRunBriefing Optional reconciled [PreRunBriefing] uniting auto cues, Coach upgrades, fatigue, and body notes.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] supplying layoff tier badge and last-session summary.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param activeWorkoutTitle Optional title of an in-progress strength session to resume directly from Today.
 * @param onResumeActiveWorkout Callback invoked when `"Resume Workout"` is tapped while a session is active.
 * @param analyzedRuns Deduplicated Health Connect runs powering the Weekly Wrapped snapshot sheet.
 * @param completedStrengthSessions Completed Room strength sessions powering the Weekly Wrapped snapshot sheet.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 * @param onShareWeeklySnapshot Optional callback override for Weekly Wrapped share payloads.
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
 * Scrollable vertical stack of compact Today command-center cards fitting above the `891dp` fold.
 *
 * @param settings Current [UserSettings] snapshot.
 * @param effectiveSummary Resolved [HybridTodaySummary] powering adherence, streak, and fatigue cap.
 * @param effectiveBriefing Reconciled [PreRunBriefing] powering `"Before You Run"`.
 * @param latestRun Most recent synced [AnalyzedRun], or `null` if none.
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate] for 1-tap launch, or `null`.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] for the queued template.
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is tapped.
 * @param onStartNextLift Callback invoked with `templateId` when the primary Next Lift CTA is tapped.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is tapped.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` is tapped.
 * @param onOpenRunDetail Callback invoked with `sessionId` when [latestRun] is tapped.
 * @param activeWorkoutTitle Optional title of an active in-progress strength session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume Workout"` is tapped.
 * @param onOpenWeeklySnapshot Callback opening [WeeklySnapshotSheet] from the adherence card.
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
) {
    var liftHeroFirst by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ScreenHorizontalPadding, vertical = ScreenVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        TodayHeaderSection(
            settings = settings,
            onSwapHeroOrder = { liftHeroFirst = !liftHeroFirst },
        )
        WeeklyHybridTargetCard(
            settings = settings,
            summary = effectiveSummary,
            onOpenWeeklySnapshot = onOpenWeeklySnapshot,
        )
        TodayHeroPairSection(
            liftHeroFirst = liftHeroFirst,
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
 * Renders the Run and Lift hero cards in either Run-first (default) or Lift-first order.
 *
 * @param liftHeroFirst When `true`, renders [TodayNextLiftCard] above [TodayBeforeYouRunCard].
 * @param settings Current [UserSettings] supplying Zone 2 ceiling BPM.
 * @param effectiveSummary Resolved [HybridTodaySummary] carrying any active fatigue guardrail.
 * @param effectiveBriefing Reconciled [PreRunBriefing] rendered inside `"Before You Run"`.
 * @param latestRun Optional most recent synced [AnalyzedRun] for a concise 1-line last-run recap.
 * @param nextRecommendedTemplate Next queued [WorkoutTemplate], or `null`.
 * @param nextLiftStatus Optional [TemplateContinuityStatus] for [nextRecommendedTemplate].
 * @param onLaunchNrc Callback invoked when `"Open Nike Run Club"` is pressed.
 * @param onStartNextLift Callback invoked with `templateId` when `"Start ..."` is pressed.
 * @param onCustomizeNextLift Callback invoked with `templateId` when `"✨ Customize"` is pressed.
 * @param onDismissRunCue Callback invoked with `sourceSessionId` when `"Dismiss cue"` is chosen.
 * @param onNavigateToStrength Callback invoked when `"Open Strength Hub"` is pressed.
 * @param activeWorkoutTitle Optional title of an active in-progress strength session.
 * @param onResumeActiveWorkout Callback invoked when `"Resume Workout"` is pressed.
 */
@Composable
private fun TodayHeroPairSection(
    liftHeroFirst: Boolean,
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
    val renderRunCard: @Composable () -> Unit = {
        TodayBeforeYouRunCard(
            briefing = effectiveBriefing,
            latestRun = latestRun,
            hasFatigueWarning = effectiveSummary.fatigueWarning != null,
            zone2CeilingBpm = settings.zone2CeilingBpm,
            onLaunchNrc = onLaunchNrc,
            onDismissRunCue = onDismissRunCue,
        )
    }
    val renderLiftCard: @Composable () -> Unit = {
        TodayNextLiftCard(
            nextRecommendedTemplate = nextRecommendedTemplate,
            nextLiftStatus = nextLiftStatus,
            onStartNextLift = onStartNextLift,
            onCustomizeNextLift = onCustomizeNextLift,
            onNavigateToStrength = onNavigateToStrength,
            activeWorkoutTitle = activeWorkoutTitle,
            onResumeActiveWorkout = onResumeActiveWorkout,
        )
    }
    if (liftHeroFirst) {
        renderLiftCard()
        renderRunCard()
    } else {
        renderRunCard()
        renderLiftCard()
    }
}

/**
 * Single-row Today header pairing `"Today"`, Emerald Active Zone 2 pill, and compact `"Swap ⇅"` toggle.
 *
 * @param settings Current [UserSettings] used to render the active BPM window.
 * @param onSwapHeroOrder Callback toggling Run-first vs. Lift-first hero card order.
 */
@Composable
private fun TodayHeaderSection(
    settings: UserSettings,
    onSwapHeroOrder: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = "Today",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        ActiveZoneBandPill(
            floorBpm = settings.zone2FloorBpm,
            ceilingBpm = settings.zone2CeilingBpm,
            modifier = Modifier.weight(TITLE_FILL_WEIGHT),
        )
        TextButton(
            onClick = onSwapHeroOrder,
            contentPadding = PaddingValues(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
            modifier = Modifier.testTag("today_swap_hero_button"),
        ) {
            Text(text = "Swap ⇅", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Compact Emerald pill highlighting the athlete's active Zone 2 BPM window.
 *
 * @param floorBpm Lower Zone 2 heart-rate bound in beats per minute.
 * @param ceilingBpm Upper Zone 2 heart-rate bound in beats per minute.
 * @param modifier Optional [Modifier] controlling horizontal weight inside the header row.
 */
@Composable
private fun ActiveZoneBandPill(
    floorBpm: Int,
    ceilingBpm: Int,
    modifier: Modifier = Modifier,
) {
    val semantic = FitThemeTokens.semanticColors
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = semantic.zoneContainer,
            contentColor = semantic.onZoneContainer,
        ) {
            Text(
                text = "Zone 2: $floorBpm–$ceilingBpm BPM",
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
 * Compact weekly adherence card displaying a `44.dp` Emerald `Canvas` ring, exact
 * `M / N Workouts This Week` title, Fitbit + Strength breakdown, Emerald streak badge, and an
 * inline `"Wrapped"` indicator opening the shareable trainer snapshot cards.
 *
 * @param settings Current [UserSettings] supplying [UserSettings.weeklyGoalSessions].
 * @param summary Unified [HybridTodaySummary] supplying adherence, breakdown, and streak state.
 * @param onOpenWeeklySnapshot Callback invoked when tapping the card to open [WeeklySnapshotSheet].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyHybridTargetCard(
    settings: UserSettings,
    summary: HybridTodaySummary,
    onOpenWeeklySnapshot: () -> Unit,
) {
    val safeCompleted = summary.completedWorkoutsThisWeek.coerceAtLeast(DEFAULT_COMPLETED_WORKOUTS)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_share_weekly_snapshot_card")
            .semantics {
                onClick(label = "Share Weekly Trainer Snapshot") {
                    onOpenWeeklySnapshot()
                    true
                }
            }
            .pointerInput(onOpenWeeklySnapshot) {
                detectTapGestures { onOpenWeeklySnapshot() }
            },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CompactCardPadding),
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
                    style = MaterialTheme.typography.titleMedium,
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
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = TextPairSpacing),
                    horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
                    verticalArrangement = Arrangement.spacedBy(ChipSpacing),
                ) {
                    WeeklyStreakBadge(
                        consecutiveGoalWeeks = summary.consecutiveGoalWeeks,
                        gateTargetWeeks = summary.gateTargetWeeks,
                    )
                    WeeklyWrappedPill()
                }
            }
        }
    }
}

/**
 * Compact non-clickable Cobalt `"Wrapped"` pill paired beside [WeeklyStreakBadge] inside
 * [WeeklyHybridTargetCard] to signal tap-to-share trainer cards without adding vertical height.
 */
@Composable
private fun WeeklyWrappedPill() {
    val semantic = FitThemeTokens.semanticColors
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = semantic.coachContainer,
        contentColor = semantic.onCoachContainer,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WrappedPillSpacing),
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(WrappedShareIconSize),
            )
            Text(
                text = "Wrapped",
                style = MaterialTheme.typography.labelSmall,
                maxLines = SINGLE_LINE_LIMIT,
            )
        }
    }
}

/**
 * Crisp `44.dp` Material 3 `Canvas` circular progress ring displaying weekly adherence percentage inside.
 *
 * @param progress Clamped `0f..1f` adherence fraction.
 * @param percent Whole-number adherence percentage rendered in the center of the ring.
 */
@Composable
private fun WeeklyAdherenceRing(
    progress: Float,
    percent: Int,
) {
    val activeColor = FitThemeTokens.semanticColors.zoneAccent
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
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Compact multi-week consistency streak badge rendered inside [WeeklyHybridTargetCard], styled neutral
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
            modifier = Modifier.padding(
                horizontal = TagPillHorizontalPadding,
                vertical = TagPillVerticalPadding,
            ),
        )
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
 * Unified `"Before You Run"` card merging provenance badge, single reconciled whole-run HR cap
 * callout (`today_fatigue_guardrail_card` when leg fatigue is active), opening pace / durability
 * focus chips, optional body note badge, and 1-tap Cobalt `"Open Nike Run Club"` CTA.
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
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_before_you_run_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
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
                    modifier = Modifier.testTag("today_run_cue_menu_button"),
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
 * Compact 1-tap Strength launch card displaying active workout resume state (when in progress),
 * continuity badge, queued routine title, optional 1-line summary, layoff-aware start button, and
 * `"✨ Customize"` action.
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
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_next_lift_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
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
        horizontal = NextLiftButtonHorizontalPadding,
        vertical = NextLiftButtonVerticalPadding,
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
    val runLabel = if (runCount == SINGLE_LINE_LIMIT) "1 Fitbit run" else "$runCount Fitbit runs"
    val strengthLabel = if (strengthCount == SINGLE_LINE_LIMIT) {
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
            modifier = Modifier.padding(CompactCardPadding),
            verticalArrangement = Arrangement.spacedBy(CardItemSpacing),
        ) {
            LatestRunHeaderRow(runTag = run.runTag)
            Text(
                text = run.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = formatLatestRunMetrics(run),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Top header row inside [LatestSyncedRunCard] pairing `"Latest Synced Run"` with its [RunTag] pill.
 *
 * @param runTag Intensity classification [RunTag] selecting Amber (`NRC_SPEED`) or Emerald badge colors.
 */
@Composable
private fun LatestRunHeaderRow(runTag: RunTag) {
    val semantic = FitThemeTokens.semanticColors
    val (pillContainer, pillContent) = when (runTag) {
        RunTag.NRC_SPEED -> semantic.cautionContainer to semantic.onCautionContainer
        RunTag.EASY_Z2, RunTag.RECOVERY, RunTag.NRC_LONG -> semantic.zoneContainer to semantic.onZoneContainer
    }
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
            color = pillContainer,
            contentColor = pillContent,
        ) {
            Text(
                text = runTag.displayLabel,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(
                    horizontal = TagPillHorizontalPadding,
                    vertical = TagPillVerticalPadding,
                ),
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
