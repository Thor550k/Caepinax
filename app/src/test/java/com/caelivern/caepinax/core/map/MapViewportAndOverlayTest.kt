package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.navigation.DirectNavigationCalculator
import com.caelivern.caepinax.core.navigation.DirectNavigationState
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.CompassUnavailableReason
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapViewportAndOverlayTest {

    @Test
    fun cameraNormalizationClampsLatitudeWrapsLongitudeAndNormalizesBearing() {
        val cam = MapCameraPosition.normalized(
            latitude = 99.0,
            longitude = 190.5,
            zoom = 25.0,
            bearingDegrees = -45.0,
            pitchDegrees = 80.0
        )
        assertEquals(MapViewportBounds.MAX_LAT, cam.center.latitude, 1e-6)
        assertEquals(-169.5, cam.center.longitude, 1e-6)
        assertEquals(MapViewportBounds.MAX_ZOOM, cam.zoom, 1e-6)
        assertEquals(315.0, cam.bearingDegrees, 1e-6)
        assertEquals(MapViewportBounds.MAX_PITCH, cam.pitchDegrees, 1e-6)

        val nonFinite = MapCameraPosition.normalized(
            latitude = Double.NaN,
            longitude = Double.POSITIVE_INFINITY,
            zoom = Double.NaN,
            bearingDegrees = Double.NEGATIVE_INFINITY,
            pitchDegrees = Double.NaN
        )
        assertEquals(0.0, nonFinite.center.latitude, 1e-6)
        assertEquals(0.0, nonFinite.center.longitude, 1e-6)
        assertEquals(MapViewportBounds.DEFAULT_ZOOM, nonFinite.zoom, 1e-6)
        assertEquals(0.0, nonFinite.bearingDegrees, 1e-6)
        assertEquals(0.0, nonFinite.pitchDegrees, 1e-6)
    }

    @Test
    fun controllerPreventsCameraFeedbackLoopAndDropsFollowModeOnUserGesture() {
        val controller = MapViewportController()
        val livePt = GeoPoint(37.86, -119.53)
        controller.recenterOnLocation(livePt)
        assertEquals(MapCameraMode.FOLLOW_LOCATION, controller.state.value.durable.mode)
        val cmd = controller.pendingCommand.value
        assertNotNull(cmd)
        controller.consumeCommand(cmd!!.requestId)
        assertNull(controller.pendingCommand.value)

        // Renderer callback does NOT emit a new camera command (zero feedback loop).
        controller.onRendererCameraChanged(
            MapCameraPosition.normalized(37.87, -119.52, 15.0, 20.0, 0.0),
            fromUserGesture = true
        )
        assertNull(controller.pendingCommand.value)
        assertEquals(MapCameraMode.FREE, controller.state.value.durable.mode)
        assertEquals(20.0, controller.state.value.durable.camera.bearingDegrees, 1e-6)
    }

    @Test
    fun zoomResetNorthAndPersistableRoundTripPreserveViewportState() {
        val controller = MapViewportController()
        controller.zoomIn(animate = false)
        assertEquals(MapViewportBounds.DEFAULT_ZOOM + 1.0, controller.state.value.durable.camera.zoom, 1e-6)
        controller.zoomOut(animate = false)
        assertEquals(MapViewportBounds.DEFAULT_ZOOM, controller.state.value.durable.camera.zoom, 1e-6)

        controller.onRendererCameraChanged(
            MapCameraPosition.normalized(37.9, -119.6, 16.0, 123.0, 35.0),
            fromUserGesture = true
        )
        controller.resetNorth(animate = false)
        assertEquals(0.0, controller.state.value.durable.camera.bearingDegrees, 1e-6)
        assertEquals(0.0, controller.state.value.durable.camera.pitchDegrees, 1e-6)
        assertTrue(controller.pendingCommand.value is MapCameraCommand.ResetNorth)

        val wp = Waypoint(
            id = "wp-1",
            name = "Camp",
            point = GeoPoint(37.8651, -119.5383),
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            icon = WaypointIcon.CAMPSITE,
            color = WaypointColor.ALPINE_PINE
        )
        controller.focusOnWaypoint(wp, animate = false)
        controller.setStyleTheme(MapStyleTheme.HIGH_CONTRAST_LIGHT)

        val map = controller.toPersistableMap()
        val restored = MapViewportController.fromPersistable(
            lat = map[MapViewportController.KEY_LAT] as Double,
            lon = map[MapViewportController.KEY_LON] as Double,
            zoom = map[MapViewportController.KEY_ZOOM] as Double,
            bearing = map[MapViewportController.KEY_BEARING] as Double,
            pitch = map[MapViewportController.KEY_PITCH] as Double,
            modeName = map[MapViewportController.KEY_MODE] as String,
            selectedWaypointId = map[MapViewportController.KEY_SELECTED_WP] as String?,
            styleName = map[MapViewportController.KEY_STYLE] as String
        )
        assertEquals("wp-1", restored.selectedWaypointId)
        assertEquals(MapCameraMode.FOCUS_DESTINATION, restored.mode)
        assertEquals(MapStyleTheme.HIGH_CONTRAST_LIGHT, restored.styleTheme)
    }

    @Test
    fun overlayMapperReflectsWaypointFlagsLocationTrustAndDirectBearingLine() {
        val wp = Waypoint(
            id = "wp-2",
            name = "Tarn",
            point = GeoPoint(37.8700, -119.5350),
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            icon = WaypointIcon.WATER_SOURCE,
            color = WaypointColor.SKYSHELL_ICE,
            isFavorite = true
        )
        val liveFix = LocationState.LiveFix(
            sample = GnssFixSample(
                point = GeoPoint(37.8650, -119.5380),
                accuracyMeters = 8f,
                altitudeMeters = 2400.0,
                speedMps = 0f,
                movementBearingDeg = null,
                bearingAccuracyDeg = null,
                elapsedRealtimeNanos = 1_000L,
                bootCount = 1,
                provider = "simulated",
                isPrecisePermission = true
            ),
            ageMillis = 100L,
            satellites = null
        )
        val nav = DirectNavigationCalculator.compute(
            activeWaypoint = wp,
            locationState = liveFix,
            compassState = CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER),
            headingPreference = com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference.MAGNETIC,
            arrivalProximityMeters = 25
        )
        val overlay = MapOverlayMapper.build(listOf(wp), liveFix, nav, selectedWaypointId = wp.id)
        assertEquals(1, overlay.markers.size)
        assertTrue(overlay.markers[0].isFavorite)
        assertTrue(overlay.markers[0].isActiveDestination)
        assertTrue(overlay.markers[0].isSelected)
        assertEquals(UserLocationVisualTrust.LIVE, overlay.userLocation?.trust)
        assertNotNull(overlay.directBearingLine)
        assertTrue(overlay.directBearingLine!!.isLiveOrigin)
        assertFalse(overlay.directBearingLine!!.hasArrived)

        val approx = LocationState.DegradedFix(
            sample = liveFix.sample.copy(isPrecisePermission = false),
            ageMillis = 100L,
            reason = DegradedReason.APPROXIMATE_PERMISSION_ONLY,
            satellites = null
        )
        val approxOverlay = MapOverlayMapper.build(listOf(wp), approx, DirectNavigationState.Inactive, null)
        assertEquals(UserLocationVisualTrust.DEGRADED, approxOverlay.userLocation?.trust)
        assertNull(approxOverlay.directBearingLine)
    }
}
