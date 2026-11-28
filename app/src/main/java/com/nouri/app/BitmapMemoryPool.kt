package com.nouri.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

/**
 * Phase 10: Memory-safe LRU Bitmap Cache & downsampled thumbnail decoder.
 * Keeps Month Calendar, Save Wall, Pantry Jars, Share Studio 6s MP4 exports,
 * and 200-save Play Mode smooth at 60fps even with 1,000+ cutouts on older devices.
 */
object BitmapMemoryPool {
    private val cacheKb: Int = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxKb / 8).coerceIn(4 * 1024, 24 * 1024)
    }

    private val lru = object : LruCache<String, Bitmap>(cacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    /** Pure power-of-two sample size calculator for safe memory-bounded bitmap decoding. */
    fun computeInSampleSize(rawWidth: Int, rawHeight: Int, maxDim: Int): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxDim <= 0) return 1
        var sample = 1
        while ((rawWidth / sample) > maxDim * 2 || (rawHeight / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    /** Decodes a bitmap file downsampled to roughly `maxDim` without loading full-res into heap. */
    fun decodeDownsampled(file: File, maxDim: Int): Bitmap? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    /** Returns a cached downsampled bitmap or decodes and caches it safely. */
    fun getOrDecode(file: File, maxDim: Int): Bitmap? {
        val key = "${file.absolutePath}@${file.lastModified()}@$maxDim"
        lru.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        return decodeDownsampled(file, maxDim)?.also { bmp ->
            lru.put(key, bmp)
        }
    }

    fun clear() {
        lru.evictAll()
    }
}
