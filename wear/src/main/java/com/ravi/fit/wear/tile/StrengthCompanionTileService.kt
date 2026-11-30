package com.ravi.fit.wear.tile

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.ravi.fit.wear.WearCompanionActivity
import com.ravi.fit.wear.data.WearCompanionRepository
import com.ravi.fit.wear.domain.StrengthCalorieEstimator
import com.ravi.fit.wear.model.WearCompanionState
import java.time.Instant
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Lightweight Wear OS companion Tile for gym strength sessions.
 *
 * Displays live rest countdown + `+15s`/`Skip` actions while a timer is active, or latest
 * wrist heart rate, calories burned, and elapsed gym time with 1-tap `60s`/`90s` rest launchers
 * when no timeout is running. Strictly Strength-only and never touches Fitbit Exercise runs.
 */
class StrengthCompanionTileService : TileService() {

    /**
     * Processes clickable tile actions (`60s`, `90s`, `+15s`, `Skip`) and renders the current
     * [TileBuilders.Tile] snapshot.
     *
     * @param requestParams Wear OS Tile request metadata including `lastClickableId`.
     */
    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> {
        val repository = WearCompanionRepository.getInstance(this)
        handleTileClick(repository, requestParams.currentState.lastClickableId)
        val state = repository.currentSnapshot()
        return ImmediateListenableFuture(buildTileSnapshot(state = state, packageName = packageName))
    }

    /**
     * Returns empty static resources because the tile renders pure vector-free ProtoLayout text and chips.
     *
     * @param requestParams Resource version request from the Wear OS launcher.
     */
    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = ImmediateListenableFuture(
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build(),
    )

    /**
     * Executes interactive `LoadAction` button clicks sent from the Tile surface.
     *
     * @param repository Shared [WearCompanionRepository] handling timer state and phone sync.
     * @param clickableId Identifier attached to the tapped ProtoLayout element, if any.
     */
    internal fun handleTileClick(
        repository: WearCompanionRepository,
        clickableId: String?,
    ) {
        when (clickableId) {
            ACTION_START_60S -> repository.startRestTimer(DURATION_60S)
            ACTION_START_90S -> repository.startRestTimer(DURATION_90S)
            ACTION_ADD_15S -> repository.addTimerSeconds(DELTA_15S)
            ACTION_SKIP_TIMER -> repository.skipTimer()
        }
    }

    /**
     * Builds a complete [TileBuilders.Tile] for [state] targeting the [packageName] watch app.
     *
     * When a timer is active, emits a bounded two-entry [TimelineBuilders.Timeline] pairing a live
     * ProtoLayout dynamic countdown expression (`m:ss`) with an automatic post-expiry metrics entry.
     *
     * @param state Current [WearCompanionState] snapshot.
     * @param packageName Android application package name hosting [WearCompanionActivity].
     * @param nowMillis Reference wall-clock UTC epoch milliseconds used to bound timeline validity.
     */
    internal fun buildTileSnapshot(
        state: WearCompanionState,
        packageName: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): TileBuilders.Tile {
        val entries = if (state.isTimerRunning) {
            buildActiveTimerTimelineEntries(state = state, packageName = packageName, nowMillis = nowMillis)
        } else {
            listOf(timelineEntry(buildMetricsSummaryLayout(state = state, packageName = packageName)))
        }
        val timelineBuilder = TimelineBuilders.Timeline.Builder()
        entries.forEach(timelineBuilder::addTimelineEntry)
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(TILE_FRESHNESS_MILLIS)
            .setTileTimeline(timelineBuilder.build())
            .build()
    }

