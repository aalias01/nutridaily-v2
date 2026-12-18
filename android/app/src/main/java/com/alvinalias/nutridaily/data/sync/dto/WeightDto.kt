package com.alvinalias.nutridaily.data.sync.dto

import com.alvinalias.nutridaily.data.local.entity.WeightEntity
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class WeightDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("day_key") val dayKey: String,
    @SerialName("weight_kg") val weightKg: Double,
    @SerialName("updated_at") val updatedAt: String,
    @EncodeDefault @SerialName("deleted_at") val deletedAt: String? = null
) {
    fun toEntity(synced: Boolean = true): WeightEntity {
        return WeightEntity(
            id = id,
            userId = userId,
            dayKey = dayKey,
            weightKg = weightKg,
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            synced = synced
        )
    }

    companion object {
        fun fromEntity(entity: WeightEntity): WeightDto = WeightDto(
            id = entity.id,
            userId = entity.userId,
            dayKey = entity.dayKey,
            weightKg = entity.weightKg,
            updatedAt = entity.updatedAt,
            deletedAt = entity.deletedAt
        )
    }
}
