package com.ravi.fit.ui

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.hybrid.WeeklySnapshotAggregator
import com.ravi.fit.domain.hybrid.WeeklySnapshotPeriod
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.today.TodayScreen
import com.ravi.fit.ui.today.WeeklySnapshotCardRenderer
import com.ravi.fit.ui.today.WeeklySnapshotSharePayload
import com.ravi.fit.ui.today.WeeklySnapshotSheet
import com.ravi.fit.ui.today.buildWrappedCardSpecs
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Unit + Robolectric UI & semantics suite for Issue #52 Weekly Trainer Wrapped Snapshot Cards. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WeeklySnapshotShareTest {
    /** Compose test rule hosting Today and WeeklySnapshotSheet. */
    @get:Rule
    val composeRule = createComposeRule()
    private var prevTz: TimeZone? = null
    private var hostView: View? = null

    /** Locks default timezone to UTC and clears FileProvider static path cache across Robolectric temp dirs. */
    @Before fun setUp() {
        prevTz = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        runCatching {
            FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as? MutableMap<*, *>
        }.getOrNull()?.clear()
    }

    /** Restores JVM timezone and view reference. */
    @After fun tearDown() { hostView = null; prevTz?.let(TimeZone::setDefault) }

    /** Verifies This Week / Last Week aggregation, run deduplication, and empty states. */
    @Test
    fun aggregator_separatesWeeks_deduplicatesAliasedRuns_andHandlesEmptyState() {
        val now = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli()
        val lastRun = sampleRun("r_last", Instant.parse("2026-11-25T12:00:00Z").toEpochMilli(), 6_000.0, 90)
        val thisRun = sampleRun("r_this", Instant.parse("2026-12-01T12:00:00Z").toEpochMilli(), 5_200.0, 82)
        val aliasedRun = sampleRun("hc-s_this", Instant.parse("2026-12-02T14:00:00Z").toEpochMilli(), 100.0, 40)
        val thisLift = sampleLift("s_this", Instant.parse("2026-12-02T14:00:00Z").toEpochMilli())
        val thisSnap = WeeklySnapshotAggregator.buildSnapshot(listOf(lastRun, thisRun, aliasedRun), listOf(thisLift, thisLift), UserSettings(weeklyGoalSessions = 3), WeeklySnapshotPeriod.THIS_WEEK, now, ZoneOffset.UTC)
        assertEquals("Nov 30 – Dec 6", thisSnap.consistency.isoDateRangeLabel)
        assertEquals(2, thisSnap.consistency.completedWorkouts); assertEquals(1, thisSnap.aerobic.runCount); assertEquals(1, thisSnap.strength.sessionCount)
        assertEquals("Barbell Back Squat", thisSnap.strength.topHighlights.first().exerciseName)
        assertTrue(thisSnap.trainerShareCaption.contains("2/3 workouts"))
        val lastSnap = WeeklySnapshotAggregator.buildSnapshot(listOf(lastRun, thisRun), emptyList(), UserSettings(weeklyGoalSessions = 3), WeeklySnapshotPeriod.LAST_WEEK, now, ZoneOffset.UTC)
        assertEquals("Nov 23 – Nov 29", lastSnap.consistency.isoDateRangeLabel); assertEquals(1, lastSnap.aerobic.runCount)
        assertEquals("0 Lifts", buildWrappedCardSpecs(lastSnap)[2].heroValue)
        val emptySnap = WeeklySnapshotAggregator.buildSnapshot(emptyList(), emptyList(), UserSettings(), WeeklySnapshotPeriod.THIS_WEEK, now, ZoneOffset.UTC)
        assertEquals("0 Runs", buildWrappedCardSpecs(emptySnap)[1].heroValue); assertEquals("0 Lifts", buildWrappedCardSpecs(emptySnap)[2].heroValue)
    }

    /** Verifies deterministic PNG export, FileProvider URIs, cache pruning, and Share intents. */
    @Test
    fun renderer_exportsNonBlankPngs_prunesCache_andLaunchesShareIntents() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cacheDir = File(app.cacheDir, "weekly_snapshots").apply { mkdirs() }
        repeat(15) { i -> File(cacheDir, "stale_$i.png").writeText("x") }
        val now = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli()
        val snap = WeeklySnapshotAggregator.buildSnapshot(listOf(sampleRun("r1", now - 3_600_000L, 5_000.0, 88)), listOf(sampleLift("s1", now - 7_200_000L)), UserSettings(), WeeklySnapshotPeriod.THIS_WEEK, now, ZoneOffset.UTC)
        val specs = buildWrappedCardSpecs(snap)
        val uris = WeeklySnapshotCardRenderer.exportCardsToCacheUris(app, "this_week", specs)
        assertEquals(3, uris.size); assertTrue(uris.all { it.toString().startsWith("content://com.ravi.simplyfit.feedback.fileprovider/") })
        assertTrue((cacheDir.listFiles()?.size ?: 0) <= 15)
        val bmp = WeeklySnapshotCardRenderer.renderCardBitmap(specs.first())
        assertEquals(1080, bmp.width); assertEquals(1350, bmp.height)
        val colors = (0 until bmp.height step 40).flatMap { y -> (0 until bmp.width step 40).map { x -> bmp.getPixel(x, y) } }.filter { Color.alpha(it) > 0 }.toSet()
        assertTrue(colors.size >= 3); bmp.recycle()
        WeeklySnapshotCardRenderer.launchSystemShare(app, WeeklySnapshotSharePayload(listOf(uris.first()), snap.trainerShareCaption, false))
        val single = Shadows.shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, single.action); assertNotNull(single.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        WeeklySnapshotCardRenderer.launchSystemShare(app, WeeklySnapshotSharePayload(uris, snap.trainerShareCaption, true))
        val multi = Shadows.shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multi.action); assertEquals(3, multi.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)?.size)
    }

    /** Verifies TodayScreen card opens sheet, switches weeks, swipes 3 cards, and emits share payloads. */
    @Test
    fun todayScreen_opensSheet_switchesWeeks_swipesCards_andEmitsPayloads() {
        val now = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli()
        val captured = mutableListOf<WeeklySnapshotSharePayload>()
        val runs = listOf(sampleRun("r_this", Instant.parse("2026-12-01T12:00:00Z").toEpochMilli(), 5_000.0, 84), sampleRun("r_last", Instant.parse("2026-11-25T12:00:00Z").toEpochMilli(), 7_500.0, 91))
        val lifts = listOf(sampleLift("s_this", Instant.parse("2026-12-02T14:00:00Z").toEpochMilli()))
        composeRule.setContent {
            FitTheme(darkTheme = true) {
                TodayScreen(
                    settings = UserSettings(weeklyGoalSessions = 3), onNavigateToRuns = {}, onNavigateToStrength = {},
                    latestRun = runs.first(), analyzedRuns = runs, completedStrengthSessions = lifts,
                    clockMillis = { now }, onShareWeeklySnapshot = { captured.add(it) },
                )
            }
        }
        composeRule.onNodeWithTag("today_share_weekly_snapshot_card").performClick()
        composeRule.onNodeWithTag("weekly_snapshot_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("wrapped_card_consistency").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_period_last_week").performClick()
        composeRule.onNodeWithText("Nov 23 – Nov 29").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_period_this_week").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("weekly_snapshot_share_card_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, captured.size); assertFalse(captured[0].isMultiple); assertEquals(1, captured[0].uris.size)
        composeRule.onNodeWithTag("weekly_snapshot_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("wrapped_card_aerobic").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("wrapped_card_strength").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_share_all_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(2, captured.size); assertTrue(captured[1].isMultiple); assertEquals(3, captured[1].uris.size)
    }

    /** Verifies 48dp touch targets and zero clipped labels on WeeklySnapshotSheet at 1.0x and 1.3x font scale. */
    @Test
    fun weeklySnapshotSheet_passesSemantics_atDefaultAndLargeFontScale() {
        val now = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli()
        val run = sampleRun("r1", now - 3_600_000L, 5_500.0, 86); val lift = sampleLift("s1", now - 7_200_000L)
        var darkState by mutableStateOf(true); var scaleState by mutableFloatStateOf(1.0f)
        composeRule.setContent {
            hostView = LocalView.current; val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scaleState), LocalRippleConfiguration provides null) {
                FitTheme(darkTheme = darkState) { WeeklySnapshotSheet(listOf(run), listOf(lift), UserSettings(), { now }, onDismiss = {}) }
            }
        }
        composeRule.onNodeWithTag("weekly_snapshot_sheet").assertIsDisplayed(); assertSheetSemantics(1.0f)
        darkState = false; scaleState = 1.3f; composeRule.waitForIdle(); assertSheetSemantics(1.3f)
    }

    private fun assertSheetSemantics(scale: Float) {
        val density = hostView!!.resources.displayMetrics.density
        val scope = hasAnyAncestor(hasTestTag("weekly_snapshot_sheet"))
        composeRule.onAllNodes(hasClickAction() and scope, useUnmergedTree = false).fetchSemanticsNodes(atLeastOneRootRequired = false).forEach { n ->
            assertTrue("Touch target <48dp at ${scale}x", n.touchBoundsInRoot.width / density >= 47.5f && n.touchBoundsInRoot.height / density >= 47.5f)
        }
        val hasText = SemanticsMatcher("text") { it.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true }
        composeRule.onAllNodes(hasText and scope, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false).forEach { n ->
            val res = mutableListOf<TextLayoutResult>()
            if (n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res) == true) {
                res.forEach { r ->
                    val ellipsized = r.layoutInput.overflow == TextOverflow.Ellipsis && (0 until r.lineCount).any(r::isLineEllipsized)
                    if (!ellipsized) assertFalse("Clipped text at ${scale}x", (0 until r.lineCount).any { l -> (r.getLineRight(l) - r.getLineLeft(l)) - r.size.width > 2f })
                }
            }
        }
    }

    private fun sampleRun(id: String, startMs: Long, distM: Double, z2Pct: Int): AnalyzedRun = AnalyzedRun(
        id, "Easy Zone 2 Run", startMs, 2_400L, distM, 420, 136, 143,
        ZoneBreakdown(180L, (24L * z2Pct).coerceAtLeast(0L), (24L * (100 - z2Pct)).coerceAtLeast(0L)), 1.12,
        CardiacDriftResult(1.14, 1.10, 135, 138, 418, 422, 3.5, true), 1_500L, RunTag.EASY_Z2, "",
        runWalkDurability = RunWalkDurability(2_200L, 200L, 92, 8, 1_500L, 1),
    )

    private fun sampleLift(id: String, completedMs: Long): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        id, "heavy_squat_based", "Heavy Squat Based", false, completedMs - 2_700_000L, completedMs, 2_700L, 8, 7_500.0, "",
        StrengthCoachContext(id, "Heavy Squat Based", 2_700L, listOf(StrengthExerciseCoachSummary("Barbell Back Squat", "Squat", listOf(StrengthSetCoachSummary(1, "Top", 225.0, 5, rir = 2, estimatedOneRepMaxLbs = 262.5))))),
    )
}
