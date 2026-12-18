package com.alvinalias.nutridaily.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: LedgerEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvents(events: List<LedgerEventEntity>)

    @Query("SELECT * FROM ledger_events WHERE userId = :userId ORDER BY createdAt ASC")
    suspend fun getAllEventsForUser(userId: String): List<LedgerEventEntity>

    @Query("SELECT * FROM ledger_events WHERE userId = :userId AND dayKey = :dayKey ORDER BY createdAt ASC")
    suspend fun getEventsForDay(userId: String, dayKey: String): List<LedgerEventEntity>

    @Query("SELECT * FROM ledger_events WHERE userId = :userId AND dayKey = :dayKey ORDER BY createdAt ASC")
    fun observeEventsForDay(userId: String, dayKey: String): Flow<List<LedgerEventEntity>>

    @Query("SELECT * FROM ledger_events WHERE synced = 0")
    suspend fun getUnsyncedEvents(): List<LedgerEventEntity>

    @Query("UPDATE ledger_events SET synced = 1 WHERE eventId IN (:eventIds)")
    suspend fun markEventsSynced(eventIds: List<String>)

    @Query("UPDATE ledger_events SET userId = :newUserId, writerId = CASE WHEN writerId = :oldUserId THEN :newUserId ELSE writerId END, synced = 0 WHERE userId = :oldUserId")
    suspend fun migrateUserId(oldUserId: String, newUserId: String)

    @Query("DELETE FROM ledger_events WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
