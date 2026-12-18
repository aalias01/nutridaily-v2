package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "day_goals",
    indices = [Index(value = ["userId", "dayKey"], unique = true)]
)
data class DayGoalEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val dayKey: String,
    val intent: String?,
    val targetKcal: Double?,
    val baseKcal: Double?,
    val planClearedAt: String?,
    val planUpdatedAt: String?,
    val incomplete: Boolean,
    val incompleteSource: String?,
    val incompleteOverride: String?,
    val incompleteUpdatedAt: String?,
    val synced: Boolean = false
)
