package com.nouri.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class CameraShootMode(val label: String) {
    WHOLE_TABLE("Whole table"),
    DISH_BY_DISH("Dish by dish")
}

private enum class CutoutEditTool(val label: String) {
    TOGGLE("Tap non-food"),
    TAP_ADD("Tap to cut"),
    LASSO("Lasso"),
    SHAPE("Shape")
}

private data class StagedShot(
    val bitmap: Bitmap,
    val meta: PhotoMeta
)

private val CobaltAccent: Color @Composable get() = MaterialTheme.colorScheme.primary
private val WarmCanvas: Color @Composable get() = MaterialTheme.colorScheme.background

/**
 * Phase 2 signature capture experience:
 * - Full-screen offline CameraX viewfinder (Whole Table OR Dish-by-Dish stack)
 * - Gallery Multi-Import (up to 10 photos with EXIF GPS & timestamp via ACCESS_MEDIA_LOCATION)
 * - On-device ML Kit multi-dish cut-outs (~1s offline) + Manual Cut-Out Editor (Tap, Lasso, Shape)
 * - Auto-grouping into existing Moment within 90 min + Smart Return-Visit Memory & Wishlist promotion
 * - All 7 PlateDiary save landing animations + Surprise Me
 * - Nouri Edge quick-switch to Barcode scanner or Food Library
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableCameraScreen(
    vm: NouriViewModel,
    onClose: () -> Unit,
    onSwitchToBarcode: () -> Unit = {},
    onSwitchToLibrary: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("diary_prefs", 0) }

    val existingMoments by vm.moments.collectAsStateWithLifecycle()
    val existingPlaces by vm.places.collectAsStateWithLifecycle()
    val wishlistPlaces by vm.wishlistPlaces.collectAsStateWithLifecycle()
    val pastDishNames by vm.dishNames.collectAsStateWithLifecycle()

    var shootMode by remember { mutableStateOf(CameraShootMode.WHOLE_TABLE) }
    var selectedAnimation by remember {
        mutableStateOf(prefs.getString("landing_animation", LandingAnimation.CLASSIC_SNAP) ?: LandingAnimation.CLASSIC_SNAP)
    }
    var showAnimationPicker by remember { mutableStateOf(false) }

    var stagedShots by remember { mutableStateOf<List<StagedShot>>(emptyList()) }
    var activePhotoIndex by remember { mutableIntStateOf(0) }
    var cutouts by remember { mutableStateOf<List<DetectedCutout>>(emptyList()) }
    var processing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var editTool by remember { mutableStateOf(CutoutEditTool.TOGGLE) }
    var selectedShape by remember { mutableStateOf(CutoutShape.CIRCLE) }

    var selectedPlaceId by remember { mutableStateOf<Long?>(null) }
    var newPlaceName by remember { mutableStateOf("") }
    var showPlaceSheet by remember { mutableStateOf(false) }
    var mergeIntoMomentId by remember { mutableStateOf<Long?>(null) }
    var isHomeCooked by remember { mutableStateOf(false) }
    var momentNote by remember { mutableStateOf("") }

    var showLocationPrompt by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var landingCutouts by remember { mutableStateOf<List<DetectedCutout>?>(null) }

    val inReview = stagedShots.isNotEmpty() && (cutouts.isNotEmpty() || processing)

    fun autoMatchPlaceAndMoment(primaryMeta: PhotoMeta) {
        val nearbyWishlist = if (primaryMeta.latitude != null && primaryMeta.longitude != null) {
            MomentGrouping.findNearbyWishlistPlace(wishlistPlaces, primaryMeta.latitude, primaryMeta.longitude)
        } else null

        val nearbyVisited = if (nearbyWishlist == null && primaryMeta.latitude != null && primaryMeta.longitude != null) {
            existingPlaces
                .filter { it.latitude != null && it.longitude != null }
                .minByOrNull { MomentGrouping.distanceMeters(primaryMeta.latitude, primaryMeta.longitude, it.latitude!!, it.longitude!!) }
                ?.takeIf { MomentGrouping.distanceMeters(primaryMeta.latitude, primaryMeta.longitude, it.latitude!!, it.longitude!!) <= DEFAULT_PLACE_PROXIMITY_METERS }
        } else null

        val matchedPlace = nearbyWishlist ?: nearbyVisited
        if (selectedPlaceId == null && matchedPlace != null) {
            selectedPlaceId = matchedPlace.id
        }

        val matchingMoment = MomentGrouping.findMatchingMoment(
            candidates = existingMoments,
            capturedAt = primaryMeta.capturedAtMs,
            placeId = selectedPlaceId ?: matchedPlace?.id,
            latitude = primaryMeta.latitude,
            longitude = primaryMeta.longitude
        )
        mergeIntoMomentId = matchingMoment?.moment?.id
    }

    fun runCutoutPipeline(shots: List<StagedShot>) {
        if (shots.isEmpty()) return
        scope.launch {
            processing = true
            statusMessage = null
            try {
                autoMatchPlaceAndMoment(shots.first().meta)
                val detected = mutableListOf<DetectedCutout>()
                shots.forEachIndexed { idx, shot ->
                    detected += DishCutoutEngine.detectAndCutTable(shot.bitmap, sourcePhotoIndex = idx)
                }
                cutouts = detected
                activePhotoIndex = 0
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                statusMessage = "Could not segment dishes automatically. Use Tap, Lasso, or Shape below."
            } finally {
                processing = false
            }
        }
    }

    // Gallery Multi-Import (up to 10 photos)
    val pickMultiplePhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            processing = true
            statusMessage = null
            try {
                val loaded = withContext(Dispatchers.IO) {
                    uris.take(10).mapNotNull { uri ->
                        val meta = PhotoMetadata.readFromUri(context, uri)
                        val bmp = PhotoMetadata.decodeUprightBitmap(context, uri, meta.orientation) ?: return@mapNotNull null
                        StagedShot(bmp, meta)
                    }
                }
                if (loaded.isEmpty()) {
                    processing = false
                    statusMessage = "Could not load selected photos."
                } else {
                    stagedShots = loaded
                    runCutoutPipeline(loaded)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                processing = false
                statusMessage = "Import failed. Please try again."
            }
        }
    }

    fun launchGalleryPicker() {
        pickMultiplePhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val mediaLocationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        prefs.edit { putBoolean("asked_media_location", true) }
        launchGalleryPicker()
    }

    fun requestGalleryImport() {
        val alreadyAsked = prefs.getBoolean("asked_media_location", false)
        val hasPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm && !alreadyAsked) {
            showLocationPrompt = true
        } else {
            launchGalleryPicker()
        }
    }

    // Derived return-visit memory + wishlist badge for selected place
    val selectedPlace = remember(selectedPlaceId, existingPlaces) {
        existingPlaces.firstOrNull { it.id == selectedPlaceId }
    }
    val returnMemory = remember(selectedPlaceId, existingMoments) {
        selectedPlaceId?.let { pid ->
            MomentGrouping.buildReturnVisitMemory(existingMoments.filter { it.moment.placeId == pid })
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (!inReview) {
            TableCameraViewfinder(
                shootMode = shootMode,
                stackedCount = stagedShots.size,
                selectedAnimation = selectedAnimation,
                statusMessage = statusMessage,
                onToggleMode = { shootMode = it },
                onOpenAnimationPicker = { showAnimationPicker = true },
                onClose = onClose,
                onOpenGallery = ::requestGalleryImport,
                onSwitchToBarcode = { onClose(); onSwitchToBarcode() },
                onSwitchToLibrary = { onClose(); onSwitchToLibrary() },
                onPhotoCaptured = { shot ->
                    if (shootMode == CameraShootMode.WHOLE_TABLE) {
                        stagedShots = listOf(shot)
                        runCutoutPipeline(listOf(shot))
                    } else {
                        stagedShots = stagedShots + shot
                    }
                },
                onFinishStack = {
                    if (stagedShots.isNotEmpty()) runCutoutPipeline(stagedShots)
                }
            )
        } else {
            CutoutReviewScreen(
                shots = stagedShots,
                activePhotoIndex = activePhotoIndex.coerceIn(0, (stagedShots.size - 1).coerceAtLeast(0)),
                onSelectPhotoIndex = { activePhotoIndex = it },
                cutouts = cutouts,
                processing = processing,
                saving = saving,
                statusMessage = statusMessage,
                editTool = editTool,
                selectedShape = selectedShape,
                selectedAnimation = selectedAnimation,
                selectedPlace = selectedPlace,
                newPlaceName = newPlaceName,
                mergeMoment = existingMoments.firstOrNull { it.moment.id == mergeIntoMomentId },
                returnMemory = returnMemory,
                isHomeCooked = isHomeCooked,
                momentNote = momentNote,
                pastDishNames = pastDishNames,
                onSelectTool = { editTool = it },
                onSelectShape = { selectedShape = it },
                onOpenAnimationPicker = { showAnimationPicker = true },
                onOpenPlaceSheet = { showPlaceSheet = true },
                onToggleMerge = {
                    mergeIntoMomentId = if (mergeIntoMomentId != null) null else {
                        val primaryMeta = stagedShots.firstOrNull()?.meta
                        if (primaryMeta != null) {
                            MomentGrouping.findMatchingMoment(
                                candidates = existingMoments,
                                capturedAt = primaryMeta.capturedAtMs,
                                placeId = selectedPlaceId,
                                latitude = primaryMeta.latitude,
                                longitude = primaryMeta.longitude
                            )?.moment?.id
                        } else null
                    }
                },
                onToggleHomeCooked = { isHomeCooked = !isHomeCooked },
                onNoteChange = { momentNote = it },
                onToggleCutout = { id ->
                    cutouts = cutouts.map { if (it.id == id) it.copy(included = !it.included) else it }
                },
                onUpdateCutout = { updated ->
                    cutouts = cutouts.map { if (it.id == updated.id) updated else it }
                },
                onManualTapCut = { normX, normY ->
                    val shot = stagedShots.getOrNull(activePhotoIndex) ?: return@CutoutReviewScreen
                    scope.launch {
                        processing = true
                        val added = if (editTool == CutoutEditTool.SHAPE) {
                            DishCutoutEngine.cutByShape(shot.bitmap, selectedShape, normX, normY, sourcePhotoIndex = activePhotoIndex)
                        } else {
                            DishCutoutEngine.cutAtPoint(shot.bitmap, normX, normY, sourcePhotoIndex = activePhotoIndex)
                        }
                        cutouts = cutouts + added
                        processing = false
                    }
                },
                onManualLassoCut = { polygon ->
                    val shot = stagedShots.getOrNull(activePhotoIndex) ?: return@CutoutReviewScreen
                    scope.launch {
                        processing = true
                        val added = DishCutoutEngine.cutByLasso(shot.bitmap, polygon, sourcePhotoIndex = activePhotoIndex)
                        if (added != null) cutouts = cutouts + added
                        processing = false
                    }
                },
                onRetake = {
                    stagedShots = emptyList()
                    cutouts = emptyList()
                    statusMessage = null
                },
                onKeep = {
                    val active = cutouts.filter { it.included }
                    val primaryShot = stagedShots.firstOrNull()
                    if (active.isEmpty() || primaryShot == null || saving) return@CutoutReviewScreen
                    saving = true
                    vm.commitTableCapture(
                        tableBitmap = primaryShot.bitmap,
                        cutouts = active,
                        meta = primaryShot.meta,
                        existingPlaceId = selectedPlaceId,
                        newPlaceName = newPlaceName.takeIf { selectedPlaceId == null && it.isNotBlank() },
                        mergeIntoMomentId = mergeIntoMomentId,
                        landingAnimation = selectedAnimation,
                        isHomeCooked = isHomeCooked,
                        note = momentNote
                    ) {
                        saving = false
                        landingCutouts = active
                    }
                }
            )
        }

        // Play the chosen Save Landing Animation on Keep
        landingCutouts?.let { kept ->
            SaveLandingOverlay(
                cutouts = kept,
                selectedAnimation = selectedAnimation,
                placeLabel = selectedPlace?.name ?: newPlaceName.takeIf { it.isNotBlank() } ?: if (isHomeCooked) "Home kitchen" else null,
                onFinished = {
                    landingCutouts = null
                    onClose()
                }
            )
        }
    }

    if (showLocationPrompt) {
        AlertDialog(
            onDismissRequest = { showLocationPrompt = false },
            title = { Text("Include location info?") },
            text = { Text("Imported photos can keep the place they were taken so Nouri groups them automatically. Photos never leave your phone.") },
            confirmButton = {
                TextButton(onClick = {
                    showLocationPrompt = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        mediaLocationPermission.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
                    } else {
                        launchGalleryPicker()
                    }
                }) { Text("Include location") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showLocationPrompt = false
                    prefs.edit { putBoolean("asked_media_location", true) }
                    launchGalleryPicker()
                }) { Text("Skip") }
            }
        )
    }

    if (showAnimationPicker) {
        ModalBottomSheet(onDismissRequest = { showAnimationPicker = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("How saves land", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("All 7 landing animations are unlocked in Nouri.", style = MaterialTheme.typography.bodySmall)
                LandingAnimationSpecs.options.forEach { option ->
                    val chosen = option.id == selectedAnimation
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (chosen) CobaltAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = if (chosen) BorderStroke(1.5.dp, CobaltAccent) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedAnimation = option.id
                                prefs.edit { putString("landing_animation", option.id) }
                                showAnimationPicker = false
                            }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(option.label, fontWeight = FontWeight.SemiBold)
                                Text(option.subtitle, style = MaterialTheme.typography.bodySmall)
                            }
                            if (chosen) Icon(Icons.Default.Check, contentDescription = null, tint = CobaltAccent)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPlaceSheet) {
        ModalBottomSheet(onDismissRequest = { showPlaceSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Where are you eating?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = newPlaceName,
                    onValueChange = {
                        newPlaceName = it
                        selectedPlaceId = null
                    },
                    label = { Text("New restaurant, café, or stall") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (newPlaceName.isNotBlank()) {
                    Button(
                        onClick = { showPlaceSheet = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Use \"${newPlaceName.trim()}\"") }
                }
                if (existingPlaces.isNotEmpty()) {
                    Text("Your places", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    existingPlaces.take(15).forEach { place ->
                        val isWishlist = place.status == PlaceStatus.WANT_TO_TRY
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedPlaceId == place.id) CobaltAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedPlaceId = place.id
                                    newPlaceName = ""
                                    showPlaceSheet = false
                                }
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(place.name, fontWeight = FontWeight.SemiBold)
                                    val sub = listOfNotNull(
                                        place.city.takeIf { it.isNotBlank() },
                                        if (isWishlist) "Want to try · ${place.mustOrderDish}".trimEnd(' ', '·') else null
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall)
                                }
                                if (isWishlist) AssistChip(onClick = {}, label = { Text("Wishlist") })
                            }
                        }
                    }
                }
                TextButton(onClick = {
                    selectedPlaceId = null
                    newPlaceName = ""
                    showPlaceSheet = false
                }) { Text("Skip place for now") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun TableCameraViewfinder(
    shootMode: CameraShootMode,
    stackedCount: Int,
    selectedAnimation: String,
    statusMessage: String?,
    onToggleMode: (CameraShootMode) -> Unit,
    onOpenAnimationPicker: () -> Unit,
    onClose: () -> Unit,
    onOpenGallery: () -> Unit,
    onSwitchToBarcode: () -> Unit,
    onSwitchToLibrary: () -> Unit,
    onPhotoCaptured: (StagedShot) -> Unit,
    onFinishStack: () -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA) }

    val previewView = remember { PreviewView(context) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var snapping by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    if (granted) {
        DisposableEffect(owner) {
            val executor = ContextCompat.getMainExecutor(context)
            val future = ProcessCameraProvider.getInstance(context)
            var disposed = false
            var provider: ProcessCameraProvider? = null
            var previewUseCase: Preview? = null
            var captureUseCase: ImageCapture? = null
            future.addListener({
                if (!disposed) {
                    try {
                        provider = future.get()
                        previewUseCase = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                        captureUseCase = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()
                        provider!!.unbindAll()
                        camera = provider!!.bindToLifecycle(
                            owner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            previewUseCase,
                            captureUseCase
                        )
                        imageCapture = captureUseCase
                    } catch (_: Exception) {
                        cameraError = "Camera unavailable. You can still import up to 10 photos from your gallery."
                    }
                }
            }, executor)
            onDispose {
                disposed = true
                camera?.cameraControl?.enableTorch(false)
                camera = null
                imageCapture = null
                provider?.unbindAll()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
                Text("Snap the table in one shot", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Allow camera access to cut dishes right on your phone, or import photos from your gallery.", color = Color.White.copy(alpha = 0.8f))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        }

        // Top controls bar
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.48f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close camera", tint = Color.White)
                }

                // Landing animation quick pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.52f),
                    modifier = Modifier.clickable(onClick = onOpenAnimationPicker)
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size(16.dp))
                        Text(LandingAnimationSpecs.labelFor(selectedAnimation), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    IconButton(
                        onClick = {
                            val next = !torch
                            camera?.cameraControl?.enableTorch(next)
                            torch = next
                        },
                        modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.48f))
                    ) {
                        Icon(
                            if (torch) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = "Toggle flash",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }

            // Nouri Edge quick-switch strip: Barcode & Home-Cooked Library
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.48f),
                    modifier = Modifier.clickable(onClick = onSwitchToBarcode)
                ) {
                    Text(
                        "Barcode",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.48f),
                    modifier = Modifier.clickable(onClick = onSwitchToLibrary)
                ) {
                    Text(
                        "Food Library",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            (cameraError ?: statusMessage)?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC991B1B),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
            }
        }

        // Bottom controls: Mode selector, Gallery Multi-Import (<=10), Circular Cobalt Shutter, Stack Confirm
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .background(Color.Black.copy(alpha = 0.56f))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CameraShootMode.entries.forEach { mode ->
                    val active = shootMode == mode
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) CobaltAccent else Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.clickable { onToggleMode(mode) }
                    ) {
                        Text(
                            mode.label,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery multi-import (up to 10 photos)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(onClick = onOpenGallery)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = "Import from gallery", tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Import (10)", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }

                // Signature circular shutter button
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (snapping) CobaltAccent.copy(alpha = 0.6f) else CobaltAccent)
                        .clickable(enabled = granted && imageCapture != null && !snapping) {
                            val cap = imageCapture ?: return@clickable
                            snapping = true
                            cameraError = null
                            val tempFile = File.createTempFile("table_snap_", ".jpg", context.cacheDir)
                            val outputOpts = ImageCapture.OutputFileOptions.Builder(tempFile).build()
                            cap.takePicture(
                                outputOpts,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        scope.launch {
                                            val shot = withContext(Dispatchers.IO) {
                                                val meta = PhotoMetadata.readFromFile(tempFile)
                                                val bmp = PhotoMetadata.decodeUprightFile(tempFile, meta.orientation)
                                                tempFile.delete()
                                                bmp?.let { StagedShot(it, meta) }
                                            }
                                            snapping = false
                                            if (shot != null) onPhotoCaptured(shot)
                                            else cameraError = "Could not process photo. Try snapping again."
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        tempFile.delete()
                                        snapping = false
                                        cameraError = "Snap failed. Hold steady and try again."
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (snapping) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    } else {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Snap table", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }

                // Stack counter & finish CTA for Dish-by-Dish mode
                if (shootMode == CameraShootMode.DISH_BY_DISH && stackedCount > 0) {
                    Button(
                        onClick = onFinishStack,
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltAccent)
                    ) {
                        Text("Cut $stackedCount")
                    }
                } else {
                    Box(Modifier.width(72.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Offline",
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CutoutReviewScreen(
    shots: List<StagedShot>,
    activePhotoIndex: Int,
    onSelectPhotoIndex: (Int) -> Unit,
    cutouts: List<DetectedCutout>,
    processing: Boolean,
    saving: Boolean,
    statusMessage: String?,
    editTool: CutoutEditTool,
    selectedShape: CutoutShape,
    selectedAnimation: String,
    selectedPlace: PlaceEntity?,
    newPlaceName: String,
    mergeMoment: MomentFull?,
    returnMemory: MomentGrouping.ReturnVisitMemory?,
    isHomeCooked: Boolean,
    momentNote: String,
    pastDishNames: List<String>,
    onSelectTool: (CutoutEditTool) -> Unit,
    onSelectShape: (CutoutShape) -> Unit,
    onOpenAnimationPicker: () -> Unit,
    onOpenPlaceSheet: () -> Unit,
    onToggleMerge: () -> Unit,
    onToggleHomeCooked: () -> Unit,
    onNoteChange: (String) -> Unit,
    onToggleCutout: (String) -> Unit,
    onUpdateCutout: (DetectedCutout) -> Unit,
    onManualTapCut: (Float, Float) -> Unit,
    onManualLassoCut: (List<NormPoint>) -> Unit,
    onRetake: () -> Unit,
    onKeep: () -> Unit
) {
    val activeShot = shots.getOrNull(activePhotoIndex) ?: return
    val includedCount = cutouts.count { it.included }
    val activePhotoCutouts = remember(cutouts, activePhotoIndex) {
        cutouts.filter { it.sourcePhotoIndex == activePhotoIndex }
    }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var lassoPoints by remember { mutableStateOf<List<NormPoint>>(emptyList()) }

    Surface(Modifier.fillMaxSize(), color = WarmCanvas) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(enabled = !saving, onClick = onRetake) { Text("Retake") }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nice table.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CobaltAccent)
                    Text(
                        when (editTool) {
                            CutoutEditTool.TOGGLE -> "Tap anything that isn't food."
                            CutoutEditTool.TAP_ADD -> "Tap any missed dish to lift it."
                            CutoutEditTool.LASSO -> "Draw a loop around a dish."
                            CutoutEditTool.SHAPE -> "Tap to cut a ${selectedShape.label.lowercase()}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF475569)
                    )
                }
                TextButton(onClick = onOpenAnimationPicker) {
                    Text(LandingAnimationSpecs.labelFor(selectedAnimation).split(" ").first())
                }
            }

            if (processing) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = CobaltAccent)
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                // Multi-photo switcher for Dish-by-Dish / Gallery imports
                if (shots.size > 1) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        shots.indices.forEach { idx ->
                            FilterChip(
                                selected = idx == activePhotoIndex,
                                onClick = { onSelectPhotoIndex(idx) },
                                label = { Text("Photo ${idx + 1}") }
                            )
                        }
                    }
                }

                // Interactive Table Photo + Cut-Out Overlay + Manual Tap / Lasso / Shape Editor
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(
                            (activeShot.bitmap.width.toFloat() / activeShot.bitmap.height.toFloat().coerceAtLeast(1f))
                                .coerceIn(0.75f, 1.5f)
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(editTool, selectedShape, activePhotoCutouts, canvasSize) {
                            if (editTool == CutoutEditTool.LASSO) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        if (canvasSize.width > 0 && canvasSize.height > 0) {
                                            lassoPoints = listOf(
                                                NormPoint(
                                                    (offset.x / canvasSize.width).coerceIn(0f, 1f),
                                                    (offset.y / canvasSize.height).coerceIn(0f, 1f)
                                                )
                                            )
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        if (canvasSize.width > 0 && canvasSize.height > 0) {
                                            lassoPoints = lassoPoints + NormPoint(
                                                (change.position.x / canvasSize.width).coerceIn(0f, 1f),
                                                (change.position.y / canvasSize.height).coerceIn(0f, 1f)
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        val completed = lassoPoints
                                        lassoPoints = emptyList()
                                        if (completed.size >= 3) onManualLassoCut(completed)
                                    },
                                    onDragCancel = { lassoPoints = emptyList() }
                                )
                            } else {
                                detectTapGestures { offset ->
                                    if (canvasSize.width <= 0 || canvasSize.height <= 0) return@detectTapGestures
                                    val nx = (offset.x / canvasSize.width).coerceIn(0f, 1f)
                                    val ny = (offset.y / canvasSize.height).coerceIn(0f, 1f)
                                    if (editTool == CutoutEditTool.TOGGLE) {
                                        val hit = activePhotoCutouts.lastOrNull { c ->
                                            nx in c.box.left..c.box.right && ny in c.box.top..c.box.bottom
                                        }
                                        if (hit != null) onToggleCutout(hit.id)
                                    } else {
                                        onManualTapCut(nx, ny)
                                    }
                                }
                            }
                        }
                ) {
                    Image(
                        bitmap = activeShot.bitmap.asImageBitmap(),
                        contentDescription = "Captured table photo",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    val canvasAccent = CobaltAccent
                    Canvas(Modifier.fillMaxSize()) {
                        activePhotoCutouts.forEach { cutout ->
                            val left = cutout.box.left * size.width
                            val top = cutout.box.top * size.height
                            val w = cutout.box.width * size.width
                            val h = cutout.box.height * size.height
                            val strokeColor = if (cutout.included) canvasAccent else Color(0xFFEF4444)
                            drawRect(
                                color = strokeColor.copy(alpha = if (cutout.included) 0.14f else 0.22f),
                                topLeft = Offset(left, top),
                                size = Size(w, h)
                            )
                            drawRect(
                                color = strokeColor,
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = Stroke(
                                    width = 4f,
                                    pathEffect = if (cutout.included) null else PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                                )
                            )
                        }
                        if (lassoPoints.size >= 2) {
                            val path = Path().apply {
                                moveTo(lassoPoints.first().x * size.width, lassoPoints.first().y * size.height)
                                lassoPoints.drop(1).forEach { pt -> lineTo(pt.x * size.width, pt.y * size.height) }
                            }
                            drawPath(path, color = Color.White, style = Stroke(width = 6f))
                            drawPath(path, color = canvasAccent, style = Stroke(width = 3f))
                        }
                    }
                }

                // Cut-out Editor Toolbar (Tap non-food / Tap to cut / Lasso / Shape)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CutoutEditTool.entries.forEach { tool ->
                        FilterChip(
                            selected = editTool == tool,
                            onClick = { onSelectTool(tool) },
                            label = { Text(tool.label) }
                        )
                    }
                }
                if (editTool == CutoutEditTool.SHAPE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CutoutShape.entries.forEach { shape ->
                            FilterChip(
                                selected = selectedShape == shape,
                                onClick = { onSelectShape(shape) },
                                label = { Text(shape.label) }
                            )
                        }
                    }
                }

                // Context Chips: Place, Auto-Grouping (90-min), Home-Cooked
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val placeText = selectedPlace?.name ?: newPlaceName.takeIf { it.isNotBlank() } ?: "Add a place"
                    AssistChip(
                        onClick = onOpenPlaceSheet,
                        leadingIcon = { Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(placeText) }
                    )
                    if (mergeMoment != null) {
                        FilterChip(
                            selected = true,
                            onClick = onToggleMerge,
                            label = { Text("Add to current table") }
                        )
                    }
                    FilterChip(
                        selected = isHomeCooked,
                        onClick = onToggleHomeCooked,
                        label = { Text("Home-cooked") }
                    )
                }

                // Nouri Edge: Wishlist Auto-Promotion Banner
                if (selectedPlace?.status == PlaceStatus.WANT_TO_TRY) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Wishlist spot unlocked!", fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                            val mustOrder = selectedPlace.mustOrderDish.takeIf { it.isNotBlank() }
                            Text(
                                if (mustOrder != null) "Must-order note: $mustOrder · Keeping promotes this pin to Visited."
                                else "Keeping promotes this Want-to-Try pin to Visited.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF78350F)
                            )
                        }
                    }
                }

                // PlateDiary "Last time here" + Nouri Edge Smart Ordering Memory (Loved vs Skip)
                returnMemory?.let { mem ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CobaltAccent.copy(alpha = 0.08f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Last time here · Visit #${mem.visitNumber}",
                                fontWeight = FontWeight.Bold,
                                color = CobaltAccent
                            )
                            mem.usualDish?.let {
                                Text("Your usual: $it", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            }
                            if (mem.lovedDishes.isNotEmpty()) {
                                Text("Order again (4–5★): ${mem.lovedDishes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (mem.skipDishes.isNotEmpty()) {
                                Text("Skip next time (≤2★): ${mem.skipDishes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB91C1C))
                            }
                            mem.lastNote?.let {
                                Text("Note: \"$it\"", style = MaterialTheme.typography.bodySmall, color = Color(0xFF475569))
                            }
                        }
                    }
                }

                // Cut-out sticker deck (optional naming & category)
                Text(
                    "$includedCount die-cut ${if (includedCount == 1) "save" else "saves"} ready (names optional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(cutouts, key = { it.id }) { cutout ->
                        CutoutSaveCard(
                            cutout = cutout,
                            suggestions = pastDishNames.take(4),
                            onToggleInclude = { onToggleCutout(cutout.id) },
                            onUpdate = onUpdateCutout
                        )
                    }
                }

                OutlinedTextField(
                    value = momentNote,
                    onValueChange = onNoteChange,
                    label = { Text("Note about the night (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }

            // Primary zero-friction Keep button
            Surface(shadowElevation = 6.dp, color = Color.White) {
                Button(
                    enabled = includedCount > 0 && !saving && !processing,
                    onClick = onKeep,
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltAccent),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(54.dp)
                ) {
                    Text(
                        if (saving) "Keeping…" else "Keep $includedCount ${if (includedCount == 1) "save" else "saves"}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun CutoutSaveCard(
    cutout: DetectedCutout,
    suggestions: List<String>,
    onToggleInclude: () -> Unit,
    onUpdate: (DetectedCutout) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (cutout.included) Color.White else Color(0xFFF1F5F9)
        ),
        border = BorderStroke(1.dp, if (cutout.included) CobaltAccent.copy(alpha = 0.25f) else Color(0xFFCBD5E1)),
        modifier = Modifier.width(176.dp)
    ) {
        Column(
            Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
                Image(
                    bitmap = cutout.thumbnail.asImageBitmap(),
                    contentDescription = cutout.name.ifBlank { "Dish cutout" },
                    modifier = Modifier.size(104.dp)
                )
                IconButton(
                    onClick = onToggleInclude,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (cutout.included) Color(0x1A000000) else Color(0xFFEF4444))
                ) {
                    Icon(
                        if (cutout.included) Icons.Default.Close else Icons.Default.Refresh,
                        contentDescription = if (cutout.included) "Remove cutout" else "Restore cutout",
                        tint = if (cutout.included) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            OutlinedTextField(
                value = cutout.name,
                onValueChange = { onUpdate(cutout.copy(name = it)) },
                placeholder = { Text("other", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
            )

            // Quick category cycle chip (Food / Drink / Other)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val nextCategory = when (cutout.category) {
                    DishCategory.OTHER -> DishCategory.FOOD
                    DishCategory.FOOD -> DishCategory.DRINK
                    else -> DishCategory.OTHER
                }
                AssistChip(
                    onClick = { onUpdate(cutout.copy(category = nextCategory)) },
                    label = {
                        Text(
                            cutout.category.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
                if (cutout.name.isBlank() && suggestions.isNotEmpty()) {
                    TextButton(
                        onClick = { onUpdate(cutout.copy(name = suggestions.first())) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text(suggestions.first().take(10), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}
