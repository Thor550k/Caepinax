package com.caelivern.caepinax.core.trails.data

import androidx.room.withTransaction
import com.caelivern.caepinax.core.trails.data.local.toDomainOrNull
import com.caelivern.caepinax.core.trails.data.local.toEntity
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomTrailRepository(
    private val database: CaepinaxDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : TrailRepository {

    private val dao = database.trailDao()

    override fun observeSessions(): Flow<List<TrailSession>> =
        dao.observeAllSessions()
            .map { rows -> rows.mapNotNull { it.toDomainOrNull() } }
            .flowOn(ioDispatcher)

    override fun observeTrailDetail(trailId: String): Flow<TrailDetail?> =
        combine(
            dao.observeSessionById(trailId),
            dao.observePointsForTrail(trailId)
        ) { sessionRow, pointRows ->
            val session = sessionRow?.toDomainOrNull() ?: return@combine null
            TrailDetail(
                session = session,
                points = pointRows.mapNotNull { it.toDomainOrNull() }
            )
        }.flowOn(ioDispatcher)

    override suspend fun getTrailDetail(trailId: String): TrailDetail? = withContext(ioDispatcher) {
        val session = dao.getSessionById(trailId)?.toDomainOrNull() ?: return@withContext null
        val points = dao.getPointsForTrailOnce(trailId).mapNotNull { it.toDomainOrNull() }
        TrailDetail(session = session, points = points)
    }

    override suspend fun createSession(session: TrailSession): TrailSession = withContext(ioDispatcher) {
        dao.upsertSession(session.toEntity())
        session
    }

    override suspend fun updateSession(session: TrailSession): TrailSession = withContext(ioDispatcher) {
        dao.upsertSession(session.toEntity())
        session
    }

    override suspend fun appendPointAndUpdateSession(
        point: TrackPoint,
        updatedSession: TrailSession
    ): TrackPoint = withContext(ioDispatcher) {
        database.withTransaction {
            // Upsert parent session first so a concurrent startRecording()+first-fix race
            // can never violate the trail_points.trail_id FOREIGN KEY constraint.
            dao.upsertSession(updatedSession.toEntity())
            val rowId = dao.insertPoint(point.toEntity())
            point.copy(id = rowId)
        }
    }

    override suspend fun recoverInterruptedSessions(nowMs: Long): Int = withContext(ioDispatcher) {
        dao.markRecordingSessionsInterrupted(nowMs.coerceAtLeast(0L))
    }

    override suspend fun deleteTrail(trailId: String): Boolean = withContext(ioDispatcher) {
        dao.deleteSessionById(trailId) > 0
    }
}
