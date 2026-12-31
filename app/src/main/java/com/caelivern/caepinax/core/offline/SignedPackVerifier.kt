package com.caelivern.caepinax.core.offline

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.abs

data class VerifiedSignedPack(
    val manifest: SignedPackManifest,
    val signatureBase64: String,
    val manifestSha256Hex: String,
    val payloadSha256Hex: String,
    val payloadSizeBytes: Long,
    val pmtilesMetadata: PMTilesMetadata
)

sealed interface SignedPackVerifyResult {
    data class Verified(val pack: VerifiedSignedPack) : SignedPackVerifyResult
    data class Rejected(val error: MapPackageError, val message: String) : SignedPackVerifyResult
}

/**
 * Hardened streaming verifier for `.caepack` (ZIP) signed offline map archives.
 *
 * Security invariants:
 * - Rejects directory entries, path traversal (`..`, `/`, `\`, leading `.`, NUL), duplicate names,
 *   and archives exceeding [MAX_ZIP_ENTRIES].
 * - Authenticates `manifest.json` against `manifest.sig` using Ed25519 (with domain separation)
 *   AND checks key trust/status/expiration **before** trusting or extracting the PMTiles payload.
 * - Extracts ONLY the single declared `manifest.payloadFile` with a strict streaming byte cap,
 *   verifying exact byte count, SHA-256 digest (constant-time), and PMTiles metadata consistency.
 */
object SignedPackVerifier {
    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_SIGNATURE = "manifest.sig"
    const val MAX_ZIP_ENTRIES = 8
    const val MAX_SIGNATURE_BYTES = 1_024
    private const val BOUNDS_TOLERANCE_DEG = 1e-4

