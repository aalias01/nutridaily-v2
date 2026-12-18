package com.alvinalias.nutridaily.data.repository

import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.sync.CausalLedgerMaterializer
import com.alvinalias.nutridaily.domain.math.ComparisonMetricRow
import com.alvinalias.nutridaily.domain.math.InsightsAnalytics
import com.alvinalias.nutridaily.domain.math.InsightsDayInput
import com.alvinalias.nutridaily.domain.math.InsightsDayRow
import com.alvinalias.nutridaily.domain.math.InsightsRangeSummary
import com.alvinalias.nutridaily.domain.math.InsightsTarget
import com.alvinalias.nutridaily.domain.math.MacroSplitResult
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.math.NutritionScoreResult
import com.alvinalias.nutridaily.domain.math.TdeeEstimateResult
import com.alvinalias.nutridaily.domain.math.WeightRateResult
import com.alvinalias.nutridaily.domain.math.WeightTrendPoint
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InsightsSnapshot(
    val rangeDays: Int,
    val todayKey: String,
    val weightUnit: String,
    val rows: List<InsightsDayRow>,
    val intakeRollingMean: List<Double?>,
    val weightTrend: List<WeightTrendPoint>,
    val weightRate: WeightRateResult?,
    val tdeeEstimate: TdeeEstimateResult,
    val suggestView30d: Boolean,
    val tdee30dMarginKcal: Double?,
    val score: NutritionScoreResult,
    val macroSplit: MacroSplitResult,
    val summary: InsightsRangeSummary,
    val previousComparisonLabel: String,
    val comparisonRows: List<ComparisonMetricRow>,
    val hasAnyWeightData: Boolean,
    val hasAnyFoodData: Boolean,
    val phaseRevisionCount: Int
)

