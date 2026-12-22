package com.caelivern.caepinax.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeClock(var nanos: Long = 100_000_000_000L, var boot: Int = 7) : MonotonicClock {
    override fun elapsedRealtimeNanos() = nanos
    override fun currentBootCount() = boot
    fun advanceSeconds(s: Long) { nanos += s * 1_000_000_000L }
}

class LocationStateMachineTest {
    private lateinit var clock: FakeClock
    private lateinit var machine: LocationStateMachine

    private fun sample(
        ageSeconds: Long = 0,
        accuracy: Float? = 5f,
        speed: Float? = null,
        bearing: Float? = null,
        precise: Boolean = true,
        boot: Int = clock.boot,
        lat: Double = 37.8651,
        lon: Double = -119.5383,
        altitude: Double? = 1205.0
    ) = GnssFixSample(
        point = GeoPoint(lat, lon),
        accuracyMeters = accuracy,
        altitudeMeters = altitude,
        speedMps = speed,
        movementBearingDeg = bearing,
        bearingAccuracyDeg = if (bearing != null) 5f else null,
        elapsedRealtimeNanos = clock.nanos - ageSeconds * 1_000_000_000L,
        bootCount = boot,
        provider = "gps",
        isPrecisePermission = precise
    )

    private fun grantPrecise(servicesOn: Boolean = true) =
        machine.onEnvironmentChanged(LocationPermissionState.PRECISE_GRANTED, true, servicesOn, true)

    @Before fun setUp() {
        clock = FakeClock()
        machine = LocationStateMachine(clock, LocationEvaluationConfig(15_000L, 25f))
    }

    // ---- Permission handling ----
    @Test fun startsPermissionDeniedAndCanAskAgain() {
        val s = machine.state.value
        assertTrue(s is LocationState.PermissionDenied)
        assertTrue((s as LocationState.PermissionDenied).canAskAgain)
    }

    @Test fun deniedPermanentlyReportsCannotAskAgain() {
        machine.onEnvironmentChanged(LocationPermissionState.DENIED, false, true, true)
        assertFalse((machine.state.value as LocationState.PermissionDenied).canAskAgain)
    }

    @Test fun grantedWithNoFixIsColdStartAcquiring() {
        grantPrecise()
        val s = machine.state.value as LocationState.Acquiring
        assertTrue(s.isColdStart)
        assertNull(s.lastKnownFallback)
    }

