package com.ravi.fit.domain.coach

import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.CardiacDriftResult
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying [CoachPromptBuilder] across both Running split/drift/run-walk workouts
 * and Strength RIR/1RM workouts.
 */
class CoachPromptBuilderTest {

    /**
     * Verifies [CoachPromptBuilder.buildWorkoutTelemetryBrief] includes per-km splits, Zone 2 %,
     * `Pa:HR` cardiac drift, run-vs-walk durability, athlete notes, and trailing run history.
     */
    @Test
    fun buildWorkoutTelemetryBrief_forRunWithLateWalking_includesSplitsDurabilityDriftAndNotes() {
        val context = createSampleRunCoachContext()

        val brief = CoachPromptBuilder.buildWorkoutTelemetryBrief(context)
        val systemInstruction = CoachPromptBuilder.buildSystemInstruction(context)

        assertTrue(systemInstruction.contains("continuously in Zone 2"))
        assertTrue(brief.contains("Target Zone 2: 126–144 BPM"))
        assertTrue(brief.contains("71% Running"))
        assertTrue(brief.contains("29% Walking"))
        assertTrue(brief.contains("Km 1: Pace 7:30 /km"))
        assertTrue(brief.contains("Km 4 (0.45 km)"))
        assertTrue(brief.contains("mostly walking towards the end"))
        assertTrue(brief.contains("Recent Prior Runs"))
    }

