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
import com.ravi.fit.domain.coach.ExerciseCoachNote
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ParsedCoachTurn
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.RunThreadMetadata
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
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
import kotlinx.coroutines.flow.firstOrNull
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
     * Appends a persistent historical [ExerciseCoachNote] under its canonical `exerciseId`
     * so future workouts display past Coach guidance right beneath the exercise.
     *
     * @param note Exercise-scoped [ExerciseCoachNote] to store.
     */
    suspend fun saveExerciseCoachNote(note: ExerciseCoachNote) {}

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
        val candidateKeys = resolveCandidateKeysWithTimestampFallback(context)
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
            if (context is RunCoachContext) {
                persistRunThreadMetadata(context = context, nowMillis = clockMillis())
            }
            persistDebriefCuesIfPresent(context = context, replyText = result.replyText)
        }
        return result
    }

    /**
     * Deletes all persisted messages matching [context]'s canonical, alias, or timestamp-matched workout keys.
     *
     * @param context Workout whose stored coach thread should be cleared.
     */
    override suspend fun clearWorkoutThread(context: WorkoutCoachContext) {
        val candidateKeys = resolveCandidateKeysWithTimestampFallback(context)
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
     * Prepends [note] to the exercise's bounded historical note list in `coaching_cues`,
     * deduplicating identical notes and preserving up to [CoachingCueKeys.MAX_HISTORICAL_NOTES_PER_EXERCISE].
     *
     * @param note Exercise-scoped [ExerciseCoachNote] to persist.
     */
    override suspend fun saveExerciseCoachNote(note: ExerciseCoachNote) {
        val dao = coachingCueDao ?: return
        val normalizedId = CoachingCueKeys.normalizeExerciseId(note.exerciseId)
        val cleanText = note.note.trim()
        if (normalizedId.isEmpty() || cleanText.isEmpty()) return
        val cueKey = CoachingCueKeys.exerciseNotesKey(normalizedId)
        val existing = dao.getCue(cueKey)
            ?.let { entity -> StructuredCoachJsonCodec.decodeExerciseCoachNotes(entity.payloadJson) }
            .orEmpty()
        val normalizedNew = note.copy(exerciseId = normalizedId, note = cleanText)
        val merged = (listOf(normalizedNew) + existing)
            .distinctBy { entry -> entry.note.trim().lowercase() }
            .take(CoachingCueKeys.MAX_HISTORICAL_NOTES_PER_EXERCISE)
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = cueKey,
                category = CoachingCueKeys.CATEGORY_EXERCISE_NOTES,
                payloadJson = StructuredCoachJsonCodec.encodeExerciseCoachNotes(merged),
                sourceWorkoutKey = normalizedNew.sourceWorkoutKey,
                updatedAtEpochMillis = clockMillis(),
                expiresAtEpochMillis = null,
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
        if (context is StrengthCoachContext) {
            persistStrengthFocusCueIfPresent(dao = dao, context = context, debrief = debrief, nowMillis = nowMillis)
            persistExerciseNotesFromDebrief(context = context, debrief = debrief, nowMillis = nowMillis)
        }
    }

    /**
     * Upserts the template-level [NextStrengthFocusCue] when present in [debrief].
     *
     * @param dao Attached [CoachingCueDao].
     * @param context Origin [StrengthCoachContext].
     * @param debrief Parsed [StructuredCoachDebrief].
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private suspend fun persistStrengthFocusCueIfPresent(
        dao: CoachingCueDao,
        context: StrengthCoachContext,
        debrief: StructuredCoachDebrief,
        nowMillis: Long,
    ) {
        val cue = debrief.nextStrengthFocus ?: return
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

    /**
     * Persists explicit `exerciseNotes` from [debrief] and infers exercise-level notes from
     * debrief bullets referencing any performed exercise by name.
     *
     * @param context Origin [StrengthCoachContext] listing performed exercises.
     * @param debrief Parsed [StructuredCoachDebrief] containing optional `exerciseNotes` and bullets.
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private suspend fun persistExerciseNotesFromDebrief(
        context: StrengthCoachContext,
        debrief: StructuredCoachDebrief,
        nowMillis: Long,
    ) {
        val persistedIds = HashSet<String>()
        debrief.exerciseNotes.forEach { note ->
            val resolvedId = resolveExerciseIdFromContext(note.exerciseId, context.exercises)
            if (resolvedId.isNotEmpty()) {
                saveExerciseCoachNote(
                    note.copy(
                        exerciseId = resolvedId,
                        sourceWorkoutKey = context.workoutKey,
                        createdAtEpochMillis = if (note.createdAtEpochMillis > 0L) note.createdAtEpochMillis else nowMillis,
                    ),
                )
                persistedIds.add(resolvedId)
            }
        }
        val candidateBullets = buildList {
            addAll(debrief.diagnosis)
            addAll(debrief.whatWentWell)
            debrief.nextStrengthFocus?.loadAdjustmentHint?.takeIf { it.isNotBlank() }?.let(::add)
        }
        context.exercises.forEach { exercise ->
            val canonicalId = CoachingCueKeys.normalizeExerciseId(
                exercise.exerciseId.ifBlank { exercise.exerciseName },
            )
            if (canonicalId.isEmpty() || canonicalId in persistedIds) return@forEach
            val matchingBullet = candidateBullets.firstOrNull { bullet ->
                bullet.contains(exercise.exerciseName, ignoreCase = true)
            } ?: return@forEach
            saveExerciseCoachNote(
                ExerciseCoachNote(
                    exerciseId = canonicalId,
                    note = matchingBullet.trim(),
                    sourceWorkoutKey = context.workoutKey,
                    createdAtEpochMillis = nowMillis,
                ),
            )
            persistedIds.add(canonicalId)
        }
    }

    /**
     * Resolves [rawExerciseId] against performed [exercises] in the strength session, falling back
     * to a normalized slug when no direct match exists.
     *
     * @param rawExerciseId Raw exercise ID or display name returned by Gemini.
     * @param exercises Performed exercises in the session.
     */
    private fun resolveExerciseIdFromContext(
        rawExerciseId: String,
        exercises: List<StrengthExerciseCoachSummary>,
    ): String {
        val normalized = CoachingCueKeys.normalizeExerciseId(rawExerciseId)
        if (normalized.isEmpty()) return ""
        val matched = exercises.firstOrNull { exercise ->
            val idSlug = CoachingCueKeys.normalizeExerciseId(exercise.exerciseId)
            val nameSlug = CoachingCueKeys.normalizeExerciseId(exercise.exerciseName)
            normalized == idSlug || normalized == nameSlug
        }
        return matched?.let { ex ->
            CoachingCueKeys.normalizeExerciseId(ex.exerciseId.ifBlank { ex.exerciseName })
        } ?: normalized
    }

    /**
     * Persists a lightweight [RunThreadMetadata] record linking [context]'s workout key to its
     * run start timestamp so future Health Connect re-syncs can recover this coaching thread.
     *
     * @param context Active [RunCoachContext] whose thread was just persisted.
     * @param nowMillis Current UTC epoch timestamp in milliseconds.
     */
    private suspend fun persistRunThreadMetadata(
        context: RunCoachContext,
        nowMillis: Long,
    ) {
        val dao = coachingCueDao ?: return
        val metadata = RunThreadMetadata(
            workoutKey = context.workoutKey,
            startTimeEpochMillis = context.run.startTimeEpochMillis,
            durationSeconds = context.run.durationSeconds,
        )
        dao.upsertCue(
            CoachingCueEntity(
                cueKey = CoachingCueKeys.runThreadMetaKey(context.run.sessionId),
                category = CoachingCueKeys.CATEGORY_RUN_THREAD_META,
                payloadJson = StructuredCoachJsonCodec.encodeRunThreadMetadata(metadata),
                sourceWorkoutKey = context.workoutKey,
                updatedAtEpochMillis = nowMillis,
                expiresAtEpochMillis = null,
                isDismissed = false,
            ),
        )
    }

    /**
     * Resolves canonical and alias keys for [context] plus any timestamp-matched historical run
     * thread keys persisted in `coaching_cues` when Health Connect assigns a new `sessionId`.
     *
     * @param context Target [WorkoutCoachContext].
     */
    private suspend fun resolveCandidateKeysWithTimestampFallback(
        context: WorkoutCoachContext,
    ): List<String> {
        val baseKeys = resolveCandidateKeys(context)
        if (context !is RunCoachContext || coachingCueDao == null) return baseKeys
        val allCues = coachingCueDao.observeAllCues().firstOrNull().orEmpty()
        val matchedKeys = allCues
            .asSequence()
            .filter { entity -> entity.category == CoachingCueKeys.CATEGORY_RUN_THREAD_META && !entity.isDismissed }
            .mapNotNull { entity -> StructuredCoachJsonCodec.decodeRunThreadMetadata(entity.payloadJson) }
            .filter { meta ->
                meta.matchesRun(
                    startTimeEpochMillis = context.run.startTimeEpochMillis,
                    durationSeconds = context.run.durationSeconds,
                )
            }
            .map { meta -> meta.workoutKey }
            .toList()
        return (baseKeys + matchedKeys).distinct()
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
