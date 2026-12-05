package com.ravi.fit.ui.today

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.hybrid.WeeklyHybridSnapshot
import com.ravi.fit.domain.hybrid.WeeklySnapshotAggregator
import com.ravi.fit.domain.hybrid.WeeklySnapshotPeriod
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private val SheetPad = 16.dp
private val SectionGap = 10.dp
private val InlineGap = 8.dp
private val CardMaxW = 288.dp
private val MinTouchH = 48.dp
private const val CARD_ASPECT = 0.8f
private const val WRAPPED_BG_HEX = 0xFF0B0E14.toInt()
private const val WRAPPED_CARD_HEX = 0xFF151B26.toInt()
private const val WRAPPED_TILE_HEX = 0xFF1E2636.toInt()
private const val WRAPPED_BORDER_HEX = 0xFF263042.toInt()
private const val WRAPPED_TEXT_HEX = 0xFFF1F5F9.toInt()
private const val WRAPPED_MUTED_HEX = 0xFF94A3B8.toInt()
private const val EMERALD_HEX = 0xFF34D399.toInt()
private const val COBALT_HEX = 0xFF60A5FA.toInt()
private const val AMBER_HEX = 0xFFFBBF24.toInt()
private const val CORAL_HEX = 0xFFF87171.toInt()

/** Payload emitted when sharing weekly Wrapped PNG cards. @property uris FileProvider URIs. @property captionText Summary text. @property isMultiple Multi-image share flag. */
data class WeeklySnapshotSharePayload(val uris: List<Uri>, val captionText: String, val isMultiple: Boolean)

/**
 * Presentation spec unifying the interactive Compose pager card and exported `1080×1350` PNG.
 * @property fileSlug Short filename token. @property kicker Uppercase header tag. @property dateRange Mon–Sun span.
 * @property heroValue Headline metric. @property heroSubtitle Headline subtitle. @property accentArgb Accent ARGB hex.
 * @property tiles Compact label/value tiles. @property highlights Optional top lift rows. @property footerNote Takeaway text. @property ringProgress Optional arc fraction.
 */
data class WrappedCardSpec(
    val fileSlug: String, val kicker: String, val dateRange: String, val heroValue: String, val heroSubtitle: String,
    val accentArgb: Int, val tiles: List<Pair<String, String>>, val highlights: List<String> = emptyList(),
    val footerNote: String, val ringProgress: Float? = null,
)

