package com.alvinalias.nutridaily.ui.screen

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alvinalias.nutridaily.data.repository.GeminiRepository
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.domain.model.Per100
import com.alvinalias.nutridaily.domain.util.TimeUtil
import com.alvinalias.nutridaily.ui.theme.NutriColors
import com.alvinalias.nutridaily.ui.viewmodel.MyFoodsViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private data class PendingDuplicateCreate(
    val existingFood: FoodItem,
    val name: String,
    val brand: String?,
    val per100: Per100,
    val visibility: String,
    val units: List<String>,
    val recipe: FoodRecipe?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyFoodsScreen(
    viewModel: MyFoodsViewModel,
    selectedDayKey: String = "",
    defaultMeal: String? = null,
    onFoodLoggedToToday: () -> Unit = {},
    onNavigateToAddFoodWithAi: () -> Unit = {},
    onRefreshFamilyPool: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    var selectedFoodIds by remember { mutableStateOf(emptySet<String>()) }
    var showAddChoiceDialog by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogBatchMode by remember { mutableStateOf(false) }
    var editingFood by remember { mutableStateOf<FoodItem?>(null) }
    var loggingFood by remember { mutableStateOf<FoodItem?>(null) }
    var viewingRecipeFood by remember { mutableStateOf<FoodItem?>(null) }
    var deletingFood by remember { mutableStateOf<FoodItem?>(null) }
    var pendingDuplicateCreate by remember { mutableStateOf<PendingDuplicateCreate?>(null) }
    var pendingOverwriteImport by remember { mutableStateOf<Triple<FoodItem, FoodItem, String>?>(null) } // existingLocal, poolSource, ownerLabel
    var pendingDeviationNotice by remember { mutableStateOf<Triple<FoodItem, FoodItem?, String>?>(null) } // localFood, poolSource?, ownerLabel
    var allExpanded by remember(uiState.filterVisibility) { mutableStateOf(false) }
    var cardExpandOverrides by remember(uiState.filterVisibility) { mutableStateOf(emptyMap<String, Boolean>()) }

    LaunchedEffect(uiState.statusNotice) {
        val msg = uiState.statusNotice
        if (!msg.isNullOrBlank()) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearStatusNotice()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        text = "My Foods & Family Recipes",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (uiState.filteredFoods.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                allExpanded = !allExpanded
                                cardExpandOverrides = emptyMap()
                            }
                        ) {
                            Icon(
                                imageVector = if (allExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                                contentDescription = if (allExpanded) "Collapse All" else "Expand All",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (allExpanded) "Collapse All" else "Expand All", maxLines = 1, softWrap = false)
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddChoiceDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Custom Food")
            }
        }
    ) { paddingValues ->
        val listState = rememberLazyListState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            uiState.errorMessage?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.dismissError() }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (selectedFoodIds.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedFoodIds.size} Selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(
                                onClick = {
                                    val selFoods = uiState.allFoods.filter { it.id in selectedFoodIds }
                                    val batchPrompt = GeminiRepository().buildBatchFoodsUpdatePrompt(selFoods)
                                    clipboardManager.setText(AnnotatedString(batchPrompt))
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Batch Update Prompt copied! Paste into Gemini/ChatGPT.")
                                    }
                                }
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Selected Prompt")
                            }
                            TextButton(onClick = { selectedFoodIds = emptySet() }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                label = { Text("Search") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = uiState.filterVisibility == "all",
                    onClick = { viewModel.setFilterVisibility("all") },
                    label = { Text("All") }
                )
                FilterChip(
                    selected = uiState.filterVisibility == "staples",
                    onClick = { viewModel.setFilterVisibility("staples") },
                    label = { Text("★ Staples") }
                )
                FilterChip(
                    selected = uiState.filterVisibility == "private",
                    onClick = { viewModel.setFilterVisibility("private") },
                    label = { Text("Private") }
                )
                FilterChip(
                    selected = uiState.filterVisibility == "household",
                    onClick = {
                        viewModel.setFilterVisibility("household")
                        onRefreshFamilyPool()
                    },
                    label = { Text("Family Pool") }
                )
            }

            if (uiState.filterVisibility == "household") {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Shared household recipes · Tap Import to My Foods before logging or customizing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (uiState.filteredFoods.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "No foods found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(uiState.filteredFoods, key = { it.id }) { food ->
                        val isExpanded = cardExpandOverrides[food.id] ?: allExpanded
                        val isCardCollapsed = !isExpanded
                        val toggleCardExpand: () -> Unit = {
                            cardExpandOverrides = cardExpandOverrides + (food.id to !isExpanded)
                        }
                        val isOwner = food.ownerUserId == uiState.currentUserId
                        val canLog = isOwner
                        val ownerLabel = when {
                            isOwner -> "You"
                            food.visibility == "household" -> uiState.memberAliases[food.ownerUserId]?.takeIf { it.isNotBlank() }
                                ?: "Member (${food.ownerUserId.take(6)})"
                            else -> "Member"
                        }
                        val importProv = if (isOwner) food.importProvenance() else null
                        val poolSource = importProv?.let { prov ->
                            uiState.allFoods.find { it.id == prov.sourceFoodId && it.visibility == "household" }
                        }
                        val importOwnerLabel = importProv?.let { prov ->
                            uiState.memberAliases[prov.sourceOwnerId]?.takeIf { it.isNotBlank() }
                                ?: "Member (${prov.sourceOwnerId.take(6)})"
                        }
                        val poolUpdated = importProv != null && poolSource != null && poolSource.version > importProv.importedVersion
                        val unackedPoolUpdate = importProv != null && poolSource != null &&
                            poolSource.version > maxOf(importProv.importedVersion, importProv.acknowledgedVersion)
                        val existingImportedForPoolItem = if (!isOwner && food.visibility == "household") {
                            uiState.allFoods.firstOrNull {
                                it.ownerUserId == uiState.currentUserId &&
                                    it.importProvenance()?.sourceFoodId == food.id
                            }
                        } else null

                        FoodItemCard(
                            food = food,
                            isOwner = isOwner,
                            canLog = canLog,
                            isSelected = food.id in selectedFoodIds,
                            onToggleSelect = {
                                selectedFoodIds = if (food.id in selectedFoodIds) selectedFoodIds - food.id else selectedFoodIds + food.id
                            },
                            ownerLabel = ownerLabel,
                            importOwnerLabel = importOwnerLabel,
                            isLocalModified = importProv?.localModified == true,
                            isPoolUpdated = unackedPoolUpdate,
                            hasDeviationAlert = (importProv?.localModified == true) || unackedPoolUpdate,
                            isAlreadyImported = existingImportedForPoolItem != null,
                            isStaple = food.id in uiState.stapleFoodIds,
                            isCollapsed = isCardCollapsed,
                            onToggleExpand = toggleCardExpand,
                            onDeviationAlertClick = if (importOwnerLabel != null && ((importProv?.localModified == true) || unackedPoolUpdate)) {
                                { pendingDeviationNotice = Triple(food, poolSource, importOwnerLabel) }
                            } else null,
                            onToggleStaple = { viewModel.toggleStaple(food) },
                            onViewRecipe = { viewingRecipeFood = food },
                            onLog = { loggingFood = food },
                            onEdit = { editingFood = food },
                            onToggleShare = { viewModel.toggleVisibility(food) },
                            onSyncFromPool = if (poolUpdated && poolSource != null) {
                                val ownerName = importOwnerLabel ?: "Member"
                                {
                                    if (importProv?.localModified == true) {
                                        pendingOverwriteImport = Triple(food, poolSource, ownerName)
                                    } else {
                                        viewModel.overwriteImportedFromPool(food.id, poolSource)
                                    }
                                }
                            } else null,
                            onDuplicate = {
                                if (existingImportedForPoolItem != null) {
                                    pendingOverwriteImport = Triple(existingImportedForPoolItem, food, ownerLabel)
                                } else {
                                    viewModel.duplicateFood(food)
                                }
                            },
                            onDelete = { deletingFood = food }
                        )
                    }
                }
            }
        }

        if (showAddChoiceDialog) {
            AlertDialog(
                onDismissRequest = { showAddChoiceDialog = false },
                title = { Text("Add to My Foods") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Pick the fastest way for what you have:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                showAddChoiceDialog = false
                                onNavigateToAddFoodWithAi()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.height(0.dp))
                            Text("  Add with AI Prompt (Label / Recipe)")
                        }
                        OutlinedButton(
                            onClick = {
                                showAddChoiceDialog = false
                                addDialogBatchMode = true
                                showAddDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Copy Box / Recipe Totals (Auto Per 100g)")
                        }
                        OutlinedButton(
                            onClick = {
                                showAddChoiceDialog = false
                                addDialogBatchMode = false
                                showAddDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Manual Entry (Per 100g)")
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showAddChoiceDialog = false }) { Text("Cancel") }
                }
            )
        }

        if (showAddDialog) {
            FoodEditorDialog(
                title = "Add New Food",
                initialFood = null,
                initialBatchMode = addDialogBatchMode,
                hasHousehold = uiState.activeHouseholdId != null,
                onDismiss = { showAddDialog = false },
                onConfirm = { name, brand, per100, visibility, units, recipe ->
                    val duplicates = viewModel.findDuplicates(name)
                    if (duplicates.isNotEmpty()) {
                        pendingDuplicateCreate = PendingDuplicateCreate(
                            existingFood = duplicates.first(),
                            name = name,
                            brand = brand,
                            per100 = per100,
                            visibility = visibility,
                            units = units,
                            recipe = recipe
                        )
                    } else {
                        viewModel.createFood(name, brand, per100, visibility, units, recipe)
                    }
                    showAddDialog = false
                }
            )
        }

        pendingDuplicateCreate?.let { pending ->
            val canUpdate = pending.existingFood.ownerUserId == uiState.currentUserId
            AlertDialog(
                onDismissRequest = { pendingDuplicateCreate = null },
                title = { Text("Similar Food Already Exists", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "\"${pending.existingFood.name}\" (${pending.existingFood.per100.kcal.toInt()} kcal/100g) is already in ${if (pending.existingFood.visibility == "household") "Family" else "My Foods"}."
                        )
                        if (!canUpdate) {
                            Text(
                                "This item is shared by a household member, so you can save your version as a new private food.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canUpdate) {
                            Button(
                                onClick = {
                                    viewModel.updateFood(
                                        foodId = pending.existingFood.id,
                                        name = pending.name,
                                        brand = pending.brand,
                                        per100 = pending.per100,
                                        visibility = pending.visibility,
                                        units = pending.units,
                                        recipe = pending.recipe
                                    )
                                    pendingDuplicateCreate = null
                                }
                            ) {
                                Text("Update Existing")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.createFood(
                                    name = pending.name,
                                    brand = pending.brand,
                                    per100 = pending.per100,
                                    visibility = pending.visibility,
                                    units = pending.units,
                                    recipe = pending.recipe
                                )
                                pendingDuplicateCreate = null
                            }
                        ) {
                            Text("Save as New")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDuplicateCreate = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        editingFood?.let { food ->
            FoodEditorDialog(
                title = "Edit Food",
                initialFood = food,
                initialBatchMode = false,
                hasHousehold = uiState.activeHouseholdId != null,
                onDismiss = { editingFood = null },
                onConfirm = { name, brand, per100, visibility, units, recipe ->
                    viewModel.updateFood(food.id, name, brand, per100, visibility, units, recipe)
                    editingFood = null
                }
            )
        }

        viewingRecipeFood?.let { food ->
            val canEdit = food.ownerUserId == uiState.currentUserId
            val canLog = canEdit
            RecipeViewerDialog(
                food = food,
                canEdit = canEdit,
                canLog = canLog,
                onDismiss = { viewingRecipeFood = null },
                onLog = {
                    viewingRecipeFood = null
                    loggingFood = food
                },
                onImport = {
                    viewModel.duplicateFood(food)
                    viewingRecipeFood = null
                },
                onEdit = if (canEdit) {
                    {
                        viewingRecipeFood = null
                        editingFood = food
                    }
                } else null
            )
        }

        loggingFood?.let { food ->
            LogFoodQuantityDialog(
                food = food,
                initialMeal = defaultMeal ?: TimeUtil.defaultMealForHour(),
                onDismiss = { loggingFood = null },
                onConfirm = { grams, meal ->
                    if (selectedDayKey.isNotBlank()) {
                        viewModel.logFoodToDay(food, selectedDayKey, grams, meal) {
                            onFoodLoggedToToday()
                        }
                    }
                    loggingFood = null
                }
            )
        }

        deletingFood?.let { food ->
            AlertDialog(
                onDismissRequest = { deletingFood = null },
                title = { Text("Delete \"${food.name}\"?") },
                text = {
                    Text("This removes the food from your library. Past logged entries keep their snapshot and remain intact.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteFood(food.id)
                            deletingFood = null
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletingFood = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        pendingOverwriteImport?.let { (localFood, poolSource, sourceOwnerName) ->
            val localMod = localFood.importProvenance()?.localModified == true
            val newerInPool = poolSource.version > (localFood.importProvenance()?.importedVersion ?: 1)
            AlertDialog(
                onDismissRequest = { pendingOverwriteImport = null },
                title = { Text(if (localMod) "Overwrite Local Changes?" else "Update Imported Food?") },
                text = {
                    Text(
                        when {
                            localMod && newerInPool -> "You edited \"${localFood.name}\" locally and $sourceOwnerName also updated it in Family Pool. Overwrite your copy with $sourceOwnerName's version or import a separate copy?"
                            localMod -> "You have local edits on \"${localFood.name}\" (originally from $sourceOwnerName). Overwrite your copy or save a second copy?"
                            else -> "You already imported \"${localFood.name}\" from $sourceOwnerName. Overwrite your existing copy with the Family Pool version or import a separate copy?"
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.overwriteImportedFromPool(localFood.id, poolSource)
                            pendingOverwriteImport = null
                        }
                    ) {
                        Text("Overwrite Mine")
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                viewModel.duplicateFood(poolSource)
                                pendingOverwriteImport = null
                            }
                        ) { Text("New Copy") }
                        TextButton(onClick = { pendingOverwriteImport = null }) {
                            Text("Cancel")
                        }
                    }
                }
            )
        }

        pendingDeviationNotice?.let { (localFood, poolSource, sourceOwnerName) ->
            val prov = localFood.importProvenance()
            val localMod = prov?.localModified == true
            val newerPool = poolSource != null && prov != null && poolSource.version > maxOf(prov.importedVersion, prov.acknowledgedVersion)
            AlertDialog(
                onDismissRequest = { pendingDeviationNotice = null },
                title = { Text("Imported Recipe Changed") },
                text = {
                    Text(
                        when {
                            localMod && newerPool -> "You modified \"${localFood.name}\" locally and $sourceOwnerName updated it in Family Pool. Keep yours and hide \"!\", or sync the pool version?"
                            newerPool -> "$sourceOwnerName updated \"${localFood.name}\" in Family Pool. Sync the update or dismiss \"!\" if you want to keep your current copy?"
                            else -> "You customized \"${localFood.name}\" after importing from $sourceOwnerName. Dismiss \"!\" to keep your changes without the badge."
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.dismissImportDeviation(localFood.id, poolSource?.version)
                            pendingDeviationNotice = null
                        }
                    ) {
                        Text("Dismiss !")
                    }
                },
                dismissButton = {
                    Row {
                        val syncSource = poolSource
                        if (newerPool && syncSource != null) {
                            TextButton(
                                onClick = {
                                    pendingDeviationNotice = null
                                    if (prov?.localModified == true) {
                                        pendingOverwriteImport = Triple(localFood, syncSource, sourceOwnerName)
                                    } else {
                                        viewModel.overwriteImportedFromPool(localFood.id, syncSource)
                                    }
                                }
                            ) { Text("Sync Update") }
                        }
                        TextButton(onClick = { pendingDeviationNotice = null }) {
                            Text("Cancel")
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodItemCard(
    food: FoodItem,
    isOwner: Boolean,
    canLog: Boolean = true,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    ownerLabel: String = "You",
    importOwnerLabel: String? = null,
    isLocalModified: Boolean = false,
    isPoolUpdated: Boolean = false,
    hasDeviationAlert: Boolean = false,
    isAlreadyImported: Boolean = false,
    isStaple: Boolean,
    isCollapsed: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    onDeviationAlertClick: (() -> Unit)? = null,
    onToggleStaple: () -> Unit,
    onViewRecipe: () -> Unit,
    onLog: () -> Unit,
    onEdit: () -> Unit,
    onToggleShare: () -> Unit,
    onSyncFromPool: (() -> Unit)? = null,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    if (isCollapsed && onToggleExpand != null) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = food.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (hasDeviationAlert && onDeviationAlertClick != null) {
                    Surface(
                        shape = CircleShape,
                        color = NutriColors.amberContainer(),
                        modifier = Modifier
                            .size(22.dp)
                            .clickable(onClick = onDeviationAlertClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "!",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = NutriColors.amberColor()
                            )
                        }
                    }
                }
                Text(
                    text = "${food.per100.kcal.toInt()} kcal",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                if (canLog) {
                    IconButton(onClick = onLog) {
                        Icon(
                            Icons.Default.AddCircleOutline,
                            contentDescription = "Log to Today",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    IconButton(onClick = onDuplicate) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Import to My Foods",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = "Expand Food Details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        return
    }

    val hasRecipe = food.recipe?.isNotEmpty() == true
    val pieceG = food.pieceGrams()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Full-width Food Name + Staple Star + Log (+) when allowed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (onToggleExpand != null) Modifier.clickable(onClick = onToggleExpand) else Modifier),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onToggleSelect != null) {
                    androidx.compose.material3.Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.size(28.dp).padding(end = 4.dp)
                    )
                }
                Text(
                    text = food.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canLog) {
                        IconButton(onClick = onToggleStaple) {
                            Icon(
                                imageVector = if (isStaple) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = if (isStaple) "Remove from Staples" else "Mark as Staple",
                                tint = if (isStaple) NutriColors.starColor() else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onLog) {
                            Icon(
                                Icons.Default.AddCircleOutline,
                                contentDescription = "Log to Today",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (onToggleExpand != null) {
                        Icon(
                            imageVector = Icons.Default.ExpandLess,
                            contentDescription = "Collapse Food Details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Row 2: Non-wrapping Visibility / Provenance / Staple badges + Brand
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (food.visibility) {
                        "household" -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            when (food.visibility) {
                                "household" -> Icons.Default.Group
                                else -> Icons.Default.Lock
                            },
                            contentDescription = food.visibility,
                            modifier = Modifier.height(13.dp)
                        )
                        Text(
                            text = when {
                                food.visibility == "household" && isOwner -> " Family Pool (You)"
                                food.visibility == "household" -> " Shared by $ownerLabel"
                                else -> " Private"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (importOwnerLabel != null) {
                    val deviated = isLocalModified || isPoolUpdated
                    val statusSuffix = when {
                        isLocalModified && isPoolUpdated -> " · Modified & Pool updated"
                        isLocalModified -> " · Modified"
                        isPoolUpdated -> " · Pool updated"
                        else -> ""
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (deviated) NutriColors.amberContainer() else MaterialTheme.colorScheme.primaryContainer,
                        modifier = if (deviated && onDeviationAlertClick != null) {
                            Modifier.clickable(onClick = onDeviationAlertClick)
                        } else Modifier
                    ) {
                        Text(
                            text = "From $importOwnerLabel$statusSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (deviated) NutriColors.amberColor() else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (isStaple) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "★ Staple",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (food.recipe != null && (food.recipe.cookedWeightG == null || food.recipe.notes.contains("assumed", ignoreCase = true))) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NutriColors.amberContainer()
                    ) {
                        Text(
                            text = "⚠️ Assumed Weight",
                            style = MaterialTheme.typography.labelSmall,
                            color = NutriColors.amberColor(),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                food.brand?.takeIf { it.isNotBlank() }?.let { brand ->
                    Text(
                        text = brand,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            // Row 3: Nutrition & piece-unit summary (coverage-honest: "—" for nulls)
            val pTxt = food.per100.proteinG?.toInt()?.let { "${it}g" } ?: "—"
            val cTxt = food.per100.carbsG?.toInt()?.let { "${it}g" } ?: "—"
            val fTxt = food.per100.fatG?.toInt()?.let { "${it}g" } ?: "—"
            val unitSuffix = pieceG?.let { " · 1 pc = ${formatCleanDecimal(it)}g" } ?: ""
            Text(
                text = "${food.per100.kcal.toInt()} kcal / 100g · P: $pTxt · C: $cTxt · F: $fTxt$unitSuffix",
                style = MaterialTheme.typography.bodySmall
            )

            // Row 4: Balanced Actions Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hasRecipe) {
                        OutlinedButton(onClick = onViewRecipe) {
                            Text("Recipe", maxLines = 1)
                        }
                    }
                    if (isOwner) {
                        TextButton(onClick = onToggleShare) {
                            Text(if (food.visibility == "household") "Make Private" else "Share Family", maxLines = 1)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isOwner) {
                        if (onSyncFromPool != null) {
                            TextButton(onClick = onSyncFromPool) {
                                Text("Sync Update", maxLines = 1, softWrap = false)
                            }
                        }
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Food")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Food", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onDuplicate) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate to My Foods")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onDuplicate,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.height(16.dp))
                            Spacer(modifier = Modifier.height(0.dp))
                            Text(
                                text = if (isAlreadyImported) " Update / Re-import" else " Import to My Foods",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogFoodQuantityDialog(
    food: FoodItem,
    initialMeal: String = TimeUtil.defaultMealForHour(),
    onDismiss: () -> Unit,
    onConfirm: (grams: Double, meal: String) -> Unit
) {
    val pieceGrams = food.pieceGrams()
    var usePieces by remember(food) { mutableStateOf(pieceGrams != null) }
    var amountText by remember(food) { mutableStateOf(if (pieceGrams != null) "1" else "100") }
    var meal by remember(food, initialMeal) { mutableStateOf(initialMeal) }

    val rawAmount = amountText.toDoubleOrNull()
    val totalGrams = if (usePieces && pieceGrams != null) {
        rawAmount?.times(pieceGrams)
    } else {
        rawAmount
    }
    val valid = totalGrams != null && totalGrams > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log ${food.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pieceGrams != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = usePieces,
                            onClick = {
                                usePieces = true
                                amountText = "1"
                            },
                            label = { Text("Pieces (${formatCleanDecimal(pieceGrams)}g)") }
                        )
                        FilterChip(
                            selected = !usePieces,
                            onClick = {
                                usePieces = false
                                amountText = "100"
                            },
                            label = { Text("Grams") }
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(if (usePieces && pieceGrams != null) "Number of pieces *" else "Portion (grams) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val presets = if (usePieces && pieceGrams != null) listOf("0.5", "1", "2", "3") else listOf("50", "100", "150", "200")
                    presets.forEach { preset ->
                        FilterChip(
                            selected = amountText == preset,
                            onClick = { amountText = preset },
                            label = { Text(if (usePieces && pieceGrams != null) "${preset}x" else "${preset}g") }
                        )
                    }
                }
                if (valid) {
                    val gramsVal = totalGrams!!
                    val estKcal = (food.per100.kcal * (gramsVal / 100.0)).toInt()
                    Text(
                        "Total: ${gramsVal.toInt()} g · Estimated: $estKcal kcal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("breakfast", "lunch", "dinner", "snack").forEach { m ->
                        FilterChip(
                            selected = meal == m,
                            onClick = { meal = m },
                            label = { Text(m.replaceFirstChar { it.titlecase(Locale.US) }) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = { onConfirm(totalGrams!!, meal) }) {
                Text("Log to Diary")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RecipeViewerDialog(
    food: FoodItem,
    canEdit: Boolean,
    canLog: Boolean = true,
    onDismiss: () -> Unit,
    onLog: () -> Unit,
    onImport: () -> Unit = {},
    onEdit: (() -> Unit)?
) {
    val recipe = food.recipe ?: FoodRecipe()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${food.name} — Recipe") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${food.per100.kcal.toInt()} kcal / 100g" +
                        (recipe.cookedWeightG?.let { " · Cooked batch: ${it.toInt()} g" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (recipe.ingredients.isNotEmpty()) {
                    Text("Ingredients", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        recipe.ingredients.forEach { item ->
                            Text("• $item", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (recipe.steps.isNotBlank()) {
                    Text("Steps", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(recipe.steps, style = MaterialTheme.typography.bodyMedium)
                }

                if (recipe.notes.isNotBlank()) {
                    Text("Notes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(recipe.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            if (canLog) {
                Button(onClick = onLog) {
                    Text("Log Portion")
                }
            } else {
                Button(onClick = onImport) {
                    Text("Import to My Foods")
                }
            }
        },
        dismissButton = {
            Row {
                if (canEdit && onEdit != null) {
                    TextButton(onClick = onEdit) { Text("Edit") }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
fun FoodEditorDialog(
    title: String,
    initialFood: FoodItem?,
    initialBatchMode: Boolean = false,
    hasHousehold: Boolean,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    onConfirm: (name: String, brand: String?, per100: Per100, visibility: String, units: List<String>, recipe: FoodRecipe?) -> Unit
) {
    var name by remember { mutableStateOf(initialFood?.name ?: "") }
    var brand by remember { mutableStateOf(initialFood?.brand ?: "") }
    var useBatchOrServing by remember { mutableStateOf(initialBatchMode) }
    var basisWeightText by remember { mutableStateOf("") }
    var kcalText by remember { mutableStateOf(initialFood?.per100?.kcal?.toString() ?: "") }
    var proteinText by remember { mutableStateOf(initialFood?.per100?.proteinG?.toString() ?: "") }
    var carbsText by remember { mutableStateOf(initialFood?.per100?.carbsG?.toString() ?: "") }
    var fatText by remember { mutableStateOf(initialFood?.per100?.fatG?.toString() ?: "") }
    var fiberText by remember { mutableStateOf(initialFood?.per100?.fiberG?.toString() ?: "") }
    var naText by remember { mutableStateOf(initialFood?.per100?.sodiumMg?.toString() ?: "") }
    var kText by remember { mutableStateOf(initialFood?.per100?.potassiumMg?.toString() ?: "") }
    var pieceWeightText by remember { mutableStateOf(initialFood?.pieceGrams()?.let { formatCleanDecimal(it) } ?: "") }
    var ingredientsText by remember { mutableStateOf(initialFood?.recipe?.ingredients?.joinToString("\n") ?: "") }
    var stepsText by remember { mutableStateOf(initialFood?.recipe?.steps ?: "") }
    var recipeCookedWeightText by remember { mutableStateOf(initialFood?.recipe?.cookedWeightG?.let { formatCleanDecimal(it) } ?: "") }
    var recipeNotesText by remember { mutableStateOf(initialFood?.recipe?.notes ?: "") }
    var isHousehold by remember { mutableStateOf(initialFood?.visibility == "household") }

    val parsedKcal = kcalText.toDoubleOrNull()
    val basisGrams = if (useBatchOrServing) basisWeightText.toDoubleOrNull() else 100.0
    val resolvedPer100 = if (basisGrams != null && basisGrams > 0.0 && parsedKcal != null && parsedKcal >= 0.0) {
        if (useBatchOrServing) {
            NutritionMath.per100FromBatchTotals(
                weightGrams = basisGrams,
                kcal = parsedKcal,
                proteinG = proteinText.toDoubleOrNull(),
                carbsG = carbsText.toDoubleOrNull(),
                fatG = fatText.toDoubleOrNull(),
                fiberG = fiberText.toDoubleOrNull(),
                sodiumMg = naText.toDoubleOrNull(),
                potassiumMg = kText.toDoubleOrNull()
            )
        } else {
            Per100(
                kcal = parsedKcal,
                proteinG = proteinText.toDoubleOrNull(),
                carbsG = carbsText.toDoubleOrNull(),
                fatG = fatText.toDoubleOrNull(),
                fiberG = fiberText.toDoubleOrNull(),
                sodiumMg = naText.toDoubleOrNull(),
                potassiumMg = kText.toDoubleOrNull()
            )
        }
    } else null
    val isValid = name.isNotBlank() && resolvedPer100 != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Food Name *") })
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text("Brand (Optional)") })

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !useBatchOrServing,
                        onClick = { useBatchOrServing = false },
                        label = { Text("Per 100g") }
                    )
                    FilterChip(
                        selected = useBatchOrServing,
                        onClick = { useBatchOrServing = true },
                        label = { Text("Per Serving / Batch") }
                    )
                }

                if (useBatchOrServing) {
                    OutlinedTextField(
                        value = basisWeightText,
                        onValueChange = { basisWeightText = it },
                        label = { Text("Serving or Cooked Batch Weight (g) *") },
                        placeholder = { Text("e.g. 45 or 720") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }

                OutlinedTextField(
                    value = kcalText,
                    onValueChange = { kcalText = it },
                    label = { Text(if (useBatchOrServing) "Calories (for that weight) *" else "Calories per 100g *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = proteinText, onValueChange = { proteinText = it }, label = { Text("Protein g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = carbsText, onValueChange = { carbsText = it }, label = { Text("Carbs g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = fatText, onValueChange = { fatText = it }, label = { Text("Fat g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = fiberText, onValueChange = { fiberText = it }, label = { Text("Fiber g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = naText, onValueChange = { naText = it }, label = { Text("Sodium mg") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = kText, onValueChange = { kText = it }, label = { Text("Potassium mg") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = pieceWeightText,
                    onValueChange = { pieceWeightText = it },
                    label = { Text("1 Piece / Serving weight in g (optional)") },
                    placeholder = { Text("e.g. 50 for 1 egg or 40 for 1 roti") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Text("Recipe Book (Optional)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = ingredientsText,
                    onValueChange = { ingredientsText = it },
                    label = { Text("Ingredients (one per line)") },
                    placeholder = { Text("e.g. 500g chicken thighs\n2 tbsp olive oil") },
                    minLines = 2,
                    maxLines = 5
                )
                OutlinedTextField(
                    value = stepsText,
                    onValueChange = { stepsText = it },
                    label = { Text("Cooking Steps") },
                    placeholder = { Text("1. Sear chicken...\n2. Simmer 20 min.") },
                    minLines = 2,
                    maxLines = 5
                )
                OutlinedTextField(
                    value = recipeCookedWeightText,
                    onValueChange = { recipeCookedWeightText = it },
                    label = { Text("Cooked Batch Yield (g, optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = recipeNotesText,
                    onValueChange = { recipeNotesText = it },
                    label = { Text("Recipe Notes (optional)") },
                    maxLines = 3
                )
                if (useBatchOrServing && resolvedPer100 != null) {
                    Text(
                        text = "Saves as: ${resolvedPer100.kcal.toInt()} kcal / 100g",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                FilterChip(
                    selected = isHousehold,
                    enabled = hasHousehold || isHousehold,
                    onClick = { isHousehold = !isHousehold },
                    label = {
                        Text(
                            if (isHousehold) "Share with Family"
                            else if (hasHousehold) "Private to Me"
                            else "Private (join Family in Settings to share)"
                        )
                    }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val finalPer100 = resolvedPer100 ?: return@Button
                    val pieceG = pieceWeightText.toDoubleOrNull()?.takeIf { it > 0.0 }
                    val finalUnits = if (pieceG != null) listOf("piece:$pieceG") else emptyList()
                    val parsedIngredients = ingredientsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val cookedYield = recipeCookedWeightText.toDoubleOrNull()?.takeIf { it > 0.0 }
                        ?: if (useBatchOrServing) basisGrams else null
                    val finalRecipe = FoodRecipe(
                        ingredients = parsedIngredients,
                        steps = stepsText.trim(),
                        cookedWeightG = cookedYield,
                        notes = recipeNotesText.trim()
                    ).takeIf { it.isNotEmpty() }
                    onConfirm(
                        name.trim(),
                        brand.trim().ifBlank { null },
                        finalPer100,
                        if (isHousehold) "household" else "private",
                        finalUnits,
                        finalRecipe
                    )
                }
            ) {
                Text("Save Food")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                initialFood?.let { food ->
                    val clipboardManager = LocalClipboardManager.current
                    TextButton(
                        onClick = {
                            val prompt = GeminiRepository().buildFoodUpdatePrompt(food)
                            clipboardManager.setText(AnnotatedString(prompt))
                            onShowSnackbar("Update Prompt copied! Paste into Gemini/ChatGPT to update this food.")
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy Prompt")
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

private fun formatCleanDecimal(value: Double): String {
    return if (value % 1.0 == 0.0) value.toInt().toString()
    else value.toBigDecimal().stripTrailingZeros().toPlainString()
}
