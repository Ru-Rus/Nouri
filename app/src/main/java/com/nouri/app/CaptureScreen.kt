package com.nouri.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CaptureScreen(vm: NouriViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft by vm.captureDraft.collectAsState()
    val draftError by vm.draftError.collectAsState()
    val d = draft ?: return
    var scanning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var lookupJob by remember { mutableStateOf<Job?>(null) }
    fun update(change: (CaptureDraft) -> CaptureDraft) { vm.captureDraft.value?.let { vm.updateDraft(change(it)) } }
    fun cancelLookup() { generation++; lookupJob?.cancel(); busy = false }
    fun receive(result: Suggestions) { update { it.reviewed(result) } }
    fun lookup(value: String) {
        cancelLookup()
        update { it.copy(barcode = value) }
        val token = generation
        val id = d.id
        busy = true
        message = null
        lookupJob = scope.launch {
            try {
                val result = lookupBarcode(value)
                if (generation == token && vm.captureDraft.value?.id == id && vm.captureDraft.value?.barcode == value) receive(result)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (generation == token) message = e.message ?: "Lookup failed. Check your connection and retry." }
            finally { if (generation == token) busy = false }
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val current = vm.captureDraft.value
        current?.capturePath?.let { path ->
            if (success && File(path).isFile) vm.updateDraft(current.copy(photoUri = FileProvider.getUriForFile(context, "${context.packageName}.photos", File(path)).toString()))
            else { File(path).delete(); vm.updateDraft(current.copy(capturePath = null)); message = "Photo capture canceled. Your previous draft remains." }
        }
    }
    val choosePhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val id = vm.captureDraft.value?.id
            try {
                val retained = withContext(Dispatchers.IO) {
                    val clean = prepareSharedPhoto(context, uri)
                    val dir = File(context.filesDir, "draft_photos").apply { mkdirs() }
                    val file = File.createTempFile("selected_", ".jpg", dir)
                    try {
                        requireNotNull(context.contentResolver.openInputStream(clean)).use { input -> file.outputStream().use { input.copyTo(it) } }
                    } catch (e: Exception) { file.delete(); throw e }
                    FileProvider.getUriForFile(context, "${context.packageName}.photos", file).toString()
                }
                if (vm.captureDraft.value?.id == id) update { it.copy(photoUri = retained, capturePath = null) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Could not retain this photo. Select it again; your existing draft is unchanged." }
            finally { busy = false }
        }
    }
    val saveError by vm.error.collectAsState()
    LaunchedEffect(saveError) { if (saveError != null) { saving = false; message = saveError } }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(enabled = !saving, onClick = close) { Text("Save draft & back to journal") }
        Text(if (d.mode == "photo") "Photo meal estimate" else "Scan a food barcode", style = MaterialTheme.typography.headlineSmall)
        Text("Logging for ${d.date} · ${d.meal}. Drafts stay on this phone; confirm to log.")
        draftError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Preparing your result… Your journal is unchanged.")
            if (lookupJob?.isActive == true) TextButton(onClick = { cancelLookup() }) { Text("Cancel lookup") }
        }
        if (d.review == null && !busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("photo" to "Meal photo", "barcode" to "Barcode").forEach { (mode, label) ->
                    FilterChip(d.mode == mode, { cancelLookup(); scanning = false; update { it.copy(mode = mode) }; message = null }, label = { Text(label) })
                }
            }
            if (d.mode == "photo") {
                Text("Take or choose a photo, share it in your AI chat, then bring its reply here for review.")
                OutlinedButton(onClick = {
                    try {
                        val dir = File(context.filesDir, "draft_photos").apply { mkdirs() }
                        val file = File.createTempFile("camera_", ".jpg", dir)
                        update { it.copy(capturePath = file.absolutePath) }
                        takePhoto.launch(FileProvider.getUriForFile(context, "${context.packageName}.photos", file))
                    } catch (_: Exception) { message = "No camera app could be opened. Try choosing a photo." }
                }, modifier = Modifier.fillMaxWidth()) { Text("Take a meal photo") }
                OutlinedButton(onClick = { choosePhoto.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("Choose a photo") }
                ChatHandoff(d.photoUri, onResult = ::receive)
            } else {
                Text("Check community-supplied nutrition against the package label.")
                if (scanning) BarcodeCamera(onCode = { scanning = false; lookup(it) }, close = { scanning = false })
                else Button(onClick = { scanning = true }) { Text("Open barcode scanner") }
                OutlinedTextField(d.barcode, { value -> update { it.copy(barcode = value.take(32)) } }, Modifier.fillMaxWidth(), label = { Text("Or enter barcode digits") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Button(enabled = d.barcode.matches(Regex("[0-9]{8}|[0-9]{12,14}")), onClick = { lookup(d.barcode) }) { Text("Look up product") }
            }
        }
        d.review?.let { rows ->
            Text("Review suggestions", style = MaterialTheme.typography.titleLarge)
            Text(d.notes)
            rows.forEachIndexed { index, row -> if (index !in d.excluded) key(d.id, index) {
                DraftReviewEditor(row, saving) { changed -> update { current ->
                    current.copy(review = current.review?.toMutableList()?.also { it[index] = changed })
                } }
                TextButton(enabled = !saving, onClick = { update { it.copy(excluded = it.excluded + index) } }) { Text("Remove ${row.name}") }
            } }
            if (d.excluded.isNotEmpty()) TextButton(enabled = !saving, onClick = { update { it.copy(excluded = emptySet()) } }) { Text("Restore removed foods") }
            CaptureMealChoice(d.meal) { value -> update { it.copy(meal = value) } }
            OutlinedTextField(d.portions, { value -> update { it.copy(portions = value) } }, Modifier.fillMaxWidth(), enabled = !saving,
                label = { Text("Overall portion multiplier (0.01–100)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text("1 uses each included food's described portion. No weight/volume conversion is assumed.")
            val entries = d.entries()
            entries?.let { Text("${it.size} foods · ${it.calories()} kcal total", style = MaterialTheme.typography.titleMedium) }
            Button(enabled = !saving && entries != null, onClick = {
                vm.error.value = null; saving = true
                vm.saveCapture(d) { saving = false; close() }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Saving…" else "Confirm & log ${entries?.size ?: 0} food(s)") }
            if (entries == null) Text("Include at least one food and correct invalid values before logging.")
        }
        TextButton(enabled = !busy && !saving, onClick = { confirmDiscard = true }) { Text("Discard draft") }
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard this draft?") },
        text = { Text("This removes the unsaved review, reply and private draft photos. Logged meals and original gallery photos stay unchanged.") },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.discardDraft(onDone = close) }) { Text("Discard draft") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } })
}

@Composable private fun CaptureMealChoice(value: String, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Meal: $value") }
        DropdownMenu(open, { open = false }) {
            listOf("Breakfast", "Lunch", "Dinner", "Snack").forEach { meal -> DropdownMenuItem(text = { Text(meal) }, onClick = { change(meal); open = false }) }
        }
    }
}

@Composable internal fun DraftReviewEditor(r: ReviewDraft, saving: Boolean, update: (ReviewDraft) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (r.notes.isNotBlank()) Text(r.notes)
            @Composable fun field(label: String, value: String, numeric: Boolean = false, change: (String) -> Unit) {
                OutlinedTextField(value, change, Modifier.fillMaxWidth(), enabled = !saving, label = { Text(label) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
            }
            field("Food name", r.name) { update(r.copy(name = it)) }
            field("Described portion", r.serving) { update(r.copy(serving = it)) }
            if (r.source.startsWith("AI chat estimate")) {
                Text("Correct a food count", style = MaterialTheme.typography.titleSmall)
                Text("For an estimate of 3 hotdogs when you ate 4, enter 3 and 4 below. Nutrition scales by 4/3. Keep the original described portion as the nutrition reference. Leave both blank for no correction.")
                field("Count in AI estimate", r.estimatedCount, true) { update(r.copy(estimatedCount = it)) }
                field("Count actually eaten", r.eatenCount, true) { update(r.copy(eatenCount = it)) }
                Text("Use similar-size pieces of this food. Amount and overall multipliers also apply.")
            }
            field("Calories for that portion", r.calories, true) { update(r.copy(calories = it)) }
            field("Protein (g)", r.protein, true) { update(r.copy(protein = it)) }
            field("Carbs (g)", r.carbs, true) { update(r.copy(carbs = it)) }
            field("Fat (g)", r.fat, true) { update(r.copy(fat = it)) }
            nutritionReviewNote(r.calories, r.protein, r.carbs, r.fat)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            var basisMenu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(enabled = !saving, onClick = { basisMenu = true }) { Text("Known reference: ${r.basisUnit ?: "Described serving only"}") }
                DropdownMenu(basisMenu, { basisMenu = false }) {
                    listOf("Described serving only", "g", "ml").forEach { unit -> DropdownMenuItem(text = { Text(unit) }, onClick = {
                        update(r.copy(basisUnit = unit.takeIf { it != "Described serving only" },
                            basisQuantity = if (unit == "Described serving only") null else r.basisQuantity ?: if (r.source.startsWith("Open Food Facts")) "100" else "",
                            serving = if (r.source.startsWith("Open Food Facts") && r.serving == "100 g / 100 ml (check label)" && unit != "Described serving only") "100 $unit" else r.serving,
                            quantityUnit = "servings", amount = portionFactor(r.amount, r.quantityUnit, r.basisQuantity?.toDoubleOrNull(), r.basisUnit)?.toString() ?: r.amount)); basisMenu = false
                    }) }
                }
            }
            if (r.basisUnit != null) {
                field("${r.basisUnit} in the described serving (check label)", r.basisQuantity ?: "", true) { update(r.copy(basisQuantity = it)) }
                Text("Enter a known measured/label amount. Weight and volume are never treated as interchangeable.")
            }
            var unitMenu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(enabled = !saving, onClick = { unitMenu = true }) { Text("Enter amount as: ${r.quantityUnit}") }
                DropdownMenu(unitMenu, { unitMenu = false }) {
                    (listOf("servings") + listOfNotNull(r.basisUnit)).forEach { unit -> DropdownMenuItem(text = { Text(unit) }, onClick = {
                        convertedPortionAmount(r.amount, r.quantityUnit, unit, r.basisQuantity?.toDoubleOrNull(), r.basisUnit)?.let { amount ->
                            update(r.copy(quantityUnit = unit, amount = amount))
                        }
                        unitMenu = false
                    }) }
                }
            }
            field("Amount (${r.quantityUnit})", r.amount, true) { update(r.copy(amount = it)) }
            Text("In servings, 0.5 means half the described portion. Editing its description does not recalculate nutrition.")
            Text("Source: ${r.source}", style = MaterialTheme.typography.bodySmall)
            r.food()?.let { Text("Adjusted food: ${it.calories} kcal; ${it.protein} g protein; ${it.carbs} g carbs; ${it.fat} g fat") }
            if (r.food() == null) Text("Correct blank or invalid values before confirming.", color = MaterialTheme.colorScheme.error)
        }
    }
}
