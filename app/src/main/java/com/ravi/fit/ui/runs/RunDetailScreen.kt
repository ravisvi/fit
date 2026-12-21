package com.ravi.fit.ui.runs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Outer padding around the scrollable Run Detail screen. */
private val ScreenPadding = 16.dp

/** Vertical spacing between cards on the Run Detail screen. */
private val SectionSpacing = 16.dp

/** Internal padding inside Run Detail cards. */
private val CardPadding = 16.dp

/** Vertical spacing between elements inside a card. */
private val CardInnerSpacing = 12.dp

/** Compact vertical gap between paired labels and values. */
private val CompactSpacing = 4.dp

/** Horizontal spacing between inline icons, badges, and grid columns. */
private val InlineSpacing = 8.dp

/** Horizontal spacing between columns in the per-kilometer splits table. */
private val SplitColumnSpacing = 4.dp

/** Vertical padding around each per-kilometer split row. */
private val SplitRowVerticalPadding = 4.dp

/** Height of stacked horizontal Zone 2 and Run-vs-Walk bars. */
private val ZoneBarHeight = 14.dp

/** Corner radius applied to stacked horizontal bars and status badges. */
private val PillCornerRadius = 8.dp

/** Horizontal padding inside status pills and tag buttons. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside status pills and tag buttons. */
private val PillVerticalPadding = 8.dp

/** Compact vertical padding inside run-walk durability status pills. */
private val CompactPillVerticalPadding = 4.dp

/** Minimum accessible touch target height for interactive chips and buttons. */
private val TouchTargetMinHeight = 48.dp

/** Initial scroll Y offset for the optional AI Coach card before layout completes. */
private const val INITIAL_COACH_OFFSET_Y = 0

/** Equal flex weight for columns sharing a horizontal row. */
private const val EQUAL_COLUMN_WEIGHT = 1f

/** Relative horizontal weight for the `"Split"` column in [PerKilometerSplitsCard]. */
private const val SPLIT_LABEL_WEIGHT = 1.05f

/** Relative horizontal weight for the `"Pace"` column in [PerKilometerSplitsCard]. */
private const val SPLIT_PACE_WEIGHT = 0.98f

/** Relative horizontal weight for the `"HR / Z2"` column in [PerKilometerSplitsCard]. */
private const val SPLIT_HR_Z2_WEIGHT = 1.32f

/** Relative horizontal weight for the `"Run %"` column in [PerKilometerSplitsCard]. */
private const val SPLIT_RUN_PCT_WEIGHT = 0.65f

/** Running percentage threshold (`95%`) at or above which a split renders as continuous running. */
private const val CONTINUOUS_SPLIT_RUN_PERCENT_THRESHOLD = 95

/** Conversion factor from meters to kilometers for partial split labels. */
private const val METERS_PER_KILOMETER = 1000.0

/** Minimum non-negative distance in kilometers when formatting a partial split label. */
private const val MIN_PARTIAL_SPLIT_KM = 0.0

/** Format pattern rendering trailing partial kilometer distances to two decimals (e.g., `"0.38"`). */
private const val PARTIAL_SPLIT_KM_PATTERN = "%.2f"

/** Number of columns per row in the RunTag classification grid. */
private const val TAG_GRID_COLUMNS = 2

/** Minimum visible text lines for the post-run notes field. */
private const val NOTES_MIN_LINES = 3

/** Maximum visible text lines before scrolling inside the post-run notes field. */
private const val NOTES_MAX_LINES = 5

/** Initial save click counter before the athlete taps `"Save Notes"` in the active session. */
private const val INITIAL_SAVE_CLICK_COUNT = 0

/** Placeholder string rendered when heart-rate, cadence, or elevation telemetry is unavailable. */
private const val PLACEHOLDER_BPM = "--"

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/** Preview UTC epoch timestamp (`Tue, Nov 24`) for deterministic preview rendering. */
private const val PREVIEW_START_EPOCH_MILLIS = 1_764_000_000_000L

/** Preview 38-minute Zone 2 run duration in seconds. */
private const val PREVIEW_DURATION_SECONDS = 2280L

/** Preview 38-minute Zone 2 run distance in meters (`5.38 km`). */
private const val PREVIEW_DISTANCE_METERS = 5380.0

/** Preview mean pace in seconds per kilometer (`7:04 /km`). */
private const val PREVIEW_AVG_PACE_SEC_PER_KM = 424

/** Preview mean heart rate in BPM. */
private const val PREVIEW_AVG_BPM = 136

/** Preview peak heart rate in BPM. */
private const val PREVIEW_MAX_BPM = 145

/** Preview mean step cadence in steps per minute (`166 spm`). */
private const val PREVIEW_AVG_CADENCE_SPM = 166

/** Preview total elevation gained in meters (`+34 m`). */
private const val PREVIEW_ELEVATION_GAIN_METERS = 34.0

/** Preview seconds spent below Zone 2 (`4:00`). */
private const val PREVIEW_BELOW_ZONE_SECONDS = 240L

/** Preview seconds spent in Zone 2 (`32:00`, `84%`). */
private const val PREVIEW_IN_ZONE_2_SECONDS = 1920L

/** Preview seconds spent above Zone 2 (`2:00`). */
private const val PREVIEW_ABOVE_ZONE_SECONDS = 120L

/** Preview longest continuous Zone 2 streak in seconds (`29:00`). */
private const val PREVIEW_LONGEST_Z2_STREAK_SECONDS = 1740L

/** Preview overall Aerobic Efficiency Factor (`m/min ÷ BPM`). */
private const val PREVIEW_EFFICIENCY_FACTOR = 1.04

/** Preview first-half Efficiency Factor. */
private const val PREVIEW_FIRST_HALF_EF = 1.06

/** Preview second-half Efficiency Factor. */
private const val PREVIEW_SECOND_HALF_EF = 1.03

/** Preview first-half average BPM. */
private const val PREVIEW_FIRST_HALF_BPM = 134

/** Preview second-half average BPM. */
private const val PREVIEW_SECOND_HALF_BPM = 138

/** Preview first-half pace in seconds per kilometer (`7:01 /km`). */
private const val PREVIEW_FIRST_HALF_PACE_SEC = 421

/** Preview second-half pace in seconds per kilometer (`7:07 /km`). */
private const val PREVIEW_SECOND_HALF_PACE_SEC = 427

/** Preview Cardiac Drift percentage (`2.8%`, aerobically coupled). */
private const val PREVIEW_DRIFT_PERCENT = 2.8

/** Preview active running seconds (`34:35`) for [RunWalkDurabilityCard]. */
private const val PREVIEW_RUNNING_SECONDS = 2075L

/** Preview active walking seconds (`3:25`) for [RunWalkDurabilityCard]. */
private const val PREVIEW_WALKING_SECONDS = 205L

/** Preview running percentage (`91%`) for [RunWalkDurabilityCard]. */
private const val PREVIEW_RUNNING_PERCENT = 91

/** Preview walking percentage (`9%`) for [RunWalkDurabilityCard]. */
private const val PREVIEW_WALKING_PERCENT = 9

/** Preview continuous opening run before first walk break (`28:10`). */
private const val PREVIEW_BEFORE_FIRST_WALK_SECONDS = 1690L

/** Preview sustained walk breaks count (`2`). */
private const val PREVIEW_WALK_BREAKS_COUNT = 2

/** Full 1-kilometer split distance in meters for preview splits. */
private const val PREVIEW_FULL_SPLIT_METERS = 1000.0

