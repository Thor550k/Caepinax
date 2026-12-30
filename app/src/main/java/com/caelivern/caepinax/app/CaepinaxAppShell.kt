package com.caelivern.caepinax.app

import android.app.Activity
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.surface.caepinaxSurface
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxFont
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxMotion
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.TabAnimationChoice
import com.caelivern.caepinax.core.navigation.DirectNavigationCalculator
import com.caelivern.caepinax.core.map.EnabledRegionSource
import com.caelivern.caepinax.core.map.MapOverlayMapper
import com.caelivern.caepinax.core.map.OfflineMapStyleBuilder
import com.caelivern.caepinax.core.location.AndroidMonotonicClock
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.offline.LocalOfflineRegionRepository
import com.caelivern.caepinax.core.offline.OfflineRegionRepository
import com.caelivern.caepinax.core.trails.data.RoomTrailRepository
import com.caelivern.caepinax.core.trails.data.TrailRepository
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.feature.trails.TrailRecordingViewModel
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.WaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.feature.compass.CompassScreen
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.compass.LocalCaepinaxHeadingPreference
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.map.MapPhase1Screen
import com.caelivern.caepinax.feature.map.MapViewportViewModel
import com.caelivern.caepinax.feature.offline.OfflinePhase1Screen
import com.caelivern.caepinax.feature.offline.OfflineRegionsViewModel
import kotlinx.coroutines.launch
import java.util.UUID
import com.caelivern.caepinax.feature.settings.SettingsScreen
import com.caelivern.caepinax.feature.waypoints.WaypointsScreen
import com.caelivern.caepinax.feature.waypoints.WaypointsViewModel

enum class CaepinaxTab(
    val label: String,
    val symbol: CartoSymbol
) {
    MAP("Map", CartoSymbol.Map),
    WAYPOINTS("Waypoints", CartoSymbol.Waypoints),
    COMPASS("Compass", CartoSymbol.Compass),
    OFFLINE("Offline", CartoSymbol.Offline),
    SETTINGS("Settings", CartoSymbol.Settings)
}

