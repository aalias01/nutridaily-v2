package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.WeightEntity

@Dao
interface WeightDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeight(weight: WeightEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeights(weights: List<WeightEntity>)

    @Query("SELECT * FROM weights WHERE userId = :userId AND deletedAt IS NULL ORDER BY dayKey ASC")
    suspend fun getWeightsForUser(userId: String): List<WeightEntity>

    @Query("SELECT * FROM weights WHERE userId = :userId ORDER BY dayKey ASC")
    suspend fun getAllWeightsForUser(userId: String): List<WeightEntity>

    @Query("SELECT * FROM weights WHERE userId = :userId AND dayKey = :dayKey LIMIT 1")
    suspend fun getWeightByDay(userId: String, dayKey: String): WeightEntity?

    @Query("SELECT * FROM weights WHERE userId = :userId AND synced = 0")
    suspend fun getUnsyncedWeights(userId: String): List<WeightEntity>

    @Query("UPDATE weights SET synced = 1 WHERE id IN (:ids)")
    suspend fun markWeightsSynced(ids: List<String>)

    @Query("UPDATE weights SET userId = :newUserId, synced = 0 WHERE userId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("DELETE FROM weights WHERE id = :id")
    suspend fun deleteWeightById(id: String)

    @Query("DELETE FROM weights WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
