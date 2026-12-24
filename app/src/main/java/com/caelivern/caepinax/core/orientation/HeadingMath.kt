package com.caelivern.caepinax.core.orientation

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin circular angle and heading formatting math.
 * Wraparound-safe across the 359° <-> 0° boundary.
 */
object HeadingMath {

    private val CARDINAL_8 = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    private val CARDINAL_8_FULL = arrayOf(
        "North", "Northeast", "East", "Southeast",
        "South", "Southwest", "West", "Northwest"
    )

    /** Normalizes any finite angle in degrees into [0.0, 360.0), avoiding -0.0 and 360.0. */
    fun normalizeDegrees(deg: Double): Double {
        if (!deg.isFinite()) return 0.0
        var r = deg % 360.0
        if (r < 0.0) r += 360.0
        if (r >= 360.0 || r == -0.0) r = 0.0
        return r
    }

    /** Normalizes any finite angle in degrees into [0f, 360f), avoiding -0f and 360f. */
    fun normalizeDegrees(deg: Float): Float {
        if (!deg.isFinite()) return 0f
        return normalizeDegrees(deg.toDouble()).toFloat().let { if (it >= 360f || it == -0f) 0f else it }
    }

    /**
     * Returns the signed shortest angular difference from [fromDeg] to [toDeg] in (-180.0, 180.0].
     * Example: 359° -> 1° returns +2.0; 1° -> 359° returns -2.0.
     */
    fun shortestAngularDelta(fromDeg: Double, toDeg: Double): Double {
        val diff = normalizeDegrees(toDeg) - normalizeDegrees(fromDeg)
        return when {
            diff > 180.0 -> diff - 360.0
            diff <= -180.0 -> diff + 360.0
            else -> diff
        }
    }

    /**
     * Geodesic circular exponential moving average along the shortest arc on S^1.
     * Snaps directly to [newDeg] when [previousDeg] is null.
     */
    fun circularSmoothDegrees(previousDeg: Double?, newDeg: Double, alpha: Double): Double {
        val target = normalizeDegrees(newDeg)
        if (previousDeg == null || !previousDeg.isFinite()) return target
        val clampedAlpha = alpha.coerceIn(0.0, 1.0)
        val delta = shortestAngularDelta(previousDeg, target)
        return normalizeDegrees(previousDeg + clampedAlpha * delta)
    }

    /** Formats a heading as 3-digit degrees ("000°".."359°"), never "360°", or "---°" when null. */
    fun formatHeadingDegrees(deg: Float?): String {
        if (deg == null || !deg.isFinite()) return "---°"
        val rounded = normalizeDegrees(deg.toDouble()).roundToInt() % 360
        return String.format(Locale.US, "%03d°", rounded)
    }

    /** 8-point cardinal/intercardinal abbreviation (N, NE, E, SE, S, SW, W, NW), or null when unknown. */
    fun cardinalDirection(deg: Float?): String? {
        if (deg == null || !deg.isFinite()) return null
        val norm = normalizeDegrees(deg.toDouble())
        val index = (((norm + 22.5) / 45.0).toInt()) % 8
        return CARDINAL_8[index]
    }

    fun cardinalFullName(deg: Float?): String? {
        if (deg == null || !deg.isFinite()) return null
        val norm = normalizeDegrees(deg.toDouble())
        val index = (((norm + 22.5) / 45.0).toInt()) % 8
        return CARDINAL_8_FULL[index]
    }

    /** Formats geomagnetic declination (positive = East, negative = West). */
    fun formatDeclination(declinationDeg: Float?): String? {
        if (declinationDeg == null || !declinationDeg.isFinite()) return null
        val rounded = (declinationDeg * 10f).roundToInt() / 10f
        return when {
            abs(rounded) < 0.05f -> "0.0°"
            rounded > 0f -> String.format(Locale.US, "+%.1f° E", rounded)
            else -> String.format(Locale.US, "-%.1f° W", abs(rounded))
        }
    }
}

/**
 * Tracks a continuous unwrapped angle across the 359° <-> 0° boundary so animated dials
 * always follow the shortest arc without a full backward spin.
 */
class ContinuousAngleTracker {
    private var continuousTarget: Float = 0f
    private var anchored: Boolean = false

    fun update(headingDeg: Float?): Float {
        if (headingDeg == null || !headingDeg.isFinite()) {
            anchored = false
            continuousTarget = 0f
            return 0f
        }
        if (!anchored) {
            continuousTarget = headingDeg
            anchored = true
        } else {
            val delta = HeadingMath.shortestAngularDelta(continuousTarget.toDouble(), headingDeg.toDouble())
            continuousTarget += delta.toFloat()
        }
        return continuousTarget
    }
}
