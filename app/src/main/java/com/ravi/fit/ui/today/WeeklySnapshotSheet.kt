package com.ravi.fit.ui.today

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.hybrid.WeeklyAerobicCardData
import com.ravi.fit.domain.hybrid.WeeklyConsistencyCardData
import com.ravi.fit.domain.hybrid.WeeklyHybridSnapshot
import com.ravi.fit.domain.hybrid.WeeklyLowerBodyReadiness
import com.ravi.fit.domain.hybrid.WeeklySessionExerciseBreakdown
import com.ravi.fit.domain.hybrid.WeeklySnapshotAggregator
import com.ravi.fit.domain.hybrid.WeeklySnapshotPeriod
import com.ravi.fit.domain.hybrid.WeeklyStrengthCardData
import com.ravi.fit.domain.hybrid.WeeklyStrengthSessionBreakdown
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.ui.theme.FitTheme
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private val SheetPad = 16.dp
private val SectionGap = 10.dp
private val InlineGap = 8.dp
private val StoryCardMaxW = 316.dp
private val BriefCardMaxW = 396.dp
private val MinTouchH = 48.dp
private const val STORY_CARD_MIN_HEIGHT_DP = 376
private const val MAX_EXERCISES_PER_STORY_CARD = 10

private const val AURORA_OBSIDIAN_HEX = 0xFF0B0E14.toInt()
private const val AURORA_BENTO_HEX = 0xD9131A26.toInt()
private const val AURORA_TILE_HEX = 0xCC1A2333.toInt()
private const val AURORA_HAIRLINE_HEX = 0xFF2A364B.toInt()
private const val AURORA_DIVIDER_HEX = 0xFF1F2A3C.toInt()
private const val AURORA_TEXT_HEX = 0xFFF8FAFC.toInt()
private const val AURORA_MUTED_HEX = 0xFF94A3B8.toInt()
private const val AURORA_ACCESSORY_INK_HEX = 0xFFE2E8F0.toInt()
private const val EMERALD_HEX = 0xFF34D399.toInt()
private const val COBALT_HEX = 0xFF60A5FA.toInt()
private const val AMBER_HEX = 0xFFFBBF24.toInt()
private const val CORAL_HEX = 0xFFF87171.toInt()
private const val FONT_FEATURE_TABULAR = "tnum"

/**
 * Presentation and export format selector for [WeeklySnapshotSheet].
 *
 * @property label Human-readable filter chip label.
 */
enum class WeeklySnapshotFormat(val label: String) {
    /** Single dynamically-sized calibration brief holding readiness, aerobic metrics, and every logged exercise. */
    TRAINER_BRIEF("Trainer Brief (1 Card)"),

    /** Swipeable 4:5 story deck with dedicated per-session strength cards so zero accessories truncate. */
    STORY_DECK("Story Deck"),
}

/**
 * Payload emitted when sharing weekly Kinetic Aurora PNG card(s).
 *
 * @property uris `FileProvider` content URIs ready for `ACTION_SEND` or `ACTION_SEND_MULTIPLE`.
 * @property captionText Plain-text summary paired alongside the exported image(s).
 * @property isMultiple `true` when dispatching multiple Story Deck cards.
 */
data class WeeklySnapshotSharePayload(
    val uris: List<Uri>,
    val captionText: String,
    val isMultiple: Boolean,
)

/**
 * Single-card Kinetic Aurora trainer calibration brief specification rendered both in Compose
 * and as a dynamically-sized `1080px`-wide PNG with zero truncated exercises.
 *
 * @property dateRange ISO Monday–Sunday span label.
 * @property consistency Card 1 hybrid adherence and streak telemetry.
 * @property aerobic Card 2 aerobic Zone 2, Efficiency Factor, durability, and drift telemetry.
 * @property strength Card 3 strength tonnage, lower-body readiness timing, and full per-session exercise ledger.
 */
data class TrainerBriefSpec(
    val dateRange: String,
    val consistency: WeeklyConsistencyCardData,
    val aerobic: WeeklyAerobicCardData,
    val strength: WeeklyStrengthCardData,
)

/**
 * Presentation spec unifying a Story Deck Compose card and exported `4:5` (`1080×1350`) PNG.
 *
 * @property fileSlug Short filename and Compose `testTag` suffix.
 * @property kicker Uppercase section kicker label.
 * @property dateRange Mon–Sun span or session title subtitle.
 * @property heroValue Oversized athletic headline metric.
 * @property heroSubtitle Concise supporting summary below [heroValue].
 * @property accentArgb Primary Kinetic Aurora accent ARGB hex.
 * @property tiles Compact label/value metric tiles.
 * @property exerciseRows Full per-exercise rows (compounds and accessories) with tabular summaries.
 * @property footerNote Takeaway or readiness calibration text.
 * @property ringProgress Optional `0f..1f` adherence ring arc fraction.
 */
data class WrappedCardSpec(
    val fileSlug: String,
    val kicker: String,
    val dateRange: String,
    val heroValue: String,
    val heroSubtitle: String,
    val accentArgb: Int,
    val tiles: List<Pair<String, String>>,
    val exerciseRows: List<WeeklySessionExerciseBreakdown> = emptyList(),
    val footerNote: String,
    val ringProgress: Float? = null,
)

/**
 * Builds the single-card [TrainerBriefSpec] from [snapshot] preserving every logged strength session
 * and every compound/accessory exercise.
 *
 * @param snapshot Aggregated [WeeklyHybridSnapshot].
 */
fun buildTrainerBriefSpec(snapshot: WeeklyHybridSnapshot): TrainerBriefSpec = TrainerBriefSpec(
    dateRange = snapshot.consistency.isoDateRangeLabel,
    consistency = snapshot.consistency,
    aerobic = snapshot.aerobic,
    strength = snapshot.strength,
)

/**
 * Maps [snapshot] into swipeable `4:5` Story Deck [WrappedCardSpec] cards, creating dedicated
 * per-session strength cards so no compound or accessory exercise is ever truncated.
 *
 * @param snapshot Aggregated [WeeklyHybridSnapshot].
 */
fun buildWrappedCardSpecs(snapshot: WeeklyHybridSnapshot): List<WrappedCardSpec> {
    val c = snapshot.consistency
    val a = snapshot.aerobic
    val s = snapshot.strength
    val ring = if (c.weeklyGoalSessions > 0) (c.completedWorkouts.toFloat() / c.weeklyGoalSessions).coerceIn(0f, 1f) else 0f
    val card1 = WrappedCardSpec(
        fileSlug = "consistency",
        kicker = "WEEK WRAPPED",
        dateRange = c.isoDateRangeLabel,
        heroValue = "${c.completedWorkouts} / ${c.weeklyGoalSessions}",
        heroSubtitle = "${c.adherencePercent}% Goal Hit · ${c.consecutiveGoalWeeks}w Streak",
        accentArgb = EMERALD_HEX,
        tiles = listOf(
            "Runs" to "${c.runCount} sessions",
            "Strength" to "${c.strengthCount} sessions",
            "Active Time" to "${c.totalActiveMinutes} min",
            "Gate Streak" to "${c.consecutiveGoalWeeks} / ${c.gateTargetWeeks} wks",
        ),
        footerNote = s.lowerBodyReadiness?.detailSummary
            ?: if (c.completedWorkouts >= c.weeklyGoalSessions) {
                "Weekly hybrid target locked in. Ready for trainer check-in."
            } else {
                "${(c.weeklyGoalSessions - c.completedWorkouts).coerceAtLeast(0)} workout(s) remaining this week."
            },
        ringProgress = ring,
    )
    val card2 = if (a.runCount == 0) {
        WrappedCardSpec(
            fileSlug = "aerobic",
            kicker = "AEROBIC ENGINE",
            dateRange = c.isoDateRangeLabel,
            heroValue = "0 Runs",
            heroSubtitle = "Zone 2 target: ${a.zone2WindowLabel}",
            accentArgb = COBALT_HEX,
            tiles = listOf(
                "Distance" to "0.0 km",
                "Zone 2 Time" to "0 min",
                "Efficiency" to "--",
                "Durability" to "--",
            ),
            footerNote = "Sync a Fitbit / Health Connect run to populate Zone 2, EF & cardiac drift.",
        )
    } else {
        val dist = String.format(Locale.US, "%.1f km", a.totalDistanceKm)
        val ef = RunFormatters.formatEfficiencyFactor(a.meanEfficiencyFactor)
        val runPct = a.meanRunningPercent?.let { "$it% Run" } ?: "--"
        val drift = RunFormatters.formatDriftPercent(a.meanDriftPercent)
        WrappedCardSpec(
            fileSlug = "aerobic",
            kicker = "AEROBIC ENGINE",
            dateRange = c.isoDateRangeLabel,
            heroValue = "${a.zone2PercentOfTracked}% Z2",
            heroSubtitle = "$dist across ${a.runCount} run(s) · ${RunFormatters.formatDuration(a.totalDurationSeconds)}",
            accentArgb = COBALT_HEX,
            tiles = listOf(
                "Zone 2 Time" to "${a.totalZone2Minutes} min",
                "Mean EF" to ef,
                "Durability" to runPct,
                "Best Z2 / Drift" to "${a.bestContinuousZone2Minutes}m · $drift",
            ),
            footerNote = "Window ${a.zone2WindowLabel} · Continuous aerobic durability check.",
        )
    }
    val strengthAccent = if (s.lowerBodyReadiness?.isGuardrailActive == true || s.readinessNote.startsWith("Recovery")) CORAL_HEX else AMBER_HEX
    val strengthCards = buildStoryStrengthCards(c.isoDateRangeLabel, s, strengthAccent)
    return listOf(card1, card2) + strengthCards
}

