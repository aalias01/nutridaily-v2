package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.ai.GeminiDraftValidator
import com.alvinalias.nutridaily.ai.ValidationResult
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiDraftValidatorTest {

    @Test
    fun testValidLibraryRecipeDraft() {
        val validJson = """
            {
                "mode": "library_recipe",
                "name": "Chicken Rice Bowl",
                "per100": {
                    "kcal": 165.0,
                    "proteinG": 14.5,
                    "carbsG": 20.0,
                    "fatG": 3.0,
                    "fiberG": 1.2,
                    "sodiumMg": 250.0,
                    "potassiumMg": 180.0
                }
            }
        """.trimIndent()

        val result = GeminiDraftValidator.validateDraftJson(validJson)
        assertTrue("Valid library_recipe draft should pass validation", result is ValidationResult.Valid)
    }

    @Test
    fun testValidOnceDraftWithoutPer100() {
        val validOnceJson = """
            {
                "mode": "once",
                "name": "Apple Slices with Peanut Butter",
                "kcal": 280.0,
                "proteinG": 8.0,
                "carbsG": 25.0,
                "fatG": 16.0,
                "fiberG": 4.0,
                "sodiumMg": 120.0,
                "potassiumMg": null
            }
        """.trimIndent()

        val result = GeminiDraftValidator.validateDraftJson(validOnceJson)
        assertTrue("Valid 'once' draft should pass validation", result is ValidationResult.Valid)
    }

    @Test
    fun testInvalidOnceDraftWithPer100() {
        val invalidOnceJson = """
            {
                "mode": "once",
                "name": "Invalid Portion",
                "kcal": 280.0,
                "per100": { "kcal": 100.0 }
            }
        """.trimIndent()

        val result = GeminiDraftValidator.validateDraftJson(invalidOnceJson)
        assertTrue("'once' draft with 'per100' MUST be rejected", result is ValidationResult.Invalid)
    }

    @Test
    fun testInvalidDraftNegativeMacros() {
        val negativeMacroJson = """
            {
                "mode": "once",
                "name": "Impossible Food",
                "kcal": 100.0,
                "proteinG": -5.0
            }
        """.trimIndent()

        val result = GeminiDraftValidator.validateDraftJson(negativeMacroJson)
        assertTrue("Draft with negative protein MUST be rejected", result is ValidationResult.Invalid)
    }

    @Test
    fun testOptionalPieceGramsAndClarifyRejection() {
        val withPiece = """
            {
                "mode": "library_recipe",
                "name": "Costco Whole Wheat Roti",
                "per100": { "kcal": 297.0, "proteinG": 9.8, "carbsG": 56.0, "fatG": 4.0 },
                "pieceGrams": 45.0
            }
        """.trimIndent()
        val validRes = GeminiDraftValidator.validateDraftJson(withPiece)
        assertTrue(validRes is ValidationResult.Valid)
        assertTrue((validRes as ValidationResult.Valid).draft.pieceGrams == 45.0)

        val badPiece = """
            {
                "mode": "library_recipe",
                "name": "Bad Piece",
                "per100": { "kcal": 100.0 },
                "pieceGrams": -10.0
            }
        """.trimIndent()
        assertTrue(GeminiDraftValidator.validateDraftJson(badPiece) is ValidationResult.Invalid)

        val clarifyJson = """
            {
                "mode": "clarify",
                "clarificationQuestion": "How many rotis?"
            }
        """.trimIndent()
        assertTrue(GeminiDraftValidator.validateDraftJson(clarifyJson) is ValidationResult.Invalid)
    }
}
