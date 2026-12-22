package com.caelivern.caepinax.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class CaepinaxMotionAndDefaultsTest {

    @Test
    fun reduceMotionSimplifiesAnimationsAndSnapsDuration() {
        val reduced = CaepinaxMotionState(
            screenAnimation = ScreenAnimationChoice.SLIDE,
            tabAnimation = TabAnimationChoice.DIRECTIONAL_DROP,
            motionSpeed = MotionSpeedChoice.RELAXED,
            reduceMotion = true
        )
        assertEquals(ScreenAnimationChoice.FADE, reduced.effectiveScreenAnimation)
        assertEquals(TabAnimationChoice.CROSSFADE, reduced.effectiveTabAnimation)
        assertEquals(MotionSpeedChoice.SNAPPY.durationMillis, reduced.durationMillis)
    }

    @Test
    fun explicitNoneAnimationRemainsNoneUnderReduceMotion() {
        val none = CaepinaxMotionState(
            screenAnimation = ScreenAnimationChoice.NONE,
            tabAnimation = TabAnimationChoice.NONE,
            reduceMotion = true
        )
        assertEquals(ScreenAnimationChoice.NONE, none.effectiveScreenAnimation)
        assertEquals(TabAnimationChoice.NONE, none.effectiveTabAnimation)
    }

    @Test
    fun appearancePresetJsonRoundTripPreservesAllFields() {
        val preset = AppearancePreset(
            id = "preset1-roundtrip",
            name = "Alpine Daylight",
            accentId = "custom1-abc",
            customHex = "4FB8FF",
            surfaceMode = SurfaceMode.HIGH_CONTRAST_LIGHT,
            daylightContrastBoost = true,
            glassTransparency = 12,
            fontId = BuiltInFont.INTER.storedName,
            screenAnimation = ScreenAnimationChoice.FADE,
            tabAnimation = TabAnimationChoice.CROSSFADE,
            motionSpeed = MotionSpeedChoice.SNAPPY,
            reduceMotion = true
        )
        val decoded = AppearancePreset.decode(preset.encode())
        assertEquals(preset, decoded)
    }

    @Test
    fun namespacedMotionLazyColumnKeysAreUniqueDespiteOverlappingEnumNames() {
        val rawScreenNames = ScreenAnimationChoice.entries.map { it.storedName }.toSet()
        val rawTabNames = TabAnimationChoice.entries.map { it.storedName }.toSet()
        // Confirms the underlying hazard that caused the pre-fix duplicate LazyColumn key crash.
        org.junit.Assert.assertTrue(
            "Expected overlapping raw storedName values between screen and tab animation enums",
            rawScreenNames.intersect(rawTabNames).containsAll(setOf("CAEPINAX_FLOW", "NONE"))
        )

        val namespacedKeys = buildList {
            ScreenAnimationChoice.entries.forEach { add("screen_${it.storedName}") }
            TabAnimationChoice.entries.forEach { add("tab_${it.storedName}") }
            MotionSpeedChoice.entries.forEach { add("speed_${it.storedName}") }
        }
        assertEquals(
            "All namespaced MotionSettingsPage LazyColumn keys must be unique",
            namespacedKeys.size,
            namespacedKeys.toSet().size
        )
    }
}
