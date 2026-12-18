package com.alvinalias.nutridaily.domain.math

import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class InsightsTarget(
    val kcal: Double = 2000.0,
    val proteinG: Double = 150.0,
    val carbsG: Double = 200.0,
    val fatG: Double = 65.0,
    val fiberG: Double = 30.0,
    val sodiumMg: Double = 2300.0,
    val potassiumMg: Double = 3510.0,
    val naKRatio: Double = 1.0
)

data class InsightsDayInput(
    val dayKey: String,
    val entries: List<DiaryEntry>,
    val phaseTarget: InsightsTarget,
    val baselineTargetKcal: Double = phaseTarget.kcal,
    val baselineTargetId: String? = null,
    val overrideTargetKcal: Double? = null,
    val declaredFast: Boolean = false,
    val declaredReduced: Boolean = false,
    val userIncomplete: Boolean = false,
    val incompleteOverrideInclude: Boolean = false,
    val weightKg: Double? = null
)

data class InsightsDayRow(
    val dayKey: String,
    val isWeekend: Boolean,
    val logged: Boolean,
    val itemCount: Int,
    val accounted: Boolean,
    val isHonouredFast: Boolean,
    val declaredReduced: Boolean,
    val excluded: Boolean,
    val kcal: Double?,
    val proteinG: Double?,
    val carbsG: Double?,
    val fatG: Double?,
    val fiberG: Double?,
    val sodiumMg: Double?,
    val potassiumMg: Double?,
    val naKRatio: Double?,
    val macroCovered: Boolean,
    val sodiumCovered: Boolean,
    val potassiumCovered: Boolean,
    val jointCovered: Boolean,
    val naKCoverage: Double,
    val target: InsightsTarget,
    val effectiveGoalKcal: Double,
    val weightKg: Double?,
    val carbsFatScorable: Boolean = true,
    val proteinScorable: Boolean = true
)

data class LinearFitResult(
    val slope: Double,
    val intercept: Double,
    val n: Int,
    val r2: Double,
    val slopeSe: Double,
    val rmse: Double,
    val residualSd: Double
)

data class WeightTrendPoint(
    val dayKey: String,
    val rawKg: Double?,
    val trendKg: Double?,
    val carried: Boolean
)

data class WeightRateResult(
    val kgPerDay: Double,
    val kgPerWeek: Double,
    val n: Int,
    val spanDays: Int,
    val r2: Double,
    val rmseKg: Double,
    val residualSdKg: Double,
    val seKgPerDay: Double,
    val firstTrendKg: Double?,
    val lastTrendKg: Double?
)

data class TdeeEstimateResult(
    val tdee: Double?,
    val marginKcal: Double?,
    val intervalLow: Double?,
    val intervalHigh: Double?,
    val intakeAvg: Double?,
    val medianIntake: Double?,
    val completionRatio: Double?,
    val kgPerWeek: Double?,
    val loggedDays: Int,
    val fastedDays: Int,
    val rangeDays: Int,
    val coverage: Double,
    val weighIns: Int,
    val spanDays: Int,
    val fitR2: Double?,
    val fitRmseKg: Double?,
    val partialLogDays: Int,
    val confidence: String, // "none" | "low" | "medium" | "high"
    val actionable: Boolean,
    val reason: String,
    val actionReason: String
)

data class ConsistencyResult(
    val accountedDays: Int,
    val totalScoredDays: Int,
    val rate: Double,
    val currentStreak: Int,
    val longestStreak: Int,
    val weekdayRate: Double?,
    val weekendRate: Double?,
    val fastedDays: Int
)

data class NutrientScoreRow(
    val key: String,
    val label: String,
    val weight: Double,
    val hitRate: Double?,
    val hit: Int,
    val n: Int,
    val exemptN: Int = 0
)

data class NutritionScoreResult(
    val score: Int?,
    val grade: String,
    val consistencyRate: Double,
    val targetRate: Double?,
    val nutrients: List<NutrientScoreRow>,
    val biggestGap: NutrientScoreRow?,
    val consistency: ConsistencyResult
)

data class MacroSplitResult(
    val proteinPct: Double?,
    val carbsPct: Double?,
    val fatPct: Double?,
    val proteinGPerDay: Double?,
    val carbsGPerDay: Double?,
    val fatGPerDay: Double?
)

data class InsightsRangeSummary(
    val label: String,
    val days: Int,
    val loggedDays: Int,
    val accountedDays: Int,
    val coverage: Double,
    val kcalAvg: Double?,
    val kcalGoalAvg: Double?,
    val proteinAvg: Double?,
    val carbsAvg: Double?,
    val fatAvg: Double?,
    val fiberAvg: Double?,
    val sodiumAvg: Double?,
    val potassiumAvg: Double?,
    val naKRatioAvg: Double?,
    val kgPerWeek: Double?,
    val weighIns: Int,
    val score: Int?,
    val targetRate: Double?,
    val proteinHitRate: Double?
)

data class ComparisonMetricRow(
    val key: String,
    val label: String,
    val currentFormatted: String,
    val previousFormatted: String,
    val deltaFormatted: String,
    val improved: Boolean?
)

