package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.data.local.dao.FoodDao
import com.alvinalias.nutridaily.data.local.dao.GoalDao
import com.alvinalias.nutridaily.data.local.dao.HcSyncDao
import com.alvinalias.nutridaily.data.local.dao.LedgerDao
import com.alvinalias.nutridaily.data.local.dao.TargetDao
import com.alvinalias.nutridaily.data.local.dao.WeightDao
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import com.alvinalias.nutridaily.data.local.entity.HcSyncQueueEntity
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.local.entity.WeightEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeLedgerDao : LedgerDao {
    private val events = mutableListOf<LedgerEventEntity>()
    private val stateFlow = MutableStateFlow<List<LedgerEventEntity>>(emptyList())

    override suspend fun insertEvent(event: LedgerEventEntity): Long {
        val existingIndex = events.indexOfFirst { it.eventId == event.eventId }
        if (existingIndex < 0) {
            events.add(event)
            stateFlow.value = events.toList()
        }
        return 1L
    }

    override suspend fun insertEvents(eventsList: List<LedgerEventEntity>) {
        for (e in eventsList) {
            insertEvent(e)
        }
    }

    override suspend fun getAllEventsForUser(userId: String): List<LedgerEventEntity> {
        return events.filter { it.userId == userId }.sortedBy { it.createdAt }
    }

    override suspend fun getEventsForDay(userId: String, dayKey: String): List<LedgerEventEntity> {
        return events.filter { it.userId == userId && it.dayKey == dayKey }.sortedBy { it.createdAt }
    }

    override fun observeEventsForDay(userId: String, dayKey: String): Flow<List<LedgerEventEntity>> {
        return stateFlow.map { list ->
            list.filter { it.userId == userId && it.dayKey == dayKey }.sortedBy { it.createdAt }
        }
    }

    override suspend fun getUnsyncedEvents(): List<LedgerEventEntity> {
        return events.filter { !it.synced }
    }

    override suspend fun markEventsSynced(eventIds: List<String>) {
        val idsSet = eventIds.toSet()
        for (i in events.indices) {
            if (idsSet.contains(events[i].eventId)) {
                events[i] = events[i].copy(synced = true)
            }
        }
        stateFlow.value = events.toList()
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for (i in events.indices) {
            if (events[i].userId == oldUserId) {
                val w = if (events[i].writerId == oldUserId) newUserId else events[i].writerId
                events[i] = events[i].copy(userId = newUserId, writerId = w, synced = false)
            }
        }
        stateFlow.value = events.toList()
    }

    override suspend fun deleteAllForUser(userId: String) {
        events.removeAll { it.userId == userId }
        stateFlow.value = events.toList()
    }
}

class FakeFoodDao : FoodDao {
    private val foods = mutableMapOf<String, FoodEntity>()

    override suspend fun upsertFood(food: FoodEntity) {
        foods[food.id] = food
    }

    override suspend fun upsertFoods(foodsList: List<FoodEntity>) {
        for (f in foodsList) foods[f.id] = f
    }

    override suspend fun getAvailableFoods(userId: String, householdId: String?): List<FoodEntity> {
        return foods.values.filter { food ->
            (food.ownerUserId == userId || (food.visibility == "household" && food.householdId == householdId)) && food.deletedAt == null
        }
    }

    override suspend fun getFoodById(foodId: String): FoodEntity? = foods[foodId]

    override suspend fun getUnsyncedFoods(userId: String): List<FoodEntity> {
        return foods.values.filter { it.ownerUserId == userId && !it.synced }
    }

    override suspend fun markFoodsSynced(foodIds: List<String>) {
        for (id in foodIds) {
            foods[id]?.let { foods[id] = it.copy(synced = true) }
        }
    }

    override suspend fun softDeleteFood(foodId: String, ownerUserId: String, deletedAt: String): Int {
        val existing = foods[foodId] ?: return 0
        if (existing.ownerUserId != ownerUserId) return 0
        foods[foodId] = existing.copy(deletedAt = deletedAt, updatedAt = deletedAt, synced = false)
        return 1
    }

    override suspend fun getAllCachedHouseholdFoods(): List<FoodEntity> {
        return foods.values.filter { it.visibility == "household" }
    }

    override suspend fun deleteFoodsById(foodIds: List<String>) {
        val idsSet = foodIds.toSet()
        foods.keys.removeAll(idsSet)
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for ((id, food) in foods.entries.toList()) {
            if (food.ownerUserId == oldUserId) {
                foods[id] = food.copy(ownerUserId = newUserId, synced = false)
            }
        }
    }

    override suspend fun deleteAllForUser(userId: String) {
        foods.values.removeAll { it.ownerUserId == userId }
    }
}

class FakeWeightDao : WeightDao {
    private val weights = mutableMapOf<String, WeightEntity>()

    override suspend fun upsertWeight(weight: WeightEntity) {
        weights.values.removeAll { it.userId == weight.userId && it.dayKey == weight.dayKey && it.id != weight.id }
        weights[weight.id] = weight
    }

    override suspend fun upsertWeights(weightsList: List<WeightEntity>) {
        for (w in weightsList) upsertWeight(w)
    }

    override suspend fun getWeightsForUser(userId: String): List<WeightEntity> {
        return weights.values.filter { it.userId == userId && it.deletedAt == null }.sortedBy { it.dayKey }
    }

    override suspend fun getAllWeightsForUser(userId: String): List<WeightEntity> {
        return weights.values.filter { it.userId == userId }.sortedBy { it.dayKey }
    }

