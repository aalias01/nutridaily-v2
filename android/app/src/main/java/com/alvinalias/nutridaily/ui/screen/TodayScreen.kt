package com.alvinalias.nutridaily.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.domain.math.InsightsAnalytics
import com.alvinalias.nutridaily.domain.math.InsightsTarget
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DaySummary
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import com.alvinalias.nutridaily.ui.theme.NutriColors
import com.alvinalias.nutridaily.ui.viewmodel.TodayViewModel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun formatCleanDecimal(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onNavigateToLogger: () -> Unit,
    onNavigateToMyFoods: () -> Unit = {},
    onAddToMeal: (String) -> Unit = { _ -> onNavigateToMyFoods() },
    onSendToAiForMeal: (meal: String, query: String) -> Unit = { _, _ -> onNavigateToLogger() }
) {
    val uiState by viewModel.uiState.collectAsState()
    var showWeightDialog by remember { mutableStateOf(false) }
    var loggingStapleFood by remember { mutableStateOf<FoodItem?>(null) }
    var quickAddMeal by remember { mutableStateOf<String?>(null) }
    var showDayStatusDialog by remember { mutableStateOf(false) }
    var showPhaseTargetDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<DiaryEntry?>(null) }
    var inspectingNutrient by remember { mutableStateOf<NutritionMath.TrackedNutrient?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.refreshStaples()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = { viewModel.selectPreviousDay() }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Day")
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !uiState.isToday) { viewModel.selectToday() }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (uiState.isToday) "Today (${uiState.selectedDayKey})" else uiState.selectedDayKey,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (!uiState.isToday) {
                                Text(
                                    text = "Tap for Today",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.selectNextDay() }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next Day")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showPhaseTargetDialog = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "Phase Targets")
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    uiState.daySummary?.let { summary ->
                        val isEmptyFast = summary.status == DayStatus.FAST && uiState.activeEntries.isEmpty()

                        // 1. Day Status & Coexistence Banner
                        item {
                            DayStatusHeaderCard(
                                summary = summary,
                                dayGoal = uiState.dayGoal,
                                onEditStatus = { showDayStatusDialog = true },
                                onIncludeInAverages = { viewModel.setDayIncomplete(incomplete = false, overrideInclude = true) }
                            )
                        }

                        // 2. Daily Calories Ring & 2x2 Macro Progress HUD (Option C Hybrid)
                        item {
                            DailyCalorieCard(
                                summary = summary,
                                entries = uiState.activeEntries,
                                dayGoal = uiState.dayGoal,
                                phaseTarget = uiState.phaseTarget,
                                isEmptyFast = isEmptyFast,
                                onInspectNutrient = { inspectingNutrient = it }
                            )
                        }

                        // 3. Weight Entry
                        item {
                            WeightChip(
                                weightKg = uiState.weightKg,
                                modifier = Modifier.fillMaxWidth(),
                                weightUnit = uiState.weightUnit,
                                onClick = { showWeightDialog = true }
                            )
                        }

                        // 4. Collapsible Advanced Tracking (Sodium, Potassium & Na:K Ratio)
                        item {
                            MicronutrientRatioCard(
                                summary = summary,
                                entries = uiState.activeEntries,
                                phaseTarget = uiState.phaseTarget,
                                isEmptyFast = isEmptyFast,
                                onInspectNutrient = { inspectingNutrient = it }
                            )
                        }

                        // 5. Meals Grouping (Breakfast, Lunch, Dinner, Snack)
                        val meals = listOf("breakfast", "lunch", "dinner", "snack")
                        for (meal in meals) {
                            val mealEntries = uiState.activeEntries.filter { it.meal.lowercase() == meal }
                            item {
                                MealSectionCard(
                                    mealName = meal.capitalizeFirstLetter(),
                                    entries = mealEntries,
                                    onAddFood = { quickAddMeal = meal },
                                    onEditEntry = { editingEntry = it },
                                    onDeleteEntry = { entry ->
                                        viewModel.deleteEntry(entry)
                                        coroutineScope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            val result = snackbarHostState.showSnackbar(
                                                message = "Removed ${entry.foodSnapshot.name}",
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Short
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                viewModel.restoreEntry(entry)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        inspectingNutrient?.let { nutrient ->
            NutrientContributorsDialog(
                nutrient = nutrient,
                contributors = NutritionMath.topNutrientContributors(uiState.activeEntries, nutrient),
                onDismiss = { inspectingNutrient = null }
            )
        }

        if (showWeightDialog) {
            WeightEntryDialog(
                currentWeightKg = uiState.weightKg,
                currentUnit = uiState.weightUnit,
                onUnitChanged = { viewModel.setWeightUnit(it) },
                onDismiss = { showWeightDialog = false },
                onConfirm = { weightKg ->
                    viewModel.recordWeight(weightKg)
                    showWeightDialog = false
                }
            )
        }

        loggingStapleFood?.let { staple ->
            LogFoodQuantityDialog(
                food = staple,
                onDismiss = { loggingStapleFood = null },
                onConfirm = { grams, meal ->
                    viewModel.logFoodItem(staple, grams, meal)
                    loggingStapleFood = null
                }
            )
        }

        quickAddMeal?.let { meal ->
            QuickMealAddDialog(
                meal = meal,
                loggableFoods = uiState.loggableFoods,
                currentUserId = uiState.currentUserId,
                onDismiss = { quickAddMeal = null },
                onBrowseMyFoods = {
                    val target = meal
                    quickAddMeal = null
                    onAddToMeal(target)
                },
                onLogItems = { items ->
                    viewModel.logMultipleFoodItems(items, meal)
                    quickAddMeal = null
                },
                onSendToAi = { query ->
                    val target = meal
                    quickAddMeal = null
                    onSendToAiForMeal(target, query)
                }
            )
        }

        if (showDayStatusDialog) {
            DayStatusDialog(
                dayGoal = uiState.dayGoal,
                defaultTargetKcal = uiState.phaseTarget?.kcal ?: 2000.0,
                onDismiss = { showDayStatusDialog = false },
                onSetReduced = { targetKcal ->
                    viewModel.setCaloriePlan("reduced", targetKcal)
                    showDayStatusDialog = false
                },
                onSetFast = {
                    viewModel.setCaloriePlan("fast", 0.0)
                    showDayStatusDialog = false
                },
                onClearPlan = {
                    viewModel.clearCaloriePlan()
                    showDayStatusDialog = false
                },
                onSetIncomplete = { incomplete ->
                    viewModel.setDayIncomplete(incomplete = incomplete, overrideInclude = !incomplete)
                    showDayStatusDialog = false
                }
            )
        }

        if (showPhaseTargetDialog) {
            PhaseTargetDialog(
                currentTarget = uiState.activeTodayPhaseTarget ?: uiState.phaseTarget,
                upcomingTarget = uiState.upcomingPhaseTarget,
                hasLoggedToday = uiState.hasAddEventsToday,
                onDismiss = { showPhaseTargetDialog = false },
                onSave = { kcal, p, c, f, fb, na, k, applyToday ->
                    viewModel.savePhaseTarget(kcal, p, c, f, fb, na, k, applyToday = applyToday)
                    showPhaseTargetDialog = false
                }
            )
        }

        editingEntry?.let { entry ->
            EditEntryDialog(
                entry = entry,
                onDismiss = { editingEntry = null },
                onConfirm = { updatedSnapshot, updatedMeal ->
                    viewModel.amendEntry(entry, updatedSnapshot, updatedMeal)
                    editingEntry = null
                },
                onDelete = {
                    editingEntry = null
                    viewModel.deleteEntry(entry)
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = "Removed ${entry.foodSnapshot.name}",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreEntry(entry)
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun DayStatusHeaderCard(
    summary: DaySummary,
    dayGoal: DayGoalEntity?,
    onEditStatus: () -> Unit,
    onIncludeInAverages: () -> Unit
) {
    val badges = buildList {
        if (dayGoal?.intent == "fast") add("Declared Fast (0 kcal)")
        if (dayGoal?.intent == "reduced") add("Reduced Plan (${dayGoal.targetKcal?.toInt() ?: 0} kcal)")
        if (summary.status == DayStatus.INCOMPLETE) {
            if (dayGoal?.incomplete == true) add("Marked Incomplete")
            else add("Auto-Incomplete (< 50% target)")
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = if (badges.isEmpty() && summary.status != DayStatus.INCOMPLETE) 4.dp else 10.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (badges.isEmpty()) "Day Status: Normal" else "Day Status: ${badges.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onEditStatus,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(
                        text = if (badges.isEmpty()) "Edit" else "Edit Status",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (summary.status == DayStatus.INCOMPLETE && dayGoal?.incomplete != true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Excluded from averages/TDEE (< 50% logged).",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onIncludeInAverages) {
                        Text("Include in averages")
                    }
                }
            }
        }
    }
}

@Composable
fun DailyCalorieCard(
    summary: DaySummary,
    entries: List<DiaryEntry> = emptyList(),
    dayGoal: DayGoalEntity?,
    phaseTarget: PhaseTargetEntity?,
    isEmptyFast: Boolean,
    onInspectNutrient: (NutritionMath.TrackedNutrient) -> Unit
) {
    val baseTarget = InsightsTarget(
        kcal = phaseTarget?.kcal ?: summary.resolvedTargetKcal.takeIf { it > 0.0 } ?: 2000.0,
        proteinG = phaseTarget?.proteinG ?: 150.0,
        carbsG = phaseTarget?.carbsG ?: 200.0,
        fatG = phaseTarget?.fatG ?: 65.0,
        fiberG = phaseTarget?.fiberG ?: 30.0,
        sodiumMg = phaseTarget?.sodiumMg ?: 2300.0,
        potassiumMg = phaseTarget?.potassiumMg ?: 3510.0,
        naKRatio = phaseTarget?.naKRatio ?: 1.0
    )
    val isReducedPlan = dayGoal?.intent == "reduced" && summary.resolvedTargetKcal > 0.0
    val retargetedOrNull = if (isReducedPlan) {
        InsightsAnalytics.retargetForKcal(baseTarget, summary.resolvedTargetKcal)
    } else null
    val activeTargets = retargetedOrNull ?: baseTarget.copy(kcal = summary.resolvedTargetKcal)
    val lowKcalUnscored = isReducedPlan && retargetedOrNull == null

    val targetKcal = summary.resolvedTargetKcal
    val kcalBand = if (targetKcal > 0.0) {
        NutritionMath.hudBandState(summary.totalKcal, targetKcal, dir = "range", bandPct = 0.10)
    } else NutritionMath.HudBandState.OK

    val ringTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val ringFillColor = when (kcalBand) {
        NutritionMath.HudBandState.OK -> MaterialTheme.colorScheme.primary
        NutritionMath.HudBandState.NEAR -> NutriColors.amberColor()
        NutritionMath.HudBandState.OVER -> NutriColors.alertColor()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Hero Calorie Ring + Remaining / Band summary (tap to see Calorie contributors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onInspectNutrient(NutritionMath.TrackedNutrient.CALORIES) }
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val rawProgress = if (targetKcal > 0.0) (summary.totalKcal / targetKcal).toFloat() else 0f
                val pctText = if (targetKcal > 0.0) "${(rawProgress * 100f).roundToInt()}%" else "—"

                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(68.dp)) {
                    Canvas(modifier = Modifier.size(68.dp)) {
                        val strokePx = 7.dp.toPx()
                        drawArc(
                            color = ringTrackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringFillColor,
                            startAngle = -90f,
                            sweepAngle = 360f * rawProgress.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = pctText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ringFillColor
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Calories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (targetKcal > 0.0) {
                            val diff = targetKcal - summary.totalKcal
                            val remText = if (diff >= 0.0) "${diff.roundToInt()} left" else "+${(-diff).roundToInt()} over"
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = when (kcalBand) {
                                    NutritionMath.HudBandState.OK -> MaterialTheme.colorScheme.primaryContainer
                                    NutritionMath.HudBandState.NEAR -> NutriColors.amberContainer()
                                    NutritionMath.HudBandState.OVER -> NutriColors.alertContainer()
                                }
                            ) {
                                Text(
                                    text = remText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (kcalBand) {
                                        NutritionMath.HudBandState.OK -> MaterialTheme.colorScheme.onPrimaryContainer
                                        NutritionMath.HudBandState.NEAR -> NutriColors.amberColor()
                                        NutritionMath.HudBandState.OVER -> NutriColors.alertColor()
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = if (targetKcal > 0.0) {
                            "${summary.totalKcal.roundToInt()} / ${targetKcal.roundToInt()} kcal"
                        } else {
                            "${summary.totalKcal.roundToInt()} kcal (Fast Target)"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (targetKcal > 0.0) {
                        val bandLo = (targetKcal * 0.90).roundToInt()
                        val bandHi = (targetKcal * 1.10).roundToInt()
                        Text(
                            text = "Band $bandLo–$bandHi kcal · tap any bar for sources",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isEmptyFast) {
                Text(
                    text = "Declared fast (no food logged) — macros not scored today.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val pActual = if (entries.any { it.foodSnapshot.proteinG != null }) summary.totalProteinG else if (entries.isEmpty()) 0.0 else null
                val cActual = if (entries.any { it.foodSnapshot.carbsG != null }) summary.totalCarbsG else if (entries.isEmpty()) 0.0 else null
                val fActual = if (entries.any { it.foodSnapshot.fatG != null }) summary.totalFatG else if (entries.isEmpty()) 0.0 else null
                val fbActual = if (entries.any { it.foodSnapshot.fiberG != null }) summary.totalFiberG else if (entries.isEmpty()) 0.0 else null

                // 2x2 Color-Coded Macro Progress Bars
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.PROTEIN,
                            actual = pActual,
                            target = activeTargets.proteinG,
                            dir = "floor",
                            bandPct = 0.05,
                            barColor = NutriColors.proteinBar(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.PROTEIN) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.CARBS,
                            actual = cActual,
                            target = activeTargets.carbsG,
                            dir = "range",
                            bandPct = 0.15,
                            barColor = NutriColors.carbsBar(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.CARBS) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.FAT,
                            actual = fActual,
                            target = activeTargets.fatG,
                            dir = "range",
                            bandPct = 0.15,
                            barColor = NutriColors.fatBar(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.FAT) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.FIBER,
                            actual = fbActual,
                            target = activeTargets.fiberG,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.fiberBar(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.FIBER) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (lowKcalUnscored) {
                    Text(
                        text = "Very-low-kcal plan: carbs & fat stay at baseline and are unscored (< 30g fat floor).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (summary.macroCoverage < NutritionMath.NAK_MIN_COVERAGE) {
                    Text(
                        text = "Macros unscored today (${(summary.macroCoverage * 100).toInt()}% covered; requires 80%+).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun MacroProgressCell(
    nutrient: NutritionMath.TrackedNutrient,
    actual: Double?,
    target: Double,
    dir: String,
    bandPct: Double,
    barColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bandState = if (actual != null) {
        NutritionMath.hudBandState(actual, target, dir = dir, bandPct = bandPct)
    } else {
        NutritionMath.HudBandState.OK
    }
    val fillColor = when (bandState) {
        NutritionMath.HudBandState.OK -> barColor
        NutritionMath.HudBandState.NEAR -> NutriColors.amberColor()
        NutritionMath.HudBandState.OVER -> NutriColors.alertColor()
    }
    val valueTextColor = when (bandState) {
        NutritionMath.HudBandState.OK -> MaterialTheme.colorScheme.onSurfaceVariant
        NutritionMath.HudBandState.NEAR -> NutriColors.amberColor()
        NutritionMath.HudBandState.OVER -> NutriColors.alertColor()
    }
    val ratio = if (actual != null && target > 0.0) (actual / target).toFloat().coerceIn(0f, 1f) else 0f
    val valueText = when {
        actual == null && target > 0.0 -> "— / ${target.roundToInt()} ${nutrient.unit}"
        actual == null -> "—"
        target > 0.0 -> "${actual.roundToInt()} / ${target.roundToInt()} ${nutrient.unit} · ${(actual / target * 100.0).roundToInt()}%"
        else -> "${actual.roundToInt()} ${nutrient.unit} · —"
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = nutrient.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                color = valueTextColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(fillColor)
                )
            }
        }
    }
}

@Composable
fun NutrientContributorsDialog(
    nutrient: NutritionMath.TrackedNutrient,
    contributors: List<NutritionMath.NutrientContributor>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${nutrient.label} Contributors Today", fontWeight = FontWeight.Bold) },
        text = {
            if (contributors.isEmpty()) {
                Text("No logged items contributed to ${nutrient.label.lowercase()} today.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    contributors.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(item.meal.capitalizeFirstLetter(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "${item.amount.roundToInt()} ${nutrient.unit} (${item.sharePct.roundToInt()}%)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun MicronutrientRatioCard(
    summary: DaySummary,
    entries: List<DiaryEntry> = emptyList(),
    phaseTarget: PhaseTargetEntity?,
    isEmptyFast: Boolean,
    onInspectNutrient: (NutritionMath.TrackedNutrient) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val naTarget = phaseTarget?.sodiumMg ?: 2300.0
    val kTarget = phaseTarget?.potassiumMg ?: 3510.0

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Advanced Tracking",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (!expanded) {
                        val previewText = if (isEmptyFast) {
                            "Sodium & Potassium (Na:K) · —"
                        } else if (summary.naKCoverage >= NutritionMath.NAK_MIN_COVERAGE && summary.naKRatio != null) {
                            "Na:K Ratio ${String.format(Locale.US, "%.2f", summary.naKRatio)} · tap to expand"
                        } else {
                            "Sodium & Potassium (Na:K Ratio) · tap to expand"
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse Advanced Tracking" else "Expand Advanced Tracking",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Sodium & Potassium (Na:K Ratio)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (isEmptyFast) {
                    Text(text = "—", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val naCovered = summary.naCoverage >= NutritionMath.NAK_MIN_COVERAGE
                    val kCovered = summary.kCoverage >= NutritionMath.NAK_MIN_COVERAGE
                    val pairedCovered = summary.naKCoverage >= NutritionMath.NAK_MIN_COVERAGE
                    val naActual = if (entries.any { it.foodSnapshot.sodiumMg != null }) summary.totalSodiumMg else null
                    val kActual = if (entries.any { it.foodSnapshot.potassiumMg != null }) summary.totalPotassiumMg else null

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.SODIUM,
                            actual = naActual,
                            target = naTarget,
                            dir = "ceiling",
                            bandPct = 0.05,
                            barColor = NutriColors.sodiumBar(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.SODIUM) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.POTASSIUM,
                            actual = kActual,
                            target = kTarget,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.POTASSIUM) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!naCovered || !kCovered) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = buildList {
                                if (!naCovered) add("Sodium unscored (<80% covered)")
                                if (!kCovered) add("Potassium unscored (<80% covered)")
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val displayedRatio = if (pairedCovered) summary.naKRatio else null
                        val ratioColor = when {
                            displayedRatio == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            displayedRatio <= 1.0 -> NutriColors.okColor()
                            else -> NutriColors.alertColor()
                        }
                        Text(
                            text = "Molar Na:K Ratio: ${displayedRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "—"}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = ratioColor
                        )
                        Text(
                            text = if (pairedCovered) "80%+ Paired" else "Unscored (< 80% paired)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val ironActual = if (entries.any { it.foodSnapshot.ironMg != null }) entries.mapNotNull { it.foodSnapshot.ironMg }.sum() else null
                    val magActual = if (entries.any { it.foodSnapshot.magnesiumMg != null }) entries.mapNotNull { it.foodSnapshot.magnesiumMg }.sum() else null
                    val copperActual = if (entries.any { it.foodSnapshot.copperMg != null }) entries.mapNotNull { it.foodSnapshot.copperMg }.sum() else null
                    val zincActual = if (entries.any { it.foodSnapshot.zincMg != null }) entries.mapNotNull { it.foodSnapshot.zincMg }.sum() else null
                    val b12Actual = if (entries.any { it.foodSnapshot.vitaminB12Mcg != null }) entries.mapNotNull { it.foodSnapshot.vitaminB12Mcg }.sum() else null
                    val dActual = if (entries.any { it.foodSnapshot.vitaminDIu != null }) entries.mapNotNull { it.foodSnapshot.vitaminDIu }.sum() else null

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.IRON,
                            actual = ironActual,
                            target = 18.0,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.IRON) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.MAGNESIUM,
                            actual = magActual,
                            target = 320.0,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.MAGNESIUM) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.COPPER,
                            actual = copperActual,
                            target = 0.9,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.COPPER) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.ZINC,
                            actual = zincActual,
                            target = 8.0,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.ZINC) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.VITAMIN_B12,
                            actual = b12Actual,
                            target = 2.4,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.VITAMIN_B12) },
                            modifier = Modifier.weight(1f)
                        )
                        MacroProgressCell(
                            nutrient = NutritionMath.TrackedNutrient.VITAMIN_D,
                            actual = dActual,
                            target = 600.0,
                            dir = "floor",
                            bandPct = 0.10,
                            barColor = NutriColors.okColor(),
                            onClick = { onInspectNutrient(NutritionMath.TrackedNutrient.VITAMIN_D) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WeightChip(
    weightKg: Double?,
    modifier: Modifier = Modifier,
    weightUnit: String = "kg",
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Scale, contentDescription = "Body Weight")
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Weight", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            val displayWeight = weightKg?.let { kg ->
                if (weightUnit == "lbs") {
                    String.format(Locale.US, "%.1f lbs", kg * LBS_PER_KG)
                } else {
                    String.format(Locale.US, "%.1f kg", kg)
                }
            } ?: "Log"
            Text(
                text = displayWeight,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealSectionCard(
    mealName: String,
    entries: List<DiaryEntry>,
    onAddFood: () -> Unit = {},
    onEditEntry: (DiaryEntry) -> Unit,
    onDeleteEntry: (DiaryEntry) -> Unit
) {
    var isExpanded by remember(mealName) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 16.dp,
                vertical = if (entries.isEmpty()) 8.dp else 14.dp
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = mealName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (entries.isEmpty()) {
                        Text(
                            text = "· Empty",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (entries.isNotEmpty()) {
                        val mealKcal = entries.sumOf { it.foodSnapshot.kcal }.roundToInt()
                        val mealP = entries.mapNotNull { it.foodSnapshot.proteinG }.sum().roundToInt()
                        Text(
                            text = "$mealKcal kcal · P ${mealP}g",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        IconButton(
                            onClick = { isExpanded = !isExpanded },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse $mealName" else "Expand $mealName",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onAddFood,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add to $mealName",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (entries.isNotEmpty()) {
                AnimatedVisibility(visible = isExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(modifier = Modifier.height(4.dp))
                        for (entry in entries) {
                            SwipeToRevealItem(
                                key = entry.entryId,
                                onDelete = { onDeleteEntry(entry) },
                                onClick = { onEditEntry(entry) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.foodSnapshot.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val sub = listOfNotNull(
                                            entry.foodSnapshot.brand,
                                            if (entry.source == "quick") "kcal-only" else "${formatCleanDecimal(entry.foodSnapshot.grams)} ${entry.foodSnapshot.servingUnit}"
                                        ).joinToString(" · ")
                                        Text(text = sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = "${formatCleanDecimal(entry.foodSnapshot.kcal)} kcal",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwipeToRevealItem(
    key: String,
    modifier: Modifier = Modifier,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    var offsetX by remember(key) { mutableFloatStateOf(0f) }
    var isRevealed by remember(key) { mutableStateOf(false) }

    val animatedOffsetX by animateFloatAsState(
        targetValue = if (isRevealed) -140f else offsetX,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "SwipeOffset"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isRevealed || offsetX < -20f) NutriColors.alertColor() else Color.Transparent)
    ) {
        if (isRevealed || offsetX < -20f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable {
                        isRevealed = false
                        offsetX = 0f
                        onDelete()
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Item",
                    tint = MaterialTheme.colorScheme.onError
                )
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(animatedOffsetX.roundToInt(), 0) }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .pointerInput(key) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (offsetX < -60f) {
                                isRevealed = true
                                offsetX = 0f
                            } else {
                                isRevealed = false
                                offsetX = 0f
                            }
                        },
                        onDragCancel = {
                            isRevealed = false
                            offsetX = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val newX = (offsetX + dragAmount).coerceIn(-200f, 0f)
                            offsetX = newX
                        }
                    )
                }
                .clickable {
                    if (isRevealed) {
                        isRevealed = false
                        offsetX = 0f
                    } else {
                        onClick()
                    }
                }
        ) {
            content()
        }
    }
}

private const val LBS_PER_KG = 2.20462262

@Composable
fun WeightEntryDialog(
    currentWeightKg: Double?,
    currentUnit: String,
    onUnitChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var selectedUnit by remember { mutableStateOf(if (currentUnit == "lbs") "lbs" else "kg") }
    var textEdited by remember { mutableStateOf(false) }
    var text by remember {
        mutableStateOf(
            currentWeightKg?.let { kg ->
                val displayed = if (selectedUnit == "lbs") kg * LBS_PER_KG else kg
                String.format(Locale.US, "%.1f", displayed)
            } ?: ""
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Body Weight ($selectedUnit)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("kg", "lbs").forEach { unit ->
                        FilterChip(
                            selected = selectedUnit == unit,
                            onClick = {
                                if (selectedUnit != unit) {
                                    if (!textEdited && currentWeightKg != null) {
                                        val exact = if (unit == "lbs") currentWeightKg * LBS_PER_KG else currentWeightKg
                                        text = String.format(Locale.US, "%.1f", exact)
                                    } else {
                                        val numeric = text.toDoubleOrNull()
                                        if (numeric != null && numeric > 0.0) {
                                            val converted = if (unit == "lbs") numeric * LBS_PER_KG else numeric / LBS_PER_KG
                                            text = String.format(Locale.US, "%.1f", converted)
                                        }
                                    }
                                    selectedUnit = unit
                                    onUnitChanged(unit)
                                }
                            },
                            label = { Text(unit) }
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        textEdited = true
                    },
                    label = { Text("Weight ($selectedUnit)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!textEdited && currentWeightKg != null && currentWeightKg > 0.0) {
                        onConfirm(currentWeightKg)
                    } else {
                        val value = text.toDoubleOrNull()
                        if (value != null && value > 0.0) {
                            val kg = if (selectedUnit == "lbs") value / LBS_PER_KG else value
                            onConfirm(kg)
                        }
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditEntryDialog(
    entry: DiaryEntry,
    onDismiss: () -> Unit,
    onConfirm: (FoodSnapshot, String) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val base = entry.foodSnapshot
    var name by remember { mutableStateOf(base.name) }
    var brand by remember { mutableStateOf(base.brand ?: "") }
    var kcalText by remember { mutableStateOf(formatCleanDecimal(base.kcal)) }
    var gramsText by remember { mutableStateOf(formatCleanDecimal(base.grams)) }
    var pText by remember { mutableStateOf(base.proteinG?.let { formatCleanDecimal(it) } ?: "") }
    var cText by remember { mutableStateOf(base.carbsG?.let { formatCleanDecimal(it) } ?: "") }
    var fText by remember { mutableStateOf(base.fatG?.let { formatCleanDecimal(it) } ?: "") }
    var fbText by remember { mutableStateOf(base.fiberG?.let { formatCleanDecimal(it) } ?: "") }
    var naText by remember { mutableStateOf(base.sodiumMg?.let { formatCleanDecimal(it) } ?: "") }
    var kText by remember { mutableStateOf(base.potassiumMg?.let { formatCleanDecimal(it) } ?: "") }
    var note by remember { mutableStateOf(base.note ?: "") }
    var meal by remember { mutableStateOf(entry.meal) }

    val parsedKcal = kcalText.toDoubleOrNull()
    val isValid = name.isNotBlank() && parsedKcal != null && parsedKcal >= 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Entry") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") })
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text("Brand (blank clears)") })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = kcalText, onValueChange = { kcalText = it }, label = { Text("Calories *") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = gramsText, onValueChange = { gramsText = it }, label = { Text("Grams") }, modifier = Modifier.weight(1f))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("breakfast", "lunch", "dinner", "snack").forEach { m ->
                        FilterChip(selected = meal == m, onClick = { meal = m }, label = { Text(m.capitalizeFirstLetter()) })
                    }
                }
                if (entry.source != "quick") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = pText, onValueChange = { pText = it }, label = { Text("Protein g") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = cText, onValueChange = { cText = it }, label = { Text("Carbs g") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = fText, onValueChange = { fText = it }, label = { Text("Fat g") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = fbText, onValueChange = { fbText = it }, label = { Text("Fiber g") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = naText, onValueChange = { naText = it }, label = { Text("Sodium mg") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = kText, onValueChange = { kText = it }, label = { Text("Potassium mg") }, modifier = Modifier.weight(1f))
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (blank clears)") })
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val kcal = parsedKcal ?: return@Button
                    val updated = base.copy(
                        name = name.trim(),
                        brand = brand.trim().ifBlank { null },
                        kcal = kcal,
                        grams = gramsText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: base.grams,
                        proteinG = pText.toDoubleOrNull(),
                        carbsG = cText.toDoubleOrNull(),
                        fatG = fText.toDoubleOrNull(),
                        fiberG = fbText.toDoubleOrNull(),
                        sodiumMg = naText.toDoubleOrNull(),
                        potassiumMg = kText.toDoubleOrNull(),
                        note = note.trim().ifBlank { null }
                    )
                    onConfirm(updated, meal)
                }
            ) { Text("Save Changes") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                onDelete?.let { del ->
                    TextButton(
                        onClick = {
                            onDismiss()
                            del()
                        }
                    ) {
                        Text("Delete Entry", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayStatusDialog(
    dayGoal: DayGoalEntity?,
    defaultTargetKcal: Double,
    onDismiss: () -> Unit,
    onSetReduced: (Double) -> Unit,
    onSetFast: () -> Unit,
    onClearPlan: () -> Unit,
    onSetIncomplete: (Boolean) -> Unit
) {
    var selectedPlanMode by remember(dayGoal?.intent) {
        mutableStateOf(dayGoal?.intent ?: "normal")
    }
    var reducedKcalText by remember(dayGoal?.targetKcal) {
        mutableStateOf(formatCleanDecimal(dayGoal?.targetKcal?.takeIf { it > 0.0 } ?: (defaultTargetKcal * 0.75)))
    }
    val parsedReduced = reducedKcalText.toDoubleOrNull()
    val validReduced = parsedReduced != null && parsedReduced in 200.0..6000.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Day Status & Calorie Plan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Day Calorie Plan:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedPlanMode == "normal",
                        onClick = {
                            selectedPlanMode = "normal"
                            onClearPlan()
                        },
                        label = { Text("Normal Target") }
                    )
                    FilterChip(
                        selected = selectedPlanMode == "reduced",
                        onClick = { selectedPlanMode = "reduced" },
                        label = { Text("Reduced Target") }
                    )
                    FilterChip(
                        selected = selectedPlanMode == "fast",
                        onClick = {
                            selectedPlanMode = "fast"
                            onSetFast()
                        },
                        label = { Text("Fast (0 kcal)") }
                    )
                }

                AnimatedVisibility(visible = selectedPlanMode == "reduced") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = reducedKcalText,
                                onValueChange = { reducedKcalText = it },
                                label = { Text("Target kcal") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = validReduced,
                                onClick = { onSetReduced(parsedReduced!!) }
                            ) {
                                Text("Set Target")
                            }
                        }
                        if (parsedReduced != null && parsedReduced < 1200.0 && parsedReduced >= 200.0) {
                            Text(
                                text = "Below 1,200 kcal: clinician supervision recommended.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Completeness (for TDEE & Insights):", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = dayGoal?.incomplete != true,
                        onClick = { onSetIncomplete(false) },
                        label = { Text("Complete") }
                    )
                    FilterChip(
                        selected = dayGoal?.incomplete == true,
                        onClick = { onSetIncomplete(true) },
                        label = { Text("Incomplete") }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhaseTargetDialog(
    currentTarget: PhaseTargetEntity?,
    upcomingTarget: PhaseTargetEntity? = null,
    hasLoggedToday: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        kcal: Double,
        p: Double,
        c: Double,
        f: Double,
        fb: Double,
        na: Double,
        k: Double,
        applyToday: Boolean
    ) -> Unit
) {
    val editorSeed = upcomingTarget ?: currentTarget
    var kcalText by remember(editorSeed?.id, editorSeed?.kcal) {
        mutableStateOf((editorSeed?.kcal ?: 2000.0).toInt().toString())
    }
    var pText by remember(editorSeed?.id, editorSeed?.proteinG) {
        mutableStateOf((editorSeed?.proteinG ?: 150.0).toInt().toString())
    }
    var cText by remember(editorSeed?.id, editorSeed?.carbsG) {
        mutableStateOf((editorSeed?.carbsG ?: 200.0).toInt().toString())
    }
    var fText by remember(editorSeed?.id, editorSeed?.fatG) {
        mutableStateOf((editorSeed?.fatG ?: 65.0).toInt().toString())
    }
    var fbText by remember(editorSeed?.id, editorSeed?.fiberG) {
        mutableStateOf((editorSeed?.fiberG ?: 30.0).toInt().toString())
    }
    var naText by remember(editorSeed?.id, editorSeed?.sodiumMg) {
        mutableStateOf((editorSeed?.sodiumMg ?: 2300.0).toInt().toString())
    }
    var kText by remember(editorSeed?.id, editorSeed?.potassiumMg) {
        mutableStateOf((editorSeed?.potassiumMg ?: 3510.0).toInt().toString())
    }
    var applyToday by remember(hasLoggedToday, upcomingTarget?.id) { mutableStateOf(true) }

    val parsedKcal = kcalText.toDoubleOrNull()
    val parsedP = pText.toDoubleOrNull() ?: 150.0
    val parsedC = cText.toDoubleOrNull() ?: 200.0
    val parsedF = fText.toDoubleOrNull() ?: 65.0
    val atwaterKcal = (4.0 * parsedP + 4.0 * parsedC + 9.0 * parsedF).roundToInt()
    val atwaterMismatch = parsedKcal != null && parsedKcal > 0.0 &&
        abs(atwaterKcal - parsedKcal) / parsedKcal > 0.10
    val isValid = parsedKcal != null && parsedKcal in 800.0..6000.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Phase Targets") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val statusBanner = when {
                    upcomingTarget != null ->
                        "Active today: ${currentTarget?.kcal?.toInt() ?: 2000} kcal · Scheduled from ${upcomingTarget.effectiveFromDay}: ${upcomingTarget.kcal.toInt()} kcal."
                    currentTarget != null ->
                        "Active target: ${currentTarget.kcal.toInt()} kcal (from ${currentTarget.effectiveFromDay})."
                    else ->
                        "Using defaults (2000 kcal) — save to persist custom targets."
                }
                Text(
                    text = statusBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (hasLoggedToday) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = applyToday,
                            onClick = { applyToday = true },
                            label = { Text("Apply Today", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = !applyToday,
                            onClick = { applyToday = false },
                            label = { Text("Start Tomorrow", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = kcalText,
                    onValueChange = { kcalText = it },
                    label = { Text("Calories (800–6000) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                if (!isValid && kcalText.isNotBlank()) {
                    Text(
                        text = "Calories must be between 800 and 6000.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = pText,
                        onValueChange = { pText = it },
                        label = { Text("Protein g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cText,
                        onValueChange = { cText = it },
                        label = { Text("Carbs g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = fText,
                        onValueChange = { fText = it },
                        label = { Text("Fat g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fbText,
                        onValueChange = { fbText = it },
                        label = { Text("Fiber g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = naText,
                        onValueChange = { naText = it },
                        label = { Text("Sodium mg") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = kText,
                        onValueChange = { kText = it },
                        label = { Text("Potassium mg") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (atwaterMismatch) {
                            "Macros ≈ $atwaterKcal kcal (>10% from Calories)"
                        } else {
                            "Macros energy ≈ $atwaterKcal kcal"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (atwaterMismatch) NutriColors.amberColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (atwaterMismatch && atwaterKcal in 800..6000) {
                        TextButton(onClick = { kcalText = atwaterKcal.toString() }) {
                            Text("Set $atwaterKcal")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    onSave(
                        parsedKcal ?: return@Button,
                        parsedP,
                        parsedC,
                        parsedF,
                        fbText.toDoubleOrNull() ?: 30.0,
                        naText.toDoubleOrNull() ?: 2300.0,
                        kText.toDoubleOrNull() ?: 3510.0,
                        applyToday
                    )
                }
            ) { Text("Save Target") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun String.capitalizeFirstLetter(): String {
    return this.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
}
