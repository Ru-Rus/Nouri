package com.nouri.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

private suspend fun recognizeReceiptTextOffline(bitmap: Bitmap): String {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        }
    } finally {
        recognizer.close()
    }
}

/**
 * PlateDiary-faithful On-Device Receipt Scanner:
 * Reads paper receipts offline via CameraX + bundled ML Kit Text Recognition,
 * deletes the temporary receipt photo immediately after reading,
 * and matches extracted line items & prices to the dishes on the Moment table.
 */
@Composable
fun ReceiptScannerDialog(
    moment: MomentFull,
    vm: NouriViewModel,
    onDismiss: () -> Unit,
    onApplied: (String) -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }

    var scanningCamera by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var rawText by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedReceipt?>(null) }
    var currency by remember { mutableStateOf(moment.moment.currencyCode.ifBlank { "USD" }) }
    var servicePct by remember { mutableStateOf("0") }
    var taxPct by remember { mutableStateOf("0") }
    var tipPct by remember { mutableStateOf("0") }
    var lineAssignments by remember { mutableStateOf<Map<Int, Long?>>(emptyMap()) }
    var lineIncluded by remember { mutableStateOf<Set<Int>>(emptySet()) }

    fun ingestOcrText(text: String) {
        rawText = text
        val result = ReceiptParser.parse(text, fallbackCurrency = currency)
        parsed = result
        currency = result.currencyCode
        servicePct = if (result.servicePercent > 0.0) result.servicePercent.toString() else "0"
        taxPct = if (result.taxPercent > 0.0) result.taxPercent.toString() else "0"
        tipPct = if (result.tipPercent > 0.0) result.tipPercent.toString() else "0"
        val matched = ReceiptParser.matchLinesToDishes(result.items, moment.dishes.map { it.dish })
        lineAssignments = result.items.indices.associateWith { idx -> matched[idx] }
        lineIncluded = result.items.indices.toSet()
        errorMsg = if (result.items.isEmpty()) "No item prices found. Try brighter lighting or edit the text below." else null
    }

    val pickReceiptPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            errorMsg = null
            try {
                val text = withContext(Dispatchers.IO) {
                    val meta = PhotoMetadata.readFromUri(context, uri)
                    val bmp = PhotoMetadata.decodeUprightBitmap(context, uri, meta.orientation, maxDimension = 1600)
                        ?: return@withContext ""
                    try {
                        recognizeReceiptTextOffline(bmp)
                    } finally {
                        bmp.recycle()
                    }
                }
                ingestOcrText(text)
            } catch (_: Exception) {
                errorMsg = "Could not read receipt photo."
            } finally {
                busy = false
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close scanner") }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Receipt Scan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Read offline · photo deleted right after", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(48.dp))
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                if (scanningCamera && cameraGranted) {
                    val previewView = remember { PreviewView(context) }
                    var captureUseCase by remember { mutableStateOf<ImageCapture?>(null) }
                    DisposableEffect(owner) {
                        val executor = ContextCompat.getMainExecutor(context)
                        val future = ProcessCameraProvider.getInstance(context)
                        var provider: ProcessCameraProvider? = null
                        var disposed = false
                        future.addListener({
                            if (!disposed) {
                                runCatching {
                                    provider = future.get()
                                    val prev = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                                    val cap = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                                    provider!!.unbindAll()
                                    provider!!.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, prev, cap)
                                    captureUseCase = cap
                                }.onFailure {
                                    errorMsg = "Camera unavailable. Pick a receipt photo or paste text below."
                                    scanningCamera = false
                                }
                            }
                        }, executor)
                        onDispose {
                            disposed = true
                            captureUseCase = null
                            provider?.unbindAll()
                        }
                    }

                    Box(Modifier.fillMaxWidth().height(280.dp).background(Color.Black, RoundedCornerShape(16.dp))) {
                        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scanningCamera = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            enabled = !busy && captureUseCase != null,
                            onClick = {
                                val cap = captureUseCase ?: return@Button
                                busy = true
                                val tmp = File.createTempFile("receipt_tmp_", ".jpg", context.cacheDir)
                                cap.takePicture(
                                    ImageCapture.OutputFileOptions.Builder(tmp).build(),
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                            scope.launch {
                                                val text = withContext(Dispatchers.IO) {
                                                    try {
                                                        val meta = PhotoMetadata.readFromFile(tmp)
                                                        val bmp = PhotoMetadata.decodeUprightFile(tmp, meta.orientation, maxDimension = 1600)
                                                            ?: return@withContext ""
                                                        try {
                                                            recognizeReceiptTextOffline(bmp)
                                                        } finally {
                                                            bmp.recycle()
                                                        }
                                                    } finally {
                                                        // Privacy guarantee: receipt photo is deleted immediately after OCR
                                                        tmp.delete()
                                                    }
                                                }
                                                scanningCamera = false
                                                busy = false
                                                ingestOcrText(text)
                                            }
                                        }
                                        override fun onError(exception: ImageCaptureException) {
                                            tmp.delete()
                                            busy = false
                                            errorMsg = "Receipt capture failed. Try again."
                                        }
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Read receipt") }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (!cameraGranted) camPerm.launch(Manifest.permission.CAMERA)
                                scanningCamera = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan camera")
                        }
                        OutlinedButton(
                            onClick = { pickReceiptPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("From photo")
                        }
                    }
                }

                // Editable raw OCR / paste fallback
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Receipt text (auto-filled by OCR or paste)") },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )
                if (rawText.isNotBlank()) {
                    OutlinedButton(onClick = { ingestOcrText(rawText) }) { Text("Parse receipt text") }
                }

                // Parsed line items & dish matching
                parsed?.let { p ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.uppercase().take(4) },
                            label = { Text("Currency") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = servicePct,
                            onValueChange = { servicePct = it },
                            label = { Text("Svc %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = taxPct,
                            onValueChange = { taxPct = it },
                            label = { Text("Tax %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = tipPct,
                            onValueChange = { tipPct = it },
                            label = { Text("Tip %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text("Extracted lines (${p.items.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    p.items.forEachIndexed { idx, line ->
                        val checked = idx in lineIncluded
                        val assignedDishId = lineAssignments[idx]
                        val assignedDish = moment.dishes.firstOrNull { it.dish.id == assignedDishId }?.dish
                        var menuOpen by remember(idx) { mutableStateOf(false) }

                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            lineIncluded = if (isChecked) lineIncluded + idx else lineIncluded - idx
                                        }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            if (line.quantity > 1) "${line.quantity}× ${line.name}" else line.name,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            CurrencyFormat.formatMinor(line.priceMinorUnits, currency),
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Box {
                                        AssistChip(
                                            onClick = { menuOpen = true },
                                            label = { Text(assignedDish?.name?.ifBlank { "Dish #${assignedDish.id}" } ?: "+ New save") }
                                        )
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            DropdownMenuItem(
                                                text = { Text("+ Add as new save") },
                                                onClick = { lineAssignments = lineAssignments + (idx to null); menuOpen = false }
                                            )
                                            moment.dishes.forEach { d ->
                                                DropdownMenuItem(
                                                    text = { Text(d.dish.name.ifBlank { "${d.dish.category.lowercase()} save #${d.dish.id}" }) },
                                                    onClick = { lineAssignments = lineAssignments + (idx to d.dish.id); menuOpen = false }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // Apply to Moment CTA
            val activeLines = parsed?.items?.filterIndexed { idx, _ -> idx in lineIncluded }.orEmpty()
            Surface(shadowElevation = 6.dp) {
                Button(
                    enabled = activeLines.isNotEmpty() && !busy,
                    onClick = {
                        val p = parsed ?: return@Button
                        val cleanCur = currency.trim().uppercase().ifBlank { "USD" }
                        val updates = mutableListOf<DishSaveEntity>()
                        val additions = mutableListOf<DishSaveEntity>()
                        val updatedDishIds = mutableSetOf<Long>()

                        p.items.forEachIndexed { idx, line ->
                            if (idx !in lineIncluded) return@forEachIndexed
                            val targetId = lineAssignments[idx]
                            val existing = targetId?.let { id -> moment.dishes.firstOrNull { it.dish.id == id }?.dish }
                            if (existing != null && existing.id !in updatedDishIds) {
                                updatedDishIds += existing.id
                                updates += existing.copy(
                                    name = existing.name.ifBlank { line.name },
                                    priceMinorUnits = line.priceMinorUnits,
                                    currencyCode = cleanCur
                                )
                            } else {
                                additions += DishSaveEntity(
                                    momentId = moment.moment.id,
                                    category = DishCategory.FOOD,
                                    name = line.name,
                                    priceMinorUnits = line.priceMinorUnits,
                                    currencyCode = cleanCur
                                )
                            }
                        }
                        val bill = MomentBillEntity(
                            momentId = moment.moment.id,
                            currencyCode = cleanCur,
                            servicePercent = servicePct.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: 0.0,
                            taxPercent = taxPct.toDoubleOrNull()?.coerceIn(0.0, 40.0) ?: 0.0,
                            tipPercent = tipPct.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: 0.0,
                            calculationOrder = moment.bill?.calculationOrder ?: BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP
                        )
                        vm.applyReceiptPrices(moment.moment, cleanCur, updates, additions, bill) {
                            onApplied("Applied ${activeLines.size} receipt prices ($cleanCur)")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text("Apply ${activeLines.size} receipt prices")
                }
            }
        }
    }
}
