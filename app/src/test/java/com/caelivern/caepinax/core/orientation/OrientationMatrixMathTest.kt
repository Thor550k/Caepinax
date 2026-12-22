package com.caelivern.caepinax.core.orientation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class OrientationMatrixMathTest {

    private fun assertAngleClose(expectedDeg: Double, actualDeg: Float, toleranceDeg: Double = 1.5) {
        val diff = abs(HeadingMath.shortestAngularDelta(expectedDeg, actualDeg.toDouble()))
        assertTrue(
            "Expected angle ~$expectedDeg° (within $toleranceDeg°), was $actualDeg° (diff=$diff°)",
            diff <= toleranceDeg
        )
    }

    /**
     * Synthesizes device-frame accelerometer and magnetometer vectors for a device facing [headingDeg]
     * (clockwise from Magnetic North), tilted by [pitchDeg] (nose up) and [rollDeg] (right edge down).
     */
    private fun syntheticAccelAndMag(
        headingDeg: Double,
        pitchDeg: Double = 0.0,
        rollDeg: Double = 0.0
    ): Pair<FloatArray, FloatArray> {
        // World vectors in ENU (East=+X, North=+Y, Up=+Z):
        // Gravity reaction (accelerometer at rest) = (0, 0, +9.81)
        // Earth magnetic field in Northern Hemisphere (dip 60° downward) = (0, +25, -43.3) µT
        val gWorld = doubleArrayOf(0.0, 0.0, 9.81)
        val mWorld = doubleArrayOf(0.0, 25.0, -43.3)

        // Device-to-World R = Rz(-heading) * Rx(pitch) * Ry(roll)
        // World-to-Device R^T transforms world vectors into device coordinates.
        val psi = -headingDeg * PI / 180.0
        val theta = pitchDeg * PI / 180.0
        val phi = rollDeg * PI / 180.0

        val cz = cos(psi); val sz = sin(psi)
        val cx = cos(theta); val sx = sin(theta)
        val cy = cos(phi); val sy = sin(phi)

        // R = Rz(psi) * Rx(theta) * Ry(phi)
        val r00 = cz * cy - sz * sx * sy
        val r01 = -sz * cx
        val r02 = cz * sy + sz * sx * cy
        val r10 = sz * cy + cz * sx * sy
        val r11 = cz * cx
        val r12 = sz * sy - cz * sx * cy
        val r20 = -cx * sy
        val r21 = sx
        val r22 = cx * cy

        fun toDevice(v: DoubleArray): FloatArray = floatArrayOf(
            (r00 * v[0] + r10 * v[1] + r20 * v[2]).toFloat(),
            (r01 * v[0] + r11 * v[1] + r21 * v[2]).toFloat(),
            (r02 * v[0] + r12 * v[1] + r22 * v[2]).toFloat()
        )
        return toDevice(gWorld) to toDevice(mWorld)
    }

    @Test
    fun flatAccelAndMagComputesExactCardinalHeadings() {
        for (expected in listOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0)) {
            val (accel, mag) = syntheticAccelAndMag(headingDeg = expected)
            val matrix = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel, mag)
            assertNotNull(matrix)
            val (euler, upright) = OrientationMatrixMath.computeHeadingOrientation(matrix!!, DisplayRotation.ROTATION_0)!!
            assertFalse(upright)
            assertAngleClose(expected, euler.azimuthDeg)
        }
    }

    @Test
    fun tiltCompensationPreservesHeadingUnderPitchAndRoll() {
        val (accel, mag) = syntheticAccelAndMag(headingDeg = 63.0, pitchDeg = 30.0, rollDeg = -25.0)
        val matrix = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel, mag)!!
        val (euler, upright) = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_0)!!
        assertFalse(upright)
        assertAngleClose(63.0, euler.azimuthDeg, toleranceDeg = 2.0)
    }

    @Test
    fun allFourDisplayRotationsRemapHeadingConsistently() {
        // Device natural +Y points North (0°):
        // - ROTATION_0 (portrait): top of screen is +Y -> 0°
        // - ROTATION_90 (landscape left, screen rotated 90° CCW): top of screen is -X (West) -> 270°
        // - ROTATION_180 (upside down): top of screen is -Y (South) -> 180°
        // - ROTATION_270 (landscape right, screen rotated 90° CW): top of screen is +X (East) -> 90°
        val (accel, mag) = syntheticAccelAndMag(headingDeg = 0.0)
        val matrix = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel, mag)!!

        val r0 = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_0)!!.first
        val r90 = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_90)!!.first
        val r180 = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_180)!!.first
        val r270 = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_270)!!.first

        assertAngleClose(0.0, r0.azimuthDeg)
        assertAngleClose(270.0, r90.azimuthDeg)
        assertAngleClose(180.0, r180.azimuthDeg)
        assertAngleClose(90.0, r270.azimuthDeg)
    }

    @Test
    fun steepUprightSightingTiltActivatesUprightRemappingWithHysteresis() {
        val (accel, mag) = syntheticAccelAndMag(headingDeg = 120.0, pitchDeg = 78.0, rollDeg = 0.0)
        val matrix = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel, mag)!!
        val (euler, upright) = OrientationMatrixMath.computeHeadingOrientation(matrix, DisplayRotation.ROTATION_0, wasUprightSighting = false)!!
        assertTrue("Expected upright sighting mode above 70° pitch", upright)
        assertAngleClose(120.0, euler.azimuthDeg, toleranceDeg = 2.5)

        // At 65° pitch, hysteresis should preserve upright mode when already in upright mode.
        val (accel65, mag65) = syntheticAccelAndMag(headingDeg = 120.0, pitchDeg = 65.0, rollDeg = 0.0)
        val matrix65 = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel65, mag65)!!
        val (_, stillUpright) = OrientationMatrixMath.computeHeadingOrientation(matrix65, DisplayRotation.ROTATION_0, wasUprightSighting = true)!!
        assertTrue("Hysteresis must retain upright mode at 65° pitch", stillUpright)
    }

    @Test
    fun quaternionMatrixHandles3And4ElementVectorsAndRejectsInvalid() {
        // Identity quaternion (facing North, flat)
        val m3 = OrientationMatrixMath.rotationMatrixFromQuaternion(floatArrayOf(0f, 0f, 0f))!!
        val e3 = OrientationMatrixMath.computeHeadingOrientation(m3, DisplayRotation.ROTATION_0)!!.first
        assertAngleClose(0.0, e3.azimuthDeg)

        // 90° clockwise yaw around Z -> q = (0, 0, -sin(45°), cos(45°)) -> facing East (90°)
        val s = sin(PI / 4.0).toFloat()
        val c = cos(PI / 4.0).toFloat()
        val m4 = OrientationMatrixMath.rotationMatrixFromQuaternion(floatArrayOf(0f, 0f, -s, c))!!
        val e4 = OrientationMatrixMath.computeHeadingOrientation(m4, DisplayRotation.ROTATION_0)!!.first
        assertAngleClose(90.0, e4.azimuthDeg)

        assertNull(OrientationMatrixMath.rotationMatrixFromQuaternion(floatArrayOf(Float.NaN, 0f, 0f)))
        assertNull(OrientationMatrixMath.rotationMatrixFromQuaternion(floatArrayOf(0f, 0f)))
    }

    @Test
    fun freeFallAndDegenerateVectorsReturnNull() {
        assertNull(OrientationMatrixMath.rotationMatrixFromAccelAndMag(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 25f, -40f)))
        assertNull(OrientationMatrixMath.rotationMatrixFromAccelAndMag(floatArrayOf(0f, 0f, 9.81f), floatArrayOf(0f, 0f, -40f)))
        assertNull(OrientationMatrixMath.rotationMatrixFromAccelAndMag(floatArrayOf(Float.NaN, 0f, 9.81f), floatArrayOf(0f, 25f, -40f)))
    }
}
