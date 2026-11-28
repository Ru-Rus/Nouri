package com.nouri.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * PlateDiary 2.2 Customizable Bottom Tabs + Tools on a Kitchen Order Rail.
 * Home (Board) stays pinned; long-press any of the other 3 tabs to reassign it.
 */
enum class NouriDestination(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val ticketCode: String,
    val customizableTabCandidate: Boolean = true
) {
    BOARD("board", "Board", "5-view food journal", Icons.Default.Dashboard, "TBL-01", customizableTabCandidate = false),
    RAIL("rail", "Tools", "Kitchen order rail", Icons.AutoMirrored.Filled.ReceiptLong, "RAIL", customizableTabCandidate = true),
    STAMPS("stamps", "Stamps", "Who fed you · book", Icons.Default.Verified, "STP-02", customizableTabCandidate = true),
    MAP("map", "Map", "Food map & wishlist", Icons.Default.Map, "MAP-03", customizableTabCandidate = true),
    PRICES("prices", "Prices", "Bills & split-bill", Icons.Default.Payments, "PRC-04", customizableTabCandidate = true),
    COLLECTIONS("collections", "Jars", "Pantry & smart jars", Icons.Default.Inventory2, "JAR-05", customizableTabCandidate = true),
    WHEEL("wheel", "Wheel", "Craving wheel + veto", Icons.Default.Casino, "WHL-06", customizableTabCandidate = true),
    PLAY("play", "Play", "Physics & 6 games", Icons.Default.SportsEsports, "PLY-07", customizableTabCandidate = true),
    STUDIO("studio", "Studio", "Collages & 20 cards", Icons.Default.AutoFixHigh, "STD-08", customizableTabCandidate = true),
    SERVED("served", "Served", "Month & year stories", Icons.AutoMirrored.Filled.MenuBook, "SRV-09", customizableTabCandidate = true),
    LOOK("look", "Look", "20 looks & fonts", Icons.Default.Palette, "LOK-10", customizableTabCandidate = true),
    ASK("ask", "Ask", "Ask Diary & AI Kitchen", Icons.Default.Psychology, "ASK-11", customizableTabCandidate = true),
    WIDGETS("widgets", "Widgets", "5 Home Screen widgets", Icons.Default.Widgets, "WDG-12", customizableTabCandidate = true),
    YOU("you", "You", "Memories & rhythm", Icons.Default.AutoAwesome, "YOU-13", customizableTabCandidate = true),
    PLACES("places", "Places", "Spots & usuals", Icons.Default.Place, "PLC-14", customizableTabCandidate = true),
    COMPANIONS("companions", "Table", "Companions & match", Icons.Default.Groups, "CMP-15", customizableTabCandidate = true),
    SEARCH("search", "Search", "Dishes, places, tags", Icons.Default.Search, "SRC-16", customizableTabCandidate = true),
    NUTRITION("nutrition", "Calories", "Opt-in plate & log", Icons.Default.Restaurant, "CAL-17", customizableTabCandidate = true),
    TRENDS("trends", "Trends", "Charts & CSV export", Icons.Default.BarChart, "TRD-18", customizableTabCandidate = true),
    HEALTH("health", "Health", "Health Connect hub", Icons.Default.Favorite, "HLT-19", customizableTabCandidate = true),
    PROFILE("profile", "Profile", "Settings & backups", Icons.Default.Person, "PRF-20", customizableTabCandidate = true);

    companion object {
        val defaultCustomSlots = listOf(MAP, RAIL, YOU)
        val defaultRailOrder = listOf(STAMPS, MAP, PRICES, COLLECTIONS, WHEEL, PLAY, STUDIO, SERVED, LOOK, ASK, WIDGETS, YOU, SEARCH, PLACES, COMPANIONS, NUTRITION, TRENDS, HEALTH, PROFILE)

        fun byId(id: String): NouriDestination? = entries.firstOrNull { it.id == id }
    }
}

