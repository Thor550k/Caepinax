package com.caelivern.caepinax.core.designsystem.typography

import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer

class FontVaultValidationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun validTrueTypeFontImportsResolvesAndDetectsTampering() = runTest {
        val vaultDir = tempFolder.newFolder("typefaces-v1")
        val vault = FontVault(folder = vaultDir, loader = { FontFamily.Serif })
        val validBytes = buildMinimalValidTrueTypeBytes()

        val (fontId, loaded) = vault.importFont(existingIds = emptySet()) {
            ByteArrayInputStream(validBytes)
        }
        assertTrue(vault.isValidFontId(fontId))
        assertEquals(FontFamily.Serif, loaded)
        assertTrue(vault.existsLocally(fontId))
        assertNotNull(vault.resolve(fontId, verifyIntegrity = true))

        // Bit-flip corruption on disk must be detected and return null safely
        val storedFile = vault.fileForId(fontId)
        val corrupted = storedFile.readBytes()
        corrupted[corrupted.lastIndex] = (corrupted.lastIndex xor 0x55).toByte()
        storedFile.writeBytes(corrupted)
        assertNull("Corrupted font file must fail checksum verification", vault.resolve(fontId, verifyIntegrity = true))

        // Removal deletes file cleanly
        vault.removeFile(fontId)
        assertFalse(vault.existsLocally(fontId))
    }

    @Test(expected = IllegalArgumentException::class)
    fun truncatedOrNonFontPayloadIsRejected() {
        SfntValidator.validate("not-a-font-file".toByteArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundedReaderRejectsOversizedFontPayload() {
        val oversized = ByteArray(1024)
        SfntValidator.readBoundedBytes(ByteArrayInputStream(oversized), maxBytes = 512)
    }

    @Test
    fun sanitizeFontDisplayNameStripsTraversalAndControlChars() {
        assertEquals("AlpineSans", sanitizeFontDisplayName("../../secret/AlpineSans.ttf"))
        assertEquals("MyFont", sanitizeFontDisplayName("My|Font\u0007.otf"))
        assertEquals("Imported font", sanitizeFontDisplayName("   .ttf"))
    }

    private fun buildMinimalValidTrueTypeBytes(): ByteArray {
        val tags = listOf("head", "maxp", "cmap", "name", "hhea", "hmtx", "glyf", "loca")
        val tableCount = tags.size
        val headerSize = 12 + 16 * tableCount
        val payloads = tags.associateWith { tag ->
            when (tag) {
                "head" -> ByteArray(54).also { arr ->
                    ByteBuffer.wrap(arr).putInt(12, 0x5F0F3CF5)
                }
                "maxp" -> ByteArray(6).also { arr ->
                    ByteBuffer.wrap(arr).putShort(4, 12)
                }
                else -> ByteArray(8) { 1 }
            }
        }
        val totalSize = headerSize + payloads.values.sumOf { it.size }
        val buf = ByteBuffer.allocate(totalSize)
        buf.putInt(0x00010000) // TrueType SFNT version
        buf.putShort(tableCount.toShort())
        buf.putShort(0)
        buf.putShort(0)
        buf.putShort(0)

        var offset = headerSize
        for (tag in tags) {
            val data = payloads.getValue(tag)
            buf.put(tag.toByteArray(Charsets.US_ASCII))
            buf.putInt(0)
            buf.putInt(offset)
            buf.putInt(data.size)
            offset += data.size
        }
        for (tag in tags) {
            buf.put(payloads.getValue(tag))
        }
        return buf.array()
    }
}
