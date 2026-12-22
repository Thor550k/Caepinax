package com.caelivern.caepinax.core.orientation

import android.hardware.GeomagneticField

/**
 * Offline geomagnetic declination backed by Android's built-in [GeomagneticField] (WMM).
 * Requires zero network access, zero third-party dependencies, and zero external data files.
 */
class AndroidGeomagneticDeclinationProvider : MagneticDeclinationProvider {
    override fun declinationDegrees(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        timeMillis: Long
    ): Float? {
        if (!latitude.isFinite() || !longitude.isFinite() || !altitudeMeters.isFinite()) return null
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        return runCatching {
            GeomagneticField(
                latitude.toFloat(),
                longitude.toFloat(),
                altitudeMeters.toFloat(),
                timeMillis
            ).declination.takeIf { it.isFinite() }
        }.getOrNull()
    }
}