/** Trailing partial split distance in meters (`0.38 km`) for preview Km 6. */
private const val PREVIEW_PARTIAL_SPLIT_METERS = 380.0

/** Preview split 1 index (`Km 1`). */
private const val PREVIEW_SPLIT_1_INDEX = 1

/** Preview split 2 index (`Km 2`). */
private const val PREVIEW_SPLIT_2_INDEX = 2

/** Preview split 3 index (`Km 3`). */
private const val PREVIEW_SPLIT_3_INDEX = 3

/** Preview split 4 index (`Km 4`). */
private const val PREVIEW_SPLIT_4_INDEX = 4

/** Preview split 5 index (`Km 5`). */
private const val PREVIEW_SPLIT_5_INDEX = 5

/** Preview split 6 index (`Km 6`, partial). */
private const val PREVIEW_SPLIT_6_INDEX = 6

/** Preview split 1 duration and pace in seconds (`6:58 /km`). */
private const val PREVIEW_SPLIT_1_PACE_SEC = 418

/** Preview split 2 duration and pace in seconds (`6:55 /km`). */
private const val PREVIEW_SPLIT_2_PACE_SEC = 415

/** Preview split 3 duration and pace in seconds (`7:00 /km`). */
private const val PREVIEW_SPLIT_3_PACE_SEC = 420

/** Preview split 4 duration and pace in seconds (`7:04 /km`). */
private const val PREVIEW_SPLIT_4_PACE_SEC = 424

/** Preview split 5 duration and pace in seconds (`7:22 /km`, includes walk break). */
private const val PREVIEW_SPLIT_5_PACE_SEC = 442

/** Preview partial split 6 duration in seconds (`2:41`). */
private const val PREVIEW_SPLIT_6_DURATION_SEC = 161L

/** Preview split 1 mean heart rate (`131 BPM`). */
private const val PREVIEW_SPLIT_1_AVG_BPM = 131

/** Preview split 1 peak heart rate (`136 BPM`). */
private const val PREVIEW_SPLIT_1_MAX_BPM = 136

/** Preview split 1 Zone 2 percentage (`82%`). */
private const val PREVIEW_SPLIT_1_Z2_PCT = 82

/** Preview split 2 mean heart rate (`135 BPM`). */
private const val PREVIEW_SPLIT_2_AVG_BPM = 135

/** Preview split 2 peak heart rate (`139 BPM`). */
private const val PREVIEW_SPLIT_2_MAX_BPM = 139

/** Preview split 3 mean heart rate (`137 BPM`). */
private const val PREVIEW_SPLIT_3_AVG_BPM = 137

/** Preview split 3 peak heart rate (`141 BPM`). */
private const val PREVIEW_SPLIT_3_MAX_BPM = 141

/** Preview split 4 mean heart rate (`139 BPM`). */
private const val PREVIEW_SPLIT_4_AVG_BPM = 139

/** Preview split 4 peak heart rate (`143 BPM`). */
private const val PREVIEW_SPLIT_4_MAX_BPM = 143

/** Preview split 4 Zone 2 percentage (`95%`). */
private const val PREVIEW_SPLIT_4_Z2_PCT = 95

/** Preview split 5 mean heart rate (`138 BPM`). */
private const val PREVIEW_SPLIT_5_AVG_BPM = 138

/** Preview split 5 Zone 2 percentage (`78%`). */
private const val PREVIEW_SPLIT_5_Z2_PCT = 78

/** Preview split 6 peak heart rate (`140 BPM`). */
private const val PREVIEW_SPLIT_6_MAX_BPM = 140

/** Preview split 6 Zone 2 percentage (`90%`). */
private const val PREVIEW_SPLIT_6_Z2_PCT = 90

/** Preview continuous `100%` Zone 2 or running share. */
private const val PREVIEW_FULL_PERCENT = 100

/** Preview split 4 running percentage (`98%`). */
private const val PREVIEW_SPLIT_4_RUN_PCT = 98

/** Preview split 5 running percentage (`72%`, highlighting late-run walking). */
private const val PREVIEW_SPLIT_5_RUN_PCT = 72

/** Preview partial split 6 running percentage (`88%`). */
private const val PREVIEW_SPLIT_6_RUN_PCT = 88

/** Preview steady running cadence (`168 spm`). */
private const val PREVIEW_STEADY_CADENCE_SPM = 168

/** Preview faster cadence (`169 spm`). */
private const val PREVIEW_FAST_CADENCE_SPM = 169

/** Preview late-run running cadence (`167 spm`). */
private const val PREVIEW_LATE_CADENCE_SPM = 167

/** Preview walk-blended cadence in Km 5 (`156 spm`). */
private const val PREVIEW_WALK_BLEND_CADENCE_SPM = 156

/** Preview closing partial split cadence (`164 spm`). */
private const val PREVIEW_CLOSING_CADENCE_SPM = 164

/**
 * Detailed post-run scorecard displaying sensor overview metrics, Zone 2 adherence breakdown,
 * Efficiency Factor and `Pa:HR %` cardiac drift decoupling, Run-vs-Walk durability, per-kilometer
 * splits, an optional AI Coach slot, and 80/20 run tag + notes editing.
 *
 * @param run Fully analyzed Health Connect run session to display.
 * @param settings Active [UserSettings] providing the configured Zone 2 BPM bounds.
 * @param onBackClick Callback invoked when the user taps the top-bar back button.
 * @param onSaveAnnotation Callback invoked to persist an updated [RunTag] and notes string.
 * @param modifier Optional [Modifier] applied to the root container.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param coachContent Optional composable slot rendered below per-kilometer splits for AI coaching.
 */
@Composable
fun RunDetailScreen(
    run: AnalyzedRun,
    settings: UserSettings,
    onBackClick: () -> Unit,
    onSaveAnnotation: (RunTag, String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFeedback: (() -> Unit)? = null,
    coachContent: (@Composable () -> Unit)? = null,
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var coachSectionOffsetY by remember { mutableIntStateOf(INITIAL_COACH_OFFSET_Y) }
    var selectedTag by rememberSaveable(run.sessionId, run.runTag) { mutableStateOf(run.runTag) }
    var notesDraft by rememberSaveable(run.sessionId, run.notes) { mutableStateOf(run.notes) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = ScreenPadding,
                    top = ScreenPadding,
                    end = ScreenPadding,
                    bottom = SectionSpacing,
                ),
        ) {
            RunDetailHeader(run = run, onBackClick = onBackClick, onOpenFeedback = onOpenFeedback)
        }
        Column(
            modifier = Modifier
                .weight(EQUAL_COLUMN_WEIGHT)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .testTag("run_detail_scroll_column"),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            RunScorecardOverviewCard(run = run)
            RunDetailQuickActionsRow(
                selectedTag = selectedTag,
                showJumpToCoach = coachContent != null,
                onSelectTag = { tag ->
                    selectedTag = tag
                    onSaveAnnotation(tag, run.notes)
                },
                onJumpToCoach = {
                    coroutineScope.launch {
                        scrollState.animateScrollTo(coachSectionOffsetY)
                    }
                },
            )
            Zone2BreakdownCard(run = run, settings = settings)
            AerobicDecouplingCard(run = run)
            if (run.runWalkDurability != null) {
                RunWalkDurabilityCard(durability = run.runWalkDurability)
            }
            if (run.splits.isNotEmpty()) {
                PerKilometerSplitsCard(splits = run.splits)
            }
            if (coachContent != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            coachSectionOffsetY = coords.positionInParent().y.roundToInt()
                        },
                ) {
                    coachContent()
                }
            }
            RunClassificationAndNotesCard(
                run = run,
                onSaveAnnotation = onSaveAnnotation,
                selectedTag = selectedTag,
                onSelectedTagChange = { updatedTag -> selectedTag = updatedTag },
                notesDraft = notesDraft,
                onNotesDraftChange = { updatedNotes -> notesDraft = updatedNotes },
            )
        }
    }
}

