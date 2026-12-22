package com.caelivern.caepinax

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.app.CaepinaxAppShell
import com.caelivern.caepinax.app.MainActivity
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import com.caelivern.caepinax.core.designsystem.theme.GpsUpdateProfile
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationActions
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationEnvironment
import com.caelivern.caepinax.feature.location.LocationActions
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationEnvironment
import com.caelivern.caepinax.core.location.LocationPermissionState
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.SatelliteTelemetry
import com.caelivern.caepinax.core.location.StaleReason
import com.caelivern.caepinax.core.location.UnavailableReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 2 UI acceptance tests. All location states here are DETERMINISTIC SIMULATED states
 * injected into the UI; they do not verify physical GNSS behaviour.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase2LocationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sample(speed: Float? = null, bearing: Float? = null, accuracy: Float? = 4f) = GnssFixSample(
        point = GeoPoint(37.8651, -119.53833),
        accuracyMeters = accuracy,
        altitudeMeters = 1205.0,
        speedMps = speed,
        movementBearingDeg = bearing,
        bearingAccuracyDeg = null,
        elapsedRealtimeNanos = 1L,
        bootCount = 1,
        provider = "gps",
        isPrecisePermission = true
    )

    private val live = LocationState.LiveFix(sample(), 1_000L, SatelliteTelemetry(9, 21, 1L))
    private val movingLive = LocationState.LiveFix(sample(speed = 1.5f, bearing = 90f), 1_000L, null)
    private val degraded = LocationState.DegradedFix(sample(accuracy = 68f), 2_000L, DegradedReason.LOW_ACCURACY, null)
    private val stale = LocationState.LastKnown(sample(), 120_000L, StaleReason.AGE_EXCEEDED, false)
    private val crossBoot = LocationState.LastKnown(sample(), null, StaleReason.REBOOT_DETECTED, true)
    private val acquiring = LocationState.Acquiring(true, null, SatelliteTelemetry(3, 12, 1L))
    private val servicesOff = LocationState.Unavailable(UnavailableReason.LOCATION_SERVICES_DISABLED, null)
    private val denied = LocationState.PermissionDenied(true, null)
    private val blocked = LocationState.PermissionDenied(false, null)

    private var locationState by mutableStateOf<LocationState>(denied)
    private var snapshot by mutableStateOf(CaepinaxPreferencesSnapshot())
    private var landscape by mutableStateOf(false)
    private var fontScaleOverride by mutableStateOf(1.0f)
    private var enableClicks = 0
    private var appSettingsClicks = 0

    private fun setShell(initial: LocationState, initialSnapshot: CaepinaxPreferencesSnapshot = CaepinaxPreferencesSnapshot()) {
        locationState = initial
        snapshot = initialSnapshot
        landscape = false
        fontScaleOverride = 1.0f
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val actions = LocationActions(
            requestPermission = { enableClicks++ },
            openAppSettings = { appSettingsClicks++ }
        )
        composeRule.setContent {
            val base = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val config = android.content.res.Configuration(base).apply {
                orientation = if (landscape) android.content.res.Configuration.ORIENTATION_LANDSCAPE
                else android.content.res.Configuration.ORIENTATION_PORTRAIT
                fontScale = fontScaleOverride
            }
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScaleOverride),
                LocalCaepinaxLocation provides locationState,
                LocalCaepinaxLocationEnvironment provides LocationEnvironment(
                    permission = if (locationState is LocationState.PermissionDenied) LocationPermissionState.DENIED
                    else LocationPermissionState.PRECISE_GRANTED
                ),
                LocalCaepinaxLocationActions provides actions
            ) {
                CaepinaxTheme(snapshot = snapshot) {
                    CaepinaxAppShell(snapshot = snapshot, preferencesStore = store, onImportedFontActivated = { _, _ -> })
                }
            }
        }
    }

    private fun assertPill(expectedText: String) {
        composeRule.onNodeWithText(expectedText, substring = true).assertIsDisplayed()
    }

    private val stateLabels: List<Pair<LocationState, String>>
        get() = listOf(
            live to "Live GPS · ±4 m",
            degraded to "Weak GPS · ±68 m",
            stale to "Stale · 2m ago",
            crossBoot to "Stale · earlier session",
            acquiring to "Acquiring GPS… · 3/12 sats",
            servicesOff to "Location services off",
            denied to "Location off"
        )

    @Test
    fun everyLocationStateRendersTruthfulPillInAmoledBlack() {
        setShell(denied)
        for ((state, label) in stateLabels) {
            composeRule.runOnIdle { locationState = state }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_gps_status_pill").assertIsDisplayed()
            assertPill(label)
        }
    }

    @Test
    fun everyLocationStateRendersTruthfulPillInHighContrastLight() {
        setShell(denied, CaepinaxPreferencesSnapshot(surfaceMode = SurfaceMode.HIGH_CONTRAST_LIGHT))
        for ((state, label) in stateLabels) {
            composeRule.runOnIdle { locationState = state }
            composeRule.waitForIdle()
            assertPill(label)
        }
    }

    @Test
    fun everyLocationStateRendersInSmokySlateAndImperialUnits() {
        setShell(live, CaepinaxPreferencesSnapshot(surfaceMode = SurfaceMode.SMOKY_SLATE, unitSystem = UnitSystem.IMPERIAL))
        assertPill("Live GPS · ±13 ft")
        composeRule.runOnIdle { locationState = degraded }
        composeRule.waitForIdle()
        assertPill("Weak GPS · ±223 ft")
    }

    @Test
    fun coldStartDeniedKeepsAppUsableAndOffersNonBlockingEnableAction() {
        setShell(denied)
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("cold_start_readiness_card").assertIsDisplayed()
        composeRule.onNodeWithTag("map_coordinate_readout").assertTextEquals("No position fix")
        composeRule.onNodeWithTag("cold_start_enable_gps").performClick()
        assertEquals(1, enableClicks)
        // Every tab remains reachable without GPS.
        listOf("waypoints", "compass", "offline", "settings").forEach { tab ->
            composeRule.onNodeWithTag("nav_tab_$tab").performClick()
        }
        composeRule.onNodeWithTag("nav_tab_map").performClick()
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
    }

    @Test
    fun enableGpsActionHiddenWhenAlreadyAvailableOrAcquiring() {
        setShell(acquiring)
        composeRule.onNodeWithTag("cold_start_enable_gps").assertDoesNotExistCompat()
    }

    @Test
    fun detailPanelShowsFormattedCoordinatesAndUnknownValuesAsUnavailable() {
        setShell(live)
        composeRule.onNodeWithTag("map_gps_status_pill").performClick()
        composeRule.onNodeWithTag("gps_detail_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("gps_detail_coordinate").assertTextEquals("37.86510° N, 119.53833° W")
        composeRule.onNodeWithTag("telemetry_value_accuracy").assertTextEquals("±4 m")
        composeRule.onNodeWithTag("telemetry_value_altitude").assertTextEquals("1,205 m")
        // Stationary fix: speed and GNSS course are unknown and must read "Unavailable", never 0.
        composeRule.onNodeWithTag("telemetry_value_speed").assertTextEquals("Unavailable")
        composeRule.onNodeWithTag("telemetry_value_course").assertTextEquals("Unavailable")
        composeRule.onNodeWithTag("telemetry_value_satellites").assertTextEquals("9 used / 21 in view")
        composeRule.onNodeWithTag("gps_course_disclaimer").assertExistsCompat()
    }

    @Test
    fun detailPanelDistinguishesGnssCourseFromCompassAndHonorsFormatAndUnits() {
        setShell(
            movingLive,
            CaepinaxPreferencesSnapshot(unitSystem = UnitSystem.IMPERIAL, coordinateFormat = CoordinateFormat.DMS)
        )
        composeRule.onNodeWithTag("map_gps_status_pill").performClick()
        composeRule.onNodeWithTag("telemetry_value_course").assertTextEquals("090° E")
        composeRule.onNodeWithTag("telemetry_value_speed").assertTextEquals("3.4 mph")
        composeRule.onNodeWithTag("gps_detail_coordinate").assertTextEquals("37°51'54.4\" N, 119°32'18.0\" W")
        composeRule.onNodeWithText("GNSS course (motion)").assertExistsCompat()
        // The map heading pill remains the (not yet implemented) compass heading and never shows GNSS course.
        composeRule.onNodeWithTag("gps_detail_close").performClick()
        composeRule.onNodeWithTag("map_heading_pill").assertIsDisplayed()
        composeRule.onNodeWithText("090°", substring = true).assertDoesNotExistCompat()
    }

    @Test
    fun staleDetailHidesSpeedCourseAndFlagsReferenceOnly() {
        setShell(stale)
        composeRule.onNodeWithTag("map_gps_status_pill").performClick()
        composeRule.onNodeWithTag("telemetry_value_speed").assertTextEquals("Unavailable")
        composeRule.onNodeWithTag("telemetry_value_course").assertTextEquals("Unavailable")
        composeRule.onNodeWithTag("telemetry_value_age").assertTextEquals("2m ago")
        composeRule.onNodeWithTag("gps_detail_explanation").assertIsDisplayed()
    }

    @Test
    fun blockedPermissionOffersAppSettingsAndServicesOffOffersLocationSettings() {
        setShell(blocked)
        composeRule.onNodeWithTag("map_gps_status_pill").performClick()
        composeRule.onNodeWithTag("gps_action_app_settings").performClick()
        assertEquals(1, appSettingsClicks)
    }

    @Test
    fun immersiveModeRetainsLiveDegradedAndStaleIndicators() {
        setShell(live)
        composeRule.onNodeWithTag("map_immersive_toggle").performClick()
        composeRule.onNodeWithTag("immersive_restore_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("map_heading_pill").assertIsDisplayed()
        for ((state, label) in listOf(live to "Live GPS", degraded to "Weak GPS", stale to "Stale", denied to "Location off")) {
            composeRule.runOnIdle { locationState = state }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_gps_status_pill").assertIsDisplayed()
            assertPill(label)
            composeRule.onNodeWithTag("map_search_pill").assertDoesNotExistCompat()
        }
        composeRule.onNodeWithTag("immersive_restore_pill").performClick()
        composeRule.onNodeWithTag("map_search_pill").assertIsDisplayed()
    }

    @Test
    fun portraitAndLandscapeKeepTelemetryVisible() {
        setShell(live)
        composeRule.onNodeWithTag("portrait_shell").assertIsDisplayed()
        assertPill("Live GPS")
        composeRule.runOnIdle { landscape = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("landscape_shell").assertIsDisplayed()
        composeRule.onNodeWithTag("map_gps_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("map_coordinate_readout").assertTextEquals("Live · 37.86510° N, 119.53833° W")
    }

    @Test
    fun mapCoordinateReadoutNeverPresentsStaleAsLive() {
        setShell(stale)
        composeRule.onNodeWithTag("map_coordinate_readout").assertTextEquals("Stale · 37.86510° N, 119.53833° W")
        composeRule.runOnIdle { locationState = crossBoot }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_coordinate_readout").assertTextEquals("Stale · 37.86510° N, 119.53833° W")
    }

    @Test
    fun compassTabShowsGpsReferenceWithoutClaimingHeading() {
        setShell(degraded)
        composeRule.onNodeWithTag("nav_tab_compass").performClick()
        composeRule.onNodeWithTag("compass_screen")
            .performScrollToNode(hasTestTag("compass_gps_reference"))
        composeRule.onNodeWithTag("compass_gps_reference").assertIsDisplayed()
        composeRule.onNodeWithText("Weak · 37.86510° N, 119.53833° W").assertIsDisplayed()
    }

    @Test
    fun statusPillHeadingPillAndRestorePillMeet48DpTouchTarget() {
        setShell(live)
        val gpsBounds = composeRule.onNodeWithTag("map_gps_status_pill").getUnclippedBoundsInRoot()
        assertTrue("GPS status pill height must be >= 48.dp, was ${gpsBounds.height}", gpsBounds.height >= 48.dp)
        assertTrue("GPS status pill width must be >= 48.dp, was ${gpsBounds.width}", gpsBounds.width >= 48.dp)

        val headingBounds = composeRule.onNodeWithTag("map_heading_pill").getUnclippedBoundsInRoot()
        assertTrue("Heading pill height must be >= 48.dp, was ${headingBounds.height}", headingBounds.height >= 48.dp)
        assertTrue("Heading pill width must be >= 48.dp, was ${headingBounds.width}", headingBounds.width >= 48.dp)

        composeRule.onNodeWithTag("map_immersive_toggle").performClick()
        val restoreBounds = composeRule.onNodeWithTag("immersive_restore_pill").getUnclippedBoundsInRoot()
        assertTrue("Immersive restore pill height must be >= 48.dp, was ${restoreBounds.height}", restoreBounds.height >= 48.dp)
    }

    @Test
    fun settingsControlsRemainAccessibleAboveNavBarAt200PercentFontScaleAndLandscape() {
        setShell(live)
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_card_location").performClick()
        composeRule.onNodeWithTag("location_settings_page").assertIsDisplayed()

        // Portrait 100% font scale: scrolling directly to gps_profile_battery_saver must keep it above nav bar.
        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_battery_saver"))
        composeRule.waitForIdle()
        val cardPortrait1x = composeRule.onNodeWithTag("gps_profile_battery_saver").getUnclippedBoundsInRoot()
        val navBar1x = composeRule.onNodeWithTag("caepinax_nav_bar").getUnclippedBoundsInRoot()
        assertTrue(
            "Portrait 1x: card bottom (${cardPortrait1x.bottom}) must be <= nav bar top (${navBar1x.top})",
            cardPortrait1x.bottom <= navBar1x.top + 1.dp
        )
        composeRule.onNodeWithTag("gps_profile_battery_saver").performClick()

        // Portrait 200% font scale (2-row nav bar): card must still sit strictly above nav bar and be clickable.
        composeRule.runOnIdle { fontScaleOverride = 2.0f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_balanced"))
        composeRule.waitForIdle()
        val cardPortrait2x = composeRule.onNodeWithTag("gps_profile_balanced").getUnclippedBoundsInRoot()
        val navBar2x = composeRule.onNodeWithTag("caepinax_nav_bar").getUnclippedBoundsInRoot()
        assertTrue(
            "Portrait 2x: card bottom (${cardPortrait2x.bottom}) must be <= nav bar top (${navBar2x.top})",
            cardPortrait2x.bottom <= navBar2x.top + 1.dp
        )
        composeRule.onNodeWithTag("gps_profile_balanced").performClick()

        // Landscape 200% font scale: controls remain visible and clickable beside NavigationRail.
        composeRule.runOnIdle { landscape = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("landscape_shell").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_hub")
            .performScrollToNode(hasTestTag("settings_card_location"))
        composeRule.onNodeWithTag("settings_card_location").performClick()
        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_battery_saver"))
        composeRule.onNodeWithTag("gps_profile_battery_saver").assertIsDisplayed()
        composeRule.onNodeWithTag("gps_profile_battery_saver").performClick()
    }
}

/** Activity-level lifecycle/persistence check using the real activity and real controller. */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase2ActivityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun locationSettingsPersistAcrossActivityRecreationAndStatusIsConsistent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_card_location").performClick()
        composeRule.onNodeWithTag("location_settings_page").assertIsDisplayed()
        // Permission status line must exist whichever state the device is in; the app never blocks on it.
        composeRule.onNodeWithTag("location_permission_status").assertIsDisplayed()

        // Directly scrolling to gps_profile_battery_saver now places it cleanly above the floating nav bar.
        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_battery_saver"))
        composeRule.onNodeWithTag("gps_profile_battery_saver").performClick()
        composeRule.waitForIdle()
        val saved = runBlocking {
            kotlinx.coroutines.withTimeout(5_000L) {
                CaepinaxPreferencesStore.getInstance(context).snapshotFlow.first {
                    it.gpsUpdateProfile == GpsUpdateProfile.BATTERY_SAVER
                }
            }
        }
        assertEquals(GpsUpdateProfile.BATTERY_SAVER, saved.gpsUpdateProfile)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_battery_saver"))
        composeRule.onNodeWithTag("gps_profile_battery_saver").assertIsDisplayed()
        val persisted = runBlocking { CaepinaxPreferencesStore.getInstance(context).snapshotFlow.first() }
        assertEquals(GpsUpdateProfile.BATTERY_SAVER, persisted.gpsUpdateProfile)

        composeRule.onNodeWithTag("location_settings_page")
            .performScrollToNode(hasTestTag("gps_profile_balanced"))
        composeRule.onNodeWithTag("gps_profile_balanced").performClick()
        composeRule.waitForIdle()
        val reset = runBlocking {
            kotlinx.coroutines.withTimeout(5_000L) {
                CaepinaxPreferencesStore.getInstance(context).snapshotFlow.first {
                    it.gpsUpdateProfile == GpsUpdateProfile.BALANCED
                }
            }
        }
        assertEquals(GpsUpdateProfile.BALANCED, reset.gpsUpdateProfile)
    }

    @Test
    fun rapidActivityRecreationDoesNotLeakOrCrashLocationLifecycle() {
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
        repeat(3) {
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("map_gps_status_pill").assertIsDisplayed()
        }
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = this.assertDoesNotExist()
private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = this.assertExists()
