package com.alvinalias.nutridaily.data.sync

import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

object CausalLedgerMaterializer {
    private val json = Json { ignoreUnknownKeys = true }

    private val eventComparator = compareBy<LedgerEventEntity> { it.seq }
        .thenBy { it.createdAt }
        .thenBy { it.writerId }
        .thenBy { it.eventId }

    fun materializeEntries(events: List<LedgerEventEntity>): List<DiaryEntry> {
        val grouped = events.groupBy { it.entryId }
        val activeEntries = mutableListOf<DiaryEntry>()

        for ((entryId, entryEvents) in grouped) {
            val addEvents = entryEvents.filter { it.op == "add" }
            if (addEvents.isEmpty()) {
                // Out-of-order child event retained safely until root add arrives
                continue
            }

            // Duplicate add fails closed: pick canonical root add deterministically
            val rootAdd = addEvents.minWithOrNull(eventComparator) ?: continue

            // Tombstone check: REMOVE tombstones its generation even against concurrent AMENDs
            val removeEvents = entryEvents.filter { it.op == "remove" }
            if (removeEvents.isNotEmpty()) {
                continue
            }

            // Merge AMEND events in canonical causal/tie-breaker order
            val amendEvents = entryEvents.filter { it.op == "amend" }.sortedWith(eventComparator)

            var currentMeal = rootAdd.meal
            var currentSnapshot = parseSnapshot(rootAdd.foodSnapshotJson)
            var currentTargetId = rootAdd.targetId
            var currentBaseKcalSnapshot = rootAdd.baseKcalSnapshot
            var headEvent: LedgerEventEntity = rootAdd

            for (amend in amendEvents) {
                if (eventComparator.compare(amend, headEvent) > 0) {
                    headEvent = amend
                }

                currentMeal = amend.meal.ifEmpty { currentMeal }
                currentSnapshot = mergeSnapshotWithJson(currentSnapshot, amend.foodSnapshotJson)
                if (amend.targetId != null) currentTargetId = amend.targetId
                if (amend.baseKcalSnapshot != null) currentBaseKcalSnapshot = amend.baseKcalSnapshot
            }

            activeEntries.add(
                DiaryEntry(
                    entryId = entryId,
                    userId = rootAdd.userId,
                    writerId = rootAdd.writerId,
                    dayKey = rootAdd.dayKey,
                    meal = currentMeal,
                    foodSnapshot = currentSnapshot,
                    targetId = currentTargetId,
                    baseKcalSnapshot = currentBaseKcalSnapshot,
                    source = rootAdd.source,
                    seq = headEvent.seq,
                    headEventId = headEvent.eventId,
                    createdAt = rootAdd.createdAt
                )
            )
        }

        return activeEntries
    }

    private fun parseSnapshot(jsonString: String): FoodSnapshot {
        return try {
            json.decodeFromString<FoodSnapshot>(jsonString)
        } catch (_: Exception) {
            FoodSnapshot(name = "Unknown Food", kcal = 0.0)
        }
    }

    fun mergeSnapshotWithJson(base: FoodSnapshot, amendJsonString: String): FoodSnapshot {
        val rootObj = try {
            json.parseToJsonElement(amendJsonString) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return parseSnapshot(amendJsonString)

        var name = base.name
        var brand = base.brand
        var kcal = base.kcal
        var proteinG = base.proteinG
        var carbsG = base.carbsG
        var fatG = base.fatG
        var fiberG = base.fiberG
        var sodiumMg = base.sodiumMg
        var potassiumMg = base.potassiumMg
        var servingUnit = base.servingUnit
        var grams = base.grams
        var note = base.note

        if (rootObj.containsKey("name")) {
            val v = (rootObj["name"] as? JsonPrimitive)?.contentOrNull
            if (!v.isNullOrEmpty()) name = v
        }
        if (rootObj.containsKey("brand")) {
            brand = readNullableString(rootObj, "brand")
        }
        if (rootObj.containsKey("kcal")) {
            val v = (rootObj["kcal"] as? JsonPrimitive)?.doubleOrNull
            if (v != null) kcal = v
        }
        if (rootObj.containsKey("proteinG")) {
            proteinG = readNullableDouble(rootObj, "proteinG", proteinG)
        }
        if (rootObj.containsKey("carbsG")) {
            carbsG = readNullableDouble(rootObj, "carbsG", carbsG)
        }
        if (rootObj.containsKey("fatG")) {
            fatG = readNullableDouble(rootObj, "fatG", fatG)
        }
        if (rootObj.containsKey("fiberG")) {
            fiberG = readNullableDouble(rootObj, "fiberG", fiberG)
        }
        if (rootObj.containsKey("sodiumMg")) {
            sodiumMg = readNullableDouble(rootObj, "sodiumMg", sodiumMg)
        }
        if (rootObj.containsKey("potassiumMg")) {
            potassiumMg = readNullableDouble(rootObj, "potassiumMg", potassiumMg)
        }
        if (rootObj.containsKey("servingUnit")) {
            val v = (rootObj["servingUnit"] as? JsonPrimitive)?.contentOrNull
            if (!v.isNullOrEmpty()) servingUnit = v
        }
        if (rootObj.containsKey("grams")) {
            val v = (rootObj["grams"] as? JsonPrimitive)?.doubleOrNull
            if (v != null) grams = v
        }
        if (rootObj.containsKey("note")) {
            note = readNullableString(rootObj, "note")
        }

        return FoodSnapshot(
            name = name,
            brand = brand,
            kcal = kcal,
            proteinG = proteinG,
            carbsG = carbsG,
            fatG = fatG,
            fiberG = fiberG,
            sodiumMg = sodiumMg,
            potassiumMg = potassiumMg,
            servingUnit = servingUnit,
            grams = grams,
            note = note
        )
    }

    private fun readNullableString(obj: JsonObject, key: String): String? {
        val elem = obj[key]
        if (elem == null || elem is JsonNull) return null
        return (elem as? JsonPrimitive)?.contentOrNull
    }

    private fun readNullableDouble(obj: JsonObject, key: String, fallback: Double?): Double? {
        val elem = obj[key]
        if (elem == null || elem is JsonNull) return null
        return (elem as? JsonPrimitive)?.doubleOrNull ?: fallback
    }
}
