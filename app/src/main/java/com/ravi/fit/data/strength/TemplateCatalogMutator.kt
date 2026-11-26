package com.ravi.fit.data.strength

import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.StrengthDao
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.TemplateStudioDraft

/**
 * Internal persistence helper executing Phase 6 (`V0-06`) Program & Template Studio CRUD,
 * reordering, archiving, and custom exercise creation against [StrengthDao].
 */
internal object TemplateCatalogMutator {
    private const val DEFAULT_FOCUS_BADGE: String = "Custom Hybrid Routine"
    private const val FALLBACK_SLUG_PREFIX: String = "custom"
    private const val COPY_TITLE_SUFFIX: String = " (Copy)"
    private const val ZERO_DELTA: Int = 0
    private const val MIN_SORT_STEP: Int = 1
    private const val SLUG_MAX_LENGTH: Int = 36

    /**
     * Persists [draft] as either an updated [WorkoutTemplateEntity] or a newly created template,
     * returning the saved `templateId` (or `null` if [draft] is incomplete).
     *
     * @param dao Backing [StrengthDao].
     * @param draft Validated [TemplateStudioDraft] to save.
     */
    suspend fun saveDraft(
        dao: StrengthDao,
        draft: TemplateStudioDraft,
    ): String? {
        val cleanTitle = draft.title.trim()
        if (cleanTitle.isEmpty() || draft.slots.isEmpty()) return null
        val cleanBadge = draft.focusBadge.trim().ifEmpty { DEFAULT_FOCUS_BADGE }
        val encodedSlots = StrengthSeedCatalog.encodeSlotsJson(draft.slots)
        val existing = draft.editingTemplateId?.let { id -> dao.getTemplateById(id) }
        val targetId = existing?.templateId ?: generateUniqueTemplateId(dao, cleanTitle)
        val sortOrder = existing?.sortOrder ?: nextActiveSortOrder(dao)
        val entity = WorkoutTemplateEntity(
            templateId = targetId,
            sortOrder = sortOrder,
            title = cleanTitle,
            focusBadge = cleanBadge,
            isTimedCircuit = draft.isTimedCircuit,
            workSeconds = draft.workSeconds,
            transitionSeconds = draft.transitionSeconds,
            restSeconds = draft.restSeconds,
            roundsCount = draft.roundsCount,
            slotsJson = encodedSlots,
            isArchived = existing?.isArchived ?: false,
        )
        dao.upsertTemplate(entity)
        return targetId
    }

    /**
     * Duplicates [templateId] into a new active routine appended to the Strength Hub, returning
     * the new `templateId` (or `null` when [templateId] does not exist).
     *
     * @param dao Backing [StrengthDao].
     * @param templateId Source template identifier to clone.
     */
    suspend fun duplicate(
        dao: StrengthDao,
        templateId: String,
    ): String? {
        val source = dao.getTemplateById(templateId) ?: return null
        val copyTitle = "${source.title}$COPY_TITLE_SUFFIX"
        val copyId = generateUniqueTemplateId(dao, copyTitle)
        val copyEntity = source.copy(
            templateId = copyId,
            sortOrder = nextActiveSortOrder(dao),
            title = copyTitle,
            isArchived = false,
        )
        dao.upsertTemplate(copyEntity)
        return copyId
    }

    /**
     * Reorders [templateId] among active (non-archived) templates by [deltaOrder] (`-1` up, `+1` down)
     * and normalizes `sortOrder` values to `0..N-1`.
     *
     * @param dao Backing [StrengthDao].
     * @param templateId Target active template identifier.
     * @param deltaOrder Relative index offset (`-1` or `+1`).
     */
    suspend fun moveOrder(
        dao: StrengthDao,
        templateId: String,
        deltaOrder: Int,
    ) {
        if (deltaOrder == ZERO_DELTA) return
        val active = dao.getActiveTemplates().toMutableList()
        val fromIndex = active.indexOfFirst { entity -> entity.templateId == templateId }
        val targetIndex = fromIndex + deltaOrder
        if (fromIndex !in active.indices || targetIndex !in active.indices) return
        val moved = active[fromIndex]
        active[fromIndex] = active[targetIndex]
        active[targetIndex] = moved
        val normalized = active.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        dao.upsertTemplates(normalized)
    }

