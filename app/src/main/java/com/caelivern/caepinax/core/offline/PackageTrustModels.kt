package com.caelivern.caepinax.core.offline

/** Explicit cryptographic trust classification for every installed offline map region. */
enum class PackageVerificationState(val displayLabel: String) {
    VERIFIED_SIGNED("Verified Signed"),
    UNSIGNED_LEGACY("Unsigned (Legacy)"),
    VERIFICATION_FAILED("Integrity Failed");

    companion object {
        fun fromStoredName(name: String?): PackageVerificationState =
            entries.firstOrNull { it.name == name } ?: UNSIGNED_LEGACY
    }
}

enum class SigningKeyStatus(val displayLabel: String) {
    ACTIVE("Active"),
    ROTATING_GRACE("Rotating (Grace)"),
    REVOKED("Revoked")
}

enum class SigningKeyScope(val displayLabel: String) {
    QUALIFICATION_TEST_KEY("Qualification Test Key (Non-Production)"),
    OFFICIAL_PRODUCTION("Official Release Key")
}

data class TrustedSigningKey(
    val keyId: String,
    val label: String,
    val publicKeyBase64: String,
    val fingerprintSha256Hex: String,
    val status: SigningKeyStatus,
    val scope: SigningKeyScope,
    val validFromEpochMs: Long,
    val expiresAtEpochMs: Long? = null
) {
    fun decodePublicKeyOrNull(): ByteArray? =
        Ed25519SignatureVerifier.decodeBase64Strict(publicKeyBase64, ED25519_PUBLIC_KEY_BYTES)

    companion object {
        const val ED25519_PUBLIC_KEY_BYTES = 32
    }
}

data class SignedPackManifest(
    val schemaVersion: Int,
    val packageId: String,
    val packageVersion: Int,
    val displayName: String,
    val description: String,
    val attribution: String,
    val createdAtEpochMs: Long,
    val keyId: String,
    val format: String,
    val payloadFile: String,
    val payloadSizeBytes: Long,
    val payloadSha256Hex: String,
    val bounds: GeoBounds,
    val minZoom: Int,
    val maxZoom: Int,
    val rawManifestBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SignedPackManifest) return false
        return schemaVersion == other.schemaVersion &&
            packageId == other.packageId &&
            packageVersion == other.packageVersion &&
            keyId == other.keyId &&
            payloadSha256Hex == other.payloadSha256Hex &&
            rawManifestBytes.contentEquals(other.rawManifestBytes)
    }

    override fun hashCode(): Int {
        var result = packageId.hashCode()
        result = 31 * result + packageVersion
        result = 31 * result + payloadSha256Hex.hashCode()
        result = 31 * result + rawManifestBytes.contentHashCode()
        return result
    }
}

sealed interface RegionIntegrityCheckResult {
    data class Verified(
        val regionId: String,
        val state: PackageVerificationState,
        val keyId: String?,
        val checkedAtEpochMs: Long,
        val detail: String
    ) : RegionIntegrityCheckResult

    data class Failed(
        val regionId: String,
        val error: MapPackageError,
        val detail: String,
        val checkedAtEpochMs: Long
    ) : RegionIntegrityCheckResult
}
