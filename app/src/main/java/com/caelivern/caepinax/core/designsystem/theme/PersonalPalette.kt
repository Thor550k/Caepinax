package com.caelivern.caepinax.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.roundToInt

private val HexPattern = Regex("^#?[0-9A-Fa-f]{6}$")

fun normalizeHex(value: String): String? =
    value.trim().takeIf(HexPattern::matches)?.removePrefix("#")?.uppercase()

fun colorFromHex(hex: String): Color {
    val clean = requireNotNull(normalizeHex(hex)) { "Invalid 6-digit hex color: $hex" }
    return Color(clean.toLong(16) or 0xFF000000L)
}

fun Color.toHexRgb(): String {
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    return "%02X%02X%02X".format(r, g, b)
}

fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/**
 * Bi-directional WCAG contrast engine inspired by SkyShell's PersonalPalette,
 * extended to guarantee readability on BOTH dark glass and High-Contrast Light surfaces.
 *
 * - Text contrast floor: >= 4.55:1 (WCAG AA+)
 * - Graphic/icon/heading contrast floor: >= 3.05:1 (WCAG AA non-text)
 * - Ink on solid accent surface: >= 4.5:1 (Black or White)
 */
data class PersonalPalette(
    val base: Color,
    val surfaceMode: SurfaceMode
) {
    val referenceBackdrop: Color = when (surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> Color(0xFF333333)
        SurfaceMode.SMOKY_SLATE -> Color(0xFF464C54)
        SurfaceMode.HIGH_CONTRAST_LIGHT -> Color(0xFFEEF2F6)
    }

    val text: Color = base.ensureReadable(
        background = referenceBackdrop,
        targetRatio = 4.55f,
        lightSurface = surfaceMode.isLight
    )

    val graphic: Color = base.ensureReadable(
        background = referenceBackdrop,
        targetRatio = 3.05f,
        lightSurface = surfaceMode.isLight
    )

    val heading: Color = text

    val surface: Color = graphic

    val ink: Color = if (contrastRatio(surface, Color.Black) >= contrastRatio(surface, Color.White)) {
        Color.Black
    } else {
        Color.White
    }

    val textContrastRatio: Float
        get() = contrastRatio(text, referenceBackdrop)

    val graphicContrastRatio: Float
        get() = contrastRatio(graphic, referenceBackdrop)
}

private fun Color.ensureReadable(
    background: Color,
    targetRatio: Float,
    lightSurface: Boolean
): Color {
    return if (lightSurface) {
        ensureReadableOnLight(background, targetRatio)
    } else {
        ensureReadableOnDark(background, targetRatio)
    }
}

/**
 * On dark surfaces: preserve hue/saturation first by lifting the strongest channel to 1.0,
 * then blend remaining channels toward white only as far as needed.
 */
private fun Color.ensureReadableOnDark(background: Color, ratio: Float): Color {
    if (contrastRatio(this, background) >= ratio && luminance() > background.luminance()) {
        return this
    }
    val maxChannel = maxOf(red, green, blue)
    fun candidate(t: Float): Color {
        fun channel(c: Float): Int {
            val saturatedBright = if (maxChannel == 0f) 1f else c / maxChannel
            val value = if (t < 1f) {
                c + (saturatedBright - c) * t
            } else {
                saturatedBright + (1f - saturatedBright) * (t - 1f)
            }
            return (value * 255f).roundToInt().coerceIn(0, 255)
        }
        return Color(channel(red), channel(green), channel(blue))
    }

    var low = 0f
    var high = 2f
    repeat(16) {
        val mid = (low + high) / 2f
        val c = candidate(mid)
        if (contrastRatio(c, background) >= ratio && c.luminance() > background.luminance()) {
            high = mid
        } else {
            low = mid
        }
    }
    return candidate(high)
}

/**
 * On light surfaces: darken proportionally toward black to preserve hue while achieving
 * the required WCAG contrast against #EEF2F6.
 */
private fun Color.ensureReadableOnLight(background: Color, ratio: Float): Color {
    if (contrastRatio(this, background) >= ratio && luminance() < background.luminance()) {
        return this
    }
    fun candidate(t: Float): Color {
        val scale = (1f - t).coerceIn(0f, 1f)
        fun channel(c: Float): Int = (c * scale * 255f).roundToInt().coerceIn(0, 255)
        return Color(channel(red), channel(green), channel(blue))
    }

    var low = 0f
    var high = 1f
    repeat(16) {
        val mid = (low + high) / 2f
        val c = candidate(mid)
        if (contrastRatio(c, background) >= ratio && c.luminance() < background.luminance()) {
            high = mid
        } else {
            low = mid
        }
    }
    return candidate(high)
}
