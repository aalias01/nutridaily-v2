package com.alvinalias.nutridaily.data.repository

import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.WeightEntity
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class WeightEntry(
    val id: String,
    val userId: String,
    val dayKey: String,
    val weightKg: Double,
    val updatedAt: String
)

class WeightRepository(
    private val db: NutriDailyDatabase
) {
    suspend fun recordWeight(userId: String, dayKey: String, weightKg: Double): WeightEntry = withContext(Dispatchers.IO) {
        val existingWeights = db.weightDao().getWeightsForUser(userId)
        val existing = existingWeights.find { it.dayKey == dayKey }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val nowIso = TimeUtil.nowUtcIso()

        val entity = WeightEntity(
            id = id,
            userId = userId,
            dayKey = dayKey,
            weightKg = weightKg,
            updatedAt = nowIso,
            deletedAt = null,
            synced = false
        )

        db.weightDao().upsertWeight(entity)
        WeightEntry(id, userId, dayKey, weightKg, nowIso)
    }

    suspend fun getWeights(userId: String): List<WeightEntry> = withContext(Dispatchers.IO) {
        db.weightDao().getWeightsForUser(userId).map {
            WeightEntry(it.id, it.userId, it.dayKey, it.weightKg, it.updatedAt)
        }
    }
}
