package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.domain.math.QuickMealParser
import com.alvinalias.nutridaily.domain.model.Per100
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickMealParserTest {

    @Test
    fun `parses mixed dictated and typed food list accurately`() {
        val parsed = QuickMealParser.parseUtterance(
            "200g chicken breast, 2 pieces of eggs, banana, two chapatis, white rice 150g"
        )
        assertTrue(parsed.ok)
        assertEquals(5, parsed.segments.size)

        assertEquals("chicken breast", parsed.segments[0].spokenLabel)
        assertEquals(200.0, parsed.segments[0].qty!!, 0.01)
        assertEquals("g", parsed.segments[0].unit)

        assertEquals("eggs", parsed.segments[1].spokenLabel)
        assertEquals(2.0, parsed.segments[1].qty!!, 0.01)
        assertEquals("piece", parsed.segments[1].unit)

        assertEquals("banana", parsed.segments[2].spokenLabel)
        assertNull(parsed.segments[2].qty)

        assertEquals("chapati", parsed.segments[3].spokenLabel)
        assertEquals(2.0, parsed.segments[3].qty!!, 0.01)
        assertEquals("piece", parsed.segments[3].unit)

        assertEquals("white rice", parsed.segments[4].spokenLabel)
        assertEquals(150.0, parsed.segments[4].qty!!, 0.01)
        assertEquals("g", parsed.segments[4].unit)
    }

    @Test
    fun `ranks personal foods while excluding unimported family pool and internal tokens`() {
        val personalImported = FoodItem(
            id = "own-1",
            ownerUserId = "user-A",
            householdId = null,
            visibility = "private",
            name = "Homemade Chicken Curry",
            brand = null,
            per100 = Per100(kcal = 140.0),
            aliases = listOf("__src_id:pool-1", "__src_owner:user-B", "__src_ver:1", "__local_modified"),
            updatedAt = "2026-12-17T00:00:00Z"
        )
        val unimportedPool = FoodItem(
            id = "pool-other",
            ownerUserId = "user-B",
            householdId = "hh-1",
            visibility = "household",
            name = "Spouse Avocado Toast",
            brand = null,
            per100 = Per100(kcal = 220.0),
            updatedAt = "2026-12-17T00:00:00Z"
        )
        val allFoods = listOf(personalImported, unimportedPool)

        val chickenHits = QuickMealParser.rankCandidates("chicken", allFoods, "user-A")
        assertTrue(chickenHits.any { it.food.id == "own-1" })

        // Unimported Family Pool item by user-B must not match for direct logging
        val toastHits = QuickMealParser.rankCandidates("Spouse Avocado Toast", allFoods, "user-A")
        assertTrue(toastHits.none { it.food.id == "pool-other" })

        // Internal provenance tokens ("src", "local_modified") must not match
        val tokenHits = QuickMealParser.rankCandidates("local modified", allFoods, "user-A")
        assertTrue(tokenHits.none { it.food.id == "own-1" })
    }

    @Test
    fun `missing quantity defaults to 1 pc when pieceGrams exists otherwise 100g`() {
        val banana = FoodItem(
            id = "custom-banana",
            ownerUserId = "user-A",
            householdId = null,
            visibility = "private",
            name = "Banana",
            brand = null,
            per100 = Per100(kcal = 89.0),
            units = listOf("piece:118"),
            updatedAt = "2026-12-17T00:00:00Z"
        )
        val egg = FoodItem(
            id = "custom-egg",
            ownerUserId = "user-A",
            householdId = null,
            visibility = "private",
            name = "Egg",
            brand = null,
            per100 = Per100(kcal = 155.0),
            units = listOf("piece:50"),
            updatedAt = "2026-12-17T00:00:00Z"
        )
        val rice = FoodItem(
            id = "custom-rice",
            ownerUserId = "user-A",
            householdId = null,
            visibility = "private",
            name = "White Rice",
            brand = null,
            per100 = Per100(kcal = 130.0),
            units = emptyList(),
            updatedAt = "2026-12-17T00:00:00Z"
        )

        val bananaDefault = QuickMealParser.resolveQuantity(banana, qty = null, unit = null)
        assertEquals(1.0, bananaDefault.displayQty, 0.01)
        assertEquals("piece", bananaDefault.unitMode)
        assertEquals(118.0, bananaDefault.grams, 0.01)
        assertTrue(bananaDefault.usedDefaultFallback)

        val riceDefault = QuickMealParser.resolveQuantity(rice, qty = null, unit = null)
        assertEquals(100.0, riceDefault.displayQty, 0.01)
        assertEquals("g", riceDefault.unitMode)
        assertEquals(100.0, riceDefault.grams, 0.01)
        assertTrue(riceDefault.usedDefaultFallback)

        val twoEggs = QuickMealParser.resolveQuantity(egg, qty = 2.0, unit = "piece")
        assertEquals(2.0, twoEggs.displayQty, 0.01)
        assertEquals("piece", twoEggs.unitMode)
        assertEquals(100.0, twoEggs.grams, 0.01)
        assertFalse(twoEggs.usedDefaultFallback)
    }
}