class InsightsRepository(
    private val db: NutriDailyDatabase
) {
    suspend fun loadInsights(
        userId: String,
        rangeDays: Int = 14,
        todayKey: String = TimeUtil.todayLocalDayKey(),
        weightUnit: String = "kg"
    ): InsightsSnapshot = withContext(Dispatchers.IO) {
        val safeRange = rangeDays.coerceIn(7, 90)
        // Fetch twice the range (plus at least 30 days for 14d -> 30d TDEE check) in 4 batch queries
        val historyDays = maxOf(safeRange * 2, 30)
        val allEvents = db.ledgerDao().getAllEventsForUser(userId)
        val eventsByDay = allEvents.groupBy { it.dayKey }
        val weightsByDay = db.weightDao().getWeightsForUser(userId).associateBy { it.dayKey }
        val goalsByDay = db.goalDao().getDayGoalsForUser(userId).associateBy { it.dayKey }
        val targets = db.targetDao().getTargetsForUser(userId)
            .sortedWith(compareByDescending<PhaseTargetEntity> { it.effectiveFromDay }.thenByDescending { it.createdAt })

        fun buildInputForDay(dayKey: String): InsightsDayInput {
            val dayEvents = eventsByDay[dayKey].orEmpty()
            val entries = if (dayEvents.isEmpty()) emptyList() else CausalLedgerMaterializer.materializeEntries(dayEvents)
            val goalEntity = goalsByDay[dayKey]
            val targetEntity = targets.firstOrNull { it.effectiveFromDay <= dayKey }
            val fallbackTarget = targetEntity?.toInsightsTarget() ?: InsightsTarget()

            val addSnapshots = dayEvents.filter { it.op == "add" }.map { evt ->
                NutritionMath.AddEventSnapshot(
                    eventId = evt.eventId,
                    writerId = evt.writerId,
                    createdAt = evt.createdAt,
                    targetId = evt.targetId,
                    baseKcalSnapshot = evt.baseKcalSnapshot
                )
            }
            val (baselineKcal, baselineTargetId) = NutritionMath.resolveDayBaselineTarget(
                allAddEventsForDay = addSnapshots,
                defaultPhaseTargetKcal = fallbackTarget.kcal,
                defaultPhaseTargetId = targetEntity?.id
            )

            return InsightsDayInput(
                dayKey = dayKey,
                entries = entries,
                phaseTarget = fallbackTarget,
                baselineTargetKcal = baselineKcal,
                baselineTargetId = baselineTargetId,
                overrideTargetKcal = goalEntity?.targetKcal,
                declaredFast = goalEntity?.intent == "fast",
                declaredReduced = goalEntity?.intent == "reduced",
                userIncomplete = goalEntity?.incomplete == true,
                incompleteOverrideInclude = goalEntity?.incompleteOverride == "include",
                weightKg = weightsByDay[dayKey]?.weightKg
            )
        }

        val oldestNeededDay = TimeUtil.addDays(todayKey, -(historyDays - 1).toLong())
        val allHistoryKeys = buildDayKeys(oldestNeededDay, historyDays)
        val allInputs = allHistoryKeys.map(::buildInputForDay)

        val allRows = InsightsAnalytics.buildDayRows(allInputs, todayKey)
        val currentRows = allRows.takeLast(safeRange)
        val prevRows = allRows.dropLast(safeRange).takeLast(safeRange)

        val intakeRollingMean = InsightsAnalytics.rollingMean(
            values = currentRows.map { it.kcal },
            window = 7,
            minPoints = 3
        )
        val weightTrend = InsightsAnalytics.trendWeight(currentRows, halfLifeDays = 7.0)
        val weightRate = InsightsAnalytics.weightRate(weightTrend)

        val tdee = InsightsAnalytics.estimateTdee(currentRows, excludeDay = todayKey)
        val rows30d = allRows.takeLast(30)
        val tdee30d = if (safeRange == 14) {
            InsightsAnalytics.estimateTdee(rows30d, excludeDay = todayKey)
        } else null
        val suggestView30d = safeRange == 14 && InsightsAnalytics.longerTdeeWindowStronger(tdee, tdee30d)

        val score = InsightsAnalytics.nutritionScore(currentRows, todayKey = todayKey)
        val macroSplit = InsightsAnalytics.macroSplit(currentRows)
        val currentSummary = InsightsAnalytics.summarizeRange("${safeRange}d", currentRows, todayKey = todayKey)

        // Compare against prior Phase revision if >= 2 targets exist and cover past days; otherwise prior window
        val (prevLabel, prevSummary) = buildPreviousSummary(
            targets = targets,
            allInputsBuilder = { startDay, count ->
                buildDayKeys(startDay, count).map { day ->
                    allInputs.firstOrNull { it.dayKey == day } ?: buildInputForDay(day)
                }
            },
            prevRows = prevRows,
            safeRange = safeRange,
            todayKey = todayKey
        )

        val comparisonRows = InsightsAnalytics.compareSummaries(currentSummary, prevSummary, weightUnit = weightUnit)

        InsightsSnapshot(
            rangeDays = safeRange,
            todayKey = todayKey,
            weightUnit = weightUnit,
            rows = currentRows,
            intakeRollingMean = intakeRollingMean,
            weightTrend = weightTrend,
            weightRate = weightRate,
            tdeeEstimate = tdee,
            suggestView30d = suggestView30d,
            tdee30dMarginKcal = tdee30d?.marginKcal,
            score = score,
            macroSplit = macroSplit,
            summary = currentSummary,
            previousComparisonLabel = prevLabel,
            comparisonRows = comparisonRows,
            hasAnyWeightData = weightTrend.any { it.rawKg != null },
            hasAnyFoodData = currentRows.any { it.logged },
            phaseRevisionCount = targets.size
        )
    }

    private fun buildPreviousSummary(
        targets: List<PhaseTargetEntity>,
        allInputsBuilder: (String, Int) -> List<InsightsDayInput>,
        prevRows: List<InsightsDayRow>,
        safeRange: Int,
        todayKey: String
    ): Pair<String, InsightsRangeSummary> {
        val distinctRevisions = targets.distinctBy { it.effectiveFromDay }
        if (distinctRevisions.size >= 2) {
            val latestTarget = distinctRevisions[0]
            val prevTarget = distinctRevisions[1]
            val endExclusive = latestTarget.effectiveFromDay
            val span = TimeUtil.daysBetween(prevTarget.effectiveFromDay, endExclusive).coerceIn(1, 90)
            val start = TimeUtil.addDays(endExclusive, -span.toLong())
            if (start < todayKey && span >= 3) {
                val prevPhaseRows = InsightsAnalytics.buildDayRows(allInputsBuilder(start, span), todayKey)
                return "Prior phase (${span}d)" to InsightsAnalytics.summarizeRange("Prior phase", prevPhaseRows, todayKey)
            }
        }
        return "Prior ${safeRange}d" to InsightsAnalytics.summarizeRange("Prior ${safeRange}d", prevRows, todayKey)
    }

    private fun buildDayKeys(startDayKey: String, count: Int): List<String> {
        return (0 until count).map { offset -> TimeUtil.addDays(startDayKey, offset.toLong()) }
    }

    private fun PhaseTargetEntity.toInsightsTarget(): InsightsTarget {
        return InsightsTarget(
            kcal = kcal,
            proteinG = proteinG,
            carbsG = carbsG,
            fatG = fatG,
            fiberG = fiberG,
            sodiumMg = sodiumMg,
            potassiumMg = potassiumMg,
            naKRatio = naKRatio ?: 1.0
        )
    }
}