/** Pure Kotlin helper for persisting and updating customizable bottom tabs & kitchen rail ticket order. */
object ShellPreferences {

    fun decodeCustomTabs(raw: String?): List<NouriDestination> {
        if (raw.isNullOrBlank()) return NouriDestination.defaultCustomSlots
        val parsed = raw.split(',').mapNotNull { NouriDestination.byId(it.trim()) }
            .filter { it.customizableTabCandidate }
            .distinct()
        return if (parsed.size == 3) parsed else NouriDestination.defaultCustomSlots
    }

    fun encodeDestinations(list: List<NouriDestination>): String =
        list.joinToString(",") { it.id }

    fun replaceSlot(
        currentSlots: List<NouriDestination>,
        slotIndex: Int,
        replacement: NouriDestination
    ): List<NouriDestination> {
        if (slotIndex !in 0..2 || !replacement.customizableTabCandidate) return currentSlots
        val mutable = currentSlots.toMutableList()
        val existingIdx = mutable.indexOf(replacement)
        if (existingIdx != -1 && existingIdx != slotIndex) {
            val displaced = mutable[slotIndex]
            mutable[slotIndex] = replacement
            mutable[existingIdx] = displaced
        } else {
            mutable[slotIndex] = replacement
        }
        return mutable
    }

    fun decodeRailOrder(raw: String?): List<NouriDestination> {
        val defaults = NouriDestination.defaultRailOrder
        if (raw.isNullOrBlank()) return defaults
        val saved = raw.split(',').mapNotNull { NouriDestination.byId(it.trim()) }
            .filter { it in defaults }
            .distinct()
        val missing = defaults.filter { it !in saved }
        return saved + missing
    }

    fun moveTicket(order: List<NouriDestination>, fromIndex: Int, delta: Int): List<NouriDestination> {
        val toIndex = (fromIndex + delta).coerceIn(0, order.lastIndex)
        if (fromIndex !in order.indices || toIndex == fromIndex) return order
        val mutable = order.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }
}

private val ShellSteelTop = Color(0xFFB8B2A7)
private val ShellSteelBottom = Color(0xFF7D776D)

/**
 * Customizable bottom navigation bar:
 * - Pinned Home (Board) tab + 3 long-press customizable tabs
 * - Signature circular camera button right beside the tabs, dynamically tinted to active Look
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlateDiaryBottomBar(
    active: NouriDestination,
    customSlots: List<NouriDestination>,
    hasUnseenRailTools: Boolean,
    onSelect: (NouriDestination) -> Unit,
    onLongPressSlot: (Int) -> Unit,
    onSnapTable: () -> Unit
) {
    val allTabs = remember(customSlots) { listOf(NouriDestination.BOARD) + customSlots.take(3) }
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    Surface(
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                allTabs.forEachIndexed { idx, dest ->
                    val selected = active == dest
                    val isCustomizable = idx > 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
                            .combinedClickable(
                                onClick = { onSelect(dest) },
                                onLongClick = { if (isCustomizable) onLongPressSlot(idx - 1) }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box {
                                Icon(
                                    dest.icon,
                                    contentDescription = dest.label,
                                    tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (dest == NouriDestination.RAIL && hasUnseenRailTools) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Signature circular camera button right beside the tabs
                Box(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onSnapTable),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PhotoCamera,
                        contentDescription = "Snap table",
                        tint = onAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

/**
 * PlateDiary 2.2 Tools on a Kitchen Order Rail:
 * Hanging order tickets that swing gently with phone tilt (accelerometer) and can be reordered.
 */
