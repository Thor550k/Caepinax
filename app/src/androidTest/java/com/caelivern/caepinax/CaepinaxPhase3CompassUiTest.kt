package com.caelivern.caepinax

import android.content.res.Configuration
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
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.orientation.CompassCalibrationReason
import com.caelivern.caepinax.core.orientation.CompassDegradedReason
import com.caelivern.caepinax.core.orientation.CompassHeadingSample
import com.caelivern.caepinax.core.orientation.CompassSensorSource
import com.caelivern.caepinax.core.orientation.CompassStaleReason
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.CompassUnavailableReason
import com.caelivern.caepinax.core.orientation.MagneticFieldReading
import com.caelivern.caepinax.core.orientation.SensorAccuracyLevel
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.compass.LocalCaepinaxHeadingPreference
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3 Compass UI and Branding acceptance tests.
 * All sensor states here are DETERMINISTIC SIMULATED states injected into Compose;
 * they do not verify physical magnetometer accuracy or real-world calibration.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase3CompassUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun simulatedSample(
        magDeg: Float = 42f,
        trueDeg: Float? = null,
        decl: Float? = null,
        accuracy: SensorAccuracyLevel = SensorAccuracyLevel.HIGH
    ) = CompassHeadingSample(
        magneticHeadingDeg = magDeg,
        trueHeadingDeg = trueDeg,
        declinationDeg = decl,
        declinationFromLiveFix = decl != null,
        pitchDeg = 3f,
        rollDeg = -1f,
        elapsedRealtimeNanos = 1_000_000_000L,
        source = CompassSensorSource.ROTATION_VECTOR,
        accuracy = accuracy,
        magneticField = MagneticFieldReading(48.2f, false),
        isSimulated = true
    )

    private var compassState by mutableStateOf<CompassState>(CompassState.Reliable(simulatedSample(), 50L))
    private var locationState by mutableStateOf<LocationState>(LocationState.PermissionDenied(true, null))
    private var snapshot by mutableStateOf(CaepinaxPreferencesSnapshot())
    private var landscape by mutableStateOf(false)
    private var fontScaleOverride by mutableStateOf(1.0f)

    private fun setShell(
        initialCompass: CompassState = CompassState.Reliable(simulatedSample(), 50L),
        initialLocation: LocationState = LocationState.PermissionDenied(true, null),
        initialSnapshot: CaepinaxPreferencesSnapshot = CaepinaxPreferencesSnapshot()
    ) {
        compassState = initialCompass
        locationState = initialLocation
        snapshot = initialSnapshot
        landscape = false
        fontScaleOverride = 1.0f
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        composeRule.setContent {
            val base = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val config = Configuration(base).apply {
                orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                fontScale = fontScaleOverride
            }
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density(baseDensity.density, fontScaleOverride),
                LocalCaepinaxLocation provides locationState,
                LocalCaepinaxCompass provides compassState,
                LocalCaepinaxHeadingPreference provides snapshot.headingReference
            ) {
                CaepinaxTheme(snapshot = snapshot) {
                    CaepinaxAppShell(
                        snapshot = snapshot,
                        preferencesStore = store,
                        onImportedFontActivated = { _, _ -> }
                    )
                }
            }
        }
    }

    @Test
    fun compassOperatesStandaloneWithoutGpsPermissionAcrossAllSixStates() {
        setShell(
            initialCompass = CompassState.Reliable(simulatedSample(magDeg = 42f), 40L),
            initialLocation = LocationState.PermissionDenied(true, null)
        )
        composeRule.onNodeWithTag("nav_tab_compass").performClick()
        composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("compass_heading_degrees").assertTextEquals("042°")
        composeRule.onNodeWithTag("compass_cardinal_direction").assertTextEquals("NE")
        composeRule.onNodeWithTag("compass_reference_badge").assertTextEquals("MAGNETIC NORTH")
        composeRule.onNodeWithTag("compass_simulated_notice").assertIsDisplayed()

        // Scroll to 4-way orientation breakdown: True North and GNSS Course must be explicitly unavailable
        composeRule.onNodeWithTag("compass_screen").performScrollToNode(hasTestTag("compass_orientation_breakdown"))
        composeRule.onNodeWithTag("orientation_value_true").assertTextEquals("Unavailable (requires position)")
        composeRule.onNodeWithTag("orientation_value_gps_course").assertTextEquals("Unavailable (stationary or no live GPS)")

        // Cycle through every remaining CompassState and verify truthful labels
        val states = listOf(
            CompassState.Initializing(CompassSensorSource.ROTATION_VECTOR) to "Initializing compass…",
            CompassState.Degraded(simulatedSample(accuracy = SensorAccuracyLevel.LOW), 40L, CompassDegradedReason.LOW_ACCURACY) to "Low accuracy",
            CompassState.CalibrationRequired(simulatedSample(accuracy = SensorAccuracyLevel.UNRELIABLE), 40L, CompassCalibrationReason.SENSOR_UNRELIABLE) to "Calibration needed",
            CompassState.Stale(simulatedSample(), 5_000L, CompassStaleReason.READING_EXPIRED) to "Stale",
            CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER) to "No magnetometer"
        )
        composeRule.onNodeWithTag("compass_screen").performScrollToNode(hasTestTag("compass_quality_pill"))
        for ((state, expectedLabel) in states) {
            composeRule.runOnIdle { compassState = state }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(expectedLabel, substring = true).assertIsDisplayed()
        }
        // Unavailable must never fabricate degrees
        composeRule.onNodeWithTag("compass_heading_degrees").assertTextEquals("---°")
    }

    @Test
    fun compassRendersCleanlyInAllSurfaceModesAndCalibrationAdvisoryDialog() {
        for (mode in listOf(SurfaceMode.AMOLED_BLACK, SurfaceMode.SMOKY_SLATE, SurfaceMode.HIGH_CONTRAST_LIGHT)) {
            if (mode == SurfaceMode.AMOLED_BLACK) {
                setShell(
                    initialCompass = CompassState.Degraded(simulatedSample(magDeg = 315f), 40L, CompassDegradedReason.MAGNETIC_INTERFERENCE),
                    initialSnapshot = CaepinaxPreferencesSnapshot(surfaceMode = mode, reduceMotion = true)
                )
                composeRule.onNodeWithTag("nav_tab_compass").performClick()
            } else {
                composeRule.runOnIdle {
                    snapshot = snapshot.copy(surfaceMode = mode)
                }
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag("compass_heading_degrees").assertTextEquals("315°")
            composeRule.onNodeWithTag("compass_cardinal_direction").assertTextEquals("NW")
        }

        // Open advisory calibration dialog and confirm non-guaranteeing language
        composeRule.onNodeWithTag("compass_quality_pill").performClick()
        composeRule.onNodeWithTag("compass_calibration_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("cannot be guaranteed", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compass_calibration_close").performClick()
    }

    @Test
    fun mapHudHeadingPillShowsLiveCompassHeadingAndMeetsTouchTargetInImmersiveMode() {
        val movingFix = LocationState.LiveFix(
            sample = GnssFixSample(
                point = GeoPoint(37.8651, -119.5383),
                accuracyMeters = 4f,
                altitudeMeters = 1205.0,
                speedMps = 2.0f,
                movementBearingDeg = 180f,
                bearingAccuracyDeg = null,
                elapsedRealtimeNanos = 1L,
                bootCount = 1,
                provider = "gps",
                isPrecisePermission = true
            ),
            ageMillis = 100L,
            satellites = null
        )
        setShell(
            initialCompass = CompassState.Reliable(simulatedSample(magDeg = 42f, trueDeg = 55f, decl = 13f), 40L),
            initialLocation = movingFix,
            initialSnapshot = CaepinaxPreferencesSnapshot(headingReference = HeadingReferencePreference.TRUE_NORTH)
        )
        composeRule.onNodeWithTag("map_heading_pill").assertIsDisplayed()
        composeRule.onNodeWithText("055°").assertIsDisplayed()
        composeRule.onNodeWithText("TRUE ▲").assertIsDisplayed()

        val bounds = composeRule.onNodeWithTag("map_heading_pill").getUnclippedBoundsInRoot()
        assertTrue("Map heading pill height >= 48.dp", bounds.height >= 48.dp)
        assertTrue("Map heading pill width >= 48.dp", bounds.width >= 48.dp)

        // Immersive mode retains live heading pill
        composeRule.onNodeWithTag("map_immersive_toggle").performClick()
        composeRule.onNodeWithTag("map_heading_pill").assertIsDisplayed()
        composeRule.onNodeWithText("055°").assertIsDisplayed()
    }

    @Test
    fun compassWorksAt200PercentFontScaleInPortraitAndLandscapeAndAboutShowsBrandEmblem() {
        setShell(
            initialCompass = CompassState.Reliable(simulatedSample(magDeg = 180f), 40L),
            initialSnapshot = CaepinaxPreferencesSnapshot(reduceMotion = true)
        )
        composeRule.onNodeWithTag("nav_tab_compass").performClick()
        composeRule.runOnIdle { fontScaleOverride = 2.0f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compass_heading_degrees").assertIsDisplayed()
        composeRule.onNodeWithTag("compass_screen").performScrollToNode(hasTestTag("compass_ref_magnetic"))
        val refBounds = composeRule.onNodeWithTag("compass_ref_magnetic").getUnclippedBoundsInRoot()
        val navBounds = composeRule.onNodeWithTag("caepinax_nav_bar").getUnclippedBoundsInRoot()
        assertTrue("Compass control must clear 2-row nav bar at 200% font scale", refBounds.bottom <= navBounds.top + 1.dp)

        composeRule.runOnIdle { landscape = true; fontScaleOverride = 1.0f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("landscape_shell").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_rail_settings").performClick()
        composeRule.onNodeWithTag("settings_hub").performScrollToNode(hasTestTag("settings_card_about"))
        composeRule.onNodeWithTag("settings_card_about").performClick()
        composeRule.onNodeWithTag("about_brand_emblem").assertIsDisplayed()
    }
}
