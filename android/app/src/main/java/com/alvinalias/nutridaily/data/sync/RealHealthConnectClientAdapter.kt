package com.alvinalias.nutridaily.data.sync

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RealHealthConnectClientAdapter(
    private val context: Context
) : FakeHealthConnectClient {

    private fun requireClient(): HealthConnectClient {
        val status = HealthConnectClient.getSdkStatus(context)
        if (status != HealthConnectClient.SDK_AVAILABLE) {
            throw IllegalStateException("Health Connect SDK unavailable (status=$status)")
        }
        return HealthConnectClient.getOrCreate(context)
    }

    override suspend fun upsertRecord(clientRecordId: String, clientRecordVersion: Long, entry: DiaryEntry) {
        val hcClient = requireClient()
        val zoneId = ZoneId.systemDefault()

        val parsedInstant = try {
            Instant.parse(entry.createdAt)
        } catch (_: Exception) {
            Instant.now()
        }

        // Honor backdated entries: if createdAt's local date does not match dayKey, anchor to dayKey noon local time
        val instant = try {
            val targetDate = LocalDate.parse(entry.dayKey)
            val createdLocalDate = parsedInstant.atZone(zoneId).toLocalDate()
            if (createdLocalDate == targetDate) {
                parsedInstant
            } else {
                targetDate.atTime(12, 0).atZone(zoneId).toInstant()
            }
        } catch (_: Exception) {
            parsedInstant
        }

        val zoneOffset = zoneId.rules.getOffset(instant)

        val mealTypeInt = when (entry.meal.lowercase()) {
            "breakfast" -> MealType.MEAL_TYPE_BREAKFAST
            "lunch" -> MealType.MEAL_TYPE_LUNCH
            "dinner" -> MealType.MEAL_TYPE_DINNER
            "snack" -> MealType.MEAL_TYPE_SNACK
            else -> MealType.MEAL_TYPE_UNKNOWN
        }

        // Coverage honesty: Populate ONLY non-null fields on NutritionRecord. Leave unknown fields null (never write 0).
        val record = NutritionRecord(
            name = entry.foodSnapshot.name,
            mealType = mealTypeInt,
            energy = Energy.kilocalories(entry.foodSnapshot.kcal),
            protein = entry.foodSnapshot.proteinG?.let { Mass.grams(it) },
            totalCarbohydrate = entry.foodSnapshot.carbsG?.let { Mass.grams(it) },
            totalFat = entry.foodSnapshot.fatG?.let { Mass.grams(it) },
            dietaryFiber = entry.foodSnapshot.fiberG?.let { Mass.grams(it) },
            sodium = entry.foodSnapshot.sodiumMg?.let { Mass.milligrams(it) },
            potassium = entry.foodSnapshot.potassiumMg?.let { Mass.milligrams(it) },
            startTime = instant,
            startZoneOffset = zoneOffset,
            endTime = instant.plusSeconds(60),
            endZoneOffset = zoneOffset,
            metadata = Metadata(
                clientRecordId = clientRecordId,
                clientRecordVersion = clientRecordVersion
            )
        )

        hcClient.insertRecords(listOf(record))
    }

    override suspend fun deleteRecord(clientRecordId: String) {
        val hcClient = requireClient()
        hcClient.deleteRecords(
            recordType = NutritionRecord::class,
            recordIdsList = emptyList(),
            clientRecordIdsList = listOf(clientRecordId)
        )
    }

    override fun getStoredRecords(): Map<String, Long> = emptyMap()
}