/** Maps [snapshot] into 3 Wrapped [WrappedCardSpec] story cards. @param snapshot Weekly hybrid snapshot. */
fun buildWrappedCardSpecs(snapshot: WeeklyHybridSnapshot): List<WrappedCardSpec> {
    val c = snapshot.consistency; val a = snapshot.aerobic; val s = snapshot.strength
    val ring = if (c.weeklyGoalSessions > 0) (c.completedWorkouts.toFloat() / c.weeklyGoalSessions).coerceIn(0f, 1f) else 0f
    val card1 = WrappedCardSpec(
        "consistency", "WEEK WRAPPED", c.isoDateRangeLabel, "${c.completedWorkouts} / ${c.weeklyGoalSessions}",
        "${c.adherencePercent}% Goal Hit · ${c.consecutiveGoalWeeks}w Streak", EMERALD_HEX,
        listOf("Runs" to "${c.runCount} sessions", "Strength" to "${c.strengthCount} sessions", "Active Time" to "${c.totalActiveMinutes} min", "Gate Streak" to "${c.consecutiveGoalWeeks} / ${c.gateTargetWeeks} wks"),
        footerNote = if (c.completedWorkouts >= c.weeklyGoalSessions) "Weekly hybrid target locked in. Ready for trainer check-in." else "${(c.weeklyGoalSessions - c.completedWorkouts).coerceAtLeast(0)} workout(s) remaining this week.",
        ringProgress = ring,
    )
    val card2 = if (a.runCount == 0) {
        WrappedCardSpec("aerobic", "AEROBIC ENGINE", c.isoDateRangeLabel, "0 Runs", "Zone 2 target: ${a.zone2WindowLabel}", COBALT_HEX,
            listOf("Distance" to "0.0 km", "Zone 2 Time" to "0 min", "Efficiency" to "--", "Durability" to "--"),
            footerNote = "Sync a Fitbit / Health Connect run to populate Zone 2, EF & cardiac drift.")
    } else {
        val dist = String.format(Locale.US, "%.1f km", a.totalDistanceKm)
        val ef = RunFormatters.formatEfficiencyFactor(a.meanEfficiencyFactor)
        val runPct = a.meanRunningPercent?.let { "$it% Run" } ?: "--"
        val drift = RunFormatters.formatDriftPercent(a.meanDriftPercent)
        WrappedCardSpec("aerobic", "AEROBIC ENGINE", c.isoDateRangeLabel, "${a.zone2PercentOfTracked}% Z2",
            "$dist across ${a.runCount} run(s) · ${RunFormatters.formatDuration(a.totalDurationSeconds)}", COBALT_HEX,
            listOf("Zone 2 Time" to "${a.totalZone2Minutes} min", "Mean EF" to ef, "Durability" to runPct, "Best Z2 / Drift" to "${a.bestContinuousZone2Minutes}m · $drift"),
            footerNote = "Window ${a.zone2WindowLabel} · Continuous aerobic durability check.")
    }
    val sAccent = if (s.readinessNote.startsWith("Recovery")) CORAL_HEX else AMBER_HEX
    val card3 = if (s.sessionCount == 0) {
        WrappedCardSpec("strength", "STRENGTH & OVERLOAD", c.isoDateRangeLabel, "0 Lifts", "No completed strength sessions this week", sAccent,
            listOf("Working Sets" to "0 sets", "Total Volume" to "0 lb"), footerNote = s.readinessNote)
    } else {
        WrappedCardSpec("strength", "STRENGTH & OVERLOAD", c.isoDateRangeLabel, "${WeeklySnapshotAggregator.formatWholeOrHalfLbs(s.totalVolumeLbs)} lb",
            "${s.sessionCount} session(s) · ${s.totalWorkingSets} working sets", sAccent,
            listOf("Sessions" to "${s.sessionCount} logged", "Total Sets" to "${s.totalWorkingSets} sets"),
            highlights = s.topHighlights.map { "${it.exerciseName} — ${it.bestSetSummary}" }, footerNote = s.readinessNote)
    }
    return listOf(card1, card2, card3)
}

/** Deterministic `Bitmap`/`Canvas` renderer exporting Wrapped PNGs via `FileProvider`. */
object WeeklySnapshotCardRenderer {
    private const val WIDTH_PX = 1080
    private const val HEIGHT_PX = 1350
    private const val MARGIN_PX = 72f
    private const val TILE_GAP_PX = 20f
    private const val MAX_CACHE_FILES = 12
    private const val CACHE_DIR = "weekly_snapshots"
    private const val PROVIDER_SUFFIX = ".feedback.fileprovider"

    /** Renders [spec] into a `1080×1350` ARGB_8888 [Bitmap]. @param spec Card specification. */
    fun renderCardBitmap(spec: WrappedCardSpec): Bitmap =
        Bitmap.createBitmap(WIDTH_PX, HEIGHT_PX, Bitmap.Config.ARGB_8888).also { drawCard(Canvas(it), spec) }

