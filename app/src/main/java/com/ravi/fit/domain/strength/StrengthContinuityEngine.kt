package com.ravi.fit.domain.strength

import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin strength continuity, layoff-tier, assisted-load inversion, and `0ms` offline-first
 * workout tailoring engine supporting set-by-set same-template memory.
 */
object StrengthContinuityEngine {
    /** Upper inclusive bound (`10` days) for normal continuity without layoff deloading. */
    const val NORMAL_MAX_DAYS: Int = 10

    /** Upper inclusive bound (`20` days) for `11–20d` re-entry deloading (`~-7.5%`). */
    const val RE_ENTRY_MAX_DAYS: Int = 20

    /** Cross-template recency window (`7` days) softening layoff severity by one tier. */
    const val CROSS_TEMPLATE_RECENCY_DAYS: Int = 7

    private const val MILLIS_PER_DAY: Long = 86_400_000L
    private const val WEIGHT_STEP_LBS: Double = 2.5
    private const val WARMUP_LOAD_RATIO: Double = 0.70
    private const val BACKOFF_DEFAULT_RATIO: Double = 0.875
    private const val RE_ENTRY_LOAD_FACTOR: Double = 0.925
    private const val RAMP_BACK_LOAD_FACTOR: Double = 0.875
    private const val SORE_LOWER_BODY_FACTOR: Double = 0.90
    private const val ASSISTED_RE_ENTRY_COUNTERWEIGHT_LBS: Double = 5.0
    private const val ASSISTED_RAMP_BACK_COUNTERWEIGHT_LBS: Double = 10.0
    private const val PROGRESSION_STEP_LBS: Double = 2.5
    private const val MIN_PROGRESSION_RIR: Int = 2
    private const val RE_ENTRY_TARGET_RIR: Int = 3
    private const val MIN_WORKING_SETS_ON_RAMP_BACK: Int = 1
    private const val EXPRESS_MAX_ACCESSORY_SETS: Int = 2
    private const val EXPRESS_MIN_CIRCUIT_ROUNDS: Int = 2
    private const val MIN_CIRCUIT_WORK_SECONDS: Int = 30
    private const val MIN_CIRCUIT_TRANSITION_SECONDS: Int = 15
    private const val MIN_CIRCUIT_REST_SECONDS: Int = 45
    private const val SECONDS_PER_MINUTE: Double = 60.0
    private const val CORE_FINISHER_SECONDS_PER_STATION: Int = 20
    private const val CORE_FINISHER_MAX_STATIONS: Int = 4

    /**
     * Lightweight completed-set snapshot used for both Room-backed and domain-summary history lookups.
     *
     * @property setType Assigned [SetType] (`WARMUP`, `TOP`, `WORKING`).
     * @property weightLbs Logged load in pounds.
     * @property repsOrSeconds Completed reps or seconds.
     * @property isTimedSet `true` when [repsOrSeconds] represents seconds.
     * @property loggedRir Athlete-rated RIR (`0..4`), or `null` if unrated.
     */
    data class PriorLoggedSet(
        val setType: SetType,
        val weightLbs: Double,
        val repsOrSeconds: Int,
        val isTimedSet: Boolean,
        val loggedRir: Int?,
    )

    /**
     * Lightweight exercise history block extracted from a completed strength session.
     *
     * @property exerciseId Canonical exercise identifier (may be blank when adapted from coach summary).
     * @property exerciseName Exercise display name.
     * @property movementPattern Biomechanical [MovementPattern].
     * @property sets Completed [PriorLoggedSet] rows in execution order.
     */
    data class PriorSessionExercise(
        val exerciseId: String,
        val exerciseName: String,
        val movementPattern: MovementPattern,
        val sets: List<PriorLoggedSet>,
    )

    /**
     * Lightweight completed workout record decoupling continuity calculations from Room entities.
     *
     * @property sessionId Completed session identifier.
     * @property sourceTemplateId Source [WorkoutTemplate] identifier.
     * @property completedAtEpochMillis UTC completion timestamp in milliseconds.
     * @property isTimedCircuit Whether the session was a timed circuit.
     * @property exercises Completed exercise blocks inside the session.
     */
    data class PriorSessionRecord(
        val sessionId: String,
        val sourceTemplateId: String,
        val completedAtEpochMillis: Long,
        val isTimedCircuit: Boolean,
        val exercises: List<PriorSessionExercise>,
    )

