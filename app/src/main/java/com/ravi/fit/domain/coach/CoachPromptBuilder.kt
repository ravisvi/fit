package com.ravi.fit.domain.coach

import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.KilometerSplit
import com.ravi.fit.domain.aerobic.LapInterval
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.aerobic.RunWalkDurability
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.WorkoutTemplate
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-Kotlin prompt & workout-brief builder for the unified Running + Strength Cloud Gemini
 * Performance Coach (and optional 1-tap personal Gemini app share brief).
 */
object CoachPromptBuilder {
    /** Default initial coaching request sent when the athlete taps `"Analyze Workout"`. */
    const val DEFAULT_INITIAL_ANALYSIS_PROMPT: String =
        "Analyze this workout. Tell me: (1) What went well, (2) Split-by-split or set-by-set " +
            "diagnosis (especially heart-rate drift, late-run walking vs. continuous Zone 2 running, " +
            "or RIR fatigue), and (3) My exact focus for the next session."

    private const val MAX_RECENT_RUNS_IN_CONTEXT: Int = 5
    private const val METERS_PER_KILOMETER: Double = 1000.0
    private const val MILLIS_PER_SECOND_DOUBLE: Double = 1000.0
    private const val ZERO_MILLIS: Long = 0L
    private const val ZERO_SECONDS: Long = 0L
    private const val ZERO_METERS: Double = 0.0
    private const val FIRST_LAP_INDEX: Int = 1
    private const val PLACEHOLDER_METRIC: String = "--"

    /**
     * Builds the sports-science system instruction tailored to [context] so Gemini acts as a concise,
     * evidence-based aerobic physiologist and strength coach without generic filler.
     *
     * @param context Active [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     */
    fun buildSystemInstruction(context: WorkoutCoachContext): String = when (context) {
        is RunCoachContext -> buildRunSystemInstruction(context.athleteProfileSummary)
        is StrengthCoachContext -> buildStrengthSystemInstruction(context.athleteProfileSummary)
    }

    /**
     * Serializes the structured telemetry block for [context] so Gemini grounds every claim in
     * exact Health Connect splits, run/walk ratios, `Pa:HR` drift, or logged strength sets & RIR.
     *
     * @param context Active [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     */
    fun buildWorkoutTelemetryBrief(context: WorkoutCoachContext): String = when (context) {
        is RunCoachContext -> buildRunTelemetryBrief(context)
        is StrengthCoachContext -> buildStrengthTelemetryBrief(context)
    }

    /**
     * Builds a clean, self-contained plain-text prompt that the user can share in 1 tap via
     * `Intent.ACTION_SEND` into their personal Google Gemini app (`ravitejasvi@gmail.com`).
     *
     * @param context Active [WorkoutCoachContext] to summarize.
     */
    fun buildShareableGeminiAppPrompt(context: WorkoutCoachContext): String {
        val telemetry = buildWorkoutTelemetryBrief(context)
        return buildString {
            appendLine("Act as my personal hybrid running & strength coach.")
            appendLine()
            appendLine(telemetry)
            appendLine()
            append(DEFAULT_INITIAL_ANALYSIS_PROMPT)
        }
    }

