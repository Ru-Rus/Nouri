package com.nouri.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TrendExportPanel(days: List<ChartDay>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Bounded to 366 aggregate rows, without food names or other journal text. Retain the exact
    // previewed payload across picker/recreation; do not regenerate from a changing live journal.
    var pendingCsv by rememberSaveable { mutableStateOf<String?>(null) }
    var fileName by rememberSaveable { mutableStateOf("") }
    var summary by rememberSaveable { mutableStateOf("") }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = pickerOpen || writing
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        pickerOpen = false
        val snapshot = pendingCsv
        if (uri == null) message = "Export canceled. Your preview is still available."
        else if (snapshot == null) message = "Preview is unavailable. Preview the date range again before exporting."
        else scope.launch {
            writing = true
            try {
                withContext(Dispatchers.IO) {
                    writeDocument(snapshot) { context.contentResolver.openOutputStream(uri, "wt") }
                }
                pendingCsv = null
                message = "Daily nutrition CSV saved. This analysis file cannot restore your journal."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "CSV export failed. Delete any partial file or retry; your preview is retained." }
            finally { writing = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !busy, onClick = {
            pendingCsv = trendCsv(days)
            fileName = trendExportFileName(days.first().date, days.last().date)
            summary = "${days.first().date} to ${days.last().date}: ${days.size} days, ${days.count { it.logged }} with entries."
            message = null
        }) { Text("Preview daily CSV export") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(it) }
    }
    pendingCsv?.let { csv ->
        TrendExportDialog(csv, summary, busy, message, dismiss = { if (!busy) pendingCsv = null }, save = {
            pickerOpen = true
            try { export.launch(fileName) }
            catch (_: Exception) { pickerOpen = false; message = "Could not open a document provider. Try again." }
        })
    }
}

@Composable
internal fun TrendExportDialog(csv: String, summary: String, busy: Boolean, message: String?, dismiss: () -> Unit, save: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text("Preview daily nutrition export") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(summary)
                Text("Includes dates, entry status, food counts, recorded calories and macro grams from Nouri only. Missing days have blank nutrition; recorded zero stays zero. Days with entries may be incomplete.")
                Text("Excludes food names, targets, profile, photos and Health Connect. This CSV is unencrypted personal nutrition data; choose where to save it. It is an analysis table, not a backup.")
                val rows = csv.lineSequence().drop(1).filter { it.isNotBlank() }.toList()
                Text("First ${minOf(10, rows.size)} of ${rows.size} daily rows:")
                rows.take(10).forEach { row ->
                    val cells = row.split(',')
                    if (cells.size == 8) Text(if (cells[1] == "no_entry") "${cells[0]}: No entry" else
                        "${cells[0]}: ${cells[3]} kcal; protein ${cells[4]} g; carbs ${cells[5]} g; fat ${cells[6]} g; ${cells[2]} foods")
                }
                Text("The saved file uses this preview's snapshot, even if the journal changes while choosing a destination.")
                message?.let { Text(it) }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = save) { Text(if (busy) "Saving…" else "Choose CSV destination") } },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Cancel export") } })
}
