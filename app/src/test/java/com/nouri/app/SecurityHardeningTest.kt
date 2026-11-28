package com.nouri.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** Regression tests for the security-audit fixes (H-1, M-2, M-3, L-5). */
class SecurityHardeningTest {

    @Test
    fun boundedReadReturnsBodyWithinLimit() {
        val body = ByteArray(10_000) { (it % 251).toByte() }
        assertArrayEquals(body, NetIo.readBoundedBytes(ByteArrayInputStream(body), 10_000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundedReadRejectsOversizedBody() {
        NetIo.readBoundedBytes(ByteArrayInputStream(ByteArray(10_001)), 10_000)
    }

    @Test
    fun aiAndTileCapsAreSane() {
        assertTrue(NetIo.MAX_AI_RESPONSE_BYTES in 1..(8 * 1024 * 1024))
        assertTrue(NetIo.MAX_MAP_TILE_BYTES in 1..(1024 * 1024))
    }

    @Test
    fun localBackupArchivesAreDeleted() {
        val filesDir = Files.createTempDirectory("nouri-files").toFile()
        val backups = File(filesDir, PrivateDataWiper.LOCAL_BACKUP_DIR).apply { mkdirs() }
        File(backups, "nouri-daily-2026-11-27.zip").writeText("journal")
        File(backups, "nouri-daily-2026-11-28.zip").writeText("journal")
        val unrelated = File(filesDir, "keep.txt").apply { writeText("x") }

        assertTrue(PrivateDataWiper.deleteLocalBackups(filesDir))
        assertFalse(backups.exists())
        assertTrue(unrelated.exists())
        // Idempotent when nothing is left.
        assertTrue(PrivateDataWiper.deleteLocalBackups(filesDir))
        filesDir.deleteRecursively()
    }

    @Test
    fun backupCryptoEncryptsAndDecryptsRoundTrip() {
        val plain = "Nouri secret journal payload".toByteArray(Charsets.UTF_8)
        assertFalse(BackupCrypto.isEncrypted(plain))
        val encrypted = BackupCrypto.encrypt(plain, "correct-horse-battery-staple")
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        val decrypted = BackupCrypto.decrypt(encrypted, "correct-horse-battery-staple")
        assertArrayEquals(plain, decrypted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupCryptoRejectsWrongPassphrase() {
        val encrypted = BackupCrypto.encrypt("secret".toByteArray(Charsets.UTF_8), "right-passphrase")
        BackupCrypto.decrypt(encrypted, "wrong-passphrase")
    }

    @Test
    fun encryptedZipV3BackupRestoresWithPassphrase() {
        val mediaRoot = Files.createTempDirectory("nouri-media-enc").toFile()
        val profile = Profile(
            name = "Nouri Chef",
            age = 30,
            heightCm = 165.0,
            weightKg = 60.0,
            preferences = "Private health note"
        )
        val journal = JournalBackup(profile = profile, foods = emptyList(), entries = emptyList())
        val diary = DiarySnapshot(
            places = listOf(PlaceEntity(id = 1, name = "Bistro", city = "Tokyo", latitude = 35.6762, longitude = 139.6503))
        )
        val zipBytes = ByteArrayOutputStream().also { out ->
            ZipBackupEngine.writeZipV3(out, journal, diary, mediaRoot, passphrase = "my-strong-passphrase")
        }.toByteArray()

        assertTrue(BackupCrypto.isEncrypted(zipBytes))
        val restored = ZipBackupEngine.readBackupStream(ByteArrayInputStream(zipBytes), passphrase = "my-strong-passphrase")
        assertEquals("Nouri Chef", restored.journal.profile.name)
        assertEquals("Private health note", restored.journal.profile.preferences)
        assertEquals(1, restored.diary.places.size)
        assertEquals("Bistro", restored.diary.places.first().name)
        mediaRoot.deleteRecursively()
    }
}
