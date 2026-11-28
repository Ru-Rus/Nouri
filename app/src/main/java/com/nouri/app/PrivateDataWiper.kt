package com.nouri.app

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import java.io.File

/**
 * Removes every private artifact that lives outside Room/MediaVault so that
 * "Delete all local data" really leaves nothing readable behind (audit finding H-1).
 */
object PrivateDataWiper {
    const val LOCAL_BACKUP_DIR = "backups"

    /** Pure file-system part, unit-testable on the JVM. */
    fun deleteLocalBackups(filesDir: File): Boolean {
        val dir = File(filesDir, LOCAL_BACKUP_DIR)
        return !dir.exists() || dir.deleteRecursively()
    }

    /** Returns true when every step succeeded. */
    fun wipeAuxiliaryData(context: Context): Boolean {
        val app = context.applicationContext
        var ok = true
        // 1. Stop the automatic daily backup first so it cannot recreate an archive mid-wipe.
        ok = runCatching { DailyBackupScheduler.setDailyBackupEnabled(app, false) }.isSuccess && ok
        // 2. Revoke the persisted Google Drive (SAF) write grant.
        ok = runCatching {
            app.contentResolver.persistedUriPermissions.forEach { perm ->
                val flags = (if (perm.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                    (if (perm.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                app.contentResolver.releasePersistableUriPermission(perm.uri, flags)
            }
        }.isSuccess && ok
        // 3. Local plaintext backup archives and location-revealing map tiles.
        ok = deleteLocalBackups(app.filesDir) && ok
        ok = OsmTileCache.clear(app) && ok
        // 4. BYOK API keys (ciphertext + Keystore wrapping key) and the home-screen widget snapshot.
        ok = runCatching { SecureKeyVault.eraseAll(app) }.isSuccess && ok
        ok = runCatching { WidgetStore.clearAll(app) }.isSuccess && ok
        app.getSharedPreferences("backup_status", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        return ok
    }
}
