package com.ravi.fit.ui.runs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.ui.theme.FitTheme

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

/** Height of the 3-segment Zone 2 stacked horizontal bar. */
private val ZoneBarHeight = 14.dp

/** Corner radius applied to the Zone 2 bar and status badges. */
private val PillCornerRadius = 8.dp

/** Horizontal padding inside status pills and tag buttons. */
private val PillHorizontalPadding = 10.dp

/** Vertical padding inside status pills and tag buttons. */
private val PillVerticalPadding = 8.dp

/** Equal flex weight for columns sharing a horizontal row. */
private const val EQUAL_COLUMN_WEIGHT = 1f

/** Number of columns per row in the RunTag classification grid. */
private const val TAG_GRID_COLUMNS = 2

/** Minimum visible text lines for the post-run notes field. */
private const val NOTES_MIN_LINES = 3

/** Maximum visible text lines before scrolling inside the post-run notes field. */
private const val NOTES_MAX_LINES = 5

/** Placeholder string rendered when heart-rate telemetry is unavailable. */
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

/**
 * Detailed post-run scorecard displaying sensor overview metrics, Zone 2 adherence breakdown,
 * Efficiency Factor and `Pa:HR %` cardiac drift decoupling, and 80/20 run tag + notes editing.
 *
 * @param run Fully analyzed Health Connect run session to display.
 * @param settings Active [UserSettings] providing the configured Zone 2 BPM bounds.
 * @param onBackClick Callback invoked when the user taps the top-bar back button.
 * @param onSaveAnnotation Callback invoked to persist an updated [RunTag] and notes string.
 * @param modifier Optional [Modifier] applied to the scrollable root container.
 */
@Composable
fun RunDetailScreen(
    run: AnalyzedRun,
    settings: UserSettings,
    onBackClick: () -> Unit,
    onSaveAnnotation: (RunTag, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding)
            .testTag("run_detail_scroll_column"),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        RunDetailHeader(run = run, onBackClick = onBackClick)
        RunScorecardOverviewCard(run = run)
        Zone2BreakdownCard(run = run, settings = settings)
        AerobicDecouplingCard(run = run)
        RunClassificationAndNotesCard(
            run = run,
            onSaveAnnotation = onSaveAnnotation,
        )
    }
}

/**
 * Top bar pairing the back action button with the run's display title and formatted date.
 *
 * @param run [AnalyzedRun] supplying the session title and start timestamp.
 * @param onBackClick Callback invoked when `"run_detail_back_button"` is tapped.
 */
@Composable
private fun RunDetailHeader(
    run: AnalyzedRun,
    onBackClick: () -> Unit,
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
    }
}

/**
 * Overview scorecard summarizing total duration, distance, average pace, and average/max BPM.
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
        }
    }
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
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
            ZoneBarSegment(MaterialTheme.colorScheme.primary, Modifier.weight(inZone2Percent.toFloat()))
        }
        if (abovePercent > 0) {
            ZoneBarSegment(MaterialTheme.colorScheme.error, Modifier.weight(abovePercent.toFloat()))
        }
    }
}

/**
 * Colored rectangular segment inside [ZoneStackedBar].
 *
 * @param color Fill [Color] representing the heart-rate zone bucket.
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
 * Three-column summary displaying Below, In Zone 2 (`%`), and Above durations.
 *
 * @param zoneBreakdown [ZoneBreakdown] supplying seconds and integer percentages per bucket.
 */
