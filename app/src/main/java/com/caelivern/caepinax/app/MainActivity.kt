package com.caelivern.caepinax.app

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caelivern.caepinax.R
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.typography.FontVault
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialSurface = CaepinaxPreferencesStore.readSplashSurfaceMode(this)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setTheme(resolveStartingSplashTheme(initialSurface))
        }

        installSplashScreen()
        super.onCreate(savedInstanceState)

        applySystemBars(initialSurface)

        val preferencesStore = CaepinaxPreferencesStore.getInstance(applicationContext)
        val fontVault = FontVault(File(applicationContext.noBackupFilesDir, "typefaces-v1"))

        setContent {
            val snapshot by preferencesStore.snapshotFlow.collectAsStateWithLifecycle(
                initialValue = CaepinaxPreferencesSnapshot(surfaceMode = initialSurface)
            )

            var activeImportedFont by remember { mutableStateOf<FontFamily?>(null) }

            LaunchedEffect(snapshot.surfaceMode) {
                applySystemBars(snapshot.surfaceMode)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    splashScreen.setSplashScreenTheme(resolveStartingSplashTheme(snapshot.surfaceMode))
                }
            }

            LaunchedEffect(snapshot.fontId) {
                if (snapshot.fontId.startsWith(CaepinaxPreferencesStore.IMPORTED_FONT_PREFIX)) {
                    val resolved = fontVault.resolve(snapshot.fontId, verifyIntegrity = true)
                    activeImportedFont = resolved
                    if (resolved == null) {
                        preferencesStore.setFontId("SYSTEM")
                    }
                } else {
                    activeImportedFont = null
                }
            }

            CaepinaxTheme(
                snapshot = snapshot,
                activeImportedFont = activeImportedFont,
                fontVault = fontVault
            ) {
                CaepinaxAppShell(
                    snapshot = snapshot,
                    preferencesStore = preferencesStore,
                    onImportedFontActivated = { _, family ->
                        activeImportedFont = family
                    }
                )
            }
        }
    }

    private fun applySystemBars(surfaceMode: SurfaceMode) {
        val barStyle = if (surfaceMode.isLight) {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
    }

    private fun resolveStartingSplashTheme(surfaceMode: SurfaceMode): Int = when (surfaceMode) {
        SurfaceMode.AMOLED_BLACK -> R.style.Theme_Caepinax_Starting_Black
        SurfaceMode.SMOKY_SLATE -> R.style.Theme_Caepinax_Starting_Smoky
        SurfaceMode.HIGH_CONTRAST_LIGHT -> R.style.Theme_Caepinax_Starting_Light
    }
}
