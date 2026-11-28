package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class PlateDaySummary(
    val date: LocalDate,
    val dishes: List<DishSaveEntity>,
    val entries: List<Entry>,
    val totalCalories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val targetCalories: Int?,
    val rimProgress: Float?
)

/** Pure engine for PlateDiary 2.2 "Calories, on a Plate" + Nouri Edge macro aggregation. */
object CaloriesPlateEngine {
    fun buildDaySummary(
        date: LocalDate,
        moments: List<MomentFull>,
        entries: List<Entry>,
        profile: Profile
    ): PlateDaySummary {
        val dateIso = date.toString()
        val dayDishes = moments.filter { it.moment.date == dateIso }.flatMap { it.dishes.map { df -> df.dish } }
        val dayEntries = entries.filter { it.date == dateIso }
        val entryIds = dayEntries.map { it.id }.toSet()

        // Combine visual dish calories + legacy entries without double-counting linked rows
        val unlinkedDishCals = dayDishes
            .filter { it.legacyEntryId == null || it.legacyEntryId !in entryIds }
            .sumOf { it.calories ?: 0 }
        val entryCals = dayEntries.calories()
        val totalCals = unlinkedDishCals + entryCals

        val unlinkedDishes = dayDishes.filter { it.legacyEntryId == null || it.legacyEntryId !in entryIds }
        val protein = dayEntries.sumOf { it.protein * it.servings } + unlinkedDishes.sumOf { it.protein ?: 0.0 }
        val carbs = dayEntries.sumOf { it.carbs * it.servings } + unlinkedDishes.sumOf { it.carbs ?: 0.0 }
        val fat = dayEntries.sumOf { it.fat * it.servings } + unlinkedDishes.sumOf { it.fat ?: 0.0 }

        // Rim fills ONLY if the user explicitly set a daily target > 0
        val target = profile.calories.takeIf { profile.trackCalories && it > 0 }
        val progress = target?.let { (totalCals.toFloat() / it.toFloat()).coerceIn(0f, 1f) }

        return PlateDaySummary(
            date = date,
            dishes = dayDishes,
            entries = dayEntries,
            totalCalories = totalCals,
            proteinGrams = protein,
            carbsGrams = carbs,
            fatGrams = fat,
            targetCalories = target,
            rimProgress = progress
        )
    }

    /** Computes radial (xNorm, yNorm) coordinates around the plate rim for dish cutouts. */
    fun radialDishPositions(count: Int, radiusFraction: Float = 0.36f): List<Pair<Float, Float>> {
        if (count <= 0) return emptyList()
        val n = count.coerceAtMost(10)
        return (0 until n).map { i ->
            val angle = -PI / 2.0 + (2.0 * PI * i / n)
            val x = 0.5f + (cos(angle).toFloat() * radiusFraction)
            val y = 0.5f + (sin(angle).toFloat() * radiusFraction)
            x to y
        }
    }
}

/**
 * Phase 8: Opt-In "Calories, on a Plate" (PlateDiary 2.2) + Nouri's Edge Full Nutrition & Health Connect Suite.
 * Strictly OFF by default until the user explicitly enables `profile.trackCalories`.
 */
@Composable
fun CaloriesPlateScreen(
    state: AppState,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    moments: List<MomentFull>,
    mediaVault: MediaVault,
    onToggleTrackCalories: (Boolean) -> Unit,
    onSnapTable: () -> Unit,
    onOpenTrends: () -> Unit,
    onOpenHealth: () -> Unit,
    fullNutritionContent: @Composable () -> Unit
) {
    val profile = state.profile ?: return

    if (!profile.trackCalories) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            Text(
                "Calories, on a Plate",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                "Turned off by default so Nouri stays a calm visual food memory journal with zero number pressure.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("When you turn it on, you get:", fontWeight = FontWeight.Bold)
                    Text("• Today's Plate — your saved dish cutouts arranged around a calm ~kcal rim, with previous days one swipe away.", style = MaterialTheme.typography.bodySmall)
                    Text("• Optional Nouri Edge expansion — Protein/Carbs/Fat macros, ML Kit barcode + Open Food Facts, Mifflin–St Jeor TDEE calculator, and Trend charts.", style = MaterialTheme.typography.bodySmall)
                    Text("• Read-only Android Health Connect — steps, energy burned, workouts & records (Nouri never writes back to Health Connect).", style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(
                onClick = { onToggleTrackCalories(true) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Turn on Calories, on a Plate")
            }
            OutlinedButton(
                onClick = onOpenHealth,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open read-only Health Connect hub")
            }
        }
        return
    }

    var expandedNutrition by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        // Mode switcher: Calm Plate (PlateDiary 2.2) vs Full Macros & Health (Nouri Edge)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !expandedNutrition,
                    onClick = { expandedNutrition = false },
                    label = { Text("Today's Plate") }
                )
                FilterChip(
                    selected = expandedNutrition,
                    onClick = { expandedNutrition = true },
                    label = { Text("Macros & Log") }
                )
            }
            TextButton(onClick = { onToggleTrackCalories(false) }) {
                Text("Turn off")
            }
        }

        if (expandedNutrition) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                fullNutritionContent()
            }
        } else {
            val today = remember { LocalDate.now() }
            val daySpan = 30
            val pagerState = rememberPagerState(initialPage = daySpan - 1) { daySpan }
            val scope = rememberCoroutineScope()

            // Sync selectedDate when swiping days
            LaunchedEffect(pagerState.currentPage) {
                val d = today.minusDays((daySpan - 1 - pagerState.currentPage).toLong())
                if (d != selectedDate) onSelectDate(d)
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Swipeable days pager (previous days one swipe away)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    val pageDate = today.minusDays((daySpan - 1 - page).toLong())
                    val summary = remember(pageDate, moments, state.entries, profile) {
                        CaloriesPlateEngine.buildDaySummary(pageDate, moments, state.entries, profile)
                    }
                    DayPlateCard(
                        summary = summary,
                        mediaVault = mediaVault,
                        canGoPrev = page > 0,
                        canGoNext = page < daySpan - 1,
                        onPrevDay = { scope.launch { pagerState.animateScrollToPage((page - 1).coerceAtLeast(0)) } },
                        onNextDay = { scope.launch { pagerState.animateScrollToPage((page + 1).coerceAtMost(daySpan - 1)) } }
                    )
                }

                // Quick Nouri Edge expansion cards
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSnapTable, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PhotoCamera, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Snap table")
                    }
                    OutlinedButton(onClick = { expandedNutrition = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PieChart, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Macros")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenTrends, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.BarChart, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Trends")
                    }
                    OutlinedButton(onClick = onOpenHealth, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Favorite, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Health Connect")
                    }
                }
                Spacer(Modifier.height(84.dp))
            }
        }
    }
}

