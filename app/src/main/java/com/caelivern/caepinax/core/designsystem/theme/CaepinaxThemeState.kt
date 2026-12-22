package com.caelivern.caepinax.core.designsystem.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.caelivern.caepinax.core.designsystem.typography.BaseCaepinaxTypography
import com.caelivern.caepinax.core.designsystem.typography.FontVault
import com.caelivern.caepinax.core.designsystem.typography.resolveBuiltInFontFamily
import com.caelivern.caepinax.core.designsystem.typography.withFontFamily

/**
 * Resolved visual tokens consumed across Caepinax UI screens and components.
 */
data class CaepinaxThemeTokens(
    val surfaceMode: SurfaceMode,
    val baseAccent: Color,
    val accentId: String,
    val daylightContrastBoost: Boolean,
    val glassTransparency: Int,
    val palette: PersonalPalette
) {
    val isLight: Boolean get() = surfaceMode.isLight

    val canvasBackground: Color = when (surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> CaepinaxColors.AmoledCanvas
        SurfaceMode.SMOKY_SLATE -> CaepinaxColors.SmokyCanvas
        SurfaceMode.HIGH_CONTRAST_LIGHT -> CaepinaxColors.LightCanvas
    }

    val primaryInk: Color = when (surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> CaepinaxColors.AmoledPrimaryInk
        SurfaceMode.SMOKY_SLATE -> CaepinaxColors.SmokyPrimaryInk
        SurfaceMode.HIGH_CONTRAST_LIGHT -> CaepinaxColors.LightPrimaryInk
    }

    val secondaryInk: Color = when {
        surfaceMode.isLight -> CaepinaxColors.LightSecondaryInk
        daylightContrastBoost -> CaepinaxColors.DaylightDarkSecondaryInk
        surfaceMode == SurfaceMode.SMOKY_SLATE -> CaepinaxColors.SmokySecondaryInk
        else -> CaepinaxColors.AmoledSecondaryInk
    }

    val trackColor: Color = when (surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> CaepinaxColors.AmoledTrack
        SurfaceMode.SMOKY_SLATE -> CaepinaxColors.SmokyTrack
        SurfaceMode.HIGH_CONTRAST_LIGHT -> CaepinaxColors.LightTrack
    }

    // Contrast-checked accent roles from PersonalPalette
    val accentText: Color get() = palette.text
    val accentHeading: Color get() = palette.heading
    val accentGraphic: Color get() = palette.graphic
    val accentSurface: Color get() = palette.surface
    val onAccentSurface: Color get() = palette.ink

    // Accent-independent semantic telemetry tokens
    val telemetryLive: Color = if (isLight) CaepinaxColors.TelemetryLiveLight else CaepinaxColors.TelemetryLiveDark
    val telemetryWarning: Color = if (isLight) CaepinaxColors.TelemetryWarningLight else CaepinaxColors.TelemetryWarningDark
    val telemetryAcquiring: Color = if (isLight) CaepinaxColors.TelemetryAcquiringLight else CaepinaxColors.TelemetryAcquiringDark
    val telemetryError: Color = if (isLight) CaepinaxColors.TelemetryErrorLight else CaepinaxColors.TelemetryErrorDark

    companion object {
        fun fromSnapshot(snapshot: CaepinaxPreferencesSnapshot): CaepinaxThemeTokens {
            val baseAccent = snapshot.customSwatches[snapshot.accentId]?.let { colorFromHex(it.hex) }
                ?: BuiltInAccent.fromStoredName(snapshot.accentId).color
            val palette = PersonalPalette(base = baseAccent, surfaceMode = snapshot.surfaceMode)
            return CaepinaxThemeTokens(
                surfaceMode = snapshot.surfaceMode,
                baseAccent = baseAccent,
                accentId = snapshot.accentId,
                daylightContrastBoost = snapshot.daylightContrastBoost,
                glassTransparency = snapshot.glassTransparency.coerceIn(0, MAX_GLASS_TRANSPARENCY),
                palette = palette
            )
        }
    }
}

data class CaepinaxFontState(
    val fontId: String = BuiltInFont.SYSTEM.storedName,
    val fontFamily: FontFamily = FontFamily.Default,
    val isImportedFontActive: Boolean = false,
    val importedFontNames: Map<String, String> = emptyMap(),
    val vault: FontVault? = null
)

val LocalCaepinaxTheme = compositionLocalOf {
    CaepinaxThemeTokens.fromSnapshot(CaepinaxPreferencesSnapshot())
}

