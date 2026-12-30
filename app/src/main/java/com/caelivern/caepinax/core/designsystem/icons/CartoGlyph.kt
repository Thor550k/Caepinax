package com.caelivern.caepinax.core.designsystem.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Chamfered cut-corner container geometry from SkyShell 1.0's Vesper Nexus system. */
val NexusShape = CutCornerShape(percent = 26)

val CartoGlyphTint = SemanticsPropertyKey<Color>("CartoGlyphTint")

/**
 * Unified 24x24 geometric vector icon set for Caepinax following SkyShell 1.0's Vesper Nexus
 * conventions (1.85f rounded stroke width, Fill for solid glyphs, chamfered NexusShape badges).
 *
 * Kept strictly independent of domain models so core/designsystem stays decoupled.
 */
enum class CartoSymbol(
    val label: String,
    val pathData: String,
    val solid: Boolean = false
) {
    // Primary Navigation
    Map(
        label = "Map",
        pathData = "M3 6L9 3L15 6L21 3V18L15 21L9 18L3 21Z M9 3V18 M15 6V21"
    ),
    Waypoints(
        label = "Waypoints",
        pathData = "M12 3C8.5 3 6 5.6 6 9C6 13.8 12 21 12 21C12 21 18 13.8 18 9C18 5.6 15.5 3 12 3Z M12 6.8A2.2 2.2 0 1 0 12 11.2A2.2 2.2 0 1 0 12 6.8Z"
    ),
    Compass(
        label = "Compass",
        pathData = "M12 2.5A9.5 9.5 0 1 0 12 21.5A9.5 9.5 0 1 0 12 2.5Z M15.5 8.5L13.4 13.4L8.5 15.5L10.6 10.6Z"
    ),
    Offline(
        label = "Offline maps",
        pathData = "M4 15.5V19H20V15.5 M12 4V14.5 M8 10.5L12 14.5L16 10.5"
    ),
    Settings(
        label = "Settings",
        pathData = "M10 2H14L15 5L17 6L20 5L22 9L19.5 11V13L22 15L20 19L17 18L15 19L14 22H10L9 19L7 18L4 19L2 15L4.5 13V11L2 9L4 5L7 6L9 5Z M9 11L11 9H13L15 11V13L13 15H11L9 13Z"
    ),

    // Map, Location & Telemetry Controls
    Layers(
        label = "Map layers",
        pathData = "M12 3L3 8L12 13L21 8Z M3 12.5L12 17.5L21 12.5 M3 16.5L12 21.5L21 16.5"
    ),
    Search(
        label = "Search",
        pathData = "M10.5 4A6.5 6.5 0 1 0 10.5 17A6.5 6.5 0 1 0 10.5 4Z M15.4 15.4L20.5 20.5"
    ),
    Locate(
        label = "Locate",
        pathData = "M12 6A6 6 0 1 0 12 18A6 6 0 1 0 12 6Z M12 2V5 M12 19V22 M2 12H5 M19 12H22 M12 10.5A1.5 1.5 0 1 0 12 13.5A1.5 1.5 0 1 0 12 10.5Z"
    ),
    Plus(
        label = "Zoom in",
        pathData = "M12 5V19 M5 12H19"
    ),
    Minus(
        label = "Zoom out",
        pathData = "M5 12H19"
    ),
    ImmersiveEnter(
        label = "Enter immersive map mode",
        pathData = "M4 9V4H9 M15 4H20V9 M20 15V20H15 M9 20H4V15"
    ),
    ImmersiveExit(
        label = "Show controls",
        pathData = "M6 15L12 9L18 15"
    ),

    // Settings & Status
    Appearance(
        label = "Appearance",
        pathData = "M12 3L14.3 9.2L21 12L14.3 14.8L12 21L9.7 14.8L3 12L9.7 9.2Z"
    ),
    Typography(
        label = "Typography",
        pathData = "M4 19L9.5 5L15 19 M6.2 14H12.8 M16.5 13C16.5 11.5 17.7 10.5 19.2 10.5C20.5 10.5 21.5 11.4 21.5 13V19 M21.5 15.2H18.5C17.2 15.2 16.3 16 16.3 17.1C16.3 18.2 17.2 19 18.5 19H21.5"
    ),
    Units(
        label = "Units and coordinates",
        pathData = "M4 5H20V19H4Z M9 5V19 M15 5V19 M4 10H20 M4 14.5H20"
    ),
    Storage(
        label = "Offline and storage",
        pathData = "M4 6H20V10H4Z M4 14H20V18H4Z M7.5 8H7.6 M7.5 16H7.6"
    ),
    Shield(
        label = "Privacy and local data",
        pathData = "M12 3L19 6V12C19 16.4 16 19.6 12 21C8 19.6 5 16.4 5 12V6Z M9.5 12L11.2 13.8L15 10"
    ),
    Info(
        label = "About",
        pathData = "M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3Z M12 11V16 M12 8V8.2"
    ),
    Warning(
        label = "Warning",
        pathData = "M12 3.5L21 19.5H3Z M12 9.5V14 M12 16.8V17"
    ),
    Back(
        label = "Back",
        pathData = "M15 5L8 12L15 19"
    ),
    ChevronRight(
        label = "Open",
        pathData = "M9 5L16 12L9 19"
    ),

    // Vesper Nexus Action Icons
    Add(
        label = "Add",
        pathData = "M12 4.5V19.5 M4.5 12H19.5"
    ),
    Edit(
        label = "Edit",
        pathData = "M4 20H8L19 9L15 5L4 16Z M13.2 6.8L17.2 10.8"
    ),
    Delete(
        label = "Delete",
        pathData = "M5 7H19 M9 7V4H15V7 M7 7L8 20H16L17 7 M10 11V16 M14 11V16"
    ),
    Duplicate(
        label = "Duplicate",
        pathData = "M8 8H19V20H8Z M5 16V4H16"
    ),
    Navigate(
        label = "Navigate direct bearing",
        pathData = "M12 3L19.5 20L12 16L4.5 20Z"
    ),
    Close(
        label = "Close",
        pathData = "M6 6L18 18 M18 6L6 18"
    ),
    Check(
        label = "Confirm",
        pathData = "M4.5 12.5L9.5 17.5L19.5 6.5"
    ),
    StarFilled(
        label = "Favorite",
        pathData = "M12 3L14.8 8.8L21.2 9.7L16.6 14.2L17.7 20.5L12 17.5L6.3 20.5L7.4 14.2L2.8 9.7L9.2 8.8Z",
        solid = true
    ),
    StarOutline(
        label = "Not favorite",
        pathData = "M12 3L14.8 8.8L21.2 9.7L16.6 14.2L17.7 20.5L12 17.5L6.3 20.5L7.4 14.2L2.8 9.7L9.2 8.8Z"
    ),
    Filter(
        label = "Filter",
        pathData = "M4 5H20L14 12.5V19L10 17V12.5Z"
    ),
    Sort(
        label = "Sort",
        pathData = "M7 5V19 M4 16L7 19L10 16 M17 19V5 M14 8L17 5L20 8"
    ),
    Folder(
        label = "Collection",
        pathData = "M3 7H9L11 9H21V19H3Z"
    ),
    GpsFix(
        label = "GPS position",
        pathData = "M12 7A5 5 0 1 0 12 17A5 5 0 1 0 12 7Z M12 2.5V5 M12 19V21.5 M2.5 12H5 M19 12H21.5"
    ),
    ManualCoords(
        label = "Manual coordinates",
        pathData = "M4 9H20 M4 15H20 M9 4V20 M15 4V20"
    ),
    Elevation(
        label = "Elevation",
        pathData = "M3 19L9.5 7L14 14L17 10L21 19Z"
    ),
    Arrival(
        label = "Arrived",
        pathData = "M12 3L19 6.5V12C19 16 15.8 19.2 12 21C8.2 19.2 5 16 5 12V6.5Z M8.5 12L11 14.5L15.5 9.5"
    ),
    Trail(
        label = "Trail recording",
        pathData = "M4 18C7 18 7 12 10.5 12C14 12 13.5 6 17.5 6H20 M4 18A1.8 1.8 0 1 0 4.01 18 M20 6A1.8 1.8 0 1 0 20.01 6"
    ),
    Record(
        label = "Start recording",
        pathData = "M12 4A8 8 0 1 0 12 20A8 8 0 1 0 12 4Z M12 9A3 3 0 1 0 12 15A3 3 0 1 0 12 9Z"
    ),
    Pause(
        label = "Pause recording",
        pathData = "M8 5H10.5V19H8Z M13.5 5H16V19H13.5Z",
        solid = true
    ),
    Stop(
        label = "Stop recording",
        pathData = "M6.5 6.5H17.5V17.5H6.5Z",
        solid = true
    ),

    // 12 User-Defined Waypoint Marker Symbols
    MarkerGeneral(
        label = "General waypoint",
        pathData = "M12 3C8.5 3 6 5.6 6 9C6 13.8 12 21 12 21C12 21 18 13.8 18 9C18 5.6 15.5 3 12 3Z M12 7A2 2 0 1 0 12 11A2 2 0 1 0 12 7Z"
    ),
    MarkerHome(
        label = "Home",
        pathData = "M4 11L12 4L20 11 M6 9.5V20H18V9.5 M10 20V14H14V20"
    ),
    MarkerCampsite(
        label = "Campsite",
        pathData = "M3 19L12 5L21 19Z M9.5 19L12 13L14.5 19 M12 5L14 3"
    ),
    MarkerVehicle(
        label = "Vehicle",
        pathData = "M4 14L6 8H18L20 14V18H4Z M7 18V20 M17 18V20 M7.5 14H8.5 M15.5 14H16.5"
    ),
    MarkerParking(
        label = "Parking",
        pathData = "M5 4H19V20H5Z M9.5 16V8H13A2.5 2.5 0 0 1 13 13H9.5"
    ),
    MarkerTrailhead(
        label = "Trailhead",
        pathData = "M5 20V4 M5 6H16L19 8.5L16 11H5 M10 15L14 19 M14 15L10 19"
    ),
    MarkerWaterSource(
        label = "Water source",
        pathData = "M12 3C12 3 6 10.2 6 14.5A6 6 0 1 0 18 14.5C18 10.2 12 3 12 3Z"
    ),
    MarkerShelter(
        label = "Shelter",
        pathData = "M3 11L12 5L21 11 M5 10V20H19V10 M9 20V13H15V20"
    ),
    MarkerLandmark(
        label = "Landmark",
        pathData = "M3 19L9 8L14 15L17 11L21 19Z"
    ),
    MarkerHazard(
        label = "Hazard",
        pathData = "M12 3.5L21 19.5H3Z M12 9.5V14 M12 16.8V17"
    ),
    MarkerMeetingPoint(
        label = "Meeting point",
        pathData = "M9 8A2.5 2.5 0 1 0 9 13A2.5 2.5 0 1 0 9 8Z M16 9A2 2 0 1 0 16 13A2 2 0 1 0 16 9Z M4 19C4 16 6.2 14.5 9 14.5C11.8 14.5 14 16 14 19 M14 15.2C14.8 14.7 15.8 14.5 16.8 14.5C18.8 14.5 20 15.8 20 18"
    ),
    MarkerFavorite(
        label = "Favorite marker",
        pathData = "M12 3L14.8 8.8L21.2 9.7L16.6 14.2L17.7 20.5L12 17.5L6.3 20.5L7.4 14.2L2.8 9.7L9.2 8.8Z",
        solid = true
    );

    val path = PathParser().parsePathString(pathData).toPath()
}

@Composable
fun CartoGlyph(
    symbol: CartoSymbol,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    describe: Boolean = false
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics {
                if (describe) {
                    contentDescription = symbol.label
                }
                this[CartoGlyphTint] = tint
            }
    ) {
        scale(
            scaleX = this.size.width / 24f,
            scaleY = this.size.height / 24f,
            pivot = Offset.Zero
        ) {
            drawPath(
                path = symbol.path,
                color = tint,
                style = if (symbol.solid) {
                    Fill
                } else {
                    Stroke(
                        width = 1.85f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                }
            )
        }
    }
}

/**
 * Chamfered Vesper Nexus badge for waypoint markers and instrumentation icons.
 */
@Composable
fun NexusIconBadge(
    symbol: CartoSymbol,
    accentColor: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    describe: Boolean = false
) {
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(NexusShape)
            .background(accentColor.copy(alpha = 0.18f))
            .border(1.5.dp, accentColor, NexusShape),
        contentAlignment = Alignment.Center
    ) {
        CartoGlyph(
            symbol = symbol,
            tint = tint,
            size = iconSize,
            describe = describe
        )
    }
}
