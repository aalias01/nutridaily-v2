package com.alvinalias.nutridaily.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class FoodRecipe(
    val ingredients: List<String> = emptyList(),
    val steps: String = "",
    val cookedWeightG: Double? = null,
    val notes: String = ""
) {
    fun isNotEmpty(): Boolean =
        ingredients.isNotEmpty() || steps.isNotBlank() || cookedWeightG != null || notes.isNotBlank()
}