@Composable
fun CaepinaxAppShell(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    onImportedFontActivated: (String, FontFamily?) -> Unit,
    modifier: Modifier = Modifier,
    onActiveTabChanged: (CaepinaxTab) -> Unit = {},
    waypointRepository: WaypointRepository? = null,
    offlineRegionRepository: OfflineRegionRepository? = null,
    trailRepository: TrailRepository? = null,
    monotonicClock: MonotonicClock? = null
) {
    val context = LocalContext.current
    val resolvedWaypointRepository = remember(waypointRepository, context) {
        waypointRepository ?: RoomWaypointRepository(CaepinaxDatabase.getInstance(context.applicationContext))
    }
    val resolvedOfflineRepo = remember(offlineRegionRepository, context) {
        offlineRegionRepository ?: LocalOfflineRegionRepository(context.applicationContext.filesDir)
    }
    val resolvedTrailRepository = remember(trailRepository, context) {
        trailRepository ?: RoomTrailRepository(CaepinaxDatabase.getInstance(context.applicationContext))
    }
    val resolvedMonotonicClock = remember(monotonicClock, context) {
        monotonicClock ?: AndroidMonotonicClock(context.applicationContext)
    }
    val waypointsViewModel: WaypointsViewModel = viewModel(
        factory = WaypointsViewModel.Factory(resolvedWaypointRepository, preferencesStore)
    )
    val offlineRegionsViewModel: OfflineRegionsViewModel = viewModel(
        factory = OfflineRegionsViewModel.Factory(resolvedOfflineRepo)
    )
    val mapViewportViewModel: MapViewportViewModel = viewModel(
        factory = MapViewportViewModel.Factory
    )
    val trailRecordingViewModel: TrailRecordingViewModel = viewModel(
        factory = TrailRecordingViewModel.Factory(resolvedTrailRepository, resolvedMonotonicClock)
    )
    val currentLocationState = LocalCaepinaxLocation.current
    LaunchedEffect(currentLocationState) {
        trailRecordingViewModel.onLocationStateChanged(currentLocationState)
    }
    LaunchedEffect(snapshot.accuracyThresholdMeters) {
        trailRecordingViewModel.updateConfig(snapshot.accuracyThresholdMeters)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val isConfigChange = (context as? Activity)?.isChangingConfigurations == true
                if (!isConfigChange) {
                    trailRecordingViewModel.onAppBackgrounded()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var selectedTabName by rememberSaveable { mutableStateOf(CaepinaxTab.MAP.name) }
    val selectedTab = runCatching { CaepinaxTab.valueOf(selectedTabName) }.getOrDefault(CaepinaxTab.MAP)

    LaunchedEffect(selectedTab) {
        onActiveTabChanged(selectedTab)
    }

    var immersiveMapMode by rememberSaveable { mutableStateOf(false) }

    val stateHolder = rememberSaveableStateHolder()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Back priority: Exit Immersive Map Mode -> Return to Map -> Exit App
    BackHandler(enabled = immersiveMapMode && selectedTab == CaepinaxTab.MAP) {
        immersiveMapMode = false
    }
    BackHandler(enabled = selectedTab != CaepinaxTab.MAP) {
        selectedTabName = CaepinaxTab.MAP.name
    }

    val navVisible = !(selectedTab == CaepinaxTab.MAP && immersiveMapMode)
    val density = LocalDensity.current
    var navBarTotalHeightDp by remember { mutableStateOf(104.dp) }
    var navBarChromeHeightDp by remember { mutableStateOf(94.dp) }
    var navRailWidthDp by remember { mutableStateOf(88.dp) }
    val nonMapBottomInset = if (!isLandscape && selectedTab != CaepinaxTab.MAP && navVisible) navBarTotalHeightDp else 0.dp
    val contentStartInset = if (isLandscape && navVisible) navRailWidthDp else 0.dp

    // Render CaepinaxTabContent unconditionally in a single composition slot across portrait and
    // landscape so rememberSaveable state inside tabs (e.g., Settings sub-pages) survives rotation.
    Box(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .testTag(if (isLandscape) "landscape_shell" else "portrait_shell")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = contentStartInset, bottom = nonMapBottomInset)
                .then(if (isLandscape && selectedTab != CaepinaxTab.MAP) Modifier.navigationBarsPadding() else Modifier)
        ) {
            CaepinaxTabContent(
                selectedTab = selectedTab,
                immersiveMapMode = immersiveMapMode,
                onImmersiveModeChange = { immersiveMapMode = it },
                onNavigateTab = { tab ->
                    if (tab != CaepinaxTab.MAP) immersiveMapMode = false
                    selectedTabName = tab.name
                },
                snapshot = snapshot,
                preferencesStore = preferencesStore,
                waypointsViewModel = waypointsViewModel,
                offlineRegionsViewModel = offlineRegionsViewModel,
                waypointRepository = resolvedWaypointRepository,
                mapViewportViewModel = mapViewportViewModel,
                trailRecordingViewModel = trailRecordingViewModel,
                onImportedFontActivated = onImportedFontActivated,
                stateHolder = stateHolder,
                bottomContentPaddingDp = if (isLandscape) 16 else if (selectedTab == CaepinaxTab.MAP) 0 else 8,
                mapBottomBarClearanceDp = if (isLandscape) 16 else navBarChromeHeightDp.value.toInt().coerceAtLeast(86)
            )
        }

        AnimatedVisibility(
            visible = isLandscape && navVisible,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .onSizeChanged { size ->
                    if (size.width > 0) {
                        navRailWidthDp = with(density) { size.width.toDp() }
                    }
                },
            enter = slideInHorizontally { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut()
        ) {
            CaepinaxNavigationRail(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    if (tab != CaepinaxTab.MAP) immersiveMapMode = false
                    selectedTabName = tab.name
                }
            )
        }

        AnimatedVisibility(
            visible = !isLandscape && navVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        navBarTotalHeightDp = with(density) { size.height.toDp() }
                    }
                },
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            CaepinaxNavigationBar(
                selectedTab = selectedTab,
                overMap = selectedTab == CaepinaxTab.MAP,
                onTabSelected = { tab ->
                    if (tab != CaepinaxTab.MAP) immersiveMapMode = false
                    selectedTabName = tab.name
                },
                onBarChromeHeightChanged = { measured ->
                    navBarChromeHeightDp = measured
                }
            )
        }
    }
}

