package com.alvinalias.nutridaily.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.ai.GeminiDraft
import com.alvinalias.nutridaily.ai.GeminiDraftValidator
import com.alvinalias.nutridaily.ai.Per100Draft
import com.alvinalias.nutridaily.ai.ValidationResult
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.GeminiRepository
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class DuplicateResolution {
    ASK,
    UPDATE_EXISTING,
    SAVE_NEW
}

private data class PendingSaveRequest(
    val dayKey: String,
    val saveToMyFoods: Boolean,
    val shareToHousehold: Boolean,
    val logToDiary: Boolean,
    val targetDuplicate: FoodItem,
    val onComplete: (savedFood: Boolean, loggedToDiary: Boolean) -> Unit
)

data class GeminiLoggerUiState(
    val promptText: String = "",
    val cookedWeightGrams: String = "",
    val inputIntent: String = "auto", // "auto" | "label_recipe" | "restaurant"
    val isSaving: Boolean = false,
    val draft: GeminiDraft? = null,
    val portionGrams: Double = 100.0,
    val portionMultiplier: Double = 1.0,
    val selectedMeal: String = TimeUtil.defaultMealForHour(),
    val hasHousehold: Boolean = false,
    val duplicateCandidate: FoodItem? = null,
    val duplicateOwnedByMe: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isLoggedSuccess: Boolean = false
)