/** Builds per-session `4:5` strength story cards, splitting mega-sessions across pages so nothing clips. */
private fun buildStoryStrengthCards(
    dateRangeLabel: String,
    strength: WeeklyStrengthCardData,
    accentArgb: Int,
): List<WrappedCardSpec> {
    if (strength.sessions.isEmpty()) {
        return listOf(
            WrappedCardSpec(
                fileSlug = "strength",
                kicker = "STRENGTH & OVERLOAD",
                dateRange = dateRangeLabel,
                heroValue = "0 Lifts",
                heroSubtitle = "No completed strength sessions this week",
                accentArgb = accentArgb,
                tiles = listOf("Working Sets" to "0 sets", "Total Volume" to "0 lb"),
                footerNote = strength.readinessNote,
            ),
        )
    }
    return strength.sessions.flatMapIndexed { sessionIdx, session ->
        val chunks = session.exercises.chunked(MAX_EXERCISES_PER_STORY_CARD).ifEmpty { listOf(emptyList()) }
        chunks.mapIndexed { partIdx, chunkExercises ->
            val slug = if (partIdx == 0) "strength_${sessionIdx + 1}" else "strength_${sessionIdx + 1}_p${partIdx + 1}"
            val partSuffix = if (chunks.size > 1) " (${partIdx + 1}/${chunks.size})" else ""
            val heroVal = if (session.totalVolumeLbs > 0.0) {
                "${WeeklySnapshotAggregator.formatWholeOrHalfLbs(session.totalVolumeLbs)} lb"
            } else {
                "${session.totalSets} Sets"
            }
            WrappedCardSpec(
                fileSlug = slug,
                kicker = "${session.sessionDateLabel.uppercase(Locale.US)} · SESSION ${sessionIdx + 1}$partSuffix",
                dateRange = session.templateTitle,
                heroValue = heroVal,
                heroSubtitle = "${session.durationMinutes} min · ${session.totalSets} sets · ${session.exercises.size} exercises",
                accentArgb = accentArgb,
                tiles = emptyList(),
                exerciseRows = chunkExercises,
                footerNote = session.athleteNotes.ifBlank { strength.lowerBodyReadiness?.detailSummary ?: strength.readinessNote },
            )
        }
    }
}

/** Deterministic `Bitmap`/`Canvas` renderer exporting Kinetic Aurora PNGs via `FileProvider`. */
object WeeklySnapshotCardRenderer {
    private const val WIDTH_PX = 1080
    private const val MIN_HEIGHT_PX = 1350
    private const val OUTER_CARD_PAD = 36f
    private const val MARGIN_PX = 76f
    private const val CONTENT_W = WIDTH_PX - MARGIN_PX * 2f
    private const val BENTO_PAD = 26f
    private const val BENTO_INNER_W = CONTENT_W - BENTO_PAD * 2f
    private const val TILE_GAP_PX = 18f
    private const val BENTO_GAP_PX = 22f
    private const val MAX_CACHE_FILES = 16
    private const val CACHE_DIR = "weekly_snapshots"
    private const val PROVIDER_SUFFIX = ".feedback.fileprovider"

    /**
     * Renders a dynamically-sized `1080px`-wide Kinetic Aurora [Bitmap] for [brief] so every
     * logged strength session and every compound/accessory exercise renders without clipping.
     *
     * @param brief Complete [TrainerBriefSpec] payload.
     */
    fun renderTrainerBriefBitmap(brief: TrainerBriefSpec): Bitmap {
        val measuredBottom = renderTrainerBriefPass(brief, canvas = null, totalHeightPx = MIN_HEIGHT_PX)
        val totalHeight = maxOf(MIN_HEIGHT_PX, measuredBottom)
        return createBitmap(WIDTH_PX, totalHeight).also { bmp ->
            val canvas = Canvas(bmp)
            drawAuroraBackdrop(canvas, WIDTH_PX.toFloat(), totalHeight.toFloat(), COBALT_HEX, EMERALD_HEX, AMBER_HEX)
            drawCardFrame(canvas, WIDTH_PX.toFloat(), totalHeight.toFloat())
            drawHrPulseContours(canvas, WIDTH_PX.toFloat(), COBALT_HEX, EMERALD_HEX)
            renderTrainerBriefPass(brief, canvas = canvas, totalHeightPx = totalHeight)
        }
    }

    /**
     * Renders a `4:5` Story Deck [spec] into a `1080×1350` (or dynamically expanded) `ARGB_8888` [Bitmap].
     *
     * @param spec Story card specification.
     */
    fun renderCardBitmap(spec: WrappedCardSpec): Bitmap {
        val measuredBottom = renderStoryCardPass(spec, canvas = null, totalHeightPx = MIN_HEIGHT_PX)
        val totalHeight = maxOf(MIN_HEIGHT_PX, measuredBottom)
        return createBitmap(WIDTH_PX, totalHeight).also { bmp ->
            val canvas = Canvas(bmp)
            drawAuroraBackdrop(canvas, WIDTH_PX.toFloat(), totalHeight.toFloat(), spec.accentArgb, COBALT_HEX, EMERALD_HEX)
            drawCardFrame(canvas, WIDTH_PX.toFloat(), totalHeight.toFloat())
            drawHrPulseContours(canvas, WIDTH_PX.toFloat(), spec.accentArgb, COBALT_HEX)
            renderStoryCardPass(spec, canvas = canvas, totalHeightPx = totalHeight)
        }
    }

    /**
     * Exports the single-image [brief] PNG to `cacheDir/weekly_snapshots/`, prunes stale images,
     * and returns a single-element `FileProvider` URI list.
     *
     * @param context Android [Context] resolving `cacheDir` and package authority.
     * @param periodLabel Short period slug (`"this_week"` or `"last_week"`).
     * @param brief Complete [TrainerBriefSpec] payload.
     */
    fun exportTrainerBriefToCacheUri(
        context: Context,
        periodLabel: String,
        brief: TrainerBriefSpec,
    ): List<Uri> = exportBitmapsToCacheUris(
        context = context,
        entries = listOf("simplyfit_${periodLabel}_trainer_brief" to { renderTrainerBriefBitmap(brief) }),
    )

    /**
     * Exports Story Deck [specs] to `cacheDir/weekly_snapshots/`, prunes old files, and returns `FileProvider` URIs.
     *
     * @param context Android [Context].
     * @param periodLabel Period slug (`"this_week"` or `"last_week"`).
     * @param specs Story Deck card specifications.
     */
    fun exportCardsToCacheUris(
        context: Context,
        periodLabel: String,
        specs: List<WrappedCardSpec>,
    ): List<Uri> = exportBitmapsToCacheUris(
        context = context,
        entries = specs.map { spec -> "simplyfit_${periodLabel}_${spec.fileSlug}" to { renderCardBitmap(spec) } },
    )

