package com.ravi.fit.domain.strength

import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin sports-science strength formulas covering Epley 1RM estimation, `RIR 0` fatigue
 * autoregulation detection, ghost set formatting, and [StrengthCoachContext] assembly.
 */
object StrengthMetrics {
    /** Standard Epley 1RM divisor (`weight × (1 + reps / 30)`). */
    const val EPLEY_REPS_DIVISOR: Double = 30.0

    /** Maximum repetition count where Epley 1RM estimation remains physiologically meaningful. */
    const val MAX_EPLEY_REPS: Int = 20

    /** Minimum valid Reps-in-Reserve value (`0` = muscular/technical failure). */
    const val MIN_RIR: Int = 0

    /** Maximum selectable Reps-in-Reserve value (`4+` reps in tank). */
    const val MAX_RIR: Int = 4

    /** Default productive working-set RIR target (`2`). */
    const val DEFAULT_WORKING_RIR: Int = 2

    private const val SINGLE_REP: Int = 1
    private const val FRACTION_EPSILON: Double = 0.01

    /**
     * Computes the Epley estimated one-rep max (`weightLbs * (1 + reps / 30.0)`) for non-timed,
     * non-warmup, non-assisted weighted sets in `1..20` reps, returning [weightLbs] directly for
     * a `1`-rep set or `null` when inapplicable (including [SetType.WARMUP] and assisted counterweight sets).
     *
     * @param weightLbs External load lifted in pounds.
     * @param repsOrSeconds Completed or target repetitions.
     * @param isTimedSet Whether the set measures seconds rather than repetitions.
     * @param setType Classification tag of the set; warm-up sets never emit a 1RM estimate.
     * @param isAssistedMovement `true` when [weightLbs] represents machine counterweight assistance.
     */
    fun computeEpleyOneRepMaxLbs(
        weightLbs: Double,
        repsOrSeconds: Int,
        isTimedSet: Boolean,
        setType: SetType = SetType.WORKING,
        isAssistedMovement: Boolean = false,
    ): Double? {
        if (isAssistedMovement || setType == SetType.WARMUP) return null
        if (isTimedSet || !weightLbs.isFinite() || weightLbs <= 0.0) return null
        if (repsOrSeconds !in SINGLE_REP..MAX_EPLEY_REPS) return null
        if (repsOrSeconds == SINGLE_REP) return weightLbs
        return weightLbs * (1.0 + (repsOrSeconds.toDouble() / EPLEY_REPS_DIVISOR))
    }

    /**
     * Evaluates whether an exercise should display a non-intrusive CNS/local fatigue hint because
     * the athlete logged `RIR 0` on an early Top or Working set while subsequent working sets
     * remain uncompleted.
     *
     * @param sets Ordered [LoggedStrengthSet] rows belonging to a single exercise.
     */
    fun shouldShowEarlyRirZeroHint(sets: List<LoggedStrengthSet>): Boolean {
        val workingSets = sets.filter { set -> set.setType != SetType.WARMUP && !set.isTimedSet }
        if (workingSets.size <= SINGLE_REP) return false
        val firstRirZeroIndex = workingSets.indexOfFirst { set -> set.isCompleted && set.rir == MIN_RIR }
        if (firstRirZeroIndex < 0) return false
        return workingSets.drop(firstRirZeroIndex + 1).any { remaining -> !remaining.isCompleted }
    }

    /**
     * Formats a previous-session best/last set into a concise ghost hint (`"Last: 185 lb × 5 @ RIR 2"`
     * or `"Last: BW × 8 @ RIR 1"` or `"Last: 45s"`).
     *
     * @param weightLbs Logged load in pounds (`0.0` for bodyweight).
     * @param repsOrSeconds Logged repetitions or duration in seconds.
     * @param isTimedSet Whether [repsOrSeconds] represents seconds.
     * @param rir Optional logged RIR (`0..4`).
     */
    fun formatGhostPerformance(
        weightLbs: Double,
        repsOrSeconds: Int,
        isTimedSet: Boolean,
        rir: Int?,
    ): String {
        if (isTimedSet) {
            val loadPrefix = if (weightLbs > 0.0) "${formatWeightLabel(weightLbs)} lb • " else ""
            return "Last: $loadPrefix${repsOrSeconds}s"
        }
        val loadPart = if (weightLbs > 0.0) "${formatWeightLabel(weightLbs)} lb" else "BW"
        val rirPart = rir?.let { value -> " @ RIR $value" }.orEmpty()
        return "Last: $loadPart × $repsOrSeconds$rirPart"
    }