    /**
     * Builds the two bounded [TimelineBuilders.TimelineEntry] items for an active timer: the live
     * countdown entry until `effectiveEndMillis` and the automatic post-expiry metrics summary.
     *
     * @param state Active-timer [WearCompanionState].
     * @param packageName Android application package name hosting [WearCompanionActivity].
     * @param nowMillis Reference wall-clock UTC epoch milliseconds.
     */
    private fun buildActiveTimerTimelineEntries(
        state: WearCompanionState,
        packageName: String,
        nowMillis: Long,
    ): List<TimelineBuilders.TimelineEntry> {
        val effectiveEndMillis = if (state.timerEndEpochMillis > nowMillis) {
            state.timerEndEpochMillis
        } else {
            nowMillis + state.timerRemainingSeconds.coerceAtLeast(1) * MILLIS_PER_SECOND
        }
        val activeEntry = timelineEntry(
            layoutRoot = buildTimerActiveLayout(state = state, packageName = packageName, endEpochMillis = effectiveEndMillis),
            validity = timeInterval(startMillis = 0L, endMillis = effectiveEndMillis),
        )
        val expiredMetricsState = state.copy(
            isTimerRunning = false,
            timerRemainingSeconds = 0,
            timerTotalSeconds = 0,
            timerEndEpochMillis = 0L,
        )
        val postExpiryEntry = timelineEntry(
            layoutRoot = buildMetricsSummaryLayout(state = expiredMetricsState, packageName = packageName),
            validity = timeInterval(startMillis = effectiveEndMillis, endMillis = Long.MAX_VALUE),
        )
        return listOf(activeEntry, postExpiryEntry)
    }

