package com.alvinalias.nutridaily.data.repository

import com.alvinalias.nutridaily.domain.model.Per100

/**
 * Bundled Reference USDA FoodData Central-aligned staples catalog (read-only, per 100g).
 * Unknown micronutrients remain null (never coerced to 0).
 * Countable items include verified standard weight per piece ("piece:<grams>") so users can log by Pieces or Grams.
 */
object ReferenceFoods {
    val catalog: List<FoodItem> = listOf(
        // Poultry, meat & seafood (cooked edible portion per 100g)
        ref("usda-chicken-breast", "Chicken Breast (cooked, skinless)", 165.0, 31.0, 0.0, 3.6, 0.0, 74.0, 256.0, pieceG = 120.0),
        ref("usda-chicken-thigh", "Chicken Thigh (cooked, skinless)", 209.0, 26.0, 0.0, 10.9, 0.0, 84.0, 230.0, pieceG = 85.0),
        ref("usda-ground-beef-85", "Ground Beef 85% Lean (cooked)", 250.0, 25.9, 0.0, 15.4, 0.0, 72.0, 315.0),
        ref("usda-steak-sirloin", "Sirloin Steak (cooked, lean)", 206.0, 29.0, 0.0, 9.6, 0.0, 56.0, 330.0, pieceG = 200.0),
        ref("usda-pork-chop", "Pork Chop (cooked, lean)", 197.0, 27.0, 0.0, 9.0, 0.0, 60.0, 360.0, pieceG = 145.0),
        ref("usda-turkey-breast", "Turkey Breast (roasted, unsalted)", 147.0, 30.0, 0.0, 2.1, 0.0, 99.0, 290.0, pieceG = 28.0),
        ref("usda-salmon", "Atlantic Salmon (cooked)", 206.0, 22.1, 0.0, 12.4, 0.0, 61.0, 384.0, pieceG = 150.0),
        ref("usda-tuna-water", "Tuna (canned in water, drained)", 116.0, 25.5, 0.0, 0.8, 0.0, 338.0, 237.0),
        ref("usda-shrimp", "Shrimp (cooked, unsalted)", 99.0, 24.0, 0.2, 0.3, 0.0, 111.0, 220.0, pieceG = 8.0),
        ref("usda-tilapia", "Tilapia (cooked)", 128.0, 26.2, 0.0, 2.7, 0.0, 56.0, 380.0, pieceG = 115.0),
        ref("usda-cod", "Cod (cooked)", 105.0, 22.8, 0.0, 0.9, 0.0, 78.0, 450.0, pieceG = 120.0),

        // Eggs, dairy & plant proteins
        ref("usda-egg-whole", "Egg (whole, cooked)", 155.0, 12.6, 1.1, 10.6, 0.0, 124.0, 126.0, pieceG = 50.0),
        ref("usda-egg-white", "Egg White", 52.0, 10.9, 0.7, 0.2, 0.0, 166.0, 163.0, pieceG = 33.0),
        ref("usda-greek-yogurt", "Greek Yogurt (plain, nonfat)", 59.0, 10.2, 3.6, 0.4, 0.0, 36.0, 141.0),
        ref("usda-greek-yogurt-whole", "Greek Yogurt (plain, whole milk)", 97.0, 9.0, 3.9, 5.0, 0.0, 35.0, 141.0),
        ref("usda-yogurt-plain", "Yogurt / Dahi (plain, whole milk)", 61.0, 3.5, 4.7, 3.3, 0.0, 46.0, 155.0),
        ref("usda-cottage-cheese", "Cottage Cheese (2% lowfat)", 84.0, 11.0, 4.3, 2.3, 0.0, 330.0, 104.0),
        ref("usda-milk-whole", "Milk (whole)", 61.0, 3.2, 4.8, 3.3, 0.0, 43.0, 132.0),
        ref("usda-milk-2pct", "Milk (2% reduced fat)", 50.0, 3.3, 4.8, 2.0, 0.0, 47.0, 140.0),
        ref("usda-milk-skim", "Milk (skim / nonfat)", 34.0, 3.4, 5.0, 0.1, 0.0, 42.0, 156.0),
        ref("usda-almond-milk", "Almond Milk (unsweetened)", 15.0, 0.6, 0.6, 1.1, 0.2, 72.0, 50.0),
        ref("usda-cheddar", "Cheddar Cheese", 403.0, 24.9, 1.3, 33.1, 0.0, 653.0, 98.0, pieceG = 21.0),
        ref("usda-mozzarella", "Mozzarella (part-skim)", 300.0, 22.0, 2.2, 22.4, 0.0, 627.0, 76.0),
        ref("usda-paneer", "Paneer (fresh Indian cottage cheese)", 265.0, 18.3, 1.2, 20.8, 0.0, 18.0, 100.0),
        ref("usda-tofu", "Tofu (extra firm, nigari-set)", 144.0, 17.3, 2.8, 8.7, 2.3, 14.0, 237.0),
        ref("usda-tempeh", "Tempeh", 195.0, 20.0, 9.0, 11.0, 6.5, 14.0, 412.0),
        ref("usda-whey-protein", "Whey Protein Isolate / Concentrate", 387.0, 77.0, 10.0, 5.0, 1.0, 160.0, 500.0),

        // Grains & breads
        ref("usda-white-rice", "White Rice (cooked)", 130.0, 2.7, 28.2, 0.3, 0.4, 1.0, 35.0),
        ref("usda-brown-rice", "Brown Rice (cooked)", 112.0, 2.3, 23.5, 0.8, 1.8, 1.0, 79.0),
        ref("usda-basmati-rice", "Basmati Rice (cooked)", 121.0, 3.0, 25.0, 0.4, 0.6, 2.0, 35.0),
        ref("usda-quinoa", "Quinoa (cooked)", 120.0, 4.4, 21.3, 1.9, 2.8, 7.0, 172.0),
        ref("usda-oats", "Rolled Oats (dry)", 389.0, 16.9, 66.3, 6.9, 10.6, 2.0, 429.0),
        ref("usda-oatmeal", "Oatmeal (cooked with water)", 71.0, 2.5, 12.0, 1.5, 1.7, 4.0, 61.0),
        ref("usda-pasta", "Pasta (cooked, unenriched/plain)", 158.0, 5.8, 30.9, 0.9, 1.8, 1.0, 44.0),
        ref("usda-ww-bread", "Whole Wheat Bread", 247.0, 13.0, 41.3, 3.4, 6.8, 400.0, 248.0, pieceG = 32.0),
        ref("usda-white-bread", "White Bread", 265.0, 9.0, 49.0, 3.2, 2.7, 491.0, 120.0, pieceG = 28.0),
        ref("usda-chapati", "Whole Wheat Chapati / Roti", 297.0, 9.8, 56.0, 4.0, 7.8, 220.0, 200.0, pieceG = 40.0),
        ref("usda-naan", "Naan (plain)", 310.0, 9.0, 50.0, 8.0, 2.2, 465.0, 120.0, pieceG = 90.0),
        ref("usda-tortilla-flour", "Tortilla (flour)", 306.0, 8.2, 50.0, 7.7, 3.3, 736.0, 130.0, pieceG = 45.0),
        ref("usda-tortilla-corn", "Tortilla (corn)", 218.0, 5.7, 44.6, 2.9, 6.3, 45.0, 180.0, pieceG = 26.0),
        ref("usda-bagel", "Bagel (plain)", 257.0, 10.0, 50.0, 1.7, 2.1, 430.0, 100.0, pieceG = 105.0),
        ref("usda-idli", "Idli (steamed rice-lentil cake)", 130.0, 4.3, 27.6, 0.4, 1.5, 205.0, 60.0, pieceG = 40.0),
        ref("usda-dosa", "Dosa (plain rice-lentil crepe)", 168.0, 3.9, 29.0, 3.7, 1.4, 300.0, 90.0, pieceG = 85.0),

        // Legumes & beans (cooked, unsalted)
        ref("usda-dal-lentils", "Cooked Lentils / Plain Dal", 116.0, 9.0, 20.1, 0.4, 7.9, 2.0, 369.0),
        ref("usda-chickpeas", "Chickpeas (cooked)", 164.0, 8.9, 27.4, 2.6, 7.6, 7.0, 291.0),
        ref("usda-black-beans", "Black Beans (cooked)", 132.0, 8.9, 23.7, 0.5, 8.7, 1.0, 355.0),
        ref("usda-kidney-beans", "Kidney Beans / Rajma Beans (cooked)", 127.0, 8.7, 22.8, 0.5, 6.4, 1.0, 403.0),
        ref("usda-edamame", "Edamame (shelled, cooked)", 121.0, 11.9, 8.9, 5.2, 5.2, 6.0, 436.0),
        ref("usda-hummus", "Hummus", 166.0, 7.9, 14.3, 9.6, 6.0, 379.0, 228.0),

        // Vegetables
        ref("usda-broccoli", "Broccoli (steamed)", 35.0, 2.4, 7.2, 0.4, 3.3, 41.0, 293.0),
        ref("usda-spinach", "Spinach (raw)", 23.0, 2.9, 3.6, 0.4, 2.2, 79.0, 558.0),
        ref("usda-salad-greens", "Salad Greens / Lettuce (raw)", 20.0, 2.0, 3.5, 0.3, 2.0, 25.0, 194.0),
        ref("usda-carrot", "Carrot (raw)", 41.0, 0.9, 9.6, 0.2, 2.8, 69.0, 320.0, pieceG = 61.0),
        ref("usda-bell-pepper", "Bell Pepper / Capsicum (raw)", 26.0, 1.0, 6.0, 0.3, 2.1, 4.0, 211.0, pieceG = 119.0),
        ref("usda-cauliflower", "Cauliflower (cooked)", 23.0, 1.8, 4.1, 0.5, 2.3, 15.0, 142.0),
        ref("usda-green-beans", "Green Beans (cooked)", 35.0, 1.9, 7.9, 0.2, 3.2, 1.0, 211.0),
        ref("usda-sweet-potato", "Sweet Potato (baked)", 90.0, 2.0, 20.7, 0.2, 3.3, 36.0, 475.0, pieceG = 114.0),
        ref("usda-potato", "Potato (boiled/baked, plain)", 87.0, 1.9, 20.1, 0.1, 1.8, 6.0, 379.0, pieceG = 170.0),
        ref("usda-onion", "Onion (raw)", 40.0, 1.1, 9.3, 0.1, 1.7, 4.0, 146.0, pieceG = 110.0),
        ref("usda-tomato", "Tomato (raw)", 18.0, 0.9, 3.9, 0.2, 1.2, 5.0, 237.0, pieceG = 123.0),
        ref("usda-cucumber", "Cucumber (with peel, raw)", 15.0, 0.7, 3.6, 0.1, 0.5, 2.0, 147.0, pieceG = 200.0),
        ref("usda-corn", "Sweet Corn (cooked)", 96.0, 3.4, 21.0, 1.5, 2.4, 1.0, 270.0, pieceG = 90.0),
        ref("usda-mushroom", "Mushrooms (cooked)", 28.0, 2.2, 5.3, 0.5, 2.2, 2.0, 318.0),
        ref("usda-zucchini", "Zucchini (cooked)", 17.0, 1.2, 3.1, 0.3, 1.0, 3.0, 261.0, pieceG = 196.0),
        ref("usda-avocado", "Avocado (raw)", 160.0, 2.0, 8.5, 14.7, 6.7, 7.0, 485.0, pieceG = 150.0),

        // Fruits
        ref("usda-banana", "Banana (raw)", 89.0, 1.1, 22.8, 0.3, 2.6, 1.0, 358.0, pieceG = 118.0),
        ref("usda-apple", "Apple (raw, with skin)", 52.0, 0.3, 13.8, 0.2, 2.4, 1.0, 107.0, pieceG = 182.0),
        ref("usda-orange", "Orange (raw)", 47.0, 0.9, 11.8, 0.1, 2.4, 0.0, 181.0, pieceG = 131.0),
        ref("usda-mango", "Mango (raw)", 60.0, 0.8, 15.0, 0.4, 1.6, 1.0, 168.0, pieceG = 200.0),
        ref("usda-grapes", "Grapes (raw)", 69.0, 0.7, 18.1, 0.2, 0.9, 2.0, 191.0),
        ref("usda-strawberries", "Strawberries (raw)", 32.0, 0.7, 7.7, 0.3, 2.0, 1.0, 153.0, pieceG = 12.0),
        ref("usda-blueberries", "Blueberries (raw)", 57.0, 0.7, 14.5, 0.3, 2.4, 1.0, 77.0),
        ref("usda-watermelon", "Watermelon (raw)", 30.0, 0.6, 7.6, 0.2, 0.4, 1.0, 112.0),
        ref("usda-pineapple", "Pineapple (raw)", 50.0, 0.5, 13.1, 0.1, 1.4, 1.0, 109.0),
        ref("usda-dates", "Dates (Medjool, pitted)", 277.0, 1.8, 75.0, 0.2, 6.7, 1.0, 696.0, pieceG = 24.0),
        ref("usda-raisins", "Raisins (seedless)", 299.0, 3.1, 79.2, 0.5, 3.7, 11.0, 749.0),
        ref("usda-pomegranate", "Pomegranate Arils", 83.0, 1.7, 18.7, 1.2, 4.0, 3.0, 236.0),

        // Fats, nuts & seeds
        ref("usda-olive-oil", "Olive Oil", 884.0, 0.0, 0.0, 100.0, 0.0, 2.0, 1.0),
        ref("usda-butter", "Butter (salted)", 717.0, 0.9, 0.1, 81.1, 0.0, 643.0, 24.0),
        ref("usda-ghee", "Ghee / Clarified Butter", 900.0, 0.0, 0.0, 100.0, 0.0, 0.0, null),
        ref("usda-almonds", "Almonds (raw)", 579.0, 21.2, 21.6, 49.9, 12.5, 1.0, 733.0, pieceG = 1.2),
        ref("usda-walnuts", "Walnuts (raw)", 654.0, 15.2, 13.7, 65.2, 6.7, 2.0, 441.0, pieceG = 4.0),
        ref("usda-cashews", "Cashews (raw)", 553.0, 18.2, 30.2, 43.9, 3.3, 12.0, 660.0, pieceG = 1.6),
        ref("usda-peanuts", "Peanuts (raw)", 567.0, 25.8, 16.1, 49.2, 8.5, 18.0, 705.0),
        ref("usda-peanut-butter", "Peanut Butter (smooth, salted)", 588.0, 25.1, 19.6, 50.4, 6.0, 426.0, 649.0),
        ref("usda-almond-butter", "Almond Butter (unsalted)", 614.0, 21.0, 18.8, 55.5, 10.3, 2.0, 748.0),
        ref("usda-chia-seeds", "Chia Seeds", 486.0, 16.5, 42.1, 30.7, 34.4, 16.0, 407.0),
        ref("usda-flax-seeds", "Flax Seeds (ground)", 534.0, 18.3, 28.9, 42.2, 27.3, 30.0, 813.0),

        // Plain beverages
        ref("usda-coffee-black", "Coffee, Black (brewed)", 2.0, 0.3, 0.0, 0.0, 0.0, 2.0, 49.0),
        ref("usda-tea-plain", "Green / Black Tea (plain brewed)", 1.0, 0.0, 0.2, 0.0, 0.0, 1.0, 8.0),
        ref("usda-orange-juice", "Orange Juice (raw/unsweetened)", 45.0, 0.7, 10.4, 0.2, 0.2, 1.0, 200.0)
    )

    private fun ref(
        id: String,
        name: String,
        kcal: Double,
        p: Double,
        c: Double,
        f: Double,
        fb: Double,
        na: Double?,
        k: Double?,
        pieceG: Double? = null
    ) = FoodItem(
        id = id,
        ownerUserId = "usda-reference",
        householdId = null,
        visibility = "reference",
        name = name,
        brand = "USDA Reference",
        per100 = Per100(
            kcal = kcal,
            proteinG = p,
            carbsG = c,
            fatG = f,
            fiberG = fb,
            sodiumMg = na,
            potassiumMg = k
        ),
        units = pieceG?.let { listOf("piece:$it") } ?: emptyList(),
        updatedAt = "2026-01-01T00:00:00Z"
    )
}
