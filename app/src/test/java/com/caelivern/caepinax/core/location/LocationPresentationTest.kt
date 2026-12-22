package com.caelivern.caepinax.core.location

import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationPresentationTest {
    private fun sample(speed: Float? = 1.5f, bearing: Float? = 90f, accuracy: Float? = 4f) = GnssFixSample(
        GeoPoint(37.8651, -119.53833), accuracy, 1205.0, speed, bearing, null, 1L, 1, "gps", true
    )

    private val live = LocationState.LiveFix(sample(), 500L, SatelliteTelemetry(8, 20, 1L))
    private val stale = LocationState.LastKnown(sample(), 120_000L, StaleReason.AGE_EXCEEDED, false)

    @Test fun liveLabelContainsLiveAndAccuracy() {
        val p = LocationPresentation.status(live, UnitSystem.METRIC)
        assertEquals("Live GPS · ±4 m", p.label)
        assertEquals(StatusTone.LIVE, p.tone)
    }

    @Test fun onlyLiveFixUsesLiveTone() {
        val states = listOf<LocationState>(
            LocationState.DegradedFix(sample(), 0, DegradedReason.LOW_ACCURACY, null),
            stale,
            LocationState.Acquiring(true, null, null),
            LocationState.Unavailable(UnavailableReason.LOCATION_SERVICES_DISABLED, null),
            LocationState.PermissionDenied(true, null)
        )
        for (s in states) {
            assertTrue(LocationPresentation.status(s, UnitSystem.METRIC).tone != StatusTone.LIVE)
            assertTrue(!LocationPresentation.status(s, UnitSystem.METRIC).label.startsWith("Live"))
        }
    }

    @Test fun staleLabelsNeverSayLive() {
        assertEquals("Stale · 2m ago", LocationPresentation.status(stale, UnitSystem.METRIC).label)
        val boot = LocationState.LastKnown(sample(), null, StaleReason.REBOOT_DETECTED, true)
        assertEquals("Stale · earlier session", LocationPresentation.status(boot, UnitSystem.METRIC).label)
        val anomaly = LocationState.LastKnown(sample(), null, StaleReason.CLOCK_ANOMALY, false)
        assertEquals("Stale · age unknown", LocationPresentation.status(anomaly, UnitSystem.METRIC).label)
    }

    @Test fun imperialAccuracyUsesFeet() {
        assertEquals("Live GPS · ±13 ft", LocationPresentation.status(live, UnitSystem.IMPERIAL).label)
    }

    @Test fun degradedUnknownAccuracyIsExplicit() {
        val d = LocationState.DegradedFix(sample(accuracy = null), 0, DegradedReason.LOW_ACCURACY, null)
        assertEquals("Weak GPS · accuracy unknown", LocationPresentation.status(d, UnitSystem.METRIC).label)
    }

    @Test fun acquiringShowsSatellitesWhenKnown() {
        val a = LocationState.Acquiring(true, null, SatelliteTelemetry(3, 12, 1L))
        assertEquals("Acquiring GPS… · 3/12 sats", LocationPresentation.status(a, UnitSystem.METRIC).label)
    }

    @Test fun telemetryForLiveFixShowsAllKnownValues() {
        val v = LocationPresentation.telemetry(live, UnitSystem.METRIC, CoordinateFormat.DD)
        assertEquals("37.86510° N, 119.53833° W", v.coordinate)
        assertEquals("Live", v.qualifier)
        assertEquals("±4 m", v.accuracy)
        assertEquals("1,205 m", v.altitude)
        assertEquals("5.4 km/h", v.speed)
        assertEquals("090° E", v.course)
        assertEquals("8 used / 20 in view", v.satellites)
    }

    @Test fun telemetryForStaleHidesSpeedCourseAndSatellites() {
        val v = LocationPresentation.telemetry(stale, UnitSystem.METRIC, CoordinateFormat.DDM)
        assertEquals("Stale", v.qualifier)
        assertNotNull(v.coordinate)
        assertNull(v.speed)
        assertNull(v.course)
        assertNull(v.satellites)
        assertEquals("2m ago", v.fixAge)
    }

    @Test fun telemetryForDeniedHasNoPosition() {
        val v = LocationPresentation.telemetry(LocationState.PermissionDenied(true, null), UnitSystem.METRIC, CoordinateFormat.DD)
        assertNull(v.coordinate); assertNull(v.qualifier); assertNull(v.accuracy); assertNull(v.fixAge)
    }

    @Test fun acquiringWithFallbackQualifiesCoordinateAsStale() {
        val fb = LocationState.LastKnown(sample(), 4_000L, StaleReason.OS_CACHED_ONLY, false)
        val a = LocationState.Acquiring(true, fb, null)
        val v = LocationPresentation.telemetry(a, UnitSystem.IMPERIAL, CoordinateFormat.DMS)
        assertEquals("Stale", v.qualifier)
        assertEquals("4s ago", v.fixAge)
        assertTrue(v.coordinate!!.contains("\""))
    }

    @Test fun unknownValuesAreNullNeverZero() {
        val s = LocationState.LiveFix(sample(speed = null, bearing = null, accuracy = null), 0, null)
        val v = LocationPresentation.telemetry(s, UnitSystem.METRIC, CoordinateFormat.DD)
        assertNull(v.speed); assertNull(v.course); assertNull(v.accuracy); assertNull(v.satellites)
    }
}
