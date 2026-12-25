package com.caelivern.caepinax.feature.map

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.map.MapCameraCommand
import com.caelivern.caepinax.core.map.MapCameraPosition
import com.caelivern.caepinax.core.map.MapMovementState
import com.caelivern.caepinax.core.map.MapOverlaySnapshot
import com.caelivern.caepinax.core.map.MapStyleTheme
import com.caelivern.caepinax.core.map.MapViewportContract
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "MapLibrePerf"
private const val ACCURACY_SOURCE_ID = "caepinax_accuracy_source"
private const val ACCURACY_FILL_LAYER_ID = "caepinax_accuracy_fill_layer"
private const val ACCURACY_LINE_LAYER_ID = "caepinax_accuracy_line_layer"
private const val BEARING_SOURCE_ID = "caepinax_bearing_line_source"
private const val BEARING_LAYER_ID = "caepinax_bearing_line_layer"
private const val USER_LOC_SOURCE_ID = "caepinax_user_location_source"
private const val USER_LOC_LAYER_ID = "caepinax_user_location_layer"
private const val WAYPOINTS_SOURCE_ID = "caepinax_waypoints_source"
private const val WAYPOINTS_LAYER_ID = "caepinax_waypoints_layer"

/**
 * Thin Compose `AndroidView` adapter wrapping MapLibre Native OpenGL ES behind [MapViewportContract].
 * Creates ONE [MapView] per composition lifecycle, handles lifecycle/low-memory cleanup,
 * updates only changed GeoJSON sources, and never leaks MapLibre types outside `feature/map`.
 */
@Composable
fun MapLibreViewportView(
    viewportContract: MapViewportContract,
    overlaySnapshot: MapOverlaySnapshot,
    styleTheme: MapStyleTheme,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val viewportState by viewportContract.state.collectAsState()
    val pendingCommand by viewportContract.pendingCommand.collectAsState()

    val initResult = remember(context) { MapLibreInitializer.ensureInitialized(context) }
    if (initResult.isFailure) {
        val err = initResult.exceptionOrNull()
        LaunchedEffect(err) {
            viewportContract.onRendererFailed(
                reason = "MapLibre initialization failed",
                detail = err?.message ?: err?.javaClass?.simpleName
            )
        }
        return
    }

    val startElapsedMs = remember { SystemClock.elapsedRealtime() }
    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
        }
    }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleRef by remember { mutableStateOf<Style?>(null) }
    var appliedStyleTheme by remember { mutableStateOf<MapStyleTheme?>(null) }
    var firstFrameLogged by remember { mutableStateOf(false) }

    val lastWpFingerprint = remember { arrayOf("") }
    val lastLocFingerprint = remember { arrayOf("") }
    val lastBearingFingerprint = remember { arrayOf("") }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() {
                mapView.onLowMemory()
            }
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                    mapView.onLowMemory()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        context.applicationContext.registerComponentCallbacks(callbacks)
        mapView.addOnDidFinishRenderingFrameListener { _, _, _ ->
            if (!firstFrameLogged) {
                firstFrameLogged = true
                val firstFrameMs = SystemClock.elapsedRealtime() - startElapsedMs
                Log.i(TAG, "First frame rendered in ${firstFrameMs}ms (OpenGL ES offline)")
                viewportContract.onFirstFrameRendered(firstFrameMs)
            }
        }
        mapView.addOnDidFailLoadingMapListener { errorMessage ->
            Log.w(TAG, "Map load failure: $errorMessage")
            viewportContract.onRendererFailed("Offline style failed to load", errorMessage)
        }
        mapView.getMapAsync { map ->
            mapRef = map
            val initMs = SystemClock.elapsedRealtime() - startElapsedMs
            Log.i(TAG, "MapLibreMap ready in ${initMs}ms (OpenGL ES)")
            viewportContract.onRendererInitialized("MapLibre OpenGL ES", initMs)

            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
            }

            val initialCam = viewportState.durable.camera
            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(initialCam.center.latitude, initialCam.center.longitude))
                .zoom(initialCam.zoom)
                .bearing(initialCam.bearingDegrees)
                .tilt(initialCam.pitchDegrees)
                .build()

            map.addOnCameraMoveStartedListener { reason ->
                val movement = when (reason) {
                    MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE -> MapMovementState.USER_GESTURE
                    else -> MapMovementState.PROGRAMMATIC
                }
                viewportContract.onRendererMovementChanged(movement)
            }

            map.addOnCameraIdleListener {
                val cp = map.cameraPosition
                val target = cp.target ?: return@addOnCameraIdleListener
                val fromUser = viewportContract.state.value.transient.movement == MapMovementState.USER_GESTURE
                viewportContract.onRendererCameraChanged(
                    camera = MapCameraPosition.normalized(
                        latitude = target.latitude,
                        longitude = target.longitude,
                        zoom = cp.zoom,
                        bearingDegrees = cp.bearing,
                        pitchDegrees = cp.tilt
                    ),
                    fromUserGesture = fromUser
                )
                viewportContract.onRendererMovementChanged(MapMovementState.IDLE)
            }

            map.addOnMapClickListener { latLng ->
                val screenPoint = map.projection.toScreenLocation(latLng)
                val hitPx = 24f * density
                val box = RectF(
                    screenPoint.x - hitPx,
                    screenPoint.y - hitPx,
                    screenPoint.x + hitPx,
                    screenPoint.y + hitPx
                )
                val hits = map.queryRenderedFeatures(box, WAYPOINTS_LAYER_ID)
                val wpId = hits.firstOrNull()?.getStringProperty("id")
                if (!wpId.isNullOrBlank()) {
                    viewportContract.selectWaypoint(wpId)
                    true
                } else {
                    false
                }
            }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            context.applicationContext.unregisterComponentCallbacks(callbacks)
            styleRef = null
            mapRef = null
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Apply style URI only when theme actually changes.
    LaunchedEffect(mapRef, styleTheme) {
        val map = mapRef ?: return@LaunchedEffect
        if (appliedStyleTheme == styleTheme && styleRef != null) return@LaunchedEffect
        appliedStyleTheme = styleTheme
        styleRef = null
        lastWpFingerprint[0] = ""
        lastLocFingerprint[0] = ""
        lastBearingFingerprint[0] = ""
        map.setStyle(Style.Builder().fromUri(styleTheme.assetUri)) { loadedStyle ->
            ensureOverlaySourcesAndLayers(loadedStyle, styleTheme == MapStyleTheme.HIGH_CONTRAST_LIGHT)
            styleRef = loadedStyle
        }
    }

    // Incrementally sync overlays when data fingerprints change.
    LaunchedEffect(styleRef, overlaySnapshot, styleTheme) {
        val style = styleRef ?: return@LaunchedEffect
        val isLight = styleTheme == MapStyleTheme.HIGH_CONTRAST_LIGHT
        syncOverlays(
            style = style,
            snapshot = overlaySnapshot,
            isLight = isLight,
            density = density,
            lastWpFingerprint = lastWpFingerprint,
            lastLocFingerprint = lastLocFingerprint,
            lastBearingFingerprint = lastBearingFingerprint
        )
    }

    // Execute one-shot camera commands without feedback loops.
    LaunchedEffect(mapRef, pendingCommand, reduceMotion) {
        val map = mapRef ?: return@LaunchedEffect
        val cmd = pendingCommand ?: return@LaunchedEffect
        val durationMs = if (reduceMotion || !cmd.animate) 0 else 320
        val update = when (cmd) {
            is MapCameraCommand.MoveTo -> CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(cmd.camera.center.latitude, cmd.camera.center.longitude))
                    .zoom(cmd.camera.zoom)
                    .bearing(cmd.camera.bearingDegrees)
                    .tilt(cmd.camera.pitchDegrees)
                    .build()
            )
            is MapCameraCommand.ResetNorth -> CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(map.cameraPosition.target)
                    .zoom(map.cameraPosition.zoom)
                    .bearing(0.0)
                    .tilt(0.0)
                    .build()
            )
        }
        if (durationMs == 0) {
            map.moveCamera(update)
        } else {
            map.animateCamera(update, durationMs)
        }
        viewportContract.consumeCommand(cmd.requestId)
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.testTag("maplibre_native_view")
    )
}

