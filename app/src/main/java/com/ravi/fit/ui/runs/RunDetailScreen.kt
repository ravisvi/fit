package com.ravi.fit.ui.runs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

/** Outer padding around the scrollable Run Detail screen. */
private val ScreenPadding = 16.dp

/** Vertical spacing between cards and sticky header blocks on the Run Detail screen. */
private val SectionSpacing = 12.dp

/** Internal padding inside Run Detail hairline cards. */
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
private val ZoneBarHeight = 12.dp

/** Corner radius for hairline cards on Run Detail. */
private val HairlineCardRadius = 16.dp

/** Hairline border stroke thickness (`1.dp`). */
private val HairlineBorderWidth = 1.dp

/** Zero elevation matching the flat hairline card hierarchy. */
private val ZeroCardElevation = 0.dp

/** Corner radius applied to stacked horizontal bars, segmented controls, and status badges. */
private val PillCornerRadius = 12.dp

/** Corner radius applied to individual segmented tab pills inside the 3-tab control. */
private val SegmentTabCornerRadius = 9.dp

/** Inner padding around the 3-tab segmented control track. */
private val SegmentTrackPadding = 3.dp

/** Horizontal padding inside segmented tab labels. */
private val SegmentTabHorizontalPadding = 6.dp

/** Horizontal padding inside status pills and header tag chip. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside status pills and header tag chip. */
private val PillVerticalPadding = 6.dp

/** Compact vertical padding inside run-walk durability status pills. */
private val CompactPillVerticalPadding = 4.dp

/** Inline icon size inside the header tag dropdown chip. */
private val InlineIconSize = 16.dp

/** Minimum accessible touch target height for interactive chips, tabs, and buttons (`48.dp`). */
private val TouchTargetMinHeight = 48.dp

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

/** Minimum visible text lines for the post-run notes field. */
private const val NOTES_MIN_LINES = 3

/** Maximum visible text lines before scrolling inside the post-run notes field. */
private const val NOTES_MAX_LINES = 5

/** Initial save click counter before the athlete taps `"Save Notes"` in the active session. */
private const val INITIAL_SAVE_CLICK_COUNT = 0

/** Single-line limit for compact tab and header chip labels. */
private const val SINGLE_LINE_LIMIT = 1

/** Subtle alpha applied to hairline inner dividers. */
private const val SUBTLE_DIVIDER_ALPHA = 0.55f

/** Tabular figure font feature setting for aligned KPI numbers. */
private const val TABULAR_FIGURES = "tnum"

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
 * Selectable sections organizing [RunDetailScreen] into a focused 3-tab segmented workspace
 * (`Overview`, `Km Splits`, `AI Coach ✨`) instead of a 7-card vertical scroll wall.
 *
 * @property label Concise tab label rendered inside the segmented control.
 */
enum class RunDetailTab(val label: String) {
    /** Hero scorecard, Zone 2 breakdown, Efficiency/Drift decoupling, Run-vs-Walk durability, and notes. */
    OVERVIEW("Overview"),

    /** Per-kilometer splits table with pace, Avg/Max HR, Zone 2 %, cadence, and Run %. */
    KM_SPLITS("Km Splits"),

    /** Cloud Gemini AI Performance Coach debrief, follow-up deltas, and Q&A thread. */
    AI_COACH("AI Coach ✨"),
}

