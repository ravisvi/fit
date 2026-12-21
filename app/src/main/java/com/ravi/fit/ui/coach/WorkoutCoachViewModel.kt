package com.ravi.fit.ui.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachRepository
import com.ravi.fit.data.ai.GeminiCoachResult
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachPromptBuilder
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.ExerciseCoachNote
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.NextStrengthFocusCue
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.RunThreadMetadata
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.domain.coach.WorkoutCoachContext
import com.ravi.fit.domain.strength.TailoredVariantsBundle
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.WorkoutTemplate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Unidirectional UI state snapshot for the unified Running + Strength Cloud Gemini Coach and
 * closed-loop persisted coaching cues across Today, Runs, and Strength.
 *
 * @property threadsByWorkoutKey Persisted coach messages indexed by `workoutKey`.
 * @property loadingWorkoutKeys Set of `workoutKey`s currently awaiting a Gemini API response.
 * @property errorsByWorkoutKey Latest actionable error message per `workoutKey`, if any.
 * @property apiKeyStatus Non-sensitive readiness status of the Gemini API key vault.
 * @property activeModel Selected [GeminiCoachModel] from user settings.
 * @property activeModelId Concrete dynamic Gemini model identifier resolved from user settings.
 * @property athleteProfileSummary Persisted personal goal/context summary passed into coach prompts.
 * @property activeRunFocusCue Active Coach-authored [NextRunFocusCue] unless dismissed, or `null`.
 * @property isRunCueDismissed `true` when the athlete dismissed the active pre-run cue.
 * @property dismissedRunWorkoutKey Workout key (`"run:<sessionId>"`) whose cue was dismissed, if any.
 * @property dismissedRunCueUpdatedAtMillis Timestamp when the active pre-run cue was dismissed, if any.
 * @property strengthFocusByTemplateId Active [NextStrengthFocusCue] suggestions keyed by `templateId`.
 * @property acceptedSwapsByTemplateId Athlete-accepted [ProposedStrengthSwap]s keyed by `templateId`.
 * @property activeBodyNote Unexpired 7-day [CrossModalBodyNote] shared across Running and Strength.
 * @property exerciseNotesByExerciseId Historical [ExerciseCoachNote] entries keyed by normalized `exerciseId`.
 * @property runThreadMetadata Timestamp metadata for persisted run threads enabling Health Connect re-sync fallback.
 */
