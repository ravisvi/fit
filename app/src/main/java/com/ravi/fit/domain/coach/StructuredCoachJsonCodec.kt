package com.ravi.fit.domain.coach

import com.ravi.fit.domain.strength.LegsReadiness
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.domain.strength.TailoredCircuitSpec
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Deterministic `org.json` serializer/deserializer for structured AI Coach debriefs, follow-up
 * delta proposals, Room `coaching_cues` payloads, and Gemini multi-variant tailoring responses.
 */
object StructuredCoachJsonCodec {
    private const val MIN_POSITIVE_INT: Int = 1
    private const val WARMUP_RATIO: Double = 0.70
    private const val ASSISTED_WARMUP_OFFSET_LBS: Double = 15.0

    /**
     * Parses a raw Gemini [rawContent] reply into either [ParsedCoachTurn.Debrief] or
     * [ParsedCoachTurn.FollowUp], stripping optional code fences and falling back cleanly to
     * plain markdown when the text is non-JSON.
     *
     * @param rawContent Raw assistant reply text from Gemini or legacy plain-text Room storage.
     * @param sourceSessionId Fallback workout session ID when omitted inside nested cue JSON.
     * @param sourceLabel Fallback provenance label when omitted inside nested run cue JSON.
     * @param templateId Fallback template ID when omitted inside nested strength cue JSON.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    fun parseModelReply(
        rawContent: String,
        sourceSessionId: String = "",
        sourceLabel: String = "Coach cue ✨",
        templateId: String = "",
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): ParsedCoachTurn {
        val cleaned = stripCodeFences(rawContent)
        val json = tryParseJsonObject(cleaned)
            ?: return ParsedCoachTurn.FollowUp(CoachFollowUpEnvelope(replyMarkdown = rawContent.trim()))
        if (isDebriefJson(json)) {
            val debrief = decodeDebriefFromJson(json, sourceSessionId, sourceLabel, templateId, nowEpochMillis)
            if (debrief != null) return ParsedCoachTurn.Debrief(debrief)
        }
        val followUp = decodeFollowUpFromJson(json, sourceSessionId, sourceLabel, templateId, nowEpochMillis)
        if (followUp != null) return ParsedCoachTurn.FollowUp(followUp)
        return ParsedCoachTurn.FollowUp(CoachFollowUpEnvelope(replyMarkdown = rawContent.trim()))
    }

    /**
     * Serializes [cue] to JSON for Room `coaching_cues` storage.
     *
     * @param cue [NextRunFocusCue] to encode.
     */
    fun encodeNextRunFocus(cue: NextRunFocusCue): String = JSONObject()
        .put("sourceSessionId", cue.sourceSessionId)
        .put("sourceLabel", cue.sourceLabel)
        .putOpt("wholeRunCapBpm", cue.wholeRunCapBpm)
        .put("openingPaceChip", cue.openingPaceChip)
        .put("durabilityGoalChip", cue.durabilityGoalChip)
        .put("summaryLine", cue.summaryLine)
        .put("createdAtEpochMillis", cue.createdAtEpochMillis)
        .put("isCoachUpgraded", cue.isCoachUpgraded)
        .toString()

    /**
     * Decodes a persisted [NextRunFocusCue] JSON string, returning `null` if malformed.
     *
     * @param rawJson JSON string stored in `coaching_cues.payloadJson`.
     */
    fun decodeNextRunFocus(rawJson: String): NextRunFocusCue? {
        val json = tryParseJsonObject(rawJson) ?: return null
        return decodeNextRunFocusJson(json, "", "Coach cue ✨", System.currentTimeMillis())
    }

    /**
     * Serializes [cue] to JSON for Room `coaching_cues` storage.
     *
     * @param cue [NextStrengthFocusCue] to encode.
     */
    fun encodeNextStrengthFocus(cue: NextStrengthFocusCue): String = JSONObject()
        .put("templateId", cue.templateId)
        .put("sourceSessionId", cue.sourceSessionId)
        .put("headline", cue.headline)
        .put("loadAdjustmentHint", cue.loadAdjustmentHint)
        .put("createdAtEpochMillis", cue.createdAtEpochMillis)
        .toString()

