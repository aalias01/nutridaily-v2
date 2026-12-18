package com.alvinalias.nutridaily.domain.model

import java.util.UUID

data class DiaryEntry(
    val entryId: String,
    val userId: String,
    val writerId: String,
    val dayKey: String, // YYYY-MM-DD
    val meal: String,   // "breakfast" | "lunch" | "dinner" | "snack"
    val foodSnapshot: FoodSnapshot,
    val targetId: String? = null,
    val baseKcalSnapshot: Double? = null,
    val source: String = "library", // "library" | "once" | "quick"
    val seq: Int = 0,
    val headEventId: String = UUID.randomUUID().toString(),
    val createdAt: String
)
