package com.caelivern.caepinax.feature.waypoints

import androidx.compose.ui.graphics.vector.PathParser
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VesperNexusIconographyTest {

    @Test
    fun allWaypointIconsMapToDistinctMarkerSymbols() {
        val mapped = WaypointIcon.entries.map { it.toCartoSymbol() }
        assertEquals(12, mapped.size)
        assertEquals(12, mapped.toSet().size)
    }

    @Test
    fun allCartoSymbolsHaveLabelsAndParsedGeometry() {
        val parser = PathParser()
        for (symbol in CartoSymbol.entries) {
            assertFalse("Symbol ${symbol.name} must have a non-blank label", symbol.label.isBlank())
            assertFalse("Symbol ${symbol.name} must have non-blank pathData", symbol.pathData.isBlank())
            val nodes = parser.parsePathString(symbol.pathData).toNodes()
            assertTrue("Symbol ${symbol.name} must parse to non-empty path nodes", nodes.isNotEmpty())
        }
    }
}
