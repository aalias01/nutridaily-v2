package com.alvinalias.nutridaily.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alvinalias.nutridaily.data.repository.FoodItem
import com.alvinalias.nutridaily.domain.math.FoodMatchCandidate
import com.alvinalias.nutridaily.domain.math.ParsedFoodSegment
import com.alvinalias.nutridaily.domain.math.QuickMealParser
import com.alvinalias.nutridaily.ui.theme.NutriColors
import java.util.Locale
import kotlin.math.roundToInt

private data class QuickMatchRowState(
    val id: String,
    val segment: ParsedFoodSegment,
    val candidates: List<FoodMatchCandidate>,
    val selectedFood: FoodItem?,
    val ambiguous: Boolean,
    val qtyText: String,
    val unitMode: String, // "piece" | "g"
    val usedDefaultFallback: Boolean
) {
    fun resolvedGrams(): Double? {
        val qty = qtyText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
        val food = selectedFood ?: return null
        return if (unitMode == "piece") {
            val pg = food.pieceGrams() ?: return null
            qty * pg
        } else {
            qty
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickMealAddDialog(
    meal: String,
    loggableFoods: List<FoodItem>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onBrowseMyFoods: () -> Unit,
    onLogItems: (List<Pair<FoodItem, Double>>) -> Unit,
    onSendToAi: (String) -> Unit
) {
    val mealTitle = meal.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    var rawText by remember { mutableStateOf("") }
    var parseError by remember { mutableStateOf<String?>(null) }
    var reviewRows by remember { mutableStateOf<List<QuickMatchRowState>?>(null) }

    fun buildReviewRows(input: String) {
        val parsed = QuickMealParser.parseUtterance(input)
        if (!parsed.ok || parsed.segments.isEmpty()) {
            parseError = parsed.warnings.firstOrNull() ?: "Enter or dictate foods to match."
            return
        }
        parseError = null
        reviewRows = parsed.segments.map { seg ->
            val candidates = QuickMealParser.rankCandidates(
                query = seg.spokenLabel,
                allFoods = loggableFoods,
                currentUserId = currentUserId,
                limit = 5
            )
            val ambiguous = QuickMealParser.isAmbiguous(candidates)
            val autoPick = candidates.firstOrNull()?.takeIf { !ambiguous || it.score >= 0.90 }?.food
            val resolved = autoPick?.let { QuickMealParser.resolveQuantity(it, seg.qty, seg.unit) }
            QuickMatchRowState(
                id = seg.id,
                segment = seg,
                candidates = candidates,
                selectedFood = autoPick,
                ambiguous = ambiguous,
                qtyText = resolved?.displayQty?.let { formatQuickQty(it) } ?: "1",
                unitMode = resolved?.unitMode ?: "g",
                usedDefaultFallback = resolved?.usedDefaultFallback ?: false
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Add to $mealTitle",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                val activeRows = reviewRows
                if (activeRows == null) {
                    Text(
                        text = "Type or use keyboard dictation (e.g., \"200g chicken breast, 2 eggs, banana\"). Missing amounts default to 1 pc (or 100g).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = rawText,
                        onValueChange = {
                            rawText = it
                            parseError = null
                        },
                        label = { Text("Foods & amounts") },
                        placeholder = { Text("e.g. 200g chicken, 2 eggs, banana") },
                        trailingIcon = {
                            if (rawText.isNotEmpty()) {
                                IconButton(onClick = {
                                    rawText = ""
                                    parseError = null
                                }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear text")
                                }
                            }
                        },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    parseError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = { buildReviewRows(rawText) },
                        enabled = rawText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Find Closest Matches")
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = onBrowseMyFoods,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.RestaurantMenu, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Browse My Foods & Staples")
                    }
                } else {
                    Text(
                        text = "Pick the closest match and verify amounts before logging to $mealTitle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        activeRows.forEach { row ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "\"${row.segment.rawText}\"",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                reviewRows = activeRows.filterNot { it.id == row.id }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Remove item",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    if (row.candidates.isEmpty()) {
                                        Text(
                                            text = "No match found in My Foods or USDA Catalog for \"${row.segment.spokenLabel}\".",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = NutriColors.amberColor()
                                        )
                                        OutlinedButton(onClick = { onSendToAi(row.segment.rawText) }) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Log \"${row.segment.spokenLabel}\" with AI")
                                        }
                                    } else {
                                        if (row.selectedFood == null) {
                                            Text(
                                                text = "Multiple close matches found. Tap one:",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NutriColors.amberColor(),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            row.candidates.forEach { cand ->
                                                val selected = row.selectedFood?.id == cand.food.id
                                                val tag = if (cand.isPersonal) "My Food" else "USDA"
                                                FilterChip(
                                                    selected = selected,
                                                    onClick = {
                                                        val resolved = QuickMealParser.resolveQuantity(
                                                            food = cand.food,
                                                            qty = row.segment.qty,
                                                            unit = row.segment.unit
                                                        )
                                                        reviewRows = activeRows.map {
                                                            if (it.id == row.id) {
                                                                it.copy(
                                                                    selectedFood = cand.food,
                                                                    qtyText = formatQuickQty(resolved.displayQty),
                                                                    unitMode = resolved.unitMode,
                                                                    usedDefaultFallback = resolved.usedDefaultFallback
                                                                )
                                                            } else it
                                                        }
                                                    },
                                                    label = {
                                                        Text(
                                                            text = "${cand.food.name} · $tag",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                )
                                            }
                                        }

                                        row.selectedFood?.let { picked ->
                                            val pieceG = picked.pieceGrams()
                                            val grams = row.resolvedGrams()
                                            val estKcal = grams?.let { (picked.per100.kcal * it / 100.0).roundToInt() }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedTextField(
                                                    value = row.qtyText,
                                                    onValueChange = { next ->
                                                        reviewRows = activeRows.map {
                                                            if (it.id == row.id) it.copy(qtyText = next, usedDefaultFallback = false) else it
                                                        }
                                                    },
                                                    label = { Text(if (row.unitMode == "piece") "Pcs" else "Grams") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true,
                                                    modifier = Modifier.width(96.dp)
                                                )

                                                if (pieceG != null) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        FilterChip(
                                                            selected = row.unitMode == "g",
                                                            onClick = {
                                                                if (row.unitMode != "g") {
                                                                    val g = (row.qtyText.toDoubleOrNull() ?: 1.0) * pieceG
                                                                    reviewRows = activeRows.map {
                                                                        if (it.id == row.id) it.copy(unitMode = "g", qtyText = formatQuickQty(g)) else it
                                                                    }
                                                                }
                                                            },
                                                            label = { Text("g", style = MaterialTheme.typography.labelSmall) }
                                                        )
                                                        FilterChip(
                                                            selected = row.unitMode == "piece",
                                                            onClick = {
                                                                if (row.unitMode != "piece") {
                                                                    val pcs = (row.qtyText.toDoubleOrNull() ?: pieceG) / pieceG
                                                                    reviewRows = activeRows.map {
                                                                        if (it.id == row.id) it.copy(unitMode = "piece", qtyText = formatQuickQty(pcs)) else it
                                                                    }
                                                                }
                                                            },
                                                            label = { Text("pcs", style = MaterialTheme.typography.labelSmall) }
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.weight(1f))
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = grams?.let { "${it.roundToInt()} g" } ?: "— g",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = estKcal?.let { "$it kcal" } ?: "Enter amount",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (estKcal == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            if (row.usedDefaultFallback) {
                                                Text(
                                                    text = if (row.unitMode == "piece") {
                                                        "No amount spoken — defaulted to 1 pc (${formatQuickQty(pieceG ?: 100.0)}g)."
                                                    } else {
                                                        "No amount spoken — defaulted to 100 g."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = NutriColors.amberColor()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val readyItems = activeRows.mapNotNull { row ->
                        val food = row.selectedFood ?: return@mapNotNull null
                        val grams = row.resolvedGrams() ?: return@mapNotNull null
                        food to grams
                    }
                    val allPickedValid = readyItems.isNotEmpty() && activeRows.all { row ->
                        row.candidates.isEmpty() || (row.selectedFood != null && row.resolvedGrams() != null)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { reviewRows = null }) {
                            Text("Edit List")
                        }
                        Button(
                            enabled = allPickedValid,
                            onClick = { onLogItems(readyItems) }
                        ) {
                            Text("Log ${readyItems.size} to $mealTitle")
                        }
                    }
                }
            }
        }
    }
}

private fun formatQuickQty(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
    else String.format(Locale.US, "%.1f", rounded)
}