    /**
     * Decodes a persisted [NextStrengthFocusCue] JSON string, returning `null` if malformed.
     *
     * @param rawJson JSON string stored in `coaching_cues.payloadJson`.
     */
    fun decodeNextStrengthFocus(rawJson: String): NextStrengthFocusCue? {
        val json = tryParseJsonObject(rawJson) ?: return null
        return decodeNextStrengthFocusJson(json, "", "", System.currentTimeMillis())
    }

    /**
     * Serializes [swap] to JSON for Room `coaching_cues` storage.
     *
     * @param swap [ProposedStrengthSwap] to encode.
     */
    fun encodeProposedStrengthSwap(swap: ProposedStrengthSwap): String = JSONObject()
        .put("templateId", swap.templateId)
        .put("fromExerciseId", swap.fromExerciseId)
        .put("toExerciseId", swap.toExerciseId)
        .put("reason", swap.reason)
        .put("createdAtEpochMillis", swap.createdAtEpochMillis)
        .toString()

    /**
     * Decodes a persisted [ProposedStrengthSwap] JSON string, returning `null` if malformed.
     *
     * @param rawJson JSON string stored in `coaching_cues.payloadJson`.
     */
    fun decodeProposedStrengthSwap(rawJson: String): ProposedStrengthSwap? {
        val json = tryParseJsonObject(rawJson) ?: return null
        return decodeProposedSwapJson(json, "", System.currentTimeMillis())
    }

    /**
     * Serializes [bodyNote] to JSON for Room `coaching_cues` storage.
     *
     * @param bodyNote [CrossModalBodyNote] to encode.
     */
    fun encodeBodyNote(bodyNote: CrossModalBodyNote): String = JSONObject()
        .put("note", bodyNote.note)
        .put("suggestedRunCapDeltaBpm", bodyNote.suggestedRunCapDeltaBpm)
        .put("createdAtEpochMillis", bodyNote.createdAtEpochMillis)
        .put("expiresAtEpochMillis", bodyNote.expiresAtEpochMillis)
        .toString()

    /**
     * Decodes a persisted [CrossModalBodyNote] JSON string, returning `null` if malformed.
     *
     * @param rawJson JSON string stored in `coaching_cues.payloadJson`.
     */
    fun decodeBodyNote(rawJson: String): CrossModalBodyNote? {
        val json = tryParseJsonObject(rawJson) ?: return null
        return decodeBodyNoteJson(json, System.currentTimeMillis())
    }

    /**
     * Applies a multi-variant Gemini tailoring JSON reply onto deterministic [baselineVariants],
     * returning a complete [TailoredVariantsBundle] with `isCoachRefined = true` or `null` if invalid.
     *
     * @param rawReply Raw Gemini JSON response containing `rationale` and `variants`.
     * @param baselineVariants Deterministic baseline plans keyed by `"fresh"`, `"normal"`, `"sore"`, `"express30"`.
     * @param templateId Target template slug.
     * @param lastSessionId Latest completed session ID (or `"none"`).
     * @param dateKey Local ISO date string (`YYYY-MM-DD`).
     */
    fun parseTailoredVariantsBundle(
        rawReply: String,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        templateId: String,
        lastSessionId: String,
        dateKey: String,
    ): TailoredVariantsBundle? {
        val json = tryParseJsonObject(stripCodeFences(rawReply)) ?: return null
        val variantsObj = json.optJSONObject("variants") ?: return null
        val sharedRationale = json.optString("rationale", "").trim()
        val refinedMap = LinkedHashMap<String, TailoredWorkoutPlan>()
        baselineVariants.forEach { (variantKey, baselinePlan) ->
            val overrideObj = variantsObj.optJSONObject(variantKey)
            refinedMap[variantKey] = if (overrideObj == null) {
                baselinePlan
            } else {
                applyVariantOverride(baselinePlan, overrideObj, sharedRationale)
            }
        }
        return TailoredVariantsBundle(
            templateId = templateId,
            lastSessionId = lastSessionId,
            dateKey = dateKey,
            rationale = sharedRationale.ifEmpty { baselineVariants.values.firstOrNull()?.rationale.orEmpty() },
            variants = refinedMap,
        )
    }

