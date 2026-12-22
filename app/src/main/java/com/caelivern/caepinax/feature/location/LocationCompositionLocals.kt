package com.caelivern.caepinax.feature.location

import androidx.compose.runtime.compositionLocalOf
import com.caelivern.caepinax.core.location.LocationEnvironment
import com.caelivern.caepinax.core.location.LocationState

/** Centralized, observable location state for all Caepinax features (in-memory only). */
val LocalCaepinaxLocation = compositionLocalOf<LocationState> {
    LocationState.PermissionDenied(canAskAgain = true, lastKnownFallback = null)
}

val LocalCaepinaxLocationEnvironment = compositionLocalOf { LocationEnvironment() }

data class LocationActions(
    val requestPermission: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val openLocationSettings: () -> Unit = {}
)

val LocalCaepinaxLocationActions = compositionLocalOf { LocationActions() }