/**
 * Wrapping quick actions strip below [RunScorecardOverviewCard] offering an optional
 * `"Ask Coach"` smooth-scroll chip and 1-tap [RunTag] classification chips.
 *
 * @param selectedTag Currently active [RunTag] shared with [RunClassificationAndNotesCard].
 * @param showJumpToCoach Whether the optional AI Coach card is present below splits.
 * @param onSelectTag Callback invoked immediately when a quick [RunTag] chip is tapped.
 * @param onJumpToCoach Callback invoked when `"Ask Coach"` is tapped to scroll to the coach card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunDetailQuickActionsRow(
    selectedTag: RunTag,
    showJumpToCoach: Boolean,
    onSelectTag: (RunTag) -> Unit,
    onJumpToCoach: () -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_detail_quick_actions_row"),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        if (showJumpToCoach) {
            AssistChip(
                onClick = onJumpToCoach,
                label = { Text(text = "Ask Coach") },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_coach_sparkle_24),
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("jump_to_coach_chip"),
            )
        }
        RunTag.entries.forEach { tag ->
            FilterChip(
                selected = tag == selectedTag,
                onClick = { onSelectTag(tag) },
                label = { Text(text = tag.displayLabel) },
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("quick_run_tag_${tag.name}"),
            )
        }
    }
}

/**
 * Sticky top bar pairing the back action button, run title/date, and optional feedback trigger.
 *
 * @param run [AnalyzedRun] supplying the session title and start timestamp.
 * @param onBackClick Callback invoked when `"run_detail_back_button"` is tapped.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun RunDetailHeader(
    run: AnalyzedRun,
    onBackClick: () -> Unit,
    onOpenFeedback: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.testTag("run_detail_back_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Runs",
            )
        }
        Column(
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            Text(
                text = run.displayTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = RunFormatters.formatRunDateLabel(run.startTimeEpochMillis),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onOpenFeedback != null) {
            IconButton(
                onClick = onOpenFeedback,
                modifier = Modifier
                    .defaultMinSize(TouchTargetMinHeight, TouchTargetMinHeight)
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
 * Overview scorecard summarizing total duration, distance, average pace, average/max BPM, and
 * optional average cadence and elevation gain when recorded.
 *
 * @param run [AnalyzedRun] providing core workout telemetry.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun RunScorecardOverviewCard(
    run: AnalyzedRun,
    modifier: Modifier = Modifier,
) {
    val hrLabel = "${run.avgHeartRateBpm ?: PLACEHOLDER_BPM} / ${run.maxHeartRateBpm ?: PLACEHOLDER_BPM} BPM"
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            ScorecardMetricRow(
                leftLabel = "Duration",
                leftValue = RunFormatters.formatDuration(run.durationSeconds),
                rightLabel = "Distance",
                rightValue = RunFormatters.formatDistanceKm(run.distanceMeters),
            )
            ScorecardMetricRow(
                leftLabel = "Avg Pace",
                leftValue = RunFormatters.formatPaceMinPerKm(run.avgPaceSecondsPerKm),
                rightLabel = "Avg / Max HR",
                rightValue = hrLabel,
            )
            if (run.avgCadenceSpm != null || run.elevationGainMeters != null) {
                ScorecardMetricRow(
                    leftLabel = "Avg Cadence",
                    leftValue = formatOverviewCadence(run.avgCadenceSpm),
                    rightLabel = "Elevation Gain",
                    rightValue = formatOverviewElevationGain(run.elevationGainMeters),
                )
            }
        }
    }
}

/**
 * Formats optional average running cadence (`spm`) for [RunScorecardOverviewCard].
 *
 * @param avgCadenceSpm Rounded mean running cadence in steps per minute, or `null`.
 * @return Formatted `"<n> spm"` string, or `"--"` when unavailable.
 */
private fun formatOverviewCadence(avgCadenceSpm: Int?): String =
    avgCadenceSpm?.let { spm -> "$spm spm" } ?: PLACEHOLDER_BPM

/**
 * Formats optional session elevation gain in whole meters for [RunScorecardOverviewCard].
 *
 * @param elevationGainMeters Total elevation gained in meters, or `null`.
 * @return Formatted `"+<n> m"` string, or `"--"` when unavailable.
 */
private fun formatOverviewElevationGain(elevationGainMeters: Double?): String {
    if (elevationGainMeters == null || !elevationGainMeters.isFinite()) return PLACEHOLDER_BPM
    return "+${elevationGainMeters.roundToInt()} m"
}

/**
 * Two-column metric pair row inside [RunScorecardOverviewCard].
 *
 * @param leftLabel Caption for the left-hand metric.
 * @param leftValue Formatted primary value for the left-hand metric.
 * @param rightLabel Caption for the right-hand metric.
 * @param rightValue Formatted primary value for the right-hand metric.
 */
@Composable
private fun ScorecardMetricRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        ScorecardMetricCell(
            label = leftLabel,
            value = leftValue,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        ScorecardMetricCell(
            label = rightLabel,
            value = rightValue,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
    }
}

/**
 * Individual label-and-value cell inside [RunScorecardOverviewCard].
 *
 * @param label Metric caption string.
 * @param value Formatted metric value string.
 * @param modifier [Modifier] controlling layout weight inside the parent row.
 */
@Composable
private fun ScorecardMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/**
 * Card visualizing time spent below, inside, and above the athlete's Zone 2 BPM window, along
 * with the longest unbroken Zone 2 streak.
 *
 * @param run [AnalyzedRun] containing [ZoneBreakdown] and continuous Zone 2 streak metrics.
 * @param settings [UserSettings] providing the active Zone 2 floor and ceiling BPM bounds.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun Zone2BreakdownCard(
    run: AnalyzedRun,
    settings: UserSettings,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(
                text = "Zone 2 Breakdown (${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM)",
                style = MaterialTheme.typography.titleLarge,
            )
            ZoneStackedBar(zoneBreakdown = run.zoneBreakdown)
            ZoneMetricsColumns(zoneBreakdown = run.zoneBreakdown)
            HorizontalDivider()
            LongestZone2StreakRow(longestContinuousZone2Seconds = run.longestContinuousZone2Seconds)
        }
    }
}

/**
 * Three-segment proportional horizontal bar representing time below, inside, and above Zone 2,
 * guarding against `0` percentages so `Modifier.weight` is strictly called with positive values.
 *
 * @param zoneBreakdown Normalized [ZoneBreakdown] percentages to plot.
 */
@Composable
private fun ZoneStackedBar(zoneBreakdown: ZoneBreakdown) {
    val semantic = FitThemeTokens.semanticColors
    val belowPercent = zoneBreakdown.belowZonePercent
    val inZone2Percent = zoneBreakdown.inZone2Percent
    val abovePercent = zoneBreakdown.aboveZonePercent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ZoneBarHeight)
            .clip(RoundedCornerShape(PillCornerRadius)),
    ) {
        if (belowPercent <= 0 && inZone2Percent <= 0 && abovePercent <= 0) {
            ZoneBarSegment(MaterialTheme.colorScheme.outlineVariant, Modifier.weight(EQUAL_COLUMN_WEIGHT))
            return@Row
        }
        if (belowPercent > 0) {
            ZoneBarSegment(MaterialTheme.colorScheme.secondary, Modifier.weight(belowPercent.toFloat()))
        }
        if (inZone2Percent > 0) {
            ZoneBarSegment(semantic.zoneAccent, Modifier.weight(inZone2Percent.toFloat()))
        }
        if (abovePercent > 0) {
            ZoneBarSegment(semantic.alertAccent, Modifier.weight(abovePercent.toFloat()))
        }
    }
}

