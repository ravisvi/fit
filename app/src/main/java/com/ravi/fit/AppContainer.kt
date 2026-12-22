package com.ravi.fit

import android.content.Context
import com.ravi.fit.data.ai.ApiKeyVault
import com.ravi.fit.data.ai.CoachRepository
import com.ravi.fit.data.ai.GeminiCoachClient
import com.ravi.fit.data.ai.OfflineFirstCoachRepository
import com.ravi.fit.data.ai.SecureApiKeyStore
import com.ravi.fit.data.feedback.DiagnosticLogBuffer
import com.ravi.fit.data.feedback.GitHubFeedbackClient
import com.ravi.fit.data.feedback.GitHubTokenVault
import com.ravi.fit.data.feedback.SecureGitHubTokenStore
import com.ravi.fit.data.health.AndroidHealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.launcher.AndroidNrcIntentGateway
import com.ravi.fit.data.launcher.NrcLauncher
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.runs.AndroidHealthConnectRunSource
import com.ravi.fit.data.runs.OfflineFirstRunRepository
import com.ravi.fit.data.runs.RunRepository
import com.ravi.fit.data.settings.DataStoreSettingsRepository
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.strength.AndroidHealthConnectStrengthGateway
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthHeartRateSource
import com.ravi.fit.data.strength.StrengthRepository
import com.ravi.fit.data.strength.WearableStrengthHeartRateSource
import com.ravi.fit.data.sync.AuthSessionProvider
import com.ravi.fit.data.sync.CloudAuthGateway
import com.ravi.fit.data.sync.CloudSyncStore
import com.ravi.fit.data.sync.DataStoreSyncMetadataStore
import com.ravi.fit.data.sync.FirebaseAuthSessionProvider
import com.ravi.fit.data.sync.FirebaseGoogleAuthGateway
import com.ravi.fit.data.sync.FirestoreCloudSyncStore
import com.ravi.fit.data.sync.RoomFirestoreSyncEngine
import com.ravi.fit.data.sync.SyncMetadataStore
import com.ravi.fit.data.sync.isFirebaseInitialized
import com.ravi.fit.data.wear.PlayServicesWearCompanionGateway
import com.ravi.fit.data.wear.StrengthCompanionGateway
import com.ravi.fit.ui.strength.AndroidVibrationCueEmitter
import com.ravi.fit.ui.strength.HapticCueEmitter

