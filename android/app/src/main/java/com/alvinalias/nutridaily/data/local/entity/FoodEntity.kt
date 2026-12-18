package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "foods")
data class FoodEntity(
    @PrimaryKey val id: String,
    val ownerUserId: String,
    val householdId: String?,
    val visibility: String, // "private" | "household"
    val name: String,
    val brand: String?,
    val version: Int,
    val per100Json: String,
    val unitsJson: String,
    val aliasesJson: String,
    val updatedAt: String,
    val deletedAt: String?,
    val synced: Boolean = false,
    val recipeJson: String? = null
)
