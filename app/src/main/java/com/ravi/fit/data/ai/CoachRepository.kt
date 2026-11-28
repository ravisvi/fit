package com.ravi.fit.data.ai

import com.ravi.fit.data.local.CoachMessageDao
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueDao
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ParsedCoachTurn
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StructuredCoachDebrief
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.coach.WorkoutCoachContext
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.WorkoutTemplate
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Repository coordinating persisted Room coach threads (`coach_messages`), persisted closed-loop
 * coaching cues (`coaching_cues`), and Cloud Gemini coaching & tailoring requests.
 */
interface CoachRepository {
    /**
     * Continuously observes all persisted coach messages grouped by `workoutKey`.
     */
    fun observeThreadsByWorkoutKey(): Flow<Map<String, List<CoachChatMessage>>>

    /**
     * Continuously observes all persisted [CoachingCueEntity] records ordered newest first.
     */
    fun observeCoachingCues(): Flow<List<CoachingCueEntity>> = flowOf(emptyList())

    /**
     * Sends [userPrompt] (or the default initial workout analysis prompt when blank) for [context]
     * using [modelId], persisting both the athlete turn and Gemini reply on success.
     *
     * @param context Unified [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param userPrompt Athlete question or analysis prompt.
     * @param modelId Selected Gemini model identifier (e.g., `"gemini-4-hydrogen"`).
     * @return [GeminiCoachResult] indicating either the assistant reply or an actionable error.
     */
    suspend fun sendCoachPrompt(
        context: WorkoutCoachContext,
        userPrompt: String = CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT,
        modelId: String = GeminiCoachClient.DEFAULT_MODEL_ID,
    ): GeminiCoachResult

    /**
     * Clears the persisted coach chat history for [context] (including any merged alias keys).
     *
     * @param context Workout whose stored coach thread should be deleted.
     */
    suspend fun clearWorkoutThread(context: WorkoutCoachContext)

    /**
     * Persists an athlete-accepted [NextRunFocusCue] as the active pre-run focus cue.
     *
     * @param cue Proposed or Coach-authored [NextRunFocusCue] to promote.
     */
    suspend fun acceptProposedRunFocus(cue: NextRunFocusCue) {}

    /**
     * Persists an athlete-accepted [ProposedStrengthSwap] for the target template.
     *
     * @param swap Proposed exercise swap recommendation.
     */
    suspend fun acceptProposedStrengthSwap(swap: ProposedStrengthSwap) {}

    /**
     * Clears any accepted [ProposedStrengthSwap] cue matching [templateId].
     *
     * @param templateId Target template slug or display title.
     */
    suspend fun clearAcceptedStrengthSwap(templateId: String) {}

    /**
     * Saves a 7-day [CrossModalBodyNote] shared between Running and Strength tailoring.
     *
     * @param note Athlete physical feedback note and optional BPM offset.
     */
    suspend fun saveBodyNote(note: CrossModalBodyNote) {}

    /**
     * Marks the pre-run focus cue for [sessionId] dismissed so it hides cleanly on `Today` and `Runs`.
     *
     * @param sessionId Run session identifier associated with the dismissed cue.
     */
    suspend fun dismissRunCue(sessionId: String) {}

    /**
     * Restores a previously dismissed pre-run focus cue for [sessionId] when the athlete taps Undo.
     *
     * @param sessionId Run session identifier associated with the dismissed cue.
     */
    suspend fun undoDismissRunCue(sessionId: String) {}

    /**
     * Fetches or returns same-day cached Gemini multi-variant tailoring refinements across
     * `fresh`, `normal`, `sore`, and `express30` variants.
     *
     * @param template Target master [WorkoutTemplate].
     * @param baselineVariants Deterministic baseline plans keyed by `"fresh"`, `"normal"`, `"sore"`, `"express30"`.
     * @param lastSessionId Latest completed session ID for [template], or `"none"`.
     * @param modelId Selected Gemini model identifier.
     * @param athleteProfileSummary Athlete profile summary from Settings.
     */
    suspend fun tailorWorkoutWithGemini(
        template: WorkoutTemplate,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        lastSessionId: String = "none",
        modelId: String = GeminiCoachClient.DEFAULT_MODEL_ID,
        athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    ): TailoredVariantsBundle? = null
}

