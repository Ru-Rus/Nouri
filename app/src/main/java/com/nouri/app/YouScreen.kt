package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage

private val YouCobalt: Color @Composable get() = MaterialTheme.colorScheme.primary

/**
 * PlateDiary "You" Page:
 * - Playful pile of your newest saves (one-tap jump into Play Mode)
 * - "A memory from a year ago" anniversary card
 * - When you tend to eat out (rhythm & counts)
 * - Top dishes, top spots, "Where it all started", and Studio Saves gallery preview
 */
@Composable
fun YouScreen(
    vm: NouriViewModel,
    profileName: String,
    onOpenPlay: () -> Unit,
    onOpenWheel: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()
    val studioDesigns by vm.studioDesigns.collectAsStateWithLifecycle()

    val summary = remember(moments, places, companions) {
        YouPageAnalytics.buildSummary(moments, places, companions)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Header
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(profileName.ifBlank { "You" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${summary.totalSaves} saves · ${summary.totalTables} tables · ${summary.totalPlaces} places",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenProfile) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings & profile")
                }
            }
        }

        // Playful pile of your newest saves (tap to launch Play Mode!)
        item {
            Card(
                onClick = onOpenPlay,
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF3EFE6)),
                border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Your newest saves", fontWeight = FontWeight.Bold, color = YouCobalt)
                        Text("Tap to Play →", style = MaterialTheme.typography.labelMedium, color = YouCobalt)
                    }
                    if (summary.newestSaves.isEmpty()) {
                        Text("Snap a table and your die-cut saves will pile up here.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                            items(summary.newestSaves.take(10), key = { it.id }) { dish ->
                                val f = vm.mediaVault.resolve(dish.thumbnailPath ?: dish.cutoutPath)
                                val tilt = ((dish.id % 5) - 2) * 5f
                                Box(
                                    Modifier
                                        .size(72.dp)
                                        .graphicsLayer { rotationZ = tilt },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (f != null && f.exists()) {
                                        AsyncImage(model = f, contentDescription = dish.name, modifier = Modifier.size(66.dp))
                                    } else {
                                        Surface(shape = CircleShape, color = YouCobalt.copy(alpha = 0.14f), modifier = Modifier.size(52.dp)) {
                                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Restaurant, null, tint = YouCobalt) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick jump row: Craving Wheel & Pantry Jars
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(onClick = onOpenWheel, modifier = Modifier.weight(1f)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Casino, contentDescription = null, tint = YouCobalt)
                        Column {
                            Text("Craving Wheel", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Spin + Veto", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Card(onClick = onOpenCollections, modifier = Modifier.weight(1f)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = YouCobalt)
                        Column {
                            Text("Pantry Jars", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Smart albums", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Memory from a year ago (anniversaries first!)
        summary.anniversaryMemory?.let { mem ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = YouCobalt.copy(alpha = 0.08f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(summary.anniversaryLabel ?: "A memory from the past", fontWeight = FontWeight.Bold, color = YouCobalt)
                        Text("${mem.place?.name ?: mem.moment.mealType} · ${mem.moment.date}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (mem.dishes.isNotEmpty()) {
                            Text(mem.dishes.joinToString(" · ") { it.dish.name.ifBlank { "other" } }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Eating-out rhythm
        if (summary.busiestDayOfWeek != null || summary.favoriteMealTime != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("When you tend to eat out", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        summary.busiestDayOfWeek?.let { Text("Busiest day: ${it}s", style = MaterialTheme.typography.bodyMedium) }
                        summary.favoriteMealTime?.let { Text("Most common table: $it", style = MaterialTheme.typography.bodyMedium) }
                        summary.firstMoment?.let { first ->
                            Text(
                                "Where it all started: ${first.moment.date}${first.place?.name?.let { " at $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // What you eat most
        if (summary.topDishes.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("What you eat most", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        summary.topDishes.forEach { (dishName, count) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(dishName, fontWeight = FontWeight.Medium)
                                Text("${count}×", fontWeight = FontWeight.Bold, color = YouCobalt)
                            }
                        }
                    }
                }
            }
        }

        // Studio Saves gallery placeholder / list
        if (studioDesigns.isNotEmpty()) {
            item {
                Text("Studio saves (${studioDesigns.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}