    /**
     * Converts domain [CompletedStrengthWorkoutSummary] entries into [PriorSessionRecord] snapshots.
     *
     * @param summaries Completed strength workout summaries ordered newest first (or unsorted).
     */
    fun fromCompletedSummaries(
        summaries: List<CompletedStrengthWorkoutSummary>,
    ): List<PriorSessionRecord> = summaries.map { summary ->
        PriorSessionRecord(
            sessionId = summary.sessionId,
            sourceTemplateId = summary.sourceTemplateId,
            completedAtEpochMillis = summary.completedAtEpochMillis,
            isTimedCircuit = summary.isTimedCircuit,
            exercises = summary.coachContext.exercises.map { ex ->
                PriorSessionExercise(
                    exerciseId = "",
                    exerciseName = ex.exerciseName,
                    movementPattern = parseMovementPatternLabel(ex.movementPattern),
                    sets = ex.sets.map { set ->
                        PriorLoggedSet(
                            setType = parseSetTypeLabel(set.setTypeLabel),
                            weightLbs = set.weightLbs,
                            repsOrSeconds = set.repsOrSeconds,
                            isTimedSet = summary.isTimedCircuit,
                            loggedRir = set.rir,
                        )
                    },
                )
            },
        )
    }

    /**
     * Returns `true` for assisted counterweight machines (e.g., Assisted Pull-ups) where adding
     * counterweight makes the movement easier.
     *
     * @param exerciseId Canonical exercise slug.
     * @param exerciseName Optional exercise display name.
     */
    fun isAssistedMovement(
        exerciseId: String,
        exerciseName: String = "",
    ): Boolean = exerciseId.contains("assisted", ignoreCase = true) ||
        exerciseName.contains("assisted", ignoreCase = true)

    /**
     * Rounds [weightLbs] to the nearest `2.5 lb` micro-loading increment, clamped `>= 0.0`.
     *
     * @param weightLbs Raw load in pounds.
     */
    fun roundToTwoPointFive(weightLbs: Double): Double {
        if (!weightLbs.isFinite() || weightLbs <= 0.0) return 0.0
        return (weightLbs / WEIGHT_STEP_LBS).roundToInt() * WEIGHT_STEP_LBS
    }

    /**
     * Evaluates the effective [LayoffTier] from [daysSinceSameTemplate], softening by one tier when
     * [daysSinceSameMovementPattern] is `<= 7` days from another template.
     *
     * @param daysSinceSameTemplate Elapsed days since this exact template was completed, or `null`.
     * @param daysSinceSameMovementPattern Elapsed days since the primary movement pattern was trained elsewhere, or `null`.
     */
    fun computeEffectiveLayoffTier(
        daysSinceSameTemplate: Int?,
        daysSinceSameMovementPattern: Int?,
    ): LayoffTier {
        if (daysSinceSameTemplate == null) return LayoffTier.NORMAL_1_10D
        val baseTier = when {
            daysSinceSameTemplate <= NORMAL_MAX_DAYS -> LayoffTier.NORMAL_1_10D
            daysSinceSameTemplate <= RE_ENTRY_MAX_DAYS -> LayoffTier.RE_ENTRY_11_20D
            else -> LayoffTier.RAMP_BACK_21D_PLUS
        }
        val trainedPatternRecently = daysSinceSameMovementPattern != null &&
            daysSinceSameMovementPattern <= CROSS_TEMPLATE_RECENCY_DAYS
        if (!trainedPatternRecently) return baseTier
        return when (baseTier) {
            LayoffTier.RAMP_BACK_21D_PLUS -> LayoffTier.RE_ENTRY_11_20D
            LayoffTier.RE_ENTRY_11_20D -> LayoffTier.NORMAL_1_10D
            LayoffTier.NORMAL_1_10D -> LayoffTier.NORMAL_1_10D
        }
    }

    /**
     * Computes [TemplateContinuityStatus] for a Strength Hub or Today card, including a ready-to-run
     * safe default [TailoredWorkoutPlan].
     *
     * @param template Target master [WorkoutTemplate].
     * @param completedSessions Completed workout summaries across all templates.
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     * @param nextStrengthFocus Optional persisted Coach next-lift cue for [template].
     * @param bodyNote Optional active 7-day cross-modal body note.
     */
    fun evaluateTemplateStatus(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
    ): TemplateContinuityStatus {
        val records = fromCompletedSummaries(completedSessions)
        val sameTemplate = records
            .filter { it.sourceTemplateId == template.templateId }
            .maxByOrNull(PriorSessionRecord::completedAtEpochMillis)
        val daysSinceSame = sameTemplate?.let { rec ->
            ((nowEpochMillis - rec.completedAtEpochMillis) / MILLIS_PER_DAY).toInt().coerceAtLeast(0)
        }
        val daysSincePattern = findCrossTemplatePatternGapDays(template, records, nowEpochMillis)
        val tier = computeEffectiveLayoffTier(daysSinceSame, daysSincePattern)
        val defaultPlan = buildTailoredPlanFromRecords(
            template = template,
            records = records,
            legsReadiness = LegsReadiness.NORMAL,
            timeBudget = TimeBudget.FULL,
            nowEpochMillis = nowEpochMillis,
            nextStrengthFocus = nextStrengthFocus,
            bodyNote = bodyNote,
        )
        val badgeLabel = buildStatusBadgeLabel(tier, daysSinceSame)
        val lastSummaryLine = buildStatusSummaryLine(template, sameTemplate, nextStrengthFocus)
        return TemplateContinuityStatus(
            templateId = template.templateId,
            layoffTier = tier,
            daysSinceSameTemplate = daysSinceSame,
            badgeLabel = badgeLabel,
            lastSummaryLine = lastSummaryLine,
            defaultSafePlan = defaultPlan,
        )
    }

