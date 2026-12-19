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
            {"mode":"library_recipe","foodId":null,"name":"Recipe or Food Name","assumedWeight":false,"per100":{"kcal":165.0,"proteinG":14.5,"carbsG":20.0,"fatG":3.0,"fiberG":1.2,"sodiumMg":250.0,"potassiumMg":180.0,"ironMg":2.1,"magnesiumMg":45.0,"copperMg":0.15,"zincMg":1.8,"vitaminB12Mcg":0.6,"vitaminDIu":0.0},"pieceGrams":null,"recipe":{"ingredients":["500g chicken thighs","2 tbsp olive oil"],"steps":"1. Sear chicken...\n2. Simmer 20 min.","cookedWeightG":720.0,"notes":"Homemade batch notes"}}
            (Omit "recipe" if this is a store-bought nutrition label with no cooking steps/ingredients.)

            Option B — Restaurant / One-off meal eaten ("once", total for the portion eaten; NEVER include "per100"):
            {"mode":"once","foodId":null,"name":"Dish Name","kcal":650.0,"proteinG":32.0,"carbsG":70.0,"fatG":24.0,"fiberG":5.0,"sodiumMg":950.0,"potassiumMg":420.0,"ironMg":3.5,"magnesiumMg":80.0,"copperMg":0.25,"zincMg":3.2,"vitaminB12Mcg":1.2,"vitaminDIu":0.0}

            Rules for final JSON:
            - Plain finite numbers only (never strings like "165"). Unknown nutrients (such as unlisted potassium, B12, or Vitamin D) MUST be null, never 0.
            - Set "assumedWeight": true if any raw ingredient weights or finished cooked batch weight were estimated/assumed by AI rather than measured by the user. Otherwise set "assumedWeight": false (or null).
            - If updating an existing food, preserve the exact "foodId" string provided in the prompt.
            - Set "pieceGrams" to the weight in grams of 1 single unit/piece/slice if the item is naturally countable (e.g. 50 for 1 egg, 40 for 1 roti, 120 for 1 medium apple, 35 for 1 cookie), otherwise null.
            - For Nutrition Facts labels: read serving weight in grams (or ml ~ g for liquids) and compute per100 = (perServing / servingGrams) * 100.
            - For homemade recipes (typed or handwritten on paper): sum nutrients across all raw ingredients + cooking fats, then divide totals by (finishedCookedGrams / 100.0).
            - Before outputting, verify Atwater consistency: 4*proteinG + 4*carbsG + 9*fatG is roughly within 10% of kcal on the same basis.$extraText
        """.trimIndent()
    }

    fun buildFoodUpdatePrompt(food: FoodItem): String {
        val ingrList = food.recipe?.ingredients?.joinToString("\n- ") ?: "None listed"
        val stepsStr = food.recipe?.steps ?: "None listed"
        val cookedG = food.recipe?.cookedWeightG?.toInt()?.let { "${it}g" } ?: "Assumed / Not specified"
        val p100 = food.per100

        return """
            I am updating an existing food in NutriDaily: "${food.name}".

            Current Base Details:
            - Food ID: "${food.id}"
            - Base Calories: ${p100.kcal.toInt()} kcal / 100g
            - Macros: Protein ${p100.proteinG ?: 0.0}g, Carbs ${p100.carbsG ?: 0.0}g, Fat ${p100.fatG ?: 0.0}g, Fiber ${p100.fiberG ?: 0.0}g
            - Minerals: Sodium ${p100.sodiumMg ?: 0.0}mg, Potassium ${p100.potassiumMg ?: 0.0}mg
            - Ingredients:\n- $ingrList
            - Cooking Steps: $stepsStr
            - Cooked Batch Weight: $cookedG

            Instructions for Gemini/ChatGPT:
            1. First, output a brief 2-3 line Summary of Differences (Original vs. Updated) based on any new raw weights, ingredients, or cooked batch weight I provide below.
            2. Any new raw weights, ingredients, or finished cooked weight I provide in this chat SUPERSEDES the original details above.
            3. In your final message, output ONLY ONE valid JSON code block matching Option A ("library_recipe") containing "foodId": "${food.id}" and updated per100 / recipe values. If all weights are now measured, set "assumedWeight": false.
        """.trimIndent()
    }

    fun buildBatchFoodsUpdatePrompt(foods: List<FoodItem>): String {
        val formattedFoods = foods.joinToString("\n\n---\n\n") { food ->
            val p100 = food.per100
            val cookedG = food.recipe?.cookedWeightG?.toInt()?.let { "${it}g" } ?: "Assumed / Not specified"
            """
            Food ID: "${food.id}"
            Name: "${food.name}"
            Calories: ${p100.kcal.toInt()} kcal / 100g · P ${p100.proteinG ?: 0.0}g · C ${p100.carbsG ?: 0.0}g · F ${p100.fatG ?: 0.0}g
            Cooked Weight: $cookedG
            Ingredients: ${food.recipe?.ingredients?.joinToString(", ") ?: "None"}
            """.trimIndent()
        }

        return """
            I am batch updating ${foods.size} existing foods in NutriDaily.

            Original Foods List:
            $formattedFoods

            Instructions for Gemini/ChatGPT:
            1. First, output a brief Summary of Differences for the updated foods based on my new inputs or extended micronutrient enrichment (Iron, Magnesium, Copper, Zinc, B12, Vitamin D).
            2. Any new weights or ingredients provided in this conversation SUPERSEDE the original details.
            3. In your final message, output ONLY ONE valid JSON Array (`[ {...}, {...} ]`) containing the updated Option A ("library_recipe") objects. Preserve the exact "foodId" string for each item.
        """.trimIndent()
    }
}
