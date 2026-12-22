package com.caelivern.caepinax.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.GnssStatusCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import com.caelivern.caepinax.core.designsystem.theme.GpsUpdateProfile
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

data class LocationEnvironment(
    val permission: LocationPermissionState = LocationPermissionState.DENIED,
    val canAskAgain: Boolean = true,
    val locationServicesEnabled: Boolean = true,
    val hasGnssHardware: Boolean = true
)

/** Abstraction so UI tests can supply deterministic simulated location states. */
interface LocationTelemetryController {
    val state: StateFlow<LocationState>
    val environment: StateFlow<LocationEnvironment>
    fun configure(profile: GpsUpdateProfile, config: LocationEvaluationConfig)
    fun start()
    fun stop()
    fun refreshEnvironment(canAskAgain: Boolean)
}

class AndroidMonotonicClock(private val context: Context) : MonotonicClock {
    override fun elapsedRealtimeNanos(): Long = SystemClock.elapsedRealtimeNanos()

    override fun currentBootCount(): Int =
        try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        } catch (_: Exception) {
            -1
        }
}

/**
 * Foreground-only GNSS controller built on the Android framework [LocationManager].
 * No Google Play Services, no network dependency, no background service, no persistence.
 * Listeners, the GNSS callback and the broadcast receiver exist only between [start] and [stop].
 */
