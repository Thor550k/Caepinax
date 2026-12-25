package com.caelivern.caepinax.core.navigation

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.orientation.HeadingMath
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin spherical geodesic calculations for direct straight-line waypoint guidance.
 * Handles antimeridian (±180°) crossings, 0°/360° wraparound, and coincident coordinates.
 */
object GeodesicMath {
    const val EARTH_MEAN_RADIUS_METERS = 6_371_008.8
    private const val COINCIDENT_THRESHOLD_METERS = 0.01

    /** Great-circle Haversine distance in meters between two WGS84 points. */
    fun distanceMeters(from: GeoPoint, to: GeoPoint): Double {
        if (from.latitude == to.latitude && from.longitude == to.longitude) return 0.0
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLat = Math.toRadians(to.latitude - from.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val a = (sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon).coerceIn(0.0, 1.0)
        val c = 2.0 * asin(sqrt(a))
        val meters = EARTH_MEAN_RADIUS_METERS * c
        return if (meters.isFinite() && meters >= 0.0) meters else 0.0
    }

    /**
     * Initial true-north forward azimuth from [from] to [to] in [0.0, 360.0).
     * Returns null when points are coincident (< 0.01 m) or result is non-finite.
     */
    fun initialTrueBearingDegrees(from: GeoPoint, to: GeoPoint): Double? {
        if (distanceMeters(from, to) < COINCIDENT_THRESHOLD_METERS) return null
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        if (x == 0.0 && y == 0.0) return null
        val deg = Math.toDegrees(atan2(y, x))
        if (!deg.isFinite()) return null
        return HeadingMath.normalizeDegrees(deg)
    }

    /**
     * Converts a true-north bearing into a magnetic-north bearing using geomagnetic declination
     * (positive = East, negative = West): magnetic = true - declination.
     */
    fun magneticBearingDegrees(trueBearingDeg: Double?, declinationDeg: Float?): Double? {
        if (trueBearingDeg == null || !trueBearingDeg.isFinite()) return null
        if (declinationDeg == null || !declinationDeg.isFinite()) return null
        return HeadingMath.normalizeDegrees(trueBearingDeg - declinationDeg.toDouble())
    }

    /**
     * Relative angle from the device's current heading to the target bearing in [0.0, 360.0).
     * 0° = directly ahead, 90° = right, 180° = behind, 270° = left.
     */
    fun relativeBearingDegrees(targetBearingDeg: Double?, deviceHeadingDeg: Double?): Double? {
        if (targetBearingDeg == null || !targetBearingDeg.isFinite()) return null
        if (deviceHeadingDeg == null || !deviceHeadingDeg.isFinite()) return null
        return HeadingMath.normalizeDegrees(targetBearingDeg - deviceHeadingDeg)
    }

    /** Human-readable relative turn cue for direct bearing guidance. */
    fun formatRelativeDirectionCue(relativeAngleDeg: Double?): String {
        if (relativeAngleDeg == null || !relativeAngleDeg.isFinite()) return "Unavailable"
        val signed = HeadingMath.shortestAngularDelta(0.0, relativeAngleDeg)
        val absDeg = kotlin.math.abs(signed).toInt()
        return when {
            absDeg < 10 -> "Straight ahead"
            absDeg > 170 -> "Directly behind"
            signed > 0.0 -> "${absDeg}° right"
            else -> "${absDeg}° left"
        }
    }
}
