package com.nouri.app

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optional passphrase encryption for Nouri ZIP v3 and JSON backups (audit finding M-3).
 *
 * Format when encrypted:
 * - 8-byte magic header: `NOURENC1` (ASCII)
 * - 16-byte random PBKDF2 salt
 * - 12-byte random AES-GCM IV
 * - AES-256-GCM ciphertext + 16-byte authentication tag (derived via PBKDF2WithHmacSHA256, 310,000 iterations)
 *
 * Unencrypted ZIPs (`PK\x03\x04`) and JSON (`{`) remain 100% compatible and are auto-detected.
 */
object BackupCrypto {
    internal val MAGIC = "NOURENC1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val PBKDF2_ITERATIONS = 310_000

    fun isEncrypted(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size + SALT_BYTES + IV_BYTES + 16) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray {
        val clean = passphrase.trim()
        require(clean.isNotEmpty()) { "Passphrase cannot be empty." }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(clean, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plainBytes)
        val out = ByteArrayOutputStream(MAGIC.size + SALT_BYTES + IV_BYTES + ct.size)
        out.write(MAGIC)
        out.write(salt)
        out.write(iv)
        out.write(ct)
        return out.toByteArray()
    }

    fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray {
        require(isEncrypted(encryptedBytes)) { "This backup is not encrypted." }
        val clean = passphrase.trim()
        require(clean.isNotEmpty()) { "Enter the backup passphrase to unlock this archive." }
        val saltStart = MAGIC.size
        val ivStart = saltStart + SALT_BYTES
        val ctStart = ivStart + IV_BYTES
        val salt = encryptedBytes.copyOfRange(saltStart, ivStart)
        val iv = encryptedBytes.copyOfRange(ivStart, ctStart)
        val ct = encryptedBytes.copyOfRange(ctStart, encryptedBytes.size)
        val key = deriveKey(clean, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ct)
        } catch (_: AEADBadTagException) {
            throw IllegalArgumentException("Incorrect backup passphrase or corrupted archive.")
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
