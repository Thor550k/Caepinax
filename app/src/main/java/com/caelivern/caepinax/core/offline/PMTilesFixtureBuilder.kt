package com.caelivern.caepinax.core.offline

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/**
 * Deterministic pure-Kotlin PMTiles v3 + MVT v2.1 vector-tile archive builder.
 * Produces legitimate, self-contained synthetic fixtures for offline testing and bundled samples
 * with ZERO network requests or scraped map tiles.
 */
object PMTilesFixtureBuilder {

    fun buildValidSampleArchive(
        name: String = "Caepinax Sample Basin (Synthetic)",
        description: String = "Synthetic offline PMTiles v3 vector fixture for verifying local rendering and layer controls.",
        attribution: String = "Synthetic fixture © Caelivern (not real navigation data)",
        bounds: GeoBounds = GeoBounds(37.840, -119.575, 37.890, -119.500),
        minZoom: Int = 11,
        maxZoom: Int = 13,
        layers: List<String> = listOf(
            "landcover", "park", "landuse", "water", "waterway",
            "transportation", "building", "boundary", "place", "poi"
        )
    ): ByteArray {
        val mvtBytes = buildSampleMvtTile(layers)
        val compressedTile = gzip(mvtBytes)

        val metaJson = JSONObject().apply {
            put("name", name)
            put("description", description)
            put("attribution", attribution)
            put("format", "pbf")
            put("type", "baselayer")
            put("vector_layers", JSONArray().apply {
                layers.forEach { id ->
                    put(JSONObject().put("id", id).put("minzoom", minZoom).put("maxzoom", maxZoom))
                }
            })
        }.toString().toByteArray(Charsets.UTF_8)
        val compressedMeta = gzip(metaJson)

        // Generate directory referencing the same tile across zooms for crisp pan/zoom rendering
        val tileIds = linkedSetOf<Long>()
        val center = bounds.center()
        for (z in minZoom..maxZoom) {
            val (tx, ty) = latLonToTile(center.latitude, center.longitude, z)
            tileIds += zxyToTileId(z, tx, ty)
        }
        val sortedIds = tileIds.sorted()
        val rootDir = encodeDirectory(sortedIds, length = compressedTile.size.toLong())
        val compressedRootDir = gzip(rootDir)

        val rootDirOffset = PMTilesParser.HEADER_SIZE_BYTES.toLong()
        val metaOffset = rootDirOffset + compressedRootDir.size.toLong()
        val tileDataOffset = metaOffset + compressedMeta.size.toLong()

        val header = ByteArray(PMTilesParser.HEADER_SIZE_BYTES)
        "PMTiles".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        header[7] = PMTilesParser.SUPPORTED_VERSION.toByte()

        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(8, rootDirOffset)
        buf.putLong(16, compressedRootDir.size.toLong())
        buf.putLong(24, metaOffset)
        buf.putLong(32, compressedMeta.size.toLong())
        buf.putLong(40, 0L) // leaf dir offset
        buf.putLong(48, 0L) // leaf dir length
        buf.putLong(56, tileDataOffset)
        buf.putLong(64, compressedTile.size.toLong())
        buf.putLong(72, sortedIds.size.toLong()) // addressed tiles
        buf.putLong(80, sortedIds.size.toLong()) // tile entries
        buf.putLong(88, 1L) // tile contents
        header[96] = 0 // clustered = false
        header[97] = PMTilesParser.COMPRESSION_GZIP.toByte() // internal compression
        header[98] = PMTilesParser.COMPRESSION_GZIP.toByte() // tile compression
        header[99] = PMTilesParser.TILE_TYPE_MVT.toByte()
        header[100] = minZoom.toByte()
        header[101] = maxZoom.toByte()
        buf.putInt(102, (bounds.minLon * 1e7).toInt())
        buf.putInt(106, (bounds.minLat * 1e7).toInt())
        buf.putInt(110, (bounds.maxLon * 1e7).toInt())
        buf.putInt(114, (bounds.maxLat * 1e7).toInt())
        header[118] = ((minZoom + maxZoom) / 2).toByte()
        buf.putInt(119, (center.longitude * 1e7).toInt())
        buf.putInt(123, (center.latitude * 1e7).toInt())

        val out = ByteArrayOutputStream()
        out.write(header)
        out.write(compressedRootDir)
        out.write(compressedMeta)
        out.write(compressedTile)
        return out.toByteArray()
    }