/**
 * Detailed post-run workspace featuring a sticky header with a single tappable [RunTag] chip and
 * a 3-tab segmented control (`Overview` · `Km Splits` · `AI Coach ✨`), a hairline `2×3` tabular
 * hero scorecard, Zone 2 adherence, `Pa:HR %` cardiac drift, Run-vs-Walk durability, per-km splits,
 * post-run notes, and Cloud Gemini AI Coaching.
 *
 * @param run Fully analyzed Health Connect run session to display.
 * @param settings Active [UserSettings] providing the configured Zone 2 BPM bounds.
 * @param onBackClick Callback invoked when the user taps the top-bar back button.
 * @param onSaveAnnotation Callback invoked to persist an updated [RunTag] and notes string.
 * @param modifier Optional [Modifier] applied to the root container.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param coachContent Optional composable slot rendered inside the `AI Coach ✨` tab.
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
    var selectedTab by rememberSaveable(run.sessionId) { mutableStateOf(RunDetailTab.OVERVIEW) }
    var selectedTag by rememberSaveable(run.sessionId, run.runTag) { mutableStateOf(run.runTag) }
    var notesDraft by rememberSaveable(run.sessionId, run.notes) { mutableStateOf(run.notes) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        RunDetailStickyTopSection(
            run = run,
            selectedTag = selectedTag,
            selectedTab = selectedTab,
            onBackClick = onBackClick,
            onSelectTag = { tag ->
                selectedTag = tag
                onSaveAnnotation(tag, run.notes)
            },
            onSelectTab = { tab -> selectedTab = tab },
            onOpenFeedback = onOpenFeedback,
        )
        Column(
            modifier = Modifier
                .weight(EQUAL_COLUMN_WEIGHT)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .testTag("run_detail_scroll_column"),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            when (selectedTab) {
                RunDetailTab.OVERVIEW -> RunOverviewTabContent(
                    run = run,
                    settings = settings,
                    selectedTag = selectedTag,
                    notesDraft = notesDraft,
                    onNotesDraftChange = { updatedNotes -> notesDraft = updatedNotes },
                    onSaveAnnotation = onSaveAnnotation,
                )
                RunDetailTab.KM_SPLITS -> RunSplitsTabContent(splits = run.splits)
                RunDetailTab.AI_COACH -> RunCoachTabContent(coachContent = coachContent)
            }
        }
    }
}

/**
 * Sticky header section containing back navigation, run title, optional feedback icon, date + single
 * tappable [RunTag] dropdown chip, and the 3-tab [RunDetailSegmentedControl].
 *
 * @param run [AnalyzedRun] providing title and timestamp.
 * @param selectedTag Currently selected [RunTag].
 * @param selectedTab Currently active [RunDetailTab].
 * @param onBackClick Callback invoked when `"run_detail_back_button"` is tapped.
 * @param onSelectTag Callback invoked when a [RunTag] is chosen from the header chip menu.
 * @param onSelectTab Callback invoked when one of the 3 segmented tabs is tapped.
 * @param onOpenFeedback Optional callback opening the global Feedback & Bug Reporter sheet.
 */
@Composable
private fun RunDetailStickyTopSection(
    run: AnalyzedRun,
    selectedTag: RunTag,
    selectedTab: RunDetailTab,
    onBackClick: () -> Unit,
    onSelectTag: (RunTag) -> Unit,
    onSelectTab: (RunDetailTab) -> Unit,
    onOpenFeedback: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ScreenPadding,
                top = ScreenPadding,
                end = ScreenPadding,
                bottom = SectionSpacing,
            ),
        verticalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        RunDetailTopBarRow(
            title = run.displayTitle,
            onBackClick = onBackClick,
            onOpenFeedback = onOpenFeedback,
        )
        RunDateAndTagRow(
            dateLabel = RunFormatters.formatRunDateLabel(run.startTimeEpochMillis),
            selectedTag = selectedTag,
            onSelectTag = onSelectTag,
        )
        RunDetailSegmentedControl(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
        )
    }
}

/**
 * Top bar row pairing the back button, run title, and optional muted feedback trigger.
 *
 * @param title Run session title.
 * @param onBackClick Callback invoked when back is pressed.
 * @param onOpenFeedback Optional callback opening the global feedback reporter sheet.
 */