    /** Compresses rendered bitmaps into cache PNGs, prunes older files, and returns `FileProvider` URIs. */
    private fun exportBitmapsToCacheUris(
        context: Context,
        entries: List<Pair<String, () -> Bitmap>>,
    ): List<Uri> {
        val app = context.applicationContext ?: context
        val dir = File(app.cacheDir, CACHE_DIR).apply { mkdirs() }
        dir.listFiles()?.sortedByDescending(File::lastModified)?.drop(MAX_CACHE_FILES)?.forEach(File::delete)
        val stamp = System.currentTimeMillis()
        val authority = "${app.packageName}$PROVIDER_SUFFIX"
        return entries.mapNotNull { (prefix, render) ->
            runCatching {
                val out = File(dir, "${prefix}_$stamp.png")
                val bmp = render()
                try {
                    FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    bmp.recycle()
                }
                FileProvider.getUriForFile(app, authority, out)
            }.getOrNull()
        }
    }

    /**
     * Launches Android's system share sheet (`ACTION_SEND` or `ACTION_SEND_MULTIPLE`) for [payload].
     *
     * @param context Android [Context].
     * @param payload Exported image URI(s) and accompanying trainer caption.
     */
    fun launchSystemShare(context: Context, payload: WeeklySnapshotSharePayload) {
        if (payload.uris.isEmpty()) return
        val action = if (payload.isMultiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
        val intent = Intent(action).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_TEXT, payload.captionText)
            if (payload.isMultiple) {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(payload.uris))
            } else {
                putExtra(Intent.EXTRA_STREAM, payload.uris.first())
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val clip = ClipData.newUri(context.contentResolver, "SimplyFit Weekly Snapshot", payload.uris.first())
            payload.uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            clipData = clip
        }
        val chooser = Intent.createChooser(intent, "Share Weekly Trainer Brief")
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    /** Draws deep obsidian backdrop layered with soft Cobalt/Emerald/Amber radial aurora mesh orbs. */
    private fun drawAuroraBackdrop(
        canvas: Canvas,
        width: Float,
        height: Float,
        topLeftColor: Int,
        topRightColor: Int,
        lowerColor: Int,
    ) {
        canvas.drawColor(AURORA_OBSIDIAN_HEX)
        drawAuroraOrb(canvas, width * 0.16f, height * 0.10f, width * 0.62f, withAlpha(topLeftColor, 0x42))
        drawAuroraOrb(canvas, width * 0.88f, height * 0.14f, width * 0.56f, withAlpha(topRightColor, 0x36))
        drawAuroraOrb(canvas, width * 0.52f, height * 0.78f, width * 0.68f, withAlpha(lowerColor, 0x24))
    }