/**
 * Lightweight manual dependency container providing process-safe repositories, databases,
 * encrypted AI key vault, and external app coordinators for the Fit Pixel phone application.
 *
 * @param context Android [Context] from which the application context is resolved.
 * @property settingsRepository Reactive DataStore-backed [SettingsRepository] for user preferences.
 * @property healthConnectManager Coordinator for Health Connect availability and runtime permissions.
 * @property database Local Room [FitDatabase] persisting offline-first training metadata and coach chats.
 * @property runRepository Offline-first [RunRepository] combining Health Connect telemetry and Room annotations.
 * @property nrcLauncher 1-tap [NrcLauncher] handing off audio sessions to Nike Run Club.
 * @property apiKeyVault Hardware-backed `AndroidKeyStore` [ApiKeyVault] for Gemini API keys.
 * @property coachRepository Unified Running + Strength [CoachRepository] backed by Room and Gemini HTTPS.
 * @property strengthRepository Offline-first [StrengthRepository] managing templates, live sessions, and sets.
 * @property healthConnectStrengthGateway [HealthConnectStrengthGateway] writing completed strength sessions and optional HR.
 * @property strengthHeartRateSource Strength-only [StrengthHeartRateSource] receiving live watch BPM over Wearable Data Layer.
 * @property strengthCompanionGateway Wear Data Layer [StrengthCompanionGateway] for wrist rest timers.
 * @property hapticCueEmitter Haptics-only [HapticCueEmitter] for rest and circuit interval buzzes.
 * @property diagnosticLogBuffer Bounded in-memory [DiagnosticLogBuffer] recording sanitized app events.
 * @property gitHubTokenVault Hardware-backed `AndroidKeyStore` [GitHubTokenVault] for feedback PATs.
 * @property gitHubFeedbackClient Native [GitHubFeedbackClient] filing in-app bug and feedback issues.
 * @property authSessionProvider Firebase [AuthSessionProvider] exposing the signed-in UID safely.
 * @property cloudAuthGateway Credential Manager + Firebase Auth [CloudAuthGateway] for Google Sign-In.
 * @property cloudSyncStore Offline-persistent Firestore [CloudSyncStore] backing `/users/{uid}/...`.
 * @property syncEngine Local-first [RoomFirestoreSyncEngine] mirroring Room and non-secret settings.
 */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext ?: context

    /** Reactive DataStore-backed [SettingsRepository] for user preferences. */
    val settingsRepository: SettingsRepository = obtainSettingsRepository(appContext)

    /** Coordinator for Health Connect availability and runtime permissions. */
    val healthConnectManager: HealthConnectManager = obtainHealthConnectManager(appContext)

    /** Local Room [FitDatabase] persisting offline-first training metadata and coach chats. */
    val database: FitDatabase = obtainDatabase(appContext)

    /** Offline-first [RunRepository] combining Health Connect telemetry and Room annotations. */
    val runRepository: RunRepository = obtainRunRepository(appContext, database)

    /** 1-tap [NrcLauncher] handing off audio sessions to Nike Run Club. */
    val nrcLauncher: NrcLauncher = obtainNrcLauncher(appContext)

    /** Hardware-backed `AndroidKeyStore` [ApiKeyVault] for Gemini API keys. */
    val apiKeyVault: ApiKeyVault = obtainApiKeyVault(appContext)

    /** Unified Running + Strength [CoachRepository] backed by Room and Gemini HTTPS. */
    val coachRepository: CoachRepository = obtainCoachRepository(database, apiKeyVault)

    /** Health Connect writer for completed strength workouts and optional watch HR samples. */
    val healthConnectStrengthGateway: HealthConnectStrengthGateway =
        obtainHealthConnectStrengthGateway(appContext)

    /** Offline-first [StrengthRepository] managing templates, live sessions, and sets. */
    val strengthRepository: StrengthRepository =
        obtainStrengthRepository(database, healthConnectStrengthGateway)

    /** Strength-only [StrengthHeartRateSource] streaming live Pixel Watch HR during active lifts. */
    val strengthHeartRateSource: StrengthHeartRateSource = obtainStrengthHeartRateSource(appContext)

    /** Wear Data Layer [StrengthCompanionGateway] syncing Strength timers and watch commands. */
    val strengthCompanionGateway: StrengthCompanionGateway = obtainStrengthCompanionGateway(appContext)

    /** Haptics-only [HapticCueEmitter] for rest and circuit interval buzzes (zero audio focus). */
    val hapticCueEmitter: HapticCueEmitter = obtainHapticCueEmitter(appContext)

    /** Bounded in-memory ring buffer storing redacted diagnostic events for bug reports. */
    val diagnosticLogBuffer: DiagnosticLogBuffer = obtainDiagnosticLogBuffer()

    /** Hardware-backed `AndroidKeyStore` [GitHubTokenVault] storing the feedback GitHub PAT. */
    val gitHubTokenVault: GitHubTokenVault = obtainGitHubTokenVault(appContext)

    /** Native GitHub REST API client filing in-app feedback issues and opt-in screenshots. */
    val gitHubFeedbackClient: GitHubFeedbackClient = obtainGitHubFeedbackClient(gitHubTokenVault)

    /** Firebase Auth session provider returning `null` safely when Firebase is unavailable. */
    val authSessionProvider: AuthSessionProvider = obtainAuthSessionProvider(appContext)

    /** Credential Manager + Firebase Auth gateway for optional Google Sign-In. */
    val cloudAuthGateway: CloudAuthGateway = obtainCloudAuthGateway(appContext)

    /** Offline-persistent Cloud Firestore store backing `/users/{uid}/...` backup replicas. */
    val cloudSyncStore: CloudSyncStore = obtainCloudSyncStore(appContext)

    /** Local-first replica engine synchronizing Room tables and non-secret DataStore settings. */
    val syncEngine: RoomFirestoreSyncEngine = obtainSyncEngine(
        appContext = appContext,
        database = database,
        settingsRepository = settingsRepository,
        cloudSyncStore = cloudSyncStore,
        authSessionProvider = authSessionProvider,
    )

    /**
     * Process-wide singleton holders ensuring shared DataStore, Room, keystore, and repository
     * instances across configuration changes or Activity recreations.
     */
    companion object {
        @Volatile
        private var cachedSettingsRepository: SettingsRepository? = null

        @Volatile
        private var cachedHealthConnectManager: HealthConnectManager? = null

        @Volatile
        private var cachedDatabase: FitDatabase? = null

        @Volatile
        private var cachedRunRepository: RunRepository? = null

        @Volatile
        private var cachedNrcLauncher: NrcLauncher? = null

        @Volatile
        private var cachedApiKeyVault: ApiKeyVault? = null

        @Volatile
        private var cachedCoachRepository: CoachRepository? = null

        @Volatile
        private var cachedHealthConnectStrengthGateway: HealthConnectStrengthGateway? = null

        @Volatile
        private var cachedStrengthRepository: StrengthRepository? = null

        @Volatile
        private var cachedStrengthHeartRateSource: StrengthHeartRateSource? = null

        @Volatile
        private var cachedStrengthCompanionGateway: StrengthCompanionGateway? = null

        @Volatile
        private var cachedHapticCueEmitter: HapticCueEmitter? = null

        @Volatile
        private var cachedDiagnosticLogBuffer: DiagnosticLogBuffer? = null

        @Volatile
        private var cachedGitHubTokenVault: GitHubTokenVault? = null

        @Volatile
        private var cachedGitHubFeedbackClient: GitHubFeedbackClient? = null

        @Volatile
        private var cachedAuthSessionProvider: AuthSessionProvider? = null

        @Volatile
        private var cachedCloudAuthGateway: CloudAuthGateway? = null

        @Volatile
        private var cachedCloudSyncStore: CloudSyncStore? = null

        @Volatile
        private var cachedSyncMetadataStore: SyncMetadataStore? = null

        @Volatile
        private var cachedSyncEngine: RoomFirestoreSyncEngine? = null

        /**
         * Returns the shared [SettingsRepository], creating the backing DataStore once per process.
         *
         * @param appContext Application-scoped [Context] used to open the DataStore file.
         */
        private fun obtainSettingsRepository(appContext: Context): SettingsRepository {
            return cachedSettingsRepository ?: synchronized(this) {
                cachedSettingsRepository ?: DataStoreSettingsRepository(
                    dataStore = DataStoreSettingsRepository.createDataStore(appContext),
                ).also { created ->
                    cachedSettingsRepository = created
                }
            }
        }

        /**
         * Returns the shared [HealthConnectManager] bound to [AndroidHealthConnectGateway].
         *
         * @param appContext Application-scoped [Context] used to query Health Connect SDK status.
         */
        private fun obtainHealthConnectManager(appContext: Context): HealthConnectManager {
            return cachedHealthConnectManager ?: synchronized(this) {
                cachedHealthConnectManager ?: HealthConnectManager(
                    gateway = AndroidHealthConnectGateway(appContext),
                ).also { created ->
                    cachedHealthConnectManager = created
                }
            }
        }

        /**
         * Returns the shared Room [FitDatabase] instance for the process.
         *
         * @param appContext Application-scoped [Context] used to open or create SQLite storage.
         */
        private fun obtainDatabase(appContext: Context): FitDatabase {
            return cachedDatabase ?: synchronized(this) {
                cachedDatabase ?: FitDatabase.getInstance(appContext).also { created ->
                    cachedDatabase = created
                }
            }
        }

        /**
         * Returns the shared [RunRepository] backed by [AndroidHealthConnectRunSource] and [FitDatabase].
         *
         * @param appContext Application-scoped [Context] used to query Health Connect records.
         * @param database Shared [FitDatabase] providing [FitDatabase.runAnnotationDao].
         */
        private fun obtainRunRepository(
            appContext: Context,
            database: FitDatabase,
        ): RunRepository {
            return cachedRunRepository ?: synchronized(this) {
                cachedRunRepository ?: OfflineFirstRunRepository(
                    runSource = AndroidHealthConnectRunSource(appContext),
                    annotationDao = database.runAnnotationDao(),
                ).also { created ->
                    cachedRunRepository = created
                }
            }
        }

        /**
         * Returns the shared [NrcLauncher] wired to [AndroidNrcIntentGateway].
         *
         * @param appContext Application-scoped [Context] used to resolve and start external intents.
         */
        private fun obtainNrcLauncher(appContext: Context): NrcLauncher {
            return cachedNrcLauncher ?: synchronized(this) {
                cachedNrcLauncher ?: NrcLauncher(
                    gateway = AndroidNrcIntentGateway(appContext),
                ).also { created ->
                    cachedNrcLauncher = created
                }
            }
        }

        /**
         * Returns the shared [ApiKeyVault] backed by [SecureApiKeyStore].
         *
         * @param appContext Application-scoped [Context] providing `noBackupFilesDir`.
         */
        private fun obtainApiKeyVault(appContext: Context): ApiKeyVault {
            return cachedApiKeyVault ?: synchronized(this) {
                cachedApiKeyVault ?: SecureApiKeyStore(appContext).also { created ->
                    cachedApiKeyVault = created
                }
            }
        }

        /**
         * Returns the shared [CoachRepository] wired to [FitDatabase.coachMessageDao],
         * [FitDatabase.coachingCueDao], and [GeminiCoachClient].
         *
         * @param database Shared [FitDatabase] persisting coach threads and coaching cues.
         * @param apiKeyVault Shared [ApiKeyVault] supplying the active Gemini API key.
         */
        private fun obtainCoachRepository(
            database: FitDatabase,
            apiKeyVault: ApiKeyVault,
        ): CoachRepository {
            return cachedCoachRepository ?: synchronized(this) {
                cachedCoachRepository ?: OfflineFirstCoachRepository(
                    coachMessageDao = database.coachMessageDao(),
                    geminiCoachClient = GeminiCoachClient(apiKeyVault = apiKeyVault),
                    coachingCueDao = database.coachingCueDao(),
                ).also { created ->
                    cachedCoachRepository = created
                }
            }
        }

        /**
         * Returns the shared [HealthConnectStrengthGateway] writing completed lifts and optional HR.
         *
         * @param appContext Application-scoped [Context] used for Health Connect strength writes.
         */
        private fun obtainHealthConnectStrengthGateway(appContext: Context): HealthConnectStrengthGateway {
            return cachedHealthConnectStrengthGateway ?: synchronized(this) {
                cachedHealthConnectStrengthGateway ?: AndroidHealthConnectStrengthGateway(appContext).also { created ->
                    cachedHealthConnectStrengthGateway = created
                }
            }
        }

        /**
         * Returns the shared [StrengthRepository] backed by [FitDatabase.strengthDao] and [healthConnectGateway].
         *
         * @param database Shared [FitDatabase] providing [FitDatabase.strengthDao].
         * @param healthConnectGateway Shared [HealthConnectStrengthGateway] writing completed lifts.
         */
        private fun obtainStrengthRepository(
            database: FitDatabase,
            healthConnectGateway: HealthConnectStrengthGateway,
        ): StrengthRepository {
            return cachedStrengthRepository ?: synchronized(this) {
                cachedStrengthRepository ?: OfflineFirstStrengthRepository(
                    strengthDao = database.strengthDao(),
                    healthConnectGateway = healthConnectGateway,
                ).also { created ->
                    cachedStrengthRepository = created
                }
            }
        }

        /**
         * Returns the shared strength-only [StrengthHeartRateSource] backed by Wearable `MessageClient`.
         *
         * @param appContext Application-scoped [Context] resolving Wearable Play Services clients.
         */
        private fun obtainStrengthHeartRateSource(appContext: Context): StrengthHeartRateSource {
            return cachedStrengthHeartRateSource ?: synchronized(this) {
                cachedStrengthHeartRateSource ?: WearableStrengthHeartRateSource(appContext).also { created ->
                    cachedStrengthHeartRateSource = created
                }
            }
        }

        /**
         * Returns the shared [StrengthCompanionGateway] syncing rest-timer snapshots to `:wear`.
         *
         * @param appContext Application-scoped [Context] resolving Wearable Play Services clients.
         */
        private fun obtainStrengthCompanionGateway(appContext: Context): StrengthCompanionGateway {
            return cachedStrengthCompanionGateway ?: synchronized(this) {
                cachedStrengthCompanionGateway ?: PlayServicesWearCompanionGateway(appContext).also { created ->
                    cachedStrengthCompanionGateway = created
                }
            }
        }

        /**
         * Returns the shared haptics-only [HapticCueEmitter] (strictly zero audio focus).
         *
         * @param appContext Application-scoped [Context] resolving the system vibrator.
         */
        private fun obtainHapticCueEmitter(appContext: Context): HapticCueEmitter {
            return cachedHapticCueEmitter ?: synchronized(this) {
                cachedHapticCueEmitter ?: AndroidVibrationCueEmitter(appContext).also { created ->
                    cachedHapticCueEmitter = created
                }
            }
        }

        /**
         * Returns the shared bounded in-memory [DiagnosticLogBuffer].
         */
        private fun obtainDiagnosticLogBuffer(): DiagnosticLogBuffer {
            return cachedDiagnosticLogBuffer ?: synchronized(this) {
                cachedDiagnosticLogBuffer ?: DiagnosticLogBuffer().also { created ->
                    cachedDiagnosticLogBuffer = created
                }
            }
        }

        /**
         * Returns the shared encrypted [GitHubTokenVault] backed by [SecureGitHubTokenStore].
         *
         * @param appContext Application-scoped [Context] providing `noBackupFilesDir`.
         */
        private fun obtainGitHubTokenVault(appContext: Context): GitHubTokenVault {
            return cachedGitHubTokenVault ?: synchronized(this) {
                cachedGitHubTokenVault ?: SecureGitHubTokenStore(appContext).also { created ->
                    cachedGitHubTokenVault = created
                }
            }
        }

        /**
         * Returns the shared native [GitHubFeedbackClient] wired to [tokenVault].
         *
         * @param tokenVault Hardware-backed [GitHubTokenVault] supplying the active PAT.
         */
        private fun obtainGitHubFeedbackClient(tokenVault: GitHubTokenVault): GitHubFeedbackClient {
            return cachedGitHubFeedbackClient ?: synchronized(this) {
                cachedGitHubFeedbackClient ?: GitHubFeedbackClient(tokenVault = tokenVault).also { created ->
                    cachedGitHubFeedbackClient = created
                }
            }
        }

        /**
         * Returns the shared [AuthSessionProvider] backed by [FirebaseAuthSessionProvider].
         *
         * @param appContext Application-scoped [Context] used to verify Firebase initialization.
         */
        private fun obtainAuthSessionProvider(appContext: Context): AuthSessionProvider {
            return cachedAuthSessionProvider ?: synchronized(this) {
                cachedAuthSessionProvider ?: FirebaseAuthSessionProvider(appContext).also { created ->
                    cachedAuthSessionProvider = created
                }
            }
        }

        /**
         * Returns the shared [CloudAuthGateway] backed by [FirebaseGoogleAuthGateway].
         *
         * @param appContext Application-scoped [Context] used for Firebase and runtime web client ID lookup.
         */
        private fun obtainCloudAuthGateway(appContext: Context): CloudAuthGateway {
            return cachedCloudAuthGateway ?: synchronized(this) {
                cachedCloudAuthGateway ?: FirebaseGoogleAuthGateway(appContext).also { created ->
                    cachedCloudAuthGateway = created
                }
            }
        }

        /**
         * Returns the shared [CloudSyncStore] backed by [FirestoreCloudSyncStore].
         *
         * @param appContext Application-scoped [Context] used to verify Firebase initialization.
         */
        private fun obtainCloudSyncStore(appContext: Context): CloudSyncStore {
            return cachedCloudSyncStore ?: synchronized(this) {
                cachedCloudSyncStore ?: FirestoreCloudSyncStore(appContext).also { created ->
                    cachedCloudSyncStore = created
                }
            }
        }

        /**
         * Returns the shared [SyncMetadataStore] backed by Preferences DataStore.
         *
         * @param appContext Application-scoped [Context] used to locate `fit_sync_metadata`.
         */
        private fun obtainSyncMetadataStore(appContext: Context): SyncMetadataStore {
            return cachedSyncMetadataStore ?: synchronized(this) {
                cachedSyncMetadataStore ?: DataStoreSyncMetadataStore(
                    dataStore = DataStoreSyncMetadataStore.createDataStore(appContext),
                ).also { created ->
                    cachedSyncMetadataStore = created
                }
            }
        }

        /**
         * Returns the shared [RoomFirestoreSyncEngine] wired to Room, DataStore, and Firestore.
         */
        private fun obtainSyncEngine(
            appContext: Context,
            database: FitDatabase,
            settingsRepository: SettingsRepository,
            cloudSyncStore: CloudSyncStore,
            authSessionProvider: AuthSessionProvider,
        ): RoomFirestoreSyncEngine {
            return cachedSyncEngine ?: synchronized(this) {
                cachedSyncEngine ?: RoomFirestoreSyncEngine(
                    database = database,
                    settingsRepository = settingsRepository,
                    cloudSyncStore = cloudSyncStore,
                    authSessionProvider = authSessionProvider,
                    isCloudAvailable = { isFirebaseInitialized(appContext) },
                    syncMetadataStore = obtainSyncMetadataStore(appContext),
                ).also { created ->
                    cachedSyncEngine = created
                }
            }
        }
    }
}
