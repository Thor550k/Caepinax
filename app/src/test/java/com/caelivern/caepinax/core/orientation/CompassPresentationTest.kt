package com.caelivern.caepinax.core.orientation

import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.location.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassPresentationTest {

    private fun sample(
        magDeg: Float = 42f,
        trueDeg: Float? = null,
        decl: Float? = null,
        simulated: Boolean = false
    ) = CompassHeadingSample(
        magneticHeadingDeg = magDeg,
        trueHeadingDeg = trueDeg,
        declinationDeg = decl,
        declinationFromLiveFix = decl != null,
        pitchDeg = 4f,
        rollDeg = -2f,
        elapsedRealtimeNanos = 1_000L,
        source = CompassSensorSource.ROTATION_VECTOR,
        accuracy = SensorAccuracyLevel.HIGH,
        magneticField = MagneticFieldReading(48.5f, false),
        isSimulated = simulated
    )

    @Test
    fun allSixStatesHaveTruthfulStatusTonesAndLabels() {
        assertEquals(StatusTone.ACQUIRING, CompassPresentation.status(CompassState.Initializing(CompassSensorSource.ROTATION_VECTOR)).tone)
        assertEquals(StatusTone.LIVE, CompassPresentation.status(CompassState.Reliable(sample(), 100L)).tone)
        assertEquals(StatusTone.WARNING, CompassPresentation.status(CompassState.Degraded(sample(), 100L, CompassDegradedReason.LOW_ACCURACY)).tone)
        assertEquals(StatusTone.ERROR, CompassPresentation.status(CompassState.CalibrationRequired(sample(), 100L, CompassCalibrationReason.SENSOR_UNRELIABLE)).tone)
        assertEquals(StatusTone.WARNING, CompassPresentation.status(CompassState.Stale(sample(), 5_000L, CompassStaleReason.READING_EXPIRED)).tone)
        assertEquals(StatusTone.ERROR, CompassPresentation.status(CompassState.Unavailable(CompassUnavailableReason.NO_MAGNETOMETER)).tone)
    }

    @Test
    fun trueNorthPreferenceFallsBackVisiblyToMagneticWhenDeclinationAbsent() {
        val state = CompassState.Reliable(sample(magDeg = 90f, trueDeg = null, decl = null), 50L)
        val view = CompassPresentation.readout(state, HeadingReferencePreference.TRUE_NORTH)
        assertFalse(view.isUsingTrueNorth)
        assertEquals("090°", view.primaryDegreesText)
        assertEquals("E", view.cardinalText)
        assertTrue(view.referenceBadge.contains("MAGNETIC NORTH"))
        assertEquals("MAG", CompassPresentation.hudReferenceCode(state, HeadingReferencePreference.TRUE_NORTH))
    }

    @Test
    fun trueNorthDisplaysWhenDeclinationIsPresent() {
        val state = CompassState.Reliable(sample(magDeg = 90f, trueDeg = 103.2f, decl = 13.2f), 50L)
        val view = CompassPresentation.readout(state, HeadingReferencePreference.TRUE_NORTH)
        assertTrue(view.isUsingTrueNorth)
        assertEquals("103°", view.primaryDegreesText)
        assertTrue(view.referenceBadge.contains("TRUE NORTH"))
        assertTrue(view.referenceBadge.contains("+13.2° E"))
        assertEquals("TRUE", CompassPresentation.hudReferenceCode(state, HeadingReferencePreference.TRUE_NORTH))
    }

    @Test
    fun calibrationGuidanceIsExplicitlyAdvisoryAndSimulatedFlagIsSurfaced() {
        val cal = CompassPresentation.status(CompassState.CalibrationRequired(sample(), 100L, CompassCalibrationReason.SENSOR_UNRELIABLE))
        assertNotNull(cal.advisoryCalibrationHint)
        assertTrue(cal.advisoryCalibrationHint!!.contains("cannot be guaranteed"))

        val simView = CompassPresentation.readout(CompassState.Reliable(sample(simulated = true), 10L), HeadingReferencePreference.MAGNETIC)
        assertNotNull(simView.simulatedNotice)
        assertTrue(simView.simulatedNotice!!.contains("Simulated"))

        val realView = CompassPresentation.readout(CompassState.Reliable(sample(simulated = false), 10L), HeadingReferencePreference.MAGNETIC)
        assertNull(realView.simulatedNotice)
    }
}
