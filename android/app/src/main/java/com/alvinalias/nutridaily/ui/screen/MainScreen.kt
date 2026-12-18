package com.alvinalias.nutridaily.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.alvinalias.nutridaily.ui.viewmodel.GeminiLoggerViewModel
import com.alvinalias.nutridaily.ui.viewmodel.InsightsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.MyFoodsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.SettingsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.TodayViewModel

enum class NavTab {
    TODAY,
    MY_FOODS,
    LOG_AI,
    INSIGHTS,
    SETTINGS
}

@Composable
fun MainScreen(
    todayViewModel: TodayViewModel,
    myFoodsViewModel: MyFoodsViewModel,
    geminiLoggerViewModel: GeminiLoggerViewModel,
    insightsViewModel: InsightsViewModel,
    settingsViewModel: SettingsViewModel,
    initialTab: NavTab = NavTab.TODAY,
    externalTabRequest: Pair<Long, NavTab>? = null,
    onSyncNow: () -> Unit = {},
    onSilentSync: () -> Unit = {},
    onHealthConnectOptedIn: () -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var pendingMealForLog by rememberSaveable { mutableStateOf<String?>(null) }
    val todayUiState by todayViewModel.uiState.collectAsState()

    LaunchedEffect(externalTabRequest?.first) {
        externalTabRequest?.second?.let { requestedTab ->
            pendingMealForLog = null
            selectedTab = requestedTab
            when (requestedTab) {
                NavTab.MY_FOODS -> myFoodsViewModel.loadFoods()
                NavTab.LOG_AI -> geminiLoggerViewModel.refreshTier()
                NavTab.INSIGHTS -> insightsViewModel.refresh()
                else -> {}
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == NavTab.TODAY,
                    onClick = {
                        pendingMealForLog = null
                        todayViewModel.refreshCurrentDay()
                        selectedTab = NavTab.TODAY
                    },
                    icon = { Icon(Icons.Default.CalendarToday, contentDescription = "Today") },
                    label = { Text("Today") }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.MY_FOODS,
                    onClick = {
                        pendingMealForLog = null
                        myFoodsViewModel.loadFoods()
                        selectedTab = NavTab.MY_FOODS
                    },
                    icon = { Icon(Icons.Default.RestaurantMenu, contentDescription = "My Foods") },
                    label = { Text("My Foods", maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.LOG_AI,
                    onClick = {
                        geminiLoggerViewModel.refreshTier()
                        selectedTab = NavTab.LOG_AI
                    },
                    icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "Log") },
                    label = { Text("Log", maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.INSIGHTS,
                    onClick = {
                        insightsViewModel.refresh()
                        selectedTab = NavTab.INSIGHTS
                    },
                    icon = { Icon(Icons.Default.Insights, contentDescription = "Insights") },
                    label = { Text("Insights", maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.SETTINGS,
                    onClick = {
                        settingsViewModel.refreshPhaseTargets()
                        selectedTab = NavTab.SETTINGS
                    },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (selectedTab) {
                NavTab.TODAY -> TodayScreen(
                    viewModel = todayViewModel,
                    onNavigateToLogger = {
                        pendingMealForLog = null
                        geminiLoggerViewModel.refreshTier()
                        selectedTab = NavTab.LOG_AI
                    },
                    onNavigateToMyFoods = {
                        pendingMealForLog = null
                        myFoodsViewModel.loadFoods()
                        selectedTab = NavTab.MY_FOODS
                    },
                    onAddToMeal = { meal ->
                        pendingMealForLog = meal
                        geminiLoggerViewModel.setSelectedMeal(meal)
                        myFoodsViewModel.loadFoods()
                        selectedTab = NavTab.MY_FOODS
                    },
                    onSendToAiForMeal = { meal, query ->
                        pendingMealForLog = null
                        geminiLoggerViewModel.refreshTier()
                        geminiLoggerViewModel.setSelectedMeal(meal)
                        geminiLoggerViewModel.setPromptText(query)
                        selectedTab = NavTab.LOG_AI
                    }
                )
                NavTab.MY_FOODS -> MyFoodsScreen(
                    viewModel = myFoodsViewModel,
                    selectedDayKey = todayUiState.selectedDayKey,
                    defaultMeal = pendingMealForLog,
                    onFoodLoggedToToday = {
                        pendingMealForLog = null
                        selectedTab = NavTab.TODAY
                    },
                    onNavigateToAddFoodWithAi = {
                        geminiLoggerViewModel.prepareAddFoodMode()
                        selectedTab = NavTab.LOG_AI
                    },
                    onRefreshFamilyPool = onSilentSync
                )
                NavTab.LOG_AI -> GeminiLoggerSheet(
                    viewModel = geminiLoggerViewModel,
                    dayKey = todayUiState.selectedDayKey,
                    onLogCompleted = { savedFood, loggedToDiary ->
                        pendingMealForLog = null
                        if (savedFood) {
                            myFoodsViewModel.loadFoods()
                        }
                        selectedTab = if (loggedToDiary) NavTab.TODAY else NavTab.MY_FOODS
                    }
                )
                NavTab.INSIGHTS -> InsightsScreen(viewModel = insightsViewModel)
                NavTab.SETTINGS -> SettingsScreen(
                    viewModel = settingsViewModel,
                    onSyncNow = onSyncNow,
                    onHealthConnectOptedIn = onHealthConnectOptedIn,
                    onTargetsUpdated = { todayViewModel.refreshCurrentDay() }
                )
            }
        }
    }
}
