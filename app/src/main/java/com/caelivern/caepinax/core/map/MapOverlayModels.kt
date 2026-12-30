package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.navigation.DirectNavigationState
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon

enum class UserLocationVisualTrust {
    LIVE,
    DEGRADED,
    CACHED
}

data class MapWaypointMarker(
    val id: String,
    val name: String,
    val point: GeoPoint,
    val icon: WaypointIcon,
    val color: WaypointColor,
    val isFavorite: Boolean,
    val isActiveDestination: Boolean,
    val isSelected: Boolean
)

data class MapUserLocationOverlay(
    val point: GeoPoint,
    val accuracyMeters: Float?,
    val trust: UserLocationVisualTrust
)

data class MapDirectBearingOverlay(
    val origin: GeoPoint,
    val destination: GeoPoint,
    val isLiveOrigin: Boolean,
    val hasArrived: Boolean
)

data class MapTrailPolylineOverlay(
    val trailId: String,
    val name: String,
    val segments: List<List<GeoPoint>>,
    val isActiveRecording: Boolean,
    val isSelected: Boolean = false
)

data class MapOverlaySnapshot(
    val markers: List<MapWaypointMarker> = emptyList(),
    val userLocation: MapUserLocationOverlay? = null,
    val directBearingLine: MapDirectBearingOverlay? = null,
    val trails: List<MapTrailPolylineOverlay> = emptyList()
)

/**
 * Pure presentation mapper connecting Phase 4 waypoints, GNSS location state,
 * [DirectNavigationState], and Phase 6A local trails to renderer-independent overlay descriptors.
 * Reuses existing navigation state directly — zero duplicated geodesic math.
 */
object MapOverlayMapper {
    fun build(
        waypoints: List<Waypoint>,
        locationState: LocationState,
        navigationState: DirectNavigationState,
        selectedWaypointId: String?,
        trails: List<MapTrailPolylineOverlay> = emptyList()
    ): MapOverlaySnapshot {
        val activeId = (navigationState as? DirectNavigationState.Active)?.waypoint?.id
        val markers = waypoints.map { wp ->
            MapWaypointMarker(
                id = wp.id,
                name = wp.name,
                point = wp.point,
                icon = wp.icon,
                color = wp.color,
                isFavorite = wp.isFavorite,
                isActiveDestination = wp.id == activeId,
                isSelected = wp.id == selectedWaypointId
            )
        }

        val sample = locationState.displaySampleOrNull()
        val userOverlay = sample?.let {
            val trust = when (locationState) {
                is LocationState.LiveFix -> UserLocationVisualTrust.LIVE
                is LocationState.DegradedFix -> UserLocationVisualTrust.DEGRADED
                else -> UserLocationVisualTrust.CACHED
            }
            MapUserLocationOverlay(
                point = it.point,
                accuracyMeters = it.accuracyMeters,
                trust = trust
            )
        }

        val bearingLine = if (navigationState is DirectNavigationState.Active && userOverlay != null) {
            MapDirectBearingOverlay(
                origin = userOverlay.point,
                destination = navigationState.waypoint.point,
                isLiveOrigin = userOverlay.trust == UserLocationVisualTrust.LIVE,
                hasArrived = navigationState.hasArrived
            )
        } else {
            null
        }

        return MapOverlaySnapshot(
            markers = markers,
            userLocation = userOverlay,
            directBearingLine = bearingLine,
            trails = trails
        )
    }

    /**
     * Converts a [TrailDetail] into a polyline overlay keeping each contiguous segment
     * strictly separate so pauses and GPS gaps are never bridged visually.
     */
    fun toTrailOverlay(
        detail: TrailDetail,
        isActiveRecording: Boolean,
        isSelected: Boolean = false
    ): MapTrailPolylineOverlay = MapTrailPolylineOverlay(
        trailId = detail.session.id,
        name = detail.session.name,
        segments = detail.segments()
            .map { seg -> seg.map { it.point } }
            .filter { it.size >= 2 },
        isActiveRecording = isActiveRecording,
        isSelected = isSelected
    )
}
