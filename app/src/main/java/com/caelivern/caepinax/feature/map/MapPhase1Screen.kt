package com.caelivern.caepinax.feature.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.components.CaepinaxToggleCard
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.icons.NexusIconBadge
import com.caelivern.caepinax.core.designsystem.surface.CaepinaxSurfaceDefaults
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CartographicPreset
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxMotion
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.theme.MapCartographyConfig
import com.caelivern.caepinax.core.designsystem.theme.MapLabelDensity
import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.designsystem.theme.MapMarkerScale
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import com.caelivern.caepinax.core.designsystem.theme.colorFromHex
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.location.CoordinateFormatterRegistry
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.UnitFormatter
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.map.EnabledRegionSource
import com.caelivern.caepinax.core.map.MapOverlayMapper
import com.caelivern.caepinax.core.map.MapReadinessState
import com.caelivern.caepinax.core.map.MapStyleTheme
import com.caelivern.caepinax.core.map.MapTrailPolylineOverlay
import com.caelivern.caepinax.core.map.MapViewportContract
import com.caelivern.caepinax.core.map.MapViewportController
import com.caelivern.caepinax.core.map.OfflineMapStyleBuilder
import com.caelivern.caepinax.core.trails.engine.TrailDistanceCalculator
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.feature.trails.TrailRecordingUiState
import com.caelivern.caepinax.feature.trails.TrailsPanelDialog
import com.caelivern.caepinax.core.navigation.DirectNavigationCalculator
import com.caelivern.caepinax.core.navigation.DirectNavigationState
import com.caelivern.caepinax.core.navigation.NavigationLocationTrust
import com.caelivern.caepinax.core.offline.CoverageStatus
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.compass.LocalCaepinaxHeadingPreference
import com.caelivern.caepinax.feature.compass.MapHeadingHudPill
import com.caelivern.caepinax.feature.location.GpsStatusPill
import com.caelivern.caepinax.feature.location.GpsTelemetryDialog
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationActions
import com.caelivern.caepinax.feature.location.statusToneColor
import com.caelivern.caepinax.feature.waypoints.toCartoSymbol
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Primary Map Screen backed by MapLibre Native OpenGL ES behind [MapViewportContract],
 * with graceful fallback to [CartographicGraticuleCanvas] whenever native rendering is
 * unavailable or fails to initialize.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapPhase1Screen(
    immersiveMode: Boolean,
    onImmersiveModeChange: (Boolean) -> Unit,
    coldStartDismissed: Boolean,
    preferencesStore: CaepinaxPreferencesStore,
    onOpenOffline: () -> Unit,
    onOpenCompass: () -> Unit,
    onOpenSettings: () -> Unit,
    bottomBarClearanceDp: Int,
    modifier: Modifier = Modifier,
    navigationState: DirectNavigationState = DirectNavigationState.Inactive,
    onClearDestination: () -> Unit = {},
    waypoints: List<Waypoint> = emptyList(),
    onSetActiveDestination: (String?) -> Unit = {},
    viewportContract: MapViewportContract? = null,
    arrivalProximityMeters: Int = 25,
    enabledRegions: List<EnabledRegionSource> = emptyList(),
    showDemoBasemap: Boolean = true,
    layerVisibility: MapLayerVisibility = MapLayerVisibility(),
    cartography: MapCartographyConfig = MapCartographyConfig(),
    onCreateWaypointAtCoordinate: (String, GeoPoint) -> Unit = { _, _ -> },
    trailUiState: TrailRecordingUiState = TrailRecordingUiState(),
    trailOverlays: List<MapTrailPolylineOverlay> = emptyList(),
    onStartTrailRecording: (String) -> Unit = {},
    onPauseTrailRecording: () -> Unit = {},
    onResumeTrailRecording: () -> Unit = {},
    onStopTrailRecording: () -> Unit = {},
    onResumeInterruptedTrail: (String) -> Unit = {},
    onFinishInterruptedTrail: (String) -> Unit = {},
    onToggleTrailOnMap: (String) -> Unit = {},
    onDeleteTrail: (String) -> Unit = {}
) {
    val tokens = LocalCaepinaxTheme.current
    val unitSystem = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current
    val motion = LocalCaepinaxMotion.current
    val scope = rememberCoroutineScope()
    val locationState = LocalCaepinaxLocation.current
    val locationActions = LocalCaepinaxLocationActions.current
    val compassState = LocalCaepinaxCompass.current
    val headingPref = LocalCaepinaxHeadingPreference.current
    val rendererMode = LocalCaepinaxMapRendererMode.current

    val fallbackController = remember { MapViewportController() }
    val controller = viewportContract ?: fallbackController
    val viewportState by controller.state.collectAsState()

    val styleTheme = when (tokens.surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> MapStyleTheme.AMOLED_DARK
        SurfaceMode.SMOKY_SLATE -> MapStyleTheme.SMOKY_SLATE
        SurfaceMode.HIGH_CONTRAST_LIGHT -> MapStyleTheme.HIGH_CONTRAST_LIGHT
    }
    LaunchedEffect(styleTheme) {
        controller.setStyleTheme(styleTheme)
    }

    val overlaySnapshot = remember(
        waypoints,
        locationState,
        navigationState,
        viewportState.durable.selectedWaypointId,
        trailOverlays
    ) {
        MapOverlayMapper.build(
            waypoints = waypoints,
            locationState = locationState,
            navigationState = navigationState,
            selectedWaypointId = viewportState.durable.selectedWaypointId,
            trails = trailOverlays
        )
    }

    // Evict stale waypoint selection automatically when a waypoint is deleted.
    LaunchedEffect(waypoints, viewportState.durable.selectedWaypointId) {
        val selId = viewportState.durable.selectedWaypointId
        if (selId != null && waypoints.none { it.id == selId }) {
            controller.clearSelectedWaypoint()
        }
    }

    val selectedWaypoint = remember(viewportState.durable.selectedWaypointId, waypoints) {
        viewportState.durable.selectedWaypointId?.let { id -> waypoints.firstOrNull { it.id == id } }
    }
    val pendingDrop = viewportState.transient.pendingDropCoordinate

    var showGpsDetail by rememberSaveable { mutableStateOf(false) }
    var showLayerManager by rememberSaveable { mutableStateOf(false) }
    var showTrailsPanel by rememberSaveable { mutableStateOf(false) }
    var dropWaypointName by rememberSaveable { mutableStateOf("") }
    val locationTone = LocationPresentation.status(locationState, unitSystem).tone
    val locateTint = statusToneColor(locationTone, tokens)
    val telemetryView = LocationPresentation.telemetry(locationState, unitSystem, coordFormat)
    val userPoint = locationState.displaySampleOrNull()?.point
    val useFallback = rendererMode == MapRendererMode.SIMULATED_FALLBACK ||
        viewportState.transient.readiness is MapReadinessState.Fallback
    val coverageStatus = remember(viewportState.durable.camera.center, enabledRegions, showDemoBasemap) {
        OfflineMapStyleBuilder.computeCoverageStatus(
            center = viewportState.durable.camera.center,
            enabledRegions = enabledRegions.map { it.region },
            demoBasemapEnabled = showDemoBasemap
        )
    }

    if (showGpsDetail) {
        GpsTelemetryDialog(
            state = locationState,
            units = unitSystem,
            format = coordFormat,
            onDismiss = { showGpsDetail = false }
        )
    }

    if (showTrailsPanel) {
        TrailsPanelDialog(
            uiState = trailUiState,
            onStartRecording = onStartTrailRecording,
            onPauseRecording = onPauseTrailRecording,
            onResumeRecording = onResumeTrailRecording,
            onStopRecording = onStopTrailRecording,
            onResumeInterrupted = onResumeInterruptedTrail,
            onFinishInterrupted = onFinishInterruptedTrail,
            onToggleTrailOnMap = onToggleTrailOnMap,
            onDeleteTrail = onDeleteTrail,
            onDismiss = { showTrailsPanel = false }
        )
    }

    if (showLayerManager) {
        MapLayerManagerDialog(
            visibility = layerVisibility,
            cartography = cartography,
            onUpdate = { updated ->
                scope.launch { preferencesStore.setMapLayerVisibility(updated) }
            },
            onResetDefaults = {
                scope.launch { preferencesStore.resetMapLayerDefaults() }
            },
            onUpdateCartography = { updated ->
                scope.launch { preferencesStore.setMapCartography(updated) }
            },
            onApplyPreset = { preset ->
                scope.launch { preferencesStore.applyCartographicPreset(preset) }
            },
            onResetCartographyDefaults = {
                scope.launch { preferencesStore.resetMapCartographyDefaults() }
            },
            onDismiss = { showLayerManager = false }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .testTag("map_screen")
    ) {
        if (useFallback) {
            CartographicGraticuleCanvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("map_fallback_canvas")
            )
        } else {
            MapLibreViewportView(
                viewportContract = controller,
                overlaySnapshot = overlaySnapshot,
                styleTheme = styleTheme,
                reduceMotion = motion.reduceMotion,
                modifier = Modifier.fillMaxSize(),
                enabledRegions = enabledRegions,
                showDemoBasemap = showDemoBasemap,
                layerVisibility = layerVisibility,
                cartography = cartography
            )
        }

        // Top Floating HUD
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!immersiveMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.PillShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("map_search_pill"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CartoGlyph(
                        symbol = CartoSymbol.Search,
                        tint = tokens.accentGraphic,
                        size = 20.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Search waypoints, regional POIs, or ${coordFormat.code}…",
                        fontSize = 14.sp,
                        color = tokens.secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(role = Role.Button) { showTrailsPanel = true }
                            .testTag("map_trails_button")
                            .semantics { contentDescription = "Open local trail recorder" },
                        contentAlignment = Alignment.Center
                    ) {
                        CartoGlyph(
                            symbol = CartoSymbol.Trail,
                            tint = if (trailUiState.activeSession != null) tokens.telemetryLive else tokens.accentGraphic,
                            size = 20.dp,
                            describe = false
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(role = Role.Button) { showLayerManager = true }
                            .testTag("map_layers_button")
                            .semantics { contentDescription = "Open map layer manager" },
                        contentAlignment = Alignment.Center
                    ) {
                        CartoGlyph(
                            symbol = CartoSymbol.Layers,
                            tint = tokens.accentGraphic,
                            size = 20.dp,
                            describe = false
                        )
                    }
                }
            }

            // Essential Telemetry Row — retained in both Standard and Immersive Map Modes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GpsStatusPill(
                    state = locationState,
                    units = unitSystem,
                    useMapHudSurface = true,
                    onClick = { showGpsDetail = true },
                    modifier = Modifier.testTag("map_gps_status_pill")
                )

                MapHeadingHudPill(
                    compassState = compassState,
                    preference = headingPref,
                    onClick = onOpenCompass,
                    modifier = Modifier.testTag("map_heading_pill")
                )
            }

            // Active Trail Recording HUD Banner
            val activeTrail = trailUiState.activeSession
            if (activeTrail != null) {
                val isRec = activeTrail.status == TrailSessionStatus.RECORDING
                val dur = TrailDistanceCalculator.formatDuration(trailUiState.elapsedActiveMs)
                val dist = UnitFormatter.formatDistance(activeTrail.distanceMeters, unitSystem) ?: "0 m"
                SafeFontScope {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape, active = true)
                            .clickable(role = Role.Button) { showTrailsPanel = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("map_trail_recording_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CartoGlyph(
                            symbol = if (isRec) CartoSymbol.Record else CartoSymbol.Pause,
                            tint = if (isRec) tokens.telemetryLive else tokens.telemetryWarning,
                            size = 18.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activeTrail.status.displayLabel} · ${activeTrail.name}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = tokens.accentHeading,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$dur · $dist · ${activeTrail.pointCount} pts",
                                style = tabularTelemetryStyle(fontSizeSp = 11f),
                                color = tokens.secondaryInk,
                                maxLines = 1
                            )
                        }
                        if (!immersiveMode) {
                            CaepinaxOptionButton(
                                text = if (isRec) "Pause" else "Resume",
                                onClick = { if (isRec) onPauseTrailRecording() else onResumeTrailRecording() }
                            )
                        }
                    }
                }
            } else if (!immersiveMode && trailUiState.interruptedSessions.isNotEmpty()) {
                val firstInterrupted = trailUiState.interruptedSessions.first()
                SafeFontScope {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                            .clickable(role = Role.Button) { showTrailsPanel = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("trail_interrupted_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CartoGlyph(
                            symbol = CartoSymbol.Warning,
                            tint = tokens.telemetryWarning,
                            size = 18.dp
                        )
                        Text(
                            text = "Interrupted trail: ${firstInterrupted.name} (${firstInterrupted.pointCount} pts)",
                            fontSize = 12.sp,
                            color = tokens.primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        CaepinaxOptionButton(
                            text = "Review",
                            onClick = { showTrailsPanel = true }
                        )
                    }
                }
            }

            // Active Waypoint Banner
            if (navigationState is DirectNavigationState.Active) {
                val dist = UnitFormatter.formatDistance(navigationState.distanceMeters, unitSystem) ?: "—"
                val brg = UnitFormatter.formatBearingDegrees(navigationState.displayBearingDeg?.toFloat()) ?: "—"
                SafeFontScope {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape, active = true)
                            .clickable(role = Role.Button) {
                                controller.focusOnWaypoint(navigationState.waypoint)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("map_active_waypoint_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CartoGlyph(
                            symbol = if (navigationState.hasArrived) CartoSymbol.Arrival else CartoSymbol.Navigate,
                            tint = if (navigationState.hasArrived) tokens.telemetryLive else tokens.accentGraphic,
                            size = 18.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = navigationState.waypoint.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = tokens.accentHeading,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("Direct · ")
                                    append(dist)
                                    append(" · ")
                                    append(brg)
                                    if (navigationState.hasArrived) append(" · Arrived")
                                    else if (navigationState.locationTrust != NavigationLocationTrust.LIVE) append(" · Not live")
                                },
                                style = tabularTelemetryStyle(fontSizeSp = 11f),
                                color = if (navigationState.hasArrived) tokens.telemetryLive else tokens.secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!immersiveMode) {
                            CaepinaxOptionButton(
                                text = "Stop",
                                onClick = onClearDestination,
                                modifier = Modifier.testTag("map_stop_navigation")
                            )
                        }
                    }
                }
            }

            if (!immersiveMode && !coldStartDismissed) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                        .padding(14.dp)
                        .testTag("cold_start_readiness_card"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Offline-First Ready",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    Text(
                        text = "No account, internet connection, or location permission is required. MapLibre Native renders offline cartographic data locally using a synthetic demonstration fixture.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = tokens.secondaryInk
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (locationState is LocationState.PermissionDenied) {
                            CaepinaxOptionButton(
                                text = "Enable GPS",
                                onClick = locationActions.requestPermission,
                                modifier = Modifier.testTag("cold_start_enable_gps")
                            )
                        }
                        CaepinaxOptionButton(text = "Offline Maps", onClick = onOpenOffline)
                        CaepinaxOptionButton(text = "Appearance", onClick = onOpenSettings)
                        CaepinaxOptionButton(
                            text = "Dismiss",
                            onClick = {
                                scope.launch { preferencesStore.setColdStartBannerDismissed(true) }
                            }
                        )
                    }
                }
            }

            // Status / Coverage / Data Disclosure Pill
            if (!immersiveMode) {
                val readiness = viewportState.transient.readiness
                val label = when {
                    useFallback -> "Fallback Grid · Renderer Unavailable"
                    readiness !is MapReadinessState.Ready || !readiness.firstFrameRendered -> "Loading offline map…"
                    coverageStatus is CoverageStatus.CoveredByRegions ->
                        "Offline: ${coverageStatus.regionNames.first()}"
                    coverageStatus is CoverageStatus.MissingCoverage ->
                        "No Offline Coverage Here"
                    else -> "DEMO DATA · Synthetic Offline Fixture"
                }
                val tag = when {
                    useFallback -> "map_fallback_badge"
                    readiness is MapReadinessState.Ready && readiness.firstFrameRendered -> "map_renderer_ready"
                    else -> "map_loading_badge"
                }
                SafeFontScope {
                    Row(
                        modifier = Modifier
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.PillShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag(tag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (useFallback || coverageStatus is CoverageStatus.MissingCoverage) tokens.telemetryWarning else tokens.secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Right-Edge Control Rail (Glove-friendly 52.dp targets)
        if (!immersiveMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = (bottomBarClearanceDp + 12).dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End
            ) {
                Column(
                    modifier = Modifier.caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MapControlSlot(
                        symbol = CartoSymbol.ImmersiveEnter,
                        tint = tokens.accentGraphic,
                        onClick = { onImmersiveModeChange(true) },
                        modifier = Modifier.testTag("map_immersive_toggle")
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(34.dp),
                        color = tokens.secondaryInk.copy(alpha = 0.22f)
                    )
                    MapControlSlot(
                        symbol = CartoSymbol.Plus,
                        tint = tokens.primaryInk,
                        onClick = { controller.zoomIn(animate = !motion.reduceMotion) },
                        modifier = Modifier.testTag("map_zoom_in")
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(34.dp),
                        color = tokens.secondaryInk.copy(alpha = 0.22f)
                    )
                    MapControlSlot(
                        symbol = CartoSymbol.Minus,
                        tint = tokens.primaryInk,
                        onClick = { controller.zoomOut(animate = !motion.reduceMotion) },
                        modifier = Modifier.testTag("map_zoom_out")
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(34.dp),
                        color = tokens.secondaryInk.copy(alpha = 0.22f)
                    )
                    val bearingDeg = viewportState.durable.camera.bearingDegrees.roundToInt()
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clickable(role = Role.Button) {
                                controller.resetNorth(animate = !motion.reduceMotion)
                            }
                            .testTag("map_reset_north")
                            .semantics {
                                contentDescription = "Reset map to North ($bearingDeg degrees)"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (bearingDeg == 0) "N" else "$bearingDeg°",
                            style = tabularTelemetryStyle(fontSizeSp = 13f, fontWeight = FontWeight.Bold),
                            color = if (bearingDeg == 0) tokens.accentText else tokens.primaryInk
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                        .clickable(role = Role.Button) {
                            if (userPoint != null) {
                                controller.recenterOnLocation(userPoint, animate = !motion.reduceMotion)
                            } else {
                                showGpsDetail = true
                            }
                        }
                        .testTag("map_locate_button"),
                    contentAlignment = Alignment.Center
                ) {
                    CartoGlyph(
                        symbol = CartoSymbol.Locate,
                        tint = locateTint,
                        size = 24.dp,
                        describe = true
                    )
                }
            }

            // Bottom-Left: Coordinate Drop Creator OR Waypoint Inspector OR Scale & Coordinate Readout Pill
            if (pendingDrop != null) {
                SafeFontScope {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 76.dp, bottom = (bottomBarClearanceDp + 12).dp)
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape, active = true)
                            .padding(12.dp)
                            .testTag("map_drop_waypoint_card"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "New Waypoint at Map Coordinate",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentHeading
                        )
                        Text(
                            text = CoordinateFormatterRegistry.Default.format(pendingDrop, coordFormat).combined,
                            style = tabularTelemetryStyle(fontSizeSp = 11f),
                            color = tokens.accentText
                        )
                        CaepinaxTextField(
                            label = "Name",
                            value = dropWaypointName,
                            onValueChange = { dropWaypointName = it },
                            placeholder = "Dropped Pin",
                            limit = 80,
                            modifier = Modifier.testTag("map_drop_wp_name")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CaepinaxOptionButton(
                                text = "Save Waypoint",
                                selected = true,
                                onClick = {
                                    onCreateWaypointAtCoordinate(
                                        dropWaypointName.trim().ifBlank { "Dropped Pin" },
                                        pendingDrop
                                    )
                                    dropWaypointName = ""
                                    controller.clearDropCoordinate()
                                },
                                modifier = Modifier.testTag("map_drop_wp_save")
                            )
                            CaepinaxOptionButton(
                                text = "Cancel",
                                onClick = {
                                    dropWaypointName = ""
                                    controller.clearDropCoordinate()
                                },
                                modifier = Modifier.testTag("map_drop_wp_cancel")
                            )
                        }
                    }
                }
            } else if (selectedWaypoint != null) {
                val activeId = (navigationState as? DirectNavigationState.Active)?.waypoint?.id
                val isActive = selectedWaypoint.id == activeId
                val wpNav = DirectNavigationCalculator.compute(
                    activeWaypoint = selectedWaypoint,
                    locationState = locationState,
                    compassState = compassState,
                    headingPreference = headingPref,
                    arrivalProximityMeters = arrivalProximityMeters
                ) as? DirectNavigationState.Active
                val distText = wpNav?.distanceMeters?.let { UnitFormatter.formatDistance(it, unitSystem) } ?: "—"
                val brgText = wpNav?.displayBearingDeg?.let { UnitFormatter.formatBearingDegrees(it.toFloat()) } ?: "—"

                SafeFontScope {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 76.dp, bottom = (bottomBarClearanceDp + 12).dp)
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape, active = isActive)
                            .padding(12.dp)
                            .testTag("map_waypoint_inspector"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NexusIconBadge(
                                symbol = selectedWaypoint.icon.toCartoSymbol(),
                                accentColor = colorFromHex(selectedWaypoint.color.hex),
                                tint = tokens.primaryInk,
                                badgeSize = 36.dp,
                                iconSize = 18.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedWaypoint.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.accentHeading,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = CoordinateFormatterRegistry.Default.format(selectedWaypoint.point, coordFormat).combined,
                                    style = tabularTelemetryStyle(fontSizeSp = 11f),
                                    color = tokens.accentText
                                )
                            }
                        }
                        Text(
                            text = "${selectedWaypoint.provenance.displayLabel} · Direct: $distText · $brgText",
                            style = tabularTelemetryStyle(fontSizeSp = 11f),
                            color = tokens.secondaryInk
                        )
                        if (selectedWaypoint.notes.isNotBlank()) {
                            Text(
                                text = selectedWaypoint.notes,
                                fontSize = 12.sp,
                                color = tokens.secondaryInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = DirectNavigationCalculator.STRAIGHT_LINE_DISCLAIMER,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = tokens.secondaryInk
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CaepinaxOptionButton(
                                text = if (isActive) "Stop" else "Navigate",
                                selected = isActive,
                                onClick = {
                                    onSetActiveDestination(if (isActive) null else selectedWaypoint.id)
                                },
                                modifier = Modifier.testTag("map_inspector_navigate")
                            )
                            CaepinaxOptionButton(
                                text = "Center",
                                onClick = {
                                    controller.focusOnWaypoint(selectedWaypoint, animate = !motion.reduceMotion)
                                }
                            )
                            CaepinaxOptionButton(
                                text = "Close",
                                onClick = { controller.clearSelectedWaypoint() },
                                modifier = Modifier.testTag("map_inspector_close")
                            )
                        }
                    }
                }
            } else {
                SafeFontScope {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 12.dp, bottom = (bottomBarClearanceDp + 12).dp)
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.CardShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val zText = "%.1f".format(viewportState.durable.camera.zoom)
                        Text(
                            text = if (unitSystem == UnitSystem.METRIC) "Scale · Metric · Z$zText" else "Scale · Imperial · Z$zText",
                            style = tabularTelemetryStyle(fontSizeSp = 11f, fontWeight = FontWeight.SemiBold),
                            color = tokens.accentText
                        )
                        Text(
                            text = telemetryView.coordinate?.let { "${telemetryView.qualifier ?: ""} · $it" }
                                ?: "No position fix",
                            style = tabularTelemetryStyle(fontSizeSp = 11f),
                            color = tokens.secondaryInk,
                            modifier = Modifier.testTag("map_coordinate_readout")
                        )
                    }
                }
            }
        } else {
            // Immersive Mode: retain compact locate button + Show Controls restore pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = 74.dp)
                    .size(48.dp)
                    .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                    .clickable(role = Role.Button) {
                        if (userPoint != null) {
                            controller.recenterOnLocation(userPoint, animate = !motion.reduceMotion)
                        } else {
                            showGpsDetail = true
                        }
                    }
                    .testTag("map_locate_button_immersive"),
                contentAlignment = Alignment.Center
            ) {
                CartoGlyph(
                    symbol = CartoSymbol.Locate,
                    tint = locateTint,
                    size = 22.dp,
                    describe = true
                )
            }

            SafeFontScope {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp)
                        .heightIn(min = 48.dp)
                        .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.PillShape, active = true)
                        .clickable(role = Role.Button) { onImmersiveModeChange(false) }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("immersive_restore_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CartoGlyph(
                        symbol = CartoSymbol.ImmersiveExit,
                        tint = tokens.accentText,
                        size = 18.dp
                    )
                    Text(
                        text = "Show Controls",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryInk
                    )
                }
            }
        }
    }
}

