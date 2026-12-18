package com.alvinalias.nutridaily.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ledger_events",
    indices = [
        Index(value = ["userId", "dayKey"]),
        Index(value = ["userId", "entryId"])
    ]
)
data class LedgerEventEntity(
    @PrimaryKey val eventId: String,
    val userId: String,
    val writerId: String,
    val entryId: String,
    val seq: Int,
    val parentEventId: String?,
    val op: String, // "add" | "amend" | "remove"
    val dayKey: String, // YYYY-MM-DD
    val meal: String,
    val foodSnapshotJson: String,
    val targetId: String?,
    val baseKcalSnapshot: Double?,
    val source: String, // "library" | "once" | "quick"
    val createdAt: String,
    val synced: Boolean = false
)
