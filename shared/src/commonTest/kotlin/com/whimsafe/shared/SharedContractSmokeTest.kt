// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.crypto.PlatformCrypto
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedContractSmokeTest {

    @Test
    fun wireFormatConstantsMatchAlphaPhase3() {
        assertEquals("WHMSF01", WhimSafeSharedInfo.VAULT_CONTAINER_MAGIC)
        assertEquals(1.toByte(), WhimSafeSharedInfo.VAULT_CONTAINER_FORMAT_VERSION)
        assertEquals(210_000, WhimSafeSharedInfo.VAULT_PBKDF2_ITERATIONS)
        assertEquals(12, WhimSafeSharedInfo.VAULT_MIN_PASSPHRASE_LENGTH)
        assertEquals(5, WhimSafeSharedInfo.DB_SCHEMA_PARITY_VERSION)
    }

    @Test
    fun sha256AndConstantTimeEqualsWork() {
        // Standard NIST SHA-256("abc") vector
        val digestHex = PlatformCrypto.sha256Hex("abc".encodeToByteArray())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            digestHex
        )
        assertTrue(PlatformCrypto.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 3)))
        assertFalse(PlatformCrypto.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 4)))
    }

    @Test
    fun pbkdf2AesGcmAndGzipRoundTripAndRejectTamper() {
        val salt = ByteArray(16) { it.toByte() }
        val iv = ByteArray(12) { (it + 16).toByte() }
        val aad = "WHMSF01\u0001".encodeToByteArray()
        val key = PlatformCrypto.pbkdf2HmacSha256(
            password = "WhimSafe!CrossPlatform2026".toCharArray(),
            salt = salt,
            iterations = 1_000,
            keyLengthBytes = 32
        )
        assertEquals(32, key.size)

        val payload = "WhimSafe KMP Shared Core Payload".encodeToByteArray()
        val compressed = PlatformCrypto.gzipCompress(payload)
        val ciphertext = PlatformCrypto.aesGcmEncrypt(key, iv, compressed, aad)

        val decrypted = PlatformCrypto.aesGcmDecrypt(key, iv, ciphertext, aad)
        val restored = PlatformCrypto.gzipDecompress(decrypted, maxBytes = 1024)
        assertContentEquals(payload, restored)

        // 1-byte tamper in AAD must fail GCM auth tag verification
        val badAad = "WHMSF02\u0001".encodeToByteArray()
        assertFails { PlatformCrypto.aesGcmDecrypt(key, iv, ciphertext, badAad) }

        // Zip-bomb cap enforcement
        assertFails { PlatformCrypto.gzipDecompress(compressed, maxBytes = 8) }
    }
}
