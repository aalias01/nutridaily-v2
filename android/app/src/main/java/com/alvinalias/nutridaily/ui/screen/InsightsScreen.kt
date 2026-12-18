package com.alvinalias.nutridaily.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alvinalias.nutridaily.data.repository.InsightsSnapshot
import com.alvinalias.nutridaily.domain.math.InsightsAnalytics
import com.alvinalias.nutridaily.domain.math.NutritionScoreResult
import com.alvinalias.nutridaily.domain.math.TdeeEstimateResult
import com.alvinalias.nutridaily.domain.math.WeightRateResult
import com.alvinalias.nutridaily.domain.math.WeightTrendPoint
import com.alvinalias.nutridaily.ui.theme.NutriColors
import com.alvinalias.nutridaily.ui.viewmodel.InsightsViewModel
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text("Insights & Analytics", fontWeight = FontWeight.Bold) }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (uiState.isLoading && uiState.snapshot == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                val snapshot = uiState.snapshot
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(7, 14, 30, 90).forEach { range ->
                                FilterChip(
                                    selected = uiState.selectedRangeDays == range,
                                    onClick = { viewModel.selectRange(range) },
                                    label = { Text("${range}d") }
                                )
                            }
                        }
                    }

                    uiState.errorMessage?.let { err ->
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = err,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (snapshot != null) {
                        if (!snapshot.hasAnyFoodData || snapshot.score.score == null || snapshot.tdeeEstimate.tdee == null) {
                            item {
                                InsightsUnlockProgressCard(snapshot = snapshot)
                            }
                        }

                        item {
                            ScoreHeadlineCard(
                                score = snapshot.score,
                                rangeDays = snapshot.rangeDays
                            )
                        }

                        if (snapshot.hasAnyFoodData) {
                            item {
                                IntakeChartAndMacrosCard(snapshot = snapshot)
                            }
                        }

                        // Weight chart renders whenever weigh-ins exist, even if food logs are empty
                        if (snapshot.hasAnyWeightData) {
                            item {
                                WeightTrendCard(
                                    trend = snapshot.weightTrend,
                                    rate = snapshot.weightRate,
                                    weightUnit = snapshot.weightUnit
                                )
                            }
                        }

                        item {
                            AdaptiveTdeeCard(
                                tdee = snapshot.tdeeEstimate,
                                weightUnit = snapshot.weightUnit,
                                suggestView30d = snapshot.suggestView30d,
                                onView30d = { viewModel.selectRange(30) }
                            )
                        }

                        item {
                            MineralAnalyticsCard(snapshot = snapshot)
                        }

                        item {
                            PhaseComparisonCard(snapshot = snapshot)
                        }

                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightsUnlockProgressCard(snapshot: InsightsSnapshot) {
    val scoreReady = snapshot.score.score != null
    val tdeeReady = snapshot.tdeeEstimate.tdee != null
    val loggedDays = snapshot.summary.loggedDays
    val tdeeDays = snapshot.tdeeEstimate.loggedDays
    val weighIns = snapshot.tdeeEstimate.weighIns
    val spanDays = snapshot.tdeeEstimate.spanDays

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Getting Started: Unlock Milestones",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            UnlockMilestoneRow(
                done = scoreReady,
                text = "Nutrition Score & Habit Gap: 3+ logged days (${loggedDays}/3d)"
            )
            UnlockMilestoneRow(
                done = tdeeReady,
                text = "Adaptive TDEE: 7+ logged days (${tdeeDays}/7d) & 3+ weigh-ins (${weighIns}/3) over 10+ days (${spanDays}d span)"
            )
        }
    }
}

