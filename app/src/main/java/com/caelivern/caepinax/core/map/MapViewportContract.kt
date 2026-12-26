package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import kotlinx.coroutines.flow.StateFlow

/**
 * Renderer-independent viewport contract.
 * Implemented by [MapViewportController] and consumed by any map renderer adapter
 * (MapLibre Native today, fallback graticule grid when unavailable, future PMTiles in Phase 6).
 */
interface MapViewportContract {
    val state: StateFlow<MapViewportState>
    val pendingCommand: StateFlow<MapCameraCommand?>

    fun setStyleTheme(theme: MapStyleTheme)

    fun onRendererInitialized(backendLabel: String, initDurationMs: Long?)
    fun onFirstFrameRendered(firstFrameDurationMs: Long?)
    fun onRendererFailed(reason: String, detail: String? = null)

    fun onRendererCameraChanged(camera: MapCameraPosition, fromUserGesture: Boolean)
    fun onRendererMovementChanged(movement: MapMovementState)
    fun onViewportResized(widthPx: Int, heightPx: Int)
    fun updatePadding(padding: MapPaddingPx)

    fun zoomIn(animate: Boolean = true)
    fun zoomOut(animate: Boolean = true)
    fun resetNorth(animate: Boolean = true)
    fun recenterOnLocation(point: GeoPoint, animate: Boolean = true)
    fun focusOnWaypoint(waypoint: Waypoint, animate: Boolean = true)
    fun focusOnBounds(bounds: GeoBounds, animate: Boolean = true)

    fun selectWaypoint(waypointId: String?)
    fun clearSelectedWaypoint()
    fun selectMapCoordinate(point: GeoPoint?)
    fun clearDropCoordinate()
    fun consumeCommand(requestId: Long)
}
