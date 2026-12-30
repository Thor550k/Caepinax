package com.caelivern.caepinax.core.trails.engine

import com.caelivern.caepinax.core.navigation.GeodesicMath
import com.caelivern.caepinax.core.trails.model.TrackPoint
import kotlin.math.max

data class TrailDerivedMetrics(
    val distanceMeters: Double,
    val pointCount: Int,
    val segmentCount: Int,
    val elevationGainMeters: Double?,
    val minAltitudeMeters: Double?,
    val maxAltitudeMeters: Double?
)

/**
 * Pure-Kotlin distance, segment, elevation, and duration metrics for recorded trails.
 *
 * Safety invariant: NEVER bridges distance or elevation across different [TrackPoint.segmentIndex]
 * values (pauses, GPS outages, restarts, or background auto-pause boundaries).
 */
object TrailDistanceCalculator {

    fun compute(
        points: List<TrackPoint>,
        minElevationStepMeters: Double = 2.0
    ): TrailDerivedMetrics {
        if (points.isEmpty()) {
            return TrailDerivedMetrics(
                distanceMeters = 0.0,
                pointCount = 0,
                segmentCount = 0,
                elevationGainMeters = null,
                minAltitudeMeters = null,
                maxAltitudeMeters = null
            )
        }

        val ordered = points.sortedBy { it.sequenceIndex }
        val step = if (minElevationStepMeters.isFinite() && minElevationStepMeters >= 0.0) {
            minElevationStepMeters
        } else {
            2.0
        }

        var totalDistance = 0.0
        val distinctSegments = HashSet<Int>()
        var minAlt = Double.POSITIVE_INFINITY
        var maxAlt = Double.NEGATIVE_INFINITY
        var hasAnyAlt = false

        var gainMeters = 0.0
        var hasElevationPair = false
        var prevAltAnchor: Double? = null
        var prev: TrackPoint? = null

        for (curr in ordered) {
            distinctSegments += curr.segmentIndex

            val currAlt = curr.altitudeMeters?.takeIf { it.isFinite() }
            if (currAlt != null) {
                hasAnyAlt = true
                if (currAlt < minAlt) minAlt = currAlt
                if (currAlt > maxAlt) maxAlt = currAlt
            }

            val p = prev
            if (p != null && curr.segmentIndex == p.segmentIndex) {
                val segDist = GeodesicMath.distanceMeters(p.point, curr.point)
                if (segDist.isFinite() && segDist >= 0.0) {
                    totalDistance += segDist
                }
                if (currAlt != null && prevAltAnchor != null) {
                    hasElevationPair = true
                    val delta = currAlt - prevAltAnchor
                    if (delta >= step) {
                        gainMeters += delta
                        prevAltAnchor = currAlt
                    } else if (delta <= -step) {
                        prevAltAnchor = currAlt
                    }
                } else if (currAlt != null) {
                    prevAltAnchor = currAlt
                }
            } else {
                // New segment: reset elevation hysteresis anchor so gaps never fabricate climb.
                prevAltAnchor = currAlt
            }

            prev = curr
        }

        return TrailDerivedMetrics(
            distanceMeters = if (totalDistance.isFinite() && totalDistance >= 0.0) totalDistance else 0.0,
            pointCount = ordered.size,
            segmentCount = distinctSegments.size,
            elevationGainMeters = if (hasElevationPair && gainMeters.isFinite()) gainMeters else null,
            minAltitudeMeters = if (hasAnyAlt && minAlt.isFinite()) minAlt else null,
            maxAltitudeMeters = if (hasAnyAlt && maxAlt.isFinite()) maxAlt else null
        )
    }

    /** Formats a monotonic duration in ms as `HH:MM:SS` (or `MM:SS` if under 1 hour). */
    fun formatDuration(durationMs: Long): String {
        val totalSeconds = max(0L, durationMs) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%02d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }
}
