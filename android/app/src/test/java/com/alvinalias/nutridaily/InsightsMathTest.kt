package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.domain.math.InsightsAnalytics
import com.alvinalias.nutridaily.domain.math.InsightsDayInput
import com.alvinalias.nutridaily.domain.math.InsightsTarget
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ported deterministic verification suite aligned with NutriDaily v1 (`tests/test-analytics.js`):
 * Statistics, gap-aware Weight EMA + raw linear rate, Adaptive TDEE + actionable gating,
 * 0-100 Headline Score, Na:K coverage honesty, and Phase comparison math.
 */
class InsightsMathTest {

    private val defaultTarget = InsightsTarget(
        kcal = 2000.0,
        proteinG = 150.0,
        carbsG = 200.0,
        fatG = 65.0,
        fiberG = 30.0,
        sodiumMg = 2300.0,
        potassiumMg = 3510.0,
        naKRatio = 1.0
    )

    private fun entry(
        id: String,
        kcal: Double,
        p: Double? = 150.0,
        c: Double? = 200.0,
        f: Double? = 65.0,
        fb: Double? = 30.0,
        na: Double? = 2000.0,
        k: Double? = 4000.0,
        source: String = "library"
    ) = DiaryEntry(
        entryId = id,
        userId = "u1",
        writerId = "u1",
        dayKey = "2026-08-02",
        meal = "lunch",
        foodSnapshot = FoodSnapshot(
            name = "Meal $id",
            kcal = kcal,
            proteinG = p,
            carbsG = c,
            fatG = f,
            fiberG = fb,
            sodiumMg = na,
            potassiumMg = k
        ),
        source = source,
        seq = 0,
        headEventId = "ev-$id",
        createdAt = "2026-08-02T12:00:00Z"
    )

    @Test
    fun testStatisticsAndRollingMeanAndLinearFit() {
        assertNull(InsightsAnalytics.mean(emptyList()))
        assertEquals(2.5, InsightsAnalytics.mean(listOf(1.0, 2.0, 3.0, 4.0))!!, 0.001)
        assertEquals(2.0, InsightsAnalytics.median(listOf(3.0, 1.0, 2.0))!!, 0.001)
        assertEquals(2.5, InsightsAnalytics.median(listOf(4.0, 1.0, 2.0, 3.0))!!, 0.001)
        assertEquals(2.138, InsightsAnalytics.stdev(listOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0))!!, 0.01)
        assertNull(InsightsAnalytics.stdev(listOf(5.0)))

        val roll = InsightsAnalytics.rollingMean(listOf(10.0, 20.0, 30.0, 40.0), window = 2, minPoints = 2)
        assertNull(roll[0])
        assertEquals(15.0, roll[1]!!, 0.001)
        assertEquals(35.0, roll[3]!!, 0.001)

