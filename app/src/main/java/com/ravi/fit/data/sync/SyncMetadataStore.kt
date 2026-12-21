package com.ravi.fit.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Identifies a synced document within a user's Firestore replica for baseline tracking.
 *
 * @property collection Target [SyncCollection] subcollection.
 * @property docId Stable Firestore document identifier matching the local primary key.
 */
data class SyncBaselineKey(
    val collection: SyncCollection,
    val docId: String,
)

/**
 * Records the content digest and sync timestamp of a document as of the most recent
 * successful sync with Cloud Firestore.
 *
 * @property contentHash Canonical SHA-256 hex digest of the last-synced payload.
 * @property updatedAtEpochMillis UTC epoch timestamp in milliseconds of that synced revision.
 */
data class SyncBaseline(
    val contentHash: String,
    val updatedAtEpochMillis: Long,
)

/**
 * Persistence contract storing per-user last-synced content baselines so Room tables without
 * built-in modification columns (`exercises`, `workout_templates`) and `UserSettings` can detect
 * local edits across incremental sync passes without clobbering changes with stale cloud copies.
 */
interface SyncMetadataStore {
    /**
     * Loads all recorded [SyncBaseline] entries for [userId].
     *
     * @param userId Authenticated Firebase Auth UID.
     */
    suspend fun readBaselines(userId: String): Map<SyncBaselineKey, SyncBaseline>

    /**
     * Merges [updates] into the persisted [SyncBaseline] map for [userId].
     *
     * @param userId Authenticated Firebase Auth UID.
     * @param updates Newly uploaded or applied [SyncBaseline] entries keyed by [SyncBaselineKey].
     */
    suspend fun writeBaselines(
        userId: String,
        updates: Map<SyncBaselineKey, SyncBaseline>,
    )
}

/**
 * Thread-safe in-memory [SyncMetadataStore] used as the default store for unit tests.
 */
class InMemorySyncMetadataStore : SyncMetadataStore {
    private val mutex = Mutex()
    private val byUserId = mutableMapOf<String, MutableMap<SyncBaselineKey, SyncBaseline>>()

    override suspend fun readBaselines(userId: String): Map<SyncBaselineKey, SyncBaseline> =
        mutex.withLock {
            byUserId[userId]?.toMap().orEmpty()
        }

    override suspend fun writeBaselines(
        userId: String,
        updates: Map<SyncBaselineKey, SyncBaseline>,
    ) {
        if (updates.isEmpty()) return
        mutex.withLock {
            byUserId.getOrPut(userId) { mutableMapOf() }.putAll(updates)
        }
    }
}

/**
 * Preferences DataStore-backed [SyncMetadataStore] persisting per-user sync baselines across
 * process restarts without requiring Room schema migrations or storing any secrets.
 *
 * @property dataStore Backing Preferences [DataStore] persisting serialized baseline maps.
 */
class DataStoreSyncMetadataStore(
    private val dataStore: DataStore<Preferences>,
) : SyncMetadataStore {

    override suspend fun readBaselines(userId: String): Map<SyncBaselineKey, SyncBaseline> {
        val key = preferenceKeyForUser(userId)
        val rawJson = dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()[key]
            .orEmpty()
        if (rawJson.isBlank()) return emptyMap()
        return parseBaselinesJson(rawJson)
    }

    override suspend fun writeBaselines(
        userId: String,
        updates: Map<SyncBaselineKey, SyncBaseline>,
    ) {
        if (updates.isEmpty()) return
        val key = preferenceKeyForUser(userId)
        dataStore.edit { preferences ->
            val merged = preferences[key]
                ?.takeIf { it.isNotBlank() }
                ?.let(::parseBaselinesJson)
                ?.toMutableMap()
                ?: mutableMapOf()
            merged.putAll(updates)
            preferences[key] = serializeBaselinesJson(merged)
        }
    }

    private fun preferenceKeyForUser(userId: String): Preferences.Key<String> =
        stringPreferencesKey("$KEY_PREFIX${sha256Hex(userId.trim())}")

    private fun parseBaselinesJson(rawJson: String): Map<SyncBaselineKey, SyncBaseline> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyMap()
        val result = mutableMapOf<SyncBaselineKey, SyncBaseline>()
        for (collection in SyncCollection.entries) {
            val collectionObj = root.optJSONObject(collection.collectionName) ?: continue
            val docIds = collectionObj.keys()
            while (docIds.hasNext()) {
                val docId = docIds.next()
                val entry = collectionObj.optJSONObject(docId) ?: continue
                val hash = entry.optString(JSON_HASH, "")
                val ts = entry.optLong(JSON_UPDATED_AT, INVALID_TIMESTAMP)
                if (hash.isNotEmpty() && ts >= MIN_VALID_TIMESTAMP) {
                    result[SyncBaselineKey(collection, docId)] = SyncBaseline(
                        contentHash = hash,
                        updatedAtEpochMillis = ts,
                    )
                }
            }
        }
        return result
    }

    private fun serializeBaselinesJson(baselines: Map<SyncBaselineKey, SyncBaseline>): String {
        val root = JSONObject()
        baselines.forEach { (key, baseline) ->
            val collectionObj = root.optJSONObject(key.collection.collectionName)
                ?: JSONObject().also { created -> root.put(key.collection.collectionName, created) }
            val entryObj = JSONObject()
                .put(JSON_HASH, baseline.contentHash)
                .put(JSON_UPDATED_AT, baseline.updatedAtEpochMillis)
            collectionObj.put(key.docId, entryObj)
        }
        return root.toString()
    }

    companion object {
        /** Base Preferences DataStore name resolving to `fit_sync_metadata.preferences_pb`. */
        const val DATASTORE_FILE_NAME: String = "fit_sync_metadata"

        private const val KEY_PREFIX: String = "baselines_"
        private const val JSON_HASH: String = "hash"
        private const val JSON_UPDATED_AT: String = "ts"
        private const val INVALID_TIMESTAMP: Long = -1L
        private const val MIN_VALID_TIMESTAMP: Long = 0L

        /**
         * Creates a Preferences [DataStore] storing per-user sync baselines inside private app storage.
         *
         * @param context Android [Context] used to resolve the datastore file path.
         */
        fun createDataStore(context: Context): DataStore<Preferences> {
            val appContext = context.applicationContext ?: context
            return PreferenceDataStoreFactory.create {
                appContext.preferencesDataStoreFile(DATASTORE_FILE_NAME)
            }
        }
    }
}

/**
 * Computes a deterministic SHA-256 hex digest over [payload] sorted by key with explicit
 * length-prefixed value encoding so local modification checks are free of delimiter collisions.
 *
 * @param payload Sanitized domain payload map produced by [RoomSyncMapper].
 */
internal fun computeCanonicalPayloadHash(payload: Map<String, Any?>): String {
    val canonical = buildString {
        payload.entries.sortedBy { it.key }.forEach { (key, value) ->
            val tag = valueTypeTag(value)
            val serialized = value?.toString().orEmpty()
            append(key.length).append(':').append(key).append('=')
            append(tag).append(':').append(serialized.length).append(':').append(serialized).append(';')
        }
    }
    return sha256Hex(canonical)
}

private fun valueTypeTag(value: Any?): String = when (value) {
    null -> "null"
    is Boolean -> "bool"
    is Long, is Int, is Short, is Byte -> "int"
    is Double, is Float -> "float"
    else -> "str"
}

private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
}
