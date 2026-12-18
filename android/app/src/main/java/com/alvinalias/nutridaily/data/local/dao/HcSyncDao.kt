package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.HcSyncQueueEntity

@Dao
interface HcSyncDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueItem(item: HcSyncQueueEntity)

    @Query("SELECT * FROM hc_sync_queue WHERE entryId = :entryId")
    suspend fun getQueueItem(entryId: String): HcSyncQueueEntity?

    @Query("SELECT * FROM hc_sync_queue WHERE hcSyncState != 'synced'")
    suspend fun getPendingQueueItems(): List<HcSyncQueueEntity>

    @Query("SELECT * FROM hc_sync_queue WHERE userId = :userId AND hcSyncState != 'synced'")
    suspend fun getPendingQueueItemsForUser(userId: String): List<HcSyncQueueEntity>

    @Query("UPDATE hc_sync_queue SET hcSyncState = 'synced' WHERE entryId = :entryId AND hcExportVersion = :targetVersion")
    suspend fun markSynced(entryId: String, targetVersion: Long): Int

    @Query("UPDATE hc_sync_queue SET userId = :newUserId WHERE userId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("SELECT COALESCE(MAX(hcExportVersion), 0) FROM hc_sync_queue")
    suspend fun getMaxExportVersion(): Long
}
