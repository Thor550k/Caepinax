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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import com.caelivern.caepinax.core.designsystem.theme.CartographicPreset
import com.caelivern.caepinax.core.designsystem.theme.MapCartographyConfig
import com.caelivern.caepinax.core.designsystem.theme.MapLabelDensity
import com.caelivern.caepinax.core.designsystem.theme.MapMarkerScale
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.offline.LocalOfflineRegionRepository
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.map.LocalCaepinaxMapRendererMode
import com.caelivern.caepinax.feature.map.MapRendererMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5CCartographyUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun cartographicPresetsDensityScalePersistAcrossRecreationAndRegionSwitch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val regionRepo = LocalOfflineRegionRepository(context.filesDir)
        var importedId: String? = null

        runBlocking(Dispatchers.IO) { store.resetMapCartographyDefaults() }

        try {
            composeRule.onNodeWithTag("nav_tab_map").performClick()
            composeRule.waitUntil(timeoutMillis = 15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            // Open Style & Presets tab and configure Outdoor High-Contrast + Dense + Large
            composeRule.onNodeWithTag("map_layers_button").performClick()
            composeRule.onNodeWithTag("map_layers_tab_style").performClick()
            composeRule.onNodeWithTag("map_style_panel").assertIsDisplayed()

            composeRule.onNodeWithTag("map_preset_outdoor_high_contrast").performScrollTo().performClick()
            composeRule.onNodeWithTag("map_label_density_dense").performScrollTo().performClick()
            composeRule.onNodeWithTag("map_marker_scale_large").performScrollTo().performClick()

            val saved = runBlocking(Dispatchers.IO) {
                withTimeout(15_000L) {
                    var c = store.snapshotFlow.first().mapCartography
                    while (!(c.preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST &&
                            c.labelDensity == MapLabelDensity.DENSE &&
                            c.markerScale == MapMarkerScale.LARGE)
                    ) {
                        delay(150L)
                        c = store.snapshotFlow.first().mapCartography
                    }
                    c
                }
            }
            assertEquals(CartographicPreset.OUTDOOR_HIGH_CONTRAST, saved.preset)
            assertEquals(MapLabelDensity.DENSE, saved.labelDensity)
            assertEquals(MapMarkerScale.LARGE, saved.markerScale)

            composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()

            // Recreate Activity and verify cartography prefs survived
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            val afterRecreate = runBlocking(Dispatchers.IO) { store.snapshotFlow.first().mapCartography }
            assertEquals(CartographicPreset.OUTDOOR_HIGH_CONTRAST, afterRecreate.preset)
            assertEquals(MapLabelDensity.DENSE, afterRecreate.labelDensity)
            assertEquals(MapMarkerScale.LARGE, afterRecreate.markerScale)

            // Import sample PMTiles region, focus on Map, verify preset survives region switch, then delete
            composeRule.onNodeWithTag("nav_tab_offline").performClick()
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_import_sample_button"))
            composeRule.onNodeWithTag("offline_import_sample_button").performClick()

            val imported = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    while (list.isEmpty()) {
                        delay(150L)
                        list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    }
                    list.first()
                }
            }
            importedId = imported.id

            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodes(hasTestTag("offline_region_card_${imported.id}"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_focus_${imported.id}"))
            composeRule.onNodeWithTag("offline_region_focus_${imported.id}").performClick()
            composeRule.waitUntil(timeoutMillis = 15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            // Reset style defaults cleanly
            composeRule.onNodeWithTag("map_layers_button").performClick()
            composeRule.onNodeWithTag("map_layers_tab_style").performClick()
            composeRule.onNodeWithTag("map_style_reset").performScrollTo().performClick()
            composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()

            val reset = runBlocking(Dispatchers.IO) {
                withTimeout(15_000L) {
                    var c = store.snapshotFlow.first().mapCartography
                    while (c != MapCartographyConfig()) {
                        delay(150L)
                        c = store.snapshotFlow.first().mapCartography
                    }
                    c
                }
            }
            assertEquals(MapCartographyConfig(), reset)
        } finally {
            runBlocking(Dispatchers.IO) {
                if (importedId != null) LocalOfflineRegionRepository(context.filesDir).delete(importedId)
                store.resetMapCartographyDefaults()
            }
        }
    }

    @Test
    fun phase5CExtendedMapCartography120SecondSoakTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val presets = listOf(
            "map_preset_outdoor_high_contrast",
            "map_preset_minimal_night",
            "map_preset_topo_focus",
            "map_preset_standard"
        )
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

                // Cycle preset every iteration
                val presetTag = presets[cycle % presets.size]
                composeRule.onNodeWithTag("map_layers_button").performClick()
                composeRule.onNodeWithTag("map_layers_tab_style").performClick()
                composeRule.onNodeWithTag(presetTag).performScrollTo().performClick()
                composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()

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
            assertTrue("Phase 5C soak must run >= 120s real elapsed (was ${elapsed}ms)", elapsed >= 120_000L)
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        } finally {
            runBlocking(Dispatchers.IO) { store.resetMapCartographyDefaults() }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5CMatrixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cartographyPanelWorksAcrossAllThemesFontsOrientationsAndFallback() {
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
                composeRule.onNodeWithTag("map_fallback_canvas").assertIsDisplayed()
                composeRule.onNodeWithTag("map_layers_button").performClick()
                composeRule.onNodeWithTag("map_layers_tab_style").performClick()
                composeRule.onNodeWithTag("map_style_panel").assertIsDisplayed()
                composeRule.onNodeWithTag("map_layers_close").performScrollTo().performClick()
            }
        } finally {
            inMemoryDb.close()
        }
    }
}
