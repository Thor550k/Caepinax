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
import com.caelivern.caepinax.core.designsystem.theme.MapCartographyConfig
import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.map.BuiltOfflineStyle
import com.caelivern.caepinax.core.map.EnabledRegionSource
import com.caelivern.caepinax.core.map.MapCameraCommand
import com.caelivern.caepinax.core.map.MapCameraPosition
import com.caelivern.caepinax.core.map.MapLayerCategory
import com.caelivern.caepinax.core.map.MapMovementState
import com.caelivern.caepinax.core.map.MapOverlaySnapshot
import com.caelivern.caepinax.core.map.MapStyleTheme
import com.caelivern.caepinax.core.map.MapViewportContract
import com.caelivern.caepinax.core.map.OfflineMapStyleBuilder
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
private const val TRAILS_SAVED_SOURCE_ID = "caepinax_trails_saved_source"
private const val TRAILS_SAVED_LAYER_ID = "caepinax_trails_saved_layer"
private const val TRAIL_ACTIVE_SOURCE_ID = "caepinax_trail_active_source"
private const val TRAIL_ACTIVE_LAYER_ID = "caepinax_trail_active_layer"
private const val USER_LOC_SOURCE_ID = "caepinax_user_location_source"
private const val USER_LOC_LAYER_ID = "caepinax_user_location_layer"
private const val WAYPOINTS_SOURCE_ID = "caepinax_waypoints_source"
private const val WAYPOINTS_ICON_LAYER_ID = "caepinax_waypoints_icon_layer"
private const val WAYPOINTS_LABEL_LAYER_ID = "caepinax_waypoints_label_layer"

/**
 * Thin Compose `AndroidView` adapter wrapping MapLibre Native OpenGL ES behind [MapViewportContract].
 *
 * Phase 5B enhancements:
 * - Builds offline Style Spec v8 JSON supporting local `pmtiles://file://` vector regions + demo fixture.
 * - Toggles all 9 [MapLayerVisibility] settings in-place WITHOUT reloading the style.
 * - Supports long-press map coordinate selection for deliberate waypoint creation.
 */
