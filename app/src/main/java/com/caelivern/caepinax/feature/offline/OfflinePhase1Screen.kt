package com.caelivern.caepinax.feature.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxEmptyStateCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle

@Composable
fun OfflinePhase1Screen(
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("offline_screen"),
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
                title = "Offline Maps",
                subtitle = "0 regional packs installed · Local-first storage"
            )
        }

        item {
            CaepinaxPanel(active = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Offline Storage",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    Text(
                        text = "0 MB used",
                        style = tabularTelemetryStyle(fontSizeSp = 14f, fontWeight = FontWeight.Bold),
                        color = tokens.primaryInk
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(tokens.trackColor)
                )
                Text(
                    text = "Regional PMTiles archives, staging directories, and tile caches are excluded from cloud backups by Android Auto Backup rules.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = tokens.secondaryInk
                )
            }
        }

        item {
            CaepinaxEmptyStateCard(
                symbol = CartoSymbol.Offline,
                title = "Pack Verification & Imports in Phase 6",
                description = "Caepinax will support sideloaded and resumable regional PMTiles + SQLite POI packs protected by Ed25519 manifest authentication, SHA-256 checksum verification, and atomic updates that keep existing offline regions intact until replacements are verified."
            )
        }
    }
}