    /** Exports [specs] to `cacheDir/weekly_snapshots/`, prunes old files, and returns `FileProvider` URIs. @param context Context. @param periodLabel Period slug. @param specs Cards. */
    fun exportCardsToCacheUris(context: Context, periodLabel: String, specs: List<WrappedCardSpec>): List<Uri> {
        val app = context.applicationContext ?: context
        val dir = File(app.cacheDir, CACHE_DIR).apply { mkdirs() }
        dir.listFiles()?.sortedByDescending(File::lastModified)?.drop(MAX_CACHE_FILES)?.forEach(File::delete)
        val stamp = System.currentTimeMillis()
        val authority = "${app.packageName}$PROVIDER_SUFFIX"
        return specs.mapNotNull { spec ->
            runCatching {
                val out = File(dir, "simplyfit_${periodLabel}_${spec.fileSlug}_$stamp.png")
                val bmp = renderCardBitmap(spec)
                try { FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { bmp.recycle() }
                FileProvider.getUriForFile(app, authority, out)
            }.getOrNull()
        }
    }

    /** Launches Android share chooser for [payload]. @param context Context. @param payload URIs and caption. */
    fun launchSystemShare(context: Context, payload: WeeklySnapshotSharePayload) {
        if (payload.uris.isEmpty()) return
        val action = if (payload.isMultiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
        val intent = Intent(action).apply {
            type = "image/png"; putExtra(Intent.EXTRA_TEXT, payload.captionText)
            if (payload.isMultiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(payload.uris))
            else putExtra(Intent.EXTRA_STREAM, payload.uris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val clip = ClipData.newUri(context.contentResolver, "SimplyFit Weekly Snapshot", payload.uris.first())
            payload.uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            clipData = clip
        }
        val chooser = Intent.createChooser(intent, "Share Weekly Snapshot")
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    /** Draws [spec] onto [canvas]. @param canvas Target canvas. @param spec Card data. */
    private fun drawCard(canvas: Canvas, spec: WrappedCardSpec) {
        canvas.drawColor(WRAPPED_BG_HEX)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WRAPPED_CARD_HEX }
        val cardRect = RectF(44f, 44f, WIDTH_PX - 44f, HEIGHT_PX - 44f)
        canvas.drawRoundRect(cardRect, 36f, 36f, fill)
        canvas.drawRoundRect(cardRect, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = WRAPPED_BORDER_HEX })
        fill.color = spec.accentArgb
        canvas.drawRoundRect(RectF(MARGIN_PX, 84f, 200f, 94f), 5f, 5f, fill)
        canvas.drawText(spec.kicker, MARGIN_PX, 152f, textPaint(28f, spec.accentArgb, true))
        canvas.drawText(spec.dateRange, MARGIN_PX, 198f, textPaint(30f, WRAPPED_MUTED_HEX, false))
        spec.ringProgress?.let { drawRing(canvas, it, spec.accentArgb) }
        drawEllipsized(canvas, spec.heroValue, MARGIN_PX, 355f, 760f, textPaint(102f, WRAPPED_TEXT_HEX, true))
        drawEllipsized(canvas, spec.heroSubtitle, MARGIN_PX, 412f, 936f, textPaint(34f, WRAPPED_MUTED_HEX, false))
        var y = drawTiles(canvas, spec.tiles, 478f, spec.accentArgb)
        if (spec.highlights.isNotEmpty()) y = drawHighlights(canvas, spec.highlights, y + 12f, spec.accentArgb)
        drawWrapped(canvas, spec.footerNote, MARGIN_PX, maxOf(y + 42f, 1140f), 936f, 38f, textPaint(28f, WRAPPED_MUTED_HEX, false))
        canvas.drawText("SimplyFit · Hybrid Week Wrapped", MARGIN_PX, 1265f, textPaint(26f, spec.accentArgb, true))
    }

    /** Draws Card 1 progress ring. @param canvas Target canvas. @param progress Fraction. @param accent Color. */
    private fun drawRing(canvas: Canvas, progress: Float, accent: Int) {
        val box = RectF(860f, 116f, 996f, 252f)
        canvas.drawArc(box, 0f, 360f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 18f; color = WRAPPED_BORDER_HEX })
        if (progress > 0f) canvas.drawArc(box, -90f, 360f * progress, false, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 18f; strokeCap = Paint.Cap.ROUND; color = accent })
    }