    /**
     * Serializes a [TailoredVariantsBundle] for same-day Room caching inside `coaching_cues`.
     *
     * @param bundle [TailoredVariantsBundle] to serialize.
     */
    fun encodeTailoredVariantsBundle(bundle: TailoredVariantsBundle): String {
        val variantsJson = JSONObject()
        bundle.variants.forEach { (key, plan) ->
            variantsJson.put(key, encodeTailoredPlan(plan))
        }
        return JSONObject()
            .put("templateId", bundle.templateId)
            .put("lastSessionId", bundle.lastSessionId)
            .put("dateKey", bundle.dateKey)
            .put("rationale", bundle.rationale)
            .put("variants", variantsJson)
            .toString()
    }

    /**
     * Decodes a cached [TailoredVariantsBundle] from Room `coaching_cues.payloadJson`, preserving
     * deterministic structural fields from [baselineVariants] while restoring Gemini refinements.
     *
     * @param rawJson Persisted JSON payload string.
     * @param baselineVariants Deterministic baseline plans used as structural templates.
     */
    fun decodeTailoredVariantsBundle(
        rawJson: String,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
    ): TailoredVariantsBundle? {
        val json = tryParseJsonObject(rawJson) ?: return null
        val variantsObj = json.optJSONObject("variants") ?: return null
        val templateId = json.optString("templateId", "").trim()
        val lastSessionId = json.optString("lastSessionId", "").trim()
        val dateKey = json.optString("dateKey", "").trim()
        val rationale = json.optString("rationale", "").trim()
        if (templateId.isEmpty() || dateKey.isEmpty()) return null
        val restored = LinkedHashMap<String, TailoredWorkoutPlan>()
        baselineVariants.forEach { (key, baseline) ->
            val savedPlanObj = variantsObj.optJSONObject(key)
            restored[key] = if (savedPlanObj == null) baseline else decodeTailoredPlan(savedPlanObj, baseline)
        }
        return TailoredVariantsBundle(
            templateId = templateId,
            lastSessionId = lastSessionId,
            dateKey = dateKey,
            rationale = rationale,
            variants = restored,
        )
    }

    /**
     * Encodes a single [TailoredWorkoutPlan] snapshot for same-day Room caching.
     *
     * @param plan [TailoredWorkoutPlan] to serialize.
     */
    private fun encodeTailoredPlan(plan: TailoredWorkoutPlan): JSONObject {
        val exercisesArr = JSONArray()
        plan.exerciseDiffs.forEach { diff ->
            val topSet = diff.prescribedSets.firstOrNull { it.setType == SetType.TOP }
                ?: diff.prescribedSets.firstOrNull { it.setType != SetType.WARMUP }
            exercisesArr.put(
                JSONObject()
                    .put("exerciseId", diff.exerciseId)
                    .putOpt("topWeightLbs", topSet?.weightLbs)
                    .putOpt("targetRir", topSet?.targetRir)
                    .put("summaryBeforeAfter", diff.summaryBeforeAfter),
            )
        }
        val circuitObj = plan.circuitSpec?.let { spec ->
            JSONObject()
                .put("rounds", spec.prescribedRounds)
                .put("workSeconds", spec.prescribedWorkSeconds)
        }
        return JSONObject()
            .put("rationale", plan.rationale)
            .put("focusBadge", plan.focusBadge)
            .put("isCoachRefined", plan.isCoachRefined)
            .put("exercises", exercisesArr)
            .putOpt("circuit", circuitObj)
    }

    /**
     * Rehydrates a cached [TailoredWorkoutPlan] JSON object onto [baseline].
     *
     * @param savedObj Persisted plan JSON object.
     * @param baseline Deterministic baseline plan supplying structural metadata.
     */
    private fun decodeTailoredPlan(
        savedObj: JSONObject,
        baseline: TailoredWorkoutPlan,
    ): TailoredWorkoutPlan {
        val applied = applyVariantOverride(baseline, savedObj, savedObj.optString("rationale", ""))
        return applied.copy(isCoachRefined = savedObj.optBoolean("isCoachRefined", true))
    }

