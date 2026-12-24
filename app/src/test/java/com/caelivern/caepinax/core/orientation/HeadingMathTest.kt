package com.caelivern.caepinax.core.orientation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadingMathTest {

    @Test
    fun normalizeDegreesHandlesNegativesOverflowsAndNegativeZero() {
        assertEquals(0.0, HeadingMath.normalizeDegrees(0.0), 1e-9)
        assertEquals(0.0, HeadingMath.normalizeDegrees(-0.0), 1e-9)
        assertEquals(0.0, HeadingMath.normalizeDegrees(360.0), 1e-9)
        assertEquals(0.0, HeadingMath.normalizeDegrees(-360.0), 1e-9)
        assertEquals(359.0, HeadingMath.normalizeDegrees(-1.0), 1e-9)
        assertEquals(0.5, HeadingMath.normalizeDegrees(720.5), 1e-9)
        assertEquals(270.0, HeadingMath.normalizeDegrees(-90.0), 1e-9)
        assertEquals(0f, HeadingMath.normalizeDegrees(Float.NaN), 0f)
    }

    @Test
    fun shortestAngularDeltaCrosses359To0BoundaryCleanly() {
        assertEquals(2.0, HeadingMath.shortestAngularDelta(359.0, 1.0), 1e-9)
        assertEquals(-2.0, HeadingMath.shortestAngularDelta(1.0, 359.0), 1e-9)
        assertEquals(180.0, HeadingMath.shortestAngularDelta(0.0, 180.0), 1e-9)
        assertEquals(-90.0, HeadingMath.shortestAngularDelta(45.0, 315.0), 1e-9)
    }

    @Test
    fun circularSmoothDegreesInterpolatesAcrossWraparoundWithoutJumping() {
        assertEquals(42.0, HeadingMath.circularSmoothDegrees(null, 42.0, 0.2), 1e-9)
        assertEquals(359.5, HeadingMath.circularSmoothDegrees(359.0, 1.0, 0.25), 1e-9)
        assertEquals(0.5, HeadingMath.circularSmoothDegrees(1.0, 359.0, 0.25), 1e-9)
        assertEquals(0.0, HeadingMath.circularSmoothDegrees(358.0, 2.0, 0.5), 1e-9)
    }

    @Test
    fun formatHeadingDegreesNeverOutputs360AndHandlesNull() {
        assertEquals("---°", HeadingMath.formatHeadingDegrees(null))
        assertEquals("---°", HeadingMath.formatHeadingDegrees(Float.NaN))
        assertEquals("000°", HeadingMath.formatHeadingDegrees(0f))
        assertEquals("000°", HeadingMath.formatHeadingDegrees(359.6f))
        assertEquals("359°", HeadingMath.formatHeadingDegrees(359.4f))
        assertEquals("042°", HeadingMath.formatHeadingDegrees(42.2f))
    }

    @Test
    fun cardinalDirectionMapsAllEightSectorsAndBoundaries() {
        assertNull(HeadingMath.cardinalDirection(null))
        assertEquals("N", HeadingMath.cardinalDirection(0f))
        assertEquals("N", HeadingMath.cardinalDirection(359.9f))
        assertEquals("N", HeadingMath.cardinalDirection(22.4f))
        assertEquals("NE", HeadingMath.cardinalDirection(22.5f))
        assertEquals("NE", HeadingMath.cardinalDirection(45f))
        assertEquals("E", HeadingMath.cardinalDirection(90f))
        assertEquals("SE", HeadingMath.cardinalDirection(135f))
        assertEquals("S", HeadingMath.cardinalDirection(180f))
        assertEquals("SW", HeadingMath.cardinalDirection(225f))
        assertEquals("W", HeadingMath.cardinalDirection(270f))
        assertEquals("NW", HeadingMath.cardinalDirection(315f))
        assertEquals("N", HeadingMath.cardinalDirection(337.5f))
    }

    @Test
    fun formatDeclinationShowsEastWestAndZero() {
        assertNull(HeadingMath.formatDeclination(null))
        assertEquals("+13.2° E", HeadingMath.formatDeclination(13.24f))
        assertEquals("-4.5° W", HeadingMath.formatDeclination(-4.52f))
        assertEquals("0.0°", HeadingMath.formatDeclination(0.01f))
    }

    @Test
    fun continuousAngleTrackerUnwrapsAcrossNorthAndResetsOnNull() {
        val tracker = ContinuousAngleTracker()
        assertEquals(350f, tracker.update(350f), 1e-4f)
        assertEquals(370f, tracker.update(10f), 1e-4f)
        assertEquals(350f, tracker.update(350f), 1e-4f)
        assertEquals(180f, tracker.update(180f), 1e-4f)
        assertEquals(180f, tracker.update(180f), 1e-4f)
        assertEquals(0f, tracker.update(null), 1e-4f)
        assertEquals(270f, tracker.update(270f), 1e-4f)
    }
}