    /** Draws a single radial aurora mesh gradient orb. */
    private fun drawAuroraOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, centerColor: Int) {
        val shader = RadialGradient(cx, cy, radius, centerColor, withAlpha(centerColor, 0x00), Shader.TileMode.CLAMP)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawCircle(cx, cy, radius, paint)
    }

    /** Draws frosted obsidian outer frame and crisp hairline border. */
    private fun drawCardFrame(canvas: Canvas, width: Float, height: Float) {
        val rect = RectF(OUTER_CARD_PAD, OUTER_CARD_PAD, width - OUTER_CARD_PAD, height - OUTER_CARD_PAD)
        canvas.drawRoundRect(rect, 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x520F1520 })
        canvas.drawRoundRect(
            rect,
            34f,
            34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = AURORA_HAIRLINE_HEX
            },
        )
    }

    /** Draws subtle glowing HR-pulse Bezier contour lines across the header backdrop. */
    private fun drawHrPulseContours(canvas: Canvas, width: Float, startColor: Int, endColor: Int) {
        val primary = buildHrPulsePath(width, baseY = 186f, amplitude = 54f)
        val secondary = buildHrPulsePath(width, baseY = 216f, amplitude = 26f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 12f
            color = withAlpha(startColor, 0x22)
        }
        val crispShader = LinearGradient(0f, 0f, width, 0f, withAlpha(startColor, 0x7A), withAlpha(endColor, 0x6A), Shader.TileMode.CLAMP)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 2.5f
            shader = crispShader
        }
        canvas.drawPath(primary, glowPaint)
        canvas.drawPath(primary, linePaint)
        linePaint.strokeWidth = 1.5f
        linePaint.alpha = 110
        canvas.drawPath(secondary, linePaint)
    }

    /** Constructs an athletic Bezier HR-pulse contour path spanning [width]. */
    private fun buildHrPulsePath(width: Float, baseY: Float, amplitude: Float): Path = Path().apply {
        moveTo(OUTER_CARD_PAD, baseY)
        cubicTo(width * 0.22f, baseY - amplitude * 0.22f, width * 0.34f, baseY + amplitude * 0.16f, width * 0.45f, baseY)
        cubicTo(width * 0.48f, baseY - amplitude * 0.26f, width * 0.51f, baseY - amplitude * 1.12f, width * 0.54f, baseY + amplitude * 0.48f)
        cubicTo(width * 0.57f, baseY + amplitude * 0.88f, width * 0.60f, baseY - amplitude * 0.35f, width * 0.66f, baseY - amplitude * 0.08f)
        cubicTo(width * 0.78f, baseY + amplitude * 0.18f, width * 0.88f, baseY - amplitude * 0.16f, width - OUTER_CARD_PAD, baseY - amplitude * 0.04f)
    }

    /** Two-pass measure/draw renderer for the single-image [TrainerBriefSpec]. */
    private fun renderTrainerBriefPass(brief: TrainerBriefSpec, canvas: Canvas?, totalHeightPx: Int): Int {
        val c = brief.consistency
        val a = brief.aerobic
        val s = brief.strength
        canvas?.let {
            it.drawRoundRect(RectF(MARGIN_PX, 78f, MARGIN_PX + 116f, 86f), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = EMERALD_HEX })
            it.drawText("TRAINER CALIBRATION BRIEF", MARGIN_PX, 134f, textPaint(25f, COBALT_HEX, bold = true))
            it.drawText("${c.isoDateRangeLabel} · ${c.consecutiveGoalWeeks}w Streak", MARGIN_PX, 174f, textPaint(28f, AURORA_MUTED_HEX, bold = false))
            val ringFrac = if (c.weeklyGoalSessions > 0) (c.completedWorkouts.toFloat() / c.weeklyGoalSessions).coerceIn(0f, 1f) else 0f
            drawRing(it, ringFrac, EMERALD_HEX, centerLabel = "${c.adherencePercent}%")
            val heroText = "${c.completedWorkouts}/${c.weeklyGoalSessions}"
            val heroPaint = textPaint(92f, AURORA_TEXT_HEX, bold = true, tabular = true)
            it.drawText(heroText, MARGIN_PX, 282f, heroPaint)
            val heroW = heroPaint.measureText(heroText)
            it.drawText("WORKOUTS", MARGIN_PX + heroW + 18f, 282f, textPaint(26f, EMERALD_HEX, bold = true))
            it.drawText("${c.runCount} runs · ${c.strengthCount} lifts · ${c.totalActiveMinutes} min active", MARGIN_PX, 324f, textPaint(26f, AURORA_MUTED_HEX, bold = false, tabular = true))
        }

        var y = 358f
        y = drawReadinessBento(canvas, y, s.lowerBodyReadiness, s.readinessNote) + BENTO_GAP_PX
        y = drawAerobicBento(canvas, y, a) + BENTO_GAP_PX

        canvas?.let {
            it.drawText("STRENGTH LEDGER", MARGIN_PX, y + 24f, textPaint(24f, AMBER_HEX, bold = true))
            val ledgerSummary = "${s.sessionCount} session(s) · ${s.totalWorkingSets} sets · ${WeeklySnapshotAggregator.formatWholeOrHalfLbs(s.totalVolumeLbs)} lb"
            val sumPaint = textPaint(24f, AURORA_TEXT_HEX, bold = true, tabular = true)
            it.drawText(ledgerSummary, MARGIN_PX + CONTENT_W - sumPaint.measureText(ledgerSummary), y + 24f, sumPaint)
        }
        y += 46f

        if (s.sessions.isEmpty()) {
            val emptyBoxH = 112f
            canvas?.let {
                drawFrostedBento(it, MARGIN_PX, y, CONTENT_W, emptyBoxH, AMBER_HEX)
                it.drawText("No completed strength sessions logged for this week.", MARGIN_PX + BENTO_PAD, y + 66f, textPaint(26f, AURORA_MUTED_HEX, bold = false))
            }
            y += emptyBoxH + BENTO_GAP_PX
        } else {
            s.sessions.forEach { session ->
                y = drawStrengthSessionBento(canvas, y, session) + BENTO_GAP_PX
            }
        }

        val footerY = maxOf(y + 28f, totalHeightPx - 66f)
        canvas?.let {
            it.drawText("SimplyFit · Kinetic Aurora Trainer Brief", MARGIN_PX, footerY, textPaint(24f, EMERALD_HEX, bold = true))
            val tag = "All Compounds & Accessories · RIR"
            val tagPaint = textPaint(22f, AURORA_MUTED_HEX, bold = false)
            it.drawText(tag, MARGIN_PX + CONTENT_W - tagPaint.measureText(tag), footerY, tagPaint)
        }
        return (footerY + 62f).toInt()
    }

    /** Measures/draws the Friday calibration lower-body readiness bento card. */
    private fun drawReadinessBento(
        canvas: Canvas?,
        startY: Float,
        readiness: WeeklyLowerBodyReadiness?,
        fallbackNote: String,
    ): Float {
        val isAlert = readiness?.isGuardrailActive == true
        val accent = if (isAlert) CORAL_HEX else EMERALD_HEX
        val statusText = readiness?.statusTitle?.uppercase(Locale.US) ?: "READINESS"
        val detail = readiness?.detailSummary ?: fallbackNote
        val detailPaint = textPaint(27f, AURORA_TEXT_HEX, bold = false, tabular = true)
        val lines = wrapTextLines(detail, BENTO_INNER_W - 14f, detailPaint)
        val boxH = 26f + 34f + 16f + lines.size * 36f + 22f
        canvas?.let {
            drawFrostedBento(it, MARGIN_PX, startY, CONTENT_W, boxH, accent)
            it.drawText("READINESS & CALIBRATION", MARGIN_PX + BENTO_PAD, startY + 50f, textPaint(22f, accent, bold = true))
            val badgePaint = textPaint(22f, accent, bold = true)
            it.drawText(statusText, MARGIN_PX + CONTENT_W - BENTO_PAD - badgePaint.measureText(statusText), startY + 50f, badgePaint)
            var lineY = startY + 94f
            lines.forEach { line ->
                it.drawText(line, MARGIN_PX + BENTO_PAD, lineY, detailPaint)
                lineY += 36f
            }
        }
        return startY + boxH
    }

    /** Measures/draws the Aerobic Engine bento card with 2×2 metric tiles. */
    private fun drawAerobicBento(canvas: Canvas?, startY: Float, a: WeeklyAerobicCardData): Float {
        val boxH = 398f
        canvas?.let {
            drawFrostedBento(it, MARGIN_PX, startY, CONTENT_W, boxH, COBALT_HEX)
            it.drawText("AEROBIC ENGINE", MARGIN_PX + BENTO_PAD, startY + 48f, textPaint(22f, COBALT_HEX, bold = true))
            val bandPaint = textPaint(22f, AURORA_MUTED_HEX, bold = false, tabular = true)
            val bandLabel = "Zone 2 ${a.zone2WindowLabel}"
            it.drawText(bandLabel, MARGIN_PX + CONTENT_W - BENTO_PAD - bandPaint.measureText(bandLabel), startY + 48f, bandPaint)

            val hero = if (a.runCount == 0) "0 Runs" else "${a.zone2PercentOfTracked}% Z2"
            it.drawText(hero, MARGIN_PX + BENTO_PAD, startY + 118f, textPaint(62f, if (a.runCount == 0) AURORA_MUTED_HEX else AURORA_TEXT_HEX, bold = true, tabular = true))
            val sub = if (a.runCount == 0) {
                "Sync a Fitbit / Health Connect run for Zone 2 & EF"
            } else {
                val dist = String.format(Locale.US, "%.1f km", a.totalDistanceKm)
                "$dist · ${a.runCount} run(s) · ${RunFormatters.formatDuration(a.totalDurationSeconds)}"
            }
            drawEllipsized(it, sub, MARGIN_PX + BENTO_PAD, startY + 158f, BENTO_INNER_W, textPaint(26f, AURORA_MUTED_HEX, bold = false, tabular = true))

            val tiles = if (a.runCount == 0) {
                listOf("Distance" to "0.0 km", "Zone 2 Time" to "0 min", "Mean EF" to "--", "Durability" to "--")
            } else {
                listOf(
                    "Zone 2 Time" to "${a.totalZone2Minutes} min",
                    "Mean EF" to RunFormatters.formatEfficiencyFactor(a.meanEfficiencyFactor),
                    "Durability" to (a.meanRunningPercent?.let { pct -> "$pct% Run" } ?: "--"),
                    "Best Z2 · Drift" to "${a.bestContinuousZone2Minutes}m · ${RunFormatters.formatDriftPercent(a.meanDriftPercent)}",
                )
            }
            drawBentoTiles(it, tiles, MARGIN_PX + BENTO_PAD, startY + 184f, BENTO_INNER_W, tileHeight = 86f, accent = COBALT_HEX)
        }
        return startY + boxH
    }

    /** Measures/draws a single strength session bento card including ALL exercises (compounds + accessories). */
    private fun drawStrengthSessionBento(canvas: Canvas?, startY: Float, session: WeeklyStrengthSessionBreakdown): Float {
        val nameCompoundPaint = textPaint(26f, AURORA_TEXT_HEX, bold = true)
        val nameAccessoryPaint = textPaint(25f, AURORA_ACCESSORY_INK_HEX, bold = false)
        val summaryCompoundPaint = textPaint(24f, AMBER_HEX, bold = true, tabular = true)
        val summaryAccessoryPaint = textPaint(24f, AURORA_MUTED_HEX, bold = false, tabular = true)
        val notePaint = textPaint(22f, AURORA_MUTED_HEX, bold = false)

        val rowLayouts = session.exercises.map { ex ->
            val nPaint = if (ex.isCompound) nameCompoundPaint else nameAccessoryPaint
            val sPaint = if (ex.isCompound) summaryCompoundPaint else summaryAccessoryPaint
            val availableW = BENTO_INNER_W - 22f
            val nameW = nPaint.measureText(ex.exerciseName)
            val sumW = sPaint.measureText(ex.summaryLine)
            val singleLine = (nameW + sumW + 24f) <= availableW
            val rowH = if (singleLine) 54f else 88f
            Triple(ex, singleLine, rowH)
        }
        val notesLines = if (session.athleteNotes.isNotBlank()) wrapTextLines("Note: ${session.athleteNotes}", BENTO_INNER_W, notePaint) else emptyList()
        val headerH = 108f
        val exercisesH = if (rowLayouts.isEmpty()) 44f else rowLayouts.sumOf { it.third.toDouble() }.toFloat()
        val notesH = if (notesLines.isNotEmpty()) 14f + notesLines.size * 30f else 0f
        val boxH = headerH + exercisesH + notesH + 22f

        canvas?.let {
            drawFrostedBento(it, MARGIN_PX, startY, CONTENT_W, boxH, AMBER_HEX)
            val leftX = MARGIN_PX + BENTO_PAD
            val rightX = MARGIN_PX + CONTENT_W - BENTO_PAD
            it.drawText(session.sessionDateLabel.uppercase(Locale.US), leftX, startY + 44f, textPaint(22f, AMBER_HEX, bold = true))
            val stats = "${session.durationMinutes}m · ${session.totalSets} sets · ${WeeklySnapshotAggregator.formatWholeOrHalfLbs(session.totalVolumeLbs)} lb"
            val statsPaint = textPaint(22f, AURORA_MUTED_HEX, bold = true, tabular = true)
            it.drawText(stats, rightX - statsPaint.measureText(stats), startY + 44f, statsPaint)
            drawEllipsized(it, session.templateTitle, leftX, startY + 84f, BENTO_INNER_W, textPaint(30f, AURORA_TEXT_HEX, bold = true))
            it.drawLine(leftX, startY + 102f, rightX, startY + 102f, Paint().apply { color = AURORA_HAIRLINE_HEX; strokeWidth = 1.5f })

            var rowY = startY + headerH
            if (rowLayouts.isEmpty()) {
                it.drawText("No completed exercises recorded.", leftX, rowY + 30f, textPaint(24f, AURORA_MUTED_HEX, bold = false))
            } else {
                rowLayouts.forEachIndexed { idx, (ex, singleLine, rowH) ->
                    val nPaint = if (ex.isCompound) nameCompoundPaint else nameAccessoryPaint
                    val sPaint = if (ex.isCompound) summaryCompoundPaint else summaryAccessoryPaint
                    val dotColor = if (ex.isCompound) AMBER_HEX else COBALT_HEX
                    it.drawCircle(leftX + 6f, rowY + 28f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })
                    if (singleLine) {
                        it.drawText(ex.exerciseName, leftX + 22f, rowY + 36f, nPaint)
                        it.drawText(ex.summaryLine, rightX - sPaint.measureText(ex.summaryLine), rowY + 36f, sPaint)
                    } else {
                        drawEllipsized(it, ex.exerciseName, leftX + 22f, rowY + 34f, BENTO_INNER_W - 22f, nPaint)
                        drawEllipsized(it, ex.summaryLine, leftX + 22f, rowY + 70f, BENTO_INNER_W - 22f, sPaint)
                    }
                    if (idx < rowLayouts.lastIndex) {
                        it.drawLine(leftX, rowY + rowH - 2f, rightX, rowY + rowH - 2f, Paint().apply { color = AURORA_DIVIDER_HEX; strokeWidth = 1f })
                    }
                    rowY += rowH
                }
            }
            if (notesLines.isNotEmpty()) {
                var nY = rowY + 24f
                notesLines.forEach { line ->
                    it.drawText(line, leftX, nY, notePaint)
                    nY += 30f
                }
            }
        }
        return startY + boxH
    }

    /** Two-pass measure/draw renderer for a single Story Deck [WrappedCardSpec]. */
    private fun renderStoryCardPass(spec: WrappedCardSpec, canvas: Canvas?, totalHeightPx: Int): Int {
        canvas?.let {
            it.drawRoundRect(RectF(MARGIN_PX, 84f, 200f, 92f), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.accentArgb })
            it.drawText(spec.kicker, MARGIN_PX, 146f, textPaint(26f, spec.accentArgb, bold = true))
            drawEllipsized(it, spec.dateRange, MARGIN_PX, 192f, 740f, textPaint(32f, AURORA_TEXT_HEX, bold = true))
            spec.ringProgress?.let { progress -> drawRing(it, progress, spec.accentArgb, centerLabel = null) }
            drawEllipsized(it, spec.heroValue, MARGIN_PX, 336f, 760f, textPaint(94f, AURORA_TEXT_HEX, bold = true, tabular = true))
            drawEllipsized(it, spec.heroSubtitle, MARGIN_PX, 390f, CONTENT_W, textPaint(30f, AURORA_MUTED_HEX, bold = false, tabular = true))
        }
        var y = 432f
        if (spec.tiles.isNotEmpty()) {
            val rows = (spec.tiles.size + 1) / 2
            val tilesH = rows * 156f + (rows - 1).coerceAtLeast(0) * TILE_GAP_PX
            canvas?.let {
                drawBentoTiles(it, spec.tiles, MARGIN_PX, y, CONTENT_W, tileHeight = 156f, accent = spec.accentArgb, labelSize = 25f, valueSize = 38f)
            }
            y += tilesH + 26f
        }
        if (spec.exerciseRows.isNotEmpty()) {
            val nameCompoundPaint = textPaint(26f, AURORA_TEXT_HEX, bold = true)
            val nameAccessoryPaint = textPaint(25f, AURORA_ACCESSORY_INK_HEX, bold = false)
            val sumCompoundPaint = textPaint(24f, AMBER_HEX, bold = true, tabular = true)
            val sumAccessoryPaint = textPaint(24f, AURORA_MUTED_HEX, bold = false, tabular = true)
            val rowLayouts = spec.exerciseRows.map { ex ->
                val nPaint = if (ex.isCompound) nameCompoundPaint else nameAccessoryPaint
                val sPaint = if (ex.isCompound) sumCompoundPaint else sumAccessoryPaint
                val fits = (nPaint.measureText(ex.exerciseName) + sPaint.measureText(ex.summaryLine) + 24f) <= (BENTO_INNER_W - 22f)
                Triple(ex, fits, if (fits) 56f else 88f)
            }
            val boxH = 38f + rowLayouts.sumOf { it.third.toDouble() }.toFloat() + 18f
            canvas?.let {
                drawFrostedBento(it, MARGIN_PX, y, CONTENT_W, boxH, spec.accentArgb)
                var rowY = y + 20f
                val leftX = MARGIN_PX + BENTO_PAD
                val rightX = MARGIN_PX + CONTENT_W - BENTO_PAD
                rowLayouts.forEachIndexed { idx, (ex, fits, rowH) ->
                    val nPaint = if (ex.isCompound) nameCompoundPaint else nameAccessoryPaint
                    val sPaint = if (ex.isCompound) sumCompoundPaint else sumAccessoryPaint
                    val dotColor = if (ex.isCompound) AMBER_HEX else COBALT_HEX
                    it.drawCircle(leftX + 6f, rowY + 28f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })
                    if (fits) {
                        it.drawText(ex.exerciseName, leftX + 22f, rowY + 36f, nPaint)
                        it.drawText(ex.summaryLine, rightX - sPaint.measureText(ex.summaryLine), rowY + 36f, sPaint)
                    } else {
                        drawEllipsized(it, ex.exerciseName, leftX + 22f, rowY + 34f, BENTO_INNER_W - 22f, nPaint)
                        drawEllipsized(it, ex.summaryLine, leftX + 22f, rowY + 70f, BENTO_INNER_W - 22f, sPaint)
                    }
                    if (idx < rowLayouts.lastIndex) {
                        it.drawLine(leftX, rowY + rowH - 2f, rightX, rowY + rowH - 2f, Paint().apply { color = AURORA_DIVIDER_HEX; strokeWidth = 1f })
                    }
                    rowY += rowH
                }
            }
            y += boxH + 24f
        }
        val footerPaint = textPaint(26f, AURORA_MUTED_HEX, bold = false)
        val footerLines = wrapTextLines(spec.footerNote, CONTENT_W, footerPaint).take(2)
        val noteY = maxOf(y + 18f, totalHeightPx - 160f)
        canvas?.let {
            var lineY = noteY
            footerLines.forEach { line ->
                it.drawText(line, MARGIN_PX, lineY, footerPaint)
                lineY += 36f
            }
            it.drawText("SimplyFit · Kinetic Aurora Deck", MARGIN_PX, totalHeightPx - 68f, textPaint(25f, spec.accentArgb, bold = true))
        }
        return (noteY + footerLines.size * 36f + 72f).toInt()
    }

    /** Draws a frosted hairline bento container with a subtle top-left accent bar. */
    private fun drawFrostedBento(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, accent: Int) {
        val rect = RectF(x, y, x + width, y + height)
        canvas.drawRoundRect(rect, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AURORA_BENTO_HEX })
        canvas.drawRoundRect(
            rect,
            26f,
            26f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = AURORA_HAIRLINE_HEX
            },
        )
        canvas.drawRoundRect(
            RectF(x, y + 22f, x + 5f, y + minOf(height - 22f, 88f)),
            3f,
            3f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent },
        )
    }

    /** Draws a 2-column grid of frosted metric tiles inside a card or bento. */
    private fun drawBentoTiles(
        canvas: Canvas,
        tiles: List<Pair<String, String>>,
        startX: Float,
        startY: Float,
        totalW: Float,
        tileHeight: Float,
        accent: Int,
        labelSize: Float = 21f,
        valueSize: Float = 32f,
    ) {
        val colW = (totalW - TILE_GAP_PX) / 2f
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AURORA_TILE_HEX }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = AURORA_HAIRLINE_HEX
        }
        val labelPaint = textPaint(labelSize, AURORA_MUTED_HEX, bold = false)
        val valuePaint = textPaint(valueSize, AURORA_TEXT_HEX, bold = true, tabular = true)
        tiles.forEachIndexed { idx, (label, value) ->
            val left = startX + (idx % 2) * (colW + TILE_GAP_PX)
            val top = startY + (idx / 2) * (tileHeight + TILE_GAP_PX)
            val rect = RectF(left, top, left + colW, top + tileHeight)
            canvas.drawRoundRect(rect, 18f, 18f, tilePaint)
            canvas.drawRoundRect(rect, 18f, 18f, borderPaint)
            canvas.drawText(label, left + 22f, top + tileHeight * 0.38f, labelPaint)
            valuePaint.color = if (idx == 0) accent else AURORA_TEXT_HEX
            drawEllipsized(canvas, value, left + 22f, top + tileHeight * 0.78f, colW - 44f, valuePaint)
        }
    }

    /** Draws adherence progress ring in the top-right header with optional percentage text. */
    private fun drawRing(canvas: Canvas, progress: Float, accent: Int, centerLabel: String?) {
        val box = RectF(864f, 102f, 1004f, 242f)
        canvas.drawArc(
            box,
            0f,
            360f,
            false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 16f
                color = AURORA_HAIRLINE_HEX
            },
        )
        if (progress > 0f) {
            canvas.drawArc(
                box,
                -90f,
                360f * progress,
                false,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 16f
                    strokeCap = Paint.Cap.ROUND
                    color = accent
                },
            )
        }
        if (!centerLabel.isNullOrBlank()) {
            val pctPaint = textPaint(30f, AURORA_TEXT_HEX, bold = true, tabular = true)
            val textW = pctPaint.measureText(centerLabel)
            canvas.drawText(centerLabel, box.centerX() - textW / 2f, box.centerY() + 10f, pctPaint)
        }
    }

    /** Builds configured [Paint] supporting optional bold weight and `tnum` tabular figures. */
    private fun textPaint(size: Float, color: Int, bold: Boolean, tabular: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (tabular) fontFeatureSettings = FONT_FEATURE_TABULAR
    }

    /** Draws a single ellipsized line inside [maxW]. */
    private fun drawEllipsized(canvas: Canvas, text: String, x: Float, y: Float, maxW: Float, paint: Paint) {
        val out = if (paint.measureText(text) <= maxW) {
            text
        } else {
            val count = paint.breakText(text, true, (maxW - paint.measureText("…")).coerceAtLeast(1f), null).coerceAtLeast(1)
            text.take(count) + "…"
        }
        canvas.drawText(out, x, y, paint)
    }

    /** Splits [text] cleanly onto wrapped lines fitting within [maxW]. */
    private fun wrapTextLines(text: String, maxW: Float, paint: Paint): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxW || current.isEmpty()) {
                current = StringBuilder(candidate)
            } else {
                lines += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()
        return lines
    }

    /** Replaces the alpha byte of [argb] while keeping RGB channels intact. */
    private fun withAlpha(argb: Int, alpha: Int): Int = (argb and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
}