@Composable
private fun CaepinaxTabContent(
    selectedTab: CaepinaxTab,
    immersiveMapMode: Boolean,
    onImmersiveModeChange: (Boolean) -> Unit,
    onNavigateTab: (CaepinaxTab) -> Unit,
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    waypointsViewModel: WaypointsViewModel,
    offlineRegionsViewModel: OfflineRegionsViewModel,
    waypointRepository: WaypointRepository,
    mapViewportViewModel: MapViewportViewModel,
    trailRecordingViewModel: TrailRecordingViewModel,
    onImportedFontActivated: (String, FontFamily?) -> Unit,
    stateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    bottomContentPaddingDp: Int,
    mapBottomBarClearanceDp: Int
) {
    val motion = LocalCaepinaxMotion.current
    val tabAnimation = motion.effectiveTabAnimation
    val duration = motion.durationMillis
    val enterDuration = (duration * 14 / 15).coerceAtLeast(1)
    val exitDuration = (duration * 4 / 5).coerceAtLeast(1)

    AnimatedContent(
        targetState = selectedTab,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            val transform = when (tabAnimation) {
                TabAnimationChoice.CAEPINAX_FLOW -> {
                    fadeIn(tween(enterDuration, delayMillis = (duration / 6).coerceAtLeast(1)))
                        .togetherWith(fadeOut(tween((duration * 2 / 5).coerceAtLeast(1))))
                }

                TabAnimationChoice.CROSSFADE -> {
                    fadeIn(tween(enterDuration)).togetherWith(fadeOut(tween(exitDuration)))
                }

                TabAnimationChoice.DIRECTIONAL_DROP -> {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(enterDuration)) { dir * (it / 6) } + fadeIn(tween(enterDuration)))
                        .togetherWith(
                            slideOutHorizontally(tween(exitDuration)) { -dir * (it / 6) } + fadeOut(tween(exitDuration))
                        )
                }

                TabAnimationChoice.NONE -> {
                    EnterTransition.None.togetherWith(ExitTransition.None)
                }
            }
            transform.using(SizeTransform(clip = true))
        },
        label = "CaepinaxTabTransition"
    ) { tab ->
        stateHolder.SaveableStateProvider(tab.name) {
            when (tab) {
                CaepinaxTab.MAP -> {
                    val wpState by waypointsViewModel.uiState.collectAsState()
                    val allRegions by offlineRegionsViewModel.regions.collectAsState()
                    val trailUiState by trailRecordingViewModel.uiState.collectAsState()
                    val scope = rememberCoroutineScope()
                    val enabledRegionSources = remember(allRegions) {
                        allRegions.filter { it.enabled }.map { region ->
                            EnabledRegionSource(region, offlineRegionsViewModel.resolveRegionFile(region).absolutePath)
                        }
                    }
                    val trailOverlays = remember(
                        trailUiState.activeSession,
                        trailUiState.activePoints,
                        trailUiState.visibleTrailDetails
                    ) {
                        buildList {
                            trailUiState.visibleTrailDetails.values.forEach { detail ->
                                if (detail.session.id != trailUiState.activeSession?.id) {
                                    add(MapOverlayMapper.toTrailOverlay(detail, isActiveRecording = false))
                                }
                            }
                            val active = trailUiState.activeSession
                            if (active != null && trailUiState.activePoints.isNotEmpty()) {
                                add(
                                    MapOverlayMapper.toTrailOverlay(
                                        TrailDetail(active, trailUiState.activePoints),
                                        isActiveRecording = true
                                    )
                                )
                            }
                        }
                    }
                    val activeWp = wpState.activeWaypointId?.let { id ->
                        wpState.allWaypoints.firstOrNull { it.id == id }
                    }
                    val navState = DirectNavigationCalculator.compute(
                        activeWaypoint = activeWp,
                        locationState = LocalCaepinaxLocation.current,
                        compassState = LocalCaepinaxCompass.current,
                        headingPreference = LocalCaepinaxHeadingPreference.current,
                        arrivalProximityMeters = snapshot.arrivalProximityMeters
                    )
                    MapPhase1Screen(
                        immersiveMode = immersiveMapMode,
                        onImmersiveModeChange = onImmersiveModeChange,
                        coldStartDismissed = snapshot.coldStartBannerDismissed,
                        preferencesStore = preferencesStore,
                        onOpenOffline = { onNavigateTab(CaepinaxTab.OFFLINE) },
                        onOpenCompass = { onNavigateTab(CaepinaxTab.COMPASS) },
                        onOpenSettings = { onNavigateTab(CaepinaxTab.SETTINGS) },
                        bottomBarClearanceDp = mapBottomBarClearanceDp,
                        navigationState = navState,
                        onClearDestination = { waypointsViewModel.setActiveDestination(null) },
                        waypoints = wpState.allWaypoints,
                        onSetActiveDestination = { id -> waypointsViewModel.setActiveDestination(id) },
                        viewportContract = mapViewportViewModel,
                        arrivalProximityMeters = snapshot.arrivalProximityMeters,
                        enabledRegions = enabledRegionSources,
                        showDemoBasemap = snapshot.showDemoBasemap,
                        layerVisibility = snapshot.mapLayers,
                        cartography = snapshot.mapCartography,
                        onCreateWaypointAtCoordinate = { name, pt ->
                            scope.launch {
                                val now = System.currentTimeMillis()
                                val wp = Waypoint(
                                    id = UUID.randomUUID().toString(),
                                    name = name,
                                    point = pt,
                                    provenance = WaypointProvenance.MANUAL_ENTRY,
                                    createdAtEpochMs = now,
                                    updatedAtEpochMs = now
                                )
                                waypointRepository.save(wp)
                                mapViewportViewModel.selectWaypoint(wp.id)
                            }
                        },
                        trailUiState = trailUiState,
                        trailOverlays = trailOverlays,
                        onStartTrailRecording = { trailRecordingViewModel.startRecording(it) },
                        onPauseTrailRecording = { trailRecordingViewModel.pauseRecording() },
                        onResumeTrailRecording = { trailRecordingViewModel.resumeRecording() },
                        onStopTrailRecording = { trailRecordingViewModel.stopRecording() },
                        onResumeInterruptedTrail = { trailRecordingViewModel.resumeInterruptedSession(it) },
                        onFinishInterruptedTrail = { trailRecordingViewModel.finishInterruptedSession(it) },
                        onToggleTrailOnMap = { trailId ->
                            trailRecordingViewModel.toggleTrailVisibleOnMap(trailId) { bounds ->
                                mapViewportViewModel.focusOnBounds(bounds)
                            }
                        },
                        onDeleteTrail = { trailRecordingViewModel.deleteTrail(it) }
                    )
                }

                CaepinaxTab.WAYPOINTS -> WaypointsScreen(
                    viewModel = waypointsViewModel,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onNavigateToCompass = { onNavigateTab(CaepinaxTab.COMPASS) }
                )

                CaepinaxTab.COMPASS -> {
                    val wpState by waypointsViewModel.uiState.collectAsState()
                    val activeWp = wpState.activeWaypointId?.let { id ->
                        wpState.allWaypoints.firstOrNull { it.id == id }
                    }
                    val navState = DirectNavigationCalculator.compute(
                        activeWaypoint = activeWp,
                        locationState = LocalCaepinaxLocation.current,
                        compassState = LocalCaepinaxCompass.current,
                        headingPreference = LocalCaepinaxHeadingPreference.current,
                        arrivalProximityMeters = snapshot.arrivalProximityMeters
                    )
                    CompassScreen(
                        preferencesStore = preferencesStore,
                        bottomContentPaddingDp = bottomContentPaddingDp,
                        navigationState = navState,
                        onClearDestination = { waypointsViewModel.setActiveDestination(null) },
                        onOpenWaypoints = { onNavigateTab(CaepinaxTab.WAYPOINTS) }
                    )
                }

                CaepinaxTab.OFFLINE -> {
                    val allRegions by offlineRegionsViewModel.regions.collectAsState()
                    val vpState by mapViewportViewModel.state.collectAsState()
                    val coverage = remember(vpState.durable.camera.center, allRegions, snapshot.showDemoBasemap) {
                        OfflineMapStyleBuilder.computeCoverageStatus(
                            center = vpState.durable.camera.center,
                            enabledRegions = allRegions,
                            demoBasemapEnabled = snapshot.showDemoBasemap
                        )
                    }
                    OfflinePhase1Screen(
                        bottomContentPaddingDp = bottomContentPaddingDp,
                        viewModel = offlineRegionsViewModel,
                        preferencesStore = preferencesStore,
                        showDemoBasemap = snapshot.showDemoBasemap,
                        coverageStatus = coverage,
                        onViewRegionOnMap = { region ->
                            mapViewportViewModel.focusOnBounds(region.bounds)
                            onNavigateTab(CaepinaxTab.MAP)
                        }
                    )
                }

                CaepinaxTab.SETTINGS -> SafeFontScope {
                    SettingsScreen(
                        snapshot = snapshot,
                        preferencesStore = preferencesStore,
                        onImportedFontActivated = onImportedFontActivated,
                        bottomContentPaddingDp = bottomContentPaddingDp
                    )
                }
            }
        }
    }
}