class GeminiLoggerViewModel(
    private val geminiRepository: GeminiRepository,
    private val diaryRepository: DiaryRepository,
    private val foodRepository: FoodRepository,
    private val userIdFlow: StateFlow<String>,
    private val householdIdProvider: () -> String? = { null }
) : ViewModel() {

    constructor(
        geminiRepository: GeminiRepository,
        diaryRepository: DiaryRepository,
        foodRepository: FoodRepository,
        userId: String = "local-user",
        householdId: String? = null
    ) : this(
        geminiRepository = geminiRepository,
        diaryRepository = diaryRepository,
        foodRepository = foodRepository,
        userIdFlow = MutableStateFlow(userId),
        householdIdProvider = { householdId }
    )

    private val currentUserId: String
        get() = userIdFlow.value

    private val _uiState = MutableStateFlow(
        GeminiLoggerUiState(hasHousehold = householdIdProvider() != null)
    )
    val uiState: StateFlow<GeminiLoggerUiState> = _uiState.asStateFlow()

    private var pendingSaveRequest: PendingSaveRequest? = null

    fun refreshTier() {
        _uiState.value = _uiState.value.copy(hasHousehold = householdIdProvider() != null)
    }

    fun prepareAddFoodMode() {
        _uiState.value = _uiState.value.copy(
            inputIntent = "label_recipe",
            hasHousehold = householdIdProvider() != null,
            errorMessage = null,
            statusMessage = null
        )
    }

    fun setInputIntent(intent: String) {
        _uiState.value = _uiState.value.copy(inputIntent = intent, errorMessage = null, statusMessage = null)
    }

    fun setCookedWeightGrams(grams: String) {
        _uiState.value = _uiState.value.copy(cookedWeightGrams = grams)
    }

    fun setPromptText(text: String) {
        _uiState.value = _uiState.value.copy(promptText = text, statusMessage = null)
    }

    fun setPortionGrams(grams: Double) {
        _uiState.value = _uiState.value.copy(portionGrams = grams.coerceAtLeast(1.0))
    }

    fun setPortionMultiplier(multiplier: Double) {
        _uiState.value = _uiState.value.copy(portionMultiplier = multiplier.coerceAtLeast(0.01))
    }

    fun setSelectedMeal(meal: String) {
        _uiState.value = _uiState.value.copy(selectedMeal = meal)
    }

    fun updateDraftDetails(
        name: String,
        kcal: Double,
        proteinG: Double?,
        carbsG: Double?,
        fatG: Double?,
        fiberG: Double?,
        sodiumMg: Double?,
        potassiumMg: Double?,
        recipe: FoodRecipe? = _uiState.value.draft?.recipe,
        pieceGrams: Double? = _uiState.value.draft?.pieceGrams
    ) {
        val existing = _uiState.value.draft ?: return
        val updated = if (existing.mode == "library_recipe") {
            existing.copy(
                name = name,
                per100 = Per100Draft(
                    kcal = kcal,
                    proteinG = proteinG,
                    carbsG = carbsG,
                    fatG = fatG,
                    fiberG = fiberG,
                    sodiumMg = sodiumMg,
                    potassiumMg = potassiumMg
                ),
                pieceGrams = pieceGrams?.takeIf { it > 0.0 },
                recipe = recipe?.takeIf { it.isNotEmpty() }
            )
        } else {
            existing.copy(
                name = name,
                kcal = kcal,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                sodiumMg = sodiumMg,
                potassiumMg = potassiumMg
            )
        }
        _uiState.value = _uiState.value.copy(draft = updated)
    }

    private fun combinedPromptText(current: GeminiLoggerUiState): String {
        val cooked = current.cookedWeightGrams.trim().toDoubleOrNull()
        return if (cooked != null && cooked > 0.0) {
            val base = current.promptText.trim()
            if (base.isEmpty()) "Finished cooked weight: ${cooked}g"
            else "$base\nFinished cooked weight: ${cooked}g"
        } else {
            current.promptText
        }
    }

    fun buildWebFallbackPrompt(): String {
        val current = _uiState.value
        return geminiRepository.buildWebFallbackPrompt(
            userMealText = combinedPromptText(current),
            intentMode = current.inputIntent
        )
    }

    fun parsePastedJsonDraft(rawText: String) {
        val trimmed = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (trimmed.isEmpty()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Paste a valid JSON block first.")
            return
        }
        when (val result = GeminiDraftValidator.validateDraftJson(trimmed)) {
            is ValidationResult.Valid -> {
                val d = result.draft
                val initPortion = d.pieceGrams?.takeIf { it > 0.0 } ?: 100.0
                _uiState.value = _uiState.value.copy(
                    errorMessage = null,
                    draft = d,
                    portionGrams = initPortion,
                    portionMultiplier = 1.0
                )
            }
            is ValidationResult.Invalid -> {
                _uiState.value = _uiState.value.copy(
                    draft = null,
                    errorMessage = "Invalid pasted JSON: ${result.reason}"
                )
            }
        }
    }

    fun resolveDuplicateChoice(updateExisting: Boolean) {
        val pending = pendingSaveRequest ?: return
        pendingSaveRequest = null
        _uiState.value = _uiState.value.copy(duplicateCandidate = null, duplicateOwnedByMe = false)
        val resolution = if (updateExisting && pending.targetDuplicate.ownerUserId == currentUserId) {
            DuplicateResolution.UPDATE_EXISTING
        } else {
            DuplicateResolution.SAVE_NEW
        }
        confirmLogEntry(
            dayKey = pending.dayKey,
            saveToMyFoods = pending.saveToMyFoods,
            shareToHousehold = pending.shareToHousehold,
            logToDiary = pending.logToDiary,
            duplicateResolution = resolution,
            targetExistingFood = pending.targetDuplicate,
            onComplete = pending.onComplete
        )
    }

    fun dismissDuplicateChoice() {
        pendingSaveRequest = null
        _uiState.value = _uiState.value.copy(duplicateCandidate = null, duplicateOwnedByMe = false, isSaving = false)
    }

    fun confirmLogEntry(
        dayKey: String,
        saveToMyFoods: Boolean = false,
        shareToHousehold: Boolean = false,
        logToDiary: Boolean = true,
        duplicateResolution: DuplicateResolution = DuplicateResolution.ASK,
        targetExistingFood: FoodItem? = null,
        onComplete: (savedFood: Boolean, loggedToDiary: Boolean) -> Unit = { _, _ -> }
    ) {
        val draft = _uiState.value.draft ?: return
        val grams = _uiState.value.portionGrams
        val meal = _uiState.value.selectedMeal
        val hid = householdIdProvider()
        val effectiveShare = shareToHousehold && hid != null
        val isLibrarySaved = saveToMyFoods && draft.per100 != null

        if (!logToDiary && !isLibrarySaved) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null, statusMessage = null)

            var matchedExisting: FoodItem? = targetExistingFood
            if (isLibrarySaved && duplicateResolution == DuplicateResolution.ASK) {
                val existingFoods = foodRepository.getAvailableFoods(currentUserId, hid)
                val matches = foodRepository.findPotentialDuplicates(draft.name ?: "AI Recipe", existingFoods)
                if (matches.isNotEmpty()) {
                    val topMatch = matches.first()
                    pendingSaveRequest = PendingSaveRequest(
                        dayKey = dayKey,
                        saveToMyFoods = saveToMyFoods,
                        shareToHousehold = shareToHousehold,
                        logToDiary = logToDiary,
                        targetDuplicate = topMatch,
                        onComplete = onComplete
                    )
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        duplicateCandidate = topMatch,
                        duplicateOwnedByMe = topMatch.ownerUserId == currentUserId
                    )
                    return@launch
                }
            }

            if (logToDiary) {
                val snapshot = if (draft.mode == "library_recipe" && draft.per100 != null) {
                    val scale = grams / 100.0
                    val p100 = draft.per100
                    FoodSnapshot(
                        name = draft.name ?: "AI Recipe",
                        kcal = p100.kcal * scale,
                        proteinG = p100.proteinG?.times(scale),
                        carbsG = p100.carbsG?.times(scale),
                        fatG = p100.fatG?.times(scale),
                        fiberG = p100.fiberG?.times(scale),
                        sodiumMg = p100.sodiumMg?.times(scale),
                        potassiumMg = p100.potassiumMg?.times(scale),
                        grams = grams,
                        servingUnit = if (isLibrarySaved) "g" else "portion"
                    )
                } else {
                    val mult = _uiState.value.portionMultiplier
                    FoodSnapshot(
                        name = draft.name ?: "AI Meal",
                        kcal = (draft.kcal ?: 0.0) * mult,
                        proteinG = draft.proteinG?.times(mult),
                        carbsG = draft.carbsG?.times(mult),
                        fatG = draft.fatG?.times(mult),
                        fiberG = draft.fiberG?.times(mult),
                        sodiumMg = draft.sodiumMg?.times(mult),
                        potassiumMg = draft.potassiumMg?.times(mult),
                        grams = grams,
                        servingUnit = "portion"
                    )
                }

                // Unsaved library_recipe entries MUST be logged as "once", never "library"
                diaryRepository.logEntry(
                    userId = currentUserId,
                    dayKey = dayKey,
                    meal = meal,
                    foodSnapshot = snapshot,
                    source = if (isLibrarySaved) "library" else "once"
                )
            }

            if (isLibrarySaved) {
                val newPer100 = Per100(
                    kcal = draft.per100!!.kcal,
                    proteinG = draft.per100.proteinG,
                    carbsG = draft.per100.carbsG,
                    fatG = draft.per100.fatG,
                    fiberG = draft.per100.fiberG,
                    sodiumMg = draft.per100.sodiumMg,
                    potassiumMg = draft.per100.potassiumMg
                )
                val aiUnits = draft.pieceGrams?.takeIf { it > 0.0 }?.let { listOf("piece:$it") }
                if (duplicateResolution == DuplicateResolution.UPDATE_EXISTING &&
                    matchedExisting != null &&
                    matchedExisting.ownerUserId == currentUserId
                ) {
                    val targetVis = if (effectiveShare) "household" else matchedExisting.visibility
                    foodRepository.updateFood(
                        foodId = matchedExisting.id,
                        actingUserId = currentUserId,
                        name = draft.name ?: matchedExisting.name,
                        brand = matchedExisting.brand,
                        per100 = newPer100,
                        visibility = targetVis,
                        householdId = if (targetVis == "household") hid else null,
                        units = aiUnits ?: matchedExisting.units,
                        recipe = draft.recipe ?: matchedExisting.recipe
                    )
                } else {
                    foodRepository.saveFood(
                        userId = currentUserId,
                        householdId = if (effectiveShare) hid else null,
                        name = draft.name ?: "AI Recipe",
                        brand = null,
                        per100 = newPer100,
                        visibility = if (effectiveShare) "household" else "private",
                        units = aiUnits ?: emptyList(),
                        recipe = draft.recipe
                    )
                }
            }

            _uiState.value = GeminiLoggerUiState(
                hasHousehold = hid != null,
                statusMessage = when {
                    logToDiary -> "Logged!"
                    duplicateResolution == DuplicateResolution.UPDATE_EXISTING -> "Updated existing food!"
                    else -> "Saved to My Foods!"
                },
                isLoggedSuccess = true
            )
            onComplete(isLibrarySaved, logToDiary)
        }
    }

    fun clearDraft() {
        pendingSaveRequest = null
        _uiState.value = _uiState.value.copy(
            draft = null,
            duplicateCandidate = null,
            statusMessage = null
        )
    }

    fun resetState() {
        pendingSaveRequest = null
        _uiState.value = GeminiLoggerUiState(hasHousehold = householdIdProvider() != null)
    }
}