    /**
     * Builds a `0ms` deterministic [TailoredWorkoutPlan] for [template] given [legsReadiness] and [timeBudget].
     *
     * @param template Source [WorkoutTemplate].
     * @param completedSessions Completed workout summaries providing same-template and cross-template history.
     * @param legsReadiness Athlete's selected [LegsReadiness].
     * @param timeBudget Athlete's selected [TimeBudget].
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     * @param nextStrengthFocus Optional persisted Coach cue for this template.
     * @param bodyNote Optional active 7-day cross-modal body note.
     */
    fun buildTailoredPlan(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        legsReadiness: LegsReadiness = LegsReadiness.NORMAL,
        timeBudget: TimeBudget = TimeBudget.FULL,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
    ): TailoredWorkoutPlan = buildTailoredPlanFromRecords(
        template = template,
        records = fromCompletedSummaries(completedSessions),
        legsReadiness = legsReadiness,
        timeBudget = timeBudget,
        nowEpochMillis = nowEpochMillis,
        nextStrengthFocus = nextStrengthFocus,
        bodyNote = bodyNote,
    )

    /**
     * Generates all 4 readiness/time variants (`fresh`, `normal`, `sore`, `express30`) synchronously
     * for instant UI switching and optional single-call Gemini enhancement.
     */
    fun buildAllTailoredVariants(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
    ): Map<String, TailoredWorkoutPlan> = mapOf(
        TailoredVariantsBundle.KEY_FRESH to buildTailoredPlan(
            template, completedSessions, LegsReadiness.FRESH, TimeBudget.FULL, nowEpochMillis, nextStrengthFocus, bodyNote,
        ),
        TailoredVariantsBundle.KEY_NORMAL to buildTailoredPlan(
            template, completedSessions, LegsReadiness.NORMAL, TimeBudget.FULL, nowEpochMillis, nextStrengthFocus, bodyNote,
        ),
        TailoredVariantsBundle.KEY_SORE to buildTailoredPlan(
            template, completedSessions, LegsReadiness.SORE_PROTECT_RUN, TimeBudget.FULL, nowEpochMillis, nextStrengthFocus, bodyNote,
        ),
        TailoredVariantsBundle.KEY_EXPRESS_30M to buildTailoredPlan(
            template, completedSessions, LegsReadiness.NORMAL, TimeBudget.EXPRESS_30M, nowEpochMillis, nextStrengthFocus, bodyNote,
        ),
    )

    /**
     * Builds initial prescribed sets per template slot for `startSessionFromTemplate` using exact
     * same-template set-by-set memory when a prior completed session exists, or slot defaults on
     * a never-logged template.
     *
     * @param template Target master [WorkoutTemplate].
     * @param priorSameTemplateRecord Latest completed [PriorSessionRecord] for `template.templateId`, or `null`.
     */
    fun buildInitialPrescribedSetsForTemplate(
        template: WorkoutTemplate,
        priorSameTemplateRecord: PriorSessionRecord?,
    ): List<List<PrescribedSetSpec>> {
        if (priorSameTemplateRecord == null) {
            return template.slots.map { slot -> buildFreshTemplateDefaultSets(slot) }
        }
        return template.slots.map { slot ->
            val priorExercise = findMatchingPriorExercise(slot, priorSameTemplateRecord)
            prescribeSlotSets(
                slot = slot,
                slotIndex = 0,
                priorExercise = priorExercise,
                layoffTier = LayoffTier.NORMAL_1_10D,
                legsReadiness = LegsReadiness.NORMAL,
                timeBudget = TimeBudget.FULL,
                workSecondsOverride = template.workSeconds,
            )
        }
    }

    /**
     * Formats a concise before/after summary string for a [TailoredExerciseDiff] row.
     *
     * @param previousTopWeightLbs Prior top/working load in pounds, or `null` when unavailable.
     * @param prescribedSets Prescribed set rows for this exercise.
     * @param isAssistedMovement `true` when counterweight assistance applies.
     */
    fun formatExerciseDiffSummary(
        previousTopWeightLbs: Double?,
        prescribedSets: List<PrescribedSetSpec>,
        isAssistedMovement: Boolean,
    ): String {
        val firstSet = prescribedSets.firstOrNull() ?: return ""
        if (firstSet.isTimedSet) {
            return if (firstSet.weightLbs > 0.0) {
                "${StrengthMetrics.formatWeightLabel(firstSet.weightLbs)} lb · ${firstSet.repsOrSeconds}s × ${prescribedSets.size}"
            } else {
                "${firstSet.repsOrSeconds}s × ${prescribedSets.size}"
            }
        }
        val focusSet = prescribedSets.firstOrNull { it.setType == SetType.TOP }
            ?: prescribedSets.firstOrNull { it.setType != SetType.WARMUP }
            ?: firstSet
        if (focusSet.weightLbs <= 0.0) {
            return "BW × ${focusSet.repsOrSeconds} (${prescribedSets.size} sets)"
        }
        val targetLabel = "${StrengthMetrics.formatWeightLabel(focusSet.weightLbs)} lb × ${focusSet.repsOrSeconds}"
        if (previousTopWeightLbs == null || previousTopWeightLbs <= 0.0 ||
            abs(previousTopWeightLbs - focusSet.weightLbs) < 0.1
        ) {
            val assistTag = if (isAssistedMovement) " assist" else ""
            return "$targetLabel$assistTag"
        }
        val deltaPercent = (((focusSet.weightLbs - previousTopWeightLbs) / previousTopWeightLbs) * 100.0).roundToInt()
        val sign = if (deltaPercent > 0) "+" else ""
        val assistSuffix = if (isAssistedMovement) " assist" else ""
        return "${StrengthMetrics.formatWeightLabel(previousTopWeightLbs)} → $targetLabel ($sign$deltaPercent%$assistSuffix)"
    }

