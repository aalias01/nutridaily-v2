package com.alvinalias.nutridaily.domain.model

data class PhaseTarget(
    val id: String,
    val userId: String,
    val effectiveFromDay: String, // YYYY-MM-DD
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val sodiumMg: Double,
    val potassiumMg: Double,
    val naKRatio: Double? = null,
    val createdAt: String
)
