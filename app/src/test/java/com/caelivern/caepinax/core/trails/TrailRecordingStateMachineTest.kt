package com.caelivern.caepinax.core.trails

import com.caelivern.caepinax.core.location.DegradedReason
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.trails.engine.TrailRecordingStateMachine
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailRecordingStateMachineTest {

    private class FakeClock(
        var elapsedNanos: Long = 1_000_000_000L,
        var bootCount: Int = 1
    ) : MonotonicClock {
        override fun elapsedRealtimeNanos(): Long = elapsedNanos
        override fun currentBootCount(): Int = bootCount
    }

    private fun liveFix(lat: Double, lon: Double, clock: FakeClock, acc: Float = 5f) = LocationState.LiveFix(
        sample = GnssFixSample(
            point = GeoPoint(lat, lon),
            accuracyMeters = acc,
            altitudeMeters = 500.0,
            speedMps = 1.5f,
            movementBearingDeg = 0f,
            bearingAccuracyDeg = 4f,
            elapsedRealtimeNanos = clock.elapsedNanos,
            bootCount = clock.bootCount,
            provider = "gps",
            isPrecisePermission = true
        ),
        ageMillis = 0L,
        satellites = null
    )

    @Test
    fun monotonicDurationFreezesDuringPauseAndSegmentsSplitOnResume() {
        val clock = FakeClock(elapsedNanos = 10_000_000_000L)
        val sm = TrailRecordingStateMachine(clock)

        assertNull(sm.currentSession())
        sm.startNew("t1", "Morning Hike", nowEpochMs = 1_000L)

        // First two fixes in segment 0 (5s apart)
        assertNotNull(sm.evaluateAndAppend(liveFix(37.000, -122.0, clock), 1_000L))
        clock.elapsedNanos += 5_000_000_000L
        assertNotNull(sm.evaluateAndAppend(liveFix(37.001, -122.0, clock), 6_000L))
        assertEquals(5_000L, sm.currentElapsedActiveMs())
        assertEquals(1, sm.currentSession()!!.segmentCount)

        // Degraded fix rejected without adding a point
        clock.elapsedNanos += 2_000_000_000L
        val degraded = LocationState.DegradedFix(
            liveFix(37.002, -122.0, clock, acc = 80f).sample,
            0L,
            DegradedReason.LOW_ACCURACY,
            null
        )
        assertNull(sm.evaluateAndAppend(degraded, 8_000L))
        assertEquals(1, sm.rejectedSampleCount)
        assertEquals(2, sm.currentPoints().size)

        // Auto-pause in background freezes duration even as monotonic clock advances
        val paused = sm.pause(nowEpochMs = 999_999L, fromBackground = true)
        assertEquals(TrailSessionStatus.PAUSED, paused?.status)
        assertTrue(sm.autoPausedInBackground)
        clock.elapsedNanos += 60_000_000_000L
        assertEquals(7_000L, sm.currentElapsedActiveMs())
        assertNull(sm.evaluateAndAppend(liveFix(37.010, -122.0, clock), 1_000_000L))

        // Explicit resume starts segment 1 and clears auto-pause flag
        val resumed = sm.resume(nowEpochMs = 1_000_000L)
        assertEquals(TrailSessionStatus.RECORDING, resumed?.status)
        assertFalse(sm.autoPausedInBackground)
        clock.elapsedNanos += 3_000_000_000L
        val afterResume = sm.evaluateAndAppend(liveFix(37.020, -122.0, clock), 1_003_000L)
        assertNotNull(afterResume)
        assertEquals(1, afterResume!!.point.segmentIndex)
        assertEquals(2, afterResume.updatedSession.segmentCount)
        assertEquals(10_000L, sm.currentElapsedActiveMs())

        val stopped = sm.stop(nowEpochMs = 1_004_000L)
        assertEquals(TrailSessionStatus.COMPLETED, stopped?.status)
        assertEquals(3, stopped?.pointCount)
        assertEquals(2, stopped?.segmentCount)
        assertNull(sm.currentSession())
    }

    @Test
    fun resumeInterruptedStartsNewSegmentWithoutBridgingOldPoints() {
        val clock = FakeClock(elapsedNanos = 50_000_000_000L, bootCount = 2)
        val sm = TrailRecordingStateMachine(clock)
        val existingSession = TrailSession(
            id = "int-1",
            name = "Interrupted Walk",
            status = TrailSessionStatus.INTERRUPTED,
            startedAtEpochMs = 1000L,
            updatedAtEpochMs = 2000L,
            activeDurationMs = 12_000L,
            pointCount = 1,
            segmentCount = 1,
            lastBootCount = 1
        )
        val existingPoint = TrackPoint(
            id = 1L,
            trailId = "int-1",
            sequenceIndex = 0,
            segmentIndex = 0,
            point = GeoPoint(37.0, -122.0),
            altitudeMeters = 100.0,
            accuracyMeters = 5f,
            speedMps = 1f,
            bearingDeg = 0f,
            elapsedRealtimeNanos = 10_000_000_000L,
            bootCount = 1,
            recordedAtEpochMs = 1500L
        )
        sm.resumeInterrupted(TrailDetail(existingSession, listOf(existingPoint)), nowEpochMs = 5_000L)
        val next = sm.evaluateAndAppend(liveFix(37.005, -122.0, clock), 6_000L)
        assertNotNull(next)
        assertEquals(1, next!!.point.segmentIndex)
        assertEquals(1, next.point.sequenceIndex)
        assertEquals(2, next.updatedSession.segmentCount)
        assertEquals(12_000L, next.updatedSession.activeDurationMs)
    }
}
