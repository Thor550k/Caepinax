package com.caelivern.caepinax.core.trails.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TrailDao {
    @Query("SELECT * FROM trail_sessions ORDER BY updated_at_ms DESC, started_at_ms DESC, id ASC")
    fun observeAllSessions(): Flow<List<TrailSessionEntity>>

    @Query("SELECT * FROM trail_sessions WHERE id = :id LIMIT 1")
    fun observeSessionById(id: String): Flow<TrailSessionEntity?>

    @Query("SELECT * FROM trail_points WHERE trail_id = :trailId ORDER BY sequence_index ASC")
    fun observePointsForTrail(trailId: String): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM trail_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): TrailSessionEntity?

    @Query("SELECT * FROM trail_sessions WHERE status = :status ORDER BY updated_at_ms DESC")
    suspend fun getSessionsByStatus(status: String): List<TrailSessionEntity>

    @Query("SELECT * FROM trail_points WHERE trail_id = :trailId ORDER BY sequence_index ASC")
    suspend fun getPointsForTrailOnce(trailId: String): List<TrackPointEntity>

    @Upsert
    suspend fun upsertSession(entity: TrailSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(entity: TrackPointEntity): Long

    @Query("UPDATE trail_sessions SET status = 'INTERRUPTED', updated_at_ms = :nowMs WHERE status = 'RECORDING'")
    suspend fun markRecordingSessionsInterrupted(nowMs: Long): Int

    @Query("DELETE FROM trail_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: String): Int
}
