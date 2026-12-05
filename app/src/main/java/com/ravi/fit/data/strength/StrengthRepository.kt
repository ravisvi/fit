package com.ravi.fit.data.strength

import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.StrengthDao
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.domain.strength.ActiveExerciseGroup
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.PrescribedSetSpec
import com.ravi.fit.domain.strength.SetType
import com.ravi.fit.domain.strength.StrengthContinuityEngine
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.domain.strength.TailoredCircuitSpec
import com.ravi.fit.domain.strength.TailoredExerciseDiff
import com.ravi.fit.domain.strength.TailoredWorkoutPlan
import com.ravi.fit.domain.strength.TemplateExerciseSlot
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.domain.strength.WorkoutTemplate
import java.util.UUID
import kotlin.math.round
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Offline-first repository boundary managing the Movement-Pattern Exercise Library, master
 * [WorkoutTemplate] routines, Program & Template Studio CRUD, mutable [ActiveWorkoutSession]
 * logging, Health Connect strength session writes, and completed workout summaries.
 */
interface StrengthRepository {
    /** Reactive stream of ordered active (non-archived) master [WorkoutTemplate] routines. */
    val templatesFlow: Flow<List<WorkoutTemplate>>

    /** Reactive stream of archived [WorkoutTemplate] routines available for restoration. */
    val archivedTemplatesFlow: Flow<List<WorkoutTemplate>>
        get() = emptyFlow()

    /** Reactive stream of alphabetical [ExerciseDefinition] entries in the library. */
    val exercisesFlow: Flow<List<ExerciseDefinition>>

    /** Reactive stream of the currently active [ActiveWorkoutSession], or `null` when idle. */
    val activeSessionFlow: Flow<ActiveWorkoutSession?>

    /** Reactive stream of finished [CompletedStrengthWorkoutSummary] records newest first. */
    val completedSessionsFlow: Flow<List<CompletedStrengthWorkoutSummary>>

    /**
     * Seeds the default Movement-Pattern Exercise Library and 4 personal templates on first launch.
     */
    suspend fun ensureSeeded()

    /**
     * Clones [templateId] into a mutable active session (or returns the existing active session ID
     * if a workout is already in progress).
     *
     * @param templateId Identifier of the master [WorkoutTemplate] to start.
     * @param useRawLastLoads When `true`, clones exact prior loads without RIR-gated `+2.5 lb` progression.
     */
    suspend fun startSessionFromTemplate(
        templateId: String,
        useRawLastLoads: Boolean = false,
    ): String?

    /**
     * Clones a session-only [TailoredWorkoutPlan] into a live active session without altering the
     * master template (`isSessionOnlyTailoring = true`, `hasStructuralChanges = false`).
     *
     * @param plan Tailored [TailoredWorkoutPlan] prescribing loads, reps, RIR, or circuit intervals.
     */
    suspend fun startTailoredSession(plan: TailoredWorkoutPlan): String? = null

    /**
     * Rewrites uncompleted sets of the currently active session to match [plan], leaving any
     * already-completed sets untouched and keeping `hasStructuralChanges = false`.
     *
     * @param plan Updated [TailoredWorkoutPlan] selected by the athlete.
     */
    suspend fun applyTailoredPlanToActiveSession(plan: TailoredWorkoutPlan) {}

    /**
     * Atomically records [rir] (`0..4`) and marks [setId] completed (`isCompleted = true`) in 1 tap.
     *
     * @param setId Target set primary key.
     * @param rir Athlete-rated Reps-in-Reserve (`0..4`).
     */
    suspend fun completeSetWithRir(setId: Long, rir: Int): Boolean = false

    /**
     * Marks [setId] completed only when currently pending (`isCompleted = false`), returning `true`
     * when a pending set transitioned to completed.
     *
     * @param setId Target set primary key.
     */
    suspend fun completeSetIfPending(setId: Long): Boolean = false

    /**
     * Adjusts a set's external load by [deltaLbs], clamped to `>= 0.0` lb.
     *
     * @param setId Target set primary key.
     * @param deltaLbs Signed weight increment or decrement in pounds.
     */
    suspend fun adjustSetWeight(setId: Long, deltaLbs: Double)

    /**
     * Adjusts a set's repetition count or timed duration by [delta], clamped to `>= 1`.
     *
     * @param setId Target set primary key.
     * @param delta Signed repetition or second increment/decrement.
     */
    suspend fun adjustSetRepsOrSeconds(setId: Long, delta: Int)

    /**
     * Sets an exact external load in pounds on [setId], clamped to `>= 0.0` and rounded to `0.1` lb.
     *
     * @param setId Target set primary key.
     * @param weightLbs Exact external load in pounds.
     */
    suspend fun setExactWeight(setId: Long, weightLbs: Double) {}

    /**
     * Sets an exact repetition count or timed duration in seconds on [setId], clamped to `>= 1`.
     *
     * @param setId Target set primary key.
     * @param repsOrSeconds Exact repetition count or duration in seconds.
     */
    suspend fun setExactRepsOrSeconds(setId: Long, repsOrSeconds: Int) {}

    /**
     * Records or clears Reps-in-Reserve (`0..4`) on [setId].
     *
     * @param setId Target set primary key.
     * @param rir Selected RIR value (`0..4`), or `null` to clear.
     */
    suspend fun selectSetRir(setId: Long, rir: Int?)

    /**
     * Cycles a set's [SetType] (`WARMUP -> TOP -> WORKING -> WARMUP`).
     *
     * @param setId Target set primary key.
     */
    suspend fun cycleSetType(setId: Long)

    /**
     * Flips completion state on [setId], stamping `completedAtEpochMillis`, and returns the new
     * `isCompleted` flag so callers can trigger haptics-only rest timers when `true`.
     *
     * @param setId Target set primary key.
     */
    suspend fun toggleSetCompleted(setId: Long): Boolean

    /**
     * Appends `+1 Set` to [exerciseOrder] in [sessionId] by cloning its last set as an uncompleted
     * `WORKING` set and flagging `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder 0-based exercise card index within the session.
     */
    suspend fun addSetToExercise(sessionId: String, exerciseOrder: Int)

    /**
     * Removes [setId], re-numbering remaining sets `1..K` (or compacting exercise orders if empty)
     * and flagging `hasStructuralChanges = true`.
     *
     * @param setId Primary key of the set to delete.
     */
    suspend fun removeSet(setId: Long)

    /**
     * Moves the exercise block at [fromOrder] by [deltaOrder] (`-1` up, `+1` down) when in bounds
     * and flags `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param fromOrder Current 0-based order of the exercise block.
     * @param deltaOrder Signed offset (`-1` or `+1`) to swap with.
     */
    suspend fun moveExercise(sessionId: String, fromOrder: Int, deltaOrder: Int)

    /**
     * Swaps the exercise at [exerciseOrder] for a biomechanically equivalent [newExercise],
     * reconciling timed vs. rep defaults cleanly and flagging `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder 0-based order of the exercise block to replace.
     * @param newExercise Replacement [ExerciseDefinition] selected by the athlete.
     */
    suspend fun swapExercise(
        sessionId: String,
        exerciseOrder: Int,
        newExercise: ExerciseDefinition,
    )

    /**
     * Appends [exercise] with 3 default working sets at the end of [sessionId] and flags
     * `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exercise [ExerciseDefinition] to append to the workout.
     */
    suspend fun addExerciseToSession(sessionId: String, exercise: ExerciseDefinition)

    /**
     * Saves athlete workout [notes] on [sessionId].
     *
     * @param sessionId Target workout session identifier.
     * @param notes Athlete session notes text.
     */
    suspend fun updateSessionNotes(sessionId: String, notes: String)

    /**
     * Marks [sessionId] `COMPLETED` without requiring all sets to be checked off, optionally
     * updating the source master template, writes `EXERCISE_TYPE_STRENGTH_TRAINING` to Health
     * Connect, and returns the [CompletedStrengthWorkoutSummary].
     *
     * @param sessionId Active workout session identifier to finish.
     * @param updateMasterTemplate `true` to persist structural/exercise edits back to the template.
     */
    suspend fun finishSession(
        sessionId: String,
        updateMasterTemplate: Boolean,
    ): CompletedStrengthWorkoutSummary?

    /**
     * Transitions a `COMPLETED` [sessionId] back to `ACTIVE`, clearing `completedAtEpochMillis`
     * while preserving `startedAtEpochMillis`, logged sets, notes, and Health Connect ID, unless
     * another session is already `ACTIVE`. Returns `true` when reopened.
     *
     * @param sessionId Completed workout session identifier to reopen.
     */
    suspend fun reopenSession(sessionId: String): Boolean = false

    /**
     * Permanently deletes all sets and session metadata for an abandoned active [sessionId].
     *
     * @param sessionId Active workout session identifier to discard.
     */
    suspend fun discardSession(sessionId: String)

    /**
     * Saves [draft] as a new or updated master [WorkoutTemplate], returning its `templateId`.
     *
     * @param draft Configured [TemplateStudioDraft] from the Template Studio editor.
     */
    suspend fun saveTemplateDraft(draft: TemplateStudioDraft): String? = null

    /**
     * Clones [templateId] into a new active [WorkoutTemplate] routine (`"(Copy)"`).
     *
     * @param templateId Source template identifier to duplicate.
     */
    suspend fun duplicateTemplate(templateId: String): String? = null

    /**
     * Moves [templateId] by [deltaOrder] (`-1` up, `+1` down) among active Strength Hub templates.
     *
     * @param templateId Target template identifier.
     * @param deltaOrder Relative position delta (`-1` or `+1`).
     */
    suspend fun moveTemplateOrder(templateId: String, deltaOrder: Int) {}

    /**
     * Archives (`archived = true`) or restores (`archived = false`) [templateId].
     *
     * @param templateId Target template identifier.
     * @param archived Whether the template should be moved to the archive drawer.
     */
    suspend fun setTemplateArchived(templateId: String, archived: Boolean) {}

    /**
     * Creates a custom [ExerciseDefinition] in the Movement-Pattern Exercise Library.
     *
     * @param name Custom exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault `true` when sets default to seconds rather than repetitions.
     */
    suspend fun createCustomExercise(
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean = false,
    ): ExerciseDefinition? = null
}