    /**
     * Merges Gemini's per-variant load/circuit overrides cleanly onto [baseline].
     *
     * @param baseline Deterministic baseline [TailoredWorkoutPlan].
     * @param overrideObj Gemini JSON object for this readiness/time variant.
     * @param fallbackRationale Shared rationale if variant-specific rationale is absent.
     */
    private fun applyVariantOverride(
        baseline: TailoredWorkoutPlan,
        overrideObj: JSONObject,
        fallbackRationale: String,
    ): TailoredWorkoutPlan {
        val rationale = overrideObj.optString("rationale", "").trim().ifEmpty {
            fallbackRationale.ifEmpty { baseline.rationale }
        }
        val focusBadge = overrideObj.optString("focusBadge", "").trim().ifEmpty { baseline.focusBadge }
        val updatedCircuit = refineCircuitSpec(
            baselineSpec = baseline.circuitSpec,
            baselineDiffs = baseline.exerciseDiffs,
            circuitObj = overrideObj.optJSONObject("circuit"),
        )
        val refinedDiffs = refineExerciseDiffs(baseline.exerciseDiffs, overrideObj.optJSONArray("exercises"))
        val updatedDiffs = propagateCircuitSpecToDiffs(
            diffs = refinedDiffs,
            baselineSpec = baseline.circuitSpec,
            updatedCircuit = updatedCircuit,
        )
        return baseline.copy(
            rationale = rationale,
            focusBadge = focusBadge,
            exerciseDiffs = updatedDiffs,
            circuitSpec = updatedCircuit,
            isCoachRefined = true,
        )
    }

    /**
     * Applies optional Gemini exercise weight/RIR refinements to [diffs] while keeping warm-ups
     * proportional (`70%` of top load) and clamping RIR into `0..4`.
     *
     * @param diffs Baseline deterministic exercise diffs.
     * @param exercisesArray Optional JSON array of `{ exerciseId, topWeightLbs, targetRir }`.
     */
    private fun refineExerciseDiffs(
        diffs: List<TailoredExerciseDiff>,
        exercisesArray: JSONArray?,
    ): List<TailoredExerciseDiff> {
        if (exercisesArray == null || exercisesArray.length() == 0) return diffs
        val overridesById = HashMap<String, JSONObject>()
        for (i in 0 until exercisesArray.length()) {
            val item = exercisesArray.optJSONObject(i) ?: continue
            val id = item.optString("exerciseId", "").trim()
            if (id.isNotEmpty()) overridesById[id] = item
        }
        return diffs.map { diff ->
            val item = overridesById[diff.exerciseId] ?: return@map diff
            applySingleExerciseOverride(diff, item)
        }
    }

    /**
     * Updates a single [TailoredExerciseDiff] from Gemini's JSON override object.
     *
     * @param diff Baseline exercise diff.
     * @param overrideJson JSON object with optional `topWeightLbs`, `targetRir`, and `summaryBeforeAfter`.
     */
    private fun applySingleExerciseOverride(
        diff: TailoredExerciseDiff,
        overrideJson: JSONObject,
    ): TailoredExerciseDiff {
        val rawTopWeight = if (overrideJson.has("topWeightLbs") && !overrideJson.isNull("topWeightLbs")) {
            overrideJson.optDouble("topWeightLbs", Double.NaN)
        } else {
            Double.NaN
        }
        val refinedTopWeight = if (rawTopWeight.isFinite() && rawTopWeight >= 0.0) {
            StrengthContinuityEngine.roundToTwoPointFive(rawTopWeight)
        } else {
            null
        }
        val rawTargetRir = if (overrideJson.has("targetRir") && !overrideJson.isNull("targetRir")) {
            overrideJson.optInt("targetRir", -1)
        } else {
            -1
        }
        val refinedRir = if (rawTargetRir in StrengthMetrics.MIN_RIR..StrengthMetrics.MAX_RIR) {
            rawTargetRir
        } else {
            null
        }
        val updatedSets = rescaleSetsForOverride(
            sets = diff.prescribedSets,
            refinedTopWeight = refinedTopWeight,
            refinedRir = refinedRir,
            isAssistedMovement = diff.isAssistedMovement,
        )
        val summary = StrengthContinuityEngine.formatExerciseDiffSummary(
            previousTopWeightLbs = diff.previousTopWeightLbs,
            prescribedSets = updatedSets,
            isAssistedMovement = diff.isAssistedMovement,
        )
        return diff.copy(prescribedSets = updatedSets, summaryBeforeAfter = summary)
    }

