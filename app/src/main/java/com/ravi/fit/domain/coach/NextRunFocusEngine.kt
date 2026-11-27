package com.ravi.fit.domain.coach

import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunFormatters
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import java.util.Locale

/**
 * Pure-Kotlin deterministic engine computing automatic pre-run pacing cues from synced runs and
 * resolving a single unambiguous [PreRunBriefing] across auto cues, Coach upgrades, leg fatigue
 * guardrails, and 7-day cross-modal body notes.
 */
object NextRunFocusEngine {
    private const val MIN_QUALIFYING_RUN_SECONDS: Long = 900L
    private const val SEVEN_DAYS_MILLIS: Long = 7L * 24L * 60L * 60L * 1_000L
    private const val OPENING_PACE_SLOWDOWN_SECONDS: Int = 12
    private const val HIGH_DRIFT_THRESHOLD_PERCENT: Double = 5.0
    private const val SEVERE_DRIFT_THRESHOLD_PERCENT: Double = 8.0
    private const val HIGH_ABOVE_ZONE_PERCENT: Int = 15
    private const val HIGH_DRIFT_CAP_REDUCTION_BPM: Int = 4
    private const val MIN_CONTINUOUS_PROGRESS_MINUTES: Int = 4
    private const val MIN_DURABILITY_MINUTES: Int = 15
    private const val SECONDS_PER_MINUTE: Int = 60

    /**
     * Generates a deterministic [NextRunFocusCue] from the newest qualifying run (`>= 15m` within `7` days)
     * in [runs], inspecting Km 1–2 opening pace vs. cardiac drift and run-vs-walk durability.
     *
     * @param runs Deduplicated [AnalyzedRun] records ordered newest first (or unsorted).
     * @param zone2FloorBpm Athlete's Zone 2 lower HR bound in BPM.
     * @param zone2CeilingBpm Athlete's Zone 2 upper HR bound in BPM.
     * @param runningStage Active [RunningStage] governing durability vs. polarization cues.
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     */
    fun buildAutoCue(
        runs: List<AnalyzedRun>,
        zone2FloorBpm: Int,
        zone2CeilingBpm: Int,
        runningStage: RunningStage,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): NextRunFocusCue? {
        val latest = findLatestQualifyingRun(runs, nowEpochMillis) ?: return null
        val openingPaceChip = buildOpeningPaceChip(latest)
        val durabilityGoalChip = buildDurabilityGoalChip(latest, runningStage)
        val wholeRunCap = resolveAutoWholeRunCapBpm(latest, zone2FloorBpm, zone2CeilingBpm)
        val summaryLine = buildAutoSummaryLine(latest)
        return NextRunFocusCue(
            sourceSessionId = latest.sessionId,
            sourceLabel = "Auto cue · ${RunFormatters.formatRunDateLabel(latest.startTimeEpochMillis)}",
            wholeRunCapBpm = wholeRunCap,
            openingPaceChip = openingPaceChip,
            durabilityGoalChip = durabilityGoalChip,
            summaryLine = summaryLine,
            createdAtEpochMillis = latest.startTimeEpochMillis,
            isCoachUpgraded = false,
        )
    }

