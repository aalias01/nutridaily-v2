package com.alvinalias.nutridaily.ai

import com.alvinalias.nutridaily.domain.model.FoodRecipe
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class Per100Draft(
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

@Serializable
data class GeminiDraft(
    val mode: String, // "library_recipe" | "once"
    val foodId: String? = null,
    val assumedWeight: Boolean? = null,
    val name: String? = null,
    val kcal: Double? = null,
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
    val per100: Per100Draft? = null,
    val pieceGrams: Double? = null,
    val recipe: FoodRecipe? = null,
    val clarificationQuestion: String? = null,
    val quickReplies: List<String>? = null
)

sealed class ValidationResult {
    data class Valid(val draft: GeminiDraft) : ValidationResult()
    data class Invalid(val reason: String) : ValidationResult()
}

object GeminiDraftValidator {
    private val json = Json { ignoreUnknownKeys = true }

    fun validateDraftJson(jsonString: String): ValidationResult {
        return try {
            val root = json.parseToJsonElement(jsonString) as? JsonObject
                ?: return ValidationResult.Invalid("Root element is not a JSON object")

            val mode = root["mode"]?.jsonPrimitive?.contentOrNull
                ?: return ValidationResult.Invalid("Missing 'mode' field")

            when (mode) {
                "library_recipe" -> {
                    val per100 = root["per100"] as? JsonObject
                        ?: return ValidationResult.Invalid("'library_recipe' mode requires 'per100' object")

                    // Strictly enforce numeric non-string kcal
                    val kcalElem = per100["kcal"]?.jsonPrimitive
                    if (kcalElem?.isString == true) {
                        return ValidationResult.Invalid("'kcal' must be a numeric Double, not a String")
                    }
                    val per100Kcal = kcalElem?.doubleOrNull
                        ?: return ValidationResult.Invalid("'per100' object requires valid non-null 'kcal'")
                    if (per100Kcal < 0.0 || per100Kcal.isNaN() || per100Kcal.isInfinite()) {
                        return ValidationResult.Invalid("'kcal' must be a finite non-negative number")
                    }
                    if (hasNegativeOrNonNumericMacro(per100)) {
                        return ValidationResult.Invalid("Nutrients must be finite non-negative numbers")
                    }
                    if (hasInvalidPositiveOptional(root["pieceGrams"])) {
                        return ValidationResult.Invalid("'pieceGrams' must be a finite positive number or null")
                    }
                    val draft = json.decodeFromString<GeminiDraft>(jsonString)
                    ValidationResult.Valid(draft)
                }

                "once" -> {
                    if (root.containsKey("per100")) {
                        return ValidationResult.Invalid("'once' mode MUST NOT contain 'per100'")
                    }
                    val kcalElem = root["kcal"]?.jsonPrimitive
                    if (kcalElem?.isString == true) {
                        return ValidationResult.Invalid("'kcal' must be a numeric Double, not a String")
                    }
                    val kcal = kcalElem?.doubleOrNull
                        ?: return ValidationResult.Invalid("'once' mode requires valid non-null portion 'kcal'")
                    if (kcal < 0.0 || kcal.isNaN() || kcal.isInfinite()) {
                        return ValidationResult.Invalid("'kcal' must be a finite non-negative number")
                    }
                    if (hasNegativeOrNonNumericMacro(root)) {
                        return ValidationResult.Invalid("Nutrients must be finite non-negative numbers")
                    }
                    val draft = json.decodeFromString<GeminiDraft>(jsonString)
                    ValidationResult.Valid(draft)
                }

                "clarify" -> {
                    ValidationResult.Invalid("Clarifying questions belong in your AI chat first; reply there and ask it to output the final JSON block.")
                }

                else -> ValidationResult.Invalid("Unknown mode '$mode'")
            }
        } catch (e: Exception) {
            ValidationResult.Invalid("JSON parse error: ${e.message}")
        }
    }

    fun parseMultiDraftJson(jsonString: String): List<GeminiDraft> {
        return try {
            val element = json.parseToJsonElement(jsonString)
            if (element is kotlinx.serialization.json.JsonArray) {
                element.mapNotNull { item ->
                    val str = item.toString()
                    val res = validateDraftJson(str)
                    if (res is ValidationResult.Valid) res.draft else null
                }
            } else {
                val res = validateDraftJson(jsonString)
                if (res is ValidationResult.Valid) listOf(res.draft) else emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun hasInvalidPositiveOptional(elem: kotlinx.serialization.json.JsonElement?): Boolean {
        if (elem == null || elem is kotlinx.serialization.json.JsonNull) return false
        val prim = elem as? kotlinx.serialization.json.JsonPrimitive ?: return true
        if (prim.isString) return true
        val v = prim.doubleOrNull ?: return true
        return v <= 0.0 || v.isNaN() || v.isInfinite()
    }

    private fun hasNegativeOrNonNumericMacro(obj: JsonObject): Boolean {
        val keys = listOf(
            "proteinG", "carbsG", "fatG", "fiberG", "sodiumMg", "potassiumMg",
            "ironMg", "magnesiumMg", "copperMg", "zincMg", "vitaminB12Mcg", "vitaminDIu"
        )
        for (key in keys) {
            val elem = obj[key]?.jsonPrimitive ?: continue
            if (elem.isString) return true
            val v = elem.doubleOrNull ?: continue
            if (v < 0.0 || v.isNaN() || v.isInfinite()) return true
        }
        return false
    }
}
