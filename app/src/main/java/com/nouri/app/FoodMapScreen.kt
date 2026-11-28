package com.nouri.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.edit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

private val MapCobalt: Color @Composable get() = MaterialTheme.colorScheme.primary
private val WishlistAmber = Color(0xFFB46914)
private val ValueGreen = Color(0xFF1F6356)
private val PaperMapBg: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer

/** Lightweight offline-first disk+LRU memory tile cache for OpenStreetMap tiles (zero API keys, graceful airplane-mode fallback). */
internal object OsmTileCache {
    private val memory = object : android.util.LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    /** Tile coordinates roughly reveal where the user eats — wiped by "Delete all local data". */
    fun clear(context: Context): Boolean {
        memory.evictAll()
        val dir = File(context.cacheDir, "map_tiles")
        return !dir.exists() || dir.deleteRecursively()
    }

    suspend fun loadTile(context: Context, z: Int, x: Int, y: Int): Bitmap? {
        val n = 1 shl z
        if (y !in 0 until n) return null
        val wrappedX = ((x % n) + n) % n
        val key = "${z}_${wrappedX}_${y}"
        memory.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "map_tiles/$z/$wrappedX").apply { mkdirs() }
            val file = File(dir, "$y.png")
            if (file.exists() && file.length() > 100) {
                BitmapFactory.decodeFile(file.absolutePath)?.also { memory.put(key, it) }
            } else {
                runCatching {
                    val conn = (URL("https://tile.openstreetmap.org/$z/$wrappedX/$y.png").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4000
                        readTimeout = 4000
                        setRequestProperty("User-Agent", "NouriFoodDiary/${BuildConfig.VERSION_NAME} (Android) ${NetIo.USER_AGENT_SUFFIX}")
                        instanceFollowRedirects = false
                    }
                    try {
                        if (conn.responseCode == 200) {
                            val bytes = conn.inputStream.use { NetIo.readBoundedBytes(it, NetIo.MAX_MAP_TILE_BYTES) }
                            if (bytes.size > 100) {
                                file.writeBytes(bytes)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { memory.put(key, it) }
                            } else null
                        } else null
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
            }
        }
    }
}

