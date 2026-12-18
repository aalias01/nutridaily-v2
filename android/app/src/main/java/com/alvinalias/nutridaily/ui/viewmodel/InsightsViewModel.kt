package com.alvinalias.nutridaily.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.repository.InsightsRepository
import com.alvinalias.nutridaily.data.repository.InsightsSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class InsightsUiState(
    val selectedRangeDays: Int = 14, // 7 | 14 | 30 | 90
    val snapshot: InsightsSnapshot? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class InsightsViewModel(
    private val insightsRepository: InsightsRepository,
    private val userIdFlow: StateFlow<String>,
    private val keystoreManager: KeystoreManager? = null,
    private val todayProvider: () -> String = { TimeUtil.todayLocalDayKey() }
) : ViewModel() {

    constructor(
        insightsRepository: InsightsRepository,
        userId: String = "local-user",
        keystoreManager: KeystoreManager? = null,
        todayProvider: () -> String = { TimeUtil.todayLocalDayKey() }
    ) : this(insightsRepository, MutableStateFlow(userId), keystoreManager, todayProvider)

    private val _uiState = MutableStateFlow(InsightsUiState())
    val uiState: StateFlow<InsightsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            userIdFlow.collectLatest {
                loadInsightsSync()
            }
        }
    }

    fun selectRange(days: Int) {
        if (_uiState.value.selectedRangeDays == days && _uiState.value.snapshot != null) return
        _uiState.value = _uiState.value.copy(selectedRangeDays = days)
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            loadInsightsSync()
        }
    }

    suspend fun loadInsightsSync() {
        val uid = userIdFlow.value
        val range = _uiState.value.selectedRangeDays
        val unit = keystoreManager?.getWeightUnit() ?: "kg"
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        try {
            val snapshot = insightsRepository.loadInsights(
                userId = uid,
                rangeDays = range,
                todayKey = todayProvider(),
                weightUnit = unit
            )
            _uiState.value = _uiState.value.copy(snapshot = snapshot, isLoading = false)
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(errorMessage = e.message, isLoading = false)
        }
    }
}
