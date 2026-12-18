package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NutritionMathTest {

    @Test
    fun testMolarNaKRatioCalculation() {
        // Example: 2300 mg Sodium, 3910 mg Potassium -> exactly 1.0 molar ratio
        val ratio = NutritionMath.calculateNaKRatio(2300.0, 3910.0)
        assertNotNull(ratio)
        assertEquals(1.0, ratio!!, 0.05)

        // Zero potassium yields null
        assertNull(NutritionMath.calculateNaKRatio(1000.0, 0.0))
    }

    @Test
    fun testCoverageHonestyUnknownsStayNull() {
        val entry1 = DiaryEntry(
            entryId = "e1",
            userId = "u1",
            writerId = "u1",
            dayKey = "2026-12-10",
            meal = "lunch",
            foodSnapshot = FoodSnapshot(
                name = "Quick Snack",
                kcal = 200.0,
                proteinG = 10.0,
                carbsG = null, // unknown
                fatG = null,   // unknown
                fiberG = null
            ),
            source = "once",
            createdAt = "2026-12-10T12:00:00Z"
        )

        val summary = NutritionMath.calculateDaySummary(
            dayKey = "2026-12-10",
            entries = listOf(entry1),
            resolvedTargetKcal = 2000.0,
            resolvedTargetId = "t1"
        )

        // Unknown macros mean macroCoverage is 0.0, so macros would be unscored
        assertEquals(0.0, summary.macroCoverage, 0.01)
        assertEquals(200.0, summary.totalKcal, 0.01)
        assertEquals(10.0, summary.totalProteinG, 0.01)
        assertEquals(0.0, summary.totalCarbsG, 0.01) // Sum of non-nulls is 0, but coverage reflects honesty
    }

    @Test
    fun testAutoIncompleteForPastDayUnderFiftyPercent() {
        val entry1 = DiaryEntry(
            entryId = "e1",
            userId = "u1",
            writerId = "u1",
            dayKey = "2026-12-09",
            meal = "breakfast",
            foodSnapshot = FoodSnapshot(name = "Toast", kcal = 300.0, proteinG = 5.0, carbsG = 40.0, fatG = 5.0, fiberG = 2.0),
            source = "library",
            createdAt = "2026-12-09T08:00:00Z"
        )

        // Target = 2000 kcal, logged = 300 kcal (< 50% = 1000) on a past day
        val summary = NutritionMath.calculateDaySummary(
            dayKey = "2026-12-09",
            entries = listOf(entry1),
            resolvedTargetKcal = 2000.0,
            resolvedTargetId = "t1",
            isPastDay = true
        )

        assertEquals(DayStatus.INCOMPLETE, summary.status)
    }

    @Test
    fun testPer100FromBatchTotalsAndAtwaterCheck() {
        // e.g., 500g cooked curry totaling 825 kcal, 55g P, 40g C, 45g F, unknown potassium
        val per100 = NutritionMath.per100FromBatchTotals(
            weightGrams = 500.0,
            kcal = 825.0,
            proteinG = 55.0,
            carbsG = 40.0,
            fatG = 45.0,
            fiberG = 10.0,
            sodiumMg = 1250.0,
            potassiumMg = null
        )
        assertNotNull(per100)
        assertEquals(165.0, per100!!.kcal, 0.01)
        assertEquals(11.0, per100.proteinG!!, 0.01)
        assertEquals(8.0, per100.carbsG!!, 0.01)
        assertEquals(9.0, per100.fatG!!, 0.01)
        assertEquals(250.0, per100.sodiumMg!!, 0.01)
        assertNull(per100.potassiumMg)

        // Atwater check: 4*11 + 4*8 + 9*9 = 44 + 32 + 81 = 157 kcal vs 165 kcal (<15% diff -> no warning)
        assertNull(NutritionMath.atwaterMismatchWarning(165.0, 11.0, 8.0, 9.0))
        // Gross mismatch: 4*20 + 4*30 + 9*10 = 290 vs 150 -> warning returned
        assertNotNull(NutritionMath.atwaterMismatchWarning(150.0, 20.0, 30.0, 10.0))

        // Time-of-day default meals
        assertEquals("breakfast", com.alvinalias.nutridaily.domain.util.TimeUtil.defaultMealForHour(8))
        assertEquals("lunch", com.alvinalias.nutridaily.domain.util.TimeUtil.defaultMealForHour(12))
        assertEquals("dinner", com.alvinalias.nutridaily.domain.util.TimeUtil.defaultMealForHour(19))
        assertEquals("snack", com.alvinalias.nutridaily.domain.util.TimeUtil.defaultMealForHour(16))
    }

    @Test
    fun testHudBandStatesAndTopNutrientContributors() {
        // Floors (protein/fiber) NEVER warn over even at 150%
        assertEquals(NutritionMath.HudBandState.OK, NutritionMath.hudBandState(220.0, 150.0, "floor", 0.05))
        // Ranges & ceilings classify within band as NEAR and above band as OVER
        assertEquals(NutritionMath.HudBandState.OK, NutritionMath.hudBandState(2000.0, 2000.0, "range", 0.10))
        assertEquals(NutritionMath.HudBandState.NEAR, NutritionMath.hudBandState(2150.0, 2000.0, "range", 0.10))
        assertEquals(NutritionMath.HudBandState.OVER, NutritionMath.hudBandState(2250.0, 2000.0, "range", 0.10))
        assertEquals(NutritionMath.HudBandState.NEAR, NutritionMath.hudBandState(2400.0, 2300.0, "ceiling", 0.05))
        assertEquals(NutritionMath.HudBandState.OVER, NutritionMath.hudBandState(2500.0, 2300.0, "ceiling", 0.05))

        val e1 = DiaryEntry("e1", "u1", "u1", "2026-12-17", "lunch", FoodSnapshot("Chicken", kcal = 300.0, proteinG = 45.0), createdAt = "2026-12-17T12:00:00Z")
        val e2 = DiaryEntry("e2", "u1", "u1", "2026-12-17", "breakfast", FoodSnapshot("Eggs", kcal = 150.0, proteinG = 15.0), createdAt = "2026-12-17T08:00:00Z")
        val rankedP = NutritionMath.topNutrientContributors(listOf(e2, e1), NutritionMath.TrackedNutrient.PROTEIN)
        assertEquals(2, rankedP.size)
        assertEquals("Chicken", rankedP[0].name)
        assertEquals(75.0, rankedP[0].sharePct, 0.01)
        assertEquals("Eggs", rankedP[1].name)
        assertEquals(25.0, rankedP[1].sharePct, 0.01)
    }
}
