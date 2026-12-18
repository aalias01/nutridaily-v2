package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "weights",
    indices = [Index(value = ["userId", "dayKey"], unique = true)]
)
data class WeightEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val dayKey: String,
    val weightKg: Double,
    val updatedAt: String,
    val deletedAt: String?,
    val synced: Boolean = false
)