    /**
     * Verifies [CoachPromptBuilder.buildWorkoutTelemetryBrief] serializes strength exercises,
     * `Weight × Reps @ RIR`, Epley 1RM, and hybrid running schedule hints.
     */
    @Test
    fun buildWorkoutTelemetryBrief_forStrengthSession_includesExercisesSetsRirAndHybridHint() {
        val context = StrengthCoachContext(
            sessionId = "strength-squat-01",
            templateTitle = "Heavy Squat Based",
            durationSeconds = SAMPLE_STRENGTH_DURATION_SEC,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Squat",
                    movementPattern = "Squat",
                    previousBestSummary = "Last: 180 lb × 5 @ RIR 2",
                    sets = listOf(
                        StrengthSetCoachSummary(
                            setNumber = FIRST_SET_NUMBER,
                            setTypeLabel = "Top",
                            weightLbs = TOP_SET_WEIGHT_LBS,
                            repsOrSeconds = TOP_SET_REPS,
                            rir = TOP_SET_RIR,
                            estimatedOneRepMaxLbs = TOP_SET_EPLEY_1RM,
                        ),
                    ),
                ),
            ),
            athleteNotes = "Depth felt crisp, slight quad fatigue on final rep.",
            hoursUntilNextRunHint = "Easy Zone 2 run planned in 24 hours.",
        )

        val brief = CoachPromptBuilder.buildWorkoutTelemetryBrief(context)
        val systemInstruction = CoachPromptBuilder.buildSystemInstruction(context)

        assertTrue(systemInstruction.contains("RIR autoregulation"))
        assertTrue(brief.contains("Heavy Squat Based"))
        assertTrue(brief.contains("Barbell Squat [Squat] (Last: 180 lb × 5 @ RIR 2)"))
        assertTrue(brief.contains("185.0 lb × 5 @ RIR 2 [Est 1RM: 216 lb]"))
        assertTrue(brief.contains("Easy Zone 2 run planned in 24 hours."))
    }

    /**
     * Verifies [RunCoachContext.candidateWorkoutKeys] preserves merged duplicate `aliasSessionIds`
     * and [CoachPromptBuilder.buildShareableGeminiAppPrompt] builds a complete standalone prompt.
     */
    @Test
    fun candidateWorkoutKeys_andShareableGeminiBrief_preserveAliasKeysAndFullPrompt() {
        val context = createSampleRunCoachContext()

        assertEquals(
            listOf("run:fitbit-canonical-1", "run:6497f3ef-bcdc-376c-bb06-87cd629c9261"),
            context.candidateWorkoutKeys,
        )
        val shareText = CoachPromptBuilder.buildShareableGeminiAppPrompt(context)
        assertTrue(shareText.contains("Act as my personal hybrid running & strength coach."))
        assertTrue(shareText.contains(CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT))
    }

    /**
     * Verifies Run, Strength, and Tailoring prompts explicitly forbid root JSON arrays (`[...]`)
     * and instruct using the conversational `replyMarkdown` object for casual/targeted Turn 1 questions.
     */
    @Test
    fun systemAndTailoringPrompts_forbidJsonArraysAndClarifyConversationalTurn1Schema() {
        val runInstruction = CoachPromptBuilder.buildSystemInstruction(createSampleRunCoachContext())
        val strengthContext = StrengthCoachContext(
            sessionId = "strength-bench-1",
            templateTitle = "Heavy Benchpress Based",
            durationSeconds = SAMPLE_STRENGTH_DURATION_SEC,
            exercises = emptyList(),
        )
        val strengthInstruction = CoachPromptBuilder.buildSystemInstruction(strengthContext)
        val template = com.ravi.fit.data.strength.StrengthSeedCatalog.defaultTemplates().first()
        val baselinePlan = com.ravi.fit.domain.strength.StrengthContinuityEngine.buildTailoredPlan(
            template = template,
            completedSessions = emptyList(),
        )
        val tailoringPrompt = CoachPromptBuilder.buildStrengthTailoringPrompt(
            template = template,
            baselinePlan = baselinePlan,
        )

        listOf(runInstruction, strengthInstruction).forEach { instruction ->
            assertTrue(instruction.contains("single root JSON object {...}"))
            assertTrue(instruction.contains("never a JSON array [...]"))
            assertTrue(instruction.contains("even on the first turn"))
            assertTrue(instruction.contains("\"replyMarkdown\""))
        }
        assertTrue(tailoringPrompt.contains("single root JSON object {...}"))
        assertTrue(tailoringPrompt.contains("never a JSON array [...]"))
    }

    /**
     * Builds a realistic [RunCoachContext] mirroring Run #1 (late-run walking to stay in Zone 2).
     */
    private fun createSampleRunCoachContext(): RunCoachContext {
        val currentRun = AnalyzedRun(
            sessionId = "fitbit-canonical-1",
            displayTitle = "Afternoon Zone 2 Run",
            startTimeEpochMillis = RUN_ONE_START_MILLIS,
            durationSeconds = RUN_ONE_DURATION_SEC,
            distanceMeters = RUN_ONE_DISTANCE_METERS,
            avgPaceSecondsPerKm = RUN_ONE_PACE_SEC,
            avgHeartRateBpm = RUN_ONE_AVG_BPM,
            maxHeartRateBpm = RUN_ONE_MAX_BPM,
            zoneBreakdown = ZoneBreakdown(BELOW_SEC, IN_Z2_SEC, ABOVE_SEC),
            efficiencyFactor = RUN_ONE_EF,
            cardiacDrift = CardiacDriftResult(
                firstHalfEf = FIRST_HALF_EF,
                secondHalfEf = SECOND_HALF_EF,
                firstHalfAvgBpm = FIRST_HALF_BPM,
                secondHalfAvgBpm = SECOND_HALF_BPM,
                firstHalfPaceSecondsPerKm = FIRST_HALF_PACE_SEC,
                secondHalfPaceSecondsPerKm = SECOND_HALF_PACE_SEC,
                driftPercent = DRIFT_PERCENT,
                isAerobicallyStable = false,
            ),
            longestContinuousZone2Seconds = IN_Z2_SEC,
            runTag = RunTag.EASY_Z2,
            notes = "mostly walking towards the end.",
            aliasSessionIds = listOf("fitbit-canonical-1", "6497f3ef-bcdc-376c-bb06-87cd629c9261"),
            avgCadenceSpm = AVG_CADENCE_SPM,
            elevationGainMeters = ELEVATION_GAIN_METERS,
            splits = sampleSplits(),
            runWalkDurability = RunWalkDurability(
                runningSeconds = RUN_SECONDS,
                walkingSeconds = WALK_SECONDS,
                runningPercent = RUN_PERCENT,
                walkingPercent = WALK_PERCENT,
                continuousRunBeforeFirstWalkSeconds = RUN_SECONDS,
                walkBreaksCount = WALK_BREAK_COUNT,
            ),
        )
        val priorRun = currentRun.copy(
            sessionId = "prior-run-0",
            startTimeEpochMillis = PRIOR_RUN_START_MILLIS,
        )
        return RunCoachContext(
            run = currentRun,
            zone2FloorBpm = ZONE2_FLOOR_BPM,
            zone2CeilingBpm = ZONE2_CEILING_BPM,
            runningStage = RunningStage.BASE_BUILDER_60M,
            baseBuilderProgress = BaseBuilderProgress(longestZone2Minutes = BEST_Z2_MINUTES),
            recentRuns = listOf(currentRun, priorRun),
        )
    }

    /**
     * Creates sample per-kilometer splits including a trailing partial split with walking.
     */
    private fun sampleSplits(): List<KilometerSplit> = listOf(
        KilometerSplit(1, FULL_KM_METERS, SPLIT_ONE_SEC, SPLIT_ONE_SEC.toInt(), FIRST_HALF_BPM, RUN_ONE_AVG_BPM, Z2_HIGH_PCT, HIGH_CADENCE_SPM, FULL_RUN_PCT),
        KilometerSplit(4, PARTIAL_KM_METERS, SPLIT_FOUR_SEC, SPLIT_FOUR_PACE_SEC, SECOND_HALF_BPM, RUN_ONE_MAX_BPM, Z2_MID_PCT, WALK_CADENCE_SPM, LATE_SPLIT_RUN_PCT, isPartialSplit = true),
    )

    /**
     * Deterministic physiological fixture constants for [CoachPromptBuilderTest].
     */
    companion object {
        private const val RUN_ONE_START_MILLIS: Long = 1_795_646_000_000L
        private const val PRIOR_RUN_START_MILLIS: Long = 1_795_300_000_000L
        private const val RUN_ONE_DURATION_SEC: Long = 2_040L
        private const val RUN_ONE_DISTANCE_METERS: Double = 3_450.0
        private const val RUN_ONE_PACE_SEC: Int = 591
        private const val RUN_ONE_AVG_BPM: Int = 138
        private const val RUN_ONE_MAX_BPM: Int = 147
        private const val BELOW_SEC: Long = 180L
        private const val IN_Z2_SEC: Long = 1_620L
        private const val ABOVE_SEC: Long = 240L
        private const val RUN_ONE_EF: Double = 0.74
        private const val FIRST_HALF_EF: Double = 0.82
        private const val SECOND_HALF_EF: Double = 0.68
        private const val FIRST_HALF_BPM: Int = 135
        private const val SECOND_HALF_BPM: Int = 141
        private const val FIRST_HALF_PACE_SEC: Int = 450
        private const val SECOND_HALF_PACE_SEC: Int = 640
        private const val DRIFT_PERCENT: Double = 17.1
        private const val AVG_CADENCE_SPM: Int = 154
        private const val ELEVATION_GAIN_METERS: Double = 28.0
        private const val RUN_SECONDS: Long = 1_450L
        private const val WALK_SECONDS: Long = 590L
        private const val RUN_PERCENT: Int = 71
        private const val WALK_PERCENT: Int = 29
        private const val WALK_BREAK_COUNT: Int = 2
        private const val ZONE2_FLOOR_BPM: Int = 126
        private const val ZONE2_CEILING_BPM: Int = 144
        private const val BEST_Z2_MINUTES: Int = 27
        private const val FULL_KM_METERS: Double = 1000.0
        private const val PARTIAL_KM_METERS: Double = 450.0
        private const val SPLIT_ONE_SEC: Long = 450L
        private const val SPLIT_FOUR_SEC: Long = 295L
        private const val SPLIT_FOUR_PACE_SEC: Int = 655
        private const val Z2_HIGH_PCT: Int = 94
        private const val Z2_MID_PCT: Int = 80
        private const val HIGH_CADENCE_SPM: Int = 166
        private const val WALK_CADENCE_SPM: Int = 122
        private const val FULL_RUN_PCT: Int = 100
        private const val LATE_SPLIT_RUN_PCT: Int = 35
        private const val SAMPLE_STRENGTH_DURATION_SEC: Long = 2_700L
        private const val FIRST_SET_NUMBER: Int = 1
        private const val TOP_SET_WEIGHT_LBS: Double = 185.0
        private const val TOP_SET_REPS: Int = 5
        private const val TOP_SET_RIR: Int = 2
        private const val TOP_SET_EPLEY_1RM: Double = 215.8
    }
}
