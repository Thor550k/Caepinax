package com.caelivern.caepinax.core.offline

import com.google.crypto.tink.subtle.Ed25519Sign
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * TEST-ONLY signed `.caepack` fixture builder holding isolated qualification Ed25519 seeds.
 * Never included in `app/src/main`. Zero production signing credentials.
 */
object TestSignedPackBuilder {
    private const val ACTIVE_SEED_LABEL = "CAEPINAX-QUAL-TEST-SEED-V1"
    private const val REVOKED_SEED_LABEL = "CAEPINAX-QUAL-REVOKED-SEED-V0"
    private const val UNKNOWN_SEED_LABEL = "CAEPINAX-UNTRUSTED-ATTACKER-SEED"

    fun keyPairFromLabel(label: String): Ed25519Sign.KeyPair =
        Ed25519Sign.KeyPair.newKeyPairFromSeed(
            MessageDigest.getInstance("SHA-256").digest(label.toByteArray(Charsets.UTF_8))
        )

    fun activeKeyPair(): Ed25519Sign.KeyPair = keyPairFromLabel(ACTIVE_SEED_LABEL)
    fun revokedKeyPair(): Ed25519Sign.KeyPair = keyPairFromLabel(REVOKED_SEED_LABEL)
    fun unknownKeyPair(): Ed25519Sign.KeyPair = keyPairFromLabel(UNKNOWN_SEED_LABEL)

    fun buildManifestJson(
        payloadBytes: ByteArray,
        packageId: String = "com.caelivern.test.region",
        packageVersion: Int = 1,
        displayName: String = "Signed Test Region",
        keyId: String = DefaultTrustedKeyRing.QUAL_TEST_ACTIVE_KEY_ID,
        payloadFile: String = "region.pmtiles",
        schemaVersion: Int = 1,
        payloadShaOverride: String? = null,
        payloadSizeOverride: Long? = null,
        bounds: GeoBounds = GeoBounds(37.840, -119.575, 37.890, -119.500),
        minZoom: Int = 11,
        maxZoom: Int = 13
    ): ByteArray {
        val obj = JSONObject().apply {
            put("schemaVersion", schemaVersion)
            put("packageId", packageId)
            put("packageVersion", packageVersion)
            put("displayName", displayName)
            put("description", "Deterministic test pack for Phase 6B security tests.")
            put("attribution", "Synthetic fixture © Caelivern")
            put("createdAtEpochMs", 1_767_139_200_000L)
            put("keyId", keyId)
            put("format", "pmtiles_v3")
            put("payloadFile", payloadFile)
            put("payloadSizeBytes", payloadSizeOverride ?: payloadBytes.size.toLong())
            put("payloadSha256Hex", payloadShaOverride ?: Ed25519SignatureVerifier.sha256Hex(payloadBytes))
            put("bounds", JSONObject().apply {
                put("minLat", bounds.minLat)
                put("minLon", bounds.minLon)
                put("maxLat", bounds.maxLat)
                put("maxLon", bounds.maxLon)
            })
            put("minZoom", minZoom)
            put("maxZoom", maxZoom)
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun signManifest(keyPair: Ed25519Sign.KeyPair, manifestBytes: ByteArray): ByteArray {
        val sig = Ed25519Sign(keyPair.privateKey)
            .sign(Ed25519SignatureVerifier.domainSeparatedBytes(manifestBytes))
        return Base64.getEncoder().encodeToString(sig).toByteArray(Charsets.UTF_8)
    }

    fun buildZipPack(
        manifestBytes: ByteArray?,
        signatureBytes: ByteArray?,
        entries: List<Pair<String, ByteArray>>
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            if (manifestBytes != null) {
                zos.putNextEntry(ZipEntry(SignedPackVerifier.ENTRY_MANIFEST))
                zos.write(manifestBytes)
                zos.closeEntry()
            }
            if (signatureBytes != null) {
                zos.putNextEntry(ZipEntry(SignedPackVerifier.ENTRY_SIGNATURE))
                zos.write(signatureBytes)
                zos.closeEntry()
            }
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    fun buildValidPack(
        packageId: String = "com.caelivern.test.region",
        packageVersion: Int = 1,
        displayName: String = "Signed Test Region",
        bounds: GeoBounds = GeoBounds(37.840, -119.575, 37.890, -119.500),
        keyPair: Ed25519Sign.KeyPair = activeKeyPair(),
        keyId: String = DefaultTrustedKeyRing.QUAL_TEST_ACTIVE_KEY_ID,
        payloadFile: String = "region.pmtiles"
    ): ByteArray {
        val pmtiles = PMTilesFixtureBuilder.buildValidSampleArchive(name = displayName, bounds = bounds)
        val manifest = buildManifestJson(
            payloadBytes = pmtiles,
            packageId = packageId,
            packageVersion = packageVersion,
            displayName = displayName,
            keyId = keyId,
            payloadFile = payloadFile,
            bounds = bounds
        )
        val sig = signManifest(keyPair, manifest)
        return buildZipPack(manifest, sig, listOf(payloadFile to pmtiles))
    }
}
