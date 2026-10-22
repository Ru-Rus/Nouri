@file:OptIn(androidx.health.connect.client.feature.ExperimentalPersonalHealthRecordApi::class)
package com.nouri.app

import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.health.connect.client.permission.HealthPermission
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class HealthAndBarcodeTest {
    @Test fun bundledScannerDecodesRealEanWithoutDownloadingScannerModule() {
        val code = "4006381333931"
        val bits = MultiFormatWriter().encode(code, BarcodeFormat.EAN_13, 800, 400)
        val pixels = IntArray(bits.width * bits.height) { index -> if (bits[index % bits.width, index / bits.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
        val bitmap = Bitmap.createBitmap(pixels, bits.width, bits.height, Bitmap.Config.ARGB_8888)
        val scanner = BarcodeScanning.getClient()
        try {
            val result = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)), 30, TimeUnit.SECONDS)
            assertTrue(result.any { it.rawValue == code })
        } finally { scanner.close(); bitmap.recycle() }
    }
    @Test fun everySupportedRecordAndMedicalCategoryHasManifestReadPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val declared = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        healthTypes.forEach { assertTrue("Missing ${it.healthLabel()}", HealthPermission.getReadPermission(it) in declared) }
        medicalPermissions.forEach { assertTrue("Missing $it", it in declared) }
        assertTrue(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in declared)
        assertFalse(declared.any { it.startsWith("android.permission.health.WRITE_") })
    }
    @Test fun healthAvailabilityAndDeniedAccessAreSafe() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val health = HealthData(context)
        val status = health.status
        assertTrue(status in 1..3)
        if (status == androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) {
            assertTrue(health.permissions().isNotEmpty())
            val grants = health.granted()
            assertFalse(grants.any { it.startsWith("android.permission.health.WRITE_") })
            val summary = health.summary(java.time.LocalDate.now())
            if (HealthPermission.getReadPermission(androidx.health.connect.client.records.NutritionRecord::class) !in grants) assertNull(summary.nutrition)
            android.util.Log.i("NouriHealthCheck", "available=true; medicalSupported=${health.feature(androidx.health.connect.client.HealthConnectFeatures.FEATURE_PERSONAL_HEALTH_RECORD)}; historySupported=${health.feature(androidx.health.connect.client.HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)}; readPermissions=${grants.size}")
        }
    }
}