object InsightsAnalytics {
    const val KCAL_PER_KG = 7700.0
    const val MIN_AUTOMATED_KCAL = 1200.0
    const val MAX_AUTOMATED_KCAL = 6000.0
    const val MIN_TDEE_MARGIN_KCAL = 100.0
    const val LONGER_TDEE_MARGIN_RATIO = 0.75
    const val LONGER_TDEE_MARGIN_DELTA_KCAL = 100.0
    const val MIN_RETARGET_FAT_G = 30.0
    const val MAX_PROTEIN_SHARE = 0.40
    const val MIN_SCORED_DAYS = 3
    const val LBS_PER_KG = 2.20462262

    private data class Band(val dir: String, val pct: Double)

    private val BANDS = mapOf(
        "kcal" to Band("range", 0.10),
        "protein" to Band("floor", 0.05),
        "fiber" to Band("floor", 0.10),
        "carbs" to Band("range", 0.15),
        "fat" to Band("range", 0.15),
        "sodium" to Band("ceiling", 0.05),
        "potassium" to Band("floor", 0.10),
        "naK" to Band("ceiling", 0.0)
    )

    private val SCORE_WEIGHTS = mapOf(
        "kcal" to 0.30,
        "protein" to 0.30,
        "fiber" to 0.20,
        "naK" to 0.10,
        "carbs" to 0.05,
        "fat" to 0.05
    )

    private val NUTRIENT_LABELS = mapOf(
        "kcal" to "Calories",
        "protein" to "Protein",
        "carbs" to "Carbs",
        "fat" to "Fat",
        "fiber" to "Fiber",
        "naK" to "Mineral balance"
    )

    fun buildDayRows(inputs: List<InsightsDayInput>, todayKey: String): List<InsightsDayRow> {
        return inputs.sortedBy { it.dayKey }.map { input ->
            val entries = input.entries
            val logged = entries.isNotEmpty()
            val isPastDay = input.dayKey < todayKey
            val resolvedGoalKcal = input.overrideTargetKcal ?: input.baselineTargetKcal
            val daySummary = NutritionMath.calculateDaySummary(
                dayKey = input.dayKey,
                entries = entries,
                resolvedTargetKcal = resolvedGoalKcal,
                resolvedTargetId = input.baselineTargetId,
                isPastDay = isPastDay,
                declaredFast = input.declaredFast,
                declaredReduced = input.declaredReduced,
                isIncompleteOverride = input.incompleteOverrideInclude,
                isUserIncomplete = input.userIncomplete
            )
            // Logging positive-kcal food on a declared fast reverts it to an ordinary day scored against phase baseline
            val honouredFast = input.declaredFast && daySummary.totalKcal <= 0.0
            val effectiveGoalKcal = if (honouredFast) 0.0 else if (input.declaredFast) input.phaseTarget.kcal else resolvedGoalKcal
            val retargeted = if (input.declaredReduced && !honouredFast && input.overrideTargetKcal != null) {
                retargetForKcal(input.phaseTarget, input.overrideTargetKcal)
            } else {
                null
            }
            val effectiveTarget = retargeted ?: input.phaseTarget
            val carbsFatScorable = if (input.declaredReduced && !honouredFast && input.overrideTargetKcal != null) {
                retargeted != null
            } else true
            val proteinScorable = if (input.declaredReduced && !honouredFast && input.overrideTargetKcal != null && effectiveGoalKcal != input.phaseTarget.kcal) {
                proteinScorableOnPlan(effectiveGoalKcal, input.phaseTarget.proteinG)
            } else true

            val macrosCovered = logged && daySummary.macroCoverage >= NutritionMath.NAK_MIN_COVERAGE
            val hasAnySodium = entries.any { it.foodSnapshot.sodiumMg != null }
            val hasAnyPotassium = entries.any { it.foodSnapshot.potassiumMg != null }
            val hasPairedMinerals = entries.any { it.foodSnapshot.sodiumMg != null && it.foodSnapshot.potassiumMg != null }
            val sodiumCovered = logged && hasAnySodium && daySummary.naCoverage >= NutritionMath.NAK_MIN_COVERAGE
            val potassiumCovered = logged && hasAnyPotassium && daySummary.kCoverage >= NutritionMath.NAK_MIN_COVERAGE
            val jointCovered = logged && hasPairedMinerals &&
                daySummary.naKCoverage >= NutritionMath.NAK_MIN_COVERAGE &&
                daySummary.naKRatio != null

            val isWeekend = try {
                val dow = java.time.LocalDate.parse(input.dayKey).dayOfWeek
                dow == java.time.DayOfWeek.SATURDAY || dow == java.time.DayOfWeek.SUNDAY
            } catch (_: Exception) {
                false
            }

            InsightsDayRow(
                dayKey = input.dayKey,
                isWeekend = isWeekend,
                logged = logged,
                itemCount = entries.size,
                accounted = logged || honouredFast,
                isHonouredFast = honouredFast,
                declaredReduced = input.declaredReduced && !honouredFast,
                excluded = daySummary.status == DayStatus.INCOMPLETE,
                kcal = if (logged) daySummary.totalKcal else null,
                proteinG = if (macrosCovered) daySummary.totalProteinG else null,
                carbsG = if (macrosCovered) daySummary.totalCarbsG else null,
                fatG = if (macrosCovered) daySummary.totalFatG else null,
                fiberG = if (macrosCovered) daySummary.totalFiberG else null,
                sodiumMg = if (sodiumCovered) daySummary.totalSodiumMg else null,
                potassiumMg = if (potassiumCovered) daySummary.totalPotassiumMg else null,
                naKRatio = if (jointCovered) daySummary.naKRatio else null,
                macroCovered = macrosCovered,
                sodiumCovered = sodiumCovered,
                potassiumCovered = potassiumCovered,
                jointCovered = jointCovered,
                naKCoverage = if (logged) daySummary.naKCoverage else 0.0,
                target = effectiveTarget,
                effectiveGoalKcal = effectiveGoalKcal,
                weightKg = input.weightKg,
                carbsFatScorable = carbsFatScorable,
                proteinScorable = proteinScorable
            )
        }
    }