/**
 * Room-backed [StrengthRepository] separating master [WorkoutTemplate] definitions from mutable
 * live [ActiveWorkoutSession] records and writing completed sessions to Health Connect.
 *
 * @property strengthDao Room [StrengthDao] persisting exercises, templates, sessions, and sets.
 * @property healthConnectGateway Gateway writing completed strength workouts to Health Connect.
 * @property clockMillis Injectable UTC epoch-millisecond clock for deterministic testing.
 * @property sessionIdGenerator Injectable UUID generator for deterministic session identifiers.
 */
class OfflineFirstStrengthRepository(
    private val strengthDao: StrengthDao,
    private val healthConnectGateway: HealthConnectStrengthGateway,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val sessionIdGenerator: () -> String = { UUID.randomUUID().toString() },
) : StrengthRepository {
    private val sessionStartMutex = Mutex()

    /** Streams all active master [WorkoutTemplate] routines ordered by `sortOrder`. */
    override val templatesFlow: Flow<List<WorkoutTemplate>> =
        strengthDao.observeAllTemplates().map { entities ->
            entities.map(::toWorkoutTemplate)
        }

    /** Streams archived master [WorkoutTemplate] routines ordered by `sortOrder`. */
    override val archivedTemplatesFlow: Flow<List<WorkoutTemplate>> =
        strengthDao.observeArchivedTemplates().map { entities ->
            entities.map(::toWorkoutTemplate)
        }

    /** Streams all [ExerciseDefinition] entries ordered alphabetically. */
    override val exercisesFlow: Flow<List<ExerciseDefinition>> =
        strengthDao.observeAllExercises().map { entities ->
            entities.map(::toExerciseDefinition)
        }

    /** Streams the live [ActiveWorkoutSession] enriched with Epley 1RM, RIR hints, and ghost sets. */
    override val activeSessionFlow: Flow<ActiveWorkoutSession?> = combine(
        strengthDao.observeActiveSession(),
        strengthDao.observeAllSessionSets(),
        strengthDao.observeCompletedSessions(),
    ) { activeEntity, allSets, _ ->
        if (activeEntity == null) null else buildActiveWorkoutSession(activeEntity, allSets)
    }

    /** Streams finished [CompletedStrengthWorkoutSummary] records ordered newest first. */
    override val completedSessionsFlow: Flow<List<CompletedStrengthWorkoutSummary>> = combine(
        strengthDao.observeCompletedSessions(),
        strengthDao.observeAllSessionSets(),
    ) { completedEntities, allSets ->
        buildCompletedSummaries(completedEntities, allSets)
    }

    /**
     * Upserts the canonical Movement-Pattern Exercise Library idempotently on every launch (so newly
     * added seed exercises backfill existing devices without touching custom `custom_...` rows),
     * and seeds the 4 personal workout templates once when empty.
     */
    override suspend fun ensureSeeded() {
        val exercises = StrengthSeedCatalog.defaultExercises().map(::toExerciseEntity)
        strengthDao.upsertExercises(exercises)
        if (strengthDao.countTemplates() == EMPTY_COUNT) {
            val templates = StrengthSeedCatalog.defaultTemplates().mapIndexed(::toTemplateEntity)
            strengthDao.upsertTemplates(templates)
        }
    }

    /**
     * Starts a live workout cloned from [templateId] using same-template set-by-set continuity
     * when prior completed sessions exist, or returns the active `sessionId` if already running.
     *
     * @param templateId Master template slug to clone.
     * @param useRawLastLoads When `true`, clones exact prior loads without `+2.5 lb` progression.
     */
    override suspend fun startSessionFromTemplate(
        templateId: String,
        useRawLastLoads: Boolean,
    ): String? = sessionStartMutex.withLock {
        val existingActive = strengthDao.observeActiveSession().firstOrNull()
        if (existingActive != null) return@withLock existingActive.sessionId
        val templateEntity = strengthDao.getTemplateById(templateId) ?: return@withLock null
        val newSessionId = sessionIdGenerator()
        val template = toWorkoutTemplate(templateEntity)
        val priorRecord = findLatestCompletedRecordForTemplate(templateId, template.slots)
        val prescribedBySlot = StrengthContinuityEngine.buildInitialPrescribedSetsForTemplate(
            template = template,
            priorSameTemplateRecord = priorRecord,
            allowProgression = !useRawLastLoads,
        )
        val sessionEntity = createInitialSessionEntity(newSessionId, templateEntity, isSessionOnlyTailoring = false)
        val initialSets = buildSetsFromPrescriptions(newSessionId, template.slots, prescribedBySlot)
        strengthDao.insertSessionWithSets(sessionEntity, initialSets)
        newSessionId
    }

    /**
     * Clones a session-only [TailoredWorkoutPlan] into a live active session (`isSessionOnlyTailoring = true`)
     * while leaving `hasStructuralChanges = false` so temporary deloads never trigger template prompts.
     *
     * @param plan Tailored [TailoredWorkoutPlan] to launch.
     */
    override suspend fun startTailoredSession(plan: TailoredWorkoutPlan): String? = sessionStartMutex.withLock {
        val existingActive = strengthDao.observeActiveSession().firstOrNull()
        if (existingActive != null) return@withLock existingActive.sessionId
        val templateEntity = strengthDao.getTemplateById(plan.templateId) ?: return@withLock null
        val newSessionId = sessionIdGenerator()
        val circuitSpec = plan.circuitSpec
        val sessionEntity = createInitialSessionEntity(
            sessionId = newSessionId,
            template = templateEntity,
            isSessionOnlyTailoring = true,
            workSecondsOverride = circuitSpec?.prescribedWorkSeconds,
            transitionSecondsOverride = circuitSpec?.prescribedTransitionSeconds,
            restSecondsOverride = circuitSpec?.prescribedRestSeconds,
        )
        val tailoredSets = buildSetsFromTailoredDiffs(
            sessionId = newSessionId,
            diffs = plan.exerciseDiffs,
            circuitSpec = circuitSpec,
            templateWorkSeconds = templateEntity.workSeconds,
        )
        strengthDao.insertSessionWithSets(sessionEntity, tailoredSets)
        newSessionId
    }

    /**
     * Rewrites uncompleted sets in the currently active workout session to match [plan], matching
     * by `exerciseId` first (without reusing already-consumed slots) and falling back to
     * `slotIndex == exerciseOrder` only for explicit Coach swaps matching the group's exercise name.
     *
     * @param plan Tailored [TailoredWorkoutPlan] applied mid-workout.
     */
    override suspend fun applyTailoredPlanToActiveSession(plan: TailoredWorkoutPlan) {
        val activeEntity = strengthDao.observeActiveSession().firstOrNull() ?: return
        val sessionSets = sortSessionSets(strengthDao.getSetsForSession(activeEntity.sessionId))
        val templateWorkSeconds = strengthDao.getTemplateById(activeEntity.sourceTemplateId)?.workSeconds
            ?: ZERO_SECONDS
        val setsToUpsert = mutableListOf<SessionSetEntity>()
        val consumedSlotIndices = HashSet<Int>()
        sessionSets.groupBy(SessionSetEntity::exerciseOrder).forEach { (exerciseOrder, groupSets) ->
            val hasCompletedSets = groupSets.any(SessionSetEntity::isCompleted)
            val diff = findMatchingTailoredDiff(
                exerciseOrder = exerciseOrder,
                header = groupSets.first(),
                hasCompletedSets = hasCompletedSets,
                diffs = plan.exerciseDiffs,
                consumedSlotIndices = consumedSlotIndices,
            ) ?: return@forEach
            consumedSlotIndices.add(diff.slotIndex)
            applyDiffToGroupSets(
                sessionId = activeEntity.sessionId,
                exerciseOrder = exerciseOrder,
                groupSets = groupSets,
                diff = diff,
                circuitSpec = plan.circuitSpec,
                templateWorkSeconds = templateWorkSeconds,
                setsToUpsert = setsToUpsert,
            )
        }
        if (setsToUpsert.isNotEmpty()) {
            strengthDao.insertSets(setsToUpsert)
        }
        val circuitSpec = plan.circuitSpec
        strengthDao.updateSessionTailoredIntervals(
            sessionId = activeEntity.sessionId,
            workSeconds = circuitSpec?.prescribedWorkSeconds ?: activeEntity.workSeconds,
            transitionSeconds = circuitSpec?.prescribedTransitionSeconds ?: activeEntity.transitionSeconds,
            restSeconds = circuitSpec?.prescribedRestSeconds ?: activeEntity.restSeconds,
            isSessionOnlyTailoring = true,
        )
    }

    /**
     * Matches an active session exercise group to a [TailoredExerciseDiff] by `exerciseId` first
     * while tracking [consumedSlotIndices], falling back to `slotIndex` only for explicit Coach swaps
     * when the group has no completed sets yet.
     *
     * @param exerciseOrder 0-based group order in the active session.
     * @param header First [SessionSetEntity] in the active group.
     * @param hasCompletedSets `true` when at least one set in the group is already completed.
     * @param diffs Candidate [TailoredExerciseDiff] entries from the plan.
     * @param consumedSlotIndices Slot indices already matched to earlier groups.
     */
    private fun findMatchingTailoredDiff(
        exerciseOrder: Int,
        header: SessionSetEntity,
        hasCompletedSets: Boolean,
        diffs: List<TailoredExerciseDiff>,
        consumedSlotIndices: Set<Int>,
    ): TailoredExerciseDiff? {
        val byExerciseId = diffs.firstOrNull { candidate ->
            candidate.slotIndex !in consumedSlotIndices && candidate.exerciseId == header.exerciseId
        }
        if (byExerciseId != null) return byExerciseId
        if (hasCompletedSets) return null
        return diffs.firstOrNull { candidate ->
            candidate.slotIndex !in consumedSlotIndices &&
                candidate.slotIndex == exerciseOrder &&
                !candidate.swappedFromExerciseName.isNullOrBlank() &&
                candidate.swappedFromExerciseName.equals(header.exerciseName, ignoreCase = true)
        }
    }

    /**
     * Rewrites uncompleted sets in [groupSets] to match [diff], preserving completed sets, deleting
     * excess uncompleted sets, and inserting missing uncompleted sets.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder 0-based order of the exercise block.
     * @param groupSets Existing sorted sets in the group.
     * @param diff Matched [TailoredExerciseDiff] to apply.
     * @param circuitSpec Optional tailored circuit specification aligning main-station rounds/seconds.
     * @param templateWorkSeconds Baseline template circuit work interval in seconds.
     * @param setsToUpsert Accumulator of set rows to insert/update.
     */
    private suspend fun applyDiffToGroupSets(
        sessionId: String,
        exerciseOrder: Int,
        groupSets: List<SessionSetEntity>,
        diff: TailoredExerciseDiff,
        circuitSpec: TailoredCircuitSpec?,
        templateWorkSeconds: Int,
        setsToUpsert: MutableList<SessionSetEntity>,
    ) {
        val targetSpecs = resolveTailoredDiffSets(diff, circuitSpec, templateWorkSeconds)
        if (targetSpecs.isEmpty()) return
        val completedSets = groupSets.filter(SessionSetEntity::isCompleted)
        val uncompletedSets = groupSets.filterNot(SessionSetEntity::isCompleted)
        val desiredUncompletedCount = (targetSpecs.size - completedSets.size).coerceAtLeast(EMPTY_COUNT)
        val keptUncompletedIds = uncompletedSets.take(desiredUncompletedCount).map(SessionSetEntity::setId).toSet()

        uncompletedSets.drop(desiredUncompletedCount).forEach { excessSet ->
            strengthDao.deleteSetById(excessSet.setId)
        }

        val surviving = groupSets.filter { it.isCompleted || it.setId in keptUncompletedIds }
        surviving.forEachIndexed { index, existing ->
            val targetNumber = index + FIRST_SET_NUMBER
            if (existing.isCompleted) {
                if (existing.setNumber != targetNumber) {
                    setsToUpsert.add(existing.copy(setNumber = targetNumber))
                }
            } else {
                val spec = targetSpecs.getOrNull(index) ?: targetSpecs.last()
                setsToUpsert.add(
                    existing.copy(
                        exerciseId = diff.exerciseId,
                        exerciseName = diff.exerciseName,
                        movementPattern = diff.movementPattern.name,
                        setNumber = targetNumber,
                        setType = spec.setType.name,
                        weightLbs = spec.weightLbs,
                        repsOrSeconds = spec.repsOrSeconds,
                        isTimedSet = spec.isTimedSet,
                        targetRir = spec.targetRir,
                    ),
                )
            }
        }

        val totalDesired = maxOf(targetSpecs.size, completedSets.size)
        for (index in surviving.size until totalDesired) {
            val spec = targetSpecs.getOrNull(index) ?: targetSpecs.last()
            setsToUpsert.add(
                SessionSetEntity(
                    setId = AUTO_GENERATE_SET_ID,
                    sessionId = sessionId,
                    exerciseOrder = exerciseOrder,
                    exerciseId = diff.exerciseId,
                    exerciseName = diff.exerciseName,
                    movementPattern = diff.movementPattern.name,
                    setNumber = index + FIRST_SET_NUMBER,
                    setType = spec.setType.name,
                    weightLbs = spec.weightLbs,
                    repsOrSeconds = spec.repsOrSeconds,
                    isTimedSet = spec.isTimedSet,
                    rir = null,
                    isCompleted = false,
                    completedAtEpochMillis = null,
                    targetRir = spec.targetRir,
                ),
            )
        }
    }

    /**
     * Atomically records [rir] (`0..4`) and checks off [setId] (`isCompleted = true`) in a single tap.
     *
     * @param setId Target set primary key.
     * @param rir Athlete-rated Reps-in-Reserve (`0..4`).
     */
    override suspend fun completeSetWithRir(
        setId: Long,
        rir: Int,
    ): Boolean {
        val existing = strengthDao.getSetById(setId) ?: return false
        val clampedRir = rir.coerceIn(StrengthMetrics.MIN_RIR, StrengthMetrics.MAX_RIR)
        strengthDao.completeSetWithRir(setId, clampedRir, clockMillis())
        if (!existing.isCompleted) {
            propagateWeightToSubsequentSets(setId)
        }
        return true
    }

    /**
     * Marks [setId] completed only if it is currently uncompleted, returning `true` when updated.
     *
     * @param setId Target set primary key.
     */
    override suspend fun completeSetIfPending(setId: Long): Boolean {
        val transitioned = strengthDao.markSetCompletedIfPending(setId, clockMillis()) > EMPTY_COUNT
        if (transitioned) {
            propagateWeightToSubsequentSets(setId)
        }
        return transitioned
    }

    /**
     * Increments or decrements `weightLbs` on [setId] by [deltaLbs], clamped to `>= 0.0`.
     *
     * @param setId Set primary key.
     * @param deltaLbs Weight delta in pounds.
     */
    override suspend fun adjustSetWeight(
        setId: Long,
        deltaLbs: Double,
    ) {
        if (!deltaLbs.isFinite()) return
        val existing = strengthDao.getSetById(setId) ?: return
        val rawWeight = (existing.weightLbs + deltaLbs).coerceAtLeast(MIN_WEIGHT_LBS)
        val roundedWeight = round(rawWeight * WEIGHT_PRECISION_FACTOR) / WEIGHT_PRECISION_FACTOR
        strengthDao.upsertSet(existing.copy(weightLbs = roundedWeight))
    }

    /**
     * Increments or decrements `repsOrSeconds` on [setId] by [delta], clamped to `>= 1`.
     *
     * @param setId Set primary key.
     * @param delta Repetition or duration delta.
     */
    override suspend fun adjustSetRepsOrSeconds(
        setId: Long,
        delta: Int,
    ) {
        val existing = strengthDao.getSetById(setId) ?: return
        val updatedCount = (existing.repsOrSeconds + delta).coerceAtLeast(MIN_REPS_OR_SECONDS)
        strengthDao.upsertSet(existing.copy(repsOrSeconds = updatedCount))
    }

    /**
     * Sets exact `weightLbs` on [setId], clamped to `>= 0.0` and rounded to `0.1` lb precision.
     *
     * @param setId Set primary key.
     * @param weightLbs Exact external load in pounds.
     */
    override suspend fun setExactWeight(
        setId: Long,
        weightLbs: Double,
    ) {
        if (!weightLbs.isFinite()) return
        val clamped = weightLbs.coerceAtLeast(MIN_WEIGHT_LBS)
        val rounded = round(clamped * EXACT_WEIGHT_PRECISION_FACTOR) / EXACT_WEIGHT_PRECISION_FACTOR
        strengthDao.updateSetWeight(setId, rounded)
    }

    /**
     * Sets exact `repsOrSeconds` on [setId], clamped to `>= 1`.
     *
     * @param setId Set primary key.
     * @param repsOrSeconds Exact repetition count or duration in seconds.
     */
    override suspend fun setExactRepsOrSeconds(
        setId: Long,
        repsOrSeconds: Int,
    ) {
        val clamped = repsOrSeconds.coerceAtLeast(MIN_REPS_OR_SECONDS)
        strengthDao.updateSetRepsOrSeconds(setId, clamped)
    }

    /**
     * Updates Reps-in-Reserve on [setId], clamping non-null [rir] into `0..4`.
     *
     * @param setId Set primary key.
     * @param rir Target RIR (`0..4`) or `null`.
     */
    override suspend fun selectSetRir(
        setId: Long,
        rir: Int?,
    ) {
        val existing = strengthDao.getSetById(setId) ?: return
        val clampedRir = rir?.coerceIn(StrengthMetrics.MIN_RIR, StrengthMetrics.MAX_RIR)
        strengthDao.upsertSet(existing.copy(rir = clampedRir))
    }

    /**
     * Cycles [SetType] (`W -> T -> B -> W`) on [setId] while keeping warm-up/timed RIR `null`
     * and preserving `targetRir` on working/top sets without pre-filling `rir`.
     *
     * @param setId Set primary key.
     */
    override suspend fun cycleSetType(setId: Long) {
        val existing = strengthDao.getSetById(setId) ?: return
        val nextType = SetType.next(SetType.fromStoredName(existing.setType))
        val isUntimedNonWarmup = !existing.isTimedSet && nextType != SetType.WARMUP
        val nextRir = if (isUntimedNonWarmup) existing.rir else null
        val nextTargetRir = if (isUntimedNonWarmup) {
            existing.targetRir ?: StrengthMetrics.DEFAULT_WORKING_RIR
        } else {
            null
        }
        strengthDao.upsertSet(existing.copy(setType = nextType.name, rir = nextRir, targetRir = nextTargetRir))
    }

    /**
     * Toggles `isCompleted` on [setId], stamps `completedAtEpochMillis`, and returns the new flag.
     *
     * @param setId Set primary key.
     */
    override suspend fun toggleSetCompleted(setId: Long): Boolean {
        val existing = strengthDao.getSetById(setId) ?: return false
        val nextCompleted = !existing.isCompleted
        val timestamp = if (nextCompleted) clockMillis() else null
        val nextRir = if (nextCompleted) existing.rir else null
        strengthDao.upsertSet(
            existing.copy(
                isCompleted = nextCompleted,
                completedAtEpochMillis = timestamp,
                rir = nextRir,
            ),
        )
        if (nextCompleted) {
            propagateWeightToSubsequentSets(setId)
        }
        return nextCompleted
    }

    /**
     * Clones the last set in [exerciseOrder] of [sessionId] as an uncompleted `WORKING` set,
     * falling back to the latest non-zero weight in the exercise group when the trailing set is `0 lb`,
     * and flags `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder 0-based order of the exercise block.
     */
    override suspend fun addSetToExercise(
        sessionId: String,
        exerciseOrder: Int,
    ) {
        val session = strengthDao.getSessionById(sessionId) ?: return
        val sortedGroupSets = sortSessionSets(
            strengthDao.getSetsForSession(sessionId).filter { set -> set.exerciseOrder == exerciseOrder },
        )
        val lastSet = sortedGroupSets.lastOrNull() ?: return
        val inheritedWeightLbs = resolveAddedSetWeightLbs(sortedGroupSets, lastSet)
        val targetRir = if (lastSet.isTimedSet) {
            null
        } else {
            lastSet.targetRir ?: StrengthMetrics.DEFAULT_WORKING_RIR
        }
        val appendedSet = lastSet.copy(
            setId = AUTO_GENERATE_SET_ID,
            setNumber = lastSet.setNumber + SET_NUMBER_STEP,
            setType = SetType.WORKING.name,
            weightLbs = inheritedWeightLbs,
            rir = null,
            isCompleted = false,
            completedAtEpochMillis = null,
            targetRir = targetRir,
        )
        strengthDao.insertSets(listOf(appendedSet))
        markStructuralChange(session)
    }

    /**
     * Deletes [setId], re-numbers remaining sets `1..K` (or compacts exercise orders if the last
     * set of a group was removed), and flags `hasStructuralChanges = true`.
     *
     * @param setId Set primary key to delete.
     */
    override suspend fun removeSet(setId: Long) {
        val targetSet = strengthDao.getSetById(setId) ?: return
        val session = strengthDao.getSessionById(targetSet.sessionId) ?: return
        strengthDao.deleteSetById(setId)
        val remainingSessionSets = strengthDao.getSetsForSession(targetSet.sessionId)
        val remainingInGroup = remainingSessionSets.filter { set ->
            set.exerciseOrder == targetSet.exerciseOrder
        }
        if (remainingInGroup.isNotEmpty()) {
            renumberGroupSets(remainingInGroup)
        } else {
            compactExerciseOrders(remainingSessionSets)
        }
        markStructuralChange(session)
    }

    /**
     * Swaps `exerciseOrder` of [fromOrder] with `fromOrder + deltaOrder` when in bounds and marks
     * `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param fromOrder Current 0-based exercise order.
     * @param deltaOrder Relative offset (`-1` or `+1`).
     */
    override suspend fun moveExercise(
        sessionId: String,
        fromOrder: Int,
        deltaOrder: Int,
    ) {
        if (deltaOrder == ZERO_DELTA) return
        val session = strengthDao.getSessionById(sessionId) ?: return
        val targetOrder = fromOrder + deltaOrder
        val allSets = strengthDao.getSetsForSession(sessionId)
        val fromSets = allSets.filter { set -> set.exerciseOrder == fromOrder }
        val adjacentSets = allSets.filter { set -> set.exerciseOrder == targetOrder }
        if (fromSets.isEmpty() || adjacentSets.isEmpty()) return
        val swappedSets = fromSets.map { set -> set.copy(exerciseOrder = targetOrder) } +
            adjacentSets.map { set -> set.copy(exerciseOrder = fromOrder) }
        strengthDao.insertSets(swappedSets)
        markStructuralChange(session)
    }

    /**
     * Replaces the exercise at [exerciseOrder] with [newExercise], adjusting timed vs. rep defaults
     * when `isTimedSet != newExercise.isTimedDefault`, and marks `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder 0-based order of the exercise block to swap.
     * @param newExercise Selected replacement [ExerciseDefinition].
     */
    override suspend fun swapExercise(
        sessionId: String,
        exerciseOrder: Int,
        newExercise: ExerciseDefinition,
    ) {
        val session = strengthDao.getSessionById(sessionId) ?: return
        val groupSets = strengthDao.getSetsForSession(sessionId)
            .filter { set -> set.exerciseOrder == exerciseOrder }
        if (groupSets.isEmpty()) return
        if (groupSets.all { set -> set.exerciseId == newExercise.exerciseId }) return
        val ghostSet = strengthDao.getLatestGhostSetForExercise(newExercise.exerciseId, sessionId)
        val fallbackWeightLbs = resolveSwapFallbackWeightLbs(newExercise, ghostSet)
        val updatedSets = groupSets.map { set ->
            applyExerciseSwapToSet(set, session, newExercise, fallbackWeightLbs, ghostSet)
        }
        strengthDao.insertSets(updatedSets)
        markStructuralChange(session)
    }

    /**
     * Appends 3 sets of [exercise] at `maxOrder + 1` in [sessionId] and marks
     * `hasStructuralChanges = true`.
     *
     * @param sessionId Active workout session identifier.
     * @param exercise [ExerciseDefinition] added to the live workout.
     */
    override suspend fun addExerciseToSession(
        sessionId: String,
        exercise: ExerciseDefinition,
    ) {
        val session = strengthDao.getSessionById(sessionId) ?: return
        val existingSets = strengthDao.getSetsForSession(sessionId)
        val nextOrder = (existingSets.maxOfOrNull(SessionSetEntity::exerciseOrder) ?: NO_EXERCISES_ORDER) +
            ORDER_STEP
        val ghostSet = strengthDao.getLatestGhostSetForExercise(exercise.exerciseId, sessionId)
        val addedSets = buildAddedExerciseSets(sessionId, nextOrder, exercise, ghostSet)
        strengthDao.insertSets(addedSets)
        markStructuralChange(session)
    }

    /**
     * Updates athlete [notes] on [sessionId].
     *
     * @param sessionId Target workout session identifier.
     * @param notes Updated notes text.
     */
    override suspend fun updateSessionNotes(
        sessionId: String,
        notes: String,
    ) {
        strengthDao.updateSessionNotes(sessionId, notes)
    }

    /**
     * Completes [sessionId] (even if unchecked sets remain), optionally updates the master
     * template, writes to Health Connect, and returns the [CompletedStrengthWorkoutSummary].
     *
     * @param sessionId Active workout session identifier.
     * @param updateMasterTemplate Whether to rebuild and save the master template's slots.
     */
    override suspend fun finishSession(
        sessionId: String,
        updateMasterTemplate: Boolean,
    ): CompletedStrengthWorkoutSummary? {
        val session = strengthDao.getSessionById(sessionId) ?: return null
        val completedAtMillis = maxOf(clockMillis(), session.startedAtEpochMillis)
        val sessionSets = strengthDao.getSetsForSession(sessionId)
        val exerciseGroups = buildSessionGroupsWithDaoGhosts(sessionId, sessionSets)
        if (updateMasterTemplate) {
            syncMasterTemplateFromSets(session, sessionSets)
        }
        val completedSetCount = exerciseGroups.sumOf { group ->
            group.sets.count(LoggedStrengthSet::isCompleted)
        }
        val totalVolumeLbs = StrengthMetrics.computeCompletedVolumeLbs(exerciseGroups)
        val hcSessionId = writeHealthConnectSessionSafely(
            session = session,
            completedAtMillis = completedAtMillis,
            completedSetCount = completedSetCount,
            totalVolumeLbs = totalVolumeLbs,
        )
        strengthDao.markSessionCompleted(
            sessionId = sessionId,
            status = STATUS_COMPLETED,
            completedAtMillis = completedAtMillis,
            hcSessionId = hcSessionId,
        )
        val completedSession = strengthDao.getSessionById(sessionId) ?: session.copy(
            status = STATUS_COMPLETED,
            completedAtEpochMillis = completedAtMillis,
            healthConnectSessionId = hcSessionId ?: session.healthConnectSessionId,
        )
        return assembleCompletedSummary(completedSession, completedAtMillis, exerciseGroups)
    }

    /**
     * Reopens a `COMPLETED` [sessionId] back into `ACTIVE` when no other workout is active,
     * clearing `completedAtEpochMillis` while preserving original start time, sets, and notes.
     *
     * @param sessionId Completed workout session identifier to resume.
     */
    override suspend fun reopenSession(sessionId: String): Boolean = sessionStartMutex.withLock {
        if (strengthDao.observeActiveSession().firstOrNull() != null) return@withLock false
        val target = strengthDao.getSessionById(sessionId) ?: return@withLock false
        if (target.status != STATUS_COMPLETED) return@withLock false
        strengthDao.upsertSession(
            target.copy(
                status = STATUS_ACTIVE,
                completedAtEpochMillis = null,
            ),
        )
        true
    }

    /**
     * Deletes all sets and the session row for [sessionId], and removes any prior Health Connect
     * exercise record if a reopened session had already been synced.
     *
     * @param sessionId Session identifier to discard.
     */
    override suspend fun discardSession(sessionId: String) {
        val session = strengthDao.getSessionById(sessionId)
        strengthDao.deleteSetsForSession(sessionId)
        strengthDao.deleteSession(sessionId)
        if (session?.healthConnectSessionId != null) {
            deleteHealthConnectSessionSafely(sessionId)
        }
    }

    /**
     * Persists [draft] as a new or edited master [WorkoutTemplate] via [TemplateCatalogMutator].
     *
     * @param draft Configured [TemplateStudioDraft] to save.
     */
    override suspend fun saveTemplateDraft(draft: TemplateStudioDraft): String? =
        TemplateCatalogMutator.saveDraft(strengthDao, draft)

    /**
     * Clones [templateId] into a new active [WorkoutTemplate] via [TemplateCatalogMutator].
     *
     * @param templateId Source template identifier.
     */
    override suspend fun duplicateTemplate(templateId: String): String? =
        TemplateCatalogMutator.duplicate(strengthDao, templateId)

    /**
     * Moves [templateId] by [deltaOrder] among active templates via [TemplateCatalogMutator].
     *
     * @param templateId Target template identifier.
     * @param deltaOrder Relative sort position delta (`-1` or `+1`).
     */
    override suspend fun moveTemplateOrder(
        templateId: String,
        deltaOrder: Int,
    ) {
        TemplateCatalogMutator.moveOrder(strengthDao, templateId, deltaOrder)
    }

    /**
     * Archives or restores [templateId] via [TemplateCatalogMutator].
     *
     * @param templateId Target template identifier.
     * @param archived `true` to archive; `false` to restore.
     */
    override suspend fun setTemplateArchived(
        templateId: String,
        archived: Boolean,
    ) {
        TemplateCatalogMutator.setArchived(strengthDao, templateId, archived)
    }

    /**
     * Creates a custom [ExerciseDefinition] in Room via [TemplateCatalogMutator].
     *
     * @param name Custom exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault `true` when sets default to seconds.
     */
    override suspend fun createCustomExercise(
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean,
    ): ExerciseDefinition? =
        TemplateCatalogMutator.createExercise(strengthDao, name, movementPattern, isTimedDefault)

    /**
     * Creates the initial `"ACTIVE"` [WorkoutSessionEntity] cloned from [template].
     *
     * @param sessionId Newly generated session UUID.
     * @param template Source [WorkoutTemplateEntity].
     * @param isSessionOnlyTailoring `true` when started or adjusted via `TailorWorkoutSheet`.
     * @param workSecondsOverride Optional circuit work duration override in seconds.
     * @param transitionSecondsOverride Optional circuit transition duration override in seconds.
     * @param restSecondsOverride Optional rest timer duration override in seconds.
     */
    private fun createInitialSessionEntity(
        sessionId: String,
        template: WorkoutTemplateEntity,
        isSessionOnlyTailoring: Boolean = false,
        workSecondsOverride: Int? = null,
        transitionSecondsOverride: Int? = null,
        restSecondsOverride: Int? = null,
    ): WorkoutSessionEntity = WorkoutSessionEntity(
        sessionId = sessionId,
        sourceTemplateId = template.templateId,
        title = template.title,
        isTimedCircuit = template.isTimedCircuit,
        workSeconds = workSecondsOverride ?: template.workSeconds,
        transitionSeconds = transitionSecondsOverride ?: template.transitionSeconds,
        restSeconds = restSecondsOverride ?: template.restSeconds,
        status = STATUS_ACTIVE,
        startedAtEpochMillis = clockMillis(),
        completedAtEpochMillis = null,
        hasStructuralChanges = false,
        healthConnectSessionId = null,
        notes = EMPTY_NOTES,
        isSessionOnlyTailoring = isSessionOnlyTailoring,
    )

    /**
     * Finds the newest completed session matching [templateId] and maps its sets into a
     * [StrengthContinuityEngine.PriorSessionRecord] for set-by-set continuity cloning, falling
     * back to the latest completed session of any missing slot's `exerciseId` after a 1-day swap.
     *
     * @param templateId Master template slug.
     * @param templateSlots Optional master template slots checked for per-slot fallback history.
     */
    private suspend fun findLatestCompletedRecordForTemplate(
        templateId: String,
        templateSlots: List<TemplateExerciseSlot> = emptyList(),
    ): StrengthContinuityEngine.PriorSessionRecord? {
        val latest = strengthDao.observeCompletedSessions().firstOrNull()
            ?.firstOrNull { session -> session.sourceTemplateId == templateId }
            ?: return null
        val sets = sortSessionSets(strengthDao.getSetsForSession(latest.sessionId))
        val exercises = sets
            .groupBy(SessionSetEntity::exerciseOrder)
            .values
            .mapNotNull { groupSets ->
                val completedSets = groupSets.filter(SessionSetEntity::isCompleted)
                if (completedSets.isEmpty()) return@mapNotNull null
                val header = groupSets.first()
                StrengthContinuityEngine.PriorSessionExercise(
                    exerciseId = header.exerciseId,
                    exerciseName = header.exerciseName,
                    movementPattern = MovementPattern.fromStoredName(header.movementPattern),
                    sets = completedSets.map(::toPriorLoggedSet),
                )
            }
            .toMutableList()
        val presentIds = exercises
            .filter { exercise -> exercise.sets.isNotEmpty() }
            .mapTo(HashSet()) { it.exerciseId }
        templateSlots.forEach { slot ->
            if (slot.exerciseId !in presentIds) {
                loadFallbackPriorExerciseForSlot(slot)?.let { fallback ->
                    exercises.add(fallback)
                    presentIds.add(slot.exerciseId)
                }
            }
        }
        return StrengthContinuityEngine.PriorSessionRecord(
            sessionId = latest.sessionId,
            sourceTemplateId = latest.sourceTemplateId,
            completedAtEpochMillis = latest.completedAtEpochMillis ?: latest.startedAtEpochMillis,
            isTimedCircuit = latest.isTimedCircuit,
            exercises = exercises,
        )
    }

    /**
     * Loads the latest completed set history for [slot] across any completed session when the
     * newest session for the template omitted [slot] due to a one-off exercise swap.
     *
     * @param slot Template exercise slot missing from the template's newest session.
     */
    private suspend fun loadFallbackPriorExerciseForSlot(
        slot: TemplateExerciseSlot,
    ): StrengthContinuityEngine.PriorSessionExercise? {
        val ghostSet = strengthDao.getLatestGhostSetForExercise(slot.exerciseId, EMPTY_NOTES) ?: return null
        val sessionSets = sortSessionSets(strengthDao.getSetsForSession(ghostSet.sessionId))
            .filter { it.exerciseId == slot.exerciseId && it.isCompleted }
        val resolvedSets = sessionSets.ifEmpty { listOf(ghostSet) }.map(::toPriorLoggedSet)
        return StrengthContinuityEngine.PriorSessionExercise(
            exerciseId = ghostSet.exerciseId,
            exerciseName = ghostSet.exerciseName,
            movementPattern = MovementPattern.fromStoredName(ghostSet.movementPattern),
            sets = resolvedSets,
        )
    }

    /**
     * Converts a completed [SessionSetEntity] into a [StrengthContinuityEngine.PriorLoggedSet].
     *
     * @param set Persisted completed set entity.
     */
    private fun toPriorLoggedSet(set: SessionSetEntity): StrengthContinuityEngine.PriorLoggedSet =
        StrengthContinuityEngine.PriorLoggedSet(
            setType = SetType.fromStoredName(set.setType),
            weightLbs = set.weightLbs,
            repsOrSeconds = set.repsOrSeconds,
            isTimedSet = set.isTimedSet,
            loggedRir = set.rir,
        )

    /**
     * Maps per-slot [PrescribedSetSpec] lists into uncompleted [SessionSetEntity] rows with
     * `rir = null` and prescribed `targetRir`.
     */
    private fun buildSetsFromPrescriptions(
        sessionId: String,
        slots: List<TemplateExerciseSlot>,
        prescribedBySlot: List<List<PrescribedSetSpec>>,
    ): List<SessionSetEntity> = buildList {
        slots.forEachIndexed { exerciseOrder, slot ->
            val specs = prescribedBySlot.getOrNull(exerciseOrder).orEmpty()
            specs.forEach { spec ->
                add(
                    SessionSetEntity(
                        sessionId = sessionId,
                        exerciseOrder = exerciseOrder,
                        exerciseId = slot.exerciseId,
                        exerciseName = slot.exerciseName,
                        movementPattern = slot.movementPattern.name,
                        setNumber = spec.setNumber,
                        setType = spec.setType.name,
                        weightLbs = spec.weightLbs,
                        repsOrSeconds = spec.repsOrSeconds,
                        isTimedSet = spec.isTimedSet,
                        rir = null,
                        isCompleted = false,
                        completedAtEpochMillis = null,
                        targetRir = spec.targetRir,
                    ),
                )
            }
        }
    }

    /**
     * Maps [TailoredExerciseDiff] entries from a [TailoredWorkoutPlan] into uncompleted [SessionSetEntity] rows,
     * aligning main circuit station set counts and work intervals with [circuitSpec] when present.
     *
     * @param sessionId Target active workout session identifier.
     * @param diffs Ordered [TailoredExerciseDiff] prescriptions.
     * @param circuitSpec Optional [TailoredCircuitSpec] governing rounds and work intervals.
     * @param templateWorkSeconds Baseline template work interval in seconds.
     */
    private fun buildSetsFromTailoredDiffs(
        sessionId: String,
        diffs: List<TailoredExerciseDiff>,
        circuitSpec: TailoredCircuitSpec? = null,
        templateWorkSeconds: Int = ZERO_SECONDS,
    ): List<SessionSetEntity> = buildList {
        diffs.forEach { diff ->
            val resolvedSpecs = resolveTailoredDiffSets(diff, circuitSpec, templateWorkSeconds)
            resolvedSpecs.forEach { spec ->
                add(
                    SessionSetEntity(
                        sessionId = sessionId,
                        exerciseOrder = diff.slotIndex,
                        exerciseId = diff.exerciseId,
                        exerciseName = diff.exerciseName,
                        movementPattern = diff.movementPattern.name,
                        setNumber = spec.setNumber,
                        setType = spec.setType.name,
                        weightLbs = spec.weightLbs,
                        repsOrSeconds = spec.repsOrSeconds,
                        isTimedSet = spec.isTimedSet,
                        rir = null,
                        isCompleted = false,
                        completedAtEpochMillis = null,
                        targetRir = spec.targetRir,
                    ),
                )
            }
        }
    }

    /**
     * Ensures main timed-circuit stations match [TailoredCircuitSpec.prescribedRounds] and
     * [TailoredCircuitSpec.prescribedWorkSeconds] while preserving finisher station durations.
     *
     * @param diff Candidate [TailoredExerciseDiff] slot.
     * @param circuitSpec Optional [TailoredCircuitSpec] for the circuit session.
     * @param templateWorkSeconds Baseline work interval configured on the master template.
     */
    private fun resolveTailoredDiffSets(
        diff: TailoredExerciseDiff,
        circuitSpec: TailoredCircuitSpec?,
        templateWorkSeconds: Int,
    ): List<PrescribedSetSpec> {
        val specs = diff.prescribedSets
        if (circuitSpec == null || specs.isEmpty()) return specs
        val firstSpec = specs.first()
        val isMainStation = firstSpec.isTimedSet &&
            (firstSpec.repsOrSeconds == circuitSpec.prescribedWorkSeconds ||
                firstSpec.repsOrSeconds == circuitSpec.previousWorkSeconds ||
                (templateWorkSeconds > ZERO_SECONDS && firstSpec.repsOrSeconds == templateWorkSeconds))
        if (!isMainStation) return specs
        val targetRounds = circuitSpec.prescribedRounds.coerceAtLeast(MIN_SET_COUNT)
        if (specs.size == targetRounds && firstSpec.repsOrSeconds == circuitSpec.prescribedWorkSeconds) {
            return specs
        }
        return (FIRST_SET_NUMBER..targetRounds).map { setNum ->
            val templateSpec = specs.getOrNull(setNum - FIRST_SET_NUMBER) ?: specs.last()
            templateSpec.copy(
                setNumber = setNum,
                repsOrSeconds = circuitSpec.prescribedWorkSeconds,
            )
        }
    }

    /**
     * Builds the 3 default working sets when an exercise is appended mid-workout, leaving
     * `rir = null` until rated and populating `targetRir`.
     *
     * @param sessionId Active workout session identifier.
     * @param exerciseOrder Assigned `maxOrder + 1` position.
     * @param exercise Appended [ExerciseDefinition].
     * @param ghostSet Optional prior completed non-warmup set for initial weight/reps.
     */
    private fun buildAddedExerciseSets(
        sessionId: String,
        exerciseOrder: Int,
        exercise: ExerciseDefinition,
        ghostSet: SessionSetEntity?,
    ): List<SessionSetEntity> {
        val isTimed = exercise.isTimedDefault
        val defaultCount = if (isTimed) DEFAULT_TIMED_HOLD_SECONDS else DEFAULT_ADDED_EXERCISE_REPS
        val matchingGhostCount = ghostSet?.takeIf { set -> set.isTimedSet == isTimed }?.repsOrSeconds
        val repsOrSeconds = (matchingGhostCount ?: defaultCount).coerceAtLeast(MIN_REPS_OR_SECONDS)
        val weightLbs = (ghostSet?.weightLbs ?: MIN_WEIGHT_LBS).coerceAtLeast(MIN_WEIGHT_LBS)
        val targetRir = if (isTimed) null else StrengthMetrics.DEFAULT_WORKING_RIR
        return (FIRST_SET_NUMBER..DEFAULT_ADDED_EXERCISE_SETS).map { setNumber ->
            SessionSetEntity(
                sessionId = sessionId,
                exerciseOrder = exerciseOrder,
                exerciseId = exercise.exerciseId,
                exerciseName = exercise.name,
                movementPattern = exercise.movementPattern.name,
                setNumber = setNumber,
                setType = SetType.WORKING.name,
                weightLbs = weightLbs,
                repsOrSeconds = repsOrSeconds,
                isTimedSet = isTimed,
                rir = null,
                isCompleted = false,
                completedAtEpochMillis = null,
                targetRir = targetRir,
            )
        }
    }

    /**
     * Propagates a newly completed set's non-zero `weightLbs` to subsequent uncompleted sets in the
     * same exercise block whenever a downstream set starts at `0.0 lb` or shares the same `setType`,
     * preserving intentional `WARMUP -> TOP -> WORKING` back-off steps and already-completed rows.
     *
     * @param completedSetId Primary key of the set that just transitioned to completed.
     */
    private suspend fun propagateWeightToSubsequentSets(completedSetId: Long) {
        val completedSet = strengthDao.getSetById(completedSetId) ?: return
        if (!completedSet.isCompleted || completedSet.weightLbs <= MIN_WEIGHT_LBS) return
        val groupSets = sortSessionSets(strengthDao.getSetsForSession(completedSet.sessionId))
            .filter { set -> set.exerciseOrder == completedSet.exerciseOrder }
        val updatedDownstream = groupSets.mapNotNull { candidate ->
            val shouldPrefill = candidate.setNumber > completedSet.setNumber &&
                !candidate.isCompleted &&
                candidate.weightLbs != completedSet.weightLbs &&
                (candidate.weightLbs <= MIN_WEIGHT_LBS || candidate.setType == completedSet.setType)
            if (shouldPrefill) {
                candidate.copy(weightLbs = completedSet.weightLbs)
            } else {
                null
            }
        }
        if (updatedDownstream.isNotEmpty()) {
            strengthDao.insertSets(updatedDownstream)
        }
    }

    /**
     * Resolves the external load in pounds for a newly appended set in [sortedGroupSets], falling
     * back to the latest completed or non-zero set when [lastSet] still sits at `0.0 lb`.
     *
     * @param sortedGroupSets Ordered sets belonging to the target exercise block.
     * @param lastSet Final set currently present in [sortedGroupSets].
     */
    private fun resolveAddedSetWeightLbs(
        sortedGroupSets: List<SessionSetEntity>,
        lastSet: SessionSetEntity,
    ): Double {
        if (lastSet.weightLbs > MIN_WEIGHT_LBS) return lastSet.weightLbs
        val latestCompletedNonZero = sortedGroupSets
            .lastOrNull { set -> set.isCompleted && set.weightLbs > MIN_WEIGHT_LBS }
            ?.weightLbs
        return latestCompletedNonZero
            ?: sortedGroupSets.lastOrNull { set -> set.weightLbs > MIN_WEIGHT_LBS }?.weightLbs
            ?: MIN_WEIGHT_LBS
    }

    /**
     * Resolves starting load for uncompleted sets of [newExercise] after a mid-workout swap,
     * preferring prior completed [ghostSet] weight, then seeded template slot defaults, then `0.0`.
     *
     * @param newExercise Selected replacement [ExerciseDefinition].
     * @param ghostSet Optional prior completed non-warmup set for [newExercise].
     */
    private fun resolveSwapFallbackWeightLbs(
        newExercise: ExerciseDefinition,
        ghostSet: SessionSetEntity?,
    ): Double {
        val ghostWeight = ghostSet?.weightLbs?.coerceAtLeast(MIN_WEIGHT_LBS)
        if (ghostWeight != null) return ghostWeight
        val seedSlotWeight = StrengthSeedCatalog.defaultTemplates()
            .asSequence()
            .flatMap { template -> template.slots.asSequence() }
            .firstOrNull { slot -> slot.exerciseId == newExercise.exerciseId }
            ?.defaultWeightLbs
            ?.coerceAtLeast(MIN_WEIGHT_LBS)
        return seedSlotWeight ?: MIN_WEIGHT_LBS
    }

    /**
     * Resolves target seconds or repetitions when a swap changes `isTimedSet`.
     *
     * @param targetTimed `true` when the replacement exercise tracks seconds instead of reps.
     * @param session Parent [WorkoutSessionEntity] providing circuit work interval fallback.
     * @param ghostSet Optional prior completed non-warmup set for the replacement exercise.
     */
    private fun resolveSwappedCount(
        targetTimed: Boolean,
        session: WorkoutSessionEntity,
        ghostSet: SessionSetEntity?,
    ): Int = if (targetTimed) {
        session.workSeconds.takeIf { seconds -> seconds > ZERO_SECONDS }
            ?: ghostSet?.takeIf { set -> set.isTimedSet }?.repsOrSeconds
            ?: DEFAULT_TIMED_HOLD_SECONDS
    } else {
        ghostSet?.takeIf { set -> !set.isTimedSet }?.repsOrSeconds ?: DEFAULT_SWAPPED_REPS
    }

    /**
     * Applies [newExercise] metadata to [set], prefilling uncompleted sets from [fallbackWeightLbs]
     * and converting `isTimedSet`, `repsOrSeconds`, and `targetRir` when timed mode changes.
     *
     * @param set Existing [SessionSetEntity] row in the swapped group.
     * @param session Parent [WorkoutSessionEntity] supplying circuit work interval fallback.
     * @param newExercise Selected replacement [ExerciseDefinition].
     * @param fallbackWeightLbs Resolved starting weight in pounds for uncompleted swapped sets.
     * @param ghostSet Optional prior completed non-warmup set for [newExercise].
     */
    private fun applyExerciseSwapToSet(
        set: SessionSetEntity,
        session: WorkoutSessionEntity,
        newExercise: ExerciseDefinition,
        fallbackWeightLbs: Double,
        ghostSet: SessionSetEntity?,
    ): SessionSetEntity {
        if (set.isCompleted) {
            return set.copy(
                exerciseId = newExercise.exerciseId,
                exerciseName = newExercise.name,
                movementPattern = newExercise.movementPattern.name,
            )
        }
        val targetTimed = newExercise.isTimedDefault
        if (set.isTimedSet == targetTimed) {
            return set.copy(
                exerciseId = newExercise.exerciseId,
                exerciseName = newExercise.name,
                movementPattern = newExercise.movementPattern.name,
                weightLbs = fallbackWeightLbs,
            )
        }
        val nextRepsOrSeconds = resolveSwappedCount(targetTimed, session, ghostSet)
        val isWarmup = SetType.fromStoredName(set.setType) == SetType.WARMUP
        val nextRir = if (targetTimed || isWarmup) null else set.rir
        val nextTargetRir = if (targetTimed || isWarmup) null else (set.targetRir ?: StrengthMetrics.DEFAULT_WORKING_RIR)
        return set.copy(
            exerciseId = newExercise.exerciseId,
            exerciseName = newExercise.name,
            movementPattern = newExercise.movementPattern.name,
            weightLbs = fallbackWeightLbs,
            repsOrSeconds = nextRepsOrSeconds,
            isTimedSet = targetTimed,
            rir = nextRir,
            targetRir = nextTargetRir,
        )
    }

    /**
     * Re-numbers [groupSets] sequentially (`1..K`) after a set deletion within an exercise group.
     *
     * @param groupSets Ordered remaining sets belonging to the edited exercise group.
     */
    private suspend fun renumberGroupSets(groupSets: List<SessionSetEntity>) {
        val renumbered = sortSessionSets(groupSets).mapIndexed { index, set ->
            set.copy(setNumber = index + FIRST_SET_NUMBER)
        }
        strengthDao.insertSets(renumbered)
    }

    /**
     * Compacts `exerciseOrder` values to contiguous `0..M-1` when an exercise's final set is removed.
     *
     * @param remainingSessionSets All remaining sets across the session.
     */
    private suspend fun compactExerciseOrders(remainingSessionSets: List<SessionSetEntity>) {
        if (remainingSessionSets.isEmpty()) return
        val grouped = sortSessionSets(remainingSessionSets).groupBy(SessionSetEntity::exerciseOrder)
        val compacted = buildList {
            grouped.values.forEachIndexed { contiguousOrder, sets ->
                sets.forEach { set ->
                    if (set.exerciseOrder != contiguousOrder) {
                        add(set.copy(exerciseOrder = contiguousOrder))
                    }
                }
            }
        }
        if (compacted.isNotEmpty()) {
            strengthDao.insertSets(compacted)
        }
    }

    /**
     * Flags `hasStructuralChanges = true` on [session] if not already set.
     *
     * @param session Active [WorkoutSessionEntity] modified structurally.
     */
    private suspend fun markStructuralChange(session: WorkoutSessionEntity) {
        if (!session.hasStructuralChanges) {
            strengthDao.markSessionStructuralChange(session.sessionId)
        }
    }

    /**
     * Rebuilds [TemplateExerciseSlot] entries from [sessionSets] and upserts the source
     * [WorkoutTemplateEntity].
     *
     * @param session Finishing [WorkoutSessionEntity].
     * @param sessionSets Ordered [SessionSetEntity] rows in the session.
     */
    private suspend fun syncMasterTemplateFromSets(
        session: WorkoutSessionEntity,
        sessionSets: List<SessionSetEntity>,
    ) {
        val rawRebuiltSlots = rebuildTemplateSlots(sessionSets)
        if (rawRebuiltSlots.isEmpty()) return
        val existingTemplate = strengthDao.getTemplateById(session.sourceTemplateId)
        val finalSlots = if (session.isSessionOnlyTailoring && existingTemplate != null) {
            val existingById = StrengthSeedCatalog.decodeSlotsJson(existingTemplate.slotsJson)
                .associateBy(TemplateExerciseSlot::exerciseId)
            rawRebuiltSlots.map { rebuilt ->
                val priorSlot = existingById[rebuilt.exerciseId]
                if (priorSlot != null) {
                    rebuilt.copy(
                        targetSets = priorSlot.targetSets,
                        defaultWeightLbs = priorSlot.defaultWeightLbs,
                    )
                } else {
                    rebuilt
                }
            }
        } else {
            rawRebuiltSlots
        }
        val encodedSlots = StrengthSeedCatalog.encodeSlotsJson(finalSlots)
        val updatedEntity = existingTemplate?.copy(slotsJson = encodedSlots)
            ?: WorkoutTemplateEntity(
                templateId = session.sourceTemplateId,
                sortOrder = strengthDao.countTemplates(),
                title = session.title,
                focusBadge = DEFAULT_TEMPLATE_FOCUS_BADGE,
                isTimedCircuit = session.isTimedCircuit,
                workSeconds = session.workSeconds,
                transitionSeconds = session.transitionSeconds,
                restSeconds = session.restSeconds,
                roundsCount = DEFAULT_TEMPLATE_ROUNDS,
                slotsJson = encodedSlots,
            )
        strengthDao.upsertTemplate(updatedEntity)
    }

    /**
     * Converts ordered [sessionSets] groups back into [TemplateExerciseSlot] definitions.
     *
     * @param sessionSets Session sets grouped by `exerciseOrder`.
     */
    private fun rebuildTemplateSlots(sessionSets: List<SessionSetEntity>): List<TemplateExerciseSlot> =
        sortSessionSets(sessionSets)
            .groupBy(SessionSetEntity::exerciseOrder)
            .values
            .map { groupSets ->
                val firstSet = groupSets.first()
                val referenceSet = groupSets.firstOrNull { set ->
                    SetType.fromStoredName(set.setType) != SetType.WARMUP
                } ?: firstSet
                TemplateExerciseSlot(
                    exerciseId = firstSet.exerciseId,
                    exerciseName = firstSet.exerciseName,
                    movementPattern = MovementPattern.fromStoredName(firstSet.movementPattern),
                    targetSets = groupSets.size.coerceAtLeast(MIN_SET_COUNT),
                    targetRepsOrSeconds = referenceSet.repsOrSeconds.coerceAtLeast(MIN_REPS_OR_SECONDS),
                    defaultWeightLbs = referenceSet.weightLbs.coerceAtLeast(MIN_WEIGHT_LBS),
                    isTimed = referenceSet.isTimedSet,
                    includeWarmupSet = SetType.fromStoredName(firstSet.setType) == SetType.WARMUP,
                    includeTopSet = groupSets.any { set -> SetType.fromStoredName(set.setType) == SetType.TOP },
                )
            }

    /**
     * Writes the finished strength session to Health Connect, returning `null` on any exception so
     * local Room persistence is never blocked.
     *
     * @param session Finishing [WorkoutSessionEntity].
     * @param completedAtMillis Session completion UTC epoch milliseconds.
     * @param completedSetCount Number of checked-off sets.
     * @param totalVolumeLbs Completed external volume in pounds.
     */
    private suspend fun writeHealthConnectSessionSafely(
        session: WorkoutSessionEntity,
        completedAtMillis: Long,
        completedSetCount: Int,
        totalVolumeLbs: Double,
    ): String? = try {
        healthConnectGateway.writeCompletedStrengthSession(
            clientRecordId = session.sessionId,
            title = session.title,
            startTimeEpochMillis = session.startedAtEpochMillis,
            endTimeEpochMillis = completedAtMillis,
            notes = buildHealthConnectSummaryNotes(completedSetCount, totalVolumeLbs, session.notes),
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    /**
     * Best-effort Health Connect cleanup for a reopened workout that is subsequently discarded.
     *
     * @param sessionId Workout session identifier matching `Metadata.clientRecordId`.
     */
    private suspend fun deleteHealthConnectSessionSafely(sessionId: String) {
        try {
            healthConnectGateway.deleteStrengthSession(sessionId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Local discard already succeeded; ignore Health Connect permission/IPC errors.
        }
    }

    /**
     * Formats concise workout summary text attached to the Health Connect `ExerciseSessionRecord`.
     *
     * @param completedSetCount Count of checked-off sets.
     * @param totalVolumeLbs Total completed external load volume in pounds.
     * @param athleteNotes Optional athlete session notes.
     */
    private fun buildHealthConnectSummaryNotes(
        completedSetCount: Int,
        totalVolumeLbs: Double,
        athleteNotes: String,
    ): String {
        val volumePart = if (totalVolumeLbs > MIN_WEIGHT_LBS) {
            " • ${StrengthMetrics.formatWeightLabel(totalVolumeLbs)} lb volume"
        } else {
            ""
        }
        val baseSummary = "$completedSetCount sets completed$volumePart"
        val trimmedNotes = athleteNotes.trim()
        return if (trimmedNotes.isEmpty()) baseSummary else "$baseSummary — $trimmedNotes"
    }

    /**
     * Assembles the live [ActiveWorkoutSession] from [activeEntity] and [allSets].
     *
     * @param activeEntity Current `"ACTIVE"` [WorkoutSessionEntity].
     * @param allSets All persisted [SessionSetEntity] rows.
     */
    private suspend fun buildActiveWorkoutSession(
        activeEntity: WorkoutSessionEntity,
        allSets: List<SessionSetEntity>,
    ): ActiveWorkoutSession {
        val sessionSets = allSets
            .filter { set -> set.sessionId == activeEntity.sessionId }
            .ifEmpty { strengthDao.getSetsForSession(activeEntity.sessionId) }
        val groups = buildSessionGroupsWithDaoGhosts(activeEntity.sessionId, sessionSets)
        val roundsCount = if (activeEntity.isTimedCircuit && groups.isNotEmpty()) {
            groups.maxOf { group -> group.sets.size }.coerceAtLeast(MIN_SET_COUNT)
        } else {
            strengthDao.getTemplateById(activeEntity.sourceTemplateId)?.roundsCount
                ?: if (activeEntity.isTimedCircuit) DEFAULT_CIRCUIT_ROUNDS else DEFAULT_TEMPLATE_ROUNDS
        }
        return ActiveWorkoutSession(
            sessionId = activeEntity.sessionId,
            sourceTemplateId = activeEntity.sourceTemplateId,
            title = activeEntity.title,
            isTimedCircuit = activeEntity.isTimedCircuit,
            workSeconds = activeEntity.workSeconds,
            transitionSeconds = activeEntity.transitionSeconds,
            restSeconds = activeEntity.restSeconds,
            startedAtEpochMillis = activeEntity.startedAtEpochMillis,
            hasStructuralChanges = activeEntity.hasStructuralChanges,
            notes = activeEntity.notes,
            exerciseGroups = groups,
            roundsCount = roundsCount,
            isSessionOnlyTailoring = activeEntity.isSessionOnlyTailoring,
            sessionFocusCue = if (activeEntity.isSessionOnlyTailoring) "Today only · routine unchanged" else null,
            sessionFocusBadge = if (activeEntity.isSessionOnlyTailoring) "Tailored" else null,
        )
    }

    /**
     * Groups [sessionSets] into [ActiveExerciseGroup] cards, resolving ghost performance via
     * [StrengthDao.getLatestGhostSetForExercise].
     *
     * @param sessionId Current session ID excluded from prior ghost lookup.
     * @param sessionSets Sets belonging to [sessionId].
     */
    private suspend fun buildSessionGroupsWithDaoGhosts(
        sessionId: String,
        sessionSets: List<SessionSetEntity>,
    ): List<ActiveExerciseGroup> =
        sortSessionSets(sessionSets)
            .groupBy(SessionSetEntity::exerciseOrder)
            .map { (exerciseOrder, groupSets) ->
                val header = groupSets.first()
                val ghostEntity = strengthDao.getLatestGhostSetForExercise(header.exerciseId, sessionId)
                toActiveExerciseGroup(exerciseOrder, groupSets, ghostEntity?.let(::formatGhostEntity))
            }

    /**
     * Maps all finished [completedSessions] into [CompletedStrengthWorkoutSummary] models in a
     * single chronological pass (`O(sessions log sessions + sets)`) for prior-best ghost labels.
     *
     * @param completedSessions Completed [WorkoutSessionEntity] rows ordered newest first.
     * @param allSets All persisted [SessionSetEntity] rows across sessions.
     */
    private fun buildCompletedSummaries(
        completedSessions: List<WorkoutSessionEntity>,
        allSets: List<SessionSetEntity>,
    ): List<CompletedStrengthWorkoutSummary> {
        if (completedSessions.isEmpty()) return emptyList()
        val setsBySession = allSets.groupBy(SessionSetEntity::sessionId)
        val chronologicalSessions = completedSessions.sortedWith(
            compareBy<WorkoutSessionEntity> { session ->
                session.completedAtEpochMillis ?: session.startedAtEpochMillis
            }.thenBy { session ->
                setsBySession[session.sessionId]?.minOfOrNull(SessionSetEntity::setId) ?: Long.MAX_VALUE
            },
        )
        val latestGhostByExerciseId = HashMap<String, Pair<Long, SessionSetEntity>>()
        val summariesBySessionId = HashMap<String, CompletedStrengthWorkoutSummary>(completedSessions.size)
        chronologicalSessions.forEach { session ->
            val sessionSets = setsBySession[session.sessionId].orEmpty()
            val sessionEnd = session.completedAtEpochMillis ?: session.startedAtEpochMillis
            val completedAtMillis = maxOf(sessionEnd, session.startedAtEpochMillis)
            val groups = sortSessionSets(sessionSets)
                .groupBy(SessionSetEntity::exerciseOrder)
                .map { (order, groupSets) ->
                    val ghostLabel = latestGhostByExerciseId[groupSets.first().exerciseId]
                        ?.second
                        ?.let(::formatGhostEntity)
                    toActiveExerciseGroup(order, groupSets, ghostLabel)
                }
            summariesBySessionId[session.sessionId] = assembleCompletedSummary(session, completedAtMillis, groups)
            recordSessionGhosts(sessionSets, sessionEnd, latestGhostByExerciseId)
        }
        return completedSessions.map { session -> summariesBySessionId.getValue(session.sessionId) }
    }

    /**
     * Updates [latestGhostByExerciseId] with completed non-warmup sets from a finished session.
     *
     * @param sessionSets Set rows belonging to a completed workout session.
     * @param sessionEnd Completion timestamp of the parent session.
     * @param latestGhostByExerciseId Running map of `(effectiveTimestamp, bestSet)` per `exerciseId`.
     */
    private fun recordSessionGhosts(
        sessionSets: List<SessionSetEntity>,
        sessionEnd: Long,
        latestGhostByExerciseId: MutableMap<String, Pair<Long, SessionSetEntity>>,
    ) {
        sessionSets.forEach { set ->
            if (!set.isCompleted || SetType.fromStoredName(set.setType) == SetType.WARMUP) return@forEach
            val effectiveTime = set.completedAtEpochMillis ?: sessionEnd
            val existing = latestGhostByExerciseId[set.exerciseId]
            val shouldReplace = existing == null ||
                effectiveTime > existing.first ||
                (effectiveTime == existing.first && set.weightLbs > existing.second.weightLbs)
            if (shouldReplace) {
                latestGhostByExerciseId[set.exerciseId] = effectiveTime to set
            }
        }
    }

    /**
     * Builds a [CompletedStrengthWorkoutSummary] with embedded [StrengthMetrics.buildCompletedStrengthCoachContext].
     *
     * @param session Completed [WorkoutSessionEntity].
     * @param completedAtMillis Clamped session completion epoch milliseconds.
     * @param groups Ordered [ActiveExerciseGroup] cards in the session.
     */
    private fun assembleCompletedSummary(
        session: WorkoutSessionEntity,
        completedAtMillis: Long,
        groups: List<ActiveExerciseGroup>,
    ): CompletedStrengthWorkoutSummary {
        val durationSeconds = ((completedAtMillis - session.startedAtEpochMillis) / MILLIS_PER_SECOND)
            .coerceAtLeast(ZERO_DURATION_SECONDS)
        val completedSetCount = groups.sumOf { group -> group.sets.count(LoggedStrengthSet::isCompleted) }
        val totalVolumeLbs = StrengthMetrics.computeCompletedVolumeLbs(groups)
        return CompletedStrengthWorkoutSummary(
            sessionId = session.sessionId,
            sourceTemplateId = session.sourceTemplateId,
            title = session.title,
            isTimedCircuit = session.isTimedCircuit,
            startedAtEpochMillis = session.startedAtEpochMillis,
            completedAtEpochMillis = completedAtMillis,
            durationSeconds = durationSeconds,
            completedSetCount = completedSetCount,
            totalVolumeLbs = totalVolumeLbs,
            notes = session.notes,
            coachContext = StrengthMetrics.buildCompletedStrengthCoachContext(
                sessionId = session.sessionId,
                title = session.title,
                isTimedCircuit = session.isTimedCircuit,
                durationSeconds = durationSeconds,
                groups = groups,
                notes = session.notes,
            ).copy(sourceTemplateId = session.sourceTemplateId),
        )
    }

    /**
     * Converts ordered [groupSets] into an [ActiveExerciseGroup] with live Epley 1RM and RIR hints.
     *
     * @param exerciseOrder 0-based group position in the session.
     * @param groupSets Ordered [SessionSetEntity] rows belonging to this group.
     * @param ghostPerformance Optional formatted `"Last: ..."` string.
     */
    private fun toActiveExerciseGroup(
        exerciseOrder: Int,
        groupSets: List<SessionSetEntity>,
        ghostPerformance: String?,
    ): ActiveExerciseGroup {
        val header = groupSets.first()
        val loggedSets = groupSets.map(::toLoggedStrengthSet)
        return ActiveExerciseGroup(
            exerciseOrder = exerciseOrder,
            exerciseId = header.exerciseId,
            exerciseName = header.exerciseName,
            movementPattern = MovementPattern.fromStoredName(header.movementPattern),
            ghostLastPerformance = ghostPerformance,
            sets = loggedSets,
            showEarlyRirZeroHint = StrengthMetrics.shouldShowEarlyRirZeroHint(loggedSets),
        )
    }

    /**
     * Maps a [SessionSetEntity] to a domain [LoggedStrengthSet] with live Epley 1RM calculation.
     *
     * @param entity Persisted set row.
     */
    private fun toLoggedStrengthSet(entity: SessionSetEntity): LoggedStrengthSet {
        val resolvedSetType = SetType.fromStoredName(entity.setType)
        val isAssisted = StrengthContinuityEngine.isAssistedMovement(entity.exerciseId, entity.exerciseName)
        return LoggedStrengthSet(
            setId = entity.setId,
            setNumber = entity.setNumber,
            setType = resolvedSetType,
            weightLbs = entity.weightLbs,
            repsOrSeconds = entity.repsOrSeconds,
            isTimedSet = entity.isTimedSet,
            rir = entity.rir,
            isCompleted = entity.isCompleted,
            estimatedOneRepMaxLbs = StrengthMetrics.computeEpleyOneRepMaxLbs(
                weightLbs = entity.weightLbs,
                repsOrSeconds = entity.repsOrSeconds,
                isTimedSet = entity.isTimedSet,
                setType = resolvedSetType,
                isAssistedMovement = isAssisted,
            ),
            targetRir = entity.targetRir,
        )
    }

    /**
     * Formats a [SessionSetEntity] into a ghost performance reference label.
     *
     * @param ghostSet Prior completed non-warmup set entity.
     */
    private fun formatGhostEntity(ghostSet: SessionSetEntity): String =
        StrengthMetrics.formatGhostPerformance(
            weightLbs = ghostSet.weightLbs,
            repsOrSeconds = ghostSet.repsOrSeconds,
            isTimedSet = ghostSet.isTimedSet,
            rir = ghostSet.rir,
        )

    /**
     * Sorts [sets] deterministically by `exerciseOrder`, `setNumber`, and `setId`.
     *
     * @param sets Unsorted or DAO-fetched [SessionSetEntity] list.
     */
    private fun sortSessionSets(sets: List<SessionSetEntity>): List<SessionSetEntity> =
        sets.sortedWith(
            compareBy(
                SessionSetEntity::exerciseOrder,
                SessionSetEntity::setNumber,
                SessionSetEntity::setId,
            ),
        )

    /**
     * Maps a Room [ExerciseEntity] to a domain [ExerciseDefinition].
     *
     * @param entity Persisted exercise entity.
     */
    private fun toExerciseDefinition(entity: ExerciseEntity): ExerciseDefinition = ExerciseDefinition(
        exerciseId = entity.exerciseId,
        name = entity.name,
        movementPattern = MovementPattern.fromStoredName(entity.movementPattern),
        isTimedDefault = entity.isTimedDefault,
    )

    /**
     * Maps a domain [ExerciseDefinition] to a Room [ExerciseEntity].
     *
     * @param definition Domain exercise definition.
     */
    private fun toExerciseEntity(definition: ExerciseDefinition): ExerciseEntity = ExerciseEntity(
        exerciseId = definition.exerciseId,
        name = definition.name,
        movementPattern = definition.movementPattern.name,
        isTimedDefault = definition.isTimedDefault,
    )

    /**
     * Maps a Room [WorkoutTemplateEntity] to a domain [WorkoutTemplate].
     *
     * @param entity Persisted workout template entity.
     */
    private fun toWorkoutTemplate(entity: WorkoutTemplateEntity): WorkoutTemplate = WorkoutTemplate(
        templateId = entity.templateId,
        title = entity.title,
        focusBadge = entity.focusBadge,
        isTimedCircuit = entity.isTimedCircuit,
        workSeconds = entity.workSeconds,
        transitionSeconds = entity.transitionSeconds,
        restSeconds = entity.restSeconds,
        roundsCount = entity.roundsCount,
        slots = StrengthSeedCatalog.decodeSlotsJson(entity.slotsJson),
        isArchived = entity.isArchived,
    )

    /**
     * Maps a domain [WorkoutTemplate] and its [sortOrder] index to a Room [WorkoutTemplateEntity].
     *
     * @param sortOrder 0-based template sort position.
     * @param template Domain workout template.
     */
    private fun toTemplateEntity(
        sortOrder: Int,
        template: WorkoutTemplate,
    ): WorkoutTemplateEntity = WorkoutTemplateEntity(
        templateId = template.templateId,
        sortOrder = sortOrder,
        title = template.title,
        focusBadge = template.focusBadge,
        isTimedCircuit = template.isTimedCircuit,
        workSeconds = template.workSeconds,
        transitionSeconds = template.transitionSeconds,
        restSeconds = template.restSeconds,
        roundsCount = template.roundsCount,
        slotsJson = StrengthSeedCatalog.encodeSlotsJson(template.slots),
        isArchived = template.isArchived,
    )

    /**
     * Lifecycle status strings, clamping bounds, and default set generation constants.
     */
    companion object {
        /** Session status value for an in-progress workout. */
        const val STATUS_ACTIVE: String = "ACTIVE"

        /** Session status value for a finished workout. */
        const val STATUS_COMPLETED: String = "COMPLETED"

        private const val EMPTY_COUNT: Int = 0
        private const val EMPTY_NOTES: String = ""
        private const val AUTO_GENERATE_SET_ID: Long = 0L
        private const val MIN_WEIGHT_LBS: Double = 0.0
        private const val WEIGHT_PRECISION_FACTOR: Double = 100.0
        private const val EXACT_WEIGHT_PRECISION_FACTOR: Double = 10.0
        private const val MIN_SET_COUNT: Int = 1
        private const val MIN_REPS_OR_SECONDS: Int = 1
        private const val FIRST_SET_NUMBER: Int = 1
        private const val SET_NUMBER_STEP: Int = 1
        private const val NO_EXERCISES_ORDER: Int = -1
        private const val ORDER_STEP: Int = 1
        private const val ZERO_DELTA: Int = 0
        private const val ZERO_SECONDS: Int = 0
        private const val ZERO_DURATION_SECONDS: Long = 0L
        private const val MILLIS_PER_SECOND: Long = 1_000L
        private const val DEFAULT_ADDED_EXERCISE_SETS: Int = 3
        private const val DEFAULT_ADDED_EXERCISE_REPS: Int = 8
        private const val DEFAULT_SWAPPED_REPS: Int = 10
        private const val DEFAULT_TIMED_HOLD_SECONDS: Int = 45
        private const val DEFAULT_TEMPLATE_ROUNDS: Int = 1
        private const val DEFAULT_CIRCUIT_ROUNDS: Int = 3
        private const val DEFAULT_TEMPLATE_FOCUS_BADGE: String = "Custom Strength"
    }
}
