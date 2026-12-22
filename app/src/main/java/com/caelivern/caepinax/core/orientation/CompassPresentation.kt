package com.caelivern.caepinax.core.orientation

import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.location.StatusTone
import com.caelivern.caepinax.core.location.UnitFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class CompassStatusPresentation(
    val label: String,
    val tone: StatusTone,
    val explanation: String,
    val advisoryCalibrationHint: String?
)

data class CompassReadoutView(
    val primaryHeadingDeg: Float?,
    val primaryDegreesText: String,
    val cardinalText: String,
    val referenceBadge: String,
    val isUsingTrueNorth: Boolean,
    val magneticHeadingText: String,
    val trueHeadingText: String,
    val declinationText: String,
    val magneticFieldText: String,
    val tiltText: String,
    val sourceText: String,
    val simulatedNotice: String?
)

/**
 * Pure-Kotlin presentation rules for Compass UI and Map HUD.
 * Calibration guidance is strictly advisory and never promises restored accuracy.
 */
object CompassPresentation {

    const val UNAVAILABLE = "Unavailable"
    const val ADVISORY_CALIBRATION_TEXT =
        "Move the device slowly in a figure-8 motion away from metal, magnets, or electronics. " +
            "This advisory step may improve magnetometer calibration, though restored accuracy cannot be guaranteed."

