package com.caelivern.caepinax

import android.content.res.Configuration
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3.1 regression tests for the Motion & Transitions duplicate-LazyColumn-key crash
 * (IllegalArgumentException: Key "CAEPINAX_FLOW" was already used) and application-wide
 * navigation smoke coverage across every tab and settings sub-page.
 */
@RunWith(AndroidJUnit4::class)
class CaepinaxPhase31RegressionUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun openingMotionAndTransitionsPageDoesNotCrashAndPersistsChoices() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)

        // Ensure a known baseline before toggling Reduce Motion (which is a toggle, not idempotent).
        runBlocking {
            store.setReduceMotion(false)
            store.setScreenAnimation(ScreenAnimationChoice.CAEPINAX_FLOW)
            store.setTabAnimation(TabAnimationChoice.DIRECTIONAL_DROP)
            store.setMotionSpeed(MotionSpeedChoice.NORMAL)
        }
        composeRule.waitForIdle()

        try {
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.onNodeWithTag("settings_card_appearance").performClick()
            composeRule.onNodeWithTag("appearance_motion").performClick()
            composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()

            // Scrolling through Screen Transitions, Tab Transitions, and Motion Speed forces composition
            // of both ScreenAnimationChoice.CAEPINAX_FLOW/NONE and TabAnimationChoice.CAEPINAX_FLOW/NONE.
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasText("Tab Transitions", ignoreCase = true))
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasText("Motion Speed", ignoreCase = true))
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasText("Snappy"))

            // Select options in each section and verify persistence across Activity recreation.
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_reduce_toggle"))
            composeRule.onNodeWithTag("motion_reduce_toggle").performClick()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_screen_fade"))
            composeRule.onNodeWithTag("motion_screen_fade").performClick()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_tab_crossfade"))
            composeRule.onNodeWithTag("motion_tab_crossfade").performClick()

            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasTestTag("motion_speed_snappy"))
            composeRule.onNodeWithTag("motion_speed_snappy").performClick()

            val saved = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    withTimeout(15_000L) {
                        var current = store.snapshotFlow.first()
                        while (!(current.reduceMotion &&
                                current.screenAnimation == ScreenAnimationChoice.FADE &&
                                current.tabAnimation == TabAnimationChoice.CROSSFADE &&
                                current.motionSpeed == MotionSpeedChoice.SNAPPY)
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
            assertEquals(ScreenAnimationChoice.FADE, saved.screenAnimation)
            assertEquals(TabAnimationChoice.CROSSFADE, saved.tabAnimation)
            assertEquals(MotionSpeedChoice.SNAPPY, saved.motionSpeed)

            // Activity recreation preserves both navigation destination and Motion preferences without crashing.
            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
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
    fun motionAndTransitionsAccessibleFromCompassTabWithoutCrash() {
        composeRule.onNodeWithTag("nav_tab_compass").performClick()
        composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_card_appearance").performClick()
        composeRule.onNodeWithTag("appearance_motion").performClick()
        composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()

        composeRule.onNodeWithTag("motion_settings_page")
            .performScrollToNode(hasText("Snappy"))
        composeRule.onNodeWithText("Snappy").assertIsDisplayed()
    }

    @Test
    fun applicationWideNavigationSmokeVisitsEveryTabAndSettingsSubPage() {
        // Primary tab cycling (including rapid repeated navigation).
        val tabs = listOf("waypoints", "compass", "offline", "settings", "map")
        repeat(2) {
            tabs.forEach { tab ->
                composeRule.onNodeWithTag("nav_tab_$tab").performClick()
            }
        }
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()

        // Open Settings hub and visit every category and Appearance sub-page.
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()

        // Appearance + all 4 Appearance sub-pages
        composeRule.onNodeWithTag("settings_card_appearance").performClick()
        composeRule.onNodeWithTag("appearance_hub").assertIsDisplayed()

        val appearanceSubPages = listOf(
            "appearance_theme_surface" to "theme_surface_page",
            "appearance_accent" to "accent_color_page",
            "appearance_motion" to "motion_settings_page",
            "appearance_presets" to "appearance_presets_page"
        )
        for ((entryTag, pageTag) in appearanceSubPages) {
            composeRule.onNodeWithTag("appearance_hub").performScrollToNode(hasTestTag(entryTag))
            composeRule.onNodeWithTag(entryTag).performClick()
            composeRule.onNodeWithTag(pageTag).assertIsDisplayed()
            if (pageTag == "motion_settings_page") {
                composeRule.onNodeWithTag(pageTag).performScrollToNode(hasText("Snappy"))
            }
            composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("appearance_hub").assertIsDisplayed()
        }

        // Back to Settings hub
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()

        // Remaining 6 Settings sub-pages
        val settingsSubPages = listOf(
            "settings_card_typography" to "typography_settings_page",
            "settings_card_units" to "units_settings_page",
            "settings_card_location" to "location_settings_page",
            "settings_card_offline_storage" to "offline_storage_settings_page",
            "settings_card_privacy" to "privacy_settings_page",
            "settings_card_about" to "about_settings_page"
        )
        for ((entryTag, pageTag) in settingsSubPages) {
            composeRule.onNodeWithTag("settings_hub").performScrollToNode(hasTestTag(entryTag))
            composeRule.onNodeWithTag(entryTag).performClick()
            composeRule.onNodeWithTag(pageTag).assertIsDisplayed()
            composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()
        }

        // Backgrounding and foregrounding lifecycle cycle + activity recreation
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase31ShellSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun motionTransitionsAndNavigationWorkAcrossAllThemesReducedMotionAndOrientations() {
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

        val combos = listOf(
            Triple(SurfaceMode.AMOLED_BLACK, false, false),
            Triple(SurfaceMode.SMOKY_SLATE, true, false),
            Triple(SurfaceMode.HIGH_CONTRAST_LIGHT, false, false),
            Triple(SurfaceMode.AMOLED_BLACK, true, true),
            Triple(SurfaceMode.HIGH_CONTRAST_LIGHT, true, true)
        )

        for ((mode, reduceMotion, isLand) in combos) {
            composeRule.runOnIdle {
                snapshot = snapshot.copy(surfaceMode = mode, reduceMotion = reduceMotion)
                landscape = isLand
            }
            composeRule.waitForIdle()

            val navPrefix = if (isLand) "nav_rail_" else "nav_tab_"
            composeRule.onNodeWithTag("${navPrefix}map").performClick()
            composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("${navPrefix}compass").performClick()
            composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("${navPrefix}settings").performClick()
            composeRule.waitForIdle()
            val atHub = composeRule.onAllNodes(hasTestTag("settings_hub")).fetchSemanticsNodes().isNotEmpty()
            if (atHub) {
                composeRule.onNodeWithTag("settings_card_appearance").performClick()
                composeRule.onNodeWithTag("appearance_motion").performClick()
            }
            composeRule.onNodeWithTag("motion_settings_page").assertIsDisplayed()
            composeRule.onNodeWithTag("motion_settings_page")
                .performScrollToNode(hasText("Snappy"))
            composeRule.onNodeWithText("Snappy").assertIsDisplayed()
        }
    }
}