    /**
     * Rescales [sets] cleanly when Gemini adjusts the top load or target RIR.
     *
     * @param sets Baseline prescribed sets.
     * @param refinedTopWeight Optional refined top-set load in pounds.
     * @param refinedRir Optional refined working target RIR (`0..4`).
     * @param isAssistedMovement `true` when machine counterweight assistance applies (`+15 lb` easier warm-up).
     */
    private fun rescaleSetsForOverride(
        sets: List<PrescribedSetSpec>,
        refinedTopWeight: Double?,
        refinedRir: Int?,
        isAssistedMovement: Boolean = false,
    ): List<PrescribedSetSpec> {
        val hasExplicitTopSet = sets.any { it.setType == SetType.TOP }
        val currentTopWeight = sets.firstOrNull { it.setType == SetType.TOP }?.weightLbs
            ?: sets.firstOrNull { it.setType != SetType.WARMUP }?.weightLbs
        val ratio = if (refinedTopWeight != null && currentTopWeight != null && currentTopWeight > 0.0) {
            (refinedTopWeight / currentTopWeight).coerceIn(0.65, 1.15)
        } else {
            1.0
        }
        return sets.map { spec ->
            if (spec.isTimedSet) return@map spec
            val nextWeight = when {
                refinedTopWeight == null -> spec.weightLbs
                spec.setType == SetType.WARMUP -> computeRefinedWarmupWeight(refinedTopWeight, isAssistedMovement)
                spec.setType == SetType.TOP || !hasExplicitTopSet -> refinedTopWeight
                isAssistedMovement && currentTopWeight != null -> StrengthContinuityEngine.roundToTwoPointFive(
                    (spec.weightLbs + (refinedTopWeight - currentTopWeight)).coerceAtLeast(0.0),
                )
                else -> StrengthContinuityEngine.roundToTwoPointFive(spec.weightLbs * ratio)
            }
            val nextRir = if (spec.setType == SetType.WARMUP) null else (refinedRir ?: spec.targetRir)
            spec.copy(weightLbs = nextWeight, targetRir = nextRir)
        }
    }

    /**
     * Computes warm-up weight from [refinedTopWeight], adding counterweight assistance for assisted
     * movements instead of multiplying by `0.70`.
     *
     * @param refinedTopWeight Refined top-set load in pounds.
     * @param isAssistedMovement `true` when counterweight assistance applies.
     */
    private fun computeRefinedWarmupWeight(
        refinedTopWeight: Double,
        isAssistedMovement: Boolean,
    ): Double {
        if (refinedTopWeight <= 0.0) return 0.0
        return if (isAssistedMovement) {
            StrengthContinuityEngine.roundToTwoPointFive(refinedTopWeight + ASSISTED_WARMUP_OFFSET_LBS)
        } else {
            StrengthContinuityEngine.roundToTwoPointFive(refinedTopWeight * WARMUP_RATIO)
        }
    }

    /**
     * Applies optional Gemini round/work-duration refinements onto [baselineSpec], estimating total
     * duration dynamically from actual main vs. finisher stations in [baselineDiffs].
     *
     * @param baselineSpec Deterministic circuit specification, or `null` for non-circuit workouts.
     * @param baselineDiffs Baseline [TailoredExerciseDiff] stations belonging to the circuit.
     * @param circuitObj Optional Gemini JSON object with `rounds` and `workSeconds`.
     */
    private fun refineCircuitSpec(
        baselineSpec: TailoredCircuitSpec?,
        baselineDiffs: List<TailoredExerciseDiff>,
        circuitObj: JSONObject?,
    ): TailoredCircuitSpec? {
        if (baselineSpec == null || circuitObj == null) return baselineSpec
        val rounds = circuitObj.optInt("rounds", baselineSpec.prescribedRounds).coerceIn(1, 8)
        val workSec = circuitObj.optInt("workSeconds", baselineSpec.prescribedWorkSeconds).coerceIn(20, 90)
        val hasExplicitMain = baselineDiffs.any { isMainCircuitDiff(it, baselineSpec) }
        val mainDiffs = if (hasExplicitMain) {
            baselineDiffs.filter { isMainCircuitDiff(it, baselineSpec) }
        } else {
            baselineDiffs.filter { it.prescribedSets.firstOrNull()?.isTimedSet == true }
        }
        val mainStationCount = mainDiffs.size.coerceAtLeast(MIN_POSITIVE_INT)
        val finisherSeconds = if (hasExplicitMain) {
            baselineDiffs
                .filterNot { isMainCircuitDiff(it, baselineSpec) }
                .sumOf { diff -> diff.prescribedSets.firstOrNull()?.repsOrSeconds?.coerceAtLeast(0) ?: 0 }
        } else {
            0
        }
        val mainCycleSeconds = rounds * (workSec + baselineSpec.prescribedTransitionSeconds) * mainStationCount
        val restTotalSeconds = (rounds - 1).coerceAtLeast(0) * baselineSpec.prescribedRestSeconds
        val estMinutes = ((mainCycleSeconds + restTotalSeconds + finisherSeconds) / 60.0)
            .roundToInt()
            .coerceAtLeast(MIN_POSITIVE_INT)
        return baselineSpec.copy(
            prescribedRounds = rounds,
            prescribedWorkSeconds = workSec,
            estimatedTotalMinutes = estMinutes,
        )
    }

