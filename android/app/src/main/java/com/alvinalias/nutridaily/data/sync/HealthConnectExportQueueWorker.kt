package com.alvinalias.nutridaily.data.sync

import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.HcSyncQueueEntity
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HealthConnectExportQueueWorker(
    private val db: NutriDailyDatabase,
    private val healthConnectClient: FakeHealthConnectClient? = null,
    private val keystoreManager: KeystoreManager? = null
) {
    // Separate fast Room-queue bump mutex from Health Connect IPC execution mutex so a slow/in-flight
    // HC write never blocks enqueueing a delete or newer edit (which bumps hcExportVersion immediately).
    private val enqueueMutexes = mutableMapOf<String, Mutex>()
    private val exportMutexes = mutableMapOf<String, Mutex>()
    private val globalMutex = Mutex()

    private suspend fun getEnqueueMutex(entryId: String): Mutex =
        globalMutex.withLock { enqueueMutexes.getOrPut(entryId) { Mutex() } }

    private suspend fun getExportMutex(entryId: String): Mutex =
        globalMutex.withLock { exportMutexes.getOrPut(entryId) { Mutex() } }

    suspend fun enqueueChange(entryId: String, isDelete: Boolean) {
        enqueueChange(entryId = entryId, userId = "local-user", isDelete = isDelete)
    }

    suspend fun enqueueChange(entryId: String, userId: String, isDelete: Boolean) {
        val mutex = getEnqueueMutex(entryId)
        mutex.withLock {
            val existing = db.hcSyncDao().getQueueItem(entryId)
            val nextVersion = (existing?.hcExportVersion ?: 0L) + 1L
            val nextState = if (isDelete) "pending_delete" else "pending_upsert"

            db.hcSyncDao().upsertQueueItem(
                HcSyncQueueEntity(
                    entryId = entryId,
                    userId = userId,
                    hcExportVersion = nextVersion,
                    hcSyncState = nextState,
                    lastQueuedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun processPendingItems(activeEntriesMap: Map<String, DiaryEntry>): Int {
        return processPendingItems(userId = null, activeEntriesMap = activeEntriesMap)
    }

    /**
     * Processes pending Health Connect items in serialized per-entry export queues.
     * Scoped to [userId] when provided so cross-account queue items are isolated.
     * Gated on user opt-in (keystoreManager.isHealthConnectOptedIn()).
     */
    suspend fun processPendingItems(userId: String?, activeEntriesMap: Map<String, DiaryEntry>): Int {
        if (keystoreManager != null && !keystoreManager.isHealthConnectOptedIn()) {
            return 0
        }

        val client = healthConnectClient ?: return 0
        val pendingItems = if (userId != null) {
            db.hcSyncDao().getPendingQueueItemsForUser(userId)
        } else {
            db.hcSyncDao().getPendingQueueItems()
        }
        var processedCount = 0

        for (item in pendingItems) {
            val mutex = getExportMutex(item.entryId)
            mutex.withLock {
                val snapshotItem = db.hcSyncDao().getQueueItem(item.entryId) ?: return@withLock
                val targetVersion = snapshotItem.hcExportVersion
                val targetState = snapshotItem.hcSyncState

                if (targetState == "synced") return@withLock

                val success = try {
                    if (targetState == "pending_delete") {
                        client.deleteRecord("nutridaily:${item.entryId}")
                        true
                    } else if (targetState == "pending_upsert") {
                        val entry = activeEntriesMap[item.entryId]
                        if (entry != null) {
                            client.upsertRecord(
                                clientRecordId = "nutridaily:${item.entryId}",
                                clientRecordVersion = targetVersion,
                                entry = entry
                            )
                            true
                        } else {
                            false
                        }
                    } else false
                } catch (_: Exception) {
                    false
                }

                if (success) {
                    val updated = db.hcSyncDao().markSynced(item.entryId, targetVersion)
                    if (updated > 0) processedCount++
                }
            }
        }
        return processedCount
    }
}

/**
 * Interface / Fake for Health Connect Client testing and runtime isolation.
 */
interface FakeHealthConnectClient {
    suspend fun upsertRecord(clientRecordId: String, clientRecordVersion: Long, entry: DiaryEntry)
    suspend fun deleteRecord(clientRecordId: String)
    fun getStoredRecords(): Map<String, Long> // clientRecordId -> version
}

class TestHealthConnectClient : FakeHealthConnectClient {
    private val records = mutableMapOf<String, Long>()

    override suspend fun upsertRecord(clientRecordId: String, clientRecordVersion: Long, entry: DiaryEntry) {
        val currentVersion = records[clientRecordId] ?: 0L
        if (clientRecordVersion >= currentVersion) {
            records[clientRecordId] = clientRecordVersion
        }
    }

    override suspend fun deleteRecord(clientRecordId: String) {
        records.remove(clientRecordId)
    }

    override fun getStoredRecords(): Map<String, Long> = records.toMap()
}