val LocalCaepinaxFont = compositionLocalOf {
    CaepinaxFontState()
}

val LocalCaepinaxMotion = compositionLocalOf {
    CaepinaxMotionState()
}

val LocalCaepinaxUnits = compositionLocalOf {
    UnitSystem.METRIC
}

val LocalCaepinaxCoordFormat = compositionLocalOf {
    CoordinateFormat.DD
}

@Composable
fun CaepinaxTheme(
    snapshot: CaepinaxPreferencesSnapshot,
    activeImportedFont: FontFamily? = null,
    fontVault: FontVault? = null,
    content: @Composable () -> Unit
) {
    val tokens = remember(
        snapshot.surfaceMode,
        snapshot.accentId,
        snapshot.daylightContrastBoost,
        snapshot.glassTransparency,
        snapshot.customSwatches
    ) {
        CaepinaxThemeTokens.fromSnapshot(snapshot)
    }

    val resolvedImportedFont = if (
        snapshot.fontId.startsWith(CaepinaxPreferencesStore.IMPORTED_FONT_PREFIX)
    ) {
        activeImportedFont
    } else {
        null
    }
    val isImported = resolvedImportedFont != null
    val resolvedFontFamily = remember(snapshot.fontId, resolvedImportedFont) {
        resolvedImportedFont ?: resolveBuiltInFontFamily(BuiltInFont.fromStoredName(snapshot.fontId))
    }

    val fontState = remember(snapshot.fontId, resolvedFontFamily, isImported, snapshot.importedFontNames, fontVault) {
        CaepinaxFontState(
            fontId = snapshot.fontId,
            fontFamily = resolvedFontFamily,
            isImportedFontActive = isImported,
            importedFontNames = snapshot.importedFontNames,
            vault = fontVault
        )
    }

    val motionState = remember(
        snapshot.screenAnimation,
        snapshot.tabAnimation,
        snapshot.motionSpeed,
        snapshot.reduceMotion
    ) {
        CaepinaxMotionState(
            screenAnimation = snapshot.screenAnimation,
            tabAnimation = snapshot.tabAnimation,
            motionSpeed = snapshot.motionSpeed,
            reduceMotion = snapshot.reduceMotion
        )
    }

    val colorScheme = remember(tokens) {
        if (tokens.isLight) {
            lightColorScheme(
                primary = tokens.accentSurface,
                onPrimary = tokens.onAccentSurface,
                secondary = tokens.accentGraphic,
                background = tokens.canvasBackground,
                onBackground = tokens.primaryInk,
                surface = CaepinaxColors.LightPanelTop,
                onSurface = tokens.primaryInk,
                surfaceVariant = CaepinaxColors.LightPanelBottom,
                onSurfaceVariant = tokens.secondaryInk
            )
        } else {
            darkColorScheme(
                primary = tokens.accentSurface,
                onPrimary = tokens.onAccentSurface,
                secondary = tokens.accentGraphic,
                background = tokens.canvasBackground,
                onBackground = tokens.primaryInk,
                surface = if (tokens.surfaceMode == SurfaceMode.SMOKY_SLATE) Color(0xFF1F242B) else Color(0xFF121212),
                onSurface = tokens.primaryInk,
                surfaceVariant = Color(0xFF1B1F26),
                onSurfaceVariant = tokens.secondaryInk
            )
        }
    }

    val typography = remember(resolvedFontFamily) {
        BaseCaepinaxTypography.withFontFamily(resolvedFontFamily)
    }

    CompositionLocalProvider(
        LocalCaepinaxTheme provides tokens,
        LocalCaepinaxFont provides fontState,
        LocalCaepinaxMotion provides motionState,
        LocalCaepinaxUnits provides snapshot.unitSystem,
        LocalCaepinaxCoordFormat provides snapshot.coordinateFormat
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}

/**
 * Safety escape hatch inherited from SkyShell:
 * Whenever a user-imported custom typeface is active, Settings, navigation labels, and
 * critical safety/telemetry surfaces render in FontFamily.Default so the user can never
 * lock themselves out of controls or misread safety warnings.
 */
@Composable
fun SafeFontScope(content: @Composable () -> Unit) {
    val fontState = LocalCaepinaxFont.current
    if (!fontState.isImportedFontActive) {
        content()
        return
    }
    val safeTypography = remember { BaseCaepinaxTypography.withFontFamily(FontFamily.Default) }
    val safeStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Default)
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = safeTypography
    ) {
        CompositionLocalProvider(LocalTextStyle provides safeStyle) {
            content()
        }
    }
}
