package com.caelivern.caepinax.feature.waypoints

import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon

/**
 * Maps domain [WaypointIcon] labels to Vesper Nexus [CartoSymbol] vector glyphs.
 * Lives in feature/waypoints so core/designsystem remains completely decoupled from domain models.
 */
fun WaypointIcon.toCartoSymbol(): CartoSymbol = when (this) {
    WaypointIcon.GENERAL -> CartoSymbol.MarkerGeneral
    WaypointIcon.HOME -> CartoSymbol.MarkerHome
    WaypointIcon.CAMPSITE -> CartoSymbol.MarkerCampsite
    WaypointIcon.VEHICLE -> CartoSymbol.MarkerVehicle
    WaypointIcon.PARKING -> CartoSymbol.MarkerParking
    WaypointIcon.TRAILHEAD -> CartoSymbol.MarkerTrailhead
    WaypointIcon.WATER_SOURCE -> CartoSymbol.MarkerWaterSource
    WaypointIcon.SHELTER -> CartoSymbol.MarkerShelter
    WaypointIcon.LANDMARK -> CartoSymbol.MarkerLandmark
    WaypointIcon.HAZARD -> CartoSymbol.MarkerHazard
    WaypointIcon.MEETING_POINT -> CartoSymbol.MarkerMeetingPoint
    WaypointIcon.FAVORITE -> CartoSymbol.MarkerFavorite
}
