package com.caelivern.caepinax.core.waypoints

import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_COLLECTION_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_NAME_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointValidationResult
import com.caelivern.caepinax.core.waypoints.model.WaypointValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaypointModelAndValidationTest {

    @Test
    fun validateDraftAcceptsValidGpsAndManualWaypointsAndSanitizesText() {
        val result = WaypointValidator.validateDraft(
            id = "  wp-1  ",
            rawName = "  Sierra Camp  ",
            rawDescription = "  Ridge shelf  ",
            rawNotes = "  Flat ground  ",
            latitude = 37.8651,
            longitude = -119.5383,
            altitudeMeters = 2400.5,
            horizontalAccuracyMeters = 6.2f,
            provenance = WaypointProvenance.GPS_CAPTURED,
            createdAtEpochMs = 1000L,
            updatedAtEpochMs = 900L, // clamped up to createdAt
            color = WaypointColor.ALPINE_PINE,
            icon = WaypointIcon.CAMPSITE,
            rawCollection = "  Summer Trips  ",
            isFavorite = true
        )

        assertTrue(result is WaypointValidationResult.Valid)
        val wp = (result as WaypointValidationResult.Valid).waypoint
        assertEquals("wp-1", wp.id)
        assertEquals("Sierra Camp", wp.name)
        assertEquals("Ridge shelf", wp.description)
        assertEquals("Flat ground", wp.notes)
        assertEquals("Summer Trips", wp.collection)
        assertEquals(1000L, wp.updatedAtEpochMs)
        assertEquals(WaypointProvenance.GPS_CAPTURED, wp.provenance)
        assertEquals(WaypointColor.ALPINE_PINE, wp.color)
        assertEquals(WaypointIcon.CAMPSITE, wp.icon)
        assertTrue(wp.isFavorite)
    }

    @Test
    fun validateDraftRejectsBlankNameAndInvalidCoordinatesAndNonFiniteNumbers() {
        val blankName = WaypointValidator.validateDraft(
            id = "wp-2",
            rawName = "   ",
            latitude = 10.0,
            longitude = 20.0,
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 100L
        )
        assertTrue(blankName is WaypointValidationResult.Invalid)

        val outOfRangeLat = WaypointValidator.validateDraft(
            id = "wp-3",
            rawName = "Bad Lat",
            latitude = 90.001,
            longitude = 0.0,
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 100L
        )
        assertTrue(outOfRangeLat is WaypointValidationResult.Invalid)

        val nanLon = WaypointValidator.validateDraft(
            id = "wp-4",
            rawName = "NaN Lon",
            latitude = 0.0,
            longitude = Double.NaN,
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 100L
        )
        assertTrue(nanLon is WaypointValidationResult.Invalid)

        val infAlt = WaypointValidator.validateDraft(
            id = "wp-5",
            rawName = "Inf Alt",
            latitude = 0.0,
            longitude = 0.0,
            altitudeMeters = Double.POSITIVE_INFINITY,
            provenance = WaypointProvenance.GPS_CAPTURED,
            createdAtEpochMs = 100L
        )
        assertTrue(infAlt is WaypointValidationResult.Invalid)

        val badAccuracy = WaypointValidator.validateDraft(
            id = "wp-6",
            rawName = "Bad Acc",
            latitude = 0.0,
            longitude = 0.0,
            horizontalAccuracyMeters = 0f,
            provenance = WaypointProvenance.GPS_CAPTURED,
            createdAtEpochMs = 100L
        )
        assertTrue(badAccuracy is WaypointValidationResult.Invalid)
    }

    @Test
    fun sanitizeCollectionConvertsBlankToNullAndClampsLength() {
        assertNull(WaypointValidator.sanitizeCollection(null))
        assertNull(WaypointValidator.sanitizeCollection("   "))
        val long = "A".repeat(WAYPOINT_COLLECTION_MAX_LENGTH + 20)
        assertEquals(WAYPOINT_COLLECTION_MAX_LENGTH, WaypointValidator.sanitizeCollection(long)?.length)
    }

    @Test
    fun buildDuplicateNameStaysWithinMaxLength() {
        assertEquals("Trailhead (Copy)", WaypointValidator.buildDuplicateName("Trailhead"))
        val long = "X".repeat(WAYPOINT_NAME_MAX_LENGTH)
        val dup = WaypointValidator.buildDuplicateName(long)
        assertEquals(WAYPOINT_NAME_MAX_LENGTH, dup.length)
        assertTrue(dup.endsWith(" (Copy)"))
    }

    @Test
    fun waypointIconHasTwelveRequiredMarkerTypesAndEnumsFallbackSafely() {
        assertEquals(12, WaypointIcon.entries.size)
        assertEquals(WaypointIcon.GENERAL, WaypointIcon.fromStoredName("UNKNOWN"))
        assertEquals(WaypointColor.HORIZON_BLUE, WaypointColor.fromStoredName("UNKNOWN"))
        assertEquals(WaypointProvenance.MANUAL_ENTRY, WaypointProvenance.fromStoredName("UNKNOWN"))
    }
}
