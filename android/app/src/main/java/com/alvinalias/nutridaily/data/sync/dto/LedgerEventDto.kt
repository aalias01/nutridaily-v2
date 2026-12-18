package com.alvinalias.nutridaily.data.sync.dto

import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class LedgerEventDto(
    @SerialName("event_id") val eventId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("writer_id") val writerId: String,
    @SerialName("entry_id") val entryId: String,
    val seq: Int,
    @EncodeDefault @SerialName("parent_event_id") val parentEventId: String? = null,
    val op: String, // "add" | "amend" | "remove"
    @SerialName("day_key") val dayKey: String,
    @EncodeDefault val meal: String = "snack",
    @SerialName("food_snapshot") val foodSnapshot: JsonElement,
    @EncodeDefault @SerialName("target_id") val targetId: String? = null,
    @EncodeDefault @SerialName("base_kcal_snapshot") val baseKcalSnapshot: Double? = null,
    @EncodeDefault val source: String = "library",
    @SerialName("created_at") val createdAt: String
) {
    fun toEntity(synced: Boolean = true): LedgerEventEntity {
        return LedgerEventEntity(
            eventId = eventId,
            userId = userId,
            writerId = writerId,
            entryId = entryId,
            seq = seq,
            parentEventId = parentEventId,
            op = op,
            dayKey = dayKey,
            meal = meal,
            foodSnapshotJson = foodSnapshot.toString(),
            targetId = targetId,
            baseKcalSnapshot = baseKcalSnapshot,
            source = source,
            createdAt = createdAt,
            synced = synced
        )
    }

    companion object {
        fun fromEntity(entity: LedgerEventEntity, jsonParser: kotlinx.serialization.json.Json): LedgerEventDto {
            val jsonElement = try {
                jsonParser.parseToJsonElement(entity.foodSnapshotJson)
            } catch (e: Exception) {
                JsonObject(emptyMap())
            }
            return LedgerEventDto(
                eventId = entity.eventId,
                userId = entity.userId,
                writerId = entity.writerId,
                entryId = entity.entryId,
                seq = entity.seq,
                parentEventId = entity.parentEventId,
                op = entity.op,
                dayKey = entity.dayKey,
                meal = entity.meal,
                foodSnapshot = jsonElement,
                targetId = entity.targetId,
                baseKcalSnapshot = entity.baseKcalSnapshot,
                source = entity.source,
                createdAt = entity.createdAt
            )
        }
    }
}
