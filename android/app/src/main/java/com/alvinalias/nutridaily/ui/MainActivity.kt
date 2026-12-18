package com.alvinalias.nutridaily.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.alvinalias.nutridaily.NutriDailyApp
import com.alvinalias.nutridaily.data.supabase.AuthState
import com.alvinalias.nutridaily.data.sync.HealthConnectSyncWorker
import com.alvinalias.nutridaily.ui.screen.MainScreen
import com.alvinalias.nutridaily.ui.screen.NavTab
import com.alvinalias.nutridaily.ui.viewmodel.GeminiLoggerViewModel
import com.alvinalias.nutridaily.ui.viewmodel.InsightsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.MyFoodsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.SettingsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.TodayViewModel
import com.alvinalias.nutridaily.ui.widget.QuickLogWidgetProvider
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var geminiLoggerViewModel: GeminiLoggerViewModel
    private lateinit var insightsViewModel: InsightsViewModel
    private lateinit var settingsViewModel: SettingsViewModel
    private lateinit var myFoodsViewModel: MyFoodsViewModel
    private lateinit var todayViewModel: TodayViewModel
    private var externalTabRequest by mutableStateOf<Pair<Long, NavTab>?>(null)
    private var lastAutoSyncEpochMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as NutriDailyApp
        val provider = ViewModelProvider(this, app.viewModelFactory)
        todayViewModel = provider[TodayViewModel::class.java]
        myFoodsViewModel = provider[MyFoodsViewModel::class.java]
        geminiLoggerViewModel = provider[GeminiLoggerViewModel::class.java]
        insightsViewModel = provider[InsightsViewModel::class.java]
        settingsViewModel = provider[SettingsViewModel::class.java]

        val launchedFromShare = handleShareIntent(intent)
        val widgetTab = resolveWidgetTab(intent)

        // Trigger safe snapshot sync & Health Connect worker on sign-in / launch
        lifecycleScope.launch {
            app.authRepository.authState.collect { state ->
                if (state is AuthState.SignedIn) {
                    triggerCloudSync(app, state.userId, failurePrefix = "Offline / sync deferred")
                }
            }
        }

        setContent {
            val settingsUiState by settingsViewModel.uiState.collectAsState()
            val isDark = when (settingsUiState.themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            val colorScheme = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                }
                isDark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colorScheme) {
                Surface {
                    MainScreen(
                        todayViewModel = todayViewModel,
                        myFoodsViewModel = myFoodsViewModel,
                        geminiLoggerViewModel = geminiLoggerViewModel,
                        insightsViewModel = insightsViewModel,
                        settingsViewModel = settingsViewModel,
                        initialTab = when {
                            launchedFromShare -> NavTab.LOG_AI
                            widgetTab != null -> widgetTab
                            else -> NavTab.TODAY
                        },
                        externalTabRequest = externalTabRequest,
                        onSyncNow = {
                            val activeUserId = app.authRepository.getCurrentUserId()
                            triggerCloudSync(app, activeUserId, failurePrefix = "Sync failed", quiet = false)
                        },
                        onSilentSync = {
                            val activeUserId = app.authRepository.getCurrentUserId()
                            triggerCloudSync(app, activeUserId, failurePrefix = "Sync deferred", quiet = true)
                        },
                        onHealthConnectOptedIn = {
                            val activeUserId = app.authRepository.getCurrentUserId()
                            HealthConnectSyncWorker.enqueue(applicationContext, activeUserId)
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as NutriDailyApp
        val state = app.authRepository.authState.value
        val now = System.currentTimeMillis()
        if (state is AuthState.SignedIn && now - lastAutoSyncEpochMs > 30_000L) {
            triggerCloudSync(app, state.userId, failurePrefix = "Offline / sync deferred", quiet = true)
        }
    }

    private fun triggerCloudSync(
        app: NutriDailyApp,
        userId: String,
        failurePrefix: String,
        quiet: Boolean = false
    ) {
        if (userId == "local-user" || settingsViewModel.uiState.value.isSyncing) return
        lastAutoSyncEpochMs = System.currentTimeMillis()
        lifecycleScope.launch {
            settingsViewModel.setSyncing(true)
            if (!quiet) {
                settingsViewModel.setSyncMessage("Syncing with cloud...")
            }
            try {
                val result = app.syncClient.syncAllResult(userId)
                if (result.isSuccess) {
                    val report = result.getOrNull()
                    if (!quiet) {
                        settingsViewModel.notifySyncResult(
                            "Sync complete: ${report?.pulledEvents ?: 0} events, ${report?.visibleFoods ?: 0} foods"
                        )
                    } else {
                        settingsViewModel.setSyncMessage(null)
                    }
                    myFoodsViewModel.loadFoods()
                    todayViewModel.refreshCurrentDay()
                    todayViewModel.refreshStaples()
                    insightsViewModel.refresh()
                    if (app.keystoreManager.isHealthConnectOptedIn()) {
                        HealthConnectSyncWorker.enqueue(applicationContext, userId)
                    }
                } else if (!quiet) {
                    settingsViewModel.notifySyncResult(
                        "$failurePrefix: ${formatSyncErrorMessage(result.exceptionOrNull())}"
                    )
                }
            } finally {
                settingsViewModel.setSyncing(false)
            }
        }
    }

    private fun formatSyncErrorMessage(error: Throwable?): String {
        val raw = error?.message ?: return "network error"
        val firstSection = raw
            .substringBefore("\nURL:")
            .substringBefore("\nHeaders:")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (firstSection.isBlank()) "sync error" else firstSection.take(180)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleShareIntent(intent)) {
            externalTabRequest = System.nanoTime() to NavTab.LOG_AI
        } else {
            resolveWidgetTab(intent)?.let { tab ->
                externalTabRequest = System.nanoTime() to tab
            }
        }
    }

    private fun resolveWidgetTab(intent: Intent?): NavTab? {
        return when (intent?.getStringExtra(QuickLogWidgetProvider.EXTRA_OPEN_TAB)) {
            QuickLogWidgetProvider.TAB_MY_FOODS -> NavTab.MY_FOODS
            QuickLogWidgetProvider.TAB_LOG_AI -> NavTab.LOG_AI
            QuickLogWidgetProvider.TAB_INSIGHTS -> NavTab.INSIGHTS
            else -> null
        }
    }

    private fun handleShareIntent(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        var handled = false
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedText ->
            if (sharedText.isNotBlank()) {
                val trimmed = sharedText.trim()
                if (trimmed.startsWith("{") || trimmed.startsWith("```")) {
                    geminiLoggerViewModel.parsePastedJsonDraft(trimmed)
                } else {
                    geminiLoggerViewModel.setPromptText(trimmed)
                }
                handled = true
            }
        }
        return handled
    }
}