/**
 * Colored rectangular segment inside stacked horizontal Zone 2 and Run-vs-Walk bars.
 *
 * @param color Fill [Color] representing the telemetry bucket.
 * @param modifier [Modifier] carrying positive horizontal weight.
 */
@Composable
private fun ZoneBarSegment(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(color),
    )
}

/**
 * Three-column summary displaying Below, In Z2 (`%`), and Above durations on shared baselines.
 *
 * @param zoneBreakdown [ZoneBreakdown] supplying seconds and integer percentages per bucket.
 */
@Composable
private fun ZoneMetricsColumns(zoneBreakdown: ZoneBreakdown) {
    val semantic = FitThemeTokens.semanticColors
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        ZoneMetricsAlignedRow(
            cells = listOf(
                Triple("Below", mutedColor, null),
                Triple("In Z2 (${zoneBreakdown.inZone2Percent}%)", semantic.zoneAccent, null),
                Triple("Above", semantic.alertAccent, null),
            ),
            textStyle = MaterialTheme.typography.labelMedium,
            verticalAlignment = Alignment.Bottom,
        )
        ZoneMetricsAlignedRow(
            cells = listOf(
                Triple(RunFormatters.formatDuration(zoneBreakdown.belowZoneSeconds), Color.Unspecified, "zone_breakdown_below_duration"),
                Triple(RunFormatters.formatDuration(zoneBreakdown.inZone2Seconds), Color.Unspecified, "zone_breakdown_in_z2_duration"),
                Triple(RunFormatters.formatDuration(zoneBreakdown.aboveZoneSeconds), Color.Unspecified, "zone_breakdown_above_duration"),
            ),
            textStyle = MaterialTheme.typography.titleMedium,
        )
        ZoneMetricsAlignedRow(
            cells = listOf(
                Triple("${zoneBreakdown.belowZonePercent}%", mutedColor, null),
                Triple("Aerobic Target", mutedColor, null),
                Triple("${zoneBreakdown.aboveZonePercent}%", mutedColor, null),
            ),
            textStyle = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Single aligned three-column row inside [ZoneMetricsColumns] sharing one horizontal baseline.
 *
 * @param cells Ordered list of `(text, color, optionalTestTag)` rendered across equal-weight columns.
 * @param textStyle Shared [TextStyle] applied across all three cells.
 * @param verticalAlignment Cross-axis alignment inside the row so wrapped headers align cleanly.
 */
@Composable
private fun ZoneMetricsAlignedRow(
    cells: List<Triple<String, Color, String?>>,
    textStyle: TextStyle,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        verticalAlignment = verticalAlignment,
    ) {
        cells.forEach { (text, color, tag) ->
            Text(
                text = text,
                style = textStyle,
                color = color,
                modifier = Modifier
                    .weight(EQUAL_COLUMN_WEIGHT)
                    .then(if (tag != null) Modifier.testTag(tag) else Modifier),
            )
        }
    }
}

/**
 * Footer row inside [Zone2BreakdownCard] highlighting the longest unbroken Zone 2 streak.
 *
 * @param longestContinuousZone2Seconds Longest consecutive Zone 2 duration in seconds.
 */
@Composable
private fun LongestZone2StreakRow(longestContinuousZone2Seconds: Long) {
    val zoneAccent = FitThemeTokens.semanticColors.zoneAccent
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(
            imageVector = Icons.Default.Favorite,
            contentDescription = null,
            tint = zoneAccent,
        )
        Text(
            text = "Longest Continuous Zone 2",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        Text(
            text = RunFormatters.formatDuration(longestContinuousZone2Seconds),
            style = MaterialTheme.typography.titleMedium,
            color = zoneAccent,
        )
    }
}

/**
 * Card presenting Aerobic Efficiency Factor (`Speed ÷ HR`) and post-warmup first-half vs.
 * second-half `Pa:HR %` cardiac drift decoupling.
 *
 * @param run [AnalyzedRun] containing [AnalyzedRun.efficiencyFactor] and [AnalyzedRun.cardiacDrift].
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun AerobicDecouplingCard(
    run: AnalyzedRun,
    modifier: Modifier = Modifier,
) {
    val drift = run.cardiacDrift
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Aerobic Efficiency & Decoupling", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Efficiency Factor: ${RunFormatters.formatEfficiencyFactor(run.efficiencyFactor)}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (drift != null) {
                CardiacDriftDetailsSection(drift = drift)
            } else {
                CardiacDriftUnavailableRow()
            }
        }
    }
}

/**
 * Displays first-half vs. second-half pace/HR splits, `Pa:HR` drift percentage, and stability badge.
 *
 * @param drift Non-null [CardiacDriftResult] computed after excluding the initial 5-minute warm-up.
 */
@Composable
private fun CardiacDriftDetailsSection(drift: CardiacDriftResult) {
    Column(verticalArrangement = Arrangement.spacedBy(CardInnerSpacing)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            HalfSplitColumn(
                title = "1st Half (Post-Warmup)",
                paceSecondsPerKm = drift.firstHalfPaceSecondsPerKm,
                avgBpm = drift.firstHalfAvgBpm,
                halfEf = drift.firstHalfEf,
                modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
            )
            HalfSplitColumn(
                title = "2nd Half",
                paceSecondsPerKm = drift.secondHalfPaceSecondsPerKm,
                avgBpm = drift.secondHalfAvgBpm,
                halfEf = drift.secondHalfEf,
                modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
            )
        }
        HorizontalDivider()
        Text(
            text = "Pa:HR Drift = ${RunFormatters.formatDriftPercent(drift.driftPercent)}",
            style = MaterialTheme.typography.titleMedium,
        )
        CardiacDriftStatusBadge(isAerobicallyStable = drift.isAerobicallyStable)
    }
}

/**
 * Column summarizing mean pace, heart rate, and Efficiency Factor for one half of a run.
 *
 * @param title Heading identifying the first or second active half.
 * @param paceSecondsPerKm Mean pace in seconds per kilometer for the half, if available.
 * @param avgBpm Rounded mean heart rate in BPM for the half.
 * @param halfEf Computed Efficiency Factor for the half.
 * @param modifier [Modifier] controlling equal width inside the comparison row.
 */
@Composable
private fun HalfSplitColumn(
    title: String,
    paceSecondsPerKm: Int?,
    avgBpm: Int,
    halfEf: Double,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = RunFormatters.formatPaceMinPerKm(paceSecondsPerKm),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = "$avgBpm BPM • EF ${RunFormatters.formatEfficiencyFactor(halfEf)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Pill badge indicating whether post-warmup `Pa:HR` drift remained coupled (`< 5.0%`) or decoupled.
 *
 * @param isAerobicallyStable `true` when cardiac drift is strictly below the `5.0%` threshold.
 */
@Composable
private fun CardiacDriftStatusBadge(isAerobicallyStable: Boolean) {
    val semantic = FitThemeTokens.semanticColors
    val containerColor = if (isAerobicallyStable) semantic.zoneContainer else semantic.alertContainer
    val contentColor = if (isAerobicallyStable) semantic.onZoneContainer else semantic.onAlertContainer
    val icon = if (isAerobicallyStable) Icons.Default.Check else Icons.Default.Warning
    val label = if (isAerobicallyStable) "Aerobically Coupled (< 5% Drift)" else "Aerobically Decoupled (≥ 5% Drift)"
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(PillCornerRadius))
            .background(containerColor)
            .padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentColor)
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = contentColor)
    }
}

