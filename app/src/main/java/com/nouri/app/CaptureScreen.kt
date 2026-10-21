package com.nouri.app

import android.net.Uri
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
import androidx.core.content.FileProvider
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.ConnectionResult
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

@Composable
fun CaptureScreen(date: LocalDate, initialMode: String, vm: NouriViewModel, close: () -> Unit) {
    val context = LocalContext.current

    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
    var capturePath by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<Suggestions?>(null) }
    var reviewed by remember { mutableStateOf<List<Food?>>(emptyList()) }
    var excluded by remember { mutableStateOf(setOf<Int>()) }
    var meal by rememberSaveable { mutableStateOf("Snack") }
    var servings by rememberSaveable { mutableStateOf("1") }
    fun receive(result: Suggestions) {
        suggestions = result
        reviewed = result.items.map { it.food }
        excluded = emptySet()
        servings = "1"
    }
    fun lookup(value: String) {
        code = value
        scope.launch {
            busy = true; message = null
            try { receive(lookupBarcode(value)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { message = e.message ?: "Lookup failed. Check your connection and retry." }
            finally { busy = false }
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) capturePath?.let { photoUri = FileProvider.getUriForFile(context, "${context.packageName}.photos", File(it)).toString() }
        else { capturePath?.let { File(it).delete() }; capturePath = null; message = "Photo capture canceled." }
    }
    val choosePhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { capturePath?.let { File(it).delete() }; capturePath = null; photoUri = uri.toString() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(enabled = !saving, onClick = close) { Text("Back to journal") }
        Text("${if (mode == "photo") "Photo meal estimate" else "Scan a food barcode"}", style = MaterialTheme.typography.headlineSmall)
        Text("Logging for $date · Review everything before saving.")
        if (!busy && suggestions == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(mode == "photo", { mode = "photo"; message = null }, label = { Text("Meal photo") })
            FilterChip(mode == "barcode", { mode = "barcode"; message = null }, label = { Text("Barcode") })
        }
        if (message != null) Text(message!!, color = MaterialTheme.colorScheme.error)
        if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Looking up the product… Going back leaves your journal unchanged.") }
        if (suggestions == null && !busy) {
            if (mode == "photo") {
                Text("Use your AI chat without an API key. Take or choose a photo, share it with the copied prompt, then paste the AI reply below. You choose what to send and confirm every estimate. Your chat provider may require sign-in and apply usage limits.")
                OutlinedButton(onClick = {
                    try {
                        val dir = File(context.cacheDir, "meal_photos").apply { mkdirs() }
                        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
                        val file = File.createTempFile("meal_", ".jpg", dir)
                        capturePath = file.absolutePath
                        takePhoto.launch(FileProvider.getUriForFile(context, "${context.packageName}.photos", file))
                    } catch (_: Exception) { message = "No camera app could be opened. Try choosing a photo." }
                }, modifier = Modifier.fillMaxWidth()) { Text("Take a meal photo") }
                OutlinedButton(onClick = { choosePhoto.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("Choose a photo") }
                ChatHandoff(photoUri, onResult = ::receive)
            } else {
                Text("The scanner reads the barcode on your device using Google Play services. Lookup sends the product code to Open Food Facts. Their community data can be incomplete; check the package label.")
                Button(onClick = {
                    message = null
                    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
                        message = "Google Play services is required for camera scanning. Enter the barcode below instead."
                    } else {
                        busy = true
                        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_ITF).enableAutoZoom().build()
                        GmsBarcodeScanning.getClient(context, options).startScan()
                            .addOnSuccessListener { barcode -> busy = false; barcode.rawValue?.let { lookup(it) } ?: run { message = "No readable product code. Please try again." } }
                            .addOnCanceledListener { busy = false; message = "Scan canceled." }
                            .addOnFailureListener { busy = false; message = "Scanner unavailable. Connect to the internet to download its module, retry, or enter the code below." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Open barcode scanner") }
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Or enter barcode digits") }, singleLine = true)
                Button(enabled = code.matches(Regex("[0-9]{8}|[0-9]{12,14}")), onClick = { lookup(code) }) { Text("Look up product") }
            }
        }
        suggestions?.let { result ->
            Text("Review suggestions", style = MaterialTheme.typography.titleLarge)
            Text(result.notes)
            if (result.items.isEmpty()) Text("No foods identified. Try a clearer photo or use manual logging.")
            result.items.forEachIndexed { index, suggestion ->
                if (index !in excluded) key(index) {
                    SuggestionEditor(suggestion, saving) { updated -> reviewed = reviewed.toMutableList().also { it[index] = updated } }
                    TextButton(enabled = !saving, onClick = { excluded = excluded + index }) { Text("Remove ${suggestion.food.name}") }
                }
            }
            if (result.items.isNotEmpty()) {
                CaptureMealChoice(meal) { meal = it }
                OutlinedTextField(servings, { servings = it }, Modifier.fillMaxWidth(), label = { Text("Portion multiplier (0.01–100)") }, singleLine = true)
                Text("1 means the full described portion of each included item. For barcode values per 100 g, use 0.3 for 30 g.")
                val included = reviewed.filterIndexed { index, _ -> index !in excluded }
                Button(enabled = !saving && included.isNotEmpty() && included.all { it != null } && validNumber(servings, .01, 100.0), onClick = {
                    vm.error.value = null
                    message = null
                    saving = true
                    vm.saveReviewedEntries(included.filterNotNull().map { it.entry(date, servings.toDouble(), meal) }) { saving = false; close() }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Saving…" else "Confirm & log ${included.size} food(s)") }
                // A failed Room write keeps this review open so the user can retry.
                val saveError by vm.error.collectAsState()
                LaunchedEffect(saveError) { if (saveError != null) { saving = false; message = saveError } }
            }
            TextButton(enabled = !saving, onClick = { suggestions = null; reviewed = emptyList(); message = null }) { Text("Discard & start again") }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable private fun CaptureMealChoice(value: String, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Meal: $value") }
        DropdownMenu(open, { open = false }) {
            listOf("Breakfast", "Lunch", "Dinner", "Snack").forEach { meal ->
                DropdownMenuItem(text = { Text(meal) }, onClick = { change(meal); open = false })
            }
        }
    }
}

@Composable internal fun SuggestionEditor(suggestion: NutritionSuggestion, saving: Boolean, update: (Food?) -> Unit) {
    val food = suggestion.food
    var name by rememberSaveable { mutableStateOf(food.name) }
    var serving by rememberSaveable { mutableStateOf(food.serving) }
    var calories by rememberSaveable { mutableStateOf(food.calories.toString()) }
    var protein by rememberSaveable { mutableStateOf(food.protein.toString()) }
    var carbs by rememberSaveable { mutableStateOf(food.carbs.toString()) }
    var fat by rememberSaveable { mutableStateOf(food.fat.toString()) }
    var amount by rememberSaveable { mutableStateOf("1") }
    val valid = name.isNotBlank() && serving.isNotBlank() && calories.toIntOrNull() in 0..10000 &&
        validNumber(protein, 0.0, 1000.0) && validNumber(carbs, 0.0, 2000.0) && validNumber(fat, 0.0, 1000.0) && validNumber(amount, .01, 100.0)
    LaunchedEffect(name, serving, calories, protein, carbs, fat, amount) {
        update(if (valid) food.copy(name = name.trim(), serving = serving.trim(), calories = calories.toInt(), protein = protein.toDouble(), carbs = carbs.toDouble(), fat = fat.toDouble()).portion(amount.toDouble()) else null)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (suggestion.notes.isNotBlank()) Text(suggestion.notes)
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Food name") })
            OutlinedTextField(serving, { serving = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Described portion") })
            OutlinedTextField(calories, { calories = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Calories for that portion") })
            OutlinedTextField(protein, { protein = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Protein (g)") })
            OutlinedTextField(carbs, { carbs = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Carbs (g)") })
            OutlinedTextField(fat, { fat = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Fat (g)") })
            OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), enabled = !saving, label = { Text("Amount of this portion (0.01–100)") })
            Text("1 means the described portion; 0.5 means half. This amount scales this food's nutrition. Changing only its description does not recalculate the values above.")
            Text("Source: ${food.source}", style = MaterialTheme.typography.bodySmall)
            if (!valid) Text("Correct blank or invalid values before confirming.", color = MaterialTheme.colorScheme.error)
        }
    }
}

