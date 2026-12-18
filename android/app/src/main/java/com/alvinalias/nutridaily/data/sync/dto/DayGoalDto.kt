package com.alvinalias.nutridaily.data.sync.dto

import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class DayGoalDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("day_key") val dayKey: String,
    @EncodeDefault val intent: String? = null,
    @EncodeDefault @SerialName("target_kcal") val targetKcal: Double? = null,
    @EncodeDefault @SerialName("base_kcal") val baseKcal: Double? = null,
    @EncodeDefault @SerialName("plan_cleared_at") val planClearedAt: String? = null,
    @EncodeDefault @SerialName("plan_updated_at") val planUpdatedAt: String? = null,
    @EncodeDefault val incomplete: Boolean = false,
    @EncodeDefault @SerialName("incomplete_source") val incompleteSource: String? = null,
    @EncodeDefault @SerialName("incomplete_override") val incompleteOverride: String? = null,
    @EncodeDefault @SerialName("incomplete_updated_at") val incompleteUpdatedAt: String? = null
) {
    fun toEntity(synced: Boolean = true): DayGoalEntity {
        return DayGoalEntity(
            id = id,
            userId = userId,
            dayKey = dayKey,
            intent = intent,
            targetKcal = targetKcal,
            baseKcal = baseKcal,
            planClearedAt = planClearedAt,
            planUpdatedAt = planUpdatedAt,
            incomplete = incomplete,
            incompleteSource = incompleteSource,
            incompleteOverride = incompleteOverride,
            incompleteUpdatedAt = incompleteUpdatedAt,
            synced = synced
        )
    }

    companion object {
        fun fromEntity(entity: DayGoalEntity): DayGoalDto = DayGoalDto(
            id = entity.id,
            userId = entity.userId,
            dayKey = entity.dayKey,
            intent = entity.intent,
            targetKcal = entity.targetKcal,
            baseKcal = entity.baseKcal,
            planClearedAt = entity.planClearedAt,
            planUpdatedAt = entity.planUpdatedAt,
            incomplete = entity.incomplete,
            incompleteSource = entity.incompleteSource,
            incompleteOverride = entity.incompleteOverride,
            incompleteUpdatedAt = entity.incompleteUpdatedAt
        )
    }
}
