package com.nouri.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class PlayActivity(val label: String, val isMiniGame: Boolean) {
    // 4 Free Physics Modes
    TUMBLE("Tumble", false),
    FLOAT("Float", false),
    WATER("Water", false),
    MAGNET("Magnet", false),
    // 6 Play Mini-Games (all unlocked in Nouri!)
    CLAW("Claw", true),
    LAUNCH("Launch", true),
    CATCH("Catch", true),
    TAP("Tap", true),
    BURST("Burst", true),
    SLICE("Slice", true)
}

private class PlaySprite(
    val dish: DishSaveEntity,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var rotation: Float = 0f,
    var vRot: Float = 0f,
    var active: Boolean = true
)

private val PlayCobalt: Color @Composable get() = MaterialTheme.colorScheme.primary

/**
 * PlateDiary Play Mode (4 Physics Modes + all 6 Mini-Games unlocked, up to 200 saves/page):
 * Driven by 60fps Compose frame clock, device accelerometer gravity, and touch fling/slice/tap gestures.
 */
@Composable
fun PlayModeScreen(vm: NouriViewModel) {
    val context = LocalContext.current
    val moments by vm.moments.collectAsStateWithLifecycle()
    val dishes = remember(moments) {
        moments.flatMap { it.dishes }.map { it.dish }.take(200)
    }

    var mode by rememberSaveable { mutableStateOf(PlayActivity.TUMBLE) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var score by remember { mutableIntStateOf(0) }
    var tick by remember { mutableLongStateOf(0L) }

    // Accelerometer tilt vector
    var gravX by remember { mutableFloatStateOf(0f) }
    var gravY by remember { mutableFloatStateOf(9.8f) }

    // Interactive state for Magnet / Claw / Catch / Launch / Slice
    var pointerPos by remember { mutableStateOf<Offset?>(null) }
    var catcherX by remember { mutableFloatStateOf(0.5f) }
    var clawX by remember { mutableFloatStateOf(0.5f) }
    var clawDir by remember { mutableFloatStateOf(1f) }
    var clawDropY by remember { mutableFloatStateOf(0f) }
    var clawDropping by remember { mutableStateOf(false) }
    var sliceTrail by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var wavePhase by remember { mutableFloatStateOf(0f) }

    val sprites = remember { mutableStateListOf<PlaySprite>() }

    fun resetArena() {
        score = 0
        clawDropY = 0f
        clawDropping = false
        sliceTrail = emptyList()
        sprites.clear()
        val w = viewport.width.toFloat().coerceAtLeast(360f)
        val h = viewport.height.toFloat().coerceAtLeast(500f)
        val pool = dishes.ifEmpty {
            List(8) { i -> DishSaveEntity(id = -(i + 1L), momentId = 0, name = "Dish ${i + 1}", category = DishCategory.FOOD) }
        }
        val limit = if (mode.isMiniGame) minOf(pool.size, 14) else minOf(pool.size, 40)
        for (i in 0 until limit) {
            sprites += PlaySprite(
                dish = pool[i % pool.size],
                x = Random.nextFloat() * (w - 140f) + 70f,
                y = if (mode == PlayActivity.CATCH) -Random.nextFloat() * h else Random.nextFloat() * (h - 200f) + 80f,
                vx = (Random.nextFloat() - 0.5f) * 180f,
                vy = if (mode == PlayActivity.CATCH) 160f + Random.nextFloat() * 140f else (Random.nextFloat() - 0.5f) * 180f,
                rotation = Random.nextFloat() * 360f,
                vRot = (Random.nextFloat() - 0.5f) * 90f
            )
        }
    }

    LaunchedEffect(mode, viewport, dishes.size) {
        if (viewport.width > 0 && viewport.height > 0) resetArena()
    }

    DisposableEffect(context) {
        val mgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = mgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                gravX = -event.values[0]
                gravY = event.values[1]
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) mgr?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { mgr?.unregisterListener(listener) }
    }

    // 60fps physics & mini-game simulation loop
    LaunchedEffect(mode, viewport) {
        if (viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = now
                val w = viewport.width.toFloat()
                val h = viewport.height.toFloat()
                val pad = 48f
                wavePhase += dt * 3.2f

                if (mode == PlayActivity.CLAW) {
                    if (!clawDropping) {
                        clawX += clawDir * dt * 0.42f
                        if (clawX > 0.88f) { clawX = 0.88f; clawDir = -1f }
                        if (clawX < 0.12f) { clawX = 0.12f; clawDir = 1f }
                    } else {
                        clawDropY += dt * 520f
                        val cx = clawX * w
                        val grabbed = sprites.firstOrNull { it.active && hypot(it.x - cx, it.y - clawDropY) < 62f }
                        if (grabbed != null) {
                            score += 10
                            grabbed.x = Random.nextFloat() * (w - 140f) + 70f
                            grabbed.y = h - 90f - Random.nextFloat() * 140f
                            clawDropY = 0f
                            clawDropping = false
                        } else if (clawDropY > h - 60f) {
                            clawDropY = 0f
                            clawDropping = false
                        }
                    }
                }

                sprites.forEach { s ->
                    if (!s.active) return@forEach
                    when (mode) {
                        PlayActivity.TUMBLE -> {
                            s.vx += gravX * 140f * dt
                            s.vy += gravY * 140f * dt
                            s.vx *= 0.992f
                            s.vy *= 0.992f
                        }
                        PlayActivity.FLOAT -> {
                            s.vx *= 0.996f
                            s.vy *= 0.996f
                            s.vy += sin(wavePhase + s.dish.id) * 18f * dt
                        }
                        PlayActivity.WATER -> {
                            val surfaceY = h * 0.56f + sin(wavePhase + s.x * 0.012f) * 24f
                            if (s.y > surfaceY) {
                                s.vy -= 520f * dt
                                s.vx *= 0.95f
                                s.vy *= 0.92f
                            } else {
                                s.vy += 320f * dt
                            }
                        }
                        PlayActivity.MAGNET -> {
                            val target = pointerPos ?: Offset(w / 2f, h / 2f)
                            val dx = target.x - s.x
                            val dy = target.y - s.y
                            val dist = hypot(dx, dy).coerceAtLeast(24f)
                            s.vx += (dx / dist) * 680f * dt
                            s.vy += (dy / dist) * 680f * dt
                            s.vx *= 0.96f
                            s.vy *= 0.96f
                        }
                        PlayActivity.CLAW -> {
                            s.vy += 420f * dt
                            s.vx *= 0.94f
                        }
                        PlayActivity.LAUNCH -> {
                            s.vx *= 0.985f
                            s.vy *= 0.985f
                            val targetCenter = Offset(w * 0.5f + sin(wavePhase) * w * 0.25f, h * 0.22f)
                            if (hypot(s.x - targetCenter.x, s.y - targetCenter.y) < 58f && hypot(s.vx, s.vy) > 40f) {
                                score += 15
                                s.x = Random.nextFloat() * (w - 140f) + 70f
                                s.y = h - 100f
                                s.vx = 0f; s.vy = 0f
                            }
                        }
                        PlayActivity.CATCH -> {
                            s.vy += 120f * dt
                            val plateX = catcherX * w
                            val plateY = h - 76f
                            if (abs(s.y - plateY) < 42f && abs(s.x - plateX) < 76f) {
                                score += 10
                                s.y = -50f
                                s.x = Random.nextFloat() * (w - 120f) + 60f
                                s.vy = 180f + Random.nextFloat() * 140f
                            } else if (s.y > h + 60f) {
                                s.y = -50f
                                s.x = Random.nextFloat() * (w - 120f) + 60f
                                s.vy = 180f + Random.nextFloat() * 120f
                            }
                        }
                        PlayActivity.TAP, PlayActivity.BURST -> {
                            s.vy += sin(wavePhase * 1.4f + s.dish.id) * 40f * dt
                        }
                        PlayActivity.SLICE -> {
                            s.vy += 360f * dt
                            if (s.y > h + 70f) {
                                s.y = h + 20f
                                s.x = Random.nextFloat() * (w - 140f) + 70f
                                s.vx = (Random.nextFloat() - 0.5f) * 240f
                                s.vy = -(540f + Random.nextFloat() * 240f)
                            }
                        }
                    }

                    s.x += s.vx * dt
                    s.y += s.vy * dt
                    s.rotation += s.vRot * dt

                    if (mode != PlayActivity.CATCH && mode != PlayActivity.SLICE) {
                        if (s.x < pad) { s.x = pad; s.vx = abs(s.vx) * 0.78f }
                        if (s.x > w - pad) { s.x = w - pad; s.vx = -abs(s.vx) * 0.78f }
                        if (s.y < pad) { s.y = pad; s.vy = abs(s.vy) * 0.78f }
                        if (s.y > h - pad) { s.y = h - pad; s.vy = -abs(s.vy) * 0.78f }
                    }
                }
                tick++
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Mode switcher (4 Physics + 6 Mini-Games)
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Play · ${mode.label}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (mode.isMiniGame) "Score: $score · all 6 mini-games unlocked"
                        else "Tilt, grab, toss & splash your ${dishes.size} saves",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = ::resetArena) { Icon(Icons.Default.Refresh, contentDescription = "Reset play arena") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlayActivity.entries.forEach { act ->
                    FilterChip(
                        selected = mode == act,
                        onClick = { mode = act },
                        label = { Text(act.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // Interactive 60fps Play Canvas
        val currentTick = tick
        val canvasAccent = PlayCobalt
        val waterTint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (mode == PlayActivity.WATER) waterTint else MaterialTheme.colorScheme.background)
                .onSizeChanged { viewport = it }
                .pointerInput(mode) {
                    detectTapGestures { offset ->
                        when (mode) {
                            PlayActivity.CLAW -> if (!clawDropping) clawDropping = true
                            PlayActivity.TAP, PlayActivity.BURST -> {
                                val hit = sprites.firstOrNull { it.active && hypot(it.x - offset.x, it.y - offset.y) < 62f }
                                if (hit != null) {
                                    score += if (mode == PlayActivity.BURST) 20 else 10
                                    val w = viewport.width.toFloat().coerceAtLeast(360f)
                                    val h = viewport.height.toFloat().coerceAtLeast(480f)
                                    hit.x = Random.nextFloat() * (w - 140f) + 70f
                                    hit.y = Random.nextFloat() * (h - 160f) + 80f
                                    hit.vx = (Random.nextFloat() - 0.5f) * 280f
                                    hit.vy = (Random.nextFloat() - 0.5f) * 280f
                                }
                            }
                            else -> {
                                // Impulse pop near finger
                                sprites.forEach { s ->
                                    val dx = s.x - offset.x
                                    val dy = s.y - offset.y
                                    val dist = hypot(dx, dy).coerceAtLeast(12f)
                                    if (dist < 220f) {
                                        s.vx += (dx / dist) * 420f
                                        s.vy += (dy / dist) * 420f
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(mode) {
                    detectDragGestures(
                        onDragStart = { start ->
                            pointerPos = start
                            if (mode == PlayActivity.SLICE) sliceTrail = listOf(start)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val pos = change.position
                            pointerPos = pos
                            val w = viewport.width.toFloat().coerceAtLeast(1f)
                            when (mode) {
                                PlayActivity.CATCH -> catcherX = (pos.x / w).coerceIn(0.1f, 0.9f)
                                PlayActivity.SLICE -> {
                                    sliceTrail = (sliceTrail + pos).takeLast(14)
                                    sprites.forEach { s ->
                                        if (s.active && hypot(s.x - pos.x, s.y - pos.y) < 58f) {
                                            score += 15
                                            s.y = viewport.height + 50f
                                        }
                                    }
                                }
                                else -> {
                                    sprites.firstOrNull { hypot(it.x - pos.x, it.y - pos.y) < 76f }?.let { s ->
                                        s.x = pos.x
                                        s.y = pos.y
                                        s.vx = dragAmount.x * 26f
                                        s.vy = dragAmount.y * 26f
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            pointerPos = null
                            sliceTrail = emptyList()
                        },
                        onDragCancel = {
                            pointerPos = null
                            sliceTrail = emptyList()
                        }
                    )
                }
        ) {
            // Mode-specific visual backdrop (Water wave, Claw cable, Launch ring, Catcher plate, Slice trail)
            Canvas(Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION")
                currentTick
                if (mode == PlayActivity.WATER) {
                    val path = Path().apply {
                        val base = size.height * 0.56f
                        moveTo(0f, base)
                        var x = 0f
                        while (x <= size.width) {
                            lineTo(x, base + sin(wavePhase + x * 0.012f) * 24f)
                            x += 18f
                        }
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(path, color = canvasAccent.copy(alpha = 0.20f))
                }
                if (mode == PlayActivity.CLAW) {
                    val cx = clawX * size.width
                    val cy = 48f + clawDropY
                    drawLine(Color(0xFF524C44), Offset(cx, 0f), Offset(cx, cy), strokeWidth = 6f)
                    drawCircle(canvasAccent, radius = 16f, center = Offset(cx, cy))
                }
                if (mode == PlayActivity.LAUNCH) {
                    val tx = size.width * 0.5f + sin(wavePhase) * size.width * 0.25f
                    val ty = size.height * 0.22f
                    drawCircle(canvasAccent.copy(alpha = 0.16f), radius = 58f, center = Offset(tx, ty))
                    drawCircle(canvasAccent, radius = 58f, center = Offset(tx, ty), style = Stroke(width = 5f))
                }
                if (mode == PlayActivity.CATCH) {
                    val px = catcherX * size.width
                    val py = size.height - 76f
                    drawLine(canvasAccent, Offset(px - 64f, py), Offset(px + 64f, py), strokeWidth = 14f, cap = StrokeCap.Round)
                }
                if (mode == PlayActivity.SLICE && sliceTrail.size >= 2) {
                    for (i in 1 until sliceTrail.size) {
                        drawLine(canvasAccent, sliceTrail[i - 1], sliceTrail[i], strokeWidth = 7f, cap = StrokeCap.Round)
                    }
                }
            }

            // Render active dish cutout sprites
            sprites.forEach { s ->
                val f = vm.mediaVault.resolve(s.dish.thumbnailPath ?: s.dish.cutoutPath)
                Box(
                    modifier = Modifier
                        .offset { IntOffset((s.x - 36.dp.toPx()).roundToInt(), (s.y - 36.dp.toPx()).roundToInt()) }
                        .size(72.dp)
                        .graphicsLayer { rotationZ = s.rotation },
                    contentAlignment = Alignment.Center
                ) {
                    if (f != null && f.exists()) {
                        AsyncImage(model = f, contentDescription = s.dish.name, modifier = Modifier.fillMaxSize())
                    } else {
                        Surface(shape = CircleShape, color = PlayCobalt.copy(alpha = 0.16f), modifier = Modifier.size(56.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Restaurant, contentDescription = null, tint = PlayCobalt)
                            }
                        }
                    }
                }
            }
        }
    }
}
