// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.security

import com.whimsafe.shared.crypto.PlatformCrypto
import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.data.VaultSnapshotCodec

data class SharedVaultChecksumProof(
    val schemaVersion: Int,
    val totalRecordCount: Int,
    val vaultSha256Hex: String,
    val vaultHmacSha256Hex: String?,
    val computedAtEpochMs: Long
)

enum class SharedChecksumVerificationStatus {
    MATCHED,
    DRIFT_DETECTED,
    NOT_REGISTERED,
    OFFLINE_LOCAL_ONLY
}

/**
 * Deterministic Zero-Data Vault Integrity Checksum Engine (Single Source of Truth for Android & iOS).
 */
object VaultChecksumService {

    fun computeCanonicalProof(
        snapshot: SharedVaultSnapshot,
        hmacKeyBytes: ByteArray? = null,
        nowEpochMs: Long = 0L
    ): SharedVaultChecksumProof {
        val canonical = snapshot.copy(
            exportedAtEpochMs = 0L,
            accounts = snapshot.accounts.sortedBy { it.id }.map { it.copy(lastSyncedEpochMs = 0L) },
            transactions = snapshot.transactions.sortedBy { it.id },
            budgets = snapshot.budgets.sortedBy { it.id },
            bills = snapshot.bills.sortedBy { it.id },
            debts = snapshot.debts.sortedBy { it.id },
            savingsGoals = snapshot.savingsGoals.sortedBy { it.id },
            coolOffItems = snapshot.coolOffItems.sortedBy { it.id },
            merchantRules = snapshot.merchantRules.sortedBy { it.id }.map { it.copy(updatedEpochMs = 0L) },
            impulseDecisions = snapshot.impulseDecisions.sortedBy { it.id }
        )
        val canonicalBytes = VaultSnapshotCodec.encode(canonical).encodeToByteArray()
        val sha256Hex = PlatformCrypto.sha256Hex(canonicalBytes)
        val hmacHex = hmacKeyBytes?.takeIf { it.isNotEmpty() }?.let { key ->
            PlatformCrypto.hmacSha256(key, canonicalBytes)
                .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        }

        return SharedVaultChecksumProof(
            schemaVersion = snapshot.schemaVersion,
            totalRecordCount = snapshot.totalRecordCount,
            vaultSha256Hex = sha256Hex,
            vaultHmacSha256Hex = hmacHex,
            computedAtEpochMs = nowEpochMs
        )
    }

    fun compareProofs(
        local: SharedVaultChecksumProof,
        remote: SharedVaultChecksumProof?
    ): SharedChecksumVerificationStatus {
        if (remote == null) return SharedChecksumVerificationStatus.NOT_REGISTERED
        val shaEqual = PlatformCrypto.constantTimeEquals(
            local.vaultSha256Hex.encodeToByteArray(),
            remote.vaultSha256Hex.encodeToByteArray()
        )
        val hmacEqual = if (local.vaultHmacSha256Hex != null && remote.vaultHmacSha256Hex != null) {
            PlatformCrypto.constantTimeEquals(
                local.vaultHmacSha256Hex.encodeToByteArray(),
                remote.vaultHmacSha256Hex.encodeToByteArray()
            )
        } else {
            true
        }
        return if (shaEqual && hmacEqual && local.schemaVersion == remote.schemaVersion) {
            SharedChecksumVerificationStatus.MATCHED
        } else {
            SharedChecksumVerificationStatus.DRIFT_DETECTED
        }
    }
}
