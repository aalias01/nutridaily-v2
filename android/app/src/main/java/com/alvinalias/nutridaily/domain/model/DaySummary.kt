package com.alvinalias.nutridaily.domain.model

data class DaySummary(
    val dayKey: String,
    val totalKcal: Double,
    val totalProteinG: Double,
    val totalCarbsG: Double,
    val totalFatG: Double,
    val totalFiberG: Double,
    val totalSodiumMg: Double,
    val totalPotassiumMg: Double,
    val pairedSodiumMg: Double,
    val pairedPotassiumMg: Double,
    val naKRatio: Double?, // Molar Na:K ratio using paired totals
    val macroCoverage: Double,
    val naCoverage: Double,
    val kCoverage: Double,
    val naKCoverage: Double,
    val status: DayStatus,
    val resolvedTargetKcal: Double,
    val resolvedTargetId: String?
)