    /**
     * Propagates updated circuit `prescribedRounds` and `prescribedWorkSeconds` into main-station
     * [TailoredExerciseDiff] entries so `TailorWorkoutSheet` rows and cloned sessions match.
     *
     * @param diffs Refined [TailoredExerciseDiff] list.
     * @param baselineSpec Original deterministic [TailoredCircuitSpec], or `null`.
     * @param updatedCircuit Refined [TailoredCircuitSpec], or `null`.
     */
    private fun propagateCircuitSpecToDiffs(
        diffs: List<TailoredExerciseDiff>,
        baselineSpec: TailoredCircuitSpec?,
        updatedCircuit: TailoredCircuitSpec?,
    ): List<TailoredExerciseDiff> {
        if (baselineSpec == null || updatedCircuit == null) return diffs
        val roundsChanged = updatedCircuit.prescribedRounds != baselineSpec.prescribedRounds
        val workChanged = updatedCircuit.prescribedWorkSeconds != baselineSpec.prescribedWorkSeconds
        if (!roundsChanged && !workChanged) return diffs

        val targetRounds = updatedCircuit.prescribedRounds.coerceAtLeast(MIN_POSITIVE_INT)
        val targetWorkSec = updatedCircuit.prescribedWorkSeconds.coerceAtLeast(MIN_POSITIVE_INT)
        val hasExplicitMain = diffs.any { isMainCircuitDiff(it, baselineSpec) }
        return diffs.map { diff ->
            val isMain = if (hasExplicitMain) {
                isMainCircuitDiff(diff, baselineSpec)
            } else {
                diff.prescribedSets.firstOrNull()?.isTimedSet == true
            }
            if (!isMain) return@map diff
            val templateSet = diff.prescribedSets.lastOrNull() ?: PrescribedSetSpec(
                setNumber = 1,
                setType = SetType.WORKING,
                weightLbs = 0.0,
                repsOrSeconds = targetWorkSec,
                isTimedSet = true,
                targetRir = null,
            )
            val updatedSets = (1..targetRounds).map { setNum ->
                val source = diff.prescribedSets.getOrNull(setNum - 1) ?: templateSet
                source.copy(
                    setNumber = setNum,
                    repsOrSeconds = targetWorkSec,
                    isTimedSet = true,
                )
            }
            val summary = if ((updatedSets.firstOrNull()?.weightLbs ?: 0.0) <= 0.0) {
                "${targetWorkSec}s × ${updatedSets.size} rounds"
            } else {
                StrengthContinuityEngine.formatExerciseDiffSummary(
                    previousTopWeightLbs = diff.previousTopWeightLbs,
                    prescribedSets = updatedSets,
                    isAssistedMovement = diff.isAssistedMovement,
                )
            }
            diff.copy(prescribedSets = updatedSets, summaryBeforeAfter = summary)
        }
    }

    /**
     * Returns `true` when [diff] represents a main circuit station matching [baselineSpec]'s
     * prescribed work interval and round count.
     *
     * @param diff Candidate [TailoredExerciseDiff].
     * @param baselineSpec Baseline [TailoredCircuitSpec] supplying expected rounds and work seconds.
     */
    private fun isMainCircuitDiff(
        diff: TailoredExerciseDiff,
        baselineSpec: TailoredCircuitSpec,
    ): Boolean {
        val firstSet = diff.prescribedSets.firstOrNull() ?: return false
        return firstSet.isTimedSet &&
            firstSet.repsOrSeconds == baselineSpec.prescribedWorkSeconds &&
            diff.prescribedSets.size == baselineSpec.prescribedRounds
    }

