package com.caelivern.caepinax.core.trails.model

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.offline.GeoBounds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class TrailSessionStatus(
    val storedName: String,
    val displayLabel: String
) {
    RECORDING("RECORDING", "Recording"),
    PAUSED("PAUSED", "Paused"),
    INTERRUPTED("INTERRUPTED", "Interrupted"),
    COMPLETED("COMPLETED", "Completed");

    companion object {
        fun fromStoredName(name: String?): TrailSessionStatus? =
            entries.firstOrNull { it.storedName == name }
    }
}

enum class RecordingLocationTrust(val label: String) {
    LIVE_READY("Live GNSS · Ready"),
    DEGRADED_NOT_RECORDED("Degraded fix · Skipped"),
    STALE_NOT_RECORDED("Stale fix · Skipped"),
    ACQUIRING("Acquiring GNSS…"),
    UNAVAILABLE("GNSS unavailable"),
    PERMISSION_DENIED("Location permission needed")
}

enum class TrackSampleDecision(val label: String) {
    NONE("Waiting for live GNSS fix"),
    ACCEPTED("Fix recorded"),
    ACCEPTED_NEW_SEGMENT("New segment started"),
    REJECTED_NOT_LIVE("Skipped: fix not live"),
    REJECTED_POOR_ACCURACY("Skipped: poor or unknown accuracy"),
    REJECTED_INVALID_COORDS("Skipped: invalid coordinates"),
    REJECTED_DUPLICATE_OR_JITTER("Skipped: below movement threshold"),
    REJECTED_STALE_OR_ANOMALY("Skipped: stale or implausible jump")
}

data class TrackPoint(
    val id: Long = 0L,
    val trailId: String,
    val sequenceIndex: Int,
    val segmentIndex: Int,
    val point: GeoPoint,
    val altitudeMeters: Double?,
    val accuracyMeters: Float?,
    val speedMps: Float?,
    val bearingDeg: Float?,
    val elapsedRealtimeNanos: Long,
    val bootCount: Int,
    val recordedAtEpochMs: Long
)

data class TrailSession(
    val id: String,
    val name: String,
    val notes: String = "",
    val status: TrailSessionStatus,
    val startedAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    val activeDurationMs: Long = 0L,
    val distanceMeters: Double = 0.0,
    val pointCount: Int = 0,
    val segmentCount: Int = 0,
    val elevationGainMeters: Double? = null,
    val minAltitudeMeters: Double? = null,
    val maxAltitudeMeters: Double? = null,
    val lastBootCount: Int? = null
)

data class TrailDetail(
    val session: TrailSession,
    val points: List<TrackPoint>
) {
    /**
     * Groups points sequentially by [TrackPoint.segmentIndex] without ever merging
     * non-contiguous segments across pauses, outages, or restarts.
     */
    fun segments(): List<List<TrackPoint>> {
        if (points.isEmpty()) return emptyList()
        val ordered = points.sortedBy { it.sequenceIndex }
        val result = ArrayList<MutableList<TrackPoint>>()
        var currentSeg = -1
        for (pt in ordered) {
            if (result.isEmpty() || pt.segmentIndex != currentSeg) {
                currentSeg = pt.segmentIndex
                result.add(mutableListOf(pt))
            } else {
                result.last().add(pt)
            }
        }
        return result
    }

    /** Returns the bounding box across all valid points, or null if empty. */
    fun boundsOrNull(): GeoBounds? {
        if (points.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (pt in points) {
            val lat = pt.point.latitude
            val lon = pt.point.longitude
            if (!lat.isFinite() || !lon.isFinite()) continue
            if (lat < minLat) minLat = lat
            if (lat > maxLat) maxLat = lat
            if (lon < minLon) minLon = lon
            if (lon > maxLon) maxLon = lon
        }
        if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite()) {
            return null
        }
        return GeoBounds(
            minLon = minLon,
            minLat = minLat,
            maxLon = maxLon,
            maxLat = maxLat
        )
    }
}

data class TrailRecordingConfig(
    val maxAccuracyMeters: Float = 25f,
    val minDisplacementMeters: Double = 2.0,
    val maxContinuousGapMs: Long = 30_000L,
    val maxPlausibleSpeedMps: Double = 150.0,
    val minElevationGainStepMeters: Double = 2.0
)

object TrailValidationConstants {
    const val TRAIL_NAME_MAX_LENGTH = 80
    const val TRAIL_NOTES_MAX_LENGTH = 500

    fun sanitizeTrailName(raw: String, fallbackEpochMs: Long): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isNotEmpty()) {
            return cleaned.take(TRAIL_NAME_MAX_LENGTH)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "Trail ${fmt.format(Date(fallbackEpochMs.coerceAtLeast(0L)))}"
    }

    fun sanitizeNotes(raw: String): String =
        raw.trim().take(TRAIL_NOTES_MAX_LENGTH)
}
