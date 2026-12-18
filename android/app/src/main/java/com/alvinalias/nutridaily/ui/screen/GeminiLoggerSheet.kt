package com.alvinalias.nutridaily.ui.screen

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alvinalias.nutridaily.ai.GeminiDraft
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.ui.viewmodel.GeminiLoggerViewModel
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiLoggerSheet(
    viewModel: GeminiLoggerViewModel,
    dayKey: String,
    onLogCompleted: (savedFood: Boolean, loggedToDiary: Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val clipboardManager = LocalClipboardManager.current

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrEmpty()) {
                viewModel.setPromptText(spokenText)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshTier()
    }

    var promptCopied by remember(uiState.promptText, uiState.cookedWeightGrams, uiState.inputIntent) { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "AI Import", tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Log with AI", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Copy Prompt -> paste into Gemini / ChatGPT (attach plate, nutrition label, or handwritten recipe photos there) -> copy the final JSON -> tap Paste JSON.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }

            uiState.errorMessage?.let { error ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            uiState.statusMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Input Prompt Box
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = when (uiState.inputIntent) {
                            "label_recipe" -> "Recipe / Label mode: type notes (optional) & copy prompt"
                            "restaurant" -> "Restaurant / plate meal: type notes (optional) & copy prompt"
                            else -> "Universal AI prompt: describe or dictate notes (optional), or leave blank"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = uiState.inputIntent == "auto",
                            onClick = { viewModel.setInputIntent("auto") },
                            label = { Text("Auto") }
                        )
                        FilterChip(
                            selected = uiState.inputIntent == "label_recipe",
                            onClick = { viewModel.setInputIntent("label_recipe") },
                            label = { Text("Label / Recipe") }
                        )
                        FilterChip(
                            selected = uiState.inputIntent == "restaurant",
                            onClick = { viewModel.setInputIntent("restaurant") },
                            label = { Text("Restaurant") }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = uiState.promptText,
                            onValueChange = { viewModel.setPromptText(it) },
                            placeholder = {
                                Text(
                                    when (uiState.inputIntent) {
                                        "label_recipe" -> "Optional: dish name or ingredients (or attach photo in AI chat)"
                                        "restaurant" -> "Optional: restaurant meal notes (e.g. shared 50%)"
                                        else -> "Optional: describe food or leave blank if attaching photo in chat"
                                    }
                                )
                            },
                            trailingIcon = {
                                if (uiState.promptText.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setPromptText("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear prompt")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 4
                        )
                        IconButton(
                            onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                }
                                speechLauncher.launch(intent)
                            }
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice Dictation")
                        }
                    }
                    if (uiState.inputIntent == "label_recipe") {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = uiState.cookedWeightGrams,
                            onValueChange = { viewModel.setCookedWeightGrams(it) },
                            label = { Text("Cooked batch weight in grams (optional, for recipes)") },
                            placeholder = { Text("e.g. 740") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(viewModel.buildWebFallbackPrompt()))
                                promptCopied = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Prompt")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (promptCopied) "Copied!" else "Copy Prompt", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text
                                val sourceText = if (!clip.isNullOrBlank()) clip else uiState.promptText
                                viewModel.parsePastedJsonDraft(sourceText)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste JSON")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Paste JSON", maxLines = 1)
                        }
                    }
                }
            }

            // Editable Proposed Draft Review Card
            uiState.draft?.let { draft ->
                if (draft.mode == "library_recipe" || draft.mode == "once") {
                    ReviewDraftCard(
                        draft = draft,
                        portionGrams = uiState.portionGrams,
                        selectedMeal = uiState.selectedMeal,
                        isSaving = uiState.isSaving,
                        hasHousehold = uiState.hasHousehold,
                        onPortionChanged = { viewModel.setPortionGrams(it) },
                        onMealChanged = { viewModel.setSelectedMeal(it) },
                        onDraftEdited = { n, k, p, c, f, fb, na, pot, rec, pieceG ->
                            viewModel.updateDraftDetails(n, k, p, c, f, fb, na, pot, rec, pieceG)
                        },
                        onClearDraft = { viewModel.clearDraft() },
                        onConfirmLog = { saveToMyFoods, shareToHousehold, logToDiary ->
                            viewModel.confirmLogEntry(
                                dayKey = dayKey,
                                saveToMyFoods = saveToMyFoods,
                                shareToHousehold = shareToHousehold,
                                logToDiary = logToDiary,
                                onComplete = { savedFood, logged -> onLogCompleted(savedFood, logged) }
                            )
                        }
                    )
                }
            }

            uiState.duplicateCandidate?.let { dup ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissDuplicateChoice() },
                    title = { Text("Similar Food Already Exists") },
                    text = {
                        Text(
                            "\"${dup.name}\" (${dup.per100.kcal.toInt()} kcal / 100g) is already in ${if (dup.visibility == "household") "Family" else "My Foods"}. " +
                                if (uiState.duplicateOwnedByMe) "Update it in place or save a new copy?"
                                else "Save a separate personal copy?"
                        )
                    },
                    confirmButton = {
                        if (uiState.duplicateOwnedByMe) {
                            Button(onClick = { viewModel.resolveDuplicateChoice(updateExisting = true) }) {
                                Text("Update Existing")
                            }
                        } else {
                            Button(onClick = { viewModel.resolveDuplicateChoice(updateExisting = false) }) {
                                Text("Save as New")
                            }
                        }
                    },
                    dismissButton = {
                        Row {
                            if (uiState.duplicateOwnedByMe) {
                                TextButton(onClick = { viewModel.resolveDuplicateChoice(updateExisting = false) }) {
                                    Text("Save as New")
                                }
                            }
                            TextButton(onClick = { viewModel.dismissDuplicateChoice() }) {
                                Text("Cancel")
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewDraftCard(
    draft: GeminiDraft,
    portionGrams: Double,
    selectedMeal: String,
    isSaving: Boolean,
    hasHousehold: Boolean,
    onPortionChanged: (Double) -> Unit,
    onMealChanged: (String) -> Unit,
    onDraftEdited: (
        name: String,
        kcal: Double,
        proteinG: Double?,
        carbsG: Double?,
        fatG: Double?,
        fiberG: Double?,
        sodiumMg: Double?,
        potassiumMg: Double?,
        recipe: FoodRecipe?,
        pieceGrams: Double?
    ) -> Unit,
    onClearDraft: () -> Unit = {},
    onConfirmLog: (saveToMyFoods: Boolean, shareToHousehold: Boolean, logToDiary: Boolean) -> Unit
) {
    var editingFields by remember { mutableStateOf(false) }
    var nameInput by remember(draft) { mutableStateOf(draft.name ?: "") }
    var kcalInput by remember(draft) { mutableStateOf((draft.per100?.kcal ?: draft.kcal)?.toString() ?: "") }
    var pInput by remember(draft) { mutableStateOf((draft.per100?.proteinG ?: draft.proteinG)?.toString() ?: "") }
    var cInput by remember(draft) { mutableStateOf((draft.per100?.carbsG ?: draft.carbsG)?.toString() ?: "") }
    var fInput by remember(draft) { mutableStateOf((draft.per100?.fatG ?: draft.fatG)?.toString() ?: "") }
    var fbInput by remember(draft) { mutableStateOf((draft.per100?.fiberG ?: draft.fiberG)?.toString() ?: "") }
    var naInput by remember(draft) { mutableStateOf((draft.per100?.sodiumMg ?: draft.sodiumMg)?.toString() ?: "") }
    var kInput by remember(draft) { mutableStateOf((draft.per100?.potassiumMg ?: draft.potassiumMg)?.toString() ?: "") }
    var pieceGramsInput by remember(draft) { mutableStateOf(draft.pieceGrams?.toString() ?: "") }
    var ingredientsInput by remember(draft) { mutableStateOf(draft.recipe?.ingredients?.joinToString("\n") ?: "") }
    var stepsInput by remember(draft) { mutableStateOf(draft.recipe?.steps ?: "") }
    var cookedWeightInput by remember(draft) { mutableStateOf(draft.recipe?.cookedWeightG?.toInt()?.toString() ?: "") }
    var recipeNotesInput by remember(draft) { mutableStateOf(draft.recipe?.notes ?: "") }

    fun commitCurrentEdits() {
        val validKcal = kcalInput.toDoubleOrNull()?.takeIf { it >= 0.0 } ?: (draft.per100?.kcal ?: draft.kcal ?: 0.0)
        val editedRecipe = if (draft.mode == "library_recipe") {
            FoodRecipe(
                ingredients = ingredientsInput.lines().map { it.trim() }.filter { it.isNotEmpty() },
                steps = stepsInput.trim(),
                cookedWeightG = cookedWeightInput.toDoubleOrNull()?.takeIf { it > 0.0 },
                notes = recipeNotesInput.trim()
            ).takeIf { it.isNotEmpty() }
        } else null

        onDraftEdited(
            nameInput.ifBlank { draft.name ?: "Parsed Meal" },
            validKcal,
            pInput.toDoubleOrNull() ?: if (pInput.isBlank()) null else (draft.per100?.proteinG ?: draft.proteinG),
            cInput.toDoubleOrNull() ?: if (cInput.isBlank()) null else (draft.per100?.carbsG ?: draft.carbsG),
            fInput.toDoubleOrNull() ?: if (fInput.isBlank()) null else (draft.per100?.fatG ?: draft.fatG),
            fbInput.toDoubleOrNull() ?: if (fbInput.isBlank()) null else (draft.per100?.fiberG ?: draft.fiberG),
            naInput.toDoubleOrNull() ?: if (naInput.isBlank()) null else (draft.per100?.sodiumMg ?: draft.sodiumMg),
            kInput.toDoubleOrNull() ?: if (kInput.isBlank()) null else (draft.per100?.potassiumMg ?: draft.potassiumMg),
            editedRecipe ?: draft.recipe,
            if (draft.mode == "library_recipe") pieceGramsInput.toDoubleOrNull()?.takeIf { it > 0.0 } ?: draft.pieceGrams else null
        )
    }

    val handleConfirm = { saveToMyFoods: Boolean, shareToHousehold: Boolean, logToDiary: Boolean ->
        commitCurrentEdits()
        onConfirmLog(saveToMyFoods, shareToHousehold, logToDiary)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Proposed Draft Review",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClearDraft) {
                        Text("Clear")
                    }
                    TextButton(
                        onClick = {
                            if (editingFields) commitCurrentEdits()
                            editingFields = !editingFields
                        }
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Draft")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (editingFields) "Done" else "Edit")
                    }
                }
            }

            Surface(
                color = if (draft.mode == "library_recipe") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (draft.mode == "library_recipe") {
                        "Common / Reusable Food (saves per 100g to My Foods)"
                    } else {
                        "One-Time Meal (logs to Today only — skips My Foods)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (draft.mode == "library_recipe") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            if (editingFields) {
                val basisLabel = if (draft.mode == "library_recipe") "per 100g" else "portion"
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = kcalInput,
                    onValueChange = { kcalInput = it },
                    label = { Text("Calories ($basisLabel)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pInput,
                        onValueChange = { pInput = it },
                        label = { Text("Protein g") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cInput,
                        onValueChange = { cInput = it },
                        label = { Text("Carbs g") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fInput,
                        onValueChange = { fInput = it },
                        label = { Text("Fat g") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fbInput,
                        onValueChange = { fbInput = it },
                        label = { Text("Fiber g") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = naInput,
                        onValueChange = { naInput = it },
                        label = { Text("Sodium mg") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = kInput,
                        onValueChange = { kInput = it },
                        label = { Text("Potassium mg") },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (draft.mode == "library_recipe") {
                    OutlinedTextField(
                        value = pieceGramsInput,
                        onValueChange = { pieceGramsInput = it },
                        label = { Text("1 Piece weight g (optional, enables Pieces/Grams)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ingredientsInput,
                        onValueChange = { ingredientsInput = it },
                        label = { Text("Ingredients (one per line)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = stepsInput,
                        onValueChange = { stepsInput = it },
                        label = { Text("Cooking Steps") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cookedWeightInput,
                        onValueChange = { cookedWeightInput = it },
                        label = { Text("Cooked Batch Weight g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = recipeNotesInput,
                        onValueChange = { recipeNotesInput = it },
                        label = { Text("Recipe Notes") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedButton(
                    onClick = {
                        commitCurrentEdits()
                        editingFields = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Done Editing")
                }
            } else {
                Text(
                    text = draft.name ?: "Parsed Meal",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                draft.pieceGrams?.takeIf { it > 0.0 }?.let { pg ->
                    val pgLabel = if (pg % 1.0 == 0.0) pg.toInt().toString() else pg.toString()
                    Text(
                        text = "Piece weight: 1 pc = ${pgLabel}g (enables logging by Pieces or Grams)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                draft.recipe?.takeIf { it.isNotEmpty() }?.let { rec ->
                    val summaryParts = buildList {
                        if (rec.ingredients.isNotEmpty()) add("${rec.ingredients.size} ingredients")
                        if (rec.steps.isNotBlank()) add("cooking steps")
                        rec.cookedWeightG?.let { add("${it.toInt()}g batch") }
                    }
                    if (summaryParts.isNotEmpty()) {
                        Text(
                            text = "Recipe saved with food: ${summaryParts.joinToString(" · ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Text(text = "Meal Category:", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("breakfast", "lunch", "dinner", "snack").forEach { meal ->
                    FilterChip(
                        selected = selectedMeal == meal,
                        onClick = { onMealChanged(meal) },
                        label = { Text(meal.capitalizeFirstLetter()) }
                    )
                }
            }

            if (draft.mode == "library_recipe") {
                var gramsField by remember(portionGrams) { mutableStateOf(portionGrams.toInt().toString()) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Log Portion (if logging today): ${portionGrams.toInt()} g", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = gramsField,
                            onValueChange = { txt ->
                                gramsField = txt
                                txt.toDoubleOrNull()?.takeIf { it > 0.0 }?.let(onPortionChanged)
                            },
                            label = { Text("Grams") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.width(100.dp)
                        )
                    }
                    draft.pieceGrams?.takeIf { it > 0.0 }?.let { pg ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 3).forEach { count ->
                                val targetGrams = count * pg
                                FilterChip(
                                    selected = kotlin.math.abs(portionGrams - targetGrams) < 0.5,
                                    onClick = { onPortionChanged(targetGrams) },
                                    label = { Text("${count}x (${targetGrams.toInt()}g)") }
                                )
                            }
                        }
                    }
                    Slider(
                        value = portionGrams.toFloat().coerceIn(10f, 500f),
                        onValueChange = { onPortionChanged(it.toDouble()) },
                        valueRange = 10f..500f
                    )
                }
            }

            val baseKcal = draft.per100?.kcal ?: draft.kcal ?: 0.0
            val baseP = draft.per100?.proteinG ?: draft.proteinG
            val baseC = draft.per100?.carbsG ?: draft.carbsG
            val baseF = draft.per100?.fatG ?: draft.fatG
            val atwaterWarn = NutritionMath.atwaterMismatchWarning(baseKcal, baseP, baseC, baseF)
            if (atwaterWarn != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$atwaterWarn (${if (draft.mode == "library_recipe") "per 100g" else "portion"})",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            val scale = if (draft.mode == "library_recipe") portionGrams / 100.0 else 1.0
            val kcal = baseKcal * scale
            val p = baseP?.times(scale)
            val c = baseC?.times(scale)
            val f = baseF?.times(scale)
            val na = (draft.per100?.sodiumMg ?: draft.sodiumMg)?.times(scale)
            val k = (draft.per100?.potassiumMg ?: draft.potassiumMg)?.times(scale)

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val basisText = if (draft.mode == "library_recipe") "${formatCleanDecimal(portionGrams)} g portion" else "Total portion"
                    val pStr = p?.let { formatCleanDecimal(it) } ?: "—"
                    val cStr = c?.let { formatCleanDecimal(it) } ?: "—"
                    val fStr = f?.let { formatCleanDecimal(it) } ?: "—"
                    val naStr = na?.let { formatCleanDecimal(it) } ?: "—"
                    val kStr = k?.let { formatCleanDecimal(it) } ?: "—"
                    Text(text = "$basisText: ${formatCleanDecimal(kcal)} kcal", fontWeight = FontWeight.Bold)
                    Text(text = "P: $pStr g  C: $cStr g  F: $fStr g")
                    Text(
                        text = "Na: $naStr mg  K: $kStr mg",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (draft.mode == "library_recipe") {
                        Text(
                            text = "Saved as: ${formatCleanDecimal(baseKcal)} kcal / 100g",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (draft.mode == "library_recipe") {
                var saveToMyFoods by remember(draft) { mutableStateOf(true) }
                var shareToHousehold by remember(draft) { mutableStateOf(false) }
                var logToDiary by remember(draft) { mutableStateOf(false) }

                Text(text = "Options:", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = saveToMyFoods,
                        onClick = { saveToMyFoods = !saveToMyFoods },
                        label = { Text("Save to My Foods") }
                    )
                    if (hasHousehold) {
                        FilterChip(
                            selected = shareToHousehold,
                            onClick = { shareToHousehold = !shareToHousehold },
                            label = { Text("Share to Family") }
                        )
                    }
                    FilterChip(
                        selected = logToDiary,
                        onClick = { logToDiary = !logToDiary },
                        label = { Text("Log to Today") }
                    )
                }

                AnimatedVisibility(visible = logToDiary) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "Meal Category:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("breakfast", "lunch", "dinner", "snack").forEach { meal ->
                                FilterChip(
                                    selected = selectedMeal == meal,
                                    onClick = { onMealChanged(meal) },
                                    label = { Text(meal.capitalizeFirstLetter()) }
                                )
                            }
                        }

                        var gramsField by remember(portionGrams) { mutableStateOf(portionGrams.toInt().toString()) }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "Log Portion: ${portionGrams.toInt()} g", style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(
                                    value = gramsField,
                                    onValueChange = { txt ->
                                        gramsField = txt
                                        txt.toDoubleOrNull()?.takeIf { it > 0.0 }?.let(onPortionChanged)
                                    },
                                    label = { Text("Grams") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.width(100.dp)
                                )
                            }
                            draft.pieceGrams?.takeIf { it > 0.0 }?.let { pg ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(1, 2, 3).forEach { count ->
                                        val targetGrams = count * pg
                                        FilterChip(
                                            selected = kotlin.math.abs(portionGrams - targetGrams) < 0.5,
                                            onClick = { onPortionChanged(targetGrams) },
                                            label = { Text("${count}x (${targetGrams.toInt()}g)") }
                                        )
                                    }
                                }
                            }
                            Slider(
                                value = portionGrams.toFloat().coerceIn(10f, 500f),
                                onValueChange = { onPortionChanged(it.toDouble()) },
                                valueRange = 10f..500f
                            )
                        }
                    }
                }

                val isActionValid = saveToMyFoods || logToDiary
                val buttonText = when {
                    saveToMyFoods && shareToHousehold && logToDiary -> "Save, Share & Log"
                    saveToMyFoods && shareToHousehold -> "Save & Share to Family"
                    saveToMyFoods && logToDiary -> "Save & Log"
                    saveToMyFoods -> "Save to My Foods"
                    logToDiary -> "Log Today Only"
                    else -> "Select an action above"
                }
                Button(
                    onClick = { handleConfirm(saveToMyFoods, shareToHousehold, logToDiary) },
                    enabled = !isSaving && isActionValid,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(buttonText)
                }
            } else {
                Text(text = "Meal Category:", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("breakfast", "lunch", "dinner", "snack").forEach { meal ->
                        FilterChip(
                            selected = selectedMeal == meal,
                            onClick = { onMealChanged(meal) },
                            label = { Text(meal.capitalizeFirstLetter()) }
                        )
                    }
                }
                Button(
                    onClick = { handleConfirm(false, false, true) },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Log One-Time Meal Today")
                }
            }
        }
    }
}

private fun String.capitalizeFirstLetter(): String {
    return this.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
}

private fun formatCleanDecimal(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
