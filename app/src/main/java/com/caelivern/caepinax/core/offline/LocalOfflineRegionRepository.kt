package com.caelivern.caepinax.core.offline

import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

class AndroidStatFsSpaceProvider : AvailableSpaceProvider {
    override fun usableSpaceBytes(dir: File): Long = runCatching {
        if (!dir.exists()) dir.mkdirs()
        StatFs(dir.absolutePath).availableBytes
    }.getOrDefault(0L)
}

/**
 * Atomic, local-only PMTiles v3 region repository.
 *
 * Security & reliability invariants:
 * - Strictly UUID-based internal filenames (zero user-controlled path traversal).
 * - Copies into `staging/<uuid>.tmp`, validates header + bounded gzip metadata + SHA-256,
 *   then atomically renames into `regions/<uuid>.pmtiles` and writes `regions_registry.json.tmp`.
 * - Enforces a configurable free-space safety reserve (default 50 MB).
 * - Existing installed regions remain completely untouched if an import fails or is cancelled.
 */
class LocalOfflineRegionRepository(
    baseFilesDir: File,
    private val spaceProvider: AvailableSpaceProvider = AndroidStatFsSpaceProvider(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val safetyReserveBytes: Long = DEFAULT_SAFETY_RESERVE_BYTES
) : OfflineRegionRepository {

    val regionsDir: File = File(baseFilesDir, "regions")
    val stagingDir: File = File(baseFilesDir, "staging")
    private val registryFile: File = File(regionsDir, "regions_registry.json")

    private val _regions = MutableStateFlow<List<OfflineRegion>>(emptyList())
    private val _importProgress = MutableStateFlow<RegionImportProgress?>(null)

    @Volatile
    private var activeImportJob: Job? = null

    init {
        regionsDir.mkdirs()
        stagingDir.mkdirs()
        _regions.value = loadRegistry()
    }

    override fun observeRegions(): StateFlow<List<OfflineRegion>> = _regions.asStateFlow()

    override fun observeImportProgress(): StateFlow<RegionImportProgress?> = _importProgress.asStateFlow()

    override fun storageSummary(): StorageSummary {
        val current = _regions.value
        val used = current.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
        val avail = spaceProvider.usableSpaceBytes(regionsDir).coerceAtLeast(0L)
        return StorageSummary(
            usedByRegionsBytes = used,
            availableDeviceBytes = avail,
            regionCount = current.size,
            enabledCount = current.count { it.enabled }
        )
    }

    override suspend fun importFromStream(
        suggestedName: String,
        contentSizeHint: Long?,
        openStream: () -> InputStream?,
        isBundledSample: Boolean
    ): RegionImportResult = withContext(ioDispatcher) {
        val job = currentCoroutineContext()[Job]
        activeImportJob = job
        val id = UUID.randomUUID().toString()
        val tempFile = File(stagingDir, "$id.tmp")
        val targetFileName = "$id.pmtiles"
        val targetFile = File(regionsDir, targetFileName)

        try {
            regionsDir.mkdirs()
            stagingDir.mkdirs()

            _importProgress.value = RegionImportProgress(ImportStage.VALIDATING_SPACE, 0L, contentSizeHint)
            val usable = spaceProvider.usableSpaceBytes(regionsDir)
            val required = (contentSizeHint ?: 0L).coerceAtLeast(0L) + safetyReserveBytes
            if (usable < required) {
                return@withContext RegionImportResult.Failed(
                    MapPackageError.INSUFFICIENT_STORAGE,
                    "Not enough free storage (need at least ${formatMb(required)}, available ${formatMb(usable)})."
                )
            }

            val stream = openStream()
                ?: return@withContext RegionImportResult.Failed(
                    MapPackageError.IO_ERROR,
                    "Unable to open selected map package."
                )

            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        copied += read
                        // Re-check free space while copying streams of unknown length
                        if (copied % (1024 * 1024) < read.toLong() &&
                            spaceProvider.usableSpaceBytes(regionsDir) < safetyReserveBytes
                        ) {
                            return@withContext RegionImportResult.Failed(
                                MapPackageError.INSUFFICIENT_STORAGE,
                                "Device storage dropped below the 50 MB safety reserve during import."
                            )
                        }
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        _importProgress.value = RegionImportProgress(ImportStage.COPYING, copied, contentSizeHint)
                    }
                    output.fd.sync()
                }
            }

            currentCoroutineContext().ensureActive()
            _importProgress.value = RegionImportProgress(ImportStage.VERIFYING, copied, contentSizeHint ?: copied)

            val parsed = when (val res = PMTilesParser.parseFile(tempFile)) {
                is PMTilesParseResult.Valid -> res.metadata
                is PMTilesParseResult.Invalid -> {
                    return@withContext RegionImportResult.Failed(res.error, res.message)
                }
            }

            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
            val cleanName = sanitizeDisplayName(parsed.name ?: suggestedName)

            currentCoroutineContext().ensureActive()
            _importProgress.value = RegionImportProgress(ImportStage.INSTALLING, copied, contentSizeHint ?: copied)

            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val nextPriority = (_regions.value.maxOfOrNull { it.priority } ?: -1) + 1
            val region = OfflineRegion(
                id = id,
                displayName = cleanName,
                format = OfflineMapFormat.PMTILES_V3,
                formatVersion = parsed.formatVersion,
                fileName = targetFileName,
                fileSizeBytes = copied,
                sha256Hex = sha256Hex,
                bounds = parsed.bounds,
                minZoom = parsed.minZoom,
                maxZoom = parsed.maxZoom,
                attribution = parsed.attribution.orEmpty(),
                description = parsed.description.orEmpty(),
                vectorLayers = parsed.vectorLayers,
                enabled = true,
                priority = nextPriority,
                importedAtEpochMs = System.currentTimeMillis(),
                isBundledSample = isBundledSample
            )

            val updated = (_regions.value + region).sortedBy { it.priority }
            saveRegistryAtomic(updated)
            _regions.value = updated
            RegionImportResult.Success(region)
        } catch (_: CancellationException) {
            tempFile.delete()
            targetFile.delete()
            RegionImportResult.Cancelled
        } catch (t: Throwable) {
            tempFile.delete()
            if (!targetFile.exists() || _regions.value.none { it.id == id }) {
                targetFile.delete()
            }
            RegionImportResult.Failed(
                MapPackageError.IO_ERROR,
                t.message ?: "Unexpected error while importing map package."
            )
        } finally {
            if (tempFile.exists()) tempFile.delete()
            if (activeImportJob === job) activeImportJob = null
            _importProgress.value = null
        }
    }

    override fun cancelActiveImport() {
        activeImportJob?.cancel()
    }

    override suspend fun setEnabled(id: String, enabled: Boolean): Boolean = withContext(ioDispatcher) {
        val current = _regions.value
        if (current.none { it.id == id }) return@withContext false
        val updated = current.map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveRegistryAtomic(updated)
        _regions.value = updated
        true
    }

    override suspend fun rename(id: String, newName: String): Boolean = withContext(ioDispatcher) {
        val cleaned = sanitizeDisplayName(newName)
        if (cleaned.isBlank()) return@withContext false
        val current = _regions.value
        if (current.none { it.id == id }) return@withContext false
        val updated = current.map { if (it.id == id) it.copy(displayName = cleaned) else it }
        saveRegistryAtomic(updated)
        _regions.value = updated
        true
    }

    override suspend fun movePriority(id: String, moveUp: Boolean): Boolean = withContext(ioDispatcher) {
        val list = _regions.value.sortedBy { it.priority }.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return@withContext false
        val targetIdx = if (moveUp) idx + 1 else idx - 1
        if (targetIdx !in list.indices) return@withContext false
        val item = list.removeAt(idx)
        list.add(targetIdx, item)
        val reindexed = list.mapIndexed { i, region -> region.copy(priority = i) }
        saveRegistryAtomic(reindexed)
        _regions.value = reindexed
        true
    }

    override suspend fun delete(id: String): Boolean = withContext(ioDispatcher) {
        val current = _regions.value
        val target = current.firstOrNull { it.id == id } ?: return@withContext false
        val updated = current.filterNot { it.id == id }
            .sortedBy { it.priority }
            .mapIndexed { i, region -> region.copy(priority = i) }
        saveRegistryAtomic(updated)
        _regions.value = updated
        resolveRegionFile(target).delete()
        true
    }

    override fun resolveRegionFile(region: OfflineRegion): File {
        // Guard strictly against any path traversal inside stored metadata.
        val safeLeaf = File(region.fileName).name
        return File(regionsDir, safeLeaf)
    }

    override suspend fun cleanupStaleStaging() = withContext(ioDispatcher) {
        stagingDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".tmp")) file.delete()
        }
        Unit
    }

    private fun loadRegistry(): List<OfflineRegion> {
        if (!registryFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(registryFile.readText(Charsets.UTF_8))
            val out = mutableListOf<OfflineRegion>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fileName = File(obj.optString("fileName")).name
                val file = File(regionsDir, fileName)
                if (!file.exists()) continue
                val boundsObj = obj.optJSONObject("bounds") ?: continue
                val bounds = GeoBounds(
                    boundsObj.getDouble("minLat"),
                    boundsObj.getDouble("minLon"),
                    boundsObj.getDouble("maxLat"),
                    boundsObj.getDouble("maxLon")
                )
                val layers = mutableListOf<String>()
                val layersArr = obj.optJSONArray("vectorLayers")
                if (layersArr != null) {
                    for (j in 0 until layersArr.length()) {
                        layersArr.optString(j).takeIf { it.isNotBlank() }?.let { layers += it }
                    }
                }
                out += OfflineRegion(
                    id = obj.getString("id"),
                    displayName = obj.getString("displayName"),
                    format = OfflineMapFormat.PMTILES_V3,
                    formatVersion = obj.optInt("formatVersion", 3),
                    fileName = fileName,
                    fileSizeBytes = obj.optLong("fileSizeBytes", file.length()),
                    sha256Hex = obj.optString("sha256Hex"),
                    bounds = bounds,
                    minZoom = obj.optInt("minZoom", 0),
                    maxZoom = obj.optInt("maxZoom", 14),
                    attribution = obj.optString("attribution"),
                    description = obj.optString("description"),
                    vectorLayers = layers,
                    enabled = obj.optBoolean("enabled", true),
                    priority = obj.optInt("priority", i),
                    importedAtEpochMs = obj.optLong("importedAtEpochMs", 0L),
                    isBundledSample = obj.optBoolean("isBundledSample", false)
                )
            }
            out.sortedBy { it.priority }
        }.getOrDefault(emptyList())
    }

    private fun saveRegistryAtomic(list: List<OfflineRegion>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("displayName", r.displayName)
                put("format", r.format.name)
                put("formatVersion", r.formatVersion)
                put("fileName", File(r.fileName).name)
                put("fileSizeBytes", r.fileSizeBytes)
                put("sha256Hex", r.sha256Hex)
                put("bounds", JSONObject().apply {
                    put("minLat", r.bounds.minLat)
                    put("minLon", r.bounds.minLon)
                    put("maxLat", r.bounds.maxLat)
                    put("maxLon", r.bounds.maxLon)
                })
                put("minZoom", r.minZoom)
                put("maxZoom", r.maxZoom)
                put("attribution", r.attribution)
                put("description", r.description)
                put("vectorLayers", JSONArray().apply { r.vectorLayers.forEach { put(it) } })
                put("enabled", r.enabled)
                put("priority", r.priority)
                put("importedAtEpochMs", r.importedAtEpochMs)
                put("isBundledSample", r.isBundledSample)
            })
        }
        val tmp = File(regionsDir, "regions_registry.json.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(registryFile)) {
            tmp.copyTo(registryFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun sanitizeDisplayName(raw: String): String =
        raw.replace(Regex("[/\\\\:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removeSuffix(".pmtiles")
            .take(64)
            .ifBlank { "Imported Map Region" }

    private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))

    companion object {
        const val DEFAULT_SAFETY_RESERVE_BYTES = 50L * 1024L * 1024L
    }
}