/**
 * Interactive [ModalBottomSheet] presenting the Kinetic Aurora **Trainer Brief (1 Card)** (default)
 * and swipeable **Story Deck** modes for `"This Week"` and `"Last Week"`, with 1-tap `FileProvider`
 * PNG sharing (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
 *
 * @param runs Analyzed Health Connect runs.
 * @param completedStrengthSessions Completed Room strength sessions.
 * @param settings Active [UserSettings] providing weekly target and Zone 2 BPM bounds.
 * @param clockMillis Clock provider returning UTC epoch milliseconds.
 * @param onDismiss Callback closing the bottom sheet.
 * @param onSharePayload Optional share callback override used by tests.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var selectedFormat by rememberSaveable { mutableStateOf(WeeklySnapshotFormat.TRAINER_BRIEF) }

    val snapshot = remember(runs, completedStrengthSessions, settings, selectedPeriod) {
        WeeklySnapshotAggregator.buildSnapshot(runs, completedStrengthSessions, settings, selectedPeriod, clockMillis())
    }
    val trainerBrief = remember(snapshot) { buildTrainerBriefSpec(snapshot) }
    val storySpecs = remember(snapshot) { buildWrappedCardSpecs(snapshot) }
    val pagerState = rememberPagerState(pageCount = { storySpecs.size })

    val dispatchTrainerBriefShare: () -> Unit = {
        val uris = WeeklySnapshotCardRenderer.exportTrainerBriefToCacheUri(
            context = context,
            periodLabel = selectedPeriod.name.lowercase(Locale.US),
            brief = trainerBrief,
        )
        val payload = WeeklySnapshotSharePayload(uris, snapshot.trainerShareCaption, isMultiple = false)
        if (onSharePayload != null) onSharePayload(payload) else WeeklySnapshotCardRenderer.launchSystemShare(context, payload)
    }

    val dispatchStoryShare: (List<WrappedCardSpec>, Boolean) -> Unit = { specsToExport, isMultiple ->
        val uris = WeeklySnapshotCardRenderer.exportCardsToCacheUris(
            context = context,
            periodLabel = selectedPeriod.name.lowercase(Locale.US),
            specs = specsToExport,
        )
        val payload = WeeklySnapshotSharePayload(uris, snapshot.trainerShareCaption, isMultiple)
        if (onSharePayload != null) onSharePayload(payload) else WeeklySnapshotCardRenderer.launchSystemShare(context, payload)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("weekly_snapshot_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetPad)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(SectionGap),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SectionGap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Weekly Trainer Brief",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(minHeight = MinTouchH)
                            .testTag("weekly_snapshot_close_button"),
                    ) {
                        Text("Close")
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(InlineGap),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WeeklySnapshotPeriod.entries.forEach { period ->
                        val tag = if (period == WeeklySnapshotPeriod.THIS_WEEK) {
                            "weekly_snapshot_period_this_week"
                        } else {
                            "weekly_snapshot_period_last_week"
                        }
                        FilterChip(
                            selected = selectedPeriod == period,
                            onClick = { selectedPeriod = period },
                            label = { Text(period.label) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = MinTouchH)
                                .testTag(tag),
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(InlineGap),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WeeklySnapshotFormat.entries.forEach { format ->
                        val tag = if (format == WeeklySnapshotFormat.TRAINER_BRIEF) {
                            "weekly_snapshot_format_trainer_brief"
                        } else {
                            "weekly_snapshot_format_story_deck"
                        }
                        FilterChip(
                            selected = selectedFormat == format,
                            onClick = { selectedFormat = format },
                            label = { Text(format.label) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = MinTouchH)
                                .testTag(tag),
                        )
                    }
                }

                when (selectedFormat) {
                    WeeklySnapshotFormat.TRAINER_BRIEF -> {
                        TrainerBriefCardPreview(brief = trainerBrief)
                    }

                    WeeklySnapshotFormat.STORY_DECK -> {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("weekly_snapshot_pager"),
                        ) { page ->
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                WrappedStoryCardPreview(spec = storySpecs[page])
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val activeAccent = Color(storySpecs[pagerState.currentPage].accentArgb)
                            repeat(storySpecs.size) { idx ->
                                val active = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .height(8.dp)
                                        .widthIn(min = if (active) 20.dp else 8.dp)
                                        .clip(CircleShape)
                                        .background(if (active) activeAccent else MaterialTheme.colorScheme.outlineVariant),
                                )
                            }
                        }
                    }
                }
            }

            if (selectedFormat == WeeklySnapshotFormat.TRAINER_BRIEF) {
                Button(
                    onClick = dispatchTrainerBriefShare,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = MinTouchH)
                        .testTag("weekly_snapshot_share_image_button"),
                ) {
                    Text("Share Image")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(InlineGap),
                ) {
                    OutlinedButton(
                        onClick = { dispatchStoryShare(listOf(storySpecs[pagerState.currentPage]), false) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = MinTouchH)
                            .testTag("weekly_snapshot_share_card_button"),
                    ) {
                        Text("Share Image")
                    }
                    Button(
                        onClick = { dispatchStoryShare(storySpecs, true) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = MinTouchH)
                            .testTag("weekly_snapshot_share_all_button"),
                    ) {
                        Text("Share All (${storySpecs.size})")
                    }
                }
            }
        }
    }
}

/**
 * Kinetic Aurora Compose preview for [TrainerBriefSpec] displaying readiness timing, aerobic Zone 2
 * telemetry, and ALL compounds + accessories across every logged strength session.
 *
 * @param brief Complete [TrainerBriefSpec] rendered inside the sheet scroll column.
 */
