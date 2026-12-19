package com.alvinalias.nutridaily.domain.math

import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DaySummary
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

object NutritionMath {
    const val NA_MOLAR_MASS = 22.99
    const val K_MOLAR_MASS = 39.10
    const val NAK_MIN_COVERAGE = 0.8
    const val AUTO_INCOMPLETE_RATIO = 0.5

    fun calculateNaKRatio(pairedSodiumMg: Double, pairedPotassiumMg: Double): Double? {
        if (pairedPotassiumMg <= 0.0) return null
        val naMoles = pairedSodiumMg / NA_MOLAR_MASS
        val kMoles = pairedPotassiumMg / K_MOLAR_MASS
        return naMoles / kMoles
    }

    /**
     * Converts nutrition totals for a finished batch or label serving weight (in grams) to Per 100g.
     * Unknown nutrients remain null (never coerced to 0).
     */
    fun per100FromBatchTotals(
        weightGrams: Double,
        kcal: Double,
        proteinG: Double? = null,
        carbsG: Double? = null,
        fatG: Double? = null,
        fiberG: Double? = null,
        sodiumMg: Double? = null,
        potassiumMg: Double? = null
    ): Per100? {
        if (weightGrams <= 0.0 || kcal < 0.0) return null
        val factor = 100.0 / weightGrams
        fun scale(v: Double?): Double? = v?.let { ((it * factor) * 100.0).roundToInt() / 100.0 }
        return Per100(
            kcal = ((kcal * factor) * 100.0).roundToInt() / 100.0,
            proteinG = scale(proteinG),
            carbsG = scale(carbsG),
            fatG = scale(fatG),
            fiberG = scale(fiberG),
            sodiumMg = scale(sodiumMg),
            potassiumMg = scale(potassiumMg)
        )
    }

    /**
     * Returns an informal warning if Atwater macros (4P + 4C + 9F) diverge from kcal by > 15%.
     */
    fun atwaterMismatchWarning(
        kcal: Double,
        proteinG: Double?,
        carbsG: Double?,
        fatG: Double?
    ): String? {
        if (proteinG == null || carbsG == null || fatG == null || kcal <= 20.0) return null
        val atwater = 4.0 * proteinG + 4.0 * carbsG + 9.0 * fatG
        val relDiff = abs(atwater - kcal) / kcal
        return if (relDiff > 0.15) {
            "Check numbers: 4P+4C+9F = ${atwater.roundToInt()} kcal vs ${kcal.roundToInt()} kcal"
        } else null
    }

    fun calculateCoverage(
        entries: List<DiaryEntry>,
        predicate: (FoodSnapshot) -> Boolean
    ): Double = calculateEntryCoverage(entries) { predicate(it.foodSnapshot) }

    fun calculateEntryCoverage(
        entries: List<DiaryEntry>,
        predicate: (DiaryEntry) -> Boolean
    ): Double {
        if (entries.isEmpty()) return 1.0
        val totalKcal = entries.sumOf { it.foodSnapshot.kcal }
        val coveredKcal = entries.filter { predicate(it) }.sumOf { it.foodSnapshot.kcal }
        val calorieShare = if (totalKcal > 0.0) coveredKcal / totalKcal else 1.0

        val totalItems = entries.size.toDouble()
        val coveredItems = entries.count { predicate(it) }.toDouble()
        val itemShare = coveredItems / totalItems

        return min(calorieShare, itemShare)
    }

    fun calculateDaySummary(
        dayKey: String,
        entries: List<DiaryEntry>,
        resolvedTargetKcal: Double,
        resolvedTargetId: String?,
        isPastDay: Boolean = false,
        declaredFast: Boolean = false,
        declaredReduced: Boolean = false,
        isIncompleteOverride: Boolean = false,
        isUserIncomplete: Boolean = false
    ): DaySummary {
        val totalKcal = entries.sumOf { it.foodSnapshot.kcal }
        val totalProteinG = entries.mapNotNull { it.foodSnapshot.proteinG }.sum()
        val totalCarbsG = entries.mapNotNull { it.foodSnapshot.carbsG }.sum()
        val totalFatG = entries.mapNotNull { it.foodSnapshot.fatG }.sum()
        val totalFiberG = entries.mapNotNull { it.foodSnapshot.fiberG }.sum()
        val totalSodiumMg = entries.mapNotNull { it.foodSnapshot.sodiumMg }.sum()
        val totalPotassiumMg = entries.mapNotNull { it.foodSnapshot.potassiumMg }.sum()

        val pairedEntries = entries.filter { it.foodSnapshot.sodiumMg != null && it.foodSnapshot.potassiumMg != null }
        val pairedSodiumMg = pairedEntries.sumOf { it.foodSnapshot.sodiumMg!! }
        val pairedPotassiumMg = pairedEntries.sumOf { it.foodSnapshot.potassiumMg!! }
        val naKRatio = calculateNaKRatio(pairedSodiumMg, pairedPotassiumMg)

        // Coverages (honor source == "quick" as never macro-known)
        val macroCoverage = calculateEntryCoverage(entries) {
            it.foodSnapshot.isMacroKnown(isQuick = it.source == "quick")
        }
        val naCoverage = calculateCoverage(entries) { it.sodiumMg != null }
        val kCoverage = calculateCoverage(entries) { it.potassiumMg != null }
        val naKCoverage = calculateCoverage(entries) { it.sodiumMg != null && it.potassiumMg != null }

        // Day Status Determination (Precedence: INCOMPLETE > FAST > REDUCED > NORMAL)
        val autoIncomplete = isPastDay && !declaredFast && !isIncompleteOverride &&
            (resolvedTargetKcal > 0.0 && totalKcal < AUTO_INCOMPLETE_RATIO * resolvedTargetKcal)

        val status = when {
            isUserIncomplete || autoIncomplete -> DayStatus.INCOMPLETE
            declaredFast -> DayStatus.FAST
            declaredReduced -> DayStatus.REDUCED
            else -> DayStatus.NORMAL
        }

        return DaySummary(
            dayKey = dayKey,
            totalKcal = totalKcal,
            totalProteinG = totalProteinG,
            totalCarbsG = totalCarbsG,
            totalFatG = totalFatG,
            totalFiberG = totalFiberG,
            totalSodiumMg = totalSodiumMg,
            totalPotassiumMg = totalPotassiumMg,
            pairedSodiumMg = pairedSodiumMg,
            pairedPotassiumMg = pairedPotassiumMg,
            naKRatio = naKRatio,
            macroCoverage = macroCoverage,
            naCoverage = naCoverage,
            kCoverage = kCoverage,
            naKCoverage = naKCoverage,
            status = status,
            resolvedTargetKcal = resolvedTargetKcal,
            resolvedTargetId = resolvedTargetId
        )
    }

