// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.crypto

/**
 * Phase iOS-0 compile-ready seam for Apple targets (`iosArm64`, `iosSimulatorArm64`).
 * Concrete bindings to Apple `CryptoKit`, `CommonCrypto` (PBKDF2), and `Compression` (GZIP)
 * will be implemented and verified against `docs/ios/golden-vectors/` in Phase iOS-2.
 */
actual object PlatformCrypto {
    private fun phaseIos2(): Nothing =
        throw NotImplementedError("PlatformCrypto iOS actual is scheduled for Phase iOS-2 (CryptoKit/CommonCrypto).")

    actual fun sha256(data: ByteArray): ByteArray = phaseIos2()
    actual fun sha256Hex(data: ByteArray): String = phaseIos2()
    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray = phaseIos2()
    actual fun pbkdf2HmacSha256(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray = phaseIos2()

    actual fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray = phaseIos2()

    actual fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray
    ): ByteArray = phaseIos2()

    actual fun randomBytes(length: Int): ByteArray = phaseIos2()
    actual fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = phaseIos2()
    actual fun gzipCompress(data: ByteArray): ByteArray = phaseIos2()
    actual fun gzipDecompress(compressed: ByteArray, maxBytes: Int): ByteArray = phaseIos2()
}