@Composable
private fun MapControlSlot(
    symbol: CartoSymbol,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(52.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        CartoGlyph(
            symbol = symbol,
            tint = tint,
            size = 22.dp,
            describe = true
        )
    }
}

@Composable
fun CartographicGraticuleCanvas(modifier: Modifier = Modifier) {
    val tokens = LocalCaepinaxTheme.current
    val gridLineColor = if (tokens.isLight) {
        tokens.accentText.copy(alpha = 0.14f)
    } else {
        tokens.baseAccent.copy(alpha = 0.12f)
    }
    val majorLineColor = if (tokens.isLight) {
        tokens.accentText.copy(alpha = 0.24f)
    } else {
        tokens.baseAccent.copy(alpha = 0.22f)
    }

    Canvas(modifier = modifier) {
        val spacing = 48.dp.toPx()
        var x = 0f
        var col = 0
        while (x <= size.width) {
            drawLine(
                color = if (col % 4 == 0) majorLineColor else gridLineColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = if (col % 4 == 0) 1.5f else 1f
            )
            x += spacing
            col++
        }
        var y = 0f
        var row = 0
        while (y <= size.height) {
            drawLine(
                color = if (row % 4 == 0) majorLineColor else gridLineColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = if (row % 4 == 0) 1.5f else 1f
            )
            y += spacing
            row++
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapLayerManagerDialog(
    visibility: MapLayerVisibility,
    cartography: MapCartographyConfig,
    onUpdate: (MapLayerVisibility) -> Unit,
    onResetDefaults: () -> Unit,
    onUpdateCartography: (MapCartographyConfig) -> Unit,
    onApplyPreset: (CartographicPreset) -> Unit,
    onResetCartographyDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    var activeTab by rememberSaveable { mutableStateOf("layers") }
    val safe = cartography.sanitized()

    Dialog(onDismissRequest = onDismiss) {
        SafeFontScope {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .caepinaxMapHudSurface()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("map_layer_manager"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Map Customization",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentHeading
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaepinaxOptionButton(
                        text = "Layers",
                        selected = activeTab == "layers",
                        onClick = { activeTab = "layers" },
                        modifier = Modifier.testTag("map_layers_tab_layers")
                    )
                    CaepinaxOptionButton(
                        text = "Style & Presets",
                        selected = activeTab == "style",
                        onClick = { activeTab = "style" },
                        modifier = Modifier.testTag("map_layers_tab_style")
                    )
                }

                if (activeTab == "layers") {
                    Text(
                        text = "Toggle overlays independently without reloading offline map tiles.",
                        fontSize = 12.sp,
                        color = tokens.secondaryInk
                    )
                    CaepinaxToggleCard(
                        title = "Saved Waypoints",
                        description = "Vesper Nexus marker badges",
                        checked = visibility.showSavedWaypoints,
                        onCheckedChange = { onUpdate(visibility.copy(showSavedWaypoints = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_waypoints")
                    )
                    CaepinaxToggleCard(
                        title = "Waypoint Labels",
                        description = "Names beneath waypoint markers",
                        checked = visibility.showWaypointLabels,
                        onCheckedChange = { onUpdate(visibility.copy(showWaypointLabels = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_waypoint_labels")
                    )
                    CaepinaxToggleCard(
                        title = "Location & Accuracy Ring",
                        description = "User puck and GNSS uncertainty circle",
                        checked = visibility.showUserLocationAndAccuracy,
                        onCheckedChange = { onUpdate(visibility.copy(showUserLocationAndAccuracy = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_user_location")
                    )
                    CaepinaxToggleCard(
                        title = "Direct Navigation Line",
                        description = "Dashed straight-line bearing to active waypoint",
                        checked = visibility.showDirectNavigation,
                        onCheckedChange = { onUpdate(visibility.copy(showDirectNavigation = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_direct_nav")
                    )
                    CaepinaxToggleCard(
                        title = "Roads & Buildings",
                        description = "Highways, trails, and building footprints",
                        checked = visibility.showRoadsAndBuildings,
                        onCheckedChange = { onUpdate(visibility.copy(showRoadsAndBuildings = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_roads")
                    )
                    CaepinaxToggleCard(
                        title = "Water & Natural Features",
                        description = "Lakes, waterways, forests, parks, and landuse",
                        checked = visibility.showWaterAndNatural,
                        onCheckedChange = { onUpdate(visibility.copy(showWaterAndNatural = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_water")
                    )
                    CaepinaxToggleCard(
                        title = "Geographic Labels",
                        description = "Place names, POIs, and landmark labels",
                        checked = visibility.showGeographicLabels,
                        onCheckedChange = { onUpdate(visibility.copy(showGeographicLabels = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_geo_labels")
                    )
                    CaepinaxToggleCard(
                        title = "Administrative Boundaries",
                        description = "County, park, and regional borders",
                        checked = visibility.showAdminBoundaries,
                        onCheckedChange = { onUpdate(visibility.copy(showAdminBoundaries = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_boundaries")
                    )
                    CaepinaxToggleCard(
                        title = "Coordinate Grid",
                        description = "Reference graticule lines",
                        checked = visibility.showCoordinateGrid,
                        onCheckedChange = { onUpdate(visibility.copy(showCoordinateGrid = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_grid")
                    )
                    CaepinaxToggleCard(
                        title = "Recorded Trails",
                        description = "Local foreground trail polylines",
                        checked = visibility.showRecordedTrails,
                        onCheckedChange = { onUpdate(visibility.copy(showRecordedTrails = it)) },
                        modifier = Modifier.testTag("map_layer_toggle_trails")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        CaepinaxOptionButton(
                            text = "Restore Defaults",
                            onClick = onResetDefaults,
                            modifier = Modifier.testTag("map_layers_reset")
                        )
                        CaepinaxOptionButton(
                            text = "Close",
                            selected = true,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("map_layers_close")
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.testTag("map_style_panel"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Appearance Presets",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.primaryInk
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CartographicPreset.entries.forEach { preset ->
                                CaepinaxOptionButton(
                                    text = preset.displayName,
                                    selected = safe.preset == preset,
                                    onClick = { onApplyPreset(preset) },
                                    modifier = Modifier.testTag("map_preset_${preset.storedName.lowercase()}")
                                )
                            }
                        }

                        Text(
                            text = "Label Density",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.primaryInk
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MapLabelDensity.entries.forEach { density ->
                                CaepinaxOptionButton(
                                    text = density.displayName,
                                    selected = safe.labelDensity == density,
                                    onClick = { onUpdateCartography(safe.copy(labelDensity = density)) },
                                    modifier = Modifier.testTag("map_label_density_${density.storedName.lowercase()}")
                                )
                            }
                        }

                        CaepinaxToggleCard(
                            title = "High-Contrast Labels",
                            description = "Stronger text halos for bright outdoor glare",
                            checked = safe.highContrastLabels,
                            onCheckedChange = { onUpdateCartography(safe.copy(highContrastLabels = it)) },
                            modifier = Modifier.testTag("map_high_contrast_labels")
                        )

                        Text(
                            text = "Waypoint Marker Scale",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.primaryInk
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MapMarkerScale.entries.forEach { scale ->
                                CaepinaxOptionButton(
                                    text = scale.displayName,
                                    selected = safe.markerScale == scale,
                                    onClick = { onUpdateCartography(safe.copy(markerScale = scale)) },
                                    modifier = Modifier.testTag("map_marker_scale_${scale.storedName.lowercase()}")
                                )
                            }
                        }

                        CartographyStepperRow(
                            label = "Roads Opacity",
                            valueText = "${(safe.roadsOpacity * 100).roundToInt()}%",
                            onDecrease = { onUpdateCartography(safe.copy(roadsOpacity = safe.roadsOpacity - 0.1f)) },
                            onIncrease = { onUpdateCartography(safe.copy(roadsOpacity = safe.roadsOpacity + 0.1f)) }
                        )
                        CartographyStepperRow(
                            label = "Road Width",
                            valueText = "%.1fx".format(safe.roadWidthMultiplier),
                            onDecrease = { onUpdateCartography(safe.copy(roadWidthMultiplier = safe.roadWidthMultiplier - 0.1f)) },
                            onIncrease = { onUpdateCartography(safe.copy(roadWidthMultiplier = safe.roadWidthMultiplier + 0.1f)) }
                        )
                        CartographyStepperRow(
                            label = "Water Opacity",
                            valueText = "${(safe.waterOpacity * 100).roundToInt()}%",
                            onDecrease = { onUpdateCartography(safe.copy(waterOpacity = safe.waterOpacity - 0.1f)) },
                            onIncrease = { onUpdateCartography(safe.copy(waterOpacity = safe.waterOpacity + 0.1f)) }
                        )
                        CartographyStepperRow(
                            label = "Landcover Opacity",
                            valueText = "${(safe.landcoverOpacity * 100).roundToInt()}%",
                            onDecrease = { onUpdateCartography(safe.copy(landcoverOpacity = safe.landcoverOpacity - 0.1f)) },
                            onIncrease = { onUpdateCartography(safe.copy(landcoverOpacity = safe.landcoverOpacity + 0.1f)) }
                        )
                        CartographyStepperRow(
                            label = "Boundaries Opacity",
                            valueText = "${(safe.boundariesOpacity * 100).roundToInt()}%",
                            onDecrease = { onUpdateCartography(safe.copy(boundariesOpacity = safe.boundariesOpacity - 0.1f)) },
                            onIncrease = { onUpdateCartography(safe.copy(boundariesOpacity = safe.boundariesOpacity + 0.1f)) }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            CaepinaxOptionButton(
                                text = "Reset Style Defaults",
                                onClick = onResetCartographyDefaults,
                                modifier = Modifier.testTag("map_style_reset")
                            )
                            CaepinaxOptionButton(
                                text = "Close",
                                selected = true,
                                onClick = onDismiss,
                                modifier = Modifier.testTag("map_layers_close")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartographyStepperRow(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.secondaryInk,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            style = tabularTelemetryStyle(fontSizeSp = 12f, fontWeight = FontWeight.Bold),
            color = tokens.accentText
        )
        Spacer(modifier = Modifier.width(6.dp))
        CaepinaxOptionButton(text = "−", onClick = onDecrease)
        CaepinaxOptionButton(text = "+", onClick = onIncrease)
    }
}
