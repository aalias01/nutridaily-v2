package com.alvinalias.nutridaily.data.repository

import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.sync.CausalLedgerMaterializer
import com.alvinalias.nutridaily.data.sync.HealthConnectExportQueueWorker
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DaySummary
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

class DiaryRepository(
    private val db: NutriDailyDatabase,
    private val healthConnectWorker: HealthConnectExportQueueWorker? = null
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeDayEntries(userId: String, dayKey: String): Flow<List<DiaryEntry>> {
        return db.ledgerDao().observeEventsForDay(userId, dayKey).map { events ->
            CausalLedgerMaterializer.materializeEntries(events)
        }
    }

    suspend fun getDaySummary(
        userId: String,
        dayKey: String,
        defaultTargetKcal: Double = 2000.0,
        defaultTargetId: String? = null
    ): DaySummary = withContext(Dispatchers.IO) {
        val events = db.ledgerDao().getEventsForDay(userId, dayKey)
        val activeEntries = CausalLedgerMaterializer.materializeEntries(events)
        val goalEntity = db.goalDao().getDayGoal(userId, dayKey)
        val targetEntity = db.targetDao().getEffectiveTargetForDay(userId, dayKey)

        val fallbackTargetKcal = targetEntity?.kcal ?: defaultTargetKcal
        val fallbackTargetId = targetEntity?.id ?: defaultTargetId

        val addEvents = events.filter { it.op == "add" }.map { evt ->
            NutritionMath.AddEventSnapshot(
                eventId = evt.eventId,
                writerId = evt.writerId,
                createdAt = evt.createdAt,
                targetId = evt.targetId,
                baseKcalSnapshot = evt.baseKcalSnapshot
            )
        }
        val (resolvedBaselineKcal, resolvedTargetId) = NutritionMath.resolveDayBaselineTarget(
            allAddEventsForDay = addEvents,
            defaultPhaseTargetKcal = fallbackTargetKcal,
            defaultPhaseTargetId = fallbackTargetId
        )

        val isPastDay = dayKey < TimeUtil.todayLocalDayKey()

        NutritionMath.calculateDaySummary(
            dayKey = dayKey,
            entries = activeEntries,
            resolvedTargetKcal = goalEntity?.targetKcal ?: resolvedBaselineKcal,
            resolvedTargetId = resolvedTargetId,
            isPastDay = isPastDay,
            declaredFast = goalEntity?.intent == "fast",
            declaredReduced = goalEntity?.intent == "reduced",
            isIncompleteOverride = goalEntity?.incompleteOverride == "include",
            isUserIncomplete = goalEntity?.incomplete == true
        )
    }

    suspend fun getDayGoal(userId: String, dayKey: String): DayGoalEntity? = withContext(Dispatchers.IO) {
        db.goalDao().getDayGoal(userId, dayKey)
    }

    suspend fun getCurrentPhaseTarget(userId: String, dayKey: String = TimeUtil.todayLocalDayKey()): PhaseTargetEntity? =
        withContext(Dispatchers.IO) {
            db.targetDao().getEffectiveTargetForDay(userId, dayKey)
        }

    suspend fun getPhaseTargetHistory(userId: String): List<PhaseTargetEntity> =
        withContext(Dispatchers.IO) {
            db.targetDao().getTargetsForUser(userId)
        }

    suspend fun hasAddEventsOnDay(userId: String, dayKey: String): Boolean =
        withContext(Dispatchers.IO) {
            db.ledgerDao().getEventsForDay(userId, dayKey).any { it.op == "add" }
        }

    /**
     * Saves a new PhaseTarget row.
     * By default (`applyToday = true`), updates take effect immediately today even if meals were
     * already logged (also refreshing today's DayGoal targetKcal when no Reduced/Fast plan is active
     * so Today's calorie ring updates immediately while preserving Scenario 4's offline tie-breaker).
     * When `applyToday = false` and today already has logged meals, writes `effectiveFromDay = tomorrow`.
     */
    suspend fun savePhaseTarget(
        userId: String,
        kcal: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        fiberG: Double,
        sodiumMg: Double,
        potassiumMg: Double,
        naKRatio: Double? = 1.0,
        applyToday: Boolean = false
    ): PhaseTargetEntity = withContext(Dispatchers.IO) {
        val today = TimeUtil.todayLocalDayKey()
        val hasAddToday = db.ledgerDao().getEventsForDay(userId, today).any { it.op == "add" }
        val effectiveFromDay = if (applyToday || !hasAddToday) today else TimeUtil.addDays(today, 1)

        val target = PhaseTargetEntity(
            id = UUID.randomUUID().toString(),
            userId = userId,
            effectiveFromDay = effectiveFromDay,
            kcal = kcal.coerceIn(800.0, 6000.0),
            proteinG = proteinG.coerceAtLeast(0.0),
            carbsG = carbsG.coerceAtLeast(0.0),
            fatG = fatG.coerceAtLeast(0.0),
            fiberG = fiberG.coerceAtLeast(0.0),
            sodiumMg = sodiumMg.coerceAtLeast(0.0),
            potassiumMg = potassiumMg.coerceAtLeast(0.0),
            naKRatio = naKRatio,
            createdAt = TimeUtil.nowUtcIso(),
            synced = false
        )
        db.targetDao().upsertPhaseTarget(target)

        if (effectiveFromDay == today && hasAddToday) {
            val existingGoal = db.goalDao().getDayGoal(userId, today)
            val nowIso = TimeUtil.nowUtcIso()
            val updatedGoal = DayGoalEntity(
                id = existingGoal?.id ?: UUID.randomUUID().toString(),
                userId = userId,
                dayKey = today,
                intent = existingGoal?.intent,
                targetKcal = if (existingGoal?.intent == null) target.kcal else existingGoal.targetKcal,
                baseKcal = target.kcal,
                planClearedAt = existingGoal?.planClearedAt,
                planUpdatedAt = nowIso,
                incomplete = existingGoal?.incomplete ?: false,
                incompleteSource = existingGoal?.incompleteSource,
                incompleteOverride = existingGoal?.incompleteOverride,
                incompleteUpdatedAt = existingGoal?.incompleteUpdatedAt,
                synced = false
            )
            db.goalDao().upsertDayGoal(updatedGoal)
        }

        target
    }

    suspend fun logEntry(
        userId: String,
        dayKey: String,
        meal: String,
        foodSnapshot: FoodSnapshot,
        source: String = "library",
        targetId: String? = null,
        baseKcalSnapshot: Double? = null,
        createdAt: String? = null
    ): DiaryEntry = withContext(Dispatchers.IO) {
        val entryId = UUID.randomUUID().toString()
        val eventId = UUID.randomUUID().toString()
        val nowIso = createdAt ?: TimeUtil.nowUtcIso()

        val targetEntity = if (targetId == null || baseKcalSnapshot == null) {
            db.targetDao().getEffectiveTargetForDay(userId, dayKey)
        } else null

        val finalTargetId = targetId ?: targetEntity?.id
        val finalBaseKcal = baseKcalSnapshot ?: targetEntity?.kcal

        val event = LedgerEventEntity(
            eventId = eventId,
            userId = userId,
            writerId = userId,
            entryId = entryId,
            seq = 0,
            parentEventId = null,
            op = "add",
            dayKey = dayKey,
            meal = meal,
            foodSnapshotJson = json.encodeToString(FoodSnapshot.serializer(), foodSnapshot),
            targetId = finalTargetId,
            baseKcalSnapshot = finalBaseKcal,
            source = source,
            createdAt = nowIso,
            synced = false
        )

        db.ledgerDao().insertEvent(event)
        healthConnectWorker?.enqueueChange(entryId, userId, isDelete = false)
        flushHealthConnectQueue(userId)

        DiaryEntry(
            entryId = entryId,
            userId = userId,
            writerId = userId,
            dayKey = dayKey,
            meal = meal,
            foodSnapshot = foodSnapshot,
            targetId = finalTargetId,
            baseKcalSnapshot = finalBaseKcal,
            source = source,
            seq = 0,
            headEventId = eventId,
            createdAt = nowIso
        )
    }

    suspend fun amendEntry(
        existingEntry: DiaryEntry,
        updatedSnapshot: FoodSnapshot,
        updatedMeal: String = existingEntry.meal
    ): DiaryEntry = withContext(Dispatchers.IO) {
        val eventId = UUID.randomUUID().toString()
        val nextSeq = existingEntry.seq + 1
        val nowIso = TimeUtil.nowUtcIso()

        val deltaJsonString = buildSnapshotDeltaJson(existingEntry.foodSnapshot, updatedSnapshot)

        val amendEvent = LedgerEventEntity(
            eventId = eventId,
            userId = existingEntry.userId,
            writerId = existingEntry.userId,
            entryId = existingEntry.entryId,
            seq = nextSeq,
            parentEventId = existingEntry.headEventId,
            op = "amend",
            dayKey = existingEntry.dayKey,
            meal = updatedMeal,
            foodSnapshotJson = deltaJsonString,
            targetId = existingEntry.targetId,
            baseKcalSnapshot = existingEntry.baseKcalSnapshot,
            source = existingEntry.source,
            createdAt = nowIso,
            synced = false
        )

        db.ledgerDao().insertEvent(amendEvent)
        healthConnectWorker?.enqueueChange(existingEntry.entryId, existingEntry.userId, isDelete = false)
        flushHealthConnectQueue(existingEntry.userId)

        existingEntry.copy(
            meal = updatedMeal,
            foodSnapshot = updatedSnapshot,
            seq = nextSeq,
            headEventId = eventId
        )
    }

    suspend fun deleteEntry(entry: DiaryEntry) = withContext(Dispatchers.IO) {
        val eventId = UUID.randomUUID().toString()
        val nextSeq = entry.seq + 1
        val nowIso = TimeUtil.nowUtcIso()

        val removeEvent = LedgerEventEntity(
            eventId = eventId,
            userId = entry.userId,
            writerId = entry.userId,
            entryId = entry.entryId,
            seq = nextSeq,
            parentEventId = entry.headEventId,
            op = "remove",
            dayKey = entry.dayKey,
            meal = entry.meal,
            foodSnapshotJson = "{}",
            targetId = entry.targetId,
            baseKcalSnapshot = entry.baseKcalSnapshot,
            source = entry.source,
            createdAt = nowIso,
            synced = false
        )

        db.ledgerDao().insertEvent(removeEvent)
        healthConnectWorker?.enqueueChange(entry.entryId, entry.userId, isDelete = true)
        flushHealthConnectQueue(entry.userId)
    }

    /**
     * Independent calorie plan setter (Reduced or Fast). Preserves incomplete fields untouched.
     */
    suspend fun setCaloriePlan(
        userId: String,
        dayKey: String,
        intent: String, // "reduced" | "fast"
        targetKcal: Double
    ) = withContext(Dispatchers.IO) {
        val existing = db.goalDao().getDayGoal(userId, dayKey)
        val nowIso = TimeUtil.nowUtcIso()
        val effectiveTarget = db.targetDao().getEffectiveTargetForDay(userId, dayKey)
        val baseKcal = existing?.baseKcal ?: effectiveTarget?.kcal ?: 2000.0
        val clampedKcal = if (intent == "fast") 0.0 else targetKcal.coerceIn(200.0, 6000.0)

        db.goalDao().upsertDayGoal(
            DayGoalEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                userId = userId,
                dayKey = dayKey,
                intent = intent,
                targetKcal = clampedKcal,
                baseKcal = baseKcal,
                planClearedAt = null,
                planUpdatedAt = nowIso,
                incomplete = existing?.incomplete ?: false,
                incompleteSource = existing?.incompleteSource,
                incompleteOverride = existing?.incompleteOverride,
                incompleteUpdatedAt = existing?.incompleteUpdatedAt,
                synced = false
            )
        )
    }

    /**
     * Clears calorie plan without ever wiping incomplete flags.
     */
    suspend fun clearCaloriePlan(userId: String, dayKey: String) = withContext(Dispatchers.IO) {
        val existing = db.goalDao().getDayGoal(userId, dayKey) ?: return@withContext
        val nowIso = TimeUtil.nowUtcIso()
        db.goalDao().upsertDayGoal(
            existing.copy(
                intent = null,
                targetKcal = null,
                planClearedAt = nowIso,
                planUpdatedAt = nowIso,
                synced = false
            )
        )
    }

    /**
     * Independent incomplete / include-override setter. Preserves calorie plan fields untouched.
     */
    suspend fun setDayIncomplete(
        userId: String,
        dayKey: String,
        incomplete: Boolean,
        source: String = "user",
        overrideInclude: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val existing = db.goalDao().getDayGoal(userId, dayKey)
        val nowIso = TimeUtil.nowUtcIso()
        db.goalDao().upsertDayGoal(
            DayGoalEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                userId = userId,
                dayKey = dayKey,
                intent = existing?.intent,
                targetKcal = existing?.targetKcal,
                baseKcal = existing?.baseKcal,
                planClearedAt = existing?.planClearedAt,
                planUpdatedAt = existing?.planUpdatedAt,
                incomplete = incomplete,
                incompleteSource = if (incomplete) source else null,
                incompleteOverride = if (!incomplete && overrideInclude) "include" else null,
                incompleteUpdatedAt = nowIso,
                synced = false
            )
        )
    }

    /**
     * Convenience wrapper for callers toggling a single status; preserves coexistence rules.
     */
    suspend fun setDayStatus(userId: String, dayKey: String, status: DayStatus) = withContext(Dispatchers.IO) {
        when (status) {
            DayStatus.FAST -> setCaloriePlan(userId, dayKey, "fast", 0.0)
            DayStatus.REDUCED -> {
                val effective = db.targetDao().getEffectiveTargetForDay(userId, dayKey)?.kcal ?: 2000.0
                setCaloriePlan(userId, dayKey, "reduced", (effective * 0.75).coerceAtLeast(200.0))
            }
            DayStatus.INCOMPLETE -> setDayIncomplete(userId, dayKey, incomplete = true, source = "user")
            DayStatus.NORMAL -> {
                clearCaloriePlan(userId, dayKey)
                setDayIncomplete(userId, dayKey, incomplete = false, overrideInclude = true)
            }
        }
    }

    suspend fun flushHealthConnectQueue(userId: String): Int = withContext(Dispatchers.IO) {
        val worker = healthConnectWorker ?: return@withContext 0
        val events = db.ledgerDao().getAllEventsForUser(userId)
        val activeEntries = CausalLedgerMaterializer.materializeEntries(events)
        val map = activeEntries.associateBy { it.entryId }
        worker.processPendingItems(userId, map)
    }

    suspend fun flushHealthConnectQueue(activeEntries: List<DiaryEntry>): Int = withContext(Dispatchers.IO) {
        val worker = healthConnectWorker ?: return@withContext 0
        val map = activeEntries.associateBy { it.entryId }
        worker.processPendingItems(null, map)
    }

    private fun buildSnapshotDeltaJson(base: FoodSnapshot, updated: FoodSnapshot): String {
        val obj = buildJsonObject {
            if (updated.name != base.name) put("name", updated.name)
            if (updated.brand != base.brand) {
                if (updated.brand == null) put("brand", JsonNull)
                else put("brand", updated.brand)
            }
            if (updated.kcal != base.kcal) put("kcal", updated.kcal)
            if (updated.proteinG != base.proteinG) {
                if (updated.proteinG == null) put("proteinG", JsonNull)
                else put("proteinG", updated.proteinG)
            }
            if (updated.carbsG != base.carbsG) {
                if (updated.carbsG == null) put("carbsG", JsonNull)
                else put("carbsG", updated.carbsG)
            }
            if (updated.fatG != base.fatG) {
                if (updated.fatG == null) put("fatG", JsonNull)
                else put("fatG", updated.fatG)
            }
            if (updated.fiberG != base.fiberG) {
                if (updated.fiberG == null) put("fiberG", JsonNull)
                else put("fiberG", updated.fiberG)
            }
            if (updated.sodiumMg != base.sodiumMg) {
                if (updated.sodiumMg == null) put("sodiumMg", JsonNull)
                else put("sodiumMg", updated.sodiumMg)
            }
            if (updated.potassiumMg != base.potassiumMg) {
                if (updated.potassiumMg == null) put("potassiumMg", JsonNull)
                else put("potassiumMg", updated.potassiumMg)
            }
            if (updated.servingUnit != base.servingUnit) put("servingUnit", updated.servingUnit)
            if (updated.grams != base.grams) put("grams", updated.grams)
            if (updated.note != base.note) {
                if (updated.note == null) put("note", JsonNull)
                else put("note", updated.note)
            }
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }
}
