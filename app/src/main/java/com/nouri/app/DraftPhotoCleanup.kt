package com.nouri.app

import java.io.File
import java.net.URI

internal const val ORPHAN_PHOTO_RETENTION_MS = 24L * 60 * 60 * 1000

/** Only direct, canonical children of the app-owned directory can be cleanup candidates. */
internal fun draftPhotoReferences(directory: File, draft: CaptureDraft?, authority: String): Set<File> {
    val root = directory.canonicalFile
    fun child(file: File): File? = file.canonicalFile.takeIf { it.parentFile == root }
    val capture = draft?.capturePath?.let { child(File(it)) }
    val selected = draft?.photoUri?.let { value ->
        val uri = runCatching { URI(value) }.getOrNull()
        val path = uri?.path
        if (uri?.scheme == "content" && uri.authority == authority && path?.startsWith("/draft_photos/") == true) {
            val name = path.removePrefix("/draft_photos/")
            if (name.isNotEmpty() && '/' !in name && '\\' !in name) child(File(root, name)) else null
        } else null
    }
    return listOfNotNull(capture, selected).toSet()
}

/** Run after an atomic draft commit. Keep active photos indefinitely, including pending camera outputs. */
internal fun cleanupDraftPhotos(directory: File, previous: CaptureDraft?, current: CaptureDraft?, authority: String,
    now: Long = System.currentTimeMillis()): Int {
    val root = directory.canonicalFile
    val keep = draftPhotoReferences(root, current, authority)
    val replaced = draftPhotoReferences(root, previous, authority) - keep
    val files = if (root.exists()) checkNotNull(root.listFiles()) { "Private photos could not be listed." } else emptyArray()
    var removed = 0
    files.forEach { file ->
        val canonical = file.canonicalFile
        // Never follow a link outside the directory or recurse into subdirectories.
        if (canonical.parentFile != root || !file.isFile || canonical in keep) return@forEach
        val modified = file.lastModified()
        val abandoned = modified > 0 && now >= modified && now - modified >= ORPHAN_PHOTO_RETENTION_MS
        if (canonical in replaced || abandoned) {
            check(file.delete() || !file.exists()) { "A private draft photo could not be removed." }
            removed++
        }
    }
    return removed
}