    /**
     * Internal core tailoring pipeline operating on [PriorSessionRecord] lists.
     */
    private fun buildTailoredPlanFromRecords(
        template: WorkoutTemplate,
        records: List<PriorSessionRecord>,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        nowEpochMillis: Long,
        nextStrengthFocus: NextStrengthFocusCue?,
        bodyNote: CrossModalBodyNote?,
    ): TailoredWorkoutPlan {
        val sameTemplate = records
            .filter { it.sourceTemplateId == template.templateId }
            .maxByOrNull(PriorSessionRecord::completedAtEpochMillis)
        val daysSinceSame = sameTemplate?.let { rec ->
            ((nowEpochMillis - rec.completedAtEpochMillis) / MILLIS_PER_DAY).toInt().coerceAtLeast(0)
        }
        val daysSincePattern = findCrossTemplatePatternGapDays(template, records, nowEpochMillis)
        val layoffTier = computeEffectiveLayoffTier(daysSinceSame, daysSincePattern)
        val circuitSpec = if (template.isTimedCircuit) {
            buildCircuitSpec(template, layoffTier, legsReadiness, timeBudget)
        } else {
            null
        }
        val exerciseDiffs = template.slots.mapIndexed { slotIndex, slot ->
            val priorExercise = sameTemplate?.let { rec -> findMatchingPriorExercise(slot, rec) }
            buildExerciseDiff(
                slotIndex = slotIndex,
                slot = slot,
                priorExercise = priorExercise,
                layoffTier = layoffTier,
                legsReadiness = legsReadiness,
                timeBudget = timeBudget,
                circuitSpec = circuitSpec,
            )
        }
        val activeNote = bodyNote?.takeIf { it.expiresAtEpochMillis > nowEpochMillis }
        return TailoredWorkoutPlan(
            templateId = template.templateId,
            templateTitle = template.title,
            isTimedCircuit = template.isTimedCircuit,
            layoffTier = layoffTier,
            daysSinceSameTemplate = daysSinceSame,
            contextPillText = buildContextPillText(template, layoffTier, daysSinceSame, timeBudget),
            rationale = buildRationale(layoffTier, legsReadiness, timeBudget, nextStrengthFocus, activeNote),
            focusBadge = buildFocusBadge(layoffTier, legsReadiness, timeBudget),
            legsReadiness = legsReadiness,
            timeBudget = timeBudget,
            exerciseDiffs = exerciseDiffs,
            circuitSpec = circuitSpec,
            isCoachRefined = false,
        )
    }

    /**
     * Builds one [TailoredExerciseDiff] combining same-template memory, layoff tier, and readiness.
     */
    private fun buildExerciseDiff(
        slotIndex: Int,
        slot: TemplateExerciseSlot,
        priorExercise: PriorSessionExercise?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        circuitSpec: TailoredCircuitSpec?,
    ): TailoredExerciseDiff {
        val assisted = isAssistedMovement(slot.exerciseId, slot.exerciseName)
        val priorTop = resolvePriorTopWeight(priorExercise)
        val prescribedSets = prescribeSlotSets(
            slot = slot,
            slotIndex = slotIndex,
            priorExercise = priorExercise,
            layoffTier = layoffTier,
            legsReadiness = legsReadiness,
            timeBudget = timeBudget,
            workSecondsOverride = circuitSpec?.prescribedWorkSeconds ?: templateDefaultSeconds(slot),
        )
        val summary = if (circuitSpec != null && slot.isTimed && prescribedSets.firstOrNull()?.weightLbs == 0.0) {
            "${circuitSpec.prescribedWorkSeconds}s × ${circuitSpec.prescribedRounds} rounds"
        } else {
            formatExerciseDiffSummary(priorTop, prescribedSets, assisted)
        }
        return TailoredExerciseDiff(
            slotIndex = slotIndex,
            exerciseId = slot.exerciseId,
            exerciseName = slot.exerciseName,
            movementPattern = slot.movementPattern,
            isAssistedMovement = assisted,
            previousTopWeightLbs = priorTop,
            prescribedSets = prescribedSets,
            summaryBeforeAfter = summary,
        )
    }

