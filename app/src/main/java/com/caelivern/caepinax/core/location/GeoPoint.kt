package com.caelivern.caepinax.core.location

import kotlin.math.abs

/**
 * Canonical WGS84 geographic point. Latitude/longitude must be finite and within geographic limits.
 */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(isValidLatitude(latitude)) { "Latitude out of range: $latitude" }
        require(isValidLongitude(longitude)) { "Longitude out of range: $longitude" }
    }

    companion object {
        fun isValidLatitude(value: Double): Boolean = value.isFinite() && value >= -90.0 && value <= 90.0
        fun isValidLongitude(value: Double): Boolean = value.isFinite() && value >= -180.0 && value <= 180.0

        fun createOrNull(latitude: Double, longitude: Double): GeoPoint? =
            if (isValidLatitude(latitude) && isValidLongitude(longitude)) GeoPoint(latitude, longitude) else null
    }
}

/** Normalizes negative zero to positive zero. */
fun normalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value

internal fun isNegligible(value: Double): Boolean = abs(value) < 1e-12
