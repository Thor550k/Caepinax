package com.caelivern.caepinax

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.app.CaepinaxAppShell
import com.caelivern.caepinax.app.MainActivity
import com.caelivern.caepinax.core.designsystem.theme.BuiltInFont
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.map.MapViewportController
import com.caelivern.caepinax.core.offline.LocalOfflineRegionRepository
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.map.LocalCaepinaxMapRendererMode
import com.caelivern.caepinax.feature.map.MapPhase1Screen
import com.caelivern.caepinax.feature.map.MapRendererMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5BOfflineMapUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun samplePmtilesRegionImportsRendersOfflineTogglesRenamesDeletesAndPreservesWaypoints() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val regionRepo = LocalOfflineRegionRepository(context.filesDir)
        val wpRepo = RoomWaypointRepository(CaepinaxDatabase.getInstance(context))
        val wpId = "wp_preserve_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        var importedId: String? = null

        try {
            runBlocking(Dispatchers.IO) {
                wpRepo.save(
                    Waypoint(
                        id = wpId,
                        name = "Preserved Camp",
                        point = GeoPoint(37.8651, -119.5383),
                        provenance = WaypointProvenance.MANUAL_ENTRY,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
            }

            composeRule.onNodeWithTag("nav_tab_offline").performClick()
            composeRule.onNodeWithTag("offline_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_import_sample_button"))
            composeRule.onNodeWithTag("offline_import_sample_button").performClick()

            val imported = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var current = regionRepo.observeRegions().value
                    while (current.isEmpty()) {
                        delay(150L)
                        current = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    }
                    current.first()
                }
            }
            importedId = imported.id

            // Wait for UI to reflect imported region
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodes(hasTestTag("offline_region_card_${imported.id}"))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Toggle disable -> re-enable
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_toggle_${imported.id}"))
            composeRule.onNodeWithTag("offline_region_toggle_${imported.id}").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("offline_region_toggle_${imported.id}").performClick()
            composeRule.waitForIdle()

            // Rename
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_rename_${imported.id}"))
            composeRule.onNodeWithTag("offline_region_rename_${imported.id}").performClick()
            composeRule.onNodeWithTag("offline_rename_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("offline_rename_input").performTextClearance()
            composeRule.onNodeWithTag("offline_rename_input").performTextInput("Sierra Sample Pack")
            composeRule.onNodeWithTag("offline_rename_save").performClick()
            composeRule.waitForIdle()

            // View on Map -> verify MapLibre loads local pmtiles:// style without crashing
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_focus_${imported.id}"))
            composeRule.onNodeWithTag("offline_region_focus_${imported.id}").performClick()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("map_renderer_ready").assertIsDisplayed()

            // Return to Offline and delete region
            composeRule.onNodeWithTag("nav_tab_offline").performClick()
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_delete_${imported.id}"))
            composeRule.onNodeWithTag("offline_region_delete_${imported.id}").performClick()
            composeRule.onNodeWithTag("offline_delete_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("offline_delete_confirm").performClick()
            composeRule.waitForIdle()

            // Confirm personal Room waypoint was NOT touched!
            val stillThere = runBlocking(Dispatchers.IO) { wpRepo.getById(wpId) }
            assertEquals("Preserved Camp", stillThere?.name)
        } finally {
            runBlocking(Dispatchers.IO) {
                if (importedId != null) LocalOfflineRegionRepository(context.filesDir).delete(importedId)
                wpRepo.delete(wpId)
            }
        }
    }

    @Test
    fun mapLayerManagerTogglesPersistAcrossRecreationAndRestoreDefaults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        runBlocking(Dispatchers.IO) { store.resetMapLayerDefaults() }

        try {
            composeRule.onNodeWithTag("nav_tab_map").performClick()
            composeRule.onNodeWithTag("map_layers_button").performClick()
            composeRule.onNodeWithTag("map_layer_manager").assertIsDisplayed()

            composeRule.onNodeWithTag("map_layer_toggle_grid").performScrollTo().performClick()
            composeRule.onNodeWithTag("map_layer_toggle_boundaries").performScrollTo().performClick()

            val persisted = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var snap = store.snapshotFlow.first()
                    while (snap.mapLayers.showCoordinateGrid || snap.mapLayers.showAdminBoundaries) {
                        delay(150L)
                        snap = store.snapshotFlow.first()
                    }
                    snap
                }
            }
            assertFalse(persisted.mapLayers.showCoordinateGrid)
            assertFalse(persisted.mapLayers.showAdminBoundaries)

            // Recreate activity and ensure preferences survive
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            val afterRecreate = runBlocking(Dispatchers.IO) { store.snapshotFlow.first().mapLayers }
            assertFalse(afterRecreate.showCoordinateGrid)
            assertFalse(afterRecreate.showAdminBoundaries)

            // Open layer manager and restore defaults
            composeRule.onNodeWithTag("map_layers_button").performClick()
            composeRule.onNodeWithTag("map_layers_reset").performScrollTo().performClick()
            composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()

            val reset = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var snap = store.snapshotFlow.first()
                    while (!snap.mapLayers.showCoordinateGrid || !snap.mapLayers.showAdminBoundaries) {
                        delay(150L)
                        snap = store.snapshotFlow.first()
                    }
                    snap.mapLayers
                }
            }
            assertEquals(MapLayerVisibility(), reset)
        } finally {
            runBlocking(Dispatchers.IO) { store.resetMapLayerDefaults() }
        }
    }

    @Test
    fun phase5BMap120SecondRealElapsedSoakTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val startElapsed = SystemClock.elapsedRealtime()
        val targetDurationMs = 122_000L
        var cycle = 0

        try {
            composeRule.onNodeWithTag("nav_tab_map").performClick()
            composeRule.waitUntil(timeoutMillis = 15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            while (SystemClock.elapsedRealtime() - startElapsed < targetDurationMs) {
                cycle += 1
                composeRule.onNodeWithTag("map_zoom_in").performClick()
                composeRule.onNodeWithTag("map_zoom_out").performClick()
                composeRule.onNodeWithTag("map_reset_north").performClick()

                // Toggle a layer in-place without reloading style every other cycle
                if (cycle % 2 == 1) {
                    composeRule.onNodeWithTag("map_layers_button").performClick()
                    composeRule.onNodeWithTag("map_layer_toggle_grid").performScrollTo().performClick()
                    composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()
                }

                // Cycle through Offline, Waypoints, Compass, Settings, and back to Map
                composeRule.onNodeWithTag("nav_tab_offline").performClick()
                composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
                composeRule.onNodeWithTag("nav_tab_compass").performClick()
                composeRule.onNodeWithTag("nav_tab_settings").performClick()
                composeRule.onNodeWithTag("nav_tab_map").performClick()
                composeRule.waitForIdle()

                if (cycle % 3 == 0) {
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                    composeRule.waitForIdle()
                }
            }

            val elapsed = SystemClock.elapsedRealtime() - startElapsed
            assertTrue("Phase 5B soak must run >= 120s real elapsed (was ${elapsed}ms)", elapsed >= 120_000L)
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        } finally {
            runBlocking(Dispatchers.IO) { store.resetMapLayerDefaults() }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5BMatrixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun offlineRegionsAndLayerManagerWorkAcrossThemesFontsAndOrientations() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val wpRepo = RoomWaypointRepository(inMemoryDb)
        val regionRepo = LocalOfflineRegionRepository(context.cacheDir)

        var snapshot by mutableStateOf(CaepinaxPreferencesSnapshot())
        var landscape by mutableStateOf(false)

        try {
            composeRule.setContent {
                val base = LocalConfiguration.current
                val cfg = Configuration(base).apply {
                    orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                }
                CompositionLocalProvider(
                    LocalConfiguration provides cfg,
                    LocalCaepinaxLocation provides LocationState.PermissionDenied(true, null),
                    LocalCaepinaxMapRendererMode provides MapRendererMode.SIMULATED_FALLBACK
                ) {
                    CaepinaxTheme(snapshot = snapshot) {
                        CaepinaxAppShell(
                            snapshot = snapshot,
                            preferencesStore = store,
                            onImportedFontActivated = { _, _ -> },
                            waypointRepository = wpRepo,
                            offlineRegionRepository = regionRepo
                        )
                    }
                }
            }

            val combos = listOf(
                Triple(SurfaceMode.AMOLED_BLACK, BuiltInFont.INTER, false),
                Triple(SurfaceMode.SMOKY_SLATE, BuiltInFont.MONOSPACE, false),
                Triple(SurfaceMode.HIGH_CONTRAST_LIGHT, BuiltInFont.INTER, true)
            )
            for ((mode, font, isLand) in combos) {
                composeRule.runOnIdle {
                    snapshot = snapshot.copy(surfaceMode = mode, fontId = font.storedName)
                    landscape = isLand
                }
                composeRule.waitForIdle()
                val prefix = if (isLand) "nav_rail_" else "nav_tab_"
                composeRule.onNodeWithTag("${prefix}offline").performClick()
                composeRule.onNodeWithTag("offline_screen").assertIsDisplayed()
                composeRule.onNodeWithTag("${prefix}map").performClick()
                composeRule.onNodeWithTag("map_fallback_canvas").assertIsDisplayed()
                composeRule.onNodeWithTag("map_layers_button").performClick()
                composeRule.onNodeWithTag("map_layer_manager").assertIsDisplayed()
                composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()
            }
        } finally {
            inMemoryDb.close()
        }
    }

    @Test
    fun deliberateCoordinateDropCreatesWaypointAndStaleSelectionEvictsOnDelete() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val wpRepo = RoomWaypointRepository(inMemoryDb)
        val controller = MapViewportController()
        var savedList by mutableStateOf<List<Waypoint>>(emptyList())

        try {
            composeRule.setContent {
                CompositionLocalProvider(
                    LocalCaepinaxLocation provides LocationState.PermissionDenied(true, null),
                    LocalCaepinaxMapRendererMode provides MapRendererMode.SIMULATED_FALLBACK
                ) {
                    CaepinaxTheme(snapshot = CaepinaxPreferencesSnapshot()) {
                        MapPhase1Screen(
                            immersiveMode = false,
                            onImmersiveModeChange = {},
                            coldStartDismissed = true,
                            preferencesStore = store,
                            onOpenOffline = {},
                            onOpenCompass = {},
                            onOpenSettings = {},
                            bottomBarClearanceDp = 88,
                            waypoints = savedList,
                            viewportContract = controller,
                            onCreateWaypointAtCoordinate = { name, pt ->
                                val now = System.currentTimeMillis()
                                val wp = Waypoint(
                                    id = "drop_${UUID.randomUUID()}",
                                    name = name,
                                    point = pt,
                                    provenance = WaypointProvenance.MANUAL_ENTRY,
                                    createdAtEpochMs = now,
                                    updatedAtEpochMs = now
                                )
                                runBlocking(Dispatchers.IO) { wpRepo.save(wp) }
                                savedList = listOf(wp)
                                controller.selectWaypoint(wp.id)
                            }
                        )
                    }
                }
            }

            // Trigger deliberate coordinate drop
            controller.selectMapCoordinate(GeoPoint(37.866, -119.537))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_drop_waypoint_card").assertIsDisplayed()
            composeRule.onNodeWithTag("map_drop_wp_name").performTextInput("Summit Drop")
            composeRule.onNodeWithTag("map_drop_wp_save").performClick()
            composeRule.waitForIdle()

            val created = savedList.firstOrNull()
            assertNotNull("Expected dropped waypoint to be saved", created)
            assertEquals("Summit Drop", created?.name)
            assertEquals(created?.id, controller.state.value.durable.selectedWaypointId)
            composeRule.onNodeWithTag("map_waypoint_inspector").assertIsDisplayed()

            // Delete from list -> stale selection must automatically evict
            runBlocking(Dispatchers.IO) { wpRepo.delete(created!!.id) }
            composeRule.runOnIdle { savedList = emptyList() }
            composeRule.waitForIdle()
            assertNull(controller.state.value.durable.selectedWaypointId)
        } finally {
            inMemoryDb.close()
        }
    }
}