    /**
     * Prescribes set-by-set loads, reps, and target RIRs for a single [slot].
     */
    private fun prescribeSlotSets(
        slot: TemplateExerciseSlot,
        slotIndex: Int,
        priorExercise: PriorSessionExercise?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        workSecondsOverride: Int,
    ): List<PrescribedSetSpec> {
        if (slot.isTimed) {
            return buildTimedSlotSets(slot, priorExercise, timeBudget, workSecondsOverride)
        }
        val baseCount = resolvePrescribedSetCount(slot, slotIndex, layoffTier, legsReadiness, timeBudget)
        val assisted = isAssistedMovement(slot.exerciseId, slot.exerciseName)
        val priorTopSet = findPriorTopSet(priorExercise)
        val topWeight = computePrescribedTopWeight(slot, priorTopSet, layoffTier, legsReadiness, assisted)
        val warmupWeight = if (topWeight > 0.0) roundToTwoPointFive(topWeight * WARMUP_LOAD_RATIO) else 0.0
        val workingBackoffWeight = computeWorkingBackoffWeight(
            slot = slot,
            priorExercise = priorExercise,
            topWeight = topWeight,
            layoffTier = layoffTier,
            legsReadiness = legsReadiness,
            assisted = assisted,
        )
        val targetRir = resolveTargetRir(layoffTier, legsReadiness, slot.movementPattern)
        val reps = slot.targetRepsOrSeconds.coerceAtLeast(1)
        return (1..baseCount).map { setNum ->
            val setType = resolveSlotSetType(setNum, slot.includeWarmupSet, slot.includeTopSet)
            val weight = when (setType) {
                SetType.WARMUP -> warmupWeight
                SetType.TOP -> topWeight
                SetType.WORKING -> workingBackoffWeight
            }
            PrescribedSetSpec(
                setNumber = setNum,
                setType = setType,
                weightLbs = weight,
                repsOrSeconds = reps,
                isTimedSet = false,
                targetRir = if (setType == SetType.WARMUP) null else targetRir,
            )
        }
    }

    /**
     * Generates default sets when a template has never been logged before, preserving seeded loads.
     */
    private fun buildFreshTemplateDefaultSets(slot: TemplateExerciseSlot): List<PrescribedSetSpec> {
        val count = slot.targetSets.coerceAtLeast(1)
        val reps = slot.targetRepsOrSeconds.coerceAtLeast(1)
        val weight = slot.defaultWeightLbs.coerceAtLeast(0.0)
        return (1..count).map { setNum ->
            val setType = resolveSlotSetType(setNum, slot.includeWarmupSet, slot.includeTopSet)
            PrescribedSetSpec(
                setNumber = setNum,
                setType = setType,
                weightLbs = weight,
                repsOrSeconds = reps,
                isTimedSet = slot.isTimed,
                targetRir = if (slot.isTimed || setType == SetType.WARMUP) null else StrengthMetrics.DEFAULT_WORKING_RIR,
            )
        }
    }

    /**
     * Generates timed sets for circuit stations or timed holds/carries.
     */
    private fun buildTimedSlotSets(
        slot: TemplateExerciseSlot,
        priorExercise: PriorSessionExercise?,
        timeBudget: TimeBudget,
        workSecondsOverride: Int,
    ): List<PrescribedSetSpec> {
        val baseCount = slot.targetSets.coerceAtLeast(1)
        val count = if (timeBudget == TimeBudget.EXPRESS_30M) (baseCount - 1).coerceAtLeast(1) else baseCount
        val weight = priorExercise?.sets?.firstOrNull()?.weightLbs ?: slot.defaultWeightLbs
        val seconds = if (workSecondsOverride > 0) workSecondsOverride else slot.targetRepsOrSeconds.coerceAtLeast(1)
        return (1..count).map { setNum ->
            PrescribedSetSpec(
                setNumber = setNum,
                setType = SetType.WORKING,
                weightLbs = weight.coerceAtLeast(0.0),
                repsOrSeconds = seconds,
                isTimedSet = true,
                targetRir = null,
            )
        }
    }

