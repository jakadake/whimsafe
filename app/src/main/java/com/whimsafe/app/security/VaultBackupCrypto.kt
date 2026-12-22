// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-Encrypted Offline Vault Backup & Restore Container (`.whimsafe`, Phase 2 #16).
 *
 * Binary Container Format (`WHMSF01`):
 *   [0..6]   ASCII magic `"WHMSF01"` (7 bytes)
 *   [7]      Format version `0x01` (1 byte)
 *   [8..23]  Random PBKDF2 salt (16 bytes)
 *   [24..35] Random AES-GCM IV (12 bytes)
 *   [36..N]  AES-256-GCM ciphertext + 128-bit auth tag over `GZIP(sha256Hex + "\n" + canonicalJson)`
 *
 * Security invariants:
 * - 210,000-iteration PBKDF2-HMAC-SHA256 key derivation (OWASP 2024+ / NIST SP 800-132 compliant).
 * - Minimum 12-character passphrase enforced; derived key bytes zeroed immediately in `finally`.
 * - GZIP decompression capped at 50 MB to defeat zip-bomb attacks.
 * - Any wrong passphrase or 1-byte ciphertext/header tamper throws [SecurityException] before
 *   touching the live encrypted Room database.
 */
object VaultBackupCrypto {

    private val MAGIC_BYTES = "WHMSF01".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val HEADER_TOTAL_BYTES = 7 + 1 + SALT_BYTES + IV_BYTES
    private const val GCM_TAG_BITS = 128

    const val PBKDF2_ITERATIONS = 210_000
    const val MIN_PASSPHRASE_LENGTH = 12
    const val MAX_BACKUP_BYTES = 25_000_000
    private const val MAX_DECOMPRESSED_BYTES = 50_000_000

    fun validatePassphrase(passphrase: CharArray): String? {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            return "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }
        if (passphrase.all { it.isWhitespace() }) {
            return "Backup passphrase cannot be blank."
        }
        return null
    }

    fun encryptSnapshot(snapshot: VaultSnapshot, passphrase: CharArray): ByteArray {
        validatePassphrase(passphrase)?.let { throw IllegalArgumentException(it) }

        val json = VaultSnapshotCodec.encode(snapshot)
        val innerSha256 = sha256Hex(json.toByteArray(Charsets.UTF_8))
        val plaintextPayload = "$innerSha256\n$json".toByteArray(Charsets.UTF_8)
        val compressed = gzipCompress(plaintextPayload)

        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val keyBytes = deriveAesKey(passphrase, salt)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val secretKey = SecretKeySpec(keyBytes, "AES")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            // Bind header magic + version + salt as AAD so header tampering fails GCM verification
            cipher.updateAAD(MAGIC_BYTES)
            cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
            cipher.updateAAD(salt)
            val ciphertext = cipher.doFinal(compressed)

            ByteArrayOutputStream(HEADER_TOTAL_BYTES + ciphertext.size).apply {
                write(MAGIC_BYTES)
                write(FORMAT_VERSION.toInt())
                write(salt)
                write(iv)
                write(ciphertext)
            }.toByteArray()
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
            Arrays.fill(plaintextPayload, 0.toByte())
        }
    }

    fun decryptSnapshot(containerBytes: ByteArray, passphrase: CharArray): VaultSnapshot {
        if (containerBytes.size < HEADER_TOTAL_BYTES + 16 || containerBytes.size > MAX_BACKUP_BYTES) {
            throw SecurityException("Invalid or oversized .whimsafe archive.")
        }
        val headerMagic = containerBytes.copyOfRange(0, MAGIC_BYTES.size)
        if (!MessageDigest.isEqual(headerMagic, MAGIC_BYTES)) {
            throw SecurityException("Not a valid WhimSafe (.whimsafe) backup file.")
        }
        val version = containerBytes[MAGIC_BYTES.size]
        if (version != FORMAT_VERSION) {
            throw SecurityException("Unsupported .whimsafe container version: $version")
        }

        val saltStart = MAGIC_BYTES.size + 1
        val ivStart = saltStart + SALT_BYTES
        val cipherStart = ivStart + IV_BYTES

        val salt = containerBytes.copyOfRange(saltStart, ivStart)
        val iv = containerBytes.copyOfRange(ivStart, cipherStart)
        val ciphertext = containerBytes.copyOfRange(cipherStart, containerBytes.size)
        val keyBytes = deriveAesKey(passphrase, salt)

        val decompressed = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val secretKey = SecretKeySpec(keyBytes, "AES")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(MAGIC_BYTES)
            cipher.updateAAD(byteArrayOf(version))
            cipher.updateAAD(salt)
            val compressed = cipher.doFinal(ciphertext)
            gzipDecompressBounded(compressed)
        } catch (_: AEADBadTagException) {
            throw SecurityException("Incorrect passphrase or tampered .whimsafe archive.")
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }

        val payloadText = String(decompressed, Charsets.UTF_8)
        Arrays.fill(decompressed, 0.toByte())
        val newlineIdx = payloadText.indexOf('\n')
        if (newlineIdx != 64) {
            throw SecurityException("Corrupted .whimsafe manifest header.")
        }
        val expectedSha = payloadText.substring(0, 64)
        val json = payloadText.substring(65)
        val actualSha = sha256Hex(json.toByteArray(Charsets.UTF_8))
        if (!MessageDigest.isEqual(expectedSha.toByteArray(Charsets.US_ASCII), actualSha.toByteArray(Charsets.US_ASCII))) {
            throw SecurityException("Inner SHA-256 integrity mismatch in .whimsafe backup.")
        }

        return VaultSnapshotCodec.decode(json)
    }

    private fun deriveAesKey(passphrase: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzipCompress(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }

    private fun gzipDecompressBounded(compressed: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
            while (true) {
                val n = gz.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw SecurityException("Decompressed backup exceeds safe 50 MB limit.")
                }
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
