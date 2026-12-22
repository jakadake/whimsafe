// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class ModelVerificationStatus {
    VERIFIED,
    VERIFIED_UNPINNED,
    NOT_INSTALLED,
    TOO_SMALL,
    CHECKSUM_MISMATCH,
    INVALID_PATH
}

data class ModelVerificationResult(
    val status: ModelVerificationStatus,
    val computedSha256Hex: String?,
    val fileSizeBytes: Long,
    val detail: String
) {
    val isLoadable: Boolean
        get() = status == ModelVerificationStatus.VERIFIED || status == ModelVerificationStatus.VERIFIED_UNPINNED
}

/**
 * Streaming SHA-256 Integrity & Path Safety Verifier for local `.task` LLM weights (Phase 2 #17).
 *
 * Security invariants:
 * - Preserves VULN-01 red-team containment: rejects path separators, traversal (`..`), control
 *   characters, and non-`.task` extensions before touching disk.
 * - Streams 64 KB chunks into `MessageDigest("SHA-256")` so verifying a 500 MB weight file uses
 *   constant O(1) heap memory and never triggers OOM.
 */
object ModelIntegrityVerifier {

    private const val STREAM_BUFFER_BYTES = 65_536
    private const val MAX_FILENAME_LENGTH = 128

    /** Validates a single-segment `.task` filename free of traversal or control characters. */
    fun isSafeModelFileName(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_FILENAME_LENGTH) return false
        if (trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\")) return false
        if (trimmed.any { it.isISOControl() }) return false
        if (!trimmed.endsWith(".task", ignoreCase = true)) return false
        return trimmed.length > ".task".length
    }

    /** Computes lowercase hex SHA-256 over [file] in constant 64 KB memory. */
    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Verifies existence, minimum byte size, and (when pinned) SHA-256 digest of [file].
     */
    fun verifyFile(
        file: File?,
        expectedSha256Hex: String?,
        minSizeBytes: Long = 1_000_000L
    ): ModelVerificationResult {
        if (file == null) {
            return ModelVerificationResult(ModelVerificationStatus.INVALID_PATH, null, 0L, "Invalid or untrusted model path.")
        }
        if (!file.exists() || !file.isFile || !file.canRead()) {
            return ModelVerificationResult(ModelVerificationStatus.NOT_INSTALLED, null, 0L, "Model not installed in app-private storage.")
        }
        val size = file.length()
        if (size < minSizeBytes.coerceAtLeast(1L)) {
            return ModelVerificationResult(
                ModelVerificationStatus.TOO_SMALL,
                null,
                size,
                "File too small ($size bytes; expected >= $minSizeBytes bytes)."
            )
        }

        val computed = runCatching { computeSha256Hex(file) }.getOrNull()
            ?: return ModelVerificationResult(ModelVerificationStatus.INVALID_PATH, null, size, "Unable to hash model file.")

        val normalizedExpected = expectedSha256Hex?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        return if (normalizedExpected != null) {
            if (computed == normalizedExpected) {
                ModelVerificationResult(
                    ModelVerificationStatus.VERIFIED,
                    computed,
                    size,
                    "SHA-256 verified (${computed.take(12)}...)."
                )
            } else {
                ModelVerificationResult(
                    ModelVerificationStatus.CHECKSUM_MISMATCH,
                    computed,
                    size,
                    "Tampered or corrupted weights: SHA-256 mismatch."
                )
            }
        } else {
            ModelVerificationResult(
                ModelVerificationStatus.VERIFIED_UNPINNED,
                computed,
                size,
                "Installed locally (SHA-256 ${computed.take(12)}...)."
            )
        }
    }
}