    /**
     * Builds a single-call multi-variant JSON prompt asking Gemini to refine all 4 readiness and
     * time-budget variants (`fresh`, `normal`, `sore`, `express30`) on top of [baselinePlan].
     *
     * @param template Target master [WorkoutTemplate].
     * @param baselinePlan Deterministic offline baseline prescription.
     * @param activeBodyNote Optional active 7-day cross-modal body note.
     * @param athleteProfileSummary Persisted athlete profile summary.
     */
    fun buildStrengthTailoringPrompt(
        template: WorkoutTemplate,
        baselinePlan: TailoredWorkoutPlan,
        activeBodyNote: CrossModalBodyNote? = null,
        athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    ): String = buildString {
        appendLine("You are an elite strength & hybrid running coach.")
        appendLine("Athlete Profile: $athleteProfileSummary")
        appendLine("Template: ${template.title} (${template.templateId}) | TimedCircuit: ${template.isTimedCircuit}")
        appendLine("LayoffTier: ${baselinePlan.layoffTier.name} | DaysSinceSameTemplate: ${baselinePlan.daysSinceSameTemplate ?: "first"}")
        activeBodyNote?.let { note ->
            appendLine("Active 7-Day Body Note: ${note.note}")
        }
        appendLine("Baseline Exercises:")
        baselinePlan.exerciseDiffs.forEach { diff ->
            val top = diff.prescribedSets.firstOrNull { it.setType == SetType.TOP }
                ?: diff.prescribedSets.firstOrNull { it.setType != SetType.WARMUP }
            appendLine("- ${diff.exerciseId} (${diff.exerciseName}, assisted=${diff.isAssistedMovement}): baselineTop=${top?.weightLbs ?: 0.0} lb, targetRir=${top?.targetRir}")
        }
        baselinePlan.circuitSpec?.let { spec ->
            appendLine("Baseline Circuit: rounds=${spec.prescribedRounds}, workSeconds=${spec.prescribedWorkSeconds}, transition=${spec.prescribedTransitionSeconds}, rest=${spec.prescribedRestSeconds}")
        }
        appendLine()
        appendLine("Return ONLY a single root JSON object {...} (never a JSON array [...], and no markdown symbols) using this exact schema:")
        appendLine("""{"rationale":"1-2 sentences","variants":{"fresh":{"focusBadge":"Fresh","exercises":[{"exerciseId":"...","topWeightLbs":170.0,"targetRir":2}],"circuit":{"rounds":3,"workSeconds":45}},"normal":{...},"sore":{...},"express30":{...}}}""")
    }.trim()

    /**
     * Constructs the system prompt for running sessions, requesting structured JSON output
     * (`StructuredCoachDebrief` on initial analysis, `CoachFollowUpEnvelope` on follow-ups)
     * while emphasizing continuous Zone 2 running progression.
     *
     * @param athleteProfileSummary Persisted athlete profile and goal summary.
     */
    private fun buildRunSystemInstruction(athleteProfileSummary: String): String =
        """
        You are an elite, concise endurance physiologist and hybrid running/strength coach.
        Athlete Profile: $athleteProfileSummary

        Coaching Rules:
        1. Ground every observation in the exact per-km splits, Zone 2 adherence, Pa:HR cardiac drift, cadence, and Run-vs-Walk durability numbers provided.
        2. Primary Goal: Help the athlete transition from walking late in runs (to cap HR in Zone 2) to running the ENTIRE distance continuously in Zone 2 with < 5% cardiac drift, progressing safely toward 60 continuous Zone 2 minutes.
        3. Explain WHY HR drifted or walking was needed (e.g., opening Km 1–2 pace slightly too fast, cadence drop, heat/elevation, or cumulative fatigue) and prescribe a concrete, quantified next-run target (opening pace ceiling, BPM cap, or extending continuous run before first walk by +3–5 minutes).
        4. Output STRICTLY a single root JSON object {...} (never a JSON array [...], and no raw ** or ### markdown inside strings):
           - Use the debrief schema ONLY when the athlete asks for a full workout analysis (e.g., "Analyze this workout"): {"headline":"...","whatWentWell":["..."],"diagnosis":["..."],"nextRunFocus":{"wholeRunCapBpm":140,"openingPaceChip":"Open Km 1–2 ~7:55/km","durabilityGoalChip":"Goal: 22m continuous","summaryLine":"..."}}
           - Use the conversational schema for greetings, casual messages, targeted questions (even on the first turn), and all follow-up turns: {"replyMarkdown":"clean plain answer","proposedRunFocus":{...optional...},"proposedStrengthSwap":{...optional...},"bodyNote":{"note":"...","suggestedRunCapDeltaBpm":-4}}
        """.trimIndent()