/**
 * Phase 4 Food Map & Wishlist Radar:
 * - Interactive pinch-zoom / drag-pan map (cached OSM tiles online + styled paper grid offline)
 * - Pins with visit counts, Stamp ink badges, Nouri Edge Want-to-Try Wishlist pins & Bang-for-Buck filter
 * - Tap map to drop a Wishlist pin; tap any pin for preview sheet & "Open in Maps" directions
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodMapScreen(
    vm: NouriViewModel,
    onSnapTable: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val places by vm.places.collectAsStateWithLifecycle()
    val moments by vm.moments.collectAsStateWithLifecycle()
    val stamps by vm.stamps.collectAsStateWithLifecycle()

    var filter by rememberSaveable { mutableStateOf(FoodMapFilter.ALL) }
    val pins = remember(places, moments, stamps, filter) {
        StampsAndMapAnalytics.buildMapPins(places, moments, stamps, filter)
    }

    val initialCam = remember(places.size) { StampsAndMapAnalytics.fitCameraToPins(pins) }
    var centerLat by rememberSaveable { mutableDoubleStateOf(initialCam.first) }
    var centerLon by rememberSaveable { mutableDoubleStateOf(initialCam.second) }
    var zoomFloat by rememberSaveable { mutableFloatStateOf(initialCam.third.toFloat()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    var selectedPin by remember { mutableStateOf<FoodMapPin?>(null) }
    var droppingWishlistMode by remember { mutableStateOf(false) }
    var pendingWishlistCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    val diaryPrefs = remember { context.getSharedPreferences("diary_prefs", Context.MODE_PRIVATE) }
    var osmTilesEnabled by remember { mutableStateOf(diaryPrefs.getBoolean("osm_online_tiles", false)) }
    var showTilePrivacyDialog by remember { mutableStateOf(false) }

    val zoomInt = zoomFloat.roundToInt().coerceIn(2, 17)
    val tileSizePx = 256f
    val (centerTileX, centerTileY) = remember(centerLat, centerLon, zoomInt) {
        StampsAndMapAnalytics.latLonToTileDouble(centerLat, centerLon, zoomInt)
    }

    Column(Modifier.fillMaxSize()) {
        // Header + Filter Strip
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Food Map", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val wishCount = pins.count { it.isWishlist }
                    Text(
                        "${pins.size} pinned · $wishCount wishlist · ${if (osmTilesEnabled) "OSM tiles on" else "offline grid (private)"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = osmTilesEnabled,
                        onClick = {
                            if (osmTilesEnabled) {
                                osmTilesEnabled = false
                                diaryPrefs.edit { putBoolean("osm_online_tiles", false) }
                            } else {
                                showTilePrivacyDialog = true
                            }
                        },
                        label = { Text(if (osmTilesEnabled) "OSM tiles: ON" else "Enable map tiles") }
                    )
                    FilterChip(
                        selected = droppingWishlistMode,
                        onClick = { droppingWishlistMode = !droppingWishlistMode },
                        leadingIcon = { Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (droppingWishlistMode) "Tap map…" else "Pin wishlist") }
                    )
                }
            }

            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FoodMapFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        if (showTilePrivacyDialog) {
            AlertDialog(
                onDismissRequest = { showTilePrivacyDialog = false },
                title = { Text("Enable OpenStreetMap tiles?") },
                text = {
                    Text(
                        "Loading street map tiles connects to tile.openstreetmap.org over HTTPS and requests tile coordinates for the map area you are viewing. You can turn this off at any time to use the private offline cartographic grid."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            osmTilesEnabled = true
                            diaryPrefs.edit { putBoolean("osm_online_tiles", true) }
                            showTilePrivacyDialog = false
                        }
                    ) { Text("Enable online tiles") }
                },
                dismissButton = {
                    TextButton(onClick = { showTilePrivacyDialog = false }) { Text("Stay offline") }
                }
            )
        }

        // Interactive Pan/Zoom Map Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(PaperMapBg)
                .onSizeChanged { viewportSize = it }
                .pointerInput(zoomInt, viewportSize) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextZoom = (zoomFloat + (zoom - 1f) * 2.2f).coerceIn(2f, 17f)
                        val activeZ = nextZoom.roundToInt().coerceIn(2, 17)
                        val (cx, cy) = StampsAndMapAnalytics.latLonToTileDouble(centerLat, centerLon, activeZ)
                        val newX = cx - (pan.x / tileSizePx)
                        val newY = cy - (pan.y / tileSizePx)
                        val (lat, lon) = StampsAndMapAnalytics.tileDoubleToLatLon(newX, newY, activeZ)
                        centerLat = lat
                        centerLon = lon
                        zoomFloat = nextZoom
                    }
                }
                .pointerInput(droppingWishlistMode, centerLat, centerLon, zoomInt, viewportSize) {
                    detectTapGestures { offset ->
                        if (droppingWishlistMode && viewportSize.width > 0 && viewportSize.height > 0) {
                            val dxTiles = (offset.x - viewportSize.width / 2f) / tileSizePx
                            val dyTiles = (offset.y - viewportSize.height / 2f) / tileSizePx
                            val (lat, lon) = StampsAndMapAnalytics.tileDoubleToLatLon(
                                centerTileX + dxTiles,
                                centerTileY + dyTiles,
                                zoomInt
                            )
                            pendingWishlistCoords = lat to lon
                            droppingWishlistMode = false
                        }
                    }
                }
        ) {
            // Styled offline cartographic paper grid (always visible underneath tiles)
            Canvas(Modifier.fillMaxSize()) {
                val step = 64f
                val gridColor = Color(0xFFE2DDD0)
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }

            // Slippy OSM Tiles Layer (opt-in online cached, graceful no-op in airplane mode)
            if (viewportSize.width > 0 && viewportSize.height > 0) {
                if (osmTilesEnabled) {
                    val halfCols = (viewportSize.width / tileSizePx / 2f).toInt() + 1
                    val halfRows = (viewportSize.height / tileSizePx / 2f).toInt() + 1
                    val baseTileX = floor(centerTileX).toInt()
                    val baseTileY = floor(centerTileY).toInt()

                    for (ty in (baseTileY - halfRows)..(baseTileY + halfRows)) {
                        for (tx in (baseTileX - halfCols)..(baseTileX + halfCols)) {
                            key(zoomInt, tx, ty) {
                                val tileBitmap by produceState<Bitmap?>(initialValue = null, zoomInt, tx, ty) {
                                    value = OsmTileCache.loadTile(context, zoomInt, tx, ty)
                                }
                                tileBitmap?.let { bmp ->
                                    val screenX = viewportSize.width / 2f + (tx - centerTileX) * tileSizePx
                                    val screenY = viewportSize.height / 2f + (ty - centerTileY) * tileSizePx
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .offset { IntOffset(screenX.roundToInt(), screenY.roundToInt()) }
                                            .size(with(androidx.compose.ui.platform.LocalDensity.current) { tileSizePx.toDp() })
                                    )
                                }
                            }
                        }
                    }
                }

                // Render Place & Wishlist Pins
                pins.forEach { pin ->
                    val (px, py) = StampsAndMapAnalytics.latLonToTileDouble(pin.latitude, pin.longitude, zoomInt)
                    val screenX = viewportSize.width / 2f + (px - centerTileX) * tileSizePx
                    val screenY = viewportSize.height / 2f + (py - centerTileY) * tileSizePx
                    if (screenX in -120f..(viewportSize.width + 120f) && screenY in -120f..(viewportSize.height + 120f)) {
                        val pinColor = when {
                            pin.isWishlist -> WishlistAmber
                            filter == FoodMapFilter.BANG_FOR_BUCK -> ValueGreen
                            pin.stamp != null -> Color(pin.stamp.inkColor)
                            else -> MapCobalt
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (pin.isWishlist) Color.White else pinColor,
                            border = BorderStroke(2.dp, if (pin.isWishlist) WishlistAmber else Color.White),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .offset { IntOffset(screenX.roundToInt() - 48, screenY.roundToInt() - 22) }
                                .clickable { selectedPin = pin }
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    if (pin.isWishlist) Icons.Default.BookmarkBorder else Icons.Default.Place,
                                    contentDescription = pin.place.name,
                                    tint = if (pin.isWishlist) WishlistAmber else Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (pin.isWishlist) pin.place.name.take(12) else "${pin.place.name.take(10)} · ${pin.visitCount}",
                                    color = if (pin.isWishlist) WishlistAmber else Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Zoom & Recenter controls
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallFloatingActionButton(onClick = { zoomFloat = (zoomFloat + 1f).coerceAtMost(17f) }) {
                    Icon(Icons.Default.Add, contentDescription = "Zoom in")
                }
                SmallFloatingActionButton(onClick = { zoomFloat = (zoomFloat - 1f).coerceAtLeast(2f) }) {
                    Icon(Icons.Default.Remove, contentDescription = "Zoom out")
                }
                SmallFloatingActionButton(onClick = {
                    val cam = StampsAndMapAnalytics.fitCameraToPins(pins)
                    centerLat = cam.first
                    centerLon = cam.second
                    zoomFloat = cam.third.toFloat()
                }) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Fit all pins")
                }
            }

            if (pins.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp)
                ) {
                    Text(
                        if (filter == FoodMapFilter.WISHLIST) "No Wishlist pins yet. Tap \"Pin wishlist\" then tap anywhere on the map."
                        else "No geotagged places match this filter yet. Snap a photo with location or drop a Wishlist pin!",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    // Selected Pin Detail Sheet
    selectedPin?.let { pin ->
        ModalBottomSheet(onDismissRequest = { selectedPin = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pin.place.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        val subtitle = listOfNotNull(
                            pin.place.city.takeIf { it.isNotBlank() },
                            if (pin.isWishlist) "Want to Try · Wishlist" else "${pin.visitCount} visits · ${pin.saveCount} saves"
                        ).joinToString(" · ")
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    pin.stamp?.let { stamp ->
                        StampVisual(stamp, pin.visitCount, vm.mediaVault, size = 64.dp)
                    }
                }

                if (pin.isWishlist) {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Wishlist Radar", fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                            if (pin.place.mustOrderDish.isNotBlank()) Text("Must-order: ${pin.place.mustOrderDish}", style = MaterialTheme.typography.bodySmall)
                            if (pin.place.wishlistNotes.isNotBlank()) Text(pin.place.wishlistNotes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    if (pin.avgRating > 0.0 || pin.avgPriceMinor != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (pin.avgRating > 0.0) {
                                AssistChip(onClick = {}, label = { Text("Avg ${"%.1f".format(pin.avgRating)}★") })
                            }
                            pin.avgPriceMinor?.let { avg ->
                                val cur = pin.currencyCode?.takeIf { it.isNotBlank() } ?: ""
                                AssistChip(onClick = {}, label = { Text("Avg $cur ${"%.2f".format(avg / 100.0)}".trim()) })
                            }
                        }
                    }
                    val cutouts = pin.moments.flatMap { it.dishes }.map { it.dish }
                    if (cutouts.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(cutouts.take(8), key = { it.id }) { d ->
                                val f = vm.mediaVault.resolve(d.thumbnailPath ?: d.cutoutPath)
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
                                    if (f != null && f.exists()) AsyncImage(model = f, contentDescription = d.name, modifier = Modifier.size(64.dp))
                                    Text(d.name.ifBlank { "other" }, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val label = Uri.encode(pin.place.name)
                            val uri = Uri.parse("geo:${pin.latitude},${pin.longitude}?q=${pin.latitude},${pin.longitude}($label)")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                .onFailure { onShowMessage("No maps app installed.") }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open in Maps")
                    }
                    if (pin.isWishlist) {
                        Button(
                            onClick = {
                                vm.promoteWishlistPlace(pin.place.id) {
                                    selectedPin = null
                                    onShowMessage("${pin.place.name} promoted to Visited!")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Mark visited") }
                    } else {
                        Button(
                            onClick = { selectedPin = null; onSnapTable() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Snap here") }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Add Want-to-Try Wishlist Pin Dialog
    pendingWishlistCoords?.let { (lat, lon) ->
        var name by remember { mutableStateOf("") }
        var city by remember { mutableStateOf("") }
        var mustOrder by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingWishlistCoords = null },
            title = { Text("Pin a Want-to-Try spot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${"%.4f".format(lat)}, ${"%.4f".format(lon)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Restaurant or café name") }, singleLine = true)
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City (optional)") }, singleLine = true)
                    OutlinedTextField(value = mustOrder, onValueChange = { mustOrder = it }, label = { Text("Must-order dish (optional)") }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Wishlist note (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        vm.savePlace(
                            PlaceEntity(
                                name = name.trim(),
                                city = city.trim(),
                                latitude = lat,
                                longitude = lon,
                                status = PlaceStatus.WANT_TO_TRY,
                                mustOrderDish = mustOrder.trim(),
                                wishlistNotes = notes.trim()
                            )
                        ) {
                            pendingWishlistCoords = null
                            onShowMessage("Pinned ${name.trim()} to Wishlist Radar!")
                        }
                    }
                ) { Text("Pin spot") }
            },
            dismissButton = { TextButton(onClick = { pendingWishlistCoords = null }) { Text("Cancel") } }
        )
    }
}
