package com.caelivern.caepinax.core.offline

/**
 * Abstraction for looking up trusted Ed25519 public keys used to verify `.caepack` manifests.
 *
 * SECURITY: Only public keys are ever stored in application code. Private signing keys are
 * strictly kept outside `app/src/main`. Zero production release keys are configured in Phase 6B.
 */
interface TrustedKeyStore {
    fun findById(keyId: String): TrustedSigningKey?
    fun allKeys(): List<TrustedSigningKey>
}

class StaticTrustedKeyStore(
    private val keys: List<TrustedSigningKey>
) : TrustedKeyStore {
    private val byId = keys.associateBy { it.keyId }
    override fun findById(keyId: String): TrustedSigningKey? = byId[keyId]
    override fun allKeys(): List<TrustedSigningKey> = keys
}

/**
 * Default Phase 6B trusted public key ring.
 *
 * Contains ONLY isolated non-production qualification test public keys so local signature
 * verification, key-status enforcement, and revocation can be exercised deterministically.
 * Production key distribution/rotation is documented in `caepinax_phase6b_security_model.md`.
 */
object DefaultTrustedKeyRing : TrustedKeyStore {
    const val QUAL_TEST_ACTIVE_KEY_ID = "caelivern-qual-test-v1"
    const val QUAL_TEST_REVOKED_KEY_ID = "caelivern-qual-revoked-v0"

    private val keys: List<TrustedSigningKey> = listOf(
        TrustedSigningKey(
            keyId = QUAL_TEST_ACTIVE_KEY_ID,
            label = "Phase 6B Qualification Key v1",
            publicKeyBase64 = "8TwQTUElebAmBD9cQYKHSArspGgNK978RddPK4ZWC6Y=",
            fingerprintSha256Hex = "47dca1dfd8ee3629c04c50c66114d4e7cec0f6323eb84e3dea1ceed59a3b7bb4",
            status = SigningKeyStatus.ACTIVE,
            scope = SigningKeyScope.QUALIFICATION_TEST_KEY,
            validFromEpochMs = 1_767_139_200_000L, // 2025-12-31T00:00:00Z
            expiresAtEpochMs = null
        ),
        TrustedSigningKey(
            keyId = QUAL_TEST_REVOKED_KEY_ID,
            label = "Phase 6B Revoked Key v0",
            publicKeyBase64 = "9a1VsFLUE+JGJgAjbgeU0wYCYgODEGACwcHXeqbnA60=",
            fingerprintSha256Hex = "185d41d871cbd7637cf0435951906e166db3d4b7fd1c4587f709e3dda0417e94",
            status = SigningKeyStatus.REVOKED,
            scope = SigningKeyScope.QUALIFICATION_TEST_KEY,
            validFromEpochMs = 1_735_689_600_000L,
            expiresAtEpochMs = null
        )
    )

    private val delegate = StaticTrustedKeyStore(keys)

    override fun findById(keyId: String): TrustedSigningKey? = delegate.findById(keyId)

    override fun allKeys(): List<TrustedSigningKey> = delegate.allKeys()
}
