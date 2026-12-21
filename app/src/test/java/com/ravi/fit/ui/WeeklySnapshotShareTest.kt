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
import androidx.compose.ui.test.performScrollTo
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
import com.ravi.fit.ui.today.buildTrainerBriefSpec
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

/** Unit + Robolectric UI & Bitmap renderer suite for Kinetic Aurora Weekly Trainer Brief & Story Deck. */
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
    @Before
    fun setUp() {
        prevTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        runCatching {
            FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as? MutableMap<*, *>
        }.getOrNull()?.clear()
    }

    /** Restores JVM timezone and view reference. */
    @After
    fun tearDown() {
        hostView = null
        prevTz?.let(TimeZone::setDefault)
    }

    /** Verifies This/Last Week separation, full compound+accessory session breakdowns, and Friday readiness timing. */
    @Test
    fun aggregator_buildsFullSessionBreakdowns_compoundAndAccessories_andReadinessTiming() {
        val fridayMorning = Instant.parse("2026-12-04T14:00:00Z").toEpochMilli()
        val lastRun = sampleRun("r_last", Instant.parse("2026-11-25T12:00:00Z").toEpochMilli(), 6_000.0, 90)
        val thisRun = sampleRun("r_this", Instant.parse("2026-12-01T12:00:00Z").toEpochMilli(), 5_200.0, 82)
        val aliasedRun = sampleRun("hc-s_squat", Instant.parse("2026-12-03T12:00:00Z").toEpochMilli(), 100.0, 40)
        val benchSession = sampleUpperSession("s_bench", Instant.parse("2026-11-30T17:00:00Z").toEpochMilli())
        val squatSession = sampleLowerSession("s_squat", Instant.parse("2026-12-03T12:00:00Z").toEpochMilli())

        val thisSnap = WeeklySnapshotAggregator.buildSnapshot(
            runs = listOf(lastRun, thisRun, aliasedRun),
            completedStrengthSessions = listOf(squatSession, benchSession, squatSession),
            settings = UserSettings(weeklyGoalSessions = 3, zone2FloorBpm = 126, zone2CeilingBpm = 144),
            period = WeeklySnapshotPeriod.THIS_WEEK,
            nowEpochMillis = fridayMorning,
            zoneId = ZoneOffset.UTC,
        )

        assertEquals("Nov 30 – Dec 6", thisSnap.consistency.isoDateRangeLabel)
        assertEquals(3, thisSnap.consistency.completedWorkouts)
        assertEquals(1, thisSnap.aerobic.runCount)
        assertEquals(2, thisSnap.strength.sessionCount)
        assertEquals(2, thisSnap.strength.sessions.size)

        val firstSession = thisSnap.strength.sessions[0]
        assertEquals("Mon Nov 30", firstSession.sessionDateLabel)
        assertEquals("Heavy Bench Based", firstSession.templateTitle)
        assertEquals(45, firstSession.durationMinutes)
        assertEquals(12, firstSession.totalSets)
        assertEquals(4, firstSession.exercises.size)
        assertTrue(firstSession.exercises[0].isCompound)
        assertFalse(firstSession.exercises[2].isCompound)
        assertEquals("Face Pulls", firstSession.exercises[2].exerciseName)
        assertEquals("35 lb × 15 × 3 · RIR 2", firstSession.exercises[2].summaryLine)
        assertEquals("175 lb × 5 + 145 × 8 × 2 · RIR 2", firstSession.exercises[0].summaryLine)

        val secondSession = thisSnap.strength.sessions[1]
        assertEquals("Thu Dec 3", secondSession.sessionDateLabel)
        assertEquals("Heavy Squat Based", secondSession.templateTitle)
        assertEquals(4, secondSession.exercises.size)
        assertEquals("Standing Calf Raise", secondSession.exercises[3].exerciseName)
        assertEquals("120 lb × 15 × 3 · RIR 1", secondSession.exercises[3].summaryLine)

        val readiness = thisSnap.strength.lowerBodyReadiness!!
        assertTrue(readiness.isGuardrailActive)
        assertEquals(26, readiness.hoursSinceLastHeavyLower)
        assertEquals(139, readiness.suggestedRecoveryCeilingBpm)
        assertTrue(readiness.detailSummary.contains("26h ago"))
        assertTrue(readiness.detailSummary.contains("139 BPM"))

        // 50h after heavy squat -> guardrail cleared for Friday/Saturday aerobic calibration.
        val clearedSnap = WeeklySnapshotAggregator.buildSnapshot(
            runs = listOf(thisRun),
            completedStrengthSessions = listOf(squatSession),
            settings = UserSettings(weeklyGoalSessions = 3, zone2FloorBpm = 126, zone2CeilingBpm = 144),
            period = WeeklySnapshotPeriod.THIS_WEEK,
            nowEpochMillis = Instant.parse("2026-12-05T14:00:00Z").toEpochMilli(),
            zoneId = ZoneOffset.UTC,
        )
        assertFalse(clearedSnap.strength.lowerBodyReadiness!!.isGuardrailActive)
        assertEquals("Legs Cleared", clearedSnap.strength.lowerBodyReadiness!!.statusTitle)
        assertEquals(50, clearedSnap.strength.lowerBodyReadiness!!.hoursSinceLastHeavyLower)

        val lastSnap = WeeklySnapshotAggregator.buildSnapshot(
            runs = listOf(lastRun, thisRun),
            completedStrengthSessions = emptyList(),
            settings = UserSettings(weeklyGoalSessions = 3),
            period = WeeklySnapshotPeriod.LAST_WEEK,
            nowEpochMillis = fridayMorning,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals("Nov 23 – Nov 29", lastSnap.consistency.isoDateRangeLabel)
        assertEquals(1, lastSnap.aerobic.runCount)
        assertEquals("0 Lifts", buildWrappedCardSpecs(lastSnap)[2].heroValue)
    }

    /** Verifies set summary formatting across top+backoff, varying RIRs, bodyweight, and timed intervals. */
    @Test
    fun aggregator_formatsSetSummaries_withoutLoss() {
        val mixedRir = listOf(
            StrengthSetCoachSummary(1, "Warm-up", 135.0, 5),
            StrengthSetCoachSummary(2, "Top", 225.0, 5, rir = 1, estimatedOneRepMaxLbs = 262.5),
            StrengthSetCoachSummary(3, "Working", 185.0, 8, rir = 2),
            StrengthSetCoachSummary(4, "Working", 185.0, 8, rir = 2),
        )
        val nonWarmup = mixedRir.drop(1)
        assertEquals("225 lb × 5 · RIR 1 + 185 × 8 × 2 · RIR 2", WeeklySnapshotAggregator.formatExerciseSetSummary(nonWarmup))

        val bwSets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 0.0, 12, rir = 1) }
        assertEquals("BW × 12 × 3 · RIR 1", WeeklySnapshotAggregator.formatExerciseSetSummary(bwSets))

        val timedSets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 0.0, 45, isTimedSet = true) }
        assertEquals("45s × 3", WeeklySnapshotAggregator.formatExerciseSetSummary(timedSets))
    }

    /** Verifies Kinetic Aurora Trainer Brief dynamic PNG sizing, Story Deck per-session cards, cache pruning, and Share intents. */
    @Test
    fun renderer_autoSizesTrainerBriefBitmap_exportsStoryDeck_andLaunchesShareIntents() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cacheDir = File(app.cacheDir, "weekly_snapshots").apply { mkdirs() }
        repeat(18) { i -> File(cacheDir, "stale_$i.png").writeText("x") }

        val now = Instant.parse("2026-12-04T18:00:00Z").toEpochMilli()
        val sessions = listOf(
            sampleUpperSession("s1", Instant.parse("2026-11-30T17:00:00Z").toEpochMilli()),
            sampleLowerSession("s2", Instant.parse("2026-12-02T17:00:00Z").toEpochMilli()),
            sampleDeadliftSession("s3", Instant.parse("2026-12-04T13:00:00Z").toEpochMilli()),
        )
        val snap = WeeklySnapshotAggregator.buildSnapshot(
            runs = listOf(sampleRun("r1", now - 3_600_000L, 5_000.0, 88)),
            completedStrengthSessions = sessions,
            settings = UserSettings(weeklyGoalSessions = 4),
            period = WeeklySnapshotPeriod.THIS_WEEK,
            nowEpochMillis = now,
            zoneId = ZoneOffset.UTC,
        )

        // 1. Dynamic-height Trainer Brief (1 Card): 1080px wide, expands beyond 1350px when 3 sessions + accessories exist.
        val briefSpec = buildTrainerBriefSpec(snap)
        val briefBmp = WeeklySnapshotCardRenderer.renderTrainerBriefBitmap(briefSpec)
        assertEquals(1080, briefBmp.width)
        assertTrue("Expected dynamic height > 1350px for 3 full sessions, got ${briefBmp.height}", briefBmp.height > 1350)
        val briefColors = (0 until briefBmp.height step 48)
            .flatMap { y -> (0 until briefBmp.width step 48).map { x -> briefBmp.getPixel(x, y) } }
            .filter { Color.alpha(it) > 0 }
            .toSet()
        assertTrue("Expected rich aurora palette in rendered brief", briefColors.size >= 6)
        briefBmp.recycle()

        val briefUris = WeeklySnapshotCardRenderer.exportTrainerBriefToCacheUri(app, "this_week", briefSpec)
        assertEquals(1, briefUris.size)
        assertTrue(briefUris.first().toString().startsWith("content://com.ravi.simplyfit.feedback.fileprovider/"))

        // 2. Story Deck: Consistency + Aerobic + 3 per-session Strength cards = 5 cards.
        val storySpecs = buildWrappedCardSpecs(snap)
        assertEquals(5, storySpecs.size)
        assertEquals("consistency", storySpecs[0].fileSlug)
        assertEquals("aerobic", storySpecs[1].fileSlug)
        assertEquals("strength_1", storySpecs[2].fileSlug)
        assertEquals("strength_2", storySpecs[3].fileSlug)
        assertEquals("strength_3", storySpecs[4].fileSlug)
        assertEquals(4, storySpecs[2].exerciseRows.size)
        assertEquals(4, storySpecs[3].exerciseRows.size)

        val storyUris = WeeklySnapshotCardRenderer.exportCardsToCacheUris(app, "this_week", storySpecs)
        assertEquals(5, storyUris.size)
        assertTrue((cacheDir.listFiles()?.size ?: 0) <= 21)

        val storyBmp = WeeklySnapshotCardRenderer.renderCardBitmap(storySpecs[2])
        assertEquals(1080, storyBmp.width)
        assertEquals(1350, storyBmp.height)
        storyBmp.recycle()

        WeeklySnapshotCardRenderer.launchSystemShare(app, WeeklySnapshotSharePayload(briefUris, snap.trainerShareCaption, false))
        val single = Shadows.shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, single.action)
        assertNotNull(single.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))

        WeeklySnapshotCardRenderer.launchSystemShare(app, WeeklySnapshotSharePayload(storyUris, snap.trainerShareCaption, true))
        val multi = Shadows.shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multi.action)
        assertEquals(5, multi.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)?.size)
    }

    /** Verifies TodayScreen opens Trainer Brief (default, with all accessories), toggles Story Deck, and shares both. */
    @Test
    fun todayScreen_defaultsToTrainerBrief_togglesToStoryDeck_andEmitsPayloads() {
        val now = Instant.parse("2026-12-04T18:00:00Z").toEpochMilli()
        val captured = mutableListOf<WeeklySnapshotSharePayload>()
        val runs = listOf(
            sampleRun("r_this", Instant.parse("2026-12-01T12:00:00Z").toEpochMilli(), 5_000.0, 84),
            sampleRun("r_last", Instant.parse("2026-11-25T12:00:00Z").toEpochMilli(), 7_500.0, 91),
        )
        val lifts = listOf(
            sampleUpperSession("s_bench", Instant.parse("2026-11-30T17:00:00Z").toEpochMilli()),
            sampleLowerSession("s_squat", Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()),
        )

        composeRule.setContent {
            FitTheme(darkTheme = true) {
                TodayScreen(
                    settings = UserSettings(weeklyGoalSessions = 3),
                    onNavigateToRuns = {},
                    onNavigateToStrength = {},
                    latestRun = runs.first(),
                    analyzedRuns = runs,
                    completedStrengthSessions = lifts,
                    clockMillis = { now },
                    onShareWeeklySnapshot = { captured.add(it) },
                )
            }
        }

        composeRule.onNodeWithTag("today_share_weekly_snapshot_card").performClick()
        composeRule.onNodeWithTag("weekly_snapshot_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("trainer_brief_card").assertIsDisplayed()
        // Accessories are present in Trainer Brief without truncation.
        composeRule.onNodeWithText("Face Pulls").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Standing Calf Raise").performScrollTo().assertIsDisplayed()

        // Share Trainer Brief (1 Card) via Share Image.
        composeRule.onNodeWithTag("weekly_snapshot_share_image_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, captured.size)
        assertFalse(captured[0].isMultiple)
        assertEquals(1, captured[0].uris.size)

        // Switch to Last Week and back to This Week.
        composeRule.onNodeWithTag("weekly_snapshot_period_last_week").performScrollTo().performClick()
        composeRule.onNodeWithText("Nov 23 – Nov 29 · 0w Streak").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_period_this_week").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Toggle to Story Deck -> swipe through Consistency, Aerobic, Session 1, Session 2 -> Share single card & Share All (4).
        composeRule.onNodeWithTag("weekly_snapshot_format_story_deck").performScrollTo().performClick()
        composeRule.onNodeWithTag("wrapped_card_consistency").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_share_card_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(2, captured.size)
        assertFalse(captured[1].isMultiple)
        assertEquals(1, captured[1].uris.size)
        composeRule.onNodeWithTag("weekly_snapshot_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("wrapped_card_aerobic").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("wrapped_card_strength_1").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("wrapped_card_strength_2").assertIsDisplayed()
        composeRule.onNodeWithTag("weekly_snapshot_share_all_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(3, captured.size)
        assertTrue(captured[2].isMultiple)
        assertEquals(4, captured[2].uris.size)
    }

    /** Verifies mega-sessions (>10 exercises) split cleanly across Story Deck pages and expand Trainer Brief PNG height. */
    @Test
    fun storyDeck_splitsMegaSession_withoutTruncatingAccessories() {
        val now = Instant.parse("2026-12-04T18:00:00Z").toEpochMilli()
        val twelveExercises = (1..12).map { idx ->
            StrengthExerciseCoachSummary(
                exerciseName = if (idx == 1) "Barbell Back Squat" else "Accessory Movement $idx",
                movementPattern = "Squat",
                sets = List(3) { s -> StrengthSetCoachSummary(s + 1, if (idx == 1 && s == 0) "Top" else "Working", 40.0 + idx * 5, 10, rir = 2) },
            )
        }
        val megaSession = CompletedStrengthWorkoutSummary(
            sessionId = "mega_1",
            sourceTemplateId = "heavy_squat",
            title = "Mega Hybrid Lift",
            isTimedCircuit = false,
            startedAtEpochMillis = now - 4_200_000L,
            completedAtEpochMillis = now - 600_000L,
            durationSeconds = 3_600L,
            completedSetCount = 36,
            totalVolumeLbs = 18_500.0,
            notes = "",
            coachContext = StrengthCoachContext("mega_1", "Mega Hybrid Lift", 3_600L, twelveExercises),
        )
        val snap = WeeklySnapshotAggregator.buildSnapshot(
            runs = emptyList(),
            completedStrengthSessions = listOf(megaSession),
            settings = UserSettings(weeklyGoalSessions = 4),
            period = WeeklySnapshotPeriod.THIS_WEEK,
            nowEpochMillis = now,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(12, snap.strength.sessions.single().exercises.size)
        val specs = buildWrappedCardSpecs(snap)
        // Consistency + Aerobic + strength_1 (10 exercises) + strength_1_p2 (2 exercises) = 4 cards.
        assertEquals(4, specs.size)
        assertEquals("strength_1", specs[2].fileSlug)
        assertEquals(10, specs[2].exerciseRows.size)
        assertEquals("strength_1_p2", specs[3].fileSlug)
        assertEquals(2, specs[3].exerciseRows.size)
        assertEquals("Accessory Movement 12", specs[3].exerciseRows.last().exerciseName)

        val briefBmp = WeeklySnapshotCardRenderer.renderTrainerBriefBitmap(buildTrainerBriefSpec(snap))
        assertEquals(1080, briefBmp.width)
        assertTrue("Expected tall bitmap for 12 exercises, got ${briefBmp.height}", briefBmp.height > 1500)
        briefBmp.recycle()
    }

    /** Verifies 48dp touch targets and zero clipped labels on WeeklySnapshotSheet at 1.0x and 1.3x font scale. */
    @Test
    fun weeklySnapshotSheet_passesSemantics_atDefaultAndLargeFontScale() {
        val now = Instant.parse("2026-12-04T18:00:00Z").toEpochMilli()
        val run = sampleRun("r1", now - 3_600_000L, 5_500.0, 86)
        val lift = sampleLowerSession("s1", now - 7_200_000L)
        var darkState by mutableStateOf(true)
        var scaleState by mutableFloatStateOf(1.0f)

        composeRule.setContent {
            hostView = LocalView.current
            val d = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(d.density, scaleState),
                LocalRippleConfiguration provides null,
            ) {
                FitTheme(darkTheme = darkState) {
                    WeeklySnapshotSheet(listOf(run), listOf(lift), UserSettings(), { now }, onDismiss = {})
                }
            }
        }

        composeRule.onNodeWithTag("weekly_snapshot_sheet").assertIsDisplayed()
        assertSheetSemantics(1.0f)

        darkState = false
        scaleState = 1.3f
        composeRule.waitForIdle()
        assertSheetSemantics(1.3f)

        composeRule.onNodeWithTag("weekly_snapshot_format_story_deck").performClick()
        composeRule.waitForIdle()
        assertSheetSemantics(1.3f)
    }

    private fun assertSheetSemantics(scale: Float) {
        val density = hostView!!.resources.displayMetrics.density
        val scope = hasAnyAncestor(hasTestTag("weekly_snapshot_sheet"))
        composeRule.onAllNodes(hasClickAction() and scope, useUnmergedTree = false)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .forEach { n ->
                assertTrue(
                    "Touch target <48dp at ${scale}x",
                    n.touchBoundsInRoot.width / density >= 47.5f && n.touchBoundsInRoot.height / density >= 47.5f,
                )
            }
        val hasText = SemanticsMatcher("text") { it.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true }
        composeRule.onAllNodes(hasText and scope, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .forEach { n ->
                val res = mutableListOf<TextLayoutResult>()
                if (n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res) == true) {
                    res.forEach { r ->
                        val ellipsized = r.layoutInput.overflow == TextOverflow.Ellipsis && (0 until r.lineCount).any(r::isLineEllipsized)
                        if (!ellipsized) {
                            assertFalse(
                                "Clipped text '${r.layoutInput.text}' at ${scale}x",
                                (0 until r.lineCount).any { l -> (r.getLineRight(l) - r.getLineLeft(l)) - r.size.width > 2f },
                            )
                        }
                    }
                }
            }
    }

    private fun sampleRun(id: String, startMs: Long, distM: Double, z2Pct: Int): AnalyzedRun = AnalyzedRun(
        sessionId = id,
        displayTitle = "Easy Zone 2 Run",
        startTimeEpochMillis = startMs,
        durationSeconds = 2_400L,
        distanceMeters = distM,
        avgPaceSecondsPerKm = 420,
        avgHeartRateBpm = 136,
        maxHeartRateBpm = 143,
        zoneBreakdown = ZoneBreakdown(180L, (24L * z2Pct).coerceAtLeast(0L), (24L * (100 - z2Pct)).coerceAtLeast(0L)),
        efficiencyFactor = 1.12,
        cardiacDrift = CardiacDriftResult(1.14, 1.10, 135, 138, 418, 422, 3.5, true),
        longestContinuousZone2Seconds = 1_500L,
        runTag = RunTag.EASY_Z2,
        notes = "",
        runWalkDurability = RunWalkDurability(2_200L, 200L, 92, 8, 1_500L, 1),
    )

    private fun sampleUpperSession(id: String, completedMs: Long): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = id,
        sourceTemplateId = "heavy_bench",
        title = "Heavy Bench Based",
        isTimedCircuit = false,
        startedAtEpochMillis = completedMs - 2_700_000L,
        completedAtEpochMillis = completedMs,
        durationSeconds = 2_700L,
        completedSetCount = 12,
        totalVolumeLbs = 7_420.0,
        notes = "Bar speed felt snappy.",
        coachContext = StrengthCoachContext(
            sessionId = id,
            templateTitle = "Heavy Bench Based",
            durationSeconds = 2_700L,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Bench Press",
                    movementPattern = "Horizontal Push",
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Top", 175.0, 5, rir = 2, estimatedOneRepMaxLbs = 204.2),
                        StrengthSetCoachSummary(2, "Working", 145.0, 8, rir = 2),
                        StrengthSetCoachSummary(3, "Working", 145.0, 8, rir = 2),
                    ),
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Romanian Deadlift",
                    movementPattern = "Hinge",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 135.0, 8, rir = 2) },
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Face Pulls",
                    movementPattern = "Pull",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 35.0, 15, rir = 2) },
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Cable Triceps Extension",
                    movementPattern = "Vertical Push",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 45.0, 12, rir = 1) },
                ),
            ),
        ),
    )

    private fun sampleLowerSession(id: String, completedMs: Long): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = id,
        sourceTemplateId = "heavy_squat",
        title = "Heavy Squat Based",
        isTimedCircuit = false,
        startedAtEpochMillis = completedMs - 3_000_000L,
        completedAtEpochMillis = completedMs,
        durationSeconds = 3_000L,
        completedSetCount = 12,
        totalVolumeLbs = 10_200.0,
        notes = "",
        coachContext = StrengthCoachContext(
            sessionId = id,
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
                    exerciseName = "Bulgarian Split Squats",
                    movementPattern = "Squat",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 35.0, 10, rir = 2) },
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

    private fun sampleDeadliftSession(id: String, completedMs: Long): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = id,
        sourceTemplateId = "heavy_deadlift",
        title = "Heavy Deadlift Based",
        isTimedCircuit = false,
        startedAtEpochMillis = completedMs - 2_880_000L,
        completedAtEpochMillis = completedMs,
        durationSeconds = 2_880L,
        completedSetCount = 11,
        totalVolumeLbs = 9_650.0,
        notes = "",
        coachContext = StrengthCoachContext(
            sessionId = id,
            templateTitle = "Heavy Deadlift Based",
            durationSeconds = 2_880L,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Conventional Deadlift",
                    movementPattern = "Hinge",
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Top", 275.0, 3, rir = 1, estimatedOneRepMaxLbs = 302.5),
                        StrengthSetCoachSummary(2, "Working", 225.0, 5, rir = 2),
                    ),
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Seated Cable Row",
                    movementPattern = "Pull",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 110.0, 10, rir = 2) },
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Dumbbell Lateral Raise",
                    movementPattern = "Vertical Push",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 20.0, 15, rir = 1) },
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Hanging Leg Raises",
                    movementPattern = "Core",
                    sets = List(3) { i -> StrengthSetCoachSummary(i + 1, "Working", 0.0, 12, rir = 2) },
                ),
            ),
        ),
    )
}