    /**
     * Archives or restores [templateId] without deleting historical sessions cloned from it.
     *
     * @param dao Backing [StrengthDao].
     * @param templateId Target template identifier.
     * @param archived `true` to archive; `false` to restore to active templates.
     */
    suspend fun setArchived(
        dao: StrengthDao,
        templateId: String,
        archived: Boolean,
    ) {
        val existing = dao.getTemplateById(templateId) ?: return
        if (existing.isArchived == archived) return
        val updatedOrder = if (archived) existing.sortOrder else nextActiveSortOrder(dao)
        dao.upsertTemplate(existing.copy(isArchived = archived, sortOrder = updatedOrder))
    }

    /**
     * Creates and persists a custom [ExerciseDefinition] inside the Movement-Pattern Exercise Library.
     *
     * @param dao Backing [StrengthDao].
     * @param name User-entered exercise display name.
     * @param movementPattern Biomechanical [MovementPattern] category.
     * @param isTimedDefault Whether sets default to seconds rather than repetitions.
     */
    suspend fun createExercise(
        dao: StrengthDao,
        name: String,
        movementPattern: MovementPattern,
        isTimedDefault: Boolean,
    ): ExerciseDefinition? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val exerciseId = generateUniqueExerciseId(dao, cleanName)
        val entity = ExerciseEntity(
            exerciseId = exerciseId,
            name = cleanName,
            movementPattern = movementPattern.name,
            isTimedDefault = isTimedDefault,
        )
        dao.upsertExercises(listOf(entity))
        return ExerciseDefinition(
            exerciseId = exerciseId,
            name = cleanName,
            movementPattern = movementPattern,
            isTimedDefault = isTimedDefault,
        )
    }

    /**
     * Computes `maxSortOrder + 1` across active templates so new/restored templates append cleanly.
     *
     * @param dao Backing [StrengthDao].
     */
    private suspend fun nextActiveSortOrder(dao: StrengthDao): Int {
        val maxOrder = dao.getActiveTemplates().maxOfOrNull(WorkoutTemplateEntity::sortOrder) ?: -MIN_SORT_STEP
        return maxOrder + MIN_SORT_STEP
    }

    /**
     * Generates a collision-free `templateId` slug derived from [title].
     *
     * @param dao Backing [StrengthDao] checked for collisions.
     * @param title Human-readable template title.
     */
    private suspend fun generateUniqueTemplateId(
        dao: StrengthDao,
        title: String,
    ): String {
        val baseSlug = slugify(title)
        if (dao.getTemplateById(baseSlug) == null) return baseSlug
        var suffix = 2
        while (dao.getTemplateById("${baseSlug}_$suffix") != null) {
            suffix += 1
        }
        return "${baseSlug}_$suffix"
    }

    /**
     * Generates a collision-free `exerciseId` slug derived from [name].
     *
     * @param dao Backing [StrengthDao] checked for collisions.
     * @param name Human-readable exercise name.
     */
    private suspend fun generateUniqueExerciseId(
        dao: StrengthDao,
        name: String,
    ): String {
        val baseSlug = slugify(name)
        if (dao.countExerciseById(baseSlug) == 0) return baseSlug
        var suffix = 2
        while (dao.countExerciseById("${baseSlug}_$suffix") > 0) {
            suffix += 1
        }
        return "${baseSlug}_$suffix"
    }

    /**
     * Normalizes [rawText] into a lowercase snake_case identifier.
     *
     * @param rawText Arbitrary display label.
     */
    private fun slugify(rawText: String): String {
        val normalized = rawText
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(SLUG_MAX_LENGTH)
        return normalized.ifEmpty { FALLBACK_SLUG_PREFIX }
    }
}
