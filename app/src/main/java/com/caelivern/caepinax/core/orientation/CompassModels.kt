package com.caelivern.caepinax.core.orientation

enum class CompassSensorSource(val displayLabel: String) {
    ROTATION_VECTOR("Rotation vector (magnetometer-backed)"),
    ACCELEROMETER_MAGNETOMETER("Accelerometer + Magnetometer"),
    NONE("No magnetic sensor")
}

enum class SensorAccuracyLevel {
    HIGH,
    MEDIUM,
    LOW,
    UNRELIABLE,
    NO_CONTACT,
    UNKNOWN
}

enum class CompassUnavailableReason {
    NO_MAGNETOMETER,
    MISSING_ACCELEROMETER_FALLBACK,
    SENSOR_SERVICE_UNAVAILABLE
}

enum class CompassDegradedReason {
    MEDIUM_ACCURACY,
    LOW_ACCURACY,
    MAGNETIC_INTERFERENCE
}

enum class CompassCalibrationReason {
    SENSOR_UNRELIABLE,
    NO_CONTACT,
    STRONG_INTERFERENCE
}

enum class CompassStaleReason {
    READING_EXPIRED,
    CLOCK_ANOMALY,
    SENSOR_STOPPED
}

data class MagneticFieldReading(
    val magnitudeMicroTesla: Float,
    val isAnomalous: Boolean
)

data class DeclinationEstimate(
    val declinationDeg: Float,
    val fromLiveFix: Boolean
)

data class CompassCapability(
    val source: CompassSensorSource = CompassSensorSource.NONE,
    val unavailableReason: CompassUnavailableReason? = null,
    val hasMagnetometer: Boolean = false,
    val hasRotationVector: Boolean = false,
    val hasAccelerometer: Boolean = false
)

data class CompassEvaluationConfig(
    val freshnessLimitMs: Long = 3_000L,
    val smoothingAlpha: Double = 0.22,
    val minNormalMicroTesla: Float = 20f,
    val maxNormalMicroTesla: Float = 75f,
    val severeLowMicroTesla: Float = 10f,
    val severeHighMicroTesla: Float = 120f
)

data class CompassHeadingSample(
    val magneticHeadingDeg: Float,
    val trueHeadingDeg: Float?,
    val declinationDeg: Float?,
    val declinationFromLiveFix: Boolean,
    val pitchDeg: Float,
    val rollDeg: Float,
    val elapsedRealtimeNanos: Long,
    val source: CompassSensorSource,
    val accuracy: SensorAccuracyLevel,
    val magneticField: MagneticFieldReading?,
    val isSimulated: Boolean = false
)

sealed interface CompassState {
    /** Waiting for the first valid magnetic reading. Never fabricates a heading. */
    data class Initializing(
        val source: CompassSensorSource
    ) : CompassState

    /** Fresh, high-accuracy magnetic reading within normal geomagnetic field bounds. */
    data class Reliable(
        val sample: CompassHeadingSample,
        val ageMillis: Long
    ) : CompassState

    /** Fresh reading with reduced accuracy or moderate local magnetic interference. */
    data class Degraded(
        val sample: CompassHeadingSample,
        val ageMillis: Long,
        val reason: CompassDegradedReason
    ) : CompassState

    /** Sensor reports unreliable/no-contact or strong magnetic interference; advisory calibration recommended. */
    data class CalibrationRequired(
        val sample: CompassHeadingSample?,
        val ageMillis: Long?,
        val reason: CompassCalibrationReason
    ) : CompassState

    /** Reading exceeded freshness limit or sensors stopped; reference only, never reliable. */
    data class Stale(
        val lastSample: CompassHeadingSample,
        val ageMillis: Long?,
        val reason: CompassStaleReason
    ) : CompassState

    /** Hardware does not support a magnetic north reference. */
    data class Unavailable(
        val reason: CompassUnavailableReason
    ) : CompassState
}

/** True ONLY for [CompassState.Reliable]. Stale, degraded, calibration-required, and unavailable states are never trustworthy. */
val CompassState.isTrustworthy: Boolean get() = this is CompassState.Reliable

fun CompassState.displaySampleOrNull(): CompassHeadingSample? = when (this) {
    is CompassState.Reliable -> sample
    is CompassState.Degraded -> sample
    is CompassState.CalibrationRequired -> sample
    is CompassState.Stale -> lastSample
    is CompassState.Initializing, is CompassState.Unavailable -> null
}

/**
 * Four-way orientation separation model:
 * - [compass]: magnetic heading + optional declination-derived true heading
 * - [gpsCourseDeg]: GNSS movement course over ground (LiveFix moving only; null when stationary/no live GPS)
 * - [mapRotationDeg]: map viewport azimuth (0° North-Up in Phase 3, decoupled from device heading)
 */
data class OrientationTelemetrySnapshot(
    val compass: CompassState,
    val gpsCourseDeg: Float?,
    val mapRotationDeg: Float = 0f
)
