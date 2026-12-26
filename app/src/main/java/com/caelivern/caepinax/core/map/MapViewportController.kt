package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure Kotlin state controller implementing [MapViewportContract].
 *
 * Guarantees no camera feedback loops:
 * - [onRendererCameraChanged] updates durable state only if delta exceeds epsilon and NEVER emits a command.
 * - Programmatic actions increment a monotonic [requestId] and publish a one-shot [MapCameraCommand].
 */
class MapViewportController(
    initialDurable: DurableViewportState = DurableViewportState()
) : MapViewportContract {

    private val requestCounter = AtomicLong(0L)

    private val _state = MutableStateFlow(
        MapViewportState(
            durable = initialDurable.copy(
                camera = MapCameraPosition.normalized(
                    latitude = initialDurable.camera.center.latitude,
                    longitude = initialDurable.camera.center.longitude,
                    zoom = initialDurable.camera.zoom,
                    bearingDegrees = initialDurable.camera.bearingDegrees,
                    pitchDegrees = initialDurable.camera.pitchDegrees
                )
            )
        )
    )
    override val state: StateFlow<MapViewportState> = _state.asStateFlow()

    private val _pendingCommand = MutableStateFlow<MapCameraCommand?>(null)
    override val pendingCommand: StateFlow<MapCameraCommand?> = _pendingCommand.asStateFlow()

    override fun setStyleTheme(theme: MapStyleTheme) {
        _state.update { current ->
            if (current.durable.styleTheme == theme) current
            else current.copy(durable = current.durable.copy(styleTheme = theme))
        }
    }

    override fun onRendererInitialized(backendLabel: String, initDurationMs: Long?) {
        _state.update { current ->
            val existing = current.transient.readiness
            if (existing is MapReadinessState.Ready && existing.firstFrameRendered) {
                current
            } else {
                current.copy(
                    transient = current.transient.copy(
                        readiness = MapReadinessState.Ready(
                            backendLabel = backendLabel,
                            firstFrameRendered = (existing as? MapReadinessState.Ready)?.firstFrameRendered ?: false,
                            initDurationMs = initDurationMs ?: (existing as? MapReadinessState.Ready)?.initDurationMs,
                            firstFrameDurationMs = (existing as? MapReadinessState.Ready)?.firstFrameDurationMs
                        )
                    )
                )
            }
        }
    }

    override fun onFirstFrameRendered(firstFrameDurationMs: Long?) {
        _state.update { current ->
            val ready = current.transient.readiness as? MapReadinessState.Ready
            if (ready != null && ready.firstFrameRendered) {
                current
            } else {
                current.copy(
                    transient = current.transient.copy(
                        readiness = MapReadinessState.Ready(
                            backendLabel = ready?.backendLabel ?: "MapLibre OpenGL ES",
                            firstFrameRendered = true,
                            initDurationMs = ready?.initDurationMs,
                            firstFrameDurationMs = firstFrameDurationMs ?: ready?.firstFrameDurationMs
                        )
                    )
                )
            }
        }
    }

    override fun onRendererFailed(reason: String, detail: String?) {
        _state.update { current ->
            current.copy(
                transient = current.transient.copy(
                    readiness = MapReadinessState.Fallback(reason = reason, detail = detail),
                    movement = MapMovementState.IDLE
                )
            )
        }
    }

    override fun onRendererCameraChanged(camera: MapCameraPosition, fromUserGesture: Boolean) {
        val normalized = MapCameraPosition.normalized(
            latitude = camera.center.latitude,
            longitude = camera.center.longitude,
            zoom = camera.zoom,
            bearingDegrees = camera.bearingDegrees,
            pitchDegrees = camera.pitchDegrees
        )
        _state.update { current ->
            val cameraChanged = !current.durable.camera.isApproximatelyEqual(normalized)
            val newMode = if (fromUserGesture && current.durable.mode != MapCameraMode.FREE) {
                MapCameraMode.FREE
            } else {
                current.durable.mode
            }
            if (!cameraChanged && newMode == current.durable.mode) {
                current
            } else {
                current.copy(
                    durable = current.durable.copy(
                        camera = normalized,
                        mode = newMode
                    )
                )
            }
        }
    }

    override fun onRendererMovementChanged(movement: MapMovementState) {
        _state.update { current ->
            if (current.transient.movement == movement) current
            else current.copy(transient = current.transient.copy(movement = movement))
        }
    }

    override fun onViewportResized(widthPx: Int, heightPx: Int) {
        val w = widthPx.coerceAtLeast(0)
        val h = heightPx.coerceAtLeast(0)
        _state.update { current ->
            if (current.transient.viewportSize.width == w && current.transient.viewportSize.height == h) current
            else current.copy(transient = current.transient.copy(viewportSize = MapViewportSizePx(w, h)))
        }
    }

    override fun updatePadding(padding: MapPaddingPx) {
        _state.update { current ->
            if (current.transient.padding == padding) current
            else current.copy(transient = current.transient.copy(padding = padding))
        }
    }

    override fun zoomIn(animate: Boolean) {
        val current = _state.value.durable.camera
        val target = current.copy(zoom = MapViewportBounds.clampZoom(current.zoom + 1.0))
        applyProgrammaticCamera(target, mode = _state.value.durable.mode, animate = animate)
    }

    override fun zoomOut(animate: Boolean) {
        val current = _state.value.durable.camera
        val target = current.copy(zoom = MapViewportBounds.clampZoom(current.zoom - 1.0))
        applyProgrammaticCamera(target, mode = _state.value.durable.mode, animate = animate)
    }

    override fun resetNorth(animate: Boolean) {
        val target = _state.value.durable.camera.copy(bearingDegrees = 0.0, pitchDegrees = 0.0)
        _state.update { current ->
            current.copy(
                durable = current.durable.copy(camera = target),
                transient = current.transient.copy(movement = MapMovementState.PROGRAMMATIC)
            )
        }
        _pendingCommand.value = MapCameraCommand.ResetNorth(
            animate = animate,
            requestId = requestCounter.incrementAndGet()
        )
    }

    override fun recenterOnLocation(point: GeoPoint, animate: Boolean) {
        val current = _state.value.durable.camera
        val target = MapCameraPosition.normalized(
            latitude = point.latitude,
            longitude = point.longitude,
            zoom = current.zoom.coerceAtLeast(MapViewportBounds.FOCUS_MIN_ZOOM),
            bearingDegrees = current.bearingDegrees,
            pitchDegrees = current.pitchDegrees
        )
        applyProgrammaticCamera(target, mode = MapCameraMode.FOLLOW_LOCATION, animate = animate)
    }

    override fun focusOnWaypoint(waypoint: Waypoint, animate: Boolean) {
        val current = _state.value.durable.camera
        val target = MapCameraPosition.normalized(
            latitude = waypoint.point.latitude,
            longitude = waypoint.point.longitude,
            zoom = current.zoom.coerceAtLeast(MapViewportBounds.FOCUS_MIN_ZOOM),
            bearingDegrees = current.bearingDegrees,
            pitchDegrees = current.pitchDegrees
        )
        _state.update { st ->
            st.copy(
                durable = st.durable.copy(
                    camera = target,
                    mode = MapCameraMode.FOCUS_DESTINATION,
                    selectedWaypointId = waypoint.id
                ),
                transient = st.transient.copy(movement = MapMovementState.PROGRAMMATIC)
            )
        }
        _pendingCommand.value = MapCameraCommand.MoveTo(
            camera = target,
            animate = animate,
            requestId = requestCounter.incrementAndGet()
        )
    }

    override fun focusOnBounds(bounds: GeoBounds, animate: Boolean) {
        val center = bounds.center()
        val span = maxOf(bounds.maxLat - bounds.minLat, bounds.maxLon - bounds.minLon).coerceAtLeast(0.001)
        val approxZoom = (kotlin.math.log2(360.0 / span) - 0.6).coerceIn(2.0, 15.0)
        val target = MapCameraPosition.normalized(
            latitude = center.latitude,
            longitude = center.longitude,
            zoom = approxZoom,
            bearingDegrees = 0.0,
            pitchDegrees = 0.0
        )
        applyProgrammaticCamera(target, mode = MapCameraMode.FREE, animate = animate)
    }

    override fun selectWaypoint(waypointId: String?) {
        _state.update { current ->
            if (current.durable.selectedWaypointId == waypointId) current
            else current.copy(
                durable = current.durable.copy(selectedWaypointId = waypointId),
                transient = current.transient.copy(pendingDropCoordinate = null)
            )
        }
    }

    override fun clearSelectedWaypoint() {
        selectWaypoint(null)
    }

    override fun selectMapCoordinate(point: GeoPoint?) {
        _state.update { current ->
            current.copy(
                durable = if (point != null) current.durable.copy(selectedWaypointId = null) else current.durable,
                transient = current.transient.copy(pendingDropCoordinate = point)
            )
        }
    }

    override fun clearDropCoordinate() {
        selectMapCoordinate(null)
    }

    override fun consumeCommand(requestId: Long) {
        if (_pendingCommand.value?.requestId == requestId) {
            _pendingCommand.value = null
        }
    }

    private fun applyProgrammaticCamera(
        target: MapCameraPosition,
        mode: MapCameraMode,
        animate: Boolean
    ) {
        _state.update { current ->
            current.copy(
                durable = current.durable.copy(camera = target, mode = mode),
                transient = current.transient.copy(movement = MapMovementState.PROGRAMMATIC)
            )
        }
        _pendingCommand.value = MapCameraCommand.MoveTo(
            camera = target,
            animate = animate,
            requestId = requestCounter.incrementAndGet()
        )
    }

    fun toPersistableMap(): Map<String, Any?> {
        val d = _state.value.durable
        return mapOf(
            KEY_LAT to d.camera.center.latitude,
            KEY_LON to d.camera.center.longitude,
            KEY_ZOOM to d.camera.zoom,
            KEY_BEARING to d.camera.bearingDegrees,
            KEY_PITCH to d.camera.pitchDegrees,
            KEY_MODE to d.mode.name,
            KEY_SELECTED_WP to d.selectedWaypointId,
            KEY_STYLE to d.styleTheme.name
        )
    }

    companion object {
        const val KEY_LAT = "map_cam_lat"
        const val KEY_LON = "map_cam_lon"
        const val KEY_ZOOM = "map_cam_zoom"
        const val KEY_BEARING = "map_cam_bearing"
        const val KEY_PITCH = "map_cam_pitch"
        const val KEY_MODE = "map_cam_mode"
        const val KEY_SELECTED_WP = "map_selected_wp"
        const val KEY_STYLE = "map_style_theme"

        fun fromPersistable(
            lat: Double?,
            lon: Double?,
            zoom: Double?,
            bearing: Double?,
            pitch: Double?,
            modeName: String?,
            selectedWaypointId: String?,
            styleName: String?
        ): DurableViewportState {
            val camera = MapCameraPosition.normalized(
                latitude = lat ?: MapViewportBounds.DEFAULT_CENTER.latitude,
                longitude = lon ?: MapViewportBounds.DEFAULT_CENTER.longitude,
                zoom = zoom ?: MapViewportBounds.DEFAULT_ZOOM,
                bearingDegrees = bearing ?: 0.0,
                pitchDegrees = pitch ?: 0.0
            )
            val mode = runCatching { MapCameraMode.valueOf(modeName.orEmpty()) }
                .getOrDefault(MapCameraMode.FREE)
            val style = runCatching { MapStyleTheme.valueOf(styleName.orEmpty()) }
                .getOrDefault(MapStyleTheme.AMOLED_DARK)
            return DurableViewportState(
                camera = camera,
                mode = mode,
                selectedWaypointId = selectedWaypointId?.takeIf { it.isNotBlank() },
                styleTheme = style
            )
        }
    }
}
