package com.caelivern.caepinax.core.designsystem.theme

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MapLayerVisibilityPersistenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun layerVisibilityAndDemoTogglePersistAndResetCleanly() = runTest {
        val ds = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("layers_test.preferences_pb") }
        )
        val store = CaepinaxPreferencesStore(ds)
        assertEquals(MapLayerVisibility(), store.snapshotFlow.first().mapLayers)
        assertTrue(store.snapshotFlow.first().showDemoBasemap)

        val custom = MapLayerVisibility(
            showSavedWaypoints = true,
            showWaypointLabels = false,
            showUserLocationAndAccuracy = true,
            showRoadsAndBuildings = false,
            showGeographicLabels = false,
            showWaterAndNatural = true,
            showAdminBoundaries = false,
            showDirectNavigation = false,
            showCoordinateGrid = false,
            showRecordedTrails = false
        )
        store.setMapLayerVisibility(custom)
        store.setShowDemoBasemap(false)

        val saved = store.snapshotFlow.first()
        assertEquals(custom, saved.mapLayers)
        assertFalse(saved.showDemoBasemap)

        store.resetMapLayerDefaults()
        assertEquals(MapLayerVisibility(), store.snapshotFlow.first().mapLayers)
    }
}
