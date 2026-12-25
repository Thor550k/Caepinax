package com.caelivern.caepinax.core.navigation

import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.displaySampleOrNull
import com.caelivern.caepinax.core.waypoints.model.Waypoint

/**
 * Pure-Kotlin state calculator combining an active [Waypoint], current [LocationState],
 * current [CompassState], and user reference preferences into a truthful [DirectNavigationState].
 *
 * Safety invariants:
 * - Never fabricates distance, bearing, elevation delta, or arrival state.
 * - Arrival proximity ONLY triggers on a fresh, reliable [LocationState.LiveFix].
 * - Elevation delta ONLY computes on a [LocationState.LiveFix] with two finite altitudes.
 * - Straight-line bearing never implies a safe or traversable route.
 */
object DirectNavigationCalculator {
    const val STRAIGHT_LINE_DISCLAIMER =
        "Direct straight-line bearing only — does not follow trails, roads, terrain, or safe routes."

    fun compute(
        activeWaypoint: Waypoint?,
        locationState: LocationState,
        compassState: CompassState,
        headingPreference: HeadingReferencePreference,
        arrivalProximityMeters: Int
    ): DirectNavigationState {
        if (activeWaypoint == null) return DirectNavigationState.Inactive

        val locationTrust = when (locationState) {
            is LocationState.LiveFix -> NavigationLocationTrust.LIVE
            is LocationState.DegradedFix -> when (locationState.reason) {
                DegradedReason.APPROXIMATE_PERMISSION_ONLY -> NavigationLocationTrust.DEGRADED_APPROXIMATE
                DegradedReason.LOW_ACCURACY -> NavigationLocationTrust.DEGRADED_LOW_ACCURACY
            }
            is LocationState.LastKnown -> NavigationLocationTrust.STALE_REFERENCE
            is LocationState.Acquiring -> if (locationState.lastKnownFallback != null) {
                NavigationLocationTrust.STALE_REFERENCE
            } else {
                NavigationLocationTrust.UNAVAILABLE
            }
            is LocationState.Unavailable -> if (locationState.lastKnownFallback != null) {
                NavigationLocationTrust.STALE_REFERENCE
            } else {
                NavigationLocationTrust.UNAVAILABLE
            }
            is LocationState.PermissionDenied -> if (locationState.lastKnownFallback != null) {
                NavigationLocationTrust.STALE_REFERENCE
            } else {
                NavigationLocationTrust.PERMISSION_DENIED
            }
        }

        val compassTrust = when (compassState) {
            is CompassState.Reliable -> NavigationCompassTrust.RELIABLE
            is CompassState.Degraded -> NavigationCompassTrust.DEGRADED
            is CompassState.CalibrationRequired -> NavigationCompassTrust.CALIBRATION_REQUIRED
            is CompassState.Stale -> NavigationCompassTrust.STALE
            is CompassState.Initializing -> NavigationCompassTrust.INITIALIZING
            is CompassState.Unavailable -> NavigationCompassTrust.UNAVAILABLE
        }

        val locationSample = locationState.displaySampleOrNull()
        val distanceMeters = locationSample?.let { GeodesicMath.distanceMeters(it.point, activeWaypoint.point) }
        val trueBearingDeg = locationSample?.let { GeodesicMath.initialTrueBearingDegrees(it.point, activeWaypoint.point) }

        val compassSample = compassState.displaySampleOrNull()
        val declinationDeg = compassSample?.declinationDeg
        val magneticBearingDeg = GeodesicMath.magneticBearingDegrees(trueBearingDeg, declinationDeg)

        val (displayBearingDeg, displayRefLabel) = when (headingPreference) {
            HeadingReferencePreference.TRUE_NORTH -> trueBearingDeg to "TRUE"
            HeadingReferencePreference.MAGNETIC -> {
                if (magneticBearingDeg != null) {
                    magneticBearingDeg to "MAG"
                } else {
                    trueBearingDeg to "TRUE · No declination"
                }
            }
        }

        // Only compute compass-relative target cues when compass has a live usable sample (not stale/uninit/unavail).
        val usableCompassSample = when (compassState) {
            is CompassState.Reliable -> compassState.sample
            is CompassState.Degraded -> compassState.sample
            is CompassState.CalibrationRequired -> compassState.sample
            is CompassState.Stale, is CompassState.Initializing, is CompassState.Unavailable -> null
        }

        val relativeTargetAngleDeg = when {
            usableCompassSample == null -> null
            headingPreference == HeadingReferencePreference.TRUE_NORTH && usableCompassSample.trueHeadingDeg != null ->
                GeodesicMath.relativeBearingDegrees(trueBearingDeg, usableCompassSample.trueHeadingDeg.toDouble())
            magneticBearingDeg != null ->
                GeodesicMath.relativeBearingDegrees(magneticBearingDeg, usableCompassSample.magneticHeadingDeg.toDouble())
            else -> null
        }

        // Dial marker aligns with the compass dial's current north reference frame.
        val dialTargetBearingDeg = when {
            headingPreference == HeadingReferencePreference.TRUE_NORTH && usableCompassSample?.trueHeadingDeg != null ->
                trueBearingDeg?.toFloat()
            magneticBearingDeg != null -> magneticBearingDeg.toFloat()
            else -> trueBearingDeg?.toFloat()
        }

        val hasArrived = locationTrust == NavigationLocationTrust.LIVE &&
            distanceMeters != null &&
            distanceMeters <= arrivalProximityMeters.toDouble()

        val elevationDeltaMeters = if (
            locationTrust == NavigationLocationTrust.LIVE &&
            activeWaypoint.altitudeMeters != null &&
            locationSample?.altitudeMeters != null &&
            activeWaypoint.altitudeMeters.isFinite() &&
            locationSample.altitudeMeters.isFinite()
        ) {
            activeWaypoint.altitudeMeters - locationSample.altitudeMeters
        } else {
            null
        }

        return DirectNavigationState.Active(
            waypoint = activeWaypoint,
            distanceMeters = distanceMeters,
            trueBearingDeg = trueBearingDeg,
            magneticBearingDeg = magneticBearingDeg,
            displayBearingDeg = displayBearingDeg,
            displayBearingReferenceLabel = displayRefLabel,
            dialTargetBearingDeg = dialTargetBearingDeg,
            relativeTargetAngleDeg = relativeTargetAngleDeg,
            elevationDeltaMeters = elevationDeltaMeters,
            hasArrived = hasArrived,
            arrivalProximityMeters = arrivalProximityMeters,
            locationTrust = locationTrust,
            compassTrust = compassTrust
        )
    }
}
