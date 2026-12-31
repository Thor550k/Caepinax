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
import java.io.FileInputStream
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
 * Atomic, local-only offline map package repository supporting both:
 * 1. **Signed `.caepack` (ZIP)** packages verified with Tink Ed25519 + SHA-256 + anti-rollback.
 * 2. **Legacy unsigned `.pmtiles` v3** archives explicitly tagged [PackageVerificationState.UNSIGNED_LEGACY].
 *
 * Security & reliability invariants:
 * - Strictly UUID-based internal filenames (zero user-controlled path traversal).
 * - Writes into `staging/` temp files first, validates before touching `regions/`.
 * - Atomic replacement keeps old region + sidecars intact until `regions_registry.json.tmp`
 *   is `fsync`'d and renamed over `regions_registry.json`.
 * - Enforces free-space safety reserve (default 50 MB).
 */
class LocalOfflineRegionRepository(
    baseFilesDir: File,
    private val spaceProvider: AvailableSpaceProvider = AndroidStatFsSpaceProvider(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val safetyReserveBytes: Long = DEFAULT_SAFETY_RESERVE_BYTES,
    private val keyStore: TrustedKeyStore = DefaultTrustedKeyRing,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onBeforeAtomicRegistryCommit: (() -> Unit)? = null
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

    override fun trustedKeys(): List<TrustedSigningKey> = keyStore.allKeys()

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
        val newId = UUID.randomUUID().toString()
        val stagedRawFile = File(stagingDir, "$newId.raw.tmp")
        val stagedPayloadFile = File(stagingDir, "$newId.pmtiles.tmp")
        val targetFileName = "$newId.pmtiles"
        val targetFile = File(regionsDir, targetFileName)
        val targetManifestFile = manifestSidecar(targetFileName)
        val targetSigFile = signatureSidecar(targetFileName)
        var committed = false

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

            val rawDigest = MessageDigest.getInstance("SHA-256")
            var rawCopied = 0L
            stream.use { input ->
                FileOutputStream(stagedRawFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        rawCopied += read
                        if (rawCopied % (1024 * 1024) < read.toLong() &&
                            spaceProvider.usableSpaceBytes(regionsDir) < safetyReserveBytes
                        ) {
                            return@withContext RegionImportResult.Failed(
                                MapPackageError.INSUFFICIENT_STORAGE,
                                "Device storage dropped below the ${formatMb(safetyReserveBytes)} safety reserve during import."
                            )
                        }
                        rawDigest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        _importProgress.value = RegionImportProgress(ImportStage.COPYING, rawCopied, contentSizeHint)
                    }
                    output.fd.sync()
                }
            }

            currentCoroutineContext().ensureActive()
            val header = ByteArray(7)
            val headerLen = runCatching {
                FileInputStream(stagedRawFile).use { it.read(header) }
            }.getOrDefault(0)
            val isZip = headerLen >= 4 &&
                header[0] == 'P'.code.toByte() &&
                header[1] == 'K'.code.toByte() &&
                header[2] == 3.toByte() &&
                header[3] == 4.toByte()
            val isPmTiles = headerLen >= 7 &&
                String(header, 0, 7, Charsets.US_ASCII) == "PMTiles"

            val nowMs = clockMs()
            val region: OfflineRegion
            val replacedOldRegion: OfflineRegion?

            when {
                isZip -> {
                    val verifyResult = SignedPackVerifier.verifyAndExtract(
                        packFile = stagedRawFile,
                        stagedPayloadFile = stagedPayloadFile,
                        keyStore = keyStore,
                        nowEpochMs = nowMs,
                        onStageChanged = { stage ->
                            _importProgress.value = RegionImportProgress(stage, rawCopied, contentSizeHint ?: rawCopied)
                        },
                        shouldContinue = {
                            if (job?.isCancelled == true) throw CancellationException("Import cancelled")
                        }
                    )
                    val verified = when (verifyResult) {
                        is SignedPackVerifyResult.Verified -> verifyResult.pack
                        is SignedPackVerifyResult.Rejected -> {
                            return@withContext RegionImportResult.Failed(verifyResult.error, verifyResult.message)
                        }
                    }

                    // Enforce anti-rollback when replacing an existing signed region with the same packageId.
                    val existing = _regions.value.firstOrNull { it.packageId == verified.manifest.packageId }
                    if (existing != null &&
                        existing.verificationState == PackageVerificationState.VERIFIED_SIGNED &&
                        existing.packageVersion != null &&
                        verified.manifest.packageVersion < existing.packageVersion
                    ) {
                        return@withContext RegionImportResult.Failed(
                            MapPackageError.ROLLBACK_REJECTED,
                            "Cannot replace v${existing.packageVersion} with older v${verified.manifest.packageVersion}."
                        )
                    }

                    val neededAfterExtract = verified.payloadSizeBytes + safetyReserveBytes
                    val availNow = spaceProvider.usableSpaceBytes(regionsDir)
                    if (availNow < neededAfterExtract) {
                        return@withContext RegionImportResult.Failed(
                            MapPackageError.INSUFFICIENT_STORAGE,
                            "Insufficient storage for atomic replacement (need ${formatMb(neededAfterExtract)}, available ${formatMb(availNow)})."
                        )
                    }

                    _importProgress.value = RegionImportProgress(
                        if (existing != null) ImportStage.REPLACING else ImportStage.INSTALLING,
                        verified.payloadSizeBytes,
                        verified.payloadSizeBytes
                    )

                    moveReplacing(stagedPayloadFile, targetFile)
                    writeAtomicBytes(targetManifestFile, verified.manifest.rawManifestBytes)
                    writeAtomicBytes(targetSigFile, verified.signatureBase64.toByteArray(Charsets.UTF_8))

                    val cleanName = sanitizeDisplayName(verified.manifest.displayName)
                    val priority = existing?.priority ?: ((_regions.value.maxOfOrNull { it.priority } ?: -1) + 1)
                    val enabled = existing?.enabled ?: true
                    replacedOldRegion = existing

                    region = OfflineRegion(
                        id = newId,
                        displayName = cleanName,
                        format = OfflineMapFormat.PMTILES_V3,
                        formatVersion = verified.pmtilesMetadata.formatVersion,
                        fileName = targetFileName,
                        fileSizeBytes = verified.payloadSizeBytes,
                        sha256Hex = verified.payloadSha256Hex,
                        bounds = verified.manifest.bounds,
                        minZoom = verified.manifest.minZoom,
                        maxZoom = verified.manifest.maxZoom,
                        attribution = verified.manifest.attribution.ifBlank { verified.pmtilesMetadata.attribution.orEmpty() },
                        description = verified.manifest.description.ifBlank { verified.pmtilesMetadata.description.orEmpty() },
                        vectorLayers = verified.pmtilesMetadata.vectorLayers,
                        enabled = enabled,
                        priority = priority,
                        importedAtEpochMs = nowMs,
                        isBundledSample = isBundledSample,
                        verificationState = PackageVerificationState.VERIFIED_SIGNED,
                        packageId = verified.manifest.packageId,
                        packageVersion = verified.manifest.packageVersion,
                        signingKeyId = verified.manifest.keyId,
                        manifestSha256Hex = verified.manifestSha256Hex,
                        signatureBase64 = verified.signatureBase64,
                        lastVerifiedAtEpochMs = nowMs,
                        verificationDetail = "Ed25519 signature & SHA-256 verified (${verified.manifest.keyId})."
                    )
                }

                isPmTiles -> {
                    _importProgress.value = RegionImportProgress(ImportStage.VERIFYING, rawCopied, contentSizeHint ?: rawCopied)
                    val parsed = when (val res = PMTilesParser.parseFile(stagedRawFile)) {
                        is PMTilesParseResult.Valid -> res.metadata
                        is PMTilesParseResult.Invalid -> {
                            return@withContext RegionImportResult.Failed(res.error, res.message)
                        }
                    }
                    val sha256Hex = rawDigest.digest().joinToString("") { "%02x".format(it) }
                    val cleanName = sanitizeDisplayName(parsed.name ?: suggestedName)

                    currentCoroutineContext().ensureActive()
                    _importProgress.value = RegionImportProgress(ImportStage.INSTALLING, rawCopied, contentSizeHint ?: rawCopied)
                    moveReplacing(stagedRawFile, targetFile)

                    val nextPriority = (_regions.value.maxOfOrNull { it.priority } ?: -1) + 1
                    replacedOldRegion = null
                    region = OfflineRegion(
                        id = newId,
                        displayName = cleanName,
                        format = OfflineMapFormat.PMTILES_V3,
                        formatVersion = parsed.formatVersion,
                        fileName = targetFileName,
                        fileSizeBytes = rawCopied,
                        sha256Hex = sha256Hex,
                        bounds = parsed.bounds,
                        minZoom = parsed.minZoom,
                        maxZoom = parsed.maxZoom,
                        attribution = parsed.attribution.orEmpty(),
                        description = parsed.description.orEmpty(),
                        vectorLayers = parsed.vectorLayers,
                        enabled = true,
                        priority = nextPriority,
                        importedAtEpochMs = nowMs,
                        isBundledSample = isBundledSample,
                        verificationState = PackageVerificationState.UNSIGNED_LEGACY,
                        lastVerifiedAtEpochMs = nowMs,
                        verificationDetail = "Unsigned PMTiles archive (no cryptographic manifest signature)."
                    )
                }

                else -> {
                    return@withContext RegionImportResult.Failed(
                        MapPackageError.UNSUPPORTED_FORMAT,
                        "Expected a signed .caepack archive or a PMTiles v3 (.pmtiles) file."
                    )
                }
            }

            currentCoroutineContext().ensureActive()
            onBeforeAtomicRegistryCommit?.invoke()

            val updated = if (replacedOldRegion != null) {
                _regions.value.filterNot { it.id == replacedOldRegion.id } + region
            } else {
                _regions.value + region
            }.sortedBy { it.priority }

            saveRegistryAtomic(updated)
            committed = true
            _regions.value = updated

            // Only delete old region payload & sidecars AFTER atomic registry commit succeeds.
            if (replacedOldRegion != null) {
                deleteRegionFiles(replacedOldRegion)
            }
            RegionImportResult.Success(region)
        } catch (_: CancellationException) {
            if (!committed) {
                targetFile.delete()
                targetManifestFile.delete()
                targetSigFile.delete()
            }
            RegionImportResult.Cancelled
        } catch (t: Throwable) {
            if (!committed) {
                targetFile.delete()
                targetManifestFile.delete()
                targetSigFile.delete()
            }
            RegionImportResult.Failed(
                MapPackageError.IO_ERROR,
                t.message ?: "Unexpected error while importing map package."
            )
        } finally {
            stagedRawFile.delete()
            stagedPayloadFile.delete()
            if (activeImportJob === job) activeImportJob = null
            _importProgress.value = null
        }
    }

    override suspend fun verifyInstalledRegion(id: String): RegionIntegrityCheckResult = withContext(ioDispatcher) {
        val nowMs = clockMs()
        val region = _regions.value.firstOrNull { it.id == id }
            ?: return@withContext RegionIntegrityCheckResult.Failed(
                regionId = id,
                error = MapPackageError.MALFORMED_FILE,
                detail = "Region is no longer installed.",
                checkedAtEpochMs = nowMs
            )

        val file = resolveRegionFile(region)
        if (!file.exists()) {
            return@withContext recordFailure(region, MapPackageError.PAYLOAD_SIZE_MISMATCH, "Region file is missing from disk.", nowMs)
        }

        if (file.length() != region.fileSizeBytes) {
            return@withContext recordFailure(
                region,
                MapPackageError.PAYLOAD_SIZE_MISMATCH,
                "Expected ${region.fileSizeBytes} B on disk, found ${file.length()} B.",
                nowMs
            )
        }

        val computedSha = runCatching { computeFileSha256(file) }.getOrElse {
            return@withContext recordFailure(region, MapPackageError.IO_ERROR, it.message ?: "Unable to read region file.", nowMs)
        }
        if (region.sha256Hex.isNotBlank() && !Ed25519SignatureVerifier.constantTimeEquals(computedSha, region.sha256Hex)) {
            return@withContext recordFailure(
                region,
                MapPackageError.PAYLOAD_CHECKSUM_MISMATCH,
                "Installed file SHA-256 changed on disk (corrupted or tampered).",
                nowMs
            )
        }

        when (val parsed = PMTilesParser.parseFile(file)) {
            is PMTilesParseResult.Invalid -> {
                return@withContext recordFailure(region, parsed.error, parsed.message, nowMs)
            }
            is PMTilesParseResult.Valid -> Unit
        }

        // For signed packages, also re-verify manifest + key status + Ed25519 signature.
        val targetState: PackageVerificationState
        val detail: String
        if (region.packageId != null && region.signingKeyId != null) {
            val mFile = manifestSidecar(region.fileName)
            val sFile = signatureSidecar(region.fileName)
            if (!mFile.exists() || !sFile.exists()) {
                return@withContext recordFailure(
                    region,
                    MapPackageError.MISSING_SIGNATURE,
                    "Stored manifest or signature sidecar is missing.",
                    nowMs
                )
            }
            val rawManifest = mFile.readBytes()
            val sigText = sFile.readText(Charsets.UTF_8).trim()
            val decodedSig = Ed25519SignatureVerifier.decodeBase64Strict(
                sigText,
                Ed25519SignatureVerifier.ED25519_SIGNATURE_BYTES
            ) ?: return@withContext recordFailure(
                region,
                MapPackageError.INVALID_SIGNATURE,
                "Stored signature file is invalid.",
                nowMs
            )
            val manifest = when (val mp = SignedPackManifestParser.parse(rawManifest)) {
                is ManifestParseResult.Valid -> mp.manifest
                is ManifestParseResult.Invalid -> return@withContext recordFailure(region, mp.error, mp.message, nowMs)
            }
            if (!Ed25519SignatureVerifier.constantTimeEquals(computedSha, manifest.payloadSha256Hex)) {
                return@withContext recordFailure(
                    region,
                    MapPackageError.PAYLOAD_CHECKSUM_MISMATCH,
                    "Installed payload SHA-256 does not match signed manifest.",
                    nowMs
                )
            }
            val key = keyStore.findById(manifest.keyId)
                ?: return@withContext recordFailure(
                    region,
                    MapPackageError.UNTRUSTED_SIGNING_KEY,
                    "Signing key '${manifest.keyId}' is no longer trusted.",
                    nowMs
                )
            if (key.status == SigningKeyStatus.REVOKED) {
                return@withContext recordFailure(
                    region,
                    MapPackageError.SIGNING_KEY_REVOKED,
                    "Signing key '${manifest.keyId}' has been revoked.",
                    nowMs
                )
            }
            if (key.expiresAtEpochMs != null && nowMs > key.expiresAtEpochMs) {
                return@withContext recordFailure(
                    region,
                    MapPackageError.SIGNING_KEY_EXPIRED,
                    "Signing key '${manifest.keyId}' has expired.",
                    nowMs
                )
            }
            val pub = key.decodePublicKeyOrNull()
                ?: return@withContext recordFailure(
                    region,
                    MapPackageError.UNTRUSTED_SIGNING_KEY,
                    "Trusted key encoding invalid.",
                    nowMs
                )
            if (!Ed25519SignatureVerifier.verifyManifestSignature(pub, decodedSig, rawManifest)) {
                return@withContext recordFailure(
                    region,
                    MapPackageError.INVALID_SIGNATURE,
                    "Stored Ed25519 signature failed verification.",
                    nowMs
                )
            }
            targetState = PackageVerificationState.VERIFIED_SIGNED
            detail = "Ed25519 signature & SHA-256 verified (${manifest.keyId})."
        } else {
            targetState = PackageVerificationState.UNSIGNED_LEGACY
            detail = "Unsigned PMTiles archive passed SHA-256 & header checks."
        }

        val updated = _regions.value.map {
            if (it.id == region.id) {
                it.copy(
                    verificationState = targetState,
                    lastVerifiedAtEpochMs = nowMs,
                    verificationDetail = detail
                )
            } else it
        }
        saveRegistryAtomic(updated)
        _regions.value = updated
        RegionIntegrityCheckResult.Verified(
            regionId = region.id,
            state = targetState,
            keyId = region.signingKeyId,
            checkedAtEpochMs = nowMs,
            detail = detail
        )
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
        deleteRegionFiles(target)
        true
    }

    override fun resolveRegionFile(region: OfflineRegion): File {
        val safeLeaf = File(region.fileName).name
        return File(regionsDir, safeLeaf)
    }

    override suspend fun cleanupStaleStaging() = withContext(ioDispatcher) {
        stagingDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".tmp")) file.delete()
        }
        Unit
    }

    private fun recordFailure(
        region: OfflineRegion,
        error: MapPackageError,
        detail: String,
        nowMs: Long
    ): RegionIntegrityCheckResult.Failed {
        val updated = _regions.value.map {
            if (it.id == region.id) {
                it.copy(
                    verificationState = PackageVerificationState.VERIFICATION_FAILED,
                    lastVerifiedAtEpochMs = nowMs,
                    verificationDetail = detail
                )
            } else it
        }
        saveRegistryAtomic(updated)
        _regions.value = updated
        return RegionIntegrityCheckResult.Failed(region.id, error, detail, nowMs)
    }

    private fun deleteRegionFiles(region: OfflineRegion) {
        resolveRegionFile(region).delete()
        manifestSidecar(region.fileName).delete()
        signatureSidecar(region.fileName).delete()
    }

    private fun manifestSidecar(payloadFileName: String): File =
        File(regionsDir, "${File(payloadFileName).name}.manifest.json")

    private fun signatureSidecar(payloadFileName: String): File =
        File(regionsDir, "${File(payloadFileName).name}.manifest.sig")

    private fun moveReplacing(source: File, target: File) {
        if (!source.renameTo(target)) {
            source.copyTo(target, overwrite = true)
            source.delete()
        }
    }

    private fun writeAtomicBytes(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        moveReplacing(tmp, target)
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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
                val verifiedState = PackageVerificationState.fromStoredName(obj.optString("verificationState", ""))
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
                    isBundledSample = obj.optBoolean("isBundledSample", false),
                    verificationState = verifiedState,
                    packageId = obj.optString("packageId").takeIf { it.isNotBlank() },
                    packageVersion = obj.optInt("packageVersion", -1).takeIf { it > 0 },
                    signingKeyId = obj.optString("signingKeyId").takeIf { it.isNotBlank() },
                    manifestSha256Hex = obj.optString("manifestSha256Hex").takeIf { it.isNotBlank() },
                    signatureBase64 = obj.optString("signatureBase64").takeIf { it.isNotBlank() },
                    lastVerifiedAtEpochMs = obj.optLong("lastVerifiedAtEpochMs", -1L).takeIf { it >= 0L },
                    verificationDetail = obj.optString("verificationDetail").takeIf { it.isNotBlank() }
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
                put("verificationState", r.verificationState.name)
                r.packageId?.let { put("packageId", it) }
                r.packageVersion?.let { put("packageVersion", it) }
                r.signingKeyId?.let { put("signingKeyId", it) }
                r.manifestSha256Hex?.let { put("manifestSha256Hex", it) }
                r.signatureBase64?.let { put("signatureBase64", it) }
                r.lastVerifiedAtEpochMs?.let { put("lastVerifiedAtEpochMs", it) }
                r.verificationDetail?.let { put("verificationDetail", it) }
            })
        }
        writeAtomicBytes(registryFile, arr.toString().toByteArray(Charsets.UTF_8))
    }

    private fun sanitizeDisplayName(raw: String): String =
        raw.replace(Regex("[/\\\\:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removeSuffix(".pmtiles")
            .removeSuffix(".caepack")
            .take(64)
            .ifBlank { "Imported Map Region" }

    private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))

    companion object {
        const val DEFAULT_SAFETY_RESERVE_BYTES = 50L * 1024L * 1024L
    }
}
