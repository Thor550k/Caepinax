package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.offline.CoverageStatus
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.offline.OfflineRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapStyleBuilderTest {

    @Test
    fun schemaResolverSupportsMultipleSchemasAndDegradesGracefully() {
        val omt = VectorSchemaResolver.resolve(listOf("water", "transportation", "building", "place", "boundary"))
        assertEquals("water", omt.water)
        assertEquals("transportation", omt.roads)
        assertEquals("building", omt.buildings)
        assertNull(omt.pois)

        val protomaps = VectorSchemaResolver.resolve(listOf("earth", "roads", "buildings", "places", "pois"))
        assertEquals("earth", protomaps.landcover)
        assertEquals("roads", protomaps.roads)
        assertEquals("places", protomaps.places)
        assertEquals("pois", protomaps.pois)
        assertNull(protomaps.boundaries)
    }

    @Test
    fun buildsOfflineStyleWithZeroRemoteUrlsAndDeterministicPriorityOrdering() {
        val rLow = OfflineRegion(
            id = "r1",
            displayName = "Base",
            fileName = "r1.pmtiles",
            fileSizeBytes = 1000L,
            sha256Hex = "a".repeat(64),
            bounds = GeoBounds(37.0, -120.0, 38.0, -119.0),
            minZoom = 8,
            maxZoom = 14,
            vectorLayers = listOf("water", "transportation"),
            enabled = true,
            priority = 0,
            importedAtEpochMs = 1L
        )
        val rHigh = rLow.copy(
            id = "r2",
            displayName = "Top",
            fileName = "r2.pmtiles",
            priority = 1,
            vectorLayers = listOf("building", "boundary", "place")
        )

        val built = OfflineMapStyleBuilder.buildStyle(
            theme = MapStyleTheme.AMOLED_DARK,
            enabledRegions = listOf(
                EnabledRegionSource(rHigh, "/data/regions/r2.pmtiles"),
                EnabledRegionSource(rLow, "/data/regions/r1.pmtiles")
            ),
            includeDemoBasemap = true,
            visibility = MapLayerVisibility(showAdminBoundaries = false)
        )

        assertFalse(built.json.contains("http://"))
        assertFalse(built.json.contains("https://"))
        assertTrue(built.json.contains("pmtiles://file:///data/regions/r1.pmtiles"))
        assertTrue(built.json.contains("pmtiles://file:///data/regions/r2.pmtiles"))
        assertTrue(built.json.indexOf("pmtiles_r1_water") < built.json.indexOf("pmtiles_r2_building"))
        assertNotNull(built.layerIdsByCategory[MapLayerCategory.ADMIN_BOUNDARIES])
        assertTrue(built.layerIdsByCategory.getValue(MapLayerCategory.ADMIN_BOUNDARIES).contains("pmtiles_r2_boundary"))
    }

    @Test
    fun coverageStatusDetectsCoveredDemoOnlyAndMissingCoverage() {
        val r = OfflineRegion(
            id = "r1",
            displayName = "Sierra",
            fileName = "r1.pmtiles",
            fileSizeBytes = 100L,
            sha256Hex = "b".repeat(64),
            bounds = GeoBounds(37.8, -119.6, 37.9, -119.5),
            minZoom = 10,
            maxZoom = 14,
            enabled = true,
            priority = 0,
            importedAtEpochMs = 1L
        )
        val covered = OfflineMapStyleBuilder.computeCoverageStatus(GeoPoint(37.85, -119.55), listOf(r), true)
        assertTrue(covered is CoverageStatus.CoveredByRegions)
        assertEquals(listOf("Sierra"), (covered as CoverageStatus.CoveredByRegions).regionNames)

        val demoOnly = OfflineMapStyleBuilder.computeCoverageStatus(GeoPoint(40.0, -100.0), listOf(r), true)
        assertEquals(CoverageStatus.DemoOnly, demoOnly)

        val missing = OfflineMapStyleBuilder.computeCoverageStatus(GeoPoint(40.0, -100.0), listOf(r), false)
        assertEquals(CoverageStatus.MissingCoverage, missing)
    }
}
