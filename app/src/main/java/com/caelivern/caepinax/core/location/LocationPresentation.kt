package com.caelivern.caepinax.core.location

import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem

enum class StatusTone { LIVE, WARNING, ACQUIRING, ERROR }

data class StatusPresentation(
    val label: String,
    val tone: StatusTone,
    val explanation: String
)

/** Pure presentation rules shared by the UI and unit tests. Never presents non-live data as live. */
object LocationPresentation {
    const val UNAVAILABLE = "Unavailable"

    fun status(state: LocationState, units: UnitSystem): StatusPresentation = when (state) {
        is LocationState.LiveFix -> {
            val acc = UnitFormatter.formatAccuracy(state.sample.accuracyMeters, units)
            StatusPresentation(
                label = if (acc != null) "Live GPS · $acc" else "Live GPS",
                tone = StatusTone.LIVE,
                explanation = "Fresh GNSS fix received moments ago."
            )
        }

        is LocationState.DegradedFix -> {
            val acc = UnitFormatter.formatAccuracy(state.sample.accuracyMeters, units)
            when (state.reason) {
                DegradedReason.LOW_ACCURACY -> StatusPresentation(
                    label = if (acc != null) "Weak GPS · $acc" else "Weak GPS · accuracy unknown",
                    tone = StatusTone.WARNING,
                    explanation = "Position accuracy is poor or unknown. Do not rely on it for precise navigation."
                )

                DegradedReason.APPROXIMATE_PERMISSION_ONLY -> StatusPresentation(
                    label = "Approx. location",
                    tone = StatusTone.WARNING,
                    explanation = "Only approximate location permission is granted. Precision is intentionally reduced."
                )
            }
        }

        is LocationState.LastKnown -> StatusPresentation(
            label = lastKnownLabel(state),
            tone = StatusTone.WARNING,
            explanation = staleExplanation(state.reason)
        )

        is LocationState.Acquiring -> {
            val sats = state.satellites
            val satText = if (sats != null) " · ${sats.satellitesUsedInFix}/${sats.satellitesInView} sats" else ""
            StatusPresentation(
                label = "Acquiring GPS…$satText",
                tone = StatusTone.ACQUIRING,
                explanation = if (state.lastKnownFallback != null) {
                    "Searching for satellites. A previous position is shown as reference only, not live."
                } else {
                    "Searching for satellites. This can take a minute outdoors with a clear sky."
                }
            )
        }

        is LocationState.Unavailable -> when (state.reason) {
            UnavailableReason.LOCATION_SERVICES_DISABLED -> StatusPresentation(
                "Location services off", StatusTone.ERROR,
                "Android location services are turned off. Caepinax still works without GPS."
            )

            UnavailableReason.NO_GNSS_HARDWARE -> StatusPresentation(
                "No GPS hardware", StatusTone.ERROR,
                "This device does not report GNSS hardware. Maps, waypoints and settings remain available."
            )

            UnavailableReason.COLD_START_NO_FIX -> StatusPresentation(
                "No GPS fix", StatusTone.ERROR,
                "No position has been received yet."
            )
        }

        is LocationState.PermissionDenied -> StatusPresentation(
            label = "Location off",
            tone = StatusTone.ERROR,
            explanation = if (state.canAskAgain) {
                "Location permission has not been granted. Caepinax remains fully usable without it."
            } else {
                "Location permission is blocked. You can enable it in Android app settings; Caepinax works without it."
            }
        )
    }

    private fun lastKnownLabel(state: LocationState.LastKnown): String = when {
        state.isCrossBoot -> "Stale · earlier session"
        state.ageMillis == null -> "Stale · age unknown"
        else -> "Stale · ${UnitFormatter.formatFixAge(state.ageMillis)}"
    }

    private fun staleExplanation(reason: StaleReason): String = when (reason) {
        StaleReason.AGE_EXCEEDED -> "The last fix is older than the live-freshness limit. It is a reference only, not your current position."
        StaleReason.REBOOT_DETECTED -> "This position is from before the device restarted. Its age cannot be verified, so it is not live."
        StaleReason.CLOCK_ANOMALY -> "Timing for this position is inconsistent, so its age is unknown and it is not treated as live."
        StaleReason.SIGNAL_LOST -> "The GNSS signal stopped. The last position is a reference only."
        StaleReason.PROVIDER_DISABLED -> "Location services were turned off. The last position is a reference only."
        StaleReason.PERMISSION_REVOKED -> "Location permission was revoked. The last position is a reference only."
        StaleReason.OS_CACHED_ONLY -> "Android returned a cached position. It is a reference only until a live fix arrives."
    }

    /** Short qualifier placed before a coordinate readout. Null when there is no position to qualify. */
    fun coordinateQualifier(state: LocationState): String? = when (state) {
        is LocationState.LiveFix -> "Live"
        is LocationState.DegradedFix ->
            if (state.reason == DegradedReason.APPROXIMATE_PERMISSION_ONLY) "Approx" else "Weak"
        is LocationState.LastKnown -> "Stale"
        is LocationState.Acquiring -> if (state.lastKnownFallback != null) "Stale" else null
        is LocationState.Unavailable -> if (state.lastKnownFallback != null) "Stale" else null
        is LocationState.PermissionDenied -> null
    }

    data class TelemetryView(
        val coordinate: String?,
        val qualifier: String?,
        val accuracy: String?,
        val altitude: String?,
        val speed: String?,
        val course: String?,
        val fixAge: String?,
        val satellites: String?,
        val source: String?
    )

    /**
     * Builds the rows for the detail panel. Unknown values are null (UI shows "Unavailable").
     * Speed and course are only shown for fresh fixes, never for stale reference positions.
     */
    fun telemetry(state: LocationState, units: UnitSystem, format: CoordinateFormat): TelemetryView {
        val sample = state.displaySampleOrNull()
            ?: return TelemetryView(null, null, null, null, null, null, null, null, null)
        val isFresh = state is LocationState.LiveFix || state is LocationState.DegradedFix
        val ageMillis: Long? = when (state) {
            is LocationState.LiveFix -> state.ageMillis
            is LocationState.DegradedFix -> state.ageMillis
            is LocationState.LastKnown -> state.ageMillis
            is LocationState.Acquiring -> state.lastKnownFallback?.ageMillis
            is LocationState.Unavailable -> state.lastKnownFallback?.ageMillis
            is LocationState.PermissionDenied -> null
        }
        val sats = state.satelliteTelemetryOrNull()
        return TelemetryView(
            coordinate = CoordinateFormatterRegistry.Default.format(sample.point, format).combined,
            qualifier = coordinateQualifier(state),
            accuracy = UnitFormatter.formatAccuracy(sample.accuracyMeters, units),
            altitude = UnitFormatter.formatAltitude(sample.altitudeMeters, units),
            speed = if (isFresh) UnitFormatter.formatSpeed(sample.speedMps, units) else null,
            course = if (isFresh) UnitFormatter.formatBearingDegrees(sample.movementBearingDeg) else null,
            fixAge = UnitFormatter.formatFixAge(ageMillis),
            satellites = sats?.let { "${it.satellitesUsedInFix} used / ${it.satellitesInView} in view" },
            source = sample.provider + if (sample.isPrecisePermission) " · precise" else " · approximate"
        )
    }
}
