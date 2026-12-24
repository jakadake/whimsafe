// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.crypto

/**
 * Thin platform cryptography & bounded compression seam (Joinery Method boundary).
 *
 * Why this seam exists:
 * - Android/JVM delegates to JCA (`javax.crypto`, `java.security`, `java.util.zip`).
 * - iOS delegates to Apple `CryptoKit`, `CommonCrypto`, and `Compression` (Phase iOS-2).
 * - Keeps `:shared` free of unverified pure-Kotlin crypto reimplementations while guaranteeing
 *   identical `WHMSF01` `.whimsafe` container output and canonical SHA-256 proofs on both OSes.
 */
expect object PlatformCrypto {
    fun sha256(data: ByteArray): ByteArray
    fun sha256Hex(data: ByteArray): String
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray
    fun pbkdf2HmacSha256(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray

    /**
     * Encrypts [plaintext] using AES-256-GCM (128-bit auth tag) with optional [aad] segments.
     * Returns `ciphertext || 16-byte tag`.
     */
    fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray

    /**
     * Decrypts AES-256-GCM `ciphertext || 16-byte tag` with optional [aad].
     * Throws [IllegalStateException] or platform security exception on auth-tag mismatch.
     */
    fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray

    fun randomBytes(length: Int): ByteArray
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean
    fun gzipCompress(data: ByteArray): ByteArray

    /**
     * Bounded GZIP decompression. Must throw [IllegalArgumentException] if decompressed output
     * exceeds [maxBytes] (zip-bomb defense).
     */
    fun gzipDecompress(compressed: ByteArray, maxBytes: Int): ByteArray
}
