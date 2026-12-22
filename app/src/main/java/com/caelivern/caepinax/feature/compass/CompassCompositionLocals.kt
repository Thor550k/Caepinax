package com.caelivern.caepinax.feature.compass

import androidx.compose.runtime.compositionLocalOf
import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.orientation.CompassSensorSource
import com.caelivern.caepinax.core.orientation.CompassState

/** Centralized, observable standalone compass state (in-memory only). */
val LocalCaepinaxCompass = compositionLocalOf<CompassState> {
    CompassState.Initializing(CompassSensorSource.NONE)
}

val LocalCaepinaxHeadingPreference = compositionLocalOf {
    HeadingReferencePreference.MAGNETIC
}