    /**
     * Computes top-set load with RIR-gated progression (`+2.5 lb` only when `loggedRir != null && loggedRir >= 2`)
     * and inverted counterweight deloading for assisted movements.
     */
    private fun computePrescribedTopWeight(
        slot: TemplateExerciseSlot,
        priorTopSet: PriorLoggedSet?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        assisted: Boolean,
    ): Double {
        val baseWeight = priorTopSet?.weightLbs ?: slot.defaultWeightLbs
        if (baseWeight <= 0.0) return 0.0
        if (assisted) {
            return computeAssistedWeight(baseWeight, priorTopSet?.loggedRir, layoffTier, legsReadiness)
        }
        val layoffFactor = when (layoffTier) {
            LayoffTier.NORMAL_1_10D -> 1.0
            LayoffTier.RE_ENTRY_11_20D -> RE_ENTRY_LOAD_FACTOR
            LayoffTier.RAMP_BACK_21D_PLUS -> RAMP_BACK_LOAD_FACTOR
        }
        val sorenessFactor = if (legsReadiness == LegsReadiness.SORE_PROTECT_RUN && slot.movementPattern.isHeavyLowerBody) {
            SORE_LOWER_BODY_FACTOR
        } else {
            1.0
        }
        if (layoffFactor < 1.0 || sorenessFactor < 1.0) {
            return roundToTwoPointFive(baseWeight * layoffFactor * sorenessFactor)
        }
        val earnedProgression = priorTopSet?.loggedRir != null &&
            priorTopSet.loggedRir >= MIN_PROGRESSION_RIR &&
            (legsReadiness == LegsReadiness.FRESH || legsReadiness == LegsReadiness.NORMAL)
        val raw = if (earnedProgression) baseWeight + PROGRESSION_STEP_LBS else baseWeight
        return roundToTwoPointFive(raw)
    }

    /**
     * Computes counterweight assistance load (higher weight = easier on assisted pull-up/dip machines).
     */
    private fun computeAssistedWeight(
        baseCounterweight: Double,
        priorRir: Int?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
    ): Double {
        val deloadBonus = when (layoffTier) {
            LayoffTier.NORMAL_1_10D -> 0.0
            LayoffTier.RE_ENTRY_11_20D -> ASSISTED_RE_ENTRY_COUNTERWEIGHT_LBS
            LayoffTier.RAMP_BACK_21D_PLUS -> ASSISTED_RAMP_BACK_COUNTERWEIGHT_LBS
        }
        if (deloadBonus > 0.0) return roundToTwoPointFive(baseCounterweight + deloadBonus)
        val earnedProgression = priorRir != null && priorRir >= MIN_PROGRESSION_RIR &&
            legsReadiness != LegsReadiness.SORE_PROTECT_RUN
        val next = if (earnedProgression) (baseCounterweight - PROGRESSION_STEP_LBS).coerceAtLeast(0.0) else baseCounterweight
        return roundToTwoPointFive(next)
    }

    /**
     * Computes working back-off set weight from prior working sets or proportional to [topWeight].
     */
    private fun computeWorkingBackoffWeight(
        slot: TemplateExerciseSlot,
        priorExercise: PriorSessionExercise?,
        topWeight: Double,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        assisted: Boolean,
    ): Double {
        val priorWorking = priorExercise?.sets?.firstOrNull { it.setType == SetType.WORKING }
        if (priorWorking == null) {
            if (!slot.includeTopSet) return topWeight
            return if (assisted) topWeight else roundToTwoPointFive(topWeight * BACKOFF_DEFAULT_RATIO)
        }
        if (assisted) {
            return computeAssistedWeight(priorWorking.weightLbs, priorWorking.loggedRir, layoffTier, legsReadiness)
        }
        val layoffFactor = when (layoffTier) {
            LayoffTier.NORMAL_1_10D -> 1.0
            LayoffTier.RE_ENTRY_11_20D -> RE_ENTRY_LOAD_FACTOR
            LayoffTier.RAMP_BACK_21D_PLUS -> RAMP_BACK_LOAD_FACTOR
        }
        val sorenessFactor = if (legsReadiness == LegsReadiness.SORE_PROTECT_RUN && slot.movementPattern.isHeavyLowerBody) {
            SORE_LOWER_BODY_FACTOR
        } else {
            1.0
        }
        return roundToTwoPointFive(priorWorking.weightLbs * layoffFactor * sorenessFactor)
    }

    /**
     * Resolves prescribed set count accounting for `21d+` ramp-back (`-1` working set) and `EXPRESS_30M`.
     */
    private fun resolvePrescribedSetCount(
        slot: TemplateExerciseSlot,
        slotIndex: Int,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
    ): Int {
        var count = slot.targetSets.coerceAtLeast(1)
        val minKeep = if (slot.includeWarmupSet) 2 else MIN_WORKING_SETS_ON_RAMP_BACK
        if (layoffTier == LayoffTier.RAMP_BACK_21D_PLUS && count > minKeep) {
            count -= 1
        }
        if (legsReadiness == LegsReadiness.SORE_PROTECT_RUN && slot.movementPattern.isHeavyLowerBody && count > minKeep) {
            count -= 1
        }
        if (timeBudget == TimeBudget.EXPRESS_30M) {
            val maxSets = if (slotIndex == 0) 3 else EXPRESS_MAX_ACCESSORY_SETS
            count = count.coerceAtMost(maxSets).coerceAtLeast(minKeep)
        }
        return count
    }

    /**
     * Resolves target RIR (`3` on re-entry/ramp-back/sore lower body, else `2`).
     */
    private fun resolveTargetRir(
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        pattern: MovementPattern,
    ): Int {
        if (layoffTier != LayoffTier.NORMAL_1_10D) return RE_ENTRY_TARGET_RIR
        if (legsReadiness == LegsReadiness.SORE_PROTECT_RUN && pattern.isHeavyLowerBody) return RE_ENTRY_TARGET_RIR
        return StrengthMetrics.DEFAULT_WORKING_RIR
    }

