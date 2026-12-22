package com.caelivern.caepinax.feature.waypoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxEmptyStateCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle

@Composable
fun WaypointsPhase1Screen(
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("waypoints_screen"),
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
                title = "Waypoints",
                subtitle = "Personal local locations · Separate from regional POIs"
            )
        }

        item {
            CaepinaxEmptyStateCard(
                symbol = CartoSymbol.Waypoints,
                title = "Personal Waypoints Ready in Phase 4",
                description = "Saved locations with custom names, colors, icons, categories, coordinates, notes, and Direct Bearing (straight-line) guidance will be stored locally in Room without requiring an account or internet access."
            )
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Active Display Preferences",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Units: ${units.displayName} (${units.summary})",
                    fontSize = 14.sp,
                    color = tokens.secondaryInk
                )
                Text(
                    text = "Format (${coordFormat.code}): ${coordFormat.example}",
                    style = tabularTelemetryStyle(fontSizeSp = 13f),
                    color = tokens.accentText
                )
            }
        }
    }
}