private fun ensureOverlaySourcesAndLayers(style: Style, isLight: Boolean) {
    if (style.getSource(ACCURACY_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(ACCURACY_SOURCE_ID))
    }
    if (style.getLayer(ACCURACY_FILL_LAYER_ID) == null) {
        style.addLayer(
            FillLayer(ACCURACY_FILL_LAYER_ID, ACCURACY_SOURCE_ID).withProperties(
                PropertyFactory.fillColor(Color.parseColor("#4FB8FF")),
                PropertyFactory.fillOpacity(if (isLight) 0.14f else 0.18f)
            )
        )
    }
    if (style.getLayer(ACCURACY_LINE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(ACCURACY_LINE_LAYER_ID, ACCURACY_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color.parseColor("#4FB8FF")),
                PropertyFactory.lineWidth(1.2f),
                PropertyFactory.lineOpacity(0.55f)
            )
        )
    }

    if (style.getSource(BEARING_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(BEARING_SOURCE_ID))
    }
    if (style.getLayer(BEARING_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(BEARING_LAYER_ID, BEARING_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color.parseColor("#4FB8FF")),
                PropertyFactory.lineWidth(2.6f),
                PropertyFactory.lineDasharray(arrayOf(3.0f, 2.0f)),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
            )
        )
    }

    if (style.getSource(USER_LOC_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(USER_LOC_SOURCE_ID))
    }
    if (style.getLayer(USER_LOC_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(USER_LOC_LAYER_ID, USER_LOC_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(Expression.get("iconKey")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }

    if (style.getSource(WAYPOINTS_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(WAYPOINTS_SOURCE_ID))
    }
    if (style.getLayer(WAYPOINTS_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(WAYPOINTS_LAYER_ID, WAYPOINTS_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(Expression.get("iconKey")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.textField(Expression.get("name")),
                PropertyFactory.textFont(arrayOf("Inter Regular")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textOffset(arrayOf(0f, 1.85f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isLight) Color.parseColor("#111A24") else Color.parseColor("#EAF2FA")),
                PropertyFactory.textHaloColor(if (isLight) Color.WHITE else Color.BLACK),
                PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOptional(true)
            )
        )
    }
}

private fun syncOverlays(
    style: Style,
    snapshot: MapOverlaySnapshot,
    isLight: Boolean,
    density: Float,
    lastWpFingerprint: Array<String>,
    lastLocFingerprint: Array<String>,
    lastBearingFingerprint: Array<String>
) {
    // 1. Waypoints
    val wpFingerprint = snapshot.markers.joinToString("|") {
        "${it.id}:${it.name}:${it.point.latitude}:${it.point.longitude}:${it.icon.storedName}:${it.color.storedName}:${it.isFavorite}:${it.isActiveDestination}:${it.isSelected}:$isLight"
    }
    if (wpFingerprint != lastWpFingerprint[0]) {
        lastWpFingerprint[0] = wpFingerprint
        val features = snapshot.markers.map { marker ->
            val (key, bitmap) = VesperMapMarkerBitmapFactory.getOrCreateWaypointBitmap(marker, isLight, density)
            if (style.getImage(key) == null) {
                style.addImage(key, bitmap)
            }
            Feature.fromGeometry(Point.fromLngLat(marker.point.longitude, marker.point.latitude)).apply {
                addStringProperty("id", marker.id)
                addStringProperty("name", marker.name)
                addStringProperty("iconKey", key)
            }
        }
        style.getSourceAs<GeoJsonSource>(WAYPOINTS_SOURCE_ID)
            ?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    // 2. User location & accuracy circle
    val loc = snapshot.userLocation
    val locFingerprint = loc?.let {
        "${it.point.latitude}:${it.point.longitude}:${it.accuracyMeters}:${it.trust}:$isLight"
    } ?: "none"
    if (locFingerprint != lastLocFingerprint[0]) {
        lastLocFingerprint[0] = locFingerprint
        if (loc == null) {
            style.getSourceAs<GeoJsonSource>(USER_LOC_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            style.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        } else {
            val (key, bitmap) = VesperMapMarkerBitmapFactory.getOrCreateUserLocationBitmap(loc.trust, isLight, density)
            if (style.getImage(key) == null) {
                style.addImage(key, bitmap)
            }
            val locFeature = Feature.fromGeometry(Point.fromLngLat(loc.point.longitude, loc.point.latitude)).apply {
                addStringProperty("iconKey", key)
            }
            style.getSourceAs<GeoJsonSource>(USER_LOC_SOURCE_ID)
                ?.setGeoJson(FeatureCollection.fromFeature(locFeature))

            val accMeters = loc.accuracyMeters?.toDouble()
            if (accMeters != null && accMeters > 1.0 && accMeters.isFinite()) {
                val poly = buildAccuracyPolygon(loc.point, accMeters)
                style.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE_ID)
                    ?.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(poly)))
            } else {
                style.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE_ID)
                    ?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            }
        }
    }

    // 3. Direct straight-line bearing indicator (NOT a navigable route)
    val bearing = snapshot.directBearingLine
    val bearingFingerprint = bearing?.let {
        "${it.origin.latitude}:${it.origin.longitude}:${it.destination.latitude}:${it.destination.longitude}:${it.isLiveOrigin}:${it.hasArrived}"
    } ?: "none"
    if (bearingFingerprint != lastBearingFingerprint[0]) {
        lastBearingFingerprint[0] = bearingFingerprint
        if (bearing == null) {
            style.getSourceAs<GeoJsonSource>(BEARING_SOURCE_ID)
                ?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        } else {
            val line = LineString.fromLngLats(
                listOf(
                    Point.fromLngLat(bearing.origin.longitude, bearing.origin.latitude),
                    Point.fromLngLat(bearing.destination.longitude, bearing.destination.latitude)
                )
            )
            style.getSourceAs<GeoJsonSource>(BEARING_SOURCE_ID)
                ?.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(line)))
        }
    }
}

private fun buildAccuracyPolygon(center: GeoPoint, radiusMeters: Double, steps: Int = 36): Polygon {
    val earthRadiusM = 6_371_000.0
    val angDist = radiusMeters / earthRadiusM
    val lat1 = Math.toRadians(center.latitude)
    val lon1 = Math.toRadians(center.longitude)
    val ring = ArrayList<Point>(steps + 1)
    for (i in 0..steps) {
        val brg = 2.0 * Math.PI * (i % steps) / steps
        val lat2 = asin(sin(lat1) * cos(angDist) + cos(lat1) * sin(angDist) * cos(brg))
        val lon2 = lon1 + atan2(
            sin(brg) * sin(angDist) * cos(lat1),
            cos(angDist) - sin(lat1) * sin(lat2)
        )
        ring += Point.fromLngLat(Math.toDegrees(lon2), Math.toDegrees(lat2))
    }
    return Polygon.fromLngLats(listOf(ring))
}