class AndroidGnssLocationController(
    context: Context,
    private val clock: MonotonicClock = AndroidMonotonicClock(context.applicationContext),
    private val checkPermission: (String) -> Int = { permission ->
        ContextCompat.checkSelfPermission(context.applicationContext, permission)
    },
    private val hasGnssFeature: () -> Boolean = {
        context.applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
    }
) : LocationTelemetryController {

    private val appContext = context.applicationContext
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val machine = LocationStateMachine(clock)

    override val state: StateFlow<LocationState> = machine.state

    private val _environment = MutableStateFlow(LocationEnvironment())
    override val environment: StateFlow<LocationEnvironment> = _environment.asStateFlow()

    private var profile: GpsUpdateProfile = GpsUpdateProfile.BALANCED
    private var started = false
    private var scope: CoroutineScope? = null
    private var watchdog: Job? = null
    private var registeredKey: String? = null
    private var canAskAgainFlag = true

    private val listener = object : LocationListenerCompat {
        override fun onLocationChanged(location: Location) {
            onLocation(location)
        }

        override fun onProviderDisabled(provider: String) {
            refreshEnvironment(canAskAgainFlag)
        }

        override fun onProviderEnabled(provider: String) {
            refreshEnvironment(canAskAgainFlag)
        }
    }

    private val gnssCallback = object : GnssStatusCompat.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatusCompat) {
            var used = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) used++
            }
            machine.onSatelliteTelemetry(
                SatelliteTelemetry(used, status.satelliteCount, clock.elapsedRealtimeNanos())
            )
        }

        override fun onStopped() {
            machine.onGnssEngineStopped()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshEnvironment(canAskAgainFlag)
        }
    }

    override fun configure(profile: GpsUpdateProfile, config: LocationEvaluationConfig) {
        val profileChanged = this.profile != profile
        this.profile = profile
        machine.updateConfig(config)
        if (started && profileChanged) {
            unregisterProviders()
            registerProvidersIfPossible()
        }
    }

    override fun start() {
        if (started) return
        started = true
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            watchdog = s.launch {
                while (isActive) {
                    delay(1000L)
                    machine.onWatchdogTick()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshEnvironment(canAskAgainFlag)
    }

    override fun stop() {
        if (!started) return
        started = false
        unregisterProviders()
        runCatching { appContext.unregisterReceiver(receiver) }
        watchdog?.cancel()
        watchdog = null
        scope?.cancel()
        scope = null
        // Position data is intentionally retained in memory only; it is demoted by age/boot checks on resume.
    }

    override fun refreshEnvironment(canAskAgain: Boolean) {
        canAskAgainFlag = canAskAgain
        val permission = currentPermissionState()
        val hasGnss = hasGnssFeature() &&
            locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)
        val systemLocationEnabled = runCatching { LocationManagerCompat.isLocationEnabled(locationManager) }.getOrDefault(false)
        val activeProviderEnabled = when (permission) {
            LocationPermissionState.PRECISE_GRANTED ->
                !hasGnss || runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            LocationPermissionState.APPROXIMATE_ONLY ->
                !hasGnss || listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER).any { provider ->
                    locationManager.allProviders.contains(provider) &&
                        runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
                }
            LocationPermissionState.DENIED -> true
        }
        val servicesEnabled = systemLocationEnabled && activeProviderEnabled
        val env = LocationEnvironment(permission, canAskAgain, servicesEnabled, hasGnss)
        _environment.value = env
        machine.onEnvironmentChanged(permission, canAskAgain, servicesEnabled, hasGnss)
        if (started) {
            val key = "${permission.name}|$servicesEnabled|$hasGnss"
            if (key != registeredKey) {
                unregisterProviders()
                registerProvidersIfPossible()
            }
        }
    }

    private fun currentPermissionState(): LocationPermissionState {
        val fine = checkPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = checkPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return when {
            fine -> LocationPermissionState.PRECISE_GRANTED
            coarse -> LocationPermissionState.APPROXIMATE_ONLY
            else -> LocationPermissionState.DENIED
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerProvidersIfPossible() {
        val env = _environment.value
        registeredKey = "${env.permission.name}|${env.locationServicesEnabled}|${env.hasGnssHardware}"
        if (env.permission == LocationPermissionState.DENIED || !env.locationServicesEnabled) return
        val providers = locationManager.allProviders
        try {
            if (env.permission == LocationPermissionState.PRECISE_GRANTED && env.hasGnssHardware) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, profile.minTimeMs, profile.minDistanceMeters,
                    listener, Looper.getMainLooper()
                )
                LocationManagerCompat.registerGnssStatusCallback(
                    locationManager, ContextCompat.getMainExecutor(appContext), gnssCallback
                )
            } else if (env.permission == LocationPermissionState.APPROXIMATE_ONLY) {
                val coarseProvider = when {
                    providers.contains(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    providers.contains(LocationManager.PASSIVE_PROVIDER) -> LocationManager.PASSIVE_PROVIDER
                    else -> null
                }
                if (coarseProvider != null) {
                    locationManager.requestLocationUpdates(
                        coarseProvider, profile.minTimeMs, profile.minDistanceMeters,
                        listener, Looper.getMainLooper()
                    )
                }
            }
            publishOsLastKnown(env.permission, providers)
        } catch (_: SecurityException) {
            // Permission revoked between check and registration: environment refresh will correct state.
        } catch (_: IllegalArgumentException) {
            // Provider unavailable on this device.
        }
    }

    @SuppressLint("MissingPermission")
    private fun publishOsLastKnown(permission: LocationPermissionState, providers: List<String>) {
        val precise = permission == LocationPermissionState.PRECISE_GRANTED
        val candidates = if (precise) {
            listOf(LocationManager.GPS_PROVIDER)
        } else {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        }.filter { providers.contains(it) }
        val best = candidates.mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos } ?: return
        extractGnssFixSample(best, clock.currentBootCount(), precise)?.let { machine.onOsLastKnownSample(it) }
    }

    private fun unregisterProviders() {
        runCatching { locationManager.removeUpdates(listener) }
        runCatching { LocationManagerCompat.unregisterGnssStatusCallback(locationManager, gnssCallback) }
        registeredKey = null
    }

    private fun onLocation(location: Location) {
        val precise = _environment.value.permission == LocationPermissionState.PRECISE_GRANTED &&
            location.provider == LocationManager.GPS_PROVIDER
        extractGnssFixSample(location, clock.currentBootCount(), precise)?.let { machine.onLiveFixSample(it) }
    }

    companion object {
        /**
         * Converts a platform [Location] into a sample without fabricating data:
         * absent accuracy/altitude/speed/bearing remain null.
         */
        fun extractGnssFixSample(location: Location, bootCount: Int, isPrecisePermission: Boolean): GnssFixSample? {
            val point = GeoPoint.createOrNull(location.latitude, location.longitude) ?: return null
            val elapsed = location.elapsedRealtimeNanos
            if (elapsed <= 0L) return null
            return GnssFixSample(
                point = point,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                speedMps = if (location.hasSpeed()) location.speed else null,
                movementBearingDeg = if (location.hasBearing()) location.bearing else null,
                bearingAccuracyDeg = if (location.hasBearingAccuracy()) location.bearingAccuracyDegrees else null,
                elapsedRealtimeNanos = elapsed,
                bootCount = bootCount,
                provider = location.provider ?: "unknown",
                isPrecisePermission = isPrecisePermission
            )
        }
    }
}