    /**
     * Formats [weightLbs] cleanly without trailing `.0` (`185` for `185.0`, `187.5` for `187.5`).
     *
     * @param weightLbs Non-negative weight in pounds.
     */
    fun formatWeightLabel(weightLbs: Double): String {
        val safeWeight = weightLbs.coerceAtLeast(0.0)
        val nearestInt = safeWeight.toInt()
        return if (abs(safeWeight - nearestInt.toDouble()) < FRACTION_EPSILON) {
            nearestInt.toString()
        } else {
            String.format(Locale.US, "%.1f", safeWeight)
        }
    }

    /**
     * Computes total external tonnage (`sum(weightLbs * reps)`) across completed non-timed sets,
     * excluding assisted counterweight movements (where weight represents machine assistance).
     *
     * @param groups Exercise groups from a workout session.
     */
    fun computeCompletedVolumeLbs(groups: List<ActiveExerciseGroup>): Double =
        groups
            .filterNot { group -> StrengthContinuityEngine.isAssistedMovement(group.exerciseId, group.exerciseName) }
            .flatMap { group -> group.sets }
            .filter { set -> set.isCompleted && !set.isTimedSet && set.weightLbs > 0.0 && set.repsOrSeconds > 0 }
            .sumOf { set -> set.weightLbs * set.repsOrSeconds }

    /**
     * Converts completed sets in [groups] into a structured [StrengthCoachContext] so the Cloud
     * Gemini Performance Coach analyzes exact loads, RIR distribution, Epley 1RMs, and leg fatigue.
     *
     * @param sessionId Unique workout session ID.
     * @param title Template/workout display title.
     * @param isTimedCircuit Whether the session was a timed circuit.
     * @param durationSeconds Total workout duration in seconds.
     * @param groups Exercise groups containing completed sets and ghost references.
     * @param notes Athlete post-workout notes.
     * @param athleteProfileSummary Persisted athlete goal summary from Settings.
     */
    fun buildCompletedStrengthCoachContext(
        sessionId: String,
        title: String,
        isTimedCircuit: Boolean,
        durationSeconds: Long,
        groups: List<ActiveExerciseGroup>,
        notes: String,
        athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    ): StrengthCoachContext {
        val exerciseSummaries = buildExerciseCoachSummaries(groups)
        val hasHeavyLowerBody = groups.any { group ->
            group.movementPattern.isHeavyLowerBody && group.sets.any(LoggedStrengthSet::isCompleted)
        }
        val runHint = if (hasHeavyLowerBody) {
            "Lower-body Squat/Hinge volume completed — advise Zone 2 recovery ceiling (-5 BPM) for runs within 24–36h."
        } else {
            null
        }
        return StrengthCoachContext(
            sessionId = sessionId,
            templateTitle = title,
            durationSeconds = durationSeconds,
            exercises = exerciseSummaries,
            isTimedCircuit = isTimedCircuit,
            athleteNotes = notes,
            hoursUntilNextRunHint = runHint,
            athleteProfileSummary = athleteProfileSummary,
        )
    }

    /**
     * Maps completed sets in [groups] into [StrengthExerciseCoachSummary] records for LLM analysis.
     *
     * @param groups Exercise groups from a finished workout session.
     */
    private fun buildExerciseCoachSummaries(
        groups: List<ActiveExerciseGroup>,
    ): List<StrengthExerciseCoachSummary> = groups.mapNotNull { group ->
        val completedSets = group.sets.filter(LoggedStrengthSet::isCompleted)
        if (completedSets.isEmpty()) return@mapNotNull null
        StrengthExerciseCoachSummary(
            exerciseName = group.exerciseName,
            movementPattern = group.movementPattern.displayLabel,
            previousBestSummary = group.ghostLastPerformance,
            sets = completedSets.mapIndexed { idx, set ->
                StrengthSetCoachSummary(
                    setNumber = idx + SINGLE_REP,
                    setTypeLabel = set.setType.displayLabel,
                    weightLbs = set.weightLbs,
                    repsOrSeconds = set.repsOrSeconds,
                    rir = set.rir,
                    estimatedOneRepMaxLbs = set.estimatedOneRepMaxLbs,
                    isTimedSet = set.isTimedSet,
                )
            },
            exerciseId = group.exerciseId,
        )
    }
}
