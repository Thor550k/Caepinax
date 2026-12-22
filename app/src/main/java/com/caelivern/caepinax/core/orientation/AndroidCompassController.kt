package com.caelivern.caepinax.core.orientation

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import com.caelivern.caepinax.core.location.AndroidMonotonicClock
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.location.displaySampleOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

interface CompassTelemetryController {
    val state: StateFlow<CompassState>
    val capability: StateFlow<CompassCapability>
    fun setForegroundActive(active: Boolean)
    fun setConsumerActive(active: Boolean, highRate: Boolean)
    fun setDisplayRotation(rotation: DisplayRotation)
    fun updateLocationReference(locationState: LocationState)
}

/**
 * Lifecycle-aware, standalone offline magnetic compass controller built on native [SensorManager].
 *
 * Sensor selection & fallback policy:
 * - Never uses TYPE_GAME_ROTATION_VECTOR (no magnetic reference) or deprecated TYPE_ORIENTATION.
 * - Requires physical TYPE_MAGNETIC_FIELD; if absent, reports Unavailable(NO_MAGNETOMETER).
 * - Primary: TYPE_ROTATION_VECTOR (+ TYPE_MAGNETIC_FIELD for µT field strength & magnetometer accuracy).
 * - Fallback: TYPE_ACCELEROMETER + TYPE_MAGNETIC_FIELD via tilt-compensated rotation matrix.
 *
 * Resource policy:
 * - Registers listeners and the 500 ms monotonic staleness watchdog ONLY when foregroundActive && consumerActive.
 * - Uses bounded SENSOR_DELAY_UI on the Compass screen and SENSOR_DELAY_NORMAL on the Map HUD pill.
 */