@Composable
private fun UnlockMilestoneRow(done: Boolean, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

@Composable
private fun ScoreHeadlineCard(
    score: NutritionScoreResult,
    rangeDays: Int
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Nutrition Score ($rangeDays days)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val consPct = (score.consistencyRate * 100).roundToInt()
                    val tgtPct = score.targetRate?.let { "${(it * 100).roundToInt()}%" } ?: "—"
                    Text(
                        text = "Consistency $consPct% · Target fit $tgtPct",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = score.score?.toString() ?: "—",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = score.grade,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Logged ${score.consistency.accountedDays}/${score.consistency.totalScoredDays}d",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Streak ${score.consistency.currentStreak}d (Best ${score.consistency.longestStreak}d)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            score.nutrients.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val suffix = if (row.n < InsightsAnalytics.MIN_SCORED_DAYS) " (<3d, unscored)" else ""
                        Text(
                            text = "${row.label} (${(row.weight * 100).roundToInt()}%)$suffix",
                            style = MaterialTheme.typography.labelMedium
                        )
                        val hrPct = row.hitRate?.let { "${(it * 100).roundToInt()}%" } ?: "—"
                        Text(
                            text = "${row.hit}/${row.n} ($hrPct)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (row.hitRate ?: 0.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }

            score.biggestGap?.let { gap ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Biggest opportunity: ${gap.label} (${gap.hit}/${gap.n} days in target band)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IntakeChartAndMacrosCard(snapshot: InsightsSnapshot) {
    val rows = snapshot.rows
    val rolling = snapshot.intakeRollingMean
    val barColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val meanColor = MaterialTheme.colorScheme.primary
    val goalColor = MaterialTheme.colorScheme.tertiary

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Intake & 7d Rolling Mean", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = snapshot.summary.kcalAvg?.let { "${it.roundToInt()} avg kcal" } ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val maxKcal = max(
                2200.0,
                max(
                    rows.mapNotNull { it.kcal }.maxOrNull() ?: 2000.0,
                    rows.maxOfOrNull { it.effectiveGoalKcal } ?: 2000.0
                )
            ) * 1.08

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val n = rows.size
                if (n == 0) return@Canvas
                val slotWidth = size.width / n
                val barW = max(2f, slotWidth * 0.6f)

                val latestGoal = rows.lastOrNull { it.target.kcal > 0.0 }?.target?.kcal
                if (latestGoal != null) {
                    val goalY = size.height - (latestGoal / maxKcal).toFloat().coerceIn(0f, 1f) * size.height
                    drawLine(
                        color = goalColor.copy(alpha = 0.6f),
                        start = Offset(0f, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = 2f
                    )
                }

                rows.forEachIndexed { idx, row ->
                    val kcal = row.kcal
                    if (kcal != null && !row.excluded) {
                        val barH = ((kcal / maxKcal).toFloat().coerceIn(0f, 1f)) * size.height
                        val left = idx * slotWidth + (slotWidth - barW) / 2f
                        drawRect(
                            color = barColor,
                            topLeft = Offset(left, size.height - barH),
                            size = Size(barW, barH)
                        )
                    }
                }

                val path = Path()
                var started = false
                rolling.forEachIndexed { idx, meanVal ->
                    if (meanVal != null) {
                        val x = idx * slotWidth + slotWidth / 2f
                        val y = size.height - ((meanVal / maxKcal).toFloat().coerceIn(0f, 1f)) * size.height
                        if (!started) {
                            path.moveTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                }
                if (started) {
                    drawPath(
                        path = path,
                        color = meanColor,
                        style = Stroke(width = 5f, cap = StrokeCap.Round)
                    )
                }
            }

            val split = snapshot.macroSplit
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Protein: ${split.proteinGPerDay?.roundToInt() ?: "—"}g (${split.proteinPct?.roundToInt() ?: "—"}%)",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Carbs: ${split.carbsGPerDay?.roundToInt() ?: "—"}g (${split.carbsPct?.roundToInt() ?: "—"}%)",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Fat: ${split.fatGPerDay?.roundToInt() ?: "—"}g (${split.fatPct?.roundToInt() ?: "—"}%)",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun WeightTrendCard(
    trend: List<WeightTrendPoint>,
    rate: WeightRateResult?,
    weightUnit: String
) {
    val isLbs = weightUnit == "lbs"
    val unitSuffix = if (isLbs) "lbs" else "kg"
    fun disp(kg: Double): Double = if (isLbs) kg * InsightsAnalytics.LBS_PER_KG else kg

    val latestTrend = trend.lastOrNull { it.trendKg != null }?.trendKg
    val dotColor = MaterialTheme.colorScheme.secondary
    val lineColor = MaterialTheme.colorScheme.primary

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Body Weight EMA Trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val rateTxt = rate?.let { r ->
                        val weekly = disp(r.kgPerWeek)
                        val sign = if (weekly > 0.0) "+" else ""
                        String.format(Locale.US, "%s%.2f %s/wk (%d weigh-ins)", sign, weekly, unitSuffix, r.n)
                    } ?: "Need 2+ weigh-ins for weekly rate"
                    Text(rateTxt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = latestTrend?.let { String.format(Locale.US, "%.1f %s", disp(it), unitSuffix) } ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val allVals = (trend.mapNotNull { it.rawKg } + trend.mapNotNull { it.trendKg }).map { disp(it) }
            if (allVals.isNotEmpty()) {
                val minVal = (allVals.minOrNull() ?: 0.0) - 0.5
                val maxVal = max(minVal + 1.0, (allVals.maxOrNull() ?: 1.0) + 0.5)
                val span = maxVal - minVal

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                ) {
                    val n = trend.size
                    if (n == 0) return@Canvas
                    val stepX = if (n > 1) size.width / (n - 1) else size.width / 2f

                    val emaPath = Path()
                    var started = false
                    trend.forEachIndexed { idx, pt ->
                        val x = if (n > 1) idx * stepX else size.width / 2f
                        pt.trendKg?.let { tKg ->
                            val y = size.height - (((disp(tKg) - minVal) / span).toFloat().coerceIn(0f, 1f)) * size.height
                            if (!started) {
                                emaPath.moveTo(x, y)
                                started = true
                            } else {
                                emaPath.lineTo(x, y)
                            }
                        }
                        pt.rawKg?.let { rKg ->
                            val y = size.height - (((disp(rKg) - minVal) / span).toFloat().coerceIn(0f, 1f)) * size.height
                            drawCircle(
                                color = dotColor.copy(alpha = 0.7f),
                                radius = 6f,
                                center = Offset(x, y)
                            )
                        }
                    }
                    if (started) {
                        drawPath(
                            path = emaPath,
                            color = lineColor,
                            style = Stroke(width = 5f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveTdeeCard(
    tdee: TdeeEstimateResult,
    weightUnit: String,
    suggestView30d: Boolean,
    onView30d: () -> Unit
) {
    val isLbs = weightUnit == "lbs"
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Adaptive TDEE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (tdee.confidence) {
                        "high" -> MaterialTheme.colorScheme.primaryContainer
                        "medium" -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surface
                    }
                ) {
                    Text(
                        text = "Confidence: ${tdee.confidence}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (tdee.tdee == null) {
                Text(
                    text = tdee.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "${tdee.tdee.roundToInt()} kcal / day",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                val low = tdee.intervalLow?.roundToInt() ?: 0
                val high = tdee.intervalHigh?.roundToInt() ?: 0
                val margin = tdee.marginKcal?.roundToInt() ?: 0
                Text(
                    text = "95% range: $low–$high kcal (±$margin) · ${tdee.loggedDays} logged d, ${tdee.weighIns} weigh-ins",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Separate estimate visibility from actionable gate (domain_math_and_contracts.md §3)
                if (tdee.actionable) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val gentleRate = if (isLbs) -0.5 / InsightsAnalytics.LBS_PER_KG else -0.25
                    val steadyRate = if (isLbs) -1.0 / InsightsAnalytics.LBS_PER_KG else -0.5
                    val gentleLabel = if (isLbs) "Lose 0.5 lbs/wk" else "Lose 0.25 kg/wk"
                    val steadyLabel = if (isLbs) "Lose 1.0 lb/wk" else "Lose 0.5 kg/wk"

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Actionable Calorie Prescriptions:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text("· Maintain: ~${tdee.tdee.roundToInt()} kcal/day", style = MaterialTheme.typography.bodySmall)
                            InsightsAnalytics.intakeForRate(tdee, gentleRate)?.let { target ->
                                Text("· $gentleLabel: ~${target.roundToInt()} kcal/day", style = MaterialTheme.typography.bodySmall)
                            }
                            InsightsAnalytics.intakeForRate(tdee, steadyRate)?.let { target ->
                                Text("· $steadyLabel: ~${target.roundToInt()} kcal/day", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Calorie targets paused until data tightens: ${tdee.actionReason}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (suggestView30d) {
                    Button(
                        onClick = onView30d,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("View 30 d (narrower TDEE band)")
                    }
                }
            }
        }
    }
}

@Composable
private fun MineralAnalyticsCard(snapshot: InsightsSnapshot) {
    val coveredDays = snapshot.rows.count { it.jointCovered && !it.excluded }
    val naAvg = snapshot.summary.sodiumAvg
    val kAvg = snapshot.summary.potassiumAvg
    val nakAvg = snapshot.summary.naKRatioAvg

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sodium, Potassium & Molar Na:K Ratio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Avg Sodium: ${naAvg?.roundToInt()?.let { "$it mg" } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Avg Potassium: ${kAvg?.roundToInt()?.let { "$it mg" } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
            }
            val ratioColor = when {
                nakAvg == null -> MaterialTheme.colorScheme.onSurfaceVariant
                nakAvg <= 1.0 -> NutriColors.okColor()
                else -> NutriColors.alertColor()
            }
            Text(
                text = "Mean Paired Molar Na:K: ${nakAvg?.let { String.format(Locale.US, "%.2f", it) } ?: "—"} (target <= 1.0)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = ratioColor
            )
            Text(
                text = if (coveredDays > 0) {
                    "$coveredDays day(s) met the 80%+ paired coverage gate; lower-coverage days excluded from mineral scoring."
                } else {
                    "Requires 80%+ paired sodium & potassium coverage on a logged day to compute Na:K honestly."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PhaseComparisonCard(snapshot: InsightsSnapshot) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Phase & Window Comparison (${snapshot.summary.label} vs ${snapshot.previousComparisonLabel})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Metric", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.4f))
                Text(snapshot.summary.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                Text("Prior", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                Text("Delta", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
            }
            snapshot.comparisonRows.forEach { r ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(r.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.4f))
                    Text(r.currentFormatted, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                    Text(r.previousFormatted, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                    val deltaColor = when (r.improved) {
                        true -> NutriColors.okColor()
                        false -> NutriColors.alertColor()
                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(r.deltaFormatted, style = MaterialTheme.typography.bodySmall, color = deltaColor, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                }
            }
        }
    }
}