@Composable
private fun TrainerBriefCardPreview(brief: TrainerBriefSpec) {
    val c = brief.consistency
    val a = brief.aerobic
    val s = brief.strength
    val ring = if (c.weeklyGoalSessions > 0) (c.completedWorkouts.toFloat() / c.weeklyGoalSessions).coerceIn(0f, 1f) else 0f
    val borderColor = Color(AURORA_HAIRLINE_HEX)
    val ink = Color(AURORA_TEXT_HEX)
    val muted = Color(AURORA_MUTED_HEX)
    val emerald = Color(EMERALD_HEX)
    val cobalt = Color(COBALT_HEX)
    val amber = Color(AMBER_HEX)

    Box(
        modifier = Modifier
            .widthIn(max = BriefCardMaxW)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(AURORA_OBSIDIAN_HEX))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .testTag("trainer_brief_card"),
    ) {
        AuroraCanvasBackdrop(
            topLeftColor = cobalt,
            topRightColor = emerald,
            lowerColor = amber,
            modifier = Modifier.matchParentSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 3.dp)
                            .clip(CircleShape)
                            .background(emerald),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "TRAINER CALIBRATION BRIEF",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cobalt,
                    )
                    Text(
                        text = "${c.isoDateRangeLabel} · ${c.consecutiveGoalWeeks}w Streak",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(borderColor, 0f, 360f, false, style = stroke)
                        if (ring > 0f) drawArc(emerald, -90f, 360f * ring, false, style = stroke)
                    }
                    Text(
                        text = "${c.adherencePercent}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                        fontWeight = FontWeight.Bold,
                        color = ink,
                    )
                }
            }

            Column {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${c.completedWorkouts}/${c.weeklyGoalSessions}",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 36.sp,
                            fontFeatureSettings = FONT_FEATURE_TABULAR,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = ink,
                    )
                    Text(
                        text = "WORKOUTS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = emerald,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Text(
                    text = "${c.runCount} runs · ${c.strengthCount} lifts · ${c.totalActiveMinutes} min active",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    color = muted,
                )
            }

            AuroraBentoContainer {
                val readiness = s.lowerBodyReadiness
                val isGuardrail = readiness?.isGuardrailActive == true
                val statusAccent = if (isGuardrail) Color(CORAL_HEX) else emerald
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "READINESS & CALIBRATION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusAccent,
                    )
                    Text(
                        text = (readiness?.statusTitle ?: "READY").uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusAccent,
                    )
                }
                Text(
                    text = readiness?.detailSummary ?: s.readinessNote,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    color = ink,
                )
            }

            AuroraBentoContainer {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "AEROBIC ENGINE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = cobalt,
                    )
                    Text(
                        text = a.zone2WindowLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                        color = muted,
                    )
                }
                Text(
                    text = if (a.runCount == 0) "0 Runs" else "${a.zone2PercentOfTracked}% Z2",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    fontWeight = FontWeight.Bold,
                    color = if (a.runCount == 0) muted else ink,
                )
                val aerobicSub = if (a.runCount == 0) {
                    "Sync a Fitbit / Health Connect run to populate Zone 2 & EF"
                } else {
                    "${String.format(Locale.US, "%.1f km", a.totalDistanceKm)} · ${a.runCount} run(s) · ${RunFormatters.formatDuration(a.totalDurationSeconds)}"
                }
                Text(
                    text = aerobicSub,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    color = muted,
                )
                val aerobicTiles = if (a.runCount == 0) {
                    listOf("Zone 2 Time" to "0 min", "Mean EF" to "--", "Durability" to "--", "Best Z2 · Drift" to "--")
                } else {
                    listOf(
                        "Zone 2 Time" to "${a.totalZone2Minutes} min",
                        "Mean EF" to RunFormatters.formatEfficiencyFactor(a.meanEfficiencyFactor),
                        "Durability" to (a.meanRunningPercent?.let { "$it% Run" } ?: "--"),
                        "Best Z2 · Drift" to "${a.bestContinuousZone2Minutes}m · ${RunFormatters.formatDriftPercent(a.meanDriftPercent)}",
                    )
                }
                AuroraTileGrid(tiles = aerobicTiles, firstAccent = cobalt)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "STRENGTH LEDGER",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = amber,
                )
                Text(
                    text = "${s.sessionCount} sess · ${s.totalWorkingSets} sets · ${WeeklySnapshotAggregator.formatWholeOrHalfLbs(s.totalVolumeLbs)} lb",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                )
            }

            if (s.sessions.isEmpty()) {
                AuroraBentoContainer {
                    Text(
                        text = "No completed strength sessions logged for this week.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
            } else {
                s.sessions.forEach { session ->
                    AuroraBentoContainer {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = session.sessionDateLabel.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = amber,
                            )
                            Text(
                                text = "${session.durationMinutes}m · ${session.totalSets} sets · ${WeeklySnapshotAggregator.formatWholeOrHalfLbs(session.totalVolumeLbs)} lb",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                                color = muted,
                            )
                        }
                        Text(
                            text = session.templateTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ink,
                        )
                        HorizontalDivider(color = borderColor, thickness = 1.dp)
                        AuroraExerciseLedgerList(exercises = session.exercises)
                        if (session.athleteNotes.isNotBlank()) {
                            Text(
                                text = "Note: ${session.athleteNotes}",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SimplyFit · Kinetic Aurora",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = emerald,
                )
                Text(
                    text = "Compounds + Accessories",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                )
            }
        }
    }
}

