package com.nouri.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class NormPoint(val x: Float, val y: Float)

data class NormBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float = 1.0f,
    val suggestedCategory: String = DishCategory.OTHER
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

enum class CutoutShape(val label: String) {
    CIRCLE("Circle"),
    OVAL("Oval"),
    ROUNDED_SQUARE("Rounded")
}

data class DetectedCutout(
    val id: String,
    val bitmap: Bitmap,
    val thumbnail: Bitmap,
    val box: NormBox,
    val category: String = box.suggestedCategory,
    val name: String = "",
    val included: Boolean = true,
    val sourcePhotoIndex: Int = 0
)

/**
 * Pure Kotlin geometry, NMS deduplication, foreground alpha masking, lasso polygon rasterization,
 * shape masks, and die-cut sticker border dilation — 100% JVM unit-testable.
 */
object CutoutMath {

    fun iou(a: NormBox, b: NormBox): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interArea = (interRight - interLeft).coerceAtLeast(0f) * (interBottom - interTop).coerceAtLeast(0f)
        if (interArea <= 0f) return 0f
        val union = a.area + b.area - interArea
        return if (union <= 0f) 0f else interArea / union
    }

    /** Deduplicates overlapping boxes while dropping tiny noise boxes and full-frame boxes. */
    fun filterAndDeduplicateBoxes(
        boxes: List<NormBox>,
        iouThreshold: Float = 0.55f,
        minArea: Float = 0.015f,
        maxArea: Float = 0.92f,
        maxCount: Int = 8
    ): List<NormBox> {
        val valid = boxes
            .map { b ->
                b.copy(
                    left = b.left.coerceIn(0f, 1f),
                    top = b.top.coerceIn(0f, 1f),
                    right = b.right.coerceIn(0f, 1f),
                    bottom = b.bottom.coerceIn(0f, 1f)
                )
            }
            .filter { it.area in minArea..maxArea && it.width >= 0.08f && it.height >= 0.08f }
            .sortedByDescending { it.confidence * it.area }

        val kept = mutableListOf<NormBox>()
        for (candidate in valid) {
            if (kept.size >= maxCount) break
            if (kept.none { iou(it, candidate) >= iouThreshold }) {
                kept += candidate
            }
        }
        return kept
    }

    /** Ray-casting point-in-polygon check for freehand lasso cutouts. */
    fun pointInPolygon(x: Float, y: Float, polygon: List<NormPoint>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].x
            val yi = polygon[i].y
            val xj = polygon[j].x
            val yj = polygon[j].y
            val intersects = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Computes a foreground alpha mask (0..255 per pixel) for a cropped dish region:
     * 1. Samples perimeter pixels to estimate the table/surface background RGB.
     * 2. Flood-fills outward-connected background-like pixels from the crop border.
     * 3. Protects the inner dish core with a soft elliptical prior so dark sauces/coffee inside a plate stay solid.
     * 4. Feathers the contour slightly for crisp anti-aliased die-cut edges.
     */
    fun computeForegroundAlphaMask(pixels: IntArray, width: Int, height: Int): ByteArray {
        val count = width * height
        if (count == 0) return ByteArray(0)

        var bgR = 0L
        var bgG = 0L
        var bgB = 0L
        var borderCount = 0
        for (x in 0 until width) {
            val top = pixels[x]
            val bottom = pixels[(height - 1) * width + x]
            bgR += ((top ushr 16) and 0xFF) + ((bottom ushr 16) and 0xFF)
            bgG += ((top ushr 8) and 0xFF) + ((bottom ushr 8) and 0xFF)
            bgB += (top and 0xFF) + (bottom and 0xFF)
            borderCount += 2
        }
        for (y in 1 until height - 1) {
            val left = pixels[y * width]
            val right = pixels[y * width + (width - 1)]
            bgR += ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)
            bgG += ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)
            bgB += (left and 0xFF) + (right and 0xFF)
            borderCount += 2
        }
        val meanR = (bgR / max(1, borderCount)).toInt()
        val meanG = (bgG / max(1, borderCount)).toInt()
        val meanB = (bgB / max(1, borderCount)).toInt()

        // Measure border variance to adapt threshold to wood grain vs clean white tablecloths.
        var varSum = 0.0
        for (x in 0 until width) {
            val p = pixels[x]
            val dr = ((p ushr 16) and 0xFF) - meanR
            val dg = ((p ushr 8) and 0xFF) - meanG
            val db = (p and 0xFF) - meanB
            varSum += sqrt((dr * dr + dg * dg + db * db).toDouble())
        }
        val borderSpread = (varSum / max(1, width)).coerceIn(14.0, 58.0)
        val threshold = (borderSpread * 1.45 + 18.0).coerceIn(32.0, 96.0)

        val isBackground = BooleanArray(count)
        val queue = IntArray(count)
        var head = 0
        var tail = 0

        val cx = width * 0.5f
        val cy = height * 0.5f
        val rx = max(1f, width * 0.44f)
        val ry = max(1f, height * 0.44f)

        fun tryEnqueue(idx: Int) {
            if (isBackground[idx]) return
            val x = idx % width
            val y = idx / width
            val nx = (x - cx) / rx
            val ny = (y - cy) / ry
            val normDist = nx * nx + ny * ny
            // Never flood-fill into the central dish core (< 0.42 radius squared)
            if (normDist < 0.42f) return
            val p = pixels[idx]
            val dr = ((p ushr 16) and 0xFF) - meanR
            val dg = ((p ushr 8) and 0xFF) - meanG
            val db = (p and 0xFF) - meanB
            val colorDist = sqrt((dr * dr + dg * dg + db * db).toDouble())
            val effectiveThreshold = if (normDist > 1.05f) threshold * 1.35 else threshold
            if (colorDist <= effectiveThreshold || normDist > 1.25f) {
                isBackground[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until width) {
            tryEnqueue(x)
            tryEnqueue((height - 1) * width + x)
        }
        for (y in 1 until height - 1) {
            tryEnqueue(y * width)
            tryEnqueue(y * width + (width - 1))
        }

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % width
            val y = idx / width
            if (x > 0) tryEnqueue(idx - 1)
            if (x < width - 1) tryEnqueue(idx + 1)
            if (y > 0) tryEnqueue(idx - width)
            if (y < height - 1) tryEnqueue(idx + width)
        }

        // Fallback safety: if foreground shrank below 12% of crop (e.g. white plate on white cloth),
        // fall back to a clean soft elliptical cutout so the dish is never lost.
        val fgCount = isBackground.count { !it }
        val rawAlpha = IntArray(count)
        if (fgCount < count * 0.12) {
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val nx = (x - cx) / max(1f, width * 0.47f)
                    val ny = (y - cy) / max(1f, height * 0.47f)
                    val d = hypot(nx, ny)
                    rawAlpha[y * width + x] = when {
                        d <= 0.94f -> 255
                        d >= 1.02f -> 0
                        else -> (((1.02f - d) / 0.08f) * 255f).roundToInt().coerceIn(0, 255)
                    }
                }
            }
        } else {
            for (i in 0 until count) {
                rawAlpha[i] = if (isBackground[i]) 0 else 255
            }
        }

        // Single 3x3 box feather pass for smooth anti-aliased edges
        val out = ByteArray(count)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                var n = 0
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy !in 0 until height) continue
                    val row = yy * width
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx !in 0 until width) continue
                        sum += rawAlpha[row + xx]
                        n++
                    }
                }
                out[y * width + x] = (sum / max(1, n)).coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** Generates an alpha mask for Circle, Oval, or Rounded Square manual cutouts. */
    fun computeShapeAlphaMask(width: Int, height: Int, shape: CutoutShape): ByteArray {
        val out = ByteArray(width * height)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val rx = max(1f, width * 0.48f)
        val ry = max(1f, height * 0.48f)
        val minR = min(rx, ry)
        val cornerRadius = minR * 0.32f

        for (y in 0 until height) {
            for (x in 0 until width) {
                val alpha = when (shape) {
                    CutoutShape.CIRCLE -> {
                        val d = hypot(x - cx, y - cy) / minR
                        if (d <= 0.97f) 255 else if (d >= 1.02f) 0 else (((1.02f - d) / 0.05f) * 255f).roundToInt()
                    }
                    CutoutShape.OVAL -> {
                        val d = hypot((x - cx) / rx, (y - cy) / ry)
                        if (d <= 0.97f) 255 else if (d >= 1.02f) 0 else (((1.02f - d) / 0.05f) * 255f).roundToInt()
                    }
                    CutoutShape.ROUNDED_SQUARE -> {
                        val qx = abs(x - cx) - (rx - cornerRadius)
                        val qy = abs(y - cy) - (ry - cornerRadius)
                        val dist = hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - cornerRadius
                        when {
                            dist <= -1.5f -> 255
                            dist >= 1.5f -> 0
                            else -> (((1.5f - dist) / 3f) * 255f).roundToInt()
                        }
                    }
                }
                out[y * width + x] = alpha.coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /**
     * Dilates a binary/feathered alpha silhouette by [radiusPx] to produce PlateDiary's
     * iconic white die-cut paper sticker border around the cutout.
     */
    fun dilateAlphaForDieCutBorder(alpha: ByteArray, width: Int, height: Int, radiusPx: Int): ByteArray {
        val r = radiusPx.coerceIn(1, 16)
        val rSq = r * r
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var maxA = 0
                val yStart = max(0, y - r)
                val yEnd = min(height - 1, y + r)
                val xStart = max(0, x - r)
                val xEnd = min(width - 1, x + r)
                for (yy in yStart..yEnd) {
                    val dy = yy - y
                    val dySq = dy * dy
                    val row = yy * width
                    for (xx in xStart..xEnd) {
                        val dx = xx - x
                        if (dx * dx + dySq <= rSq) {
                            val a = alpha[row + xx].toInt() and 0xFF
                            if (a > maxA) {
                                maxA = a
                                if (maxA == 255) break
                            }
                        }
                    }
                    if (maxA == 255) break
                }
                out[y * width + x] = maxA.toByte()
            }
        }
        return out
    }

    /** Maps an ML Kit object label to PlateDiary's Food / Drink / Other category (defaulting to Other). */
    fun inferCategoryFromLabel(label: String?): String {
        val lower = label?.lowercase().orEmpty()
        return when {
            "drink" in lower || "beverage" in lower || "cup" in lower || "coffee" in lower || "glass" in lower || "bottle" in lower -> DishCategory.DRINK
            "food" in lower || "dish" in lower || "meal" in lower || "plate" in lower || "bowl" in lower -> DishCategory.FOOD
            else -> DishCategory.OTHER
        }
    }
}

