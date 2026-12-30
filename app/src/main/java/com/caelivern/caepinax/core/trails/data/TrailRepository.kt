package com.caelivern.caepinax.core.trails.data

import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailSession
import kotlinx.coroutines.flow.Flow

/**
 * Local-only, offline repository for user-initiated foreground trail recordings.
 */
interface TrailRepository {
    fun observeSessions(): Flow<List<TrailSession>>
    fun observeTrailDetail(trailId: String): Flow<TrailDetail?>
    suspend fun getTrailDetail(trailId: String): TrailDetail?
    suspend fun createSession(session: TrailSession): TrailSession
    suspend fun updateSession(session: TrailSession): TrailSession
    suspend fun appendPointAndUpdateSession(point: TrackPoint, updatedSession: TrailSession): TrackPoint
    suspend fun recoverInterruptedSessions(nowMs: Long): Int
    suspend fun deleteTrail(trailId: String): Boolean
}
