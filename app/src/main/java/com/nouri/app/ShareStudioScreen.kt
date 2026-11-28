package com.nouri.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val StudioTextColors = listOf(
    0xFF1B1917, 0xFFFFFDF9, 0xFF1C3D8C, 0xFF9B2C24, 0xFF1F6356, 0xFFA65F0E,
    0xFF6E1D31, 0xFF5E345A, 0xFF265C3B, 0xFFA34222, 0xFF524C44, 0xFF4A2E1B, 0xFF8E2949
)

private val BrushSizes = listOf("S" to 5f, "M" to 11f, "L" to 19f)

private data class DoodleStroke(
    val points: List<NormPoint>,
    val colorArgb: Int,
    val widthPx: Float
)

/**
 * PlateDiary Share Studio (Collage Maker + 6s Looping Video) & 20 Auto-Generated Share Cards (17 + 3 Nouri Edge):
 * 100% unlocked with zero watermarks or paywalls.
 */
@Composable
fun ShareStudioScreen(
    vm: NouriViewModel,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val stamps by vm.stamps.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Collage Studio, 1 = 20 Share Cards
    var selectedMomentIndex by rememberSaveable { mutableIntStateOf(0) }

    val moment = moments.getOrNull(selectedMomentIndex.coerceIn(0, (moments.size - 1).coerceAtLeast(0)))

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = activeTab == 0, onClick = { activeTab = 0 }, label = { Text("Share Studio") })
            FilterChip(selected = activeTab == 1, onClick = { activeTab = 1 }, label = { Text("20 Share Cards") })
        }

        if (activeTab == 0) {
            if (moment == null) {
                Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("Snap your first table to open Share Studio with your die-cut dishes already ready.")
                }
            } else {
                CollageStudioEditor(
                    moment = moment,
                    moments = moments,
                    selectedMomentIndex = selectedMomentIndex,
                    onSelectMoment = { selectedMomentIndex = it },
                    vm = vm,
                    onExportPng = { bmp, title ->
                        scope.launch {
                            val ok = shareBitmapPng(context, bmp, title)
                            if (!ok) onShowMessage("Could not export PNG.")
                        }
                    },
                    onExportMp4 = { config ->
                        scope.launch {
                            onShowMessage("Rendering 6-second looping MP4…")
                            val ok = exportLoopingSixSecondMp4(context, moment, config, vm.mediaVault)
                            if (!ok) onShowMessage("MP4 encoder unavailable on this device; use PNG export.")
                        }
                    },
                    onSavedDesign = { onShowMessage("Saved design to Studio gallery on You tab") }
                )
            }
        } else {
            ShareCardsGallery(
                moments = moments,
                places = places,
                stamps = stamps,
                vm = vm,
                onShareCard = { card, aspect ->
                    scope.launch {
                        val bmp = renderAutoShareCardBitmap(card, aspect, moments, places, stamps)
                        val ok = shareBitmapPng(context, bmp, card.id)
                        bmp.recycle()
                        if (!ok) onShowMessage("Could not share card.")
                    }
                }
            )
        }
    }
}

private data class StudioCanvasConfig(
    val template: StudioTemplate,
    val aspect: StudioAspectRatio,
    val outline: String,
    val bgColorArgb: Int,
    val keepsakes: Set<KeepsakeCardType>,
    val showReceiptPrices: Boolean,
    val captionText: String,
    val textBgStyle: TextStyleBg,
    val textColorArgb: Int,
    val doodles: List<DoodleStroke>,
    val shuffleSeed: Int
)

