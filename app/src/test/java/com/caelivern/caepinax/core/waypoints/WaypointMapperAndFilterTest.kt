package com.caelivern.caepinax.core.waypoints

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.waypoints.data.local.WaypointEntity
import com.caelivern.caepinax.core.waypoints.data.local.toDomainOrNull
import com.caelivern.caepinax.core.waypoints.data.local.toEntity
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointFilter
import com.caelivern.caepinax.core.waypoints.model.WaypointFilterEngine
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointSortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WaypointMapperAndFilterTest {

    private fun sample(
        id: String,
        name: String,
        lat: Double = 37.0,
        lon: Double = -120.0,
        desc: String = "",
        notes: String = "",
        collection: String? = null,
        icon: WaypointIcon = WaypointIcon.GENERAL,
        fav: Boolean = false,
        created: Long = 1000L,
        updated: Long = 1000L
    ) = Waypoint(
        id = id,
        name = name,
        description = desc,
        notes = notes,
        point = GeoPoint(lat, lon),
        altitudeMeters = 500.0,
        horizontalAccuracyMeters = 8f,
        provenance = WaypointProvenance.GPS_CAPTURED,
        createdAtEpochMs = created,
        updatedAtEpochMs = updated,
        color = WaypointColor.HORIZON_BLUE,
        icon = icon,
        collection = collection,
        isFavorite = fav
    )

    @Test
    fun entityRoundTripPreservesAllFields() {
        val original = sample(
            id = "uuid-abc",
            name = "Basecamp",
            lat = -33.8688,
            lon = 151.2093,
            desc = "Shelter",
            notes = "Bring extra stove fuel",
            collection = "Australia",
            icon = WaypointIcon.CAMPSITE,
            fav = true,
            created = 100L,
            updated = 250L
        )
        val restored = original.toEntity().toDomainOrNull()
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun corruptedDatabaseRowReturnsNullInsteadOfCrashing() {
        val badLat = WaypointEntity(
            id = "bad-1", name = "Corrupt", description = "", notes = "",
            latitude = Double.NaN, longitude = 0.0, altitudeMeters = null,
            horizontalAccuracyMeters = null, provenance = "GPS_CAPTURED",
            createdAtEpochMs = 1L, updatedAtEpochMs = 1L, colorId = "HORIZON_BLUE",
            iconId = "GENERAL", collection = null, isFavorite = false
        )
        assertNull(badLat.toDomainOrNull())

        val badName = badLat.copy(id = "bad-2", latitude = 10.0, name = "   ")
        assertNull(badName.toDomainOrNull())

        val badAltSanitized = badLat.copy(
            id = "san-1",
            latitude = 10.0,
            altitudeMeters = Double.POSITIVE_INFINITY,
            horizontalAccuracyMeters = -2f
        ).toDomainOrNull()
        assertNotNull(badAltSanitized)
        assertNull(badAltSanitized?.altitudeMeters)
        assertNull(badAltSanitized?.horizontalAccuracyMeters)
    }

    @Test
    fun filterEngineSearchesFiltersAndSortsWithDuplicateNames() {
        val items = listOf(
            sample("1", "Water Cache", lat = 37.01, lon = -120.0, notes = "filter creek", collection = "PCT", icon = WaypointIcon.WATER_SOURCE, fav = false, created = 100L, updated = 400L),
            sample("2", "Water Cache", lat = 37.50, lon = -120.0, desc = "north fork", collection = "Sierra", icon = WaypointIcon.WATER_SOURCE, fav = true, created = 300L, updated = 200L),
            sample("3", "Home Base", lat = 37.001, lon = -120.0, collection = "Personal", icon = WaypointIcon.HOME, fav = true, created = 200L, updated = 300L)
        )

        assertEquals(
            listOf("1"),
            WaypointFilterEngine.apply(items, WaypointFilter(searchQuery = "creek")).map { it.id }
        )
        assertEquals(
            listOf("3", "2"),
            WaypointFilterEngine.apply(items, WaypointFilter(favoritesOnly = true, sortOrder = WaypointSortOrder.UPDATED_DESC)).map { it.id }
        )
        assertEquals(
            listOf("2"),
            WaypointFilterEngine.apply(items, WaypointFilter(collection = "sierra")).map { it.id }
        )
        assertEquals(
            listOf("3", "1", "2"),
            WaypointFilterEngine.apply(items, WaypointFilter(sortOrder = WaypointSortOrder.NAME_ASC)).map { it.id }
        )
        assertEquals(
            listOf("3", "1", "2"),
            WaypointFilterEngine.apply(
                items,
                WaypointFilter(sortOrder = WaypointSortOrder.DISTANCE_ASC),
                referencePoint = GeoPoint(37.0, -120.0)
            ).map { it.id }
        )
        assertEquals(
            listOf("3", "2", "1"),
            WaypointFilterEngine.apply(items, WaypointFilter(sortOrder = WaypointSortOrder.FAVORITES_FIRST)).map { it.id }
        )
    }
}
