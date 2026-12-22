package com.caelivern.caepinax.core.orientation

import com.caelivern.caepinax.core.location.MonotonicClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure-Kotlin, monotonic-timestamp compass classification and circular smoothing engine.
 *
 * - Never fabricates headings when hardware is absent or initializing.
 * - Uses monotonic elapsedRealtimeNanos for freshness; wall-clock time is never used for staleness.
 * - Uses wraparound-safe circular smoothing across 359° <-> 0°.
 * - Keeps magnetic heading completely standalone; true heading is computed only when a position-derived
 *   declination estimate is supplied.
 */
class CompassStateMachine(
    private val clock: MonotonicClock,
    private var config: CompassEvaluationConfig = CompassEvaluationConfig()
) {
    private var source: CompassSensorSource = CompassSensorSource.NONE
    private var unavailableReason: CompassUnavailableReason? = null
    private var accuracy: SensorAccuracyLevel = SensorAccuracyLevel.UNKNOWN
    private var latestField: MagneticFieldReading? = null
    private var latestFieldNanos: Long = 0L
    private var declination: DeclinationEstimate? = null
    private var latestSample: CompassHeadingSample? = null
    private var smoothedMagneticDeg: Double? = null
    private var sensorsStopped: Boolean = false

    private val _state = MutableStateFlow<CompassState>(CompassState.Initializing(CompassSensorSource.NONE))
    val state: StateFlow<CompassState> = _state.asStateFlow()

    @Synchronized
    fun onCapabilityDetected(
        sensorSource: CompassSensorSource,
        unavailable: CompassUnavailableReason?
    ) {
        source = sensorSource
        unavailableReason = unavailable
        if (unavailable != null || sensorSource == CompassSensorSource.NONE) {
            latestSample = null
            smoothedMagneticDeg = null
        }
        recompute()
    }

    @Synchronized
    fun onAccuracyChanged(newAccuracy: SensorAccuracyLevel) {
        accuracy = newAccuracy
        latestSample = latestSample?.copy(accuracy = newAccuracy)
        recompute()
    }

    @Synchronized
    fun onMagneticFieldSample(microTesla: Float, elapsedRealtimeNanos: Long) {
        if (!microTesla.isFinite() || microTesla < 0f || elapsedRealtimeNanos <= 0L) return
        val now = clock.elapsedRealtimeNanos()
        if (elapsedRealtimeNanos > now) return
        val anomalous = microTesla < config.minNormalMicroTesla || microTesla > config.maxNormalMicroTesla
        latestField = MagneticFieldReading(microTesla, anomalous)
        latestFieldNanos = elapsedRealtimeNanos
        latestSample = latestSample?.copy(magneticField = latestField)
        recompute()
    }

    @Synchronized
    fun onDeclinationUpdated(estimate: DeclinationEstimate?) {
        declination = estimate?.takeIf { it.declinationDeg.isFinite() }
        latestSample = latestSample?.let { sample ->
            val decl = declination
            sample.copy(
                trueHeadingDeg = decl?.let { HeadingMath.normalizeDegrees(sample.magneticHeadingDeg + it.declinationDeg) },
                declinationDeg = decl?.declinationDeg,
                declinationFromLiveFix = decl?.fromLiveFix ?: false
            )
        }
        recompute()
    }

    @Synchronized
    fun onHeadingSample(
        rawMagneticHeadingDeg: Float,
        pitchDeg: Float,
        rollDeg: Float,
        elapsedRealtimeNanos: Long,
        sampleAccuracy: SensorAccuracyLevel? = null,
        isSimulated: Boolean = false
    ): Boolean {
        if (unavailableReason != null || source == CompassSensorSource.NONE) return false
        if (!rawMagneticHeadingDeg.isFinite() || !pitchDeg.isFinite() || !rollDeg.isFinite()) return false
        if (elapsedRealtimeNanos <= 0L) return false
        val now = clock.elapsedRealtimeNanos()
        if (elapsedRealtimeNanos > now) return false

        val previous = latestSample
        if (previous != null && elapsedRealtimeNanos < previous.elapsedRealtimeNanos) return false

        if (sampleAccuracy != null) {
            accuracy = sampleAccuracy
        }

        // Reset smoothing anchor when recovering from stale/stopped/initializing state so we snap cleanly.
        val wasStale = sensorsStopped || (previous != null && ((now - previous.elapsedRealtimeNanos) / 1_000_000L) > config.freshnessLimitMs)
        val anchor = if (wasStale) null else smoothedMagneticDeg
        val smoothed = HeadingMath.circularSmoothDegrees(
            previousDeg = anchor,
            newDeg = rawMagneticHeadingDeg.toDouble(),
            alpha = config.smoothingAlpha
        )
        smoothedMagneticDeg = smoothed
        sensorsStopped = false

        val magDeg = smoothed.toFloat()
        val decl = declination
        val freshField = freshMagneticField(now)

        latestSample = CompassHeadingSample(
            magneticHeadingDeg = magDeg,
            trueHeadingDeg = decl?.let { HeadingMath.normalizeDegrees(magDeg + it.declinationDeg) },
            declinationDeg = decl?.declinationDeg,
            declinationFromLiveFix = decl?.fromLiveFix ?: false,
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            elapsedRealtimeNanos = elapsedRealtimeNanos,
            source = source,
            accuracy = accuracy,
            magneticField = freshField,
            isSimulated = isSimulated
        )
        recompute()
        return true
    }

    @Synchronized
    fun onSensorsStopped() {
        if (latestSample != null) {
            sensorsStopped = true
        }
        recompute()
    }

    @Synchronized
    fun onWatchdogTick() = recompute()

    private fun freshMagneticField(now: Long): MagneticFieldReading? {
        val field = latestField ?: return null
        val ageMs = (now - latestFieldNanos) / 1_000_000L
        return if (ageMs in 0L..config.freshnessLimitMs) field else null
    }

    private fun recompute() {
        val reason = unavailableReason
        if (reason != null || source == CompassSensorSource.NONE) {
            _state.value = CompassState.Unavailable(reason ?: CompassUnavailableReason.NO_MAGNETOMETER)
            return
        }

        val now = clock.elapsedRealtimeNanos()
        val sample = latestSample
        if (sample == null) {
            _state.value = when (accuracy) {
                SensorAccuracyLevel.UNRELIABLE -> CompassState.CalibrationRequired(
                    sample = null,
                    ageMillis = null,
                    reason = CompassCalibrationReason.SENSOR_UNRELIABLE
                )
                SensorAccuracyLevel.NO_CONTACT -> CompassState.CalibrationRequired(
                    sample = null,
                    ageMillis = null,
                    reason = CompassCalibrationReason.NO_CONTACT
                )
                else -> CompassState.Initializing(source)
            }
            return
        }

        val ageNanos = now - sample.elapsedRealtimeNanos
        if (ageNanos < 0L) {
            _state.value = CompassState.Stale(sample, null, CompassStaleReason.CLOCK_ANOMALY)
            return
        }
        val ageMs = ageNanos / 1_000_000L
        if (sensorsStopped) {
            _state.value = CompassState.Stale(sample, ageMs, CompassStaleReason.SENSOR_STOPPED)
            return
        }
        if (ageMs > config.freshnessLimitMs) {
            _state.value = CompassState.Stale(sample, ageMs, CompassStaleReason.READING_EXPIRED)
            return
        }

        val field = freshMagneticField(now) ?: sample.magneticField
        val severeInterference = field != null &&
            (field.magnitudeMicroTesla < config.severeLowMicroTesla || field.magnitudeMicroTesla > config.severeHighMicroTesla)
        val moderateInterference = field != null && field.isAnomalous

        _state.value = when {
            accuracy == SensorAccuracyLevel.NO_CONTACT ->
                CompassState.CalibrationRequired(sample, ageMs, CompassCalibrationReason.NO_CONTACT)

            accuracy == SensorAccuracyLevel.UNRELIABLE ->
                CompassState.CalibrationRequired(sample, ageMs, CompassCalibrationReason.SENSOR_UNRELIABLE)

            severeInterference ->
                CompassState.CalibrationRequired(sample, ageMs, CompassCalibrationReason.STRONG_INTERFERENCE)

            moderateInterference ->
                CompassState.Degraded(sample, ageMs, CompassDegradedReason.MAGNETIC_INTERFERENCE)

            accuracy == SensorAccuracyLevel.LOW ->
                CompassState.Degraded(sample, ageMs, CompassDegradedReason.LOW_ACCURACY)

            accuracy == SensorAccuracyLevel.MEDIUM || accuracy == SensorAccuracyLevel.UNKNOWN ->
                CompassState.Degraded(sample, ageMs, CompassDegradedReason.MEDIUM_ACCURACY)

            else ->
                CompassState.Reliable(sample, ageMs)
        }
    }
}
