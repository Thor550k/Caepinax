package com.caelivern.caepinax.core.designsystem.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

val CartoGlyphTint = SemanticsPropertyKey<Color>("CartoGlyphTint")

/**
 * Original 24x24 geometric vector icon set for Caepinax (inspired by SkyShell's Vesper
 * 1.85f stroke geometry, authored specifically for offline mapping & wilderness navigation).
 */
enum class CartoSymbol(
    val label: String,
    pathData: String,
    val solid: Boolean = false
) {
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
        pathData = "M10 2H14L15 5L17 6L20 5L22 9L19.5 11V13L22 15L20 19L17 18L15 19L14 22H10L9 19L7 18L4 19L2 15L4.5 13V11L2 9L4 5L7 6L9 5Z M12 9A3 3 0 1 0 12 15A3 3 0 1 0 12 9Z"
    ),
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
