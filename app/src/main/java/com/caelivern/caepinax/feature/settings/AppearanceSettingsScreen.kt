package com.caelivern.caepinax.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxRadioCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSubScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSwatchPreview
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.components.CaepinaxToggleCard
import com.caelivern.caepinax.core.designsystem.components.SettingsNavigationCard
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.BuiltInAccent
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxFont
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.MAX_GLASS_TRANSPARENCY
import com.caelivern.caepinax.core.designsystem.theme.MotionSpeedChoice
import com.caelivern.caepinax.core.designsystem.theme.PersonalPalette
import com.caelivern.caepinax.core.designsystem.theme.ScreenAnimationChoice
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.theme.TabAnimationChoice
import com.caelivern.caepinax.core.designsystem.theme.colorFromHex
import com.caelivern.caepinax.core.designsystem.theme.normalizeHex
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import kotlinx.coroutines.launch

private enum class AppearanceSubPage {
    MAIN, THEME_SURFACE, ACCENT, MOTION, PRESETS
}

@Composable
fun AppearanceSettingsScreen(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    var subPageName by rememberSaveable { mutableStateOf(AppearanceSubPage.MAIN.name) }
    val subPage = runCatching { AppearanceSubPage.valueOf(subPageName) }.getOrDefault(AppearanceSubPage.MAIN)

    BackHandler(enabled = subPage != AppearanceSubPage.MAIN) {
        subPageName = AppearanceSubPage.MAIN.name
    }

    when (subPage) {
        AppearanceSubPage.MAIN -> AppearanceHub(
            snapshot = snapshot,
            preferencesStore = preferencesStore,
            bottomContentPaddingDp = bottomContentPaddingDp,
            onOpenSubPage = { subPageName = it.name },
            onBack = onBack
        )

        AppearanceSubPage.THEME_SURFACE -> ThemeAndOutdoorSurfacePage(
            snapshot = snapshot,
            preferencesStore = preferencesStore,
            bottomContentPaddingDp = bottomContentPaddingDp,
            onBack = { subPageName = AppearanceSubPage.MAIN.name }
        )

        AppearanceSubPage.ACCENT -> AccentColorPage(
            snapshot = snapshot,
            preferencesStore = preferencesStore,
            bottomContentPaddingDp = bottomContentPaddingDp,
            onBack = { subPageName = AppearanceSubPage.MAIN.name }
        )

        AppearanceSubPage.MOTION -> MotionSettingsPage(
            snapshot = snapshot,
            preferencesStore = preferencesStore,
            bottomContentPaddingDp = bottomContentPaddingDp,
            onBack = { subPageName = AppearanceSubPage.MAIN.name }
        )

        AppearanceSubPage.PRESETS -> AppearancePresetsPage(
            snapshot = snapshot,
            preferencesStore = preferencesStore,
            bottomContentPaddingDp = bottomContentPaddingDp,
            onBack = { subPageName = AppearanceSubPage.MAIN.name }
        )
    }
}

