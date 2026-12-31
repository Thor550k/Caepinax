package com.caelivern.caepinax.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.BuildConfig
import com.caelivern.caepinax.R
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxRadioCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSubScreenHeader
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import kotlinx.coroutines.launch

@Composable
fun UnitsAndCoordinatesSettingsScreen(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("units_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "Units & Coords",
                subtitle = "Distance units and coordinate notation",
                onBack = onBack
            )
        }

        item { CaepinaxSectionLabel("Distance & Elevation Units") }
        items(UnitSystem.entries, key = { "unit_${it.storedName}" }) { unit ->
            CaepinaxRadioCard(
                title = unit.displayName,
                description = unit.summary,
                selected = snapshot.unitSystem == unit,
                onClick = { scope.launch { preferencesStore.setUnitSystem(unit) } },
                modifier = Modifier.testTag("unit_option_${unit.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Coordinate Format (v1)") }
        items(CoordinateFormat.entries, key = { "coord_${it.storedName}" }) { format ->
            CaepinaxRadioCard(
                title = "${format.displayName} (${format.code})",
                description = format.example,
                selected = snapshot.coordinateFormat == format,
                onClick = { scope.launch { preferencesStore.setCoordinateFormat(format) } },
                modifier = Modifier.testTag("coord_option_${format.storedName.lowercase()}")
            )
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Planned Grid Extensions",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Coordinates are stored internally as canonical WGS84 degrees so UTM and MGRS formatters can be added without migrating saved waypoints.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = tokens.secondaryInk
                )
            }
        }
    }
}

@Composable
fun OfflineStorageSettingsScreen(
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("offline_storage_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "Offline & Storage",
                subtitle = "Backup exclusions and pack integrity",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Cloud Backup Exclusions Active",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentHeading
                )
                Text(
                    text = "Downloaded map regions, staging directories, tile caches, and imported font files live in no-backup storage and are excluded via Android backup and data extraction rules. Signed .caepack imports are verified locally using Ed25519 manifest signatures and streaming SHA-256 digests with zero network permissions; legacy unsigned .pmtiles remain explicitly labeled.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.secondaryInk
                )
            }
        }
    }
}

@Composable
fun PrivacySettingsScreen(
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("privacy_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "Privacy",
                subtitle = "Local-first and account-free by design",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Zero Accounts · Zero Telemetry",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentHeading
                )
                Text(
                    text = "Caepinax requires no account, collects no analytics, and makes no network connections. Location is read from your device's own GNSS receiver only while the app is in the foreground and is never tracked in the background. Live telemetry remains in memory unless you explicitly start a local trail recording or save a waypoint — both stay exclusively in non-backed-up local storage and can be deleted at any time.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.secondaryInk
                )
            }
        }
    }
}

@Composable
fun AboutCaepinaxSettingsScreen(
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("about_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "About Caepinax",
                subtitle = "Developed by Caelivern",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel(active = true) {
                val brandBitmap = ImageBitmap.imageResource(id = R.drawable.caepinax_brand_emblem)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(if (tokens.isLight) Color.Transparent else Color(0xFFEAF4FC))
                            .border(
                                width = 1.dp,
                                color = tokens.accentGraphic.copy(alpha = if (tokens.isLight) 0.35f else 0.55f),
                                shape = CircleShape
                            )
                            .padding(6.dp)
                            .testTag("about_brand_emblem"),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = brandBitmap,
                            contentDescription = "Caepinax official emblem",
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Caepinax",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentHeading
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}",
                            fontSize = 13.sp,
                            color = tokens.secondaryInk
                        )
                    }
                }
                Text(
                    text = "Offline-first Android mapping, navigation, and wilderness exploration application by Caelivern.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.primaryInk
                )
            }
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Open-Source Attributions",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "• Inter Variable Typeface — SIL Open Font License 1.1\n• AndroidX Jetpack Compose, DataStore, Lifecycle, SplashScreen — Apache License 2.0",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = tokens.secondaryInk
                )
            }
        }
    }
}
