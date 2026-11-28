package com.nouri.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Phase 9 Upgraded Backup Panel:
 * - Open ZIP Backup v3 (JSON + WebP dish cutouts/tables/stamps + CSV analytics)
 * - 100% backward-compatible restore of both ZIP v3 archives AND legacy v1/v2 JSON backups
 * - Daily Automatic Local Backup via WorkManager
 * - Copy to Google Drive via persistent SAF URI (zero Google Sign-In) with local-folder warning
 */
@Composable
internal fun BackupPanel(vm: NouriViewModel, canExport: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<FullBackupV3?>(null) }
    val settings = remember { context.getSharedPreferences("backup_status", 0) }
    var lastExport by remember { mutableStateOf(settings.getString("last_export", null)) }
    var lastZipExport by remember { mutableStateOf(settings.getString("last_zip_export", null)) }
    var lastAutoLocal by remember { mutableStateOf(settings.getString("last_auto_local_backup", null)) }
    var dailyEnabled by remember { mutableStateOf(DailyBackupScheduler.isEnabled(context)) }
    var driveUriText by remember { mutableStateOf(settings.getString("drive_backup_uri", null)) }
    var lastDriveSync by remember { mutableStateOf(settings.getString("last_drive_sync", null)) }
    var safetyCopy by remember { mutableStateOf(false) }

    val driveTargetKind = remember(driveUriText) {
        driveUriText?.let { DriveUriInspector.classifyUri(it.toUri()) }
    }

    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val mediaCount = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        vm.exportZipV3(out)
                    }
                }
                val now = Instant.now().toString()
                lastZipExport = now
                settings.edit { putString("last_zip_export", now) }
                if (pending != null) safetyCopy = true
                message = "Full ZIP v3 archive exported (JSON + $mediaCount WebP media files + CSV analytics)."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "ZIP export failed. Any partial file is not a usable backup; delete it or retry." }
            finally { busy = false }
        }
    }

    val pickDriveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                val mediaCount = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        vm.exportZipV3(out)
                    }
                }
                val now = Instant.now().toString()
                driveUriText = uri.toString()
                lastDriveSync = now
                settings.edit {
                    putString("drive_backup_uri", uri.toString())
                    putString("last_drive_sync", now)
                }
                val kind = DriveUriInspector.classifyUri(uri)
                message = if (kind == StorageTargetKind.LOCAL_DEVICE) {
                    "Backup saved ($mediaCount media files), but this looks like a local phone folder instead of Google Drive."
                } else {
                    "Connected and synced to Google Drive ($mediaCount media files, no Google Sign-In required)."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Could not connect to that backup file. Try picking Google Drive in the file picker." }
            finally { busy = false }
        }
    }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val text = vm.exportJournal()
                    require(text.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES)
                    writeDocument(text) { context.contentResolver.openOutputStream(uri, "wt") }
                }
                lastExport = Instant.now().toString()
                settings.edit { putString("last_export", lastExport) }
                if (pending != null) safetyCopy = true
                message = "Journal JSON exported successfully. Keep the backup somewhere safe."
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
                    val text = vm.exportDiningDiaryCsv()
                    writeDocument(text) { context.contentResolver.openOutputStream(uri, "wt") }
                }
                message = "Dining diary CSV exported for spreadsheets. Use ZIP v3 or JSON backups to restore."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "CSV export failed. Any partial file is not a complete export; delete it or retry." }
            finally { busy = false }
        }
    }

    var hasPassphrase by remember { mutableStateOf(SecureKeyVault.hasBackupPassphrase(context)) }
    var passphraseInput by remember { mutableStateOf("") }
    var lockedUri by remember { mutableStateOf<Uri?>(null) }
    var unlockInput by remember { mutableStateOf("") }

    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            safetyCopy = false
            try {
                val savedPass = SecureKeyVault.loadBackupPassphrase(context)
                pending = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                        ZipBackupEngine.readBackupStream(stream, savedPass)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("passphrase", ignoreCase = true)) {
                    lockedUri = uri
                    unlockInput = ""
                    message = "This backup is encrypted. Enter its passphrase to unlock."
                } else {
                    message = msg.takeIf { it.startsWith("Unsupported backup version") }
                        ?: "Could not read this backup. Choose a valid Nouri ZIP v3 or JSON backup. Your journal has not changed."
                }
            } finally { busy = false }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Backup & Google Drive (Open ZIP v3)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                if (hasPassphrase) "AES-256-GCM passphrase encryption is ON for ZIP v3 exports, daily local backups, and Google Drive sync."
                else "By default, backups are unencrypted open ZIP v3 / JSON archives so you can unzip journal.json, WebP photos, and CSVs anywhere. Set an optional passphrase below to encrypt ZIP backups with AES-256-GCM.",
                style = MaterialTheme.typography.bodySmall
            )
            if (canExport) {
                Button(
                    enabled = !busy && pending == null,
                    onClick = { exportZip.launch("nouri-backup-${LocalDate.now()}.zip") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (hasPassphrase) "Export encrypted ZIP v3 archive" else "Export full ZIP v3 archive (JSON + WebP + CSV)") }

                // Optional AES-256-GCM Backup Passphrase (M-3)
                Text("Backup encryption (optional AES-256-GCM)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = passphraseInput,
                    onValueChange = { passphraseInput = it },
                    label = { Text(if (hasPassphrase) "New backup passphrase (currently encrypted)" else "Set optional backup passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && passphraseInput.trim().isNotEmpty(),
                        onClick = {
                            val ok = SecureKeyVault.saveBackupPassphrase(context, passphraseInput)
                            hasPassphrase = SecureKeyVault.hasBackupPassphrase(context)
                            passphraseInput = ""
                            message = if (ok) "Backup passphrase saved in Android Keystore. Future ZIP exports and Drive syncs will be encrypted."
                            else "Could not store passphrase in Keystore on this device."
                        }
                    ) { Text(if (hasPassphrase) "Update passphrase" else "Enable encryption") }
                    if (hasPassphrase) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                SecureKeyVault.saveBackupPassphrase(context, "")
                                hasPassphrase = false
                                passphraseInput = ""
                                message = "Backup encryption turned off. Future ZIP exports will be unencrypted."
                            }
                        ) { Text("Turn off") }
                    }
                }

                // Daily Automatic Local Backup (WorkManager)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily automatic local backup", fontWeight = FontWeight.SemiBold)
                        Text(
                            lastAutoLocal?.let { "Last auto-backup: ${backupDate(it)}" }
                                ?: "Keeps 3 rotating local ZIP copies in app storage.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = dailyEnabled,
                        onCheckedChange = { enabled ->
                            dailyEnabled = enabled
                            DailyBackupScheduler.setDailyBackupEnabled(context, enabled)
                            message = if (enabled) "Daily local backup scheduled (every 24h)." else "Daily local backup paused."
                        }
                    )
                }

                HorizontalDivider()

                // Copy to Google Drive (SAF persistent URI — Zero Google Sign-In)
                Text("Copy to Google Drive (Zero Sign-In)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Pick one file inside your phone's Google Drive app. Nouri overwrites it automatically with your latest ZIP v3 archive — no Google account login inside Nouri.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (driveTargetKind == StorageTargetKind.LOCAL_DEVICE) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Warning: The file you picked appears to be on local device storage rather than Google Drive. If this phone is lost, local files are lost too — pick Google Drive in the sidebar for cloud safety.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && pending == null,
                        onClick = { pickDriveFile.launch("Nouri-Backup.zip") },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (driveUriText == null) "Choose Drive file" else "Change file") }

                    if (driveUriText != null) {
                        Button(
                            enabled = !busy && pending == null,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val mediaCount = withContext(Dispatchers.IO) {
                                            requireNotNull(context.contentResolver.openOutputStream(driveUriText!!.toUri(), "wt")).use { out ->
                                                vm.exportZipV3(out)
                                            }
                                        }
                                        val now = Instant.now().toString()
                                        lastDriveSync = now
                                        settings.edit { putString("last_drive_sync", now) }
                                        message = "Synced ZIP v3 archive ($mediaCount media files) to your Drive file."
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { message = "Drive sync failed. The file may have been deleted — tap Change file to pick a new one." }
                                    finally { busy = false }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Sync now") }
                    }
                }
                lastDriveSync?.let {
                    Text("Last Drive sync: ${backupDate(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && pending == null,
                        onClick = { exportJson.launch("nouri-journal-${LocalDate.now()}.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export JSON") }
                    OutlinedButton(
                        enabled = !busy && pending == null,
                        onClick = { csv.launch("nouri-diary-${LocalDate.now()}.csv") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export CSV") }
                }
                lastZipExport?.let { Text("Last ZIP v3 export: ${backupDate(it)}", style = MaterialTheme.typography.bodySmall) }
                lastExport?.let { Text("Last JSON export: ${backupDate(it)}", style = MaterialTheme.typography.bodySmall) }
            }

            OutlinedButton(
                enabled = !busy && pending == null,
                onClick = { importBackup.launch(arrayOf("application/zip", "application/json", "text/plain", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Restore from ZIP v3 or JSON backup") }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }

    lockedUri?.let { uriToUnlock ->
        AlertDialog(
            onDismissRequest = { if (!busy) lockedUri = null },
            title = { Text("Unlock encrypted backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the passphrase used when this backup was encrypted.")
                    OutlinedTextField(
                        value = unlockInput,
                        onValueChange = { unlockInput = it },
                        label = { Text("Backup passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && unlockInput.trim().isNotEmpty(),
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val pass = unlockInput
                                pending = withContext(Dispatchers.IO) {
                                    requireNotNull(context.contentResolver.openInputStream(uriToUnlock)).use { stream ->
                                        ZipBackupEngine.readBackupStream(stream, pass)
                                    }
                                }
                                lockedUri = null
                                unlockInput = ""
                                message = null
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) {
                                message = "Incorrect passphrase or corrupted backup. Your journal has not changed."
                            } finally { busy = false }
                        }
                    }
                ) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { lockedUri = null; unlockInput = "" }) { Text("Cancel") }
            }
        )
    }

    pending?.let { fullBackup ->
        val backup = fullBackup.journal
        AlertDialog(
            onDismissRequest = { if (!busy) pending = null },
            title = { Text("Replace your journal?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val diarySummary = if (fullBackup.isZipArchive || backup.formatVersion >= 3) {
                        " · ${fullBackup.diary.moments.size} tables · ${fullBackup.diary.dishes.size} saves · ${fullBackup.mediaFiles.size} WebP photos"
                    } else ""
                    Text("Restore ${backup.entries.size} logged foods, ${backup.foods.size} library foods$diarySummary for ${backup.profile.name}?")
                    Text("Exported: ${backup.exportedAt?.let(::backupDate) ?: "Not recorded (older backup)"}\nApp: ${backup.appVersion ?: "Not recorded"} · Format: v${backup.formatVersion}${if (fullBackup.isZipArchive) " (ZIP)" else " (JSON)"}")
                    if (canExport) {
                        OutlinedButton(enabled = !busy, onClick = { exportZip.launch("nouri-before-restore-${LocalDate.now()}.zip") }) {
                            Text("Back up current journal first")
                        }
                        Text(if (safetyCopy) "Safety copy exported successfully." else "Continuing replaces your current journal.")
                    }
                    message?.let { Text(it) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try {
                            withContext(Dispatchers.IO) { vm.restoreFullBackupV3(fullBackup) }
                            pending = null
                            message = "Journal restored successfully."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            message = "Restore failed. Your original journal was preserved."
                            pending = null
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "Restoring…" else "Replace and restore") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel") } }
        )
    }
}

private fun backupDate(value: String): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm z"))
}.getOrDefault(value)
