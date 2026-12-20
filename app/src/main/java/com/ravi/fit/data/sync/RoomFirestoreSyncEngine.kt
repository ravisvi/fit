package com.ravi.fit.data.sync

import androidx.room.withTransaction
import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Offline-first background replica engine synchronizing all 7 Room tables and 8 DataStore
 * [UserSettings] preferences with Cloud Firestore under `/users/{uid}/...`.
 *
 * Design guarantees:
 * - **Local-first seed:** On first sync (when `/users/{uid}` has no root doc and all remote
 *   subcollections are empty), EVERY existing local Room row and all 8 DataStore preferences are
 *   uploaded to Firestore. Local Room data is NEVER cleared or overwritten when the cloud is empty.
 * - **Last-write-wins merge:** When both local and remote records exist, the higher
 *   `updatedAtEpochMillis` wins (local newer -> push; remote newer -> apply inside a Room
 *   transaction; equal -> no-op).
 * - **Graceful degradation:** When [isCloudAvailable] returns `false` (e.g., no
 *   `google-services.json`), [syncNow] returns [SyncState.Idle] without crashing.
 * - **Zero secrets:** Never reads, references, or uploads `AndroidKeyStore` secrets
 *   (`SecureApiKeyStore`, `SecureGitHubTokenStore`) or `DiagnosticLogBuffer`.
 *
 * @param database Local Room [FitDatabase] serving as the offline-first UI source of truth.
 * @param settingsRepository DataStore-backed [SettingsRepository] holding non-secret preferences.
 * @param cloudSyncStore Backing [CloudSyncStore] (Firestore in production, fake in unit tests).
 * @param authSessionProvider Active [AuthSessionProvider] resolving the Firebase Auth UID.
 * @param isCloudAvailable Predicate returning `true` when Firebase is initialized.
 * @param localSettingsUpdatedAtMillis Optional provider for the timestamp of the latest local
 *   [UserSettings] edit (defaults to `0L` so remote newer settings apply on incremental sync).
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 */
class RoomFirestoreSyncEngine(
    private val database: FitDatabase,
    private val settingsRepository: SettingsRepository,
    private val cloudSyncStore: CloudSyncStore,
    private val authSessionProvider: AuthSessionProvider,
    private val isCloudAvailable: () -> Boolean = { true },
    private val localSettingsUpdatedAtMillis: () -> Long = { 0L },
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val _syncState = MutableStateFlow<SyncState>(
        if (authSessionProvider.currentUserId.isNullOrBlank()) SyncState.SignedOut else SyncState.Idle(),
    )

    /** Observable lifecycle state of the background Firestore replica pass. */
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    @Volatile
    private var lastSyncedAtEpochMillis: Long? = null

    /**
     * Executes a single bidirectional sync pass for [userId] (defaulting to
     * [AuthSessionProvider.currentUserId]).
     *
     * @param userId Target Firebase Auth UID, or `null` to resolve from [authSessionProvider].
     * @return Final [SyncState] after the pass completes or degrades safely.
     */
    suspend fun syncNow(userId: String? = authSessionProvider.currentUserId): SyncState {
        if (!isCloudAvailable()) {
            return updateState(SyncState.Idle(lastSyncedAtEpochMillis))
        }
        val cleanUid = userId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return updateState(SyncState.SignedOut)

        updateState(SyncState.Syncing)
        return try {
            val result = performSync(cleanUid)
            lastSyncedAtEpochMillis = result.syncedAtEpochMillis
            updateState(result)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            updateState(
                SyncState.Error(
                    message = sanitizeErrorMessage(error),
                    isRecoverable = true,
                ),
            )
        }
    }

    private suspend fun performSync(userId: String): SyncState.Synced {
        val now = clockMillis()
        val userRoot = cloudSyncStore.readUserRoot(userId)
        val remoteByCollection = SyncCollection.entries.associateWith { collection ->
            cloudSyncStore.fetchCollection(userId, collection)
        }
        val isFirstCloudSeed = userRoot == null && remoteByCollection.values.all { it.isEmpty() }

        val localSnapshot = readLocalSnapshot()
        val fallbackTimestamp = if (isFirstCloudSeed) now else 0L

        return if (isFirstCloudSeed) {
            seedCloudFromLocal(userId = userId, local = localSnapshot, now = now)
        } else {
            mergeWithCloud(
                userId = userId,
                local = localSnapshot,
                remoteByCollection = remoteByCollection,
                fallbackTimestamp = fallbackTimestamp,
                now = now,
            )
        }
    }

    private suspend fun seedCloudFromLocal(
        userId: String,
        local: LocalSnapshot,
        now: Long,
    ): SyncState.Synced {
        var uploaded = 0

        local.runAnnotations.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.RUN_ANNOTATIONS,
                RoomSyncMapper.toSyncRecord(entity),
            )
            uploaded++
        }
        local.coachMessages.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.COACH_MESSAGES,
                RoomSyncMapper.toSyncRecord(entity),
            )
            uploaded++
        }
        local.exercises.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.EXERCISES,
                RoomSyncMapper.toSyncRecord(entity, updatedAtEpochMillis = now),
            )
            uploaded++
        }
        local.templates.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.WORKOUT_TEMPLATES,
                RoomSyncMapper.toSyncRecord(entity, updatedAtEpochMillis = now),
            )
            uploaded++
        }
        local.sessions.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.WORKOUT_SESSIONS,
                RoomSyncMapper.toSyncRecord(entity),
            )
            uploaded++
        }
        val sessionStartedById = local.sessions.associate { it.sessionId to it.startedAtEpochMillis }
        local.sets.forEach { entity ->
            val fallback = sessionStartedById[entity.sessionId] ?: now
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.SESSION_SETS,
                RoomSyncMapper.toSyncRecord(entity, fallbackUpdatedAtEpochMillis = fallback),
            )
            uploaded++
        }
        local.coachingCues.forEach { entity ->
            cloudSyncStore.upsertDocument(
                userId,
                SyncCollection.COACHING_CUES,
                RoomSyncMapper.toSyncRecord(entity),
            )
            uploaded++
        }
        cloudSyncStore.upsertDocument(
            userId,
            SyncCollection.USER_SETTINGS,
            RoomSyncMapper.toSyncRecord(local.settings, updatedAtEpochMillis = now),
        )
        uploaded++

        writeRootMetadata(userId = userId, now = now, isInitialSeed = true)
        return SyncState.Synced(
            syncedAtEpochMillis = now,
            uploadedCount = uploaded,
            downloadedCount = 0,
        )
    }

    private suspend fun mergeWithCloud(
        userId: String,
        local: LocalSnapshot,
        remoteByCollection: Map<SyncCollection, List<FirestoreSyncRecord>>,
        fallbackTimestamp: Long,
        now: Long,
    ): SyncState.Synced {
        var uploaded = 0
        var downloaded = 0

        val runAnnotationMerge = reconcile(
            localRecords = local.runAnnotations.map(RoomSyncMapper::toSyncRecord),
            remoteRecords = remoteByCollection[SyncCollection.RUN_ANNOTATIONS].orEmpty(),
        )
        runAnnotationMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.RUN_ANNOTATIONS, record)
            uploaded++
        }

        val coachMessageMerge = reconcile(
            localRecords = local.coachMessages.map(RoomSyncMapper::toSyncRecord),
            remoteRecords = remoteByCollection[SyncCollection.COACH_MESSAGES].orEmpty(),
        )
        coachMessageMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.COACH_MESSAGES, record)
            uploaded++
        }

        val exerciseMerge = reconcile(
            localRecords = local.exercises.map { RoomSyncMapper.toSyncRecord(it, fallbackTimestamp) },
            remoteRecords = remoteByCollection[SyncCollection.EXERCISES].orEmpty(),
        )
        exerciseMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.EXERCISES, record)
            uploaded++
        }

        val templateMerge = reconcile(
            localRecords = local.templates.map { RoomSyncMapper.toSyncRecord(it, fallbackTimestamp) },
            remoteRecords = remoteByCollection[SyncCollection.WORKOUT_TEMPLATES].orEmpty(),
        )
        templateMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.WORKOUT_TEMPLATES, record)
            uploaded++
        }

        val sessionMerge = reconcile(
            localRecords = local.sessions.map(RoomSyncMapper::toSyncRecord),
            remoteRecords = remoteByCollection[SyncCollection.WORKOUT_SESSIONS].orEmpty(),
        )
        sessionMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.WORKOUT_SESSIONS, record)
            uploaded++
        }

        val sessionStartedById = local.sessions.associate { it.sessionId to it.startedAtEpochMillis }
        val setMerge = reconcile(
            localRecords = local.sets.map { entity ->
                val fallback = sessionStartedById[entity.sessionId] ?: fallbackTimestamp
                RoomSyncMapper.toSyncRecord(entity, fallbackUpdatedAtEpochMillis = fallback)
            },
            remoteRecords = remoteByCollection[SyncCollection.SESSION_SETS].orEmpty(),
        )
        setMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.SESSION_SETS, record)
            uploaded++
        }

        val cueMerge = reconcile(
            localRecords = local.coachingCues.map(RoomSyncMapper::toSyncRecord),
            remoteRecords = remoteByCollection[SyncCollection.COACHING_CUES].orEmpty(),
        )
        cueMerge.toUpload.forEach { record ->
            cloudSyncStore.upsertDocument(userId, SyncCollection.COACHING_CUES, record)
            uploaded++
        }

        val annotationsToApply = runAnnotationMerge.toApply.map { RoomSyncMapper.runAnnotationFromMap(it.payload) }
        val messagesToApply = coachMessageMerge.toApply.map { RoomSyncMapper.coachMessageFromMap(it.payload) }
        val exercisesToApply = exerciseMerge.toApply.map { RoomSyncMapper.exerciseFromMap(it.payload) }
        val templatesToApply = templateMerge.toApply.map { RoomSyncMapper.workoutTemplateFromMap(it.payload) }
        val sessionsToApply = sessionMerge.toApply.map { RoomSyncMapper.workoutSessionFromMap(it.payload) }
        val setsToApply = setMerge.toApply.map { RoomSyncMapper.sessionSetFromMap(it.payload) }
        val cuesToApply = cueMerge.toApply.map { RoomSyncMapper.coachingCueFromMap(it.payload) }

        val hasRoomWrites = annotationsToApply.isNotEmpty() ||
            messagesToApply.isNotEmpty() ||
            exercisesToApply.isNotEmpty() ||
            templatesToApply.isNotEmpty() ||
            sessionsToApply.isNotEmpty() ||
            setsToApply.isNotEmpty() ||
            cuesToApply.isNotEmpty()

        if (hasRoomWrites) {
            database.withTransaction {
                annotationsToApply.forEach { database.runAnnotationDao().upsertAnnotation(it) }
                messagesToApply.forEach { database.coachMessageDao().insertMessage(it) }
                if (exercisesToApply.isNotEmpty()) {
                    database.strengthDao().upsertExercises(exercisesToApply)
                }
                if (templatesToApply.isNotEmpty()) {
                    database.strengthDao().upsertTemplates(templatesToApply)
                }
                sessionsToApply.forEach { database.strengthDao().upsertSession(it) }
                if (setsToApply.isNotEmpty()) {
                    database.strengthDao().insertSets(setsToApply)
                }
                cuesToApply.forEach { database.coachingCueDao().upsertCue(it) }
            }
            downloaded += annotationsToApply.size +
                messagesToApply.size +
                exercisesToApply.size +
                templatesToApply.size +
                sessionsToApply.size +
                setsToApply.size +
                cuesToApply.size
        }

        val remoteSettings = remoteByCollection[SyncCollection.USER_SETTINGS]
            .orEmpty()
            .firstOrNull { it.docId == FirestoreSyncPaths.USER_SETTINGS_DOC_ID }
        val localSettingsTs = localSettingsUpdatedAtMillis()
        when {
            remoteSettings == null -> {
                val uploadTs = if (localSettingsTs > 0L) localSettingsTs else now
                cloudSyncStore.upsertDocument(
                    userId,
                    SyncCollection.USER_SETTINGS,
                    RoomSyncMapper.toSyncRecord(local.settings, updatedAtEpochMillis = uploadTs),
                )
                uploaded++
            }
            localSettingsTs > remoteSettings.updatedAtEpochMillis -> {
                cloudSyncStore.upsertDocument(
                    userId,
                    SyncCollection.USER_SETTINGS,
                    RoomSyncMapper.toSyncRecord(local.settings, updatedAtEpochMillis = localSettingsTs),
                )
                uploaded++
            }
            remoteSettings.updatedAtEpochMillis > localSettingsTs && !remoteSettings.isDeleted -> {
                applyRemoteSettings(
                    current = local.settings,
                    target = RoomSyncMapper.userSettingsFromMap(remoteSettings.payload),
                )
                downloaded++
            }
        }

        writeRootMetadata(userId = userId, now = now, isInitialSeed = false)
        return SyncState.Synced(
            syncedAtEpochMillis = now,
            uploadedCount = uploaded,
            downloadedCount = downloaded,
        )
    }

    private suspend fun readLocalSnapshot(): LocalSnapshot {
        val strengthDao = database.strengthDao()
        val activeSession = strengthDao.observeActiveSession().first()
        val completedSessions = strengthDao.observeCompletedSessions().first()
        val sessions = (completedSessions + listOfNotNull(activeSession)).distinctBy { it.sessionId }
        val activeTemplates = strengthDao.observeAllTemplates().first()
        val archivedTemplates = strengthDao.observeArchivedTemplates().first()
        val templates = (activeTemplates + archivedTemplates).distinctBy { it.templateId }

        return LocalSnapshot(
            runAnnotations = database.runAnnotationDao().observeAllAnnotations().first(),
            coachMessages = database.coachMessageDao().observeAllMessages().first(),
            exercises = strengthDao.observeAllExercises().first(),
            templates = templates,
            sessions = sessions,
            sets = strengthDao.observeAllSessionSets().first(),
            coachingCues = database.coachingCueDao().observeAllCues().first(),
            settings = settingsRepository.settingsFlow.first(),
        )
    }

    private suspend fun applyRemoteSettings(current: UserSettings, target: UserSettings) {
        val floorDelta = target.zone2FloorBpm - current.zone2FloorBpm
        val ceilingDelta = target.zone2CeilingBpm - current.zone2CeilingBpm
        if (ceilingDelta > 0) {
            settingsRepository.updateCeilingBpm(ceilingDelta)
            if (floorDelta != 0) settingsRepository.updateFloorBpm(floorDelta)
        } else {
            if (floorDelta != 0) settingsRepository.updateFloorBpm(floorDelta)
            if (ceilingDelta != 0) settingsRepository.updateCeilingBpm(ceilingDelta)
        }

        val weeklyGoalDelta = target.weeklyGoalSessions - current.weeklyGoalSessions
        if (weeklyGoalDelta != 0) {
            settingsRepository.updateWeeklyGoal(weeklyGoalDelta)
        }
        if (target.runningStage != current.runningStage) {
            settingsRepository.updateRunningStage(target.runningStage)
        }
        if (target.coachModel != current.coachModel) {
            settingsRepository.updateCoachModel(target.coachModel)
        }
        if (target.athleteProfileSummary != current.athleteProfileSummary) {
            settingsRepository.updateAthleteProfileSummary(target.athleteProfileSummary)
        }
        if (target.timerFiveSecondAudioCueEnabled != current.timerFiveSecondAudioCueEnabled) {
            settingsRepository.updateTimerFiveSecondAudioCueEnabled(target.timerFiveSecondAudioCueEnabled)
        }
        if (target.gymExperienceMode != current.gymExperienceMode) {
            settingsRepository.updateGymExperienceMode(target.gymExperienceMode)
        }
    }

    private suspend fun writeRootMetadata(
        userId: String,
        now: Long,
        isInitialSeed: Boolean,
    ) {
        val metadata = linkedMapOf<String, Any?>(
            FIELD_LAST_SYNCED_AT_EPOCH_MILLIS to now,
            FIELD_SCHEMA_VERSION to FitDatabase.SCHEMA_VERSION.toLong(),
        )
        if (isInitialSeed) {
            metadata[FIELD_SEEDED_AT_EPOCH_MILLIS] = now
        }
        cloudSyncStore.writeUserRoot(userId, metadata)
    }

    private fun reconcile(
        localRecords: List<FirestoreSyncRecord>,
        remoteRecords: List<FirestoreSyncRecord>,
    ): MergePlan {
        val localById = localRecords.associateBy { it.docId }
        val remoteById = remoteRecords.associateBy { it.docId }
        val toUpload = mutableListOf<FirestoreSyncRecord>()
        val toApply = mutableListOf<FirestoreSyncRecord>()

        val allIds = (localById.keys + remoteById.keys).toSet()
        for (docId in allIds) {
            val local = localById[docId]
            val remote = remoteById[docId]
            when {
                local != null && remote == null -> toUpload += local
                local == null && remote != null -> if (!remote.isDeleted) toApply += remote
                local != null && remote != null -> when {
                    local.updatedAtEpochMillis > remote.updatedAtEpochMillis -> toUpload += local
                    remote.updatedAtEpochMillis > local.updatedAtEpochMillis -> {
                        if (!remote.isDeleted) toApply += remote
                    }
                    else -> Unit
                }
            }
        }
        return MergePlan(toUpload = toUpload, toApply = toApply)
    }

    private fun updateState(next: SyncState): SyncState {
        _syncState.value = next
        return next
    }

    private fun sanitizeErrorMessage(error: Exception): String {
        val raw = error.message?.trim().orEmpty()
        return if (raw.isEmpty()) {
            "Cloud sync failed; offline local data is unchanged."
        } else {
            raw.take(MAX_ERROR_MESSAGE_LENGTH)
        }
    }

    private data class MergePlan(
        val toUpload: List<FirestoreSyncRecord>,
        val toApply: List<FirestoreSyncRecord>,
    )

    private data class LocalSnapshot(
        val runAnnotations: List<RunAnnotationEntity>,
        val coachMessages: List<CoachMessageEntity>,
        val exercises: List<ExerciseEntity>,
        val templates: List<WorkoutTemplateEntity>,
        val sessions: List<WorkoutSessionEntity>,
        val sets: List<SessionSetEntity>,
        val coachingCues: List<CoachingCueEntity>,
        val settings: UserSettings,
    )

    companion object {
        /** User root metadata field storing the last successful sync epoch timestamp. */
        const val FIELD_LAST_SYNCED_AT_EPOCH_MILLIS: String = "lastSyncedAtEpochMillis"

        /** User root metadata field storing the initial local-first seed epoch timestamp. */
        const val FIELD_SEEDED_AT_EPOCH_MILLIS: String = "seededAtEpochMillis"

        /** User root metadata field storing the Room schema version used for the replica. */
        const val FIELD_SCHEMA_VERSION: String = "schemaVersion"

        /** Maximum length of error summaries stored in [SyncState.Error]. */
        private const val MAX_ERROR_MESSAGE_LENGTH: Int = 200
    }
}