    /**
     * Constructs the system prompt for strength and timed-circuit sessions, requesting structured
     * JSON output while emphasizing RIR autoregulation and hybrid leg-fatigue management.
     *
     * @param athleteProfileSummary Persisted athlete profile and goal summary.
     */
    private fun buildStrengthSystemInstruction(athleteProfileSummary: String): String =
        """
        You are an elite, concise evidence-based strength & hybrid performance coach.
        Athlete Profile: $athleteProfileSummary

        Coaching Rules:
        1. Ground every observation in the logged exercises, Weight × Reps @ RIR, Epley estimated 1RM, and previous-session comparisons.
        2. Evaluate RIR autoregulation (ideal working sets at RIR 1–3; flag early RIR 0 grinder sets that spike CNS/joint fatigue).
        3. Account for hybrid interference: if Heavy Squat or Heavy Deadlift volume was high, advise how to pace Zone 2 runs over the next 24–36 hours (-5 BPM recovery ceiling, or 48h after a 11d+ layoff).
        4. Output STRICTLY a single root JSON object {...} (never a JSON array [...], and no raw ** or ### markdown inside strings):
           - Use the debrief schema ONLY when the athlete asks for a full workout analysis (e.g., "Analyze this workout"): {"headline":"...","whatWentWell":["..."],"diagnosis":["..."],"nextStrengthFocus":{"headline":"...","loadAdjustmentHint":"..."},"exerciseNotes":[{"exerciseId":"barbell_squat","note":"concise cue for next session"}]}
           - Use the conversational schema for greetings, casual messages, targeted questions (even on the first turn), and all follow-up turns: {"replyMarkdown":"clean plain answer","proposedRunFocus":{...optional...},"proposedStrengthSwap":{"templateId":"...","fromExerciseId":"...","toExerciseId":"...","reason":"..."},"bodyNote":{"note":"...","suggestedRunCapDeltaBpm":-4}}
        """.trimIndent()

    /**
     * Formats full Health Connect run metrics, run-walk durability, per-km splits, notes, and
     * trailing run history into a compact markdown block.
     *
     * @param context [RunCoachContext] containing the run and recent history.
     */
    private fun buildRunTelemetryBrief(context: RunCoachContext): String = buildString {
        val run = context.run
        appendRunOverviewSection(this, context)
        appendRunWalkSection(this, run.runWalkDurability)
        appendKilometerSplitsSection(this, run.splits)
        appendDeviceLapsSection(this, run.laps)
        if (run.notes.isNotBlank()) {
            appendLine("Athlete Notes: \"${run.notes.trim()}\"")
        }
        appendRecentRunsHistorySection(this, run.sessionId, context.recentRuns)
    }.trim()

