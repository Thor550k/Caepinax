package com.caelivern.caepinax.core.waypoints.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.caelivern.caepinax.core.trails.data.local.TrackPointEntity
import com.caelivern.caepinax.core.trails.data.local.TrailDao
import com.caelivern.caepinax.core.trails.data.local.TrailSessionEntity

/**
 * Caepinax local Room database for personal waypoints and user-initiated foreground trails.
 *
 * - Strictly offline & local-only (excluded from cloud backup / device transfer rules).
 * - Exported schema JSON committed under app/schemas/ for migration verification.
 * - Destructive migrations are intentionally forbidden so user data is never wiped.
 */
@Database(
    entities = [
        WaypointEntity::class,
        TrailSessionEntity::class,
        TrackPointEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class CaepinaxDatabase : RoomDatabase() {
    abstract fun waypointDao(): WaypointDao
    abstract fun trailDao(): TrailDao

    companion object {
        const val DB_NAME = "caepinax_waypoints.db"

        /**
         * Non-destructive migration 1 -> 2 adding local foreground-only trail recording tables.
         * Leaves existing `waypoints` table and rows completely untouched.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trail_sessions` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `started_at_ms` INTEGER NOT NULL,
                        `updated_at_ms` INTEGER NOT NULL,
                        `ended_at_ms` INTEGER,
                        `active_duration_ms` INTEGER NOT NULL,
                        `distance_meters` REAL NOT NULL,
                        `point_count` INTEGER NOT NULL,
                        `segment_count` INTEGER NOT NULL,
                        `elevation_gain_meters` REAL,
                        `min_altitude_meters` REAL,
                        `max_altitude_meters` REAL,
                        `last_boot_count` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trail_sessions_updated_at_ms` ON `trail_sessions` (`updated_at_ms`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trail_sessions_status` ON `trail_sessions` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trail_sessions_started_at_ms` ON `trail_sessions` (`started_at_ms`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trail_points` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `trail_id` TEXT NOT NULL,
                        `sequence_index` INTEGER NOT NULL,
                        `segment_index` INTEGER NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `altitude_meters` REAL,
                        `accuracy_meters` REAL,
                        `speed_mps` REAL,
                        `bearing_deg` REAL,
                        `elapsed_realtime_nanos` INTEGER NOT NULL,
                        `boot_count` INTEGER NOT NULL,
                        `recorded_at_ms` INTEGER NOT NULL,
                        FOREIGN KEY(`trail_id`) REFERENCES `trail_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_trail_points_trail_id_sequence_index` ON `trail_points` (`trail_id`, `sequence_index`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trail_points_trail_id` ON `trail_points` (`trail_id`)")
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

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