    /**
     * Strips ```json or ``` markdown code fences surrounding an LLM JSON response.
     *
     * @param rawContent Raw model output text.
     */
    private fun stripCodeFences(rawContent: String): String {
        val trimmed = rawContent.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val withoutOpenFence = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        return withoutOpenFence.removeSuffix("```").trim()
    }

    /**
     * Attempts to parse [candidate] as a [JSONObject], returning `null` if invalid JSON.
     *
     * @param candidate Trimmed string candidate.
     */
    private fun tryParseJsonObject(candidate: String): JSONObject? {
        if (!candidate.startsWith("{")) return null
        return try {
            JSONObject(candidate)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns `true` when [json] carries structured debrief sections (`whatWentWell`, `diagnosis`, or `headline`).
     *
     * @param json Parsed root [JSONObject].
     */
    private fun isDebriefJson(json: JSONObject): Boolean =
        json.has("whatWentWell") || json.has("diagnosis") || json.has("headline")

    /**
     * Decodes a [StructuredCoachDebrief] from [json], returning `null` if all core fields are empty.
     */
    private fun decodeDebriefFromJson(
        json: JSONObject,
        sourceSessionId: String,
        sourceLabel: String,
        templateId: String,
        nowEpochMillis: Long,
    ): StructuredCoachDebrief? {
        val headline = json.optString("headline", "").trim()
        val whatWentWell = readStringList(json.optJSONArray("whatWentWell"))
        val diagnosis = readStringList(json.optJSONArray("diagnosis"))
        if (headline.isEmpty() && whatWentWell.isEmpty() && diagnosis.isEmpty()) return null
        val runFocus = json.optJSONObject("nextRunFocus")?.let { obj ->
            decodeNextRunFocusJson(obj, sourceSessionId, sourceLabel, nowEpochMillis)
        }
        val strengthFocus = json.optJSONObject("nextStrengthFocus")?.let { obj ->
            decodeNextStrengthFocusJson(obj, templateId, sourceSessionId, nowEpochMillis)
        }
        return StructuredCoachDebrief(
            headline = headline.ifEmpty { "Workout Analysis" },
            whatWentWell = whatWentWell,
            diagnosis = diagnosis,
            nextRunFocus = runFocus,
            nextStrengthFocus = strengthFocus,
        )
    }

    /**
     * Decodes a [CoachFollowUpEnvelope] from [json], returning `null` when `replyMarkdown` is absent.
     */
    private fun decodeFollowUpFromJson(
        json: JSONObject,
        sourceSessionId: String,
        sourceLabel: String,
        templateId: String,
        nowEpochMillis: Long,
    ): CoachFollowUpEnvelope? {
        val replyMarkdown = json.optString("replyMarkdown", "").trim()
        if (replyMarkdown.isEmpty()) return null
        val proposedRun = json.optJSONObject("proposedRunFocus")?.let { obj ->
            decodeNextRunFocusJson(obj, sourceSessionId, sourceLabel, nowEpochMillis)
        }
        val proposedSwap = json.optJSONObject("proposedStrengthSwap")?.let { obj ->
            decodeProposedSwapJson(obj, templateId, nowEpochMillis)
        }
        val bodyNoteObj = json.optJSONObject("bodyNote") ?: json.optJSONObject("crossModalBodyNote")
        val bodyNote = bodyNoteObj?.let { obj -> decodeBodyNoteJson(obj, nowEpochMillis) }
        return CoachFollowUpEnvelope(
            replyMarkdown = replyMarkdown,
            proposedRunFocus = proposedRun,
            proposedStrengthSwap = proposedSwap,
            bodyNote = bodyNote,
        )
    }

    /**
     * Decodes a [NextRunFocusCue] JSON object using fallback provenance values when omitted by Gemini.
     */
    private fun decodeNextRunFocusJson(
        json: JSONObject,
        fallbackSessionId: String,
        fallbackSourceLabel: String,
        nowEpochMillis: Long,
    ): NextRunFocusCue? {
        val openingPace = json.optString("openingPaceChip", "").trim()
        val durabilityGoal = json.optString("durabilityGoalChip", "").trim()
        val summaryLine = json.optString("summaryLine", "").trim()
        if (openingPace.isEmpty() && durabilityGoal.isEmpty() && summaryLine.isEmpty()) return null
        val sessionId = json.optString("sourceSessionId", "").trim().ifEmpty { fallbackSessionId }
        val sourceLabel = json.optString("sourceLabel", "").trim().ifEmpty { fallbackSourceLabel }
        val rawCap = if (json.has("wholeRunCapBpm") && !json.isNull("wholeRunCapBpm")) {
            json.optInt("wholeRunCapBpm", -1).takeIf { it in 80..210 }
        } else {
            null
        }
        val createdAt = json.optLong("createdAtEpochMillis", nowEpochMillis)
        return NextRunFocusCue(
            sourceSessionId = sessionId,
            sourceLabel = sourceLabel,
            wholeRunCapBpm = rawCap,
            openingPaceChip = openingPace.ifEmpty { "Easy Zone 2 start" },
            durabilityGoalChip = durabilityGoal.ifEmpty { "Steady continuous Z2" },
            summaryLine = summaryLine,
            createdAtEpochMillis = createdAt,
            isCoachUpgraded = json.optBoolean("isCoachUpgraded", true),
        )
    }

    /**
     * Decodes a [NextStrengthFocusCue] JSON object using fallback IDs when omitted by Gemini.
     */
    private fun decodeNextStrengthFocusJson(
        json: JSONObject,
        fallbackTemplateId: String,
        fallbackSessionId: String,
        nowEpochMillis: Long,
    ): NextStrengthFocusCue? {
        val headline = json.optString("headline", "").trim()
        val hint = json.optString("loadAdjustmentHint", "").trim()
        if (headline.isEmpty() && hint.isEmpty()) return null
        return NextStrengthFocusCue(
            templateId = json.optString("templateId", "").trim().ifEmpty { fallbackTemplateId },
            sourceSessionId = json.optString("sourceSessionId", "").trim().ifEmpty { fallbackSessionId },
            headline = headline.ifEmpty { "Next Lift Focus" },
            loadAdjustmentHint = hint,
            createdAtEpochMillis = json.optLong("createdAtEpochMillis", nowEpochMillis),
        )
    }

    /**
     * Decodes a [ProposedStrengthSwap] JSON object.
     */
    private fun decodeProposedSwapJson(
        json: JSONObject,
        fallbackTemplateId: String,
        nowEpochMillis: Long,
    ): ProposedStrengthSwap? {
        val fromId = json.optString("fromExerciseId", "").trim()
        val toId = json.optString("toExerciseId", "").trim()
        val reason = json.optString("reason", "").trim()
        if (toId.isEmpty() || reason.isEmpty()) return null
        return ProposedStrengthSwap(
            templateId = json.optString("templateId", "").trim().ifEmpty { fallbackTemplateId },
            fromExerciseId = fromId,
            toExerciseId = toId,
            reason = reason,
            createdAtEpochMillis = json.optLong("createdAtEpochMillis", nowEpochMillis),
        )
    }

    /**
     * Decodes a [CrossModalBodyNote] JSON object, computing a 7-day expiration when omitted.
     */
    private fun decodeBodyNoteJson(
        json: JSONObject,
        nowEpochMillis: Long,
    ): CrossModalBodyNote? {
        val note = json.optString("note", "").trim()
        if (note.isEmpty()) return null
        val delta = json.optInt("suggestedRunCapDeltaBpm", 0).coerceIn(-15, 0)
        val createdAt = json.optLong("createdAtEpochMillis", nowEpochMillis)
        val expiresAt = json.optLong("expiresAtEpochMillis", createdAt + CoachingCueKeys.BODY_NOTE_TTL_MILLIS)
        return CrossModalBodyNote(
            note = note,
            suggestedRunCapDeltaBpm = delta,
            createdAtEpochMillis = createdAt,
            expiresAtEpochMillis = expiresAt,
        )
    }

    /**
     * Extracts trimmed non-blank strings from an optional [JSONArray].
     */
    private fun readStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optString(index, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }
}
