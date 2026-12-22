package com.caelivern.caepinax

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.orientation.AndroidCompassController
import com.caelivern.caepinax.core.orientation.AndroidGeomagneticDeclinationProvider
import com.caelivern.caepinax.core.orientation.CompassCapability
import com.caelivern.caepinax.core.orientation.CompassDegradedReason
import com.caelivern.caepinax.core.orientation.CompassEvaluationConfig
import com.caelivern.caepinax.core.orientation.CompassSensorSource
import com.caelivern.caepinax.core.orientation.CompassStaleReason
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.CompassUnavailableReason
import com.caelivern.caepinax.core.orientation.SensorAccuracyLevel
import com.caelivern.caepinax.core.orientation.displaySampleOrNull
import com.caelivern.caepinax.core.orientation.isTrustworthy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3 instrumented controller verification using DETERMINISTIC SIMULATED sensor inputs.
 * Verifies lifecycle registration/cleanup, offline declination, missing-magnetometer fallback,
 * and state transitions. Does NOT claim physical compass accuracy or real-world calibration.
 */
@RunWith(AndroidJUnit4::class)
class AndroidCompassControllerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    private class TestClock(var nanos: Long = 10_000_000_000L) : MonotonicClock {
        override fun elapsedRealtimeNanos(): Long = nanos
        override fun currentBootCount(): Int = 1
    }

    @Test
    fun androidGeomagneticFieldComputesOfflineDeclinationWithoutNetworkOrGps() {
        val provider = AndroidGeomagneticDeclinationProvider()
        // Yosemite Valley (~37.8651 N, 119.5383 W): eastern declination ~+12°..+14°
        val decl = provider.declinationDegrees(37.8651, -119.5383, 1205.0, 1735689600000L)
        assertNotNull("Expected offline GeomagneticField declination", decl)
        assertTrue("Expected positive eastern declination in California, got $decl", decl!! in 8f..18f)
        assertNull(provider.declinationDegrees(Double.NaN, 0.0, 0.0, 1735689600000L))
    }

    @Test
    fun missingMagnetometerReportsUnavailableAndNeverFabricatesHeading() {
        val controller = AndroidCompassController(
            context = context,
            capabilityOverride = CompassCapability(
                source = CompassSensorSource.NONE,
                unavailableReason = CompassUnavailableReason.NO_MAGNETOMETER,
                hasMagnetometer = false,
                hasRotationVector = true, // Even if a non-magnetic rotation vector existed, never trust it!
                hasAccelerometer = true
            )
        )
        instrumentation.runOnMainSync {
            controller.setForegroundActive(true)
            controller.setConsumerActive(active = true, highRate = true)
        }
        try {
            val state = controller.state.value as CompassState.Unavailable
            assertEquals(CompassUnavailableReason.NO_MAGNETOMETER, state.reason)
            assertFalse("Unavailable compass must not register sensor listeners", controller.isSensorRegistered)
            assertNull(state.displaySampleOrNull())
        } finally {
            instrumentation.runOnMainSync { controller.setForegroundActive(false) }
        }
    }

    @Test
    fun lifecycleRegistersOnlyWhenForegroundAndConsumerActiveAndCleansUp() {
        val controller = AndroidCompassController(
            context = context,
            capabilityOverride = CompassCapability(
                source = CompassSensorSource.ROTATION_VECTOR,
                unavailableReason = null,
                hasMagnetometer = true,
                hasRotationVector = true,
                hasAccelerometer = true
            )
        )
        instrumentation.runOnMainSync {
            assertFalse(controller.isSensorRegistered)

            // Foreground alone without active Compass/Map consumer must NOT register sensors
            controller.setForegroundActive(true)
            assertFalse(controller.isSensorRegistered)

            // Activating Map or Compass consumer registers cleanly
            controller.setConsumerActive(active = true, highRate = false)
            assertTrue(controller.isSensorRegistered)

            // Switching to Compass (highRate = true) re-registers cleanly without crashing
            controller.setConsumerActive(active = true, highRate = true)
            assertTrue(controller.isSensorRegistered)

            // Switching to Settings/Waypoints/Offline (consumer = false) unregisters immediately
            controller.setConsumerActive(active = false, highRate = false)
            assertFalse(controller.isSensorRegistered)

            // Re-activating consumer then backgrounding (onStop) unregisters cleanly
            controller.setConsumerActive(active = true, highRate = true)
            assertTrue(controller.isSensorRegistered)
            controller.setForegroundActive(false)
            assertFalse(controller.isSensorRegistered)
        }
    }

    @Test
    fun simulatedSensorInputOperatesWithoutGpsAndTransitionsQualityAndStaleness() {
        val clock = TestClock()
        val controller = AndroidCompassController(
            context = context,
            clock = clock,
            config = CompassEvaluationConfig(freshnessLimitMs = 2_000L, smoothingAlpha = 1.0),
            capabilityOverride = CompassCapability(
                source = CompassSensorSource.ROTATION_VECTOR,
                unavailableReason = null,
                hasMagnetometer = true,
                hasRotationVector = true,
                hasAccelerometer = true
            )
        )
        // Explicitly deny GPS permission: compass must remain fully standalone.
        controller.updateLocationReference(LocationState.PermissionDenied(canAskAgain = true, lastKnownFallback = null))

        controller.onSimulatedSensorInput(
            magneticHeadingDeg = 275f,
            accuracy = SensorAccuracyLevel.HIGH,
            microTesla = 47f,
            elapsedRealtimeNanos = clock.nanos
        )
        val reliable = controller.state.value as CompassState.Reliable
        assertTrue(reliable.isTrustworthy)
        assertTrue(reliable.sample.isSimulated)
        assertEquals(275f, reliable.sample.magneticHeadingDeg, 0.01f)
        assertNull("True heading must remain null without GPS position", reliable.sample.trueHeadingDeg)

        // Degraded accuracy
        clock.nanos += 500_000_000L
        controller.onSimulatedSensorInput(
            magneticHeadingDeg = 280f,
            accuracy = SensorAccuracyLevel.LOW,
            microTesla = 47f,
            elapsedRealtimeNanos = clock.nanos
        )
        val degraded = controller.state.value as CompassState.Degraded
        assertEquals(CompassDegradedReason.LOW_ACCURACY, degraded.reason)
        assertFalse(degraded.isTrustworthy)

        // Calibration required
        clock.nanos += 500_000_000L
        controller.onSimulatedSensorInput(
            magneticHeadingDeg = 282f,
            accuracy = SensorAccuracyLevel.UNRELIABLE,
            microTesla = 47f,
            elapsedRealtimeNanos = clock.nanos
        )
        assertTrue(controller.state.value is CompassState.CalibrationRequired)

        // Monotonic staleness after 3s > 2s limit
        clock.nanos += 3_000_000_000L
        controller.tickWatchdogForTest()
        val stale = controller.state.value as CompassState.Stale
        assertEquals(CompassStaleReason.READING_EXPIRED, stale.reason)
        assertFalse(stale.isTrustworthy)
    }
}
