package com.alvinalias.nutridaily.data.sync.dto

import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PhaseTargetDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("effective_from_day") val effectiveFromDay: String,
    val kcal: Double,
    @SerialName("protein_g") val proteinG: Double,
    @SerialName("carbs_g") val carbsG: Double,
    @SerialName("fat_g") val fatG: Double,
    @SerialName("fiber_g") val fiberG: Double,
    @SerialName("sodium_mg") val sodiumMg: Double,
    @SerialName("potassium_mg") val potassiumMg: Double,
    @EncodeDefault @SerialName("na_k_ratio") val naKRatio: Double? = null,
    @SerialName("created_at") val createdAt: String
) {
    fun toEntity(synced: Boolean = true): PhaseTargetEntity {
        return PhaseTargetEntity(
            id = id,
            userId = userId,
            effectiveFromDay = effectiveFromDay,
            kcal = kcal,
            proteinG = proteinG,
            carbsG = carbsG,
            fatG = fatG,
            fiberG = fiberG,
            sodiumMg = sodiumMg,
            potassiumMg = potassiumMg,
            naKRatio = naKRatio,
            createdAt = createdAt,
            synced = synced
        )
    }

    companion object {
        fun fromEntity(entity: PhaseTargetEntity): PhaseTargetDto = PhaseTargetDto(
            id = entity.id,
            userId = entity.userId,
            effectiveFromDay = entity.effectiveFromDay,
            kcal = entity.kcal,
            proteinG = entity.proteinG,
            carbsG = entity.carbsG,
            fatG = entity.fatG,
            fiberG = entity.fiberG,
            sodiumMg = entity.sodiumMg,
            potassiumMg = entity.potassiumMg,
            naKRatio = entity.naKRatio,
            createdAt = entity.createdAt
        )
    }
}
