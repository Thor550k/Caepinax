package com.caelivern.caepinax.feature.compass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.icons.NexusIconBadge
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.colorFromHex
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.feature.waypoints.toCartoSymbol
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.UnitFormatter
import com.caelivern.caepinax.core.navigation.DirectNavigationCalculator
import com.caelivern.caepinax.core.navigation.DirectNavigationState
import com.caelivern.caepinax.core.navigation.GeodesicMath
import com.caelivern.caepinax.core.navigation.NavigationCompassTrust
import com.caelivern.caepinax.core.navigation.NavigationLocationTrust
import com.caelivern.caepinax.core.orientation.CompassPresentation
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.statusToneColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompassScreen(
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier,
    navigationState: DirectNavigationState = DirectNavigationState.Inactive,
    onClearDestination: () -> Unit = {},
    onOpenWaypoints: () -> Unit = {}
) {
    val tokens = LocalCaepinaxTheme.current
    val compassState = LocalCaepinaxCompass.current
    val headingPref = LocalCaepinaxHeadingPreference.current
    val locationState = LocalCaepinaxLocation.current
    val units = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current
    val scope = rememberCoroutineScope()

    var showCalibrationDialog by rememberSaveable { mutableStateOf(false) }

    val status = CompassPresentation.status(compassState)
    val readout = CompassPresentation.readout(compassState, headingPref)
    val statusColor = statusToneColor(status.tone, tokens)

    // GNSS movement course is strictly derived from LiveFix motion only; never mixed with magnetic heading.
    val gpsCourseDeg = (locationState as? LocationState.LiveFix)?.sample?.movementBearingDeg
    val gpsCourseText = UnitFormatter.formatBearingDegrees(gpsCourseDeg) ?: "Unavailable (stationary or no live GPS)"

    if (showCalibrationDialog) {
        CompassCalibrationAdvisoryDialog(
            state = compassState,
            onDismiss = { showCalibrationDialog = false }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("compass_screen"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 20).dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            CaepinaxScreenHeader(
                title = "Compass",
                subtitle = "Standalone magnetic instrument · Operates without GPS"
            )
        }

        item(key = "quality_row") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompassQualityPill(
                    state = compassState,
                    onClick = { showCalibrationDialog = true },
                    modifier = Modifier.testTag("compass_quality_pill")
                )
                if (compassState !is CompassState.Unavailable) {
                    CaepinaxOptionButton(
                        text = "Calibration Info",
                        onClick = { showCalibrationDialog = true },
                        modifier = Modifier.testTag("compass_calibration_button")
                    )
                }
            }
        }

        if (navigationState is DirectNavigationState.Active) {
            item(key = "active_waypoint_nav") {
                ActiveWaypointNavigationCard(
                    nav = navigationState,
                    onStop = onClearDestination,
                    onOpenWaypoints = onOpenWaypoints
                )
            }
        }

        item(key = "instrument_card") {
            SafeFontScope {
                CaepinaxPanel(active = compassState is CompassState.Reliable) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = readout.primaryDegreesText,
                                style = tabularTelemetryStyle(fontSizeSp = 48f, fontWeight = FontWeight.Bold),
                                color = tokens.primaryInk,
                                modifier = Modifier.testTag("compass_heading_degrees")
                            )
                            Text(
                                text = readout.cardinalText,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (compassState is CompassState.Reliable) tokens.accentText else statusColor,
                                modifier = Modifier.testTag("compass_cardinal_direction")
                            )
                        }

                        Text(
                            text = readout.referenceBadge,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = tokens.accentText,
                            modifier = Modifier.testTag("compass_reference_badge")
                        )

                        readout.simulatedNotice?.let { notice ->
                            Text(
                                text = notice,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.telemetryWarning,
                                modifier = Modifier.testTag("compass_simulated_notice")
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(236.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val activeNav = navigationState as? DirectNavigationState.Active
                            CompassDialCanvas(
                                headingDeg = readout.primaryHeadingDeg,
                                state = compassState,
                                targetBearingDeg = activeNav?.dialTargetBearingDeg,
                                targetArrived = activeNav?.hasArrived == true,
                                targetReliable = activeNav?.locationTrust == NavigationLocationTrust.LIVE &&
                                    activeNav.compassTrust == NavigationCompassTrust.RELIABLE,
                                modifier = Modifier
                                    .size(224.dp)
                                    .testTag("compass_dial_canvas")
                            )
                        }

                        if (compassState !is CompassState.Reliable) {
                            Text(
                                text = status.explanation,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = if (compassState is CompassState.Unavailable || compassState is CompassState.CalibrationRequired) {
                                    statusColor
                                } else {
                                    tokens.secondaryInk
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("compass_status_explanation")
                            )
                        }
                    }
                }
            }
        }

        item(key = "reference_selector") {
            SafeFontScope {
                CaepinaxPanel {
                    Text(
                        text = "Heading Reference",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryInk
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CaepinaxOptionButton(
                            text = "Magnetic North",
                            selected = headingPref == HeadingReferencePreference.MAGNETIC,
                            onClick = {
                                scope.launch { preferencesStore.setHeadingReference(HeadingReferencePreference.MAGNETIC) }
                            },
                            modifier = Modifier.testTag("compass_ref_magnetic")
                        )
                        CaepinaxOptionButton(
                            text = "True North (GPS)",
                            selected = headingPref == HeadingReferencePreference.TRUE_NORTH,
                            onClick = {
                                scope.launch { preferencesStore.setHeadingReference(HeadingReferencePreference.TRUE_NORTH) }
                            },
                            modifier = Modifier.testTag("compass_ref_true")
                        )
                    }
                    Text(
                        text = "Magnetic North works standalone without GPS. True North applies offline geomagnetic declination only when a position is available.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = tokens.secondaryInk
                    )
                }
            }
        }

        item(key = "orientation_breakdown") {
            SafeFontScope {
                CaepinaxPanel(modifier = Modifier.testTag("compass_orientation_breakdown")) {
                    CaepinaxSectionLabel("4-Way Orientation Telemetry")
                    OrientationTelemetryRow("Magnetic heading (MAG)", readout.magneticHeadingText, "mag")
                    OrientationTelemetryRow("True heading (TRUE)", readout.trueHeadingText, "true")
                    OrientationTelemetryRow("Declination", readout.declinationText, "declination")
                    OrientationTelemetryRow("GNSS course (motion)", gpsCourseText, "gps_course")
                    OrientationTelemetryRow("Map rotation", "000° · North-Up", "map_rotation")
                    OrientationTelemetryRow("Magnetic field", readout.magneticFieldText, "field")
                    OrientationTelemetryRow("Device tilt", readout.tiltText, "tilt")
                    OrientationTelemetryRow("Sensor source", readout.sourceText, "source")
                }
            }
        }

        item(key = "gps_reference") {
            CaepinaxPanel(modifier = Modifier.testTag("compass_gps_reference")) {
                val view = LocationPresentation.telemetry(locationState, units, coordFormat)
                Text(
                    text = "GPS Position Reference",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = LocationPresentation.status(locationState, units).label,
                    fontSize = 13.sp,
                    color = tokens.secondaryInk
                )
                Text(
                    text = view.coordinate
                        ?.let { "${view.qualifier ?: ""} · $it" }
                        ?: "GPS unavailable — magnetic compass operates independently",
                    style = tabularTelemetryStyle(fontSizeSp = 13f),
                    color = tokens.accentText
                )
            }
        }
    }
}

