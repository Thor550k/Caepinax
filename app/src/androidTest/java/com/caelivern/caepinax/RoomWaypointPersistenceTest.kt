package com.caelivern.caepinax

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomWaypointPersistenceTest {

    private lateinit var context: Context
    private lateinit var db: CaepinaxDatabase
    private lateinit var repository: RoomWaypointRepository

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CaepinaxDatabase::class.java
    )

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java).build()
        repository = RoomWaypointRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waypoint(
        id: String = UUID.randomUUID().toString(),
        name: String = "Ridge Camp",
        lat: Double = 37.8651,
        lon: Double = -119.5383,
        collection: String? = "Sierra",
        fav: Boolean = false,
        ts: Long = 1000L
    ) = Waypoint(
        id = id,
        name = name,
        description = "Granite overlook",
        notes = "Exposed to wind",
        point = GeoPoint(lat, lon),
        altitudeMeters = 2450.0,
        horizontalAccuracyMeters = 5.5f,
        provenance = WaypointProvenance.GPS_CAPTURED,
        createdAtEpochMs = ts,
        updatedAtEpochMs = ts,
        color = WaypointColor.HORIZON_BLUE,
        icon = WaypointIcon.CAMPSITE,
        collection = collection,
        isFavorite = fav
    )

    @Test
    fun exportedSchemaVersion1CreatesCleanly() {
        val dbName = "schema_check_${UUID.randomUUID()}.db"
        try {
            val sqliteDb = migrationHelper.createDatabase(dbName, 1)
            sqliteDb.query("SELECT COUNT(*) FROM waypoints").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            sqliteDb.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun crudDuplicateDeleteRestoreAndFavoriteWorkReactively() = runBlocking {
        val wp = waypoint(id = "wp-orig", name = "Alpine Lake", collection = "Backcountry", ts = 1000L)
        repository.save(wp)
        assertEquals(listOf("wp-orig"), repository.observeWaypoints().first().map { it.id })
        assertEquals(listOf("Backcountry"), repository.observeCollections().first())

        val updated = wp.copy(name = "Alpine Lake North", updatedAtEpochMs = 2000L)
        repository.save(updated)
        assertEquals("Alpine Lake North", repository.getById("wp-orig")?.name)

        assertTrue(repository.setFavorite("wp-orig", true, nowMs = 2500L))
        assertTrue(repository.observeWaypoint("wp-orig").first()?.isFavorite == true)

        val copy = repository.duplicate("wp-orig", nowMs = 3000L)
        assertNotNull(copy)
        assertNotEquals("wp-orig", copy?.id)
        assertEquals("Alpine Lake North (Copy)", copy?.name)
        assertEquals(2, repository.observeWaypoints().first().size)

        val deleted = repository.delete("wp-orig")
        assertNotNull(deleted)
        assertNull(repository.getById("wp-orig"))
        assertEquals(1, repository.observeWaypoints().first().size)

        repository.restore(requireNotNull(deleted))
        assertNotNull(repository.getById("wp-orig"))
        assertEquals(2, repository.observeWaypoints().first().size)
    }

    @Test
    fun rapidInsertsAndDuplicateNamesPersistAcrossDatabaseReopen() = runBlocking {
        val fileDbName = "reopen_test_${UUID.randomUUID()}.db"
        try {
            val db1 = Room.databaseBuilder(context, CaepinaxDatabase::class.java, fileDbName).build()
            val repo1 = RoomWaypointRepository(db1)
            repeat(20) { i ->
                repo1.save(waypoint(name = "Trailhead", lat = 37.0 + i * 0.01, ts = 1000L + i))
            }
            assertEquals(20, repo1.observeWaypoints().first().size)
            db1.close()

            val db2 = Room.databaseBuilder(context, CaepinaxDatabase::class.java, fileDbName).build()
            val repo2 = RoomWaypointRepository(db2)
            val loaded = repo2.observeWaypoints().first()
            assertEquals(20, loaded.size)
            assertEquals(20, loaded.map { it.id }.toSet().size)
            assertTrue(loaded.all { it.name == "Trailhead" })
            db2.close()
        } finally {
            context.deleteDatabase(fileDbName)
        }
    }
}
