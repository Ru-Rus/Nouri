package com.nouri.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.util.UUID

@Composable
internal fun LibraryBatchDialog(foods: List<Food>, destination: LocalDate, error: String?, dismiss: () -> Unit,
    save: (List<Entry>, String, () -> Unit) -> Unit) {
    var selection by rememberSaveable { mutableStateOf("") }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableIntStateOf(50) }
    var amounts by rememberSaveable { mutableStateOf(List(20) { "1" }) }
    var units by rememberSaveable { mutableStateOf(List(20) { "servings" }) }
    var meal by rememberSaveable { mutableStateOf("Snack") }
    var dateText by rememberSaveable { mutableStateOf(destination.toString()) }
    var saving by remember { mutableStateOf(false) }
    val token = rememberSaveable { UUID.randomUUID().toString() }
    val ids = selection.split(',').mapNotNull { it.toLongOrNull() }
    // Keep the user's selection order so each amount stays attached to its food.
    val selected = ids.mapNotNull { id -> foods.firstOrNull { it.id == id } }
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
    val entries = date?.let { libraryBatch(selected, amounts.take(selected.size), units.take(selected.size), it, meal) }
    LaunchedEffect(query) { limit = 50 }
    LaunchedEffect(error) { if (error != null) saving = false }
    Dialog(onDismissRequest = { if (!saving) dismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(if (reviewing) "Review library foods" else "Choose library foods", style = MaterialTheme.typography.headlineSmall)
                    Text("${selected.size} of 20 foods selected. Nothing is logged until you confirm.")
                }
                if (!reviewing) {
                    item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search library names or sources") }, singleLine = true) }
                    val matches = foods.filter { it.name.contains(query.trim(), true) || it.source.contains(query.trim(), true) }
                    if (matches.isEmpty()) item { Text("No matching library foods.") }
                    items(matches.take(limit), key = { it.id }) { food ->
                        val checked = food.id in ids
                        OutlinedButton(enabled = checked || ids.size < 20, modifier = Modifier.fillMaxWidth(), onClick = {
                            selection = (if (checked) ids - food.id else ids + food.id).joinToString(",")
                        }) { Text("${if (checked) "Selected: " else "Add: "}${food.name} · ${food.serving}") }
                    }
                    if (matches.size > limit) item { TextButton(onClick = { limit += 50 }) { Text("Show next 50 foods") } }
                    item {
                        Button(enabled = selected.isNotEmpty(), onClick = {
                            amounts = List(20) { "1" }; units = List(20) { "servings" }; reviewing = true
                        }) { Text("Review selected foods") }
                    }
                } else {
                    item {
                        OutlinedTextField(dateText, { dateText = it }, Modifier.fillMaxWidth(), enabled = !saving,
                            label = { Text("Destination date (YYYY-MM-DD)") }, singleLine = true)
                        SearchChoice("Meal", meal, listOf("Breakfast", "Lunch", "Dinner", "Snack")) { if (!saving) meal = it }
                    }
                    items(selected.size) { index ->
                        val food = selected[index]
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(food.name, style = MaterialTheme.typography.titleMedium)
                                Text("${food.calories} kcal per ${food.serving}")
                                Text("Source: ${food.source}", style = MaterialTheme.typography.bodySmall)
                                if (food.basisQuantity != null && food.basisUnit != null) {
                                    Text("Reference: ${food.basisQuantity} ${food.basisUnit}")
                                    SearchChoice("Amount unit", units[index], listOf("servings", food.basisUnit)) { unit ->
                                        if (!saving) {
                                            convertedPortionAmount(amounts[index], units[index], unit, food.basisQuantity, food.basisUnit)?.let { converted ->
                                                units = units.toMutableList().also { it[index] = unit }
                                                amounts = amounts.toMutableList().also { it[index] = converted }
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(amounts[index], { value -> amounts = amounts.toMutableList().also { it[index] = value } },
                                    Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Amount (${units[index]})") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                                Text("Unit switches preserve the amount; correct invalid input before switching.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        if (entries == null) Text("Enter a valid date and positive amounts within the supported portion range.", color = MaterialTheme.colorScheme.error)
                        else {
                            val totals = entries.nutritionTotals()
                            Text("${entries.size} foods · ${totals.calories} kcal")
                            Text("Protein ${totals.protein} g · Carbs ${totals.carbs} g · Fat ${totals.fat} g")
                            Text("Log to: $date · $meal")
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Button(enabled = !saving && entries != null && selected.size == ids.size, onClick = {
                            saving = true; save(entries!!, token) { saving = false; dismiss() }
                        }) { Text(if (saving) "Saving…" else "Confirm and log foods") }
                        TextButton(enabled = !saving, onClick = { reviewing = false }) { Text("Change selection (resets amounts)") }
                    }
                }
                item { TextButton(enabled = !saving, onClick = dismiss) { Text("Cancel") } }
            }
        }
    }
}
