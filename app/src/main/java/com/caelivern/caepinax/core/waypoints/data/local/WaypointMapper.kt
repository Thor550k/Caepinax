package com.caelivern.caepinax.core.waypoints.data.local

import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointValidationResult
import com.caelivern.caepinax.core.waypoints.model.WaypointValidator

/** Maps a domain [Waypoint] to its Room persistence entity. */
fun Waypoint.toEntity(): WaypointEntity = WaypointEntity(
    id = id,
    name = name,
    description = description,
    notes = notes,
    latitude = point.latitude,
    longitude = point.longitude,
    altitudeMeters = altitudeMeters,
    horizontalAccuracyMeters = horizontalAccuracyMeters,
    provenance = provenance.storedName,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    colorId = color.storedName,
    iconId = icon.storedName,
    collection = collection,
    isFavorite = isFavorite
)

/**
 * Safely maps a Room [WaypointEntity] to a domain [Waypoint].
 * Returns null if the persisted row contains corrupted/non-finite/out-of-range fields
 * so the UI degrades cleanly instead of crashing.
 */
fun WaypointEntity.toDomainOrNull(): Waypoint? {
    val safeAltitude = altitudeMeters?.takeIf { it.isFinite() }
    val safeAccuracy = horizontalAccuracyMeters?.takeIf { it.isFinite() && it > 0f }
    val result = WaypointValidator.validateDraft(
        id = id,
        rawName = name,
        rawDescription = description,
        rawNotes = notes,
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = safeAltitude,
        horizontalAccuracyMeters = safeAccuracy,
        provenance = WaypointProvenance.fromStoredName(provenance),
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
        color = WaypointColor.fromStoredName(colorId),
        icon = WaypointIcon.fromStoredName(iconId),
        rawCollection = collection,
        isFavorite = isFavorite
    )
    return (result as? WaypointValidationResult.Valid)?.waypoint
}
