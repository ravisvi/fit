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
    private const val INITIAL_SEARCH_INDEX: Int = 0
    private const val SINGLE_ITEM_COUNT: Int = 1
    private val FOLLOW_UP_TEXT_KEYS: List<String> = listOf(
        "replyMarkdown",
        "reply",
        "message",
        "response",
        "answer",
        "text",
        "summary",
    )
    private val FOLLOW_UP_DELTA_KEYS: Set<String> = setOf(
        "proposedRunFocus",
        "proposedStrengthSwap",
        "bodyNote",
        "crossModalBodyNote",
    )
    private val GENERIC_WRAPPER_KEYS: Set<String> = setOf(
        "content",
        "output",
        "body",
        "value",
        "data",
        "result",
    )
    private val FENCED_CODE_BLOCK_REGEX: Regex = Regex("""```(?:[a-zA-Z0-9_-]+)?\s*\n([\s\S]*?)```""")
    private val TRAILING_COMMA_REGEX: Regex = Regex(""",\s*([}\]])""")
    private val CAMEL_CASE_BOUNDARY_REGEX: Regex = Regex("""([a-z0-9])([A-Z])""")
    private val KEY_SEPARATOR_REGEX: Regex = Regex("""[_-]+""")
    private val WHITESPACE_REGEX: Regex = Regex("""\s+""")
    private val STRICT_JSON_PUNCTUATION: Set<Char> = setOf('{', '}', '[', ']', ':', ',')
    private val STRICT_JSON_LITERALS: Set<String> = setOf("true", "false", "null")
    private val STRICT_JSON_NUMBER_REGEX: Regex = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

    /**
     * Parses a raw Gemini [rawContent] reply into either [ParsedCoachTurn.Debrief] or
     * [ParsedCoachTurn.FollowUp], unwrapping root JSON arrays (`[{...}]`), fenced/preamble JSON,
     * alternate conversational keys, and unexpected JSON shapes cleanly so raw JSON never leaks.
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
        val parsedJson = parseJsonPayload(rawContent)
            ?: return ParsedCoachTurn.FollowUp(CoachFollowUpEnvelope(replyMarkdown = rawContent.trim()))
        val rootObject = unwrapRootJsonObject(parsedJson)
        if (rootObject != null) {
            if (isDebriefJson(rootObject)) {
                decodeDebriefFromJson(rootObject, sourceSessionId, sourceLabel, templateId, nowEpochMillis)
                    ?.let { debrief -> return ParsedCoachTurn.Debrief(debrief) }
            }
            decodeFollowUpFromJson(rootObject, sourceSessionId, sourceLabel, templateId, nowEpochMillis)
                ?.let { followUp -> return ParsedCoachTurn.FollowUp(followUp) }
        }
        val readableFallback = formatJsonValueAsMarkdown(parsedJson).ifBlank { rawContent.trim() }
        return ParsedCoachTurn.FollowUp(CoachFollowUpEnvelope(replyMarkdown = readableFallback))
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
     * Serializes a list of [ExerciseCoachNote] entries for Room `coaching_cues` storage.
     *
     * @param notes Ordered historical [ExerciseCoachNote] items (newest first).
     */
    fun encodeExerciseCoachNotes(notes: List<ExerciseCoachNote>): String {
        val array = JSONArray()
        notes.forEach { entry ->
            array.put(
                JSONObject()
                    .put("exerciseId", entry.exerciseId)
                    .put("note", entry.note)
                    .put("sourceWorkoutKey", entry.sourceWorkoutKey)
                    .put("createdAtEpochMillis", entry.createdAtEpochMillis),
            )
        }
        return array.toString()
    }

    /**
     * Decodes a persisted JSON array of [ExerciseCoachNote] entries, returning an empty list when malformed.
     *
     * @param rawJson JSON array string stored in `coaching_cues.payloadJson`.
     */
    fun decodeExerciseCoachNotes(rawJson: String): List<ExerciseCoachNote> {
        val array = tryParseJsonArray(rawJson.trim()) ?: return emptyList()
        return decodeExerciseNotesArray(array, fallbackWorkoutKey = "", fallbackTimestampMillis = 0L)
    }

    /**
     * Serializes [metadata] for Room `coaching_cues` storage to support timestamp-based run thread recovery.
     *
     * @param metadata [RunThreadMetadata] linking a run thread key to its start timestamp and duration.
     */
    fun encodeRunThreadMetadata(metadata: RunThreadMetadata): String = JSONObject()
        .put("workoutKey", metadata.workoutKey)
        .put("startTimeEpochMillis", metadata.startTimeEpochMillis)
        .put("durationSeconds", metadata.durationSeconds)
        .toString()

    /**
     * Decodes a persisted [RunThreadMetadata] JSON string, returning `null` if malformed or incomplete.
     *
     * @param rawJson JSON string stored in `coaching_cues.payloadJson`.
     */
    fun decodeRunThreadMetadata(rawJson: String): RunThreadMetadata? {
        val json = tryParseJsonObject(rawJson.trim()) ?: return null
        val workoutKey = optNonNullString(json, "workoutKey")
        val startMillis = json.optLong("startTimeEpochMillis", 0L)
        if (workoutKey.isEmpty() || startMillis <= 0L) return null
        val durationSeconds = json.optLong("durationSeconds", 0L).coerceAtLeast(0L)
        return RunThreadMetadata(
            workoutKey = workoutKey,
            startTimeEpochMillis = startMillis,
            durationSeconds = durationSeconds,
        )
    }

    /**
     * Extracts a compact 1-line Coach takeaway snippet from a workout's persisted [messages] for
     * display beneath completed run and strength cards. Prefers a structured debrief headline and
     * falls back to the first clean sentence of the latest assistant reply.
     *
     * @param messages Chronological [CoachChatMessage] list for a workout thread.
     */
    fun extractCoachSnippet(messages: List<CoachChatMessage>): String? {
        val modelMessages = messages.filter { msg -> msg.role == CoachRole.MODEL && msg.content.isNotBlank() }
        if (modelMessages.isEmpty()) return null
        var fallbackLine: String? = null
        modelMessages.asReversed().forEach { message ->
            when (val parsed = parseModelReply(rawContent = message.content)) {
                is ParsedCoachTurn.Debrief -> {
                    val headline = parsed.debrief.headline.trim()
                    if (headline.isNotEmpty() && !headline.equals("Workout Analysis", ignoreCase = true)) {
                        return headline
                    }
                    val firstBullet = parsed.debrief.whatWentWell.firstOrNull()
                        ?: parsed.debrief.diagnosis.firstOrNull()
                    if (!firstBullet.isNullOrBlank()) return firstBullet.trim()
                }
                is ParsedCoachTurn.FollowUp -> {
                    if (fallbackLine == null) {
                        fallbackLine = extractFirstCleanLine(parsed.envelope.replyMarkdown)
                    }
                }
            }
        }
        return fallbackLine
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
        val parsed = parseJsonPayload(rawReply) ?: return null
        val json = unwrapRootJsonObject(parsed, preferredKey = "variants") ?: return null
        val variantsObj = json.optJSONObject("variants") ?: return null
        val sharedRationale = optNonNullString(json, "rationale")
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
        val rationale = optNonNullString(overrideObj, "rationale").ifEmpty {
            fallbackRationale.ifEmpty { baseline.rationale }
        }
        val focusBadge = optNonNullString(overrideObj, "focusBadge").ifEmpty { baseline.focusBadge }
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
     * Parses [rawContent] into a [JSONObject] or [JSONArray], stripping code fences, optional
     * preamble/postamble prose, and trailing commas while avoiding false positives on inline
     * bracketed numbers inside ordinary prose.
     *
     * @param rawContent Raw model output text.
     */
    private fun parseJsonPayload(rawContent: String): Any? {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) return null
        val fencedContent = extractCodeBlockContent(trimmed)
        if (fencedContent != null) {
            return tryParseDirectJsonValue(fencedContent, allowPrimitiveArray = true)
                ?: extractEmbeddedJsonValue(fencedContent)
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return tryParseDirectJsonValue(trimmed, allowPrimitiveArray = true)
                ?: extractEmbeddedJsonValue(trimmed)
        }
        return extractEmbeddedJsonValue(trimmed)
    }

    /**
     * Strips leading/trailing markdown code fences or extracts the first fenced block whose body
     * begins with `{` or `[`.
     *
     * @param trimmed Trimmed raw model output text.
     */
    private fun extractCodeBlockContent(trimmed: String): String? {
        if (trimmed.startsWith("```")) {
            val firstNewline = trimmed.indexOf('\n')
            val withoutOpen = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
            val closeIdx = withoutOpen.lastIndexOf("```")
            val body = if (closeIdx >= 0) withoutOpen.substring(0, closeIdx) else withoutOpen
            return body.trim()
        }
        val match = FENCED_CODE_BLOCK_REGEX.findAll(trimmed)
            .map { it.groupValues[1].trim() }
            .firstOrNull { block -> block.startsWith("{") || block.startsWith("[") }
        return match
    }

    /**
     * Scans [text] for the first balanced JSON object `{...}` or object-containing JSON array
     * `[{...}]`, skipping non-JSON bracketed text such as `[see note]` or `[126, 144]`.
     *
     * @param text Candidate response text that may contain preamble or trailing notes.
     */
    private fun extractEmbeddedJsonValue(text: String): Any? {
        var cursor = INITIAL_SEARCH_INDEX
        while (cursor < text.length) {
            val nextStart = findNextJsonStart(text, cursor) ?: return null
            val slice = extractBalancedJsonSlice(text, nextStart)
            if (slice != null) {
                val parsed = tryParseDirectJsonValue(slice, allowPrimitiveArray = false)
                if (parsed != null) return parsed
            }
            cursor = nextStart + SINGLE_ITEM_COUNT
        }
        return null
    }

    /**
     * Returns the index of the next `{` or `[` at or after [fromIndex], or `null` if none exists.
     *
     * @param text Input string to scan.
     * @param fromIndex Inclusive start index for the scan.
     */
    private fun findNextJsonStart(
        text: String,
        fromIndex: Int,
    ): Int? {
        for (i in fromIndex until text.length) {
            if (text[i] == '{' || text[i] == '[') return i
        }
        return null
    }

    /**
     * Extracts a balanced `{...}` or `[...]` slice starting at [startIndex], respecting string
     * literals and backslash escapes.
     *
     * @param text Input string containing candidate JSON.
     * @param startIndex Index of the opening `{` or `[` character.
     */
    private fun extractBalancedJsonSlice(
        text: String,
        startIndex: Int,
    ): String? {
        val openChar = text[startIndex]
        val closeChar = if (openChar == '{') '}' else ']'
        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIndex until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
            } else if (ch == '\\' && inString) {
                escaped = true
            } else if (ch == '"') {
                inString = !inString
            } else if (!inString && ch == openChar) {
                depth++
            } else if (!inString && ch == closeChar) {
                depth--
                if (depth == 0) return text.substring(startIndex, i + 1)
            }
        }
        return null
    }

    /**
     * Attempts to parse [candidate] directly (or after stripping trailing commas) into a
     * [JSONObject] or [JSONArray].
     *
     * @param candidate Trimmed JSON candidate starting with `{` or `[`.
     * @param allowPrimitiveArray When `false`, rejects [JSONArray]s without any [JSONObject] items.
     */
    private fun tryParseDirectJsonValue(
        candidate: String,
        allowPrimitiveArray: Boolean,
    ): Any? {
        parseRawJsonValue(candidate, allowPrimitiveArray)?.let { return it }
        val withoutTrailingCommas = TRAILING_COMMA_REGEX.replace(candidate, "$1")
        if (withoutTrailingCommas == candidate) return null
        return parseRawJsonValue(withoutTrailingCommas, allowPrimitiveArray)
    }

    /**
     * Parses [candidate] strictly using RFC 8259 token guards before `org.json` so Android's
     * lenient `JSONTokener` never ignores trailing prose or accepts bare identifiers/single quotes.
     *
     * @param candidate JSON candidate string starting with `{` or `[`.
     * @param allowPrimitiveArray When `false`, rejects [JSONArray]s without any [JSONObject] items.
     */
    private fun parseRawJsonValue(
        candidate: String,
        allowPrimitiveArray: Boolean,
    ): Any? {
        if (candidate.isEmpty()) return null
        if (extractBalancedJsonSlice(candidate, INITIAL_SEARCH_INDEX)?.length != candidate.length) {
            return null
        }
        if (!hasStrictRfc8259Tokens(candidate)) return null
        if (candidate.startsWith("{")) return tryParseJsonObject(candidate)
        if (candidate.startsWith("[")) {
            val array = tryParseJsonArray(candidate) ?: return null
            if (!allowPrimitiveArray && !containsJsonObject(array)) return null
            if (allowPrimitiveArray && !containsJsonObjectOrString(array)) return null
            return array
        }
        return null
    }

    /**
     * Returns `true` when [candidate] contains only RFC 8259 JSON punctuation, whitespace,
     * double-quoted strings, `true`/`false`/`null` literals, and JSON numbers outside strings.
     *
     * @param candidate Full balanced `{...}` or `[...]` slice to validate.
     */
    private fun hasStrictRfc8259Tokens(candidate: String): Boolean {
        var i = INITIAL_SEARCH_INDEX
        while (i < candidate.length) {
            val ch = candidate[i]
            when {
                ch == '"' -> i = advancePastJsonString(candidate, i) ?: return false
                ch.isWhitespace() || ch in STRICT_JSON_PUNCTUATION -> i++
                else -> i = advancePastJsonLiteralOrNumber(candidate, i) ?: return false
            }
        }
        return true
    }

    /**
     * Advances past a double-quoted JSON string starting at [openQuoteIndex], returning the index
     * immediately after the closing `"`, or `null` if unterminated.
     *
     * @param candidate Input string containing a double-quoted literal.
     * @param openQuoteIndex Index of the opening `"` character.
     */
    private fun advancePastJsonString(
        candidate: String,
        openQuoteIndex: Int,
    ): Int? {
        var i = openQuoteIndex + SINGLE_ITEM_COUNT
        var escaped = false
        while (i < candidate.length) {
            val ch = candidate[i]
            if (escaped) {
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '"') {
                return i + SINGLE_ITEM_COUNT
            }
            i++
        }
        return null
    }

    /**
     * Advances past a bare RFC 8259 literal (`true`, `false`, `null`) or JSON number starting at
     * [startIndex], returning the next index or `null` on non-standard tokens (bare identifiers,
     * single quotes, `;`, `=`).
     *
     * @param candidate Input string containing candidate JSON.
     * @param startIndex Index of the first non-whitespace, non-punctuation character.
     */
    private fun advancePastJsonLiteralOrNumber(
        candidate: String,
        startIndex: Int,
    ): Int? {
        var end = startIndex
        while (end < candidate.length) {
            val ch = candidate[end]
            if (ch.isWhitespace() || ch in STRICT_JSON_PUNCTUATION) break
            end++
        }
        val token = candidate.substring(startIndex, end)
        val isValid = token in STRICT_JSON_LITERALS || STRICT_JSON_NUMBER_REGEX.matches(token)
        return if (isValid) end else null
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
     * Attempts to parse [candidate] as a [JSONArray], returning `null` if invalid JSON.
     *
     * @param candidate Trimmed string candidate.
     */
    private fun tryParseJsonArray(candidate: String): JSONArray? {
        if (!candidate.startsWith("[")) return null
        return try {
            JSONArray(candidate)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns `true` when [array] contains at least one [JSONObject] element.
     *
     * @param array Parsed [JSONArray] to inspect.
     */
    private fun containsJsonObject(array: JSONArray): Boolean {
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i) != null) return true
        }
        return false
    }

    /**
     * Returns `true` when [array] contains at least one non-null [JSONObject] or quoted [String]
     * element so numeric bracket ranges like `[126, 144]` or `[1]` remain plain text.
     *
     * @param array Parsed [JSONArray] validated against RFC 8259 tokens.
     */
    private fun containsJsonObjectOrString(array: JSONArray): Boolean {
        for (i in 0 until array.length()) {
            val element = array.opt(i) ?: continue
            if (element === JSONObject.NULL) continue
            if (element is JSONObject || element is String) return true
        }
        return false
    }

    /**
     * Unwraps a root [JSONObject] from either a [JSONObject] or a single-object [JSONArray]
     * wrapper (`[{...}]`).
     *
     * @param parsed Parsed root [JSONObject] or [JSONArray].
     * @param preferredKey Optional key required when selecting from a multi-element [JSONArray].
     */
    private fun unwrapRootJsonObject(
        parsed: Any,
        preferredKey: String? = null,
    ): JSONObject? {
        if (parsed is JSONObject) return parsed
        if (parsed !is JSONArray) return null
        val nonEmptyObjects = ArrayList<JSONObject>()
        for (i in 0 until parsed.length()) {
            val item = parsed.opt(i) ?: continue
            if (item === JSONObject.NULL) continue
            if (item is JSONObject) {
                if (item.length() > 0) nonEmptyObjects.add(item)
            } else if (preferredKey == null && item.toString().isNotBlank()) {
                return null
            }
        }
        if (preferredKey != null) {
            return nonEmptyObjects.firstOrNull { obj -> obj.has(preferredKey) }
                ?: nonEmptyObjects.singleOrNull()
        }
        return nonEmptyObjects.singleOrNull()
    }

    /**
     * Returns `true` when [json] carries structured debrief sections (`whatWentWell`, `diagnosis`,
     * or a `headline` without explicit follow-up conversation keys).
     *
     * @param json Parsed root [JSONObject].
     */
    private fun isDebriefJson(json: JSONObject): Boolean {
        if (readStringListFromField(json, "whatWentWell").isNotEmpty()) return true
        if (readStringListFromField(json, "diagnosis").isNotEmpty()) return true
        val hasConversationKey = FOLLOW_UP_TEXT_KEYS.any { key ->
            key != "summary" && optNonNullReadableValue(json, key).isNotEmpty()
        }
        return optNonNullString(json, "headline").isNotEmpty() && !hasConversationKey
    }

    /**
     * Decodes a [StructuredCoachDebrief] from [json], returning `null` if all core fields are empty.
     *
     * @param json Parsed debrief [JSONObject].
     * @param sourceSessionId Fallback workout session ID when omitted inside nested cue JSON.
     * @param sourceLabel Fallback provenance label when omitted inside nested run cue JSON.
     * @param templateId Fallback template ID when omitted inside nested strength cue JSON.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeDebriefFromJson(
        json: JSONObject,
        sourceSessionId: String,
        sourceLabel: String,
        templateId: String,
        nowEpochMillis: Long,
    ): StructuredCoachDebrief? {
        val headline = optNonNullString(json, "headline")
        val whatWentWell = readStringListFromField(json, "whatWentWell")
        val diagnosis = readStringListFromField(json, "diagnosis")
        if (headline.isEmpty() && whatWentWell.isEmpty() && diagnosis.isEmpty()) return null
        val runFocus = json.optJSONObject("nextRunFocus")?.let { obj ->
            decodeNextRunFocusJson(obj, sourceSessionId, sourceLabel, nowEpochMillis)
        }
        val strengthFocus = json.optJSONObject("nextStrengthFocus")?.let { obj ->
            decodeNextStrengthFocusJson(obj, templateId, sourceSessionId, nowEpochMillis)
        }
        val exerciseNotes = json.optJSONArray("exerciseNotes")?.let { arr ->
            val workoutKey = if (sourceSessionId.isNotBlank()) {
                "${StrengthCoachContext.STRENGTH_KEY_PREFIX}${sourceSessionId.trim()}"
            } else {
                ""
            }
            decodeExerciseNotesArray(arr, fallbackWorkoutKey = workoutKey, fallbackTimestampMillis = nowEpochMillis)
        }.orEmpty()
        return StructuredCoachDebrief(
            headline = headline.ifEmpty { "Workout Analysis" },
            whatWentWell = whatWentWell,
            diagnosis = diagnosis,
            nextRunFocus = runFocus,
            nextStrengthFocus = strengthFocus,
            exerciseNotes = exerciseNotes,
        )
    }

    /**
     * Decodes a JSON array of `{ exerciseId, note, sourceWorkoutKey?, createdAtEpochMillis? }`
     * objects into normalized [ExerciseCoachNote] entries.
     *
     * @param array Source [JSONArray] of exercise note objects.
     * @param fallbackWorkoutKey Fallback `sourceWorkoutKey` when omitted inside an element.
     * @param fallbackTimestampMillis Fallback UTC epoch timestamp when omitted inside an element.
     */
    private fun decodeExerciseNotesArray(
        array: JSONArray,
        fallbackWorkoutKey: String,
        fallbackTimestampMillis: Long,
    ): List<ExerciseCoachNote> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val rawId = optNonNullString(item, "exerciseId").ifEmpty { optNonNullString(item, "exerciseName") }
            val normalizedId = CoachingCueKeys.normalizeExerciseId(rawId)
            val noteText = optNonNullString(item, "note")
            if (normalizedId.isEmpty() || noteText.isEmpty()) continue
            val workoutKey = optNonNullString(item, "sourceWorkoutKey").ifEmpty { fallbackWorkoutKey }
            val createdAt = item.optLong("createdAtEpochMillis", fallbackTimestampMillis)
            add(
                ExerciseCoachNote(
                    exerciseId = normalizedId,
                    note = noteText,
                    sourceWorkoutKey = workoutKey,
                    createdAtEpochMillis = createdAt,
                ),
            )
        }
    }

    /**
     * Extracts the first non-blank line from [markdown], stripping leading markdown heading or
     * bullet markers for clean single-line workout card snippets.
     *
     * @param markdown Plain or markdown-formatted follow-up reply text.
     */
    private fun extractFirstCleanLine(markdown: String): String? = markdown
        .lineSequence()
        .map { line -> line.trim().trimStart('#', '-', '*', '•', ' ').replace("**", "").trim() }
        .firstOrNull { line -> line.isNotEmpty() }

    /**
     * Decodes a [CoachFollowUpEnvelope] from [json], supporting `replyMarkdown` plus common
     * conversational fallback keys and optional delta proposals.
     *
     * @param json Parsed follow-up [JSONObject].
     * @param sourceSessionId Fallback workout session ID for nested run cues.
     * @param sourceLabel Fallback provenance label for nested run cues.
     * @param templateId Fallback template ID for nested strength swaps.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeFollowUpFromJson(
        json: JSONObject,
        sourceSessionId: String,
        sourceLabel: String,
        templateId: String,
        nowEpochMillis: Long,
    ): CoachFollowUpEnvelope? {
        val proposedRun = json.optJSONObject("proposedRunFocus")?.let { obj ->
            decodeNextRunFocusJson(obj, sourceSessionId, sourceLabel, nowEpochMillis)
        }
        val proposedSwap = json.optJSONObject("proposedStrengthSwap")?.let { obj ->
            decodeProposedSwapJson(obj, templateId, nowEpochMillis)
        }
        val bodyNoteObj = json.optJSONObject("bodyNote") ?: json.optJSONObject("crossModalBodyNote")
        val bodyNote = bodyNoteObj?.let { obj -> decodeBodyNoteJson(obj, nowEpochMillis) }
        val hasDelta = proposedRun != null || proposedSwap != null || bodyNote != null
        val replyMarkdown = extractFollowUpReplyText(json, hasDelta = hasDelta) ?: return null
        return CoachFollowUpEnvelope(
            replyMarkdown = replyMarkdown,
            proposedRunFocus = proposedRun,
            proposedStrengthSwap = proposedSwap,
            bodyNote = bodyNote,
        )
    }

    /**
     * Extracts clean readable follow-up prose from [FOLLOW_UP_TEXT_KEYS] or non-delta fields inside
     * [json], returning `null` when no prose or delta content is present.
     *
     * @param json Parsed follow-up [JSONObject].
     * @param hasDelta `true` when at least one inline delta proposal decoded successfully.
     */
    private fun extractFollowUpReplyText(
        json: JSONObject,
        hasDelta: Boolean,
    ): String? {
        val primaryText = FOLLOW_UP_TEXT_KEYS
            .asSequence()
            .map { key -> optNonNullReadableValue(json, key) }
            .firstOrNull { value -> value.isNotEmpty() }
        if (!primaryText.isNullOrEmpty()) return primaryText
        val formattedRemainder = formatJsonObjectAsMarkdown(json, excludedKeys = FOLLOW_UP_DELTA_KEYS)
        if (formattedRemainder.isNotEmpty()) return formattedRemainder
        return if (hasDelta) "Coach update suggested:" else null
    }

    /**
     * Decodes a [NextRunFocusCue] JSON object using fallback provenance values when omitted by Gemini.
     *
     * @param json Nested `nextRunFocus` or `proposedRunFocus` [JSONObject].
     * @param fallbackSessionId Fallback workout session ID.
     * @param fallbackSourceLabel Fallback provenance badge text.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeNextRunFocusJson(
        json: JSONObject,
        fallbackSessionId: String,
        fallbackSourceLabel: String,
        nowEpochMillis: Long,
    ): NextRunFocusCue? {
        val openingPace = optNonNullString(json, "openingPaceChip")
        val durabilityGoal = optNonNullString(json, "durabilityGoalChip")
        val summaryLine = optNonNullString(json, "summaryLine")
        if (openingPace.isEmpty() && durabilityGoal.isEmpty() && summaryLine.isEmpty()) return null
        val sessionId = optNonNullString(json, "sourceSessionId").ifEmpty { fallbackSessionId }
        val sourceLabel = optNonNullString(json, "sourceLabel").ifEmpty { fallbackSourceLabel }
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
     *
     * @param json Nested `nextStrengthFocus` [JSONObject].
     * @param fallbackTemplateId Fallback normalized template slug.
     * @param fallbackSessionId Fallback strength session ID.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeNextStrengthFocusJson(
        json: JSONObject,
        fallbackTemplateId: String,
        fallbackSessionId: String,
        nowEpochMillis: Long,
    ): NextStrengthFocusCue? {
        val headline = optNonNullString(json, "headline")
        val hint = optNonNullString(json, "loadAdjustmentHint")
        if (headline.isEmpty() && hint.isEmpty()) return null
        return NextStrengthFocusCue(
            templateId = optNonNullString(json, "templateId").ifEmpty { fallbackTemplateId },
            sourceSessionId = optNonNullString(json, "sourceSessionId").ifEmpty { fallbackSessionId },
            headline = headline.ifEmpty { "Next Lift Focus" },
            loadAdjustmentHint = hint,
            createdAtEpochMillis = json.optLong("createdAtEpochMillis", nowEpochMillis),
        )
    }

    /**
     * Decodes a [ProposedStrengthSwap] JSON object.
     *
     * @param json Nested `proposedStrengthSwap` [JSONObject].
     * @param fallbackTemplateId Fallback normalized template slug.
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeProposedSwapJson(
        json: JSONObject,
        fallbackTemplateId: String,
        nowEpochMillis: Long,
    ): ProposedStrengthSwap? {
        val fromId = optNonNullString(json, "fromExerciseId")
        val toId = optNonNullString(json, "toExerciseId")
        val reason = optNonNullString(json, "reason")
        if (toId.isEmpty() || reason.isEmpty()) return null
        return ProposedStrengthSwap(
            templateId = optNonNullString(json, "templateId").ifEmpty { fallbackTemplateId },
            fromExerciseId = fromId,
            toExerciseId = toId,
            reason = reason,
            createdAtEpochMillis = json.optLong("createdAtEpochMillis", nowEpochMillis),
        )
    }

    /**
     * Decodes a [CrossModalBodyNote] JSON object, computing a 7-day expiration when omitted.
     *
     * @param json Nested `bodyNote` or `crossModalBodyNote` [JSONObject].
     * @param nowEpochMillis Reference UTC epoch timestamp in milliseconds.
     */
    private fun decodeBodyNoteJson(
        json: JSONObject,
        nowEpochMillis: Long,
    ): CrossModalBodyNote? {
        val note = optNonNullString(json, "note")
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
     * Extracts trimmed non-blank strings from an optional [JSONArray] or scalar string field [key]
     * inside [json], converting any nested JSON elements cleanly instead of raw `{...}` strings.
     *
     * @param json Source [JSONObject].
     * @param key Field name expected to hold a list of takeaways or single summary string.
     */
    private fun readStringListFromField(
        json: JSONObject,
        key: String,
    ): List<String> {
        if (!json.has(key) || json.isNull(key)) return emptyList()
        val array = json.optJSONArray(key)
        if (array != null) return readStringList(array)
        val single = optNonNullReadableValue(json, key)
        return if (single.isNotEmpty()) listOf(single) else emptyList()
    }

    /**
     * Extracts trimmed non-blank strings from an optional [JSONArray].
     *
     * @param array Source [JSONArray], or `null`.
     */
    private fun readStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val formatted = formatJsonValueAsMarkdown(array.opt(index))
                if (formatted.isNotEmpty()) add(formatted)
            }
        }
    }

    /**
     * Reads a non-null scalar string for [key] in [json], returning `""` for missing, `JSONObject.NULL`,
     * or nested container types.
     *
     * @param json Source [JSONObject].
     * @param key Property name to inspect.
     */
    private fun optNonNullString(
        json: JSONObject,
        key: String,
    ): String {
        if (!json.has(key) || json.isNull(key)) return ""
        val raw = json.opt(key) ?: return ""
        return when (raw) {
            JSONObject.NULL, is JSONObject, is JSONArray -> ""
            else -> raw.toString().trim()
        }
    }

    /**
     * Reads [key] from [json] as clean readable text, formatting nested [JSONObject] or [JSONArray]
     * values into prose/bullets instead of raw JSON syntax.
     *
     * @param json Source [JSONObject].
     * @param key Property name to inspect.
     */
    private fun optNonNullReadableValue(
        json: JSONObject,
        key: String,
    ): String {
        if (!json.has(key) || json.isNull(key)) return ""
        return formatJsonValueAsMarkdown(json.opt(key))
    }

    /**
     * Formats an arbitrary parsed JSON [value] (`JSONObject`, `JSONArray`, or scalar) into clean
     * markdown prose/bullets so raw JSON brackets or `"key":` syntax never leak into chat UI.
     *
     * @param value Arbitrary JSON value (`String`, [JSONObject], [JSONArray], primitive, or `null`).
     */
    private fun formatJsonValueAsMarkdown(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value.trim()
        is JSONObject -> formatJsonObjectAsMarkdown(value)
        is JSONArray -> formatJsonArrayAsMarkdown(value)
        else -> value.toString().trim()
    }

    /**
     * Formats a [JSONObject] into human-readable labeled paragraphs and bullet lists while skipping
     * [excludedKeys].
     *
     * @param obj Parsed [JSONObject] to format.
     * @param excludedKeys Optional keys omitted from prose output (e.g., already-decoded delta keys).
     */
    private fun formatJsonObjectAsMarkdown(
        obj: JSONObject,
        excludedKeys: Set<String> = emptySet(),
    ): String {
        val sections = ArrayList<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in excludedKeys || obj.isNull(key)) continue
            val formattedValue = formatJsonValueAsMarkdown(obj.opt(key))
            if (formattedValue.isEmpty()) continue
            sections.add(formatKeyValueSection(key, formattedValue))
        }
        return sections.joinToString("\n\n")
    }

    /**
     * Formats a single non-empty JSON field [key] and its already-formatted [value] into clean prose.
     *
     * @param key Raw JSON property name.
     * @param value Readable formatted value text.
     */
    private fun formatKeyValueSection(
        key: String,
        value: String,
    ): String {
        if (key.lowercase() in GENERIC_WRAPPER_KEYS) return value
        val label = humanizeJsonKey(key)
        return if (value.contains('\n')) {
            "**$label**\n$value"
        } else {
            "**$label:** $value"
        }
    }

    /**
     * Formats a [JSONArray] into markdown bullets or separated sections when elements are objects.
     *
     * @param array Parsed [JSONArray] to format.
     */
    private fun formatJsonArrayAsMarkdown(array: JSONArray): String {
        val items = ArrayList<String>()
        var containsObject = false
        for (i in 0 until array.length()) {
            val raw = array.opt(i) ?: continue
            if (raw === JSONObject.NULL) continue
            if (raw is JSONObject) containsObject = true
            val formatted = formatJsonValueAsMarkdown(raw)
            if (formatted.isNotEmpty()) items.add(formatted)
        }
        if (items.isEmpty()) return ""
        if (containsObject) return items.joinToString("\n\n")
        if (items.size == SINGLE_ITEM_COUNT) return items.first()
        return items.joinToString("\n") { item -> "- $item" }
    }

    /**
     * Converts a `camelCase` or `snake_case` JSON key into a readable Title Case label.
     *
     * @param rawKey Raw JSON property name.
     */
    private fun humanizeJsonKey(rawKey: String): String {
        val spaced = CAMEL_CASE_BOUNDARY_REGEX.replace(rawKey, "$1 $2")
            .replace(KEY_SEPARATOR_REGEX, " ")
            .trim()
        if (spaced.isEmpty()) return "Note"
        return spaced.split(WHITESPACE_REGEX)
            .filter { word -> word.isNotEmpty() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
    }
}
