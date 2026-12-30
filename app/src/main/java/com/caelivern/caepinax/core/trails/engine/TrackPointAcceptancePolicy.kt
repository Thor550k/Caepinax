package com.caelivern.caepinax.core.trails.engine

import com.caelivern.caepinax.core.location.GnssFixSample
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.navigation.GeodesicMath
import com.caelivern.caepinax.core.trails.model.RecordingLocationTrust
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrackSampleDecision
import com.caelivern.caepinax.core.trails.model.TrailRecordingConfig

sealed interface SampleEvaluation {
    data class Accept(
        val sample: GnssFixSample,
        val startNewSegment: Boolean,
        val decision: TrackSampleDecision
    ) : SampleEvaluation

    data class Reject(
        val decision: TrackSampleDecision,
        val markGapForNextFix: Boolean
    ) : SampleEvaluation
}

/**
 * Pure-Kotlin gatekeeper ensuring only valid, fresh, accurate [LocationState.LiveFix] samples
 * are recorded into a trail. Never fabricates fixes and forces a new segment across pauses,
 * GNSS outages, large monotonic time gaps, or boot-count changes.
 */
object TrackPointAcceptancePolicy {

    fun classifyLocationTrust(locationState: LocationState): RecordingLocationTrust = when (locationState) {
        is LocationState.LiveFix -> RecordingLocationTrust.LIVE_READY
        is LocationState.DegradedFix -> RecordingLocationTrust.DEGRADED_NOT_RECORDED
        is LocationState.LastKnown -> RecordingLocationTrust.STALE_NOT_RECORDED
        is LocationState.Acquiring -> RecordingLocationTrust.ACQUIRING
        is LocationState.Unavailable -> RecordingLocationTrust.UNAVAILABLE
        is LocationState.PermissionDenied -> RecordingLocationTrust.PERMISSION_DENIED
    }

    fun evaluate(
        locationState: LocationState,
        lastAccepted: TrackPoint?,
        pendingNewSegment: Boolean,
        config: TrailRecordingConfig = TrailRecordingConfig()
    ): SampleEvaluation {
        if (locationState !is LocationState.LiveFix) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_NOT_LIVE,
                markGapForNextFix = lastAccepted != null
            )
        }

        val sample = locationState.sample
        val lat = sample.point.latitude
        val lon = sample.point.longitude
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_INVALID_COORDS,
                markGapForNextFix = false
            )
        }

        val acc = sample.accuracyMeters
        if (acc == null || !acc.isFinite() || acc <= 0f || acc > config.maxAccuracyMeters) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_POOR_ACCURACY,
                markGapForNextFix = false
            )
        }

        if (sample.elapsedRealtimeNanos <= 0L) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_STALE_OR_ANOMALY,
                markGapForNextFix = false
            )
        }

        if (lastAccepted == null) {
            return SampleEvaluation.Accept(
                sample = sample,
                startNewSegment = true,
                decision = TrackSampleDecision.ACCEPTED
            )
        }

        if (sample.bootCount != lastAccepted.bootCount) {
            return SampleEvaluation.Accept(
                sample = sample,
                startNewSegment = true,
                decision = TrackSampleDecision.ACCEPTED_NEW_SEGMENT
            )
        }

        val dtNanos = sample.elapsedRealtimeNanos - lastAccepted.elapsedRealtimeNanos
        if (dtNanos <= 0L) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_STALE_OR_ANOMALY,
                markGapForNextFix = false
            )
        }

        val dtMs = dtNanos / 1_000_000L
        val distMeters = GeodesicMath.distanceMeters(lastAccepted.point, sample.point)

        if (pendingNewSegment || dtMs > config.maxContinuousGapMs) {
            return SampleEvaluation.Accept(
                sample = sample,
                startNewSegment = true,
                decision = TrackSampleDecision.ACCEPTED_NEW_SEGMENT
            )
        }

        if (dtMs > 0L) {
            val impliedSpeedMps = distMeters / (dtMs / 1000.0)
            if (impliedSpeedMps.isFinite() && impliedSpeedMps > config.maxPlausibleSpeedMps) {
                return SampleEvaluation.Reject(
                    decision = TrackSampleDecision.REJECTED_STALE_OR_ANOMALY,
                    markGapForNextFix = true
                )
            }
        }

        if (distMeters < config.minDisplacementMeters) {
            return SampleEvaluation.Reject(
                decision = TrackSampleDecision.REJECTED_DUPLICATE_OR_JITTER,
                markGapForNextFix = false
            )
        }

        return SampleEvaluation.Accept(
            sample = sample,
            startNewSegment = false,
            decision = TrackSampleDecision.ACCEPTED
        )
    }
}