    /**
     * Appends session-level overview, Zone 2 breakdown, EF, and `Pa:HR` drift lines to [builder].
     *
     * @param builder Target [StringBuilder] receiving formatted lines.
     * @param context [RunCoachContext] providing run metrics and Zone 2 settings.
     */
    private fun appendRunOverviewSection(
        builder: StringBuilder,
        context: RunCoachContext,
    ) {
        val run = context.run
        val cadenceLabel = run.avgCadenceSpm?.let { spm -> "$spm spm" } ?: PLACEHOLDER_METRIC
        val elevationLabel = run.elevationGainMeters?.let { m -> "+${m.roundToInt()} m" } ?: PLACEHOLDER_METRIC
        builder.appendLine("### Run Session: ${run.displayTitle} (${run.runTag.displayLabel})")
        builder.appendLine("- Date: ${RunFormatters.formatRunDateLabel(run.startTimeEpochMillis)}")
        builder.appendLine("- Stage: ${context.runningStage.name} | Target Zone 2: ${context.zone2FloorBpm}–${context.zone2CeilingBpm} BPM")
        builder.appendLine("- Duration: ${RunFormatters.formatDuration(run.durationSeconds)} | Distance: ${RunFormatters.formatDistanceKm(run.distanceMeters)} | Avg Pace: ${RunFormatters.formatPaceMinPerKm(run.avgPaceSecondsPerKm)}")
        builder.appendLine("- Heart Rate: Avg ${run.avgHeartRateBpm ?: PLACEHOLDER_METRIC} BPM / Max ${run.maxHeartRateBpm ?: PLACEHOLDER_METRIC} BPM | Cadence: $cadenceLabel | Elevation: $elevationLabel")
        builder.appendLine("- Zone 2 Breakdown: Below ${run.zoneBreakdown.belowZonePercent}% (${RunFormatters.formatDuration(run.zoneBreakdown.belowZoneSeconds)}), In Zone 2 ${run.zoneBreakdown.inZone2Percent}% (${RunFormatters.formatDuration(run.zoneBreakdown.inZone2Seconds)}), Above ${run.zoneBreakdown.aboveZonePercent}% (${RunFormatters.formatDuration(run.zoneBreakdown.aboveZoneSeconds)})")
        builder.appendLine("- Longest Continuous Zone 2 Streak: ${RunFormatters.formatDuration(run.longestContinuousZone2Seconds)} (Milestone Best: ${context.baseBuilderProgress.longestZone2Minutes}/${context.baseBuilderProgress.milestoneTargetMinutes} min)")
        appendDriftLine(builder, run)
    }

    /**
     * Appends Efficiency Factor and post-warmup `Pa:HR` drift details for [run] to [builder].
     *
     * @param builder Target [StringBuilder] receiving the aerobic decoupling line.
     * @param run [AnalyzedRun] supplying EF and optional [AnalyzedRun.cardiacDrift].
     */
    private fun appendDriftLine(
        builder: StringBuilder,
        run: AnalyzedRun,
    ) {
        val efLabel = RunFormatters.formatEfficiencyFactor(run.efficiencyFactor)
        val drift = run.cardiacDrift
        if (drift == null) {
            builder.appendLine("- Efficiency Factor: $efLabel | Cardiac Drift (Pa:HR): N/A (<20m or insufficient half samples)")
            return
        }
        val half1Pace = RunFormatters.formatPaceMinPerKm(drift.firstHalfPaceSecondsPerKm)
        val half2Pace = RunFormatters.formatPaceMinPerKm(drift.secondHalfPaceSecondsPerKm)
        builder.appendLine(
            "- Efficiency Factor: $efLabel | Cardiac Drift (Pa:HR): ${RunFormatters.formatDriftPercent(drift.driftPercent)} " +
                "(1st Half: $half1Pace @ ${drift.firstHalfAvgBpm} BPM, EF ${RunFormatters.formatEfficiencyFactor(drift.firstHalfEf)} -> " +
                "2nd Half: $half2Pace @ ${drift.secondHalfAvgBpm} BPM, EF ${RunFormatters.formatEfficiencyFactor(drift.secondHalfEf)})",
        )
    }

    /**
     * Appends Run-vs-Walk durability metrics to [builder] when [durability] is available.
     *
     * @param builder Target [StringBuilder] receiving durability lines.
     * @param durability Optional [RunWalkDurability] computed for the run.
     */
    private fun appendRunWalkSection(
        builder: StringBuilder,
        durability: RunWalkDurability?,
    ) {
        if (durability == null) return
        builder.appendLine(
            "- Run vs. Walk Durability: ${durability.runningPercent}% Running (${RunFormatters.formatDuration(durability.runningSeconds)}) / " +
                "${durability.walkingPercent}% Walking (${RunFormatters.formatDuration(durability.walkingSeconds)}) | " +
                "Continuous Run Before 1st Walk: ${RunFormatters.formatDuration(durability.continuousRunBeforeFirstWalkSeconds)} | " +
                "Sustained Walk Breaks: ${durability.walkBreaksCount}",
        )
    }

