package com.caelivern.caepinax.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalPaletteContrastTest {

    @Test
    fun defaultsUseAmoledBlackAndHorizonBlueWithSkyShellIcePreset() {
        val defaults = CaepinaxPreferencesSnapshot()
        assertEquals(SurfaceMode.AMOLED_BLACK, defaults.surfaceMode)
        assertEquals(BuiltInAccent.HORIZON_BLUE.storedName, defaults.accentId)
        assertEquals("4FB8FF", BuiltInAccent.HORIZON_BLUE.color.toHexRgb())
        assertEquals("6FCBFF", BuiltInAccent.SKYSHELL_ICE.color.toHexRgb())
    }

    @Test
    fun allBuiltInAccentsMeetWcagContrastAcrossAllSurfaceModes() {
        for (surfaceMode in SurfaceMode.entries) {
            for (accent in BuiltInAccent.entries) {
                val palette = PersonalPalette(accent.color, surfaceMode)
                assertTrue(
                    "Text contrast failed for ${accent.name} on ${surfaceMode.name}: ${palette.textContrastRatio}",
                    palette.textContrastRatio >= 4.55f
                )
                assertTrue(
                    "Graphic contrast failed for ${accent.name} on ${surfaceMode.name}: ${palette.graphicContrastRatio}",
                    palette.graphicContrastRatio >= 3.05f
                )
                val inkContrast = contrastRatio(palette.surface, palette.ink)
                assertTrue(
                    "Ink contrast failed for ${accent.name} on ${surfaceMode.name}: $inkContrast",
                    inkContrast >= 4.5f
                )
            }
        }
    }

    @Test
    fun extremeCustomHexColorsMeetWcagContrastOnDarkAndLightSurfaces() {
        val boundaryHexes = listOf(
            "000000", "FFFFFF", "FF0000", "00FF00", "0000FF",
            "FFFF00", "00FFFF", "FF00FF", "111111", "7F7F7F", "EEEEEE"
        )
        for (surfaceMode in SurfaceMode.entries) {
            for (hex in boundaryHexes) {
                val palette = PersonalPalette(colorFromHex(hex), surfaceMode)
                assertTrue(
                    "Text contrast failed for #$hex on ${surfaceMode.name}: ${palette.textContrastRatio}",
                    palette.textContrastRatio >= 4.55f
                )
                assertTrue(
                    "Graphic contrast failed for #$hex on ${surfaceMode.name}: ${palette.graphicContrastRatio}",
                    palette.graphicContrastRatio >= 3.05f
                )
                val inkContrast = contrastRatio(palette.surface, palette.ink)
                assertTrue(
                    "Ink contrast failed for #$hex on ${surfaceMode.name}: $inkContrast",
                    inkContrast >= 4.5f
                )
            }
        }
    }

    @Test
    fun highContrastLightThemeDarkensBrightHorizonBlueForReadability() {
        val lightPalette = PersonalPalette(CaepinaxColors.HorizonBlue, SurfaceMode.HIGH_CONTRAST_LIGHT)
        assertTrue(lightPalette.textContrastRatio >= 4.55f)
        assertTrue(
            "Derived light-theme accent must be darker than raw Horizon Blue",
            lightPalette.text != CaepinaxColors.HorizonBlue
        )
    }

    @Test
    fun hexNormalizationAcceptsValidAndRejectsInvalidInputs() {
        assertEquals("4FB8FF", normalizeHex("#4fb8ff"))
        assertEquals("6FCBFF", normalizeHex(" 6FCBFF "))
        assertNull(normalizeHex("4FB8F"))
        assertNull(normalizeHex("GGGGGG"))
        assertNull(normalizeHex(""))
    }

    @Test
    fun contrastRatioOfBlackAndWhiteIs21To1() {
        val ratio = contrastRatio(Color.Black, Color.White)
        assertTrue("Expected ~21.0, got $ratio", ratio in 20.9f..21.1f)
    }
}
