package com.caelivern.caepinax.core.waypoints.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "waypoints",
    indices = [
        Index(value = ["updated_at_ms"]),
        Index(value = ["collection"]),
        Index(value = ["is_favorite"]),
        Index(value = ["name"])
    ]
)
data class WaypointEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "notes")
    val notes: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double,
    @ColumnInfo(name = "longitude")
    val longitude: Double,
    @ColumnInfo(name = "altitude_meters")
    val altitudeMeters: Double?,
    @ColumnInfo(name = "horizontal_accuracy_meters")
    val horizontalAccuracyMeters: Float?,
    @ColumnInfo(name = "provenance")
    val provenance: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "color_id")
    val colorId: String,
    @ColumnInfo(name = "icon_id")
    val iconId: String,
    @ColumnInfo(name = "collection")
    val collection: String?,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean
)