    /**
     * Appends per-kilometer split telemetry rows to [builder] when [splits] is non-empty.
     *
     * @param builder Target [StringBuilder] receiving the split breakdown.
     * @param splits Ordered list of [KilometerSplit] records.
     */
    private fun appendKilometerSplitsSection(
        builder: StringBuilder,
        splits: List<KilometerSplit>,
    ) {
        if (splits.isEmpty()) return
        builder.appendLine("### Per-Kilometer Splits:")
        splits.forEach { split ->
            builder.appendLine(formatSingleSplitPromptLine(split))
        }
    }

    /**
     * Formats one [KilometerSplit] into a dense, unambiguous telemetry bullet for LLM analysis.
     *
     * @param split [KilometerSplit] to serialize.
     */
    private fun formatSingleSplitPromptLine(split: KilometerSplit): String {
        val label = if (split.isPartialSplit) {
            String.format(Locale.US, "Km %d (%.2f km)", split.kilometerIndex, split.distanceMeters / METERS_PER_KILOMETER)
        } else {
            "Km ${split.kilometerIndex}"
        }
        val pace = RunFormatters.formatPaceMinPerKm(split.paceSecondsPerKm)
        val cadence = split.avgCadenceSpm?.let { spm -> "$spm spm" } ?: PLACEHOLDER_METRIC
        return "- $label: Pace $pace | Avg HR ${split.avgHeartRateBpm ?: PLACEHOLDER_METRIC} BPM " +
            "(Max ${split.maxHeartRateBpm ?: PLACEHOLDER_METRIC}) | ${split.inZone2Percent}% Z2 | " +
            "Cadence $cadence | ${split.runningPercent}% Running"
    }

    /**
     * Appends device-recorded [LapInterval] summaries to [builder] when [laps] is non-empty.
     *
     * @param builder Target [StringBuilder] receiving the device-recorded lap summary block.
     * @param laps Sanitized chronological list of [LapInterval] entries for the run.
     */
    private fun appendDeviceLapsSection(
        builder: StringBuilder,
        laps: List<LapInterval>,
    ) {
        if (laps.isEmpty()) return
        builder.appendLine("### Device-Recorded Laps:")
        laps.forEachIndexed { index, lap ->
            builder.appendLine(formatSingleLapPromptLine(index + FIRST_LAP_INDEX, lap))
        }
    }

    /**
     * Formats one [LapInterval] into a compact bullet showing duration, distance, and derived pace.
     *
     * @param lapNumber 1-based lap number.
     * @param lap Device-recorded [LapInterval] to format.
     */
    private fun formatSingleLapPromptLine(
        lapNumber: Int,
        lap: LapInterval,
    ): String {
        val elapsedMillis = (lap.endTimeEpochMillis - lap.startTimeEpochMillis).coerceAtLeast(ZERO_MILLIS)
        val elapsedSeconds = elapsedMillis / MILLIS_PER_SECOND_DOUBLE
        val durationSeconds = elapsedSeconds.roundToLong().coerceAtLeast(ZERO_SECONDS)
        val durationLabel = RunFormatters.formatDuration(durationSeconds)
        val distanceLabel = RunFormatters.formatDistanceKm(lap.lengthMeters)
        val paceSecondsPerKm = lap.lengthMeters
            ?.takeIf { meters -> meters.isFinite() && meters > ZERO_METERS && elapsedMillis > ZERO_MILLIS }
            ?.let { meters -> ((elapsedSeconds * METERS_PER_KILOMETER) / meters).roundToInt() }
        val paceLabel = RunFormatters.formatPaceMinPerKm(paceSecondsPerKm)
        return "- Lap $lapNumber: $durationLabel | $distanceLabel | Pace $paceLabel"
    }

