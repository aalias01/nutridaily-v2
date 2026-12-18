package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity

@Dao
interface GoalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayGoal(goal: DayGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayGoals(goals: List<DayGoalEntity>)

    @Query("SELECT * FROM day_goals WHERE userId = :userId AND dayKey = :dayKey")
    suspend fun getDayGoal(userId: String, dayKey: String): DayGoalEntity?

    @Query("SELECT * FROM day_goals WHERE userId = :userId ORDER BY dayKey ASC")
    suspend fun getDayGoalsForUser(userId: String): List<DayGoalEntity>

    @Query("SELECT * FROM day_goals WHERE userId = :userId AND synced = 0")
    suspend fun getUnsyncedDayGoals(userId: String): List<DayGoalEntity>

    @Query("UPDATE day_goals SET synced = 1 WHERE id IN (:ids)")
    suspend fun markDayGoalsSynced(ids: List<String>)

    @Query("UPDATE day_goals SET userId = :newUserId, synced = 0 WHERE userId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("DELETE FROM day_goals WHERE id = :id")
    suspend fun deleteDayGoalById(id: String)

    @Query("DELETE FROM day_goals WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
