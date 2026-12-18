package com.alvinalias.nutridaily.data.sync

import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.WeightEntity
import com.alvinalias.nutridaily.domain.util.TimeUtil

data class DayGoalMergeResult(
    val merged: DayGoalEntity,
    val primaryWonAll: Boolean,
    val secondaryWonAny: Boolean
)

data class WeightMergeResult(
    val merged: WeightEntity,
    val secondaryWon: Boolean
)

object SnapshotMergeUtil {
    /**
     * Merges two DayGoalEntity rows for the same (userId, dayKey) independently by field group:
     * - Calorie plan group (intent, targetKcal, baseKcal, planClearedAt, planUpdatedAt) by planUpdatedAt
     * - Incomplete group (incomplete, incompleteSource, incompleteOverride, incompleteUpdatedAt) by incompleteUpdatedAt
     *
     * On timestamp tie or missing timestamps on secondary, [primary] wins so idempotent syncs avoid redundant pushes.
     */
    fun mergeDayGoals(
        primary: DayGoalEntity,
        secondary: DayGoalEntity,
        canonicalId: String = primary.id,
        canonicalUserId: String = primary.userId,
        synced: Boolean = primary.synced
    ): DayGoalMergeResult {
        val secondaryPlanNewer = TimeUtil.compareIsoTimestamps(secondary.planUpdatedAt, primary.planUpdatedAt) > 0
        val secondaryIncompleteNewer = TimeUtil.compareIsoTimestamps(secondary.incompleteUpdatedAt, primary.incompleteUpdatedAt) > 0

        val merged = DayGoalEntity(
            id = canonicalId,
            userId = canonicalUserId,
            dayKey = primary.dayKey,
            intent = if (secondaryPlanNewer) secondary.intent else primary.intent,
            targetKcal = if (secondaryPlanNewer) secondary.targetKcal else primary.targetKcal,
            baseKcal = if (secondaryPlanNewer) secondary.baseKcal else primary.baseKcal,
            planClearedAt = if (secondaryPlanNewer) secondary.planClearedAt else primary.planClearedAt,
            planUpdatedAt = if (secondaryPlanNewer) secondary.planUpdatedAt else primary.planUpdatedAt,
            incomplete = if (secondaryIncompleteNewer) secondary.incomplete else primary.incomplete,
            incompleteSource = if (secondaryIncompleteNewer) secondary.incompleteSource else primary.incompleteSource,
            incompleteOverride = if (secondaryIncompleteNewer) secondary.incompleteOverride else primary.incompleteOverride,
            incompleteUpdatedAt = if (secondaryIncompleteNewer) secondary.incompleteUpdatedAt else primary.incompleteUpdatedAt,
            synced = synced
        )
        return DayGoalMergeResult(
            merged = merged,
            primaryWonAll = !secondaryPlanNewer && !secondaryIncompleteNewer,
            secondaryWonAny = secondaryPlanNewer || secondaryIncompleteNewer
        )
    }

    /**
     * Merges two WeightEntity rows for the same (userId, dayKey) using updatedAt.
     * On tie, [primary] wins.
     */
    fun mergeWeights(
        primary: WeightEntity,
        secondary: WeightEntity,
        canonicalId: String = primary.id,
        canonicalUserId: String = primary.userId,
        synced: Boolean = primary.synced
    ): WeightMergeResult {
        val secondaryNewer = TimeUtil.compareIsoTimestamps(secondary.updatedAt, primary.updatedAt) > 0
        val merged = if (secondaryNewer) {
            secondary.copy(id = canonicalId, userId = canonicalUserId, synced = synced)
        } else {
            primary.copy(id = canonicalId, userId = canonicalUserId, synced = synced)
        }
        return WeightMergeResult(merged = merged, secondaryWon = secondaryNewer)
    }
}
