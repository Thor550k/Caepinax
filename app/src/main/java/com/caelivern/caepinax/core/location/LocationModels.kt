package com.caelivern.caepinax.core.location

enum class LocationPermissionState { PRECISE_GRANTED, APPROXIMATE_ONLY, DENIED }

enum class DegradedReason { LOW_ACCURACY, APPROXIMATE_PERMISSION_ONLY }

enum class StaleReason {
    AGE_EXCEEDED,
    REBOOT_DETECTED,
    CLOCK_ANOMALY,
    SIGNAL_LOST,
    PROVIDER_DISABLED,
    PERMISSION_REVOKED,
    OS_CACHED_ONLY
}

enum class UnavailableReason { LOCATION_SERVICES_DISABLED, NO_GNSS_HARDWARE, COLD_START_NO_FIX }

/** Satellite counts as reported by GnssStatus. Unknown values are never fabricated. */
data class SatelliteTelemetry(
    val satellitesUsedInFix: Int,
    val satellitesInView: Int,
    val updatedElapsedNanos: Long
)

/**
 * One position sample. Optional fields are null when the platform did not report them;
 * they are never defaulted to 0.
 *
 * [movementBearingDeg] is GNSS course over ground (direction of travel). It is NOT the
 * physical compass heading of the device.
 */
data class GnssFixSample(
    val point: GeoPoint,
    val accuracyMeters: Float?,
    val altitudeMeters: Double?,
    val speedMps: Float?,
    val movementBearingDeg: Float?,
    val bearingAccuracyDeg: Float?,
    val elapsedRealtimeNanos: Long,
    val bootCount: Int,
    val provider: String,
    val isPrecisePermission: Boolean
)

data class LocationEvaluationConfig(
    val liveFreshnessLimitMs: Long = 15_000L,
    val accuracyThresholdMeters: Float = 25f,
    val minSpeedForCourseMps: Float = 0.8f
)

interface MonotonicClock {
    fun elapsedRealtimeNanos(): Long
    fun currentBootCount(): Int
}

sealed interface LocationState {
    /** Fresh, sufficiently accurate GNSS fix received during this boot session. */
    data class LiveFix(
        val sample: GnssFixSample,
        val ageMillis: Long,
        val satellites: SatelliteTelemetry?
    ) : LocationState

    /** Fresh fix whose accuracy is unknown/poor or whose permission is approximate-only. Not reliable live navigation. */
    data class DegradedFix(
        val sample: GnssFixSample,
        val ageMillis: Long,
        val reason: DegradedReason,
        val satellites: SatelliteTelemetry?
    ) : LocationState

    /** A previously known position. Never live. [ageMillis] is null when it cannot be computed reliably (reboot / clock anomaly). */
    data class LastKnown(
        val sample: GnssFixSample,
        val ageMillis: Long?,
        val reason: StaleReason,
        val isCrossBoot: Boolean
    ) : LocationState

    /** Waiting for a live fix. [lastKnownFallback] is a reference only, never live. */
    data class Acquiring(
        val isColdStart: Boolean,
        val lastKnownFallback: LastKnown?,
        val satellites: SatelliteTelemetry?
    ) : LocationState

    data class Unavailable(
        val reason: UnavailableReason,
        val lastKnownFallback: LastKnown?
    ) : LocationState

    data class PermissionDenied(
        val canAskAgain: Boolean,
        val lastKnownFallback: LastKnown?
    ) : LocationState
}

fun LocationState.displaySampleOrNull(): GnssFixSample? = when (this) {
    is LocationState.LiveFix -> sample
    is LocationState.DegradedFix -> sample
    is LocationState.LastKnown -> sample
    is LocationState.Acquiring -> lastKnownFallback?.sample
    is LocationState.Unavailable -> lastKnownFallback?.sample
    is LocationState.PermissionDenied -> lastKnownFallback?.sample
}

/** True only for [LocationState.LiveFix]. Every other state must never be presented as reliable live navigation. */
val LocationState.isLiveReliable: Boolean get() = this is LocationState.LiveFix

fun LocationState.satelliteTelemetryOrNull(): SatelliteTelemetry? = when (this) {
    is LocationState.LiveFix -> satellites
    is LocationState.DegradedFix -> satellites
    is LocationState.Acquiring -> satellites
    else -> null
}
