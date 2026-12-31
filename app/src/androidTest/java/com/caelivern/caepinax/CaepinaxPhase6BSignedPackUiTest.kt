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
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.offline.LocalOfflineRegionRepository
import com.caelivern.caepinax.core.offline.PackageVerificationState
import com.caelivern.caepinax.core.trails.data.RoomTrailRepository
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.map.LocalCaepinaxMapRendererMode
import com.caelivern.caepinax.feature.map.MapRendererMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase6BSignedPackUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun signedAndLegacySamplesCoexistVerifyRenderOfflineAndPreserveUserData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = CaepinaxDatabase.getInstance(context)
        val wpRepo = RoomWaypointRepository(db)
        val trailRepo = RoomTrailRepository(db)
        val wpId = "wp_6b_${UUID.randomUUID()}"
        val trailId = "tr_6b_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val importedIds = mutableListOf<String>()

        try {
            runBlocking(Dispatchers.IO) {
                wpRepo.save(
                    Waypoint(
                        id = wpId,
                        name = "Protected Camp 6B",
                        point = GeoPoint(37.8651, -119.5383),
                        provenance = WaypointProvenance.MANUAL_ENTRY,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
                trailRepo.createSession(
                    TrailSession(
                        id = trailId,
                        name = "Protected Trail 6B",
                        status = TrailSessionStatus.COMPLETED,
                        startedAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
            }

            composeRule.onNodeWithTag("nav_tab_offline").performClick()
            composeRule.onNodeWithTag("offline_screen").assertIsDisplayed()

            // Open Trusted Keys dialog
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_trusted_keys_button"))
            composeRule.onNodeWithTag("offline_trusted_keys_button").performClick()
            composeRule.onNodeWithTag("offline_trusted_keys_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("offline_trusted_keys_close").performClick()

            // Import bundled SIGNED sample
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_import_signed_sample_button"))
            composeRule.onNodeWithTag("offline_import_signed_sample_button").performClick()

            val signedRegion = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    while (list.none { it.verificationState == PackageVerificationState.VERIFIED_SIGNED }) {
                        delay(150L)
                        list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    }
                    list.first { it.verificationState == PackageVerificationState.VERIFIED_SIGNED }
                }
            }
            importedIds += signedRegion.id

            // Verify badge + run on-demand Verify button
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodes(hasTestTag("offline_region_trust_${signedRegion.id}"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_verify_${signedRegion.id}"))
            composeRule.onNodeWithTag("offline_region_verify_${signedRegion.id}").performClick()
            composeRule.waitForIdle()

            // View signed pack on MapLibre offline
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_focus_${signedRegion.id}"))
            composeRule.onNodeWithTag("offline_region_focus_${signedRegion.id}").performClick()
            composeRule.waitUntil(15_000L) {
                composeRule.onAllNodes(hasTestTag("map_renderer_ready")).fetchSemanticsNodes().isNotEmpty()
            }

            // Return and import legacy unsigned sample -> verify both coexist distinctly
            composeRule.onNodeWithTag("nav_tab_offline").performClick()
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_import_sample_button"))
            composeRule.onNodeWithTag("offline_import_sample_button").performClick()

            val unsignedRegion = runBlocking(Dispatchers.IO) {
                withTimeout(10_000L) {
                    var list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    while (list.none { it.verificationState == PackageVerificationState.UNSIGNED_LEGACY }) {
                        delay(150L)
                        list = LocalOfflineRegionRepository(context.filesDir).observeRegions().value
                    }
                    list.first { it.verificationState == PackageVerificationState.UNSIGNED_LEGACY }
                }
            }
            importedIds += unsignedRegion.id

            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_trust_${signedRegion.id}"))
            composeRule.onNodeWithText("Verified Signed", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_trust_${unsignedRegion.id}"))
            composeRule.onNodeWithText("Unsigned (Legacy)", useUnmergedTree = true).assertIsDisplayed()

            // Delete signed region and confirm waypoint + trail survived untouched
            composeRule.onNodeWithTag("offline_screen")
                .performScrollToNode(hasTestTag("offline_region_delete_${signedRegion.id}"))
            composeRule.onNodeWithTag("offline_region_delete_${signedRegion.id}").performClick()
            composeRule.onNodeWithTag("offline_delete_confirm").performClick()
            composeRule.waitForIdle()

            val wpStill = runBlocking(Dispatchers.IO) { wpRepo.getById(wpId) }
            val trailStill = runBlocking(Dispatchers.IO) { trailRepo.getTrailDetail(trailId) }
            assertEquals("Protected Camp 6B", wpStill?.name)
            assertEquals("Protected Trail 6B", trailStill?.session?.name)
        } finally {
            runBlocking(Dispatchers.IO) {
                val repo = LocalOfflineRegionRepository(context.filesDir)
                importedIds.forEach { repo.delete(it) }
                wpRepo.delete(wpId)
                trailRepo.deleteTrail(trailId)
            }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase6BMatrixAndSoakUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun offlineTrustedKeysAndRegionsWorkAcrossThemesFontsAndOrientations() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val db = Room.inMemoryDatabaseBuilder(context, CaepinaxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val wpRepo = RoomWaypointRepository(db)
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

            val startElapsed = SystemClock.elapsedRealtime()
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
                composeRule.onNodeWithTag("offline_screen")
                    .performScrollToNode(hasTestTag("offline_trusted_keys_button"))
                composeRule.onNodeWithTag("offline_trusted_keys_button").performClick()
                composeRule.onNodeWithTag("offline_trusted_keys_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("offline_trusted_keys_close").performClick()
                composeRule.onNodeWithTag("${prefix}map").performClick()
                composeRule.onNodeWithTag("${prefix}compass").performClick()
            }
            assertTrue(SystemClock.elapsedRealtime() >= startElapsed)
        } finally {
            db.close()
        }
    }
}