@Composable
private fun AppearanceHub(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onOpenSubPage: (AppearanceSubPage) -> Unit,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("appearance_hub"),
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
                title = "Appearance",
                subtitle = "${snapshot.surfaceMode.displayName} · Contrast ${"%.1f".format(tokens.palette.textContrastRatio)}:1",
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        item {
            SettingsNavigationCard(
                symbol = CartoSymbol.Layers,
                title = "Theme & Outdoor Surface",
                description = "AMOLED Black, Smoky Slate, High-Contrast Light, Daylight Boost, and glass transparency",
                onClick = { onOpenSubPage(AppearanceSubPage.THEME_SURFACE) },
                modifier = Modifier.testTag("appearance_theme_surface")
            )
        }

        item {
            SettingsNavigationCard(
                symbol = CartoSymbol.Appearance,
                title = "Accent Color",
                description = "Horizon Blue default, SkyShell Ice preset, outdoor accents, and custom HEX swatches",
                onClick = { onOpenSubPage(AppearanceSubPage.ACCENT) },
                modifier = Modifier.testTag("appearance_accent")
            )
        }

        item {
            SettingsNavigationCard(
                symbol = CartoSymbol.Compass,
                title = "Motion & Transitions",
                description = "Screen transitions, tab animations, speed, and Reduce Motion",
                onClick = { onOpenSubPage(AppearanceSubPage.MOTION) },
                modifier = Modifier.testTag("appearance_motion")
            )
        }

        item {
            SettingsNavigationCard(
                symbol = CartoSymbol.Storage,
                title = "Appearance Presets",
                description = "Save and restore full visual setups (${snapshot.presets.size} saved)",
                onClick = { onOpenSubPage(AppearanceSubPage.PRESETS) },
                modifier = Modifier.testTag("appearance_presets")
            )
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Reset Appearance",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Restores AMOLED Black, Horizon Blue, System Default font, and standard motion without removing saved presets or custom swatches.",
                    fontSize = 13.sp,
                    color = tokens.secondaryInk
                )
                CaepinaxOptionButton(
                    text = "Restore Defaults",
                    onClick = { scope.launch { preferencesStore.resetAppearanceDefaults() } }
                )
            }
        }
    }
}

