package com.caelivern.caepinax.core.waypoints.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WaypointDao {
    @Query("SELECT * FROM waypoints ORDER BY updated_at_ms DESC, name COLLATE NOCASE ASC, id ASC")
    fun observeAll(): Flow<List<WaypointEntity>>

    @Query("SELECT * FROM waypoints WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<WaypointEntity?>

    @Query(
        "SELECT DISTINCT collection FROM waypoints " +
            "WHERE collection IS NOT NULL AND TRIM(collection) != '' " +
            "ORDER BY collection COLLATE NOCASE ASC"
    )
    fun observeCollections(): Flow<List<String>>

    @Query("SELECT * FROM waypoints WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WaypointEntity?

    @Query("SELECT * FROM waypoints ORDER BY updated_at_ms DESC, name COLLATE NOCASE ASC, id ASC")
    suspend fun getAllOnce(): List<WaypointEntity>

    @Upsert
    suspend fun upsert(entity: WaypointEntity)

    @Query("DELETE FROM waypoints WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("UPDATE waypoints SET is_favorite = :isFavorite, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean, updatedAtMs: Long): Int

    @Query("SELECT COUNT(*) FROM waypoints")
    suspend fun count(): Int
}
