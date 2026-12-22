package com.ravi.fit.data.sync

/**
 * Typed enum identifying each Firestore subcollection mirrored under `/users/{uid}/`.
 *
 * Room remains the 100% offline-first UI source of truth; these collections hold asynchronous
 * cloud backup replicas for `v1.2` single-user cross-device restore (`#4`).
 *
 * @property collectionName Stable Firestore subcollection segment name.
 */
enum class SyncCollection(val collectionName: String) {
    /** Replicated `run_annotations` Room rows keyed by Health Connect `sessionId`. */
    RUN_ANNOTATIONS("run_annotations"),

    /** Replicated `coach_messages` Room rows keyed by deterministic content/thread hash. */
    COACH_MESSAGES("coach_messages"),

    /** Replicated `exercises` Room rows keyed by `exerciseId`. */
    EXERCISES("exercises"),

    /** Replicated `workout_templates` Room rows keyed by `templateId`. */
    WORKOUT_TEMPLATES("workout_templates"),

    /** Replicated `workout_sessions` Room rows keyed by `sessionId`. */
    WORKOUT_SESSIONS("workout_sessions"),

    /** Replicated `session_sets` Room rows keyed by deterministic `(sessionId, exerciseOrder, setNumber)` hash. */
    SESSION_SETS("session_sets"),

    /** Replicated `coaching_cues` Room rows keyed by `cueKey`. */
    COACHING_CUES("coaching_cues"),

    /** Replicated non-secret DataStore `UserSettings` snapshot stored as a single document. */
    USER_SETTINGS("user_settings"),
}

/**
 * Firestore path constants and builders for the `/users/{uid}/...` single-user replica hierarchy.
 */
object FirestoreSyncPaths {
    /** Top-level Firestore collection scoping all data per authenticated user UID. */
    const val USERS_ROOT_COLLECTION: String = "users"

    /** Fixed document ID used for the singleton [SyncCollection.USER_SETTINGS] document. */
    const val USER_SETTINGS_DOC_ID: String = "preferences"

    /** Envelope field storing the stable document identifier. */
    const val FIELD_DOC_ID: String = "docId"

    /** Envelope field storing the last modification timestamp in UTC epoch milliseconds. */
    const val FIELD_UPDATED_AT_EPOCH_MILLIS: String = "updatedAtEpochMillis"

    /** Envelope field indicating a soft-deleted tombstone for cross-device propagation. */
    const val FIELD_IS_DELETED: String = "isDeleted"

    /** Envelope field containing the sanitized entity or settings field map. */
    const val FIELD_PAYLOAD: String = "payload"

    /**
     * Normalized lowercase key tokens that must never appear in any Firestore sync payload
     * so hardware-backed `AndroidKeyStore` secrets (Gemini API key, GitHub PAT) are never synced.
     */
    val FORBIDDEN_SECRET_KEY_TOKENS: Set<String> = setOf(
        "apikey",
        "api_key",
        "gemini_api_key",
        "github_pat",
        "github_token",
        "access_token",
        "auth_token",
        "bearer",
        "secret",
        "password",
        "credential",
        "keystore",
        "private_key",
        "pat",
        "token",
    )

    /**
     * Returns the Firestore user document path (`/users/{uid}`).
     *
     * @param uid Non-blank Firebase Auth user ID.
     */
    fun userRootPath(uid: String): String {
        val cleanUid = requireValidUid(uid)
        return "/$USERS_ROOT_COLLECTION/$cleanUid"
    }

    /**
     * Returns the Firestore subcollection path (`/users/{uid}/{collectionName}`).
     *
     * @param uid Non-blank Firebase Auth user ID.
     * @param collection Target [SyncCollection].
     */
    fun collectionPath(uid: String, collection: SyncCollection): String {
        return "${userRootPath(uid)}/${collection.collectionName}"
    }

    /**
     * Returns the Firestore document path (`/users/{uid}/{collectionName}/{docId}`).
     *
     * @param uid Non-blank Firebase Auth user ID.
     * @param collection Target [SyncCollection].
     * @param docId Non-blank document identifier.
     */
    fun documentPath(uid: String, collection: SyncCollection, docId: String): String {
        val cleanDocId = docId.trim()
        require(cleanDocId.isNotEmpty()) { "Firestore docId must not be blank." }
        return "${collectionPath(uid, collection)}/$cleanDocId"
    }

