package com.caelivern.caepinax.core.orientation

/**
 * Offline geomagnetic declination provider (degrees East positive, West negative).
 * Returns null if declination cannot be computed reliably.
 */
fun interface MagneticDeclinationProvider {
    fun declinationDegrees(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        timeMillis: Long
    ): Float?
}
