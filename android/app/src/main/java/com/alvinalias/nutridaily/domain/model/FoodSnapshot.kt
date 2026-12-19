package com.alvinalias.nutridaily.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class FoodSnapshot(
    val name: String,
    val brand: String? = null,
    val kcal: Double,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val sodiumMg: Double? = null,
    val potassiumMg: Double? = null,
    val ironMg: Double? = null,
    val magnesiumMg: Double? = null,
    val copperMg: Double? = null,
    val zincMg: Double? = null,
    val vitaminB12Mcg: Double? = null,
    val vitaminDIu: Double? = null,
    val servingUnit: String = "g",
    val grams: Double = 100.0,
    val note: String? = null
) {
    /**
     * Determines if core macros are fully known according to domain_math_and_contracts.md §2:
     * - source != "quick"
     * - All 4 core macros (protein, carbs, fat, fiber) are non-null
     * - For once entries with kcal > 0, not all four are 0.0 as placeholders
     */
    fun isMacroKnown(isQuick: Boolean): Boolean {
        if (isQuick) return false
        if (proteinG == null || carbsG == null || fatG == null || fiberG == null) return false
        if (kcal > 0 && proteinG == 0.0 && carbsG == 0.0 && fatG == 0.0 && fiberG == 0.0) return false
        return true
    }
}
