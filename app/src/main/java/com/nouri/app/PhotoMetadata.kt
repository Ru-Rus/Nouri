package com.nouri.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class PhotoMeta(
    val capturedAtMs: Long,
    val date: String,
    val mealType: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val orientation: Int = ExifInterface.ORIENTATION_NORMAL
)

object PhotoMetadata {

    private val exifFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** Parses standard EXIF DateTimeOriginal strings ("yyyy:MM:dd HH:mm:ss") into epoch millis. */
    fun parseExifDateTime(raw: String?, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            LocalDateTime.parse(raw.trim(), exifFormatter).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    /** Infers a sensible default meal label from local capture hour. */
    fun inferMealType(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val hour = Instant.ofEpochMilli(epochMs).atZone(zone).hour
        return when (hour) {
            in 5..10 -> "Breakfast"
            in 11..14 -> "Lunch"
            in 15..16 -> "Coffee"
            in 17..21 -> "Dinner"
            else -> "Drinks"
        }
    }

    fun dateString(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toString()

    fun buildMeta(
        exifDateTime: String?,
        latitude: Double?,
        longitude: Double?,
        orientation: Int = ExifInterface.ORIENTATION_NORMAL,
        fallbackNowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): PhotoMeta {
        val capturedAt = parseExifDateTime(exifDateTime, zone) ?: fallbackNowMs
        val validLatLon = latitude != null && longitude != null &&
            latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)
        return PhotoMeta(
            capturedAtMs = capturedAt,
            date = dateString(capturedAt, zone),
            mealType = inferMealType(capturedAt, zone),
            latitude = if (validLatLon) latitude else null,
            longitude = if (validLatLon) longitude else null,
            orientation = orientation
        )
    }

    /**
     * Reads EXIF timestamp, GPS (when ACCESS_MEDIA_LOCATION is granted on Android 10+),
     * and orientation from a gallery [Uri].
     */
    fun readFromUri(context: Context, uri: Uri, nowMs: Long = System.currentTimeMillis()): PhotoMeta {
        val targetUri = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
        } else uri

        val exif = runCatching {
            context.contentResolver.openInputStream(targetUri)?.use { ExifInterface(it) }
        }.getOrNull() ?: runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
        }.getOrNull()

        val dateStr = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif?.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
            ?: exif?.getAttribute(ExifInterface.TAG_DATETIME)
        val latLong = exif?.latLong
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        return buildMeta(
            exifDateTime = dateStr,
            latitude = latLong?.getOrNull(0),
            longitude = latLong?.getOrNull(1),
            orientation = orientation,
            fallbackNowMs = nowMs
        )
    }

    fun readFromFile(file: File, nowMs: Long = System.currentTimeMillis()): PhotoMeta {
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val dateStr = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif?.getAttribute(ExifInterface.TAG_DATETIME)
        val latLong = exif?.latLong
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL
        return buildMeta(
            exifDateTime = dateStr,
            latitude = latLong?.getOrNull(0),
            longitude = latLong?.getOrNull(1),
            orientation = orientation,
            fallbackNowMs = nowMs
        )
    }

    /** Decodes a Uri into a memory-safe, upright ARGB_8888 Bitmap bounded by [maxDimension]. */
    fun decodeUprightBitmap(context: Context, uri: Uri, orientation: Int, maxDimension: Int = 1440): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        return applyExifOrientation(raw, orientation, maxDimension)
    }

    fun decodeUprightFile(file: File, orientation: Int, maxDimension: Int = 1440): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        return applyExifOrientation(raw, orientation, maxDimension)
    }

    internal fun computeInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        val maxSide = maxOf(width, height)
        while (maxSide / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int, maxDimension: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide > maxDimension) {
            val scale = maxDimension.toFloat() / maxSide.toFloat()
            matrix.postScale(scale, scale)
        }
        if (matrix.isIdentity) return bitmap
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }
}
