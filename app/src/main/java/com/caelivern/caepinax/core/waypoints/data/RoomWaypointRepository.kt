package com.caelivern.caepinax.core.waypoints.data

import androidx.room.withTransaction
import com.caelivern.caepinax.core.waypoints.data.local.CaepinaxDatabase
import com.caelivern.caepinax.core.waypoints.data.local.toDomainOrNull
import com.caelivern.caepinax.core.waypoints.data.local.toEntity
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointValidator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class RoomWaypointRepository(
    private val database: CaepinaxDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) : WaypointRepository {

    private val dao = database.waypointDao()

    override fun observeWaypoints(): Flow<List<Waypoint>> =
        dao.observeAll()
            .map { rows -> rows.mapNotNull { it.toDomainOrNull() } }
            .flowOn(ioDispatcher)

    override fun observeWaypoint(id: String): Flow<Waypoint?> =
        dao.observeById(id)
            .map { it?.toDomainOrNull() }
            .flowOn(ioDispatcher)

    override fun observeCollections(): Flow<List<String>> =
        dao.observeCollections()
            .flowOn(ioDispatcher)

    override suspend fun getById(id: String): Waypoint? = withContext(ioDispatcher) {
        dao.getById(id)?.toDomainOrNull()
    }

    override suspend fun save(waypoint: Waypoint): Waypoint = withContext(ioDispatcher) {
        dao.upsert(waypoint.toEntity())
        waypoint
    }

    override suspend fun duplicate(id: String, nowMs: Long): Waypoint? = withContext(ioDispatcher) {
        database.withTransaction {
            val original = dao.getById(id)?.toDomainOrNull() ?: return@withTransaction null
            val copy = original.copy(
                id = idGenerator(),
                name = WaypointValidator.buildDuplicateName(original.name),
                createdAtEpochMs = nowMs.coerceAtLeast(0L),
                updatedAtEpochMs = nowMs.coerceAtLeast(0L)
            )
            dao.upsert(copy.toEntity())
            copy
        }
    }

    override suspend fun delete(id: String): Waypoint? = withContext(ioDispatcher) {
        database.withTransaction {
            val existing = dao.getById(id)?.toDomainOrNull() ?: return@withTransaction null
            val deleted = dao.deleteById(id)
            if (deleted > 0) existing else null
        }
    }

    override suspend fun restore(waypoint: Waypoint): Waypoint = withContext(ioDispatcher) {
        dao.upsert(waypoint.toEntity())
        waypoint
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean, nowMs: Long): Boolean =
        withContext(ioDispatcher) {
            dao.setFavorite(id, isFavorite, nowMs.coerceAtLeast(0L)) > 0
        }
}
