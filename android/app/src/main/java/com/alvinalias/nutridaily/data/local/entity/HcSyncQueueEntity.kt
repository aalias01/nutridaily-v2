package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "hc_sync_queue")
data class HcSyncQueueEntity(
    @PrimaryKey val entryId: String,
    val userId: String = "local-user",
    val hcExportVersion: Long,
    val hcSyncState: String, // "pending_upsert" | "pending_delete" | "synced"
    val lastQueuedAt: Long
)
