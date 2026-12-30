package com.caelivern.caepinax.core.map

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CartographicPreset
import com.caelivern.caepinax.core.designsystem.theme.MapCartographyConfig
import com.caelivern.caepinax.core.designsystem.theme.MapLabelDensity
import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.designsystem.theme.MapMarkerScale
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.offline.OfflineRegion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Phase5CCartographyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun allPresetsProduceValidDistinctOfflineStylesAcrossAllThemes() {
        val styleOutputs = mutableSetOf<String>()
        for (theme in MapStyleTheme.entries) {
            for (preset in CartographicPreset.entries) {
                val cfg = MapCartographyConfig.forPreset(preset)
                val built = OfflineMapStyleBuilder.buildStyle(
                    theme = theme,
                    enabledRegions = emptyList(),
                    includeDemoBasemap = true,
                    visibility = MapLayerVisibility(),
                    cartography = cfg
                )
                assertTrue("Preset $preset on $theme must be valid offline JSON", OfflineMapStyleBuilder.validateStyleJson(built.json))
                styleOutputs += built.json
            }
        }
        assertEquals(MapStyleTheme.entries.size * CartographicPreset.entries.size, styleOutputs.size)
    }

    @Test
    fun sanitizationClampsNonFiniteAndOutOfRangeValues() {
        val bad = MapCartographyConfig(
            roadsOpacity = Float.NaN,
            waterOpacity = -5.0f,
            landcoverOpacity = Float.POSITIVE_INFINITY,
            boundariesOpacity = 9.0f,
            roadWidthMultiplier = 0.01f
        ).sanitized()
        assertEquals(1.0f, bad.roadsOpacity, 1e-5f)
        assertEquals(0.15f, bad.waterOpacity, 1e-5f)
        assertEquals(0.90f, bad.landcoverOpacity, 1e-5f)
        assertEquals(1.0f, bad.boundariesOpacity, 1e-5f)
        assertEquals(0.6f, bad.roadWidthMultiplier, 1e-5f)
    }

    @Test
    fun styleValidatorRejectsMalformedRemoteAndWrongVersionStyles() {
        assertFalse(OfflineMapStyleBuilder.validateStyleJson("{not json"))
        assertFalse(OfflineMapStyleBuilder.validateStyleJson("""{"version":7,"sources":{},"layers":[]}"""))
        assertFalse(OfflineMapStyleBuilder.validateStyleJson("""{"version":8,"layers":[]}"""))
        assertFalse(OfflineMapStyleBuilder.validateStyleJson("""{"version":8,"sources":{},"layers":[{"url":"https://tile.example.com"}]}"""))
        assertTrue(OfflineMapStyleBuilder.validateStyleJson("""{"version":8,"sources":{},"layers":[]}"""))
    }

    @Test
    fun partialPmtilesSchemaNeverFabricatesAbsentLayersUnderAnyPreset() {
        val partialRegion = OfflineRegion(
            id = "partial",
            displayName = "Water Only",
            fileName = "partial.pmtiles",
            fileSizeBytes = 1234L,
            sha256Hex = "c".repeat(64),
            bounds = GeoBounds(37.0, -120.0, 38.0, -119.0),
            minZoom = 8,
            maxZoom = 12,
            vectorLayers = listOf("water"),
            enabled = true,
            priority = 0,
            importedAtEpochMs = 1L
        )
        for (preset in CartographicPreset.entries) {
            val built = OfflineMapStyleBuilder.buildStyle(
                theme = MapStyleTheme.AMOLED_DARK,
                enabledRegions = listOf(EnabledRegionSource(partialRegion, "/tmp/partial.pmtiles")),
                includeDemoBasemap = false,
                visibility = MapLayerVisibility(),
                cartography = MapCartographyConfig.forPreset(preset)
            )
            assertTrue(built.waterFillLayerIds.contains("pmtiles_partial_water"))
            assertTrue(built.roadLineLayerIds.isEmpty())
            assertTrue(built.buildingFillLayerIds.isEmpty())
            assertTrue(built.boundaryLineLayerIds.isEmpty())
            assertFalse(built.json.contains("pmtiles_partial_roads"))
            assertFalse(built.json.contains("pmtiles_partial_building"))
        }
    }

    @Test
    fun cartographyPreferencesPersistApplyPresetAndResetCleanly() = runTest {
        val ds = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("carto_prefs.preferences_pb") }
        )
        val store = CaepinaxPreferencesStore(ds)
        assertEquals(MapCartographyConfig(), store.snapshotFlow.first().mapCartography)

        store.applyCartographicPreset(CartographicPreset.OUTDOOR_HIGH_CONTRAST)
        val outdoor = store.snapshotFlow.first().mapCartography
        assertEquals(CartographicPreset.OUTDOOR_HIGH_CONTRAST, outdoor.preset)
        assertEquals(MapMarkerScale.LARGE, outdoor.markerScale)
        assertTrue(outdoor.highContrastLabels)

        val custom = outdoor.copy(labelDensity = MapLabelDensity.DENSE, roadsOpacity = 0.7f)
        store.setMapCartography(custom)
        val saved = store.snapshotFlow.first().mapCartography
        assertEquals(MapLabelDensity.DENSE, saved.labelDensity)
        assertEquals(0.7f, saved.roadsOpacity, 1e-5f)
        assertNotEquals(MapCartographyConfig(), saved)

        store.resetMapCartographyDefaults()
        assertEquals(MapCartographyConfig(), store.snapshotFlow.first().mapCartography)
    }
}