    /**
     * Appends up to [MAX_RECENT_RUNS_IN_CONTEXT] prior runs so the coach tracks week-over-week
     * improvements in continuous running share, Zone 2 pace, and cardiac drift.
     *
     * @param builder Target [StringBuilder] receiving recent trend lines.
     * @param currentSessionId Session ID of the active run (excluded from prior list).
     * @param recentRuns Candidate historical runs ordered newest first.
     */
    private fun appendRecentRunsHistorySection(
        builder: StringBuilder,
        currentSessionId: String,
        recentRuns: List<AnalyzedRun>,
    ) {
        val priorRuns = recentRuns
            .filter { candidate -> candidate.sessionId != currentSessionId }
            .take(MAX_RECENT_RUNS_IN_CONTEXT)
        if (priorRuns.isEmpty()) return
        builder.appendLine("### Recent Prior Runs (Newest First):")
        priorRuns.forEach { prior ->
            val runShare = prior.runWalkDurability?.let { "${it.runningPercent}% Run" } ?: "Run% N/A"
            val drift = RunFormatters.formatDriftPercent(prior.cardiacDrift?.driftPercent)
            builder.appendLine(
                "- ${RunFormatters.formatRunDateLabel(prior.startTimeEpochMillis)}: " +
                    "${RunFormatters.formatDuration(prior.durationSeconds)}, " +
                    "${RunFormatters.formatDistanceKm(prior.distanceMeters)}, " +
                    "Pace ${RunFormatters.formatPaceMinPerKm(prior.avgPaceSecondsPerKm)}, " +
                    "Avg ${prior.avgHeartRateBpm ?: PLACEHOLDER_METRIC} BPM, " +
                    "${prior.zoneBreakdown.inZone2Percent}% Z2, $runShare, Drift $drift",
            )
        }
    }

    /**
     * Formats strength or timed-circuit session sets, RIR values, Epley 1RMs, and hybrid notes.
     *
     * @param context [StrengthCoachContext] containing completed exercises and sets.
     */
    private fun buildStrengthTelemetryBrief(context: StrengthCoachContext): String = buildString {
        val formatLabel = if (context.isTimedCircuit) "Timed Circuit" else "Autoregulated Strength"
        appendLine("### Strength Session: ${context.templateTitle} ($formatLabel)")
        appendLine("- Duration: ${RunFormatters.formatDuration(context.durationSeconds)}")
        context.hoursUntilNextRunHint?.takeIf { it.isNotBlank() }?.let { hint ->
            appendLine("- Hybrid Run Schedule Context: $hint")
        }
        appendLine("### Exercises & Logged Sets:")
        context.exercises.forEach { exercise ->
            appendStrengthExerciseLines(this, exercise, context.isTimedCircuit)
        }
        if (context.athleteNotes.isNotBlank()) {
            appendLine("Athlete Notes: \"${context.athleteNotes.trim()}\"")
        }
    }.trim()

    /**
     * Appends one [StrengthExerciseCoachSummary] and its logged sets to [builder].
     *
     * @param builder Target [StringBuilder] receiving exercise lines.
     * @param exercise Completed exercise summary.
     * @param isTimedCircuit `true` when the parent session is a timed circuit routine.
     */
    private fun appendStrengthExerciseLines(
        builder: StringBuilder,
        exercise: StrengthExerciseCoachSummary,
        isTimedCircuit: Boolean,
    ) {
        val previousNote = exercise.previousBestSummary?.let { " ($it)" }.orEmpty()
        builder.appendLine("- ${exercise.exerciseName} [${exercise.movementPattern}]$previousNote:")
        exercise.sets.forEach { set ->
            val rirLabel = when {
                set.rir != null -> "@ RIR ${set.rir}"
                isTimedCircuit || set.setTypeLabel.equals("Warm-up", ignoreCase = true) -> "(untimed/warmup)"
                else -> "(RIR unrated)"
            }
            val epleyLabel = set.estimatedOneRepMaxLbs?.let { " [Est 1RM: ${it.roundToInt()} lb]" }.orEmpty()
            builder.appendLine(
                "  • Set ${set.setNumber} (${set.setTypeLabel}): ${set.weightLbs} lb × ${set.repsOrSeconds} $rirLabel$epleyLabel",
            )
        }
    }
}