    /**
     * Computes interval-only [TailoredCircuitSpec] with estimated total duration in minutes.
     */
    private fun buildCircuitSpec(
        template: WorkoutTemplate,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
    ): TailoredCircuitSpec {
        val baseRounds = template.roundsCount.coerceAtLeast(1)
        val baseWork = template.workSeconds.coerceAtLeast(MIN_CIRCUIT_WORK_SECONDS)
        val rounds = when {
            timeBudget == TimeBudget.EXPRESS_30M -> (baseRounds - 1).coerceAtLeast(EXPRESS_MIN_CIRCUIT_ROUNDS)
            layoffTier == LayoffTier.RAMP_BACK_21D_PLUS -> (baseRounds - 1).coerceAtLeast(EXPRESS_MIN_CIRCUIT_ROUNDS)
            else -> baseRounds
        }
        val workSeconds = when {
            layoffTier == LayoffTier.RAMP_BACK_21D_PLUS -> (baseWork - 10).coerceAtLeast(MIN_CIRCUIT_WORK_SECONDS)
            layoffTier == LayoffTier.RE_ENTRY_11_20D || legsReadiness == LegsReadiness.SORE_PROTECT_RUN ->
                (baseWork - 5).coerceAtLeast(MIN_CIRCUIT_WORK_SECONDS)
            else -> baseWork
        }
        val transitionSeconds = if (timeBudget == TimeBudget.EXPRESS_30M) {
            (template.transitionSeconds - 10).coerceAtLeast(MIN_CIRCUIT_TRANSITION_SECONDS)
        } else {
            template.transitionSeconds
        }
        val restSeconds = if (timeBudget == TimeBudget.EXPRESS_30M) {
            (template.restSeconds - 30).coerceAtLeast(MIN_CIRCUIT_REST_SECONDS)
        } else {
            template.restSeconds
        }
        val mainStations = (template.slots.size - CORE_FINISHER_MAX_STATIONS).coerceAtLeast(1)
        val mainCycleSec = mainStations * (workSeconds + transitionSeconds)
        val totalSeconds = (rounds * mainCycleSec) +
            ((rounds - 1).coerceAtLeast(0) * restSeconds) +
            (CORE_FINISHER_MAX_STATIONS * CORE_FINISHER_SECONDS_PER_STATION)
        val estMinutes = (totalSeconds / SECONDS_PER_MINUTE).roundToInt().coerceAtLeast(1)
        return TailoredCircuitSpec(
            previousRounds = baseRounds,
            prescribedRounds = rounds,
            previousWorkSeconds = baseWork,
            prescribedWorkSeconds = workSeconds,
            prescribedTransitionSeconds = transitionSeconds,
            prescribedRestSeconds = restSeconds,
            estimatedTotalMinutes = estMinutes,
        )
    }

    /**
     * Finds the shortest gap in days since any *other* template trained [template]'s primary pattern.
     */
    private fun findCrossTemplatePatternGapDays(
        template: WorkoutTemplate,
        records: List<PriorSessionRecord>,
        nowEpochMillis: Long,
    ): Int? {
        val primaryPattern = template.slots.firstOrNull()?.movementPattern ?: return null
        val otherMatching = records
            .filter { rec ->
                rec.sourceTemplateId != template.templateId &&
                    rec.exercises.any { ex -> ex.movementPattern == primaryPattern }
            }
            .maxByOrNull(PriorSessionRecord::completedAtEpochMillis)
            ?: return null
        return ((nowEpochMillis - otherMatching.completedAtEpochMillis) / MILLIS_PER_DAY)
            .toInt()
            .coerceAtLeast(0)
    }

    private fun findMatchingPriorExercise(
        slot: TemplateExerciseSlot,
        record: PriorSessionRecord,
    ): PriorSessionExercise? = record.exercises.firstOrNull { ex ->
        (ex.exerciseId.isNotEmpty() && ex.exerciseId == slot.exerciseId) ||
            ex.exerciseName.equals(slot.exerciseName, ignoreCase = true)
    }

    private fun findPriorTopSet(priorExercise: PriorSessionExercise?): PriorLoggedSet? {
        val sets = priorExercise?.sets.orEmpty()
        return sets.firstOrNull { it.setType == SetType.TOP }
            ?: sets.filter { it.setType != SetType.WARMUP }.maxByOrNull(PriorLoggedSet::weightLbs)
    }

    private fun resolvePriorTopWeight(priorExercise: PriorSessionExercise?): Double? =
        findPriorTopSet(priorExercise)?.weightLbs

    private fun resolveSlotSetType(
        setNumber: Int,
        includeWarmupSet: Boolean,
        includeTopSet: Boolean,
    ): SetType {
        if (includeWarmupSet && setNumber == 1) return SetType.WARMUP
        val topNumber = if (includeWarmupSet) 2 else 1
        if (includeTopSet && setNumber == topNumber) return SetType.TOP
        return SetType.WORKING
    }

