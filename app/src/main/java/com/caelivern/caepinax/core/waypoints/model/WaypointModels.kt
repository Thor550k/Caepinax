package com.caelivern.caepinax.core.waypoints.model

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.normalizeZero
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

const val WAYPOINT_NAME_MAX_LENGTH = 80
const val WAYPOINT_DESCRIPTION_MAX_LENGTH = 240
const val WAYPOINT_NOTES_MAX_LENGTH = 2000
const val WAYPOINT_COLLECTION_MAX_LENGTH = 40

/** Distinguishes how a waypoint's coordinates were originally obtained. */
enum class WaypointProvenance(
    val storedName: String,
    val displayLabel: String
) {
    GPS_CAPTURED("GPS_CAPTURED", "GPS Captured"),
    MANUAL_ENTRY("MANUAL_ENTRY", "Manual Entry");

    companion object {
        fun fromStoredName(name: String?): WaypointProvenance =
            entries.firstOrNull { it.storedName == name } ?: MANUAL_ENTRY
    }
}

/**
 * 12 user-defined waypoint marker icons.
 * These are personal location labels, NOT independently verified field or environmental conditions.
 */
enum class WaypointIcon(
    val storedName: String,
    val displayLabel: String
) {
    GENERAL("GENERAL", "General"),
    HOME("HOME", "Home"),
    CAMPSITE("CAMPSITE", "Campsite"),
    VEHICLE("VEHICLE", "Vehicle"),
    PARKING("PARKING", "Parking"),
    TRAILHEAD("TRAILHEAD", "Trailhead"),
    WATER_SOURCE("WATER_SOURCE", "Water Source"),
    SHELTER("SHELTER", "Shelter"),
    LANDMARK("LANDMARK", "Landmark"),
    HAZARD("HAZARD", "Hazard"),
    MEETING_POINT("MEETING_POINT", "Meeting Point"),
    FAVORITE("FAVORITE", "Favorite");

    companion object {
        fun fromStoredName(name: String?): WaypointIcon =
            entries.firstOrNull { it.storedName == name } ?: GENERAL
    }
}

enum class WaypointColor(
    val storedName: String,
    val displayName: String,
    val hex: String
) {
    HORIZON_BLUE("HORIZON_BLUE", "Horizon Blue", "4FB8FF"),
    SKYSHELL_ICE("SKYSHELL_ICE", "SkyShell Ice", "6FCBFF"),
    ALPINE_PINE("ALPINE_PINE", "Alpine Pine", "4AD68E"),
    TRAIL_AMBER("TRAIL_AMBER", "Trail Amber", "F2B84B"),
    SIGNAL_CORAL("SIGNAL_CORAL", "Signal Coral", "FF6B6B"),
    VIOLET_RIDGE("VIOLET_RIDGE", "Violet Ridge", "A68CFF"),
    SUMMIT_WHITE("SUMMIT_WHITE", "Summit White", "E6EEF7"),
    SLATE_STONE("SLATE_STONE", "Slate Stone", "8E9EB2");

    companion object {
        fun fromStoredName(name: String?): WaypointColor =
            entries.firstOrNull { it.storedName == name } ?: HORIZON_BLUE
    }
}

enum class WaypointSortOrder(
    val storedName: String,
    val displayLabel: String
) {
    UPDATED_DESC("UPDATED_DESC", "Recently Updated"),
    CREATED_DESC("CREATED_DESC", "Newest Created"),
    NAME_ASC("NAME_ASC", "Name (A–Z)"),
    FAVORITES_FIRST("FAVORITES_FIRST", "Favorites First"),
    DISTANCE_ASC("DISTANCE_ASC", "Nearest First");

    companion object {
        fun fromStoredName(name: String?): WaypointSortOrder =
            entries.firstOrNull { it.storedName == name } ?: UPDATED_DESC
    }
}

data class WaypointFilter(
    val searchQuery: String = "",
    val collection: String? = null,
    val icon: WaypointIcon? = null,
    val favoritesOnly: Boolean = false,
    val sortOrder: WaypointSortOrder = WaypointSortOrder.UPDATED_DESC
)