/**
 * On-device offline multi-dish detector and die-cut sticker cutter.
 * Uses bundled ML Kit Object Detection (no network or model download required)
 * plus foreground contour alpha masking and manual tap/lasso/shape tools.
 */
object DishCutoutEngine {

    private const val MAX_CUTOUT_SIDE = 540
    private const val THUMB_SIDE = 220

    suspend fun detectAndCutTable(
        tableBitmap: Bitmap,
        sourcePhotoIndex: Int = 0
    ): List<DetectedCutout> = withContext(Dispatchers.Default) {
        val rawBoxes = detectObjectBoxes(tableBitmap)
        val filtered = CutoutMath.filterAndDeduplicateBoxes(rawBoxes)
        val boxesToCut = if (filtered.isNotEmpty()) {
            filtered
        } else {
            // Single-plate / macro fallback: lift the central foreground dish automatically
            listOf(NormBox(0.12f, 0.12f, 0.88f, 0.88f, confidence = 0.8f, suggestedCategory = DishCategory.FOOD))
        }
        boxesToCut.mapIndexed { idx, box ->
            cutRegionWithForegroundMask(
                tableBitmap = tableBitmap,
                box = box,
                id = "cut_${sourcePhotoIndex}_${idx}_${System.nanoTime()}",
                sourcePhotoIndex = sourcePhotoIndex
            )
        }
    }

