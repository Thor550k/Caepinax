package com.caelivern.caepinax.core.offline

import com.caelivern.caepinax.core.location.GeoPoint

/** Geographic bounding box in WGS84 degrees. */
data class GeoBounds(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double
) {
    fun isValid(): Boolean =
        minLat.isFinite() && maxLat.isFinite() && minLon.isFinite() && maxLon.isFinite() &&
            minLat in -85.05112878..85.05112878 &&
            maxLat in -85.05112878..85.05112878 &&
            minLon in -180.0..180.0 &&
            maxLon in -180.0..180.0 &&
            minLat <= maxLat &&
            minLon <= maxLon

    fun contains(point: GeoPoint): Boolean =
        point.latitude in minLat..maxLat && point.longitude in minLon..maxLon

    fun overlaps(other: GeoBounds): Boolean =
        minLat <= other.maxLat && maxLat >= other.minLat &&
            minLon <= other.maxLon && maxLon >= other.minLon

    fun center(): GeoPoint = GeoPoint(
        latitude = (minLat + maxLat) / 2.0,
        longitude = (minLon + maxLon) / 2.0
    )

    fun formatCompact(): String =
        "%.3f, %.3f → %.3f, %.3f".format(minLat, minLon, maxLat, maxLon)
}

enum class OfflineMapFormat(val displayName: String, val fileExtension: String) {
    PMTILES_V3("PMTiles v3 (MVT)", "pmtiles")
}

data class OfflineRegion(
    val id: String,
    val displayName: String,
    val format: OfflineMapFormat = OfflineMapFormat.PMTILES_V3,
    val formatVersion: Int = 3,
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256Hex: String,
    val bounds: GeoBounds,
    val minZoom: Int,
    val maxZoom: Int,
    val attribution: String = "",
    val description: String = "",
    val vectorLayers: List<String> = emptyList(),
    val enabled: Boolean = true,
    val priority: Int = 0,
    val importedAtEpochMs: Long,
    val isBundledSample: Boolean = false
)

enum class ImportStage(val label: String) {
    VALIDATING_SPACE("Checking storage…"),
    COPYING("Copying package…"),
    VERIFYING("Verifying PMTiles header & SHA-256…"),
    INSTALLING("Installing atomically…")
}

data class RegionImportProgress(
    val stage: ImportStage,
    val bytesCopied: Long,
    val totalBytes: Long?
)

enum class MapPackageError(val userTitle: String) {
    MALFORMED_FILE("Malformed map package"),
    UNSUPPORTED_FORMAT("Unsupported map format"),
    UNSUPPORTED_VERSION("Unsupported format version"),
    UNSUPPORTED_TILE_TYPE("Unsupported tile type"),
    INVALID_BOUNDS("Invalid geographic bounds"),
    ARCHIVE_EXPANSION_LIMIT("Metadata exceeded safe size limit"),
    INSUFFICIENT_STORAGE("Insufficient free storage"),
    IO_ERROR("Storage I/O error")
}

sealed interface RegionImportResult {
    data class Success(val region: OfflineRegion) : RegionImportResult
    data object Cancelled : RegionImportResult
    data class Failed(val error: MapPackageError, val message: String) : RegionImportResult
}

data class StorageSummary(
    val usedByRegionsBytes: Long,
    val availableDeviceBytes: Long,
    val regionCount: Int,
    val enabledCount: Int
)

sealed interface CoverageStatus {
    data class CoveredByRegions(val regionNames: List<String>) : CoverageStatus
    data object DemoOnly : CoverageStatus
    data object MissingCoverage : CoverageStatus
}
