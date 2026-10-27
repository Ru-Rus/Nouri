package com.nouri.app
import androidx.core.content.edit

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
internal fun HealthMeasurementImport(use: (Double?, Double?) -> Unit) {
    val context = LocalContext.current
    val health = remember { HealthData(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    OutlinedButton(enabled = !busy, onClick = {
        scope.launch {
            busy = true
            try {
                val summary = health.summary(LocalDate.now())
                use(summary.weight, summary.height)
                message = if (summary.weight == null && summary.height == null) "No accessible measurements. Connect weight/height in Health first; allow history for older records."
                    else "Filled the latest accessible measurements: weight ${summary.weightAt?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: "unavailable"}, height ${summary.heightAt?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: "unavailable"}. Review them, then save your profile."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Could not read measurements. Check Health Connect access and retry." }
            finally { busy = false }
        }
    }) { Text(if (busy) "Reading measurements…" else "Use Health Connect weight & height") }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

@Composable
internal fun CalorieCalculator(age: Int?, height: Double?, weight: Double?, activity: String, persistEquation: Boolean = true, use: (Int) -> Unit) {
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("energy_settings", 0) }
    var equation by rememberSaveable { mutableStateOf(if (persistEquation) settings.getString("equation", "Range") ?: "Range" else "Range") }
    var goal by rememberSaveable { mutableStateOf("Maintain weight") }
    val estimate = if (age != null && height != null && weight != null) estimateEnergy(age, height, weight, activity, equation) else null
    Text("Estimate your calorie needs", style = MaterialTheme.typography.titleMedium)
    Text("BMI alone does not set calorie needs. This adult estimate uses age, height, weight and activity. Light ≈ light exercise 1–3 days/week; Moderate ≈ 3–5; Active ≈ 6–7.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Range", "Female", "Male").forEach { value ->
            FilterChip(equation == value, { equation = value; if (persistEquation) settings.edit { putString("equation", value) } }, label = { Text(value) })
        }
    }
    Text("Choose the sex-specific equation, or Range to see both estimates.")
    if (estimate != null) {
        Text("BMI: ${"%.1f".format(estimate.bmi)}")
        val range = if (estimate.low == estimate.high) "${estimate.low}" else "${estimate.low}–${estimate.high}"
        Text("Estimated maintenance: $range kcal/day")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Maintain weight", "Lose gradually", "Gain gradually").forEach { value ->
                FilterChip(goal == value, { goal = value }, label = { Text(value) }, modifier = Modifier.weight(1f))
            }
        }
        val adjustment = when (goal) { "Lose gradually" -> -250; "Gain gradually" -> 250; else -> 0 }
        val target = ((estimate.low + estimate.high) / 2) + adjustment
        val allowed = target in 1200..10000 && !(goal == "Lose gradually" && estimate.bmi < 18.5)
        Text("Suggested starting target: $target kcal/day${if (equation == "Range") " (midpoint of the range)" else ""}. ${if (adjustment != 0) "Uses a $adjustment kcal adjustment." else ""}")
        Text("Mifflin–St Jeor estimate, not a measured requirement. Review your weight trend and adjust. Not intended for pregnancy, breastfeeding or medical nutrition needs.")
        if (!allowed) Text("This estimate needs individual guidance; choose your own target with a qualified professional.")
        Button(enabled = allowed, onClick = { use(target) }) { Text("Use estimate as my target") }
    } else Text("Enter valid adult measurements above to calculate.")
}

@Composable
internal fun DailyHealthPanel(date: LocalDate) {
    val context = LocalContext.current
    val health = remember { HealthData(context) }
    val scope = rememberCoroutineScope()
    var summary by remember(date) { mutableStateOf(HealthSummary(date)) }
    var busy by remember(date) { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun refresh() {
        val request = ++generation
        scope.launch {
            busy = true
            summary = HealthSummary(date)
            try {
                val result = health.summary(date)
                if (request == generation) summary = result
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (request == generation) summary = HealthSummary(date, message = "Could not read Health Connect. Check access in Health.") }
            finally { if (request == generation) busy = false }
        }
    }
    LaunchedEffect(date) { refresh() }
    OnHealthResume { refresh() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Health Connect · $date", style = MaterialTheme.typography.titleMedium)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Food energy: ${summary.nutrition?.roundToInt()?.let { "$it kcal" } ?: "No accessible data"}")
            Text("Steps: ${summary.steps ?: "No accessible data"}")
            Text("Total energy burned: ${summary.burned?.roundToInt()?.let { "$it kcal" } ?: "No accessible data"}")
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide health details" else "Show health details") }
            if (expanded) {
                Text("Health Connect food energy is shown separately from Nouri meals to avoid counting the same meal twice. Burned calories are not added to your target.")
                if (summary.weight != null || summary.height != null) {
                    Text("Latest available measurements (not limited to selected day):")
                    summary.weight?.let { Text("Weight: ${"%.1f".format(it)} kg · ${summary.weightAt?.atZone(ZoneId.systemDefault())?.toLocalDate()}") }
                    summary.height?.let { Text("Height: ${"%.1f".format(it)} cm · ${summary.heightAt?.atZone(ZoneId.systemDefault())?.toLocalDate()}") }
                    Text("Measurements do not overwrite your profile. Update Profile to use them in your calorie estimate.")
                }
            }
            summary.message?.let { Text(it) }
            OutlinedButton(enabled = !busy, onClick = ::refresh) { Text("Refresh health summary") }
        }
    }
}