@Composable
fun KitchenOrderRailScreen(
    ticketOrder: List<NouriDestination>,
    visitedIds: Set<String>,
    momentsCount: Int,
    placesCount: Int,
    unplacedCount: Int,
    companionsCount: Int,
    onOpenDestination: (NouriDestination) -> Unit,
    onOpenUnplaced: () -> Unit,
    onMoveTicket: (Int, Int) -> Unit,
    onCustomizeTabsHint: () -> Unit
) {
    val context = LocalContext.current
    var tiltDegrees by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val mgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = mgr?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: mgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values.getOrNull(0) ?: 0f
                val target = (x * 2.1f).coerceIn(-12f, 12f)
                tiltDegrees = tiltDegrees * 0.8f + target * 0.2f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) {
            mgr?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { mgr?.unregisterListener(listener) }
    }

    var reorderMode by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Kitchen Order Rail", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = { reorderMode = !reorderMode }) {
                    Text(if (reorderMode) "Done" else "Reorder")
                }
            }
            Text(
                "Every tool hangs on the pass. Tilt your phone to swing the tickets, or hold any bottom tab to pin your favorites.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Stainless steel pass rail bar
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(
                    Brush.verticalGradient(listOf(ShellSteelTop, ShellSteelBottom, Color(0xFF64748B)))
                )
        )

        // Hanging paper order tickets
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ticketOrder.forEachIndexed { idx, dest ->
                val unseen = dest.id !in visitedIds
                val statLine = when (dest) {
                    NouriDestination.STAMPS -> "Stamp book"
                    NouriDestination.MAP -> "$placesCount on map"
                    NouriDestination.PRICES -> "Monthly bill"
                    NouriDestination.COLLECTIONS -> "Pantry jars"
                    NouriDestination.WHEEL -> "Spin + veto"
                    NouriDestination.PLAY -> "Physics & games"
                    NouriDestination.STUDIO -> "20 cards & MP4"
                    NouriDestination.SERVED -> "Month/Year story"
                    NouriDestination.LOOK -> "20 looks & type"
                    NouriDestination.ASK -> "Q&A · 3-way AI"
                    NouriDestination.WIDGETS -> "5 Glance widgets"
                    NouriDestination.YOU -> "Your rhythm"
                    NouriDestination.PLACES -> "$placesCount spots"
                    NouriDestination.COMPANIONS -> "$companionsCount people"
                    NouriDestination.SEARCH -> "$momentsCount tables"
                    NouriDestination.NUTRITION -> "Opt-in calories"
                    NouriDestination.TRENDS -> "Charts & CSV"
                    NouriDestination.HEALTH -> "Read-only sync"
                    NouriDestination.PROFILE -> "Backup & theme"
                    else -> dest.subtitle
                }
                val ticketAccent = MaterialTheme.colorScheme.primary
                Surface(
                    shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp, topStart = 4.dp, topEnd = 4.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(152.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            rotationZ = tiltDegrees + ((idx % 3) - 1) * 0.8f
                        }
                        .clickable { onOpenDestination(dest) }
                ) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                dest.ticketCode,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (unseen) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(ticketAccent)
                                )
                            }
                        }
                        Icon(dest.icon, contentDescription = dest.label, tint = ticketAccent, modifier = Modifier.size(26.dp))
                        Text(dest.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(statLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(dest.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)

                        if (reorderMode) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                IconButton(
                                    enabled = idx > 0,
                                    onClick = { onMoveTicket(idx, -1) },
                                    modifier = Modifier.size(30.dp)
                                ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Move left") }
                                IconButton(
                                    enabled = idx < ticketOrder.lastIndex,
                                    onClick = { onMoveTicket(idx, 1) },
                                    modifier = Modifier.size(30.dp)
                                ) { Icon(Icons.Default.ChevronRight, contentDescription = "Move right") }
                            }
                        }
                    }
                }
            }
        }

        // Actionable inbox card for unplaced moments
        if (unplacedCount > 0) {
            Card(
                onClick = onOpenUnplaced,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Moments without a place ($unplacedCount)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Add a restaurant, café, or stall so they show up under Places.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Tab customization shortcut
        OutlinedCard(
            onClick = onCustomizeTabsHint,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("Customize bottom tabs", fontWeight = FontWeight.SemiBold)
                    Text("Long-press any of the 3 tabs beside Board to swap it for Places, Table, Search, Trends, or Health.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
