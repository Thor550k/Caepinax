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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.UnitFormatter
import com.caelivern.caepinax.core.navigation.DirectNavigationState
import com.caelivern.caepinax.core.navigation.NavigationLocationTrust
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.compass.LocalCaepinaxHeadingPreference
import com.caelivern.caepinax.feature.compass.MapHeadingHudPill
import com.caelivern.caepinax.feature.location.GpsStatusPill
import com.caelivern.caepinax.feature.location.GpsTelemetryDialog
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationActions
import com.caelivern.caepinax.feature.location.statusToneColor
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.CaepinaxSurfaceDefaults
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import kotlinx.coroutines.launch

/**
 * Phase 1 Map Shell.
 *
 * Renders the map-first cartographic graticule canvas, floating HUD architecture,
 * toggleable Immersive Map Mode (retaining essential GPS/heading indicators and explicit
 * Show Controls restore pill), and calm zero-network/zero-permission cold-start posture.
 *
 * Production MapLibre Native rendering and offline PMTiles integration are deferred
 * to Phase 5a (isolated prototype) and Phase 5b.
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
    onClearDestination: () -> Unit = {}
) {
    val tokens = LocalCaepinaxTheme.current
    val unitSystem = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current
    val scope = rememberCoroutineScope()
    val locationState = LocalCaepinaxLocation.current
    val locationActions = LocalCaepinaxLocationActions.current
    var showGpsDetail by rememberSaveable { mutableStateOf(false) }
    val locationTone = LocationPresentation.status(locationState, unitSystem).tone
    val locateTint = statusToneColor(locationTone, tokens)
    val telemetryView = LocationPresentation.telemetry(locationState, unitSystem, coordFormat)

    if (showGpsDetail) {
        GpsTelemetryDialog(
            state = locationState,
            units = unitSystem,
            format = coordFormat,
            onDismiss = { showGpsDetail = false }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .testTag("map_screen")
    ) {
        // Offline graticule fallback canvas (replaces blank screen when zero regions are downloaded)
        CartographicGraticuleCanvas(modifier = Modifier.fillMaxSize())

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
                // Non-intrusive floating search & layers pill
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
                    Spacer(modifier = Modifier.width(10.dp))
                    CartoGlyph(
                        symbol = CartoSymbol.Layers,
                        tint = tokens.accentGraphic,
                        size = 20.dp,
                        describe = true
                    )
                }
            }

            // Essential Telemetry Row — RETAINED in both Standard and Immersive Map Modes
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

                // Compact Map Heading Pill (retained in both Standard and Immersive Modes)
                MapHeadingHudPill(
                    compassState = LocalCaepinaxCompass.current,
                    preference = LocalCaepinaxHeadingPreference.current,
                    onClick = onOpenCompass,
                    modifier = Modifier.testTag("map_heading_pill")
                )
            }

            // Calm, non-blocking First-Launch Cold-Start Readiness Card (hidden in Immersive Mode)
            if (navigationState is DirectNavigationState.Active) {
                val dist = UnitFormatter.formatDistance(navigationState.distanceMeters, unitSystem) ?: "—"
                val brg = UnitFormatter.formatBearingDegrees(navigationState.displayBearingDeg?.toFloat()) ?: "—"
                SafeFontScope {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape, active = true)
                            .clickable(role = Role.Button) { onOpenCompass() }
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
                        text = "No account, internet connection, or location permission is required to use Caepinax. GPS works offline using your device's own GNSS receiver and is only used while the app is open. Map rendering arrives in a later phase.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = tokens.secondaryInk
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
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
                        onClick = { /* Bound to MapViewportContract in Phase 5b */ }
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(34.dp),
                        color = tokens.secondaryInk.copy(alpha = 0.22f)
                    )
                    MapControlSlot(
                        symbol = CartoSymbol.Minus,
                        tint = tokens.primaryInk,
                        onClick = { /* Bound to MapViewportContract in Phase 5b */ }
                    )
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                        .clickable(role = Role.Button) { showGpsDetail = true }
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

            // Bottom-Left Scale & Coordinate Readout Pill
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
                    Text(
                        text = if (unitSystem == UnitSystem.METRIC) "Scale · Metric (km / m)" else "Scale · Imperial (mi / ft)",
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
        } else {
            // Immersive Mode: Retain compact Recenter indicator + intuitive Show Controls restore pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = 74.dp)
                    .size(48.dp)
                    .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                    .clickable(role = Role.Button) { showGpsDetail = true }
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
private fun CartographicGraticuleCanvas(modifier: Modifier = Modifier) {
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
