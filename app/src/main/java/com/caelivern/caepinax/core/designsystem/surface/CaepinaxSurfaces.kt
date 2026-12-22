package com.caelivern.caepinax.core.designsystem.surface

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxColors
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.MAX_GLASS_TRANSPARENCY
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode

object CaepinaxSurfaceDefaults {
    val CardShape: Shape = RoundedCornerShape(12.dp)
    val HudShape: Shape = RoundedCornerShape(16.dp)
    val PillShape: Shape = RoundedCornerShape(50)
    val SheetShape: Shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
}

private fun Color.withExtraTransparency(extraPercent: Int): Color {
    val clamped = extraPercent.coerceIn(0, MAX_GLASS_TRANSPARENCY)
    return if (clamped == 0) this else copy(alpha = (alpha * (1f - clamped / 100f)).coerceIn(0.25f, 1f))
}

@Composable
fun Modifier.caepinaxCanvas(): Modifier {
    val tokens = LocalCaepinaxTheme.current
    return this.background(tokens.canvasBackground)
}

/**
 * Primary rounded glass/matte container following the active SurfaceMode
 * (AMOLED Black Glass, Smoky Slate Glass, or High-Contrast Light) and user transparency.
 */
@Composable
fun Modifier.caepinaxSurface(
    shape: Shape = CaepinaxSurfaceDefaults.CardShape,
    active: Boolean = false
): Modifier {
    val tokens = LocalCaepinaxTheme.current
    val extra = if (tokens.isLight || tokens.daylightContrastBoost) 0 else tokens.glassTransparency

    val brush = remember(tokens.surfaceMode, extra, tokens.daylightContrastBoost) {
        when (tokens.surfaceMode) {
            SurfaceMode.AMOLED_BLACK -> {
                val top = if (tokens.daylightContrastBoost) Color(0xEB0A0E14) else CaepinaxColors.AmoledGlassTop.withExtraTransparency(extra)
                val bottom = if (tokens.daylightContrastBoost) Color(0xF5000000) else CaepinaxColors.AmoledGlassBottom.withExtraTransparency(extra)
                Brush.verticalGradient(listOf(top, bottom))
            }

            SurfaceMode.SMOKY_SLATE -> {
                val top = if (tokens.daylightContrastBoost) Color(0xCC4B525C) else CaepinaxColors.SmokyGlassTop.withExtraTransparency(extra)
                val mid = if (tokens.daylightContrastBoost) Color(0xCC3B4149) else CaepinaxColors.SmokyGlassMid.withExtraTransparency(extra)
                val bottom = if (tokens.daylightContrastBoost) Color(0xD92B3038) else CaepinaxColors.SmokyGlassBottom.withExtraTransparency(extra)
                Brush.verticalGradient(listOf(top, mid, bottom))
            }

            SurfaceMode.HIGH_CONTRAST_LIGHT -> {
                Brush.verticalGradient(
                    listOf(CaepinaxColors.LightPanelTop, CaepinaxColors.LightPanelBottom)
                )
            }
        }
    }

    val borderWidth: Dp = when {
        tokens.isLight && active -> 2.dp
        tokens.isLight -> 1.5.dp
        tokens.daylightContrastBoost -> 1.5.dp
        active -> 1.25.dp
        else -> 1.dp
    }

    val borderColor: Color = when {
        tokens.isLight && active -> tokens.accentText.copy(alpha = 0.90f)
        tokens.isLight -> tokens.accentText.copy(alpha = 0.45f)
        active -> tokens.accentGraphic.copy(alpha = 0.70f)
        tokens.surfaceMode == SurfaceMode.SMOKY_SLATE -> Color.White.copy(alpha = if (tokens.daylightContrastBoost) 0.30f else 0.18f)
        else -> tokens.baseAccent.copy(alpha = if (tokens.daylightContrastBoost) 0.38f else 0.22f)
    }

    return this
        .clip(shape)
        .background(brush = brush)
        .border(width = borderWidth, color = borderColor, shape = shape)
}

/**
 * Elevated-opacity floating Map HUD surface designed for bright outdoor map tiles.
 */
@Composable
fun Modifier.caepinaxMapHudSurface(
    shape: Shape = CaepinaxSurfaceDefaults.HudShape,
    active: Boolean = false
): Modifier {
    val tokens = LocalCaepinaxTheme.current
    val brush = remember(tokens.surfaceMode, tokens.daylightContrastBoost) {
        when (tokens.surfaceMode) {
            SurfaceMode.AMOLED_BLACK -> {
                val top = if (tokens.daylightContrastBoost) Color(0xF5070B10) else CaepinaxColors.AmoledHudTop
                val bottom = if (tokens.daylightContrastBoost) Color(0xFA000000) else CaepinaxColors.AmoledHudBottom
                Brush.verticalGradient(listOf(top, bottom))
            }

            SurfaceMode.SMOKY_SLATE -> {
                val top = if (tokens.daylightContrastBoost) Color(0xF51F252D) else CaepinaxColors.SmokyHudTop
                val bottom = if (tokens.daylightContrastBoost) Color(0xFA14181E) else CaepinaxColors.SmokyHudBottom
                Brush.verticalGradient(listOf(top, bottom))
            }

            SurfaceMode.HIGH_CONTRAST_LIGHT -> {
                Brush.verticalGradient(listOf(CaepinaxColors.LightHudSurface, CaepinaxColors.LightPanelBottom))
            }
        }
    }

    val borderWidth: Dp = when {
        tokens.isLight || tokens.daylightContrastBoost || active -> 1.5.dp
        else -> 1.25.dp
    }

    val borderColor: Color = when {
        tokens.isLight && active -> tokens.accentText
        tokens.isLight -> tokens.accentText.copy(alpha = 0.55f)
        active -> tokens.accentGraphic.copy(alpha = 0.80f)
        else -> tokens.baseAccent.copy(alpha = if (tokens.daylightContrastBoost) 0.52f else 0.34f)
    }

    return this
        .clip(shape)
        .background(brush = brush)
        .border(width = borderWidth, color = borderColor, shape = shape)
}

@Composable
fun CaepinaxGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = CaepinaxSurfaceDefaults.CardShape,
    active: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.caepinaxSurface(shape = shape, active = active),
        contentAlignment = contentAlignment,
        content = content
    )
}
