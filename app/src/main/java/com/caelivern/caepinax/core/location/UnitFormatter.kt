package com.caelivern.caepinax.core.location

import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Locale-stable (Locale.US) metric / imperial formatting. Every function returns null for
 * unknown, non-finite, or physically invalid inputs so callers must display an explicit
 * "Unavailable" rather than a fabricated number.
 */
object UnitFormatter {
    const val METERS_PER_FOOT = 0.3048
    const val FEET_PER_METER = 1.0 / METERS_PER_FOOT
    const val METERS_PER_MILE = 1609.344
    const val KMH_PER_MPS = 3.6
    const val MPH_PER_MPS = 2.2369362920544

    fun metersToFeet(meters: Double): Double = meters * FEET_PER_METER

    fun formatDistance(meters: Double?, units: UnitSystem): String? {
        if (meters == null || !meters.isFinite() || meters < 0.0) return null
        return when (units) {
            UnitSystem.METRIC -> {
                if (meters < 999.5) {
                    String.format(Locale.US, "%d m", meters.roundToLong())
                } else {
                    formatLarge(meters / 1000.0, "km")
                }
            }

            UnitSystem.IMPERIAL -> {
                val feet = metersToFeet(meters)
                if (feet < 527.5) {
                    String.format(Locale.US, "%d ft", feet.roundToLong())
                } else {
                    formatLarge(meters / METERS_PER_MILE, "mi")
                }
            }
        }
    }

    private fun formatLarge(value: Double, unit: String): String = when {
        value < 9.995 -> String.format(Locale.US, "%.2f %s", value, unit)
        value < 99.95 -> String.format(Locale.US, "%.1f %s", value, unit)
        else -> String.format(Locale.US, "%.0f %s", value, unit)
    }

    fun formatAccuracy(meters: Float?, units: UnitSystem): String? {
        if (meters == null || !meters.isFinite() || meters <= 0f) return null
        val value = if (units == UnitSystem.METRIC) meters.toDouble() else metersToFeet(meters.toDouble())
        val unit = if (units == UnitSystem.METRIC) "m" else "ft"
        return if (value < 0.5) "< 1 $unit" else String.format(Locale.US, "±%d %s", value.roundToLong(), unit)
    }

    fun formatAltitude(meters: Double?, units: UnitSystem): String? {
        if (meters == null || !meters.isFinite()) return null
        val value = if (units == UnitSystem.METRIC) meters else metersToFeet(meters)
        val unit = if (units == UnitSystem.METRIC) "m" else "ft"
        return String.format(Locale.US, "%,d %s", value.roundToLong(), unit)
    }

    fun formatSpeed(metersPerSecond: Float?, units: UnitSystem): String? {
        if (metersPerSecond == null || !metersPerSecond.isFinite() || metersPerSecond < 0f) return null
        return if (units == UnitSystem.METRIC) {
            String.format(Locale.US, "%.1f km/h", metersPerSecond * KMH_PER_MPS)
        } else {
            String.format(Locale.US, "%.1f mph", metersPerSecond * MPH_PER_MPS)
        }
    }

    /** Formats a direction in degrees [0,360) with an 8-point cardinal (e.g. "042° NE"). */
    fun formatBearingDegrees(degrees: Float?): String? {
        if (degrees == null || !degrees.isFinite()) return null
        val normalized = ((degrees.toDouble() % 360.0) + 360.0) % 360.0
        val rounded = normalized.roundToInt() % 360
        val cardinals = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val index = ((rounded + 22.5) / 45.0).toInt() % 8
        return String.format(Locale.US, "%03d° %s", rounded, cardinals[index])
    }

    fun formatFixAge(ageMillis: Long?): String {
        if (ageMillis == null || ageMillis < 0L) return "Unknown age"
        val seconds = ageMillis / 1000L
        return when {
            ageMillis < 1000L -> "Just now"
            seconds < 60L -> "${seconds}s ago"
            seconds < 3600L -> "${seconds / 60L}m ago"
            else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m ago"
        }
    }
}
