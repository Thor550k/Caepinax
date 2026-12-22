package com.caelivern.caepinax.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateFormatterTest {
    private val reg = CoordinateFormatterRegistry()
    private fun fmt(lat: Double, lon: Double, id: String) = reg.format(GeoPoint(lat, lon), id)

    @Test fun ddFormatsHemispheresAndFiveDecimals() {
        val f = fmt(37.8651, -119.53833, "DD")
        assertEquals("37.86510° N", f.latitudeText)
        assertEquals("119.53833° W", f.longitudeText)
        assertEquals("37.86510° N, 119.53833° W", f.combined)
    }

    @Test fun southernAndEasternHemispheres() {
        val f = fmt(-33.8688, 151.2093, "DD")
        assertEquals("33.86880° S", f.latitudeText)
        assertEquals("151.20930° E", f.longitudeText)
    }

    @Test fun negativeZeroIsNormalizedToNorthEast() {
        val f = fmt(-0.0, -0.0, "DD")
        assertEquals("0.00000° N", f.latitudeText)
        assertEquals("0.00000° E", f.longitudeText)
        assertEquals("0°00.000' N", fmt(-0.0, 0.0, "DDM").latitudeText)
        assertEquals("0°00'00.0\" E", fmt(0.0, -0.0, "DMS").longitudeText)
    }

    @Test fun ddmMatchesApprovedExample() {
        val f = fmt(37.8651, -119.538333, "DDM")
        assertEquals("37°51.906' N", f.latitudeText)
        assertEquals("119°32.300' W", f.longitudeText)
    }

    @Test fun dmsMatchesApprovedExample() {
        val f = fmt(37.865111, -119.538333, "DMS")
        assertEquals("37°51'54.4\" N", f.latitudeText)
        assertEquals("119°32'18.0\" W", f.longitudeText)
    }

    @Test fun ddmRoundingCarriesIntoDegreesNeverSixtyMinutes() {
        val f = fmt(37.9999999, 10.0, "DDM")
        assertEquals("38°00.000' N", f.latitudeText)
        assertTrue(!f.latitudeText.contains("60.000"))
    }

    @Test fun dmsRoundingCarriesThroughSecondsMinutesDegrees() {
        // 37 deg 59' 59.99" rounds up to 38 deg 00' 00.0"
        val f = fmt(37.0 + 59.0 / 60.0 + 59.99 / 3600.0, 0.0, "DMS")
        assertEquals("38°00'00.0\" N", f.latitudeText)
        val g = fmt(10.0 + 0.0 / 60.0 + 59.97 / 3600.0, 0.0, "DMS")
        assertEquals("10°01'00.0\" N", g.latitudeText)
    }

    @Test fun extremeBoundariesFormat() {
        assertEquals("90.00000° N", fmt(90.0, 180.0, "DD").latitudeText)
        assertEquals("180.00000° E", fmt(90.0, 180.0, "DD").longitudeText)
        assertEquals("90°00.000' S", fmt(-90.0, -180.0, "DDM").latitudeText)
        assertEquals("180°00'00.0\" W", fmt(-90.0, -180.0, "DMS").longitudeText)
    }

    @Test fun invalidPointsAreRejected() {
        assertNull(GeoPoint.createOrNull(90.0001, 0.0))
        assertNull(GeoPoint.createOrNull(0.0, 180.0001))
        assertNull(GeoPoint.createOrNull(Double.NaN, 0.0))
        assertNull(GeoPoint.createOrNull(0.0, Double.POSITIVE_INFINITY))
        assertNotNull(GeoPoint.createOrNull(-90.0, -180.0))
    }

    @Test fun parseRoundTripsAllThreeFormats() {
        val p = GeoPoint(37.86511, -119.53833)
        for (id in listOf("DD", "DDM", "DMS")) {
            val text = reg.format(p, id).combined
            val parsed = reg.get(id)!!.parse(text)
            assertNotNull("$id failed to parse $text", parsed)
            assertEquals(p.latitude, parsed!!.latitude, 0.0002)
            assertEquals(p.longitude, parsed.longitude, 0.0002)
        }
    }

    @Test fun parseAcceptsSignedDecimalAndHemisphereStyles() {
        val a = reg.parseAny("37.8651, -119.5383")!!
        assertEquals(-119.5383, a.longitude, 1e-9)
        val b = reg.parseAny("37.8651° N, 119.5383° W")!!
        assertEquals(-119.5383, b.longitude, 1e-9)
        val c = reg.parseAny("37°51'54.4\" N 119°32'18.0\" W")!!
        assertEquals(37.865111, c.latitude, 1e-4)
        assertEquals(-119.538333, c.longitude, 1e-4)
        val d = reg.parseAny("S 33.8688, E 151.2093")!!
        assertEquals(-33.8688, d.latitude, 1e-9)
    }

    @Test fun parseRejectsInvalidInput() {
        val bad = listOf(
            "", "garbage", "NaN, NaN", "91, 0", "0, 181", "-37° S, 10° E", "37 60.0' N, 10° E",
            "37°10'60.0\" N, 10° E", "1e2, 5", "37° N", "37° N, 119° N", "37, 119, 5"
        )
        for (s in bad) assertNull("expected rejection of '$s'", reg.parseAny(s))
    }

    @Test fun dmsParserRejectsFractionalMinutesWithSeconds() {
        assertNull(DmsCoordinateFormatter.parse("37°51.5'54\" N, 119°32'18\" W"))
    }

    @Test fun registryIsExtensibleWithoutImplementingUtmOrMgrs() {
        assertEquals(listOf("DD", "DMS", "DDM"), reg.registeredIds())
        assertNull(reg.get("UTM"))
        assertNull(reg.get("MGRS"))
        val custom = object : CoordinateNotationFormatter {
            override val formatId = "TEST"
            override fun format(point: GeoPoint) = FormattedCoordinate("a", "b", "a b", "TEST")
            override fun parse(input: String): GeoPoint? = null
        }
        reg.register(custom)
        assertEquals("a b", reg.format(GeoPoint(1.0, 1.0), "TEST").combined)
        // Unknown format ids fall back to DD instead of crashing.
        assertEquals("1.00000° N", reg.format(GeoPoint(1.0, 1.0), "UNKNOWN").latitudeText)
    }
}
