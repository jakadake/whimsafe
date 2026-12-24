// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.crypto

import kotlin.concurrent.Volatile

/**
 * Swift-implemented delegate registered at iOS app startup to back [PlatformCrypto] with
 * Apple's first-party `CryptoKit`, `CommonCrypto` (PBKDF2), `Security` (`SecRandomCopyBytes`),
 * and `zlib` (bounded GZIP). Eliminates fragile Kotlin/Native cinterop pointer wrappers.
 */
interface PlatformCryptoDelegate {
    fun sha256(data: ByteArray): ByteArray
    fun sha256Hex(data: ByteArray): String
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray
    fun pbkdf2HmacSha256(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray

    fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray

    /** Returns decrypted bytes, or `null` if AES-GCM authentication/integrity verification fails. */
    fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray
    ): ByteArray?

    fun randomBytes(length: Int): ByteArray
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean
    fun gzipCompress(data: ByteArray): ByteArray

    /** Returns decompressed bytes, or `null` if input is corrupt or exceeds [maxBytes]. */
    fun gzipDecompress(compressed: ByteArray, maxBytes: Int): ByteArray?
}

actual object PlatformCrypto {

    @Volatile
    private var delegate: PlatformCryptoDelegate? = null

    /** Registers Apple's `ApplePlatformCryptoBridge` once during SwiftUI `App.init()`. */
    fun registerDelegate(provider: PlatformCryptoDelegate) {
        delegate = provider
    }

    private fun requireDelegate(): PlatformCryptoDelegate =
        delegate ?: throw IllegalStateException(
            "PlatformCryptoDelegate is not registered. Call PlatformCrypto.shared.registerDelegate(...) at iOS startup."
        )

    actual fun sha256(data: ByteArray): ByteArray = requireDelegate().sha256(data)
    actual fun sha256Hex(data: ByteArray): String = requireDelegate().sha256Hex(data)
    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray = requireDelegate().hmacSha256(key, data)
    actual fun pbkdf2HmacSha256(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray = requireDelegate().pbkdf2HmacSha256(password, salt, iterations, keyLengthBytes)

    actual fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray = requireDelegate().aesGcmEncrypt(key, iv, plaintext, aad)

    actual fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray
    ): ByteArray = requireDelegate().aesGcmDecrypt(key, iv, ciphertextWithTag, aad)
        ?: throw IllegalStateException("AES-GCM authentication failed.")

    actual fun randomBytes(length: Int): ByteArray = requireDelegate().randomBytes(length)
    actual fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = requireDelegate().constantTimeEquals(a, b)
    actual fun gzipCompress(data: ByteArray): ByteArray = requireDelegate().gzipCompress(data)
    actual fun gzipDecompress(compressed: ByteArray, maxBytes: Int): ByteArray =
        requireDelegate().gzipDecompress(compressed, maxBytes)
            ?: throw IllegalArgumentException("GZIP decompression failed or exceeded $maxBytes byte limit.")
}