/**
 * Explanatory notice rendered when a run is shorter than 20 minutes or lacks half-split telemetry.
 */
@Composable
private fun CardiacDriftUnavailableRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
        )
        Text(
            text = "Pa:HR cardiac drift requires at least 20 minutes of running with post-warmup " +
                "heart-rate and speed data (first 5 minutes excluded).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
    }
}

/**
 * Card visualizing session-level run-vs-walk durability, opening continuous run streak before
 * the first walk break, walk-break count, and next-run progression guidance.
 *
 * @param durability [RunWalkDurability] telemetry computed from speed and cadence streams.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun RunWalkDurabilityCard(
    durability: RunWalkDurability,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("run_walk_durability_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            RunWalkDurabilityHeader(durability = durability)
            RunWalkStackedBar(durability = durability)
            RunWalkMetricsColumns(durability = durability)
            HorizontalDivider()
            Text(
                text = formatDurabilityProgressionCaption(durability),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Header block inside [RunWalkDurabilityCard] pairing `"Run vs. Walk Durability"` with a status pill.
 *
 * @param durability [RunWalkDurability] snapshot determining continuous-run vs. walk-ratio pill text.
 */
@Composable
private fun RunWalkDurabilityHeader(durability: RunWalkDurability) {
    val semantic = FitThemeTokens.semanticColors
    val containerColor = if (durability.isContinuousRun) semantic.zoneContainer else semantic.cautionContainer
    val contentColor = if (durability.isContinuousRun) semantic.onZoneContainer else semantic.onCautionContainer
    val pillLabel = if (durability.isContinuousRun) {
        "100% Continuous Run"
    } else {
        "${durability.runningPercent}% Run • ${durability.walkingPercent}% Walk"
    }
    Column(verticalArrangement = Arrangement.spacedBy(InlineSpacing)) {
        Text(text = "Run vs. Walk Durability", style = MaterialTheme.typography.titleLarge)
        Surface(
            shape = RoundedCornerShape(PillCornerRadius),
            color = containerColor,
            contentColor = contentColor,
        ) {
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(
                    horizontal = PillHorizontalPadding,
                    vertical = CompactPillVerticalPadding,
                ),
            )
        }
    }
}

/**
 * Two-segment horizontal bar plotting running share (`zoneAccent`) vs. walking share (`cautionAccent`),
 * guarding against zero weights so `Modifier.weight` is strictly positive.
 *
 * @param durability [RunWalkDurability] percentages to plot.
 */
@Composable
private fun RunWalkStackedBar(durability: RunWalkDurability) {
    val semantic = FitThemeTokens.semanticColors
    val runPercent = durability.runningPercent
    val walkPercent = durability.walkingPercent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ZoneBarHeight)
            .clip(RoundedCornerShape(PillCornerRadius)),
    ) {
        if (runPercent <= 0 && walkPercent <= 0) {
            ZoneBarSegment(MaterialTheme.colorScheme.outlineVariant, Modifier.weight(EQUAL_COLUMN_WEIGHT))
            return@Row
        }
        if (runPercent > 0) {
            ZoneBarSegment(semantic.zoneAccent, Modifier.weight(runPercent.toFloat()))
        }
        if (walkPercent > 0) {
            ZoneBarSegment(semantic.cautionAccent, Modifier.weight(walkPercent.toFloat()))
        }
    }
}

/**
 * Three-column summary displaying opening continuous run duration, total running time, and walk breaks.
 *
 * @param durability [RunWalkDurability] supplying duration and walk-break counts.
 */
@Composable
private fun RunWalkMetricsColumns(durability: RunWalkDurability) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        DurabilityMetricColumnItem(
            label = "Before 1st Walk",
            value = RunFormatters.formatDuration(durability.continuousRunBeforeFirstWalkSeconds),
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        DurabilityMetricColumnItem(
            label = "Running Time",
            value = RunFormatters.formatDuration(durability.runningSeconds),
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        DurabilityMetricColumnItem(
            label = "Walk Breaks",
            value = "${durability.walkBreaksCount}",
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
    }
}

/**
 * Single metric column inside [RunWalkMetricsColumns].
 *
 * @param label Short metric caption.
 * @param value Formatted duration or integer count string.
 * @param modifier [Modifier] controlling equal horizontal column weight.
 */
@Composable
private fun DurabilityMetricColumnItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Builds the actionable next-run coaching caption for [RunWalkDurabilityCard].
 *
 * @param durability [RunWalkDurability] snapshot for the session.
 * @return Actionable durability progression message.
 */
private fun formatDurabilityProgressionCaption(durability: RunWalkDurability): String {
    if (durability.isContinuousRun) {
        return "Ran the full distance without walking breaks — ready to extend total Zone 2 duration."
    }
    val openingRunLabel = RunFormatters.formatDuration(durability.continuousRunBeforeFirstWalkSeconds)
    return "Walk breaks helped cap HR in Zone 2. Next run: aim to push your continuous opening run past $openingRunLabel."
}

/**
 * Per-kilometer splits table card displaying split label (+ cadence), pace, Avg/Max HR & Zone 2 share,
 * and running percentage for every recorded kilometer segment.
 *
 * @param splits Ordered list of [KilometerSplit] rows to render.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun PerKilometerSplitsCard(
    splits: List<KilometerSplit>,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("run_splits_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Per-Kilometer Splits", style = MaterialTheme.typography.titleLarge)
            SplitsTableHeaderRow()
            HorizontalDivider()
            splits.forEach { split ->
                KilometerSplitRow(split = split)
            }
        }
    }
}

/**
 * Four-column table header row inside [PerKilometerSplitsCard].
 */
@Composable
private fun SplitsTableHeaderRow() {
    val headerColor = MaterialTheme.colorScheme.onSurfaceVariant
    val headerStyle = MaterialTheme.typography.labelMedium
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SplitColumnSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Split", style = headerStyle, color = headerColor, modifier = Modifier.weight(SPLIT_LABEL_WEIGHT))
        Text(text = "Pace", style = headerStyle, color = headerColor, modifier = Modifier.weight(SPLIT_PACE_WEIGHT))
        Text(text = "HR / Z2", style = headerStyle, color = headerColor, modifier = Modifier.weight(SPLIT_HR_Z2_WEIGHT))
        Text(
            text = "Run %",
            style = headerStyle,
            color = headerColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(SPLIT_RUN_PCT_WEIGHT),
        )
    }
}

/**
 * Single row inside [PerKilometerSplitsCard] tagged with `"split_row_${split.kilometerIndex}"`.
 *
 * @param split [KilometerSplit] telemetry rendered across the four table columns.
 */
@Composable
private fun KilometerSplitRow(split: KilometerSplit) {
    val semantic = FitThemeTokens.semanticColors
    val runPercentColor = if (split.runningPercent >= CONTINUOUS_SPLIT_RUN_PERCENT_THRESHOLD) {
        semantic.zoneAccent
    } else {
        semantic.cautionAccent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SplitRowVerticalPadding)
            .testTag("split_row_${split.kilometerIndex}"),
        horizontalArrangement = Arrangement.spacedBy(SplitColumnSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SplitLabelCell(split = split, modifier = Modifier.weight(SPLIT_LABEL_WEIGHT))
        Text(
            text = RunFormatters.formatPaceMinPerKm(split.paceSecondsPerKm),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(SPLIT_PACE_WEIGHT),
        )
        SplitHeartRateCell(split = split, modifier = Modifier.weight(SPLIT_HR_Z2_WEIGHT))
        Text(
            text = "${split.runningPercent}%",
            style = MaterialTheme.typography.labelLarge,
            color = runPercentColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(SPLIT_RUN_PCT_WEIGHT),
        )
    }
}

