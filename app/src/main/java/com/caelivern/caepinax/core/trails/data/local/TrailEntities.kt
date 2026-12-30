package com.caelivern.caepinax.core.trails.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trail_sessions",
    indices = [
        Index(value = ["updated_at_ms"]),
        Index(value = ["status"]),
        Index(value = ["started_at_ms"])
    ]
)
data class TrailSessionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "notes")
    val notes: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "started_at_ms")
    val startedAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "ended_at_ms")
    val endedAtEpochMs: Long?,
    @ColumnInfo(name = "active_duration_ms")
    val activeDurationMs: Long,
    @ColumnInfo(name = "distance_meters")
    val distanceMeters: Double,
    @ColumnInfo(name = "point_count")
    val pointCount: Int,
    @ColumnInfo(name = "segment_count")
    val segmentCount: Int,
    @ColumnInfo(name = "elevation_gain_meters")
    val elevationGainMeters: Double?,
    @ColumnInfo(name = "min_altitude_meters")
    val minAltitudeMeters: Double?,
    @ColumnInfo(name = "max_altitude_meters")
    val maxAltitudeMeters: Double?,
    @ColumnInfo(name = "last_boot_count")
    val lastBootCount: Int?
)

@Entity(
    tableName = "trail_points",
    foreignKeys = [
        ForeignKey(
            entity = TrailSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["trail_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["trail_id", "sequence_index"], unique = true),
        Index(value = ["trail_id"])
    ]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "trail_id")
    val trailId: String,
    @ColumnInfo(name = "sequence_index")
    val sequenceIndex: Int,
    @ColumnInfo(name = "segment_index")
    val segmentIndex: Int,
    @ColumnInfo(name = "latitude")
    val latitude: Double,
    @ColumnInfo(name = "longitude")
    val longitude: Double,
    @ColumnInfo(name = "altitude_meters")
    val altitudeMeters: Double?,
    @ColumnInfo(name = "accuracy_meters")
    val accuracyMeters: Float?,
    @ColumnInfo(name = "speed_mps")
    val speedMps: Float?,
    @ColumnInfo(name = "bearing_deg")
    val bearingDeg: Float?,
    @ColumnInfo(name = "elapsed_realtime_nanos")
    val elapsedRealtimeNanos: Long,
    @ColumnInfo(name = "boot_count")
    val bootCount: Int,
    @ColumnInfo(name = "recorded_at_ms")
    val recordedAtEpochMs: Long
)