    private fun buildSampleMvtTile(layers: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val extent = 4096

        fun addPolygonLayer(name: String, label: String, x0: Int, y0: Int, x1: Int, y1: Int) {
            if (name !in layers) return
            val geom = encodePolygonRect(x0, y0, x1, y1)
            writeBytesField(out, 3, encodeMvtLayer(name, extent, listOf(Triple(3, geom, mapOf("name" to label)))))
        }

        fun addLineLayer(name: String, label: String, pts: List<Pair<Int, Int>>) {
            if (name !in layers) return
            val geom = encodeLineString(pts)
            writeBytesField(out, 3, encodeMvtLayer(name, extent, listOf(Triple(2, geom, mapOf("name" to label)))))
        }

        fun addPointLayer(name: String, label: String, x: Int, y: Int) {
            if (name !in layers) return
            val geom = encodePoint(x, y)
            writeBytesField(out, 3, encodeMvtLayer(name, extent, listOf(Triple(1, geom, mapOf("name" to label)))))
        }

        addPolygonLayer("landcover", "Sample Woods", 400, 500, 3600, 3500)
        addPolygonLayer("park", "Sample Reserve", 900, 800, 3100, 3100)
        addPolygonLayer("landuse", "Sample Meadow", 1100, 1800, 2400, 2900)
        addPolygonLayer("water", "Sample Lake", 1800, 1300, 2700, 2000)
        addPolygonLayer("building", "Sample Cabin", 1400, 2350, 1650, 2550)
        addLineLayer("waterway", "Sample River", listOf(700 to 600, 1850 to 1400, 2600 to 1900, 3500 to 3200))
        addLineLayer("transportation", "Sample Highway", listOf(300 to 2900, 1500 to 2600, 2800 to 2400, 3800 to 1800))
        addLineLayer("boundary", "Sample County Line", listOf(200 to 1200, 2000 to 1200, 3900 to 1200))
        addPointLayer("place", "Sample Ridge", 2100, 1000)
        addPointLayer("poi", "Sample Overlook", 1525, 2450)
        return out.toByteArray()
    }

    private fun encodeMvtLayer(
        name: String,
        extent: Int,
        features: List<Triple<Int, IntArray, Map<String, String>>>
    ): ByteArray {
        val keys = LinkedHashMap<String, Int>()
        val values = LinkedHashMap<String, Int>()
        val layerOut = ByteArrayOutputStream()
        writeVarintField(layerOut, 15, 2) // MVT version 2
        writeStringField(layerOut, 1, name)
        writeVarintField(layerOut, 5, extent)

        features.forEachIndexed { idx, (geomType, geom, props) ->
            val featOut = ByteArrayOutputStream()
            writeVarintField(featOut, 1, idx + 1)
            val tags = ByteArrayOutputStream()
            for ((k, v) in props) {
                val ki = keys.getOrPut(k) { keys.size }
                val vi = values.getOrPut(v) { values.size }
                writeVarint(tags, ki.toLong())
                writeVarint(tags, vi.toLong())
            }
            if (tags.size() > 0) writeBytesField(featOut, 2, tags.toByteArray())
            writeVarintField(featOut, 3, geomType)
            val geomBytes = ByteArrayOutputStream()
            for (g in geom) writeVarint(geomBytes, g.toLong() and 0xFFFFFFFFL)
            writeBytesField(featOut, 4, geomBytes.toByteArray())
            writeBytesField(layerOut, 2, featOut.toByteArray())
        }

        for (k in keys.keys) writeStringField(layerOut, 3, k)
        for (v in values.keys) {
            val valMsg = ByteArrayOutputStream()
            writeStringField(valMsg, 1, v)
            writeBytesField(layerOut, 4, valMsg.toByteArray())
        }
        return layerOut.toByteArray()
    }