    /** Manual tool 1: Tap anywhere on the table photo to lift a missed dish around (normX, normY). */
    suspend fun cutAtPoint(
        tableBitmap: Bitmap,
        normX: Float,
        normY: Float,
        radiusFraction: Float = 0.19f,
        sourcePhotoIndex: Int = 0
    ): DetectedCutout = withContext(Dispatchers.Default) {
        val cx = normX.coerceIn(0.05f, 0.95f)
        val cy = normY.coerceIn(0.05f, 0.95f)
        val box = NormBox(
            left = (cx - radiusFraction).coerceIn(0f, 0.85f),
            top = (cy - radiusFraction).coerceIn(0f, 0.85f),
            right = (cx + radiusFraction).coerceIn(0.15f, 1f),
            bottom = (cy + radiusFraction).coerceIn(0.15f, 1f),
            confidence = 1.0f,
            suggestedCategory = DishCategory.OTHER
        )
        cutRegionWithForegroundMask(
            tableBitmap = tableBitmap,
            box = box,
            id = "tap_${sourcePhotoIndex}_${System.nanoTime()}",
            sourcePhotoIndex = sourcePhotoIndex
        )
    }

    /** Manual tool 2: Freehand lasso polygon cutout. */
    suspend fun cutByLasso(
        tableBitmap: Bitmap,
        polygon: List<NormPoint>,
        sourcePhotoIndex: Int = 0
    ): DetectedCutout? = withContext(Dispatchers.Default) {
        if (polygon.size < 3) return@withContext null
        val minX = polygon.minOf { it.x }.coerceIn(0f, 1f)
        val maxX = polygon.maxOf { it.x }.coerceIn(0f, 1f)
        val minY = polygon.minOf { it.y }.coerceIn(0f, 1f)
        val maxY = polygon.maxOf { it.y }.coerceIn(0f, 1f)
        if (maxX - minX < 0.04f || maxY - minY < 0.04f) return@withContext null

        val box = NormBox(minX, minY, maxX, maxY, confidence = 1f, suggestedCategory = DishCategory.OTHER)
        val crop = cropAndScale(tableBitmap, box, MAX_CUTOUT_SIDE)
        val w = crop.width
        val h = crop.height
        val localPoly = polygon.map { pt ->
            NormPoint(
                x = ((pt.x - minX) / max(1e-4f, maxX - minX)) * w,
                y = ((pt.y - minY) / max(1e-4f, maxY - minY)) * h
            )
        }
        val mask = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (CutoutMath.pointInPolygon(x.toFloat(), y.toFloat(), localPoly)) {
                    mask[y * w + x] = 255.toByte()
                }
            }
        }
        val sticker = renderDieCutSticker(crop, mask)
        crop.recycle()
        DetectedCutout(
            id = "lasso_${sourcePhotoIndex}_${System.nanoTime()}",
            bitmap = sticker,
            thumbnail = makeThumbnail(sticker),
            box = box,
            category = DishCategory.OTHER,
            sourcePhotoIndex = sourcePhotoIndex
        )
    }

    /** Manual tool 3: Shape cutout (Circle, Oval, or Rounded Square). */
    suspend fun cutByShape(
        tableBitmap: Bitmap,
        shape: CutoutShape,
        centerX: Float,
        centerY: Float,
        radiusX: Float = 0.20f,
        radiusY: Float = if (shape == CutoutShape.OVAL) 0.15f else 0.20f,
        sourcePhotoIndex: Int = 0
    ): DetectedCutout = withContext(Dispatchers.Default) {
        val cx = centerX.coerceIn(0.08f, 0.92f)
        val cy = centerY.coerceIn(0.08f, 0.92f)
        val box = NormBox(
            left = (cx - radiusX).coerceIn(0f, 0.85f),
            top = (cy - radiusY).coerceIn(0f, 0.85f),
            right = (cx + radiusX).coerceIn(0.15f, 1f),
            bottom = (cy + radiusY).coerceIn(0.15f, 1f),
            confidence = 1f,
            suggestedCategory = DishCategory.OTHER
        )
        val crop = cropAndScale(tableBitmap, box, MAX_CUTOUT_SIDE)
        val mask = CutoutMath.computeShapeAlphaMask(crop.width, crop.height, shape)
        val sticker = renderDieCutSticker(crop, mask)
        crop.recycle()
        DetectedCutout(
            id = "shape_${sourcePhotoIndex}_${System.nanoTime()}",
            bitmap = sticker,
            thumbnail = makeThumbnail(sticker),
            box = box,
            category = DishCategory.OTHER,
            sourcePhotoIndex = sourcePhotoIndex
        )
    }

    private suspend fun detectObjectBoxes(bitmap: Bitmap): List<NormBox> {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        val detector = ObjectDetection.getClient(options)
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        return try {
            val detected: List<DetectedObject> = suspendCancellableCoroutine { cont ->
                detector.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { list -> if (cont.isActive) cont.resume(list) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
            }
            detected.map { obj ->
                val r: Rect = obj.boundingBox
                val bestLabel = obj.labels.maxByOrNull { it.confidence }
                NormBox(
                    left = (r.left / w).coerceIn(0f, 1f),
                    top = (r.top / h).coerceIn(0f, 1f),
                    right = (r.right / w).coerceIn(0f, 1f),
                    bottom = (r.bottom / h).coerceIn(0f, 1f),
                    confidence = bestLabel?.confidence ?: 0.75f,
                    suggestedCategory = CutoutMath.inferCategoryFromLabel(bestLabel?.text)
                )
            }
        } finally {
            detector.close()
        }
    }

    private fun cutRegionWithForegroundMask(
        tableBitmap: Bitmap,
        box: NormBox,
        id: String,
        sourcePhotoIndex: Int
    ): DetectedCutout {
        val crop = cropAndScale(tableBitmap, box, MAX_CUTOUT_SIDE)
        val pixels = IntArray(crop.width * crop.height)
        crop.getPixels(pixels, 0, crop.width, 0, 0, crop.width, crop.height)
        val alphaMask = CutoutMath.computeForegroundAlphaMask(pixels, crop.width, crop.height)
        val sticker = renderDieCutSticker(crop, alphaMask)
        crop.recycle()
        return DetectedCutout(
            id = id,
            bitmap = sticker,
            thumbnail = makeThumbnail(sticker),
            box = box,
            category = box.suggestedCategory,
            sourcePhotoIndex = sourcePhotoIndex
        )
    }

    private fun cropAndScale(source: Bitmap, box: NormBox, maxSide: Int): Bitmap {
        val left = (box.left * source.width).roundToInt().coerceIn(0, max(0, source.width - 2))
        val top = (box.top * source.height).roundToInt().coerceIn(0, max(0, source.height - 2))
        val right = (box.right * source.width).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (box.bottom * source.height).roundToInt().coerceIn(top + 1, source.height)
        val rawCrop = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
        val largest = max(rawCrop.width, rawCrop.height)
        if (largest <= maxSide) return rawCrop
        val scale = maxSide.toFloat() / largest.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            rawCrop,
            max(1, (rawCrop.width * scale).roundToInt()),
            max(1, (rawCrop.height * scale).roundToInt()),
            true
        )
        if (scaled !== rawCrop) rawCrop.recycle()
        return scaled
    }

    /** Composites the foreground alpha cutout onto a crisp white die-cut sticker outline with soft drop shadow. */
    internal fun renderDieCutSticker(
        crop: Bitmap,
        alphaMask: ByteArray,
        borderWidthPx: Int = max(6, min(crop.width, crop.height) / 36),
        borderColor: Int = Color.WHITE
    ): Bitmap {
        val w = crop.width
        val h = crop.height
        val pad = borderWidthPx + 8
        val outW = w + pad * 2
        val outH = h + pad * 2

        val pixels = IntArray(w * h)
        crop.getPixels(pixels, 0, w, 0, 0, w, h)
        val maskedPixels = IntArray(w * h)
        for (i in pixels.indices) {
            val a = alphaMask[i].toInt() and 0xFF
            maskedPixels[i] = (a shl 24) or (pixels[i] and 0x00FFFFFF)
        }
        val fgBitmap = Bitmap.createBitmap(maskedPixels, w, h, Bitmap.Config.ARGB_8888)

        val dilated = CutoutMath.dilateAlphaForDieCutBorder(alphaMask, w, h, borderWidthPx)
        val borderPixels = IntArray(w * h)
        val shadowPixels = IntArray(w * h)
        val borderRgb = borderColor and 0x00FFFFFF
        for (i in dilated.indices) {
            val a = dilated[i].toInt() and 0xFF
            borderPixels[i] = (a shl 24) or borderRgb
            shadowPixels[i] = ((a / 5) shl 24) // subtle ~20% dark drop shadow
        }
        val borderBitmap = Bitmap.createBitmap(borderPixels, w, h, Bitmap.Config.ARGB_8888)
        val shadowBitmap = Bitmap.createBitmap(shadowPixels, w, h, Bitmap.Config.ARGB_8888)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(shadowBitmap, pad.toFloat(), (pad + 5).toFloat(), paint)
        canvas.drawBitmap(borderBitmap, pad.toFloat(), pad.toFloat(), paint)
        canvas.drawBitmap(fgBitmap, pad.toFloat(), pad.toFloat(), paint)

        fgBitmap.recycle()
        borderBitmap.recycle()
        shadowBitmap.recycle()
        return output
    }

    private fun makeThumbnail(sticker: Bitmap): Bitmap {
        val largest = max(sticker.width, sticker.height)
        if (largest <= THUMB_SIDE) return sticker.copy(Bitmap.Config.ARGB_8888, false)
        val scale = THUMB_SIDE.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            sticker,
            max(1, (sticker.width * scale).roundToInt()),
            max(1, (sticker.height * scale).roundToInt()),
            true
        )
    }
}
