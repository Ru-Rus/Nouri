package com.nouri.app

import android.os.Bundle
import android.app.DatePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val Teal = Color(0xFF297D6B)
private val Canvas = Color(0xFFF7F8F5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NouriApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NouriApp(vm: NouriViewModel = viewModel()) {
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("appearance", 0) }
    var appearance by remember { mutableStateOf(settings.getString("theme", "System") ?: "System") }
    val dark = appearance == "Dark" || (appearance == "System" && isSystemInDarkTheme())
    SideEffect {
        (context as? android.app.Activity)?.window?.let { window ->
            @Suppress("DEPRECATION")
            window.statusBarColor = if (dark) android.graphics.Color.rgb(18, 20, 19) else android.graphics.Color.rgb(247, 248, 245)
            @Suppress("DEPRECATION")
            window.navigationBarColor = if (dark) android.graphics.Color.rgb(18, 20, 19) else android.graphics.Color.rgb(247, 248, 245)
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val date = LocalDate.parse(dateText)
    var adding by rememberSaveable { mutableStateOf(false) }
    var captureMode by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    val snackbars = remember { SnackbarHostState() }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) { notice?.let { snackbars.showSnackbar(it); notice = null } }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Color(0xFF8DD5BE)) else lightColorScheme(primary = Teal, background = Canvas, surface = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.failure != null -> Page {
                    Title("Your journal is unavailable")
                    Text(state.failure!!)
                    Button(onClick = vm::retry) { Text("Retry") }
                }
                state.profile == null -> ProfileForm(null, vm::saveProfile)
                else -> Scaffold(
                    snackbarHost = { SnackbarHost(snackbars) },
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = { TopAppBar(title = { Text("Nouri", fontWeight = FontWeight.Bold) }) },
                    bottomBar = {
                        NavigationBar {
                            listOf("Today", "Trends", "Health", "Profile").forEachIndexed { i, label ->
                                NavigationBarItem(selected = tab == i, onClick = { tab = i },
                                    icon = { Icon(listOf(Icons.Default.Home, Icons.Default.BarChart, Icons.Default.Favorite, Icons.Default.Person)[i], label) },
                                    label = { Text(label) })
                            }
                        }
                    },
                    floatingActionButton = { if (tab == 0) ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Log food") }) }
                ) { padding ->
                    Column(Modifier.padding(padding)) {
                        when (tab) {
                            0 -> Today(state, date, { dateText = it.toString() }, { editing = it })
                            1 -> Trends(state)
                            2 -> HealthScreen()
                            else -> ProfileScreen(state.profile!!, vm, appearance) {
                                appearance = it
                                settings.edit().putString("theme", it).apply()
                            }
                        }
                    }
                }
            }
            if (error != null) AlertDialog(
                onDismissRequest = { vm.error.value = null },
                title = { Text("Change wasn't saved") },
                text = { Text(error!!) },
                confirmButton = { TextButton(onClick = { vm.error.value = null }) { Text("Dismiss") } }
            )
            if (adding) ModalBottomSheet(onDismissRequest = { adding = false }) {
                FoodPicker(state.foods, date, vm::addFood, onCapture = { mode -> adding = false; captureMode = mode }) { vm.saveEntry(it); adding = false }
            }
            captureMode?.let { mode ->
                Dialog(onDismissRequest = { captureMode = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        CaptureScreen(date, mode, vm) { captureMode = null }
                    }
                }
            }
            editing?.let { entry ->
                ModalBottomSheet(onDismissRequest = { editing = null }) {
                    EntryEditor(entry,
                        save = { vm.saveEntry(it); editing = null },
                        delete = { vm.deleteEntry(entry); editing = null },
                        saveFood = { current, done -> vm.error.value = null; vm.saveToLibrary(current) { added ->
                            done()
                            notice = if (added) "Saved to your food library" else "This food is already in your library"
                        } },
                        repeat = { current, target -> vm.error.value = null; vm.repeatEntry(current, target) {
                            dateText = target.toString()
                            editing = null
                            notice = "Copied to ${target.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}"
                        } },
                        writeError = error
                    )
                }
            }
        }
    }
}