        val fit = InsightsAnalytics.linearFit(listOf(0.0, 1.0, 2.0, 3.0), listOf(1.0, 3.0, 5.0, 7.0))
        assertNotNull(fit)
        assertEquals(2.0, fit!!.slope, 0.0001)
        assertEquals(1.0, fit.intercept, 0.0001)
        assertEquals(1.0, fit.r2, 0.0001)
        assertNull(InsightsAnalytics.linearFit(listOf(1.0), listOf(1.0)))
    }

    @Test
    fun testGapAwareWeightEmaAndRawLinearRate() {
        val raw = listOf(80.0, 81.2, 79.4, 80.6, 79.0, 80.2, 78.6, 79.8, 78.2, 79.4)
        val end = "2026-08-02"
        val inputs = raw.indices.map { i ->
            val day = TimeUtil.addDays(end, -(raw.size - 1 - i).toLong())
            InsightsDayInput(
                dayKey = day,
                entries = listOf(entry("e$i", 2000.0)),
                phaseTarget = defaultTarget,
                weightKg = raw[i]
            )
        }
        val rows = InsightsAnalytics.buildDayRows(inputs, todayKey = "2026-08-03")
        val trend = InsightsAnalytics.trendWeight(rows, halfLifeDays = 7.0)
        assertEquals(10, trend.size)
        assertEquals(80.0, trend.first().trendKg!!, 0.001)
        assertTrue(trend.last().trendKg!! < 80.0)
        assertFalse(trend.last().carried)

        val rate = InsightsAnalytics.weightRate(trend)
        assertNotNull(rate)
        assertEquals(10, rate!!.spanDays)
        assertTrue(rate.kgPerWeek < -0.5)
    }

    @Test
    fun testAdaptiveTdeeActionableAndLongerWindowAndPrescription() {
        val end = "2026-08-30"
        val steadyInputs = (0 until 28).map { i ->
            val day = TimeUtil.addDays(end, -(27 - i).toLong())
            InsightsDayInput(
                dayKey = day,
                entries = listOf(entry("m$i", 2000.0)),
                phaseTarget = defaultTarget,
                weightKg = 80.0 - 0.05 * i // -0.35 kg/week -> ~385 kcal/day deficit -> TDEE ~2385
            )
        }
        val rows = InsightsAnalytics.buildDayRows(steadyInputs, todayKey = "2026-08-31")
        val tdee = InsightsAnalytics.estimateTdee(rows)
        assertNotNull(tdee.tdee)
        assertEquals(2385.0, tdee.tdee!!, 5.0)
        assertTrue(tdee.actionable)
        assertEquals("high", tdee.confidence)

        val cutIntake = InsightsAnalytics.intakeForRate(tdee, targetKgPerWeek = -0.5)!!
        assertEquals(2385.0 - 550.0, cutIntake, 10.0)

        // Gating when sparse (< 3 weigh-ins) & longerWindowStronger logic
        val sparse = InsightsAnalytics.estimateTdee(rows.takeLast(5))
        assertNull(sparse.tdee)
        assertEquals("none", sparse.confidence)
        assertFalse(sparse.actionable)

        val wide14d = tdee.copy(marginKcal = 450.0, actionable = false, confidence = "low")
        val tight30d = tdee.copy(marginKcal = 250.0, actionable = true, confidence = "medium")
        assertTrue(InsightsAnalytics.longerTdeeWindowStronger(wide14d, tight30d))
        assertFalse(InsightsAnalytics.longerTdeeWindowStronger(tdee, tight30d))
    }

    @Test
    fun testNutritionScoreCoverageHonestyAndRetargetForKcal() {
        // 5 complete days matching targets exactly + 1 quick calories-only day where macros are skipped
        val end = "2026-08-10"
        val inputs = (0 until 6).map { i ->
            val day = TimeUtil.addDays(end, -(5 - i).toLong())
            val entries = if (i == 5) {
                listOf(entry("q$i", 1950.0, p = null, c = null, f = null, fb = null, na = null, k = null, source = "quick"))
            } else {
                listOf(entry("c$i", 2000.0, p = 155.0, c = 200.0, f = 65.0, fb = 12.0, na = 1900.0, k = 3800.0))
            }
            InsightsDayInput(
                dayKey = day,
                entries = entries,
                phaseTarget = defaultTarget,
                weightKg = 78.0
            )
        }
        val rows = InsightsAnalytics.buildDayRows(inputs, todayKey = "2026-08-11")
        // Day 5 (quick) keeps kcal but nulls macros so fiber low-hit is strictly judged on the 5 complete days
        assertFalse(rows[5].macroCovered)
        assertNull(rows[5].proteinG)

        val score = InsightsAnalytics.nutritionScore(rows, todayKey = "2026-08-11")
        assertNotNull(score.score)
        assertEquals("fiber", score.biggestGap?.key)
        assertTrue(score.score!! < 95)

        // Reduced retargeting holds protein/fiber/Na/K and clamps fat >= 30g
        val reduced = InsightsAnalytics.retargetForKcal(defaultTarget, 1200.0)!!
        assertEquals(defaultTarget.proteinG, reduced.proteinG, 0.01)
        assertEquals(defaultTarget.fiberG, reduced.fiberG, 0.01)
        assertEquals(defaultTarget.sodiumMg, reduced.sodiumMg, 0.01)
        assertEquals(defaultTarget.potassiumMg, reduced.potassiumMg, 0.01)
        assertTrue(reduced.fatG >= InsightsAnalytics.MIN_RETARGET_FAT_G)

        // Below protected protein (150*4=600) + min fat floor (30*9=270) => 870 kcal: returns null instead of dropping fat below 30g
        assertNull(InsightsAnalytics.retargetForKcal(defaultTarget, 700.0))
        assertFalse(InsightsAnalytics.proteinScorableOnPlan(700.0, 150.0))
    }

    @Test
    fun testHonouredFastExemptionsAndLowKcalScoringGate() {
        val end = "2026-08-20"
        // All-fast range including 0-kcal coffee/water items logged on fast days
        val allFastInputs = (0 until 4).map { i ->
            InsightsDayInput(
                dayKey = TimeUtil.addDays(end, -(3 - i).toLong()),
                entries = if (i % 2 == 0) {
                    listOf(entry("coffee$i", 0.0, p = 0.0, c = 0.0, f = 0.0, fb = 0.0, na = 0.0, k = 0.0))
                } else emptyList(),
                phaseTarget = defaultTarget,
                overrideTargetKcal = 0.0,
                declaredFast = true
            )
        }
        val fastRows = InsightsAnalytics.buildDayRows(allFastInputs, todayKey = "2026-08-21")
        assertTrue(fastRows.all { it.isHonouredFast })
        val allFastScore = InsightsAnalytics.nutritionScore(fastRows, todayKey = "2026-08-21")
        assertNull(allFastScore.score)
        assertEquals("No data yet", allFastScore.grade)
        assertTrue(allFastScore.nutrients.all { it.n == 0 && it.exemptN == 4 })

        // Mixed range: 3 on-target normal days + 2 zero-kcal coffee fast days should not penalize macros/minerals
        val mixedInputs = (0 until 5).map { i ->
            val day = TimeUtil.addDays(end, -(4 - i).toLong())
            if (i < 3) {
                InsightsDayInput(
                    dayKey = day,
                    entries = listOf(entry("meal$i", 2000.0, p = 150.0, c = 200.0, f = 65.0, fb = 30.0, na = 2000.0, k = 3800.0)),
                    phaseTarget = defaultTarget
                )
            } else {
                InsightsDayInput(
                    dayKey = day,
                    entries = listOf(entry("fastcoffee$i", 0.0, p = 0.0, c = 0.0, f = 0.0, fb = 0.0, na = 0.0, k = 0.0)),
                    phaseTarget = defaultTarget,
                    overrideTargetKcal = 0.0,
                    declaredFast = true
                )
            }
        }
        val mixedScore = InsightsAnalytics.nutritionScore(
            InsightsAnalytics.buildDayRows(mixedInputs, todayKey = "2026-08-21"),
            todayKey = "2026-08-21"
        )
        assertEquals(100, mixedScore.score)
        assertEquals("Dialed in", mixedScore.grade)
        val proteinRow = mixedScore.nutrients.first { it.key == "protein" }
        assertEquals(3, proteinRow.n)
        assertEquals(2, proteinRow.exemptN)

        // Very-low-kcal reduced plan (600 kcal, 150g protein): carbsFatScorable & proteinScorable are false
        val lowKcalInput = InsightsDayInput(
            dayKey = "2026-08-19",
            entries = listOf(entry("lk1", 600.0, p = 40.0, c = 50.0, f = 20.0, fb = 10.0, na = 800.0, k = 1500.0)),
            phaseTarget = defaultTarget,
            overrideTargetKcal = 600.0,
            declaredReduced = true
        )
        val lowRow = InsightsAnalytics.buildDayRows(listOf(lowKcalInput), todayKey = "2026-08-21").single()
        assertFalse(lowRow.carbsFatScorable)
        assertFalse(lowRow.proteinScorable)
        assertEquals(defaultTarget.fatG, lowRow.target.fatG, 0.01)
    }
}
