package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity

@Dao
interface TargetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPhaseTarget(target: PhaseTargetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPhaseTargets(targets: List<PhaseTargetEntity>)

    @Query("SELECT * FROM phase_targets WHERE userId = :userId ORDER BY effectiveFromDay DESC, createdAt DESC")
    suspend fun getTargetsForUser(userId: String): List<PhaseTargetEntity>

    @Query("SELECT * FROM phase_targets WHERE userId = :userId AND effectiveFromDay <= :dayKey ORDER BY effectiveFromDay DESC, createdAt DESC LIMIT 1")
    suspend fun getEffectiveTargetForDay(userId: String, dayKey: String): PhaseTargetEntity?

    @Query("SELECT * FROM phase_targets WHERE userId = :userId AND synced = 0")
    suspend fun getUnsyncedTargets(userId: String): List<PhaseTargetEntity>

    @Query("UPDATE phase_targets SET synced = 1 WHERE id IN (:ids)")
    suspend fun markTargetsSynced(ids: List<String>)

    @Query("UPDATE phase_targets SET userId = :newUserId, synced = 0 WHERE userId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("DELETE FROM phase_targets WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
