package com.caelivern.caepinax.core.trails.engine

import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrackSampleDecision
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailRecordingConfig
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.core.trails.model.TrailValidationConstants
import kotlin.math.max

data class AcceptedPointResult(
    val point: TrackPoint,
    val updatedSession: TrailSession,
    val decision: TrackSampleDecision
)

/**
 * Pure-Kotlin state machine governing foreground-only trail recording.
 *
 * Uses [MonotonicClock.elapsedRealtimeNanos] exclusively for active recording duration
 * so wall-clock adjustments can never corrupt recorded elapsed time.
 */
class TrailRecordingStateMachine(
    private val clock: MonotonicClock
) {
    private var config: TrailRecordingConfig = TrailRecordingConfig()
    private var session: TrailSession? = null
    private var points: MutableList<TrackPoint> = mutableListOf()
    private var accumulatedActiveMs: Long = 0L
    private var activeStartElapsedNanos: Long? = null
    private var pendingNewSegment: Boolean = false
    var autoPausedInBackground: Boolean = false
        private set
    var rejectedSampleCount: Int = 0
        private set
    var lastSampleDecision: TrackSampleDecision = TrackSampleDecision.NONE
        private set

    fun updateConfig(newConfig: TrailRecordingConfig) {
        config = newConfig
    }

    fun currentSession(): TrailSession? = session

    fun currentPoints(): List<TrackPoint> = points.toList()

    fun currentElapsedActiveMs(): Long {
        val s = session ?: return 0L
        if (s.status != TrailSessionStatus.RECORDING) return accumulatedActiveMs.coerceAtLeast(0L)
        val start = activeStartElapsedNanos ?: return accumulatedActiveMs.coerceAtLeast(0L)
        val deltaMs = max(0L, (clock.elapsedRealtimeNanos() - start) / 1_000_000L)
        return (accumulatedActiveMs + deltaMs).coerceAtLeast(0L)
    }

    fun startNew(
        id: String,
        nameInput: String,
        nowEpochMs: Long
    ): TrailSession {
        val safeName = TrailValidationConstants.sanitizeTrailName(nameInput, nowEpochMs)
        val nowElapsed = clock.elapsedRealtimeNanos()
        val boot = clock.currentBootCount()
        val created = TrailSession(
            id = id,
            name = safeName,
            status = TrailSessionStatus.RECORDING,
            startedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            activeDurationMs = 0L,
            distanceMeters = 0.0,
            pointCount = 0,
            segmentCount = 0,
            lastBootCount = boot
        )
        session = created
        points = mutableListOf()
        accumulatedActiveMs = 0L
        activeStartElapsedNanos = nowElapsed
        pendingNewSegment = true
        autoPausedInBackground = false
        rejectedSampleCount = 0
        lastSampleDecision = TrackSampleDecision.NONE
        return created
    }

    fun resumeInterrupted(
        detail: TrailDetail,
        nowEpochMs: Long
    ): TrailSession {
        val ordered = detail.points.sortedBy { it.sequenceIndex }.toMutableList()
        val metrics = TrailDistanceCalculator.compute(ordered, config.minElevationGainStepMeters)
        val resumed = detail.session.copy(
            status = TrailSessionStatus.RECORDING,
            updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            endedAtEpochMs = null,
            activeDurationMs = detail.session.activeDurationMs.coerceAtLeast(0L),
            distanceMeters = metrics.distanceMeters,
            pointCount = metrics.pointCount,
            segmentCount = metrics.segmentCount,
            elevationGainMeters = metrics.elevationGainMeters,
            minAltitudeMeters = metrics.minAltitudeMeters,
            maxAltitudeMeters = metrics.maxAltitudeMeters,
            lastBootCount = clock.currentBootCount()
        )
        session = resumed
        points = ordered
        accumulatedActiveMs = resumed.activeDurationMs
        activeStartElapsedNanos = clock.elapsedRealtimeNanos()
        pendingNewSegment = true
        autoPausedInBackground = false
        rejectedSampleCount = 0
        lastSampleDecision = TrackSampleDecision.NONE
        return resumed
    }

    fun pause(
        nowEpochMs: Long,
        fromBackground: Boolean = false
    ): TrailSession? {
        val current = session ?: return null
        if (current.status != TrailSessionStatus.RECORDING) return current
        accumulatedActiveMs = currentElapsedActiveMs()
        activeStartElapsedNanos = null
        pendingNewSegment = true
        autoPausedInBackground = fromBackground
        val updated = current.copy(
            status = TrailSessionStatus.PAUSED,
            updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            activeDurationMs = accumulatedActiveMs
        )
        session = updated
        return updated
    }

    fun resume(nowEpochMs: Long): TrailSession? {
        val current = session ?: return null
        if (current.status != TrailSessionStatus.PAUSED && current.status != TrailSessionStatus.INTERRUPTED) {
            return current
        }
        activeStartElapsedNanos = clock.elapsedRealtimeNanos()
        pendingNewSegment = true
        autoPausedInBackground = false
        val updated = current.copy(
            status = TrailSessionStatus.RECORDING,
            updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            endedAtEpochMs = null,
            lastBootCount = clock.currentBootCount()
        )
        session = updated
        return updated
    }

    fun stop(nowEpochMs: Long): TrailSession? {
        val current = session ?: return null
        val finalDuration = currentElapsedActiveMs()
        val metrics = TrailDistanceCalculator.compute(points, config.minElevationGainStepMeters)
        val finished = current.copy(
            status = TrailSessionStatus.COMPLETED,
            updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            endedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
            activeDurationMs = finalDuration,
            distanceMeters = metrics.distanceMeters,
            pointCount = metrics.pointCount,
            segmentCount = metrics.segmentCount,
            elevationGainMeters = metrics.elevationGainMeters,
            minAltitudeMeters = metrics.minAltitudeMeters,
            maxAltitudeMeters = metrics.maxAltitudeMeters
        )
        session = null
        points = mutableListOf()
        accumulatedActiveMs = 0L
        activeStartElapsedNanos = null
        pendingNewSegment = false
        autoPausedInBackground = false
        rejectedSampleCount = 0
        lastSampleDecision = TrackSampleDecision.NONE
        return finished
    }

    fun clearIfMatches(trailId: String) {
        if (session?.id == trailId) {
            session = null
            points = mutableListOf()
            accumulatedActiveMs = 0L
            activeStartElapsedNanos = null
            pendingNewSegment = false
            autoPausedInBackground = false
            rejectedSampleCount = 0
            lastSampleDecision = TrackSampleDecision.NONE
        }
    }

    fun evaluateAndAppend(
        locationState: LocationState,
        nowEpochMs: Long
    ): AcceptedPointResult? {
        val current = session ?: return null
        if (current.status != TrailSessionStatus.RECORDING) return null

        val lastAccepted = points.lastOrNull()
        return when (val eval = TrackPointAcceptancePolicy.evaluate(locationState, lastAccepted, pendingNewSegment, config)) {
            is SampleEvaluation.Reject -> {
                if (eval.markGapForNextFix) {
                    pendingNewSegment = true
                }
                rejectedSampleCount += 1
                lastSampleDecision = eval.decision
                null
            }
            is SampleEvaluation.Accept -> {
                val nextSeq = (lastAccepted?.sequenceIndex ?: -1) + 1
                val nextSeg = when {
                    lastAccepted == null -> 0
                    eval.startNewSegment -> lastAccepted.segmentIndex + 1
                    else -> lastAccepted.segmentIndex
                }
                val newPoint = TrackPoint(
                    trailId = current.id,
                    sequenceIndex = nextSeq,
                    segmentIndex = nextSeg,
                    point = eval.sample.point,
                    altitudeMeters = eval.sample.altitudeMeters?.takeIf { it.isFinite() },
                    accuracyMeters = eval.sample.accuracyMeters?.takeIf { it.isFinite() },
                    speedMps = eval.sample.speedMps?.takeIf { it.isFinite() },
                    bearingDeg = eval.sample.movementBearingDeg?.takeIf { it.isFinite() },
                    elapsedRealtimeNanos = eval.sample.elapsedRealtimeNanos,
                    bootCount = eval.sample.bootCount,
                    recordedAtEpochMs = nowEpochMs.coerceAtLeast(0L)
                )
                points.add(newPoint)
                pendingNewSegment = false
                lastSampleDecision = eval.decision

                val metrics = TrailDistanceCalculator.compute(points, config.minElevationGainStepMeters)
                val updatedSession = current.copy(
                    updatedAtEpochMs = nowEpochMs.coerceAtLeast(0L),
                    activeDurationMs = currentElapsedActiveMs(),
                    distanceMeters = metrics.distanceMeters,
                    pointCount = metrics.pointCount,
                    segmentCount = metrics.segmentCount,
                    elevationGainMeters = metrics.elevationGainMeters,
                    minAltitudeMeters = metrics.minAltitudeMeters,
                    maxAltitudeMeters = metrics.maxAltitudeMeters,
                    lastBootCount = eval.sample.bootCount
                )
                session = updatedSession
                AcceptedPointResult(newPoint, updatedSession, eval.decision)
            }
        }
    }
}