    /** Draws 2-column metric tiles and returns bottom Y. @param canvas Canvas. @param tiles Tiles. @param startY Top Y. @param accent Accent. */
    private fun drawTiles(canvas: Canvas, tiles: List<Pair<String, String>>, startY: Float, accent: Int): Float {
        val colW = (WIDTH_PX - MARGIN_PX * 2 - TILE_GAP_PX) / 2f
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WRAPPED_TILE_HEX }
        val labelPaint = textPaint(26f, WRAPPED_MUTED_HEX, false)
        val valuePaint = textPaint(40f, WRAPPED_TEXT_HEX, true)
        var maxB = startY
        tiles.forEachIndexed { idx, (label, value) ->
            val left = MARGIN_PX + (idx % 2) * (colW + TILE_GAP_PX); val top = startY + (idx / 2) * (166f + TILE_GAP_PX)
            val rect = RectF(left, top, left + colW, top + 166f)
            canvas.drawRoundRect(rect, 24f, 24f, tilePaint); canvas.drawText(label, left + 28f, top + 56f, labelPaint)
            valuePaint.color = if (idx == 0) accent else WRAPPED_TEXT_HEX
            drawEllipsized(canvas, value, left + 28f, top + 118f, colW - 56f, valuePaint); maxB = maxOf(maxB, rect.bottom)
        }
        return maxB
    }

    /** Draws top strength lift rows. @param canvas Canvas. @param rows Lift rows. @param startY Top Y. @param accent Accent. */
    private fun drawHighlights(canvas: Canvas, rows: List<String>, startY: Float, accent: Int): Float {
        var y = startY + 34f; canvas.drawText("TOP LIFTS", MARGIN_PX, y, textPaint(26f, accent, true)); y += 48f
        val rowPaint = textPaint(30f, WRAPPED_TEXT_HEX, false)
        rows.forEach { drawEllipsized(canvas, "• $it", MARGIN_PX, y, 936f, rowPaint); y += 46f }
        return y
    }

    /** Builds text [Paint]. @param size Text px. @param color ARGB. @param bold Bold flag. */
    private fun textPaint(size: Float, color: Int, bold: Boolean): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    /** Draws a single ellipsized line inside [maxW]. @param canvas Canvas. @param text Text. @param x X. @param y Y. @param maxW Max width. @param paint Paint. */
    private fun drawEllipsized(canvas: Canvas, text: String, x: Float, y: Float, maxW: Float, paint: Paint) {
        val out = if (paint.measureText(text) <= maxW) text else text.take(paint.breakText(text, true, maxW - paint.measureText("…"), null).coerceAtLeast(1)) + "…"
        canvas.drawText(out, x, y, paint)
    }

    /** Draws up to 2 wrapped lines. @param canvas Canvas. @param text Text. @param x X. @param y Start Y. @param maxW Width. @param lineH Line height. @param paint Paint. */
    private fun drawWrapped(canvas: Canvas, text: String, x: Float, y: Float, maxW: Float, lineH: Float, paint: Paint) {
        val n = paint.breakText(text, true, maxW, null); canvas.drawText(text.take(n), x, y, paint)
        val rest = text.drop(n).trimStart(); if (rest.isNotEmpty()) drawEllipsized(canvas, rest, x, y + lineH, maxW, paint)
    }
}

