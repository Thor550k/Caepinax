package com.caelivern.caepinax

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.core.designsystem.theme.GpsUpdateProfile
import com.caelivern.caepinax.core.location.AndroidGnssLocationController
import com.caelivern.caepinax.core.location.AndroidMonotonicClock
import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.LocationEvaluationConfig
import com.caelivern.caepinax.core.location.LocationPermissionState
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.StaleReason
import com.caelivern.caepinax.core.location.UnavailableReason
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.location.isLiveReliable
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented checks of the real Android LocationManager integration.
 * Positions come from the emulator's MOCK/TEST provider: they verify our code paths only
 * and say nothing about real satellite reception, accuracy, or battery behaviour.
 */
@RunWith(AndroidJUnit4::class)
class AndroidGnssLocationControllerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var gpsTestProviderAdded = false
    private var networkTestProviderAdded = false
    private var foregroundHost: ActivityScenario<ComponentActivity>? = null

    @Before
    fun launchForegroundHost() {
        // Android 10+ suppresses LocationListener callbacks for foreground-only location permissions
        // when no foreground Activity is resumed. ComponentActivity provides a foreground host
        // without starting MainActivity's own AndroidGnssLocationController.
        foregroundHost = ActivityScenario.launch(ComponentActivity::class.java)
    }

    private fun shell(command: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun grantLocation() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun addGpsTestProvider() {
        shell("appops set ${context.packageName} android:mock_location allow")
        runCatching { lm.removeTestProvider(LocationManager.GPS_PROVIDER) }
        if (Build.VERSION.SDK_INT >= 31) {
            lm.addTestProvider(
                LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true,
                ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_FINE
            )
        } else {
            @Suppress("DEPRECATION")
            lm.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true, 1, 1)
        }
        lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        gpsTestProviderAdded = true
    }

    private fun addNetworkTestProvider() {
        shell("appops set ${context.packageName} android:mock_location allow")
        runCatching { lm.removeTestProvider(LocationManager.NETWORK_PROVIDER) }
        if (Build.VERSION.SDK_INT >= 31) {
            lm.addTestProvider(
                LocationManager.NETWORK_PROVIDER, false, false, false, false, false, false, false,
                ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_COARSE
            )
        } else {
            @Suppress("DEPRECATION")
            lm.addTestProvider(LocationManager.NETWORK_PROVIDER, false, false, false, false, false, false, false, 1, 2)
        }
        lm.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        networkTestProviderAdded = true
    }

    private fun pushMockFix(
        lat: Double,
        lon: Double,
        accuracy: Float = 5f,
        elapsedNanos: Long = SystemClock.elapsedRealtimeNanos(),
        provider: String = LocationManager.GPS_PROVIDER
    ) {
        val loc = Location(provider).apply {
            latitude = lat
            longitude = lon
            this.accuracy = accuracy
            altitude = 1205.0
            speed = 0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = elapsedNanos
        }
        lm.setTestProviderLocation(provider, loc)
    }

    @After
    fun cleanUp() {
        if (gpsTestProviderAdded) runCatching { lm.removeTestProvider(LocationManager.GPS_PROVIDER) }
        if (networkTestProviderAdded) runCatching { lm.removeTestProvider(LocationManager.NETWORK_PROVIDER) }
        shell("cmd location set-location-enabled true")
        foregroundHost?.close()
        foregroundHost = null
    }

    @Test
    fun extractSampleNeverFabricatesMissingFields() {
        val loc = Location("gps").apply {
            latitude = 10.0
            longitude = 20.0
            elapsedRealtimeNanos = 5_000_000_000L
        }
        val s = AndroidGnssLocationController.extractGnssFixSample(loc, 3, true)!!
        assertNull(s.accuracyMeters)
        assertNull(s.altitudeMeters)
        assertNull(s.speedMps)
        assertNull(s.movementBearingDeg)
        assertNull(s.bearingAccuracyDeg)
        assertEquals(3, s.bootCount)

        loc.accuracy = 4f; loc.altitude = 100.0; loc.speed = 2f; loc.bearing = 270f
        val full = AndroidGnssLocationController.extractGnssFixSample(loc, 3, true)!!
        assertEquals(4f, full.accuracyMeters!!, 0f)
        assertEquals(270f, full.movementBearingDeg!!, 0f)
    }

    @Test
    fun extractSampleRejectsInvalidCoordinatesAndTimestamps() {
        val badLat = Location("gps").apply { latitude = 95.0; longitude = 0.0; elapsedRealtimeNanos = 1_000L }
        assertNull(AndroidGnssLocationController.extractGnssFixSample(badLat, 1, true))
        val noElapsed = Location("gps").apply { latitude = 1.0; longitude = 1.0; elapsedRealtimeNanos = 0L }
        assertNull(AndroidGnssLocationController.extractGnssFixSample(noElapsed, 1, true))
    }

    @Test
    fun androidMonotonicClockReportsAdvancingElapsedTimeAndBootCount() {
        val clock = AndroidMonotonicClock(context)
        val a = clock.elapsedRealtimeNanos()
        Thread.sleep(20)
        val b = clock.elapsedRealtimeNanos()
        assertTrue(b > a)
        assertTrue("BOOT_COUNT should be readable on this device", clock.currentBootCount() >= 1)
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun controllerGoesFromAcquiringToLiveToStaleUsingSimulatedProvider() {
        grantLocation()
        addGpsTestProvider()
        val controller = AndroidGnssLocationController(context)
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(3_000L, 25f))
            controller.start()
        }
        try {
            assertEquals(LocationPermissionState.PRECISE_GRANTED, controller.environment.value.permission)
            assertTrue(controller.environment.value.locationServicesEnabled)
            Thread.sleep(300)

            pushMockFix(37.8651, -119.53833, accuracy = 5f)
            val live = awaitState(controller) { it is LocationState.LiveFix } as LocationState.LiveFix
            assertEquals(37.8651, live.sample.point.latitude, 1e-6)
            assertTrue(live.ageMillis < 3_000L)

            // Without new fixes the 3 s freshness limit must demote the state by itself (watchdog).
            val stale = awaitState(controller, timeoutMs = 10_000) { it is LocationState.LastKnown } as LocationState.LastKnown
            assertEquals(com.caelivern.caepinax.core.location.StaleReason.AGE_EXCEEDED, stale.reason)
            assertTrue((stale.ageMillis ?: 0L) >= 3_000L)

            pushMockFix(37.8652, -119.53834, accuracy = 80f)
            val degraded = awaitState(controller) { it is LocationState.DegradedFix }
            assertTrue(degraded is LocationState.DegradedFix)
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun disablingLocationServicesIsDetectedAndRecovers() {
        grantLocation()
        addGpsTestProvider()
        val controller = AndroidGnssLocationController(context)
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(15_000L, 25f))
            controller.start()
        }
        try {
            Thread.sleep(300)
            pushMockFix(10.0, 10.0)
            awaitState(controller) { it is LocationState.LiveFix }

            shell("cmd location set-location-enabled false")
            val off = awaitState(controller, timeoutMs = 10_000) { it is LocationState.Unavailable }
            assertFalse(off.isLiveForTest())
            assertFalse(controller.environment.value.locationServicesEnabled)

            shell("cmd location set-location-enabled true")
            awaitState(controller, timeoutMs = 10_000) { it !is LocationState.Unavailable }
            assertTrue(controller.environment.value.locationServicesEnabled)
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun stopUnregistersListenersSoNoUpdatesArriveWhileBackgrounded() {
        grantLocation()
        addGpsTestProvider()
        val controller = AndroidGnssLocationController(context)
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(60_000L, 25f))
            controller.start()
        }
        Thread.sleep(300)
        pushMockFix(1.0, 1.0)
        awaitState(controller) { it is LocationState.LiveFix }
        instrumentation.runOnMainSync { controller.stop() }
        val before = controller.state.value
        pushMockFix(2.0, 2.0)
        Thread.sleep(1_500)
        assertEquals("State must not change after stop()", before, controller.state.value)
        assertNotNull(before)
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun approximateOnlyPermissionUsesCoarseProviderAndEmitsDegradedFix() {
        grantLocation()
        addNetworkTestProvider()
        val controller = AndroidGnssLocationController(
            context = context,
            checkPermission = { perm ->
                if (perm == Manifest.permission.ACCESS_COARSE_LOCATION) {
                    PackageManager.PERMISSION_GRANTED
                } else {
                    PackageManager.PERMISSION_DENIED
                }
            }
        )
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(15_000L, 25f))
            controller.start()
        }
        try {
            assertEquals(LocationPermissionState.APPROXIMATE_ONLY, controller.environment.value.permission)
            Thread.sleep(300)

            pushMockFix(37.7749, -122.4194, accuracy = 5f, provider = LocationManager.NETWORK_PROVIDER)
            val degraded = awaitState(controller) { it is LocationState.DegradedFix } as LocationState.DegradedFix
            assertEquals(DegradedReason.APPROXIMATE_PERMISSION_ONLY, degraded.reason)
            assertFalse("Approximate-only fix must never be classified as live reliable", degraded.isLiveReliable)
            assertFalse(degraded.sample.isPrecisePermission)
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun revokingPermissionEvictsInMemoryCoordinatesAndStopsUpdates() {
        grantLocation()
        addGpsTestProvider()
        val grantedPerms = AtomicReference(
            setOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
        val controller = AndroidGnssLocationController(
            context = context,
            checkPermission = { perm ->
                if (perm in grantedPerms.get()) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            }
        )
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(60_000L, 25f))
            controller.start()
        }
        try {
            Thread.sleep(300)
            pushMockFix(37.8651, -119.53833, accuracy = 4f)
            awaitState(controller) { it is LocationState.LiveFix }

            grantedPerms.set(emptySet())
            instrumentation.runOnMainSync { controller.refreshEnvironment(canAskAgain = true) }

            val denied = awaitState(controller) { it is LocationState.PermissionDenied } as LocationState.PermissionDenied
            assertNull("Revoking permission must evict in-memory lastKnownFallback", denied.lastKnownFallback)
            assertNull("Revoking permission must evict displaySampleOrNull", denied.displaySampleOrNull())

            // Further mock fixes must be ignored while permission is denied.
            pushMockFix(37.9000, -119.6000, accuracy = 4f)
            Thread.sleep(500)
            assertTrue(controller.state.value is LocationState.PermissionDenied)
            assertNull(controller.state.value.displaySampleOrNull())
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun disablingGpsProviderDemotesLiveFixAndRecovers() {
        grantLocation()
        addGpsTestProvider()
        val controller = AndroidGnssLocationController(context)
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(60_000L, 25f))
            controller.start()
        }
        try {
            Thread.sleep(300)
            pushMockFix(37.8651, -119.53833, accuracy = 5f)
            awaitState(controller) { it is LocationState.LiveFix }

            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false)
            val unavailable = awaitState(controller, timeoutMs = 10_000) {
                it is LocationState.Unavailable && it.reason == UnavailableReason.LOCATION_SERVICES_DISABLED
            } as LocationState.Unavailable
            assertEquals(StaleReason.PROVIDER_DISABLED, unavailable.lastKnownFallback?.reason)
            assertFalse(unavailable.isLiveReliable)

            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
            awaitState(controller, timeoutMs = 10_000) { it !is LocationState.Unavailable }
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    fun unavailableGnssHardwareReportsUnavailable() {
        grantLocation()
        val controller = AndroidGnssLocationController(
            context = context,
            hasGnssFeature = { false }
        )
        instrumentation.runOnMainSync { controller.start() }
        try {
            val state = controller.state.value as LocationState.Unavailable
            assertEquals(UnavailableReason.NO_GNSS_HARDWARE, state.reason)
            assertFalse(controller.environment.value.hasGnssHardware)
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun osCachedLastKnownPositionNeverReportsAsLive() {
        grantLocation()
        addGpsTestProvider()
        // Push a fix BEFORE the controller starts so LocationManager.getLastKnownLocation returns it on start().
        pushMockFix(37.8651, -119.53833, accuracy = 4f)
        Thread.sleep(300)

        val controller = AndroidGnssLocationController(context)
        instrumentation.runOnMainSync {
            controller.configure(GpsUpdateProfile.HIGH_ACCURACY_TRAIL, LocationEvaluationConfig(60_000L, 25f))
            controller.start()
        }
        try {
            val initial = controller.state.value as LocationState.Acquiring
            assertNotNull("Expected OS cached fallback on start()", initial.lastKnownFallback)
            assertEquals(StaleReason.OS_CACHED_ONLY, initial.lastKnownFallback!!.reason)
            assertFalse("OS cached position must never be classified as live", initial.isLiveReliable)

            Thread.sleep(300)
            pushMockFix(37.8655, -119.53850, accuracy = 4f)
            val live = awaitState(controller) { it is LocationState.LiveFix } as LocationState.LiveFix
            assertEquals(37.8655, live.sample.point.latitude, 1e-6)
        } finally {
            instrumentation.runOnMainSync { controller.stop() }
        }
    }

    private fun LocationState.isLiveForTest() = this is LocationState.LiveFix

    private fun awaitState(
        controller: AndroidGnssLocationController,
        timeoutMs: Long = 8_000,
        predicate: (LocationState) -> Boolean
    ): LocationState = runBlocking {
        try {
            withTimeout(timeoutMs) { controller.state.first(predicate) }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError(
                "Timed out after ${timeoutMs}ms waiting for expected LocationState; " +
                    "last state=${controller.state.value}, env=${controller.environment.value}",
                e
            )
        }
    }
}