    /**
     * Wraps [layoutRoot] and optional [validity] bounds in a [TimelineBuilders.TimelineEntry].
     *
     * @param layoutRoot Root ProtoLayout element for the timeline entry.
     * @param validity Optional time interval during which the entry is displayed.
     */
    private fun timelineEntry(
        layoutRoot: LayoutElementBuilders.LayoutElement,
        validity: TimelineBuilders.TimeInterval? = null,
    ): TimelineBuilders.TimelineEntry = TimelineBuilders.TimelineEntry.Builder()
        .apply { validity?.let(::setValidity) }
        .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layoutRoot).build())
        .build()

    /**
     * Creates a [TimelineBuilders.TimeInterval] spanning `[startMillis, endMillis)`.
     *
     * @param startMillis Inclusive UTC epoch millisecond start.
     * @param endMillis Exclusive UTC epoch millisecond end.
     */
    private fun timeInterval(
        startMillis: Long,
        endMillis: Long,
    ): TimelineBuilders.TimeInterval = TimelineBuilders.TimeInterval.Builder()
        .setStartMillis(startMillis)
        .setEndMillis(endMillis)
        .build()

    /**
     * Builds the active countdown Tile layout (`label`, dynamic countdown `m:ss`, HR pill, `+15s`, `Skip`, `Open`).
     *
     * @param state Active-timer [WearCompanionState].
     * @param packageName Application package name used for the `Open` launch action.
     * @param endEpochMillis UTC epoch millisecond deadline driving the dynamic countdown expression.
     */
    private fun buildTimerActiveLayout(
        state: WearCompanionState,
        packageName: String,
        endEpochMillis: Long,
    ): LayoutElementBuilders.LayoutElement {
        val hrText = state.heartRateBpm?.let { bpm -> "$bpm bpm" } ?: "-- bpm"
        val countdownText = StrengthCalorieEstimator.formatCountdown(state.timerRemainingSeconds)
        return tileRootColumn(
            children = listOf(
                styledText(state.timerLabel.uppercase(), FONT_SIZE_CAPTION, COLOR_ACCENT_COBALT, bold = true),
                spacerHeight(SPACE_SMALL_DP),
                dynamicCountdownText(
                    fallbackText = countdownText,
                    endEpochMillis = endEpochMillis,
                    sizeSp = FONT_SIZE_COUNTDOWN,
                    colorArgb = COLOR_TEXT_PRIMARY,
                ),
                spacerHeight(SPACE_TINY_DP),
                styledText(hrText, FONT_SIZE_CAPTION, COLOR_ACCENT_CORAL, bold = false),
                spacerHeight(SPACE_MEDIUM_DP),
                chipRow(
                    listOf(
                        loadActionChip("+15s", ACTION_ADD_15S, COLOR_SURFACE_ACCENT),
                        spacerWidth(SPACE_SMALL_DP),
                        loadActionChip("Skip", ACTION_SKIP_TIMER, COLOR_SURFACE_MUTED),
                        spacerWidth(SPACE_SMALL_DP),
                        openAppChip(packageName),
                    ),
                ),
            ),
        )
    }

    /**
     * Builds the main idle/active-workout Tile layout showing HR, calories, elapsed time, and `60s`/`90s` rest chips.
     *
     * @param state Current [WearCompanionState] when no rest timeout is running.
     * @param packageName Application package name used for the `Open` launch action.
     */
    private fun buildMetricsSummaryLayout(
        state: WearCompanionState,
        packageName: String,
    ): LayoutElementBuilders.LayoutElement {
        val header = state.workoutTitle.ifBlank { DEFAULT_TILE_HEADER }
        val hrValue = state.heartRateBpm?.toString() ?: "--"
        val calValue = "${state.caloriesKcal} cal"
        val timeValue = StrengthCalorieEstimator.formatElapsedTime(state.elapsedSeconds)
        return tileRootColumn(
            children = listOf(
                styledText(header, FONT_SIZE_CAPTION, COLOR_ACCENT_COBALT, bold = true),
                spacerHeight(SPACE_SMALL_DP),
                chipRow(
                    listOf(
                        metricColumn("HR", hrValue, COLOR_ACCENT_CORAL),
                        spacerWidth(SPACE_MEDIUM_DP),
                        metricColumn("CAL", calValue, COLOR_ACCENT_AMBER),
                        spacerWidth(SPACE_MEDIUM_DP),
                        metricColumn("TIME", timeValue, COLOR_ACCENT_EMERALD),
                    ),
                ),
                spacerHeight(SPACE_MEDIUM_DP),
                chipRow(
                    listOf(
                        loadActionChip("60s", ACTION_START_60S, COLOR_SURFACE_ACCENT),
                        spacerWidth(SPACE_SMALL_DP),
                        loadActionChip("90s", ACTION_START_90S, COLOR_SURFACE_ACCENT),
                        spacerWidth(SPACE_SMALL_DP),
                        openAppChip(packageName),
                    ),
                ),
            ),
        )
    }

    /**
     * Wraps [children] in a centered full-screen dark watch tile container.
     *
     * @param children Vertical stack of ProtoLayout elements.
     */
    private fun tileRootColumn(
        children: List<LayoutElementBuilders.LayoutElement>,
    ): LayoutElementBuilders.Box {
        val column = LayoutElementBuilders.Column.Builder()
            .setWidth(DimensionBuilders.wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        children.forEach(column::addContent)
        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(ColorBuilders.argb(COLOR_BACKGROUND))
                            .build(),
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setAll(DimensionBuilders.dp(ROOT_PADDING_DP))
                            .build(),
                    )
                    .build(),
            )
            .addContent(column.build())
            .build()
    }

    /**
     * Builds a compact 2-line metric block (`label` over `value`) for HR, calories, and time spent.
     *
     * @param label Short uppercase metric caption.
     * @param value Formatted metric value.
     * @param valueColor ARGB highlight color for [value].
     */
    private fun metricColumn(
        label: String,
        value: String,
        valueColor: Int,
    ): LayoutElementBuilders.Column = LayoutElementBuilders.Column.Builder()
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .addContent(styledText(label, FONT_SIZE_MICRO, COLOR_TEXT_SECONDARY, bold = true))
        .addContent(styledText(value, FONT_SIZE_METRIC, valueColor, bold = true))
        .build()

    /**
     * Builds a horizontal row of [elements] aligned along center.
     *
     * @param elements Row items and spacers.
     */
    private fun chipRow(
        elements: List<LayoutElementBuilders.LayoutElement>,
    ): LayoutElementBuilders.Row {
        val row = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        elements.forEach(row::addContent)
        return row.build()
    }

    /**
     * Creates a tappable pill chip dispatching an in-place [ActionBuilders.LoadAction].
     *
     * @param label Short button caption.
     * @param clickableId Unique ID delivered back via `lastClickableId`.
     * @param backgroundColor ARGB chip fill color.
     */
    private fun loadActionChip(
        label: String,
        clickableId: String,
        backgroundColor: Int,
    ): LayoutElementBuilders.Box = actionChip(
        label = label,
        backgroundColor = backgroundColor,
        clickable = ModifiersBuilders.Clickable.Builder()
            .setId(clickableId)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build(),
    )

    /**
     * Creates a tappable pill chip opening [WearCompanionActivity] on the watch.
     *
     * @param packageName Android package name of `:wear`.
     */
    private fun openAppChip(packageName: String): LayoutElementBuilders.Box {
        val activity = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName)
            .setClassName(ComponentName(packageName, WearCompanionActivity::class.java.name).className)
            .build()
        return actionChip(
            label = "Open",
            backgroundColor = COLOR_SURFACE_MUTED,
            clickable = ModifiersBuilders.Clickable.Builder()
                .setId(ACTION_OPEN_APP)
                .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build())
                .build(),
        )
    }

    /**
     * Builds a pill-shaped ProtoLayout button with [label], [backgroundColor], and [clickable].
     *
     * @param label Button text.
     * @param backgroundColor ARGB background fill.
     * @param clickable Tap action modifier.
     */
    private fun actionChip(
        label: String,
        backgroundColor: Int,
        clickable: ModifiersBuilders.Clickable,
    ): LayoutElementBuilders.Box = LayoutElementBuilders.Box.Builder()
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setClickable(clickable)
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(ColorBuilders.argb(backgroundColor))
                        .setCorner(
                            ModifiersBuilders.Corner.Builder()
                                .setRadius(DimensionBuilders.dp(CHIP_CORNER_DP))
                                .build(),
                        )
                        .build(),
                )
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setStart(DimensionBuilders.dp(CHIP_HORIZONTAL_PADDING_DP))
                        .setEnd(DimensionBuilders.dp(CHIP_HORIZONTAL_PADDING_DP))
                        .setTop(DimensionBuilders.dp(CHIP_VERTICAL_PADDING_DP))
                        .setBottom(DimensionBuilders.dp(CHIP_VERTICAL_PADDING_DP))
                        .build(),
                )
                .build(),
        )
        .addContent(styledText(label, FONT_SIZE_CHIP, COLOR_TEXT_PRIMARY, bold = true))
        .build()

    /**
     * Builds a single-line styled ProtoLayout [LayoutElementBuilders.Text].
     *
     * @param text Text content to display.
     * @param sizeSp Font size in sp.
     * @param colorArgb ARGB foreground color.
     * @param bold Whether bold weight is applied.
     */
    private fun styledText(
        text: String,
        sizeSp: Float,
        colorArgb: Int,
        bold: Boolean,
    ): LayoutElementBuilders.Text = LayoutElementBuilders.Text.Builder()
        .setText(text)
        .setMaxLines(SINGLE_LINE)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(DimensionBuilders.sp(sizeSp))
                .setColor(ColorBuilders.argb(colorArgb))
                .setWeight(
                    if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL,
                )
                .build(),
        )
        .build()

    /**
     * Builds a ProtoLayout dynamic countdown text element ticking every second toward [endEpochMillis].
     *
     * @param fallbackText Static `m:ss` fallback displayed before pipeline evaluation.
     * @param endEpochMillis UTC epoch millisecond deadline when the countdown reaches `0:00`.
     * @param sizeSp Font size in sp.
     * @param colorArgb ARGB foreground color.
     */
    private fun dynamicCountdownText(
        fallbackText: String,
        endEpochMillis: Long,
        sizeSp: Float,
        colorArgb: Int,
    ): LayoutElementBuilders.Text = LayoutElementBuilders.Text.Builder()
        .setText(
            TypeBuilders.StringProp.Builder(fallbackText)
                .setDynamicValue(buildDynamicCountdownExpression(endEpochMillis))
                .build(),
        )
        .setLayoutConstraintsForDynamicText(
            TypeBuilders.StringLayoutConstraint.Builder(COUNTDOWN_LAYOUT_TEMPLATE)
                .setAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
                .build(),
        )
        .setMaxLines(SINGLE_LINE)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(DimensionBuilders.sp(sizeSp))
                .setColor(ColorBuilders.argb(colorArgb))
                .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                .build(),
        )
        .build()

    /**
     * Constructs a clamped `m:ss` [DynamicBuilders.DynamicString] expression from platform time to [endEpochMillis].
     *
     * @param endEpochMillis UTC epoch millisecond deadline.
     */
    private fun buildDynamicCountdownExpression(endEpochMillis: Long): DynamicBuilders.DynamicString {
        val remaining = DynamicBuilders.DynamicInstant.platformTimeWithSecondsPrecision()
            .durationUntil(DynamicBuilders.DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(endEpochMillis)))
        val safeMinutes = DynamicBuilders.DynamicInt32
            .onCondition(remaining.toIntMinutes().gte(0))
            .use(remaining.toIntMinutes())
            .elseUse(0)
        val safeSeconds = DynamicBuilders.DynamicInt32
            .onCondition(remaining.getSecondsPart().gte(0))
            .use(remaining.getSecondsPart())
            .elseUse(0)
        val twoDigitSeconds = safeSeconds.format(
            DynamicBuilders.DynamicInt32.IntFormatter.Builder()
                .setMinIntegerDigits(TWO_DIGITS)
                .setGroupingUsed(false)
                .build(),
        )
        return safeMinutes.format()
            .concat(DynamicBuilders.DynamicString.constant(":"))
            .concat(twoDigitSeconds)
    }

    /**
     * Vertical spacer helper of [heightDp] dp.
     *
     * @param heightDp Vertical spacer height in dp.
     */
    private fun spacerHeight(heightDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder()
            .setHeight(DimensionBuilders.dp(heightDp))
            .build()

    /**
     * Horizontal spacer helper of [widthDp] dp.
     *
     * @param widthDp Horizontal spacer width in dp.
     */
    private fun spacerWidth(widthDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder()
            .setWidth(DimensionBuilders.dp(widthDp))
            .build()

    /**
     * Synchronous [ListenableFuture] wrapper returning a pre-computed value without extra dependencies.
     *
     * @property value Resolved value returned immediately to [TileService].
     */
    private class ImmediateListenableFuture<T>(
        private val value: T,
    ) : ListenableFuture<T> {
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false
        override fun isCancelled(): Boolean = false
        override fun isDone(): Boolean = true
        override fun get(): T = value
        override fun get(timeout: Long, unit: TimeUnit): T = value
        override fun addListener(listener: Runnable, executor: Executor) {
            executor.execute(listener)
        }
    }

    /** Tile action identifiers, colors, dimensions, and refresh cadence constants. */
    companion object {
        internal const val ACTION_START_60S = "start_60s"
        internal const val ACTION_START_90S = "start_90s"
        internal const val ACTION_ADD_15S = "add_15s"
        internal const val ACTION_SKIP_TIMER = "skip_timer"
        internal const val ACTION_OPEN_APP = "open_app"
        private const val RESOURCES_VERSION = "1"
        private const val DEFAULT_TILE_HEADER = "SIMPLYFIT GYM"
        private const val COUNTDOWN_LAYOUT_TEMPLATE = "00:00"
        private const val DURATION_60S = 60
        private const val DURATION_90S = 90
        private const val DELTA_15S = 15
        private const val MILLIS_PER_SECOND = 1_000L
        private const val TILE_FRESHNESS_MILLIS = 15_000L
        private const val TWO_DIGITS = 2
        private const val SINGLE_LINE = 1
        private const val ROOT_PADDING_DP = 14f
        private const val SPACE_TINY_DP = 4f
        private const val SPACE_SMALL_DP = 6f
        private const val SPACE_MEDIUM_DP = 10f
        private const val CHIP_CORNER_DP = 16f
        private const val CHIP_HORIZONTAL_PADDING_DP = 10f
        private const val CHIP_VERTICAL_PADDING_DP = 6f
        private const val FONT_SIZE_MICRO = 10f
        private const val FONT_SIZE_CAPTION = 12f
        private const val FONT_SIZE_CHIP = 12f
        private const val FONT_SIZE_METRIC = 14f
        private const val FONT_SIZE_COUNTDOWN = 34f
        private const val COLOR_BACKGROUND = 0xFF09090B.toInt()
        private const val COLOR_SURFACE_ACCENT = 0xFF1E3A8A.toInt()
        private const val COLOR_SURFACE_MUTED = 0xFF27272A.toInt()
        private const val COLOR_TEXT_PRIMARY = 0xFFFAFAFA.toInt()
        private const val COLOR_TEXT_SECONDARY = 0xFFA1A1AA.toInt()
        private const val COLOR_ACCENT_COBALT = 0xFF60A5FA.toInt()
        private const val COLOR_ACCENT_EMERALD = 0xFF34D399.toInt()
        private const val COLOR_ACCENT_AMBER = 0xFFFBBF24.toInt()
        private const val COLOR_ACCENT_CORAL = 0xFFFB7185.toInt()
    }
}
