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
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.location.UnavailableReason
import com.caelivern.caepinax.core.offline.LocalOfflineRegionRepository
import com.caelivern.caepinax.core.trails.data.RoomTrailRepository
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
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
class CaepinaxPhase6ATrailLifecycleUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeClock(var elapsedNs: Long = 10_000_000_000L) : MonotonicClock {
        override fun elapsedRealtimeNanos(): Long = elapsedNs
        override fun currentBootCount(): Int = 1
    }

    private fun liveFix(lat: Double, lon: Double, elapsedNs: Long, acc: Float = 5f) = LocationState.LiveFix(
        sample = GnssFixSample(
            point = GeoPoint(lat, lon),
            accuracyMeters = acc,
            altitudeMeters = 1000.0,
            speedMps = 1.4f,
            movementBearingDeg = 0f,
            bearingAccuracyDeg = 4f,
            elapsedRealtimeNanos = elapsedNs,
            bootCount = 1,
            provider = "gps",
            isPrecisePermission = true
        ),
        ageMillis = 0L,
        satellites = null
    )

    @Test
    fun trailRecordingPauseResumeSegmentSplitRejectsDegradedAndDeletes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val db = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val wpRepo = RoomWaypointRepository(db)
        val trailRepo = RoomTrailRepository(db)
        val regionRepo = LocalOfflineRegionRepository(context.cacheDir)
        val clock = FakeClock()

        var locationState by mutableStateOf<LocationState>(
            LocationState.Unavailable(UnavailableReason.COLD_START_NO_FIX, null)
        )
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
                    LocalCaepinaxLocation provides locationState,
                    LocalCaepinaxMapRendererMode provides MapRendererMode.SIMULATED_FALLBACK
                ) {
                    CaepinaxTheme(snapshot = snapshot) {
                        CaepinaxAppShell(
                            snapshot = snapshot,
                            preferencesStore = store,
                            onImportedFontActivated = { _, _ -> },
                            waypointRepository = wpRepo,
                            offlineRegionRepository = regionRepo,
                            trailRepository = trailRepo,
                            monotonicClock = clock
                        )
                    }
                }
            }

            // Never auto-records when idle.
            composeRule.runOnIdle {
                locationState = liveFix(37.0, -122.0, clock.elapsedNs)
            }
            composeRule.waitForIdle()
            assertEquals(0, runBlocking(Dispatchers.IO) { trailRepo.observeSessions().first().size })

            // Open trail panel & explicitly start recording.
            composeRule.onNodeWithTag("map_trails_button").performClick()
            composeRule.onNodeWithTag("trails_panel_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("trail_name_input").performScrollTo().performTextInput("Ridge Test")
            composeRule.onNodeWithTag("trail_start_button").performScrollTo().performClick()

            // Wait for first point (already live)
            composeRule.waitUntil(5_000L) {
                runBlocking(Dispatchers.IO) {
                    trailRepo.observeSessions().first().firstOrNull()?.pointCount == 1
                }
            }

            // Move 111m north (valid LiveFix -> point 2, segment 1)
            clock.elapsedNs += 5_000_000_000L
            composeRule.runOnIdle { locationState = liveFix(37.001, -122.0, clock.elapsedNs) }
            composeRule.waitUntil(5_000L) {
                runBlocking(Dispatchers.IO) {
                    trailRepo.observeSessions().first().firstOrNull()?.pointCount == 2
                }
            }

            // Inject degraded fix -> rejected, still 2 points
            clock.elapsedNs += 2_000_000_000L
            composeRule.runOnIdle {
                locationState = LocationState.DegradedFix(
                    liveFix(37.010, -122.0, clock.elapsedNs, acc = 90f).sample,
                    0L,
                    DegradedReason.LOW_ACCURACY,
                    null
                )
            }
            composeRule.waitForIdle()
            assertEquals(2, runBlocking(Dispatchers.IO) { trailRepo.observeSessions().first().first().pointCount })

            // Pause, move while paused, resume -> new segment (point 3, segment 2)
            composeRule.onNodeWithTag("trail_pause_button").performScrollTo().performClick()
            clock.elapsedNs += 5_000_000_000L
            composeRule.runOnIdle { locationState = liveFix(37.050, -122.0, clock.elapsedNs) }
            composeRule.waitForIdle()
            assertEquals(2, runBlocking(Dispatchers.IO) { trailRepo.observeSessions().first().first().pointCount })

            composeRule.onNodeWithTag("trail_resume_button").performScrollTo().performClick()
            clock.elapsedNs += 3_000_000_000L
            composeRule.runOnIdle { locationState = liveFix(37.060, -122.0, clock.elapsedNs) }
            composeRule.waitUntil(5_000L) {
                runBlocking(Dispatchers.IO) {
                    val s = trailRepo.observeSessions().first().firstOrNull()
                    s?.pointCount == 3 && s.segmentCount == 2
                }
            }

            // Stop & save -> verify in History tab across themes/orientation
            composeRule.onNodeWithTag("trail_stop_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("trails_tab_history").performClick()
            composeRule.onNodeWithText("Ridge Test").assertIsDisplayed()

            val savedId = runBlocking(Dispatchers.IO) { trailRepo.observeSessions().first().first().id }

            // Theme & orientation matrix sanity
            composeRule.runOnIdle {
                snapshot = snapshot.copy(surfaceMode = SurfaceMode.HIGH_CONTRAST_LIGHT, fontId = BuiltInFont.INTER.storedName)
                landscape = true
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("trail_history_card_$savedId").assertIsDisplayed()

            // Confirm delete removes trail
            composeRule.onNodeWithTag("trail_delete_$savedId").performClick()
            composeRule.onNodeWithTag("trail_delete_confirm_yes").performClick()
            composeRule.waitUntil(5_000L) {
                runBlocking(Dispatchers.IO) { trailRepo.observeSessions().first().isEmpty() }
            }
            composeRule.onNodeWithTag("trail_history_empty").assertIsDisplayed()
        } finally {
            db.close()
        }
    }

    @Test
    fun interruptedSessionShowsRecoveryWithoutAutoResuming() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val db = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val wpRepo = RoomWaypointRepository(db)
        val trailRepo = RoomTrailRepository(db)
        val regionRepo = LocalOfflineRegionRepository(context.cacheDir)

        runBlocking(Dispatchers.IO) {
            trailRepo.createSession(
                TrailSession(
                    id = "orphaned-1",
                    name = "Interrupted Loop",
                    status = TrailSessionStatus.RECORDING,
                    startedAtEpochMs = 1000L,
                    updatedAtEpochMs = 2000L,
                    pointCount = 4,
                    segmentCount = 1
                )
            )
        }

        try {
            composeRule.setContent {
                CompositionLocalProvider(
                    LocalCaepinaxLocation provides LocationState.PermissionDenied(true, null),
                    LocalCaepinaxMapRendererMode provides MapRendererMode.SIMULATED_FALLBACK
                ) {
                    CaepinaxTheme(snapshot = CaepinaxPreferencesSnapshot()) {
                        CaepinaxAppShell(
                            snapshot = CaepinaxPreferencesSnapshot(),
                            preferencesStore = store,
                            onImportedFontActivated = { _, _ -> },
                            waypointRepository = wpRepo,
                            offlineRegionRepository = regionRepo,
                            trailRepository = trailRepo,
                            monotonicClock = FakeClock()
                        )
                    }
                }
            }

            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodes(hasTestTag("trail_interrupted_banner")).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("trail_interrupted_banner").performClick()
            composeRule.onNodeWithTag("trail_recover_finish_orphaned-1").performScrollTo().performClick()

            val finalStatus = runBlocking(Dispatchers.IO) {
                withTimeout(5_000L) {
                    var s = trailRepo.getTrailDetail("orphaned-1")?.session?.status
                    while (s != TrailSessionStatus.COMPLETED) {
                        delay(100L)
                        s = trailRepo.getTrailDetail("orphaned-1")?.session?.status
                    }
                    s
                }
            }
            assertEquals(TrailSessionStatus.COMPLETED, finalStatus)
        } finally {
            db.close()
        }
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase6AMainActivityUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun backgroundAutoPausesAndExtended60SecondTrailAndMapSoakSucceeds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val trailRepo = RoomTrailRepository(CaepinaxDatabase.getInstance(context))
        val startElapsed = SystemClock.elapsedRealtime()
        var createdId: String? = null

        try {
            composeRule.onNodeWithTag("nav_tab_map").performClick()
            composeRule.waitUntil(15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            // Start recording (works calmly without GPS permission; zero fabricated points)
            composeRule.onNodeWithTag("map_trails_button").performClick()
            composeRule.onNodeWithTag("trail_name_input").performScrollTo().performTextInput("Soak Trail")
            composeRule.onNodeWithTag("trail_start_button").performScrollTo().performClick()

            createdId = runBlocking(Dispatchers.IO) {
                withTimeout(5_000L) {
                    var id = trailRepo.observeSessions().first().firstOrNull { it.name == "Soak Trail" }?.id
                    while (id == null) {
                        delay(100L)
                        id = trailRepo.observeSessions().first().firstOrNull { it.name == "Soak Trail" }?.id
                    }
                    id
                }
            }

            // Verify backgrounding auto-pauses and never silently resumes
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("trail_autopaused_notice").performScrollTo().assertIsDisplayed()
            val countWhenAutoPaused = runBlocking(Dispatchers.IO) { trailRepo.getTrailDetail(createdId)?.session?.pointCount }
            composeRule.onNodeWithTag("trails_panel_close").performClick()

            // Run >= 60s real-elapsed soak cycling map interactions, tabs, and trail panel
            while (SystemClock.elapsedRealtime() - startElapsed < 62_000L) {
                composeRule.onNodeWithTag("map_zoom_in").performClick()
                composeRule.onNodeWithTag("map_zoom_out").performClick()
                composeRule.onNodeWithTag("map_reset_north").performClick()
                composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
                composeRule.onNodeWithTag("nav_tab_compass").performClick()
                composeRule.onNodeWithTag("nav_tab_offline").performClick()
                composeRule.onNodeWithTag("nav_tab_settings").performClick()
                composeRule.onNodeWithTag("nav_tab_map").performClick()
                composeRule.waitForIdle()
            }

            // Stop & verify zero points were recorded while auto-paused during the 60s+ soak
            composeRule.onNodeWithTag("map_trails_button").performClick()
            composeRule.onNodeWithTag("trail_stop_button").performScrollTo().performClick()
            val saved = runBlocking(Dispatchers.IO) {
                withTimeout(5_000L) {
                    var s = trailRepo.getTrailDetail(createdId)?.session
                    while (s?.status != TrailSessionStatus.COMPLETED) {
                        delay(100L)
                        s = trailRepo.getTrailDetail(createdId)?.session
                    }
                    s
                }
            }
            assertEquals(countWhenAutoPaused, saved?.pointCount)
            assertEquals(TrailSessionStatus.COMPLETED, saved?.status)
            assertTrue(SystemClock.elapsedRealtime() - startElapsed >= 60_000L)
        } finally {
            if (createdId != null) {
                runBlocking(Dispatchers.IO) { trailRepo.deleteTrail(createdId) }
            }
        }
    }
}
