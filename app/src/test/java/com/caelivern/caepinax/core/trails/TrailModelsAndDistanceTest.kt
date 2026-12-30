package com.caelivern.caepinax.core.trails

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.map.MapOverlayMapper
import com.caelivern.caepinax.core.navigation.GeodesicMath
import com.caelivern.caepinax.core.trails.engine.TrailDistanceCalculator
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.core.trails.model.TrailValidationConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailModelsAndDistanceTest {

    private fun pt(
        seq: Int,
        seg: Int,
        lat: Double,
        lon: Double,
        alt: Double? = null,
        elapsedNs: Long = (seq + 1) * 5_000_000_000L
    ) = TrackPoint(
        trailId = "t1",
        sequenceIndex = seq,
        segmentIndex = seg,
        point = GeoPoint(lat, lon),
        altitudeMeters = alt,
        accuracyMeters = 5f,
        speedMps = 1.5f,
        bearingDeg = 0f,
        elapsedRealtimeNanos = elapsedNs,
        bootCount = 1,
        recordedAtEpochMs = 1_700_000_000_000L + seq * 5_000L
    )

    @Test
    fun distanceNeverBridgesAcrossSeparateSegments() {
        val p0 = pt(0, 0, 37.0, -122.0)
        val p1 = pt(1, 0, 37.001, -122.0)
        // Large gap (different segment) — e.g. user drove elsewhere while paused.
        val p2 = pt(2, 1, 38.0, -122.0)
        val p3 = pt(3, 1, 38.001, -122.0)

        val metrics = TrailDistanceCalculator.compute(listOf(p0, p1, p2, p3))
        val expected = GeodesicMath.distanceMeters(p0.point, p1.point) +
            GeodesicMath.distanceMeters(p2.point, p3.point)

        assertEquals(expected, metrics.distanceMeters, 0.01)
        assertEquals(4, metrics.pointCount)
        assertEquals(2, metrics.segmentCount)

        // Overlay mapper must keep segments disconnected and never bridge them.
        val session = TrailSession(
            id = "t1",
            name = "Split Trail",
            status = TrailSessionStatus.COMPLETED,
            startedAtEpochMs = 1000L,
            updatedAtEpochMs = 2000L
        )
        val overlay = MapOverlayMapper.toTrailOverlay(
            TrailDetail(session, listOf(p0, p1, p2, p3)),
            isActiveRecording = false
        )
        assertEquals(2, overlay.segments.size)
        assertEquals(2, overlay.segments[0].size)
        assertEquals(2, overlay.segments[1].size)
    }

    @Test
    fun elevationGainUsesHysteresisAndReturnsNullWhenInsufficientAltitude() {
        // No altitudes at all -> strictly null (never fabricated 0.0).
        val noAlt = TrailDistanceCalculator.compute(
            listOf(pt(0, 0, 37.0, -122.0, null), pt(1, 0, 37.001, -122.0, null))
        )
        assertNull(noAlt.elevationGainMeters)
        assertNull(noAlt.minAltitudeMeters)
        assertNull(noAlt.maxAltitudeMeters)

        // Climb 10m -> jitter 1m -> climb 5m -> pause/new segment jump +100m (NOT bridged!)
        val points = listOf(
            pt(0, 0, 37.0, -122.0, 100.0),
            pt(1, 0, 37.0005, -122.0, 110.0),
            pt(2, 0, 37.001, -122.0, 111.0), // below 2m step
            pt(3, 0, 37.0015, -122.0, 115.0), // +5m from 110m anchor
            pt(4, 1, 37.002, -122.0, 215.0), // new segment: ignored for gain
            pt(5, 1, 37.0025, -122.0, 220.0) // +5m within segment 1
        )
        val m = TrailDistanceCalculator.compute(points, minElevationStepMeters = 2.0)
        assertNotNull(m.elevationGainMeters)
        assertEquals(20.0, m.elevationGainMeters!!, 0.001)
        assertEquals(100.0, m.minAltitudeMeters!!, 0.001)
        assertEquals(220.0, m.maxAltitudeMeters!!, 0.001)
    }

    @Test
    fun durationFormattingAndNameSanitizationHandleEdgeCases() {
        assertEquals("00:00", TrailDistanceCalculator.formatDuration(-5000L))
        assertEquals("01:05", TrailDistanceCalculator.formatDuration(65_000L))
        assertEquals("02:03:04", TrailDistanceCalculator.formatDuration((2 * 3600 + 3 * 60 + 4) * 1000L))

        val autoName = TrailValidationConstants.sanitizeTrailName("   ", 0L)
        assertTrue(autoName.startsWith("Trail 1970-01-01"))
        assertEquals(
            TrailValidationConstants.TRAIL_NAME_MAX_LENGTH,
            TrailValidationConstants.sanitizeTrailName("A".repeat(200), 0L).length
        )
        assertEquals("Ridge Loop", TrailValidationConstants.sanitizeTrailName("  Ridge   Loop  ", 0L))
    }

    @Test
    fun boundsOrNullComputesAccurateBox() {
        val detail = TrailDetail(
            session = TrailSession("t1", "Box", status = TrailSessionStatus.COMPLETED, startedAtEpochMs = 0L, updatedAtEpochMs = 0L),
            points = listOf(pt(0, 0, 37.1, -122.3), pt(1, 0, 37.4, -121.9))
        )
        val bounds = detail.boundsOrNull()
        assertNotNull(bounds)
        assertEquals(37.1, bounds!!.minLat, 0.0001)
        assertEquals(37.4, bounds.maxLat, 0.0001)
        assertEquals(-122.3, bounds.minLon, 0.0001)
        assertEquals(-121.9, bounds.maxLon, 0.0001)
    }
}
