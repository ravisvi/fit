package com.ravi.fit.data.ai

import com.ravi.fit.data.local.CoachMessageDao
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.WorkoutCoachContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Repository coordinating persisted Room coach threads (`coach_messages`) and Cloud Gemini
 * coaching requests across both Running and Strength workouts.
 */
interface CoachRepository {
    /**
     * Continuously observes all persisted coach messages grouped by `workoutKey`.
     */
    fun observeThreadsByWorkoutKey(): Flow<Map<String, List<CoachChatMessage>>>

    /**
     * Sends [userPrompt] (or the default initial workout analysis prompt when blank) for [context]
     * using [modelId], persisting both the athlete turn and Gemini reply on success.
     *
     * @param context Unified [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param userPrompt Athlete question or analysis prompt.
     * @param modelId Selected Gemini model identifier (e.g., `"gemini-2.5-pro"`).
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
}

/**
 * Offline-first [CoachRepository] persisting conversation turns in [CoachMessageDao] and calling
 * [GeminiCoachClient] on demand.
 *
 * @property coachMessageDao Room DAO storing `coach_messages` rows.
 * @property geminiCoachClient HTTPS client calling Gemini `generateContent`.
 * @property clockMillis Clock provider returning current UTC epoch milliseconds.
 */
class OfflineFirstCoachRepository(
    private val coachMessageDao: CoachMessageDao,
    private val geminiCoachClient: GeminiCoachClient,
    private val clockMillis: () -> Long = System::currentTimeMillis,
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
     * Loads prior turns for [context], calls [GeminiCoachClient.generateCoachReply], and persists
     * both the user prompt and model reply only when generation succeeds so failed calls never
     * pollute the thread with orphaned unanswered questions.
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
     * Inserts the user question followed immediately by the assistant reply into [coachMessageDao].
     *
     * @param context Target [WorkoutCoachContext] supplying `workoutKey` and `workoutKind`.
     * @param userPrompt Submitted athlete question text.
     * @param replyText Trimmed assistant reply text.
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

    /**
     * Resolves all candidate `workoutKey` identifiers for [context], including merged run alias IDs.
     *
     * @param context Active [WorkoutCoachContext].
     */
    private fun resolveCandidateKeys(context: WorkoutCoachContext): List<String> = when (context) {
        is RunCoachContext -> context.candidateWorkoutKeys
        else -> listOf(context.workoutKey)
    }

    /**
     * Converts a Room [CoachMessageEntity] into a domain [CoachChatMessage].
     *
     * @param entity Persisted Room message entity.
     */
    private fun toDomainMessage(entity: CoachMessageEntity): CoachChatMessage = CoachChatMessage(
        id = entity.id,
        role = CoachRole.fromStoredName(entity.role),
        content = entity.content,
        createdAtEpochMillis = entity.createdAtEpochMillis,
    )

    /**
     * Ordering constant ensuring model replies sort deterministically after their user prompt.
     */
    companion object {
        private const val MODEL_TIMESTAMP_OFFSET_MILLIS: Long = 1L
    }
}