    private fun templateDefaultSeconds(slot: TemplateExerciseSlot): Int =
        slot.targetRepsOrSeconds.coerceAtLeast(1)

    private fun buildStatusBadgeLabel(
        tier: LayoffTier,
        daysSinceSame: Int?,
    ): String {
        if (daysSinceSame == null) return "New routine"
        return when (tier) {
            LayoffTier.NORMAL_1_10D -> if (daysSinceSame == 0) "Today" else "Last: ${daysSinceSame}d ago"
            LayoffTier.RE_ENTRY_11_20D -> "Re-entry · ${daysSinceSame}d ago"
            LayoffTier.RAMP_BACK_21D_PLUS -> "Ramp-back · ${daysSinceSame}d ago"
        }
    }

    private fun buildStatusSummaryLine(
        template: WorkoutTemplate,
        sameTemplate: PriorSessionRecord?,
        nextStrengthFocus: NextStrengthFocusCue?,
    ): String {
        if (nextStrengthFocus != null && nextStrengthFocus.loadAdjustmentHint.isNotBlank()) {
            return nextStrengthFocus.loadAdjustmentHint
        }
        val firstEx = sameTemplate?.exercises?.firstOrNull()
        val topSet = firstEx?.sets?.firstOrNull { it.setType == SetType.TOP }
            ?: firstEx?.sets?.firstOrNull { it.setType != SetType.WARMUP }
        if (firstEx != null && topSet != null && !topSet.isTimedSet && topSet.weightLbs > 0.0) {
            val rirPart = topSet.loggedRir?.let { " @ RIR $it" }.orEmpty()
            return "Last ${firstEx.exerciseName}: ${StrengthMetrics.formatWeightLabel(topSet.weightLbs)} lb × ${topSet.repsOrSeconds}$rirPart"
        }
        return template.focusBadge
    }

    private fun buildContextPillText(
        template: WorkoutTemplate,
        tier: LayoffTier,
        daysSinceSame: Int?,
        timeBudget: TimeBudget,
    ): String {
        val gapText = when {
            daysSinceSame == null -> "First session"
            tier == LayoffTier.RE_ENTRY_11_20D -> "${daysSinceSame}d gap · Re-entry"
            tier == LayoffTier.RAMP_BACK_21D_PLUS -> "${daysSinceSame}d gap · Ramp-back"
            else -> "${daysSinceSame}d since last ${template.title.substringBefore(" ")}"
        }
        return if (timeBudget == TimeBudget.EXPRESS_30M) "$gapText · 30m Express" else gapText
    }

    private fun buildFocusBadge(
        tier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
    ): String = when {
        timeBudget == TimeBudget.EXPRESS_30M -> "Express 30m"
        tier == LayoffTier.RAMP_BACK_21D_PLUS -> "Ramp-back"
        tier == LayoffTier.RE_ENTRY_11_20D -> "Re-entry"
        legsReadiness == LegsReadiness.SORE_PROTECT_RUN -> "Run-Safe"
        legsReadiness == LegsReadiness.FRESH -> "Fresh"
        else -> "Tailored"
    }

    private fun buildRationale(
        tier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        nextStrengthFocus: NextStrengthFocusCue?,
        activeBodyNote: CrossModalBodyNote?,
    ): String {
        val parts = mutableListOf<String>()
        when (tier) {
            LayoffTier.NORMAL_1_10D -> parts.add("Normal continuity loads anchored to your last same-template session.")
            LayoffTier.RE_ENTRY_11_20D -> parts.add("11–20d gap detected: trimmed ~7.5% at 🎯 RIR 3 to avoid delayed soreness spikes.")
            LayoffTier.RAMP_BACK_21D_PLUS -> parts.add("21d+ gap detected: trimmed ~12.5% and -1 working set at 🎯 RIR 3 for smooth re-entry.")
        }
        if (legsReadiness == LegsReadiness.SORE_PROTECT_RUN) {
            parts.add("Lower-body volume/load scaled down to protect upcoming Zone 2 runs.")
        }
        if (timeBudget == TimeBudget.EXPRESS_30M) {
            parts.add("Condensed for a ~30-minute express finish.")
        }
        if (activeBodyNote != null) {
            parts.add("Body note: ${activeBodyNote.note}")
        }
        if (nextStrengthFocus != null && nextStrengthFocus.headline.isNotBlank()) {
            parts.add(nextStrengthFocus.headline)
        }
        return parts.joinToString(" ")
    }

    private fun parseMovementPatternLabel(label: String): MovementPattern {
        val trimmed = label.trim()
        return MovementPattern.entries.firstOrNull {
            it.displayLabel.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
        } ?: MovementPattern.HORIZONTAL_PUSH
    }

    private fun parseSetTypeLabel(label: String): SetType {
        val trimmed = label.trim()
        return SetType.entries.firstOrNull {
            it.displayLabel.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
        } ?: SetType.WORKING
    }
}
