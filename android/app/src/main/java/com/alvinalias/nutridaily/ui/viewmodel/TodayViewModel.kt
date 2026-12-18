package com.alvinalias.nutridaily.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.ReferenceFoods
import com.alvinalias.nutridaily.data.repository.WeightRepository
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DaySummary
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class TodayUiState(
    val selectedDayKey: String,
    val isToday: Boolean,
    val isPastDay: Boolean,
    val activeEntries: List<DiaryEntry> = emptyList(),
    val daySummary: DaySummary? = null,
    val dayGoal: DayGoalEntity? = null,
    val phaseTarget: PhaseTargetEntity? = null,
    val activeTodayPhaseTarget: PhaseTargetEntity? = null,
    val upcomingPhaseTarget: PhaseTargetEntity? = null,
    val phaseTargetHistory: List<PhaseTargetEntity> = emptyList(),
    val hasAddEventsToday: Boolean = false,
    val hasLoggedToday: Boolean = false,
    val weightKg: Double? = null,
    val weightUnit: String = "kg", // "kg" | "lbs"
    val stapleFoods: List<FoodItem> = emptyList(),
    val loggableFoods: List<FoodItem> = emptyList(),
    val currentUserId: String = "local-user",
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class TodayViewModel(
    private val diaryRepository: DiaryRepository,
    private val weightRepository: WeightRepository,
    private val foodRepository: FoodRepository? = null,
    private val userIdFlow: StateFlow<String>,
    private val keystoreManager: KeystoreManager? = null,
    private val onTargetsMutated: () -> Unit = {}
) : ViewModel() {

    constructor(
        diaryRepository: DiaryRepository,
        weightRepository: WeightRepository,
        userId: String = "local-user"
    ) : this(diaryRepository, weightRepository, null, MutableStateFlow(userId), null)

    constructor(
        diaryRepository: DiaryRepository,
        weightRepository: WeightRepository,
        userIdFlow: StateFlow<String>
    ) : this(diaryRepository, weightRepository, null, userIdFlow, null)

    private val currentUserId: String
        get() = userIdFlow.value

    private val _uiState = MutableStateFlow(
        TodayUiState(
            selectedDayKey = TimeUtil.todayLocalDayKey(),
            isToday = true,
            isPastDay = false
        )
    )
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()

    private var dayObserverJob: Job? = null

    init {
        viewModelScope.launch {
            userIdFlow.collectLatest {
                loadDayData(_uiState.value.selectedDayKey)
            }
        }
    }

    fun refreshCurrentDay() {
        loadDayData(_uiState.value.selectedDayKey)
    }

    fun refreshStaples() {
        viewModelScope.launch {
            val userId = currentUserId
            val loggable = loadLoggableFoodsForUser(userId)
            val staples = filterStaples(userId, loggable)
            _uiState.value = _uiState.value.copy(
                stapleFoods = staples,
                loggableFoods = loggable,
                currentUserId = userId
            )
        }
    }

    private suspend fun loadLoggableFoodsForUser(userId: String): List<FoodItem> {
        val foodRepo = foodRepository ?: return ReferenceFoods.catalog
        val hid = keystoreManager?.getActiveHouseholdId()
        val owned = foodRepo.getAvailableFoods(userId, hid)
            .filter { it.ownerUserId == userId }
        return (owned + ReferenceFoods.catalog).distinctBy { it.id }
    }

    private fun filterStaples(userId: String, loggable: List<FoodItem>): List<FoodItem> {
        val km = keystoreManager ?: return emptyList()
        val stapleIds = km.getStapleFoodIds(userId)
        if (stapleIds.isEmpty()) return emptyList()
        return loggable.filter { it.id in stapleIds }.sortedBy { it.name }
    }

    fun selectDay(dayKey: String) {
        val today = TimeUtil.todayLocalDayKey()
        _uiState.value = _uiState.value.copy(
            selectedDayKey = dayKey,
            isToday = dayKey == today,
            isPastDay = dayKey < today
        )
        loadDayData(dayKey)
    }

    fun selectNextDay() {
        selectDay(TimeUtil.addDays(_uiState.value.selectedDayKey, 1))
    }

    fun selectPreviousDay() {
        selectDay(TimeUtil.addDays(_uiState.value.selectedDayKey, -1))
    }

    fun selectToday() {
        selectDay(TimeUtil.todayLocalDayKey())
    }

    private fun loadDayData(dayKey: String) {
        dayObserverJob?.cancel()
        val activeUserId = currentUserId
        val today = TimeUtil.todayLocalDayKey()
        dayObserverJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                isToday = dayKey == today,
                isPastDay = dayKey < today
            )

            diaryRepository.observeDayEntries(activeUserId, dayKey)
                .catch { e ->
                    _uiState.value = _uiState.value.copy(errorMessage = e.message, isLoading = false)
                }
                .collectLatest { entries ->
                    val summary = diaryRepository.getDaySummary(activeUserId, dayKey)
                    val goal = diaryRepository.getDayGoal(activeUserId, dayKey)
                    val phase = diaryRepository.getCurrentPhaseTarget(activeUserId, dayKey)
                    val targetHistory = diaryRepository.getPhaseTargetHistory(activeUserId)
                    val activeTodayPhase = if (dayKey == today) phase else diaryRepository.getCurrentPhaseTarget(activeUserId, today)
                    val upcomingPhase = targetHistory.firstOrNull { it.effectiveFromDay > today }
                    val hasAddToday = diaryRepository.hasAddEventsOnDay(activeUserId, today)
                    val weights = weightRepository.getWeights(activeUserId)
                    val weightEntry = weights.find { it.dayKey == dayKey }
                    val loggable = loadLoggableFoodsForUser(activeUserId)
                    val staples = filterStaples(activeUserId, loggable)
                    val unit = keystoreManager?.getWeightUnit() ?: _uiState.value.weightUnit

                    _uiState.value = _uiState.value.copy(
                        activeEntries = entries,
                        daySummary = summary,
                        dayGoal = goal,
                        phaseTarget = phase,
                        activeTodayPhaseTarget = activeTodayPhase,
                        upcomingPhaseTarget = upcomingPhase,
                        phaseTargetHistory = targetHistory,
                        hasAddEventsToday = hasAddToday,
                        hasLoggedToday = entries.isNotEmpty() && dayKey == today,
                        weightKg = weightEntry?.weightKg,
                        weightUnit = unit,
                        stapleFoods = staples,
                        loggableFoods = loggable,
                        currentUserId = activeUserId,
                        isLoading = false
                    )
                }
        }
    }

    fun logFoodItem(food: FoodItem, grams: Double, meal: String) {
        val repo = foodRepository ?: return
        viewModelScope.launch {
            val snapshot = repo.snapshotFromFood(food, grams)
            diaryRepository.logEntry(
                userId = currentUserId,
                dayKey = _uiState.value.selectedDayKey,
                meal = meal,
                foodSnapshot = snapshot,
                source = "library"
            )
        }
    }

    fun logMultipleFoodItems(items: List<Pair<FoodItem, Double>>, meal: String) {
        val repo = foodRepository ?: return
        val dayKey = _uiState.value.selectedDayKey
        val userId = currentUserId
        viewModelScope.launch {
            items.forEach { (food, grams) ->
                if (grams > 0.0) {
                    val snapshot = repo.snapshotFromFood(food, grams)
                    diaryRepository.logEntry(
                        userId = userId,
                        dayKey = dayKey,
                        meal = meal,
                        foodSnapshot = snapshot,
                        source = "library"
                    )
                }
            }
        }
    }

    fun amendEntry(entry: DiaryEntry, updatedSnapshot: FoodSnapshot, updatedMeal: String) {
        viewModelScope.launch {
            diaryRepository.amendEntry(entry, updatedSnapshot, updatedMeal)
        }
    }

    fun deleteEntry(entry: DiaryEntry) {
        viewModelScope.launch {
            diaryRepository.deleteEntry(entry)
        }
    }

    fun restoreEntry(entry: DiaryEntry) {
        viewModelScope.launch {
            diaryRepository.logEntry(
                userId = entry.userId,
                dayKey = entry.dayKey,
                meal = entry.meal,
                foodSnapshot = entry.foodSnapshot,
                source = entry.source,
                targetId = entry.targetId,
                baseKcalSnapshot = entry.baseKcalSnapshot,
                createdAt = entry.createdAt
            )
        }
    }

    fun setWeightUnit(unit: String) {
        val normalized = if (unit == "lbs") "lbs" else "kg"
        keystoreManager?.saveWeightUnit(normalized)
        _uiState.value = _uiState.value.copy(weightUnit = normalized)
    }

    fun recordWeight(weightKg: Double) {
        viewModelScope.launch {
            weightRepository.recordWeight(currentUserId, _uiState.value.selectedDayKey, weightKg)
            loadDayData(_uiState.value.selectedDayKey)
        }
    }

    fun setCaloriePlan(intent: String, targetKcal: Double) {
        viewModelScope.launch {
            diaryRepository.setCaloriePlan(currentUserId, _uiState.value.selectedDayKey, intent, targetKcal)
            loadDayData(_uiState.value.selectedDayKey)
        }
    }

    fun clearCaloriePlan() {
        viewModelScope.launch {
            diaryRepository.clearCaloriePlan(currentUserId, _uiState.value.selectedDayKey)
            loadDayData(_uiState.value.selectedDayKey)
        }
    }

    fun setDayIncomplete(incomplete: Boolean, overrideInclude: Boolean = false) {
        viewModelScope.launch {
            diaryRepository.setDayIncomplete(
                userId = currentUserId,
                dayKey = _uiState.value.selectedDayKey,
                incomplete = incomplete,
                source = "user",
                overrideInclude = overrideInclude
            )
            loadDayData(_uiState.value.selectedDayKey)
        }
    }

    fun setDayStatus(status: DayStatus) {
        viewModelScope.launch {
            diaryRepository.setDayStatus(currentUserId, _uiState.value.selectedDayKey, status)
            loadDayData(_uiState.value.selectedDayKey)
        }
    }

    fun savePhaseTarget(
        kcal: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        fiberG: Double,
        sodiumMg: Double,
        potassiumMg: Double,
        applyToday: Boolean = true
    ) {
        viewModelScope.launch {
            diaryRepository.savePhaseTarget(
                userId = currentUserId,
                kcal = kcal,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                sodiumMg = sodiumMg,
                potassiumMg = potassiumMg,
                applyToday = applyToday
            )
            loadDayData(_uiState.value.selectedDayKey)
            onTargetsMutated()
        }
    }
}