@Composable
private fun DayPlateCard(
    summary: PlateDaySummary,
    mediaVault: MediaVault,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit
) {
    val today = LocalDate.now()
    val dateTitle = when (summary.date) {
        today -> "Today's Plate"
        today.minusDays(1) -> "Yesterday's Plate"
        else -> summary.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(enabled = canGoPrev, onClick = onPrevDay) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dateTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text("Swipe plate for previous days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(enabled = canGoNext, onClick = onNextDay) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
            }
        }

        // Circular Ceramic Plate with dish cutouts arranged around the calorie rim
        Box(
            modifier = Modifier.size(286.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val pad = 16.dp.toPx()
                val diameter = size.minDimension - pad * 2
                val topLeft = Offset(pad, pad)

                // Ceramic outer plate
                drawCircle(color = surfaceColor, radius = diameter / 2f, center = center)
                // Inner rim track
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                )
                // Calorie rim fills ONLY if the user set a daily target
                summary.rimProgress?.let { progress ->
                    drawArc(
                        color = primaryColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(diameter, diameter),
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                // Inner ceramic well ring
                drawCircle(
                    color = trackColor.copy(alpha = 0.55f),
                    radius = diameter * 0.27f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // Dish cutouts arranged radially around the rim
            val positions = remember(summary.dishes.size) {
                CaloriesPlateEngine.radialDishPositions(summary.dishes.size)
            }
            val platePx = 286f
            summary.dishes.take(10).forEachIndexed { idx, dish ->
                val (nx, ny) = positions[idx]
                val file = mediaVault.resolve(dish.thumbnailPath ?: dish.cutoutPath)
                Box(
                    modifier = Modifier
                        .offset {
                            val cx = ((nx - 0.5f) * platePx).dp.roundToPx()
                            val cy = ((ny - 0.5f) * platePx).dp.roundToPx()
                            IntOffset(cx, cy)
                        }
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (file != null && file.exists()) {
                        AsyncImage(model = file, contentDescription = dish.name, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(
                            dish.name.take(2).ifBlank { "🍽" }.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Center calm calorie summary
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "~${summary.totalCalories}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = primaryColor
                )
                Text("kcal", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                summary.targetCalories?.let { target ->
                    Text(
                        "of $target",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Calm summary of plates & macros for this day
        Card(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val itemCount = summary.dishes.size + summary.entries.size
                Text(
                    if (itemCount == 0) "No saves on this plate yet"
                    else "$itemCount ${if (itemCount == 1) "item" else "items"} on this plate",
                    fontWeight = FontWeight.Bold
                )
                if (summary.proteinGrams > 0 || summary.carbsGrams > 0 || summary.fatGrams > 0) {
                    Text(
                        "P ${summary.proteinGrams.roundToInt()}g · C ${summary.carbsGrams.roundToInt()}g · F ${summary.fatGrams.roundToInt()}g",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                summary.dishes.forEach { d ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(d.name.ifBlank { d.aiSuggestedName ?: "Table save" }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(d.calories?.let { "~$it kcal" } ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                summary.entries.forEach { e ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${e.name} (${e.meal})", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${(e.calories * e.servings).roundToInt()} kcal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
