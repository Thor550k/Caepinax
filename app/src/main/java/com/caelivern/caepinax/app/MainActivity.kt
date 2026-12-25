package com.caelivern.caepinax.app

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caelivern.caepinax.R
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SurfaceMode
import com.caelivern.caepinax.core.designsystem.typography.FontVault
import com.caelivern.caepinax.core.location.AndroidGnssLocationController
import com.caelivern.caepinax.core.location.LocationEvaluationConfig
import com.caelivern.caepinax.core.location.LocationPermissionState
import com.caelivern.caepinax.core.orientation.AndroidCompassController
import com.caelivern.caepinax.core.orientation.DisplayRotation
import com.caelivern.caepinax.core.waypoints.data.RoomWaypointRepository
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.feature.compass.LocalCaepinaxCompass
import com.caelivern.caepinax.feature.compass.LocalCaepinaxHeadingPreference
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationActions
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationEnvironment
import com.caelivern.caepinax.feature.location.LocationActions
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var locationController: AndroidGnssLocationController
    private lateinit var compassController: AndroidCompassController
    private var displayManager: DisplayManager? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit

        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == currentDisplayId()) {
                compassController.setDisplayRotation(currentDisplayRotation())
            }
        }
    }

    /** In-memory only: true after the OS reports the permission request can no longer be shown. */
    private var permissionRequestBlocked = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val anyGranted = results.values.any { it }
        permissionRequestBlocked = !anyGranted &&
            !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
        locationController.refreshEnvironment(canAskAgain = !permissionRequestBlocked)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialSurface = CaepinaxPreferencesStore.readSplashSurfaceMode(this)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setTheme(resolveStartingSplashTheme(initialSurface))
        }

        installSplashScreen()
        super.onCreate(savedInstanceState)

        applySystemBars(initialSurface)

        locationController = AndroidGnssLocationController(this)
        compassController = AndroidCompassController(this)
        displayManager = getSystemService(DISPLAY_SERVICE) as? DisplayManager
        compassController.setDisplayRotation(currentDisplayRotation())

        val preferencesStore = CaepinaxPreferencesStore.getInstance(applicationContext)
        val waypointRepository = RoomWaypointRepository(CaepinaxDatabase.getInstance(applicationContext))
        val fontVault = FontVault(File(applicationContext.noBackupFilesDir, "typefaces-v1"))
        val locationActions = LocationActions(
            requestPermission = { requestLocationPermission() },
            openAppSettings = { openAppSettings() },
            openLocationSettings = { openLocationSettings() }
        )

        setContent {
            val snapshot by preferencesStore.snapshotFlow.collectAsStateWithLifecycle(
                initialValue = CaepinaxPreferencesSnapshot(surfaceMode = initialSurface)
            )
            val locationState by locationController.state.collectAsStateWithLifecycle()
            val locationEnvironment by locationController.environment.collectAsStateWithLifecycle()
            val compassState by compassController.state.collectAsStateWithLifecycle()
            val configuration = LocalConfiguration.current

            var activeImportedFont by remember { mutableStateOf<FontFamily?>(null) }

            LaunchedEffect(locationState) {
                compassController.updateLocationReference(locationState)
            }

            LaunchedEffect(configuration.orientation) {
                compassController.setDisplayRotation(currentDisplayRotation())
            }

            LaunchedEffect(snapshot.gpsUpdateProfile, snapshot.accuracyThresholdMeters, snapshot.liveFreshnessTimeoutSeconds) {
                locationController.configure(
                    snapshot.gpsUpdateProfile,
                    LocationEvaluationConfig(
                        liveFreshnessLimitMs = snapshot.liveFreshnessTimeoutSeconds * 1000L,
                        accuracyThresholdMeters = snapshot.accuracyThresholdMeters.toFloat()
                    )
                )
            }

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

            CompositionLocalProvider(
                LocalCaepinaxLocation provides locationState,
                LocalCaepinaxLocationEnvironment provides locationEnvironment,
                LocalCaepinaxLocationActions provides locationActions,
                LocalCaepinaxCompass provides compassState,
                LocalCaepinaxHeadingPreference provides snapshot.headingReference
            ) {
                CaepinaxTheme(
                    snapshot = snapshot,
                    activeImportedFont = activeImportedFont,
                    fontVault = fontVault
                ) {
                    CaepinaxAppShell(
                        snapshot = snapshot,
                        preferencesStore = preferencesStore,
                        waypointRepository = waypointRepository,
                        onImportedFontActivated = { _, family ->
                            activeImportedFont = family
                        },
                        onActiveTabChanged = { tab ->
                            compassController.setConsumerActive(
                                active = tab == CaepinaxTab.MAP || tab == CaepinaxTab.COMPASS,
                                highRate = tab == CaepinaxTab.COMPASS
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        locationController.start()
        compassController.setDisplayRotation(currentDisplayRotation())
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        compassController.setForegroundActive(true)
    }

    override fun onResume() {
        super.onResume()
        // Detects permission revocation / location-services toggles made in Android Settings.
        locationController.refreshEnvironment(canAskAgain = !permissionRequestBlocked)
        compassController.setDisplayRotation(currentDisplayRotation())
    }

    override fun onStop() {
        // Foreground-only: all location, compass, and display listeners are unregistered when UI is not visible.
        displayManager?.unregisterDisplayListener(displayListener)
        compassController.setForegroundActive(false)
        locationController.stop()
        super.onStop()
    }

    private fun currentDisplayId(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.displayId
                ?: Display.DEFAULT_DISPLAY
        }
    }

    private fun currentDisplayRotation(): DisplayRotation {
        val surfaceRot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
        return AndroidCompassController.mapSurfaceRotation(surfaceRot)
    }

    private fun requestLocationPermission() {
        val env = locationController.environment.value
        if (permissionRequestBlocked && env.permission == LocationPermissionState.DENIED) {
            openAppSettings()
            return
        }
        permissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        runCatching { startActivity(intent) }
    }

    private fun openLocationSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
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
