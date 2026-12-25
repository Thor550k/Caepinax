package com.caelivern.caepinax.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BackupRulesAndArchitectureTest {

    private fun resolveAppDir(): File {
        val candidates = listOf(
            File("app"),
            File(".")
        )
        return candidates.firstOrNull { File(it, "src/main/res/xml/backup_rules.xml").exists() }
            ?: error("Could not locate app/src/main/res/xml/backup_rules.xml from working directory ${File(".").absolutePath}")
    }

    private fun parseExcludes(parent: Element): Set<Pair<String, String>> {
        val result = mutableSetOf<Pair<String, String>>()
        val nodes = parent.getElementsByTagName("exclude")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            result += el.getAttribute("domain") to el.getAttribute("path")
        }
        return result
    }

    @Test
    fun backupRulesXmlMatchesActualRuntimeStoreFilenamesAndExcludesNoStaleNames() {
        val xmlFile = File(resolveAppDir(), "src/main/res/xml/backup_rules.xml")
        val rawText = xmlFile.readText()
        assertFalse(
            "Stale non-existent filename caepinax_local_presets.preferences_pb must not appear in backup_rules.xml",
            rawText.contains("caepinax_local_presets.preferences_pb")
        )

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val excludes = parseExcludes(doc.documentElement)

        val expected = setOf(
            "file" to "regions",
            "file" to "staging",
            "file" to "tile_cache",
            "file" to "typefaces-v1",
            "file" to CaepinaxPreferencesStore.PREFS_DATASTORE_RELATIVE_PATH,
            "sharedpref" to CaepinaxPreferencesStore.SPLASH_SYNC_PREFS_FILENAME,
            "database" to ".",
            "cache" to "."
        )
        assertEquals(expected, excludes)
    }

    @Test
    fun dataExtractionRulesVerifyCloudBackupAndDeviceTransferSeparately() {
        val xmlFile = File(resolveAppDir(), "src/main/res/xml/data_extraction_rules.xml")
        val rawText = xmlFile.readText()
        assertFalse(
            "Stale non-existent filename caepinax_local_presets.preferences_pb must not appear in data_extraction_rules.xml",
            rawText.contains("caepinax_local_presets.preferences_pb")
        )

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val cloudNodes = doc.getElementsByTagName("cloud-backup")
        val transferNodes = doc.getElementsByTagName("device-transfer")
        assertEquals("Expected exactly one <cloud-backup> section", 1, cloudNodes.length)
        assertEquals("Expected exactly one <device-transfer> section", 1, transferNodes.length)

        val expectedExcludes = setOf(
            "file" to "regions",
            "file" to "staging",
            "file" to "tile_cache",
            "file" to "typefaces-v1",
            "file" to CaepinaxPreferencesStore.PREFS_DATASTORE_RELATIVE_PATH,
            "sharedpref" to CaepinaxPreferencesStore.SPLASH_SYNC_PREFS_FILENAME,
            "database" to ".",
            "cache" to "."
        )
        val cloudExcludes = parseExcludes(cloudNodes.item(0) as Element)
        val transferExcludes = parseExcludes(transferNodes.item(0) as Element)

        assertEquals(expectedExcludes, cloudExcludes)
        assertEquals(expectedExcludes, transferExcludes)
    }

    @Test
    fun designSystemHasZeroImportsFromCoreLocationOrOrientationOrFeatures() {
        val designSystemDir = File(resolveAppDir(), "src/main/java/com/caelivern/caepinax/core/designsystem")
        assertTrue("Expected designsystem directory to exist", designSystemDir.isDirectory)

        val forbiddenPrefixes = listOf(
            "import com.caelivern.caepinax.core.location",
            "import com.caelivern.caepinax.core.orientation",
            "import com.caelivern.caepinax.core.waypoints",
            "import com.caelivern.caepinax.core.navigation",
            "import com.caelivern.caepinax.feature."
        )
        val violations = mutableListOf<String>()
        designSystemDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trimStart()
                    if (forbiddenPrefixes.any { trimmed.startsWith(it) }) {
                        violations += "${file.name}:${index + 1}: $line"
                    }
                }
            }

        assertTrue(
            "core/designsystem must not import from core/location, core/orientation, or feature/*, found:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
