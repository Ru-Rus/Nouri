package com.nouri.app

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID

internal fun copiedMeal(entries: List<Entry>, date: LocalDate, meal: String): List<Entry> {
    require(entries.isNotEmpty())
    require(meal in listOf("Breakfast", "Lunch", "Dinner", "Snack"))
    return entries.map { it.repeatedOn(date).copy(meal = meal) }
}

@Composable
internal fun CopyMealDialog(entries: List<Entry>, error: String?, dismiss: () -> Unit,
    save: (List<Entry>, LocalDate, String, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val token = rememberSaveable { UUID.randomUUID().toString() }
    var target by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var meal by rememberSaveable { mutableStateOf(entries.first().meal) }
    // CSV of excluded IDs is saved as text so Android can restore the selection.
    var excludedIds by rememberSaveable { mutableStateOf("") }
    val excluded = excludedIds.split(',').mapNotNull { it.toLongOrNull() }.toSet()
    val selected = entries.filter { it.id !in excluded }
    var saving by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { calendar?.dismiss() } }
    LaunchedEffect(error) { if (error != null) saving = false }
    val date = runCatching { LocalDate.parse(target) }.getOrNull()
    AlertDialog(onDismissRequest = { if (!saving) dismiss() }, title = { Text("Copy selected foods") },
        text = { Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Original: ${entries.first().date}. Copies keep the portions and nutrition shown; originals stay unchanged.")
            entries.forEach { entry -> Row(Modifier.fillMaxWidth()) {
                Checkbox(checked = entry.id !in excluded, enabled = !saving, onCheckedChange = { checked ->
                    excludedIds = (if (checked) excluded - entry.id else excluded + entry.id).joinToString(",")
                })
                Text("${entry.name}\n${entry.servings} × ${entry.serving}", Modifier.weight(1f))
            } }
            Text("${selected.size} foods · ${selected.calories()} kcal")
            OutlinedButton(enabled = !saving, onClick = {
                val initial = date ?: LocalDate.now()
                calendar?.dismiss()
                calendar = DatePickerDialog(context, { _, y, m, d -> target = LocalDate.of(y, m + 1, d).toString() }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply { show() }
            }) { Text("Choose destination date") }
            OutlinedTextField(target, { target = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Destination (YYYY-MM-DD)") }, singleLine = true)
            TextButton(enabled = !saving, onClick = { target = LocalDate.now().toString() }) { Text("Use today") }
            Box {
                OutlinedButton(enabled = !saving, onClick = { menu = true }) { Text("Meal: $meal") }
                DropdownMenu(menu, { menu = false }) { listOf("Breakfast", "Lunch", "Dinner", "Snack").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { meal = option; menu = false })
                } }
            }
            Text(date?.let { "Copy to: $it · $meal" } ?: "Enter a valid destination date.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } },
        confirmButton = { TextButton(enabled = !saving && date != null && selected.isNotEmpty(), onClick = {
            saving = true
            save(copiedMeal(selected, date!!, meal), date, token) { saving = false; dismiss() }
        }) { Text(if (saving) "Copying…" else "Confirm copy") } },
        dismissButton = { TextButton(enabled = !saving, onClick = dismiss) { Text("Cancel") } })
}
