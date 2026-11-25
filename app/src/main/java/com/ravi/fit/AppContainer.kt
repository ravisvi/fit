package com.ravi.fit

import android.content.Context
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

/**
 * Lightweight manual dependency container providing process-safe repositories, databases,
 * and external app coordinators for the single-module Fit Pixel phone application.
 *
 * @param context Android [Context] from which the application context is resolved.
 * @property settingsRepository Reactive DataStore-backed [SettingsRepository] for user preferences.
 * @property healthConnectManager Coordinator for Health Connect availability and runtime permissions.
 * @property database Local Room [FitDatabase] persisting offline-first training metadata.
 * @property runRepository Offline-first [RunRepository] combining Health Connect telemetry and Room annotations.
 * @property nrcLauncher 1-tap [NrcLauncher] handing off audio sessions to Nike Run Club.
 */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext ?: context

    /** Reactive DataStore-backed [SettingsRepository] for user preferences. */
    val settingsRepository: SettingsRepository = obtainSettingsRepository(appContext)

    /** Coordinator for Health Connect availability and runtime permissions. */
    val healthConnectManager: HealthConnectManager = obtainHealthConnectManager(appContext)

    /** Local Room [FitDatabase] persisting offline-first training metadata. */
    val database: FitDatabase = obtainDatabase(appContext)

    /** Offline-first [RunRepository] combining Health Connect telemetry and Room annotations. */
    val runRepository: RunRepository = obtainRunRepository(appContext, database)

    /** 1-tap [NrcLauncher] handing off audio sessions to Nike Run Club. */
    val nrcLauncher: NrcLauncher = obtainNrcLauncher(appContext)

    /**
     * Process-wide singleton holders ensuring shared DataStore, Room, and repository instances
     * across configuration changes or Activity recreations.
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

        /**
         * Returns the shared [SettingsRepository], creating the backing DataStore once per process.
         *
         * @param appContext Application-scoped [Context] used to open the DataStore file.
         * @return Process-shared [SettingsRepository] instance.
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
         * @return Process-shared [HealthConnectManager] instance.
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
         * @return Process-shared [FitDatabase] instance.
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
         * @return Process-shared [RunRepository] instance.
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
         * @return Process-shared [NrcLauncher] instance.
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
    }
}