    /**
     * Resolves a single authoritative [PreRunBriefing] combining [autoCue], persisted [coachCue],
     * [fatigueWarning], and active [bodyNote]. When [latestQualifyingRun] is newer than [coachCue],
     * [autoCue] supersedes the stale Coach cue so the briefing never lags behind a fresh Fitbit sync.
     *
     * @param autoCue Deterministic cue derived from the latest qualifying run, if any.
     * @param coachCue Persisted Coach-authored [NextRunFocusCue], if any.
     * @param latestQualifyingRun Newest qualifying run (`>= 15m` within 7 days) used for staleness check.
     * @param fatigueWarning Active post-Squat/Deadlift [LowerBodyFatigueWarning], if within window.
     * @param bodyNote Optional [CrossModalBodyNote] reported by the athlete.
     * @param zone2FloorBpm Configured Zone 2 floor BPM.
     * @param zone2CeilingBpm Configured Zone 2 ceiling BPM.
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     */
    fun resolvePreRunBriefing(
        autoCue: NextRunFocusCue?,
        coachCue: NextRunFocusCue?,
        latestQualifyingRun: AnalyzedRun?,
        fatigueWarning: LowerBodyFatigueWarning?,
        bodyNote: CrossModalBodyNote?,
        zone2FloorBpm: Int,
        zone2CeilingBpm: Int,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): PreRunBriefing {
        val activeCoachCue = resolveFreshCoachCue(coachCue, latestQualifyingRun)
        val activeCue = activeCoachCue ?: autoCue
        val activeBodyNote = bodyNote?.takeIf { note -> note.expiresAtEpochMillis > nowEpochMillis }
        val bodyNoteCap = activeBodyNote
            ?.takeIf { note -> note.suggestedRunCapDeltaBpm < 0 }
            ?.let { note -> (zone2CeilingBpm + note.suggestedRunCapDeltaBpm).coerceAtLeast(zone2FloorBpm) }

        val effectiveCap = listOfNotNull(
            zone2CeilingBpm,
            fatigueWarning?.suggestedRecoveryCeilingBpm,
            activeCue?.wholeRunCapBpm,
            bodyNoteCap,
        ).minOrNull()?.coerceAtLeast(zone2FloorBpm) ?: zone2CeilingBpm

        val capReasonLine = resolveCapReasonLine(
            effectiveCap = effectiveCap,
            zone2FloorBpm = zone2FloorBpm,
            zone2CeilingBpm = zone2CeilingBpm,
            fatigueWarning = fatigueWarning,
            activeBodyNote = activeBodyNote,
            activeCue = activeCue,
        )
        val sourceBadge = when {
            activeCoachCue != null -> "Coach cue ✨"
            autoCue != null -> autoCue.sourceLabel
            else -> "Zone 2 target"
        }
        return PreRunBriefing(
            wholeRunCapBpm = effectiveCap,
            capReasonLine = capReasonLine,
            sourceBadge = sourceBadge,
            openingPaceChip = activeCue?.openingPaceChip ?: "Open Km 1–2 easy Z2",
            durabilityGoalChip = activeCue?.durabilityGoalChip ?: "Stay steady in $zone2FloorBpm–$effectiveCap BPM",
            summaryLine = activeCue?.summaryLine
                ?: "Keep early kilometers relaxed so heart rate settles inside Zone 2.",
            bodyNoteLabel = activeBodyNote?.note,
            isPeakSoreness = fatigueWarning?.isPeakSorenessWindow == true,
            sourceSessionId = activeCue?.sourceSessionId,
            isCoachUpgraded = activeCoachCue != null,
        )
    }

    /**
     * Finds the newest run lasting at least 15 minutes within the trailing 7 days.
     */
    private fun findLatestQualifyingRun(
        runs: List<AnalyzedRun>,
        nowEpochMillis: Long,
    ): AnalyzedRun? = runs
        .filter { run ->
            val ageMillis = nowEpochMillis - run.startTimeEpochMillis
            run.durationSeconds >= MIN_QUALIFYING_RUN_SECONDS && ageMillis in 0L..SEVEN_DAYS_MILLIS
        }
        .maxByOrNull(AnalyzedRun::startTimeEpochMillis)

    /**
     * Preserves [coachCue] when it matches the newest qualifying run or was authored/accepted at or
     * after [latestQualifyingRun] started (e.g., accepted from a post-lift Strength Coach turn).
     */
    private fun resolveFreshCoachCue(
        coachCue: NextRunFocusCue?,
        latestQualifyingRun: AnalyzedRun?,
    ): NextRunFocusCue? {
        if (coachCue == null) return null
        if (latestQualifyingRun == null) return coachCue
        val matchesLatestRun = coachCue.sourceSessionId == latestQualifyingRun.sessionId
        val createdAtOrAfterLatestRun = coachCue.createdAtEpochMillis >= latestQualifyingRun.startTimeEpochMillis
        return if (matchesLatestRun || createdAtOrAfterLatestRun) coachCue else null
    }

    /**
     * Builds the Km 1–2 opening pace chip, slowing slightly when drift or walk breaks occurred.
     */
    private fun buildOpeningPaceChip(run: AnalyzedRun): String {
        val openingSplitsPace = run.splits
            .take(2)
            .mapNotNull { split -> split.paceSecondsPerKm }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.toInt()
        val basePace = openingSplitsPace ?: run.avgPaceSecondsPerKm ?: return "Open Km 1–2 relaxed"
        val driftHigh = (run.cardiacDrift?.driftPercent ?: 0.0) >= HIGH_DRIFT_THRESHOLD_PERCENT
        val hadWalkBreaks = (run.runWalkDurability?.walkBreaksCount ?: 0) > 0
        val targetPace = if (driftHigh || hadWalkBreaks) basePace + OPENING_PACE_SLOWDOWN_SECONDS else basePace
        return "Open Km 1–2 ~${formatCompactPace(targetPace)}"
    }

