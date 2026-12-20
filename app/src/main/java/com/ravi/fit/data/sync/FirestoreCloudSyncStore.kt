package com.ravi.fit.data.sync

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Cloud Firestore implementation of [CloudSyncStore] with explicit offline persistence
 * ([PersistentCacheSettings]) and strict `/users/{uid}/...` path scoping via [FirestoreSyncPaths].
 *
 * Degrades cleanly when `FirebaseApp.getApps(context).isEmpty()` (e.g., CI builds or local runs
 * without `app/google-services.json`).
 *
 * @param context Android [Context] used to verify Firebase initialization.
 * @param firestoreProvider Optional provider override returning a configured [FirebaseFirestore].
 */
class FirestoreCloudSyncStore(
    context: Context,
    private val firestoreProvider: () -> FirebaseFirestore = { defaultPersistentFirestore() },
) : CloudSyncStore {
    private val appContext: Context = context.applicationContext ?: context

    @Volatile
    private var cachedFirestore: FirebaseFirestore? = null

    /** Returns `true` when Firebase has been initialized and Firestore is ready for sync. */
    val isAvailable: Boolean
        get() = isFirebaseInitialized(appContext)

    /**
     * Reads the root document at `/users/{userId}`, returning `null` if absent or Firebase is unavailable.
     */
    override suspend fun readUserRoot(userId: String): Map<String, Any?>? {
        val db = requireFirestoreOrNull() ?: return null
        val snapshot = userDocument(db, userId).get().awaitResult()
        return if (snapshot.exists()) snapshot.data else null
    }

    /**
     * Merges non-secret root metadata into `/users/{userId}`.
     */
    override suspend fun writeUserRoot(userId: String, data: Map<String, Any?>) {
        RoomSyncMapper.requireNoSecretKeys(data)
        val db = requireFirestoreOrNull() ?: return
        userDocument(db, userId).set(data, SetOptions.merge()).awaitResult()
    }

    /**
     * Fetches all envelope documents from `/users/{userId}/{collection}`.
     */
    override suspend fun fetchCollection(
        userId: String,
        collection: SyncCollection,
    ): List<FirestoreSyncRecord> {
        val db = requireFirestoreOrNull() ?: return emptyList()
        val path = FirestoreSyncPaths.collectionPath(userId, collection).removePrefix("/")
        val snapshot = db.collection(path).get().awaitResult()
        return snapshot.documents.mapNotNull { doc ->
            val raw = doc.data ?: return@mapNotNull null
            FirestoreSyncRecord.fromEnvelopeMap(raw)
        }
    }

    /**
     * Upserts [record] into `/users/{userId}/{collection}/{record.docId}`.
     */
    override suspend fun upsertDocument(
        userId: String,
        collection: SyncCollection,
        record: FirestoreSyncRecord,
    ) {
        val db = requireFirestoreOrNull() ?: return
        val path = FirestoreSyncPaths.documentPath(userId, collection, record.docId).removePrefix("/")
        db.document(path).set(record.toEnvelopeMap()).awaitResult()
    }

    /**
     * Deletes the document at `/users/{userId}/{collection}/{docId}`.
     */
    override suspend fun deleteDocument(
        userId: String,
        collection: SyncCollection,
        docId: String,
    ) {
        val db = requireFirestoreOrNull() ?: return
        val path = FirestoreSyncPaths.documentPath(userId, collection, docId).removePrefix("/")
        db.document(path).delete().awaitResult()
    }

    private fun requireFirestoreOrNull(): FirebaseFirestore? {
        if (!isAvailable) return null
        return cachedFirestore ?: synchronized(this) {
            cachedFirestore ?: firestoreProvider().also { cachedFirestore = it }
        }
    }

    private fun userDocument(db: FirebaseFirestore, userId: String): DocumentReference {
        val path = FirestoreSyncPaths.userRootPath(userId).removePrefix("/")
        return db.document(path)
    }

    companion object {
        /**
         * Returns the default [FirebaseFirestore] instance with disk-backed offline persistence
         * explicitly enabled via [PersistentCacheSettings].
         */
        private fun defaultPersistentFirestore(): FirebaseFirestore {
            val firestore = FirebaseFirestore.getInstance()
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
            firestore.firestoreSettings = settings
            return firestore
        }
    }
}

/**
 * Bridges a Play Services [Task] to a cancellable coroutine without requiring an extra
 * `kotlinx-coroutines-play-services` dependency.
 */
private suspend fun <T> Task<T>.awaitResult(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            val exception = task.exception
            if (exception != null) {
                continuation.resumeWithException(exception)
            } else if (task.isCanceled) {
                continuation.cancel()
            } else {
                @Suppress("UNCHECKED_CAST")
                continuation.resume(task.result as T)
            }
        }
    }
