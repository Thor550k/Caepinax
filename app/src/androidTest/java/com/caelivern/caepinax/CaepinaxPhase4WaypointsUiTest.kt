package com.caelivern.caepinax

import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.BuiltInFont
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.orientation.CompassHeadingSample
import com.caelivern.caepinax.core.orientation.CompassSensorSource
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.CompassUnavailableReason
import com.caelivern.caepinax.core.orientation.SensorAccuracyLevel
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Phase 4E instrumented qualification tests for personal waypoints, direct waypoint
 * navigation, rotation/recreation state preservation, and 60-second real-elapsed soak stability.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase4WaypointsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun waypointCrudDuplicateFavoriteCollectionAndUndoSurviveRestart() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val repo = RoomWaypointRepository(db)
        val store = CaepinaxPreferencesStore.getInstance(context)
        val createdIds = mutableListOf<String>()

        try {
            // Ensure clean Waypoints tab entry.
            composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
            composeRule.onNodeWithTag("waypoints_screen").assertIsDisplayed()

            // 1. Manual waypoint creation via dialog.
            composeRule.onNodeWithTag("wp_add_manual").performClick()
            composeRule.onNodeWithTag("wp_editor_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("wp_input_coords").performTextInput("37.86510, -119.53833")
            composeRule.onNodeWithTag("wp_input_name").performTextInput("Ridge Camp")
            composeRule.onNodeWithTag("wp_input_collection").performScrollTo().performTextInput("Sierra")
            composeRule.onNodeWithTag("wp_editor_save").performScrollTo().performClick()

            val ridgeCamp = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    withTimeout(10_000L) {
                        repo.observeWaypoints().first { list -> list.any { it.name == "Ridge Camp" } }
                    }.first { it.name == "Ridge Camp" }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    val all = repo.observeWaypoints().first().map { it.name }
                    throw AssertionError("Step 1 save timed out; existing=$all", e)
                }
            }
            createdIds += ridgeCamp.id

            // 2. Rapid duplicate-named inserts (distinct UUIDs).
            val dupName1 = runBlocking {
                val now = System.currentTimeMillis()
                repo.save(
                    Waypoint(
                        id = UUID.randomUUID().toString(),
                        name = "Trailhead",
                        point = GeoPoint(37.745, -119.533),
                        provenance = WaypointProvenance.MANUAL_ENTRY,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                        icon = WaypointIcon.TRAILHEAD
                    )
                )
            }
            val dupName2 = runBlocking {
                val now = System.currentTimeMillis()
                repo.save(
                    Waypoint(
                        id = UUID.randomUUID().toString(),
                        name = "Trailhead",
                        point = GeoPoint(37.752, -119.541),
                        provenance = WaypointProvenance.MANUAL_ENTRY,
                        createdAtEpochMs = now + 1,
                        updatedAtEpochMs = now + 1,
                        icon = WaypointIcon.TRAILHEAD
                    )
                )
            }
            createdIds += listOf(dupName1.id, dupName2.id)
            assertTrue("Duplicate-named waypoints must have distinct IDs", dupName1.id != dupName2.id)

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_card_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_card_${ridgeCamp.id}").assertIsDisplayed()

            // 3. Edit Ridge Camp -> Ridge Camp North.
            composeRule.onNodeWithTag("wp_edit_${ridgeCamp.id}").performClick()
            composeRule.onNodeWithTag("wp_editor_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("wp_input_name").performScrollTo().performTextClearance()
            composeRule.onNodeWithTag("wp_input_name").performTextInput("Ridge Camp North")
            composeRule.onNodeWithTag("wp_editor_save").performScrollTo().performClick()

            val renamed = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                withTimeout(10_000L) {
                    repo.observeWaypoint(ridgeCamp.id).first { it?.name == "Ridge Camp North" }
                }
            }
            assertNotNull(renamed)

            // 4. Duplicate Ridge Camp North.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_dup_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_dup_${ridgeCamp.id}").performClick()

            val duplicated = runBlocking {
                withTimeout(5_000L) {
                    repo.observeWaypoints().first { list -> list.any { it.name == "Ridge Camp North (Copy)" } }
                }.first { it.name == "Ridge Camp North (Copy)" }
            }
            createdIds += duplicated.id

            // 5. Toggle favorite and verify collection/favorites/search filtering.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_fav_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_fav_${ridgeCamp.id}").performClick()
            runBlocking {
                withTimeout(5_000L) {
                    repo.observeWaypoint(ridgeCamp.id).first { it?.isFavorite == true }
                }
            }

            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_filter_favorites"))
            composeRule.onNodeWithTag("wp_filter_favorites").performClick()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_card_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_card_${ridgeCamp.id}").assertIsDisplayed()

            // Clear favorites filter and filter by collection.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_filter_favorites"))
            composeRule.onNodeWithTag("wp_filter_favorites").performClick()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_collection_sierra"))
            composeRule.onNodeWithTag("wp_collection_sierra").performClick()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_card_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_card_${ridgeCamp.id}").assertIsDisplayed()

            // Search for non-existent query -> Clear Filters.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_search_input"))
            composeRule.onNodeWithTag("wp_search_input").performTextInput("zzzz_no_match")
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasText("No Matching Waypoints"))
            composeRule.onNodeWithText("Clear Filters").performClick()

            // 6. Delete with confirmation dialog -> Undo banner -> Restore.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_del_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_del_${ridgeCamp.id}").performClick()
            composeRule.onNodeWithTag("wp_delete_confirm_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("wp_delete_confirm").performClick()

            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_undo_banner"))
            composeRule.onNodeWithTag("wp_undo_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("wp_undo_button").performClick()

            val restored = runBlocking {
                withTimeout(5_000L) {
                    repo.observeWaypoint(ridgeCamp.id).first { it != null }
                }
            }
            assertEquals("Ridge Camp North", restored?.name)

            // 7. Activity recreation preserves Room waypoint persistence.
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_card_${ridgeCamp.id}"))
            composeRule.onNodeWithTag("wp_card_${ridgeCamp.id}").assertIsDisplayed()
        } finally {
            runBlocking {
                createdIds.forEach { repo.delete(it) }
                store.setActiveWaypointId(null)
            }
        }
    }

    @Test
    fun activeWaypointDirectNavigationRotationsAndRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val repo = RoomWaypointRepository(db)
        val store = CaepinaxPreferencesStore.getInstance(context)
        val now = System.currentTimeMillis()
        val target = Waypoint(
            id = "nav_test_${UUID.randomUUID()}",
            name = "Summit Beacon",
            point = GeoPoint(37.7749, -122.4194),
            altitudeMeters = 280.0,
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            color = WaypointColor.TRAIL_AMBER,
            icon = WaypointIcon.LANDMARK
        )

        runBlocking {
            repo.save(target)
            store.setActiveWaypointId(null)
        }

        try {
            composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_nav_${target.id}"))
            composeRule.onNodeWithTag("wp_nav_${target.id}").performClick()

            // Verify Compass tab shows active waypoint card and honest straight-line disclaimer.
            composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("compass_screen")
                .performScrollToNode(hasTestTag("compass_active_waypoint_card"))
            composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()
            composeRule.onNodeWithText("Summit Beacon").assertIsDisplayed()

            // Verify Map tab shows floating active waypoint banner.
            composeRule.onNodeWithTag("nav_tab_map").performClick()
            composeRule.onNodeWithTag("map_active_waypoint_banner").assertIsDisplayed()

            // Return to Compass and rotate across LANDSCAPE -> REVERSE_LANDSCAPE -> PORTRAIT.
            composeRule.onNodeWithTag("nav_tab_compass").performClick()
            composeRule.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("compass_screen")
                .performScrollToNode(hasTestTag("compass_active_waypoint_card"))
            composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()

            composeRule.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()

            composeRule.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()

            // Recreate activity and confirm active destination persists.
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("compass_screen")
                .performScrollToNode(hasTestTag("compass_active_waypoint_card"))
            composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()

            // Stop navigation and verify activeWaypointId cleared.
            composeRule.onNodeWithTag("compass_stop_navigation").performClick()
            runBlocking {
                withTimeout(5_000L) {
                    store.snapshotFlow.first { it.activeWaypointId == null }
                }
            }
            val cleared = runBlocking { store.snapshotFlow.first().activeWaypointId }
            assertNull(cleared)
        } finally {
            composeRule.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            runBlocking {
                store.setActiveWaypointId(null)
                repo.delete(target.id)
            }
        }
    }

    @Test
    fun waypointManagementAndNavigation60SecondRealElapsedSoakTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val repo = RoomWaypointRepository(db)
        val store = CaepinaxPreferencesStore.getInstance(context)
        val createdIds = mutableListOf<String>()

        try {
            val startElapsed = SystemClock.elapsedRealtime()
            val targetDurationMs = 62_000L
            var cycle = 0

            val seed = runBlocking {
                val now = System.currentTimeMillis()
                repo.save(
                    Waypoint(
                        id = "soak_seed_${UUID.randomUUID()}",
                        name = "Soak Camp",
                        point = GeoPoint(37.8651, -119.5383),
                        provenance = WaypointProvenance.MANUAL_ENTRY,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                        collection = "Soak",
                        icon = WaypointIcon.CAMPSITE
                    )
                )
            }
            createdIds += seed.id

            composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
            composeRule.onNodeWithTag("waypoints_screen").assertIsDisplayed()

            // Activate destination once to exercise live navigation UI across soak cycles.
            composeRule.onNodeWithTag("waypoints_screen")
                .performScrollToNode(hasTestTag("wp_nav_${seed.id}"))
            composeRule.onNodeWithTag("wp_nav_${seed.id}").performClick()

            while (SystemClock.elapsedRealtime() - startElapsed < targetDurationMs) {
                cycle += 1

                // Cycle Compass -> Map -> Waypoints
                composeRule.onNodeWithTag("nav_tab_compass").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("nav_tab_map").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
                composeRule.waitForIdle()

                // Toggle favorite and update search/clear inside Waypoints.
                if (cycle % 2 == 1) {
                    composeRule.onNodeWithTag("waypoints_screen")
                        .performScrollToNode(hasTestTag("wp_fav_${seed.id}"))
                    composeRule.onNodeWithTag("wp_fav_${seed.id}").performClick()
                } else {
                    composeRule.onNodeWithTag("waypoints_screen")
                        .performScrollToNode(hasTestTag("wp_search_input"))
                    composeRule.onNodeWithTag("wp_search_input").performTextInput("Soak")
                    composeRule.waitForIdle()
                    composeRule.onNodeWithTag("wp_search_input").performTextClearance()
                }

                // Exercise background/foreground lifecycle transition periodically.
                if (cycle % 3 == 0) {
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                    composeRule.waitForIdle()
                }

                // Every 4th cycle, delete and undo the seed waypoint (re-inserting cleanly).
                if (cycle % 4 == 0) {
                    runBlocking {
                        val removed = repo.delete(seed.id)
                        if (removed != null) repo.restore(removed)
                    }
                    composeRule.waitForIdle()
                }
            }

            val totalElapsed = SystemClock.elapsedRealtime() - startElapsed
            assertTrue("Soak test must run at least 60s real elapsed time (was ${totalElapsed}ms)", totalElapsed >= 60_000L)
            composeRule.onNodeWithTag("waypoints_screen").assertIsDisplayed()
        } finally {
            runBlocking {
                store.setActiveWaypointId(null)
                createdIds.forEach { repo.delete(it) }
            }
        }
    }
}