    @Test fun permissionRevocationDiscardsInMemoryPositionAndRejectsNewSamples() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        assertTrue(machine.state.value is LocationState.LiveFix)
        machine.onEnvironmentChanged(LocationPermissionState.DENIED, true, true, true)
        val denied = machine.state.value as LocationState.PermissionDenied
        assertNull(denied.lastKnownFallback)
        assertFalse(machine.onLiveFixSample(sample()))
        // Re-granting must not resurrect the discarded position.
        grantPrecise()
        assertTrue(machine.state.value is LocationState.Acquiring)
        assertNull((machine.state.value as LocationState.Acquiring).lastKnownFallback)
    }

    @Test fun approximateOnlyPermissionIsNeverLive() {
        machine.onEnvironmentChanged(LocationPermissionState.APPROXIMATE_ONLY, true, true, true)
        machine.onLiveFixSample(sample(accuracy = 3f, precise = false))
        val s = machine.state.value as LocationState.DegradedFix
        assertEquals(DegradedReason.APPROXIMATE_PERMISSION_ONLY, s.reason)
    }

    @Test fun preciseSampleBecomesDegradedIfPermissionDowngradedToApproximate() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        machine.onEnvironmentChanged(LocationPermissionState.APPROXIMATE_ONLY, true, true, true)
        assertTrue(machine.state.value is LocationState.DegradedFix)
    }

    // ---- Location services ----
    @Test fun servicesDisabledIsUnavailableWithStaleFallbackOnly() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        grantPrecise(servicesOn = false)
        val s = machine.state.value as LocationState.Unavailable
        assertEquals(UnavailableReason.LOCATION_SERVICES_DISABLED, s.reason)
        assertEquals(StaleReason.PROVIDER_DISABLED, s.lastKnownFallback!!.reason)
        assertFalse(machine.state.value.isLiveReliable)
    }

    @Test fun servicesDisabledOnColdStartHasNoFallback() {
        grantPrecise(servicesOn = false)
        val s = machine.state.value as LocationState.Unavailable
        assertNull(s.lastKnownFallback)
    }

    @Test fun reenablingServicesDoesNotRestoreLiveWithoutFreshSample() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        grantPrecise(servicesOn = false)
        clock.advanceSeconds(60)
        grantPrecise(servicesOn = true)
        val s = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.AGE_EXCEEDED, s.reason)
    }

    @Test fun noGnssHardwareIsUnavailable() {
        machine.onEnvironmentChanged(LocationPermissionState.PRECISE_GRANTED, true, true, false)
        val s = machine.state.value as LocationState.Unavailable
        assertEquals(UnavailableReason.NO_GNSS_HARDWARE, s.reason)
    }

    // ---- Live / degraded / stale ----
    @Test fun freshAccurateSampleIsLive() {
        grantPrecise()
        assertTrue(machine.onLiveFixSample(sample(accuracy = 5f)))
        val s = machine.state.value as LocationState.LiveFix
        assertEquals(0L, s.ageMillis)
        assertTrue(machine.state.value.isLiveReliable)
    }

    @Test fun poorAccuracyIsDegradedNotLive() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = 68f))
        val s = machine.state.value as LocationState.DegradedFix
        assertEquals(DegradedReason.LOW_ACCURACY, s.reason)
    }

    @Test fun unknownAccuracyIsNeverLive() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = null))
        assertTrue(machine.state.value is LocationState.DegradedFix)
    }

    @Test fun accuracyExactlyAtThresholdIsStillLive() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = 25f))
        assertTrue(machine.state.value is LocationState.LiveFix)
    }

    @Test fun watchdogDemotesLiveToStaleAfterTimeout() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        clock.advanceSeconds(10)
        machine.onWatchdogTick()
        val live = machine.state.value as LocationState.LiveFix
        assertEquals(10_000L, live.ageMillis)
        clock.advanceSeconds(6)
        machine.onWatchdogTick()
        val stale = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.AGE_EXCEEDED, stale.reason)
        assertEquals(16_000L, stale.ageMillis)
        assertFalse(machine.state.value.isLiveReliable)
    }

    @Test fun exactlyAtFreshnessLimitIsLiveAndOneMsLaterIsStale() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        clock.advanceSeconds(15)
        machine.onWatchdogTick()
        assertTrue(machine.state.value is LocationState.LiveFix)
        clock.nanos += 1_000_000L
        machine.onWatchdogTick()
        assertTrue(machine.state.value is LocationState.LastKnown)
    }

    @Test fun configChangeReevaluatesImmediately() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = 30f))
        assertTrue(machine.state.value is LocationState.DegradedFix)
        machine.updateConfig(LocationEvaluationConfig(15_000L, 50f))
        assertTrue(machine.state.value is LocationState.LiveFix)
        clock.advanceSeconds(8)
        machine.updateConfig(LocationEvaluationConfig(5_000L, 50f))
        assertTrue(machine.state.value is LocationState.LastKnown)
    }

    @Test fun staleAgeStaysMonotonicAcrossWatchdogTicks() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        clock.advanceSeconds(20)
        machine.onWatchdogTick()
        val a = (machine.state.value as LocationState.LastKnown).ageMillis!!
        clock.advanceSeconds(5)
        machine.onWatchdogTick()
        val b = (machine.state.value as LocationState.LastKnown).ageMillis!!
        assertTrue(b > a)
    }

    @Test fun gnssEngineStoppedDemotesImmediatelyUntilNextFix() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        machine.onGnssEngineStopped()
        assertEquals(StaleReason.SIGNAL_LOST, (machine.state.value as LocationState.LastKnown).reason)
        clock.advanceSeconds(1)
        machine.onLiveFixSample(sample())
        assertTrue(machine.state.value is LocationState.LiveFix)
    }

    // ---- Invalid / stale rejection ----
    @Test fun rejectsNonPositiveElapsedRealtime() {
        grantPrecise()
        assertFalse(machine.onLiveFixSample(sample().copy(elapsedRealtimeNanos = 0L)))
        assertFalse(machine.onLiveFixSample(sample().copy(elapsedRealtimeNanos = -5L)))
        assertTrue(machine.state.value is LocationState.Acquiring)
    }

    @Test fun rejectsFutureDatedSample() {
        grantPrecise()
        assertFalse(machine.onLiveFixSample(sample().copy(elapsedRealtimeNanos = clock.nanos + 5_000_000_000L)))
        assertTrue(machine.state.value is LocationState.Acquiring)
    }

    @Test fun rejectsSampleFromDifferentBootSession() {
        grantPrecise()
        assertFalse(machine.onLiveFixSample(sample(boot = clock.boot - 1)))
        assertTrue(machine.state.value is LocationState.Acquiring)
    }

    @Test fun rejectsOutOfOrderOlderLiveSample() {
        grantPrecise()
        machine.onLiveFixSample(sample(ageSeconds = 0))
        clock.advanceSeconds(2)
        assertFalse(machine.onLiveFixSample(sample(ageSeconds = 5)))
    }

    @Test fun staleSampleOlderThanLimitIsNotLiveEvenWhenJustReceived() {
        clock.advanceSeconds(300) // device has been up long enough for a 120 s old sample to exist
        grantPrecise()
        machine.onLiveFixSample(sample(ageSeconds = 120))
        val s = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.AGE_EXCEEDED, s.reason)
        assertEquals(120_000L, s.ageMillis)
    }

    // ---- Monotonic clock, reboot ----
    @Test fun rebootDetectedByBootCountDemotesToStaleWithUnknownAge() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        clock.boot += 1
        clock.nanos = 5_000_000_000L // monotonic clock restarted from near zero
        machine.onWatchdogTick()
        val s = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.REBOOT_DETECTED, s.reason)
        assertTrue(s.isCrossBoot)
        assertNull(s.ageMillis)
        assertEquals("Unknown age", UnitFormatter.formatFixAge(s.ageMillis))
    }

    @Test fun rebootCannotMakeOldCoordinatesLookFreshEvenIfNanosHappenToAlign() {
        grantPrecise()
        val s0 = sample()
        machine.onLiveFixSample(s0)
        clock.boot += 1 // same elapsed value but different boot
        machine.onWatchdogTick()
        assertTrue(machine.state.value is LocationState.LastKnown)
        assertFalse(machine.state.value.isLiveReliable)
    }

    @Test fun clockMovingBackwardIsAnomalyNotLive() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        clock.nanos -= 50_000_000_000L // monotonic clock should never do this
        machine.onWatchdogTick()
        val s = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.CLOCK_ANOMALY, s.reason)
        assertNull(s.ageMillis)
    }

    @Test fun wallClockIsNeverConsulted() {
        // The machine only receives a MonotonicClock; wall-clock edits are structurally impossible to observe.
        grantPrecise()
        machine.onLiveFixSample(sample())
        assertTrue(machine.state.value is LocationState.LiveFix)
    }

    // ---- OS cached positions ----
    @Test fun osCachedSampleIsNeverLiveAndShownAsAcquiringFallback() {
        grantPrecise()
        machine.onOsLastKnownSample(sample(ageSeconds = 3, accuracy = 3f))
        val s = machine.state.value as LocationState.Acquiring
        assertNotNull(s.lastKnownFallback)
        assertEquals(StaleReason.OS_CACHED_ONLY, s.lastKnownFallback!!.reason)
        assertFalse(machine.state.value.isLiveReliable)
    }

    @Test fun osCachedSampleDoesNotOverrideLiveSample() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        machine.onOsLastKnownSample(sample(ageSeconds = 1, lat = 1.0, lon = 1.0))
        assertEquals(37.8651, (machine.state.value as LocationState.LiveFix).sample.point.latitude, 0.0)
    }

    @Test fun liveSampleReplacesOsCache() {
        grantPrecise()
        machine.onOsLastKnownSample(sample(ageSeconds = 30))
        machine.onLiveFixSample(sample())
        assertTrue(machine.state.value is LocationState.LiveFix)
    }

    @Test fun osCacheIgnoredWhenPermissionDeniedOrFutureDated() {
        machine.onOsLastKnownSample(sample())
        assertTrue(machine.state.value is LocationState.PermissionDenied)
        grantPrecise()
        machine.onOsLastKnownSample(sample().copy(elapsedRealtimeNanos = clock.nanos + 1_000_000_000L))
        assertNull((machine.state.value as LocationState.Acquiring).lastKnownFallback)
    }

    // ---- Unknown telemetry stays unknown ----
    @Test fun missingFieldsRemainNullAndNeverBecomeZero() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = null, speed = null, bearing = 90f, altitude = null))
        val s = (machine.state.value as LocationState.DegradedFix).sample
        assertNull(s.accuracyMeters)
        assertNull(s.altitudeMeters)
        assertNull(s.speedMps)
        assertNull(s.movementBearingDeg) // bearing without a known speed is not trusted
    }

    @Test fun gnssCourseSuppressedBelowMinimumSpeedAndKeptWhenMoving() {
        grantPrecise()
        machine.onLiveFixSample(sample(speed = 0.3f, bearing = 123f))
        assertNull((machine.state.value as LocationState.LiveFix).sample.movementBearingDeg)
        clock.advanceSeconds(1)
        machine.onLiveFixSample(sample(speed = 1.4f, bearing = 123f))
        assertEquals(123f, (machine.state.value as LocationState.LiveFix).sample.movementBearingDeg!!, 0f)
    }

    @Test fun nonFiniteValuesAreSanitizedToUnknown() {
        grantPrecise()
        machine.onLiveFixSample(sample(accuracy = Float.NaN, speed = Float.POSITIVE_INFINITY, altitude = Double.NaN))
        val s = (machine.state.value as LocationState.DegradedFix).sample
        assertNull(s.accuracyMeters); assertNull(s.speedMps); assertNull(s.altitudeMeters)
    }

    // ---- Satellites ----
    @Test fun satellitesAreReportedWhenFreshAndDroppedWhenOld() {
        grantPrecise()
        machine.onSatelliteTelemetry(SatelliteTelemetry(7, 19, clock.nanos))
        assertEquals(7, (machine.state.value as LocationState.Acquiring).satellites!!.satellitesUsedInFix)
        clock.advanceSeconds(11)
        machine.onWatchdogTick()
        assertNull((machine.state.value as LocationState.Acquiring).satellites)
    }

    @Test fun clearInMemoryLastKnownRemovesPosition() {
        grantPrecise()
        machine.onLiveFixSample(sample())
        machine.clearInMemoryLastKnown()
        assertNull(machine.state.value.displaySampleOrNull())
    }

    @Test fun fullDistinctionBetweenCachedLiveDegradedStaleAndRevokedStates() {
        grantPrecise()

        // 1. Cached OS position is reference-only inside Acquiring, never LiveFix
        machine.onOsLastKnownSample(sample(ageSeconds = 5, accuracy = 4f))
        val cached = machine.state.value as LocationState.Acquiring
        assertEquals(StaleReason.OS_CACHED_ONLY, cached.lastKnownFallback!!.reason)
        assertFalse(cached.isLiveReliable)

        // 2. Fresh precise accurate fix becomes LiveFix
        clock.advanceSeconds(1)
        assertTrue(machine.onLiveFixSample(sample(ageSeconds = 0, accuracy = 6f)))
        assertTrue(machine.state.value is LocationState.LiveFix)
        assertTrue(machine.state.value.isLiveReliable)

        // 3. Poor accuracy becomes DegradedFix (not live)
        clock.advanceSeconds(1)
        assertTrue(machine.onLiveFixSample(sample(ageSeconds = 0, accuracy = 70f)))
        val lowAcc = machine.state.value as LocationState.DegradedFix
        assertEquals(DegradedReason.LOW_ACCURACY, lowAcc.reason)
        assertFalse(lowAcc.isLiveReliable)

        // 4. Freshness expiry demotes to LastKnown(AGE_EXCEEDED)
        clock.advanceSeconds(20)
        machine.onWatchdogTick()
        val stale = machine.state.value as LocationState.LastKnown
        assertEquals(StaleReason.AGE_EXCEEDED, stale.reason)
        assertFalse(stale.isLiveReliable)

        // 5. Permission revocation evicts all in-memory coordinates
        machine.onEnvironmentChanged(LocationPermissionState.DENIED, true, true, true)
        val revoked = machine.state.value as LocationState.PermissionDenied
        assertNull(revoked.lastKnownFallback)
        assertNull(revoked.displaySampleOrNull())
    }
}
