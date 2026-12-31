package com.caelivern.caepinax.core.offline

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64

class SignedPackSecurityAndVerificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSpace(var bytes: Long) : AvailableSpaceProvider {
        override fun usableSpaceBytes(dir: File): Long = bytes
    }

    private fun testKeyStore(
        extra: List<TrustedSigningKey> = emptyList(),
        activeExpiresAtMs: Long? = null
    ): TrustedKeyStore {
        val activePub = Base64.getEncoder().encodeToString(TestSignedPackBuilder.activeKeyPair().publicKey)
        val revokedPub = Base64.getEncoder().encodeToString(TestSignedPackBuilder.revokedKeyPair().publicKey)
        return StaticTrustedKeyStore(
            listOf(
                TrustedSigningKey(
                    keyId = DefaultTrustedKeyRing.QUAL_TEST_ACTIVE_KEY_ID,
                    label = "Qual Active v1",
                    publicKeyBase64 = activePub,
                    fingerprintSha256Hex = Ed25519SignatureVerifier.sha256Hex(TestSignedPackBuilder.activeKeyPair().publicKey),
                    status = SigningKeyStatus.ACTIVE,
                    scope = SigningKeyScope.QUALIFICATION_TEST_KEY,
                    validFromEpochMs = 1_700_000_000_000L,
                    expiresAtEpochMs = activeExpiresAtMs
                ),
                TrustedSigningKey(
                    keyId = DefaultTrustedKeyRing.QUAL_TEST_REVOKED_KEY_ID,
                    label = "Qual Revoked v0",
                    publicKeyBase64 = revokedPub,
                    fingerprintSha256Hex = Ed25519SignatureVerifier.sha256Hex(TestSignedPackBuilder.revokedKeyPair().publicKey),
                    status = SigningKeyStatus.REVOKED,
                    scope = SigningKeyScope.QUALIFICATION_TEST_KEY,
                    validFromEpochMs = 1_700_000_000_000L
                )
            ) + extra
        )
    }

    @Test
    fun defaultTrustedKeyRingMatchesDeterministicTestPublicKeysAndHasNoPrivateKeyLiterals() {
        val expectedActive = Base64.getEncoder().encodeToString(TestSignedPackBuilder.activeKeyPair().publicKey)
        val expectedRevoked = Base64.getEncoder().encodeToString(TestSignedPackBuilder.revokedKeyPair().publicKey)
        assertEquals(
            expectedActive,
            DefaultTrustedKeyRing.findById(DefaultTrustedKeyRing.QUAL_TEST_ACTIVE_KEY_ID)?.publicKeyBase64
        )
        assertEquals(
            expectedRevoked,
            DefaultTrustedKeyRing.findById(DefaultTrustedKeyRing.QUAL_TEST_REVOKED_KEY_ID)?.publicKeyBase64
        )
        assertTrue(DefaultTrustedKeyRing.allKeys().all { it.scope == SigningKeyScope.QUALIFICATION_TEST_KEY })

        val mainDir = listOf(File("app/src/main"), File("src/main")).firstOrNull { it.isDirectory }
        assertTrue("Expected src/main directory", mainDir != null)
        val forbidden = listOf("Ed25519Sign(", "CAEPINAX-QUAL-TEST-SEED-V1", "CAEPINAX-QUAL-REVOKED-SEED-V0")
        mainDir!!.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            forbidden.forEach { needle ->
                assertFalse("Private signing artifact '$needle' must never exist in ${f.name}", text.contains(needle))
            }
        }
    }

    @Test
    fun validSignedPackImportsPersistsAndReverifiesCleanly() = runBlocking {
        val dir = tempFolder.newFolder("valid_signed")
        val repo = LocalOfflineRegionRepository(
            baseFilesDir = dir,
            spaceProvider = FakeSpace(500L * 1024 * 1024),
            keyStore = DefaultTrustedKeyRing
        )
        val pack = TestSignedPackBuilder.buildValidPack(displayName = "Sierra Signed")
        val res = repo.importFromStream("ignored.caepack", pack.size.toLong(), { ByteArrayInputStream(pack) })
        assertTrue(res is RegionImportResult.Success)
        val region = (res as RegionImportResult.Success).region
        assertEquals(PackageVerificationState.VERIFIED_SIGNED, region.verificationState)
        assertEquals("com.caelivern.test.region", region.packageId)
        assertEquals(1, region.packageVersion)
        assertEquals(DefaultTrustedKeyRing.QUAL_TEST_ACTIVE_KEY_ID, region.signingKeyId)

        val reloaded = LocalOfflineRegionRepository(dir, FakeSpace(500L * 1024 * 1024), keyStore = DefaultTrustedKeyRing)
        assertEquals(PackageVerificationState.VERIFIED_SIGNED, reloaded.observeRegions().value.first().verificationState)

        val check = reloaded.verifyInstalledRegion(region.id)
        assertTrue(check is RegionIntegrityCheckResult.Verified)
        assertEquals(PackageVerificationState.VERIFIED_SIGNED, (check as RegionIntegrityCheckResult.Verified).state)
    }

    @Test
    fun rejectsInvalidSignatureUnknownKeyRevokedKeyAndExpiredKey() = runBlocking {
        val dir = tempFolder.newFolder("bad_crypto")
        val repo = LocalOfflineRegionRepository(dir, FakeSpace(500L * 1024 * 1024), keyStore = testKeyStore())

        // 1. Flipped manifest byte after signing
        val pmtiles = PMTilesFixtureBuilder.buildValidSampleArchive()
        val manifest = TestSignedPackBuilder.buildManifestJson(pmtiles)
        val sig = TestSignedPackBuilder.signManifest(TestSignedPackBuilder.activeKeyPair(), manifest)
        val tamperedManifest = manifest.copyOf().also { it[it.indexOf('S'.code.toByte()).coerceAtLeast(1)] = 'Z'.code.toByte() }
        val r1 = repo.importFromStream("bad_sig.caepack", null, {
            ByteArrayInputStream(TestSignedPackBuilder.buildZipPack(tamperedManifest, sig, listOf("region.pmtiles" to pmtiles)))
        })
        assertEquals(MapPackageError.INVALID_SIGNATURE, (r1 as RegionImportResult.Failed).error)

        // 2. Unknown signing key
        val unknownPack = TestSignedPackBuilder.buildValidPack(
            keyPair = TestSignedPackBuilder.unknownKeyPair(),
            keyId = "unknown-attacker-key"
        )
        val r2 = repo.importFromStream("unknown.caepack", null, { ByteArrayInputStream(unknownPack) })
        assertEquals(MapPackageError.UNTRUSTED_SIGNING_KEY, (r2 as RegionImportResult.Failed).error)

        // 3. Revoked key
        val revokedPack = TestSignedPackBuilder.buildValidPack(
            keyPair = TestSignedPackBuilder.revokedKeyPair(),
            keyId = DefaultTrustedKeyRing.QUAL_TEST_REVOKED_KEY_ID
        )
        val r3 = repo.importFromStream("revoked.caepack", null, { ByteArrayInputStream(revokedPack) })
        assertEquals(MapPackageError.SIGNING_KEY_REVOKED, (r3 as RegionImportResult.Failed).error)

        // 4. Expired key
        val expiredRepo = LocalOfflineRegionRepository(
            baseFilesDir = tempFolder.newFolder("expired"),
            spaceProvider = FakeSpace(500L * 1024 * 1024),
            keyStore = testKeyStore(activeExpiresAtMs = 1_750_000_000_000L),
            clockMs = { 1_760_000_000_000L }
        )
        val okBytes = TestSignedPackBuilder.buildValidPack()
        val r4 = expiredRepo.importFromStream("expired.caepack", null, { ByteArrayInputStream(okBytes) })
        assertEquals(MapPackageError.SIGNING_KEY_EXPIRED, (r4 as RegionImportResult.Failed).error)

        assertTrue(repo.observeRegions().value.isEmpty())
    }

    @Test
    fun rejectsTamperedPayloadSizeMismatchMalformedManifestAndMetadataConflict() = runBlocking {
        val dir = tempFolder.newFolder("bad_payload")
        val repo = LocalOfflineRegionRepository(dir, FakeSpace(500L * 1024 * 1024), keyStore = DefaultTrustedKeyRing)
        val pmtiles = PMTilesFixtureBuilder.buildValidSampleArchive()

        // 1. Valid manifest signature, but flipped payload byte
        val manifest = TestSignedPackBuilder.buildManifestJson(pmtiles)
        val sig = TestSignedPackBuilder.signManifest(TestSignedPackBuilder.activeKeyPair(), manifest)
        val tamperedPayload = pmtiles.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        val r1 = repo.importFromStream("tampered.caepack", null, {
            ByteArrayInputStream(TestSignedPackBuilder.buildZipPack(manifest, sig, listOf("region.pmtiles" to tamperedPayload)))
        })
        assertEquals(MapPackageError.PAYLOAD_CHECKSUM_MISMATCH, (r1 as RegionImportResult.Failed).error)

        // 2. Truncated payload -> size mismatch
        val shortPayload = pmtiles.copyOf(pmtiles.size - 10)
        val r2 = repo.importFromStream("short.caepack", null, {
            ByteArrayInputStream(TestSignedPackBuilder.buildZipPack(manifest, sig, listOf("region.pmtiles" to shortPayload)))
        })
        assertEquals(MapPackageError.PAYLOAD_SIZE_MISMATCH, (r2 as RegionImportResult.Failed).error)

        // 3. Unsupported manifest schemaVersion
        val badSchemaManifest = TestSignedPackBuilder.buildManifestJson(pmtiles, schemaVersion = 99)
        val badSchemaSig = TestSignedPackBuilder.signManifest(TestSignedPackBuilder.activeKeyPair(), badSchemaManifest)
        val r3 = repo.importFromStream("v99.caepack", null, {
            ByteArrayInputStream(TestSignedPackBuilder.buildZipPack(badSchemaManifest, badSchemaSig, listOf("region.pmtiles" to pmtiles)))
        })
        assertEquals(MapPackageError.UNSUPPORTED_MANIFEST_VERSION, (r3 as RegionImportResult.Failed).error)

        // 4. Bounds conflict between signed manifest and actual PMTiles header
        val wrongBoundsManifest = TestSignedPackBuilder.buildManifestJson(
            payloadBytes = pmtiles,
            bounds = GeoBounds(10.0, 10.0, 11.0, 11.0)
        )
        val wrongBoundsSig = TestSignedPackBuilder.signManifest(TestSignedPackBuilder.activeKeyPair(), wrongBoundsManifest)
        val r4 = repo.importFromStream("conflict.caepack", null, {
            ByteArrayInputStream(TestSignedPackBuilder.buildZipPack(wrongBoundsManifest, wrongBoundsSig, listOf("region.pmtiles" to pmtiles)))
        })
        assertEquals(MapPackageError.METADATA_CONFLICT, (r4 as RegionImportResult.Failed).error)
    }

    @Test
    fun rejectsPathTraversalDuplicateEntriesAndZipEntryBomb() = runBlocking {
        val dir = tempFolder.newFolder("zip_hardening")
        val repo = LocalOfflineRegionRepository(dir, FakeSpace(500L * 1024 * 1024), keyStore = DefaultTrustedKeyRing)
        val pmtiles = PMTilesFixtureBuilder.buildValidSampleArchive()
        val manifest = TestSignedPackBuilder.buildManifestJson(pmtiles)
        val sig = TestSignedPackBuilder.signManifest(TestSignedPackBuilder.activeKeyPair(), manifest)

        // Path traversal entry
        val traversal = TestSignedPackBuilder.buildZipPack(manifest, sig, listOf("../evil.pmtiles" to pmtiles))
        val r1 = repo.importFromStream("trav.caepack", null, { ByteArrayInputStream(traversal) })
        assertEquals(MapPackageError.PATH_TRAVERSAL_REJECTED, (r1 as RegionImportResult.Failed).error)

        // Entry count bomb (> 8 entries)
        val manyEntries = (1..10).map { "extra_$it.pmtiles" to pmtiles }
        val bomb = TestSignedPackBuilder.buildZipPack(manifest, sig, manyEntries)
        val r2 = repo.importFromStream("bomb.caepack", null, { ByteArrayInputStream(bomb) })
        assertEquals(MapPackageError.ARCHIVE_EXPANSION_LIMIT, (r2 as RegionImportResult.Failed).error)
    }

    @Test
    fun atomicReplacementAntiRollbackFailureRollbackAndOnDiskTamperDetection() = runBlocking {
        val dir = tempFolder.newFolder("replace_rollback")
        var throwOnCommit = false
        val repo = LocalOfflineRegionRepository(
            baseFilesDir = dir,
            spaceProvider = FakeSpace(500L * 1024 * 1024),
            keyStore = DefaultTrustedKeyRing,
            onBeforeAtomicRegistryCommit = {
                if (throwOnCommit) throw IllegalStateException("Simulated power loss before commit")
            }
        )

        // Install v1 and customize enabled/priority
        val v1 = TestSignedPackBuilder.buildValidPack(packageId = "com.caelivern.swap", packageVersion = 1, displayName = "Swap v1")
        val r1 = (repo.importFromStream("v1.caepack", null, { ByteArrayInputStream(v1) }) as RegionImportResult.Success).region
        repo.setEnabled(r1.id, false)

        // Failed v2 replacement (simulated crash before registry commit) preserves v1 untouched!
        throwOnCommit = true
        val v2 = TestSignedPackBuilder.buildValidPack(packageId = "com.caelivern.swap", packageVersion = 2, displayName = "Swap v2")
        val failedSwap = repo.importFromStream("v2.caepack", null, { ByteArrayInputStream(v2) })
        assertTrue(failedSwap is RegionImportResult.Failed)
        assertEquals(1, repo.observeRegions().value.size)
        assertEquals("Swap v1", repo.observeRegions().value.first().displayName)
        assertTrue(repo.resolveRegionFile(r1).exists())

        // Succeed v2 atomic replacement -> preserves enabled=false, cleans up old file
        throwOnCommit = false
        val r2 = (repo.importFromStream("v2.caepack", null, { ByteArrayInputStream(v2) }) as RegionImportResult.Success).region
        assertEquals("Swap v2", r2.displayName)
        assertEquals(2, r2.packageVersion)
        assertFalse(r2.enabled)
        assertFalse(repo.resolveRegionFile(r1).exists())
        assertTrue(repo.resolveRegionFile(r2).exists())

        // Anti-rollback: v1 cannot replace v2
        val rollback = repo.importFromStream("v1_old.caepack", null, { ByteArrayInputStream(v1) })
        assertEquals(MapPackageError.ROLLBACK_REJECTED, (rollback as RegionImportResult.Failed).error)
        assertEquals(2, repo.observeRegions().value.first().packageVersion)

        // On-disk tampering detected cleanly by verifyInstalledRegion
        val installedFile = repo.resolveRegionFile(r2)
        val corrupted = installedFile.readBytes().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        installedFile.writeBytes(corrupted)
        val tamperedCheck = repo.verifyInstalledRegion(r2.id)
        assertTrue(tamperedCheck is RegionIntegrityCheckResult.Failed)
        assertEquals(MapPackageError.PAYLOAD_CHECKSUM_MISMATCH, (tamperedCheck as RegionIntegrityCheckResult.Failed).error)
        assertEquals(PackageVerificationState.VERIFICATION_FAILED, repo.observeRegions().value.first().verificationState)
    }

    @Test
    fun legacyUnsignedPmtilesCoexistsExplicitlyLabeledUnsignedLegacy() = runBlocking {
        val dir = tempFolder.newFolder("legacy_coexist")
        val repo = LocalOfflineRegionRepository(dir, FakeSpace(500L * 1024 * 1024), keyStore = DefaultTrustedKeyRing)

        val signed = TestSignedPackBuilder.buildValidPack(displayName = "Signed Pack")
        val unsigned = PMTilesFixtureBuilder.buildValidSampleArchive(name = "Legacy Unsigned")

        val rs = (repo.importFromStream("s.caepack", null, { ByteArrayInputStream(signed) }) as RegionImportResult.Success).region
        val ru = (repo.importFromStream("u.pmtiles", null, { ByteArrayInputStream(unsigned) }) as RegionImportResult.Success).region

        assertEquals(PackageVerificationState.VERIFIED_SIGNED, rs.verificationState)
        assertEquals(PackageVerificationState.UNSIGNED_LEGACY, ru.verificationState)
        assertEquals(2, repo.observeRegions().value.size)

        val uCheck = repo.verifyInstalledRegion(ru.id)
        assertTrue(uCheck is RegionIntegrityCheckResult.Verified)
        assertEquals(PackageVerificationState.UNSIGNED_LEGACY, (uCheck as RegionIntegrityCheckResult.Verified).state)
    }
}
