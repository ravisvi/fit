package com.ravi.fit.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local Room database persisting offline-first training metadata for the Fit Pixel phone app.
 */
@Database(
    entities = [RunAnnotationEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class FitDatabase : RoomDatabase() {
    /**
     * Provides the [RunAnnotationDao] for reading and writing run tags and qualitative notes.
     */
    abstract fun runAnnotationDao(): RunAnnotationDao

    /**
     * Process-wide singleton holder for [FitDatabase].
     */
    companion object {
        /** SQLite database filename stored inside the application's private databases directory. */
        const val DATABASE_NAME: String = "fit_database.db"

        @Volatile
        private var cachedInstance: FitDatabase? = null

        /**
         * Returns the process-wide [FitDatabase] instance, building it lazily on first access.
         *
         * @param context Android [Context] from which the application context is resolved.
         */
        fun getInstance(context: Context): FitDatabase {
            return cachedInstance ?: synchronized(this) {
                cachedInstance ?: buildDatabase(context).also { created ->
                    cachedInstance = created
                }
            }
        }

        /**
         * Constructs the disk-backed [FitDatabase] bound to the application context.
         *
         * @param context Android [Context] used to locate the database directory.
         */
        private fun buildDatabase(context: Context): FitDatabase {
            val appContext = context.applicationContext ?: context
            return Room.databaseBuilder(
                appContext,
                FitDatabase::class.java,
                DATABASE_NAME,
            ).build()
        }
    }
}
