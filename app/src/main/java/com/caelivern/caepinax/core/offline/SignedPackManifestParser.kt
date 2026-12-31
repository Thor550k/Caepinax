package com.caelivern.caepinax.core.offline

import org.json.JSONObject

sealed interface ManifestParseResult {
    data class Valid(val manifest: SignedPackManifest) : ManifestParseResult
    data class Invalid(val error: MapPackageError, val message: String) : ManifestParseResult
}

/**
 * Strict validator for signed `.caepack` `manifest.json` files.
 * Rejects oversized, malformed, non-canonical, or path-unsafe manifests before extraction.
 */
object SignedPackManifestParser {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val SUPPORTED_FORMAT = "pmtiles_v3"
    const val MAX_MANIFEST_BYTES = 65_536
    const val MAX_PACK_PAYLOAD_BYTES = 2L * 1024L * 1024L * 1024L // 2 GiB safety cap

    private val PACKAGE_ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{2,63}$")
    private val KEY_ID_REGEX = Regex("^[a-zA-Z0-9._-]{3,64}$")
    private val PAYLOAD_FILE_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}\\.pmtiles$")
    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

    fun parse(rawBytes: ByteArray): ManifestParseResult {
        if (rawBytes.isEmpty()) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Manifest file is empty.")
        }
        if (rawBytes.size > MAX_MANIFEST_BYTES) {
            return ManifestParseResult.Invalid(
                MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                "Manifest exceeds safe 64 KB size limit."
            )
        }

        val json = runCatching {
            JSONObject(String(rawBytes, Charsets.UTF_8))
        }.getOrElse {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Manifest is not valid JSON.")
        }

        if (!json.has("schemaVersion")) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Missing schemaVersion.")
        }
        val schemaVersion = json.optInt("schemaVersion", -1)
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return ManifestParseResult.Invalid(
                MapPackageError.UNSUPPORTED_MANIFEST_VERSION,
                "Manifest schema v$schemaVersion is not supported (expected v$SUPPORTED_SCHEMA_VERSION)."
            )
        }

        val packageId = json.optString("packageId", "")
        if (!PACKAGE_ID_REGEX.matches(packageId)) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Invalid packageId format.")
        }

        val packageVersion = json.optInt("packageVersion", -1)
        if (packageVersion < 1) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "packageVersion must be >= 1.")
        }

        val displayName = json.optString("displayName", "").trim()
        if (displayName.isBlank() || displayName.length > 64) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "displayName must be 1–64 characters.")
        }

        val description = json.optString("description", "").trim().take(300)
        val attribution = json.optString("attribution", "").trim().take(200)
        val createdAtEpochMs = json.optLong("createdAtEpochMs", -1L)
        if (createdAtEpochMs < 0L) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "createdAtEpochMs must be >= 0.")
        }

        val keyId = json.optString("keyId", "")
        if (!KEY_ID_REGEX.matches(keyId)) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Invalid signing keyId format.")
        }

        val format = json.optString("format", "")
        if (format != SUPPORTED_FORMAT) {
            return ManifestParseResult.Invalid(
                MapPackageError.UNSUPPORTED_FORMAT,
                "Unsupported package format '$format' (expected '$SUPPORTED_FORMAT')."
            )
        }

        val payloadFile = json.optString("payloadFile", "")
        if (payloadFile.contains("..") || payloadFile.contains('/') || payloadFile.contains('\\') ||
            !PAYLOAD_FILE_REGEX.matches(payloadFile)
        ) {
            return ManifestParseResult.Invalid(
                MapPackageError.PATH_TRAVERSAL_REJECTED,
                "Manifest payloadFile '$payloadFile' is unsafe or invalid."
            )
        }

        val payloadSizeBytes = json.optLong("payloadSizeBytes", -1L)
        if (payloadSizeBytes < PMTilesParser.HEADER_SIZE_BYTES || payloadSizeBytes > MAX_PACK_PAYLOAD_BYTES) {
            return ManifestParseResult.Invalid(
                MapPackageError.MALFORMED_MANIFEST,
                "Manifest payloadSizeBytes is out of valid range."
            )
        }

        val payloadSha256Hex = json.optString("payloadSha256Hex", "")
        if (!SHA256_HEX_REGEX.matches(payloadSha256Hex)) {
            return ManifestParseResult.Invalid(
                MapPackageError.MALFORMED_MANIFEST,
                "Manifest payloadSha256Hex must be 64 lowercase hex characters."
            )
        }

        val boundsObj = json.optJSONObject("bounds")
            ?: return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Missing bounds object.")
        val bounds = runCatching {
            GeoBounds(
                minLat = boundsObj.getDouble("minLat"),
                minLon = boundsObj.getDouble("minLon"),
                maxLat = boundsObj.getDouble("maxLat"),
                maxLon = boundsObj.getDouble("maxLon")
            )
        }.getOrElse {
            return ManifestParseResult.Invalid(MapPackageError.INVALID_BOUNDS, "Bounds coordinates are malformed.")
        }
        if (!bounds.isValid()) {
            return ManifestParseResult.Invalid(MapPackageError.INVALID_BOUNDS, "Bounds exceed valid WGS84 range.")
        }

        val minZoom = json.optInt("minZoom", -1)
        val maxZoom = json.optInt("maxZoom", -1)
        if (minZoom !in 0..22 || maxZoom !in minZoom..22) {
            return ManifestParseResult.Invalid(MapPackageError.MALFORMED_MANIFEST, "Invalid zoom range ($minZoom..$maxZoom).")
        }

        return ManifestParseResult.Valid(
            SignedPackManifest(
                schemaVersion = schemaVersion,
                packageId = packageId,
                packageVersion = packageVersion,
                displayName = displayName,
                description = description,
                attribution = attribution,
                createdAtEpochMs = createdAtEpochMs,
                keyId = keyId,
                format = format,
                payloadFile = payloadFile,
                payloadSizeBytes = payloadSizeBytes,
                payloadSha256Hex = payloadSha256Hex,
                bounds = bounds,
                minZoom = minZoom,
                maxZoom = maxZoom,
                rawManifestBytes = rawBytes.copyOf()
            )
        )
    }
}
