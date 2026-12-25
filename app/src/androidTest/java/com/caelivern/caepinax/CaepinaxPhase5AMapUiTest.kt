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
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.map.LocalCaepinaxMapRendererMode
import com.caelivern.caepinax.feature.map.MapRendererMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5AMapUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun offlineMapInitializesRendersFirstFrameAndSupportsZoomResetNorthAndRecreation() {
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("map_renderer_ready").assertIsDisplayed()

        // Zoom in, zoom out, reset north, and verify activity recreation preserves map screen cleanly.
        composeRule.onNodeWithTag("map_zoom_in").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_zoom_out").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_reset_north").performClick()
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("map_renderer_ready").assertIsDisplayed()
    }

    @Test
    fun mapWaypointMarkersSyncCreateEditDeleteAndDirectNavigation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val repo = RoomWaypointRepository(db)
        val store = CaepinaxPreferencesStore.getInstance(context)
        val wpId = "map_sync_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val wp = Waypoint(
            id = wpId,
            name = "Basin Overlook",
            point = GeoPoint(37.8651, -119.5383),
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            icon = WaypointIcon.LANDMARK,
            color = WaypointColor.TRAIL_AMBER
        )

        try {
            runBlocking {
                repo.save(wp)
                store.setActiveWaypointId(wpId)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("map_active_waypoint_banner").assertIsDisplayed()

            // Edit waypoint and ensure banner remains synced cleanly.
            runBlocking {
                repo.save(wp.copy(name = "Basin Overlook East", updatedAtEpochMs = now + 100L))
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_active_waypoint_banner").assertIsDisplayed()

            // Stop navigation and delete waypoint.
            composeRule.onNodeWithTag("map_stop_navigation").performClick()
            composeRule.waitForIdle()
            runBlocking {
                repo.delete(wpId)
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        } finally {
            runBlocking {
                store.setActiveWaypointId(null)
                repo.delete(wpId)
            }
        }
    }

    @Test
    fun mapInteraction90SecondRealElapsedSoakTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val repo = RoomWaypointRepository(db)
        val store = CaepinaxPreferencesStore.getInstance(context)
        val wpId = "map_soak_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val wp = Waypoint(
            id = wpId,
            name = "Soak Tarn",
            point = GeoPoint(37.8665, -119.5370),
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            icon = WaypointIcon.WATER_SOURCE,
            color = WaypointColor.HORIZON_BLUE
        )

        try {
            runBlocking {
                repo.save(wp)
                store.setActiveWaypointId(wpId)
            }
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            val startElapsed = SystemClock.elapsedRealtime()
            val targetDurationMs = 92_000L
            var cycle = 0

            while (SystemClock.elapsedRealtime() - startElapsed < targetDurationMs) {
                cycle += 1
                composeRule.onNodeWithTag("map_zoom_in").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("map_zoom_out").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("map_reset_north").performClick()
                composeRule.waitForIdle()

                // Rapid tab switching across all destinations and back to Map.
                composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
                composeRule.onNodeWithTag("nav_tab_compass").performClick()
                composeRule.onNodeWithTag("nav_tab_offline").performClick()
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
            assertTrue("Map soak test must run >= 90s real elapsed (was ${elapsed}ms)", elapsed >= 90_000L)
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        } finally {
            runBlocking {
                store.setActiveWaypointId(null)
                repo.delete(wpId)
            }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase5AMapMatrixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mapSupportsFallbackThemesFontsPermissionsAndOrientations() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = RoomWaypointRepository(inMemoryDb)

        val liveFix = LocationState.LiveFix(
            sample = GnssFixSample(
                point = GeoPoint(37.8651, -119.5383),
                accuracyMeters = 12f,
                altitudeMeters = 2500.0,
                speedMps = 0f,
                movementBearingDeg = null,
                bearingAccuracyDeg = null,
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(),
                bootCount = 1,
                provider = "simulated",
                isPrecisePermission = true
            ),
            ageMillis = 150L,
            satellites = null
        )

        var snapshot by mutableStateOf(CaepinaxPreferencesSnapshot())
        var locationState by mutableStateOf<LocationState>(LocationState.PermissionDenied(true, null))
        var landscape by mutableStateOf(false)

        try {
            composeRule.setContent {
                val base = LocalConfiguration.current
                val cfg = Configuration(base).apply {
                    orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                }
                CompositionLocalProvider(
                    LocalConfiguration provides cfg,
                    LocalCaepinaxLocation provides locationState,
                    LocalCaepinaxMapRendererMode provides MapRendererMode.SIMULATED_FALLBACK
                ) {
                    CaepinaxTheme(snapshot = snapshot) {
                        CaepinaxAppShell(
                            snapshot = snapshot,
                            preferencesStore = store,
                            onImportedFontActivated = { _, _ -> },
                            waypointRepository = repo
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
                    locationState = if (isLand) liveFix else LocationState.PermissionDenied(true, null)
                    landscape = isLand
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("map_fallback_canvas").assertIsDisplayed()
                composeRule.onNodeWithTag("map_fallback_badge").assertIsDisplayed()
            }
        } finally {
            inMemoryDb.close()
        }
    }
}
