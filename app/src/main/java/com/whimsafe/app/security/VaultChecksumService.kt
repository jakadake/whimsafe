// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec.toShared
import com.whimsafe.shared.security.SharedChecksumVerificationStatus
import com.whimsafe.shared.security.SharedVaultChecksumProof
import com.whimsafe.shared.security.VaultChecksumService as SharedVaultChecksumService

data class VaultChecksumProof(
    val schemaVersion: Int,
    val totalRecordCount: Int,
    val vaultSha256Hex: String,
    val vaultHmacSha256Hex: String?,
    val computedAtEpochMs: Long
)

enum class ChecksumVerificationStatus {
    MATCHED,
    DRIFT_DETECTED,
    NOT_REGISTERED,
    OFFLINE_LOCAL_ONLY
}

/**
 * Android adapter delegating canonical Vault Integrity Checksum proofs to `:shared`.
 */
object VaultChecksumService {

    fun computeCanonicalProof(
        snapshot: VaultSnapshot,
        hmacKeyBytes: ByteArray? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VaultChecksumProof {
        val shared = SharedVaultChecksumService.computeCanonicalProof(
            snapshot = snapshot.toShared(),
            hmacKeyBytes = hmacKeyBytes,
            nowEpochMs = nowEpochMs
        )
        return VaultChecksumProof(
            schemaVersion = shared.schemaVersion,
            totalRecordCount = shared.totalRecordCount,
            vaultSha256Hex = shared.vaultSha256Hex,
            vaultHmacSha256Hex = shared.vaultHmacSha256Hex,
            computedAtEpochMs = shared.computedAtEpochMs
        )
    }

    fun compareProofs(local: VaultChecksumProof, remote: VaultChecksumProof?): ChecksumVerificationStatus {
        val result = SharedVaultChecksumService.compareProofs(local.toShared(), remote?.toShared())
        return when (result) {
            SharedChecksumVerificationStatus.MATCHED -> ChecksumVerificationStatus.MATCHED
            SharedChecksumVerificationStatus.DRIFT_DETECTED -> ChecksumVerificationStatus.DRIFT_DETECTED
            SharedChecksumVerificationStatus.NOT_REGISTERED -> ChecksumVerificationStatus.NOT_REGISTERED
            SharedChecksumVerificationStatus.OFFLINE_LOCAL_ONLY -> ChecksumVerificationStatus.OFFLINE_LOCAL_ONLY
        }
    }

    private fun VaultChecksumProof.toShared(): SharedVaultChecksumProof = SharedVaultChecksumProof(
        schemaVersion = schemaVersion,
        totalRecordCount = totalRecordCount,
        vaultSha256Hex = vaultSha256Hex,
        vaultHmacSha256Hex = vaultHmacSha256Hex,
        computedAtEpochMs = computedAtEpochMs
    )
}
