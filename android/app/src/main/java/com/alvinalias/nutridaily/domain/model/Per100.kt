package com.alvinalias.nutridaily.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class Per100(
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
    val vitaminDIu: Double? = null
)