@Composable
private fun ThemeAndOutdoorSurfacePage(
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
            .testTag("theme_surface_page"),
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
                title = "Theme & Surface",
                subtitle = "Optimize for night battery or bright sunlight",
                onBack = onBack
            )
        }

        item { CaepinaxSectionLabel("Surface Mode") }

        items(SurfaceMode.entries, key = { it.storedName }) { mode ->
            CaepinaxRadioCard(
                title = mode.displayName,
                description = mode.description,
                selected = snapshot.surfaceMode == mode,
                onClick = { scope.launch { preferencesStore.setSurfaceMode(mode) } },
                modifier = Modifier.testTag("surface_mode_${mode.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Outdoor Visibility") }

        item {
            CaepinaxToggleCard(
                title = "Daylight Contrast Boost",
                description = "Increases dark panel opacity, widens borders, and brightens secondary text for sunlit terrain",
                checked = snapshot.daylightContrastBoost,
                onCheckedChange = { scope.launch { preferencesStore.setDaylightContrastBoost(it) } },
                modifier = Modifier.testTag("toggle_daylight_boost")
            )
        }

        item {
            var sliderGlass by remember(snapshot.glassTransparency) {
                mutableFloatStateOf(snapshot.glassTransparency.toFloat())
            }
            CaepinaxPanel {
                Text(
                    text = "Glass Transparency",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = when {
                        snapshot.surfaceMode.isLight -> "Disabled in High-Contrast Light to maintain outdoor legibility."
                        snapshot.daylightContrastBoost -> "Paused while Daylight Contrast Boost is active."
                        else -> "+${sliderGlass.toInt()}% extra transparency · 0% keeps default frosted glass"
                    },
                    fontSize = 13.sp,
                    color = tokens.secondaryInk
                )
                Slider(
                    value = sliderGlass,
                    onValueChange = { sliderGlass = it },
                    onValueChangeFinished = {
                        val commit = sliderGlass.toInt()
                        scope.launch { preferencesStore.setGlassTransparency(commit) }
                    },
                    enabled = !snapshot.surfaceMode.isLight && !snapshot.daylightContrastBoost,
                    valueRange = 0f..MAX_GLASS_TRANSPARENCY.toFloat(),
                    steps = MAX_GLASS_TRANSPARENCY - 1,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Glass transparency percentage" },
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accentGraphic,
                        activeTrackColor = tokens.accentGraphic,
                        inactiveTrackColor = tokens.trackColor
                    )
                )
                CaepinaxOptionButton(
                    text = "Reset to 0%",
                    enabled = snapshot.glassTransparency > 0 || sliderGlass.toInt() > 0,
                    onClick = {
                        sliderGlass = 0f
                        scope.launch { preferencesStore.setGlassTransparency(0) }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentColorPage(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val scope = rememberCoroutineScope()

    var customName by rememberSaveable { mutableStateOf("") }
    var customHex by rememberSaveable { mutableStateOf("4FB8FF") }
    var statusMessage by rememberSaveable { mutableStateOf("") }

    val parsedHex = normalizeHex(customHex)
    val previewPalette = remember(parsedHex, snapshot.surfaceMode) {
        parsedHex?.let { PersonalPalette(colorFromHex(it), snapshot.surfaceMode) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("accent_color_page"),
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
                title = "Accent Color",
                subtitle = "Contrast-verified for ${snapshot.surfaceMode.displayName}",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel(active = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CaepinaxSwatchPreview(color = tokens.accentGraphic)
                    ColumnText(
                        title = "Active Contrast Check",
                        subtitle = "Text ${"%.2f".format(tokens.palette.textContrastRatio)}:1 · Graphic ${"%.2f".format(tokens.palette.graphicContrastRatio)}:1 (WCAG AA enforced)"
                    )
                }
            }
        }

        item { CaepinaxSectionLabel("Built-In Accents") }

        items(BuiltInAccent.entries, key = { "builtin_${it.storedName}" }) { preset ->
            CaepinaxRadioCard(
                title = preset.displayName,
                description = preset.description,
                selected = snapshot.accentId == preset.storedName,
                onClick = { scope.launch { preferencesStore.setAccentId(preset.storedName) } },
                leading = { CaepinaxSwatchPreview(color = preset.color) },
                modifier = Modifier.testTag("accent_preset_${preset.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Custom HEX Swatches (${snapshot.customSwatches.size}/32)") }

        item {
            CaepinaxPanel {
                CaepinaxTextField(
                    label = "Swatch Name",
                    value = customName,
                    onValueChange = { customName = it },
                    placeholder = "e.g., Glacier Ridge"
                )
                CaepinaxTextField(
                    label = "6-Digit HEX",
                    value = customHex,
                    onValueChange = { customHex = it },
                    limit = 7,
                    placeholder = "4FB8FF"
                )
                if (previewPalette != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CaepinaxSwatchPreview(color = previewPalette.text)
                        Text(
                            text = "Derived text contrast: ${"%.2f".format(previewPalette.textContrastRatio)}:1",
                            style = tabularTelemetryStyle(fontSizeSp = 12f),
                            color = previewPalette.text
                        )
                    }
                } else {
                    Text(
                        text = "Enter a valid 6-digit HEX value (e.g., 4FB8FF).",
                        fontSize = 13.sp,
                        color = tokens.telemetryWarning
                    )
                }
                CaepinaxOptionButton(
                    text = "Save & Apply Swatch",
                    enabled = parsedHex != null && customName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                val swatch = preferencesStore.saveCustomSwatch(customName, customHex)
                                preferencesStore.setAccentId(swatch.id)
                                customName = ""
                                statusMessage = "Saved ${swatch.name}."
                            }.onFailure {
                                statusMessage = it.message ?: "Unable to save swatch."
                            }
                        }
                    }
                )
                if (statusMessage.isNotBlank()) {
                    Text(text = statusMessage, fontSize = 13.sp, color = tokens.secondaryInk)
                }
            }
        }

        items(snapshot.customSwatches.values.toList(), key = { "custom_${it.id}" }) { swatch ->
            CaepinaxPanel(active = snapshot.accentId == swatch.id) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CaepinaxSwatchPreview(color = colorFromHex(swatch.hex))
                    ColumnText(title = swatch.name, subtitle = "#${swatch.hex}")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CaepinaxOptionButton(
                        text = if (snapshot.accentId == swatch.id) "Selected" else "Apply",
                        selected = snapshot.accentId == swatch.id,
                        onClick = { scope.launch { preferencesStore.setAccentId(swatch.id) } }
                    )
                    CaepinaxOptionButton(
                        text = "Remove",
                        onClick = { scope.launch { preferencesStore.removeCustomSwatch(swatch.id) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun MotionSettingsPage(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("motion_settings_page"),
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
                title = "Motion",
                subtitle = "Transitions, speed, and accessibility",
                onBack = onBack
            )
        }

        item {
            CaepinaxToggleCard(
                title = "Reduce Motion",
                description = "Replaces slide transitions with brief crossfades and snappy timing",
                checked = snapshot.reduceMotion,
                onCheckedChange = { scope.launch { preferencesStore.setReduceMotion(it) } },
                modifier = Modifier.testTag("motion_reduce_toggle")
            )
        }

        item { CaepinaxSectionLabel("Screen Transitions") }
        items(ScreenAnimationChoice.entries, key = { "screen_${it.storedName}" }) { choice ->
            CaepinaxRadioCard(
                title = choice.displayName,
                description = "Used when opening Settings sub-pages",
                selected = snapshot.screenAnimation == choice,
                onClick = { scope.launch { preferencesStore.setScreenAnimation(choice) } },
                modifier = Modifier.testTag("motion_screen_${choice.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Tab Transitions") }
        items(TabAnimationChoice.entries, key = { "tab_${it.storedName}" }) { choice ->
            CaepinaxRadioCard(
                title = choice.displayName,
                description = "Used when switching primary navigation destinations",
                selected = snapshot.tabAnimation == choice,
                onClick = { scope.launch { preferencesStore.setTabAnimation(choice) } },
                modifier = Modifier.testTag("motion_tab_${choice.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Motion Speed") }
        items(MotionSpeedChoice.entries, key = { "speed_${it.storedName}" }) { choice ->
            CaepinaxRadioCard(
                title = choice.displayName,
                description = "${choice.durationMillis} ms base duration",
                selected = snapshot.motionSpeed == choice,
                onClick = { scope.launch { preferencesStore.setMotionSpeed(choice) } },
                modifier = Modifier.testTag("motion_speed_${choice.storedName.lowercase()}")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePresetsPage(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val fontVault = LocalCaepinaxFont.current.vault
    val scope = rememberCoroutineScope()

    var presetName by rememberSaveable { mutableStateOf("") }
    var notice by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("appearance_presets_page"),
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
                title = "Presets",
                subtitle = "Save and switch full visual configurations",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel {
                CaepinaxTextField(
                    label = "Preset Name",
                    value = presetName,
                    onValueChange = { presetName = it },
                    placeholder = "e.g., Bright Trail Daylight"
                )
                CaepinaxOptionButton(
                    text = "Save Current Appearance",
                    enabled = presetName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                val saved = preferencesStore.savePreset(presetName, snapshot)
                                presetName = ""
                                notice = "Saved preset \"${saved.name}\"."
                            }.onFailure {
                                notice = it.message ?: "Unable to save preset."
                            }
                        }
                    }
                )
                if (notice.isNotBlank()) {
                    Text(text = notice, fontSize = 13.sp, color = tokens.secondaryInk)
                }
            }
        }

        items(snapshot.presets.values.toList(), key = { it.id }) { preset ->
            CaepinaxPanel {
                Text(
                    text = preset.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "${preset.surfaceMode.displayName} · ${preset.accentId} · ${preset.fontId}",
                    fontSize = 13.sp,
                    color = tokens.secondaryInk
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CaepinaxOptionButton(
                        text = "Apply",
                        onClick = {
                            scope.launch {
                                notice = preferencesStore.applyPreset(preset) { fontId ->
                                    fontVault?.existsLocally(fontId) == true
                                }
                            }
                        }
                    )
                    CaepinaxOptionButton(
                        text = "Delete",
                        onClick = {
                            scope.launch {
                                preferencesStore.deletePreset(preset.id)
                                notice = "Deleted preset."
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnText(title: String, subtitle: String) {
    val tokens = LocalCaepinaxTheme.current
    androidx.compose.foundation.layout.Column {
        Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = tokens.primaryInk)
        Text(text = subtitle, fontSize = 13.sp, color = tokens.secondaryInk)
    }
}