    fun status(state: CompassState): CompassStatusPresentation = when (state) {
        is CompassState.Initializing -> CompassStatusPresentation(
            label = "Initializing compass…",
            tone = StatusTone.ACQUIRING,
            explanation = "Waiting for the first valid magnetic sensor reading.",
            advisoryCalibrationHint = null
        )

        is CompassState.Reliable -> CompassStatusPresentation(
            label = "Compass reliable",
            tone = StatusTone.LIVE,
            explanation = "Magnetic sensor accuracy is high and readings are fresh.",
            advisoryCalibrationHint = null
        )

        is CompassState.Degraded -> when (state.reason) {
            CompassDegradedReason.MEDIUM_ACCURACY -> CompassStatusPresentation(
                label = "Moderate accuracy",
                tone = StatusTone.WARNING,
                explanation = "Sensor accuracy is moderate. Verify headings against terrain before relying on them.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )

            CompassDegradedReason.LOW_ACCURACY -> CompassStatusPresentation(
                label = "Low accuracy",
                tone = StatusTone.WARNING,
                explanation = "Magnetic sensor accuracy is low. Do not rely on this heading for precise navigation.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )

            CompassDegradedReason.MAGNETIC_INTERFERENCE -> CompassStatusPresentation(
                label = "Magnetic interference",
                tone = StatusTone.WARNING,
                explanation = "Ambient magnetic field strength is outside typical Earth bounds (20–75 µT). Nearby metal or electronics may deflect readings.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )
        }

        is CompassState.CalibrationRequired -> when (state.reason) {
            CompassCalibrationReason.SENSOR_UNRELIABLE -> CompassStatusPresentation(
                label = "Calibration needed",
                tone = StatusTone.ERROR,
                explanation = "The magnetic sensor reports unreliable readings. Heading should not be trusted.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )

            CompassCalibrationReason.NO_CONTACT -> CompassStatusPresentation(
                label = "Sensor contact lost",
                tone = StatusTone.ERROR,
                explanation = "The orientation sensor cannot communicate reliably.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )

            CompassCalibrationReason.STRONG_INTERFERENCE -> CompassStatusPresentation(
                label = "Strong interference",
                tone = StatusTone.ERROR,
                explanation = "Severe magnetic distortion detected. Move away from metal structures, vehicles, or magnets.",
                advisoryCalibrationHint = ADVISORY_CALIBRATION_TEXT
            )
        }

        is CompassState.Stale -> {
            val ageText = UnitFormatter.formatFixAge(state.ageMillis)
            val reasonText = when (state.reason) {
                CompassStaleReason.READING_EXPIRED -> "Last reading is stale ($ageText). Do not treat as a live heading."
                CompassStaleReason.CLOCK_ANOMALY -> "Sensor timestamp was inconsistent; heading age is unknown."
                CompassStaleReason.SENSOR_STOPPED -> "Compass sensors are paused. Last heading is reference only."
            }
            CompassStatusPresentation(
                label = "Stale · $ageText",
                tone = StatusTone.WARNING,
                explanation = reasonText,
                advisoryCalibrationHint = null
            )
        }

        is CompassState.Unavailable -> when (state.reason) {
            CompassUnavailableReason.NO_MAGNETOMETER -> CompassStatusPresentation(
                label = "No magnetometer",
                tone = StatusTone.ERROR,
                explanation = "This device does not report a magnetic field sensor. A standalone magnetic compass requires magnetometer hardware.",
                advisoryCalibrationHint = null
            )

            CompassUnavailableReason.MISSING_ACCELEROMETER_FALLBACK -> CompassStatusPresentation(
                label = "Sensors unsupported",
                tone = StatusTone.ERROR,
                explanation = "Tilt-compensated compass requires either a magnetometer-backed rotation vector or an accelerometer + magnetometer pair.",
                advisoryCalibrationHint = null
            )

            CompassUnavailableReason.SENSOR_SERVICE_UNAVAILABLE -> CompassStatusPresentation(
                label = "Sensors unavailable",
                tone = StatusTone.ERROR,
                explanation = "Android sensor service is unavailable on this device.",
                advisoryCalibrationHint = null
            )
        }
    }

    fun readout(
        state: CompassState,
        preference: HeadingReferencePreference
    ): CompassReadoutView {
        val sample = state.displaySampleOrNull()
        if (sample == null) {
            val sourceText = when (state) {
                is CompassState.Initializing -> state.source.displayLabel
                is CompassState.Unavailable -> CompassSensorSource.NONE.displayLabel
                else -> UNAVAILABLE
            }
            return CompassReadoutView(
                primaryHeadingDeg = null,
                primaryDegreesText = "---°",
                cardinalText = "---",
                referenceBadge = if (preference == HeadingReferencePreference.TRUE_NORTH) {
                    "MAGNETIC NORTH · TRUE UNAVAILABLE"
                } else {
                    "MAGNETIC NORTH"
                },
                isUsingTrueNorth = false,
                magneticHeadingText = UNAVAILABLE,
                trueHeadingText = "Unavailable (requires position)",
                declinationText = UNAVAILABLE,
                magneticFieldText = UNAVAILABLE,
                tiltText = UNAVAILABLE,
                sourceText = sourceText,
                simulatedNotice = null
            )
        }

        val canUseTrue = preference == HeadingReferencePreference.TRUE_NORTH && sample.trueHeadingDeg != null
        val primaryDeg = if (canUseTrue) sample.trueHeadingDeg else sample.magneticHeadingDeg
        val declFormatted = HeadingMath.formatDeclination(sample.declinationDeg)
        val badge = when {
            canUseTrue && declFormatted != null -> "TRUE NORTH · Decl $declFormatted"
            canUseTrue -> "TRUE NORTH"
            preference == HeadingReferencePreference.TRUE_NORTH -> "MAGNETIC NORTH · No position for True N"
            else -> "MAGNETIC NORTH"
        }

        val fieldText = sample.magneticField?.let { f ->
            val status = if (f.isAnomalous) "Anomalous" else "Normal"
            String.format(Locale.US, "%.1f µT · %s", f.magnitudeMicroTesla, status)
        } ?: UNAVAILABLE

        val tiltText = String.format(
            Locale.US,
            "Pitch %d° · Roll %d°",
            sample.pitchDeg.roundToInt(),
            sample.rollDeg.roundToInt()
        )

        val declDetail = if (declFormatted != null) {
            val origin = if (sample.declinationFromLiveFix) "live GPS" else "last known position"
            "$declFormatted ($origin)"
        } else {
            "Unavailable (no position)"
        }

        return CompassReadoutView(
            primaryHeadingDeg = primaryDeg,
            primaryDegreesText = HeadingMath.formatHeadingDegrees(primaryDeg),
            cardinalText = HeadingMath.cardinalDirection(primaryDeg) ?: "---",
            referenceBadge = badge,
            isUsingTrueNorth = canUseTrue,
            magneticHeadingText = "${HeadingMath.formatHeadingDegrees(sample.magneticHeadingDeg)} ${HeadingMath.cardinalDirection(sample.magneticHeadingDeg) ?: ""}".trim(),
            trueHeadingText = sample.trueHeadingDeg?.let {
                "${HeadingMath.formatHeadingDegrees(it)} ${HeadingMath.cardinalDirection(it) ?: ""}".trim()
            } ?: "Unavailable (requires position)",
            declinationText = declDetail,
            magneticFieldText = fieldText,
            tiltText = tiltText,
            sourceText = sample.source.displayLabel,
            simulatedNotice = if (sample.isSimulated) "Simulated sensor data (test only)" else null
        )
    }

    /** Short micro-label for Map HUD pill ("MAG" or "TRUE" when reliable/degraded, "MAG" otherwise). */
    fun hudReferenceCode(state: CompassState, preference: HeadingReferencePreference): String {
        val sample = state.displaySampleOrNull() ?: return "MAG"
        return if (preference == HeadingReferencePreference.TRUE_NORTH && sample.trueHeadingDeg != null) {
            "TRUE"
        } else {
            "MAG"
        }
    }
}
