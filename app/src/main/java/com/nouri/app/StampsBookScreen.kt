package com.nouri.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val StampPalette = listOf(
    0xFF1F4ED8.toInt(), // Cobalt
    0xFFB91C1C.toInt(), // Crimson Ink
    0xFF0F766E.toInt(), // Matcha / Pine
    0xFF92400E.toInt(), // Espresso
    0xFF6D28D9.toInt(), // Plum
    0xFF1E293B.toInt()  // Charcoal
)

/**
 * Reusable Compose renderer for PlateDiary 2.3's 4 collectible Stamp designs:
 * POSTMARK (round ink ring), TICKET (perforated meal stub), SEAL (scalloped wax/ink seal), BADGE (framed diner emblem).
 */
@Composable
fun StampVisual(
    stamp: StampEntity,
    visitCount: Int,
    mediaVault: MediaVault,
    modifier: Modifier = Modifier,
    size: Dp = 116.dp
) {
    val ink = Color(stamp.inkColor)
    val artFile = remember(stamp.artworkPath) { mediaVault.resolve(stamp.artworkPath) }
    val monogram = remember(stamp.name) { BoardAnalytics.initialsFor(stamp.name) }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(w, h) * 0.46f

            when (stamp.designStyle) {
                StampDesignStyle.POSTMARK -> {
                    drawCircle(color = ink.copy(alpha = 0.08f), radius = r, center = Offset(cx, cy))
                    drawCircle(color = ink, radius = r, center = Offset(cx, cy), style = Stroke(width = 4.5f))
                    drawCircle(
                        color = ink.copy(alpha = 0.75f),
                        radius = r * 0.84f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                    )
                }
                StampDesignStyle.TICKET -> {
                    val inset = w * 0.06f
                    val top = h * 0.14f
                    val rectH = h * 0.72f
                    drawRoundRect(
                        color = ink.copy(alpha = 0.09f),
                        topLeft = Offset(inset, top),
                        size = Size(w - inset * 2, rectH),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(inset, top),
                        size = Size(w - inset * 2, rectH),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f)))
                    )
                    drawCircle(color = Color(0xFFFAF8F3), radius = w * 0.065f, center = Offset(inset, cy))
                    drawCircle(color = Color(0xFFFAF8F3), radius = w * 0.065f, center = Offset(w - inset, cy))
                }
                StampDesignStyle.SEAL -> {
                    val petals = 14
                    for (i in 0 until petals) {
                        val a = (2.0 * PI * i / petals)
                        val px = cx + (cos(a) * r * 0.88f).toFloat()
                        val py = cy + (sin(a) * r * 0.88f).toFloat()
                        drawCircle(color = ink.copy(alpha = 0.14f), radius = r * 0.22f, center = Offset(px, py))
                        drawCircle(color = ink, radius = r * 0.22f, center = Offset(px, py), style = Stroke(width = 2.5f))
                    }
                    drawCircle(color = Color(0xFFFAF8F3), radius = r * 0.78f, center = Offset(cx, cy))
                    drawCircle(color = ink, radius = r * 0.78f, center = Offset(cx, cy), style = Stroke(width = 3.5f))
                }
                else -> {
                    // BADGE
                    val pad = w * 0.08f
                    drawRoundRect(
                        color = ink.copy(alpha = 0.08f),
                        topLeft = Offset(pad, pad),
                        size = Size(w - pad * 2, h - pad * 2),
                        cornerRadius = CornerRadius(26f, 26f)
                    )
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(pad, pad),
                        size = Size(w - pad * 2, h - pad * 2),
                        cornerRadius = CornerRadius(26f, 26f),
                        style = Stroke(width = 4.5f)
                    )
                    drawRoundRect(
                        color = ink.copy(alpha = 0.55f),
                        topLeft = Offset(pad + 7f, pad + 7f),
                        size = Size(w - (pad + 7f) * 2, h - (pad + 7f) * 2),
                        cornerRadius = CornerRadius(20f, 20f),
                        style = Stroke(width = 2f)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(14.dp)
        ) {
            if (artFile != null && artFile.exists()) {
                AsyncImage(
                    model = artFile,
                    contentDescription = stamp.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size * 0.36f)
                        .clip(CircleShape)
                        .border(1.5.dp, ink, CircleShape)
                )
            } else {
                Text(
                    text = monogram,
                    color = ink,
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = stamp.name.uppercase(),
                color = ink,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (visitCount > 0) {
                Text(
                    text = "${visitCount}×",
                    color = ink.copy(alpha = 0.8f),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/**
 * PlateDiary 2.3 Stamps Book ("who fed you"):
 * - Passport book grid of every café, restaurant & stall stamp
 * - "Stamp a whole place at once" bulk wizard with per-moment exclude & Undo
 * - Stamp detail page (your usual, every branch, every visit) + free single-stamp share card PNG export
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StampsBookScreen(
    vm: NouriViewModel,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stamps by vm.stamps.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val moments by vm.moments.collectAsStateWithLifecycle()

    val book = remember(stamps, places, moments) {
        StampsAndMapAnalytics.buildStampsBook(stamps, places, moments)
    }
    val bulkGroups = remember(places, moments, stamps) {
        StampsAndMapAnalytics.buildBulkStampGroups(places, moments, stamps)
    }

    var openStampId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingStamp by remember { mutableStateOf<StampEntity?>(null) }
    var creatingStamp by remember { mutableStateOf(false) }
    var showBulkWizard by rememberSaveable { mutableStateOf(false) }
    var lastBulkUndo by remember { mutableStateOf<Pair<List<Long>, String>?>(null) }

    val activeSummary = openStampId?.let { id -> book.firstOrNull { it.stamp.id == id } }

    when {
        activeSummary != null -> {
            StampDetailPage(
                summary = activeSummary,
                mediaVault = vm.mediaVault,
                onBack = { openStampId = null },
                onEdit = { editingStamp = activeSummary.stamp },
                onShareCard = {
                    scope.launch {
                        val shared = shareStampStoryCard(context, activeSummary, vm.mediaVault)
                        if (!shared) onShowMessage("Could not prepare stamp share card.")
                    }
                }
            )
        }
        showBulkWizard -> {
            BulkStampWizardPage(
                groups = bulkGroups,
                stamps = stamps,
                onBack = { showBulkWizard = false },
                onStampGroup = { group, chosenStamp, newStampName, includedMomentIds ->
                    if (includedMomentIds.isEmpty()) return@BulkStampWizardPage
                    if (chosenStamp != null) {
                        vm.bulkAssignStamp(includedMomentIds, chosenStamp.id, group.place.id) {
                            lastBulkUndo = includedMomentIds to chosenStamp.name
                            onShowMessage("Stamped ${includedMomentIds.size} moments with ${chosenStamp.name}")
                        }
                    } else if (newStampName.isNotBlank()) {
                        val color = StampPalette[stamps.size % StampPalette.size]
                        vm.saveStamp(StampEntity(name = newStampName.trim(), inkColor = color)) { newId ->
                            vm.bulkAssignStamp(includedMomentIds, newId, group.place.id) {
                                lastBulkUndo = includedMomentIds to newStampName.trim()
                                onShowMessage("Created & stamped ${includedMomentIds.size} moments with ${newStampName.trim()}")
                            }
                        }
                    }
                }
            )
        }
        else -> {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Stamp Book", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "A place is where you were; a stamp is who fed you.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { creatingStamp = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }

                // Undo banner after bulk-stamping
                lastBulkUndo?.let { (momentIds, stampName) ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Stamped ${momentIds.size} moments as $stampName", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                vm.bulkAssignStamp(momentIds, null) {
                                    lastBulkUndo = null
                                    onShowMessage("Undid bulk stamp")
                                }
                            }) { Text("Undo") }
                        }
                    }
                }

                // PlateDiary 2.3 "Stamp a whole place at once" card
                val totalUnstamped = bulkGroups.sumOf { it.unstampedMoments.size }
                if (totalUnstamped > 0) {
                    Card(
                        onClick = { showBulkWizard = true },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Stamp a whole place at once", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    "$totalUnstamped unstamped ${if (totalUnstamped == 1) "moment" else "moments"} across ${bulkGroups.size} ${if (bulkGroups.size == 1) "place" else "places"}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }

                if (book.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                            Text("Your stamp book is ready", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Create a stamp for any café, restaurant, or stall — every branch and visit collects under it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = { creatingStamp = true }) { Text("Create your first stamp") }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(book, key = { it.stamp.id }) { summary ->
                            Card(
                                onClick = { openStampId = summary.stamp.id },
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF5)),
                                border = BorderStroke(1.dp, Color(0xFFE2DDD0))
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StampVisual(
                                        stamp = summary.stamp,
                                        visitCount = summary.visitCount,
                                        mediaVault = vm.mediaVault,
                                        size = 112.dp
                                    )
                                    Text(summary.stamp.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val meta = listOfNotNull(
                                        "${summary.visitCount} ${if (summary.visitCount == 1) "visit" else "visits"}",
                                        summary.branches.size.takeIf { it > 1 }?.let { "$it branches" }
                                    ).joinToString(" · ")
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    summary.usualDish?.let {
                                        Text("Usual: $it", style = MaterialTheme.typography.labelSmall, color = Color(summary.stamp.inkColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creatingStamp || editingStamp != null) {
        ModalBottomSheet(onDismissRequest = { creatingStamp = false; editingStamp = null }) {
            StampEditorSheet(
                existing = editingStamp,
                allCutouts = moments.flatMap { it.dishes }.map { it.dish }.filter { it.thumbnailPath != null || it.cutoutPath != null }.take(18),
                mediaVault = vm.mediaVault,
                onSave = { updated ->
                    vm.saveStamp(updated) {
                        creatingStamp = false
                        editingStamp = null
                    }
                },
                onDelete = editingStamp?.let { target ->
                    {
                        vm.deleteStamp(target) {
                            editingStamp = null
                            if (openStampId == target.id) openStampId = null
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun StampDetailPage(
    summary: StampBookSummary,
    mediaVault: MediaVault,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShareCard: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(summary.stamp.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Row {
                IconButton(onClick = onShareCard) { Icon(Icons.Default.Share, contentDescription = "Share stamp card") }
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit stamp") }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF5)),
                    border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StampVisual(summary.stamp, summary.visitCount, mediaVault, size = 148.dp)
                        Text("${summary.visitCount} visits · ${summary.totalSaves} saves", style = MaterialTheme.typography.bodyMedium)
                        summary.usualDish?.let {
                            Text("Your usual: $it", fontWeight = FontWeight.Bold, color = Color(summary.stamp.inkColor))
                        }
                        if (summary.stamp.notes.isNotBlank()) {
                            Text(summary.stamp.notes, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                        OutlinedButton(onClick = onShareCard) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share stamp story card")
                        }
                    }
                }
            }
            if (summary.branches.isNotEmpty()) {
                item { Text("Branches (${summary.branches.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(summary.branches, key = { it.id }) { branch ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(branch.name, fontWeight = FontWeight.SemiBold)
                            if (branch.city.isNotBlank() || branch.address.isNotBlank()) {
                                Text(listOf(branch.city, branch.address).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            item { Text("Every visit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (summary.moments.isEmpty()) {
                item { Text("No moments stamped yet. Use \"Stamp a whole place at once\" or assign this stamp to a place.", style = MaterialTheme.typography.bodySmall) }
            }
            items(summary.moments, key = { it.moment.id }) { m ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${m.moment.date} · ${m.place?.name ?: m.moment.mealType}", fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(m.dishes, key = { it.dish.id }) { d ->
                                val f = mediaVault.resolve(d.dish.thumbnailPath ?: d.dish.cutoutPath)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (f != null && f.exists()) AsyncImage(model = f, contentDescription = d.dish.name, modifier = Modifier.size(50.dp))
                                    Text(d.dish.name.ifBlank { "other" }, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkStampWizardPage(
    groups: List<BulkStampGroup>,
    stamps: List<StampEntity>,
    onBack: () -> Unit,
    onStampGroup: (BulkStampGroup, StampEntity?, String, List<Long>) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column {
                Text("Stamp a whole place at once", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Uncheck any moment to leave it out.", style = MaterialTheme.typography.bodySmall)
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (groups.isEmpty()) {
                item { Text("Every placed moment already has a stamp!", color = MaterialTheme.colorScheme.primary) }
            }
            items(groups, key = { it.place.id }) { group ->
                var selectedStamp by remember(group.place.id) { mutableStateOf(group.guessedStamp) }
                var customName by remember(group.place.id) { mutableStateOf(if (group.guessedStamp == null) group.place.name else "") }
                var excludedIds by remember(group.place.id) { mutableStateOf(emptySet<Long>()) }
                val includedIds = group.unstampedMoments.map { it.moment.id }.filter { it !in excludedIds }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(group.place.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${group.unstampedMoments.size} unstamped moments", style = MaterialTheme.typography.bodySmall)

                        if (stamps.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                stamps.forEach { s ->
                                    FilterChip(
                                        selected = selectedStamp?.id == s.id,
                                        onClick = { selectedStamp = s; customName = "" },
                                        label = { Text(s.name) }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it; if (it.isNotBlank()) selectedStamp = null },
                            label = { Text("Or create new stamp name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Per-moment leave-out checkboxes
                        group.unstampedMoments.forEach { m ->
                            val checked = m.moment.id !in excludedIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        excludedIds = if (checked) excludedIds + m.moment.id else excludedIds - m.moment.id
                                    }
                            ) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    excludedIds = if (!it) excludedIds + m.moment.id else excludedIds - m.moment.id
                                })
                                Text("${m.moment.date} · ${m.moment.mealType} (${m.dishes.size} saves)", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        val targetLabel = selectedStamp?.name ?: customName.trim().ifBlank { "Stamp" }
                        Button(
                            enabled = includedIds.isNotEmpty() && (selectedStamp != null || customName.isNotBlank()),
                            onClick = { onStampGroup(group, selectedStamp, customName, includedIds) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Stamp ${includedIds.size} as $targetLabel")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StampEditorSheet(
    existing: StampEntity?,
    allCutouts: List<DishSaveEntity>,
    mediaVault: MediaVault,
    onSave: (StampEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var designStyle by remember(existing?.id) { mutableStateOf(existing?.designStyle ?: StampDesignStyle.POSTMARK) }
    var inkColor by remember(existing?.id) { mutableIntStateOf(existing?.inkColor ?: StampPalette.first()) }
    var artworkPath by remember(existing?.id) { mutableStateOf(existing?.artworkPath) }
    var artworkType by remember(existing?.id) { mutableStateOf(existing?.artworkType ?: StampArtworkType.MONOGRAM) }
    var notes by remember(existing?.id) { mutableStateOf(existing?.notes ?: "") }

    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val meta = PhotoMetadata.readFromUri(context, uri)
                val bmp = PhotoMetadata.decodeUprightBitmap(context, uri, meta.orientation, maxDimension = 420) ?: return@withContext null
                val path = mediaVault.saveBitmap(MediaBucket.STAMPS, bmp, lossless = false, quality = 86)
                bmp.recycle()
                path
            }
            if (saved != null) {
                artworkPath = saved
                artworkType = StampArtworkType.LOGO
            }
        }
    }

    val previewStamp = StampEntity(
        id = existing?.id ?: 0L,
        name = name.ifBlank { "KOYA" },
        artworkPath = artworkPath,
        artworkType = artworkType,
        designStyle = designStyle,
        inkColor = inkColor,
        notes = notes
    )

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (existing == null) "New Stamp" else "Edit Stamp", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            StampVisual(previewStamp, visitCount = 1, mediaVault = mediaVault, size = 132.dp)
        }
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Café, restaurant, or stall name") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Text("Stamp design (4 styles)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StampDesignStyle.all.forEach { style ->
                FilterChip(
                    selected = designStyle == style,
                    onClick = { designStyle = style },
                    label = { Text(style.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        Text("Ink color", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StampPalette.forEach { colorInt ->
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(colorInt))
                        .border(if (inkColor == colorInt) 3.dp else 1.dp, Color.White, CircleShape)
                        .clickable { inkColor = colorInt }
                )
            }
        }

        Text("Artwork (monogram, logo/front photo, or dish cutout)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { artworkPath = null; artworkType = StampArtworkType.MONOGRAM }) { Text("Monogram") }
            OutlinedButton(onClick = { pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Photo / Logo") }
        }
        if (allCutouts.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(allCutouts, key = { it.id }) { dish ->
                    val path = dish.thumbnailPath ?: dish.cutoutPath
                    val f = mediaVault.resolve(path)
                    if (f != null && f.exists()) {
                        Surface(
                            shape = CircleShape,
                            border = if (artworkPath == path) BorderStroke(2.dp, Color(inkColor)) else null,
                            modifier = Modifier.size(54.dp).clickable {
                                artworkPath = path
                                artworkType = StampArtworkType.DISH_SAVE
                            }
                        ) {
                            AsyncImage(model = f, contentDescription = dish.name, modifier = Modifier.fillMaxSize().padding(4.dp))
                        }
                    }
                }
            }
        }

        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Button(
            enabled = name.isNotBlank(),
            onClick = { onSave(previewStamp.copy(name = name.trim(), notes = notes.trim())) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save stamp") }

        onDelete?.let { del ->
            TextButton(onClick = del) { Text("Delete stamp", color = MaterialTheme.colorScheme.error) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** PlateDiary 2.3 Free Single-Stamp Share Card exported as a high-res PNG via Android Share Sheet. */
private suspend fun shareStampStoryCard(
    context: Context,
    summary: StampBookSummary,
    mediaVault: MediaVault
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.rgb(250, 248, 243))

        val ink = summary.stamp.inkColor
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 14f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (ink and 0x00FFFFFF) or 0x18000000
            style = Paint.Style.FILL
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 78f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(71, 85, 105)
            textSize = 42f
            textAlign = Paint.Align.CENTER
        }

        val cx = w / 2f
        val cy = 480f
        val r = 240f
        canvas.drawCircle(cx, cy, r, fillPaint)
        canvas.drawCircle(cx, cy, r, strokePaint)
        canvas.drawRoundRect(RectF(64f, 64f, w - 64f, h - 64f), 42f, 42f, Paint(strokePaint).apply { strokeWidth = 5f })

        val monogramPaint = Paint(titlePaint).apply { textSize = 148f }
        canvas.drawText(BoardAnalytics.initialsFor(summary.stamp.name), cx, cy + 48f, monogramPaint)

        canvas.drawText(summary.stamp.name, cx, 840f, titlePaint)
        canvas.drawText("${summary.visitCount} visits · ${summary.totalSaves} saves", cx, 920f, subPaint)
        summary.usualDish?.let { usual ->
            canvas.drawText("Your usual: $usual", cx, 1005f, Paint(subPaint).apply { color = ink; typeface = Typeface.DEFAULT_BOLD })
        }
        if (summary.branches.isNotEmpty()) {
            canvas.drawText(summary.branches.joinToString(" · ") { it.name }.take(46), cx, 1090f, subPaint)
        }
        canvas.drawText("Nouri · Stamp Book", cx, 1240f, Paint(subPaint).apply { textSize = 32f })

        val dir = File(context.cacheDir, "meal_photos").apply { mkdirs() }
        val file = File(dir, "stamp_${summary.stamp.id}_${System.currentTimeMillis()}.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, "Share stamp card"))
        }
        true
    }.getOrDefault(false)
}
