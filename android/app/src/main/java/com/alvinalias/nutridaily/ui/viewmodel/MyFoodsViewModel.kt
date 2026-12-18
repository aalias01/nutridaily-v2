package com.alvinalias.nutridaily.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.ReferenceFoods
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.domain.model.Per100
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class MyFoodsUiState(
    val searchQuery: String = "",
    val filterVisibility: String = "all", // "all" | "staples" | "private" | "household" | "reference"
    val currentUserId: String = "local-user",
    val activeHouseholdId: String? = null,
    val stapleFoodIds: Set<String> = emptySet(),
    val allFoods: List<FoodItem> = emptyList(),
    val filteredFoods: List<FoodItem> = emptyList(),
    val memberAliases: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusNotice: String? = null
)

class MyFoodsViewModel(
    private val foodRepository: FoodRepository,
    private val diaryRepository: DiaryRepository? = null,
    private val userIdFlow: StateFlow<String>,
    private val householdIdProvider: () -> String? = { null },
    private val keystoreManager: KeystoreManager? = null,
    private val onFoodsMutated: () -> Unit = {}
) : ViewModel() {

    constructor(
        foodRepository: FoodRepository,
        userId: String = "local-user",
        householdId: String? = null,
        keystoreManager: KeystoreManager? = null
    ) : this(foodRepository, null, MutableStateFlow(userId), { householdId }, keystoreManager)

    private val currentUserId: String
        get() = userIdFlow.value

    private val _uiState = MutableStateFlow(MyFoodsUiState())
    val uiState: StateFlow<MyFoodsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            userIdFlow.collectLatest {
                loadFoodsSync()
            }
        }
    }

    fun loadFoods() {
        viewModelScope.launch {
            loadFoodsSync()
        }
    }

    suspend fun loadFoodsSync() {
        val uid = currentUserId
        val hid = householdIdProvider()
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            currentUserId = uid,
            activeHouseholdId = hid,
            errorMessage = null
        )
        try {
            val staples = keystoreManager?.getStapleFoodIds(uid) ?: _uiState.value.stapleFoodIds
            val aliases = keystoreManager?.getAllMemberAliases() ?: _uiState.value.memberAliases
            val userFoods = foodRepository.getAvailableFoods(uid, hid)
            val combined = (userFoods + ReferenceFoods.catalog).sortedWith(
                compareByDescending<FoodItem> { it.id in staples }
                    .thenBy { it.visibility == "reference" }
                    .thenByDescending { it.updatedAt }
            )
            _uiState.value = _uiState.value.copy(
                allFoods = combined,
                stapleFoodIds = staples,
                memberAliases = aliases,
                filteredFoods = applyFilters(combined, _uiState.value.searchQuery, _uiState.value.filterVisibility, staples, uid),
                isLoading = false
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(errorMessage = e.message, isLoading = false)
        }
    }

    fun setSearchQuery(query: String) {
        val current = _uiState.value
        _uiState.value = current.copy(
            searchQuery = query,
            filteredFoods = applyFilters(current.allFoods, query, current.filterVisibility, current.stapleFoodIds, currentUserId)
        )
    }

    fun setFilterVisibility(visibility: String) {
        val current = _uiState.value
        _uiState.value = current.copy(
            filterVisibility = visibility,
            filteredFoods = applyFilters(current.allFoods, current.searchQuery, visibility, current.stapleFoodIds, currentUserId)
        )
    }

    fun toggleStaple(food: FoodItem) {
        if (food.visibility == "household" && food.ownerUserId != currentUserId) return
        val current = _uiState.value.stapleFoodIds
        val nextIsStaple = food.id !in current
        val updatedStaples = keystoreManager?.setFoodStaple(currentUserId, food.id, nextIsStaple)
            ?: if (nextIsStaple) current + food.id else current - food.id
        val resorted = _uiState.value.allFoods.sortedWith(
            compareByDescending<FoodItem> { it.id in updatedStaples }
                .thenBy { it.visibility == "reference" }
                .thenByDescending { it.updatedAt }
        )
        _uiState.value = _uiState.value.copy(
            allFoods = resorted,
            stapleFoodIds = updatedStaples,
            filteredFoods = applyFilters(resorted, _uiState.value.searchQuery, _uiState.value.filterVisibility, updatedStaples, currentUserId)
        )
    }

    fun createFood(
        name: String,
        brand: String?,
        per100: Per100,
        visibility: String = "private",
        units: List<String> = emptyList(),
        recipe: FoodRecipe? = null
    ) {
        viewModelScope.launch {
            foodRepository.saveFood(currentUserId, householdIdProvider(), name, brand, per100, visibility, units, recipe)
            loadFoodsSync()
            onFoodsMutated()
        }
    }

    fun updateFood(
        foodId: String,
        name: String,
        brand: String?,
        per100: Per100,
        visibility: String,
        units: List<String> = emptyList(),
        recipe: FoodRecipe? = null
    ) {
        viewModelScope.launch {
            val res = foodRepository.updateFood(
                foodId = foodId,
                actingUserId = currentUserId,
                name = name,
                brand = brand,
                per100 = per100,
                visibility = visibility,
                householdId = householdIdProvider(),
                units = units,
                recipe = recipe
            )
            if (res.isFailure) {
                _uiState.value = _uiState.value.copy(errorMessage = res.exceptionOrNull()?.message)
            } else {
                onFoodsMutated()
            }
            loadFoodsSync()
        }
    }

    fun toggleVisibility(food: FoodItem) {
        val newVisibility = if (food.visibility == "household") "private" else "household"
        val hid = householdIdProvider()
            ?: _uiState.value.activeHouseholdId
            ?: _uiState.value.allFoods.firstOrNull { it.householdId != null }?.householdId?.also {
                keystoreManager?.saveActiveHouseholdId(it)
            }
        if (newVisibility == "household" && hid == null) {
            _uiState.value = _uiState.value.copy(errorMessage = "Join or create a Family Household in Settings before sharing.")
            return
        }
        viewModelScope.launch {
            val res = foodRepository.setFoodVisibility(food.id, currentUserId, newVisibility, hid)
            if (res.isFailure) {
                _uiState.value = _uiState.value.copy(errorMessage = res.exceptionOrNull()?.message)
            } else {
                val msg = if (newVisibility == "household") {
                    "Shared \"${food.name}\" to Family Pool · syncing..."
                } else {
                    "Moved \"${food.name}\" to Private · syncing..."
                }
                _uiState.value = _uiState.value.copy(errorMessage = null, statusNotice = msg)
                onFoodsMutated()
            }
            loadFoodsSync()
        }
    }

    fun findDuplicates(candidateName: String, excludeFoodId: String? = null): List<FoodItem> {
        val ownFoods = _uiState.value.allFoods.filter { it.ownerUserId == currentUserId && it.visibility != "reference" }
        return foodRepository.findPotentialDuplicates(
            candidateName = candidateName,
            existingFoods = ownFoods,
            excludeFoodId = excludeFoodId
        )
    }

    fun duplicateFood(food: FoodItem) {
        viewModelScope.launch {
            val imported = foodRepository.duplicateToMyFoods(food, currentUserId)
            loadFoodsSync()
            _uiState.value = _uiState.value.copy(
                statusNotice = if (food.ownerUserId != currentUserId) {
                    "Imported \"${imported.name}\" to My Foods"
                } else {
                    "Duplicated as \"${imported.name}\""
                }
            )
            onFoodsMutated()
        }
    }

    fun overwriteImportedFromPool(targetFoodId: String, sourceFood: FoodItem) {
        viewModelScope.launch {
            val res = foodRepository.overwriteImportedFromPool(targetFoodId, sourceFood, currentUserId)
            if (res.isFailure) {
                _uiState.value = _uiState.value.copy(errorMessage = res.exceptionOrNull()?.message)
            } else {
                loadFoodsSync()
                _uiState.value = _uiState.value.copy(
                    statusNotice = "Updated \"${sourceFood.name}\" from Family Pool"
                )
                onFoodsMutated()
            }
        }
    }

    fun dismissImportDeviation(foodId: String, acknowledgedPoolVersion: Int?) {
        viewModelScope.launch {
            val res = foodRepository.dismissImportDeviation(foodId, currentUserId, acknowledgedPoolVersion)
            if (res.isFailure) {
                _uiState.value = _uiState.value.copy(errorMessage = res.exceptionOrNull()?.message)
            } else {
                loadFoodsSync()
                _uiState.value = _uiState.value.copy(statusNotice = "Cleared update notice")
                onFoodsMutated()
            }
        }
    }

    fun deleteFood(foodId: String) {
        viewModelScope.launch {
            foodRepository.deleteFood(foodId, currentUserId)
            loadFoodsSync()
            onFoodsMutated()
        }
    }

    fun clearStatusNotice() {
        _uiState.value = _uiState.value.copy(statusNotice = null)
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun logFoodToDay(food: FoodItem, dayKey: String, grams: Double, meal: String, onLogged: () -> Unit = {}) {
        val diary = diaryRepository ?: return
        viewModelScope.launch {
            val snapshot = foodRepository.snapshotFromFood(food, grams)
            diary.logEntry(
                userId = currentUserId,
                dayKey = dayKey,
                meal = meal,
                foodSnapshot = snapshot,
                source = "library"
            )
            onLogged()
        }
    }

    private fun applyFilters(
        foods: List<FoodItem>,
        query: String,
        visibility: String,
        stapleIds: Set<String>,
        userId: String = currentUserId
    ): List<FoodItem> {
        return foods.filter { food ->
            val isOwned = food.ownerUserId == userId && food.visibility != "reference"
            val matchesQuery = query.isEmpty() ||
                food.name.contains(query, ignoreCase = true) ||
                (food.brand?.contains(query, ignoreCase = true) == true)
            val matchesVisibility = when (visibility) {
                "staples" -> food.id in stapleIds && (isOwned || food.visibility == "reference")
                "private" -> isOwned && food.visibility == "private"
                "household" -> food.visibility == "household"
                "reference" -> food.visibility == "reference"
                else -> isOwned || (food.visibility == "reference" && (food.id in stapleIds || query.isNotEmpty()))
            }
            matchesQuery && matchesVisibility
        }
    }
}
