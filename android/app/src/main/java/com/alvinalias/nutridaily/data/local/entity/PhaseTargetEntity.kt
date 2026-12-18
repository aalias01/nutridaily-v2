package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "phase_targets")
data class PhaseTargetEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val effectiveFromDay: String,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val sodiumMg: Double,
    val potassiumMg: Double,
    val naKRatio: Double?,
    val createdAt: String,
    val synced: Boolean = false
)
