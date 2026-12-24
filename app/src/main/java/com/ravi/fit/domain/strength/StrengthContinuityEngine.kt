package com.ravi.fit.domain.strength

import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ProposedStrengthSwap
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

    /** Default rationale emitted for first-time routines with no prior sessions or modifiers. */
    const val BASELINE_ROUTINE_RATIONALE: String = "Baseline routine loads ready."

    private const val MILLIS_PER_DAY: Long = 86_400_000L
    private const val WEIGHT_STEP_LBS: Double = 2.5
    private const val WARMUP_LOAD_RATIO: Double = 0.70
    private const val BACKOFF_DEFAULT_RATIO: Double = 0.875
    private const val RE_ENTRY_LOAD_FACTOR: Double = 0.925
    private const val RAMP_BACK_LOAD_FACTOR: Double = 0.875
    private const val SORE_LOWER_BODY_FACTOR: Double = 0.90
    private const val ASSISTED_RE_ENTRY_COUNTERWEIGHT_LBS: Double = 5.0
    private const val ASSISTED_RAMP_BACK_COUNTERWEIGHT_LBS: Double = 10.0
    private const val ASSISTED_WARMUP_COUNTERWEIGHT_OFFSET_LBS: Double = 15.0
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
    private const val DEFAULT_SWAPPED_REPS: Int = 8
    private const val DEFAULT_SWAPPED_TIMED_SECONDS: Int = 45
    private const val COMBINED_REENTRY_SORE_TRIM_PERCENT: Int = 17
    private const val COMBINED_RAMP_BACK_SORE_TRIM_PERCENT: Int = 21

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
     * @property exerciseId Canonical exercise identifier (may be blank when adapted from legacy coach summary).
     * @property exerciseName Exercise display name.
     * @property movementPattern Biomechanical [MovementPattern], or `null` when unrecognized/blank.
     * @property sets Completed [PriorLoggedSet] rows in execution order.
     */
    data class PriorSessionExercise(
        val exerciseId: String,
        val exerciseName: String,
        val movementPattern: MovementPattern?,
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
                    exerciseId = ex.exerciseId,
                    exerciseName = ex.exerciseName,
                    movementPattern = parseMovementPatternLabel(ex.movementPattern),
                    sets = ex.sets.map { set ->
                        val inferredTimed = summary.isTimedCircuit ||
                            ex.exerciseName.contains("Hold", ignoreCase = true) ||
                            ex.exerciseName.contains("Carry", ignoreCase = true) ||
                            ex.exerciseName.contains("Carries", ignoreCase = true) ||
                            ex.exerciseName.contains("Plank", ignoreCase = true)
                        PriorLoggedSet(
                            setType = parseSetTypeLabel(set.setTypeLabel),
                            weightLbs = set.weightLbs,
                            repsOrSeconds = set.repsOrSeconds,
                            isTimedSet = set.isTimedSet ?: inferredTimed,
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
     * @param acceptedSwap Optional Coach-proposed exercise swap accepted for this template.
     * @param exerciseLibrary Exercise library used to resolve [acceptedSwap] targets.
     */
    fun evaluateTemplateStatus(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
        acceptedSwap: ProposedStrengthSwap? = null,
        exerciseLibrary: List<ExerciseDefinition> = StrengthSeedCatalog.defaultExercises(),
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
            acceptedSwap = acceptedSwap,
            exerciseLibrary = exerciseLibrary,
        )
        val badgeLabel = buildStatusBadgeLabel(tier, daysSinceSame)
        val lastSummaryLine = buildStatusSummaryLine(template, sameTemplate, nextStrengthFocus)
        val lastRecapLine = buildLastWorkoutRecapLine(sameTemplate, daysSinceSame)
        val coachHeadline = nextStrengthFocus?.headline?.trim()?.takeIf { it.isNotEmpty() }
        return TemplateContinuityStatus(
            templateId = template.templateId,
            layoffTier = tier,
            daysSinceSameTemplate = daysSinceSame,
            badgeLabel = badgeLabel,
            lastSummaryLine = lastSummaryLine,
            defaultSafePlan = defaultPlan,
            lastWorkoutRecapLine = lastRecapLine,
            coachFocusHeadline = coachHeadline,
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
     * @param acceptedSwap Optional Coach-proposed exercise swap accepted for this template.
     * @param exerciseLibrary Exercise library used to resolve [acceptedSwap] targets.
     */
    fun buildTailoredPlan(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        legsReadiness: LegsReadiness = LegsReadiness.NORMAL,
        timeBudget: TimeBudget = TimeBudget.FULL,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
        acceptedSwap: ProposedStrengthSwap? = null,
        exerciseLibrary: List<ExerciseDefinition> = StrengthSeedCatalog.defaultExercises(),
    ): TailoredWorkoutPlan = buildTailoredPlanFromRecords(
        template = template,
        records = fromCompletedSummaries(completedSessions),
        legsReadiness = legsReadiness,
        timeBudget = timeBudget,
        nowEpochMillis = nowEpochMillis,
        nextStrengthFocus = nextStrengthFocus,
        bodyNote = bodyNote,
        acceptedSwap = acceptedSwap,
        exerciseLibrary = exerciseLibrary,
    )

    /**
     * Generates all 4 readiness/time variants (`fresh`, `normal`, `sore`, `express30`) synchronously
     * for instant UI switching and optional single-call Gemini enhancement.
     *
     * @param template Source [WorkoutTemplate].
     * @param completedSessions Completed workout summaries providing continuity history.
     * @param nowEpochMillis Current UTC epoch timestamp in milliseconds.
     * @param nextStrengthFocus Optional persisted Coach cue for this template.
     * @param bodyNote Optional active 7-day cross-modal body note.
     * @param acceptedSwap Optional Coach-proposed exercise swap accepted for this template.
     * @param exerciseLibrary Exercise library used to resolve [acceptedSwap] targets.
     */
    fun buildAllTailoredVariants(
        template: WorkoutTemplate,
        completedSessions: List<CompletedStrengthWorkoutSummary>,
        nowEpochMillis: Long = System.currentTimeMillis(),
        nextStrengthFocus: NextStrengthFocusCue? = null,
        bodyNote: CrossModalBodyNote? = null,
        acceptedSwap: ProposedStrengthSwap? = null,
        exerciseLibrary: List<ExerciseDefinition> = StrengthSeedCatalog.defaultExercises(),
    ): Map<String, TailoredWorkoutPlan> = mapOf(
        TailoredVariantsBundle.KEY_FRESH to buildTailoredPlan(
            template, completedSessions, LegsReadiness.FRESH, TimeBudget.FULL, nowEpochMillis,
            nextStrengthFocus, bodyNote, acceptedSwap, exerciseLibrary,
        ),
        TailoredVariantsBundle.KEY_NORMAL to buildTailoredPlan(
            template, completedSessions, LegsReadiness.NORMAL, TimeBudget.FULL, nowEpochMillis,
            nextStrengthFocus, bodyNote, acceptedSwap, exerciseLibrary,
        ),
        TailoredVariantsBundle.KEY_SORE to buildTailoredPlan(
            template, completedSessions, LegsReadiness.SORE_PROTECT_RUN, TimeBudget.FULL, nowEpochMillis,
            nextStrengthFocus, bodyNote, acceptedSwap, exerciseLibrary,
        ),
        TailoredVariantsBundle.KEY_EXPRESS_30M to buildTailoredPlan(
            template, completedSessions, LegsReadiness.NORMAL, TimeBudget.EXPRESS_30M, nowEpochMillis,
            nextStrengthFocus, bodyNote, acceptedSwap, exerciseLibrary,
        ),
    )

    /**
     * Builds initial prescribed sets per template slot for `startSessionFromTemplate` using exact
     * same-template set-by-set memory when a prior completed session exists, or slot defaults on
     * a never-logged template.
     *
     * @param template Target master [WorkoutTemplate].
     * @param priorSameTemplateRecord Latest completed [PriorSessionRecord] for `template.templateId`, or `null`.
     * @param allowProgression `true` to apply RIR-gated `+2.5 lb` progression; `false` to clone raw last loads.
     */
    fun buildInitialPrescribedSetsForTemplate(
        template: WorkoutTemplate,
        priorSameTemplateRecord: PriorSessionRecord?,
        allowProgression: Boolean = true,
    ): List<List<PrescribedSetSpec>> {
        if (priorSameTemplateRecord == null) {
            return template.slots.map { slot -> buildFreshTemplateDefaultSets(slot) }
        }
        return template.slots.map { slot ->
            val priorExercise = findMatchingPriorExercise(slot, priorSameTemplateRecord)
            val effectiveWorkSeconds = if (template.isTimedCircuit && slot.targetRepsOrSeconds == template.workSeconds) {
                template.workSeconds
            } else {
                templateDefaultSeconds(slot)
            }
            prescribeSlotSets(
                slot = slot,
                slotIndex = 0,
                priorExercise = priorExercise,
                layoffTier = LayoffTier.NORMAL_1_10D,
                legsReadiness = LegsReadiness.NORMAL,
                timeBudget = TimeBudget.FULL,
                workSecondsOverride = effectiveWorkSeconds,
                allowProgression = allowProgression,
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
            return if (isAssistedMovement) {
                if (previousTopWeightLbs == null || previousTopWeightLbs <= 0.0) {
                    "Bodyweight / Set assist × ${focusSet.repsOrSeconds}"
                } else {
                    "${StrengthMetrics.formatWeightLabel(previousTopWeightLbs)} → Bodyweight × ${focusSet.repsOrSeconds}"
                }
            } else {
                "BW × ${focusSet.repsOrSeconds} (${prescribedSets.size} sets)"
            }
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
        acceptedSwap: ProposedStrengthSwap?,
        exerciseLibrary: List<ExerciseDefinition>,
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
        val hasMatchingCircuitMainSlots = template.isTimedCircuit &&
            template.slots.any { it.targetRepsOrSeconds == template.workSeconds }
        var appliedSwapSummary: String? = null
        val exerciseDiffs = template.slots.mapIndexed { slotIndex, rawSlot ->
            val swapResult = resolveSlotSwap(rawSlot, template, acceptedSwap, exerciseLibrary)
            val effectiveSlot = swapResult.effectiveSlot
            val swappedFrom = swapResult.swappedFromName
            if (swappedFrom != null) {
                appliedSwapSummary = "$swappedFrom → ${effectiveSlot.exerciseName}"
            }
            val priorExercise = when {
                swappedFrom != null -> sameTemplate?.let { rec -> findMatchingPriorExercise(effectiveSlot, rec) }
                    ?: findLatestPriorExerciseAcrossRecords(effectiveSlot, records)
                else -> sameTemplate?.let { rec -> findMatchingPriorExercise(effectiveSlot, rec) }
            }
            buildExerciseDiff(
                slotIndex = slotIndex,
                slot = effectiveSlot,
                baselineSetCount = rawSlot.targetSets.coerceAtLeast(1),
                templateWorkSeconds = template.workSeconds,
                hasMatchingCircuitMainSlots = hasMatchingCircuitMainSlots,
                swappedFromExerciseName = swappedFrom,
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
            rationale = buildRationale(
                tier = layoffTier,
                legsReadiness = legsReadiness,
                timeBudget = timeBudget,
                hasPriorSameTemplateSession = sameTemplate != null,
                nextStrengthFocus = nextStrengthFocus,
                activeBodyNote = activeNote,
                appliedSwapSummary = appliedSwapSummary,
            ),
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
     *
     * @param slotIndex Zero-based index of [slot] in the template.
     * @param slot Target template exercise slot.
     * @param baselineSetCount Untailored set count used for before/after diff labels.
     * @param templateWorkSeconds Base template circuit station duration in seconds.
     * @param hasMatchingCircuitMainSlots `true` when at least one slot matches [templateWorkSeconds].
     * @param swappedFromExerciseName Optional original exercise name when swapped by a user note.
     * @param priorExercise Optional most recent completed exercise block for continuity.
     * @param layoffTier Computed [LayoffTier] for the template.
     * @param legsReadiness Current lower-body fatigue [LegsReadiness].
     * @param timeBudget Selected [TimeBudget].
     * @param circuitSpec Optional [TailoredCircuitSpec] for timed-circuit templates.
     */
    private fun buildExerciseDiff(
        slotIndex: Int,
        slot: TemplateExerciseSlot,
        baselineSetCount: Int,
        templateWorkSeconds: Int,
        hasMatchingCircuitMainSlots: Boolean,
        swappedFromExerciseName: String?,
        priorExercise: PriorSessionExercise?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        circuitSpec: TailoredCircuitSpec?,
    ): TailoredExerciseDiff {
        val assisted = isAssistedMovement(slot.exerciseId, slot.exerciseName)
        val priorTop = resolvePriorTopWeight(priorExercise, assisted)
        val isMainCircuitStation = circuitSpec != null &&
            (slot.targetRepsOrSeconds == templateWorkSeconds || !hasMatchingCircuitMainSlots)
        val effectiveWorkSeconds = if (isMainCircuitStation) {
            circuitSpec!!.prescribedWorkSeconds
        } else {
            templateDefaultSeconds(slot)
        }
        val circuitRoundsOverride = if (isMainCircuitStation) circuitSpec?.prescribedRounds else null
        val prescribedSets = prescribeSlotSets(
            slot = slot,
            slotIndex = slotIndex,
            priorExercise = priorExercise,
            layoffTier = layoffTier,
            legsReadiness = legsReadiness,
            timeBudget = timeBudget,
            workSecondsOverride = effectiveWorkSeconds,
            allowProgression = true,
            circuitRoundsOverride = circuitRoundsOverride,
        )
        val summary = if (isMainCircuitStation && slot.isTimed && prescribedSets.firstOrNull()?.weightLbs == 0.0) {
            "${effectiveWorkSeconds}s × ${prescribedSets.size} rounds"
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
            previousSetCount = baselineSetCount,
            swappedFromExerciseName = swappedFromExerciseName,
        )
    }

    /**
     * Prescribes set-by-set loads, reps, and target RIRs for a single [slot].
     *
     * @param slot Target template exercise slot.
     * @param slotIndex Zero-based index of [slot] in the template.
     * @param priorExercise Optional prior completed exercise block.
     * @param layoffTier Computed [LayoffTier].
     * @param legsReadiness Current [LegsReadiness].
     * @param timeBudget Selected [TimeBudget].
     * @param workSecondsOverride Effective station duration in seconds for timed slots.
     * @param allowProgression `true` to apply RIR-gated progression and deloads; `false` for raw clone.
     * @param circuitRoundsOverride Optional tailored round count overriding [slot] set count on main stations.
     */
    private fun prescribeSlotSets(
        slot: TemplateExerciseSlot,
        slotIndex: Int,
        priorExercise: PriorSessionExercise?,
        layoffTier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        workSecondsOverride: Int,
        allowProgression: Boolean,
        circuitRoundsOverride: Int? = null,
    ): List<PrescribedSetSpec> {
        if (slot.isTimed) {
            return buildTimedSlotSets(
                slot = slot,
                priorExercise = priorExercise,
                layoffTier = layoffTier,
                timeBudget = timeBudget,
                workSecondsOverride = workSecondsOverride,
                circuitRoundsOverride = circuitRoundsOverride,
            )
        }
        val baseCount = resolvePrescribedSetCount(slot, slotIndex, layoffTier, legsReadiness, timeBudget)
        val assisted = isAssistedMovement(slot.exerciseId, slot.exerciseName)
        val priorTopSet = findPriorTopSet(priorExercise, assisted)
        val topWeight = computePrescribedTopWeight(
            slot = slot,
            priorTopSet = priorTopSet,
            layoffTier = layoffTier,
            legsReadiness = legsReadiness,
            assisted = assisted,
            allowProgression = allowProgression,
        )
        val warmupWeight = computeWarmupWeight(
            priorExercise = priorExercise,
            topWeight = topWeight,
            assisted = assisted,
            allowProgression = allowProgression,
        )
        val workingBackoffWeight = computeWorkingBackoffWeight(
            slot = slot,
            priorExercise = priorExercise,
            topWeight = topWeight,
            layoffTier = layoffTier,
            legsReadiness = legsReadiness,
            assisted = assisted,
            allowProgression = allowProgression,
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
     * Computes warm-up weight: preserves raw prior warm-up load when `!allowProgression`, adds
     * counterweight (`+15 lb`) for assisted movements, or scales standard lifts to `70%` of [topWeight].
     *
     * @param priorExercise Optional prior completed exercise block.
     * @param topWeight Prescribed top-set weight in pounds.
     * @param assisted `true` when counterweight assistance applies.
     * @param allowProgression `false` when cloning raw last-session loads verbatim.
     */
    private fun computeWarmupWeight(
        priorExercise: PriorSessionExercise?,
        topWeight: Double,
        assisted: Boolean,
        allowProgression: Boolean,
    ): Double {
        if (!allowProgression) {
            val priorWarmup = priorExercise?.sets?.firstOrNull { it.setType == SetType.WARMUP }
            if (priorWarmup != null) return priorWarmup.weightLbs.coerceAtLeast(0.0)
        }
        if (topWeight <= 0.0) return 0.0
        return if (assisted) {
            roundToTwoPointFive(topWeight + ASSISTED_WARMUP_COUNTERWEIGHT_OFFSET_LBS)
        } else {
            roundToTwoPointFive(topWeight * WARMUP_LOAD_RATIO)
        }
    }

    /**
     * Generates timed sets for circuit stations or timed holds/carries.
     *
     * @param slot Timed [TemplateExerciseSlot].
     * @param priorExercise Optional prior completed exercise block for load continuity.
     * @param layoffTier Computed [LayoffTier].
     * @param timeBudget Selected [TimeBudget].
     * @param workSecondsOverride Effective work interval duration in seconds.
     * @param circuitRoundsOverride Optional circuit round count for main circuit stations.
     */
    private fun buildTimedSlotSets(
        slot: TemplateExerciseSlot,
        priorExercise: PriorSessionExercise?,
        layoffTier: LayoffTier,
        timeBudget: TimeBudget,
        workSecondsOverride: Int,
        circuitRoundsOverride: Int? = null,
    ): List<PrescribedSetSpec> {
        val count = if (circuitRoundsOverride != null) {
            circuitRoundsOverride.coerceAtLeast(1)
        } else {
            val baseCount = slot.targetSets.coerceAtLeast(1)
            val shouldReduceSet = timeBudget == TimeBudget.EXPRESS_30M || layoffTier == LayoffTier.RAMP_BACK_21D_PLUS
            if (shouldReduceSet) (baseCount - 1).coerceAtLeast(1) else baseCount
        }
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
        allowProgression: Boolean,
    ): Double {
        val baseWeight = priorTopSet?.weightLbs ?: slot.defaultWeightLbs
        if (assisted) {
            return computeAssistedWeight(
                baseCounterweight = baseWeight,
                priorRir = priorTopSet?.loggedRir,
                layoffTier = layoffTier,
                legsReadiness = legsReadiness,
                allowProgression = allowProgression,
            )
        }
        if (baseWeight <= 0.0) return 0.0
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
        val earnedProgression = allowProgression &&
            priorTopSet?.loggedRir != null &&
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
        allowProgression: Boolean,
    ): Double {
        val deloadBonus = when (layoffTier) {
            LayoffTier.NORMAL_1_10D -> 0.0
            LayoffTier.RE_ENTRY_11_20D -> ASSISTED_RE_ENTRY_COUNTERWEIGHT_LBS
            LayoffTier.RAMP_BACK_21D_PLUS -> ASSISTED_RAMP_BACK_COUNTERWEIGHT_LBS
        }
        if (deloadBonus > 0.0) return roundToTwoPointFive(baseCounterweight + deloadBonus)
        if (baseCounterweight <= 0.0) return 0.0
        val earnedProgression = allowProgression &&
            priorRir != null &&
            priorRir >= MIN_PROGRESSION_RIR &&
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
        allowProgression: Boolean,
    ): Double {
        if (!slot.includeTopSet) return topWeight
        val priorWorking = priorExercise?.sets?.firstOrNull { it.setType == SetType.WORKING }
            ?: return if (assisted) topWeight else roundToTwoPointFive(topWeight * BACKOFF_DEFAULT_RATIO)
        if (assisted) {
            return computeAssistedWeight(
                baseCounterweight = priorWorking.weightLbs,
                priorRir = priorWorking.loggedRir,
                layoffTier = layoffTier,
                legsReadiness = legsReadiness,
                allowProgression = allowProgression,
            )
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
            return roundToTwoPointFive(priorWorking.weightLbs * layoffFactor * sorenessFactor)
        }
        val earnedProgression = allowProgression &&
            priorWorking.loggedRir != null &&
            priorWorking.loggedRir >= MIN_PROGRESSION_RIR &&
            legsReadiness != LegsReadiness.SORE_PROTECT_RUN
        val raw = if (earnedProgression) priorWorking.weightLbs + PROGRESSION_STEP_LBS else priorWorking.weightLbs
        return roundToTwoPointFive(raw)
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
     *
     * @param template Timed-circuit [WorkoutTemplate].
     * @param layoffTier Computed [LayoffTier].
     * @param legsReadiness Current [LegsReadiness].
     * @param timeBudget Selected [TimeBudget].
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
        val matchingMainSlots = template.slots.filter { it.targetRepsOrSeconds == template.workSeconds }
        val mainSlots = matchingMainSlots.ifEmpty { template.slots }
        val finisherSlots = if (matchingMainSlots.isEmpty()) {
            emptyList()
        } else {
            template.slots.filter { it.targetRepsOrSeconds != template.workSeconds }
        }
        val mainStations = mainSlots.size.coerceAtLeast(1)
        val mainCycleSec = mainStations * (workSeconds + transitionSeconds)
        val finisherSeconds = finisherSlots.sumOf { it.targetRepsOrSeconds.coerceAtLeast(0) }
        val totalSeconds = (rounds * mainCycleSec) +
            ((rounds - 1).coerceAtLeast(0) * restSeconds) +
            finisherSeconds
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

    /**
     * Selects the representative top set from [priorExercise], choosing the lowest counterweight
     * working set for assisted movements when no explicit [SetType.TOP] set exists.
     *
     * @param priorExercise Optional prior completed exercise block.
     * @param assisted `true` when counterweight assistance applies.
     */
    private fun findPriorTopSet(
        priorExercise: PriorSessionExercise?,
        assisted: Boolean = false,
    ): PriorLoggedSet? {
        val sets = priorExercise?.sets.orEmpty()
        val explicitTop = sets.firstOrNull { it.setType == SetType.TOP }
        if (explicitTop != null) return explicitTop
        val workingSets = sets.filter { it.setType != SetType.WARMUP }
        return if (assisted) {
            workingSets.minByOrNull(PriorLoggedSet::weightLbs)
        } else {
            workingSets.maxByOrNull(PriorLoggedSet::weightLbs)
        }
    }

    /**
     * Resolves the prior top-set weight in pounds for [priorExercise], if present.
     *
     * @param priorExercise Optional prior completed exercise block.
     * @param assisted `true` when counterweight assistance applies.
     */
    private fun resolvePriorTopWeight(
        priorExercise: PriorSessionExercise?,
        assisted: Boolean = false,
    ): Double? = findPriorTopSet(priorExercise, assisted)?.weightLbs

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

    /**
     * Builds the concise continuity summary line for a template card on the Strength tab.
     *
     * @param template Target [WorkoutTemplate].
     * @param sameTemplate Optional most recent completed session for [template].
     * @param nextStrengthFocus Optional active coaching cue overriding the default summary.
     */
    private fun buildStatusSummaryLine(
        template: WorkoutTemplate,
        sameTemplate: PriorSessionRecord?,
        nextStrengthFocus: NextStrengthFocusCue?,
    ): String {
        if (nextStrengthFocus != null && nextStrengthFocus.loadAdjustmentHint.isNotBlank()) {
            return nextStrengthFocus.loadAdjustmentHint
        }
        val firstEx = sameTemplate?.exercises?.firstOrNull()
        val topSet = firstEx?.let { ex ->
            findPriorTopSet(ex, isAssistedMovement(ex.exerciseId, ex.exerciseName))
        }
        if (firstEx != null && topSet != null && !topSet.isTimedSet && topSet.weightLbs > 0.0) {
            val rirPart = topSet.loggedRir?.let { " @ RIR $it" }.orEmpty()
            return "Last ${firstEx.exerciseName}: ${StrengthMetrics.formatWeightLabel(topSet.weightLbs)} lb × ${topSet.repsOrSeconds}$rirPart"
        }
        return template.focusBadge
    }

    /**
     * Builds a dedicated 1-line recap of the most recent completed session for the same template,
     * preserved even when a Coach focus cue overrides [TemplateContinuityStatus.lastSummaryLine].
     *
     * @param sameTemplate Most recent completed [PriorSessionRecord] for the template, or `null`.
     * @param daysSinceSame Whole days elapsed since [sameTemplate], or `null`.
     */
    private fun buildLastWorkoutRecapLine(
        sameTemplate: PriorSessionRecord?,
        daysSinceSame: Int?,
    ): String? {
        val record = sameTemplate ?: return null
        val recencyPrefix = when (daysSinceSame) {
            null -> "Last"
            0 -> "Today"
            else -> "Last (${daysSinceSame}d ago)"
        }
        val firstEx = record.exercises.firstOrNull() ?: return "$recencyPrefix: Completed session"
        val topSet = findPriorTopSet(firstEx, isAssistedMovement(firstEx.exerciseId, firstEx.exerciseName))
        if (topSet != null && !topSet.isTimedSet && topSet.weightLbs > 0.0) {
            val rirPart = topSet.loggedRir?.let { " @ RIR $it" }.orEmpty()
            val weightText = StrengthMetrics.formatWeightLabel(topSet.weightLbs)
            return "$recencyPrefix: ${firstEx.exerciseName} $weightText lb × ${topSet.repsOrSeconds}$rirPart"
        }
        val setCount = record.exercises.sumOf { ex -> ex.sets.size }
        return "$recencyPrefix: ${firstEx.exerciseName} · $setCount sets logged"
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

    /**
     * Explains active layoff, soreness, time-budget, Coach swap, and body-note tailoring modifiers.
     *
     * @param tier Evaluated [LayoffTier].
     * @param legsReadiness Selected [LegsReadiness].
     * @param timeBudget Selected [TimeBudget].
     * @param hasPriorSameTemplateSession `true` when a prior completed session exists for this template.
     * @param nextStrengthFocus Optional persisted Coach next-lift cue.
     * @param activeBodyNote Optional unexpired 7-day cross-modal body note.
     * @param appliedSwapSummary Optional `"From → To"` description of an applied Coach swap.
     */
    private fun buildRationale(
        tier: LayoffTier,
        legsReadiness: LegsReadiness,
        timeBudget: TimeBudget,
        hasPriorSameTemplateSession: Boolean,
        nextStrengthFocus: NextStrengthFocusCue?,
        activeBodyNote: CrossModalBodyNote?,
        appliedSwapSummary: String? = null,
    ): String {
        val parts = mutableListOf<String>()
        when {
            tier == LayoffTier.RE_ENTRY_11_20D && legsReadiness == LegsReadiness.SORE_PROTECT_RUN -> {
                parts.add("Re-entry + Sore load protection (~-$COMBINED_REENTRY_SORE_TRIM_PERCENT% lower-body load, -1 set at 🎯 RIR 3) to safeguard Zone 2 runs.")
            }
            tier == LayoffTier.RAMP_BACK_21D_PLUS && legsReadiness == LegsReadiness.SORE_PROTECT_RUN -> {
                parts.add("Ramp-back + Sore load protection (~-$COMBINED_RAMP_BACK_SORE_TRIM_PERCENT% lower-body load, -2 sets at 🎯 RIR 3) to safeguard Zone 2 runs.")
            }
            tier == LayoffTier.NORMAL_1_10D && legsReadiness == LegsReadiness.SORE_PROTECT_RUN -> {
                parts.add("Normal upper-body loads; lower-body volume/load (-10%) scaled down to protect upcoming Zone 2 runs.")
            }
            tier == LayoffTier.NORMAL_1_10D -> {
                parts.add(
                    if (hasPriorSameTemplateSession) {
                        "Matched to your last session."
                    } else {
                        BASELINE_ROUTINE_RATIONALE
                    },
                )
            }
            tier == LayoffTier.RE_ENTRY_11_20D -> {
                parts.add("11–20d gap detected: trimmed ~7.5% at 🎯 RIR 3 to avoid delayed soreness spikes.")
            }
            tier == LayoffTier.RAMP_BACK_21D_PLUS -> {
                parts.add("21d+ gap detected: trimmed ~12.5% and -1 working set at 🎯 RIR 3 for smooth re-entry.")
            }
        }
        if (timeBudget == TimeBudget.EXPRESS_30M) {
            parts.add("Condensed for a ~30-minute express finish.")
        }
        if (appliedSwapSummary != null) {
            parts.add("Coach swap applied: $appliedSwapSummary.")
        }
        if (activeBodyNote != null) {
            parts.add("Body note: ${activeBodyNote.note}")
        }
        if (nextStrengthFocus != null && nextStrengthFocus.headline.isNotBlank()) {
            parts.add(nextStrengthFocus.headline)
        }
        return parts.joinToString(" ")
    }

    /**
     * Result of checking whether an accepted Coach exercise swap replaces a template slot.
     *
     * @property effectiveSlot Substituted [TemplateExerciseSlot] (or original slot if unmatched).
     * @property swappedFromName Original exercise name when swapped, or `null` when unchanged.
     */
    private data class SlotSwapResolution(
        val effectiveSlot: TemplateExerciseSlot,
        val swappedFromName: String?,
    )

    /**
     * Substitutes [acceptedSwap] into [slot] when template and source exercise match.
     *
     * @param slot Candidate template slot.
     * @param template Parent [WorkoutTemplate].
     * @param acceptedSwap Optional accepted Coach [ProposedStrengthSwap].
     * @param exerciseLibrary Available [ExerciseDefinition] catalog for resolving the target exercise.
     */
    private fun resolveSlotSwap(
        slot: TemplateExerciseSlot,
        template: WorkoutTemplate,
        acceptedSwap: ProposedStrengthSwap?,
        exerciseLibrary: List<ExerciseDefinition>,
    ): SlotSwapResolution {
        if (acceptedSwap == null || acceptedSwap.toExerciseId.isBlank()) {
            return SlotSwapResolution(slot, null)
        }
        val normalizedSwapTemplate = CoachingCueKeys.normalizeTemplateId(acceptedSwap.templateId)
        val normalizedTemplate = CoachingCueKeys.normalizeTemplateId(template.templateId)
        if (normalizedSwapTemplate.isNotEmpty() && normalizedSwapTemplate != normalizedTemplate) {
            return SlotSwapResolution(slot, null)
        }
        val fromSlug = normalizeExerciseSlug(acceptedSwap.fromExerciseId)
        val matchesFrom = slot.exerciseId.equals(acceptedSwap.fromExerciseId.trim(), ignoreCase = true) ||
            (fromSlug.isNotEmpty() && (normalizeExerciseSlug(slot.exerciseId) == fromSlug ||
                normalizeExerciseSlug(slot.exerciseName) == fromSlug))
        if (!matchesFrom) {
            return SlotSwapResolution(slot, null)
        }
        val toSlug = normalizeExerciseSlug(acceptedSwap.toExerciseId)
        val resolvedExercise = exerciseLibrary.firstOrNull { ex ->
            ex.exerciseId.equals(acceptedSwap.toExerciseId.trim(), ignoreCase = true) ||
                (toSlug.isNotEmpty() && (normalizeExerciseSlug(ex.exerciseId) == toSlug ||
                    normalizeExerciseSlug(ex.name) == toSlug))
        } ?: ExerciseDefinition(
            exerciseId = toSlug.ifEmpty { acceptedSwap.toExerciseId.trim() },
            name = formatExerciseSlugAsTitle(acceptedSwap.toExerciseId),
            movementPattern = slot.movementPattern,
            isTimedDefault = slot.isTimed,
        )
        if (resolvedExercise.exerciseId == slot.exerciseId) {
            return SlotSwapResolution(slot, null)
        }
        val targetTimed = if (template.isTimedCircuit) slot.isTimed else resolvedExercise.isTimedDefault
        val nextRepsOrSeconds = when {
            slot.isTimed == targetTimed -> slot.targetRepsOrSeconds
            targetTimed -> if (template.workSeconds > 0) template.workSeconds else DEFAULT_SWAPPED_TIMED_SECONDS
            else -> DEFAULT_SWAPPED_REPS
        }
        val seedDefaultWeight = StrengthSeedCatalog.defaultTemplates()
            .asSequence()
            .flatMap { it.slots.asSequence() }
            .firstOrNull { it.exerciseId == resolvedExercise.exerciseId }
            ?.defaultWeightLbs
        val nextDefaultWeight = seedDefaultWeight ?: if (slot.isTimed != targetTimed) 0.0 else slot.defaultWeightLbs
        val substitutedSlot = slot.copy(
            exerciseId = resolvedExercise.exerciseId,
            exerciseName = resolvedExercise.name,
            movementPattern = resolvedExercise.movementPattern,
            targetRepsOrSeconds = nextRepsOrSeconds,
            defaultWeightLbs = nextDefaultWeight,
            isTimed = targetTimed,
        )
        return SlotSwapResolution(substitutedSlot, slot.exerciseName)
    }

    /**
     * Searches all prior completed sessions newest-first for history matching [slot].
     *
     * @param slot Target [TemplateExerciseSlot] to look up.
     * @param records Historical [PriorSessionRecord] list across all templates.
     */
    private fun findLatestPriorExerciseAcrossRecords(
        slot: TemplateExerciseSlot,
        records: List<PriorSessionRecord>,
    ): PriorSessionExercise? = records
        .sortedByDescending(PriorSessionRecord::completedAtEpochMillis)
        .firstNotNullOfOrNull { record -> findMatchingPriorExercise(slot, record) }

    /**
     * Normalizes an exercise identifier or name into a lowercase underscore slug.
     *
     * @param raw Raw exercise ID or display name.
     */
    private fun normalizeExerciseSlug(raw: String): String = raw.trim()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')

    /**
     * Formats an exercise slug into a Title Case fallback display name.
     *
     * @param raw Raw exercise slug or identifier.
     */
    private fun formatExerciseSlugAsTitle(raw: String): String = raw.trim()
        .replace('_', ' ')
        .replace('-', ' ')
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { ch -> ch.titlecase() }
        }
        .ifEmpty { raw.trim() }

    /**
     * Parses a persisted movement-pattern display label or enum name into [MovementPattern].
     *
     * @param label Stored movement-pattern string.
     */
    private fun parseMovementPatternLabel(label: String): MovementPattern? {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return null
        return MovementPattern.entries.firstOrNull {
            it.displayLabel.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
        }
    }

    /**
     * Parses a persisted set-type display label or enum name into [SetType], defaulting to [SetType.WORKING].
     *
     * @param label Stored set-type string.
     */
    private fun parseSetTypeLabel(label: String): SetType {
        val trimmed = label.trim()
        return SetType.entries.firstOrNull {
            it.displayLabel.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
        } ?: SetType.WORKING
    }
}