class AndroidCompassController(
    context: Context,
    private val clock: MonotonicClock = AndroidMonotonicClock(context.applicationContext),
    private val declinationProvider: MagneticDeclinationProvider = AndroidGeomagneticDeclinationProvider(),
    private val config: CompassEvaluationConfig = CompassEvaluationConfig(),
    capabilityOverride: CompassCapability? = null
) : CompassTelemetryController, SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager: SensorManager? =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val magnetometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val rotationVector: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val machine = CompassStateMachine(clock, config)
    override val state: StateFlow<CompassState> = machine.state

    private val detectedCapability: CompassCapability = capabilityOverride ?: detectCapability()
    private val _capability = MutableStateFlow(detectedCapability)
    override val capability: StateFlow<CompassCapability> = _capability.asStateFlow()

    private var foregroundActive = false
    private var consumerActive = false
    private var requestedHighRate = false
    private var registered = false
    private var registeredHighRate = false
    private var displayRotation = DisplayRotation.ROTATION_0
    private var isUprightSighting = false

    private var scope: CoroutineScope? = null
    private var watchdog: Job? = null

    private var lastAccel: FloatArray? = null
    private var lastMag: FloatArray? = null
    private var magAccuracy: SensorAccuracyLevel = SensorAccuracyLevel.UNKNOWN
    private var rvAccuracy: SensorAccuracyLevel = SensorAccuracyLevel.UNKNOWN

    /** Exposed for lifecycle verification tests. */
    val isSensorRegistered: Boolean get() = registered

    init {
        machine.onCapabilityDetected(
            sensorSource = detectedCapability.source,
            unavailable = detectedCapability.unavailableReason
        )
    }

    private fun detectCapability(): CompassCapability {
        if (sensorManager == null) {
            return CompassCapability(
                source = CompassSensorSource.NONE,
                unavailableReason = CompassUnavailableReason.SENSOR_SERVICE_UNAVAILABLE
            )
        }
        val hasMag = magnetometer != null
        val hasRv = rotationVector != null
        val hasAccel = accelerometer != null
        return when {
            !hasMag -> CompassCapability(
                source = CompassSensorSource.NONE,
                unavailableReason = CompassUnavailableReason.NO_MAGNETOMETER,
                hasMagnetometer = false,
                hasRotationVector = hasRv,
                hasAccelerometer = hasAccel
            )

            hasRv -> CompassCapability(
                source = CompassSensorSource.ROTATION_VECTOR,
                unavailableReason = null,
                hasMagnetometer = true,
                hasRotationVector = true,
                hasAccelerometer = hasAccel
            )

            hasAccel -> CompassCapability(
                source = CompassSensorSource.ACCELEROMETER_MAGNETOMETER,
                unavailableReason = null,
                hasMagnetometer = true,
                hasRotationVector = false,
                hasAccelerometer = true
            )

            else -> CompassCapability(
                source = CompassSensorSource.NONE,
                unavailableReason = CompassUnavailableReason.MISSING_ACCELEROMETER_FALLBACK,
                hasMagnetometer = true,
                hasRotationVector = false,
                hasAccelerometer = false
            )
        }
    }

    override fun setForegroundActive(active: Boolean) {
        if (foregroundActive == active) return
        foregroundActive = active
        reconcileRegistration()
    }

    override fun setConsumerActive(active: Boolean, highRate: Boolean) {
        if (consumerActive == active && requestedHighRate == highRate) return
        consumerActive = active
        requestedHighRate = highRate
        reconcileRegistration()
    }

    override fun setDisplayRotation(rotation: DisplayRotation) {
        displayRotation = rotation
    }

    override fun updateLocationReference(locationState: LocationState) {
        val sample = locationState.displaySampleOrNull()
        if (sample == null) {
            machine.onDeclinationUpdated(null)
            return
        }
        val decl = declinationProvider.declinationDegrees(
            latitude = sample.point.latitude,
            longitude = sample.point.longitude,
            altitudeMeters = sample.altitudeMeters ?: 0.0,
            timeMillis = System.currentTimeMillis()
        )
        if (decl == null) {
            machine.onDeclinationUpdated(null)
        } else {
            machine.onDeclinationUpdated(
                DeclinationEstimate(
                    declinationDeg = decl,
                    fromLiveFix = locationState is LocationState.LiveFix
                )
            )
        }
    }

    private fun reconcileRegistration() {
        val shouldRun = foregroundActive && consumerActive && detectedCapability.unavailableReason == null
        if (!shouldRun) {
            if (registered) {
                unregisterAll()
                machine.onSensorsStopped()
            }
            return
        }

        if (registered && registeredHighRate == requestedHighRate) return
        if (registered) {
            unregisterAll()
        }
        registerActiveSensors(requestedHighRate)
    }

    private fun registerActiveSensors(highRate: Boolean) {
        val sm = sensorManager ?: return
        val delayUs = if (highRate) SensorManager.SENSOR_DELAY_UI else SensorManager.SENSOR_DELAY_NORMAL
        when (detectedCapability.source) {
            CompassSensorSource.ROTATION_VECTOR -> {
                rotationVector?.let { sm.registerListener(this, it, delayUs) }
                // Also listen to magnetometer at NORMAL rate to track ambient µT & magnetometer accuracy.
                magnetometer?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
            }

            CompassSensorSource.ACCELEROMETER_MAGNETOMETER -> {
                accelerometer?.let { sm.registerListener(this, it, delayUs) }
                magnetometer?.let { sm.registerListener(this, it, delayUs) }
            }

            CompassSensorSource.NONE -> return
        }
        registered = true
        registeredHighRate = highRate
        startWatchdog()
    }

    private fun unregisterAll() {
        runCatching { sensorManager?.unregisterListener(this) }
        registered = false
        registeredHighRate = false
        lastAccel = null
        lastMag = null
        watchdog?.cancel()
        watchdog = null
        scope?.cancel()
        scope = null
    }

    private fun startWatchdog() {
        watchdog?.cancel()
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            watchdog = s.launch {
                while (isActive) {
                    delay(WATCHDOG_INTERVAL_MS)
                    machine.onWatchdogTick()
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val nowNanos = clock.elapsedRealtimeNanos()
        val eventNanos = if (event.timestamp in 1L..nowNanos) event.timestamp else nowNanos

        when (event.sensor.type) {
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magAccuracy = mapAndroidAccuracy(event.accuracy)
                val x = event.values.getOrNull(0) ?: return
                val y = event.values.getOrNull(1) ?: return
                val z = event.values.getOrNull(2) ?: return
                val microTesla = sqrt(x * x + y * y + z * z)
                machine.onMagneticFieldSample(microTesla, eventNanos)
                if (detectedCapability.source == CompassSensorSource.ACCELEROMETER_MAGNETOMETER) {
                    lastMag = floatArrayOf(x, y, z)
                    tryEmitAccelMagHeading(eventNanos)
                } else {
                    machine.onAccuracyChanged(combinedAccuracy())
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                if (detectedCapability.source == CompassSensorSource.ACCELEROMETER_MAGNETOMETER) {
                    val x = event.values.getOrNull(0) ?: return
                    val y = event.values.getOrNull(1) ?: return
                    val z = event.values.getOrNull(2) ?: return
                    lastAccel = floatArrayOf(x, y, z)
                    tryEmitAccelMagHeading(eventNanos)
                }
            }

            Sensor.TYPE_ROTATION_VECTOR -> {
                if (detectedCapability.source == CompassSensorSource.ROTATION_VECTOR) {
                    rvAccuracy = mapAndroidAccuracy(event.accuracy)
                    val matrix = OrientationMatrixMath.rotationMatrixFromQuaternion(event.values) ?: return
                    emitMatrixHeading(matrix, eventNanos, combinedAccuracy())
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor == null) return
        val mapped = mapAndroidAccuracy(accuracy)
        when (sensor.type) {
            Sensor.TYPE_MAGNETIC_FIELD -> magAccuracy = mapped
            Sensor.TYPE_ROTATION_VECTOR -> rvAccuracy = mapped
            else -> return
        }
        machine.onAccuracyChanged(combinedAccuracy())
    }

    private fun tryEmitAccelMagHeading(eventNanos: Long) {
        val accel = lastAccel ?: return
        val mag = lastMag ?: return
        val matrix = OrientationMatrixMath.rotationMatrixFromAccelAndMag(accel, mag) ?: return
        emitMatrixHeading(matrix, eventNanos, magAccuracy)
    }

    private fun emitMatrixHeading(matrix: FloatArray, eventNanos: Long, accuracy: SensorAccuracyLevel) {
        val computed = OrientationMatrixMath.computeHeadingOrientation(
            worldRotationMatrix = matrix,
            displayRotation = displayRotation,
            wasUprightSighting = isUprightSighting
        ) ?: return
        val (euler, upright) = computed
        isUprightSighting = upright
        machine.onHeadingSample(
            rawMagneticHeadingDeg = euler.azimuthDeg,
            pitchDeg = euler.pitchDeg,
            rollDeg = euler.rollDeg,
            elapsedRealtimeNanos = eventNanos,
            sampleAccuracy = accuracy,
            isSimulated = false
        )
    }

    private fun combinedAccuracy(): SensorAccuracyLevel {
        if (detectedCapability.source == CompassSensorSource.ACCELEROMETER_MAGNETOMETER) return magAccuracy
        if (magAccuracy == SensorAccuracyLevel.UNKNOWN) return rvAccuracy
        if (rvAccuracy == SensorAccuracyLevel.UNKNOWN) return magAccuracy
        return worstAccuracy(magAccuracy, rvAccuracy)
    }

    /**
     * Deterministic simulated input entry point for instrumented verification tests ONLY.
     * Samples injected here are explicitly tagged [CompassHeadingSample.isSimulated] = true.
     */
    internal fun onSimulatedSensorInput(
        magneticHeadingDeg: Float,
        pitchDeg: Float = 0f,
        rollDeg: Float = 0f,
        accuracy: SensorAccuracyLevel = SensorAccuracyLevel.HIGH,
        microTesla: Float? = 48f,
        elapsedRealtimeNanos: Long = clock.elapsedRealtimeNanos()
    ) {
        if (microTesla != null) {
            machine.onMagneticFieldSample(microTesla, elapsedRealtimeNanos)
        }
        machine.onHeadingSample(
            rawMagneticHeadingDeg = magneticHeadingDeg,
            pitchDeg = pitchDeg,
            rollDeg = rollDeg,
            elapsedRealtimeNanos = elapsedRealtimeNanos,
            sampleAccuracy = accuracy,
            isSimulated = true
        )
    }

    internal fun tickWatchdogForTest() = machine.onWatchdogTick()

    companion object {
        private const val WATCHDOG_INTERVAL_MS = 500L

        fun mapAndroidAccuracy(accuracy: Int): SensorAccuracyLevel = when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> SensorAccuracyLevel.HIGH
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> SensorAccuracyLevel.MEDIUM
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorAccuracyLevel.LOW
            SensorManager.SENSOR_STATUS_UNRELIABLE -> SensorAccuracyLevel.UNRELIABLE
            SensorManager.SENSOR_STATUS_NO_CONTACT -> SensorAccuracyLevel.NO_CONTACT
            else -> SensorAccuracyLevel.UNKNOWN
        }

        fun mapSurfaceRotation(surfaceRotation: Int): DisplayRotation = when (surfaceRotation) {
            Surface.ROTATION_90 -> DisplayRotation.ROTATION_90
            Surface.ROTATION_180 -> DisplayRotation.ROTATION_180
            Surface.ROTATION_270 -> DisplayRotation.ROTATION_270
            else -> DisplayRotation.ROTATION_0
        }

        internal fun worstAccuracy(a: SensorAccuracyLevel, b: SensorAccuracyLevel): SensorAccuracyLevel {
            fun rank(level: SensorAccuracyLevel) = when (level) {
                SensorAccuracyLevel.NO_CONTACT -> 0
                SensorAccuracyLevel.UNRELIABLE -> 1
                SensorAccuracyLevel.LOW -> 2
                SensorAccuracyLevel.MEDIUM -> 3
                SensorAccuracyLevel.UNKNOWN -> 4
                SensorAccuracyLevel.HIGH -> 5
            }
            return if (rank(a) <= rank(b)) a else b
        }
    }
}