/**
 * Third cell inside [KilometerSplitRow] pairing `"Avg / Max BPM"` with Zone 2 share (`"% Z2"`).
 *
 * @param split [KilometerSplit] supplying average BPM, peak BPM, and Zone 2 percentage.
 * @param modifier [Modifier] controlling column weight.
 */
@Composable
private fun SplitHeartRateCell(
    split: KilometerSplit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = formatSplitHeartRateLabel(split),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = formatSplitZone2Label(split),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Formats the Zone 2 adherence percentage line for a [KilometerSplit], displaying `"--% Z2"`
 * when neither average nor peak heart rate was recorded so missing HR is not misread as `0%`.
 *
 * @param split [KilometerSplit] supplying HR availability and Zone 2 percentage.
 * @return Formatted `"<pct>% Z2"` label or `"--% Z2"` when HR is unavailable.
 */
private fun formatSplitZone2Label(split: KilometerSplit): String =
    if (split.avgHeartRateBpm == null && split.maxHeartRateBpm == null) {
        "$PLACEHOLDER_BPM% Z2"
    } else {
        "${split.inZone2Percent}% Z2"
    }

/**
 * Formats the Avg/Max BPM line for a [KilometerSplit] (e.g., `"135 / 148 BPM"`, or `"-- BPM"`
 * when both values are unavailable).
 *
 * @param split [KilometerSplit] supplying [KilometerSplit.avgHeartRateBpm] and [KilometerSplit.maxHeartRateBpm].
 * @return Compact `"<avg> / <max> BPM"` string, or `"-- BPM"` when HR is unavailable.
 */
private fun formatSplitHeartRateLabel(split: KilometerSplit): String =
    if (split.avgHeartRateBpm == null && split.maxHeartRateBpm == null) {
        "$PLACEHOLDER_BPM BPM"
    } else {
        "${split.avgHeartRateBpm ?: PLACEHOLDER_BPM} / ${split.maxHeartRateBpm ?: PLACEHOLDER_BPM} BPM"
    }

/**
 * Leftmost cell inside [KilometerSplitRow] pairing `"Km N"` (or partial distance) with optional cadence.
 *
 * @param split [KilometerSplit] supplying split index, partial flag, distance, and cadence.
 * @param modifier [Modifier] controlling column weight.
 */
@Composable
private fun SplitLabelCell(
    split: KilometerSplit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(
            text = formatSplitLabel(split),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (split.avgCadenceSpm != null) {
            Text(
                text = "${split.avgCadenceSpm} spm",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Formats the primary label for a [KilometerSplit] (`"Km 1"` or `"Km 6 (0.38)"` when partial).
 *
 * @param split [KilometerSplit] to label.
 * @return Concise split identifier string.
 */
private fun formatSplitLabel(split: KilometerSplit): String {
    if (!split.isPartialSplit) {
        return "Km ${split.kilometerIndex}"
    }
    val partialKilometers = (split.distanceMeters / METERS_PER_KILOMETER).coerceAtLeast(MIN_PARTIAL_SPLIT_KM)
    val partialLabel = String.format(Locale.US, PARTIAL_SPLIT_KM_PATTERN, partialKilometers)
    return "Km ${split.kilometerIndex} ($partialLabel)"
}

/**
 * Card letting the athlete classify the run with a 2×2 [RunTag] grid and save qualitative
 * post-run / NRC Guided Run notes with explicit keyboard dismissal and save-state feedback.
 *
 * @param run [AnalyzedRun] providing initial [AnalyzedRun.runTag] and [AnalyzedRun.notes] state.
 * @param onSaveAnnotation Callback invoked when a [RunTag] is selected or `"Save Notes"` is tapped.
 * @param modifier Optional [Modifier] applied to the card container.
 * @param selectedTag Optional lifted [RunTag] selection shared with the quick-actions strip.
 * @param onSelectedTagChange Optional callback updating lifted [selectedTag] state.
 * @param notesDraft Optional lifted notes text draft shared across the screen.
 * @param onNotesDraftChange Optional callback updating lifted [notesDraft] state.
 */
@Composable
fun RunClassificationAndNotesCard(
    run: AnalyzedRun,
    onSaveAnnotation: (RunTag, String) -> Unit,
    modifier: Modifier = Modifier,
    selectedTag: RunTag? = null,
    onSelectedTagChange: ((RunTag) -> Unit)? = null,
    notesDraft: String? = null,
    onNotesDraftChange: ((String) -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    var internalSelectedTag by rememberSaveable(run.sessionId, run.runTag) { mutableStateOf(run.runTag) }
    var internalNotesDraft by rememberSaveable(run.sessionId, run.notes) { mutableStateOf(run.notes) }
    var saveClickCount by rememberSaveable(run.sessionId) { mutableIntStateOf(INITIAL_SAVE_CLICK_COUNT) }
    val activeTag = selectedTag ?: internalSelectedTag
    val activeNotes = notesDraft ?: internalNotesDraft
    val feedback = resolveNotesSaveFeedback(run, activeTag, activeNotes, saveClickCount)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        RunClassificationCardContent(
            selectedTag = activeTag,
            notesDraft = activeNotes,
            feedback = feedback,
            onSelectTag = { tag ->
                onSelectedTagChange?.invoke(tag) ?: run { internalSelectedTag = tag }
                onSaveAnnotation(tag, run.notes)
            },
            onNotesChange = { updated ->
                onNotesDraftChange?.invoke(updated) ?: run { internalNotesDraft = updated }
            },
            onSaveClick = {
                focusManager.clearFocus()
                saveClickCount += 1
                onSaveAnnotation(activeTag, activeNotes)
            },
        )
    }
}

/**
 * Inner padded column inside [RunClassificationAndNotesCard] rendering tag buttons and notes input.
 *
 * @param selectedTag Currently selected [RunTag].
 * @param notesDraft Active draft text inside the notes field.
 * @param feedback Derived [NotesSaveFeedbackState] driving status text and button copy.
 * @param onSelectTag Callback invoked when a [RunTag] button is clicked.
 * @param onNotesChange Callback invoked when notes text changes.
 * @param onSaveClick Callback invoked when `"Save Notes"` is clicked.
 */
@Composable
private fun RunClassificationCardContent(
    selectedTag: RunTag,
    notesDraft: String,
    feedback: NotesSaveFeedbackState,
    onSelectTag: (RunTag) -> Unit,
    onNotesChange: (String) -> Unit,
    onSaveClick: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(CardPadding),
        verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
    ) {
        Text(text = "80/20 Run Classification & Notes", style = MaterialTheme.typography.titleLarge)
        RunTagSelectionGrid(selectedTag = selectedTag, onSelectTag = onSelectTag)
        RunNotesEditorSection(
            notesDraft = notesDraft,
            feedback = feedback,
            onNotesChange = onNotesChange,
            onSaveClick = onSaveClick,
        )
    }
}

/**
 * Derived save-feedback flags governing inline status copy and button text in [RunClassificationAndNotesCard].
 *
 * @property hasUnsavedNotes `true` when draft notes or tag diverge from persisted [AnalyzedRun] state.
 * @property isCleanAndSaved `true` when editor state matches persisted state and notes exist or save was clicked.
 * @property showSavedButtonLabel `true` when `"Notes Saved ✓"` should be shown on `"save_run_notes_button"`.
 */
private data class NotesSaveFeedbackState(
    val hasUnsavedNotes: Boolean,
    val isCleanAndSaved: Boolean,
    val showSavedButtonLabel: Boolean,
)

/**
 * Evaluates [NotesSaveFeedbackState] from current editor state and persisted [run] values.
 *
 * @param run Persisted [AnalyzedRun] snapshot.
 * @param selectedTag Currently selected [RunTag] in the editor.
 * @param notesDraft Current draft notes string in the text field.
 * @param saveClickCount Number of times `"save_run_notes_button"` has been clicked for this session.
 * @return Computed [NotesSaveFeedbackState] flags.
 */
private fun resolveNotesSaveFeedback(
    run: AnalyzedRun,
    selectedTag: RunTag,
    notesDraft: String,
    saveClickCount: Int,
): NotesSaveFeedbackState {
    val isCleanAndSaved = notesDraft.trim() == run.notes.trim() &&
        selectedTag == run.runTag &&
        (saveClickCount > INITIAL_SAVE_CLICK_COUNT || run.notes.isNotBlank())
    val hasUnsavedNotes = notesDraft.trim() != run.notes.trim() || selectedTag != run.runTag
    val showSavedButtonLabel = saveClickCount > INITIAL_SAVE_CLICK_COUNT && !hasUnsavedNotes
    return NotesSaveFeedbackState(
        hasUnsavedNotes = hasUnsavedNotes,
        isCleanAndSaved = isCleanAndSaved,
        showSavedButtonLabel = showSavedButtonLabel,
    )
}

/**
 * Two-row × two-column grid of equal-width [RunTag] buttons so labels never wrap awkwardly on `411dp`.
 *
 * @param selectedTag Currently active [RunTag] selection.
 * @param onSelectTag Callback invoked when the user taps a [RunTag] button.
 */
@Composable
private fun RunTagSelectionGrid(
    selectedTag: RunTag,
    onSelectTag: (RunTag) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(InlineSpacing)) {
        RunTag.entries.chunked(TAG_GRID_COLUMNS).forEach { rowTags ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                rowTags.forEach { tag ->
                    RunTagOptionButton(
                        tag = tag,
                        selected = tag == selectedTag,
                        onClick = { onSelectTag(tag) },
                        modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
                    )
                }
            }
        }
    }
}

/**
 * Individual [RunTag] button inside [RunTagSelectionGrid] tagged with `"run_tag_${tag.name}"`.
 *
 * @param tag [RunTag] option represented by this button.
 * @param selected Whether [tag] is currently selected.
 * @param onClick Callback executed when this button is tapped.
 * @param modifier [Modifier] controlling equal horizontal column weight.
 */
@Composable
private fun RunTagOptionButton(
    tag: RunTag,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentPadding = PaddingValues(
        horizontal = PillHorizontalPadding,
        vertical = PillVerticalPadding,
    )
    val taggedModifier = modifier.testTag("run_tag_${tag.name}")
    if (selected) {
        Button(onClick = onClick, contentPadding = contentPadding, modifier = taggedModifier) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(CompactSpacing))
            Text(text = tag.displayLabel, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        OutlinedButton(onClick = onClick, contentPadding = contentPadding, modifier = taggedModifier) {
            Text(text = tag.displayLabel, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Multi-line notes input field (`"run_notes_input"`), inline save-state feedback
 * (`"run_notes_status_text"`), and full-width save button (`"save_run_notes_button"`).
 *
 * @param notesDraft Current unsaved or saved notes text in the input field.
 * @param feedback Derived [NotesSaveFeedbackState] flags controlling status text and button label.
 * @param onNotesChange Callback invoked whenever the user edits the text field.
 * @param onSaveClick Callback invoked when `"save_run_notes_button"` is tapped.
 */
@Composable
private fun RunNotesEditorSection(
    notesDraft: String,
    feedback: NotesSaveFeedbackState,
    onNotesChange: (String) -> Unit,
    onSaveClick: () -> Unit,
) {
    val buttonLabel = if (feedback.showSavedButtonLabel) "Notes Saved ✓" else "Save Notes"
    Column(verticalArrangement = Arrangement.spacedBy(CardInnerSpacing)) {
        OutlinedTextField(
            value = notesDraft,
            onValueChange = onNotesChange,
            label = { Text(text = "Post-Run / NRC Guided Run Notes") },
            placeholder = { Text(text = "e.g., NRC 35-Min Easy Run — nasal breathing felt relaxed") },
            minLines = NOTES_MIN_LINES,
            maxLines = NOTES_MAX_LINES,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("run_notes_input"),
        )
        RunNotesSaveStatusText(
            hasUnsavedNotes = feedback.hasUnsavedNotes,
            isCleanAndSaved = feedback.isCleanAndSaved,
        )
        Button(
            onClick = onSaveClick,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_run_notes_button"),
        ) {
            Text(text = buttonLabel)
        }
    }
}

/**
 * Inline status line (`"run_notes_status_text"`) communicating unsaved edits vs. persisted notes.
 *
 * @param hasUnsavedNotes Whether the editor currently holds unsaved changes.
 * @param isCleanAndSaved Whether the current notes match persisted on-device state.
 */
@Composable
private fun RunNotesSaveStatusText(
    hasUnsavedNotes: Boolean,
    isCleanAndSaved: Boolean,
) {
    val semantic = FitThemeTokens.semanticColors
    when {
        hasUnsavedNotes -> Text(
            text = "Unsaved changes — tap Save Notes",
            style = MaterialTheme.typography.labelMedium,
            color = semantic.cautionAccent,
            modifier = Modifier.testTag("run_notes_status_text"),
        )
        isCleanAndSaved -> Text(
            text = "Saved to on-device run log ✓",
            style = MaterialTheme.typography.labelMedium,
            color = semantic.zoneAccent,
            modifier = Modifier.testTag("run_notes_status_text"),
        )
    }
}

/**
 * Builds a realistic 38-minute Zone 2 [AnalyzedRun] fixture for Pixel phone Compose Previews,
 * including cadence, elevation gain, [RunWalkDurability], and per-kilometer splits.
 *
 * @return Populated [AnalyzedRun] sample for light and dark previews.
 */
private fun samplePreviewAnalyzedRun(): AnalyzedRun = AnalyzedRun(
    sessionId = "preview-session-38m-z2",
    displayTitle = "Morning Zone 2 Run",
    startTimeEpochMillis = PREVIEW_START_EPOCH_MILLIS,
    durationSeconds = PREVIEW_DURATION_SECONDS,
    distanceMeters = PREVIEW_DISTANCE_METERS,
    avgPaceSecondsPerKm = PREVIEW_AVG_PACE_SEC_PER_KM,
    avgHeartRateBpm = PREVIEW_AVG_BPM,
    maxHeartRateBpm = PREVIEW_MAX_BPM,
    zoneBreakdown = ZoneBreakdown(
        belowZoneSeconds = PREVIEW_BELOW_ZONE_SECONDS,
        inZone2Seconds = PREVIEW_IN_ZONE_2_SECONDS,
        aboveZoneSeconds = PREVIEW_ABOVE_ZONE_SECONDS,
    ),
    efficiencyFactor = PREVIEW_EFFICIENCY_FACTOR,
    cardiacDrift = buildPreviewCardiacDrift(),
    longestContinuousZone2Seconds = PREVIEW_LONGEST_Z2_STREAK_SECONDS,
    runTag = RunTag.EASY_Z2,
    notes = "NRC 35-Min Easy Run with Coach Bennett — steady cadence, conversational breathing.",
    elevationGainMeters = PREVIEW_ELEVATION_GAIN_METERS,
    avgCadenceSpm = PREVIEW_AVG_CADENCE_SPM,
    splits = buildPreviewKilometerSplits(),
    runWalkDurability = buildPreviewRunWalkDurability(),
)

/**
 * Builds the coupled [CardiacDriftResult] fixture for [samplePreviewAnalyzedRun].
 *
 * @return Sample [CardiacDriftResult] with `2.8%` drift.
 */
private fun buildPreviewCardiacDrift(): CardiacDriftResult = CardiacDriftResult(
    firstHalfEf = PREVIEW_FIRST_HALF_EF,
    secondHalfEf = PREVIEW_SECOND_HALF_EF,
    firstHalfAvgBpm = PREVIEW_FIRST_HALF_BPM,
    secondHalfAvgBpm = PREVIEW_SECOND_HALF_BPM,
    firstHalfPaceSecondsPerKm = PREVIEW_FIRST_HALF_PACE_SEC,
    secondHalfPaceSecondsPerKm = PREVIEW_SECOND_HALF_PACE_SEC,
    driftPercent = PREVIEW_DRIFT_PERCENT,
    isAerobicallyStable = true,
)

/**
 * Builds the [RunWalkDurability] fixture for [samplePreviewAnalyzedRun] showing two late walk breaks.
 *
 * @return Sample [RunWalkDurability] with `91%` running and `28:10` opening continuous run.
 */
private fun buildPreviewRunWalkDurability(): RunWalkDurability = RunWalkDurability(
    runningSeconds = PREVIEW_RUNNING_SECONDS,
    walkingSeconds = PREVIEW_WALKING_SECONDS,
    runningPercent = PREVIEW_RUNNING_PERCENT,
    walkingPercent = PREVIEW_WALKING_PERCENT,
    continuousRunBeforeFirstWalkSeconds = PREVIEW_BEFORE_FIRST_WALK_SECONDS,
    walkBreaksCount = PREVIEW_WALK_BREAKS_COUNT,
)

/**
 * Builds realistic 5-kilometer splits (with walking in Km 5) plus a trailing partial split
 * (`Km 6 (0.38)`) for [samplePreviewAnalyzedRun].
 *
 * @return Chronological list of [KilometerSplit] preview fixtures.
 */
private fun buildPreviewKilometerSplits(): List<KilometerSplit> = listOf(
    buildFullPreviewSplit(PREVIEW_SPLIT_1_INDEX, PREVIEW_SPLIT_1_PACE_SEC, PREVIEW_SPLIT_1_AVG_BPM, PREVIEW_SPLIT_1_MAX_BPM, PREVIEW_SPLIT_1_Z2_PCT, PREVIEW_STEADY_CADENCE_SPM, PREVIEW_FULL_PERCENT),
    buildFullPreviewSplit(PREVIEW_SPLIT_2_INDEX, PREVIEW_SPLIT_2_PACE_SEC, PREVIEW_SPLIT_2_AVG_BPM, PREVIEW_SPLIT_2_MAX_BPM, PREVIEW_FULL_PERCENT, PREVIEW_FAST_CADENCE_SPM, PREVIEW_FULL_PERCENT),
    buildFullPreviewSplit(PREVIEW_SPLIT_3_INDEX, PREVIEW_SPLIT_3_PACE_SEC, PREVIEW_SPLIT_3_AVG_BPM, PREVIEW_SPLIT_3_MAX_BPM, PREVIEW_FULL_PERCENT, PREVIEW_STEADY_CADENCE_SPM, PREVIEW_FULL_PERCENT),
    buildFullPreviewSplit(PREVIEW_SPLIT_4_INDEX, PREVIEW_SPLIT_4_PACE_SEC, PREVIEW_SPLIT_4_AVG_BPM, PREVIEW_SPLIT_4_MAX_BPM, PREVIEW_SPLIT_4_Z2_PCT, PREVIEW_LATE_CADENCE_SPM, PREVIEW_SPLIT_4_RUN_PCT),
    buildFullPreviewSplit(PREVIEW_SPLIT_5_INDEX, PREVIEW_SPLIT_5_PACE_SEC, PREVIEW_SPLIT_5_AVG_BPM, PREVIEW_MAX_BPM, PREVIEW_SPLIT_5_Z2_PCT, PREVIEW_WALK_BLEND_CADENCE_SPM, PREVIEW_SPLIT_5_RUN_PCT),
    KilometerSplit(
        kilometerIndex = PREVIEW_SPLIT_6_INDEX,
        distanceMeters = PREVIEW_PARTIAL_SPLIT_METERS,
        durationSeconds = PREVIEW_SPLIT_6_DURATION_SEC,
        paceSecondsPerKm = PREVIEW_AVG_PACE_SEC_PER_KM,
        avgHeartRateBpm = PREVIEW_AVG_BPM,
        maxHeartRateBpm = PREVIEW_SPLIT_6_MAX_BPM,
        inZone2Percent = PREVIEW_SPLIT_6_Z2_PCT,
        avgCadenceSpm = PREVIEW_CLOSING_CADENCE_SPM,
        runningPercent = PREVIEW_SPLIT_6_RUN_PCT,
        isPartialSplit = true,
    ),
)

/**
 * Helper constructing a full 1-kilometer [KilometerSplit] preview row.
 *
 * @param kilometerIndex 1-based kilometer index.
 * @param paceSecondsPerKm Split duration and pace in seconds per kilometer.
 * @param avgBpm Rounded mean heart rate in BPM.
 * @param maxBpm Peak heart rate in BPM.
 * @param inZone2Percent Percentage of split time spent inside Zone 2.
 * @param avgCadenceSpm Mean step cadence in steps per minute.
 * @param runningPercent Percentage of split movement spent running.
 * @return Full-kilometer [KilometerSplit] fixture.
 */
private fun buildFullPreviewSplit(
    kilometerIndex: Int,
    paceSecondsPerKm: Int,
    avgBpm: Int,
    maxBpm: Int,
    inZone2Percent: Int,
    avgCadenceSpm: Int,
    runningPercent: Int,
): KilometerSplit = KilometerSplit(
    kilometerIndex = kilometerIndex,
    distanceMeters = PREVIEW_FULL_SPLIT_METERS,
    durationSeconds = paceSecondsPerKm.toLong(),
    paceSecondsPerKm = paceSecondsPerKm,
    avgHeartRateBpm = avgBpm,
    maxHeartRateBpm = maxBpm,
    inZone2Percent = inZone2Percent,
    avgCadenceSpm = avgCadenceSpm,
    runningPercent = runningPercent,
    isPartialSplit = false,
)

/**
 * Light-mode Pixel phone Compose Preview (`411x891dp`) for [RunDetailScreen].
 */
@Preview(
    name = "Run Detail Screen - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun RunDetailScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            RunDetailScreen(
                run = samplePreviewAnalyzedRun(),
                settings = UserSettings(),
                onBackClick = {},
                onSaveAnnotation = { _, _ -> },
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview (`411x891dp`) for [RunDetailScreen].
 */
@Preview(
    name = "Run Detail Screen - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun RunDetailScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            RunDetailScreen(
                run = samplePreviewAnalyzedRun(),
                settings = UserSettings(),
                onBackClick = {},
                onSaveAnnotation = { _, _ -> },
            )
        }
    }
}
