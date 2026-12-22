package com.caelivern.caepinax.core.orientation

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

enum class DisplayRotation {
    ROTATION_0,
    ROTATION_90,
    ROTATION_180,
    ROTATION_270
}

data class EulerOrientation(
    val azimuthDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float
)

/**
 * Pure-Kotlin 3x3 rotation matrix, tilt-compensation, and 4-rotation display coordinate remapping.
 * Matches Android SensorManager matrix conventions so every tilt and rotation path is JVM-verifiable.
 */
object OrientationMatrixMath {

    const val AXIS_X = 1
    const val AXIS_Y = 2
    const val AXIS_Z = 3
    const val AXIS_MINUS_X = AXIS_X or 0x80
    const val AXIS_MINUS_Y = AXIS_Y or 0x80
    const val AXIS_MINUS_Z = AXIS_Z or 0x80

    private const val FREE_FALL_GRAVITY_SQ = 0.9604f // (0.1 * 9.8)^2
    private const val MIN_CROSS_NORM = 1e-4f
    private const val UPRIGHT_ENTER_PITCH_DEG = 70f
    private const val UPRIGHT_EXIT_PITCH_DEG = 60f

    /**
     * Converts a 3-, 4-, or 5-element TYPE_ROTATION_VECTOR quaternion into a 3x3 world rotation matrix.
     */
    fun rotationMatrixFromQuaternion(rv: FloatArray): FloatArray? {
        if (rv.size < 3) return null
        val q1 = rv[0]
        val q2 = rv[1]
        val q3 = rv[2]
        if (!q1.isFinite() || !q2.isFinite() || !q3.isFinite()) return null

        val q0 = if (rv.size >= 4 && rv[3].isFinite()) {
            rv[3]
        } else {
            val sq = 1.0f - q1 * q1 - q2 * q2 - q3 * q3
            if (sq > 0f) sqrt(sq) else 0f
        }
        val normSq = q0 * q0 + q1 * q1 + q2 * q2 + q3 * q3
        if (normSq < 1e-6f || !normSq.isFinite()) return null
        val invNorm = 1f / sqrt(normSq)
        val w = q0 * invNorm
        val x = q1 * invNorm
        val y = q2 * invNorm
        val z = q3 * invNorm

        val sqx = 2f * x * x
        val sqy = 2f * y * y
        val sqz = 2f * z * z
        val xy = 2f * x * y
        val xz = 2f * x * z
        val yz = 2f * y * z
        val wx = 2f * w * x
        val wy = 2f * w * y
        val wz = 2f * w * z

        return floatArrayOf(
            1f - sqy - sqz, xy - wz, xz + wy,
            xy + wz, 1f - sqx - sqz, yz - wx,
            xz - wy, yz + wx, 1f - sqx - sqy
        )
    }

    /**
     * Computes tilt-compensated 3x3 rotation matrix from accelerometer (gravity) and magnetometer vectors.
     * Matches Android SensorManager.getRotationMatrix conventions:
     * Row 0 = East (H = Mag x Accel), Row 1 = Magnetic North (M = A x H), Row 2 = Up (A = normalized Accel).
     */
    fun rotationMatrixFromAccelAndMag(accel: FloatArray, mag: FloatArray): FloatArray? {
        if (accel.size < 3 || mag.size < 3) return null
        val ax = accel[0]; val ay = accel[1]; val az = accel[2]
        val ex = mag[0]; val ey = mag[1]; val ez = mag[2]
        if (!ax.isFinite() || !ay.isFinite() || !az.isFinite() ||
            !ex.isFinite() || !ey.isFinite() || !ez.isFinite()
        ) return null

        val normASq = ax * ax + ay * ay + az * az
        if (normASq < FREE_FALL_GRAVITY_SQ) return null

        var hx = ey * az - ez * ay
        var hy = ez * ax - ex * az
        var hz = ex * ay - ey * ax
        val normH = sqrt(hx * hx + hy * hy + hz * hz)
        if (normH < MIN_CROSS_NORM) return null

        val invH = 1f / normH
        hx *= invH; hy *= invH; hz *= invH

        val invA = 1f / sqrt(normASq)
        val nax = ax * invA; val nay = ay * invA; val naz = az * invA

        val mx = nay * hz - naz * hy
        val my = naz * hx - nax * hz
        val mz = nax * hy - nay * hx

        return floatArrayOf(
            hx, hy, hz,
            mx, my, mz,
            nax, nay, naz
        )
    }