/**
 * Hermetic matrix test verifying waypoint navigation rendering across all surface themes,
 * fonts, location trust states (including arrival proximity), and unavailable compass hardware.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase4WaypointsMatrixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun waypointNavigationWorksAcrossThemesFontsLocationAndCompassStates() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = RoomWaypointRepository(inMemoryDb)
        val target = Waypoint(
            id = "matrix_wp_1",
            name = "Matrix Overlook",
            point = GeoPoint(37.7749, -122.4194),
            altitudeMeters = 120.0,
            provenance = WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = 1000L,
            updatedAtEpochMs = 1000L,
            color = WaypointColor.HORIZON_BLUE,
            icon = WaypointIcon.SHELTER
        )

        runBlocking {
            repo.save(target)
            store.setActiveWaypointId(target.id)
        }

        val liveAtTarget = LocationState.LiveFix(
            sample = GnssFixSample(
                point = GeoPoint(37.77492, -122.41941),
                accuracyMeters = 4f,
                altitudeMeters = 115.0,
                speedMps = 0f,
                movementBearingDeg = null,
                bearingAccuracyDeg = null,
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(),
                bootCount = 1,
                provider = "simulated",
                isPrecisePermission = true
            ),
            ageMillis = 200L,
            satellites = null
        )
        val approximateFix = LocationState.DegradedFix(
            sample = GnssFixSample(
                point = GeoPoint(37.7755, -122.4200),
                accuracyMeters = 85f,
                altitudeMeters = null,
                speedMps = null,
                movementBearingDeg = null,
                bearingAccuracyDeg = null,
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(),
                bootCount = 1,
                provider = "simulated",
                isPrecisePermission = false
            ),
            ageMillis = 400L,
            reason = DegradedReason.APPROXIMATE_PERMISSION_ONLY,
            satellites = null
        )
        val reliableCompass = CompassState.Reliable(
            sample = CompassHeadingSample(
                magneticHeadingDeg = 45f,
                trueHeadingDeg = null,
                declinationDeg = null,
                declinationFromLiveFix = false,
                pitchDeg = 0f,
                rollDeg = 0f,
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(),
                source = CompassSensorSource.ROTATION_VECTOR,
                accuracy = SensorAccuracyLevel.HIGH,
                magneticField = null,
                isSimulated = true
            ),
            ageMillis = 120L
        )

        var snapshot by mutableStateOf(
            CaepinaxPreferencesSnapshot(
                activeWaypointId = target.id,
                arrivalProximityMeters = 25
            )
        )
        var locationState by mutableStateOf<LocationState>(
            LocationState.PermissionDenied(canAskAgain = true, lastKnownFallback = null)
        )
        var compassState by mutableStateOf<CompassState>(reliableCompass)

        try {
            composeRule.setContent {
                CompositionLocalProvider(
                    LocalCaepinaxLocation provides locationState,
                    LocalCaepinaxCompass provides compassState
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

            // Visit Compass tab and verify active waypoint card across themes, fonts, and states.
            composeRule.onNodeWithTag("nav_tab_compass").performClick()

            val states: List<Triple<SurfaceMode, BuiltInFont, Pair<LocationState, CompassState>>> = listOf(
                Triple(SurfaceMode.AMOLED_BLACK, BuiltInFont.INTER, LocationState.PermissionDenied(true, null) to reliableCompass),
                Triple(SurfaceMode.SMOKY_SLATE, BuiltInFont.MONOSPACE, approximateFix to reliableCompass),
                Triple(SurfaceMode.HIGH_CONTRAST_LIGHT, BuiltInFont.INTER, liveAtTarget to reliableCompass),
                Triple(SurfaceMode.AMOLED_BLACK, BuiltInFont.MONOSPACE, liveAtTarget to CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER))
            )

            for ((mode, font, sensors) in states) {
                composeRule.runOnIdle {
                    snapshot = snapshot.copy(surfaceMode = mode, fontId = font.storedName)
                    locationState = sensors.first
                    compassState = sensors.second
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("compass_screen")
                    .performScrollToNode(hasTestTag("compass_active_waypoint_card"))
                composeRule.onNodeWithTag("compass_active_waypoint_card").assertIsDisplayed()
                if (sensors.first is LocationState.LiveFix) {
                    composeRule.onNodeWithTag("compass_arrival_badge").assertIsDisplayed()
                }
            }
        } finally {
            runBlocking { store.setActiveWaypointId(null) }
            inMemoryDb.close()
        }
    }
}
