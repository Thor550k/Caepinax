package com.caelivern.caepinax.core.location

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure-Kotlin, platform-independent location classification engine.
 *
 * - Freshness uses ONLY the injected monotonic clock (elapsedRealtimeNanos) and boot count;
 *   wall-clock time is never consulted, so clock edits cannot make stale data look live.
 * - OS cached locations and samples from another boot session can never become [LocationState.LiveFix].
 * - All data is held in memory only. Nothing is persisted.
 */
class LocationStateMachine(
    private val clock: MonotonicClock,
    config: LocationEvaluationConfig = LocationEvaluationConfig()
) {
    private enum class Origin { LIVE, OS_CACHE }

    private var config: LocationEvaluationConfig = config
    private var permission: LocationPermissionState = LocationPermissionState.DENIED
    private var canAskAgain: Boolean = true
    private var servicesEnabled: Boolean = true
    private var hasGnss: Boolean = true
    private var latest: GnssFixSample? = null
    private var latestOrigin: Origin = Origin.LIVE
    private var signalLost: Boolean = false
    private var satellites: SatelliteTelemetry? = null

    private val _state = MutableStateFlow<LocationState>(LocationState.PermissionDenied(true, null))
    val state: StateFlow<LocationState> = _state.asStateFlow()

    @Synchronized
    fun updateConfig(newConfig: LocationEvaluationConfig) {
        config = newConfig
        recompute()
    }

    @Synchronized
    fun onEnvironmentChanged(
        permissionState: LocationPermissionState,
        canAskAgain: Boolean,
        locationServicesEnabled: Boolean,
        hasGnssHardware: Boolean
    ) {
        permission = permissionState
        this.canAskAgain = canAskAgain
        servicesEnabled = locationServicesEnabled
        hasGnss = hasGnssHardware
        if (permissionState == LocationPermissionState.DENIED) {
            // Privacy: when permission is revoked, discard in-memory coordinates entirely.
            latest = null
            satellites = null
            signalLost = false
        }
        recompute()
    }

    /** OS-cached location. Always classified as last-known; can never become a live fix. */
    @Synchronized
    fun onOsLastKnownSample(sample: GnssFixSample) {
        if (permission == LocationPermissionState.DENIED) return
        val now = clock.elapsedRealtimeNanos()
        if (sample.elapsedRealtimeNanos <= 0L || sample.elapsedRealtimeNanos > now) return
        val current = latest
        if (current != null && (latestOrigin == Origin.LIVE || current.elapsedRealtimeNanos >= sample.elapsedRealtimeNanos)) return
        latest = sanitize(sample)
        latestOrigin = Origin.OS_CACHE
        recompute()
    }

    /** Live listener sample. Invalid, cross-boot, future-dated, or out-of-order samples are rejected. */
    @Synchronized
    fun onLiveFixSample(sample: GnssFixSample): Boolean {
        if (permission == LocationPermissionState.DENIED) return false
        if (sample.elapsedRealtimeNanos <= 0L) return false
        if (sample.bootCount != clock.currentBootCount()) return false
        val now = clock.elapsedRealtimeNanos()
        if (sample.elapsedRealtimeNanos > now) return false
        val current = latest
        if (current != null && latestOrigin == Origin.LIVE &&
            current.bootCount == sample.bootCount &&
            sample.elapsedRealtimeNanos < current.elapsedRealtimeNanos
        ) return false
        latest = sanitize(sample)
        latestOrigin = Origin.LIVE
        signalLost = false
        recompute()
        return true
    }

    @Synchronized
    fun onSatelliteTelemetry(telemetry: SatelliteTelemetry?) {
        satellites = telemetry
        recompute()
    }

    /** GNSS engine stopped reporting; demote any live data immediately. */
    @Synchronized
    fun onGnssEngineStopped() {
        if (latest != null && latestOrigin == Origin.LIVE) signalLost = true
        recompute()
    }

    @Synchronized
    fun onWatchdogTick() = recompute()

    @Synchronized
    fun clearInMemoryLastKnown() {
        latest = null
        satellites = null
        signalLost = false
        recompute()
    }

    private fun sanitize(s: GnssFixSample): GnssFixSample {
        val accuracy = s.accuracyMeters?.takeIf { it.isFinite() && it > 0f }
        val altitude = s.altitudeMeters?.takeIf { it.isFinite() }
        val speed = s.speedMps?.takeIf { it.isFinite() && it >= 0f }
        val rawBearing = s.movementBearingDeg?.takeIf { it.isFinite() }
        // GNSS course is only meaningful while moving; never report a stationary or unknown-speed course.
        val bearing = if (speed != null && speed >= config.minSpeedForCourseMps) rawBearing else null
        val bearingAccuracy = if (bearing != null) s.bearingAccuracyDeg?.takeIf { it.isFinite() && it >= 0f } else null
        return s.copy(
            accuracyMeters = accuracy,
            altitudeMeters = altitude,
            speedMps = speed,
            movementBearingDeg = bearing,
            bearingAccuracyDeg = bearingAccuracy
        )
    }

    private fun lastKnownOf(sample: GnssFixSample, reason: StaleReason, now: Long, nowBoot: Int): LocationState.LastKnown {
        if (sample.bootCount != nowBoot) {
            return LocationState.LastKnown(sample, null, StaleReason.REBOOT_DETECTED, true)
        }
        val ageNanos = now - sample.elapsedRealtimeNanos
        if (ageNanos < 0L) {
            return LocationState.LastKnown(sample, null, StaleReason.CLOCK_ANOMALY, false)
        }
        return LocationState.LastKnown(sample, ageNanos / 1_000_000L, reason, false)
    }

    private fun freshSatellites(now: Long): SatelliteTelemetry? {
        val s = satellites ?: return null
        val age = now - s.updatedElapsedNanos
        return if (age in 0L..SATELLITE_FRESH_NANOS) s else null
    }

    private fun recompute() {
        val now = clock.elapsedRealtimeNanos()
        val nowBoot = clock.currentBootCount()
        val sample = latest
        val next: LocationState = when {
            permission == LocationPermissionState.DENIED ->
                LocationState.PermissionDenied(canAskAgain, null)

            !hasGnss ->
                LocationState.Unavailable(
                    UnavailableReason.NO_GNSS_HARDWARE,
                    sample?.let { lastKnownOf(it, StaleReason.SIGNAL_LOST, now, nowBoot) }
                )

            !servicesEnabled ->
                LocationState.Unavailable(
                    UnavailableReason.LOCATION_SERVICES_DISABLED,
                    sample?.let { lastKnownOf(it, StaleReason.PROVIDER_DISABLED, now, nowBoot) }
                )

            sample == null ->
                LocationState.Acquiring(true, null, freshSatellites(now))

            latestOrigin == Origin.OS_CACHE ->
                LocationState.Acquiring(true, lastKnownOf(sample, StaleReason.OS_CACHED_ONLY, now, nowBoot), freshSatellites(now))

            sample.bootCount != nowBoot ->
                lastKnownOf(sample, StaleReason.REBOOT_DETECTED, now, nowBoot)

            signalLost ->
                lastKnownOf(sample, StaleReason.SIGNAL_LOST, now, nowBoot)

            else -> evaluateLive(sample, now, nowBoot)
        }
        _state.value = next
    }

    private fun evaluateLive(sample: GnssFixSample, now: Long, nowBoot: Int): LocationState {
        val ageNanos = now - sample.elapsedRealtimeNanos
        if (ageNanos < 0L) return lastKnownOf(sample, StaleReason.CLOCK_ANOMALY, now, nowBoot)
        val ageMs = ageNanos / 1_000_000L
        if (ageMs > config.liveFreshnessLimitMs) return lastKnownOf(sample, StaleReason.AGE_EXCEEDED, now, nowBoot)
        val sats = freshSatellites(now)
        if (!sample.isPrecisePermission || permission == LocationPermissionState.APPROXIMATE_ONLY) {
            return LocationState.DegradedFix(sample, ageMs, DegradedReason.APPROXIMATE_PERMISSION_ONLY, sats)
        }
        val accuracy = sample.accuracyMeters
        if (accuracy == null || accuracy > config.accuracyThresholdMeters) {
            return LocationState.DegradedFix(sample, ageMs, DegradedReason.LOW_ACCURACY, sats)
        }
        return LocationState.LiveFix(sample, ageMs, sats)
    }

    private companion object {
        const val SATELLITE_FRESH_NANOS = 10_000_000_000L
    }
}
