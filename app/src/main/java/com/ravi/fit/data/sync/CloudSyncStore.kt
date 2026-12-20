package com.ravi.fit.data.sync

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth

/**
 * Provides the currently authenticated Firebase user identifier without coupling the sync engine
 * directly to the Firebase Auth SDK.
 */
interface AuthSessionProvider {
    /** Active Firebase Auth user UID, or `null` when signed out or Firebase is unavailable. */
    val currentUserId: String?
}

/**
 * Checks whether Firebase has been initialized for [context].
 *
 * Returns `false` cleanly on CI builds or local installs without `google-services.json`.
 *
 * @param context Android [Context] used to inspect initialized [FirebaseApp] instances.
 */
fun isFirebaseInitialized(context: Context): Boolean {
    val appContext = context.applicationContext ?: context
    return FirebaseApp.getApps(appContext).isNotEmpty()
}

/**
 * Production [AuthSessionProvider] backed by [FirebaseAuth] that degrades safely to `null` when
 * [FirebaseApp] has not been initialized.
 *
 * @param context Android [Context] used to verify Firebase availability before accessing Auth.
 */
class FirebaseAuthSessionProvider(
    context: Context,
) : AuthSessionProvider {
    private val appContext: Context = context.applicationContext ?: context

    override val currentUserId: String?
        get() {
            if (!isFirebaseInitialized(appContext)) return null
            return FirebaseAuth.getInstance().currentUser?.uid?.trim()?.takeIf { it.isNotEmpty() }
        }
}

/**
 * Testable persistence boundary for the `/users/{uid}/...` Cloud Firestore replica hierarchy.
 *
 * All implementations must scope every read and write under the authenticated user's UID and
 * reject forbidden secret payload keys via [FirestoreSyncRecord] / [RoomSyncMapper].
 */
interface CloudSyncStore {
    /**
     * Reads the root metadata document at `/users/{userId}`, or `null` if it does not exist yet.
     *
     * @param userId Non-blank Firebase Auth user ID.
     */
    suspend fun readUserRoot(userId: String): Map<String, Any?>?

    /**
     * Writes or merges root metadata fields at `/users/{userId}`.
     *
     * @param userId Non-blank Firebase Auth user ID.
     * @param data Non-secret metadata map (timestamps, schema version).
     */
    suspend fun writeUserRoot(userId: String, data: Map<String, Any?>)

    /**
     * Fetches all replicated [FirestoreSyncRecord] documents in `/users/{userId}/{collection}`.
     *
     * @param userId Non-blank Firebase Auth user ID.
     * @param collection Target [SyncCollection] subcollection.
     */
    suspend fun fetchCollection(
        userId: String,
        collection: SyncCollection,
    ): List<FirestoreSyncRecord>

    /**
     * Writes or replaces a single [FirestoreSyncRecord] document at
     * `/users/{userId}/{collection}/{record.docId}`.
     *
     * @param userId Non-blank Firebase Auth user ID.
     * @param collection Target [SyncCollection] subcollection.
     * @param record Validated sync envelope to persist.
     */
    suspend fun upsertDocument(
        userId: String,
        collection: SyncCollection,
        record: FirestoreSyncRecord,
    )

    /**
     * Permanently deletes the document at `/users/{userId}/{collection}/{docId}`.
     *
     * @param userId Non-blank Firebase Auth user ID.
     * @param collection Target [SyncCollection] subcollection.
     * @param docId Non-blank document identifier to delete.
     */
    suspend fun deleteDocument(
        userId: String,
        collection: SyncCollection,
        docId: String,
    )
}
