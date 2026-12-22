package com.caelivern.caepinax.core.location

import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitFormatterTest {
    private val m = UnitSystem.METRIC
    private val i = UnitSystem.IMPERIAL

    @Test fun metricDistanceBoundaries() {
        assertEquals("0 m", UnitFormatter.formatDistance(0.0, m))
        assertEquals("999 m", UnitFormatter.formatDistance(999.4, m))
        assertEquals("1.00 km", UnitFormatter.formatDistance(999.5, m))
        assertEquals("1.50 km", UnitFormatter.formatDistance(1500.0, m))
        assertEquals("12.3 km", UnitFormatter.formatDistance(12_300.0, m))
        assertEquals("123 km", UnitFormatter.formatDistance(123_000.0, m))
        assertEquals("100 km", UnitFormatter.formatDistance(99_960.0, m))
    }

    @Test fun imperialDistanceBoundaries() {
        assertEquals("328 ft", UnitFormatter.formatDistance(100.0, i))
        assertEquals("0.10 mi", UnitFormatter.formatDistance(160.9344, i))
        assertEquals("1.00 mi", UnitFormatter.formatDistance(1609.344, i))
        assertEquals("15.5 mi", UnitFormatter.formatDistance(24_944.0, i))
    }

    @Test fun invalidDistanceIsUnknown() {
        assertNull(UnitFormatter.formatDistance(null, m))
        assertNull(UnitFormatter.formatDistance(-1.0, m))
        assertNull(UnitFormatter.formatDistance(Double.NaN, i))
        assertNull(UnitFormatter.formatDistance(Double.POSITIVE_INFINITY, i))
    }

    @Test fun accuracyFormatting() {
        assertEquals("±4 m", UnitFormatter.formatAccuracy(4.2f, m))
        assertEquals("< 1 m", UnitFormatter.formatAccuracy(0.3f, m))
        assertEquals("±13 ft", UnitFormatter.formatAccuracy(4.0f, i))
        assertEquals("< 1 ft", UnitFormatter.formatAccuracy(0.1f, i))
        assertNull(UnitFormatter.formatAccuracy(null, m))
        assertNull(UnitFormatter.formatAccuracy(0f, m))
        assertNull(UnitFormatter.formatAccuracy(-3f, m))
        assertNull(UnitFormatter.formatAccuracy(Float.NaN, m))
    }

    @Test fun altitudeSupportsNegativeAndGrouping() {
        assertEquals("1,205 m", UnitFormatter.formatAltitude(1205.0, m))
        assertEquals("3,953 ft", UnitFormatter.formatAltitude(1205.0, i))
        assertEquals("-86 m", UnitFormatter.formatAltitude(-86.0, m))
        assertEquals("-282 ft", UnitFormatter.formatAltitude(-86.0, i))
        assertEquals("0 m", UnitFormatter.formatAltitude(-0.2, m))
        assertNull(UnitFormatter.formatAltitude(null, m))
        assertNull(UnitFormatter.formatAltitude(Double.NaN, m))
    }

    @Test fun speedConversion() {
        assertEquals("3.6 km/h", UnitFormatter.formatSpeed(1.0f, m))
        assertEquals("2.2 mph", UnitFormatter.formatSpeed(1.0f, i))
        assertEquals("0.0 km/h", UnitFormatter.formatSpeed(0f, m))
        assertNull(UnitFormatter.formatSpeed(-1f, m))
        assertNull(UnitFormatter.formatSpeed(null, i))
        assertNull(UnitFormatter.formatSpeed(Float.POSITIVE_INFINITY, i))
    }

    @Test fun bearingNormalizationAndCardinals() {
        assertEquals("000° N", UnitFormatter.formatBearingDegrees(0f))
        assertEquals("000° N", UnitFormatter.formatBearingDegrees(360f))
        assertEquals("000° N", UnitFormatter.formatBearingDegrees(359.6f))
        assertEquals("045° NE", UnitFormatter.formatBearingDegrees(45f))
        assertEquals("270° W", UnitFormatter.formatBearingDegrees(-90f))
        assertEquals("180° S", UnitFormatter.formatBearingDegrees(540f))
        assertNull(UnitFormatter.formatBearingDegrees(null))
        assertNull(UnitFormatter.formatBearingDegrees(Float.NaN))
    }

    @Test fun fixAgeFormatting() {
        assertEquals("Unknown age", UnitFormatter.formatFixAge(null))
        assertEquals("Unknown age", UnitFormatter.formatFixAge(-1L))
        assertEquals("Just now", UnitFormatter.formatFixAge(999L))
        assertEquals("1s ago", UnitFormatter.formatFixAge(1000L))
        assertEquals("59s ago", UnitFormatter.formatFixAge(59_999L))
        assertEquals("1m ago", UnitFormatter.formatFixAge(60_000L))
        assertEquals("59m ago", UnitFormatter.formatFixAge(3_599_000L))
        assertEquals("1h 0m ago", UnitFormatter.formatFixAge(3_600_000L))
        assertEquals("2h 5m ago", UnitFormatter.formatFixAge(7_500_000L))
    }
}
