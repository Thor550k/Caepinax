package com.caelivern.caepinax.core.designsystem.theme

enum class ScreenAnimationChoice(
    val storedName: String,
    val displayName: String
) {
    CAEPINAX_FLOW("CAEPINAX_FLOW", "Caepinax Flow"),
    FADE("FADE", "Crossfade"),
    SLIDE("SLIDE", "Slide"),
    NONE("NONE", "None");

    companion object {
        fun fromStoredName(name: String?): ScreenAnimationChoice =
            entries.firstOrNull { it.storedName == name } ?: CAEPINAX_FLOW
    }
}

enum class TabAnimationChoice(
    val storedName: String,
    val displayName: String
) {
    CAEPINAX_FLOW("CAEPINAX_FLOW", "Caepinax Flow"),
    CROSSFADE("CROSSFADE", "Crossfade"),
    DIRECTIONAL_DROP("DIRECTIONAL_DROP", "Directional"),
    NONE("NONE", "None");

    companion object {
        fun fromStoredName(name: String?): TabAnimationChoice =
            entries.firstOrNull { it.storedName == name } ?: DIRECTIONAL_DROP
    }
}

enum class MotionSpeedChoice(
    val storedName: String,
    val displayName: String,
    val durationMillis: Int
) {
    RELAXED("RELAXED", "Relaxed", 380),
    NORMAL("NORMAL", "Normal", 260),
    SNAPPY("SNAPPY", "Snappy", 160);

    companion object {
        fun fromStoredName(name: String?): MotionSpeedChoice =
            entries.firstOrNull { it.storedName == name } ?: NORMAL
    }
}

data class CaepinaxMotionState(
    val screenAnimation: ScreenAnimationChoice = ScreenAnimationChoice.CAEPINAX_FLOW,
    val tabAnimation: TabAnimationChoice = TabAnimationChoice.DIRECTIONAL_DROP,
    val motionSpeed: MotionSpeedChoice = MotionSpeedChoice.NORMAL,
    val reduceMotion: Boolean = false
) {
    val effectiveScreenAnimation: ScreenAnimationChoice
        get() = when {
            screenAnimation == ScreenAnimationChoice.NONE -> ScreenAnimationChoice.NONE
            reduceMotion -> ScreenAnimationChoice.FADE
            else -> screenAnimation
        }

    val effectiveTabAnimation: TabAnimationChoice
        get() = when {
            tabAnimation == TabAnimationChoice.NONE -> TabAnimationChoice.NONE
            reduceMotion -> TabAnimationChoice.CROSSFADE
            else -> tabAnimation
        }

    val durationMillis: Int
        get() = if (reduceMotion) MotionSpeedChoice.SNAPPY.durationMillis else motionSpeed.durationMillis
}
