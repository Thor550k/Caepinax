package com.caelivern.caepinax

import android.content.pm.PackageManager
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontFamily
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.caelivern.caepinax.app.MainActivity
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaepinaxPhase1AcceptanceUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun manifestDeclaresOnlyApprovedForegroundLocationPermissionsAndNoNetworkAccess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        // AndroidX Core automatically merges the app's own internal non-exported receiver signature permission.
        val internalReceiverPerm = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        val declared = pkgInfo.requestedPermissions
            ?.toList()
            .orEmpty()
            .filterNot { it == internalReceiverPerm }
            .toSet()
        // Phase 2 allowlist: foreground location ONLY.
        assertEquals(
            setOf(
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION"
            ),
            declared
        )
        assertTrue(!declared.contains("android.permission.INTERNET"))
        assertTrue(!declared.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertTrue(!declared.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))
    }

    @Test
    fun coldStartLaunchesDirectlyToMapAndNavigatesAllFiveTabs() {
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_waypoints").performClick()
        composeRule.onNodeWithTag("waypoints_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_compass").performClick()
        composeRule.onNodeWithTag("compass_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_offline").performClick()
        composeRule.onNodeWithTag("offline_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_hub").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_map").performClick()
        composeRule.onNodeWithTag("map_screen").assertIsDisplayed()
    }

    @Test
    fun immersiveMapModeRetainsEssentialIndicatorsAndRestoresCleanly() {
        composeRule.onNodeWithTag("map_immersive_toggle").performClick()

        // Essential GPS, heading, and explicit restore pill must remain visible
        composeRule.onNodeWithTag("map_gps_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("map_heading_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("immersive_restore_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("map_search_pill").assertDoesNotExist()

        // Tapping Show Controls restores full controls and nav bar
        composeRule.onNodeWithTag("immersive_restore_pill").performClick()
        composeRule.onNodeWithTag("map_search_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("caepinax_nav_bar").assertIsDisplayed()
    }

    @Test
    fun appearanceSettingsPersistAcrossActivityRecreation() {
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_card_appearance").performClick()
        composeRule.onNodeWithTag("appearance_theme_surface").performClick()
        composeRule.onNodeWithTag("surface_mode_high_contrast_light").performClick()
        composeRule.waitForIdle()

        // Recreate Activity (simulates restart / configuration recreation)
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        // Both DataStore persistence AND rememberSaveable navigation state survive recreation
        composeRule.onNodeWithTag("surface_mode_high_contrast_light").assertIsDisplayed()
        val persistedSnapshot = runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            CaepinaxPreferencesStore.getInstance(context).snapshotFlow.first()
        }
        assertEquals(
            com.caelivern.caepinax.core.designsystem.theme.SurfaceMode.HIGH_CONTRAST_LIGHT,
            persistedSnapshot.surfaceMode
        )

        // Reset back to default AMOLED Black so subsequent tests start cleanly
        composeRule.onNodeWithTag("surface_mode_amoled_black").performClick()
        composeRule.waitForIdle()
    }
}

@RunWith(AndroidJUnit4::class)
class SafeFontAndLayoutUiTest {

    @get:Rule
    val composeRule = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun safeFontScopeForcesDefaultFontWhenImportedFontIsActive() {
        var outsideTypographyFont: FontFamily? = null
        var insideTypographyFont: FontFamily? = null
        var insideLocalTextFont: FontFamily? = null

        val fakeImportedId = CaepinaxPreferencesStore.IMPORTED_FONT_PREFIX + "0".repeat(64)
        val snapshot = CaepinaxPreferencesSnapshot(
            fontId = fakeImportedId,
            importedFontNames = mapOf(fakeImportedId to "CustomTest")
        )

        composeRule.setContent {
            CaepinaxTheme(
                snapshot = snapshot,
                activeImportedFont = FontFamily.Cursive
            ) {
                outsideTypographyFont = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily
                Text("Outside", modifier = Modifier.testTag("outside"))
                SafeFontScope {
                    insideTypographyFont = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily
                    insideLocalTextFont = LocalTextStyle.current.fontFamily
                    Text("Inside Safe", modifier = Modifier.testTag("inside"))
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(FontFamily.Cursive, outsideTypographyFont)
        assertEquals(FontFamily.Default, insideTypographyFont)
        assertEquals(FontFamily.Default, insideLocalTextFont)
    }

    @Test
    fun adaptiveShellRendersFloatingNavBarInPortraitAndNavRailInLandscape() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = CaepinaxPreferencesStore.getInstance(context)
        val portraitConfig = android.content.res.Configuration(context.resources.configuration).apply {
            orientation = android.content.res.Configuration.ORIENTATION_PORTRAIT
        }
        val landscapeConfig = android.content.res.Configuration(context.resources.configuration).apply {
            orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }

        var useLandscape by androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            val activeConfig = if (useLandscape) landscapeConfig else portraitConfig
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalConfiguration provides activeConfig
            ) {
                CaepinaxTheme(snapshot = CaepinaxPreferencesSnapshot()) {
                    com.caelivern.caepinax.app.CaepinaxAppShell(
                        snapshot = CaepinaxPreferencesSnapshot(),
                        preferencesStore = store,
                        onImportedFontActivated = { _, _ -> }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("portrait_shell").assertIsDisplayed()
        composeRule.onNodeWithTag("caepinax_nav_bar").assertIsDisplayed()

        composeRule.runOnIdle { useLandscape = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("landscape_shell").assertIsDisplayed()
        composeRule.onNodeWithTag("caepinax_nav_rail").assertIsDisplayed()
    }
}
