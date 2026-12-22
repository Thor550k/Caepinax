package com.caelivern.caepinax.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.components.SettingsNavigationCard
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxMotion
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.ScreenAnimationChoice
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private enum class SettingsPage(
    val id: String,
    val symbol: CartoSymbol,
    val title: String,
    val description: String
) {
    MAIN("main", CartoSymbol.Settings, "Settings", ""),
    APPEARANCE("appearance", CartoSymbol.Appearance, "Appearance", "Themes, outdoor contrast, accents, glass, motion, and presets"),
    TYPOGRAPHY("typography", CartoSymbol.Typography, "Typography", "Built-in typefaces, local TTF/OTF import, and readable fallback"),
    UNITS("units", CartoSymbol.Units, "Units & Coordinates", "Metric or imperial distances and DD, DMS, or DDM format"),
    LOCATION("location", CartoSymbol.Locate, "Location & GPS", "Offline GNSS posture, permissions, and anti-stale rules"),
    OFFLINE_STORAGE("offline_storage", CartoSymbol.Storage, "Offline & Storage", "Local storage isolation and cloud backup exclusions"),
    PRIVACY("privacy", CartoSymbol.Shield, "Privacy & Local Data", "Zero accounts, zero tracking, and device-only data posture"),
    ABOUT("about", CartoSymbol.Info, "About Caepinax", "Caelivern credits, version info, and open-source licenses")
}

private val hubCategories = listOf(
    SettingsPage.APPEARANCE,
    SettingsPage.TYPOGRAPHY,
    SettingsPage.UNITS,
    SettingsPage.LOCATION,
    SettingsPage.OFFLINE_STORAGE,
    SettingsPage.PRIVACY,
    SettingsPage.ABOUT
)

@Composable
fun SettingsScreen(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    onImportedFontActivated: (String, FontFamily?) -> Unit,
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier
) {
    var currentPageId by rememberSaveable { mutableStateOf(SettingsPage.MAIN.id) }
    val currentPage = SettingsPage.entries.firstOrNull { it.id == currentPageId } ?: SettingsPage.MAIN

    BackHandler(enabled = currentPage != SettingsPage.MAIN) {
        currentPageId = SettingsPage.MAIN.id
    }

    val motion = LocalCaepinaxMotion.current
    val anim = motion.effectiveScreenAnimation
    val duration = motion.durationMillis
    val enterDuration = (duration * 14 / 15).coerceAtLeast(1)
    val exitDuration = (duration * 4 / 5).coerceAtLeast(1)

    key(anim, duration) {
        AnimatedContent(
            targetState = currentPage,
            modifier = modifier
                .fillMaxSize()
                .testTag("settings_screen"),
            transitionSpec = {
                val forward = initialState == SettingsPage.MAIN && targetState != SettingsPage.MAIN
                val enterDir = if (forward) 1 else -1
                val exitDir = -enterDir
                val transform = when (anim) {
                    ScreenAnimationChoice.CAEPINAX_FLOW -> {
                        (slideInHorizontally(tween(enterDuration)) { enterDir * (it / 8) } + fadeIn(tween(enterDuration)))
                            .togetherWith(
                                slideOutHorizontally(tween(exitDuration)) { exitDir * (it / 12) } + fadeOut(tween(exitDuration))
                            )
                    }

                    ScreenAnimationChoice.FADE -> {
                        fadeIn(tween(enterDuration)).togetherWith(fadeOut(tween(exitDuration)))
                    }

                    ScreenAnimationChoice.SLIDE -> {
                        slideInHorizontally(tween(enterDuration)) { enterDir * it }
                            .togetherWith(slideOutHorizontally(tween(exitDuration)) { exitDir * it })
                    }

                    ScreenAnimationChoice.NONE -> {
                        EnterTransition.None.togetherWith(ExitTransition.None)
                    }
                }
                transform.using(SizeTransform(clip = true))
            },
            label = "CaepinaxSettingsNavigation"
        ) { page ->
            when (page) {
                SettingsPage.MAIN -> SettingsHubPage(
                    snapshot = snapshot,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onCategoryClick = { currentPageId = it.id }
                )

                SettingsPage.APPEARANCE -> AppearanceSettingsScreen(
                    snapshot = snapshot,
                    preferencesStore = preferencesStore,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.TYPOGRAPHY -> TypographySettingsScreen(
                    snapshot = snapshot,
                    preferencesStore = preferencesStore,
                    onImportedFontActivated = onImportedFontActivated,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.UNITS -> UnitsAndCoordinatesSettingsScreen(
                    snapshot = snapshot,
                    preferencesStore = preferencesStore,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.LOCATION -> LocationSettingsScreen(
                    snapshot = snapshot,
                    preferencesStore = preferencesStore,
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.OFFLINE_STORAGE -> OfflineStorageSettingsScreen(
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.PRIVACY -> PrivacySettingsScreen(
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )

                SettingsPage.ABOUT -> AboutCaepinaxSettingsScreen(
                    bottomContentPaddingDp = bottomContentPaddingDp,
                    onBack = { currentPageId = SettingsPage.MAIN.id }
                )
            }
        }
    }
}

@Composable
private fun SettingsHubPage(
    snapshot: CaepinaxPreferencesSnapshot,
    bottomContentPaddingDp: Int,
    onCategoryClick: (SettingsPage) -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("settings_hub"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 20).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "settings_header") {
            CaepinaxScreenHeader(
                title = "Settings",
                subtitle = "Customize Caepinax · Local device preferences"
            )
        }

        if (snapshot.corruptedStorageRecovered) {
            item(key = "corruption_notice") {
                CaepinaxPanel(active = true) {
                    Text(
                        text = "Preferences Restored",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.telemetryWarning
                    )
                    Text(
                        text = "A corrupted preferences file was safely replaced with AMOLED Black and Horizon Blue defaults.",
                        fontSize = 13.sp,
                        color = tokens.secondaryInk
                    )
                }
            }
        }

        items(items = hubCategories, key = { it.id }) { category ->
            SettingsNavigationCard(
                symbol = category.symbol,
                title = category.title,
                description = category.description,
                onClick = { onCategoryClick(category) },
                modifier = Modifier.testTag("settings_card_${category.id}")
            )
        }
    }
}
