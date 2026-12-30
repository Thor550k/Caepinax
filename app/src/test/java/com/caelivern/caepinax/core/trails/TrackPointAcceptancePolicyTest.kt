package com.caelivern.caepinax.core.trails

import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.StaleReason
import com.caelivern.caepinax.core.location.UnavailableReason
import com.caelivern.caepinax.core.trails.engine.SampleEvaluation
import com.caelivern.caepinax.core.trails.engine.TrackPointAcceptancePolicy
import com.caelivern.caepinax.core.trails.model.RecordingLocationTrust
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrackSampleDecision
import com.caelivern.caepinax.core.trails.model.TrailRecordingConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPointAcceptancePolicyTest {

    private fun sample(
        lat: Double = 37.8651,
        lon: Double = -119.5383,
        acc: Float? = 6f,
        elapsedNs: Long = 10_000_000_000L,
        boot: Int = 1
    ) = GnssFixSample(
        point = GeoPoint(lat, lon),
        accuracyMeters = acc,
        altitudeMeters = 1200.0,
        speedMps = 1.4f,
        movementBearingDeg = 45f,
        bearingAccuracyDeg = 5f,
        elapsedRealtimeNanos = elapsedNs,
        bootCount = boot,
        provider = "gps",
        isPrecisePermission = true
    )

    private fun prev(
        lat: Double = 37.8651,
        lon: Double = -119.5383,
        elapsedNs: Long = 10_000_000_000L,
        boot: Int = 1
    ) = TrackPoint(
        trailId = "t1",
        sequenceIndex = 0,
        segmentIndex = 0,
        point = GeoPoint(lat, lon),
        altitudeMeters = 1200.0,
        accuracyMeters = 5f,
        speedMps = 1.4f,
        bearingDeg = 45f,
        elapsedRealtimeNanos = elapsedNs,
        bootCount = boot,
        recordedAtEpochMs = 1_000_000L
    )

    @Test
    fun rejectsAllNonLiveLocationStatesAndClassifiesTruthfully() {
        val s = sample()
        val nonLive = listOf(
            LocationState.DegradedFix(s, 100L, DegradedReason.LOW_ACCURACY, null) to RecordingLocationTrust.DEGRADED_NOT_RECORDED,
            LocationState.LastKnown(s, 60_000L, StaleReason.AGE_EXCEEDED, false) to RecordingLocationTrust.STALE_NOT_RECORDED,
            LocationState.Acquiring(true, null, null) to RecordingLocationTrust.ACQUIRING,
            LocationState.Unavailable(UnavailableReason.LOCATION_SERVICES_DISABLED, null) to RecordingLocationTrust.UNAVAILABLE,
            LocationState.PermissionDenied(true, null) to RecordingLocationTrust.PERMISSION_DENIED
        )
        for ((state, expectedTrust) in nonLive) {
            assertEquals(expectedTrust, TrackPointAcceptancePolicy.classifyLocationTrust(state))
            val eval = TrackPointAcceptancePolicy.evaluate(state, prev(), false)
            assertTrue(eval is SampleEvaluation.Reject)
            assertEquals(TrackSampleDecision.REJECTED_NOT_LIVE, (eval as SampleEvaluation.Reject).decision)
            assertTrue(eval.markGapForNextFix)
        }
        assertEquals(
            RecordingLocationTrust.LIVE_READY,
            TrackPointAcceptancePolicy.classifyLocationTrust(LocationState.LiveFix(s, 500L, null))
        )
    }

    @Test
    fun rejectsPoorAccuracyNullAccuracyBackwardTimeAndJitter() {
        val cfg = TrailRecordingConfig(maxAccuracyMeters = 20f, minDisplacementMeters = 3.0)

        val poor = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(acc = 45f), 0L, null), null, false, cfg
        ) as SampleEvaluation.Reject
        assertEquals(TrackSampleDecision.REJECTED_POOR_ACCURACY, poor.decision)

        val nullAcc = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(acc = null), 0L, null), null, false, cfg
        ) as SampleEvaluation.Reject
        assertEquals(TrackSampleDecision.REJECTED_POOR_ACCURACY, nullAcc.decision)

        val backward = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 37.8660, elapsedNs = 9_000_000_000L), 0L, null),
            prev(elapsedNs = 10_000_000_000L), false, cfg
        ) as SampleEvaluation.Reject
        assertEquals(TrackSampleDecision.REJECTED_STALE_OR_ANOMALY, backward.decision)

        // ~0.1m jitter rejected
        val jitter = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 37.865101, elapsedNs = 12_000_000_000L), 0L, null),
            prev(elapsedNs = 10_000_000_000L), false, cfg
        ) as SampleEvaluation.Reject
        assertEquals(TrackSampleDecision.REJECTED_DUPLICATE_OR_JITTER, jitter.decision)
    }

    @Test
    fun acceptsValidFixStartsNewSegmentOnGapOrBootChangeAndRejectsTeleport() {
        val cfg = TrailRecordingConfig(maxContinuousGapMs = 15_000L, maxPlausibleSpeedMps = 100.0)

        // Normal move (~111m north in 10s)
        val ok = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 37.8661, elapsedNs = 20_000_000_000L), 0L, null),
            prev(elapsedNs = 10_000_000_000L), false, cfg
        ) as SampleEvaluation.Accept
        assertFalse(ok.startNewSegment)
        assertEquals(TrackSampleDecision.ACCEPTED, ok.decision)

        // Time gap > 15s -> new segment
        val gap = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 37.8661, elapsedNs = 35_000_000_000L), 0L, null),
            prev(elapsedNs = 10_000_000_000L), false, cfg
        ) as SampleEvaluation.Accept
        assertTrue(gap.startNewSegment)
        assertEquals(TrackSampleDecision.ACCEPTED_NEW_SEGMENT, gap.decision)

        // Boot change -> new segment
        val reboot = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 37.8661, elapsedNs = 2_000_000_000L, boot = 2), 0L, null),
            prev(elapsedNs = 10_000_000_000L, boot = 1), false, cfg
        ) as SampleEvaluation.Accept
        assertTrue(reboot.startNewSegment)

        // Teleport spike (~111km in 1s) -> rejected & marks gap
        val teleport = TrackPointAcceptancePolicy.evaluate(
            LocationState.LiveFix(sample(lat = 38.8651, elapsedNs = 11_000_000_000L), 0L, null),
            prev(elapsedNs = 10_000_000_000L), false, cfg
        ) as SampleEvaluation.Reject
        assertEquals(TrackSampleDecision.REJECTED_STALE_OR_ANOMALY, teleport.decision)
        assertTrue(teleport.markGapForNextFix)
    }
}