@Composable
private fun CollageStudioEditor(
    moment: MomentFull,
    moments: List<MomentFull>,
    selectedMomentIndex: Int,
    onSelectMoment: (Int) -> Unit,
    vm: NouriViewModel,
    onExportPng: (Bitmap, String) -> Unit,
    onExportMp4: (StudioCanvasConfig) -> Unit,
    onSavedDesign: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var template by remember { mutableStateOf(StudioTemplate.DEFAULT) }
    var aspect by remember { mutableStateOf(StudioAspectRatio.STORY) }
    var outline by remember { mutableStateOf(CutoutOutline.LIFT) }
    var bgColorArgb by remember { mutableIntStateOf(0xFFFAF8F3.toInt()) }
    var keepsakes by remember(moment.moment.id) { mutableStateOf(setOf(KeepsakeCardType.FILM_DATE, KeepsakeCardType.POSTMARK)) }
    var showReceiptPrices by remember { mutableStateOf(false) }
    var captionText by remember(moment.moment.id) { mutableStateOf(moment.place?.name ?: moment.moment.mealType) }
    var textStyleBg by remember { mutableStateOf(TextStyleBg.CARD) }
    var textColorArgb by remember { mutableIntStateOf(StudioTextColors.first().toInt()) }
    var doodleMode by remember { mutableStateOf(false) }
    var brushIdx by remember { mutableIntStateOf(1) }
    var doodles by remember(moment.moment.id) { mutableStateOf<List<DoodleStroke>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<NormPoint>>(emptyList()) }
    var shuffleSeed by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var busy by remember { mutableStateOf(false) }

    val positions = remember(template, moment.dishes.size, shuffleSeed) {
        ServedEngine.layoutPositionsForTemplate(template, moment.dishes.size, shuffleSeed)
    }

    val currentConfig = StudioCanvasConfig(
        template = template,
        aspect = aspect,
        outline = outline,
        bgColorArgb = bgColorArgb,
        keepsakes = keepsakes,
        showReceiptPrices = showReceiptPrices,
        captionText = captionText,
        textBgStyle = textStyleBg,
        textColorArgb = textColorArgb,
        doodles = doodles,
        shuffleSeed = shuffleSeed
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Moment switcher if multiple tables exist
        if (moments.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                moments.take(10).forEachIndexed { idx, m ->
                    FilterChip(
                        selected = idx == selectedMomentIndex,
                        onClick = { onSelectMoment(idx) },
                        label = { Text(m.place?.name ?: m.moment.date, maxLines = 1) }
                    )
                }
            }
        }

        // Interactive Collage Preview Canvas
        val previewRatio = (aspect.widthPx.toFloat() / aspect.heightPx.toFloat()).coerceIn(0.62f, 1.35f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(previewRatio)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(bgColorArgb))
                .border(1.dp, Color(0xFFE2DDD0), RoundedCornerShape(20.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(doodleMode, textColorArgb, brushIdx, canvasSize) {
                    if (!doodleMode) return@pointerInput
                    detectDragGestures(
                        onDragStart = { off ->
                            if (canvasSize.width > 0 && canvasSize.height > 0) {
                                activeStroke = listOf(NormPoint(off.x / canvasSize.width, off.y / canvasSize.height))
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (canvasSize.width > 0 && canvasSize.height > 0) {
                                activeStroke = activeStroke + NormPoint(
                                    (change.position.x / canvasSize.width).coerceIn(0f, 1f),
                                    (change.position.y / canvasSize.height).coerceIn(0f, 1f)
                                )
                            }
                        },
                        onDragEnd = {
                            if (activeStroke.size >= 2) {
                                doodles = doodles + DoodleStroke(activeStroke, textColorArgb, BrushSizes[brushIdx].second)
                            }
                            activeStroke = emptyList()
                        },
                        onDragCancel = { activeStroke = emptyList() }
                    )
                }
        ) {
            // Dish cutouts positioned per selected Studio Template
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                moment.dishes.forEachIndexed { idx, dFull ->
                    val pos = positions.getOrNull(idx) ?: Triple(0.5f, 0.5f, 1f)
                    val stickerDp = (94f * pos.third).dp
                    val file = vm.mediaVault.resolve(dFull.dish.thumbnailPath ?: dFull.dish.cutoutPath)
                    val borderCol = when (outline) {
                        CutoutOutline.NEON -> Color(0xFFEC4899)
                        CutoutOutline.HOLO -> Color(0xFF38BDF8)
                        CutoutOutline.GLITTER -> Color(0xFFF59E0B)
                        CutoutOutline.RETRO -> Color(0xFF78350F)
                        CutoutOutline.LINE, CutoutOutline.SKETCH -> Color(0xFF0F172A)
                        CutoutOutline.NONE -> Color.Transparent
                        else -> Color.White
                    }
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (pos.first * wPx - stickerDp.toPx() / 2f).roundToInt(),
                                    (pos.second * hPx - stickerDp.toPx() / 2f).roundToInt()
                                )
                            }
                            .size(stickerDp)
                            .border(if (outline == CutoutOutline.NONE) 0.dp else 2.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (file != null && file.exists()) {
                            AsyncImage(model = file, contentDescription = dFull.dish.name, modifier = Modifier.fillMaxSize().padding(3.dp))
                        } else {
                            Icon(Icons.Default.Restaurant, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // Keepsake Ephemera Strip
            if (keepsakes.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    keepsakes.forEach { k ->
                        val text = when (k) {
                            KeepsakeCardType.FILM_DATE -> moment.moment.date
                            KeepsakeCardType.POSTMARK -> moment.stamp?.name ?: moment.place?.name ?: "TABLE"
                            KeepsakeCardType.TICKET_STUB -> "ADMIT ${moment.dishes.size}"
                            KeepsakeCardType.NTH_TIME_ROSETTE -> "REGULAR ★"
                            KeepsakeCardType.STARS -> "★★★★★"
                            KeepsakeCardType.STICKY_NOTE -> moment.moment.note.ifBlank { "so good!" }.take(18)
                            KeepsakeCardType.COMPANIONS_TAG -> "w/ ${moment.companions.joinToString(", ") { it.name }.ifBlank { "friends" }}"
                            KeepsakeCardType.RECEIPT -> {
                                val label = moment.stamp?.name ?: moment.place?.name ?: "RECEIPT"
                                if (showReceiptPrices) "$label · ${moment.dishes.size} items" else "$label · ${moment.dishes.size} plates"
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFFFFCF5),
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                            shadowElevation = 2.dp
                        ) {
                            Text(
                                text,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF0F172A),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Styled Text Caption Sticker
            if (captionText.isNotBlank()) {
                val bg = when (textStyleBg) {
                    TextStyleBg.CARD, TextStyleBg.TICKET -> Color.White.copy(alpha = 0.94f)
                    TextStyleBg.TAPE -> Color(0xFFFEF08A).copy(alpha = 0.88f)
                    TextStyleBg.MARKER -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    TextStyleBg.PILL, TextStyleBg.BUBBLE -> Color(0xFF0F172A).copy(alpha = 0.84f)
                    TextStyleBg.OUTLINE, TextStyleBg.BRUSH -> Color.Transparent
                }
                val fg = if (textStyleBg == TextStyleBg.PILL || textStyleBg == TextStyleBg.BUBBLE) Color.White else Color(textColorArgb)
                Surface(
                    shape = RoundedCornerShape(if (textStyleBg == TextStyleBg.PILL) 999.dp else 10.dp),
                    color = bg,
                    border = if (textStyleBg == TextStyleBg.OUTLINE) BorderStroke(1.5.dp, Color(textColorArgb)) else null,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(14.dp)
                ) {
                    Text(
                        captionText,
                        color = fg,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Doodle Canvas Overlay
            Canvas(Modifier.fillMaxSize()) {
                fun drawStroke(pts: List<NormPoint>, color: Color, strokeW: Float) {
                    if (pts.size < 2) return
                    val path = Path().apply {
                        moveTo(pts.first().x * size.width, pts.first().y * size.height)
                        pts.drop(1).forEach { p -> lineTo(p.x * size.width, p.y * size.height) }
                    }
                    drawPath(path, color = color, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                }
                doodles.forEach { d -> drawStroke(d.points, Color(d.colorArgb), d.widthPx) }
                if (activeStroke.size >= 2) drawStroke(activeStroke, Color(textColorArgb), BrushSizes[brushIdx].second)
            }
        }

        // Quick Actions: Shuffle, Surprise, Tell the story, Doodle mode
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { shuffleSeed++ }) { Text("Shuffle") }
            FilledTonalButton(onClick = {
                template = StudioTemplate.entries[Random.nextInt(StudioTemplate.entries.size)]
                outline = CutoutOutline.all[Random.nextInt(CutoutOutline.all.size)]
                shuffleSeed++
            }) { Text("Surprise") }
            FilledTonalButton(onClick = { keepsakes = ServedEngine.tellTheStoryKeepsakes(moment) }) { Text("Tell the story") }
            FilterChip(selected = doodleMode, onClick = { doodleMode = !doodleMode }, label = { Text(if (doodleMode) "Drawing…" else "Doodle") })
            if (doodles.isNotEmpty()) {
                TextButton(onClick = { doodles = emptyList() }) { Text("Clear ink") }
            }
        }

        if (doodleMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Brush:", style = MaterialTheme.typography.labelMedium)
                BrushSizes.forEachIndexed { i, (lbl, _) ->
                    FilterChip(selected = brushIdx == i, onClick = { brushIdx = i }, label = { Text(lbl) })
                }
            }
        }

        // 4 Aspect Ratios
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioAspectRatio.entries.forEach { r ->
                FilterChip(selected = aspect == r, onClick = { aspect = r }, label = { Text(r.label, style = MaterialTheme.typography.labelSmall) })
            }
        }

        // 12 Templates
        Text("12 Templates", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioTemplate.entries.forEach { t ->
                FilterChip(selected = template == t, onClick = { template = t }, label = { Text(t.label, style = MaterialTheme.typography.labelSmall) })
            }
        }

        // 10 Cutout Outlines (+ None)
        Text("10 Cutout Outlines", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CutoutOutline.all.forEach { o ->
                FilterChip(
                    selected = outline == o,
                    onClick = { outline = o },
                    label = { Text(o.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // 8 Keepsake Cards
        Text("8 Keepsake Cards", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeepsakeCardType.entries.forEach { k ->
                val on = k in keepsakes
                FilterChip(
                    selected = on,
                    onClick = { keepsakes = if (on) keepsakes - k else keepsakes + k },
                    label = { Text(k.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Free Text + 8 Text Backgrounds + 13 Colors
        OutlinedTextField(
            value = captionText,
            onValueChange = { captionText = it },
            label = { Text("Words on collage") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextStyleBg.entries.forEach { s ->
                FilterChip(selected = textStyleBg == s, onClick = { textStyleBg = s }, label = { Text(s.label, style = MaterialTheme.typography.labelSmall) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioTextColors.forEach { argb ->
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(if (textColorArgb == argb.toInt()) 2.5.dp else 1.dp, Color(0xFF94A3B8), CircleShape)
                        .clickable { textColorArgb = argb.toInt() }
                )
            }
        }

        // Export PNG, Export 6s Looping MP4 Video, and Save Design
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val designJson = JSONObject()
                        .put("template", template.name)
                        .put("aspect", aspect.name)
                        .put("outline", outline)
                        .put("caption", captionText)
                        .toString()
                    vm.saveStudioDesign(
                        StudioDesignEntity(
                            momentId = moment.moment.id,
                            title = captionText.ifBlank { template.label },
                            template = template.name,
                            aspectRatio = aspect.name,
                            designJson = designJson
                        )
                    ) { onSavedDesign() }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Save") }

            Button(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        val bmp = withContext(Dispatchers.IO) {
                            renderStudioCollageBitmap(moment, currentConfig, vm.mediaVault)
                        }
                        busy = false
                        onExportPng(bmp, "nouri_studio_${moment.moment.id}")
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("PNG") }

            Button(
                enabled = !busy,
                onClick = { onExportMp4(currentConfig) },
                modifier = Modifier.weight(1.2f)
            ) { Text("6s MP4") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ShareCardsGallery(
    moments: List<MomentFull>,
    places: List<PlaceEntity>,
    stamps: List<StampEntity>,
    vm: NouriViewModel,
    onShareCard: (ShareCardTemplate, StudioAspectRatio) -> Unit
) {
    var aspect by rememberSaveable { mutableStateOf(StudioAspectRatio.STORY) }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("20 Auto-Generated Share Cards", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("17 PlateDiary cards + 3 Nouri Edge cards — all made offline, zero watermark.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = aspect == StudioAspectRatio.STORY, onClick = { aspect = StudioAspectRatio.STORY }, label = { Text("Story 9:16") })
                    FilterChip(selected = aspect == StudioAspectRatio.SQUARE, onClick = { aspect = StudioAspectRatio.SQUARE }, label = { Text("Square 1:1") })
                }
            }
        }
        items(ShareCardTemplate.entries, key = { it.id }) { card ->
            Card(
                onClick = { onShareCard(card, aspect) },
                colors = CardDefaults.cardColors(
                    containerColor = if (card.isNouriEdge) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(card.title, fontWeight = FontWeight.Bold)
                        Text(card.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.Share, contentDescription = "Share ${card.title}", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private fun renderStudioCollageBitmap(
    moment: MomentFull,
    config: StudioCanvasConfig,
    mediaVault: MediaVault,
    animPhase: Float = 0f,
    predecodedDishes: Map<Long, Bitmap>? = null
): Bitmap {
    val w = config.aspect.widthPx
    val h = config.aspect.heightPx
    val bmp = createBitmap(w, h)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(config.bgColorArgb)

    val positions = ServedEngine.layoutPositionsForTemplate(config.template, moment.dishes.size, config.shuffleSeed)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    moment.dishes.forEachIndexed { idx, dFull ->
        val pos = positions.getOrNull(idx) ?: Triple(0.5f, 0.5f, 1f)
        val cachedBmp = predecodedDishes?.get(dFull.dish.id)
        val dishBmp = cachedBmp ?: mediaVault.resolve(dFull.dish.cutoutPath ?: dFull.dish.thumbnailPath)
            ?.let { BitmapMemoryPool.decodeDownsampled(it, maxDim = 640) }
        val bobY = sin((animPhase * 2.0 * PI) + idx * 0.9).toFloat() * 18f
        val sizePx = (minOf(w, h) * 0.34f * pos.third)
        val cx = pos.first * w
        val cy = pos.second * h + bobY
        if (dishBmp != null && !dishBmp.isRecycled) {
            val dest = RectF(cx - sizePx / 2f, cy - sizePx / 2f, cx + sizePx / 2f, cy + sizePx / 2f)
            canvas.drawBitmap(dishBmp, null, dest, paint)
            if (cachedBmp == null) dishBmp.recycle()
        }
    }

    // Doodles
    config.doodles.forEach { d ->
        if (d.points.size >= 2) {
            val dp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = d.colorArgb
                style = Paint.Style.STROKE
                strokeWidth = d.widthPx * 2.2f
                strokeCap = Paint.Cap.ROUND
            }
            val p = android.graphics.Path().apply {
                moveTo(d.points.first().x * w, d.points.first().y * h)
                d.points.drop(1).forEach { pt -> lineTo(pt.x * w, pt.y * h) }
            }
            canvas.drawPath(p, dp)
        }
    }

    // Caption text
    if (config.captionText.isNotBlank()) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = config.textColorArgb
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(config.captionText, w / 2f, h - 120f, textPaint)
    }

    // Keepsake date stamp
    if (KeepsakeCardType.FILM_DATE in config.keepsakes) {
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(71, 85, 105)
            textSize = 38f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText(moment.moment.date, 64f, 100f, datePaint)
    }

    return bmp
}

private fun renderAutoShareCardBitmap(
    card: ShareCardTemplate,
    aspect: StudioAspectRatio,
    moments: List<MomentFull>,
    places: List<PlaceEntity>,
    stamps: List<StampEntity>
): Bitmap {
    val w = aspect.widthPx
    val h = aspect.heightPx
    val bmp = createBitmap(w, h)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.rgb(250, 248, 243))

    val cobalt = android.graphics.Color.rgb(31, 78, 216)
    val ink = android.graphics.Color.rgb(15, 23, 42)
    val muted = android.graphics.Color.rgb(71, 85, 105)

    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cobalt
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    canvas.drawRoundRect(RectF(56f, 56f, w - 56f, h - 56f), 40f, 40f, border)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cobalt
        textSize = 72f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        textSize = 44f
        textAlign = Paint.Align.CENTER
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = muted
        textSize = 34f
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    val story = ServedEngine.buildMonthStory(moments, YearMonth.now())
    canvas.drawText(card.title.uppercase(), w / 2f, 190f, titlePaint)
    canvas.drawText(card.subtitle, w / 2f, 255f, subPaint)

    val lines = buildList {
        add("${moments.size} tables · ${moments.sumOf { it.dishes.size }} saves · ${places.size} places")
        story.dishOfPeriod?.let { add("Top dish: ${it.first} (${it.second}×)") }
        story.regularPlace?.let { add("Regular spot: ${it.first} (${it.second}×)") }
        story.topCompanion?.let { add("Across the table: ${it.first} (${it.second}×)") }
        add("Personality: ${story.personalityTitle}")
        if (stamps.isNotEmpty()) add("Stamps collected: ${stamps.size}")
    }
    lines.forEachIndexed { idx, line ->
        canvas.drawText(line, w / 2f, 420f + idx * 84f, bodyPaint)
    }
    canvas.drawText("Nouri · Food Memory Journal", w / 2f, h - 110f, subPaint)
    return bmp
}

private suspend fun shareBitmapPng(context: Context, bmp: Bitmap, prefix: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.cacheDir, "meal_photos").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, "Share from Nouri Studio"))
        }
        true
    }.getOrDefault(false)
}

/**
 * Renders a 6-second looping MP4 (24 fps, 144 frames) of gently bobbing die-cut dishes
 * via Android's built-in MediaCodec + MediaMuxer (zero FFmpeg bloat).
 * Pre-decodes every dish cutout once downsampled for fast, OOM-safe encoding.
 */
private suspend fun exportLoopingSixSecondMp4(
    context: Context,
    moment: MomentFull,
    config: StudioCanvasConfig,
    mediaVault: MediaVault
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val width = 720
        val height = if (config.aspect == StudioAspectRatio.SQUARE) 720 else 1280
        val fps = 24
        val totalFrames = fps * 6
        val dir = File(context.cacheDir, "meal_photos").apply { mkdirs() }
        val outFile = File(dir, "nouri_loop_${moment.moment.id}_${System.currentTimeMillis()}.mp4")

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        val predecoded = LinkedHashMap<Long, Bitmap>()
        moment.dishes.forEach { df ->
            val f = mediaVault.resolve(df.dish.cutoutPath ?: df.dish.thumbnailPath)
            if (f != null) {
                BitmapMemoryPool.decodeDownsampled(f, maxDim = 480)?.let { predecoded[df.dish.id] = it }
            }
        }

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            val bufferInfo = MediaCodec.BufferInfo()
            val videoConfig = config.copy(aspect = if (height == width) StudioAspectRatio.SQUARE else StudioAspectRatio.STORY)

            for (frame in 0 until totalFrames) {
                val phase = frame.toFloat() / totalFrames.toFloat()
                val frameBmp = renderStudioCollageBitmap(moment, videoConfig, mediaVault, animPhase = phase, predecodedDishes = predecoded)
                val canvas = surface.lockCanvas(null)
                try {
                    canvas.drawBitmap(frameBmp, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), null)
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                    frameBmp.recycle()
                }
                drainEncoder(codec, muxer, bufferInfo, endOfStream = false, trackIndexRef = { trackIndex }, setTrack = { trackIndex = it }, isStarted = { muxerStarted }, setStarted = { muxerStarted = it })
            }
            codec.signalEndOfInputStream()
            drainEncoder(codec, muxer, bufferInfo, endOfStream = true, trackIndexRef = { trackIndex }, setTrack = { trackIndex = it }, isStarted = { muxerStarted }, setStarted = { muxerStarted = it })
        } finally {
            predecoded.values.forEach { if (!it.isRecycled) it.recycle() }
            predecoded.clear()
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }

        if (!outFile.exists() || outFile.length() < 1024) return@runCatching false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", outFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(intent, "Share 6s looping video"))
        }
        true
    }.getOrDefault(false)
}

private fun drainEncoder(
    codec: MediaCodec,
    muxer: MediaMuxer,
    bufferInfo: MediaCodec.BufferInfo,
    endOfStream: Boolean,
    trackIndexRef: () -> Int,
    setTrack: (Int) -> Unit,
    isStarted: () -> Boolean,
    setStarted: (Boolean) -> Unit
) {
    while (true) {
        val status = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
        when {
            status == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
            status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                if (!isStarted()) {
                    setTrack(muxer.addTrack(codec.outputFormat))
                    muxer.start()
                    setStarted(true)
                }
            }
            status >= 0 -> {
                val encodedData = codec.getOutputBuffer(status)
                if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && isStarted()) {
                    encodedData.position(bufferInfo.offset)
                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(trackIndexRef(), encodedData, bufferInfo)
                }
                codec.releaseOutputBuffer(status, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }
}