data class CoachUiState(
    val threadsByWorkoutKey: Map<String, List<CoachChatMessage>> = emptyMap(),
    val loadingWorkoutKeys: Set<String> = emptySet(),
    val errorsByWorkoutKey: Map<String, String> = emptyMap(),
    val apiKeyStatus: ApiKeyVaultStatus = ApiKeyVaultStatus(),
    val activeModel: GeminiCoachModel = GeminiCoachModel.GEMINI_2_5_PRO,
    val activeModelId: String = GeminiCoachModel.GEMINI_2_5_PRO.modelId,
    val athleteProfileSummary: String = RunCoachContext.DEFAULT_ATHLETE_PROFILE,
    val activeRunFocusCue: NextRunFocusCue? = null,
    val isRunCueDismissed: Boolean = false,
    val dismissedRunWorkoutKey: String? = null,
    val dismissedRunCueUpdatedAtMillis: Long? = null,
    val strengthFocusByTemplateId: Map<String, NextStrengthFocusCue> = emptyMap(),
    val acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap> = emptyMap(),
    val activeBodyNote: CrossModalBodyNote? = null,
    val exerciseNotesByExerciseId: Map<String, List<ExerciseCoachNote>> = emptyMap(),
    val runThreadMetadata: List<RunThreadMetadata> = emptyList(),
) {
    /**
     * Resolves chronological messages for [context], merging alias session keys and timestamp-matched
     * historical threads for re-synced Health Connect runs.
     *
     * @param context Target [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     */
    fun messagesFor(context: WorkoutCoachContext): List<CoachChatMessage> = when (context) {
        is RunCoachContext -> messagesForRun(context.run)
        else -> threadsByWorkoutKey[context.workoutKey].orEmpty()
    }

    /**
     * Resolves chronological coaching messages for [run] across its canonical `sessionId`,
     * deduplicated `aliasSessionIds`, and any timestamp-matched [runThreadMetadata] keys.
     *
     * @param run Target [AnalyzedRun] to look up.
     */
    fun messagesForRun(run: AnalyzedRun): List<CoachChatMessage> {
        val baseKeys = (listOf(run.sessionId) + run.aliasSessionIds)
            .filter { id -> id.isNotBlank() }
            .map(RunCoachContext::buildRunWorkoutKey)
        val timestampKeys = runThreadMetadata
            .filter { meta ->
                meta.matchesRun(
                    startTimeEpochMillis = run.startTimeEpochMillis,
                    durationSeconds = run.durationSeconds,
                )
            }
            .map { meta -> meta.workoutKey }
        val keys = (baseKeys + timestampKeys).distinct()
        return keys
            .flatMap { key -> threadsByWorkoutKey[key].orEmpty() }
            .distinctBy { msg -> msg.id to msg.createdAtEpochMillis }
            .sortedWith(compareBy<CoachChatMessage> { it.createdAtEpochMillis }.thenBy { it.id })
    }

    /**
     * Extracts a compact saved Coach takeaway snippet for [run] (using alias + timestamp fallback),
     * or `null` when no saved coaching reply exists.
     *
     * @param run Target [AnalyzedRun] displayed on `RunsScreen`.
     */
    fun runCoachSnippetFor(run: AnalyzedRun): String? =
        StructuredCoachJsonCodec.extractCoachSnippet(messagesForRun(run))

    /**
     * Extracts a compact saved Coach takeaway snippet for a completed strength [sessionId],
     * or `null` when no saved coaching reply exists.
     *
     * @param sessionId Completed strength session identifier displayed on `StrengthHubScreen`.
     */
    fun strengthCoachSnippetFor(sessionId: String): String? {
        val workoutKey = "${StrengthCoachContext.STRENGTH_KEY_PREFIX}${sessionId.trim()}"
        return StructuredCoachJsonCodec.extractCoachSnippet(threadsByWorkoutKey[workoutKey].orEmpty())
    }

    /**
     * Returns persisted historical [ExerciseCoachNote] entries for [exerciseId] (newest first).
     *
     * @param exerciseId Canonical exercise identifier or name.
     */
    fun exerciseNotesFor(exerciseId: String): List<ExerciseCoachNote> {
        val normalized = CoachingCueKeys.normalizeExerciseId(exerciseId)
        return exerciseNotesByExerciseId[normalized].orEmpty()
    }

    /**
     * Returns `true` when [context]'s workout thread is actively awaiting a Gemini response.
     *
     * @param context Target [WorkoutCoachContext].
     */
    fun isLoading(context: WorkoutCoachContext): Boolean = context.workoutKey in loadingWorkoutKeys

    /**
     * Returns the latest error message for [context], or `null` when healthy.
     *
     * @param context Target [WorkoutCoachContext].
     */
    fun errorFor(context: WorkoutCoachContext): String? = errorsByWorkoutKey[context.workoutKey]
}

/**
 * Decoded closed-loop Room cues grouped cleanly for [CoachUiState] assembly.
 *
 * @property activeRunFocusCue Active Coach [NextRunFocusCue], or `null` when absent or dismissed.
 * @property isRunCueDismissed `true` when the persisted run cue is marked dismissed.
 * @property dismissedRunWorkoutKey Dismissed run workout key (`"run:<sessionId>"`), if any.
 * @property dismissedRunCueUpdatedAtMillis Epoch timestamp when the dismissed run cue was updated, if any.
 * @property strengthFocusByTemplateId Active strength focus cues indexed by `templateId`.
 * @property acceptedSwapsByTemplateId Accepted strength swap proposals indexed by `templateId`.
 * @property activeBodyNote Active non-expired 7-day [CrossModalBodyNote], if any.
 * @property exerciseNotesByExerciseId Historical [ExerciseCoachNote] lists indexed by normalized `exerciseId`.
 * @property runThreadMetadata Persisted [RunThreadMetadata] records for run timestamp fallback lookup.
 */
