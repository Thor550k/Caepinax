package com.caelivern.caepinax.feature.waypoints

import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointFilter

enum class WaypointCreationMode {
    GPS,
    MANUAL
}

data class WaypointsUiState(
    val isLoading: Boolean = true,
    val allWaypoints: List<Waypoint> = emptyList(),
    val filteredWaypoints: List<Waypoint> = emptyList(),
    val collections: List<String> = emptyList(),
    val filter: WaypointFilter = WaypointFilter(),
    val activeWaypointId: String? = null,
    val undoCandidate: Waypoint? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)
