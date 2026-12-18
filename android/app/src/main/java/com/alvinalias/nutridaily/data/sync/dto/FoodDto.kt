package com.alvinalias.nutridaily.data.sync.dto

import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class FoodDto(
    val id: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    @EncodeDefault @SerialName("household_id") val householdId: String? = null,
    @EncodeDefault val visibility: String = "private",
    val name: String,
    @EncodeDefault val brand: String? = null,
    @EncodeDefault val version: Int = 1,
    val per100: JsonElement,
    @EncodeDefault val units: JsonElement = JsonArray(emptyList()),
    @EncodeDefault val aliases: JsonElement = JsonArray(emptyList()),
    @SerialName("updated_at") val updatedAt: String,
    @EncodeDefault @SerialName("deleted_at") val deletedAt: String? = null,
    @EncodeDefault val recipe: JsonElement? = null
) {
    fun toEntity(synced: Boolean = true): FoodEntity {
        return FoodEntity(
            id = id,
            ownerUserId = ownerUserId,
            householdId = householdId,
            visibility = visibility,
            name = name,
            brand = brand,
            version = version,
            per100Json = per100.toString(),
            unitsJson = units.toString(),
            aliasesJson = aliases.toString(),
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            synced = synced,
            recipeJson = recipe?.toString()
        )
    }

    companion object {
        fun fromEntity(entity: FoodEntity, json: Json): FoodDto {
            val per100Elem = try {
                json.parseToJsonElement(entity.per100Json)
            } catch (_: Exception) {
                JsonObject(emptyMap())
            }
            val unitsElem = try {
                json.parseToJsonElement(entity.unitsJson)
            } catch (_: Exception) {
                JsonArray(emptyList())
            }
            val aliasesElem = try {
                json.parseToJsonElement(entity.aliasesJson)
            } catch (_: Exception) {
                JsonArray(emptyList())
            }
            val recipeElem = entity.recipeJson?.let { raw ->
                try {
                    json.parseToJsonElement(raw)
                } catch (_: Exception) {
                    null
                }
            }
            return FoodDto(
                id = entity.id,
                ownerUserId = entity.ownerUserId,
                householdId = entity.householdId,
                visibility = entity.visibility,
                name = entity.name,
                brand = entity.brand,
                version = entity.version,
                per100 = per100Elem,
                units = unitsElem,
                aliases = aliasesElem,
                updatedAt = entity.updatedAt,
                deletedAt = entity.deletedAt,
                recipe = recipeElem
            )
        }
    }
}
