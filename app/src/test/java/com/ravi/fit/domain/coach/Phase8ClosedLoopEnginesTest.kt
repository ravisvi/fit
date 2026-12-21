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
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.TemplateExerciseSlot
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.TemplateStudioDraftReducer
import com.ravi.fit.domain.strength.TimeBudget
import com.ravi.fit.domain.strength.WorkoutTemplate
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
     * Verifies Issue #50 regressions in [StructuredCoachJsonCodec]:
     * - Root `JSONArray`-wrapped Strength & Run debriefs (`[{"headline": ...}]`) decode as [ParsedCoachTurn.Debrief].
     * - Root `JSONArray`-wrapped follow-ups, preamble + fenced JSON, and tailoring bundles unwrap cleanly.
     * - Alternate follow-up text keys (`reply`, `message`, `response`, `answer`, `text`, `summary`)
     *   decode without leaking `"null"` when `replyMarkdown` is `null`.
     * - Unexpected JSON objects/arrays format into clean prose/bullets without raw `{`, `}`, `[`, `]`, or `"key":`.
     * - Plain prose containing bracketed numbers (`[126, 144]`) stays untouched.
     */
    @Test
    fun structuredCoachJsonCodec_handlesArrayWrappersAlternateKeysAndReadableJsonFallbacks() {
        val arrayWrappedStrengthDebrief = """
            [
              {
                "headline": "Strong vertical pull progression offset by premature failure on incline press.",
                "whatWentWell": ["Assisted Pull-ups progressed cleanly with controlled eccentric tempo."],
                "diagnosis": ["Incline Dumbbell Press hit RIR 0 early on set 2."],
                "nextStrengthFocus": {
                  "headline": "Hold incline press weight and target RIR 1–2",
                  "loadAdjustmentHint": "Keep 50 lb DBs on incline; micro-load pull-ups by -5 lb assistance."
                }
              }
            ]
        """.trimIndent()
        val debriefTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = arrayWrappedStrengthDebrief,
            sourceSessionId = "strength-session-50",
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(debriefTurn is ParsedCoachTurn.Debrief)
        val strengthDebrief = (debriefTurn as ParsedCoachTurn.Debrief).debrief
        assertEquals(
            "Strong vertical pull progression offset by premature failure on incline press.",
            strengthDebrief.headline,
        )
        assertEquals(1, strengthDebrief.whatWentWell.size)
        assertEquals(1, strengthDebrief.diagnosis.size)
        assertEquals(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH, strengthDebrief.nextStrengthFocus?.templateId)
        assertEquals("Hold incline press weight and target RIR 1–2", strengthDebrief.nextStrengthFocus?.headline)

        val preambleFencedArrayFollowUp = """
            Sure, here is my quick read:
            ```json
            [
              {
                "replyMarkdown": null,
                "reply": "Doing great — keep tomorrow's Zone 2 run easy under 138 BPM.",
                "proposedRunFocus": {
                  "wholeRunCapBpm": 138,
                  "openingPaceChip": "Open Km 1–2 ~7:50/km",
                  "durabilityGoalChip": "Goal: 20m continuous",
                  "summaryLine": "Protect upper-back recovery."
                }
              }
            ]
            ```
            Let me know if you want to adjust!
        """.trimIndent()
        val followUpTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = preambleFencedArrayFollowUp,
            sourceSessionId = RUN_ID_NEW,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertTrue(followUpTurn is ParsedCoachTurn.FollowUp)
        val followUpEnvelope = (followUpTurn as ParsedCoachTurn.FollowUp).envelope
        assertEquals("Doing great — keep tomorrow's Zone 2 run easy under 138 BPM.", followUpEnvelope.replyMarkdown)
        assertEquals(138, followUpEnvelope.proposedRunFocus?.wholeRunCapBpm)

        listOf("message", "response", "answer", "text", "summary").forEach { altKey ->
            val altReply = """{"$altKey": "Answer via $altKey key."}"""
            val parsedAlt = StructuredCoachJsonCodec.parseModelReply(rawContent = altReply)
            assertTrue(parsedAlt is ParsedCoachTurn.FollowUp)
            assertEquals("Answer via $altKey key.", (parsedAlt as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)
        }

        val unexpectedObjectTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = """{"coachingAdvice":"Keep shoulders relaxed.","tips":["Hold 136 BPM","Stay tall"]}""",
        )
        assertTrue(unexpectedObjectTurn is ParsedCoachTurn.FollowUp)
        val unexpectedText = (unexpectedObjectTurn as ParsedCoachTurn.FollowUp).envelope.replyMarkdown
        assertTrue(unexpectedText.contains("Keep shoulders relaxed."))
        assertTrue(unexpectedText.contains("- Hold 136 BPM"))
        assertFalse(unexpectedText.contains("{"))
        assertFalse(unexpectedText.contains("["))
        assertFalse(unexpectedText.contains("\"coachingAdvice\":"))

        val rootStringArrayTurn = StructuredCoachJsonCodec.parseModelReply(
            rawContent = """["Ease into Km 1", "Keep cadence smooth"]""",
        )
        assertTrue(rootStringArrayTurn is ParsedCoachTurn.FollowUp)
        val arrayText = (rootStringArrayTurn as ParsedCoachTurn.FollowUp).envelope.replyMarkdown
        assertEquals("- Ease into Km 1\n- Keep cadence smooth", arrayText)

        val proseWithInlineBrackets = "Keep your Zone 2 heart rate in [126, 144] BPM for 30 minutes."
        val proseTurn = StructuredCoachJsonCodec.parseModelReply(rawContent = proseWithInlineBrackets)
        assertTrue(proseTurn is ParsedCoachTurn.FollowUp)
        assertEquals(proseWithInlineBrackets, (proseTurn as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val homeCircuit = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT }
        val baselineVariants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = homeCircuit,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val arrayWrappedTailor = """
            [
              {
                "rationale": "Slightly easier round pacing after recent run.",
                "variants": {
                  "normal": {
                    "circuit": { "rounds": 3, "workSeconds": 40 }
                  }
                }
              }
            ]
        """.trimIndent()
        val parsedTailor = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = arrayWrappedTailor,
            baselineVariants = baselineVariants,
            templateId = homeCircuit.templateId,
            lastSessionId = "none",
            dateKey = "2026-12-04",
        )
        assertNotNull(parsedTailor)
        assertEquals("Slightly easier round pacing after recent run.", parsedTailor?.rationale)
        assertEquals(40, parsedTailor?.variants?.get("normal")?.circuitSpec?.prescribedWorkSeconds)
    }

    /**
     * Verifies [StructuredCoachJsonCodec.parseModelReply] never lets Android's lenient
     * `org.json.JSONTokener` truncate leading-bracket prose (`[1] ...`, `[Summary] ...`,
     * `[126, 144] BPM ...`), keeps standalone numeric/bare-tag brackets as plain text, still
     * formats quoted string arrays as bullets, and falls through to embedded JSON after leading
     * bracket tags (`[Coach] ...`, `[Zone 2 Tip] ...`).
     */
    @Test
    fun structuredCoachJsonCodec_preservesLeadingBracketProseAndExtractsEmbeddedJsonAfterBracketTags() {
        val numberedProse = "[1] Open Km 1 at 8:00/km and keep HR below 140 BPM.\n[2] Walk 60s if HR hits 144."
        val numberedParsed = StructuredCoachJsonCodec.parseModelReply(numberedProse, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(numberedParsed is ParsedCoachTurn.FollowUp)
        assertEquals(numberedProse, (numberedParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val summaryProse = "[Summary] Strong Zone 2 control across all 5 kilometers!"
        val summaryParsed = StructuredCoachJsonCodec.parseModelReply(summaryProse, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(summaryParsed is ParsedCoachTurn.FollowUp)
        assertEquals(summaryProse, (summaryParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val standaloneTag = "[Summary]"
        val standaloneTagParsed = StructuredCoachJsonCodec.parseModelReply(standaloneTag, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(standaloneTagParsed is ParsedCoachTurn.FollowUp)
        assertEquals(standaloneTag, (standaloneTagParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val rangeProse = "[126, 144] BPM is your target Zone 2 ceiling."
        val rangeParsed = StructuredCoachJsonCodec.parseModelReply(rangeProse, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(rangeParsed is ParsedCoachTurn.FollowUp)
        assertEquals(rangeProse, (rangeParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val standaloneRange = "[126, 144]"
        val standaloneRangeParsed = StructuredCoachJsonCodec.parseModelReply(standaloneRange, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(standaloneRangeParsed is ParsedCoachTurn.FollowUp)
        assertEquals(standaloneRange, (standaloneRangeParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val quotedArray = """["Ease into Km 1", "Keep cadence smooth"]"""
        val quotedParsed = StructuredCoachJsonCodec.parseModelReply(quotedArray, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(quotedParsed is ParsedCoachTurn.FollowUp)
        assertEquals(
            "- Ease into Km 1\n- Keep cadence smooth",
            (quotedParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown,
        )

        val tagBeforeMultilineJson = "[Coach] Here is the JSON:\n{\"replyMarkdown\": \"Clean answer\"}"
        val multilineParsed = StructuredCoachJsonCodec.parseModelReply(tagBeforeMultilineJson, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(multilineParsed is ParsedCoachTurn.FollowUp)
        assertEquals("Clean answer", (multilineParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)

        val tagBeforeInlineJson = "[Zone 2 Tip] {\"replyMarkdown\": \"Hold 138 BPM.\"}"
        val inlineParsed = StructuredCoachJsonCodec.parseModelReply(tagBeforeInlineJson, "run-1", nowEpochMillis = BASE_EPOCH_MILLIS)
        assertTrue(inlineParsed is ParsedCoachTurn.FollowUp)
        assertEquals("Hold 138 BPM.", (inlineParsed as ParsedCoachTurn.FollowUp).envelope.replyMarkdown)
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

    /**
     * Verifies `BUG-01`: an accepted [ProposedStrengthSwap] (`barbell_back_squat -> goblet_squats`)
     * substitutes the matching slot in both [StrengthContinuityEngine.evaluateTemplateStatus] and
     * [StrengthContinuityEngine.buildTailoredPlan], populating `swappedFromExerciseName` and rationale.
     */
    @Test
    fun strengthContinuityEngine_appliesAcceptedProposedStrengthSwapToSlotAndStatus() {
        val squatTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val acceptedSwap = ProposedStrengthSwap(
            templateId = StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT,
            fromExerciseId = "barbell_back_squat",
            toExerciseId = "goblet_squats",
            reason = "Lower axial knee shear this week.",
            createdAtEpochMillis = BASE_EPOCH_MILLIS,
        )

        val status = StrengthContinuityEngine.evaluateTemplateStatus(
            template = squatTemplate,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
            acceptedSwap = acceptedSwap,
        )
        val tailored = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
            acceptedSwap = acceptedSwap,
        )

        val statusFirstDiff = status.defaultSafePlan.exerciseDiffs.first()
        val tailoredFirstDiff = tailored.exerciseDiffs.first()
        assertEquals("goblet_squats", statusFirstDiff.exerciseId)
        assertEquals("Goblet Squats", statusFirstDiff.exerciseName)
        assertEquals("Barbell Back Squat", statusFirstDiff.swappedFromExerciseName)
        assertEquals("goblet_squats", tailoredFirstDiff.exerciseId)
        assertEquals("Barbell Back Squat", tailoredFirstDiff.swappedFromExerciseName)
        assertTrue(tailored.rationale.contains("Barbell Back Squat → Goblet Squats"))
    }

    /**
     * Verifies `BUG-03`: tailoring `home_full_body_circuit` to `EXPRESS_30M` sets `45s × 2` on
     * main circuit stations while preserving `20s` Core Finisher durations (never overwritten to `45s`),
     * and keeps `20s × 2` on Core Finishers under `TimeBudget.FULL`.
     */
    @Test
    fun strengthContinuityEngine_expressCircuitPreservesCoreFinisher20sAndReducesMainStations() {
        val circuitTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT }

        val fullPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = circuitTemplate,
            completedSessions = emptyList(),
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val expressPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = circuitTemplate,
            completedSessions = emptyList(),
            timeBudget = TimeBudget.EXPRESS_30M,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )

        val mainStations = expressPlan.exerciseDiffs.take(MAIN_CIRCUIT_STATION_COUNT)
        val coreFinishersExpress = expressPlan.exerciseDiffs.drop(MAIN_CIRCUIT_STATION_COUNT)
        val coreFinishersFull = fullPlan.exerciseDiffs.drop(MAIN_CIRCUIT_STATION_COUNT)

        assertTrue(mainStations.all { diff ->
            diff.prescribedSets.size == 2 && diff.prescribedSets.all { set -> set.repsOrSeconds == 45 }
        })
        assertTrue(coreFinishersExpress.all { diff ->
            diff.prescribedSets.all { set -> set.repsOrSeconds == 20 }
        })
        assertTrue(coreFinishersFull.all { diff ->
            diff.prescribedSets.size == 2 && diff.prescribedSets.all { set -> set.repsOrSeconds == 20 }
        })
    }

    /**
     * Verifies `BUG-06` and `P0-1`: [NextRunFocusEngine.resolvePreRunBriefing] retains a newer
     * Strength-Coach-authored [NextRunFocusCue] even when `sourceSessionId != latestQualifyingRun.sessionId`,
     * and `capReasonLine` leads with `"Heavy Squat Based 25h ago · Coach ≤ 138 BPM"` on peak soreness.
     */
    @Test
    fun nextRunFocusEngine_keepsNewerStrengthAuthoredRunCueAndPrioritizesSquatPeakReason() {
        val latestRun = buildSampleRun(
            sessionId = RUN_ID_NEW,
            startEpochMillis = BASE_EPOCH_MILLIS - TWO_HOURS_MILLIS,
            durationSeconds = 1_800L,
            driftPercent = 3.2,
            walkBreaks = 0,
        )
        val autoCue = NextRunFocusEngine.buildAutoCue(
            runs = listOf(latestRun),
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            runningStage = RunningStage.BASE_BUILDER_60M,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val strengthAuthoredCue = NextRunFocusCue(
            sourceSessionId = "strength-squat-session-9",
            sourceLabel = "Coach cue ✨",
            wholeRunCapBpm = 138,
            openingPaceChip = "Open Km 1–2 ~7:55/km",
            durabilityGoalChip = "Goal: 24m continuous",
            summaryLine = "Protect quads after Heavy Squat session.",
            createdAtEpochMillis = BASE_EPOCH_MILLIS - ONE_HOUR_MILLIS,
            isCoachUpgraded = true,
        )
        val peakSquatFatigue = LowerBodyFatigueWarning(
            triggerWorkoutTitle = "Heavy Squat Based",
            hoursSinceLift = 25,
            isPeakSorenessWindow = true,
            suggestedRecoveryCeilingBpm = 139,
            guidanceMessage = "Cap easy run near 139 BPM.",
        )

        val briefing = NextRunFocusEngine.resolvePreRunBriefing(
            autoCue = autoCue,
            coachCue = strengthAuthoredCue,
            latestQualifyingRun = latestRun,
            fatigueWarning = peakSquatFatigue,
            bodyNote = null,
            zone2FloorBpm = 126,
            zone2CeilingBpm = 144,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )

        assertTrue(briefing.isCoachUpgraded)
        assertEquals("Coach cue ✨", briefing.sourceBadge)
        assertEquals(138, briefing.wholeRunCapBpm)
        assertTrue(briefing.isPeakSoreness)
        assertEquals("Heavy Squat Based 25h ago · Coach ≤ 138 BPM", briefing.capReasonLine)
    }

    /**
     * Verifies `BUG-07` and `BUG-12`: accessory `SetType.WORKING` slots (`Romanian Deadlift`) earn
     * `+2.5 lb` at `loggedRir >= 2`, `allowProgression = false` (`"Use last loads"`) holds exact
     * prior weights, and `0 lb` `assisted_pull_ups` receives `+5.0 lb` / `+10.0 lb` counterweight
     * assistance on `11–20d` and `21d+` layoffs with `"Bodyweight / Set assist × 8"` formatting.
     */
    @Test
    fun strengthContinuityEngine_progressesWorkingAccessoriesHoldsRawLoadsAndDeloadsZeroAssist() {
        val benchTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH }
        val priorBenchRecord = StrengthContinuityEngine.PriorSessionRecord(
            sessionId = "s-bench-prior",
            sourceTemplateId = benchTemplate.templateId,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
            isTimedCircuit = false,
            exercises = listOf(
                StrengthContinuityEngine.PriorSessionExercise(
                    exerciseId = "barbell_bench_press",
                    exerciseName = "Barbell Bench Press",
                    movementPattern = MovementPattern.HORIZONTAL_PUSH,
                    sets = listOf(
                        StrengthContinuityEngine.PriorLoggedSet(SetType.TOP, 160.0, 5, false, loggedRir = 2),
                    ),
                ),
                StrengthContinuityEngine.PriorSessionExercise(
                    exerciseId = "romanian_deadlift",
                    exerciseName = "Romanian Deadlift (RDL)",
                    movementPattern = MovementPattern.HINGE,
                    sets = listOf(
                        StrengthContinuityEngine.PriorLoggedSet(SetType.WORKING, 135.0, 8, false, loggedRir = 2),
                    ),
                ),
            ),
        )

        val progressed = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            template = benchTemplate,
            priorSameTemplateRecord = priorBenchRecord,
            allowProgression = true,
        )
        val rawHeld = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            template = benchTemplate,
            priorSameTemplateRecord = priorBenchRecord,
            allowProgression = false,
        )

        assertEquals(137.5, progressed[1].first().weightLbs, EPSILON)
        assertEquals(160.0, rawHeld[0].first { it.setType == SetType.TOP }.weightLbs, EPSILON)
        assertEquals(135.0, rawHeld[1].first().weightLbs, EPSILON)

        val squatTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val zeroAssistNormal = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals("Bodyweight / Set assist × 8", zeroAssistNormal.exerciseDiffs[1].summaryBeforeAfter)
        assertEquals("Baseline routine loads ready.", zeroAssistNormal.rationale)
        val priorAssistNormal = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(
                buildCompletedSquatSummary(
                    sessionId = "s-zero-2d",
                    completedAtMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
                    squatWeight = 185.0,
                    squatRir = 2,
                    assistedWeight = 0.0,
                ),
            ),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals("Matched to your last session.", priorAssistNormal.rationale)
        val reducedToBodyweight = StrengthContinuityEngine.formatExerciseDiffSummary(
            previousTopWeightLbs = 5.0,
            prescribedSets = zeroAssistNormal.exerciseDiffs[1].prescribedSets,
            isAssistedMovement = true,
        )
        assertEquals("5 → Bodyweight × 8", reducedToBodyweight)

        val zeroAssist14d = buildCompletedSquatSummary(
            sessionId = "s-zero-14d",
            completedAtMillis = BASE_EPOCH_MILLIS - FOURTEEN_DAYS_MILLIS,
            squatWeight = 185.0,
            squatRir = 2,
            assistedWeight = 0.0,
        )
        val reEntryZeroAssist = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(zeroAssist14d),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(5.0, reEntryZeroAssist.exerciseDiffs[1].prescribedSets.first().weightLbs, EPSILON)

        val zeroAssist25d = zeroAssist14d.copy(
            sessionId = "s-zero-25d",
            completedAtEpochMillis = BASE_EPOCH_MILLIS - TWENTY_FIVE_DAYS_MILLIS,
        )
        val rampBackZeroAssist = StrengthContinuityEngine.buildTailoredPlan(
            template = squatTemplate,
            completedSessions = listOf(zeroAssist25d),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(10.0, rampBackZeroAssist.exerciseDiffs[1].prescribedSets.first().weightLbs, EPSILON)
    }

    /**
     * Verifies `B3`: [StructuredCoachJsonCodec.parseTailoredVariantsBundle] computes circuit
     * duration dynamically from actual main/finisher stations and propagates updated rounds and
     * work seconds into main-station `exerciseDiffs` while preserving 20s finisher stations.
     */
    @Test
    fun structuredCoachJsonCodec_propagatesCircuitRefinementsAndComputesDynamicDuration() {
        val customThreeStationCircuit = WorkoutTemplate(
            templateId = "custom_3_station",
            title = "Custom 3-Station Circuit",
            focusBadge = "40s / 20s / 60s × 3",
            isTimedCircuit = true,
            workSeconds = 40,
            transitionSeconds = 20,
            restSeconds = 60,
            roundsCount = 3,
            slots = listOf(
                TemplateExerciseSlot("goblet_squats", "Goblet Squats", MovementPattern.SQUAT, 3, 40, 35.0, isTimed = true),
                TemplateExerciseSlot("dumbbell_floor_press", "Dumbbell Floor Press", MovementPattern.HORIZONTAL_PUSH, 3, 40, 30.0, isTimed = true),
                TemplateExerciseSlot("kickstand_rdls", "Kickstand RDLs", MovementPattern.HINGE, 3, 40, 35.0, isTimed = true),
            ),
        )
        val customVariants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = customThreeStationCircuit,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val customReply = """
            {
              "rationale": "Extend to 4 rounds at 30s.",
              "variants": {
                "normal": {
                  "circuit": { "rounds": 4, "workSeconds": 30 }
                }
              }
            }
        """.trimIndent()
        val parsedCustom = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = customReply,
            baselineVariants = customVariants,
            templateId = customThreeStationCircuit.templateId,
            lastSessionId = "none",
            dateKey = "2026-11-27",
        )!!
        val normalCustom = parsedCustom.variants["normal"]!!
        assertEquals(4, normalCustom.circuitSpec?.prescribedRounds)
        assertEquals(30, normalCustom.circuitSpec?.prescribedWorkSeconds)
        // 4 rounds * (3 stations * (30s + 20s)) + 3 * 60s rest = 600 + 180 = 780s = 13 min
        assertEquals(13, normalCustom.circuitSpec?.estimatedTotalMinutes)
        assertTrue(normalCustom.exerciseDiffs.all { diff ->
            diff.prescribedSets.size == 4 && diff.prescribedSets.all { it.repsOrSeconds == 30 }
        })

        val homeCircuit = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HOME_CIRCUIT }
        val homeVariants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = homeCircuit,
            completedSessions = emptyList(),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val homeReply = """
            {
              "rationale": "Push 4 rounds at 50s on main stations.",
              "variants": {
                "fresh": {
                  "circuit": { "rounds": 4, "workSeconds": 50 }
                }
              }
            }
        """.trimIndent()
        val parsedHome = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = homeReply,
            baselineVariants = homeVariants,
            templateId = homeCircuit.templateId,
            lastSessionId = "none",
            dateKey = "2026-11-27",
        )!!
        val freshHome = parsedHome.variants["fresh"]!!
        val mainDiffs = freshHome.exerciseDiffs.take(MAIN_CIRCUIT_STATION_COUNT)
        val finisherDiffs = freshHome.exerciseDiffs.drop(MAIN_CIRCUIT_STATION_COUNT)
        assertTrue(mainDiffs.all { diff ->
            diff.prescribedSets.size == 4 && diff.prescribedSets.all { it.repsOrSeconds == 50 }
        })
        assertTrue(finisherDiffs.all { diff ->
            diff.prescribedSets.size == 2 && diff.prescribedSets.all { it.repsOrSeconds == 20 }
        })
    }

    /**
     * Verifies `B5`: assisted counterweight exercises pick the lightest counterweight (`minByOrNull`)
     * as the hardest top set, compute easier warm-ups (`+15 lb`) in both [StrengthContinuityEngine]
     * and [StructuredCoachJsonCodec], and preserve raw logged warm-ups when `allowProgression = false`.
     */
    @Test
    fun strengthContinuityEngine_andCodec_invertAssistedWarmupAndTopSetAndPreserveRawWarmup() {
        val assistedTemplate = WorkoutTemplate(
            templateId = "assisted_pull_template",
            title = "Assisted Pull Focus",
            focusBadge = "Vertical Pull",
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 120,
            roundsCount = 1,
            slots = listOf(
                TemplateExerciseSlot(
                    exerciseId = "assisted_pull_ups",
                    exerciseName = "Assisted Pull-ups",
                    movementPattern = MovementPattern.VERTICAL_PULL,
                    targetSets = 3,
                    targetRepsOrSeconds = 8,
                    defaultWeightLbs = 50.0,
                    includeWarmupSet = true,
                    includeTopSet = false,
                ),
            ),
        )
        val priorSummary = CompletedStrengthWorkoutSummary(
            sessionId = "s-assisted-1",
            sourceTemplateId = assistedTemplate.templateId,
            title = assistedTemplate.title,
            isTimedCircuit = false,
            startedAtEpochMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS - ONE_HOUR_MILLIS,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
            durationSeconds = 1_800L,
            completedSetCount = 3,
            totalVolumeLbs = 0.0,
            notes = "",
            coachContext = StrengthCoachContext(
                sessionId = "s-assisted-1",
                templateTitle = assistedTemplate.title,
                durationSeconds = 1_800L,
                exercises = listOf(
                    StrengthExerciseCoachSummary(
                        exerciseId = "assisted_pull_ups",
                        exerciseName = "Assisted Pull-ups",
                        movementPattern = MovementPattern.VERTICAL_PULL.displayLabel,
                        sets = listOf(
                            StrengthSetCoachSummary(1, "Working", 60.0, 8, 3),
                            StrengthSetCoachSummary(2, "Working", 35.0, 8, 1),
                        ),
                    ),
                ),
            ),
        )
        val tailored = StrengthContinuityEngine.buildTailoredPlan(
            template = assistedTemplate,
            completedSessions = listOf(priorSummary),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val assistedDiff = tailored.exerciseDiffs.first()
        assertEquals(35.0, assistedDiff.previousTopWeightLbs ?: 0.0, EPSILON)
        val warmupSet = assistedDiff.prescribedSets.first { it.setType == SetType.WARMUP }
        val workingSet = assistedDiff.prescribedSets.first { it.setType == SetType.WORKING }
        assertEquals(35.0, workingSet.weightLbs, EPSILON)
        assertEquals(50.0, warmupSet.weightLbs, EPSILON)

        val variants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = assistedTemplate,
            completedSessions = listOf(priorSummary),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val codecReply = """
            {
              "rationale": "Reduce assistance to 30 lb.",
              "variants": {
                "normal": {
                  "exercises": [{ "exerciseId": "assisted_pull_ups", "topWeightLbs": 30.0, "targetRir": 2 }]
                }
              }
            }
        """.trimIndent()
        val parsed = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = codecReply,
            baselineVariants = variants,
            templateId = assistedTemplate.templateId,
            lastSessionId = "s-assisted-1",
            dateKey = "2026-11-27",
        )!!
        val refinedSets = parsed.variants["normal"]!!.exerciseDiffs.first().prescribedSets
        assertEquals(45.0, refinedSets.first { it.setType == SetType.WARMUP }.weightLbs, EPSILON)
        assertEquals(30.0, refinedSets.first { it.setType == SetType.WORKING }.weightLbs, EPSILON)

        val squatTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val rawRecord = StrengthContinuityEngine.PriorSessionRecord(
            sessionId = "s-raw-warmup",
            sourceTemplateId = squatTemplate.templateId,
            completedAtEpochMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
            isTimedCircuit = false,
            exercises = listOf(
                StrengthContinuityEngine.PriorSessionExercise(
                    exerciseId = "barbell_back_squat",
                    exerciseName = "Barbell Back Squat",
                    movementPattern = MovementPattern.SQUAT,
                    sets = listOf(
                        StrengthContinuityEngine.PriorLoggedSet(SetType.WARMUP, 115.0, 5, false, null),
                        StrengthContinuityEngine.PriorLoggedSet(SetType.TOP, 180.0, 5, false, 2),
                    ),
                ),
            ),
        )
        val rawPrescribed = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            template = squatTemplate,
            priorSameTemplateRecord = rawRecord,
            allowProgression = false,
        ).first()
        assertEquals(115.0, rawPrescribed.first { it.setType == SetType.WARMUP }.weightLbs, EPSILON)
        assertEquals(180.0, rawPrescribed.first { it.setType == SetType.TOP }.weightLbs, EPSILON)

        // Verify assisted backoff sets shift additively (preserving counterweight offset) instead of ratio scaling.
        val assistedWithTopTemplate = assistedTemplate.copy(
            slots = listOf(
                assistedTemplate.slots.first().copy(
                    targetSets = 3,
                    includeWarmupSet = true,
                    includeTopSet = true,
                ),
            ),
        )
        val topAssistedVariants = StrengthContinuityEngine.buildAllTailoredVariants(
            template = assistedWithTopTemplate,
            completedSessions = listOf(priorSummary),
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        val backoffBefore = topAssistedVariants["normal"]!!.exerciseDiffs.first().prescribedSets
            .first { it.setType == SetType.WORKING }.weightLbs
        val topBefore = topAssistedVariants["normal"]!!.exerciseDiffs.first().prescribedSets
            .first { it.setType == SetType.TOP }.weightLbs
        val parsedTopShift = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = codecReply,
            baselineVariants = topAssistedVariants,
            templateId = assistedWithTopTemplate.templateId,
            lastSessionId = "s-assisted-1",
            dateKey = "2026-11-27",
        )!!
        val shiftedSets = parsedTopShift.variants["normal"]!!.exerciseDiffs.first().prescribedSets
        val expectedBackoff = StrengthContinuityEngine.roundToTwoPointFive(
            (backoffBefore + (30.0 - topBefore)).coerceAtLeast(0.0),
        )
        assertEquals(expectedBackoff, shiftedSets.first { it.setType == SetType.WORKING }.weightLbs, EPSILON)
    }

    /**
     * Verifies Issue `#9`: [StrengthContinuityEngine.evaluateTemplateStatus] preserves BOTH
     * `lastWorkoutRecapLine` (from the last similar session) AND `coachFocusHeadline` (from
     * [NextStrengthFocusCue]) so Today and Strength tabs display recap + Coach focus together.
     */
    @Test
    fun evaluateTemplateStatus_preservesLastSessionRecapAlongsideCoachFocusHeadline() {
        val squatTemplate = StrengthSeedCatalog.defaultTemplates()
            .first { it.templateId == StrengthSeedCatalog.TEMPLATE_HEAVY_SQUAT }
        val prior = buildCompletedSquatSummary(
            sessionId = "s-recap-1",
            completedAtMillis = BASE_EPOCH_MILLIS - THREE_DAYS_MILLIS,
            squatWeight = 185.0,
            squatRir = 2,
            assistedWeight = 40.0,
        )
        val coachCue = NextStrengthFocusCue(
            templateId = squatTemplate.templateId,
            sourceSessionId = prior.sessionId,
            headline = "Pause 1s in the hole and drive knees out",
            loadAdjustmentHint = "Progress to 187.5 lb × 5 @ RIR 2",
            createdAtEpochMillis = BASE_EPOCH_MILLIS - TWO_DAYS_MILLIS,
        )
        val status = StrengthContinuityEngine.evaluateTemplateStatus(
            template = squatTemplate,
            completedSessions = listOf(prior),
            nowEpochMillis = BASE_EPOCH_MILLIS,
            nextStrengthFocus = coachCue,
        )
        assertEquals("Last (3d ago): Barbell Back Squat 185 lb × 5 @ RIR 2", status.lastWorkoutRecapLine)
        assertEquals("Pause 1s in the hole and drive knees out", status.coachFocusHeadline)
        assertEquals("Progress to 187.5 lb × 5 @ RIR 2", status.lastSummaryLine)
    }

    /**
     * Verifies `B10`: custom circuits compute duration from actual main/finisher slots (not
     * hardcoded `- 4`) and 2-round circuits under `EXPRESS_30M` align station set count with
     * `circuitSpec.prescribedRounds` (`2`).
     */
    @Test
    fun strengthContinuityEngine_handlesCustomCircuitStationCountsAndTwoRoundExpressAlignment() {
        val twoRoundCircuit = WorkoutTemplate(
            templateId = "custom_2_round",
            title = "Express 2-Round Circuit",
            focusBadge = "40s / 20s / 60s × 2",
            isTimedCircuit = true,
            workSeconds = 40,
            transitionSeconds = 20,
            restSeconds = 60,
            roundsCount = 2,
            slots = listOf(
                TemplateExerciseSlot("goblet_squats", "Goblet Squats", MovementPattern.SQUAT, 2, 40, 35.0, isTimed = true),
                TemplateExerciseSlot("dumbbell_floor_press", "Dumbbell Floor Press", MovementPattern.HORIZONTAL_PUSH, 2, 40, 30.0, isTimed = true),
                TemplateExerciseSlot("kickstand_rdls", "Kickstand RDLs", MovementPattern.HINGE, 2, 40, 35.0, isTimed = true),
            ),
        )
        val fullPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = twoRoundCircuit,
            completedSessions = emptyList(),
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        // 2 rounds * 3 stations * (40 + 20) + 1 * 60 = 360 + 60 = 420s = 7 min
        assertEquals(7, fullPlan.circuitSpec?.estimatedTotalMinutes)

        val expressPlan = StrengthContinuityEngine.buildTailoredPlan(
            template = twoRoundCircuit,
            completedSessions = emptyList(),
            timeBudget = TimeBudget.EXPRESS_30M,
            nowEpochMillis = BASE_EPOCH_MILLIS,
        )
        assertEquals(2, expressPlan.circuitSpec?.prescribedRounds)
        assertTrue(expressPlan.exerciseDiffs.all { it.prescribedSets.size == 2 })
    }

    /**
     * Verifies `B12b`: [StrengthContinuityEngine.fromCompletedSummaries] preserves `exerciseId`,
     * honors explicit `isTimedSet` over name heuristics, and returns `null` for blank/unknown
     * `movementPattern` labels instead of defaulting to `HORIZONTAL_PUSH`.
     */
    @Test
    fun strengthContinuityEngine_fromCompletedSummaries_preservesExerciseIdTimedFlagAndUnknownPattern() {
        val summary = CompletedStrengthWorkoutSummary(
            sessionId = "s-b12b",
            sourceTemplateId = "custom",
            title = "Custom Lift",
            isTimedCircuit = true,
            startedAtEpochMillis = BASE_EPOCH_MILLIS - ONE_HOUR_MILLIS,
            completedAtEpochMillis = BASE_EPOCH_MILLIS,
            durationSeconds = 1_200L,
            completedSetCount = 1,
            totalVolumeLbs = 400.0,
            notes = "",
            coachContext = StrengthCoachContext(
                sessionId = "s-b12b",
                templateTitle = "Custom Lift",
                durationSeconds = 1_200L,
                isTimedCircuit = true,
                exercises = listOf(
                    StrengthExerciseCoachSummary(
                        exerciseId = "barbell_back_squat",
                        exerciseName = "Hold Squat",
                        movementPattern = "   ",
                        sets = listOf(
                            StrengthSetCoachSummary(
                                setNumber = 1,
                                setTypeLabel = "Working",
                                weightLbs = 100.0,
                                repsOrSeconds = 5,
                                isTimedSet = false,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val record = StrengthContinuityEngine.fromCompletedSummaries(listOf(summary)).single()
        val exercise = record.exercises.single()
        assertEquals("barbell_back_squat", exercise.exerciseId)
        assertNull(exercise.movementPattern)
        assertFalse(exercise.sets.single().isTimedSet)
    }

    /**
     * Verifies `B23`: [TemplateStudioDraftReducer.toggleTimedCircuit] (`false`) remaps circuit-only
     * timed slots back to reps (`isTimed = false, targetRepsOrSeconds = 8`) while keeping naturally
     * timed holds and carries timed.
     */
    @Test
    fun templateStudioDraftReducer_togglingOffCircuitRemapsNonIsometricSlotsToReps() {
        val draft = TemplateStudioDraft(
            title = "Hybrid Circuit",
            isTimedCircuit = true,
            workSeconds = 45,
            transitionSeconds = 30,
            restSeconds = 90,
            roundsCount = 3,
            slots = listOf(
                TemplateExerciseSlot("goblet_squats", "Goblet Squats", MovementPattern.SQUAT, 3, 45, 35.0, isTimed = true),
                TemplateExerciseSlot("hollow_body_hold", "Hollow Body Hold", MovementPattern.CORE, 3, 30, 0.0, isTimed = true),
                TemplateExerciseSlot("plank_reach_outs", "Plank Reach Outs", MovementPattern.CORE, 2, 20, 0.0, isTimed = true),
                TemplateExerciseSlot("farmers_carries", "Farmer's Carries", MovementPattern.CARRY, 3, 45, 50.0, isTimed = true),
                TemplateExerciseSlot("suitcase_carries", "Suitcase Carries", MovementPattern.CARRY, 3, 40, 45.0, isTimed = true),
            ),
        )

        val toggled = TemplateStudioDraftReducer.toggleTimedCircuit(draft, isTimedCircuit = false)
        assertFalse(toggled.isTimedCircuit)
        assertFalse(toggled.slots[0].isTimed)
        assertEquals(8, toggled.slots[0].targetRepsOrSeconds)
        assertTrue(toggled.slots.drop(1).all { it.isTimed })
        assertEquals(30, toggled.slots[1].targetRepsOrSeconds)
        assertEquals(20, toggled.slots[2].targetRepsOrSeconds)
        assertEquals(45, toggled.slots[3].targetRepsOrSeconds)
        assertEquals(40, toggled.slots[4].targetRepsOrSeconds)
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
        private const val MAIN_CIRCUIT_STATION_COUNT = 5
    }
}