    /**
     * Remaps a 3x3 rotation matrix onto display axes, matching SensorManager.remapCoordinateSystem.
     */
    fun remapCoordinateSystem(inR: FloatArray, axisX: Int, axisY: Int): FloatArray? {
        if (inR.size != 9) return null
        if (axisX == axisY) return null
        val xIdx = (axisX and 0x7F) - 1
        val yIdx = (axisY and 0x7F) - 1
        if (xIdx !in 0..2 || yIdx !in 0..2 || xIdx == yIdx) return null

        val xSign = if ((axisX and 0x80) != 0) -1f else 1f
        val ySign = if ((axisY and 0x80) != 0) -1f else 1f

        val ux = floatArrayOf(0f, 0f, 0f).also { it[xIdx] = xSign }
        val uy = floatArrayOf(0f, 0f, 0f).also { it[yIdx] = ySign }
        val uz = floatArrayOf(
            ux[1] * uy[2] - ux[2] * uy[1],
            ux[2] * uy[0] - ux[0] * uy[2],
            ux[0] * uy[1] - ux[1] * uy[0]
        )

        val outR = FloatArray(9)
        for (row in 0..2) {
            val r0 = inR[row * 3]
            val r1 = inR[row * 3 + 1]
            val r2 = inR[row * 3 + 2]
            outR[row * 3] = r0 * ux[0] + r1 * ux[1] + r2 * ux[2]
            outR[row * 3 + 1] = r0 * uy[0] + r1 * uy[1] + r2 * uy[2]
            outR[row * 3 + 2] = r0 * uz[0] + r1 * uz[1] + r2 * uz[2]
        }
        return outR
    }

    /**
     * Computes tilt-compensated magnetic azimuth, pitch, and roll for any of the 4 display rotations.
     * Switches cleanly to upright sighting remapping with hysteresis when held nearly vertically (|pitch| >= 70°)
     * to prevent gimbal-lock azimuth jumps.
     */
    fun computeHeadingOrientation(
        worldRotationMatrix: FloatArray,
        displayRotation: DisplayRotation,
        wasUprightSighting: Boolean = false
    ): Pair<EulerOrientation, Boolean>? {
        if (worldRotationMatrix.size != 9) return null

        val (flatX, flatY) = when (displayRotation) {
            DisplayRotation.ROTATION_0 -> AXIS_X to AXIS_Y
            DisplayRotation.ROTATION_90 -> AXIS_Y to AXIS_MINUS_X
            DisplayRotation.ROTATION_180 -> AXIS_MINUS_X to AXIS_MINUS_Y
            DisplayRotation.ROTATION_270 -> AXIS_MINUS_Y to AXIS_X
        }
        val flatMatrix = remapCoordinateSystem(worldRotationMatrix, flatX, flatY) ?: return null
        val flatEuler = extractEulerDegrees(flatMatrix)

        val absPitch = abs(flatEuler.pitchDeg)
        val useUpright = if (wasUprightSighting) {
            absPitch > UPRIGHT_EXIT_PITCH_DEG
        } else {
            absPitch >= UPRIGHT_ENTER_PITCH_DEG
        }

        if (!useUpright) {
            return flatEuler to false
        }

        // Upright sighting mode: forward sighting vector points out the back of the device (-Z in device frame).
        val (upX, upY) = when (displayRotation) {
            DisplayRotation.ROTATION_0 -> AXIS_X to AXIS_MINUS_Z
            DisplayRotation.ROTATION_90 -> AXIS_Y to AXIS_MINUS_Z
            DisplayRotation.ROTATION_180 -> AXIS_MINUS_X to AXIS_MINUS_Z
            DisplayRotation.ROTATION_270 -> AXIS_MINUS_Y to AXIS_MINUS_Z
        }
        val uprightMatrix = remapCoordinateSystem(worldRotationMatrix, upX, upY) ?: return flatEuler to false
        val uprightEuler = extractEulerDegrees(uprightMatrix)
        return EulerOrientation(
            azimuthDeg = uprightEuler.azimuthDeg,
            pitchDeg = flatEuler.pitchDeg,
            rollDeg = flatEuler.rollDeg
        ) to true
    }

    private fun extractEulerDegrees(r: FloatArray): EulerOrientation {
        val azimuthRad = atan2(r[1].toDouble(), r[4].toDouble())
        val pitchRad = asin((-r[7].toDouble()).coerceIn(-1.0, 1.0))
        val rollRad = atan2(-r[6].toDouble(), r[8].toDouble())
        return EulerOrientation(
            azimuthDeg = HeadingMath.normalizeDegrees(Math.toDegrees(azimuthRad)).toFloat(),
            pitchDeg = Math.toDegrees(pitchRad).toFloat(),
            rollDeg = Math.toDegrees(rollRad).toFloat()
        )
    }
}
