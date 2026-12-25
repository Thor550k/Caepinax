package com.caelivern.caepinax.core.waypoints.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * Caepinax local Room database for personal waypoints.
 *
 * - Strictly offline & local-only (excluded from cloud backup / device transfer rules).
 * - Exported schema JSON committed under app/schemas/ for migration verification.
 * - Destructive migrations are intentionally forbidden so user waypoints are never wiped.
 */
@Database(
    entities = [WaypointEntity::class],
    version = 1,
    exportSchema = true
)
abstract class CaepinaxDatabase : RoomDatabase() {
    abstract fun waypointDao(): WaypointDao

    companion object {
        const val DB_NAME = "caepinax_waypoints.db"

        val MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile
        private var instance: CaepinaxDatabase? = null

        fun getInstance(context: Context): CaepinaxDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CaepinaxDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(*MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