@Composable
private fun RunDetailTopBarRow(
    title: String,
    onBackClick: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                .testTag("run_detail_back_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Runs",
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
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
 * Sticky sub-row pairing the run date label on the left with a single tappable [RunTag] dropdown
 * chip (`"run_detail_header_tag_chip"`) on the right.
 *
 * @param dateLabel Formatted session date string.
 * @param selectedTag Currently active [RunTag].
 * @param onSelectTag Callback invoked when the user chooses a tag from the dropdown menu.
 */
@Composable
private fun RunDateAndTagRow(
    dateLabel: String,
    selectedTag: RunTag,
    onSelectTag: (RunTag) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        RunTagHeaderChip(
            selectedTag = selectedTag,
            onSelectTag = onSelectTag,
        )
    }
}

/**
 * Single tappable semantic [RunTag] pill opening a dropdown menu of all [RunTag.entries], replacing
 * the duplicate tag chip strips previously rendered below the scorecard and inside notes.
 *
 * @param selectedTag Currently selected [RunTag].
 * @param onSelectTag Callback invoked when a [RunTag] menu item is selected.
 */
@Composable
private fun RunTagHeaderChip(
    selectedTag: RunTag,
    onSelectTag: (RunTag) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val semantic = FitThemeTokens.semanticColors
    val (containerColor, contentColor) = when (selectedTag) {
        RunTag.EASY_Z2, RunTag.NRC_LONG -> semantic.zoneContainer to semantic.onZoneContainer
        RunTag.RECOVERY -> semantic.coachContainer to semantic.onCoachContainer
        RunTag.NRC_SPEED -> semantic.cautionContainer to semantic.onCautionContainer
    }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(PillCornerRadius),
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("run_detail_header_tag_chip"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CompactSpacing),
                modifier = Modifier.padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
            ) {
                Text(
                    text = selectedTag.displayLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = SINGLE_LINE_LIMIT,
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Change run tag",
                    modifier = Modifier.size(InlineIconSize),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            RunTag.entries.forEach { tag ->
                val isSelected = tag == selectedTag
                DropdownMenuItem(
                    text = {
                        Text(
                            text = tag.displayLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = if (isSelected) {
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
                    onClick = {
                        expanded = false
                        onSelectTag(tag)
                    },
                    modifier = Modifier.testTag("run_tag_${tag.name}"),
                )
            }
        }
    }
}

/**
 * Hairline 3-tab segmented control switching between `Overview`, `Km Splits`, and `AI Coach ✨`.
 *
 * @param selectedTab Currently active [RunDetailTab].
 * @param onSelectTab Callback invoked when any tab is clicked.
 */
@Composable
private fun RunDetailSegmentedControl(
    selectedTab: RunDetailTab,
    onSelectTab: (RunDetailTab) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(PillCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(HairlineBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("run_detail_segmented_tabs"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SegmentTrackPadding),
            horizontalArrangement = Arrangement.spacedBy(CompactSpacing),
        ) {
            RunDetailTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    Color.Transparent
                }
                val contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(SegmentTabCornerRadius),
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier
                        .weight(EQUAL_COLUMN_WEIGHT)
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .semantics { selected = isSelected }
                        .testTag("run_detail_tab_${tab.name}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SegmentTabHorizontalPadding),
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = SINGLE_LINE_LIMIT,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * `Overview` tab body rendering the hairline `2×3` hero scorecard, Zone 2 breakdown, aerobic
 * decoupling, optional run-vs-walk durability, and post-run notes card.
 *
 * @param run Active [AnalyzedRun] telemetry.
 * @param settings Active [UserSettings] supplying Zone 2 floor/ceiling BPM.
 * @param selectedTag Currently active [RunTag] persisted alongside notes.
 * @param notesDraft Active draft text inside the notes input.
 * @param onNotesDraftChange Callback updating [notesDraft].
 * @param onSaveAnnotation Callback saving updated `[RunTag]` + notes.
 */
@Composable
private fun RunOverviewTabContent(
    run: AnalyzedRun,
    settings: UserSettings,
    selectedTag: RunTag,
    notesDraft: String,
    onNotesDraftChange: (String) -> Unit,
    onSaveAnnotation: (RunTag, String) -> Unit,
) {
    RunScorecardOverviewCard(run = run)
    Zone2BreakdownCard(run = run, settings = settings)
    AerobicDecouplingCard(run = run)
    if (run.runWalkDurability != null) {
        RunWalkDurabilityCard(durability = run.runWalkDurability)
    }
    RunClassificationAndNotesCard(
        run = run,
        onSaveAnnotation = onSaveAnnotation,
        selectedTag = selectedTag,
        notesDraft = notesDraft,
        onNotesDraftChange = onNotesDraftChange,
    )
}

/**
 * `Km Splits` tab body rendering [PerKilometerSplitsCard] or a calm hairline empty-state card.
 *
 * @param splits Chronological [KilometerSplit] rows recorded for the run.
 */
@Composable
private fun RunSplitsTabContent(splits: List<KilometerSplit>) {
    if (splits.isNotEmpty()) {
        PerKilometerSplitsCard(splits = splits)
    } else {
        HairlineRunDetailCard(modifier = Modifier.testTag("run_splits_empty_card")) {
            Column(
                modifier = Modifier.padding(CardPadding),
                verticalArrangement = Arrangement.spacedBy(CompactSpacing),
            ) {
                Text(
                    text = "No Per-Kilometer Splits",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "This session did not include enough GPS distance or lap data to build kilometer splits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * `AI Coach ✨` tab body hosting [coachContent] or a calm hairline placeholder when omitted.
 *
 * @param coachContent Optional AI Coach composable slot passed by navigation shell.
 */
@Composable
private fun RunCoachTabContent(coachContent: (@Composable () -> Unit)?) {
    if (coachContent != null) {
        coachContent()
    } else {
        HairlineRunDetailCard(modifier = Modifier.testTag("run_coach_unavailable_card")) {
            Column(
                modifier = Modifier.padding(CardPadding),
                verticalArrangement = Arrangement.spacedBy(CompactSpacing),
            ) {
                Text(
                    text = "Gemini AI Performance Coach",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Open this run from the live app to analyze splits, drift, and next-run targets with Gemini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Hairline `2×3` tabular hero scorecard summarizing Duration, Distance, Avg Pace, Avg/Max HR,
 * Avg Cadence, and Elevation Gain in a uniform two-row, three-column grid.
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
    HairlineRunDetailCard(modifier = modifier.testTag("run_hero_scorecard_card")) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            ScorecardThreeColumnRow(
                cells = listOf(
                    "Duration" to RunFormatters.formatDuration(run.durationSeconds),
                    "Distance" to RunFormatters.formatDistanceKm(run.distanceMeters),
                    "Avg Pace" to RunFormatters.formatPaceMinPerKm(run.avgPaceSecondsPerKm),
                ),
            )
            HorizontalDivider(
                thickness = HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            )
            ScorecardThreeColumnRow(
                cells = listOf(
                    "Avg / Max HR" to hrLabel,
                    "Avg Cadence" to formatOverviewCadence(run.avgCadenceSpm),
                    "Elevation" to formatOverviewElevationGain(run.elevationGainMeters),
                ),
            )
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
 * Three-column row inside the `2×3` [RunScorecardOverviewCard] grid.
 *
 * @param cells Ordered list of `(label, value)` metric pairs across the row.
 */
@Composable
private fun ScorecardThreeColumnRow(cells: List<Pair<String, String>>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        cells.forEach { (label, value) ->
            ScorecardMetricCell(
                label = label,
                value = value,
                modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
            )
        }
    }
}

/**
 * Individual tabular label-and-value cell inside [RunScorecardOverviewCard].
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
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = SINGLE_LINE_LIMIT,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Hairline card visualizing time spent below, inside, and above the athlete's Zone 2 BPM window,
 * along with the longest unbroken Zone 2 streak.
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
    HairlineRunDetailCard(modifier = modifier) {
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
            HorizontalDivider(
                thickness = HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            )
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
            textStyle = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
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
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = zoneAccent,
        )
    }
}

/**
 * Hairline card presenting Aerobic Efficiency Factor (`Speed ÷ HR`) and post-warmup first-half vs.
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
    HairlineRunDetailCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Aerobic Efficiency & Decoupling", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Efficiency Factor: ${RunFormatters.formatEfficiencyFactor(run.efficiencyFactor)}",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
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
        HorizontalDivider(
            thickness = HairlineBorderWidth,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
        )
        Text(
            text = "Pa:HR Drift = ${RunFormatters.formatDriftPercent(drift.driftPercent)}",
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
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
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
        )
        Text(
            text = "$avgBpm BPM • EF ${RunFormatters.formatEfficiencyFactor(halfEf)}",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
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
 * Hairline card visualizing session-level run-vs-walk durability, opening continuous run streak
 * before the first walk break, walk-break count, and next-run progression guidance.
 *
 * @param durability [RunWalkDurability] telemetry computed from speed and cadence streams.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun RunWalkDurabilityCard(
    durability: RunWalkDurability,
    modifier: Modifier = Modifier,
) {
    HairlineRunDetailCard(modifier = modifier.testTag("run_walk_durability_card")) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            RunWalkDurabilityHeader(durability = durability)
            RunWalkStackedBar(durability = durability)
            RunWalkMetricsColumns(durability = durability)
            HorizontalDivider(
                thickness = HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            )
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
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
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
 * Hairline per-kilometer splits table card displaying split label (+ cadence), pace, Avg/Max HR
 * & Zone 2 share, and running percentage for every recorded kilometer segment.
 *
 * @param splits Ordered list of [KilometerSplit] rows to render.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun PerKilometerSplitsCard(
    splits: List<KilometerSplit>,
    modifier: Modifier = Modifier,
) {
    HairlineRunDetailCard(modifier = modifier.testTag("run_splits_card")) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Per-Kilometer Splits", style = MaterialTheme.typography.titleLarge)
            SplitsTableHeaderRow()
            HorizontalDivider(
                thickness = HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SUBTLE_DIVIDER_ALPHA),
            )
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
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            modifier = Modifier.weight(SPLIT_PACE_WEIGHT),
        )
        SplitHeartRateCell(split = split, modifier = Modifier.weight(SPLIT_HR_Z2_WEIGHT))
        Text(
            text = "${split.runningPercent}%",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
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
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = formatSplitZone2Label(split),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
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
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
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
 * Hairline post-run notes card letting the athlete save qualitative / NRC Guided Run notes with
 * explicit keyboard dismissal and save-state feedback. Tag classification lives in the sticky
 * header chip (`RunTagHeaderChip`) to eliminate duplicate tag selectors.
 *
 * @param run [AnalyzedRun] providing initial [AnalyzedRun.runTag] and [AnalyzedRun.notes] state.
 * @param onSaveAnnotation Callback invoked when `"Save Notes"` is tapped.
 * @param modifier Optional [Modifier] applied to the card container.
 * @param selectedTag Optional lifted [RunTag] selection shared with the sticky header chip.
 * @param onSelectedTagChange Retained for binary compatibility with external callers.
 * @param notesDraft Optional lifted notes text draft shared across the screen.
 * @param onNotesDraftChange Optional callback updating lifted [notesDraft] state.
 */
@Composable
fun RunClassificationAndNotesCard(
    run: AnalyzedRun,
    onSaveAnnotation: (RunTag, String) -> Unit,
    modifier: Modifier = Modifier,
    selectedTag: RunTag? = null,
    @Suppress("UNUSED_PARAMETER") onSelectedTagChange: ((RunTag) -> Unit)? = null,
    notesDraft: String? = null,
    onNotesDraftChange: ((String) -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    var internalNotesDraft by rememberSaveable(run.sessionId, run.notes) { mutableStateOf(run.notes) }
    var saveClickCount by rememberSaveable(run.sessionId) { mutableIntStateOf(INITIAL_SAVE_CLICK_COUNT) }
    val activeTag = selectedTag ?: run.runTag
    val activeNotes = notesDraft ?: internalNotesDraft
    val feedback = resolveNotesSaveFeedback(run, activeTag, activeNotes, saveClickCount)
    HairlineRunDetailCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Post-Run Notes", style = MaterialTheme.typography.titleLarge)
            RunNotesEditorSection(
                notesDraft = activeNotes,
                feedback = feedback,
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
}

/**
 * Derived save-feedback flags governing inline status copy and button text in [RunClassificationAndNotesCard].
 *
 * @property hasUnsavedNotes `true` when draft notes diverge from persisted [AnalyzedRun] state.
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
 * @param selectedTag Currently selected [RunTag] for the session.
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
                .defaultMinSize(minHeight = TouchTargetMinHeight)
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
 * Reusable flat hairline card container (`1.dp` `outlineVariant` border, `0.dp` elevation).
 *
 * @param modifier Optional [Modifier] applied to the card.
 * @param content Inner composable hierarchy.
 */
@Composable
private fun HairlineRunDetailCard(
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