    override suspend fun getWeightByDay(userId: String, dayKey: String): WeightEntity? {
        return weights.values.firstOrNull { it.userId == userId && it.dayKey == dayKey }
    }

    override suspend fun getUnsyncedWeights(userId: String): List<WeightEntity> {
        return weights.values.filter { it.userId == userId && !it.synced }
    }

    override suspend fun markWeightsSynced(ids: List<String>) {
        for (id in ids) {
            weights[id]?.let { weights[id] = it.copy(synced = true) }
        }
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for ((id, w) in weights.entries.toList()) {
            if (w.userId == oldUserId) {
                weights[id] = w.copy(userId = newUserId, synced = false)
            }
        }
    }

    override suspend fun deleteWeightById(id: String) {
        weights.remove(id)
    }

    override suspend fun deleteAllForUser(userId: String) {
        weights.values.removeAll { it.userId == userId }
    }
}

class FakeGoalDao : GoalDao {
    private val goals = mutableMapOf<String, DayGoalEntity>()

    override suspend fun upsertDayGoal(goal: DayGoalEntity) {
        goals["${goal.userId}:${goal.dayKey}"] = goal
    }

    override suspend fun upsertDayGoals(goalsList: List<DayGoalEntity>) {
        for (g in goalsList) upsertDayGoal(g)
    }

    override suspend fun getDayGoal(userId: String, dayKey: String): DayGoalEntity? {
        return goals["$userId:$dayKey"]
    }

    override suspend fun getDayGoalsForUser(userId: String): List<DayGoalEntity> {
        return goals.values.filter { it.userId == userId }
    }

    override suspend fun getUnsyncedDayGoals(userId: String): List<DayGoalEntity> {
        return goals.values.filter { it.userId == userId && !it.synced }
    }

    override suspend fun markDayGoalsSynced(ids: List<String>) {
        val idsSet = ids.toSet()
        for ((key, g) in goals.entries.toList()) {
            if (idsSet.contains(g.id)) {
                goals[key] = g.copy(synced = true)
            }
        }
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for ((key, g) in goals.entries.toList()) {
            if (g.userId == oldUserId) {
                goals.remove(key)
                goals["$newUserId:${g.dayKey}"] = g.copy(userId = newUserId, synced = false)
            }
        }
    }

    override suspend fun deleteDayGoalById(id: String) {
        goals.entries.removeAll { it.value.id == id }
    }

    override suspend fun deleteAllForUser(userId: String) {
        goals.values.removeAll { it.userId == userId }
    }
}

class FakeTargetDao : TargetDao {
    private val targets = mutableMapOf<String, PhaseTargetEntity>()

    override suspend fun upsertPhaseTarget(target: PhaseTargetEntity) {
        targets[target.id] = target
    }

    override suspend fun upsertPhaseTargets(targetsList: List<PhaseTargetEntity>) {
        for (t in targetsList) targets[t.id] = t
    }

    override suspend fun getTargetsForUser(userId: String): List<PhaseTargetEntity> {
        return targets.values.filter { it.userId == userId }.sortedWith(compareByDescending<PhaseTargetEntity> { it.effectiveFromDay }.thenByDescending { it.createdAt })
    }

    override suspend fun getEffectiveTargetForDay(userId: String, dayKey: String): PhaseTargetEntity? {
        return targets.values
            .filter { it.userId == userId && it.effectiveFromDay <= dayKey }
            .maxWithOrNull(compareBy<PhaseTargetEntity> { it.effectiveFromDay }.thenBy { it.createdAt })
    }

    override suspend fun getUnsyncedTargets(userId: String): List<PhaseTargetEntity> {
        return targets.values.filter { it.userId == userId && !it.synced }
    }

    override suspend fun markTargetsSynced(ids: List<String>) {
        for (id in ids) {
            targets[id]?.let { targets[id] = it.copy(synced = true) }
        }
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for ((id, t) in targets.entries.toList()) {
            if (t.userId == oldUserId) {
                targets[id] = t.copy(userId = newUserId, synced = false)
            }
        }
    }

    override suspend fun deleteAllForUser(userId: String) {
        targets.values.removeAll { it.userId == userId }
    }
}

class FakeHcSyncDao : HcSyncDao {
    private val queue = mutableMapOf<String, HcSyncQueueEntity>()

    override suspend fun upsertQueueItem(item: HcSyncQueueEntity) {
        queue[item.entryId] = item
    }

    override suspend fun getQueueItem(entryId: String): HcSyncQueueEntity? {
        return queue[entryId]
    }

    override suspend fun getPendingQueueItems(): List<HcSyncQueueEntity> {
        return queue.values.filter { it.hcSyncState != "synced" }
    }

    override suspend fun getPendingQueueItemsForUser(userId: String): List<HcSyncQueueEntity> {
        return queue.values.filter { it.userId == userId && it.hcSyncState != "synced" }
    }

    override suspend fun markSynced(entryId: String, targetVersion: Long): Int {
        val existing = queue[entryId]
        if (existing != null && existing.hcExportVersion == targetVersion) {
            queue[entryId] = existing.copy(hcSyncState = "synced")
            return 1
        }
        return 0
    }

    override suspend fun migrateUserId(oldUserId: String, newUserId: String) {
        for ((id, item) in queue.entries.toList()) {
            if (item.userId == oldUserId) {
                queue[id] = item.copy(userId = newUserId)
            }
        }
    }

    override suspend fun getMaxExportVersion(): Long {
        return queue.values.maxOfOrNull { it.hcExportVersion } ?: 0L
    }
}