/** Compose representation of a Story Deck [WrappedCardSpec] mirroring the `4:5` Kinetic Aurora PNG. */
@Composable
private fun WrappedStoryCardPreview(spec: WrappedCardSpec) {
    val accent = Color(spec.accentArgb)
    val borderColor = Color(AURORA_HAIRLINE_HEX)
    val ink = Color(AURORA_TEXT_HEX)
    val muted = Color(AURORA_MUTED_HEX)

    Box(
        modifier = Modifier
            .widthIn(max = StoryCardMaxW)
            .fillMaxWidth()
            .defaultMinSize(minHeight = STORY_CARD_MIN_HEIGHT_DP.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(AURORA_OBSIDIAN_HEX))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .testTag("wrapped_card_${spec.fileSlug}"),
    ) {
        AuroraCanvasBackdrop(
            topLeftColor = accent,
            topRightColor = Color(COBALT_HEX),
            lowerColor = Color(EMERALD_HEX),
            modifier = Modifier.matchParentSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = STORY_CARD_MIN_HEIGHT_DP.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(width = 32.dp, height = 3.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = spec.kicker,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    Text(
                        text = spec.dateRange,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                    )
                }
                spec.ringProgress?.let { progress ->
                    Canvas(modifier = Modifier.size(36.dp)) {
                        val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(borderColor, 0f, 360f, false, style = stroke)
                        if (progress > 0f) drawArc(accent, -90f, 360f * progress, false, style = stroke)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column {
                Text(
                    text = spec.heroValue,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 32.sp,
                        fontFeatureSettings = FONT_FEATURE_TABULAR,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec.heroSubtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    color = muted,
                )
            }

            if (spec.tiles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AuroraTileGrid(tiles = spec.tiles, firstAccent = accent)
            }

            if (spec.exerciseRows.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AuroraBentoContainer {
                    AuroraExerciseLedgerList(exercises = spec.exerciseRows)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column {
                Text(
                    text = spec.footerNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "SimplyFit · Kinetic Aurora Deck",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
            }
        }
    }
}

/** Shared Compose backdrop painting radial aurora mesh orbs and glowing HR-pulse Bezier contours. */
@Composable
private fun AuroraCanvasBackdrop(
    topLeftColor: Color,
    topRightColor: Color,
    lowerColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawAuroraMeshOrbs(topLeftColor, topRightColor, lowerColor)
        drawComposeHrContours(topLeftColor, topRightColor)
    }
}

/** Draws soft radial aurora mesh gradients across the card surface. */
private fun DrawScope.drawAuroraMeshOrbs(topLeft: Color, topRight: Color, lower: Color) {
    val r1 = size.width * 0.65f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(topLeft.copy(alpha = 0.24f), Color.Transparent),
            center = Offset(size.width * 0.16f, size.height * 0.10f),
            radius = r1,
        ),
        radius = r1,
        center = Offset(size.width * 0.16f, size.height * 0.10f),
    )
    val r2 = size.width * 0.58f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(topRight.copy(alpha = 0.20f), Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.14f),
            radius = r2,
        ),
        radius = r2,
        center = Offset(size.width * 0.88f, size.height * 0.14f),
    )
    val r3 = size.width * 0.68f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(lower.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(size.width * 0.52f, size.height * 0.78f),
            radius = r3,
        ),
        radius = r3,
        center = Offset(size.width * 0.52f, size.height * 0.78f),
    )
}

