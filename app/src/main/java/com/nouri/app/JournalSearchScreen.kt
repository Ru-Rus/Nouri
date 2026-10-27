package com.nouri.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun JournalSearchScreen(entries: List<Entry>, open: (Entry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") }
    var through by rememberSaveable { mutableStateOf("") }
    var meal by rememberSaveable { mutableStateOf("All meals") }
    var source by rememberSaveable { mutableStateOf("All sources") }
    var limit by rememberSaveable { mutableIntStateOf(50) }
    val first = runCatching { LocalDate.parse(from) }.getOrNull()
    val last = runCatching { LocalDate.parse(through) }.getOrNull()
    val valid = (from.isBlank() || first != null) && (through.isBlank() || last != null) &&
        (first == null || last == null || first <= last)
    val filter = JournalFilter(query, meal.takeUnless { it == "All meals" }, source.takeUnless { it == "All sources" }, first, last)
    val results = remember(entries, filter, valid) { if (valid) filterJournal(entries, filter) else emptyList() }
    LaunchedEffect(filter) { limit = 50 }
    LazyColumn(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Search your journal", style = MaterialTheme.typography.headlineSmall)
            Text("Offline search across food names, serving descriptions and sources. Tap a result to edit it.")
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search journal") }, singleLine = true)
            OutlinedTextField(from, { from = it }, Modifier.fillMaxWidth(), label = { Text("From (YYYY-MM-DD, optional)") }, singleLine = true)
            OutlinedTextField(through, { through = it }, Modifier.fillMaxWidth(), label = { Text("Through (YYYY-MM-DD, optional)") }, singleLine = true)
            SearchChoice("Meal", meal, listOf("All meals", "Breakfast", "Lunch", "Dinner", "Snack")) { meal = it }
            SearchChoice("Source", source, listOf("All sources") + entries.map { it.source }.distinct().sorted()) { source = it }
            TextButton(onClick = { query = ""; from = ""; through = ""; meal = "All meals"; source = "All sources" }) { Text("Clear filters") }
            if (!valid) Text("Enter valid dates in order, or leave dates empty.", color = MaterialTheme.colorScheme.error)
            else Text("${results.size} matching foods · ${results.calories()} kcal recorded")
            if (valid && results.isEmpty()) Text("No matching entries. Try fewer filters.")
        }
        items(results.take(limit)) { entry ->
            Card(onClick = { open(entry) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    Text("${entry.date} · ${entry.meal}")
                    Text("${entry.servings} × ${entry.serving} · ${listOf(entry).calories()} kcal")
                    Text("Source: ${entry.source}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (results.size > limit) item {
            OutlinedButton(onClick = { limit += 50 }) { Text("Show next 50 matches") }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
internal fun SearchChoice(label: String, value: String, options: List<String>, choose: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$label: $value") }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { choose(option); expanded = false }) }
        }
    }
}
