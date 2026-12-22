package com.caelivern.caepinax.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Caepinax base color tokens.
 *
 * Signature default accent is Horizon Blue (#4FB8FF), paired with SkyShell Ice (#6FCBFF)
 * as a built-in sibling preset and outdoor-oriented accent & surface palettes.
 */
object CaepinaxColors {
    // Built-in accent swatches
    val HorizonBlue = Color(0xFF4FB8FF)
    val SkyShellIce = Color(0xFF6FCBFF)
    val GlacierDeep = Color(0xFF2B8CBA)
    val AlpinePine = Color(0xFF3FAE6A)
    val TrailAmber = Color(0xFFF2A93B)
    val NightVisionRed = Color(0xFFD9383A)

    // AMOLED Black Glass (default)
    val AmoledCanvas = Color(0xFF000000)
    val AmoledGlassTop = Color(0xC2000000)       // 76%
    val AmoledGlassBottom = Color(0xE0000000)    // 88%
    val AmoledHudTop = Color(0xE0070B10)         // 88%
    val AmoledHudBottom = Color(0xF0000000)      // 94%
    val AmoledPrimaryInk = Color(0xFFFFFFFF)
    val AmoledSecondaryInk = Color(0xFFB8B8B8)
    val AmoledTrack = Color(0xFF242830)

    // Smoky Slate Glass (SkyShell-inspired neutral dark)
    val SmokyCanvas = Color(0xFF15181D)
    val SmokyGlassTop = Color(0x805F6670)
    val SmokyGlassMid = Color(0x704A5059)
    val SmokyGlassBottom = Color(0x80363B43)
    val SmokyHudTop = Color(0xE0242A32)
    val SmokyHudBottom = Color(0xF0181C22)
    val SmokyPrimaryInk = Color(0xFFFFFFFF)
    val SmokySecondaryInk = Color(0xFFC8CDD4)
    val SmokyTrack = Color(0xFF3A4049)

    // High-Contrast Light Theme (bright outdoor sunlight readability)
    val LightCanvas = Color(0xFFF4F7FA)
    val LightPanelTop = Color(0xF0FFFFFF)        // 94%
    val LightPanelBottom = Color(0xFAEEF2F6)     // 98%
    val LightHudSurface = Color(0xF5FFFFFF)      // 96%
    val LightPrimaryInk = Color(0xFF0A0E14)
    val LightSecondaryInk = Color(0xFF364150)    // WCAG AAA on white / #EEF2F6
    val LightTrack = Color(0xFFD4DCE6)

    // Daylight Contrast Boost overrides for dark themes
    val DaylightDarkSecondaryInk = Color(0xFFDCE2EA)

    // Accent-independent semantic telemetry & safety colors (dark / light variants)
    val TelemetryLiveDark = Color(0xFF38E4AE)
    val TelemetryLiveLight = Color(0xFF0B7A57)

    val TelemetryWarningDark = Color(0xFFF5B942)
    val TelemetryWarningLight = Color(0xFF9A6000)

    val TelemetryAcquiringDark = Color(0xFF4FB8FF)
    val TelemetryAcquiringLight = Color(0xFF0068B5)

    val TelemetryErrorDark = Color(0xFFFF7A7A)
    val TelemetryErrorLight = Color(0xFFC0262D)
}