@Composable
fun CaepinaxNavigationBar(
    selectedTab: CaepinaxTab,
    overMap: Boolean,
    onTabSelected: (CaepinaxTab) -> Unit,
    onBarChromeHeightChanged: (Dp) -> Unit = {}
) {
    val density = LocalDensity.current
    SafeFontScope {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
                .then(if (overMap) Modifier.caepinaxMapHudSurface() else Modifier.caepinaxSurface())
                .testTag("caepinax_nav_bar")
        ) {
            val split = maxWidth < 310.dp || maxWidth < 315.dp * density.fontScale
            Column(
                modifier = Modifier.onSizeChanged { size ->
                    if (size.height > 0) {
                        onBarChromeHeightChanged(with(density) { size.height.toDp() } + 6.dp)
                    }
                }
            ) {
                CaepinaxTab.entries.chunked(if (split) 3 else 5).forEach { row ->
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0),
                        modifier = if (split) Modifier.height(62.dp) else Modifier
                    ) {
                        row.forEach { tab ->
                            CaepinaxNavBarItem(
                                tab = tab,
                                selected = tab == selectedTab,
                                onClick = { onTabSelected(tab) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.CaepinaxNavBarItem(
    tab: CaepinaxTab,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
        icon = {
            CartoGlyph(
                symbol = tab.symbol,
                tint = if (selected) tokens.accentGraphic else tokens.secondaryInk,
                size = 22.dp,
                describe = false
            )
        },
        label = {
            NavItemLabel(text = tab.label, selected = selected)
        },
        colors = NavigationBarItemDefaults.colors(
            indicatorColor = tokens.accentGraphic.copy(alpha = if (tokens.isLight) 0.14f else 0.18f)
        )
    )
}

@Composable
fun CaepinaxNavigationRail(
    selectedTab: CaepinaxTab,
    onTabSelected: (CaepinaxTab) -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    SafeFontScope {
        NavigationRail(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 6.dp, top = 10.dp, bottom = 10.dp)
                .caepinaxSurface()
                .testTag("caepinax_nav_rail"),
            containerColor = Color.Transparent
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CaepinaxTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    NavigationRailItem(
                        selected = selected,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
                        icon = {
                            CartoGlyph(
                                symbol = tab.symbol,
                                tint = if (selected) tokens.accentGraphic else tokens.secondaryInk,
                                size = 22.dp,
                                describe = false
                            )
                        },
                        label = {
                            NavItemLabel(text = tab.label, selected = selected)
                        },
                        colors = NavigationRailItemDefaults.colors(
                            indicatorColor = tokens.accentGraphic.copy(alpha = if (tokens.isLight) 0.14f else 0.18f)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun NavItemLabel(
    text: String,
    selected: Boolean
) {
    val tokens = LocalCaepinaxTheme.current
    val isImported = LocalCaepinaxFont.current.isImportedFontActive
    Text(
        text = text,
        fontFamily = if (isImported) FontFamily.Default else null,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp),
        maxLines = 1,
        color = if (selected) tokens.accentText else tokens.secondaryInk
    )
}