private data class DecodedCoachingCues(
    val activeRunFocusCue: NextRunFocusCue? = null,
    val isRunCueDismissed: Boolean = false,
    val dismissedRunWorkoutKey: String? = null,
    val dismissedRunCueUpdatedAtMillis: Long? = null,
    val strengthFocusByTemplateId: Map<String, NextStrengthFocusCue> = emptyMap(),
    val acceptedSwapsByTemplateId: Map<String, ProposedStrengthSwap> = emptyMap(),
    val activeBodyNote: CrossModalBodyNote? = null,
    val exerciseNotesByExerciseId: Map<String, List<ExerciseCoachNote>> = emptyMap(),
    val runThreadMetadata: List<RunThreadMetadata> = emptyList(),
)

/**
 * Presentation state holder orchestrating Cloud Gemini workout analysis, multi-turn Q&A chat,
 * closed-loop coaching cues, and background multi-variant workout tailoring.
 *
 * @property coachRepository Repository managing persisted Room threads, cues, and Gemini HTTPS calls.
 * @property settingsRepository Repository supplying the selected [GeminiCoachModel] and athlete profile.
 * @property apiKeyVault Vault exposing reactive [ApiKeyVaultStatus].
 * @property clockMillis Clock provider returning current UTC epoch milliseconds for cue expiry checks.
 */