/**
 * Pure domain model for a personal locally stored waypoint.
 * Independent of Room, Compose UI, and any future map renderer.
 */
data class Waypoint(
    val id: String,
    val name: String,
    val description: String = "",
    val notes: String = "",
    val point: GeoPoint,
    val altitudeMeters: Double? = null,
    val horizontalAccuracyMeters: Float? = null,
    val provenance: WaypointProvenance,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val color: WaypointColor = WaypointColor.HORIZON_BLUE,
    val icon: WaypointIcon = WaypointIcon.GENERAL,
    val collection: String? = null,
    val isFavorite: Boolean = false
) {
    init {
        require(id.isNotBlank()) { "Waypoint id cannot be blank" }
        require(name.isNotBlank() && name.length <= WAYPOINT_NAME_MAX_LENGTH) {
            "Waypoint name must be 1..$WAYPOINT_NAME_MAX_LENGTH characters"
        }
        require(description.length <= WAYPOINT_DESCRIPTION_MAX_LENGTH) {
            "Waypoint description exceeds $WAYPOINT_DESCRIPTION_MAX_LENGTH characters"
        }
        require(notes.length <= WAYPOINT_NOTES_MAX_LENGTH) {
            "Waypoint notes exceed $WAYPOINT_NOTES_MAX_LENGTH characters"
        }
        require(collection == null || (collection.isNotBlank() && collection.length <= WAYPOINT_COLLECTION_MAX_LENGTH)) {
            "Waypoint collection must be null or 1..$WAYPOINT_COLLECTION_MAX_LENGTH characters"
        }
        require(altitudeMeters == null || altitudeMeters.isFinite()) {
            "Waypoint altitude must be finite"
        }
        require(horizontalAccuracyMeters == null || (horizontalAccuracyMeters.isFinite() && horizontalAccuracyMeters > 0f)) {
            "Waypoint horizontal accuracy must be finite and positive"
        }
        require(createdAtEpochMs >= 0L) { "createdAtEpochMs must be non-negative" }
        require(updatedAtEpochMs >= 0L) { "updatedAtEpochMs must be non-negative" }
    }
}

sealed interface WaypointValidationResult {
    data class Valid(val waypoint: Waypoint) : WaypointValidationResult
    data class Invalid(val errors: List<String>) : WaypointValidationResult
}

object WaypointValidator {
    fun sanitizeCollection(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.take(WAYPOINT_COLLECTION_MAX_LENGTH)

    fun validateDraft(
        id: String,
        rawName: String,
        rawDescription: String = "",
        rawNotes: String = "",
        latitude: Double?,
        longitude: Double?,
        altitudeMeters: Double? = null,
        horizontalAccuracyMeters: Float? = null,
        provenance: WaypointProvenance,
        createdAtEpochMs: Long,
        updatedAtEpochMs: Long = createdAtEpochMs,
        color: WaypointColor = WaypointColor.HORIZON_BLUE,
        icon: WaypointIcon = WaypointIcon.GENERAL,
        rawCollection: String? = null,
        isFavorite: Boolean = false
    ): WaypointValidationResult {
        val errors = mutableListOf<String>()
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) errors += "Missing waypoint identifier."

        val cleanName = rawName.trim().take(WAYPOINT_NAME_MAX_LENGTH)
        if (cleanName.isEmpty()) errors += "Waypoint name is required."

        val point = if (latitude != null && longitude != null) {
            GeoPoint.createOrNull(normalizeZero(latitude), normalizeZero(longitude))
        } else {
            null
        }
        if (point == null) {
            errors += "Coordinates must be valid finite latitude (-90..90) and longitude (-180..180)."
        }

        if (altitudeMeters != null && !altitudeMeters.isFinite()) {
            errors += "Altitude must be a finite number."
        }
        if (horizontalAccuracyMeters != null && (!horizontalAccuracyMeters.isFinite() || horizontalAccuracyMeters <= 0f)) {
            errors += "Horizontal accuracy must be a positive finite number."
        }
        if (createdAtEpochMs < 0L || updatedAtEpochMs < 0L) {
            errors += "Timestamps must be non-negative."
        }

        if (errors.isNotEmpty() || point == null) {
            return WaypointValidationResult.Invalid(errors)
        }

        return WaypointValidationResult.Valid(
            Waypoint(
                id = trimmedId,
                name = cleanName,
                description = rawDescription.trim().take(WAYPOINT_DESCRIPTION_MAX_LENGTH),
                notes = rawNotes.trim().take(WAYPOINT_NOTES_MAX_LENGTH),
                point = point,
                altitudeMeters = altitudeMeters,
                horizontalAccuracyMeters = horizontalAccuracyMeters,
                provenance = provenance,
                createdAtEpochMs = createdAtEpochMs,
                updatedAtEpochMs = maxOf(createdAtEpochMs, updatedAtEpochMs),
                color = color,
                icon = icon,
                collection = sanitizeCollection(rawCollection),
                isFavorite = isFavorite
            )
        )
    }

