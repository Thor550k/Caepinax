package com.caelivern.caepinax.core.waypoints.data

import com.caelivern.caepinax.core.waypoints.model.Waypoint
import kotlinx.coroutines.flow.Flow

interface WaypointRepository {
    fun observeWaypoints(): Flow<List<Waypoint>>
    fun observeWaypoint(id: String): Flow<Waypoint?>
    fun observeCollections(): Flow<List<String>>
    suspend fun getById(id: String): Waypoint?
    suspend fun save(waypoint: Waypoint): Waypoint
    suspend fun duplicate(id: String, nowMs: Long = System.currentTimeMillis()): Waypoint?
    suspend fun delete(id: String): Waypoint?
    suspend fun restore(waypoint: Waypoint): Waypoint
    suspend fun setFavorite(id: String, isFavorite: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean
}
