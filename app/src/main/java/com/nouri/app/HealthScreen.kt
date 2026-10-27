@file:OptIn(androidx.health.connect.client.feature.ExperimentalPersonalHealthRecordApi::class)
package com.nouri.app

import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val healthPrivacy = "Health Connect access is optional and read-only. Nouri reads only categories you allow: fitness, body measurements, nutrition, sleep, vital signs, reproductive records and, on supported phones, medical records. Data is displayed on this phone and is not uploaded or sent to AI chats. Health records are kept in memory while displayed; your Nouri journal stays separate. You can revoke access in Health Connect at any time. Deleting Nouri data does not delete records held by Health Connect or other apps. History access is optional; without it Android normally limits reads to 30 days before the first grant. No background access is requested."

class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text("Health data & privacy", style = MaterialTheme.typography.headlineSmall)
                        Text(healthPrivacy)
                        Button(onClick = { finish() }) { Text("Back") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnHealthResume(refresh: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(refresh)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) current() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

@Composable
internal fun HealthScreen() {
    val context = LocalContext.current
    val health = remember { HealthData(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableIntStateOf(health.status) }
    var grants by remember { mutableStateOf(emptySet<String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf<List<String>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableIntStateOf(healthTypes.indexOf(androidx.health.connect.client.records.NutritionRecord::class)) }
    var medical by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(29).toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var loaded by remember { mutableStateOf(false) }
    var requestGeneration by remember { mutableIntStateOf(0) }
    var readJob by remember { mutableStateOf<Job?>(null) }
    var categoryQuery by rememberSaveable { mutableStateOf("") }
    fun cancelRead() { requestGeneration++; readJob?.cancel(); readJob = null; busy = false }
    fun clear() { cancelRead(); records = emptyList(); next = null; loaded = false; message = null }
    var accessGeneration by remember { mutableIntStateOf(0) }
    fun refresh() {
        clear()
        status = health.status
        connected = false
        val generation = ++accessGeneration
        scope.launch {
            try {
                val latest = health.granted()
                if (generation == accessGeneration) { grants = latest; connected = true }
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (generation == accessGeneration) { grants = emptySet(); message = "Could not check access. Retry or open Health Connect." } }
        }
    }
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh() }
    LaunchedEffect(Unit) { refresh() }
    OnHealthResume { refresh() }
    val medicalSupported = status == HealthConnectClient.SDK_AVAILABLE && health.feature(HealthConnectFeatures.FEATURE_PERSONAL_HEALTH_RECORD)
    val historySupported = status == HealthConnectClient.SDK_AVAILABLE && health.feature(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)
    val type = healthTypes[selected.coerceIn(healthTypes.indices)]
    val permitted = if (medical) medicalPermissions[selected.coerceIn(medicalPermissions.indices)] in grants
        else HealthPermission.getReadPermission(type) in grants
    fun load(more: Boolean) {
        if (busy || (more && next == null)) return
        val first = runCatching { LocalDate.parse(start) }.getOrNull()
        val last = runCatching { LocalDate.parse(end) }.getOrNull()
        if (!medical && (first == null || last == null || first > last)) { message = "Enter valid dates in order (YYYY-MM-DD)."; return }
        val generation = requestGeneration
        val pageToken = if (more) next else null
        val category = selected
        val isMedical = medical
        busy = true; message = null
        readJob = scope.launch {
            try {
                val result = if (isMedical) health.medicalPage(category, pageToken)
                    else health.page(type, first!!, last!!, pageToken)
                if (generation == requestGeneration) {
                    records = if (more) records + result.records else result.records
                    next = result.next; loaded = true
                }
            } catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { if (generation == requestGeneration) { clear(); message = "Access was denied or revoked, or this range requires history access. Check permissions and try again." } }
            catch (_: Exception) { if (generation == requestGeneration) message = "Could not read this category. Check Health Connect, shorten the date range, or retry after a moment." }
            finally { if (generation == requestGeneration) { busy = false; readJob = null } }
        }
    }
    fun openSettings() {
        try { context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }
        catch (_: Exception) { message = "Open Android Settings and search for Health Connect." }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Health Connect", style = MaterialTheme.typography.headlineSmall)
            Text("Browse fitness, reproductive and medical data from connected apps. Only records that those apps have shared are available.")
        }
        if (status != HealthConnectClient.SDK_AVAILABLE) item {
            Text(if (status == HealthConnectClient.SDK_UNAVAILABLE) "Health Connect is unavailable on this device." else "Install or update Health Connect to connect.")
            OutlinedButton(onClick = {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri())) }
                catch (_: Exception) { message = "Open the Play Store and search for Health Connect." }
            }) { Text("Get Health Connect") }
        }
        else {
            item {
                Text("${grants.count { it.startsWith("android.permission.health.READ_") }} read permissions allowed")
                Button(enabled = !busy, onClick = { permissions.launch(health.permissions()) }) { Text("Connect fitness & reproductive data") }
                if (medicalSupported) OutlinedButton(enabled = !busy, onClick = { permissions.launch(medicalPermissions.toSet()) }) { Text("Connect medical records") }
                else Text("Medical records are not supported by this phone's current Health Connect version.")
                if (historySupported) OutlinedButton(enabled = !busy, onClick = { permissions.launch(setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)) }) { Text("Allow older history") }
                Text("${if (HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grants) "Older history is allowed." else "History access has not been granted. Android normally allows 30 days before the first grant."} Exercise routes need separate route consent and are not imported.")
                OutlinedButton(onClick = ::openSettings) { Text("Manage access in Health Connect") }
                TextButton(onClick = ::refresh, enabled = !busy) { Text("Refresh access") }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!medical, { medical = false; selected = healthTypes.indexOf(androidx.health.connect.client.records.NutritionRecord::class); categoryQuery = ""; clear() }, label = { Text("Fitness & health") })
                    if (medicalSupported) FilterChip(medical, { medical = true; selected = 0; categoryQuery = ""; clear() }, label = { Text("Medical") })
                }
                var menu by remember { mutableStateOf(false) }
                val names = if (medical) medicalTypes else healthTypes.map { it.healthLabel() }
                OutlinedTextField(categoryQuery, { categoryQuery = it }, Modifier.fillMaxWidth(), label = { Text("Find a health category") }, singleLine = true)
                val matches = names.withIndex().filter { it.value.contains(categoryQuery.trim(), ignoreCase = true) }
                if (matches.isEmpty()) Text("No matching categories. Try another name.")
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text(names[selected.coerceIn(names.indices)]) }
                    DropdownMenu(menu, { menu = false }, modifier = Modifier.heightIn(max = 350.dp)) {
                        matches.forEach { (index, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { selected = index; menu = false; clear() }) }
                    }
                }
                if (!medical) {
                    OutlinedTextField(start, { start = it; clear() }, label = { Text("From (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(end, { end = it; clear() }, label = { Text("Through (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    if (HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grants) TextButton(enabled = !busy, onClick = { start = "1970-01-01"; clear() }) { Text("Use all available history") }
                } else Text("Medical records cover all available dates, independently of the fitness date range. Tap a record to inspect its FHIR data.")
                if (!permitted && connected) Text("This category has not been allowed. Grant its read permission above.")
                if (!medical && !health.supported(type)) Text("This category is unavailable on this device.")
                Button(enabled = !busy && permitted && (medical || health.supported(type)), onClick = { load(false) }) { Text("Read records") }
            }
        }
        message?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (busy) item {
            LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Reading on this device…")
            TextButton(onClick = { cancelRead(); message = "Read cancelled. Previously loaded records are unchanged." }) { Text("Cancel read") }
        }
        if (loaded && records.isEmpty()) item { Text("No records found for this category and range. Make sure your other health apps are writing to Health Connect.") }
        if (records.isNotEmpty()) item { Text("${records.size} records loaded${if (next != null) " · more available" else " · end of results"}") }
        itemsIndexed(records) { index, record ->
            var expanded by remember(record) { mutableStateOf(false) }
            Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Record ${index + 1} · ${if (expanded) "tap to collapse" else "tap for full details"}")
                    if (expanded) SelectionContainer { Text(record) }
                    else Text(record.take(180) + if (record.length > 180) "…" else "", maxLines = 4)
                }
            }
        }
        if (next != null) item { OutlinedButton(enabled = !busy, onClick = { load(true) }) { Text("Load next 50 records") } }
        item { Text(healthPrivacy, style = MaterialTheme.typography.bodySmall); Spacer(Modifier.height(24.dp)) }
    }
}
