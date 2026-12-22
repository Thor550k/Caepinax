package com.caelivern.caepinax.feature.compass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CompassPhase1Screen(
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current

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
        item {
            CaepinaxScreenHeader(
                title = "Compass",
                subtitle = "Standalone magnetic instrument · Operates without GPS"
            )
        }

        item {
            CaepinaxStatusPill(
                label = "Sensor telemetry activates in Phase 3",
                dotColor = tokens.telemetryAcquiring
            )
        }

        item {
            CaepinaxPanel(modifier = Modifier.testTag("compass_gps_reference")) {
                val locState = LocalCaepinaxLocation.current
                val units = LocalCaepinaxUnits.current
                val format = LocalCaepinaxCoordFormat.current
                val view = LocationPresentation.telemetry(locState, units, format)
                Text(
                    text = "GPS Position Reference",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = LocationPresentation.status(locState, units).label,
                    fontSize = 13.sp,
                    color = tokens.secondaryInk
                )
                Text(
                    text = view.coordinate
                        ?.let { "${view.qualifier ?: ""} · $it" }
                        ?: "GPS unavailable — the compass operates independently in Phase 3",
                    style = tabularTelemetryStyle(fontSizeSp = 13f),
                    color = tokens.accentText
                )
            }
        }

        item {
            CaepinaxPanel {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "---°",
                        style = tabularTelemetryStyle(fontSizeSp = 48f, fontWeight = FontWeight.Bold),
                        color = tokens.primaryInk
                    )
                    Text(
                        text = "MAGNETIC NORTH · PREVIEW",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = tokens.accentText
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CompassDialPreviewCanvas(modifier = Modifier.size(196.dp))
                    }
                }
            }
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "4-Way Orientation Separation",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Phase 3 wires tilt-compensated Magnetic Heading, offline WMM2025 True Heading (when position is known), moving GPS Course Over Ground, and independent Map Rotation with Figure-8 calibration guidance.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.secondaryInk
                )
            }
        }
    }
}

@Composable
private fun CompassDialPreviewCanvas(modifier: Modifier = Modifier) {
    val tokens = LocalCaepinaxTheme.current
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - 8.dp.toPx()

        drawCircle(
            color = tokens.accentGraphic.copy(alpha = if (tokens.isLight) 0.55f else 0.45f),
            radius = radius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )

        for (deg in 0 until 360 step 10) {
            val rad = (deg - 90) * PI / 180.0
            val isMajor = deg % 90 == 0
            val isMid = deg % 30 == 0
            val innerLen = when {
                isMajor -> 16.dp.toPx()
                isMid -> 11.dp.toPx()
                else -> 6.dp.toPx()
            }
            val start = Offset(
                x = center.x + ((radius - innerLen) * cos(rad)).toFloat(),
                y = center.y + ((radius - innerLen) * sin(rad)).toFloat()
            )
            val end = Offset(
                x = center.x + (radius * cos(rad)).toFloat(),
                y = center.y + (radius * sin(rad)).toFloat()
            )
            drawLine(
                color = if (deg == 0) tokens.accentGraphic else tokens.secondaryInk.copy(alpha = if (isMajor) 0.85f else 0.4f),
                start = start,
                end = end,
                strokeWidth = if (isMajor) 3f else 1.5f
            )
        }

        // North pointer indicator
        drawLine(
            color = tokens.accentGraphic,
            start = center,
            end = Offset(center.x, center.y - radius * 0.62f),
            strokeWidth = 4.dp.toPx()
        )
        drawCircle(
            color = tokens.primaryInk,
            radius = 5.dp.toPx(),
            center = center
        )
    }
}
