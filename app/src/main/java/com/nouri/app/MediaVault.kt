package com.nouri.app

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

enum class MediaBucket(val folder: String) {
    TABLES("tables"),
    CUTOUTS("cutouts"),
    THUMBS("thumbs"),
    STAMPS("stamps"),
    STUDIO("studio"),
    GIFS("gifs")
}

/**
 * App-private durable media store under `filesDir/media/`.
 * All stored relative paths are validated against canonical root boundaries to prevent
 * path traversal, and writes happen atomically via a temporary sibling file.
 */
class MediaVault(private val rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "media"))

    val root: File
        get() = rootDir.canonicalFile

    fun bucketDir(bucket: MediaBucket): File {
        val dir = File(root, bucket.folder)
        if (!dir.exists()) check(dir.mkdirs() || dir.exists()) { "Could not create media bucket ${bucket.folder}." }
        return dir.canonicalFile
    }

    /**
     * Resolves a stored relative path (e.g. "cutouts/abc.webp") safely within [root].
     * Returns null if the path is blank, absolute, or escapes the vault boundary.
     */
    fun resolve(relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        val normalized = relativePath.replace('\\', '/').trimStart()
        if (normalized.startsWith("/") || normalized.contains("..")) return null
        val candidate = File(root, normalized).canonicalFile
        val rootPath = root.path
        if (!candidate.path.startsWith(rootPath + File.separator)) return null
        return candidate
    }

    /** Writes raw bytes atomically into [bucket] and returns the relative vault path. */
    fun saveBytes(bucket: MediaBucket, bytes: ByteArray, extension: String = "webp", id: String = UUID.randomUUID().toString()): String {
        val cleanExt = extension.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "webp" }
        val cleanId = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { UUID.randomUUID().toString() }
        val dir = bucketDir(bucket)
        val target = File(dir, "$cleanId.$cleanExt").canonicalFile
        check(target.parentFile == dir) { "Invalid media file target." }
        val tmp = File(dir, ".$cleanId.$cleanExt.tmp")
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        return "${bucket.folder}/${target.name}"
    }

    /** Encodes a Bitmap as WebP (preserving alpha for cutouts) and stores it atomically. */
    fun saveBitmap(
        bucket: MediaBucket,
        bitmap: Bitmap,
        lossless: Boolean = bucket == MediaBucket.CUTOUTS,
        quality: Int = 86,
        id: String = UUID.randomUUID().toString()
    ): String {
        val out = ByteArrayOutputStream()
        val format = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lossless -> Bitmap.CompressFormat.WEBP_LOSSLESS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        }
        val effectiveQuality = if (lossless) 100 else quality.coerceIn(1, 100)
        check(bitmap.compress(format, effectiveQuality, out)) { "Failed to encode WebP image." }
        return saveBytes(bucket, out.toByteArray(), extension = "webp", id = id)
    }

    fun delete(relativePath: String?): Boolean {
        val file = resolve(relativePath) ?: return false
        return !file.exists() || file.delete()
    }

    /**
     * Deletes any unreferenced files in the vault while preserving [referencedRelativePaths]
     * and files newer than [gracePeriodMs] (in-flight writes).
     */
    fun pruneOrphans(
        referencedRelativePaths: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
        gracePeriodMs: Long = 60L * 60 * 1000
    ): Int {
        if (!root.exists()) return 0
        val keepFiles = referencedRelativePaths.mapNotNull { resolve(it) }.toSet()
        var removed = 0
        MediaBucket.entries.forEach { bucket ->
            val dir = File(root, bucket.folder)
            if (!dir.exists() || !dir.isDirectory) return@forEach
            val canonicalDir = dir.canonicalFile
            canonicalDir.listFiles()?.forEach { file ->
                val canonical = file.canonicalFile
                if (canonical.parentFile != canonicalDir || !canonical.isFile) return@forEach
                if (canonical in keepFiles) return@forEach
                val modified = canonical.lastModified()
                val oldEnough = gracePeriodMs <= 0L || (modified > 0L && nowMs >= modified && nowMs - modified >= gracePeriodMs)
                if (oldEnough && canonical.delete()) {
                    removed++
                }
            }
        }
        return removed
    }

    fun listRelativePaths(): Set<String> {
        if (!root.exists()) return emptySet()
        val paths = mutableSetOf<String>()
        MediaBucket.entries.forEach { bucket ->
            val dir = File(root, bucket.folder)
            if (!dir.exists() || !dir.isDirectory) return@forEach
            val canonicalDir = dir.canonicalFile
            canonicalDir.listFiles()?.forEach { file ->
                val canonical = file.canonicalFile
                if (canonical.parentFile == canonicalDir && canonical.isFile && !canonical.name.startsWith(".")) {
                    paths += "${bucket.folder}/${canonical.name}"
                }
            }
        }
        return paths
    }

    fun eraseAll(): Boolean {
        if (!root.exists()) return true
        return root.deleteRecursively() && !root.exists()
    }
}