    private fun encodePoint(x: Int, y: Int): IntArray =
        intArrayOf(9, zigzag(x), zigzag(y))

    private fun encodeLineString(pts: List<Pair<Int, Int>>): IntArray {
        val out = mutableListOf<Int>()
        var cx = 0; var cy = 0
        pts.forEachIndexed { i, (x, y) ->
            if (i == 0) {
                out += 9 // MoveTo(1)
            } else if (i == 1) {
                out += ((pts.size - 1) shl 3) or 2 // LineTo(n-1)
            }
            out += zigzag(x - cx)
            out += zigzag(y - cy)
            cx = x; cy = y
        }
        return out.toIntArray()
    }

    private fun encodePolygonRect(x0: Int, y0: Int, x1: Int, y1: Int): IntArray {
        val out = mutableListOf<Int>()
        out += 9 // MoveTo(1)
        out += zigzag(x0); out += zigzag(y0)
        out += (3 shl 3) or 2 // LineTo(3)
        out += zigzag(x1 - x0); out += zigzag(0)
        out += zigzag(0); out += zigzag(y1 - y0)
        out += zigzag(x0 - x1); out += zigzag(0)
        out += 15 // ClosePath(1)
        return out.toIntArray()
    }

    private fun zigzag(v: Int): Int = (v shl 1) xor (v shr 31)

    private fun encodeDirectory(sortedTileIds: List<Long>, length: Long): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarint(out, sortedTileIds.size.toLong())
        var lastId = 0L
        for (id in sortedTileIds) {
            writeVarint(out, id - lastId)
            lastId = id
        }
        repeat(sortedTileIds.size) { writeVarint(out, 1L) } // runLength = 1
        repeat(sortedTileIds.size) { writeVarint(out, length) } // length
        sortedTileIds.forEachIndexed { idx, _ ->
            // All entries point to offset 0 (same shared vector tile bytes)
            writeVarint(out, if (idx == 0) 1L else 0L)
        }
        return out.toByteArray()
    }

    private fun latLonToTile(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val tx = floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
        val ty = floor((1.0 - asinh(tan(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        return tx to ty
    }

    private fun zxyToTileId(z: Int, x: Int, y: Int): Long {
        var acc = 0L
        for (i in 0 until z) {
            acc += (1L shl (2 * i))
        }
        var d = 0L
        var xx = x
        var yy = y
        val n = 1 shl z
        var s = n / 2
        while (s > 0) {
            val rx = if ((xx and s) > 0) 1 else 0
            val ry = if ((yy and s) > 0) 1 else 0
            d += s.toLong() * s.toLong() * ((3 * rx) xor ry)
            if (ry == 0) {
                if (rx == 1) {
                    xx = s - 1 - xx
                    yy = s - 1 - yy
                }
                val t = xx; xx = yy; yy = t
            }
            s /= 2
        }
        return acc + d
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(bytes) }
        return bos.toByteArray()
    }

    private fun writeVarint(os: ByteArrayOutputStream, value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            os.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
        os.write(v.toInt())
    }

    private fun writeVarintField(os: ByteArrayOutputStream, field: Int, value: Int) {
        writeVarint(os, (field shl 3).toLong())
        writeVarint(os, value.toLong() and 0xFFFFFFFFL)
    }

    private fun writeBytesField(os: ByteArrayOutputStream, field: Int, data: ByteArray) {
        writeVarint(os, ((field shl 3) or 2).toLong())
        writeVarint(os, data.size.toLong())
        os.write(data)
    }

    private fun writeStringField(os: ByteArrayOutputStream, field: Int, s: String) {
        writeBytesField(os, field, s.toByteArray(Charsets.UTF_8))
    }
}