    /**
     * Deterministic Baseline Target Tie-Breaker (Scenario 4):
     * Resolves baseline target to the EARLIEST `add` event (even if later removed)
     * ordered by (created_at ASC, writer_id ASC, event_id ASC).
     */
    fun resolveDayBaselineTarget(
        allAddEventsForDay: List<AddEventSnapshot>,
        defaultPhaseTargetKcal: Double,
        defaultPhaseTargetId: String?
    ): Pair<Double, String?> {
        val earliestAdd = allAddEventsForDay.minWithOrNull(
            compareBy<AddEventSnapshot> { it.createdAt }
                .thenBy { it.writerId }
                .thenBy { it.eventId }
        )
        return if (earliestAdd != null && earliestAdd.baseKcalSnapshot != null) {
            Pair(earliestAdd.baseKcalSnapshot, earliestAdd.targetId)
        } else {
            Pair(defaultPhaseTargetKcal, defaultPhaseTargetId)
        }
    }

    data class AddEventSnapshot(
        val eventId: String,
        val writerId: String,
        val createdAt: String,
        val targetId: String?,
        val baseKcalSnapshot: Double?
    )

    enum class HudBandState { OK, NEAR, OVER }

    enum class TrackedNutrient(val label: String, val unit: String) {
        CALORIES("Calories", "kcal"),
        PROTEIN("Protein", "g"),
        CARBS("Carbs", "g"),
        FAT("Fat", "g"),
        FIBER("Fiber", "g"),
        SODIUM("Sodium", "mg"),
        POTASSIUM("Potassium", "mg"),
        IRON("Iron", "mg"),
        MAGNESIUM("Magnesium", "mg"),
        COPPER("Copper", "mg"),
        ZINC("Zinc", "mg"),
        VITAMIN_B12("Vitamin B12", "mcg"),
        VITAMIN_D("Vitamin D", "IU")
    }

    data class NutrientContributor(
        val entryId: String,
        val name: String,
        val meal: String,
        val amount: Double,
        val sharePct: Double
    )

    fun hudBandState(
        actual: Double,
        target: Double,
        dir: String, // "floor" | "range" | "ceiling"
        bandPct: Double
    ): HudBandState {
        if (target <= 0.0 || !actual.isFinite()) return HudBandState.OK
        if (dir == "floor") {
            return if (actual >= target * 0.90) HudBandState.OK else HudBandState.NEAR
        }
        if (actual <= target) return HudBandState.OK
        return if (actual <= target * (1.0 + bandPct)) HudBandState.NEAR else HudBandState.OVER
    }

    fun topNutrientContributors(
        entries: List<DiaryEntry>,
        nutrient: TrackedNutrient
    ): List<NutrientContributor> {
        val pairs = entries.mapNotNull { entry ->
            val raw = when (nutrient) {
                TrackedNutrient.CALORIES -> entry.foodSnapshot.kcal
                TrackedNutrient.PROTEIN -> entry.foodSnapshot.proteinG
                TrackedNutrient.CARBS -> entry.foodSnapshot.carbsG
                TrackedNutrient.FAT -> entry.foodSnapshot.fatG
                TrackedNutrient.FIBER -> entry.foodSnapshot.fiberG
                TrackedNutrient.SODIUM -> entry.foodSnapshot.sodiumMg
                TrackedNutrient.POTASSIUM -> entry.foodSnapshot.potassiumMg
                TrackedNutrient.IRON -> entry.foodSnapshot.ironMg
                TrackedNutrient.MAGNESIUM -> entry.foodSnapshot.magnesiumMg
                TrackedNutrient.COPPER -> entry.foodSnapshot.copperMg
                TrackedNutrient.ZINC -> entry.foodSnapshot.zincMg
                TrackedNutrient.VITAMIN_B12 -> entry.foodSnapshot.vitaminB12Mcg
                TrackedNutrient.VITAMIN_D -> entry.foodSnapshot.vitaminDIu
            }
            if (raw != null && raw > 0.0) entry to raw else null
        }
        val total = pairs.sumOf { it.second }
        if (total <= 0.0) return emptyList()
        return pairs
            .sortedByDescending { it.second }
            .map { (entry, amount) ->
                NutrientContributor(
                    entryId = entry.entryId,
                    name = entry.foodSnapshot.name,
                    meal = entry.meal,
                    amount = amount,
                    sharePct = (amount / total) * 100.0
                )
            }
    }
}
