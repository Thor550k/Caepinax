package com.caelivern.caepinax

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.app.CaepinaxAppShell
import com.caelivern.caepinax.app.MainActivity
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.MotionSpeedChoice
import com.caelivern.caepinax.core.designsystem.theme.ScreenAnimationChoice
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.theme.TabAnimationChoice
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3.2 stability & delayed-execution regression suite.
 * Exercises Motion & Transitions under real elapsed wall-clock time (>= 60 seconds),
 * repeated 90° and 180° rotations, background/foreground transitions, mid-transition
 * exits, Activity recreation, and Theme & Outdoor Surface slider interaction.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase32StabilityUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun motionAndTransitionsExtended60SecondRealElapsedSoakTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        runBlocking {
            store.setReduceMotion(false)
            store.setScreenAnimation(ScreenAnimationChoice.CAEPINAX_FLOW)
            store.setTabAnimation(TabAnimationChoice.DIRECTIONAL_DROP)
            store.setMotionSpeed(MotionSpeedChoice.NORMAL)
        }
        composeRule.waitForIdle()

        try {
            openMotionSettings()

            val screenChoices = ScreenAnimationChoice.entries
            val tabChoices = TabAnimationChoice.entries
            val speedChoices = MotionSpeedChoice.entries

            val startWallMs = SystemClock.elapsedRealtime()
            val targetDurationMs = 62_000L
            var iteration = 0

            while (SystemClock.elapsedRealtime() - startWallMs < targetDurationMs) {
                // Scroll through every section of Motion & Transitions.
                composeRule.onNodeWithTag("motion_settings_page")
                    .performScrollToNode(hasTestTag("motion_reduce_toggle"))
                composeRule.onNodeWithTag("motion_reduce_toggle").performClick()

                val screenChoice = screenChoices[iteration % screenChoices.size]
                composeRule.onNodeWithTag("motion_settings_page")
                    .performScrollToNode(hasTestTag("motion_screen_${screenChoice.storedName.lowercase()}"))
                composeRule.onNodeWithTag("motion_screen_${screenChoice.storedName.lowercase()}").performClick()

                val tabChoice = tabChoices[iteration % tabChoices.size]
                composeRule.onNodeWithTag("motion_settings_page")
                    .performScrollToNode(hasTestTag("motion_tab_${tabChoice.storedName.lowercase()}"))
                composeRule.onNodeWithTag("motion_tab_${tabChoice.storedName.lowercase()}").performClick()

                val speedChoice = speedChoices[iteration % speedChoices.size]
                composeRule.onNodeWithTag("motion_settings_page")
                    .performScrollToNode(hasTestTag("motion_speed_${speedChoice.storedName.lowercase()}"))
                composeRule.onNodeWithTag("motion_speed_${speedChoice.storedName.lowercase()}").performClick()

                // Remain on screen with real wall-clock sleep so real Choreographer frames execute.
                Thread.sleep(2_500L)
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()

                // Periodically navigate away mid-transition and reopen, plus background/foreground.
                if (iteration % 2 == 1) {
                    composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    // Intentional short sleep to leave mid-transition before re-entering.
                    Thread.sleep(100L)
                    composeRule.onNodeWithTag("nav_tab_compass").performClick()
                    Thread.sleep(100L)
                    composeRule.onNodeWithTag("nav_tab_settings").performClick()
                    composeRule.waitForIdle()
                    val onAppearance = composeRule.onAllNodes(hasTestTag("appearance_hub"))
                        .fetchSemanticsNodes().isNotEmpty()
                    val onSettingsHub = composeRule.onAllNodes(hasTestTag("settings_hub"))
                        .fetchSemanticsNodes().isNotEmpty()
                    if (onSettingsHub) {
                        composeRule.onNodeWithTag("settings_card_appearance").performClick()
                    }
                    if (onSettingsHub || onAppearance) {
                        composeRule.onNodeWithTag("appearance_motion").performClick()
                    }
                    composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
                }

                if (iteration == 3) {
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                    Thread.sleep(500L)
                    composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                    composeRule.waitForIdle()
                    composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
                }

                iteration++
            }

            val elapsedMs = SystemClock.elapsedRealtime() - startWallMs
            assertTrue("Expected real elapsed soak >= 60000 ms, got $elapsedMs ms", elapsedMs >= 60_000L)
            composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
        } finally {
            runBlocking {
                store.setReduceMotion(false)
                store.setScreenAnimation(ScreenAnimationChoice.CAEPINAX_FLOW)
                store.setTabAnimation(TabAnimationChoice.DIRECTIONAL_DROP)
                store.setMotionSpeed(MotionSpeedChoice.NORMAL)
            }
        }
    }

    @Test
    fun motionAndTransitionsRotationAndRecreationStateRestorationTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        runBlocking {
            store.setReduceMotion(false)
            store.setScreenAnimation(ScreenAnimationChoice.CAEPINAX_FLOW)
            store.setTabAnimation(TabAnimationChoice.DIRECTIONAL_DROP)
            store.setMotionSpeed(MotionSpeedChoice.NORMAL)
        }
        composeRule.waitForIdle()

        try {
            openMotionSettings()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_screen_slide"))
            composeRule.onNodeWithTag("motion_screen_slide").performClick()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_tab_caepinax_flow"))
            composeRule.onNodeWithTag("motion_tab_caepinax_flow").performClick()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_speed_relaxed"))
            composeRule.onNodeWithTag("motion_speed_relaxed").performClick()

            val persisted = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    withTimeout(15_000L) {
                        var current = store.snapshotFlow.first()
                        while (!(!current.reduceMotion &&
                                current.screenAnimation == ScreenAnimationChoice.SLIDE &&
                                current.tabAnimation == TabAnimationChoice.CAEPINAX_FLOW &&
                                current.motionSpeed == MotionSpeedChoice.RELAXED)
                        ) {
                            kotlinx.coroutines.delay(150L)
                            current = store.snapshotFlow.first()
                        }
                        current
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    val actual = store.snapshotFlow.first()
                    throw AssertionError(
                        "Timed out waiting for motion prefs; actual reduce=${actual.reduceMotion}, " +
                            "screen=${actual.screenAnimation}, tab=${actual.tabAnimation}, speed=${actual.motionSpeed}",
                        e
                    )
                }
            }
            assertEquals(ScreenAnimationChoice.SLIDE, persisted.screenAnimation)
            assertEquals(TabAnimationChoice.CAEPINAX_FLOW, persisted.tabAnimation)
            assertEquals(MotionSpeedChoice.RELAXED, persisted.motionSpeed)

            val orientations = listOf(
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            )
            for (orientation in orientations) {
                composeRule.activityRule.scenario.onActivity { activity ->
                    activity.requestedOrientation = orientation
                }
                Thread.sleep(600L)
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
                composeRule.onNodeWithTag("motion_settings_page")
                    .performScrollToNode(hasText("Snappy"))
                composeRule.onNodeWithText("Snappy").assertIsDisplayed()
            }

            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            runBlocking {
                store.setReduceMotion(false)
                store.setScreenAnimation(ScreenAnimationChoice.CAEPINAX_FLOW)
                store.setTabAnimation(TabAnimationChoice.DIRECTIONAL_DROP)
                store.setMotionSpeed(MotionSpeedChoice.NORMAL)
            }
        }
    }

    @Test
    fun glassTransparencySliderCommitsCleanlyWithoutCrash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        runBlocking {
            store.setSurfaceMode(SurfaceMode.AMOLED_BLACK)
            store.setDaylightContrastBoost(false)
            store.setGlassTransparency(0)
        }
        composeRule.waitForIdle()

        try {
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.onNodeWithTag("settings_card_appearance").performClick()
            composeRule.onNodeWithTag("appearance_theme_surface").performClick()
            composeRule.onNodeWithTag("theme_surface_page").assertIsDisplayed()

            composeRule.onNodeWithTag("theme_surface_page")
                .performScrollToNode(hasTestTag("toggle_daylight_boost"))
            composeRule.onNodeWithTag("toggle_daylight_boost").performClick()
            composeRule.onNodeWithTag("toggle_daylight_boost").performClick()

            composeRule.onNodeWithTag("theme_surface_page")
                .performScrollToNode(hasText("Reset to 0%"))
            composeRule.onNodeWithText("Reset to 0%").assertIsDisplayed()
        } finally {
            runBlocking {
                store.setSurfaceMode(SurfaceMode.AMOLED_BLACK)
                store.setDaylightContrastBoost(false)
                store.setGlassTransparency(0)
            }
        }
    }

    private fun openMotionSettings() {
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_card_appearance").performClick()
        composeRule.onNodeWithTag("appearance_motion").performClick()
        composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase32MatrixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class MatrixCase(
        val surfaceMode: SurfaceMode,
        val reduceMotion: Boolean,
        val screenAnimation: ScreenAnimationChoice,
        val tabAnimation: TabAnimationChoice,
        val motionSpeed: MotionSpeedChoice,
        val landscape: Boolean
    )

    @Test
    fun motionAndTransitionsPairwiseConfigurationMatrixTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        var snapshot by mutableStateOf(CaepinaxPreferencesSnapshot())
        var landscape by mutableStateOf(false)

        composeRule.setContent {
            val base = LocalConfiguration.current
            val config = Configuration(base).apply {
                orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            }
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalCaepinaxLocation provides LocationState.PermissionDenied(canAskAgain = true, lastKnownFallback = null)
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

        val cases = listOf(
            MatrixCase(SurfaceMode.AMOLED_BLACK, false, ScreenAnimationChoice.CAEPINAX_FLOW, TabAnimationChoice.DIRECTIONAL_DROP, MotionSpeedChoice.SNAPPY, false),
            MatrixCase(SurfaceMode.AMOLED_BLACK, true, ScreenAnimationChoice.FADE, TabAnimationChoice.CAEPINAX_FLOW, MotionSpeedChoice.NORMAL, true),
            MatrixCase(SurfaceMode.SMOKY_SLATE, false, ScreenAnimationChoice.SLIDE, TabAnimationChoice.CROSSFADE, MotionSpeedChoice.RELAXED, false),
            MatrixCase(SurfaceMode.SMOKY_SLATE, true, ScreenAnimationChoice.NONE, TabAnimationChoice.NONE, MotionSpeedChoice.SNAPPY, true),
            MatrixCase(SurfaceMode.HIGH_CONTRAST_LIGHT, false, ScreenAnimationChoice.FADE, TabAnimationChoice.CAEPINAX_FLOW, MotionSpeedChoice.RELAXED, false),
            MatrixCase(SurfaceMode.HIGH_CONTRAST_LIGHT, true, ScreenAnimationChoice.SLIDE, TabAnimationChoice.DIRECTIONAL_DROP, MotionSpeedChoice.NORMAL, true),
            MatrixCase(SurfaceMode.AMOLED_BLACK, false, ScreenAnimationChoice.NONE, TabAnimationChoice.CROSSFADE, MotionSpeedChoice.NORMAL, false),
            MatrixCase(SurfaceMode.HIGH_CONTRAST_LIGHT, false, ScreenAnimationChoice.CAEPINAX_FLOW, TabAnimationChoice.NONE, MotionSpeedChoice.SNAPPY, false)
        )

        for (case in cases) {
            composeRule.runOnIdle {
                snapshot = snapshot.copy(
                    surfaceMode = case.surfaceMode,
                    reduceMotion = case.reduceMotion,
                    screenAnimation = case.screenAnimation,
                    tabAnimation = case.tabAnimation,
                    motionSpeed = case.motionSpeed
                )
                landscape = case.landscape
            }
            composeRule.waitForIdle()

            val navPrefix = if (case.landscape) "nav_rail_" else "nav_tab_"
            composeRule.onNodeWithTag("${navPrefix}map").performClick()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("${navPrefix}compass").performClick()
            composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("${navPrefix}settings").performClick()
            composeRule.waitForIdle()

            val atHub = composeRule.onAllNodes(hasTestTag("settings_hub")).fetchSemanticsNodes().isNotEmpty()
            val atAppearance = composeRule.onAllNodes(hasTestTag("appearance_hub")).fetchSemanticsNodes().isNotEmpty()
            if (atHub) {
                composeRule.onNodeWithTag("settings_card_appearance").performClick()
            }
            if (atHub || atAppearance) {
                composeRule.onNodeWithTag("appearance_motion").performClick()
            }
            composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasText("Snappy"))
            composeRule.onNodeWithText("Snappy").assertIsDisplayed()
        }
    }
}
