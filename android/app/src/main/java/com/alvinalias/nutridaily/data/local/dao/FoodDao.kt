package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.FoodEntity

@Dao
interface FoodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFood(food: FoodEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFoods(foods: List<FoodEntity>)

    @Query("SELECT * FROM foods WHERE (ownerUserId = :userId OR (visibility = 'household' AND householdId = :householdId)) AND deletedAt IS NULL")
    suspend fun getAvailableFoods(userId: String, householdId: String?): List<FoodEntity>

    @Query("SELECT * FROM foods WHERE id = :foodId LIMIT 1")
    suspend fun getFoodById(foodId: String): FoodEntity?

    @Query("SELECT * FROM foods WHERE ownerUserId = :userId AND synced = 0")
    suspend fun getUnsyncedFoods(userId: String): List<FoodEntity>

    @Query("UPDATE foods SET synced = 1 WHERE id IN (:foodIds)")
    suspend fun markFoodsSynced(foodIds: List<String>)

    @Query("UPDATE foods SET deletedAt = :deletedAt, updatedAt = :deletedAt, synced = 0 WHERE id = :foodId AND ownerUserId = :ownerUserId")
    suspend fun softDeleteFood(foodId: String, ownerUserId: String, deletedAt: String): Int

    @Query("SELECT * FROM foods WHERE visibility = 'household'")
    suspend fun getAllCachedHouseholdFoods(): List<FoodEntity>

    @Query("DELETE FROM foods WHERE id IN (:foodIds)")
    suspend fun deleteFoodsById(foodIds: List<String>)

    @Query("UPDATE foods SET ownerUserId = :newUserId, synced = 0 WHERE ownerUserId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("DELETE FROM foods WHERE ownerUserId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