@Composable
private fun ZoneMetricsColumns(zoneBreakdown: ZoneBreakdown) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        ZoneMetricColumnItem(
            title = "Below",
            durationLabel = RunFormatters.formatDuration(zoneBreakdown.belowZoneSeconds),
            detailLabel = "${zoneBreakdown.belowZonePercent}%",
            accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        ZoneMetricColumnItem(
            title = "In Zone 2 (${zoneBreakdown.inZone2Percent}%)",
            durationLabel = RunFormatters.formatDuration(zoneBreakdown.inZone2Seconds),
            detailLabel = "Aerobic Target",
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        ZoneMetricColumnItem(
            title = "Above",
            durationLabel = RunFormatters.formatDuration(zoneBreakdown.aboveZoneSeconds),
            detailLabel = "${zoneBreakdown.aboveZonePercent}%",
            accentColor = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
    }
}

/**
 * Single column item inside [ZoneMetricsColumns].
 *
 * @param title Bucket header label.
 * @param durationLabel Formatted `mm:ss` / `h:mm:ss` time spent in the bucket.
 * @param detailLabel Supporting percentage or target caption.
 * @param accentColor Highlight [Color] applied to [title].
 * @param modifier [Modifier] controlling equal column width.
 */
@Composable
private fun ZoneMetricColumnItem(
    title: String,
    durationLabel: String,
    detailLabel: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CompactSpacing),
    ) {
        Text(text = title, style = MaterialTheme.typography.labelMedium, color = accentColor)
        Text(text = durationLabel, style = MaterialTheme.typography.titleMedium)
        Text(
            text = detailLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Footer row inside [Zone2BreakdownCard] highlighting the longest unbroken Zone 2 streak.
 *
 * @param longestContinuousZone2Seconds Longest consecutive Zone 2 duration in seconds.
 */
@Composable
private fun LongestZone2StreakRow(longestContinuousZone2Seconds: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        Icon(
            imageVector = Icons.Default.Favorite,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Longest Continuous Zone 2",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(EQUAL_COLUMN_WEIGHT),
        )
        Text(
            text = RunFormatters.formatDuration(longestContinuousZone2Seconds),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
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
    val scheme = MaterialTheme.colorScheme
    val containerColor = if (isAerobicallyStable) scheme.primaryContainer else scheme.errorContainer
    val contentColor = if (isAerobicallyStable) scheme.onPrimaryContainer else scheme.onErrorContainer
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
 * Card letting the athlete classify the run with a 2×2 [RunTag] grid and save qualitative
 * post-run / NRC Guided Run notes.
 *
 * @param run [AnalyzedRun] providing initial [AnalyzedRun.runTag] and [AnalyzedRun.notes] state.
 * @param onSaveAnnotation Callback invoked when a [RunTag] is selected or `"Save Notes"` is tapped.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun RunClassificationAndNotesCard(
    run: AnalyzedRun,
    onSaveAnnotation: (RunTag, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTag by rememberSaveable(run.sessionId, run.runTag) { mutableStateOf(run.runTag) }
    var notesDraft by rememberSaveable(run.sessionId, run.notes) { mutableStateOf(run.notes) }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "80/20 Run Classification & Notes", style = MaterialTheme.typography.titleLarge)
            RunTagSelectionGrid(
                selectedTag = selectedTag,
                onSelectTag = { tag ->
                    selectedTag = tag
                    onSaveAnnotation(tag, notesDraft)
                },
            )
            RunNotesEditorSection(
                notesDraft = notesDraft,
                onNotesChange = { updated -> notesDraft = updated },
                onSaveClick = { onSaveAnnotation(selectedTag, notesDraft) },
            )
        }
    }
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
 * Multi-line notes input field (`"run_notes_input"`) and full-width `"Save Notes"` button
 * (`"save_run_notes_button"`).
 *
 * @param notesDraft Current unsaved or saved notes text in the input field.
 * @param onNotesChange Callback invoked whenever the user edits the text field.
 * @param onSaveClick Callback invoked when the `"Save Notes"` button is tapped.
 */
@Composable
private fun RunNotesEditorSection(
    notesDraft: String,
    onNotesChange: (String) -> Unit,
    onSaveClick: () -> Unit,
) {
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
        Button(
            onClick = onSaveClick,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_run_notes_button"),
        ) {
            Text(text = "Save Notes")
        }
    }
}

/**
 * Builds a realistic 38-minute Zone 2 [AnalyzedRun] fixture for Pixel phone Compose Previews.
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
    cardiacDrift = CardiacDriftResult(
        firstHalfEf = PREVIEW_FIRST_HALF_EF,
        secondHalfEf = PREVIEW_SECOND_HALF_EF,
        firstHalfAvgBpm = PREVIEW_FIRST_HALF_BPM,
        secondHalfAvgBpm = PREVIEW_SECOND_HALF_BPM,
        firstHalfPaceSecondsPerKm = PREVIEW_FIRST_HALF_PACE_SEC,
        secondHalfPaceSecondsPerKm = PREVIEW_SECOND_HALF_PACE_SEC,
        driftPercent = PREVIEW_DRIFT_PERCENT,
        isAerobicallyStable = true,
    ),
    longestContinuousZone2Seconds = PREVIEW_LONGEST_Z2_STREAK_SECONDS,
    runTag = RunTag.EASY_Z2,
    notes = "NRC 35-Min Easy Run with Coach Bennett — steady cadence, conversational breathing.",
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
