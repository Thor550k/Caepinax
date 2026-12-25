package com.caelivern.caepinax.core.navigation

import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.StaleReason
import com.caelivern.caepinax.core.location.UnavailableReason
import com.caelivern.caepinax.core.orientation.CompassHeadingSample
import com.caelivern.caepinax.core.orientation.CompassSensorSource
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.CompassStaleReason
import com.caelivern.caepinax.core.orientation.CompassUnavailableReason
import com.caelivern.caepinax.core.orientation.SensorAccuracyLevel
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeodesicAndDirectNavigationTest {

    private fun waypoint(lat: Double, lon: Double, alt: Double? = null) = Waypoint(
        id = "wp-nav",
        name = "North Saddle",
        point = GeoPoint(lat, lon),
        altitudeMeters = alt,
        provenance = WaypointProvenance.MANUAL_ENTRY,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun fix(lat: Double, lon: Double, alt: Double? = null) = GnssFixSample(
        point = GeoPoint(lat, lon),
        accuracyMeters = 5f,
        altitudeMeters = alt,
        speedMps = 0f,
        movementBearingDeg = null,
        bearingAccuracyDeg = null,
        elapsedRealtimeNanos = 1_000_000L,
        bootCount = 1,
        provider = "gps",
        isPrecisePermission = true
    )

    private fun compassSample(magDeg: Float, declDeg: Float? = null) = CompassHeadingSample(
        magneticHeadingDeg = magDeg,
        trueHeadingDeg = declDeg?.let { ((magDeg + it) % 360f + 360f) % 360f },
        declinationDeg = declDeg,
        declinationFromLiveFix = declDeg != null,
        pitchDeg = 0f,
        rollDeg = 0f,
        elapsedRealtimeNanos = 1_000_000L,
        source = CompassSensorSource.ROTATION_VECTOR,
        accuracy = SensorAccuracyLevel.HIGH,
        magneticField = null
    )

    @Test
    fun distanceAndBearingHandleCardinalsCoincidentAndAntimeridian() {
        val origin = GeoPoint(0.0, 0.0)
        assertEquals(0.0, GeodesicMath.distanceMeters(origin, origin), 1e-9)
        assertNull(GeodesicMath.initialTrueBearingDegrees(origin, origin))

        assertEquals(0.0, GeodesicMath.initialTrueBearingDegrees(origin, GeoPoint(1.0, 0.0))!!, 0.05)
        assertEquals(90.0, GeodesicMath.initialTrueBearingDegrees(origin, GeoPoint(0.0, 1.0))!!, 0.05)
        assertEquals(180.0, GeodesicMath.initialTrueBearingDegrees(origin, GeoPoint(-1.0, 0.0))!!, 0.05)
        assertEquals(270.0, GeodesicMath.initialTrueBearingDegrees(origin, GeoPoint(0.0, -1.0))!!, 0.05)

        // International Date Line crossing: +179.5 -> -179.5 is 1° east (~111.195 km at equator)
        val eastCross = GeodesicMath.distanceMeters(GeoPoint(0.0, 179.5), GeoPoint(0.0, -179.5))
        assertEquals(111_195.0, eastCross, 50.0)
        assertEquals(90.0, GeodesicMath.initialTrueBearingDegrees(GeoPoint(0.0, 179.5), GeoPoint(0.0, -179.5))!!, 0.05)
        assertEquals(270.0, GeodesicMath.initialTrueBearingDegrees(GeoPoint(0.0, -179.5), GeoPoint(0.0, 179.5))!!, 0.05)
    }

    @Test
    fun magneticAndRelativeBearingWrapAroundCleanly() {
        assertEquals(350.0, GeodesicMath.magneticBearingDegrees(5.0, 15f)!!, 1e-6)
        assertEquals(20.0, GeodesicMath.magneticBearingDegrees(5.0, -15f)!!, 1e-6)
        assertEquals(350.0, GeodesicMath.relativeBearingDegrees(10.0, 20.0)!!, 1e-6)
        assertEquals("10° left", GeodesicMath.formatRelativeDirectionCue(350.0))
        assertEquals("Straight ahead", GeodesicMath.formatRelativeDirectionCue(4.0))
        assertEquals("Directly behind", GeodesicMath.formatRelativeDirectionCue(180.0))
        assertEquals("45° right", GeodesicMath.formatRelativeDirectionCue(45.0))
    }

    @Test
    fun arrivalAndElevationDeltaRequireLiveFixAndNeverTriggerOnDegradedOrStale() {
        val wp = waypoint(37.0001, -120.0, alt = 1200.0)
        val nearFix = fix(37.0001, -120.0, alt = 1150.0)

        val liveState = DirectNavigationCalculator.compute(
            activeWaypoint = wp,
            locationState = LocationState.LiveFix(nearFix, 500L, null),
            compassState = CompassState.Reliable(compassSample(10f, declDeg = 12f), 100L),
            headingPreference = HeadingReferencePreference.TRUE_NORTH,
            arrivalProximityMeters = 25
        ) as DirectNavigationState.Active
        assertTrue(liveState.hasArrived)
        assertEquals(50.0, liveState.elevationDeltaMeters!!, 1e-6)
        assertEquals(NavigationLocationTrust.LIVE, liveState.locationTrust)
        assertEquals(NavigationCompassTrust.RELIABLE, liveState.compassTrust)

        val degradedState = DirectNavigationCalculator.compute(
            activeWaypoint = wp,
            locationState = LocationState.DegradedFix(nearFix, 500L, DegradedReason.APPROXIMATE_PERMISSION_ONLY, null),
            compassState = CompassState.Reliable(compassSample(10f, declDeg = 12f), 100L),
            headingPreference = HeadingReferencePreference.MAGNETIC,
            arrivalProximityMeters = 25
        ) as DirectNavigationState.Active
        assertFalse(degradedState.hasArrived)
        assertNull(degradedState.elevationDeltaMeters)
        assertEquals(NavigationLocationTrust.DEGRADED_APPROXIMATE, degradedState.locationTrust)

        val staleState = DirectNavigationCalculator.compute(
            activeWaypoint = wp,
            locationState = LocationState.LastKnown(nearFix, 60_000L, StaleReason.AGE_EXCEEDED, false),
            compassState = CompassState.Stale(compassSample(10f), 10_000L, CompassStaleReason.READING_EXPIRED),
            headingPreference = HeadingReferencePreference.MAGNETIC,
            arrivalProximityMeters = 25
        ) as DirectNavigationState.Active
        assertFalse(staleState.hasArrived)
        assertNull(staleState.elevationDeltaMeters)
        assertNull(staleState.relativeTargetAngleDeg)
        assertEquals(NavigationLocationTrust.STALE_REFERENCE, staleState.locationTrust)
        assertEquals(NavigationCompassTrust.STALE, staleState.compassTrust)
    }

    @Test
    fun inactiveAndUnavailableStatesDegradeGracefully() {
        assertEquals(
            DirectNavigationState.Inactive,
            DirectNavigationCalculator.compute(
                null,
                LocationState.Unavailable(UnavailableReason.COLD_START_NO_FIX, null),
                CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER),
                HeadingReferencePreference.MAGNETIC,
                25
            )
        )

        val noLocation = DirectNavigationCalculator.compute(
            waypoint(37.5, -120.5),
            LocationState.PermissionDenied(canAskAgain = true, lastKnownFallback = null),
            CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER),
            HeadingReferencePreference.MAGNETIC,
            25
        ) as DirectNavigationState.Active
        assertNull(noLocation.distanceMeters)
        assertNull(noLocation.displayBearingDeg)
        assertNotNull(noLocation.waypoint)
        assertEquals(NavigationLocationTrust.PERMISSION_DENIED, noLocation.locationTrust)
        assertEquals(NavigationCompassTrust.UNAVAILABLE, noLocation.compassTrust)
    }
}
