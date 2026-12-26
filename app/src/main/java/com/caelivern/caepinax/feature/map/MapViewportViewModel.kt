package com.caelivern.caepinax.feature.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.map.MapCameraCommand
import com.caelivern.caepinax.core.map.MapCameraPosition
import com.caelivern.caepinax.core.map.MapMovementState
import com.caelivern.caepinax.core.map.MapPaddingPx
import com.caelivern.caepinax.core.map.MapStyleTheme
import com.caelivern.caepinax.core.map.MapViewportContract
import com.caelivern.caepinax.core.map.MapViewportController
import com.caelivern.caepinax.core.map.MapViewportState
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns [MapViewportController] and persists [DurableViewportState] across rotation,
 * tab switches, and activity recreation using [SavedStateHandle].
 */
class MapViewportViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel(), MapViewportContract {

    private val controller = MapViewportController(
        initialDurable = MapViewportController.fromPersistable(
            lat = savedStateHandle[MapViewportController.KEY_LAT],
            lon = savedStateHandle[MapViewportController.KEY_LON],
            zoom = savedStateHandle[MapViewportController.KEY_ZOOM],
            bearing = savedStateHandle[MapViewportController.KEY_BEARING],
            pitch = savedStateHandle[MapViewportController.KEY_PITCH],
            modeName = savedStateHandle[MapViewportController.KEY_MODE],
            selectedWaypointId = savedStateHandle[MapViewportController.KEY_SELECTED_WP],
            styleName = savedStateHandle[MapViewportController.KEY_STYLE]
        )
    )

    override val state: StateFlow<MapViewportState> = controller.state
    override val pendingCommand: StateFlow<MapCameraCommand?> = controller.pendingCommand

    private fun persistDurable() {
        val map = controller.toPersistableMap()
        map.forEach { (key, value) ->
            savedStateHandle[key] = value
        }
    }

    override fun setStyleTheme(theme: MapStyleTheme) {
        controller.setStyleTheme(theme)
        persistDurable()
    }

    override fun onRendererInitialized(backendLabel: String, initDurationMs: Long?) {
        controller.onRendererInitialized(backendLabel, initDurationMs)
    }

    override fun onFirstFrameRendered(firstFrameDurationMs: Long?) {
        controller.onFirstFrameRendered(firstFrameDurationMs)
    }

    override fun onRendererFailed(reason: String, detail: String?) {
        controller.onRendererFailed(reason, detail)
    }

    override fun onRendererCameraChanged(camera: MapCameraPosition, fromUserGesture: Boolean) {
        controller.onRendererCameraChanged(camera, fromUserGesture)
        persistDurable()
    }

    override fun onRendererMovementChanged(movement: MapMovementState) {
        controller.onRendererMovementChanged(movement)
    }

    override fun onViewportResized(widthPx: Int, heightPx: Int) {
        controller.onViewportResized(widthPx, heightPx)
    }

    override fun updatePadding(padding: MapPaddingPx) {
        controller.updatePadding(padding)
    }

    override fun zoomIn(animate: Boolean) {
        controller.zoomIn(animate)
        persistDurable()
    }

    override fun zoomOut(animate: Boolean) {
        controller.zoomOut(animate)
        persistDurable()
    }

    override fun resetNorth(animate: Boolean) {
        controller.resetNorth(animate)
        persistDurable()
    }

    override fun recenterOnLocation(point: GeoPoint, animate: Boolean) {
        controller.recenterOnLocation(point, animate)
        persistDurable()
    }

    override fun focusOnWaypoint(waypoint: Waypoint, animate: Boolean) {
        controller.focusOnWaypoint(waypoint, animate)
        persistDurable()
    }

    override fun focusOnBounds(bounds: GeoBounds, animate: Boolean) {
        controller.focusOnBounds(bounds, animate)
        persistDurable()
    }

    override fun selectWaypoint(waypointId: String?) {
        controller.selectWaypoint(waypointId)
        persistDurable()
    }

    override fun clearSelectedWaypoint() {
        controller.clearSelectedWaypoint()
        persistDurable()
    }

    override fun selectMapCoordinate(point: GeoPoint?) {
        controller.selectMapCoordinate(point)
    }

    override fun clearDropCoordinate() {
        controller.clearDropCoordinate()
    }

    override fun consumeCommand(requestId: Long) {
        controller.consumeCommand(requestId)
    }

    companion object {
        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return MapViewportViewModel(extras.createSavedStateHandle()) as T
            }
        }
    }
}
