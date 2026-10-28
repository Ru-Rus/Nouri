package com.nouri.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun ChartCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun CalorieRing(eaten: Int, target: Int) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progress = (eaten.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(124.dp).semantics { contentDescription = "$eaten of $target kcal recorded. ${(eaten.toDouble() / target.coerceAtLeast(1) * 100).roundToInt()} percent of target." }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 12.dp.toPx()
                val inset = stroke / 2
                val bounds = Size(size.width - stroke, size.height - stroke)
                drawArc(track, -90f, 360f, false, Offset(inset, inset), bounds, style = Stroke(stroke))
                if (progress > 0) drawArc(primary, -90f, progress * 360, false, Offset(inset, inset), bounds, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text("${(eaten.toDouble() / target.coerceAtLeast(1) * 100).roundToInt()}%", style = MaterialTheme.typography.headlineSmall)
        }
    }
    val summary: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$eaten kcal eaten", style = MaterialTheme.typography.titleLarge)
            Text("$target kcal target")
            Text(if (eaten <= target) "${target - eaten} kcal remaining" else "${eaten - target} kcal above target")
        }
    }
    if (largeText) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) { ring(); summary() }
    else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) { ring(); summary() }
}

@Composable
internal fun SliceChart(title: String, slices: List<NutritionSlice>, explanation: String) {
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.error)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val total = slices.sumOf { it.value.coerceAtLeast(0.0) }
    val description = if (total <= 0) "$title: no positive energy values recorded" else "$title: " + slices.joinToString { "${it.label} ${(it.value / total * 100).roundToInt()} percent" }
    ChartCard(title) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(164.dp).semantics { contentDescription = description }) {
                val stroke = 30.dp.toPx()
                val bounds = Size(size.width - stroke, size.height - stroke)
                val offset = Offset(stroke / 2, stroke / 2)
                if (total <= 0) drawArc(track, 0f, 360f, false, offset, bounds, style = Stroke(stroke))
                var angle = -90f
                slices.forEachIndexed { index, slice ->
                    val sweep = if (total > 0) (slice.value.coerceAtLeast(0.0) / total * 360).toFloat() else 0f
                    if (sweep > 0) drawArc(colors[index % colors.size], angle, sweep, false, offset, bounds, style = Stroke(stroke))
                    angle += sweep
                }
            }
        }
        slices.forEachIndexed { index, slice ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp).background(colors[index % colors.size], CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(slice.label)
                    Text("${slice.value.roundToInt()} kcal · ${if (total > 0) (slice.value / total * 100).roundToInt() else 0}%")
                }
            }
        }
        if (total <= 0) Text("No positive energy values recorded yet.")
        Text(explanation, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun MacroBreakdown(entries: List<Entry>, profile: Profile?, showShare: Boolean = true) {
    val totals = entries.nutritionTotals()
    if (showShare) MacroEnergyShare(entries)
    ChartCard("Macros in grams") {
        val values = listOf(Triple("Protein", totals.protein, profile?.protein), Triple("Carbs", totals.carbs, profile?.carbs), Triple("Fat", totals.fat, profile?.fat))
        values.forEach { (name, grams, target) ->
            Text("$name: ${grams.roundToInt()} g" + if (profile?.trackCalories == true && target != null) " / $target g" else "")
            if (profile?.trackCalories == true && target != null && target > 0) LinearProgressIndicator(
                progress = { (grams.toFloat() / target).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun MacroEnergyShare(entries: List<Entry>) {
    SliceChart("Macro energy share", entries.nutritionTotals().macroSlices(), "Approximate energy share uses protein/carbs × 4 and fat × 9 kcal per gram. Label calories can differ because of rounding, fibre and other components.")
}

@Composable
internal fun DailyBars(days: List<ChartDay>, target: Int?, selected: LocalDate, select: (LocalDate) -> Unit) {
    val highest = maxOf(days.maxOfOrNull { it.calories } ?: 0, target ?: 0, 1).toFloat()
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.primary.copy(alpha = .5f)
    val outline = MaterialTheme.colorScheme.outlineVariant
    val targetColor = MaterialTheme.colorScheme.tertiary
    val label = DateTimeFormatter.ofPattern("MMM d")
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue, days.size) { scroll.scrollTo(scroll.maxValue) }
    ChartCard("Daily calorie intake") {
        Text("Top of scale: ${highest.roundToInt()} kcal" + if (target != null) " · target guide: $target kcal" else "")
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.forEach { day ->
                Column(Modifier.width(62.dp).clickable { select(day.date) }.semantics {
                    contentDescription = "${day.date}: ${if (day.logged) "${day.calories} kcal" else "No entries"}. Select day."
                }.padding(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (day.logged) "${day.calories}" else "—", style = MaterialTheme.typography.labelSmall)
                    Canvas(Modifier.fillMaxWidth().height(128.dp)) {
                        val barWidth = size.width * .58f
                        val height = if (day.logged && day.calories > 0) size.height * day.calories / highest else 0f
                        if (height > 0) drawRoundRect(if (day.date == selected) primary else muted,
                            Offset((size.width - barWidth) / 2, size.height - height), Size(barWidth, height), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                        else drawLine(outline, Offset(size.width * .2f, size.height - 2.dp.toPx()), Offset(size.width * .8f, size.height - 2.dp.toPx()), 3.dp.toPx())
                        if (target != null) {
                            val y = size.height * (1 - target / highest)
                            drawLine(targetColor, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                        }
                    }
                    Text(day.date.format(label), style = MaterialTheme.typography.labelSmall)
                    Text(if (day.date == selected) "Selected" else if (day.logged) "Logged" else "No entry", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text("Swipe sideways for more days. Tap a bar to inspect a day. A dash means no entries, not zero intake.", style = MaterialTheme.typography.bodySmall)
        if (target != null) Text("The line uses your current target across this range; past targets were not stored.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun CumulativeLine(days: List<ChartDay>) {
    val values = days.cumulativeCalories()
    val maximum = (values.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val description = "Cumulative recorded intake: ${values.lastOrNull() ?: 0} kcal over ${days.size} calendar days. " + days.joinToString { "${it.date}: ${it.calories} kcal recorded" }
    ChartCard("Cumulative recorded calories") {
        Text("${values.lastOrNull() ?: 0} kcal recorded in this range", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }) {
            val margin = 6.dp.toPx()
            val width = size.width - 2 * margin
            val height = size.height - 2 * margin
            for (i in 0..3) {
                val y = margin + height * i / 3
                drawLine(outline, Offset(margin, y), Offset(size.width - margin, y), 1.dp.toPx())
            }
            val path = Path()
            values.forEachIndexed { index, value ->
                val point = Offset(margin + width * index / (values.size - 1).coerceAtLeast(1), margin + height * (1 - value / maximum))
                if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                if (days[index].logged) drawCircle(primary, 3.dp.toPx(), point)
            }
            drawPath(path, primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(days.first().date.format(DateTimeFormatter.ofPattern("MMM d")))
            Text(days.last().date.format(DateTimeFormatter.ofPattern("MMM d")))
        }
        Text("Scale: 0–${maximum.roundToInt()} kcal. Flat sections mean no additional calories were logged; they do not prove no food was eaten.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun Trends(state: AppState, openDay: (LocalDate) -> Unit) {
    var range by rememberSaveable { mutableIntStateOf(7) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var rangeEditor by rememberSaveable { mutableStateOf(false) }
    var fromText by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(6).toString()) }
    var throughText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var appliedEnd by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var showDailyList by rememberSaveable { mutableStateOf(false) }
    var showCumulative by rememberSaveable { mutableStateOf(false) }
    var selectedText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val selected = LocalDate.parse(selectedText)
    val end = if (custom) LocalDate.parse(appliedEnd) else LocalDate.now()
    val days = remember(state.entries, end, range) { chartDays(state.entries, end, range) }
    val entries = days.flatMap { it.entries }
    val day = days.firstOrNull { it.date == selected } ?: days.last()
    LaunchedEffect(range, end) { if (selected !in days.map { it.date }) selectedText = end.toString() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Your nutrition patterns", style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 14, 30).forEach { count -> FilterChip(!custom && range == count, { range = count; custom = false }, label = { Text("$count days") }) }
        }
        TextButton(onClick = { rangeEditor = !rangeEditor }) { Text(if (rangeEditor) "Hide date range" else "Custom date range") }
        if (rangeEditor) ChartCard("Choose up to 366 days") {
            OutlinedTextField(fromText, { fromText = it }, Modifier.fillMaxWidth(), label = { Text("From (YYYY-MM-DD)") }, singleLine = true)
            OutlinedTextField(throughText, { throughText = it }, Modifier.fillMaxWidth(), label = { Text("Through (YYYY-MM-DD)") }, singleLine = true)
            val count = trendRangeCount(fromText, throughText)
            if (count == null) Text("Enter valid dates in order, covering at most 366 days.", color = MaterialTheme.colorScheme.error)
            Button(enabled = count != null, onClick = { range = count!!; appliedEnd = throughText; custom = true; rangeEditor = false }) { Text("Apply date range") }
        }
        ChartCard(if (custom) "${days.first().date} to $end ($range days)" else "Last $range days") {
            Text("${entries.calories()} kcal recorded · ${entries.size} foods")
            Text("${days.count { it.logged }} of $range days have entries")
            Text(days.loggedDayAverage()?.let { "$it kcal average per logged day" } ?: "Log a meal to start your charts.")
            Text("Days with entries may still be incomplete. Missing days are excluded from the average.", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { showDailyList = !showDailyList }) {
            Text(if (showDailyList) "Show daily chart" else "Show daily list")
        }
        TrendExportPanel(days)
        if (showDailyList) DailyNutritionList(days, openDay)
        else DailyBars(days, state.profile?.takeIf { it.trackCalories && it.calories > 0 }?.calories, day.date) { selectedText = it.toString() }
        ChartCard(day.date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy"))) {
            Text(if (day.logged) "${day.calories} kcal · ${day.entries.size} foods recorded" else "No entries on this day")
            Button(onClick = { openDay(day.date) }) { Text("Open this day's journal") }
        }
        TextButton(onClick = { showCumulative = !showCumulative }) {
            Text(if (showCumulative) "Hide cumulative chart" else "Show cumulative chart")
        }
        if (showCumulative) CumulativeLine(days)
        SliceChart("Calories by meal", entries.mealSlices(), "Share of recorded food calories across this $range-day range.")
        MacroBreakdown(entries, null)
        Text("Charts use your Nouri journal. Health Connect nutrition is kept separate to avoid double counting.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun DailyNutritionList(days: List<ChartDay>, openDay: (LocalDate) -> Unit) {
    var visibleCount by rememberSaveable(days.firstOrNull()?.date.toString(), days.lastOrNull()?.date.toString()) { mutableIntStateOf(30) }
    ChartCard("Daily nutrition list") {
        Text("Recorded amounts only. Days with entries may be incomplete. No entry does not mean zero intake.",
            style = MaterialTheme.typography.bodySmall)
        days.asReversed().take(visibleCount).forEach { day ->
            OutlinedButton(onClick = { openDay(day.date) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(day.date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")))
                    if (day.logged) {
                        val totals = day.entries.nutritionTotals()
                        Text("${totals.calories} kcal · ${day.entries.size} foods recorded")
                        Text("Protein ${totals.protein.roundToInt()} g · Carbs ${totals.carbs.roundToInt()} g · Fat ${totals.fat.roundToInt()} g")
                    } else Text("No entry")
                    Text("Open journal", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (days.size > visibleCount) TextButton(onClick = { visibleCount += 30 }) { Text("Show next 30 days") }
    }
}

