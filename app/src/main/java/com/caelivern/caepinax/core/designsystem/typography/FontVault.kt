package com.caelivern.caepinax.core.designsystem.typography

import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.ui.text.font.FontFamily
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

const val FONT_IMPORT_MAX_BYTES = 12 * 1024 * 1024 // 12 MiB
const val FONT_IMPORT_MAX_COUNT = 20
private val FontIdPattern = Regex("^font1-[0-9a-f]{64}$")

fun sanitizeFontDisplayName(value: String): String =
    value.substringAfterLast('/')
        .substringAfterLast('\\')
        .substringBeforeLast('.')
        .filterNot(Char::isISOControl)
        .replace("|", "")
        .trim()
        .take(48)
        .ifBlank { "Imported font" }

/**
 * Pure JVM-testable SFNT binary validation (TrueType 0x00010000 and OpenType CFF 'OTTO')
 * ensuring corrupt or non-font files are rejected before Android Typeface loading.
 */
object SfntValidator {
    fun readBoundedBytes(stream: InputStream, maxBytes: Int = FONT_IMPORT_MAX_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        while (true) {
            val read = stream.read(buf)
            if (read == -1) break
            require(read > 0 && out.size() + read <= maxBytes) {
                "Font exceeds the ${maxBytes / (1024 * 1024)} MiB size limit."
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    fun sha256FontId(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return CaepinaxPreferencesStore.IMPORTED_FONT_PREFIX +
            digest.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    fun validate(bytes: ByteArray) {
        require(bytes.size >= 12) { "Font header is truncated." }
        val buffer = ByteBuffer.wrap(bytes)
        val version = buffer.int
        require(version == 0x00010000 || version == 0x4F54544F) {
            "Unsupported font container. Only TTF and OTF files are supported."
        }
        val numTables = buffer.short.toInt() and 0xFFFF
        require(numTables in 1..256 && bytes.size >= 12 + 16 * numTables) {
            "Invalid SFNT table directory."
        }
        val tableTags = mutableSetOf<String>()
        repeat(numTables) { idx ->
            val pos = 12 + 16 * idx
            val tag = String(bytes, pos, 4, Charsets.US_ASCII)
            val offset = buffer.getInt(pos + 8)
            val length = buffer.getInt(pos + 12)
            require(
                tableTags.add(tag) &&
                    length >= 0 &&
                    offset >= 12 + 16 * numTables &&
                    offset <= bytes.size - length
            ) { "Corrupt SFNT table entry ($tag)." }
            if (tag == "head") {
                require(length >= 54 && buffer.getInt(offset + 12) == 0x5F0F3CF5) {
                    "Invalid SFNT head magic number."
                }
            }
            if (tag == "maxp") {
                require(length >= 6 && (buffer.getShort(offset + 4).toInt() and 0xFFFF) != 0) {
                    "Font declares zero glyphs."
                }
            }
        }
        require(tableTags.containsAll(listOf("head", "maxp", "cmap", "name", "hhea", "hmtx"))) {
            "Font is missing required SFNT tables."
        }
        if (version == 0x00010000) {
            require("glyf" in tableTags && "loca" in tableTags) {
                "TrueType font is missing glyf/loca tables."
            }
        } else {
            require("CFF " in tableTags || "CFF2" in tableTags) {
                "OpenType CFF font is missing CFF/CFF2 tables."
            }
        }
    }
}

fun interface PlatformFontLoader {
    fun load(file: File): FontFamily
}

/**
 * Content-addressed local TTF/OTF vault stored in Context.noBackupFilesDir/typefaces-v1.
 * Display names never touch filesystem paths; all files are keyed strictly by SHA-256 digest.
 */
class FontVault(
    private val folder: File,
    private val loader: PlatformFontLoader = PlatformFontLoader { file ->
        FontFamily(requireNotNull(Typeface.Builder(file).build()) { "Android could not load font." })
    }
) {
    private val cache = LruCache<String, FontFamily>(4)

    fun isValidFontId(id: String): Boolean = FontIdPattern.matches(id)

    fun fileForId(id: String): File {
        require(isValidFontId(id)) { "Invalid imported font ID." }
        return File(folder, id)
    }

    fun existsLocally(id: String): Boolean = isValidFontId(id) && fileForId(id).isFile

    suspend fun importFont(
        existingIds: Set<String>,
        openStream: () -> InputStream
    ): Pair<String, FontFamily> = withContext(NonCancellable + Dispatchers.IO) {
        val bytes = openStream().use { SfntValidator.readBoundedBytes(it) }
        SfntValidator.validate(bytes)
        val id = SfntValidator.sha256FontId(bytes)
        require(id in existingIds || existingIds.size < FONT_IMPORT_MAX_COUNT) {
            "Maximum of $FONT_IMPORT_MAX_COUNT imported fonts reached. Remove one first."
        }
        check(folder.isDirectory || folder.mkdirs()) { "Unable to initialize local font vault." }
        val target = fileForId(id)
        val temp = File.createTempFile("incoming-", ".tmp", folder)
        val loadedFamily: FontFamily
        try {
            temp.writeBytes(bytes)
            loadedFamily = loader.load(temp)
            if (target.exists()) {
                check(target.delete()) { "Unable to replace existing font file." }
            }
            check(temp.renameTo(target)) { "Unable to commit imported font atomically." }
            cache.put(id, loadedFamily)
        } finally {
            if (temp.exists()) temp.delete()
        }
        id to loadedFamily
    }

    suspend fun resolve(id: String, verifyIntegrity: Boolean = true): FontFamily? = withContext(Dispatchers.IO) {
        if (!isValidFontId(id)) return@withContext null
        if (!verifyIntegrity) {
            cache.get(id)?.let { return@withContext it }
        }
        try {
            val target = fileForId(id)
            if (!target.isFile) {
                cache.remove(id)
                return@withContext null
            }
            val bytes = target.inputStream().use { SfntValidator.readBoundedBytes(it) }
            require(SfntValidator.sha256FontId(bytes) == id) { "Font checksum mismatch." }
            SfntValidator.validate(bytes)
            cache.get(id) ?: loader.load(target).also { cache.put(id, it) }
        } catch (_: Exception) {
            cache.remove(id)
            null
        }
    }

    suspend fun removeFile(id: String) = withContext(NonCancellable + Dispatchers.IO) {
        if (!isValidFontId(id)) return@withContext
        val target = fileForId(id)
        if (target.exists()) {
            check(target.delete()) { "Failed to delete font file." }
        }
        cache.remove(id)
    }
}