@Composable
fun MapLibreViewportView(
    viewportContract: MapViewportContract,
    overlaySnapshot: MapOverlaySnapshot,
    styleTheme: MapStyleTheme,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    enabledRegions: List<EnabledRegionSource> = emptyList(),
    showDemoBasemap: Boolean = true,
    layerVisibility: MapLayerVisibility = MapLayerVisibility(),
    cartography: MapCartographyConfig = MapCartographyConfig()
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
    var builtMeta by remember { mutableStateOf<BuiltOfflineStyle?>(null) }
    var layerCategoryIds by remember { mutableStateOf<Map<MapLayerCategory, List<String>>>(emptyMap()) }
    var appliedStyleSignature by remember { mutableStateOf("") }
    var firstFrameLogged by remember { mutableStateOf(false) }

    val lastWpFingerprint = remember { arrayOf("") }
    val lastLocFingerprint = remember { arrayOf("") }
    val lastBearingFingerprint = remember { arrayOf("") }
    val lastTrailsFingerprint = remember { arrayOf("") }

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
                Log.i(TAG, "First frame rendered in ${firstFrameMs}ms (OpenGL ES offline, regions=${enabledRegions.size})")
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
                val hits = map.queryRenderedFeatures(box, WAYPOINTS_ICON_LAYER_ID, WAYPOINTS_LABEL_LAYER_ID)
                val wpId = hits.firstOrNull()?.getStringProperty("id")
                if (!wpId.isNullOrBlank()) {
                    viewportContract.selectWaypoint(wpId)
                    true
                } else {
                    false
                }
            }

            map.addOnMapLongClickListener { latLng ->
                viewportContract.selectMapCoordinate(GeoPoint(latLng.latitude, latLng.longitude))
                true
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

    // Reload style ONLY when theme, enabled region list/priority, demo toggle, or structural style fields change.
    val safeCarto = cartography.sanitized()
    val regionSignature = remember(enabledRegions) {
        enabledRegions.joinToString("|") { "${it.region.id}:${it.region.priority}:${it.region.enabled}" }
    }
    val styleSignature = "${styleTheme.name}#$showDemoBasemap#$regionSignature#${safeCarto.preset.name}#${safeCarto.labelDensity.name}#${safeCarto.roadWidthMultiplier}#${safeCarto.highContrastLabels}"
    LaunchedEffect(mapRef, styleSignature) {
        val map = mapRef ?: return@LaunchedEffect
        if (appliedStyleSignature == styleSignature && styleRef != null) return@LaunchedEffect
        appliedStyleSignature = styleSignature
        styleRef = null
        lastWpFingerprint[0] = ""
        lastLocFingerprint[0] = ""
        lastBearingFingerprint[0] = ""
        lastTrailsFingerprint[0] = ""

        val styleStart = SystemClock.elapsedRealtime()
        val built = OfflineMapStyleBuilder.buildStyle(
            theme = styleTheme,
            enabledRegions = enabledRegions,
            includeDemoBasemap = showDemoBasemap,
            visibility = layerVisibility,
            cartography = safeCarto
        )
        if (!OfflineMapStyleBuilder.validateStyleJson(built.json)) {
            viewportContract.onRendererFailed("Invalid offline style configuration", "Style JSON validation failed")
            return@LaunchedEffect
        }
        builtMeta = built
        layerCategoryIds = built.layerIdsByCategory
        map.setStyle(Style.Builder().fromJson(built.json)) { loadedStyle ->
            ensureOverlaySourcesAndLayers(loadedStyle, styleTheme == MapStyleTheme.HIGH_CONTRAST_LIGHT, layerVisibility, safeCarto)
            styleRef = loadedStyle
            Log.i(
                TAG,
                "Style loaded in ${SystemClock.elapsedRealtime() - styleStart}ms (theme=${styleTheme.name}, preset=${safeCarto.preset.name}, demo=$showDemoBasemap, pmtiles=${enabledRegions.size})"
            )
        }
    }

    // Apply all 9 layer visibility flags, opacities, and marker scale IN-PLACE without reloading the style.
    LaunchedEffect(styleRef, layerVisibility, layerCategoryIds, builtMeta, safeCarto) {
        val style = styleRef ?: return@LaunchedEffect
        fun setVis(layerId: String, visible: Boolean) {
            style.getLayer(layerId)?.setProperties(
                PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
            )
        }
        layerCategoryIds[MapLayerCategory.WATER_NATURAL]?.forEach { setVis(it, layerVisibility.showWaterAndNatural) }
        layerCategoryIds[MapLayerCategory.ROADS_BUILDINGS]?.forEach { setVis(it, layerVisibility.showRoadsAndBuildings) }
        layerCategoryIds[MapLayerCategory.ADMIN_BOUNDARIES]?.forEach { setVis(it, layerVisibility.showAdminBoundaries) }
        layerCategoryIds[MapLayerCategory.GEO_LABELS]?.forEach { setVis(it, layerVisibility.showGeographicLabels) }
        layerCategoryIds[MapLayerCategory.COORDINATE_GRID]?.forEach { setVis(it, layerVisibility.showCoordinateGrid) }

        builtMeta?.let { meta ->
            meta.waterFillLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.fillOpacity(safeCarto.waterOpacity))
            }
            meta.waterLineLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.lineOpacity(safeCarto.waterOpacity))
            }
            meta.landcoverFillLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.fillOpacity(safeCarto.landcoverOpacity))
            }
            meta.roadLineLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.lineOpacity(safeCarto.roadsOpacity))
            }
            meta.buildingFillLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.fillOpacity((safeCarto.roadsOpacity * 0.85f).coerceIn(0.15f, 1.0f)))
            }
            meta.boundaryLineLayerIds.forEach { id ->
                style.getLayer(id)?.setProperties(PropertyFactory.lineOpacity(safeCarto.boundariesOpacity))
            }
        }

        val scale = safeCarto.markerScale.factor
        val hc = safeCarto.highContrastLabels
        style.getLayer(WAYPOINTS_ICON_LAYER_ID)?.setProperties(
            PropertyFactory.iconSize(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(6, 0.68f * scale),
                    Expression.stop(12, 1.0f * scale),
                    Expression.stop(16, 1.22f * scale)
                )
            )
        )
        style.getLayer(WAYPOINTS_LABEL_LAYER_ID)?.setProperties(
            PropertyFactory.textSize((12f * scale) + if (hc) 1f else 0f),
            PropertyFactory.textHaloWidth(if (hc) 2.4f else 1.6f)
        )

        setVis(WAYPOINTS_ICON_LAYER_ID, layerVisibility.showSavedWaypoints)
        setVis(WAYPOINTS_LABEL_LAYER_ID, layerVisibility.showSavedWaypoints && layerVisibility.showWaypointLabels)
        setVis(USER_LOC_LAYER_ID, layerVisibility.showUserLocationAndAccuracy)
        setVis(ACCURACY_FILL_LAYER_ID, layerVisibility.showUserLocationAndAccuracy)
        setVis(ACCURACY_LINE_LAYER_ID, layerVisibility.showUserLocationAndAccuracy)
        setVis(BEARING_LAYER_ID, layerVisibility.showDirectNavigation)
        setVis(TRAILS_SAVED_LAYER_ID, layerVisibility.showRecordedTrails)
        setVis(TRAIL_ACTIVE_LAYER_ID, layerVisibility.showRecordedTrails)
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
            lastBearingFingerprint = lastBearingFingerprint,
            lastTrailsFingerprint = lastTrailsFingerprint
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

