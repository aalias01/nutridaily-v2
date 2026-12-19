package com.alvinalias.nutridaily.data.repository

class GeminiRepository {

    fun buildWebFallbackPrompt(
        userMealText: String = "",
        intentMode: String = "auto"
    ): String {
        val extraText = if (userMealText.isNotBlank()) "\nInput / starting notes: $userMealText" else ""

        return """
            You are helping me log food into NutriDaily. I may describe or attach ANY of the following in this conversation:
            - A packaged food or Nutrition Facts label photo (save per 100g)
            - A homemade dish, typed ingredients, or a photo of handwritten paper ingredients + weights + finished cooked weight (save per 100g)
            - A restaurant, takeout, or plated meal (one-off portion eaten)

            How to handle the conversation:
            1. First inspect whatever I give you. If anything material is unclear or missing (cooking oil/butter/sauce, fried vs. grilled, finished cooked batch weight for homemade recipes, or whether I want a reusable per-100g recipe vs. one-off meal), ask up to 3 short clarifying questions FIRST.
            2. If nothing is missing (or once we settle the details), reply in your final message with ONLY ONE valid JSON code block (zero commentary before or after the JSON) matching ONE of these exact NutriDaily schemas:

            Option A (Default Primary Schema) — Reusable food / Nutrition label / Homemade batch recipe ("library_recipe", values per 100g):
            {"mode":"library_recipe","name":"Recipe or Food Name","per100":{"kcal":165.0,"proteinG":14.5,"carbsG":20.0,"fatG":3.0,"fiberG":1.2,"sodiumMg":250.0,"potassiumMg":null},"pieceGrams":null,"recipe":{"ingredients":["500g chicken thighs","2 tbsp olive oil"],"steps":"1. Sear chicken...\n2. Simmer 20 min.","cookedWeightG":720.0,"notes":"Homemade batch notes"}}
            (Omit "recipe" if this is a store-bought nutrition label with no cooking steps/ingredients.)

            Option B — Restaurant / One-off meal eaten ("once", total for the portion eaten; NEVER include "per100"):
            {"mode":"once","name":"Dish Name","kcal":650.0,"proteinG":32.0,"carbsG":70.0,"fatG":24.0,"fiberG":5.0,"sodiumMg":950.0,"potassiumMg":null}

            Rules for final JSON:
            - Plain finite numbers only (never strings like "165"). Unknown nutrients (such as unlisted potassium) MUST be null, never 0.
            - Set "pieceGrams" to the weight in grams of 1 single unit/piece/slice if the item is naturally countable (e.g. 50 for 1 egg, 40 for 1 roti, 120 for 1 medium apple, 35 for 1 cookie), otherwise null.
            - For Nutrition Facts labels: read serving weight in grams (or ml ~ g for liquids) and compute per100 = (perServing / servingGrams) * 100.
            - For homemade recipes (typed or handwritten on paper): sum nutrients across all raw ingredients + cooking fats, then divide totals by (finishedCookedGrams / 100.0).
            - Before outputting, verify Atwater consistency: 4*proteinG + 4*carbsG + 9*fatG is roughly within 10% of kcal on the same basis.$extraText
        """.trimIndent()
    }
}
