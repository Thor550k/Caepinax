package com.caelivern.caepinax.core.offline

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream

class PMTilesAndRegionManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSpace(var bytes: Long) : AvailableSpaceProvider {
        override fun usableSpaceBytes(dir: File): Long = bytes
    }

    @Test
    fun validFixtureParsesAndImportsAtomicallyWithPersistence() = runBlocking {
        val dir = tempFolder.newFolder("app_files")
        val bytes = PMTilesFixtureBuilder.buildValidSampleArchive(name = "Test Valley")
        val repo = LocalOfflineRegionRepository(dir, spaceProvider = FakeSpace(500L * 1024 * 1024))

        val res = repo.importFromStream(
            suggestedName = "../evil/path/Test Valley.pmtiles",
            contentSizeHint = bytes.size.toLong(),
            openStream = { ByteArrayInputStream(bytes) }
        )
        assertTrue(res is RegionImportResult.Success)
        val region = (res as RegionImportResult.Success).region
        assertEquals("Test Valley", region.displayName)
        assertFalse(region.fileName.contains(".."))
        assertFalse(region.fileName.contains("/"))
        assertTrue(region.vectorLayers.containsAll(listOf("water", "transportation", "building")))
        assertEquals(64, region.sha256Hex.length)

        // Reload repository from disk to prove atomic registry persistence
        val reloaded = LocalOfflineRegionRepository(dir, spaceProvider = FakeSpace(500L * 1024 * 1024))
        assertEquals(1, reloaded.observeRegions().value.size)
        assertEquals(region.id, reloaded.observeRegions().value.first().id)

        // Rename, disable, delete
        assertTrue(reloaded.rename(region.id, "North Ridge Pack"))
        assertTrue(reloaded.setEnabled(region.id, false))
        assertEquals("North Ridge Pack", reloaded.observeRegions().value.first().displayName)
        assertFalse(reloaded.observeRegions().value.first().enabled)
        assertTrue(reloaded.delete(region.id))
        assertTrue(reloaded.observeRegions().value.isEmpty())
        assertFalse(reloaded.resolveRegionFile(region).exists())
    }

    @Test
    fun rejectsMalformedMagicUnsupportedVersionAndNonMvtArchive() = runBlocking {
        val dir = tempFolder.newFolder("bad_files")
        val repo = LocalOfflineRegionRepository(dir, spaceProvider = FakeSpace(500L * 1024 * 1024))

        // 1. Bad magic
        val badMagic = ByteArray(200) { 'X'.code.toByte() }
        val r1 = repo.importFromStream("bad", 200L, { ByteArrayInputStream(badMagic) })
        assertEquals(MapPackageError.UNSUPPORTED_FORMAT, (r1 as RegionImportResult.Failed).error)

        // 2. Unsupported version 2
        val v2 = PMTilesFixtureBuilder.buildValidSampleArchive().copyOf()
        v2[7] = 2
        val r2 = repo.importFromStream("v2", v2.size.toLong(), { ByteArrayInputStream(v2) })
        assertEquals(MapPackageError.UNSUPPORTED_VERSION, (r2 as RegionImportResult.Failed).error)

        // 3. Unsupported tile type (PNG raster = 2)
        val nonMvt = PMTilesFixtureBuilder.buildValidSampleArchive().copyOf()
        nonMvt[99] = 2
        val r3 = repo.importFromStream("raster", nonMvt.size.toLong(), { ByteArrayInputStream(nonMvt) })
        assertEquals(MapPackageError.UNSUPPORTED_TILE_TYPE, (r3 as RegionImportResult.Failed).error)

        // 4. Truncated section offset
        val truncated = PMTilesFixtureBuilder.buildValidSampleArchive().copyOf()
        ByteBuffer.wrap(truncated).order(ByteOrder.LITTLE_ENDIAN).putLong(16, 9_999_999L)
        val r4 = repo.importFromStream("trunc", truncated.size.toLong(), { ByteArrayInputStream(truncated) })
        assertEquals(MapPackageError.MALFORMED_FILE, (r4 as RegionImportResult.Failed).error)

        assertTrue(repo.observeRegions().value.isEmpty())
    }

    @Test
    fun blocksGzipMetadataExpansionBomb() {
        val bombRaw = ByteArray(3 * 1024 * 1024) { 'A'.code.toByte() } // 3 MB > 2 MB cap
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(bombRaw) }
        val bombGz = bos.toByteArray()

        val header = ByteArray(PMTilesParser.HEADER_SIZE_BYTES)
        "PMTiles".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        header[7] = 3
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(8, 127L); buf.putLong(16, 0L)
        buf.putLong(24, 127L); buf.putLong(32, bombGz.size.toLong())
        buf.putLong(40, 0L); buf.putLong(48, 0L)
        buf.putLong(56, 127L + bombGz.size); buf.putLong(64, 0L)
        header[97] = PMTilesParser.COMPRESSION_GZIP.toByte()
        header[98] = PMTilesParser.COMPRESSION_GZIP.toByte()
        header[99] = PMTilesParser.TILE_TYPE_MVT.toByte()
        header[100] = 0; header[101] = 10
        buf.putInt(102, 0); buf.putInt(106, 0); buf.putInt(110, 10_000_000); buf.putInt(114, 10_000_000)

        val file = tempFolder.newFile("bomb.pmtiles")
        file.writeBytes(header + bombGz)
        val parsed = PMTilesParser.parseFile(file)
        assertTrue(parsed is PMTilesParseResult.Invalid)
        assertEquals(MapPackageError.ARCHIVE_EXPANSION_LIMIT, (parsed as PMTilesParseResult.Invalid).error)
    }

    @Test
    fun insufficientStoragePreservesExistingRegions() = runBlocking {
        val dir = tempFolder.newFolder("low_space")
        val space = FakeSpace(500L * 1024 * 1024)
        val repo = LocalOfflineRegionRepository(dir, spaceProvider = space)
        val bytes = PMTilesFixtureBuilder.buildValidSampleArchive(name = "Existing")
        val ok = repo.importFromStream("existing", bytes.size.toLong(), { ByteArrayInputStream(bytes) })
        assertTrue(ok is RegionImportResult.Success)

        // Drop available space below 50 MB safety reserve
        space.bytes = 10L * 1024 * 1024
        val fail = repo.importFromStream("new", bytes.size.toLong(), { ByteArrayInputStream(bytes) })
        assertEquals(MapPackageError.INSUFFICIENT_STORAGE, (fail as RegionImportResult.Failed).error)
        assertEquals(1, repo.observeRegions().value.size)
        assertEquals("Existing", repo.observeRegions().value.first().displayName)
    }

    @Test
    fun overlappingRegionsAndPriorityReorderingWorkDeterministically() = runBlocking {
        val dir = tempFolder.newFolder("overlap")
        val repo = LocalOfflineRegionRepository(dir, spaceProvider = FakeSpace(500L * 1024 * 1024))
        val b1 = PMTilesFixtureBuilder.buildValidSampleArchive(
            name = "Base",
            bounds = GeoBounds(37.0, -120.0, 38.0, -119.0)
        )
        val b2 = PMTilesFixtureBuilder.buildValidSampleArchive(
            name = "Overlay",
            bounds = GeoBounds(37.5, -119.8, 37.9, -119.2)
        )
        val r1 = (repo.importFromStream("base", b1.size.toLong(), { ByteArrayInputStream(b1) }) as RegionImportResult.Success).region
        val r2 = (repo.importFromStream("overlay", b2.size.toLong(), { ByteArrayInputStream(b2) }) as RegionImportResult.Success).region
        assertTrue(r1.bounds.overlaps(r2.bounds))
        assertTrue(r1.priority < r2.priority)

        assertTrue(repo.movePriority(r1.id, moveUp = true))
        val after = repo.observeRegions().value.sortedBy { it.priority }
        assertEquals(r2.id, after[0].id)
        assertEquals(r1.id, after[1].id)
    }
}