/**
 * Offline-first [CoachRepository] persisting conversation turns in [CoachMessageDao], closed-loop
 * cues in optional [CoachingCueDao], and calling [GeminiCoachClient] on demand.
 *
 * @property coachMessageDao Room DAO storing `coach_messages` rows.
 * @property geminiCoachClient HTTPS client calling Gemini `generateContent`.
 * @property clockMillis Clock provider returning current UTC epoch milliseconds.
 * @property coachingCueDao Optional Room DAO storing `coaching_cues` rows.
 */
class OfflineFirstCoachRepository(
    private val coachMessageDao: CoachMessageDao,
    private val geminiCoachClient: GeminiCoachClient,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val coachingCueDao: CoachingCueDao? = null,
) : CoachRepository {

    /**
     * Maps `coach_messages` rows into chronologically ordered [CoachChatMessage] lists per `workoutKey`.
     */
    override fun observeThreadsByWorkoutKey(): Flow<Map<String, List<CoachChatMessage>>> {
        return coachMessageDao.observeAllMessages().map { entities ->
            entities
                .groupBy { entity -> entity.workoutKey }
                .mapValues { (_, items) -> items.map(::toDomainMessage) }
        }
    }

    /**
     * Streams all persisted [CoachingCueEntity] records when [coachingCueDao] is attached.
     */
    override fun observeCoachingCues(): Flow<List<CoachingCueEntity>> =
        coachingCueDao?.observeAllCues() ?: flowOf(emptyList())

    /**
     * Loads prior turns for [context], calls [GeminiCoachClient.generateCoachReply], persists both
     * turns on success, and auto-extracts structured `NextRunFocusCue` / `NextStrengthFocusCue`.
     *
     * @param context Unified [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param userPrompt Athlete question or default workout analysis prompt.
     * @param modelId Selected Gemini model identifier.
     */
    override suspend fun sendCoachPrompt(
        context: WorkoutCoachContext,
        userPrompt: String,
        modelId: String,
    ): GeminiCoachResult {
        val effectivePrompt = userPrompt.trim().ifEmpty {
            CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT
        }
        val candidateKeys = resolveCandidateKeys(context)
        val existingHistory = coachMessageDao
            .getMessagesForWorkoutKeys(candidateKeys)
            .map(::toDomainMessage)
        val result = geminiCoachClient.generateCoachReply(
            context = context,
            conversationHistory = existingHistory,
            userPrompt = effectivePrompt,
            modelId = modelId,
        )
        if (result is GeminiCoachResult.Success) {
            persistTurnPair(context = context, userPrompt = effectivePrompt, replyText = result.replyText)
            persistDebriefCuesIfPresent(context = context, replyText = result.replyText)
        }
        return result
    }

    /**
     * Deletes all persisted messages matching [context]'s canonical or alias workout keys.
     *
     * @param context Workout whose stored coach thread should be cleared.
     */
    override suspend fun clearWorkoutThread(context: WorkoutCoachContext) {
        val candidateKeys = resolveCandidateKeys(context)
        if (candidateKeys.isNotEmpty()) {
            coachMessageDao.deleteMessagesForWorkoutKeys(candidateKeys)
        }
    }

    /**
     * Persists [cue] as the active pre-run Coach cue in `coaching_cues`.
     *
     * @param cue Accepted [NextRunFocusCue].
     */
    override suspend fun acceptProposedRunFocus(cue: NextRunFocusCue) {
        val dao = coachingCueDao ?: return
        val nowMillis = clockMillis()
        val upgraded = cue.copy(
            isCoachUpgraded = true,
            sourceLabel = "Coach cue ✨",
            createdAtEpochMillis = nowMillis,
        )
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS,
                category = CoachingCueKeys.CATEGORY_RUN_FOCUS,
                payloadJson = StructuredCoachJsonCodec.encodeNextRunFocus(upgraded),
                sourceWorkoutKey = RunCoachContext.buildRunWorkoutKey(cue.sourceSessionId),
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = null,
                isDismissed = false,
            ),
        )
    }

    /**
     * Persists [swap] as an accepted strength exercise swap cue in `coaching_cues`.
     *
     * @param swap Accepted [ProposedStrengthSwap].
     */
    override suspend fun acceptProposedStrengthSwap(swap: ProposedStrengthSwap) {
        val dao = coachingCueDao ?: return
        val nowMillis = clockMillis()
        val normalizedTemplateId = CoachingCueKeys.normalizeTemplateId(swap.templateId)
        val normalizedSwap = swap.copy(templateId = normalizedTemplateId)
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = CoachingCueKeys.strengthSwapKey(normalizedTemplateId),
                category = CoachingCueKeys.CATEGORY_STRENGTH_SWAP,
                payloadJson = StructuredCoachJsonCodec.encodeProposedStrengthSwap(normalizedSwap),
                sourceWorkoutKey = "template:$normalizedTemplateId",
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = nowMillis + CoachingCueKeys.BODY_NOTE_TTL_MILLIS,
                isDismissed = false,
            ),
        )
    }

    /**
     * Deletes any persisted strength swap cue for [templateId].
     *
     * @param templateId Target template slug or display title.
     */
    override suspend fun clearAcceptedStrengthSwap(templateId: String) {
        val dao = coachingCueDao ?: return
        val normalizedId = CoachingCueKeys.normalizeTemplateId(templateId)
        if (normalizedId.isNotEmpty()) {
            dao.deleteCue(CoachingCueKeys.strengthSwapKey(normalizedId))
        }
        val trimmed = templateId.trim()
        if (trimmed.isNotEmpty() && trimmed != normalizedId) {
            dao.deleteCue(CoachingCueKeys.strengthSwapKey(trimmed))
        }
    }

    /**
     * Persists a 7-day [CrossModalBodyNote] in `coaching_cues`.
     *
     * @param note Athlete physical note with expiration timestamp.
     */
    override suspend fun saveBodyNote(note: CrossModalBodyNote) {
        val dao = coachingCueDao ?: return
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = CoachingCueKeys.KEY_ACTIVE_BODY_NOTE,
                category = CoachingCueKeys.CATEGORY_BODY_NOTE,
                payloadJson = StructuredCoachJsonCodec.encodeBodyNote(note),
                sourceWorkoutKey = CoachingCueKeys.KEY_ACTIVE_BODY_NOTE,
                updatedAtEpochMillis = clockMillis(),
                expiresAtEpochMillis = note.expiresAtEpochMillis,
                isDismissed = false,
            ),
        )
    }

    /**
     * Marks the active pre-run cue dismissed for [sessionId].
     *
     * @param sessionId Run session identifier associated with the cue.
     */
    override suspend fun dismissRunCue(sessionId: String) {
        val dao = coachingCueDao ?: return
        val existing = dao.getCue(CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS)
        val workoutKey = RunCoachContext.buildRunWorkoutKey(sessionId)
        if (existing != null) {
            dao.upsertCue(
                existing.copy(
                    sourceWorkoutKey = workoutKey,
                    isDismissed = true,
                    updatedAtEpochMillis = clockMillis(),
                ),
            )
        } else {
            dao.upsertCue(
                CoachingCueEntity(
                    cueKey = CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS,
                    category = CoachingCueKeys.CATEGORY_RUN_FOCUS,
                    payloadJson = EMPTY_CUE_PAYLOAD_JSON,
                    sourceWorkoutKey = workoutKey,
                    updatedAtEpochMillis = clockMillis(),
                    expiresAtEpochMillis = null,
                    isDismissed = true,
                ),
            )
        }
    }

    /**
     * Reverts a dismissed pre-run focus cue when the athlete taps Undo on the dismissal snackbar.
     *
     * @param sessionId Run session identifier associated with the cue.
     */
    override suspend fun undoDismissRunCue(sessionId: String) {
        val dao = coachingCueDao ?: return
        val existing = dao.getCue(CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS) ?: return
        if (existing.payloadJson != EMPTY_CUE_PAYLOAD_JSON) {
            dao.upsertCue(
                existing.copy(
                    isDismissed = false,
                    updatedAtEpochMillis = clockMillis(),
                ),
            )
        } else {
            dao.deleteCue(CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS)
        }
    }

    /**
     * Returns same-day cached Gemini tailoring variants when present, or executes one background
     * Gemini JSON call to refine all 4 readiness/time variants and caches the result.
     */
    override suspend fun tailorWorkoutWithGemini(
        template: WorkoutTemplate,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        lastSessionId: String,
        modelId: String,
        athleteProfileSummary: String,
    ): TailoredVariantsBundle? {
        val normalBaseline = baselineVariants[TailoredVariantsBundle.KEY_NORMAL]
            ?: baselineVariants.values.firstOrNull()
            ?: return null
        val nowMillis = clockMillis()
        val dateKey = resolveLocalDateKey(nowMillis)
        val activeBodyNote = loadActiveBodyNote(nowMillis)
        val contextHash = buildTailorContextHash(
            modelId = modelId,
            activeBodyNote = activeBodyNote,
            normalBaseline = normalBaseline,
        )
        val cacheKey = "${CoachingCueKeys.tailoredVariantsKey(template.templateId, lastSessionId, dateKey)}:$contextHash"
        val cached = loadCachedTailoredVariants(cacheKey, baselineVariants, nowMillis)
        if (cached != null) return cached

        val prompt = CoachPromptBuilder.buildStrengthTailoringPrompt(
            template = template,
            baselinePlan = normalBaseline,
            activeBodyNote = activeBodyNote,
            athleteProfileSummary = athleteProfileSummary,
        )
        val result = geminiCoachClient.generateTailoredStrengthVariants(prompt = prompt, modelId = modelId)
        if (result !is GeminiCoachResult.Success) return null
        val parsedBundle = StructuredCoachJsonCodec.parseTailoredVariantsBundle(
            rawReply = result.replyText,
            baselineVariants = baselineVariants,
            templateId = template.templateId,
            lastSessionId = lastSessionId,
            dateKey = dateKey,
        ) ?: return null
        persistTailoredVariantsCache(cacheKey, template.templateId, parsedBundle, nowMillis)
        return parsedBundle
    }

    /**
     * Extracts and persists `nextRunFocus` / `nextStrengthFocus` cues when a structured debrief arrives.
     */
    private suspend fun persistDebriefCuesIfPresent(
        context: WorkoutCoachContext,
        replyText: String,
    ) {
        val dao = coachingCueDao ?: return
        val nowMillis = clockMillis()
        val parsed = StructuredCoachJsonCodec.parseModelReply(
            rawContent = replyText,
            sourceSessionId = extractSessionId(context),
            sourceLabel = "Coach cue ✨",
            templateId = extractTemplateSlug(context),
            nowEpochMillis = nowMillis,
        )
        val debrief: StructuredCoachDebrief = (parsed as? ParsedCoachTurn.Debrief)?.debrief ?: return
        if (context is RunCoachContext && debrief.nextRunFocus != null) {
            val upgradedCue = debrief.nextRunFocus.copy(
                sourceSessionId = context.run.sessionId,
                sourceLabel = "Coach cue ✨",
                isCoachUpgraded = true,
            )
            dao.upsertCue(
                CoachingCueEntity(
                    cueKey = CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS,
                    category = CoachingCueKeys.CATEGORY_RUN_FOCUS,
                    payloadJson = StructuredCoachJsonCodec.encodeNextRunFocus(upgradedCue),
                    sourceWorkoutKey = context.workoutKey,
                    updatedAtEpochMillis = nowMillis,
                    expiresAtEpochMillis = null,
                    isDismissed = false,
                ),
            )
        }
        if (context is StrengthCoachContext && debrief.nextStrengthFocus != null) {
            val cue = debrief.nextStrengthFocus
            val targetTemplateId = CoachingCueKeys.normalizeTemplateId(
                cue.templateId.ifBlank { extractTemplateSlug(context) },
            )
            val normalizedCue: NextStrengthFocusCue = cue.copy(
                templateId = targetTemplateId,
                sourceSessionId = context.sessionId,
            )
            dao.upsertCue(
                CoachingCueEntity(
                    cueKey = CoachingCueKeys.strengthFocusKey(targetTemplateId),
                    category = CoachingCueKeys.CATEGORY_STRENGTH_FOCUS,
                    payloadJson = StructuredCoachJsonCodec.encodeNextStrengthFocus(normalizedCue),
                    sourceWorkoutKey = context.workoutKey,
                    updatedAtEpochMillis = nowMillis,
                    expiresAtEpochMillis = null,
                    isDismissed = false,
                ),
            )
        }
    }

    private suspend fun loadCachedTailoredVariants(
        cacheKey: String,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        nowMillis: Long,
    ): TailoredVariantsBundle? {
        val dao = coachingCueDao ?: return null
        val cachedEntity = dao.getCue(cacheKey)?.takeUnless { it.isDismissed } ?: return null
        if (cachedEntity.expiresAtEpochMillis?.let { it <= nowMillis } == true) {
            return null
        }
        return StructuredCoachJsonCodec.decodeTailoredVariantsBundle(cachedEntity.payloadJson, baselineVariants)
    }

    private suspend fun persistTailoredVariantsCache(
        cacheKey: String,
        templateId: String,
        bundle: TailoredVariantsBundle,
        nowMillis: Long,
    ) {
        val dao = coachingCueDao ?: return
        dao.deleteExpiredCues(nowMillis)
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = cacheKey,
                category = CoachingCueKeys.CATEGORY_TAILORED_VARIANTS,
                payloadJson = StructuredCoachJsonCodec.encodeTailoredVariantsBundle(bundle),
                sourceWorkoutKey = "template:$templateId",
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = nowMillis + TAILOR_CACHE_TTL_MILLIS,
                isDismissed = false,
            ),
        )
    }

    private fun buildTailorContextHash(
        modelId: String,
        activeBodyNote: CrossModalBodyNote?,
        normalBaseline: TailoredWorkoutPlan,
    ): String {
        val signature = buildString {
            append(modelId.trim())
            append('|')
            append(activeBodyNote?.note?.trim().orEmpty())
            append('|')
            append(activeBodyNote?.suggestedRunCapDeltaBpm ?: 0)
            normalBaseline.exerciseDiffs.forEach { diff ->
                val topWeight = diff.prescribedSets.firstOrNull { it.setType == SetType.TOP }?.weightLbs
                    ?: diff.prescribedSets.firstOrNull()?.weightLbs
                    ?: 0.0
                append('|')
                append(diff.exerciseId)
                append(':')
                append(diff.prescribedSets.size)
                append(':')
                append(topWeight)
            }
            normalBaseline.circuitSpec?.let { spec ->
                append('|')
                append(spec.prescribedRounds)
                append('x')
                append(spec.prescribedWorkSeconds)
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray(Charsets.UTF_8))
        return digest.take(TAILOR_HASH_BYTE_COUNT).joinToString("") { byte -> "%02x".format(byte) }
    }

    private suspend fun loadActiveBodyNote(nowMillis: Long): CrossModalBodyNote? {
        val dao = coachingCueDao ?: return null
        val entity = dao.getCue(CoachingCueKeys.KEY_ACTIVE_BODY_NOTE)?.takeUnless { it.isDismissed } ?: return null
        val decoded = StructuredCoachJsonCodec.decodeBodyNote(entity.payloadJson) ?: return null
        return decoded.takeIf { it.expiresAtEpochMillis > nowMillis }
    }

    private fun extractSessionId(context: WorkoutCoachContext): String = when (context) {
        is RunCoachContext -> context.run.sessionId
        is StrengthCoachContext -> context.sessionId
    }

    private fun extractTemplateSlug(context: WorkoutCoachContext): String = when (context) {
        is RunCoachContext -> ""
        is StrengthCoachContext -> CoachingCueKeys.normalizeTemplateId(
            context.sourceTemplateId.ifBlank { context.templateTitle },
        )
    }

    private fun resolveLocalDateKey(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()

    /**
     * Inserts the user question followed immediately by the assistant reply into [coachMessageDao].
     */
    private suspend fun persistTurnPair(
        context: WorkoutCoachContext,
        userPrompt: String,
        replyText: String,
    ) {
        val userTimestamp = clockMillis()
        coachMessageDao.insertMessage(
            CoachMessageEntity(
                workoutKey = context.workoutKey,
                workoutKind = context.workoutKind.name,
                role = CoachRole.USER.name,
                content = userPrompt,
                createdAtEpochMillis = userTimestamp,
            ),
        )
        coachMessageDao.insertMessage(
            CoachMessageEntity(
                workoutKey = context.workoutKey,
                workoutKind = context.workoutKind.name,
                role = CoachRole.MODEL.name,
                content = replyText,
                createdAtEpochMillis = userTimestamp + MODEL_TIMESTAMP_OFFSET_MILLIS,
            ),
        )
    }

    private fun resolveCandidateKeys(context: WorkoutCoachContext): List<String> = when (context) {
        is RunCoachContext -> context.candidateWorkoutKeys
        else -> listOf(context.workoutKey)
    }

    private fun toDomainMessage(entity: CoachMessageEntity): CoachChatMessage = CoachChatMessage(
        id = entity.id,
        role = CoachRole.fromStoredName(entity.role),
        content = entity.content,
        createdAtEpochMillis = entity.createdAtEpochMillis,
    )

    /**
     * Ordering and cache TTL constants for [OfflineFirstCoachRepository].
     */
    companion object {
        private const val MODEL_TIMESTAMP_OFFSET_MILLIS: Long = 1L
        private const val TAILOR_CACHE_TTL_MILLIS: Long = 24L * 60L * 60L * 1_000L
        private const val TAILOR_HASH_BYTE_COUNT: Int = 8
        private const val EMPTY_CUE_PAYLOAD_JSON: String = "{}"
    }
}