    /**
     * Builds a concrete continuous-running durability goal chip from run-walk telemetry or Z2 streak.
     */
    private fun buildDurabilityGoalChip(
        run: AnalyzedRun,
        runningStage: RunningStage,
    ): String {
        val durability = run.runWalkDurability
        if (durability != null) {
            return if (durability.isContinuousRun) {
                val nextTargetMin = ((run.durationSeconds / SECONDS_PER_MINUTE).toInt() + MIN_CONTINUOUS_PROGRESS_MINUTES)
                    .coerceAtLeast(MIN_DURABILITY_MINUTES)
                "Goal: ${nextTargetMin}m continuous"
            } else {
                val beforeWalkMin = (durability.continuousRunBeforeFirstWalkSeconds / SECONDS_PER_MINUTE)
                    .toInt()
                    .coerceAtLeast(1)
                "Goal: ${beforeWalkMin + MIN_CONTINUOUS_PROGRESS_MINUTES}m before walk"
            }
        }
        val z2Min = (run.longestContinuousZone2Seconds / SECONDS_PER_MINUTE).toInt().coerceAtLeast(10)
        return if (runningStage == RunningStage.NRC_PLAN_LOG) {
            "Goal: ${run.zoneBreakdown.inZone2Percent.coerceAtLeast(75)}% in Z2"
        } else {
            "Goal: ${z2Min + MIN_CONTINUOUS_PROGRESS_MINUTES}m in Zone 2"
        }
    }

    /**
     * Computes a protective whole-run HR cap when severe drift or frequent over-zone surges occurred.
     */
    private fun resolveAutoWholeRunCapBpm(
        run: AnalyzedRun,
        zone2FloorBpm: Int,
        zone2CeilingBpm: Int,
    ): Int {
        val severeDrift = (run.cardiacDrift?.driftPercent ?: 0.0) >= SEVERE_DRIFT_THRESHOLD_PERCENT
        val frequentWalks = (run.runWalkDurability?.walkBreaksCount ?: 0) >= 2
        val aboveZoneHigh = run.zoneBreakdown.aboveZonePercent > HIGH_ABOVE_ZONE_PERCENT
        return if (severeDrift || frequentWalks || aboveZoneHigh) {
            (zone2CeilingBpm - HIGH_DRIFT_CAP_REDUCTION_BPM).coerceAtLeast(zone2FloorBpm + HIGH_DRIFT_CAP_REDUCTION_BPM)
        } else {
            zone2CeilingBpm
        }
    }

    /**
     * Builds a concise one-line rationale from the latest run's drift and durability signals.
     */
    private fun buildAutoSummaryLine(run: AnalyzedRun): String {
        val drift = run.cardiacDrift?.driftPercent
        val walks = run.runWalkDurability?.walkBreaksCount ?: 0
        return when {
            walks > 0 -> "Ease opening Km 1–2 pace to extend continuous Zone 2 running before your first walk break."
            drift != null && drift >= HIGH_DRIFT_THRESHOLD_PERCENT ->
                "Cardiac drift reached ${RunFormatters.formatDriftPercent(drift)} — start controlled to keep HR flat."
            else -> "Strong aerobic control last run; nudge continuous Zone 2 minutes upward safely."
        }
    }

    /**
     * Selects the single clearest `why:` line explaining the reconciled [effectiveCap].
     */
    private fun resolveCapReasonLine(
        effectiveCap: Int,
        zone2FloorBpm: Int,
        zone2CeilingBpm: Int,
        fatigueWarning: LowerBodyFatigueWarning?,
        activeBodyNote: CrossModalBodyNote?,
        activeCue: NextRunFocusCue?,
    ): String {
        if (fatigueWarning != null &&
            (fatigueWarning.isPeakSorenessWindow || fatigueWarning.suggestedRecoveryCeilingBpm <= effectiveCap)
        ) {
            val reEntryNote = if (fatigueWarning.isExtendedReEntryWindow) " (re-entry peak)" else ""
            val coachCapNote = if (effectiveCap < fatigueWarning.suggestedRecoveryCeilingBpm) {
                " · Coach ≤ $effectiveCap BPM"
            } else {
                ""
            }
            return "${fatigueWarning.triggerWorkoutTitle} ${fatigueWarning.hoursSinceLift}h ago$reEntryNote$coachCapNote"
        }
        if (activeBodyNote != null && activeBodyNote.suggestedRunCapDeltaBpm < 0) {
            return activeBodyNote.note
        }
        if (activeCue?.wholeRunCapBpm != null && activeCue.wholeRunCapBpm < zone2CeilingBpm) {
            val cleanSourceLabel = activeCue.sourceLabel.replace("✨", "").trim()
            return "Pacing buffer from $cleanSourceLabel"
        }
        return "Zone 2 window ($zone2FloorBpm–$zone2CeilingBpm BPM)"
    }

    /**
     * Formats pace seconds per kilometer compactly as `"7:55/km"`.
     */
    private fun formatCompactPace(paceSecondsPerKm: Int): String {
        val minutes = paceSecondsPerKm / SECONDS_PER_MINUTE
        val seconds = paceSecondsPerKm % SECONDS_PER_MINUTE
        return String.format(Locale.US, "%d:%02d/km", minutes, seconds)
    }
}
