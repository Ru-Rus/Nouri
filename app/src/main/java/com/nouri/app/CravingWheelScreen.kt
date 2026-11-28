package com.nouri.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val WheelCobalt: Color @Composable get() = MaterialTheme.colorScheme.primary
private val ClocheSilver: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant

/**
 * PlateDiary Craving Wheel + Nouri Edge Group Veto Round:
 * - Covered silver cloche plates dealt from your own Food & Drink saves (excludes "other")
 * - Moods (All / Food / Drinks / 4★+) + up to 12 Custom Named Wheels (min 5 saves each)
 * - Nouri Edge Group Veto mode: companions at the table veto options before spinning!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CravingWheelScreen(
    vm: NouriViewModel,
    onShowMessage: (String) -> Unit = {}
) {
    val moments by vm.moments.collectAsStateWithLifecycle()
    val customWheels by vm.cravingWheels.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var mood by rememberSaveable { mutableStateOf(CravingMood.ALL) }
    var activeCustomWheelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var dealSeed by remember { mutableLongStateOf(System.nanoTime()) }
    var groupVetoMode by remember { mutableStateOf(false) }
    var vetoedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var winner by remember { mutableStateOf<WheelOption?>(null) }
    var lidLifted by remember { mutableStateOf(false) }
    var spinning by remember { mutableStateOf(false) }
    var showCreateWheel by remember { mutableStateOf(false) }

    val wheelRotation = remember { Animatable(0f) }

    val allFoodAndDrink = remember(moments) {
        CravingWheelEngine.eligibleOptions(moments, CravingMood.ALL)
    }

    val dealtOptions = remember(moments, mood, activeCustomWheelId, customWheels, dealSeed) {
        val custom = activeCustomWheelId?.let { id -> customWheels.firstOrNull { it.id == id } }
        if (custom != null) {
            val wantedIds = CravingWheelEngine.decodeDishIds(custom.dishIdsJson).toSet()
            val matching = allFoodAndDrink.filter { it.dish.id in wantedIds }
            CravingWheelEngine.dealOptions(matching, maxCount = 10, seed = dealSeed)
        } else {
            val eligible = CravingWheelEngine.eligibleOptions(moments, mood)
            CravingWheelEngine.dealOptions(eligible, maxCount = 10, seed = dealSeed)
        }
    }

    val activeOptions = remember(dealtOptions, vetoedIds, groupVetoMode) {
        if (groupVetoMode) CravingWheelEngine.applyGroupVetoes(dealtOptions, vetoedIds) else dealtOptions
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Craving Wheel", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Can't decide? Let your own saves pick dinner.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (customWheels.size < CravingWheelEngine.MAX_CUSTOM_WHEELS) {
                TextButton(onClick = { showCreateWheel = true }) { Text("+ Custom wheel") }
            }
        }

        // Mood + Custom Named Wheel Chips
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CravingMood.entries.forEach { m ->
                FilterChip(
                    selected = activeCustomWheelId == null && mood == m,
                    onClick = {
                        activeCustomWheelId = null
                        mood = m
                        vetoedIds = emptySet()
                        winner = null
                        lidLifted = false
                    },
                    label = { Text(m.label) }
                )
            }
            customWheels.forEach { wheel ->
                FilterChip(
                    selected = activeCustomWheelId == wheel.id,
                    onClick = {
                        activeCustomWheelId = wheel.id
                        vetoedIds = emptySet()
                        winner = null
                        lidLifted = false
                    },
                    label = { Text(wheel.name) }
                )
            }
        }

        // Nouri Edge: Group Veto Toggle
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Group Veto Round", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text("Let each friend cross off 1 dish before spinning.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = groupVetoMode, onCheckedChange = {
                groupVetoMode = it
                if (!it) vetoedIds = emptySet()
            })
        }

        if (dealtOptions.size < 2) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Need at least 2 Food or Drink saves", fontWeight = FontWeight.Bold)
                    Text("Saves marked \"other\" stay off the wheel so every spin lands on something you can actually eat or drink.", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            // Covered-Plate Cloche Spinning Wheel
            Box(
                modifier = Modifier.size(290.dp),
                contentAlignment = Alignment.Center
            ) {
                // Pointer arrow at top
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = WheelCobalt,
                    modifier = Modifier.align(Alignment.TopCenter).size(36.dp)
                )

                // Rotating tabletop wheel
                Box(
                    modifier = Modifier
                        .size(252.dp)
                        .graphicsLayer { rotationZ = wheelRotation.value }
                        .clip(CircleShape)
                        .background(Color(0xFFF3EFE6)),
                    contentAlignment = Alignment.Center
                ) {
                    val count = activeOptions.size
                    activeOptions.forEachIndexed { idx, opt ->
                        val angle = (2.0 * PI * idx / count) - PI / 2.0
                        val radiusDp = 86f
                        val isWinner = winner?.dish?.id == opt.dish.id && lidLifted
                        Surface(
                            shape = CircleShape,
                            color = if (isWinner) WheelCobalt else ClocheSilver,
                            border = BorderStroke(2.dp, if (isWinner) Color.White else Color(0xFF94A3B8)),
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .offset(x = (cos(angle) * radiusDp).dp, y = (sin(angle) * radiusDp).dp)
                                .size(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isWinner) {
                                    val f = vm.mediaVault.resolve(opt.dish.thumbnailPath ?: opt.dish.cutoutPath)
                                    if (f != null && f.exists()) {
                                        AsyncImage(model = f, contentDescription = opt.dish.name, modifier = Modifier.size(44.dp))
                                    } else {
                                        Icon(Icons.Default.Restaurant, contentDescription = null, tint = Color.White)
                                    }
                                } else {
                                    // Covered cloche dome handle
                                    Icon(Icons.Default.RoomService, contentDescription = "Covered plate", tint = Color(0xFF475569), modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }

                    // Center hub
                    Surface(
                        shape = CircleShape,
                        color = WheelCobalt,
                        modifier = Modifier.size(58.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${activeOptions.size}", color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            // Group Veto chip tray (tap to veto/restore before spinning)
            if (groupVetoMode) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tap any option to veto (${vetoedIds.size} vetoed · min 2 must remain):", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        dealtOptions.forEach { opt ->
                            val isVetoed = opt.dish.id in vetoedIds
                            val canVetoMore = dealtOptions.size - vetoedIds.size > 2
                            FilterChip(
                                selected = isVetoed,
                                onClick = {
                                    if (isVetoed) vetoedIds = vetoedIds - opt.dish.id
                                    else if (canVetoMore) vetoedIds = vetoedIds + opt.dish.id
                                },
                                label = { Text(if (isVetoed) "✕ ${opt.dish.name.ifBlank { "dish" }}" else opt.dish.name.ifBlank { "dish" }) }
                            )
                        }
                    }
                }
            }

            // Spin + Re-deal Controls
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = !spinning,
                    onClick = {
                        dealSeed = System.nanoTime()
                        vetoedIds = emptySet()
                        winner = null
                        lidLifted = false
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Re-deal") }

                Button(
                    enabled = !spinning && activeOptions.size >= 2,
                    onClick = {
                        scope.launch {
                            spinning = true
                            lidLifted = false
                            val chosenIdx = Random.nextInt(activeOptions.size)
                            val sliceAngle = 360f / activeOptions.size
                            val targetMod = (360f - (chosenIdx * sliceAngle)) % 360f
                            val currentBase = wheelRotation.value - (wheelRotation.value % 360f)
                            val targetDeg = currentBase + 1440f + targetMod
                            wheelRotation.animateTo(
                                targetValue = targetDeg,
                                animationSpec = tween(durationMillis = 2200, easing = CubicBezierEasing(0.12f, 0.85f, 0.18f, 1f))
                            )
                            winner = activeOptions[chosenIdx]
                            lidLifted = true
                            spinning = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WheelCobalt),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(if (spinning) "Spinning…" else if (winner == null) "Spin the wheel" else "Spin again", fontWeight = FontWeight.Bold)
                }
            }

            // Lifted Cloche Winner Reveal Card
            if (lidLifted && winner != null) {
                val w = winner!!
                val f = vm.mediaVault.resolve(w.dish.cutoutPath ?: w.dish.thumbnailPath)
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF5)),
                    border = BorderStroke(2.dp, WheelCobalt),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("LID LIFTED · TONIGHT'S PICK", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = WheelCobalt)
                        if (f != null && f.exists()) {
                            AsyncImage(model = f, contentDescription = w.dish.name, modifier = Modifier.size(120.dp))
                        }
                        Text(
                            w.dish.name.ifBlank { w.dish.category.lowercase() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        val meta = listOfNotNull(
                            w.placeName,
                            if (w.dish.rating > 0) "★".repeat(w.dish.rating) else null,
                            w.date
                        ).joinToString(" · ")
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showCreateWheel) {
        ModalBottomSheet(onDismissRequest = { showCreateWheel = false }) {
            var wheelName by remember { mutableStateOf("") }
            var pickedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("New Custom Wheel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Pick at least ${CravingWheelEngine.MIN_CUSTOM_WHEEL_SAVES} saves (max 12 wheels).", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = wheelName,
                    onValueChange = { wheelName = it },
                    label = { Text("Wheel name (e.g. Noodles, Rainy day)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                allFoodAndDrink.take(40).forEach { opt ->
                    val checked = opt.dish.id in pickedIds
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            pickedIds = if (checked) pickedIds - opt.dish.id else pickedIds + opt.dish.id
                        }
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            pickedIds = if (it) pickedIds + opt.dish.id else pickedIds - opt.dish.id
                        })
                        Text(
                            "${opt.dish.name.ifBlank { opt.dish.category.lowercase() }}${opt.placeName?.let { " · $it" }.orEmpty()}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Button(
                    enabled = wheelName.isNotBlank() && pickedIds.size >= CravingWheelEngine.MIN_CUSTOM_WHEEL_SAVES,
                    onClick = {
                        vm.saveCravingWheel(
                            CravingWheelEntity(
                                name = wheelName.trim(),
                                dishIdsJson = CravingWheelEngine.encodeDishIds(pickedIds.toList()),
                                sortOrder = customWheels.size
                            )
                        ) {
                            showCreateWheel = false
                            onShowMessage("Created ${wheelName.trim()} wheel")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save wheel (${pickedIds.size} saves)") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