    /** Formats a safe duplicate name (appends " (Copy)" without exceeding [WAYPOINT_NAME_MAX_LENGTH]). */
    fun buildDuplicateName(originalName: String): String {
        val suffix = " (Copy)"
        val baseMax = WAYPOINT_NAME_MAX_LENGTH - suffix.length
        return originalName.trim().take(baseMax) + suffix
    }
}

/** Pure-Kotlin filtering and sorting engine for saved waypoints. */
object WaypointFilterEngine {
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    fun apply(
        waypoints: List<Waypoint>,
        filter: WaypointFilter,
        referencePoint: GeoPoint? = null
    ): List<Waypoint> {
        val query = filter.searchQuery.trim().lowercase()
        val normalizedCollection = filter.collection?.trim()?.takeIf { it.isNotEmpty() }

        val filtered = waypoints.filter { wp ->
            val matchesFavorites = !filter.favoritesOnly || wp.isFavorite
            val matchesCollection = normalizedCollection == null ||
                wp.collection?.equals(normalizedCollection, ignoreCase = true) == true
            val matchesIcon = filter.icon == null || wp.icon == filter.icon
            val matchesQuery = query.isEmpty() ||
                wp.name.lowercase().contains(query) ||
                wp.description.lowercase().contains(query) ||
                wp.notes.lowercase().contains(query) ||
                (wp.collection?.lowercase()?.contains(query) == true)
            matchesFavorites && matchesCollection && matchesIcon && matchesQuery
        }

        return when (filter.sortOrder) {
            WaypointSortOrder.UPDATED_DESC ->
                filtered.sortedWith(
                    compareByDescending<Waypoint> { it.updatedAtEpochMs }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                        .thenBy { it.id }
                )

            WaypointSortOrder.CREATED_DESC ->
                filtered.sortedWith(
                    compareByDescending<Waypoint> { it.createdAtEpochMs }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                        .thenBy { it.id }
                )

            WaypointSortOrder.NAME_ASC ->
                filtered.sortedWith(
                    compareBy<Waypoint, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
                        .thenByDescending { it.updatedAtEpochMs }
                        .thenBy { it.id }
                )

            WaypointSortOrder.FAVORITES_FIRST ->
                filtered.sortedWith(
                    compareByDescending<Waypoint> { it.isFavorite }
                        .thenByDescending { it.updatedAtEpochMs }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                        .thenBy { it.id }
                )

            WaypointSortOrder.DISTANCE_ASC ->
                if (referencePoint == null) {
                    filtered.sortedWith(
                        compareByDescending<Waypoint> { it.updatedAtEpochMs }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                            .thenBy { it.id }
                    )
                } else {
                    filtered.sortedWith(
                        compareBy<Waypoint> { haversineMeters(referencePoint, it.point) }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                            .thenBy { it.id }
                    )
                }
        }
    }

    internal fun haversineMeters(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLat = Math.toRadians(to.latitude - from.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val a = (sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon).coerceIn(0.0, 1.0)
        val c = 2.0 * asin(sqrt(a))
        return EARTH_RADIUS_METERS * c
    }
}
