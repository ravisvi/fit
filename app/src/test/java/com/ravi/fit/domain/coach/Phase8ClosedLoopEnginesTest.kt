package com.ravi.fit.domain.coach

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.hybrid.HybridReadinessAnalyzer
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LayoffTier
import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.ui.coach.CoachMarkdownFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive unit test suite verifying Phase 8 (`V0-08`) pure-Kotlin closed-loop engines:
 * [CoachMarkdownFormatter], [StructuredCoachJsonCodec], [NextRunFocusEngine],
 * [StrengthContinuityEngine], and [HybridReadinessAnalyzer] layoff-extended guardrails.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase8ClosedLoopEnginesTest {

    /**
     * Verifies [CoachMarkdownFormatter] transforms headings, indented bullets, numbered lists,
     * horizontal rules, `***bold-italic***`, `**bold**`, `*italic*`, and `` `code` `` into clean
     * styled `AnnotatedString` spans while scrubbing unmatched `**` and stray `*`.
     */
    @Test
    fun coachMarkdownFormatter_rendersStructuredMarkdownAndScrubsStrayDelimiters() {
        val raw = """
            ### Aerobic Diagnosis
            ---
              - Keep ***Km 1*** relaxed at **136 BPM**
              * Focus on *smooth cadence* using `Zone 2`
            1. Warm up for **unclosed bold
            2) Cap stray *marker and trailing* star
        """.trimIndent()

        val formatted = CoachMarkdownFormatter.format(raw)
        val plain = formatted.text

        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("###"))
        assertFalse(plain.contains("---"))
        assertTrue(plain.contains("Aerobic Diagnosis"))
        assertTrue(plain.contains("  • Keep Km 1 relaxed at 136 BPM"))
        assertTrue(plain.contains("  • Focus on smooth cadence using Zone 2"))
        assertTrue(plain.contains("1. Warm up for unclosed bold"))
        assertTrue(plain.contains("2. Cap stray marker and trailing star"))

        assertTrue(hasSpanForText(formatted, "Aerobic Diagnosis") { it.fontWeight == FontWeight.SemiBold })
        assertTrue(hasSpanForText(formatted, "Km 1") { it.fontWeight == FontWeight.Bold && it.fontStyle == FontStyle.Italic })
        assertTrue(hasSpanForText(formatted, "136 BPM") { it.fontWeight == FontWeight.Bold })
        assertTrue(hasSpanForText(formatted, "smooth cadence") { it.fontStyle == FontStyle.Italic })
        assertTrue(hasSpanForText(formatted, "Zone 2") { it.fontFamily == FontFamily.Monospace })
    }

    /**
     * Verifies [StructuredCoachJsonCodec] parses fenced structured debrief JSON (`nextRunFocus`
     * and `nextStrengthFocus`), follow-up deltas (`proposedRunFocus`, `proposedStrengthSwap`,
     * `bodyNote`), and falls back cleanly on legacy plain markdown replies.
     */
    @Test
    fun structuredCoachJsonCodec_parsesDebriefsFollowUpDeltasCodeFencesAndLegacyFallback() {
        val fencedRunDebrief = """
            ```json
            {
              "headline": "84% Zone 2 control; ease Km 1 to delay walking.",
              "whatWentWell": ["Held 135 BPM average across 25 minutes."],
              "diagnosis": ["Km 1 opened hot at 6:45/km, triggering drift."],
              "nextRunFocus": {
                "wholeRunCapBpm": 139,
                "openingPaceChip": "Open Km 1–2 ~7:30/km",
                "durabilityGoalChip": "Goal: 22m before walk",
                "summaryLine": "Start slower to run 22m continuously."
              }
            }
            ```
        """.trimIndent()

        val runTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = fencedRunDebrief,
            sourceSessionId = RUN_ID_NEW,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(runTurn is ParsedCoachTurn.Debrief)
        val debrief = (runTurn as ParsedCoachTurn.Debrief).debrief
        assertEquals("84% Zone 2 control; ease Km 1 to delay walking.", debrief.headline)
        assertEquals(139, debrief.nextRunFocus?.wholeRunCapBpm)
        assertEquals(RUN_ID_NEW, debrief.nextRunFocus?.sourceSessionId)

        val followUpJson = """
            {
              "replyMarkdown": "Left knee tightness calls for a softer squat slot and -4 BPM cap.",
              "proposedRunFocus": {
                "wholeRunCapBpm": 140,
                "openingPaceChip": "Open Km 1–2 ~7:45/km",
                "durabilityGoalChip": "Goal: 20m continuous",
                "summaryLine": "Ease impact on your next run."
              },
              "proposedStrengthSwap": {
                "fromExerciseId": "barbell_back_squat",
                "toExerciseId": "goblet_squats",
                "reason": "Lower axial knee shear this week."
              },
              "bodyNote": {
                "note": "Left knee tight on Km 4",
                "suggestedRunCapDeltaBpm": -4
              }
            }
        """.trimIndent()
        val followUpTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = followUpJson,
            sourceSessionId = RUN_ID_NEW,
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(followUpTurn is ParsedCoachTurn.FollowUp)
        val envelope = (followUpTurn as ParsedCoachTurn.FollowUp).envelope
        assertEquals("goblet_squats", envelope.proposedStrengthSwap?.toExerciseId)
        assertEquals(StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT, envelope.proposedStrengthSwap?.templateId)
        assertEquals("Left knee tight on Km 4", envelope.bodyNote?.note)
        assertEquals(-4, envelope.bodyNote?.suggestedRunCapDeltaBpm)
        assertEquals(
            BASE_EPOCH_MILLIS + CoachingCueKeys.BODY_NOTE_TTL_MILLIS,
            envelope.bodyNote?.expiresAtEpochMillis,
        )

        val legacyMarkdown = "**What Went Well:** Smooth breathing throughout."
        val legacyTurn = StructuredCoachJsonCodec.parseModelReply(rawContent = legacyMarkdown)
        assertTrue(legacyTurn is ParsedCoachTurn.FollowUp)
        assertEquals(legacyMarkdown, (legacyTurn as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)
    }

    /**
     * Verifies [NextRunFocusEngine] generates `Auto cue` for `>= 15m` runs, ignores `< 15m` walks,
     * supersedes stale Coach cues when a newer run syncs, and reconciles `wholeRunCapBpm = min(...)`.
     */
    @Test
    fun nextRunFocusEngine_handlesThresholdSupersedingAndMinimumCapReconciliation() {
        val shortWalk = buildSampleRun(
            sessionId = "walk-10m",
            startEpochMillis = BASE_EPOCH_MILLIS - ONE_HOUR_MILLIS,
            durationSeconds = 600L,
            driftPercent = 1.0,
            walkBreaks = 1,
        )
        assertNull(
            NextRunFocusEngine.buildAutoCue(
                runs = listOf(shortWalk),
                zone2FloorBpm = 126,
                zone2CeilingBpm = 144,
                runningStage = RunningStage.BASE_BUILDER_60M,
                nowEpochMillis = BASE_EPOCH_MILLIS,
            ),
        )

        val olderRun = buildSampleRun(
            sessionId = RUN_ID_OLD,
            startEpochMillis = BASE_EPOCH_MILLIS - TWO_DAYS_MILLIS,
            durationSeconds = 1_800L,
            driftPercent = 4.0,
            walkBreaks = 0,
        )
        val newerRun = buildSampleRun(
            sessionId = RUN_ID_NEW,
            startEpochMillis = BASE_EPOCH_MILLIS - TWO_HOURS_MILLIS,
            durationSeconds = 2_100L,
            driftPercent = 8.8,
            walkBreaks = 2,
        )
        val autoCue = NextRunFocusEngine.buildAutoCue(
            runs = listOf(shortWalk, olderRun, newerRun),
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            runningStage = RunningStage.BASE_BUILDER_60M,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertNotNull(autoCue)
        assertEquals(RUN_ID_NEW, autoCue!!.sourceSessionId)
        assertEquals(140, autoCue.wholeRunCapBpm)

        val staleCoachCue = NextRunFocusCue(
            sourceSessionId = RUN_ID_OLD,
            sourceLabel = "Coach cue ✨",
            wholeRunCapBpm = 142,
            openingPaceChip = "Open Km 1–2 ~7:10/km",
            durabilityGoalChip = "Goal: 35m continuous",
            summaryLine = "Stale cue from older run.",
            createdAtEpochMillis = BASE_EPOCH_MILLIS - ONE_DAY_MILLIS,
            isCoachUpgraded = true,
        )
        val supersededBriefing = NextRunFocusEngine.resolvePreRunBriefing(
            autoCue = autoCue,
            coachCue = staleCoachCue,
            latestQualifyingRun = newerRun,
            fatigueWarning = null,
            bodyNote = null,
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertFalse(supersededBriefing.isCoachUpgraded)
        assertEquals(RUN_ID_NEW, supersededBriefing.sourceSessionId)
        assertEquals(140, supersededBriefing.wholeRunCapBpm)

        val freshCoachCue = staleCoachCue.copy(sourceSessionId = RUN_ID_NEW, wholeRunCapBpm = 141)
        val fatigue = LowerBodyFatigueWarning(
            triggerWorkoutTitle = "Heavy Squat Based",
            hoursSinceLift = 26,
            isPeakSorenessWindow = true,
            suggestedRecoveryCeilingBpm = 139,
            guidanceMessage = "Cap near 139 BPM.",
        )
        val bodyNote = CrossModalBodyNote(
            note = "Hamstring tight",
            suggestedRunCapDeltaBpm = -8,
            createdAtEpochMillis = BASE_EPOCH_MILLIS - ONE_HOUR_MILLIS,
            expiresAtEpochMillis = BASE_EPOCH_MILLIS + ONE_DAY_MILLIS,
        )
        val reconciled = NextRunFocusEngine.resolvePreRunBriefing(
            autoCue = autoCue,
            coachCue = freshCoachCue,
            latestQualifyingRun = newerRun,
            fatigueWarning = fatigue,
            bodyNote = bodyNote,
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(reconciled.isCoachUpgraded)
        assertEquals(136, reconciled.wholeRunCapBpm)
        assertEquals("Hamstring tight", reconciled.bodyNoteLabel)
    }

    /**
     * Verifies [StrengthContinuityEngine] RIR-gated progression (`+2.5 lb` only when `loggedRir >= 2`,
     * never when `loggedRir == null`), `11–20d` re-entry (`~-7.5%`, `🎯 RIR 3`), `21d+` ramp-back
     * (`~-12.5%`, `-1` set), cross-template `<= 7d` softening, inverted `assisted_pull_ups`
     * counterweight math, and timed-circuit interval math.
     */
    @Test
    fun strengthContinuityEngine_verifiesRirGatingLayoffTiersAssistedInversionAndCircuitIntervals() {
        val squatTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val squatSlot = squatTemplate.slots.first()

        val unratedRecord = StrengthContinuityEngine.PriorSessionRecord(
            sessionId = "s-unrated",
            sourceTemplateId = squatTemplate.templateId,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
            isTimedCircuit = false,
            exercises = listOf(
                StrengthContinuityEngine.PriorSessionExercise(
                    exerciseId = "barbell_back_squat",
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT,
                    sets = listOf(
                        StrengthContinuityEngine.PriorLoggedSet(SetType.TOP, 180.0, 5, false, loggedRir = null),
                    ),
                ),
            ),
        )
        val unratedPrescribed = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            squatTemplate,
            unratedRecord,
        ).first()
        assertEquals(180.0, unratedPrescribed.first { it.setType == SetType.TOP }.weightLbs, EPSILON)

        val easyRatedRecord = unratedRecord.copy(
            exercises = listOf(
                unratedRecord.exercises.first().copy(
                    sets = listOf(
                        StrengthContinuityEngine.PriorLoggedSet(SetType.TOP, 180.0, 5, false, loggedRir = 2),
                    ),
                ),
            ),
        )
        val progressedPrescribed = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            squatTemplate,
            easyRatedRecord,
        ).first()
        assertEquals(182.5, progressedPrescribed.first { it.setType == SetType.TOP }.weightLbs, EPSILON)

        val reEntrySummary = buildCompletedSquatSummary(
            sessionId = "s-14d",
            completedAtMillis = BASE_EPOCH_MILLIS - FOURTEEN_DAYS_MILLIS,
            squatWeight = 200.0,
            squatRir = 2,
            assistedWeight = 40.0,
        )
        val reEntryPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(reEntrySummary),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(LayoffTier.RE_ENTRY_11_20D, reEntryPlan.layoffTier)
        val reEntrySquatTop = reEntryPlan.exerciseDiffs[0].prescribedSets.first { it.setType == SetType.TOP }
        assertEquals(185.0, reEntrySquatTop.weightLbs, EPSILON)
        assertEquals(3, reEntrySquatTop.targetRir)
        val reEntryAssisted = reEntryPlan.exerciseDiffs[1].prescribedSets.first()
        assertEquals(45.0, reEntryAssisted.weightLbs, EPSILON)

        val rampBackSummary = buildCompletedSquatSummary(
            sessionId = "s-25d",
            completedAtMillis = BASE_EPOCH_MILLIS - TWENTY_FIVE_DAYS_MILLIS,
            squatWeight = 200.0,
            squatRir = 2,
            assistedWeight = 40.0,
        )
        val rampBackPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(rampBackSummary),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(LayoffTier.RAMP_BACK_21D_PLUS, rampBackPlan.layoffTier)
        assertEquals(squatSlot.targetSets - 1, rampBackPlan.exerciseDiffs[0].prescribedSets.size)
        assertEquals(175.0, rampBackPlan.exerciseDiffs[0].prescribedSets.first { it.setType == SetType.TOP }.weightLbs, EPSILON)
        assertEquals(50.0, rampBackPlan.exerciseDiffs[1].prescribedSets.first().weightLbs, EPSILON)

        val recentCrossTemplateSquat = CompletedStrengthWorkoutSummary(
            sessionId = "s-cross",
            sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT,
            title = "Home Full Body (Timed Circuit)",
            isTimedCircuit = true,
            startedAtEpochMillis = BASE_EPOCH_MILLIS - FOUR_DAYS_MILLIS - ONE_HOUR_MILLIS,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - FOUR_DAYS_MILLIS,
            durationSeconds = 1_800L,
            completedSetCount = 6,
            totalVolumeLbs = 0.0,
            notes = "",
            coachContext = StrengthCoachContext(
                sessionId = "s-cross",
                templateTitle = "Home Full Body (Timed Circuit)",
                durationSeconds = 1_800L,
                exercises = listOf(
                    StrengthExerciseCoachSummary(
                        exerciseName = "Goblet Squats",
                        movementPattern = MovementPattern.SQUAT.displayLabel,
                        sets = listOf(StrengthSetCoachSummary(1, "Working", 35.0, 45, null)),
                    ),
                ),
            ),
        )
        val softenedPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(rampBackSummary, recentCrossTemplateSquat),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(LayoffTier.RE_ENTRY_11_20D, softenedPlan.layoffTier)

        val circuitTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT }
        val expressCircuit = StrengthContinuityEngine.buildTailoredPlan(
            template = circuitTemplate,
            completedSessions = emptyList(),
            timeBudget = TimeBudget.EXPRESS_30M,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val spec = expressCircuit.circuitSpec
        assertNotNull(spec)
        assertEquals(3, spec!!.previousRounds)
        assertEquals(2, spec.prescribedRounds)
        assertEquals(45, spec.prescribedWorkSeconds)
        assertEquals(13, spec.estimatedTotalMinutes)
    }

    /**
     * Verifies [HybridReadinessAnalyzer] extends the lower-body soreness guardrail to `48h`
     * following a Heavy Squat/Deadlift session preceded by an `11d+` gap, while keeping normal
     * sessions bounded to `36h`.
     */
    @Test
    fun hybridReadinessAnalyzer_extendsLowerBodyGuardrailTo48hAfterLayoffLift() {
        val recentLift = buildCompletedSquatSummary(
            sessionId = "squat-recent",
            completedAtMillis = BASE_EPOCH_MILLIS - FORTY_HOURS_MILLIS,
            squatWeight = 185.0,
            squatRir = 2,
            assistedWeight = 40.0,
        )
        val priorLift15dBefore = buildCompletedSquatSummary(
            sessionId = "squat-prior",
            completedAtMillis = BASE_EPOCH_MILLIS - FORTY_HOURS_MILLIS - FIFTEEN_DAYS_MILLIS,
            squatWeight = 185.0,
            squatRir = 2,
            assistedWeight = 40.0,
        )

        val extendedAt40h = HybridReadinessAnalyzer.evaluate(
            runs = emptyList(),
            completedStrengthSessions = listOf(recentLift, priorLift15dBefore),
            settings = UserSettings(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertNotNull(extendedAt40h.fatigueWarning)
        assertTrue(extendedAt40h.fatigueWarning!!.isExtendedReEntryWindow)
        assertTrue(extendedAt40h.fatigueWarning!!.isPeakSorenessWindow)
        assertEquals(40, extendedAt40h.fatigueWarning!!.hoursSinceLift)
        assertEquals(139, extendedAt40h.fatigueWarning!!.suggestedRecoveryCeilingBpm)

        val expiredAt49h = HybridReadinessAnalyzer.evaluate(
            runs = emptyList(),
            completedStrengthSessions = listOf(recentLift, priorLift15dBefore),
            settings = UserSettings(),
            nowEpochMillis = BASE_EPOCH_MILLIS + NINE_HOURS_MILLIS,
        )
        assertNull(expiredAt49h.fatigueWarning)

        val normalPrior3dBefore = priorLift15dBefore.copy(
            completedAtEpochMillis = BASE_EPOCH_MILLIS - FORTY_HOURS_MILLIS - THREE_DAYS_MILLIS,
        )
        val normalAt40h = HybridReadinessAnalyzer.evaluate(
            runs = emptyList(),
            completedStrengthSessions = listOf(recentLift, normalPrior3dBefore),
            settings = UserSettings(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertNull(normalAt40h.fatigueWarning)
    }

    private fun hasSpanForText(
        annotated: androidx.compose.ui.text.AnnotatedString,
        substring: String,
        predicate: (androidx.compose.ui.text.SpanStyle) -> Boolean,
    ): Boolean {
        val start = annotated.text.indexOf(substring)
        if (start < 0) return false
        val end = start + substring.length
        return annotated.spanStyles.any { range ->
            range.start <= start && range.end >= end && predicate(range.item)
        }
    }

    private fun buildSampleRun(
        sessionId: String,
        startEpochMillis: Long,
        durationSeconds: Long,
        driftPercent: Double,
        walkBreaks: Int,
    ): AnalyzedRun = AnalyzedRun(
        sessionId = sessionId,
        displayTitle = "Sample Run",
        startTimeEpochMillis = startEpochMillis,
        durationSeconds = durationSeconds,
        distanceMeters = 3_500.0,
        avgPaceSecondsPerKm = 440,
        avgHeartRateBpm = 138,
        maxHeartRateBpm = 146,
        zoneBreakdown = ZoneBreakdown(120L, durationSeconds - 240L, 120L),
        efficiencyFactor = 0.96,
        cardiacDrift = CardiacDriftResult(
            firstHalfEf = 1.00,
            secondHalfEf = 0.92,
            firstHalfAvgBpm = 134,
            secondHalfAvgBpm = 142,
            firstHalfPaceSecondsPerKm = 430,
            secondHalfPaceSecondsPerKm = 450,
            driftPercent = driftPercent,
            isAerobicallyStable = driftPercent < 5.0,
        ),
        longestContinuousZone2Seconds = durationSeconds / 2L,
        runTag = RunTag.EASY_Z2,
        notes = "",
        splits = listOf(
            KilometerSplit(1, 1000.0, 430L, 430, 134, 140, 95, 166, 100),
            KilometerSplit(2, 1000.0, 440L, 440, 138, 144, 88, 162, 92),
        ),
        runWalkDurability = RunWalkDurability(
            runningSeconds = durationSeconds - (walkBreaks * 60L),
            walkingSeconds = walkBreaks * 60L,
            runningPercent = if (walkBreaks == 0) 100 else 82,
            walkingPercent = if (walkBreaks == 0) 0 else 18,
            continuousRunBeforeFirstWalkSeconds = if (walkBreaks == 0) durationSeconds else 900L,
            walkBreaksCount = walkBreaks,
        ),
    )

    private fun buildCompletedSquatSummary(
        sessionId: String,
        completedAtMillis: Long,
        squatWeight: Double,
        squatRir: Int?,
        assistedWeight: Double,
    ): CompletedStrengthWorkoutSummary = CompletedStrengthWorkoutSummary(
        sessionId = sessionId,
        sourceTemplateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
        title = "Heavy Squat Based",
        isTimedCircuit = false,
        startedAtEpochMillis = completedAtMillis - ONE_HOUR_MILLIS,
        completedAtEpochMillis = completedAtMillis,
        durationSeconds = 3_600L,
        completedSetCount = 7,
        totalVolumeLbs = squatWeight * 5.0,
        notes = "",
        coachContext = StrengthCoachContext(
            sessionId = sessionId,
            templateTitle = "Heavy Squat Based",
            durationSeconds = 3_600L,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT.displayLabel,
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Warm-up", 135.0, 5, null),
                        StrengthSetCoachSummary(2, "Top", squatWeight, 5, squatRir),
                        StrengthSetCoachSummary(3, "Working", 160.0, 5, squatRir),
                        StrengthSetCoachSummary(4, "Working", 160.0, 5, squatRir),
                    ),
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Assisted Pull-ups",
                    movementPattern = MovementPattern.VERTICAL_PULL.displayLabel,
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Working", assistedWeight, 8, 2),
                        StrengthSetCoachSummary(2, "Working", assistedWeight, 8, 2),
                    ),
                ),
            ),
        ),
    )

    private companion object {
        private const val RUN_ID_OLD = "run-old-1"
        private const val RUN_ID_NEW = "run-new-2"
        private const val EPSILON = 0.01
        private const val BASE_EPOCH_MILLIS = 1_795_800_000_000L
        private const val ONE_HOUR_MILLIS = 3_600_000L
        private const val TWO_HOURS_MILLIS = 2L * ONE_HOUR_MILLIS
        private const val NINE_HOURS_MILLIS = 9L * ONE_HOUR_MILLIS
        private const val FORTY_HOURS_MILLIS = 40L * ONE_HOUR_MILLIS
        private const val ONE_DAY_MILLIS = 86_400_000L
        private const val TWO_DAYS_MILLIS = 2L * ONE_DAY_MILLIS
        private const val THREE_DAYS_MILLIS = 3L * ONE_DAY_MILLIS
        private const val FOUR_DAYS_MILLIS = 4L * ONE_DAY_MILLIS
        private const val FOURTEEN_DAYS_MILLIS = 14L * ONE_DAY_MILLIS
        private const val FIFTEEN_DAYS_MILLIS = 15L * ONE_DAY_MILLIS
        private const val TWENTY_FIVE_DAYS_MILLIS = 25L * ONE_DAY_MILLIS
    }
}
