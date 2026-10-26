package com.nouri.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun BackupPanel(vm: NouriViewModel, canExport: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<JournalBackup?>(null) }
    val settings = remember { context.getSharedPreferences("backup_status", 0) }
    var lastExport by remember { mutableStateOf(settings.getString("last_export", null)) }
    var safetyCopy by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val text = vm.exportJournal()
                    require(text.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES)
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                }
                lastExport = Instant.now().toString()
                settings.edit().putString("last_export", lastExport).apply()
                if (pending != null) safetyCopy = true
                message = "Journal exported successfully. Keep the backup somewhere safe."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Export failed. Any partial file is not a usable backup; delete it or retry in another location." }
            finally { busy = false }
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val text = vm.exportCsv()
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                }
                message = "CSV exported for analysis. Use JSON backups to restore a journal."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "CSV export failed. Any partial file is not a complete export; delete it or retry." }
            finally { busy = false }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            safetyCopy = false
            try {
                pending = withContext(Dispatchers.IO) {
                    val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { readBounded(it, MAX_BACKUP_BYTES) }
                    decodeBackup(bytes.toString(Charsets.UTF_8))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message?.takeIf { it.startsWith("Unsupported backup version") }
                ?: "Could not read this backup. Choose a valid Nouri JSON file under 10 MB. Your journal has not changed." }
            finally { busy = false }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Journal backup", style = MaterialTheme.typography.titleMedium)
            Text("Export your profile, food library and meals. The JSON file is unencrypted and contains personal data. Photos, Health Connect records and app preferences are excluded.")
            if (canExport) {
                OutlinedButton(enabled = !busy && pending == null, onClick = { export.launch("nouri-journal-${LocalDate.now()}.json") }) { Text("Export journal") }
                OutlinedButton(enabled = !busy && pending == null, onClick = { csv.launch("nouri-meals-${LocalDate.now()}.csv") }) { Text("Export meals as CSV") }
                lastExport?.let { Text("Last successful JSON export: ${backupDate(it)}. The external file may have moved or been deleted.", style = MaterialTheme.typography.bodySmall) }
            }
            OutlinedButton(enabled = !busy && pending == null, onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Restore from backup") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it) }
        }
    }
    pending?.let { backup ->
        AlertDialog(onDismissRequest = { if (!busy) pending = null }, title = { Text("Replace your journal?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Restore ${backup.entries.size} logged foods and ${backup.foods.size} library foods for ${backup.profile.name}?")
                Text("Exported: ${backup.exportedAt?.let(::backupDate) ?: "Not recorded (older backup)"}\nApp: ${backup.appVersion ?: "Not recorded"} · Format: ${backup.formatVersion}")
                Text("Includes profile, library and meals. Excludes photos, Health Connect records and preferences. This replaces your current journal and clears capture drafts.")
                if (canExport) {
                    OutlinedButton(enabled = !busy, onClick = { export.launch("nouri-before-restore-${LocalDate.now()}.json") }) { Text("Back up current journal first") }
                    Text(if (safetyCopy) "Safety copy exported successfully." else "Continuing without a new backup means the current journal will be replaced without a safety copy.")
                }
                message?.let { Text(it) }
            } },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                scope.launch {
                    busy = true
                    try {
                        withContext(Dispatchers.IO) { vm.restoreJournal(backup) }
                        pending = null
                        message = "Journal restored successfully."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "Restore failed. Your original journal was preserved."; pending = null }
                    finally { busy = false }
                }
            }) { Text(if (busy) "Restoring…" else "Replace and restore") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel") } })
    }
}

private fun backupDate(value: String): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm z"))
}.getOrDefault(value)