@Composable
private fun OrientationTelemetryRow(label: String, value: String, key: String) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .testTag("orientation_row_$key"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = tokens.secondaryInk,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = tabularTelemetryStyle(fontSizeSp = 13f, fontWeight = FontWeight.SemiBold),
            color = tokens.primaryInk,
            modifier = Modifier.testTag("orientation_value_$key")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveWaypointNavigationCard(
    nav: DirectNavigationState.Active,
    onStop: () -> Unit,
    onOpenWaypoints: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    val distText = UnitFormatter.formatDistance(nav.distanceMeters, units) ?: "Unavailable"
    val bearingText = UnitFormatter.formatBearingDegrees(nav.displayBearingDeg?.toFloat()) ?: "Unavailable"
    val cueText = GeodesicMath.formatRelativeDirectionCue(nav.relativeTargetAngleDeg)
    val elevDeltaText = nav.elevationDeltaMeters?.let { delta ->
        val sign = if (delta >= 0.0) "+" else ""
        val formatted = UnitFormatter.formatAltitude(delta, units)
        if (formatted != null) "$sign$formatted" else "Unavailable"
    } ?: "Unavailable"

    SafeFontScope {
        CaepinaxPanel(
            active = true,
            modifier = Modifier.testTag("compass_active_waypoint_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NexusIconBadge(
                    symbol = nav.waypoint.icon.toCartoSymbol(),
                    accentColor = colorFromHex(nav.waypoint.color.hex),
                    tint = tokens.primaryInk,
                    badgeSize = 40.dp,
                    iconSize = 20.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DIRECT BEARING TO WAYPOINT",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = tokens.accentText
                    )
                    Text(
                        text = nav.waypoint.name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryInk
                    )
                }
                CaepinaxOptionButton(
                    text = "Stop",
                    onClick = onStop,
                    modifier = Modifier.testTag("compass_stop_navigation")
                )
            }

            if (nav.hasArrived) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("compass_arrival_badge")
                ) {
                    CartoGlyph(
                        symbol = CartoSymbol.Arrival,
                        tint = tokens.telemetryLive,
                        size = 16.dp
                    )
                    Text(
                        text = "Arrived · Within ${nav.arrivalProximityMeters} m",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.telemetryLive
                    )
                }
            }

            OrientationTelemetryRow("Distance (straight-line)", distText, "wp_distance")
            OrientationTelemetryRow("Bearing (${nav.displayBearingReferenceLabel})", bearingText, "wp_bearing")
            OrientationTelemetryRow("Relative direction", cueText, "wp_relative")
            OrientationTelemetryRow("Elevation delta", elevDeltaText, "wp_elevation_delta")

            if (nav.locationTrust != NavigationLocationTrust.LIVE) {
                Text(
                    text = "Position warning: ${nav.locationTrust.label}. Distance and arrival are not live-verified.",
                    fontSize = 12.sp,
                    color = tokens.telemetryWarning
                )
            }
            if (nav.compassTrust != NavigationCompassTrust.RELIABLE) {
                Text(
                    text = "Compass warning: ${nav.compassTrust.label}. Relative direction may be unavailable or inaccurate.",
                    fontSize = 12.sp,
                    color = tokens.telemetryWarning
                )
            }

            Text(
                text = DirectNavigationCalculator.STRAIGHT_LINE_DISCLAIMER,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = tokens.secondaryInk
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CaepinaxOptionButton(text = "Waypoints", onClick = onOpenWaypoints)
            }
        }
    }
}