/** Draws glowing Bezier HR-pulse contour lines behind the Compose card header. */
private fun DrawScope.drawComposeHrContours(startColor: Color, endColor: Color) {
    val w = size.width
    val baseY = 58.dp.toPx()
    val amp = 18.dp.toPx()
    val path = ComposePath().apply {
        moveTo(0f, baseY)
        cubicTo(w * 0.22f, baseY - amp * 0.22f, w * 0.34f, baseY + amp * 0.16f, w * 0.45f, baseY)
        cubicTo(w * 0.48f, baseY - amp * 0.26f, w * 0.51f, baseY - amp * 1.12f, w * 0.54f, baseY + amp * 0.48f)
        cubicTo(w * 0.57f, baseY + amp * 0.88f, w * 0.60f, baseY - amp * 0.35f, w * 0.66f, baseY - amp * 0.08f)
        cubicTo(w * 0.78f, baseY + amp * 0.18f, w * 0.88f, baseY - amp * 0.16f, w, baseY - amp * 0.04f)
    }
    drawPath(
        path = path,
        color = startColor.copy(alpha = 0.14f),
        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
    )
    drawPath(
        path = path,
        brush = Brush.linearGradient(listOf(startColor.copy(alpha = 0.46f), endColor.copy(alpha = 0.40f))),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
    )
}

/** Frosted hairline bento card container used across Brief and Story Deck Compose cards. */
@Composable
private fun AuroraBentoContainer(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(AURORA_BENTO_HEX))
            .border(1.dp, Color(AURORA_HAIRLINE_HEX), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        content()
    }
}

/** Two-column frosted tile grid for metric pairs. */
@Composable
private fun AuroraTileGrid(tiles: List<Pair<String, String>>, firstAccent: Color) {
    val tileBg = Color(AURORA_TILE_HEX)
    val border = Color(AURORA_HAIRLINE_HEX)
    val ink = Color(AURORA_TEXT_HEX)
    val muted = Color(AURORA_MUTED_HEX)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tiles.chunked(2).forEachIndexed { rowIdx, rowTiles ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowTiles.forEachIndexed { colIdx, (label, value) ->
                    val isFirst = rowIdx == 0 && colIdx == 0
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(tileBg)
                            .border(1.dp, border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = muted)
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                            fontWeight = FontWeight.Bold,
                            color = if (isFirst) firstAccent else ink,
                        )
                    }
                }
            }
        }
    }
}

/** Renders every compound & accessory [WeeklySessionExerciseBreakdown] row with right-aligned tabular summary. */
@Composable
private fun AuroraExerciseLedgerList(exercises: List<WeeklySessionExerciseBreakdown>) {
    val ink = Color(AURORA_TEXT_HEX)
    val accInk = Color(AURORA_ACCESSORY_INK_HEX)
    val amber = Color(AMBER_HEX)
    val cobalt = Color(COBALT_HEX)
    val muted = Color(AURORA_MUTED_HEX)
    val divider = Color(AURORA_DIVIDER_HEX)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        exercises.forEachIndexed { idx, ex ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (ex.isCompound) amber else cobalt),
                    )
                    Text(
                        text = ex.exerciseName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (ex.isCompound) FontWeight.Bold else FontWeight.Medium,
                        color = if (ex.isCompound) ink else accInk,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = ex.summaryLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FONT_FEATURE_TABULAR),
                    fontWeight = if (ex.isCompound) FontWeight.Bold else FontWeight.Normal,
                    color = if (ex.isCompound) amber else muted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(max = 186.dp),
                )
            }
            if (idx < exercises.lastIndex) {
                HorizontalDivider(color = divider, thickness = 1.dp)
            }
        }
    }
}

/** Dark-mode Compose Preview of the Kinetic Aurora Trainer Brief card with compounds + accessories. */
@Preview(showBackground = true)
@Composable
private fun TrainerBriefCardPreviewDark() {
    val sampleSession = CompletedStrengthWorkoutSummary(
        sessionId = "preview-1",
        sourceTemplateId = "heavy_squat",
        title = "Heavy Squat Based",
        isTimedCircuit = false,
        startedAtEpochMillis = 1_795_440_000_000L,
        completedAtEpochMillis = 1_795_443_000_000L,
        durationSeconds = 3_000L,
        completedSetCount = 12,
        totalVolumeLbs = 9_450.0,
        notes = "",
        coachContext = com.ravi.fit.domain.coach.StrengthCoachContext(
            sessionId = "preview-1",
            templateTitle = "Heavy Squat Based",
            durationSeconds = 3_000L,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Back Squat",
                    movementPattern = "Squat",
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Top", 225.0, 5, rir = 2, estimatedOneRepMaxLbs = 262.5),
                        StrengthSetCoachSummary(2, "Working", 185.0, 8, rir = 2),
                        StrengthSetCoachSummary(3, "Working", 185.0, 8, rir = 2),
                    ),
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Leg Curl",
                    movementPattern = "Hinge",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 90.0, 12, rir = 2) },
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Standing Calf Raise",
                    movementPattern = "Squat",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 120.0, 15, rir = 1) },
                ),
            ),
        ),
    )
    FitTheme(darkTheme = true) {
        Surface {
            val sample = WeeklySnapshotAggregator.buildSnapshot(
                runs = emptyList(),
                completedStrengthSessions = listOf(sampleSession),
                settings = UserSettings(weeklyGoalSessions = 4),
                period = WeeklySnapshotPeriod.THIS_WEEK,
                nowEpochMillis = 1_795_530_600_000L,
            )
            TrainerBriefCardPreview(brief = buildTrainerBriefSpec(sample))
        }
    }
}

/** Dark-mode Compose Preview of a Story Deck card. */
@Preview(showBackground = true)
@Composable
private fun WrappedStoryCardPreviewDark() {
    FitTheme(darkTheme = true) {
        Surface {
            val sample = WeeklySnapshotAggregator.buildSnapshot(
                runs = emptyList(),
                completedStrengthSessions = emptyList(),
                settings = UserSettings(weeklyGoalSessions = 4),
                period = WeeklySnapshotPeriod.THIS_WEEK,
                nowEpochMillis = 1_795_530_600_000L,
            )
            WrappedStoryCardPreview(spec = buildWrappedCardSpecs(sample).first())
        }
    }
}
