package com.caelivern.caepinax

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.trails.data.RoomTrailRepository
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomTrailPersistenceAndMigrationTest {

    private lateinit var context: Context
    private lateinit var db: CaepinaxDatabase
    private lateinit var repo: RoomTrailRepository

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CaepinaxDatabase::class.java
    )

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java).build()
        repo = RoomTrailRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun exportedSchemaVersion2CreatesCleanly() {
        val dbName = "schema_v2_${UUID.randomUUID()}.db"
        try {
            val sqlite = migrationHelper.createDatabase(dbName, 2)
            sqlite.query("SELECT COUNT(*) FROM trail_sessions").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            sqlite.query("SELECT COUNT(*) FROM trail_points").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            sqlite.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migration1To2PreservesWaypointsAndCreatesTrailTables() {
        val dbName = "mig_1_2_${UUID.randomUUID()}.db"
        try {
            val v1 = migrationHelper.createDatabase(dbName, 1)
            v1.execSQL(
                """
                INSERT INTO waypoints (
                    id, name, description, notes, latitude, longitude,
                    altitude_meters, horizontal_accuracy_meters, provenance,
                    created_at_ms, updated_at_ms, color_id, icon_id, collection, is_favorite
                ) VALUES (
                    'wp-keep-1', 'Basecamp', 'Preserved across migration', '',
                    37.8651, -119.5383, 2100.0, 4.5, 'GPS_CAPTURED',
                    1000, 1000, 'HORIZON_BLUE', 'CAMPSITE', 'Sierra', 1
                )
                """.trimIndent()
            )
            v1.close()

            val v2 = migrationHelper.runMigrationsAndValidate(
                dbName,
                2,
                true,
                CaepinaxDatabase.MIGRATION_1_2
            )
            v2.query("SELECT id, name FROM waypoints").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("wp-keep-1", c.getString(0))
                assertEquals("Basecamp", c.getString(1))
            }
            v2.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun interruptedSessionsRecoverWithoutResumingAndDeleteCascades() = runBlocking {
        val dbName = "trail_reopen_${UUID.randomUUID()}.db"
        try {
            val db1 = Room.databaseBuilder(context, CaepinaxDatabase::class.java, dbName)
                .addMigrations(*CaepinaxDatabase.MIGRATIONS)
                .build()
            val repo1 = RoomTrailRepository(db1)
            val session = TrailSession(
                id = "t-active",
                name = "Canyon Walk",
                status = TrailSessionStatus.RECORDING,
                startedAtEpochMs = 1000L,
                updatedAtEpochMs = 2000L,
                activeDurationMs = 15_000L,
                pointCount = 1,
                segmentCount = 1
            )
            val pt = TrackPoint(
                trailId = "t-active",
                sequenceIndex = 0,
                segmentIndex = 0,
                point = GeoPoint(37.5, -122.0),
                altitudeMeters = 200.0,
                accuracyMeters = 5f,
                speedMps = 1.2f,
                bearingDeg = 90f,
                elapsedRealtimeNanos = 10_000_000_000L,
                bootCount = 1,
                recordedAtEpochMs = 1500L
            )
            repo1.createSession(session)
            repo1.appendPointAndUpdateSession(pt, session)
            db1.close()

            val db2 = Room.databaseBuilder(context, CaepinaxDatabase::class.java, dbName)
                .addMigrations(*CaepinaxDatabase.MIGRATIONS)
                .build()
            val repo2 = RoomTrailRepository(db2)
            assertEquals(1, repo2.recoverInterruptedSessions(nowMs = 9000L))
            val recovered = repo2.getTrailDetail("t-active")
            assertNotNull(recovered)
            assertEquals(TrailSessionStatus.INTERRUPTED, recovered!!.session.status)
            assertEquals(1, recovered.points.size)

            assertTrue(repo2.deleteTrail("t-active"))
            assertNull(repo2.getTrailDetail("t-active"))
            assertEquals(0, repo2.observeSessions().first().size)
            db2.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