    fun verifyAndExtract(
        packFile: File,
        stagedPayloadFile: File,
        keyStore: TrustedKeyStore,
        nowEpochMs: Long,
        onStageChanged: (ImportStage) -> Unit = {},
        shouldContinue: () -> Unit = {}
    ): SignedPackVerifyResult {
        onStageChanged(ImportStage.VERIFYING_SIGNATURE)

        // Pass 1: enumerate & validate ALL entry names, read manifest.json & manifest.sig only.
        var manifestBytes: ByteArray? = null
        var sigBytes: ByteArray? = null
        val seenNames = HashSet<String>()
        var entryCount = 0

        val pass1Result = runCatching {
            ZipInputStream(FileInputStream(packFile)).use { zis ->
                while (true) {
                    shouldContinue()
                    val entry = zis.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        return SignedPackVerifyResult.Rejected(
                            MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                            "Archive contains too many entries (max $MAX_ZIP_ENTRIES)."
                        )
                    }
                    val rawName = entry.name
                    if (entry.isDirectory || isUnsafeEntryName(rawName)) {
                        return SignedPackVerifyResult.Rejected(
                            MapPackageError.PATH_TRAVERSAL_REJECTED,
                            "Unsafe archive entry name rejected: '$rawName'."
                        )
                    }
                    if (!seenNames.add(rawName)) {
                        return SignedPackVerifyResult.Rejected(
                            MapPackageError.MALFORMED_FILE,
                            "Duplicate archive entry rejected: '$rawName'."
                        )
                    }
                    when (rawName) {
                        ENTRY_MANIFEST -> {
                            manifestBytes = readBoundedEntry(zis, SignedPackManifestParser.MAX_MANIFEST_BYTES)
                                ?: return SignedPackVerifyResult.Rejected(
                                    MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                                    "manifest.json exceeds safe 64 KB limit."
                                )
                        }
                        ENTRY_SIGNATURE -> {
                            sigBytes = readBoundedEntry(zis, MAX_SIGNATURE_BYTES)
                                ?: return SignedPackVerifyResult.Rejected(
                                    MapPackageError.ARCHIVE_EXPANSION_LIMIT,
                                    "manifest.sig exceeds safe size limit."
                                )
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        if (pass1Result.isFailure) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.MALFORMED_FILE,
                "Unable to read signed package archive: ${pass1Result.exceptionOrNull()?.message ?: "corrupt ZIP"}."
            )
        }

        val rawManifest = manifestBytes ?: return SignedPackVerifyResult.Rejected(
            MapPackageError.MALFORMED_MANIFEST,
            "Signed package is missing required '$ENTRY_MANIFEST'."
        )
        val rawSig = sigBytes ?: return SignedPackVerifyResult.Rejected(
            MapPackageError.MISSING_SIGNATURE,
            "Signed package is missing required '$ENTRY_SIGNATURE'."
        )

        val manifest = when (val parsed = SignedPackManifestParser.parse(rawManifest)) {
            is ManifestParseResult.Valid -> parsed.manifest
            is ManifestParseResult.Invalid -> return SignedPackVerifyResult.Rejected(parsed.error, parsed.message)
        }

        val sigBase64 = String(rawSig, Charsets.UTF_8).trim()
        val decodedSig = Ed25519SignatureVerifier.decodeBase64Strict(
            sigBase64,
            Ed25519SignatureVerifier.ED25519_SIGNATURE_BYTES
        ) ?: return SignedPackVerifyResult.Rejected(
            MapPackageError.INVALID_SIGNATURE,
            "Manifest signature is not valid Base64-encoded Ed25519 bytes."
        )

        val trustedKey = keyStore.findById(manifest.keyId)
            ?: return SignedPackVerifyResult.Rejected(
                MapPackageError.UNTRUSTED_SIGNING_KEY,
                "Signing key '${manifest.keyId}' is not in Caepinax's trusted key ring."
            )
        if (trustedKey.status == SigningKeyStatus.REVOKED) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.SIGNING_KEY_REVOKED,
                "Signing key '${manifest.keyId}' has been revoked and cannot be trusted."
            )
        }
        val expiresAt = trustedKey.expiresAtEpochMs
        if (expiresAt != null && nowEpochMs > expiresAt) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.SIGNING_KEY_EXPIRED,
                "Signing key '${manifest.keyId}' has expired."
            )
        }

        val publicKey = trustedKey.decodePublicKeyOrNull()
            ?: return SignedPackVerifyResult.Rejected(
                MapPackageError.UNTRUSTED_SIGNING_KEY,
                "Trusted key '${manifest.keyId}' has an invalid public key encoding."
            )

        if (!Ed25519SignatureVerifier.verifyManifestSignature(publicKey, decodedSig, rawManifest)) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.INVALID_SIGNATURE,
                "Ed25519 signature verification failed. The manifest may have been modified."
            )
        }

        if (manifest.payloadFile !in seenNames) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.MALFORMED_FILE,
                "Declared payload '${manifest.payloadFile}' was not found inside the archive."
            )
        }

        // Pass 2: stream-extract ONLY the authenticated payloadFile with strict size cap + SHA-256.
        onStageChanged(ImportStage.VERIFYING)
        val digest = MessageDigest.getInstance("SHA-256")
        var copied = 0L
        var extracted = false
        val extractResult = runCatching {
            ZipInputStream(FileInputStream(packFile)).use { zis ->
                while (true) {
                    shouldContinue()
                    val entry = zis.nextEntry ?: break
                    if (entry.name == manifest.payloadFile) {
                        extracted = true
                        FileOutputStream(stagedPayloadFile).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                shouldContinue()
                                val read = zis.read(buf)
                                if (read < 0) break
                                copied += read
                                if (copied > manifest.payloadSizeBytes) {
                                    return SignedPackVerifyResult.Rejected(
                                        MapPackageError.PAYLOAD_SIZE_MISMATCH,
                                        "Payload exceeded declared signed size of ${manifest.payloadSizeBytes} bytes."
                                    )
                                }
                                digest.update(buf, 0, read)
                                out.write(buf, 0, read)
                            }
                            out.fd.sync()
                        }
                        zis.closeEntry()
                        break
                    }
                    zis.closeEntry()
                }
            }
        }
        if (extractResult.isFailure || !extracted) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.MALFORMED_FILE,
                "Failed to extract declared payload '${manifest.payloadFile}'."
            )
        }

        if (copied != manifest.payloadSizeBytes) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.PAYLOAD_SIZE_MISMATCH,
                "Extracted payload size ($copied B) does not match signed manifest (${manifest.payloadSizeBytes} B)."
            )
        }

        val computedSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (!Ed25519SignatureVerifier.constantTimeEquals(computedSha, manifest.payloadSha256Hex)) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.PAYLOAD_CHECKSUM_MISMATCH,
                "Payload SHA-256 does not match the signed manifest. Package may be corrupted or tampered."
            )
        }

        val pmtilesMeta = when (val parsed = PMTilesParser.parseFile(stagedPayloadFile)) {
            is PMTilesParseResult.Valid -> parsed.metadata
            is PMTilesParseResult.Invalid -> return SignedPackVerifyResult.Rejected(parsed.error, parsed.message)
        }

        if (!boundsMatch(pmtilesMeta.bounds, manifest.bounds) ||
            pmtilesMeta.minZoom != manifest.minZoom ||
            pmtilesMeta.maxZoom != manifest.maxZoom
        ) {
            return SignedPackVerifyResult.Rejected(
                MapPackageError.METADATA_CONFLICT,
                "PMTiles bounds or zoom range do not match the signed manifest."
            )
        }

        return SignedPackVerifyResult.Verified(
            VerifiedSignedPack(
                manifest = manifest,
                signatureBase64 = sigBase64,
                manifestSha256Hex = Ed25519SignatureVerifier.sha256Hex(rawManifest),
                payloadSha256Hex = computedSha,
                payloadSizeBytes = copied,
                pmtilesMetadata = pmtilesMeta
            )
        )
    }

    internal fun isUnsafeEntryName(name: String): Boolean {
        if (name.isBlank()) return true
        if (name.contains('/') || name.contains('\\') || name.contains('\u0000')) return true
        if (name.contains("..") || name.startsWith('.')) return true
        return false
    }

    private fun readBoundedEntry(zis: ZipInputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun boundsMatch(a: GeoBounds, b: GeoBounds): Boolean =
        abs(a.minLat - b.minLat) <= BOUNDS_TOLERANCE_DEG &&
            abs(a.minLon - b.minLon) <= BOUNDS_TOLERANCE_DEG &&
            abs(a.maxLat - b.maxLat) <= BOUNDS_TOLERANCE_DEG &&
            abs(a.maxLon - b.maxLon) <= BOUNDS_TOLERANCE_DEG
}
