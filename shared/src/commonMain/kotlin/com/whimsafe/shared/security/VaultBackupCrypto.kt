// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.security

import com.whimsafe.shared.WhimSafeSharedInfo
import com.whimsafe.shared.crypto.PlatformCrypto
import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.data.VaultSnapshotCodec

/**
 * Cross-platform security exception raised when `.whimsafe` validation, decryption, or
 * integrity checks fail. Android adapters map this to `java.lang.SecurityException`.
 */
class VaultSecurityException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Passphrase-Encrypted Offline Vault Backup & Restore Container (`WHMSF01`, `.whimsafe`).
 * Single Source of Truth for Android and iOS via [PlatformCrypto].
 */
object VaultBackupCrypto {

    private val MAGIC_BYTES = WhimSafeSharedInfo.VAULT_CONTAINER_MAGIC.encodeToByteArray()
    private const val FORMAT_VERSION: Byte = WhimSafeSharedInfo.VAULT_CONTAINER_FORMAT_VERSION
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val HEADER_TOTAL_BYTES = 7 + 1 + SALT_BYTES + IV_BYTES

    const val PBKDF2_ITERATIONS = WhimSafeSharedInfo.VAULT_PBKDF2_ITERATIONS
    const val MIN_PASSPHRASE_LENGTH = WhimSafeSharedInfo.VAULT_MIN_PASSPHRASE_LENGTH
    const val MAX_BACKUP_BYTES = WhimSafeSharedInfo.VAULT_MAX_BACKUP_BYTES
    private const val MAX_DECOMPRESSED_BYTES = WhimSafeSharedInfo.VAULT_MAX_DECOMPRESSED_BYTES

    fun validatePassphrase(passphrase: CharArray): String? {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            return "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }
        if (passphrase.all { it.isWhitespace() }) {
            return "Backup passphrase cannot be blank."
        }
        return null
    }

    @Throws(IllegalArgumentException::class, VaultSecurityException::class)
    fun encryptSnapshot(snapshot: SharedVaultSnapshot, passphrase: CharArray): ByteArray {
        validatePassphrase(passphrase)?.let { throw IllegalArgumentException(it) }

        val json = VaultSnapshotCodec.encode(snapshot)
        val innerSha256 = PlatformCrypto.sha256Hex(json.encodeToByteArray())
        val plaintextPayload = "$innerSha256\n$json".encodeToByteArray()
        val compressed = PlatformCrypto.gzipCompress(plaintextPayload)

        val salt = PlatformCrypto.randomBytes(SALT_BYTES)
        val iv = PlatformCrypto.randomBytes(IV_BYTES)
        val keyBytes = PlatformCrypto.pbkdf2HmacSha256(passphrase, salt, PBKDF2_ITERATIONS, 32)
        val aad = buildAad(FORMAT_VERSION, salt)

        return try {
            val ciphertext = PlatformCrypto.aesGcmEncrypt(keyBytes, iv, compressed, aad)
            val result = ByteArray(HEADER_TOTAL_BYTES + ciphertext.size)
            MAGIC_BYTES.copyInto(result, 0)
            result[MAGIC_BYTES.size] = FORMAT_VERSION
            salt.copyInto(result, MAGIC_BYTES.size + 1)
            iv.copyInto(result, MAGIC_BYTES.size + 1 + SALT_BYTES)
            ciphertext.copyInto(result, HEADER_TOTAL_BYTES)
            result
        } finally {
            keyBytes.fill(0)
            plaintextPayload.fill(0)
        }
    }

    @Throws(VaultSecurityException::class)
    fun decryptSnapshot(containerBytes: ByteArray, passphrase: CharArray): SharedVaultSnapshot {
        if (containerBytes.size < HEADER_TOTAL_BYTES + 16 || containerBytes.size > MAX_BACKUP_BYTES) {
            throw VaultSecurityException("Invalid or oversized .whimsafe archive.")
        }
        val headerMagic = containerBytes.copyOfRange(0, MAGIC_BYTES.size)
        if (!PlatformCrypto.constantTimeEquals(headerMagic, MAGIC_BYTES)) {
            throw VaultSecurityException("Not a valid WhimSafe (.whimsafe) backup file.")
        }
        val version = containerBytes[MAGIC_BYTES.size]
        if (version != FORMAT_VERSION) {
            throw VaultSecurityException("Unsupported .whimsafe container version: $version")
        }

        val saltStart = MAGIC_BYTES.size + 1
        val ivStart = saltStart + SALT_BYTES
        val cipherStart = ivStart + IV_BYTES

        val salt = containerBytes.copyOfRange(saltStart, ivStart)
        val iv = containerBytes.copyOfRange(ivStart, cipherStart)
        val ciphertext = containerBytes.copyOfRange(cipherStart, containerBytes.size)
        val keyBytes = PlatformCrypto.pbkdf2HmacSha256(passphrase, salt, PBKDF2_ITERATIONS, 32)
        val aad = buildAad(version, salt)

        val decompressed = try {
            val compressed = PlatformCrypto.aesGcmDecrypt(keyBytes, iv, ciphertext, aad)
            PlatformCrypto.gzipDecompress(compressed, MAX_DECOMPRESSED_BYTES)
        } catch (e: IllegalArgumentException) {
            throw VaultSecurityException("Decompressed backup exceeds safe 50 MB limit.", e)
        } catch (e: Throwable) {
            throw VaultSecurityException("Incorrect passphrase or tampered .whimsafe archive.", e)
        } finally {
            keyBytes.fill(0)
        }

        val payloadText = decompressed.decodeToString()
        decompressed.fill(0)
        val newlineIdx = payloadText.indexOf('\n')
        if (newlineIdx != 64) {
            throw VaultSecurityException("Corrupted .whimsafe manifest header.")
        }
        val expectedSha = payloadText.substring(0, 64)
        val json = payloadText.substring(65)
        val actualSha = PlatformCrypto.sha256Hex(json.encodeToByteArray())
        if (!PlatformCrypto.constantTimeEquals(expectedSha.encodeToByteArray(), actualSha.encodeToByteArray())) {
            throw VaultSecurityException("Inner SHA-256 integrity mismatch in .whimsafe backup.")
        }

        return VaultSnapshotCodec.decode(json)
    }

    private fun buildAad(version: Byte, salt: ByteArray): ByteArray {
        val aad = ByteArray(MAGIC_BYTES.size + 1 + salt.size)
        MAGIC_BYTES.copyInto(aad, 0)
        aad[MAGIC_BYTES.size] = version
        salt.copyInto(aad, MAGIC_BYTES.size + 1)
        return aad
    }
}