@Composable private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable private fun Title(text: String) { Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
@Composable private fun Field(label: String, value: String, numeric: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}
@Composable private fun Choices(label: String, value: String, options: List<String>, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: $value") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { change(option); open = false }) }
        }
    }
}

@Composable private fun Today(state: AppState, date: LocalDate, changeDate: (LocalDate) -> Unit, edit: (Entry) -> Unit) {
    val p = state.profile!!
    val entries = state.entries.filter { it.date == date.toString() }
    Page {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { changeDate(date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
            Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")), Modifier.weight(1f))
            IconButton(onClick = { changeDate(date.plusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
        }
        if (date != LocalDate.now()) TextButton(onClick = { changeDate(LocalDate.now()) }) { Text("Back to today") }
        Panel {
            Text("Welcome, ${p.name}")
            Title("One mindful choice at a time.")
            if (p.trackCalories) {
                Title("${entries.calories()} / ${p.calories} kcal")
                LinearProgressIndicator(progress = { (entries.calories().toFloat() / p.calories).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("Your target is a guide. Every day can look different.")
            } else { Title("${entries.calories()} kcal eaten"); Text("${entries.size} foods logged in Nouri. Enable targets in Profile to compare with a goal.") }
            if (p.trackCalories) Text(if (entries.calories() <= p.calories) "${p.calories - entries.calories()} kcal remaining against your chosen target" else "${entries.calories() - p.calories} kcal above your chosen target")
            Text("Recorded foods only; missing meals are not counted.")
        }
        DailyHealthPanel(date)
        if (p.trackCalories) {
            Title("Daily balance")
            Text("Protein  ${entries.sumOf { it.protein * it.servings }.roundToInt()} / ${p.protein} g")
            Text("Carbs  ${entries.sumOf { it.carbs * it.servings }.roundToInt()} / ${p.carbs} g")
            Text("Fat  ${entries.sumOf { it.fat * it.servings }.roundToInt()} / ${p.fat} g")
        }
        Title("Your meals")
        if (entries.isEmpty()) Text("Nothing logged yet. Tap Log food when you're ready.")
        listOf("Breakfast", "Lunch", "Dinner", "Snack").forEach { meal ->
            val group = entries.filter { it.meal == meal }
            if (group.isNotEmpty()) {
                Text(meal, fontWeight = FontWeight.Bold)
                group.forEach { entry ->
                    Card(onClick = { edit(entry) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(entry.name, fontWeight = FontWeight.SemiBold)
                            if (entry.source != "User supplied") Text(entry.source, style = MaterialTheme.typography.labelSmall)
                            Text("${entry.servings} × ${entry.serving}")
                            Text("${(entry.calories * entry.servings).roundToInt()} kcal")
                            Text("Tap to edit", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(90.dp))
    }
}

@Composable internal fun ProfileForm(existing: Profile?, save: (Profile) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var age by rememberSaveable { mutableStateOf(existing?.age?.toString() ?: "") }
    var height by rememberSaveable { mutableStateOf(existing?.heightCm?.toString() ?: "") }
    var weight by rememberSaveable { mutableStateOf(existing?.weightKg?.toString() ?: "") }
    var activity by rememberSaveable { mutableStateOf(existing?.activity ?: "Moderate") }
    var goal by rememberSaveable { mutableStateOf(existing?.goal ?: "Build awareness") }
    var preferences by rememberSaveable { mutableStateOf(existing?.preferences ?: "") }
    var track by rememberSaveable { mutableStateOf(existing?.trackCalories ?: false) }
    var calories by rememberSaveable { mutableStateOf(existing?.calories?.toString() ?: "2000") }
    var protein by rememberSaveable { mutableStateOf(existing?.protein?.toString() ?: "100") }
    var carbs by rememberSaveable { mutableStateOf(existing?.carbs?.toString() ?: "230") }
    var fat by rememberSaveable { mutableStateOf(existing?.fat?.toString() ?: "67") }
    val valid = name.isNotBlank() && validNumber(age, 18.0, 120.0) && age.toIntOrNull() != null &&
        validNumber(height, 50.0, 260.0) && validNumber(weight, 20.0, 500.0) &&
        (!track || (calories.toIntOrNull() in 1..10000 && protein.toIntOrNull() in 0..1000 && carbs.toIntOrNull() in 0..2000 && fat.toIntOrNull() in 0..1000))
    Page {
        Title(if (existing == null) "Welcome to Nouri" else "Your profile & goals")
        Text("A little awareness, a kinder routine. Your journal stays on this device. You can optionally share a meal photo to your AI chat and paste its estimate back here.")
        Field("Name", name) { name = it }
        Field("Age (18–120)", age, true) { age = it }
        Field("Height (cm, 50–260)", height, true) { height = it }
        Field("Weight (kg, 20–500)", weight, true) { weight = it }
        HealthMeasurementImport { kg, cm ->
            if (kg != null) weight = kg.toString()
            if (cm != null) height = cm.toString()
        }
        Choices("Activity", activity, listOf("Sedentary", "Light", "Moderate", "Active")) { activity = it }
        CalorieCalculator(age.toIntOrNull(), height.toDoubleOrNull(), weight.toDoubleOrNull(), activity) {
            calories = it.toString(); track = true
        }
        Choices("Goal", goal, listOf("Build awareness", "Maintain routine", "Support wellbeing")) { goal = it }
        Field("Dietary preferences (optional)", preferences) { preferences = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(track, { track = it }); Spacer(Modifier.width(12.dp)); Text("Show calories and macro targets")
        }
        if (track) {
            Text("Choose your own targets. Defaults are placeholders, not personalized advice.")
            Field("Calorie target (1–10000 kcal)", calories, true) { calories = it }
            Field("Protein target (0–1000 g)", protein, true) { protein = it }
            Field("Carbohydrate target (0–2000 g)", carbs, true) { carbs = it }
            Field("Fat target (0–1000 g)", fat, true) { fat = it }
        }
        Text("Nouri is for general awareness, not medical advice. This version is designed for adults. Consult a qualified professional for nutrition guidance.")
        if (!valid) Text("Enter a name and valid measurements within the ranges shown.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = valid, onClick = {
            save(Profile(name = name.trim(), age = age.toInt(), heightCm = height.toDouble(), weightKg = weight.toDouble(),
                activity = activity, goal = goal, preferences = preferences.trim(), trackCalories = track,
                calories = if (track) calories.toInt() else existing?.calories ?: 2000,
                protein = if (track) protein.toInt() else existing?.protein ?: 100,
                carbs = if (track) carbs.toInt() else existing?.carbs ?: 230,
                fat = if (track) fat.toInt() else existing?.fat ?: 67))
        }, modifier = Modifier.fillMaxWidth()) { Text(if (existing == null) "Start my journal" else "Save profile") }
    }
}

@Composable private fun ProfileScreen(profile: Profile, vm: NouriViewModel, appearance: String, changeAppearance: (String) -> Unit) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    if (edit) Column {
        TextButton(onClick = { edit = false }) { Text("Back") }
        ProfileForm(profile) { vm.saveProfile(it); edit = false }
    } else Page {
        Title(profile.name)
        Text(profile.goal)
        Choices("Appearance", appearance, listOf("System", "Light", "Dark"), changeAppearance)
        Text("BMI: ${"%.1f".format(profile.weightKg / ((profile.heightCm / 100) * (profile.heightCm / 100)))} · using saved profile measurements")
        Panel { Text("Your personal journal"); Text("Meals and profile are stored locally. Photo sharing opens Android's chooser so you can send it to your chosen AI chat, then paste the reply here. No AI API key, backend or local AI model is needed. Barcode lookup sends the code to Open Food Facts. No ads or analytics. Deleting local data does not delete photos or conversations you sent to another app.") }
        Button(onClick = { edit = true }) { Text("Edit profile, preferences & targets") }
        Text("Manual foods use values you provide. AI photo estimates and Open Food Facts barcode results need your review; source labels are saved with each entry.")
        OutlinedButton(onClick = { confirm = true }) { Text("Delete all local data") }
        Text("Nouri supports awareness and habits. It does not provide medical advice.")
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete your journal?") },
        text = { Text("This permanently removes your profile, custom foods and logged meals from this device.") },
        confirmButton = { TextButton(onClick = { vm.erase(); confirm = false }) { Text("Delete all data") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable private fun FoodPicker(foods: List<Food>, date: LocalDate, addFood: (Food) -> Unit, onCapture: (String) -> Unit, log: (Entry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Food?>(null) }
    var servings by rememberSaveable { mutableStateOf("1") }
    var meal by rememberSaveable { mutableStateOf("Snack") }
    Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("Log something nourishing")
        Text("For ${date.format(DateTimeFormatter.ofPattern("MMM d"))}")
        Button(onClick = { onCapture("photo") }, modifier = Modifier.fillMaxWidth()) { Text("Take or choose a meal photo · AI") }
        OutlinedButton(onClick = { onCapture("barcode") }, modifier = Modifier.fillMaxWidth()) { Text("Scan a product barcode") }
        if (creating) {
            FoodForm { addFood(it); creating = false }
            TextButton(onClick = { creating = false }) { Text("Back to search") }
        } else {
            Field("Search your foods", query) { query = it }
            OutlinedButton(onClick = { creating = true }) { Text("Create a custom food") }
            val results = foods.filter { it.name.contains(query.trim(), ignoreCase = true) }
            if (results.isEmpty()) Text(if (foods.isEmpty()) "Your food library is empty. Create a food using a package label to get started." else "No matching foods. Try another name or create one.")
            results.forEach { food ->
                OutlinedButton(onClick = { selected = food }, modifier = Modifier.fillMaxWidth()) {
                    Text("${if (selected?.id == food.id) "✓ " else ""}${food.name} · ${food.serving}")
                }
            }
            selected?.let { food ->
                Text("${food.name} · ${food.calories} kcal per ${food.serving}")
                Text("Source: ${food.source}", style = MaterialTheme.typography.bodySmall)
                Field("Servings (0.01–100)", servings, true) { servings = it }
                Choices("Meal", meal, listOf("Breakfast", "Lunch", "Dinner", "Snack")) { meal = it }
                Button(enabled = validNumber(servings, .01, 100.0), onClick = { log(food.entry(date, servings.toDouble(), meal)) }, modifier = Modifier.fillMaxWidth()) { Text("Add to journal") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun FoodForm(save: (Food) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var serving by rememberSaveable { mutableStateOf("") }
    var calories by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    Field("Food name", name) { name = it }
    Field("Serving (e.g. 100 g or 1 cup)", serving) { serving = it }
    Field("Calories per serving (0–10000)", calories, true) { calories = it }
    Field("Protein per serving (g, 0–1000)", protein, true) { protein = it }
    Field("Carbs per serving (g, 0–2000)", carbs, true) { carbs = it }
    Field("Fat per serving (g, 0–1000)", fat, true) { fat = it }
    Field("Source (e.g. package label / brand)", source) { source = it }
    val valid = name.isNotBlank() && serving.isNotBlank() && source.isNotBlank() && calories.toIntOrNull() in 0..10000 &&
        validNumber(protein, 0.0, 1000.0) && validNumber(carbs, 0.0, 2000.0) && validNumber(fat, 0.0, 1000.0)
    Text("Enter all nutrition values per serving, including zero when appropriate.")
    Button(enabled = valid, onClick = { save(Food(name = name.trim(), serving = serving.trim(), calories = calories.toInt(), protein = protein.toDouble(), carbs = carbs.toDouble(), fat = fat.toDouble(), source = source.trim())) }) { Text("Save food") }
}

@Composable internal fun EntryEditor(entry: Entry, save: (Entry) -> Unit, delete: () -> Unit,
    saveFood: (Entry, () -> Unit) -> Unit, repeat: (Entry, LocalDate) -> Unit,
    writeError: String? = null) {
    var servings by rememberSaveable(entry.id) { mutableStateOf(entry.servings.toString()) }
    var meal by rememberSaveable(entry.id) { mutableStateOf(entry.meal) }
    var target by rememberSaveable(entry.id) { mutableStateOf(LocalDate.now().toString()) }
    var savingFood by remember { mutableStateOf(false) }
    var savedFood by rememberSaveable(entry.id) { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var calendar by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { calendar?.dismiss() } }
    LaunchedEffect(writeError) { if (writeError != null) { savingFood = false; copying = false } }
    val valid = validNumber(servings, .01, 100.0)
    val targetDate = runCatching { LocalDate.parse(target) }.getOrNull()
    fun current() = entry.copy(servings = servings.toDouble(), meal = meal)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title(entry.name)
        Text("Logged on ${LocalDate.parse(entry.date).format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}")
        Text("One serving: ${entry.serving}")
        Field("Servings (0.01–100)", servings, true) { servings = it }
        Choices("Meal", meal, listOf("Breakfast", "Lunch", "Dinner", "Snack")) { meal = it }
        Button(enabled = validNumber(servings, .01, 100.0), onClick = { save(entry.copy(servings = servings.toDouble(), meal = meal)) }) { Text("Save changes") }
        HorizontalDivider()
        Text("Use this food again", style = MaterialTheme.typography.titleMedium)
        Text("Save its original serving and nutrition to your food library, so you can find it in Log food without asking AI again.")
        OutlinedButton(enabled = valid && !savingFood && !savedFood, onClick = {
            savingFood = true
            saveFood(current()) { savingFood = false; savedFood = true }
        }) { Text(if (savedFood) "Saved in your library" else if (savingFood) "Saving…" else "Save to food library") }
        Text("Choose the copy's date", style = MaterialTheme.typography.titleMedium)
        Text(targetDate?.let { "Copy to: ${it.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy"))}" } ?: "Choose a destination date")
        OutlinedButton(enabled = !copying, onClick = {
            val initial = targetDate ?: LocalDate.now()
            calendar?.dismiss()
            calendar = DatePickerDialog(context, { _, year, month, day ->
                target = LocalDate.of(year, month + 1, day).toString()
            }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply { show() }
        }, modifier = Modifier.fillMaxWidth()) { Text("Choose another date") }
        Field("Copy to date (YYYY-MM-DD)", target) { target = it }
        TextButton(onClick = { target = LocalDate.now().toString() }) { Text("Use today") }
        if (targetDate == null) Text("Enter a valid date, for example 2026-10-17.", color = MaterialTheme.colorScheme.error)
        Text("Copies the servings and meal type shown above. Your original entry stays on its original date.")
        OutlinedButton(enabled = valid && targetDate != null && !copying, onClick = { copying = true; repeat(current(), targetDate!!) }) { Text(if (copying) "Copying…" else "Copy food to selected date") }
        HorizontalDivider()
        OutlinedButton(onClick = delete) { Text("Delete entry") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun Trends(state: AppState) {
    val days = (6L downTo 0L).map { LocalDate.now().minusDays(it) }
    val recent = state.entries.filter { it.date in days.map(LocalDate::toString) }
    Page {
        Title("Your last seven days")
        Text("Small patterns are more useful than perfect days.")
        if (recent.isEmpty()) Panel { Text("Your story starts with your first entry. Trends will appear as you log meals.") }
        else {
            Panel {
                Title("${recent.size} foods logged")
                if (state.profile!!.trackCalories) Text("${recent.calories() / days.count { day -> recent.any { it.date == day.toString() } }} kcal average per logged day")
                Text("Days without entries are incomplete, not zero-intake days.")
            }
            days.forEach { day ->
                val entries = recent.filter { it.date == day.toString() }
                Text("${day.format(DateTimeFormatter.ofPattern("EEE, MMM d"))}: " +
                    if (entries.isEmpty()) "No entries" else if (state.profile!!.trackCalories) "${entries.calories()} kcal · ${entries.size} foods" else "${entries.size} foods")
            }
        }
    }
}
