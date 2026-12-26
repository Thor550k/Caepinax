package com.caelivern.caepinax.core.offline

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

data class PMTilesMetadata(
    val formatVersion: Int,
    val tileType: Int,
    val internalCompression: Int,
    val tileCompression: Int,
    val minZoom: Int,
    val maxZoom: Int,
    val bounds: GeoBounds,
    val centerZoom: Int,
    val name: String?,
    val description: String?,
    val attribution: String?,
    val vectorLayers: List<String>
)

sealed interface PMTilesParseResult {
    data class Valid(val metadata: PMTilesMetadata) : PMTilesParseResult
    data class Invalid(val error: MapPackageError, val message: String) : PMTilesParseResult
}

/**
 * Pure-Kotlin PMTiles v3 binary header & metadata parser with defensive bounds checks
 * and a strict 2 MB ceiling on decompressed metadata to block gzip expansion bombs.
 */
object PMTilesParser {
    const val HEADER_SIZE_BYTES = 127
    const val SUPPORTED_VERSION = 3
    const val TILE_TYPE_MVT = 1
    const val COMPRESSION_NONE = 1
    const val COMPRESSION_GZIP = 2
    const val MAX_METADATA_UNCOMPRESSED_BYTES = 2 * 1024 * 1024 // 2 MB cap
    const val MAX_METADATA_COMPRESSED_BYTES = 2 * 1024 * 1024

    private val MAGIC = "PMTiles".toByteArray(Charsets.US_ASCII)

