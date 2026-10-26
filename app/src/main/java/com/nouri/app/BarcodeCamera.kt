package com.nouri.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
internal fun BarcodeCamera(onCode: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var error by remember { mutableStateOf<String?>(null) }
    val preview = remember { PreviewView(context) }
    val currentResult by rememberUpdatedState(onCode)
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Point the camera at the package barcode. Scanning works offline; product lookup needs internet.")
        if (granted) AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(300.dp))
        else {
            Text("Camera access is needed to scan. You can still type the barcode below.")
            TextButton(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        }
        if (granted && camera?.cameraInfo?.hasFlashUnit() == true) OutlinedButton(onClick = {
            val next = !torch
            val task = camera?.cameraControl?.enableTorch(next)
            task?.addListener({
                try { task.get(); torch = next }
                catch (_: Exception) { error = "Torch unavailable. Try brighter lighting or enter the code manually." }
            }, ContextCompat.getMainExecutor(context))
        }) { Text(if (torch) "Turn torch off" else "Turn torch on") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = close) { Text("Close camera") }
    }
    if (granted) DisposableEffect(owner) {
        val executor = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_ITF).build())
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var disposed = false
        var processing = false
        var found = false
        var provider: ProcessCameraProvider? = null
        var cameraPreview: Preview? = null
        analysis.setAnalyzer(executor) { proxy ->
            val media = proxy.image
            if (disposed || processing || found || media == null) proxy.close()
            else {
                processing = true
                scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                    .addOnSuccessListener { codes ->
                        if (!disposed && !found) codes.firstNotNullOfOrNull { it.rawValue?.takeIf { value -> value.matches(Regex("[0-9]{8}|[0-9]{12,14}")) } }?.let {
                            found = true
                            currentResult(it)
                        }
                    }
                    .addOnFailureListener { if (!disposed) error = "Could not read this frame. Hold the barcode steady or type its digits." }
                    .addOnCompleteListener { processing = false; proxy.close() }
            }
        }
        future.addListener({
            if (!disposed) try {
                provider = future.get()
                cameraPreview = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                camera = provider!!.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, analysis)
            } catch (_: Exception) { error = "Camera unavailable. Close other camera apps and retry, or type the barcode." }
        }, executor)
        onDispose {
            disposed = true
            camera?.cameraControl?.enableTorch(false)
            camera = null
            torch = false
            analysis.clearAnalyzer()
            cameraPreview?.let { provider?.unbind(it, analysis) }
            scanner.close()
        }
    }
}