    fun mean(values: List<Double>): Double? {
        val valid = values.filter { it.isFinite() }
        if (valid.isEmpty()) return null
        return valid.sum() / valid.size
    }

    fun median(values: List<Double>): Double? {
        val sorted = values.filter { it.isFinite() }.sorted()
        if (sorted.isEmpty()) return null
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    fun stdev(values: List<Double>): Double? {
        val valid = values.filter { it.isFinite() }
        if (valid.size < 2) return null
        val m = valid.sum() / valid.size
        val sumSq = valid.sumOf { (it - m) * (it - m) }
        return sqrt(sumSq / (valid.size - 1))
    }

    fun rollingMean(values: List<Double?>, window: Int = 7, minPoints: Int = 3): List<Double?> {
        val w = max(1, window)
        val need = max(1, minPoints)
        return values.indices.map { i ->
            val from = max(0, i - w + 1)
            val slice = values.subList(from, i + 1).mapNotNull { it }.filter { it.isFinite() }
            if (slice.size >= need) slice.sum() / slice.size else null
        }
    }

    fun linearFit(xs: List<Double>, ys: List<Double>): LinearFitResult? {
        val pts = mutableListOf<Pair<Double, Double>>()
        for (i in 0 until min(xs.size, ys.size)) {
            val x = xs[i]
            val y = ys[i]
            if (x.isFinite() && y.isFinite()) pts.add(x to y)
        }
        val n = pts.size
        if (n < 2) return null
        val mx = pts.sumOf { it.first } / n
        val my = pts.sumOf { it.second } / n
        var sxx = 0.0
        var sxy = 0.0
        var syy = 0.0
        for ((x, y) in pts) {
            sxx += (x - mx) * (x - mx)
            sxy += (x - mx) * (y - my)
            syy += (y - my) * (y - my)
        }
        if (sxx == 0.0) return null
        val slope = sxy / sxx
        val intercept = my - slope * mx
        var ssRes = 0.0
        for ((x, y) in pts) {
            val err = y - (intercept + slope * x)
            ssRes += err * err
        }
        val r2 = if (syy == 0.0) 1.0 else max(0.0, 1.0 - ssRes / syy)
        val residualSd = if (n > 2) sqrt(ssRes / (n - 2)) else 0.0
        val slopeSe = if (n > 2) residualSd / sqrt(sxx) else 0.0
        val rmse = sqrt(ssRes / n)
        return LinearFitResult(slope, intercept, n, r2, slopeSe, rmse, residualSd)
    }

    fun trendWeight(days: List<InsightsDayRow>, halfLifeDays: Double = 7.0): List<WeightTrendPoint> {
        val halfLife = max(1.0, halfLifeDays)
        val tau = halfLife / ln(2.0)
        var trend: Double? = null
        var lastDay: String? = null
        return days.map { row ->
            val raw = row.weightKg?.takeIf { it.isFinite() }
            var carried = true
            if (raw != null) {
                trend = if (trend == null || lastDay == null) {
                    raw
                } else {
                    val gap = max(1, TimeUtil.daysBetween(lastDay!!, row.dayKey))
                    val alpha = 1.0 - exp(-gap / tau)
                    trend!! + alpha * (raw - trend!!)
                }
                lastDay = row.dayKey
                carried = false
            }
            WeightTrendPoint(dayKey = row.dayKey, rawKg = raw, trendKg = trend, carried = carried)
        }
    }

    fun weightRate(trendSeries: List<WeightTrendPoint>, windowDays: Int? = null): WeightRateResult? {
        var series = trendSeries
        if (windowDays != null && series.isNotEmpty()) {
            val cutoff = TimeUtil.addDays(series.last().dayKey, -(windowDays - 1).toLong())
            series = series.filter { it.dayKey >= cutoff }
        }
        val anchors = series.filter { it.rawKg != null }
        if (anchors.size < 2) return null
        val baseDay = anchors.first().dayKey
        val fit = linearFit(
            anchors.map { TimeUtil.daysBetween(baseDay, it.dayKey).toDouble() },
            anchors.map { it.rawKg!! }
        ) ?: return null
        val spanDays = TimeUtil.daysBetween(baseDay, anchors.last().dayKey) + 1
        return WeightRateResult(
            kgPerDay = fit.slope,
            kgPerWeek = fit.slope * 7.0,
            n = anchors.size,
            spanDays = spanDays,
            r2 = fit.r2,
            rmseKg = fit.rmse,
            residualSdKg = fit.residualSd,
            seKgPerDay = fit.slopeSe,
            firstTrendKg = anchors.first().trendKg,
            lastTrendKg = anchors.last().trendKg
        )
    }

    fun estimateTdee(
        days: List<InsightsDayRow>,
        excludeDay: String? = null,
        halfLifeDays: Double = 7.0
    ): TdeeEstimateResult {
        val rows = days.filter { !(excludeDay != null && it.dayKey == excludeDay) && !it.excluded }
        val logged = rows.filter { it.logged }
        val accounted = rows.filter { it.accounted }
        val rangeDays = rows.size
        val coverage = if (rangeDays > 0) accounted.size.toDouble() / rangeDays else 0.0
        val trend = trendWeight(rows, halfLifeDays)
        val rate = weightRate(trend)
        val weighIns = trend.count { !it.carried }
        val spanDays = rate?.spanDays ?: 0

        val intakes = accounted.mapNotNull { if (it.logged) it.kcal else 0.0 }.filter { it.isFinite() }
        val intakeAvg = mean(intakes)
        val medianIntake = median(intakes)
        val completionRatios = logged.mapNotNull { row ->
            val g = row.effectiveGoalKcal
            if (row.kcal != null && g > 0.0) row.kcal / g else null
        }
        val completionRatio = median(completionRatios)
        val oneItemLowDays = logged.count { row ->
            val g = row.effectiveGoalKcal
            row.itemCount <= 1 && g > 0.0 && (row.kcal ?: 0.0) < g * 0.75
        }
        val oneItemLowShare = if (logged.isNotEmpty()) oneItemLowDays.toDouble() / logged.size else 0.0
        val partialCount = countPartialDays(logged)
        val fastedDays = accounted.count { it.isHonouredFast }

        fun emptyResult(reason: String) = TdeeEstimateResult(
            tdee = null,
            marginKcal = null,
            intervalLow = null,
            intervalHigh = null,
            intakeAvg = intakeAvg,
            medianIntake = medianIntake,
            completionRatio = completionRatio,
            kgPerWeek = rate?.kgPerWeek,
            loggedDays = logged.size,
            fastedDays = fastedDays,
            rangeDays = rangeDays,
            coverage = coverage,
            weighIns = weighIns,
            spanDays = spanDays,
            fitR2 = rate?.r2,
            fitRmseKg = rate?.rmseKg,
            partialLogDays = partialCount,
            confidence = "none",
            actionable = false,
            reason = reason,
            actionReason = ""
        )

        if (rate == null || weighIns < 3) {
            return emptyResult("Needs at least 3 weigh-ins in this range.")
        }
        if (spanDays < 10) {
            return emptyResult("Needs weigh-ins spanning at least 10 days.")
        }
        if (logged.size < 7) {
            return emptyResult("Needs at least 7 logged days of food.")
        }
        if (coverage < 0.5) {
            return emptyResult("Only ${(coverage * 100).roundToInt()}% of days are accounted for — needs 50%+.")
        }

        val tdee = (intakeAvg ?: 0.0) - rate.kgPerDay * KCAL_PER_KG
        val intakeSe = if (intakes.size > 1) (stdev(intakes) ?: 0.0) / sqrt(intakes.size.toDouble()) else 0.0
        val slopeKcalSe = rate.seKgPerDay * KCAL_PER_KG
        val modeledMargin = 1.96 * sqrt(intakeSe * intakeSe + slopeKcalSe * slopeKcalSe)
        val margin = max(MIN_TDEE_MARGIN_KCAL, modeledMargin)
        val intervalLow = tdee - margin
        val intervalHigh = tdee + margin

        val sampleConfidence = when {
            spanDays >= 21 && weighIns >= 10 && coverage >= 0.8 -> "high"
            spanDays >= 14 && weighIns >= 6 && coverage >= 0.65 -> "medium"
            else -> "low"
        }

        val intakePlausible = medianIntake != null && medianIntake >= 800.0 &&
            (completionRatio == null || completionRatio >= 0.65) && oneItemLowShare < 0.5
        val fitPlausible = rate.rmseKg <= 0.75
        val ratePlausible = abs(rate.kgPerWeek) <= 1.5
        val estimatePlausible = tdee in MIN_AUTOMATED_KCAL..MAX_AUTOMATED_KCAL &&
            intervalLow >= 1000.0 && intervalHigh <= MAX_AUTOMATED_KCAL
        val marginPlausible = margin <= 400.0

        val problems = mutableListOf<String>()
        if (sampleConfidence == "low") problems.add("needs a longer span of complete logs & weigh-ins")
        if (!intakePlausible) problems.add("logged intake looks incomplete")
        if (!fitPlausible) problems.add("weight readings do not fit a steady trend")
        if (!ratePlausible) problems.add("inferred weight-change rate is outside the supported range")
        if (!estimatePlausible) problems.add("estimated expenditure is outside supported bounds")
        if (!marginPlausible) problems.add("uncertainty range is too wide")
        if (partialCount > 0) problems.add("$partialCount low-intake day(s) may be incomplete")

        val actionable = problems.isEmpty()
        val confidence = if (actionable) sampleConfidence else "low"

        return TdeeEstimateResult(
            tdee = tdee,
            marginKcal = margin,
            intervalLow = intervalLow,
            intervalHigh = intervalHigh,
            intakeAvg = intakeAvg,
            medianIntake = medianIntake,
            completionRatio = completionRatio,
            kgPerWeek = rate.kgPerWeek,
            loggedDays = logged.size,
            fastedDays = fastedDays,
            rangeDays = rangeDays,
            coverage = coverage,
            weighIns = weighIns,
            spanDays = spanDays,
            fitR2 = rate.r2,
            fitRmseKg = rate.rmseKg,
            partialLogDays = partialCount,
            confidence = confidence,
            actionable = actionable,
            reason = "",
            actionReason = problems.joinToString("; ")
        )
    }

    fun longerTdeeWindowStronger(shortTdee: TdeeEstimateResult?, longTdee: TdeeEstimateResult?): Boolean {
        if (shortTdee?.tdee == null || shortTdee.actionable) return false
        if (longTdee?.tdee == null) return false
        if (longTdee.actionable) return true
        val shortM = shortTdee.marginKcal ?: return false
        val longM = longTdee.marginKcal ?: return false
        if (shortM <= 0.0) return false
        return longM <= shortM * LONGER_TDEE_MARGIN_RATIO &&
            (shortM - longM) >= LONGER_TDEE_MARGIN_DELTA_KCAL
    }

    fun intakeForRate(tdee: TdeeEstimateResult?, targetKgPerWeek: Double): Double? {
        val base = tdee?.tdee ?: return null
        return base + targetKgPerWeek * KCAL_PER_KG / 7.0
    }

    fun consistency(days: List<InsightsDayRow>, todayKey: String? = null): ConsistencyResult {
        val rows = days.filter { !it.excluded }
        val scored = rows.filter { !(todayKey != null && it.dayKey == todayKey && !it.accounted) }
        val accounted = scored.filter { it.accounted }

        var currentStreak = 0
        for (i in rows.indices.reversed()) {
            val d = rows[i]
            if (todayKey != null && d.dayKey == todayKey && !d.accounted) continue
            if (d.accounted) currentStreak++ else break
        }
        var longestStreak = 0
        var run = 0
        for (d in rows) {
            if (d.accounted) {
                run++
                if (run > longestStreak) longestStreak = run
            } else if (!(todayKey != null && d.dayKey == todayKey)) {
                run = 0
            }
        }

        val weekdays = scored.filter { !it.isWeekend }
        val weekends = scored.filter { it.isWeekend }
        fun rate(list: List<InsightsDayRow>) =
            if (list.isEmpty()) null else list.count { it.accounted }.toDouble() / list.size

        return ConsistencyResult(
            accountedDays = accounted.size,
            totalScoredDays = scored.size,
            rate = if (scored.isEmpty()) 0.0 else accounted.size.toDouble() / scored.size,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            weekdayRate = rate(weekdays),
            weekendRate = rate(weekends),
            fastedDays = accounted.count { it.isHonouredFast }
        )
    }

    fun nutritionScore(days: List<InsightsDayRow>, todayKey: String? = null): NutritionScoreResult {
        val cons = consistency(days, todayKey)
        val nonExcludedPast = days.filter { !it.excluded && !(todayKey != null && it.dayKey == todayKey) }
        val targetRows = nonExcludedPast.filter { it.logged && !it.isHonouredFast }

        val keys = listOf("kcal", "protein", "carbs", "fat", "fiber")
        val hits = keys.associateWith { 0 }.toMutableMap()
        val counts = keys.associateWith { 0 }.toMutableMap()
        val exempts = keys.associateWith { 0 }.toMutableMap()
        var mineralHit = 0
        var mineralN = 0
        var mineralExempt = 0

        for (d in nonExcludedPast) {
            val t = d.target
            if (d.isHonouredFast) {
                if (t.kcal > 0.0) exempts["kcal"] = exempts.getValue("kcal") + 1
                if (t.proteinG > 0.0) exempts["protein"] = exempts.getValue("protein") + 1
                if (t.carbsG > 0.0) exempts["carbs"] = exempts.getValue("carbs") + 1
                if (t.fatG > 0.0) exempts["fat"] = exempts.getValue("fat") + 1
                if (t.fiberG > 0.0) exempts["fiber"] = exempts.getValue("fiber") + 1
                if (t.sodiumMg > 0.0 || t.potassiumMg > 0.0 || t.naKRatio > 0.0) mineralExempt++
            } else if (d.logged) {
                if (!d.proteinScorable && t.proteinG > 0.0) {
                    exempts["protein"] = exempts.getValue("protein") + 1
                }
                if (!d.carbsFatScorable) {
                    if (t.carbsG > 0.0) exempts["carbs"] = exempts.getValue("carbs") + 1
                    if (t.fatG > 0.0) exempts["fat"] = exempts.getValue("fat") + 1
                }
            }
        }

        for (d in targetRows) {
            val t = d.target
            val values = mapOf(
                "kcal" to d.kcal,
                "protein" to if (d.proteinScorable) d.proteinG else null,
                "carbs" to if (d.carbsFatScorable) d.carbsG else null,
                "fat" to if (d.carbsFatScorable) d.fatG else null,
                "fiber" to d.fiberG
            )
            val targets = mapOf(
                "kcal" to d.effectiveGoalKcal,
                "protein" to t.proteinG,
                "carbs" to t.carbsG,
                "fat" to t.fatG,
                "fiber" to t.fiberG
            )
            for (k in keys) {
                val actual = values[k] ?: continue
                val goal = targets[k] ?: continue
                if (goal <= 0.0) continue
                counts[k] = counts.getValue(k) + 1
                if (classify(actual, goal, BANDS.getValue(k)) == "hit") {
                    hits[k] = hits.getValue(k) + 1
                }
            }

            // Mineral composite slot: requires paired Na:K on covered days (plus absolute Na/K if > 0)
            val sodiumEnabled = t.sodiumMg > 0.0
            val potassiumEnabled = t.potassiumMg > 0.0
            val ratioEnabled = t.naKRatio > 0.0

            val ratioOk = if (ratioEnabled && d.jointCovered && d.naKRatio != null) {
                classify(d.naKRatio, t.naKRatio, BANDS.getValue("naK")) == "hit"
            } else null
            val sodiumOk = if (sodiumEnabled && d.sodiumCovered && d.sodiumMg != null) {
                classify(d.sodiumMg, t.sodiumMg, BANDS.getValue("sodium")) == "hit"
            } else null
            val potassiumOk = if (potassiumEnabled && d.potassiumCovered && d.potassiumMg != null) {
                classify(d.potassiumMg, t.potassiumMg, BANDS.getValue("potassium")) == "hit"
            } else null

            val absolutesNeeded = listOfNotNull(
                if (sodiumEnabled) sodiumOk else null,
                if (potassiumEnabled) potassiumOk else null
            )
            val expectedAbsCount = (if (sodiumEnabled) 1 else 0) + (if (potassiumEnabled) 1 else 0)
            val allAbsolutesCovered = absolutesNeeded.size == expectedAbsCount

            if (ratioOk != null && allAbsolutesCovered) {
                mineralN++
                if (ratioOk && absolutesNeeded.all { it }) mineralHit++
            } else if (ratioOk == null && expectedAbsCount > 0 && allAbsolutesCovered) {
                mineralN++
                if (absolutesNeeded.all { it }) mineralHit++
            }
        }

        val rows = mutableListOf<NutrientScoreRow>()
        var weightedAcc = 0.0
        var weightSum = 0.0

        for (k in keys) {
            val n = counts.getValue(k)
            val ex = exempts.getValue(k)
            if (n == 0 && ex == 0) continue
            val w = SCORE_WEIGHTS.getValue(k)
            val hr = if (n > 0) hits.getValue(k).toDouble() / n else null
            rows.add(NutrientScoreRow(k, NUTRIENT_LABELS.getValue(k), w, hr, hits.getValue(k), n, exemptN = ex))
            if (n >= MIN_SCORED_DAYS && hr != null) {
                weightedAcc += hr * w
                weightSum += w
            }
        }
        if (mineralN > 0 || mineralExempt > 0) {
            val w = SCORE_WEIGHTS.getValue("naK")
            val hr = if (mineralN > 0) mineralHit.toDouble() / mineralN else null
            rows.add(NutrientScoreRow("naK", NUTRIENT_LABELS.getValue("naK"), w, hr, mineralHit, mineralN, exemptN = mineralExempt))
            if (mineralN >= MIN_SCORED_DAYS && hr != null) {
                weightedAcc += hr * w
                weightSum += w
            }
        }

        val targetRate = if (weightSum > 0.0) weightedAcc / weightSum else null
        val hasExemptRows = rows.any { it.exemptN > 0 }
        var overallAcc = 0.0
        var overallW = 0.0
        if (!(targetRate == null && hasExemptRows)) {
            overallAcc += cons.rate * 0.30
            overallW += 0.30
            if (targetRate != null) {
                overallAcc += targetRate * 0.70
                overallW += 0.70
            }
        }
        val score = if (overallW > 0.0 && (cons.totalScoredDays > 0 || targetRate != null)) {
            ((overallAcc / overallW) * 100.0).roundToInt()
        } else null

        val gap = rows
            .filter { it.n >= MIN_SCORED_DAYS && (it.hitRate ?: 1.0) < 0.8 }
            .maxByOrNull { (1.0 - (it.hitRate ?: 1.0)) * it.weight }

        val grade = when {
            score == null -> "No data yet"
            score >= 85 -> if (gap != null) "On track" else "Dialed in"
            score >= 70 -> "On track"
            score >= 55 -> "Mixed"
            score >= 35 -> "Finding a rhythm"
            else -> "Early days"
        }

        return NutritionScoreResult(
            score = score,
            grade = grade,
            consistencyRate = cons.rate,
            targetRate = targetRate,
            nutrients = rows,
            biggestGap = gap,
            consistency = cons
        )
    }

    fun macroSplit(days: List<InsightsDayRow>): MacroSplitResult {
        val covered = days.filter { it.logged && !it.excluded && it.macroCovered }
        val pAvg = mean(covered.mapNotNull { it.proteinG })
        val cAvg = mean(covered.mapNotNull { it.carbsG })
        val fAvg = mean(covered.mapNotNull { it.fatG })
        if (pAvg == null || cAvg == null || fAvg == null) {
            return MacroSplitResult(null, null, null, pAvg, cAvg, fAvg)
        }
        val totalEnergy = 4.0 * pAvg + 4.0 * cAvg + 9.0 * fAvg
        if (totalEnergy <= 0.0) return MacroSplitResult(null, null, null, pAvg, cAvg, fAvg)
        return MacroSplitResult(
            proteinPct = (4.0 * pAvg / totalEnergy) * 100.0,
            carbsPct = (4.0 * cAvg / totalEnergy) * 100.0,
            fatPct = (9.0 * fAvg / totalEnergy) * 100.0,
            proteinGPerDay = pAvg,
            carbsGPerDay = cAvg,
            fatGPerDay = fAvg
        )
    }

    fun summarizeRange(
        label: String,
        days: List<InsightsDayRow>,
        todayKey: String? = null
    ): InsightsRangeSummary {
        val logged = days.filter { it.logged && !it.excluded }
        val accounted = days.filter { it.accounted && !it.excluded }
        val rate = weightRate(trendWeight(days))
        val scoreRes = nutritionScore(days, todayKey)
        val proteinRow = scoreRes.nutrients.firstOrNull { it.key == "protein" }
        return InsightsRangeSummary(
            label = label,
            days = days.size,
            loggedDays = logged.size,
            accountedDays = accounted.size,
            coverage = if (days.isNotEmpty()) logged.size.toDouble() / days.size else 0.0,
            kcalAvg = mean(logged.mapNotNull { it.kcal }),
            kcalGoalAvg = mean(days.filter { !it.excluded && !it.isHonouredFast }.map { it.effectiveGoalKcal }),
            proteinAvg = mean(logged.mapNotNull { it.proteinG }),
            carbsAvg = mean(logged.mapNotNull { it.carbsG }),
            fatAvg = mean(logged.mapNotNull { it.fatG }),
            fiberAvg = mean(logged.mapNotNull { it.fiberG }),
            sodiumAvg = mean(logged.mapNotNull { it.sodiumMg }),
            potassiumAvg = mean(logged.mapNotNull { it.potassiumMg }),
            naKRatioAvg = mean(logged.mapNotNull { it.naKRatio }),
            kgPerWeek = rate?.kgPerWeek,
            weighIns = rate?.n ?: 0,
            score = scoreRes.score,
            targetRate = scoreRes.targetRate,
            proteinHitRate = proteinRow?.hitRate
        )
    }

    fun compareSummaries(
        current: InsightsRangeSummary,
        previous: InsightsRangeSummary,
        weightUnit: String = "kg"
    ): List<ComparisonMetricRow> {
        val isLbs = weightUnit == "lbs"
        val unitLabel = if (isLbs) "lbs/wk" else "kg/wk"
        fun fmtInt(v: Double?) = v?.roundToInt()?.toString() ?: "—"
        fun fmtPct(v: Double?) = v?.let { "${(it * 100).roundToInt()}%" } ?: "—"
        fun fmtRate(kgWk: Double?): String {
            if (kgWk == null) return "—"
            val disp = if (isLbs) kgWk * LBS_PER_KG else kgWk
            val sign = if (disp > 0.0) "+" else ""
            return String.format(java.util.Locale.US, "%s%.2f", sign, disp)
        }
        fun fmtDelta(cur: Double?, prev: Double?, suffix: String = "", pct: Boolean = false): String {
            if (cur == null || prev == null) return "—"
            val diff = cur - prev
            val scaled = if (pct) diff * 100.0 else diff
            val sign = if (scaled > 0.0) "+" else ""
            return "$sign${scaled.roundToInt()}$suffix"
        }

        val curRateDisp = current.kgPerWeek?.let { if (isLbs) it * LBS_PER_KG else it }
        val prevRateDisp = previous.kgPerWeek?.let { if (isLbs) it * LBS_PER_KG else it }
        val rateDelta = if (curRateDisp != null && prevRateDisp != null) {
            val d = curRateDisp - prevRateDisp
            val sign = if (d > 0.0) "+" else ""
            String.format(java.util.Locale.US, "%s%.2f", sign, d)
        } else "—"

        return listOf(
            ComparisonMetricRow(
                key = "score",
                label = "Nutrition score",
                currentFormatted = current.score?.toString() ?: "—",
                previousFormatted = previous.score?.toString() ?: "—",
                deltaFormatted = fmtDelta(current.score?.toDouble(), previous.score?.toDouble()),
                improved = if (current.score != null && previous.score != null && current.score != previous.score) {
                    current.score > previous.score
                } else null
            ),
            ComparisonMetricRow(
                key = "coverage",
                label = "Days logged",
                currentFormatted = fmtPct(current.coverage),
                previousFormatted = fmtPct(previous.coverage),
                deltaFormatted = fmtDelta(current.coverage, previous.coverage, " pts", pct = true),
                improved = if (current.coverage != previous.coverage) current.coverage > previous.coverage else null
            ),
            ComparisonMetricRow(
                key = "kcal",
                label = "Avg calories",
                currentFormatted = fmtInt(current.kcalAvg),
                previousFormatted = fmtInt(previous.kcalAvg),
                deltaFormatted = fmtDelta(current.kcalAvg, previous.kcalAvg, " kcal"),
                improved = null
            ),
            ComparisonMetricRow(
                key = "kcalGoal",
                label = "Calorie target",
                currentFormatted = fmtInt(current.kcalGoalAvg),
                previousFormatted = fmtInt(previous.kcalGoalAvg),
                deltaFormatted = fmtDelta(current.kcalGoalAvg, previous.kcalGoalAvg, " kcal"),
                improved = null
            ),
            ComparisonMetricRow(
                key = "rate",
                label = "Weight rate ($unitLabel)",
                currentFormatted = fmtRate(current.kgPerWeek),
                previousFormatted = fmtRate(previous.kgPerWeek),
                deltaFormatted = rateDelta,
                improved = null
            ),
            ComparisonMetricRow(
                key = "protein",
                label = "Protein hit rate",
                currentFormatted = fmtPct(current.proteinHitRate),
                previousFormatted = fmtPct(previous.proteinHitRate),
                deltaFormatted = fmtDelta(current.proteinHitRate, previous.proteinHitRate, " pts", pct = true),
                improved = if (current.proteinHitRate != null && previous.proteinHitRate != null && current.proteinHitRate != previous.proteinHitRate) {
                    current.proteinHitRate > previous.proteinHitRate
                } else null
            ),
            ComparisonMetricRow(
                key = "targets",
                label = "Targets met",
                currentFormatted = fmtPct(current.targetRate),
                previousFormatted = fmtPct(previous.targetRate),
                deltaFormatted = fmtDelta(current.targetRate, previous.targetRate, " pts", pct = true),
                improved = if (current.targetRate != null && previous.targetRate != null && current.targetRate != previous.targetRate) {
                    current.targetRate > previous.targetRate
                } else null
            )
        )
    }

    /**
     * Rebuilds carb and fat targets around a reduced-day target kcal while holding
     * protein, fiber, sodium, and potassium invariant (domain_math_and_contracts.md §3).
     */
    fun proteinScorableOnPlan(plannedKcal: Double, proteinG: Double): Boolean {
        if (!plannedKcal.isFinite() || !proteinG.isFinite() || plannedKcal <= 0.0 || proteinG < 0.0) return false
        val needed = 4.0 * proteinG * (1.0 - BANDS.getValue("protein").pct)
        val allowed = plannedKcal * MAX_PROTEIN_SHARE
        return needed <= allowed
    }

    /**
     * Rebuilds carb and fat targets around a reduced-day target kcal while holding
     * protein, fiber, sodium, and potassium invariant (domain_math_and_contracts.md §3).
     * Returns null when the calorie budget cannot sustain protein + the 30g fat floor.
     */
    fun retargetForKcal(goals: InsightsTarget, newKcal: Double): InsightsTarget? {
        if (!newKcal.isFinite() || newKcal < MIN_PLANNED_KCAL || newKcal > MAX_AUTOMATED_KCAL) return null
        val targetKcal = (newKcal / 10.0).roundToInt() * 10.0
        val proteinKcal = 4.0 * goals.proteinG
        val minFatKcal = MIN_RETARGET_FAT_G * 9.0
        if (proteinKcal + minFatKcal > targetKcal) return null

        val remaining = targetKcal - proteinKcal
        val curCarbKcal = max(0.0, 4.0 * goals.carbsG)
        val curFatKcal = max(0.0, 9.0 * goals.fatG)
        val curCfTotal = curCarbKcal + curFatKcal
        val fatRatio = if (curCfTotal > 0.0) curFatKcal / curCfTotal else 0.35

        val rawFatKcal = max(minFatKcal, remaining * fatRatio)
        val fatG = (rawFatKcal / 9.0).roundToInt().toDouble().coerceAtLeast(MIN_RETARGET_FAT_G)
        val carbsG = (max(0.0, remaining - fatG * 9.0) / 4.0).roundToInt().toDouble()
        return goals.copy(kcal = targetKcal, carbsG = carbsG, fatG = fatG)
    }

    private const val MIN_PLANNED_KCAL = 200.0

    private fun countPartialDays(logged: List<InsightsDayRow>): Int {
        val nonPlanned = logged.filter { !it.declaredReduced && !it.isHonouredFast }
        if (nonPlanned.size < 5) return 0
        val med = median(nonPlanned.mapNotNull { it.kcal }) ?: return 0
        if (med <= 0.0) return 0
        val threshold = med * 0.4
        return nonPlanned.count { (it.kcal ?: 0.0) < threshold && it.itemCount <= 2 }
    }

    private fun classify(actual: Double, target: Double, band: Band): String {
        if (target <= 0.0 || !actual.isFinite()) return "skip"
        return when (band.dir) {
            "floor" -> if (actual >= target * (1.0 - band.pct)) "hit" else "under"
            "ceiling" -> if (actual <= target * (1.0 + band.pct)) "hit" else "over"
            else -> {
                val lo = target * (1.0 - band.pct)
                val hi = target * (1.0 + band.pct)
                when {
                    actual < lo -> "under"
                    actual > hi -> "over"
                    else -> "hit"
                }
            }
        }
    }
}