/**
 * Interactive [ModalBottomSheet] displaying 3 swipeable Spotify-Wrapped-style trainer snapshot cards
 * for `"This Week"` and `"Last Week"`, plus 1-tap PNG sharing (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
 * @param runs Analyzed Health Connect runs. @param completedStrengthSessions Completed Room strength sessions.
 * @param settings Active [UserSettings]. @param clockMillis Clock provider returning UTC epoch millis.
 * @param onDismiss Callback closing the sheet. @param onSharePayload Optional share override for tests.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklySnapshotSheet(
    runs: List<AnalyzedRun>,
    completedStrengthSessions: List<CompletedStrengthWorkoutSummary>,
    settings: UserSettings,
    clockMillis: () -> Long,
    onDismiss: () -> Unit,
    onSharePayload: ((WeeklySnapshotSharePayload) -> Unit)? = null,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedPeriod by rememberSaveable { mutableStateOf(WeeklySnapshotPeriod.THIS_WEEK) }
    val snapshot = remember(runs, completedStrengthSessions, settings, selectedPeriod) {
        WeeklySnapshotAggregator.buildSnapshot(runs, completedStrengthSessions, settings, selectedPeriod, clockMillis())
    }
    val cardSpecs = remember(snapshot) { buildWrappedCardSpecs(snapshot) }
    val pagerState = rememberPagerState(pageCount = { cardSpecs.size })
    val dispatchShare: (List<WrappedCardSpec>, Boolean) -> Unit = { specsToExport, isMultiple ->
        val uris = WeeklySnapshotCardRenderer.exportCardsToCacheUris(context, selectedPeriod.name.lowercase(Locale.US), specsToExport)
        val payload = WeeklySnapshotSharePayload(uris, snapshot.trainerShareCaption, isMultiple)
        if (onSharePayload != null) onSharePayload(payload) else WeeklySnapshotCardRenderer.launchSystemShare(context, payload)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = Modifier.testTag("weekly_snapshot_sheet")) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = SheetPad).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(SectionGap)) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SectionGap), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Weekly Trainer Snapshot", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = MinTouchH).testTag("weekly_snapshot_close_button")) { Text("Close") }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
                    WeeklySnapshotPeriod.entries.forEach { period ->
                        val tag = if (period == WeeklySnapshotPeriod.THIS_WEEK) "weekly_snapshot_period_this_week" else "weekly_snapshot_period_last_week"
                        FilterChip(selected = selectedPeriod == period, onClick = { selectedPeriod = period }, label = { Text(period.label, maxLines = 1) }, modifier = Modifier.defaultMinSize(minHeight = MinTouchH).testTag(tag))
                    }
                }
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().testTag("weekly_snapshot_pager")) { page ->
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { WrappedStoryCardPreview(spec = cardSpecs[page]) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val activeAccent = Color(cardSpecs[pagerState.currentPage].accentArgb)
                    repeat(cardSpecs.size) { idx ->
                        val active = idx == pagerState.currentPage
                        Box(modifier = Modifier.height(8.dp).widthIn(min = if (active) 20.dp else 8.dp).clip(CircleShape).background(if (active) activeAccent else MaterialTheme.colorScheme.outlineVariant))
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineGap)) {
                OutlinedButton(
                    onClick = { dispatchShare(listOf(cardSpecs[pagerState.currentPage]), false) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = MinTouchH).testTag("weekly_snapshot_share_card_button"),
                ) { Text("Share Card", maxLines = 1) }
                Button(
                    onClick = { dispatchShare(cardSpecs, true) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = MinTouchH).testTag("weekly_snapshot_share_all_button"),
                ) { Text("Share All (3)", maxLines = 1) }
            }
        }
    }
}

/** Compose representation of [WrappedCardSpec] mirroring the deterministic `1080×1350` PNG card. @param spec Card spec. */
@Composable
private fun WrappedStoryCardPreview(spec: WrappedCardSpec) {
    val accent = Color(spec.accentArgb); val tileColor = Color(WRAPPED_TILE_HEX); val borderColor = Color(WRAPPED_BORDER_HEX)
    val ink = Color(WRAPPED_TEXT_HEX); val muted = Color(WRAPPED_MUTED_HEX)
    Column(
        modifier = Modifier.widthIn(max = CardMaxW).fillMaxWidth().aspectRatio(CARD_ASPECT).clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.14f), Color(WRAPPED_CARD_HEX), Color(WRAPPED_BG_HEX))))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp)).padding(14.dp).testTag("wrapped_card_${spec.fileSlug}"),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(spec.kicker, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = accent)
                Text(spec.dateRange, style = MaterialTheme.typography.bodySmall, color = muted)
            }
            spec.ringProgress?.let { progress ->
                Canvas(modifier = Modifier.size(34.dp)) {
                    val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(borderColor, 0f, 360f, false, style = stroke)
                    if (progress > 0f) drawArc(accent, -90f, 360f * progress, false, style = stroke)
                }
            }
        }
        Column {
            Text(spec.heroValue, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(spec.heroSubtitle, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            spec.tiles.chunked(2).forEach { rowTiles ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowTiles.forEachIndexed { colIndex, (label, value) ->
                        Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(tileColor).padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (colIndex == 0) accent else ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (spec.highlights.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                spec.highlights.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        Column {
            Text(spec.footerNote, style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(3.dp))
            Text("SimplyFit · Hybrid Week Wrapped", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

/** Dark-mode Compose Preview of the Emerald Week Wrapped story card. */
@Preview(showBackground = true)
@Composable
private fun WrappedStoryCardPreviewDark() {
    FitTheme(darkTheme = true) {
        Surface {
            val sample = WeeklySnapshotAggregator.buildSnapshot(emptyList(), emptyList(), UserSettings(weeklyGoalSessions = 4), WeeklySnapshotPeriod.THIS_WEEK, 1_795_530_600_000L)
            WrappedStoryCardPreview(spec = buildWrappedCardSpecs(sample).first())
        }
    }
}
