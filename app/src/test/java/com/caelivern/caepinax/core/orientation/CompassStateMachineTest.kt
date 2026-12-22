package com.caelivern.caepinax.core.orientation

import com.caelivern.caepinax.core.location.FakeClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CompassStateMachineTest {

    private lateinit var clock: FakeClock
    private lateinit var machine: CompassStateMachine

    @Before
    fun setUp() {
        clock = FakeClock(nanos = 50_000_000_000L, boot = 3)
        machine = CompassStateMachine(clock, CompassEvaluationConfig(freshnessLimitMs = 3_000L, smoothingAlpha = 0.25))
    }

    @Test
    fun unavailableHardwareNeverAcceptsOrFabricatesHeadings() {
        machine.onCapabilityDetected(CompassSensorSource.NONE, CompassUnavailableReason.NO_MAGNETOMETER)
        val state = machine.state.value as CompassState.Unavailable
        assertEquals(CompassUnavailableReason.NO_MAGNETOMETER, state.reason)
        assertFalse(state.isTrustworthy)
        assertNull(state.displaySampleOrNull())
        assertFalse(machine.onHeadingSample(45f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH))
        assertTrue(machine.state.value is CompassState.Unavailable)
    }

    @Test
    fun initializesAndTransitionsToReliableOnHighAccuracyNormalField() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        assertTrue(machine.state.value is CompassState.Initializing)

        machine.onMagneticFieldSample(48f, clock.nanos)
        assertTrue(machine.onHeadingSample(123f, 2f, -1f, clock.nanos, SensorAccuracyLevel.HIGH))

        val reliable = machine.state.value as CompassState.Reliable
        assertTrue(reliable.isTrustworthy)
        assertEquals(123f, reliable.sample.magneticHeadingDeg, 0.01f)
        assertNull("True heading must be null when no position declination exists", reliable.sample.trueHeadingDeg)
    }

    @Test
    fun mediumLowAccuracyAndModerateInterferenceAreDegradedNeverTrustworthy() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        machine.onMagneticFieldSample(48f, clock.nanos)
        machine.onHeadingSample(90f, 0f, 0f, clock.nanos, SensorAccuracyLevel.MEDIUM)
        val med = machine.state.value as CompassState.Degraded
        assertEquals(CompassDegradedReason.MEDIUM_ACCURACY, med.reason)
        assertFalse(med.isTrustworthy)

        clock.advanceSeconds(1)
        machine.onHeadingSample(92f, 0f, 0f, clock.nanos, SensorAccuracyLevel.LOW)
        val low = machine.state.value as CompassState.Degraded
        assertEquals(CompassDegradedReason.LOW_ACCURACY, low.reason)

        clock.advanceSeconds(1)
        machine.onMagneticFieldSample(95f, clock.nanos) // > 75 µT moderate interference
        machine.onHeadingSample(92f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        val interference = machine.state.value as CompassState.Degraded
        assertEquals(CompassDegradedReason.MAGNETIC_INTERFERENCE, interference.reason)
        assertFalse(interference.isTrustworthy)
    }

    @Test
    fun unreliableNoContactAndSevereInterferenceRequireCalibration() {
        machine.onCapabilityDetected(CompassSensorSource.ACCELEROMETER_MAGNETOMETER, null)
        machine.onHeadingSample(10f, 0f, 0f, clock.nanos, SensorAccuracyLevel.UNRELIABLE)
        val cal1 = machine.state.value as CompassState.CalibrationRequired
        assertEquals(CompassCalibrationReason.SENSOR_UNRELIABLE, cal1.reason)
        assertFalse(cal1.isTrustworthy)

        clock.advanceSeconds(1)
        machine.onHeadingSample(10f, 0f, 0f, clock.nanos, SensorAccuracyLevel.NO_CONTACT)
        assertEquals(CompassCalibrationReason.NO_CONTACT, (machine.state.value as CompassState.CalibrationRequired).reason)

        clock.advanceSeconds(1)
        machine.onMagneticFieldSample(160f, clock.nanos) // severe ferromagnetic distortion
        machine.onHeadingSample(10f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        assertEquals(CompassCalibrationReason.STRONG_INTERFERENCE, (machine.state.value as CompassState.CalibrationRequired).reason)
    }

    @Test
    fun monotonicWatchdogDemotesExpiredAndStoppedReadingsToStale() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        machine.onMagneticFieldSample(45f, clock.nanos)
        machine.onHeadingSample(200f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        assertTrue(machine.state.value is CompassState.Reliable)

        clock.advanceSeconds(4) // > 3s limit
        machine.onWatchdogTick()
        val stale = machine.state.value as CompassState.Stale
        assertEquals(CompassStaleReason.READING_EXPIRED, stale.reason)
        assertEquals(4_000L, stale.ageMillis)
        assertFalse(stale.isTrustworthy)

        // Fresh sample recovers cleanly and snaps without smoothing lag from stale angle
        machine.onMagneticFieldSample(45f, clock.nanos)
        machine.onHeadingSample(45f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        val recovered = machine.state.value as CompassState.Reliable
        assertEquals(45f, recovered.sample.magneticHeadingDeg, 0.01f)

        machine.onSensorsStopped()
        assertEquals(CompassStaleReason.SENSOR_STOPPED, (machine.state.value as CompassState.Stale).reason)
    }

    @Test
    fun rejectsFutureNonPositiveAndOutOfOrderTimestamps() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        assertFalse(machine.onHeadingSample(10f, 0f, 0f, 0L, SensorAccuracyLevel.HIGH))
        assertFalse(machine.onHeadingSample(10f, 0f, 0f, clock.nanos + 1_000_000L, SensorAccuracyLevel.HIGH))
        assertFalse(machine.onHeadingSample(Float.NaN, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH))
        assertTrue(machine.state.value is CompassState.Initializing)

        assertTrue(machine.onHeadingSample(10f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH))
        assertFalse(machine.onHeadingSample(20f, 0f, 0f, clock.nanos - 1_000_000L, SensorAccuracyLevel.HIGH))
    }

    @Test
    fun circularSmoothingCrosses359To0Smoothly() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        machine.onMagneticFieldSample(48f, clock.nanos)
        machine.onHeadingSample(359f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        clock.nanos += 100_000_000L
        machine.onHeadingSample(1f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)

        val smoothed = (machine.state.value as CompassState.Reliable).sample.magneticHeadingDeg
        assertEquals(359.5f, smoothed, 0.05f)
    }

    @Test
    fun trueNorthAppliesDeclinationOnlyWhenPositionPresentAndClearsWhenAbsent() {
        machine.onCapabilityDetected(CompassSensorSource.ROTATION_VECTOR, null)
        machine.onMagneticFieldSample(48f, clock.nanos)
        machine.onHeadingSample(355f, 0f, 0f, clock.nanos, SensorAccuracyLevel.HIGH)
        assertNull((machine.state.value as CompassState.Reliable).sample.trueHeadingDeg)

        machine.onDeclinationUpdated(DeclinationEstimate(declinationDeg = 12.5f, fromLiveFix = true))
        val withDecl = (machine.state.value as CompassState.Reliable).sample
        assertNotNull(withDecl.trueHeadingDeg)
        assertEquals(7.5f, withDecl.trueHeadingDeg!!, 0.05f)
        assertTrue(withDecl.declinationFromLiveFix)

        machine.onDeclinationUpdated(null)
        val withoutDecl = (machine.state.value as CompassState.Reliable).sample
        assertNull(withoutDecl.trueHeadingDeg)
        assertNull(withoutDecl.declinationDeg)
    }
}
