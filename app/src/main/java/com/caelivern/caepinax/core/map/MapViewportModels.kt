package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.location.GeoPoint
import kotlin.math.abs

object MapViewportBounds {
    const val MIN_LAT = -85.05112878
    const val MAX_LAT = 85.05112878
    const val MIN_ZOOM = 0.0
    const val MAX_ZOOM = 22.0
    const val DEFAULT_ZOOM = 13.0
    const val FOCUS_MIN_ZOOM = 14.0
    const val MIN_PITCH = 0.0
    const val MAX_PITCH = 60.0

    /** Center of the bundled synthetic offline demonstration fixture (clearly marked as demo data). */
    val DEFAULT_CENTER = GeoPoint(37.8651, -119.5383)

    const val EPSILON_LAT_LON = 1e-6
    const val EPSILON_ZOOM = 1e-3
    const val EPSILON_ANGLE_DEG = 0.1

    fun wrapLongitude(lon: Double): Double {
        if (!lon.isFinite()) return 0.0
        var wrapped = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (wrapped == -180.0 && lon > 0.0) wrapped = 180.0
        return if (wrapped == 0.0) 0.0 else wrapped
    }

    fun clampLatitude(lat: Double): Double {
        if (!lat.isFinite()) return 0.0
        return lat.coerceIn(MIN_LAT, MAX_LAT)
    }

    fun normalizeBearing(deg: Double): Double {
        if (!deg.isFinite()) return 0.0
        val norm = ((deg % 360.0) + 360.0) % 360.0
        return if (norm == 360.0 || norm == 0.0) 0.0 else norm
    }

    fun clampZoom(zoom: Double): Double {
        if (!zoom.isFinite()) return DEFAULT_ZOOM
        return zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun clampPitch(pitch: Double): Double {
        if (!pitch.isFinite()) return 0.0
        return pitch.coerceIn(MIN_PITCH, MAX_PITCH)
    }

    fun shortestAngleDelta(a: Double, b: Double): Double {
        val diff = ((a - b + 540.0) % 360.0) - 180.0
        return abs(diff)
    }
}

/**
 * Renderer-independent camera pose.
 * Latitude is clamped to Web Mercator limits, longitude wrapped to [-180, 180],
 * zoom clamped to [0, 22], bearing normalized to [0, 360), pitch clamped to [0, 60].
 */
data class MapCameraPosition(
    val center: GeoPoint = MapViewportBounds.DEFAULT_CENTER,
    val zoom: Double = MapViewportBounds.DEFAULT_ZOOM,
    val bearingDegrees: Double = 0.0,
    val pitchDegrees: Double = 0.0
) {
    fun isApproximatelyEqual(other: MapCameraPosition): Boolean =
        abs(center.latitude - other.center.latitude) < MapViewportBounds.EPSILON_LAT_LON &&
            abs(center.longitude - other.center.longitude) < MapViewportBounds.EPSILON_LAT_LON &&
            abs(zoom - other.zoom) < MapViewportBounds.EPSILON_ZOOM &&
            MapViewportBounds.shortestAngleDelta(bearingDegrees, other.bearingDegrees) < MapViewportBounds.EPSILON_ANGLE_DEG &&
            abs(pitchDegrees - other.pitchDegrees) < MapViewportBounds.EPSILON_ANGLE_DEG

    companion object {
        fun normalized(
            latitude: Double,
            longitude: Double,
            zoom: Double = MapViewportBounds.DEFAULT_ZOOM,
            bearingDegrees: Double = 0.0,
            pitchDegrees: Double = 0.0
        ): MapCameraPosition = MapCameraPosition(
            center = GeoPoint(
                latitude = MapViewportBounds.clampLatitude(latitude),
                longitude = MapViewportBounds.wrapLongitude(longitude)
            ),
            zoom = MapViewportBounds.clampZoom(zoom),
            bearingDegrees = MapViewportBounds.normalizeBearing(bearingDegrees),
            pitchDegrees = MapViewportBounds.clampPitch(pitchDegrees)
        )
    }
}

data class MapPaddingPx(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

data class MapViewportSizePx(
    val width: Int = 0,
    val height: Int = 0
)

enum class MapCameraMode {
    FREE,
    FOLLOW_LOCATION,
    FOCUS_DESTINATION
}

enum class MapMovementState {
    IDLE,
    USER_GESTURE,
    PROGRAMMATIC
}

enum class MapStyleTheme(val assetUri: String) {
    AMOLED_DARK("asset://map/style_amoled.json"),
    SMOKY_SLATE("asset://map/style_smoky.json"),
    HIGH_CONTRAST_LIGHT("asset://map/style_light.json")
}

sealed interface MapReadinessState {
    data object Initializing : MapReadinessState

    data class Ready(
        val backendLabel: String,
        val firstFrameRendered: Boolean,
        val initDurationMs: Long? = null,
        val firstFrameDurationMs: Long? = null
    ) : MapReadinessState

    data class Fallback(
        val reason: String,
        val detail: String? = null
    ) : MapReadinessState
}

/** State preserved across rotation, tab switches, and activity recreation. */
data class DurableViewportState(
    val camera: MapCameraPosition = MapCameraPosition(),
    val mode: MapCameraMode = MapCameraMode.FREE,
    val selectedWaypointId: String? = null,
    val styleTheme: MapStyleTheme = MapStyleTheme.AMOLED_DARK
)

/** Transient renderer lifecycle state that is never persisted across process death. */
data class TransientRendererState(
    val readiness: MapReadinessState = MapReadinessState.Initializing,
    val movement: MapMovementState = MapMovementState.IDLE,
    val viewportSize: MapViewportSizePx = MapViewportSizePx(),
    val padding: MapPaddingPx = MapPaddingPx(),
    val pendingDropCoordinate: GeoPoint? = null
)

data class MapViewportState(
    val durable: DurableViewportState = DurableViewportState(),
    val transient: TransientRendererState = TransientRendererState()
)

/** One-shot camera instruction emitted by [MapViewportContract] toward the renderer adapter. */
sealed interface MapCameraCommand {
    val requestId: Long
    val animate: Boolean

    data class MoveTo(
        val camera: MapCameraPosition,
        override val animate: Boolean,
        override val requestId: Long
    ) : MapCameraCommand

    data class ResetNorth(
        override val animate: Boolean,
        override val requestId: Long
    ) : MapCameraCommand
}
