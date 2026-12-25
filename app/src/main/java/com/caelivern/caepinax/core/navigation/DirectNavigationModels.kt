package com.caelivern.caepinax.core.navigation

import com.caelivern.caepinax.core.waypoints.model.Waypoint

enum class NavigationLocationTrust(val label: String) {
    LIVE("Live GPS"),
    DEGRADED_APPROXIMATE("Approximate location only"),
    DEGRADED_LOW_ACCURACY("Weak GPS accuracy"),
    STALE_REFERENCE("Stale / cached reference"),
    PERMISSION_DENIED("Location permission denied"),
    UNAVAILABLE("Location unavailable")
}

enum class NavigationCompassTrust(val label: String) {
    RELIABLE("Reliable compass"),
    DEGRADED("Degraded compass"),
    CALIBRATION_REQUIRED("Calibration required"),
    STALE("Stale compass reading"),
    INITIALIZING("Compass initializing"),
    UNAVAILABLE("Compass unavailable")
}

sealed interface DirectNavigationState {
    data object Inactive : DirectNavigationState

    data class Active(
        val waypoint: Waypoint,
        val distanceMeters: Double?,
        val trueBearingDeg: Double?,
        val magneticBearingDeg: Double?,
        val displayBearingDeg: Double?,
        val displayBearingReferenceLabel: String,
        val dialTargetBearingDeg: Float?,
        val relativeTargetAngleDeg: Double?,
        val elevationDeltaMeters: Double?,
        val hasArrived: Boolean,
        val arrivalProximityMeters: Int,
        val locationTrust: NavigationLocationTrust,
        val compassTrust: NavigationCompassTrust
    ) : DirectNavigationState
}
