package com.caelivern.caepinax.core.trails.data.local

import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus

fun TrailSessionEntity.toDomainOrNull(): TrailSession? {
    val parsedStatus = TrailSessionStatus.fromStoredName(status) ?: return null
    val safeDist = if (distanceMeters.isFinite() && distanceMeters >= 0.0) distanceMeters else 0.0
    return TrailSession(
        id = id,
        name = name,
        notes = notes,
        status = parsedStatus,
        startedAtEpochMs = startedAtEpochMs.coerceAtLeast(0L),
        updatedAtEpochMs = updatedAtEpochMs.coerceAtLeast(0L),
        endedAtEpochMs = endedAtEpochMs?.coerceAtLeast(0L),
        activeDurationMs = activeDurationMs.coerceAtLeast(0L),
        distanceMeters = safeDist,
        pointCount = pointCount.coerceAtLeast(0),
        segmentCount = segmentCount.coerceAtLeast(0),
        elevationGainMeters = elevationGainMeters?.takeIf { it.isFinite() && it >= 0.0 },
        minAltitudeMeters = minAltitudeMeters?.takeIf { it.isFinite() },
        maxAltitudeMeters = maxAltitudeMeters?.takeIf { it.isFinite() },
        lastBootCount = lastBootCount
    )
}

fun TrailSession.toEntity(): TrailSessionEntity = TrailSessionEntity(
    id = id,
    name = name,
    notes = notes,
    status = status.storedName,
    startedAtEpochMs = startedAtEpochMs.coerceAtLeast(0L),
    updatedAtEpochMs = updatedAtEpochMs.coerceAtLeast(0L),
    endedAtEpochMs = endedAtEpochMs?.coerceAtLeast(0L),
    activeDurationMs = activeDurationMs.coerceAtLeast(0L),
    distanceMeters = if (distanceMeters.isFinite() && distanceMeters >= 0.0) distanceMeters else 0.0,
    pointCount = pointCount.coerceAtLeast(0),
    segmentCount = segmentCount.coerceAtLeast(0),
    elevationGainMeters = elevationGainMeters?.takeIf { it.isFinite() && it >= 0.0 },
    minAltitudeMeters = minAltitudeMeters?.takeIf { it.isFinite() },
    maxAltitudeMeters = maxAltitudeMeters?.takeIf { it.isFinite() },
    lastBootCount = lastBootCount
)

fun TrackPointEntity.toDomainOrNull(): TrackPoint? {
    if (sequenceIndex < 0 || segmentIndex < 0) return null
    val geoPoint = GeoPoint.createOrNull(latitude, longitude) ?: return null
    return TrackPoint(
        id = id,
        trailId = trailId,
        sequenceIndex = sequenceIndex,
        segmentIndex = segmentIndex,
        point = geoPoint,
        altitudeMeters = altitudeMeters?.takeIf { it.isFinite() },
        accuracyMeters = accuracyMeters?.takeIf { it.isFinite() && it >= 0f },
        speedMps = speedMps?.takeIf { it.isFinite() && it >= 0f },
        bearingDeg = bearingDeg?.takeIf { it.isFinite() },
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        bootCount = bootCount,
        recordedAtEpochMs = recordedAtEpochMs.coerceAtLeast(0L)
    )
}

fun TrackPoint.toEntity(): TrackPointEntity = TrackPointEntity(
    id = id,
    trailId = trailId,
    sequenceIndex = sequenceIndex.coerceAtLeast(0),
    segmentIndex = segmentIndex.coerceAtLeast(0),
    latitude = point.latitude,
    longitude = point.longitude,
    altitudeMeters = altitudeMeters?.takeIf { it.isFinite() },
    accuracyMeters = accuracyMeters?.takeIf { it.isFinite() && it >= 0f },
    speedMps = speedMps?.takeIf { it.isFinite() && it >= 0f },
    bearingDeg = bearingDeg?.takeIf { it.isFinite() },
    elapsedRealtimeNanos = elapsedRealtimeNanos,
    bootCount = bootCount,
    recordedAtEpochMs = recordedAtEpochMs.coerceAtLeast(0L)
)