private fun ensureOverlaySourcesAndLayers(
    style: Style,
    isLight: Boolean,
    vis: MapLayerVisibility,
    cartography: MapCartographyConfig
) {
    fun propVis(enabled: Boolean): String = if (enabled) Property.VISIBLE else Property.NONE
    val scale = cartography.markerScale.factor
    val hc = cartography.highContrastLabels

    if (style.getSource(ACCURACY_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(ACCURACY_SOURCE_ID))
    }
    if (style.getLayer(ACCURACY_FILL_LAYER_ID) == null) {
        style.addLayer(
            FillLayer(ACCURACY_FILL_LAYER_ID, ACCURACY_SOURCE_ID).withProperties(
                PropertyFactory.fillColor(Color.parseColor("#4FB8FF")),
                PropertyFactory.fillOpacity(if (isLight) 0.14f else 0.18f),
                PropertyFactory.visibility(propVis(vis.showUserLocationAndAccuracy))
            )
        )
    }
    if (style.getLayer(ACCURACY_LINE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(ACCURACY_LINE_LAYER_ID, ACCURACY_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color.parseColor("#4FB8FF")),
                PropertyFactory.lineWidth(1.2f),
                PropertyFactory.lineOpacity(0.55f),
                PropertyFactory.visibility(propVis(vis.showUserLocationAndAccuracy))
            )
        )
    }

    if (style.getSource(TRAILS_SAVED_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(TRAILS_SAVED_SOURCE_ID))
    }
    if (style.getLayer(TRAILS_SAVED_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(TRAILS_SAVED_LAYER_ID, TRAILS_SAVED_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(if (isLight) Color.parseColor("#0077B6") else Color.parseColor("#22D3EE")),
                PropertyFactory.lineWidth(3.2f),
                PropertyFactory.lineOpacity(0.88f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.visibility(propVis(vis.showRecordedTrails))
            )
        )
    }

    if (style.getSource(TRAIL_ACTIVE_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(TRAIL_ACTIVE_SOURCE_ID))
    }
    if (style.getLayer(TRAIL_ACTIVE_LAYER_ID) == null) {
        style.addLayer(
            LineLayer(TRAIL_ACTIVE_LAYER_ID, TRAIL_ACTIVE_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(if (isLight) Color.parseColor("#059669") else Color.parseColor("#34D399")),
                PropertyFactory.lineWidth(4.2f),
                PropertyFactory.lineOpacity(0.95f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.visibility(propVis(vis.showRecordedTrails))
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
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.visibility(propVis(vis.showDirectNavigation))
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
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.visibility(propVis(vis.showUserLocationAndAccuracy))
            )
        )
    }

    if (style.getSource(WAYPOINTS_SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(WAYPOINTS_SOURCE_ID))
    }
    if (style.getLayer(WAYPOINTS_ICON_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(WAYPOINTS_ICON_LAYER_ID, WAYPOINTS_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(Expression.get("iconKey")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(6, 0.68f * scale),
                        Expression.stop(12, 1.0f * scale),
                        Expression.stop(16, 1.22f * scale)
                    )
                ),
                PropertyFactory.visibility(propVis(vis.showSavedWaypoints))
            )
        )
    }
    if (style.getLayer(WAYPOINTS_LABEL_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(WAYPOINTS_LABEL_LAYER_ID, WAYPOINTS_SOURCE_ID).withProperties(
                PropertyFactory.textField(Expression.get("name")),
                PropertyFactory.textFont(arrayOf("Inter Regular")),
                PropertyFactory.textSize((12f * scale) + if (hc) 1f else 0f),
                PropertyFactory.textOffset(arrayOf(0f, 1.85f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isLight) Color.parseColor("#111A24") else Color.parseColor("#EAF2FA")),
                PropertyFactory.textHaloColor(if (isLight) Color.WHITE else Color.BLACK),
                PropertyFactory.textHaloWidth(if (hc) 2.4f else 1.6f),
                PropertyFactory.textOptional(true),
                PropertyFactory.visibility(propVis(vis.showSavedWaypoints && vis.showWaypointLabels))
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
    lastBearingFingerprint: Array<String>,
    lastTrailsFingerprint: Array<String>
) {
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

    // Serialize each contiguous trail segment as its own LineString Feature so gaps are never bridged.
    val trailsFingerprint = snapshot.trails.joinToString("|") { trail ->
        val segSummary = trail.segments.joinToString(";") { seg ->
            val first = seg.firstOrNull()
            val last = seg.lastOrNull()
            "${seg.size}:${first?.latitude},${first?.longitude}->${last?.latitude},${last?.longitude}"
        }
        "${trail.trailId}:${trail.isActiveRecording}:${trail.isSelected}:$segSummary"
    }
    if (trailsFingerprint != lastTrailsFingerprint[0]) {
        lastTrailsFingerprint[0] = trailsFingerprint
        val savedFeatures = ArrayList<Feature>()
        val activeFeatures = ArrayList<Feature>()
        for (trail in snapshot.trails) {
            for (seg in trail.segments) {
                if (seg.size < 2) continue
                val pts = seg.map { Point.fromLngLat(it.longitude, it.latitude) }
                val feature = Feature.fromGeometry(LineString.fromLngLats(pts)).apply {
                    addStringProperty("trailId", trail.trailId)
                    addStringProperty("name", trail.name)
                }
                if (trail.isActiveRecording) {
                    activeFeatures.add(feature)
                } else {
                    savedFeatures.add(feature)
                }
            }
        }
        style.getSourceAs<GeoJsonSource>(TRAILS_SAVED_SOURCE_ID)
            ?.setGeoJson(FeatureCollection.fromFeatures(savedFeatures))
        style.getSourceAs<GeoJsonSource>(TRAIL_ACTIVE_SOURCE_ID)
            ?.setGeoJson(FeatureCollection.fromFeatures(activeFeatures))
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
