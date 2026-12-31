package com.caelivern.caepinax.core.offline

import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.MessageDigest
import java.util.Base64

/**
 * Pure Ed25519 signature verification and constant-time digest helpers backed by Google Tink.
 *
 * Uses explicit domain separation (`CAEPINAX-PACK-MANIFEST-V1\n`) so signatures issued for any
 * other context can never be replayed against a Caepinax map package manifest.
 */
object Ed25519SignatureVerifier {
    const val ED25519_PUBLIC_KEY_BYTES = 32
    const val ED25519_SIGNATURE_BYTES = 64
    private val DOMAIN_SEPARATOR_V1 = "CAEPINAX-PACK-MANIFEST-V1\n".toByteArray(Charsets.UTF_8)

    fun domainSeparatedBytes(rawManifestBytes: ByteArray): ByteArray {
        val out = ByteArray(DOMAIN_SEPARATOR_V1.size + rawManifestBytes.size)
        DOMAIN_SEPARATOR_V1.copyInto(out, 0)
        rawManifestBytes.copyInto(out, DOMAIN_SEPARATOR_V1.size)
        return out
    }

    fun verifyManifestSignature(
        publicKey32: ByteArray,
        signature64: ByteArray,
        rawManifestBytes: ByteArray
    ): Boolean {
        if (publicKey32.size != ED25519_PUBLIC_KEY_BYTES) return false
        if (signature64.size != ED25519_SIGNATURE_BYTES) return false
        if (rawManifestBytes.isEmpty()) return false
        return runCatching {
            val verifier = Ed25519Verify(publicKey32)
            verifier.verify(signature64, domainSeparatedBytes(rawManifestBytes))
            true
        }.getOrDefault(false)
    }

    fun decodeBase64Strict(text: String, expectedLength: Int): ByteArray? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        val decoded = runCatching { Base64.getDecoder().decode(cleaned) }.getOrNull() ?: return null
        return decoded.takeIf { it.size == expectedLength }
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(
            a.toByteArray(Charsets.US_ASCII),
            b.toByteArray(Charsets.US_ASCII)
        )

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