class CoachViewModel(
    private val coachRepository: CoachRepository,
    private val settingsRepository: SettingsRepository,
    private val apiKeyVault: ApiKeyVault,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val loadingKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    private val errorsMapFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val lastPromptsByWorkoutKey = MutableStateFlow<Map<String, String>>(emptyMap())
    private val requestStateFlow = combine(loadingKeysFlow, errorsMapFlow, ::Pair)

    /** Reactive [CoachUiState] stream observed by `WorkoutCoachCard`, `TodayScreen`, and `RunsScreen`. */
    val uiState: StateFlow<CoachUiState> = combine(
        coachRepository.observeThreadsByWorkoutKey(),
        coachRepository.observeCoachingCues().onStart { emit(emptyList()) },
        requestStateFlow,
        apiKeyVault.statusFlow,
        settingsRepository.settingsFlow,
        ::assembleCoachUiState,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = CoachUiState(apiKeyStatus = apiKeyVault.statusFlow.value),
    )

    /**
     * Triggers an initial full-workout coaching diagnosis or sends a custom [prompt] for [context].
     *
     * @param context Active [WorkoutCoachContext] (`RunCoachContext` or `StrengthCoachContext`).
     * @param prompt Custom follow-up question, or default initial workout analysis prompt.
     */
    fun askCoach(
        context: WorkoutCoachContext,
        prompt: String = CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT,
    ) {
        val key = context.workoutKey
        if (key in loadingKeysFlow.value) return
        lastPromptsByWorkoutKey.update { current -> current + (key to prompt) }
        loadingKeysFlow.update { current -> current + key }
        errorsMapFlow.update { current -> current - key }
        viewModelScope.launch {
            try {
                val modelId = uiState.value.activeModelId
                val enrichedContext = applyAthleteProfile(context, uiState.value.athleteProfileSummary)
                val outcome = coachRepository.sendCoachPrompt(
                    context = enrichedContext,
                    userPrompt = prompt,
                    modelId = modelId,
                )
                if (outcome is GeminiCoachResult.Failure) {
                    errorsMapFlow.update { current -> current + (key to outcome.userMessage) }
                } else {
                    lastPromptsByWorkoutKey.update { current -> current - key }
                }
            } finally {
                loadingKeysFlow.update { current -> current - key }
            }
        }
    }

    /**
     * Re-sends the last attempted prompt for [context], falling back to the default initial
     * analysis prompt when no failed prompt was recorded.
     *
     * @param context Active [WorkoutCoachContext] whose failed request should be retried.
     */
    fun retryLastPrompt(context: WorkoutCoachContext) {
        val prompt = lastPromptsByWorkoutKey.value[context.workoutKey]
            ?: CoachPromptBuilder.DEFAULT_INITIAL_ANALYSIS_PROMPT
        askCoach(context = context, prompt = prompt)
    }

    /**
     * Clears any transient error banner and pending retry prompt for [context].
     *
     * @param context Workout whose active error banner is being dismissed or disposed.
     */
    fun dismissError(context: WorkoutCoachContext) {
        val key = context.workoutKey
        errorsMapFlow.update { current -> current - key }
        if (key !in loadingKeysFlow.value) {
            lastPromptsByWorkoutKey.update { current -> current - key }
        }
    }

    /**
     * Clears persisted chat messages and any active error banner for [context].
     *
     * @param context Workout whose coach conversation should be reset.
     */
    fun clearThread(context: WorkoutCoachContext) {
        dismissError(context)
        viewModelScope.launch {
            coachRepository.clearWorkoutThread(context)
        }
    }

    /**
     * Promotes a Coach follow-up [NextRunFocusCue] proposal to the active pre-run cue in Room.
     *
     * @param cue Proposed [NextRunFocusCue] accepted by the athlete.
     */
    fun acceptProposedRunFocus(cue: NextRunFocusCue) {
        viewModelScope.launch {
            coachRepository.acceptProposedRunFocus(cue)
        }
    }

    /**
     * Saves an athlete-accepted [ProposedStrengthSwap] so tailoring and hub cues reflect the swap.
     *
     * @param swap Proposed [ProposedStrengthSwap] accepted by the athlete.
     */
    fun acceptProposedStrengthSwap(swap: ProposedStrengthSwap) {
        viewModelScope.launch {
            coachRepository.acceptProposedStrengthSwap(swap)
        }
    }

    /**
     * Persists a 7-day [CrossModalBodyNote] shared across Running and Strength readiness briefings.
     *
     * @param note Physical cue and optional protective BPM offset to store.
     */
    fun saveBodyNote(note: CrossModalBodyNote) {
        viewModelScope.launch {
            coachRepository.saveBodyNote(note)
        }
    }

    /**
     * Persists a historical [ExerciseCoachNote] under its canonical `exerciseId`.
     *
     * @param note Exercise-scoped coach note to store.
     */
    fun saveExerciseCoachNote(note: ExerciseCoachNote) {
        viewModelScope.launch {
            coachRepository.saveExerciseCoachNote(note)
        }
    }

    /**
     * Dismisses the active pre-run cue associated with [sessionId].
     *
     * @param sessionId Run session identifier backing the cue.
     */
    fun dismissRunCue(sessionId: String) {
        viewModelScope.launch {
            coachRepository.dismissRunCue(sessionId)
        }
    }

    /**
     * Restores a previously dismissed pre-run focus cue associated with [sessionId].
     *
     * @param sessionId Run session identifier backing the cue.
     */
    fun undoDismissRunCue(sessionId: String) {
        viewModelScope.launch {
            coachRepository.undoDismissRunCue(sessionId)
        }
    }

    /**
     * Requests or loads same-day cached multi-variant Gemini workout tailoring refinements.
     *
     * @param template Target master [WorkoutTemplate].
     * @param baselineVariants Offline-first deterministic plans keyed by variant slug.
     * @param lastSessionId Latest completed session ID for [template], or `"none"`.
     */
    suspend fun requestTailoredVariants(
        template: WorkoutTemplate,
        baselineVariants: Map<String, TailoredWorkoutPlan>,
        lastSessionId: String,
    ): TailoredVariantsBundle? = coachRepository.tailorWorkoutWithGemini(
        template = template,
        baselineVariants = baselineVariants,
        lastSessionId = lastSessionId,
        modelId = uiState.value.activeModel.modelId,
        athleteProfileSummary = uiState.value.athleteProfileSummary,
    )

    /**
     * Copies the user's persisted [athleteProfile] into [context] prior to prompt construction.
     *
     * @param context Base [WorkoutCoachContext] from the screen.
     * @param athleteProfile Active athlete profile summary from [UserSettings].
     */
    private fun applyAthleteProfile(
        context: WorkoutCoachContext,
        athleteProfile: String,
    ): WorkoutCoachContext = when (context) {
        is RunCoachContext -> context.copy(athleteProfileSummary = athleteProfile)
        is StrengthCoachContext -> context.copy(athleteProfileSummary = athleteProfile)
    }

    /**
     * Combines Room threads, decoded cues, request state, vault status, and settings into [CoachUiState].
     *
     * @param threads Persisted coach chat threads indexed by `workoutKey`.
     * @param cueEntities Raw persisted [CoachingCueEntity] rows from Room.
     * @param requestState Pair of active loading workout keys and latest error messages.
     * @param apiKeyStatus Current [ApiKeyVaultStatus] snapshot.
     * @param settings Current [UserSettings] supplying model and athlete profile.
     */
    private fun assembleCoachUiState(
        threads: Map<String, List<CoachChatMessage>>,
        cueEntities: List<CoachingCueEntity>,
        requestState: Pair<Set<String>, Map<String, String>>,
        apiKeyStatus: ApiKeyVaultStatus,
        settings: UserSettings,
    ): CoachUiState {
        val decodedCues = decodeCoachingCues(cueEntities, clockMillis())
        return CoachUiState(
            threadsByWorkoutKey = threads,
            loadingWorkoutKeys = requestState.first,
            errorsByWorkoutKey = requestState.second,
            apiKeyStatus = apiKeyStatus,
            activeModel = settings.coachModel,
            activeModelId = settings.resolveEffectiveCoachModelId(),
            athleteProfileSummary = settings.athleteProfileSummary,
            activeRunFocusCue = decodedCues.activeRunFocusCue,
            isRunCueDismissed = decodedCues.isRunCueDismissed,
            dismissedRunWorkoutKey = decodedCues.dismissedRunWorkoutKey,
            dismissedRunCueUpdatedAtMillis = decodedCues.dismissedRunCueUpdatedAtMillis,
            strengthFocusByTemplateId = decodedCues.strengthFocusByTemplateId,
            acceptedSwapsByTemplateId = decodedCues.acceptedSwapsByTemplateId,
            activeBodyNote = decodedCues.activeBodyNote,
            exerciseNotesByExerciseId = decodedCues.exerciseNotesByExerciseId,
            runThreadMetadata = decodedCues.runThreadMetadata,
        )
    }

    /**
     * Decodes [entities] into typed closed-loop cues, filtering expired 7-day body notes and swaps.
     *
     * @param entities Raw [CoachingCueEntity] rows observed from Room.
     * @param nowMillis Reference UTC epoch timestamp in milliseconds for expiry filtering.
     */
    private fun decodeCoachingCues(
        entities: List<CoachingCueEntity>,
        nowMillis: Long,
    ): DecodedCoachingCues {
        if (entities.isEmpty()) return DecodedCoachingCues()
        var runCue: NextRunFocusCue? = null
        var isRunDismissed = false
        var dismissedRunKey: String? = null
        var dismissedRunUpdatedAtMillis: Long? = null
        val strengthFocus = LinkedHashMap<String, NextStrengthFocusCue>()
        val acceptedSwaps = LinkedHashMap<String, ProposedStrengthSwap>()
        var bodyNote: CrossModalBodyNote? = null
        val exerciseNotes = LinkedHashMap<String, List<ExerciseCoachNote>>()
        val runMetaList = ArrayList<RunThreadMetadata>()

        entities.forEach { entity ->
            when {
                entity.cueKey == CoachingCueKeys.KEY_ACTIVE_RUN_FOCUS ||
                    entity.category == CoachingCueKeys.CATEGORY_RUN_FOCUS -> {
                    if (entity.isDismissed) {
                        isRunDismissed = true
                        dismissedRunKey = entity.sourceWorkoutKey
                        dismissedRunUpdatedAtMillis = entity.updatedAtEpochMillis
                        runCue = null
                    } else {
                        runCue = StructuredCoachJsonCodec.decodeNextRunFocus(entity.payloadJson)
                    }
                }
                entity.category == CoachingCueKeys.CATEGORY_STRENGTH_FOCUS && !entity.isDismissed -> {
                    StructuredCoachJsonCodec.decodeNextStrengthFocus(entity.payloadJson)?.let { cue ->
                        val rawKey = cue.templateId.ifBlank {
                            entity.cueKey.removePrefix(STRENGTH_FOCUS_KEY_PREFIX)
                        }
                        val normalizedKey = CoachingCueKeys.normalizeTemplateId(rawKey)
                        if (normalizedKey.isNotBlank()) strengthFocus.putIfAbsent(normalizedKey, cue)
                    }
                }
                entity.category == CoachingCueKeys.CATEGORY_STRENGTH_SWAP && !entity.isDismissed -> {
                    val entityExpired = entity.expiresAtEpochMillis?.let { it <= nowMillis } == true
                    if (!entityExpired) {
                        StructuredCoachJsonCodec.decodeProposedStrengthSwap(entity.payloadJson)?.let { swap ->
                            val rawKey = swap.templateId.ifBlank {
                                entity.cueKey.removePrefix(STRENGTH_SWAP_KEY_PREFIX)
                            }
                            val normalizedKey = CoachingCueKeys.normalizeTemplateId(rawKey)
                            if (normalizedKey.isNotBlank()) acceptedSwaps.putIfAbsent(normalizedKey, swap)
                        }
                    }
                }
                entity.category == CoachingCueKeys.CATEGORY_BODY_NOTE && !entity.isDismissed -> {
                    val entityExpired = entity.expiresAtEpochMillis?.let { it <= nowMillis } == true
                    if (!entityExpired) {
                        val decoded = StructuredCoachJsonCodec.decodeBodyNote(entity.payloadJson)
                        if (decoded != null && decoded.expiresAtEpochMillis > nowMillis && bodyNote == null) {
                            bodyNote = decoded
                        }
                    }
                }
                entity.category == CoachingCueKeys.CATEGORY_EXERCISE_NOTES && !entity.isDismissed -> {
                    val decodedNotes = StructuredCoachJsonCodec.decodeExerciseCoachNotes(entity.payloadJson)
                    val normalizedId = CoachingCueKeys.normalizeExerciseId(
                        decodedNotes.firstOrNull()?.exerciseId
                            ?: entity.cueKey.removePrefix(EXERCISE_NOTES_KEY_PREFIX),
                    )
                    if (normalizedId.isNotEmpty() && decodedNotes.isNotEmpty()) {
                        exerciseNotes.putIfAbsent(normalizedId, decodedNotes)
                    }
                }
                entity.category == CoachingCueKeys.CATEGORY_RUN_THREAD_META && !entity.isDismissed -> {
                    StructuredCoachJsonCodec.decodeRunThreadMetadata(entity.payloadJson)?.let(runMetaList::add)
                }
            }
        }
        return DecodedCoachingCues(
            activeRunFocusCue = runCue,
            isRunCueDismissed = isRunDismissed,
            dismissedRunWorkoutKey = dismissedRunKey,
            dismissedRunCueUpdatedAtMillis = dismissedRunUpdatedAtMillis,
            strengthFocusByTemplateId = strengthFocus,
            acceptedSwapsByTemplateId = acceptedSwaps,
            activeBodyNote = bodyNote,
            exerciseNotesByExerciseId = exerciseNotes,
            runThreadMetadata = runMetaList,
        )
    }

    /**
     * Factory builder for constructing [CoachViewModel] without reflection or DI frameworks.
     */
    companion object {
        private const val STRENGTH_FOCUS_KEY_PREFIX: String = "strength_focus:"
        private const val STRENGTH_SWAP_KEY_PREFIX: String = "strength_swap:"
        private const val EXERCISE_NOTES_KEY_PREFIX: String = "exercise_notes:"

        /**
         * Creates a [ViewModelProvider.Factory] wired to [coachRepository], [settingsRepository], and [apiKeyVault].
         *
         * @param coachRepository Repository handling persisted coach chats and Gemini calls.
         * @param settingsRepository Repository providing model and athlete profile settings.
         * @param apiKeyVault Encrypted API key vault exposing readiness status.
         */
        fun factory(
            coachRepository: CoachRepository,
            settingsRepository: SettingsRepository,
            apiKeyVault: ApiKeyVault,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CoachViewModel(
                    coachRepository = coachRepository,
                    settingsRepository = settingsRepository,
                    apiKeyVault = apiKeyVault,
                )
            }
        }
    }
}