    /**
     * Validates that [uid] is non-blank and free of path separators.
     *
     * @param uid Raw Firebase Auth UID.
     */
    private fun requireValidUid(uid: String): String {
        val cleanUid = uid.trim()
        require(cleanUid.isNotEmpty()) { "Firebase Auth uid must not be blank." }
        require(!cleanUid.contains('/')) { "Firebase Auth uid must not contain '/'." }
        return cleanUid
    }
}

/**
 * Represents the lifecycle state of optional background Firestore backup synchronization.
 */
sealed interface SyncState {
    /** User is not signed in with Google/Firebase Auth; Room operates purely locally. */
    data object SignedOut : SyncState

    /**
     * Signed in and waiting for the next background sync trigger.
     *
     * @property lastSyncedAtEpochMillis UTC timestamp of the last successful sync, or `null` if never synced.
     */
    data class Idle(val lastSyncedAtEpochMillis: Long? = null) : SyncState

    /** Background upload/download replica pass is actively running. */
    data object Syncing : SyncState

    /**
     * Most recent background sync pass completed successfully.
     *
     * @property syncedAtEpochMillis UTC epoch timestamp when the pass finished.
     * @property uploadedCount Number of local documents written to Firestore.
     * @property downloadedCount Number of remote documents applied to Room/DataStore.
     */
    data class Synced(
        val syncedAtEpochMillis: Long,
        val uploadedCount: Int,
        val downloadedCount: Int,
    ) : SyncState

    /**
     * Most recent background sync pass failed without blocking offline Room usage.
     *
     * @property message Safe, user-readable diagnostic summary (never containing secrets or tokens).
     * @property isRecoverable `true` when retrying later (e.g., offline network) is expected to succeed.
     */
    data class Error(
        val message: String,
        val isRecoverable: Boolean = true,
    ) : SyncState
}

/**
 * Generic Firestore envelope wrapping a replicated Room row or `UserSettings` snapshot.
 *
 * @property docId Stable document identifier matching the local primary key (or `preferences`).
 * @property updatedAtEpochMillis UTC epoch timestamp in milliseconds used for last-write-wins reconciliation.
 * @property isDeleted Soft-delete tombstone flag allowing deletions to replicate cleanly.
 * @property payload Firestore-compatible key/value map containing non-secret domain fields only.
 */
data class FirestoreSyncRecord(
    val docId: String,
    val updatedAtEpochMillis: Long,
    val isDeleted: Boolean = false,
    val payload: Map<String, Any?>,
) {
    init {
        require(docId.isNotBlank()) { "FirestoreSyncRecord.docId must not be blank." }
        RoomSyncMapper.requireNoSecretKeys(payload)
    }

    /**
     * Serializes this envelope into a Firestore-ready `Map<String, Any?>`.
     */
    fun toEnvelopeMap(): Map<String, Any?> = linkedMapOf(
        FirestoreSyncPaths.FIELD_DOC_ID to docId,
        FirestoreSyncPaths.FIELD_UPDATED_AT_EPOCH_MILLIS to updatedAtEpochMillis,
        FirestoreSyncPaths.FIELD_IS_DELETED to isDeleted,
        FirestoreSyncPaths.FIELD_PAYLOAD to payload,
    )

    companion object {
        /**
         * Deserializes a [FirestoreSyncRecord] from a raw Firestore document map.
         *
         * @param raw Raw Firestore document fields.
         */
        @Suppress("UNCHECKED_CAST")
        fun fromEnvelopeMap(raw: Map<String, Any?>): FirestoreSyncRecord {
            val docId = (raw[FirestoreSyncPaths.FIELD_DOC_ID] as? String)?.trim().orEmpty()
            require(docId.isNotEmpty()) { "Missing required envelope field: ${FirestoreSyncPaths.FIELD_DOC_ID}" }
            val updatedAt = (raw[FirestoreSyncPaths.FIELD_UPDATED_AT_EPOCH_MILLIS] as? Number)?.toLong()
                ?: error("Missing required envelope field: ${FirestoreSyncPaths.FIELD_UPDATED_AT_EPOCH_MILLIS}")
            val isDeleted = raw[FirestoreSyncPaths.FIELD_IS_DELETED] as? Boolean ?: false
            val payload = (raw[FirestoreSyncPaths.FIELD_PAYLOAD] as? Map<String, Any?>).orEmpty()
            return FirestoreSyncRecord(
                docId = docId,
                updatedAtEpochMillis = updatedAt,
                isDeleted = isDeleted,
                payload = payload,
            )
        }
    }
}