    fun parseFile(file: File): PMTilesParseResult {
        if (!file.exists() || !file.isFile) {
            return PMTilesParseResult.Invalid(MapPackageError.IO_ERROR, "File does not exist.")
        }
        val fileLen = file.length()
        if (fileLen < HEADER_SIZE_BYTES) {
            return PMTilesParseResult.Invalid(
                MapPackageError.UNSUPPORTED_FORMAT,
                "File is too small (${fileLen} B) to be a valid PMTiles v3 archive."
            )
        }
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(HEADER_SIZE_BYTES)
                raf.readFully(header)

                // Check 7-byte magic "PMTiles"
                for (i in MAGIC.indices) {
                    if (header[i] != MAGIC[i]) {
                        return PMTilesParseResult.Invalid(
                            MapPackageError.UNSUPPORTED_FORMAT,
                            "Missing PMTiles magic header."
                        )
                    }
                }

                val version = header[7].toInt() and 0xFF
                if (version != SUPPORTED_VERSION) {
                    return PMTilesParseResult.Invalid(
                        MapPackageError.UNSUPPORTED_VERSION,
                        "Unsupported PMTiles version $version (expected v3)."
                    )
                }

                val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val rootDirOffset = buf.getLong(8)
                val rootDirLength = buf.getLong(16)
                val metadataOffset = buf.getLong(24)
                val metadataLength = buf.getLong(32)
                val leafDirOffset = buf.getLong(40)
                val leafDirLength = buf.getLong(48)
                val tileDataOffset = buf.getLong(56)
                val tileDataLength = buf.getLong(64)

                // Overflow-safe section bounds checks
                val sections = listOf(
                    "root directory" to (rootDirOffset to rootDirLength),
                    "metadata" to (metadataOffset to metadataLength),
                    "leaf directory" to (leafDirOffset to leafDirLength),
                    "tile data" to (tileDataOffset to tileDataLength)
                )
                for ((label, pair) in sections) {
                    val (offset, length) = pair
                    if (offset < 0L || length < 0L || offset > fileLen || length > fileLen - offset) {
                        return PMTilesParseResult.Invalid(
                            MapPackageError.MALFORMED_FILE,
                            "PMTiles $label section exceeds file length."
                        )
                    }
                }

                val internalCompression = header[97].toInt() and 0xFF
                val tileCompression = header[98].toInt() and 0xFF
                val tileType = header[99].toInt() and 0xFF
                if (tileType != TILE_TYPE_MVT) {
                    return PMTilesParseResult.Invalid(
                        MapPackageError.UNSUPPORTED_TILE_TYPE,
                        "Only MVT vector PMTiles archives (tileType=1) are supported; found tileType=$tileType."
                    )
                }

                val minZoom = (header[100].toInt() and 0xFF)
                val maxZoom = (header[101].toInt() and 0xFF)
                if (minZoom > maxZoom || maxZoom > 22) {
                    return PMTilesParseResult.Invalid(
                        MapPackageError.MALFORMED_FILE,
                        "Invalid zoom range $minZoom..$maxZoom."
                    )
                }

                val minLon = buf.getInt(102) / 1e7
                val minLat = buf.getInt(106) / 1e7
                val maxLon = buf.getInt(110) / 1e7
                val maxLat = buf.getInt(114) / 1e7
                val centerZoom = header[118].toInt() and 0xFF

                val bounds = GeoBounds(minLat = minLat, minLon = minLon, maxLat = maxLat, maxLon = maxLon)
                if (!bounds.isValid()) {
                    return PMTilesParseResult.Invalid(
                        MapPackageError.INVALID_BOUNDS,
                        "Archive bounds are outside valid Web Mercator limits."
                    )
                }

                var name: String? = null
                var description: String? = null
                var attribution: String? = null
                val vectorLayers = mutableListOf<String>()

                if (metadataLength > 0L) {
                    if (metadataLength > MAX_METADATA_COMPRESSED_BYTES) {
                        return PMTilesParseResult.Invalid(
                            MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                            "Compressed metadata exceeds 2 MB safety limit."
                        )
                    }
                    val rawMeta = ByteArray(metadataLength.toInt())
                    raf.seek(metadataOffset)
                    raf.readFully(rawMeta)

                    val jsonText = when (internalCompression) {
                        COMPRESSION_GZIP -> {
                            readGzipBounded(rawMeta, MAX_METADATA_UNCOMPRESSED_BYTES)
                                ?: return PMTilesParseResult.Invalid(
                                    MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                                    "Decompressed PMTiles metadata exceeded 2 MB safety limit."
                                )
                        }
                        COMPRESSION_NONE, 0 -> rawMeta.toString(Charsets.UTF_8)
                        else -> {
                            return PMTilesParseResult.Invalid(
                                MapPackageError.UNSUPPORTED_FORMAT,
                                "Unsupported metadata compression type $internalCompression."
                            )
                        }
                    }

                    val json = runCatching { JSONObject(jsonText) }.getOrNull()
                        ?: return PMTilesParseResult.Invalid(
                            MapPackageError.MALFORMED_FILE,
                            "PMTiles metadata is not valid JSON."
                        )

                    name = json.optString("name").takeIf { it.isNotBlank() }
                    description = json.optString("description").takeIf { it.isNotBlank() }
                    attribution = json.optString("attribution").takeIf { it.isNotBlank() }
                    val layersArr = json.optJSONArray("vector_layers")
                    if (layersArr != null) {
                        for (i in 0 until layersArr.length()) {
                            val id = layersArr.optJSONObject(i)?.optString("id")
                            if (!id.isNullOrBlank()) vectorLayers += id
                        }
                    }
                }

                PMTilesParseResult.Valid(
                    PMTilesMetadata(
                        formatVersion = version,
                        tileType = tileType,
                        internalCompression = internalCompression,
                        tileCompression = tileCompression,
                        minZoom = minZoom,
                        maxZoom = maxZoom,
                        bounds = bounds,
                        centerZoom = centerZoom,
                        name = name,
                        description = description,
                        attribution = attribution,
                        vectorLayers = vectorLayers.distinct()
                    )
                )
            }
        } catch (t: Throwable) {
            PMTilesParseResult.Invalid(
                MapPackageError.MALFORMED_FILE,
                t.message ?: "Failed to parse PMTiles archive."
            )
        }
    }

    private fun readGzipBounded(compressed: ByteArray, maxBytes: Int): String? {
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = gis.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }
}
