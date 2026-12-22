// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic integrity proof emitted by [VaultChecksumService] for the Zero-Data Auth &
 * Vault-Checksum Server Architecture (Phase 2 #21).
 *
 * Privacy guarantee: contains ZERO PII, ZERO account names, ZERO balances, and ZERO transaction
 * records — only deterministic cryptographic digests and an aggregate record count.
 */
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
 * Deterministic Vault Integrity Checksum Engine (Phase 2 #21).
 *
 * Canonicalizes [VaultSnapshot] (sorting every table by primary key and zeroing volatile sync
 * timestamps) so identical financial states always yield identical SHA-256 / HMAC-SHA256 proofs
 * while any 1-cent or 1-row tamper flips the digest completely.
 */
object VaultChecksumService {

    fun computeCanonicalProof(
        snapshot: VaultSnapshot,
        hmacKeyBytes: ByteArray? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VaultChecksumProof {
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
        val canonicalBytes = VaultSnapshotCodec.encode(canonical).toByteArray(Charsets.UTF_8)
        val sha256Hex = MessageDigest.getInstance("SHA-256")
            .digest(canonicalBytes)
            .joinToString("") { "%02x".format(it) }

        val hmacHex = hmacKeyBytes?.takeIf { it.isNotEmpty() }?.let { key ->
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            mac.doFinal(canonicalBytes).joinToString("") { "%02x".format(it) }
        }

        return VaultChecksumProof(
            schemaVersion = snapshot.schemaVersion,
            totalRecordCount = snapshot.totalRecordCount,
            vaultSha256Hex = sha256Hex,
            vaultHmacSha256Hex = hmacHex,
            computedAtEpochMs = nowEpochMs
        )
    }

    /** Constant-time proof comparison preventing timing side-channels. */
    fun compareProofs(local: VaultChecksumProof, remote: VaultChecksumProof?): ChecksumVerificationStatus {
        if (remote == null) return ChecksumVerificationStatus.NOT_REGISTERED
        val shaEqual = MessageDigest.isEqual(
            local.vaultSha256Hex.toByteArray(Charsets.US_ASCII),
            remote.vaultSha256Hex.toByteArray(Charsets.US_ASCII)
        )
        val hmacEqual = if (local.vaultHmacSha256Hex != null && remote.vaultHmacSha256Hex != null) {
            MessageDigest.isEqual(
                local.vaultHmacSha256Hex.toByteArray(Charsets.US_ASCII),
                remote.vaultHmacSha256Hex.toByteArray(Charsets.US_ASCII)
            )
        } else {
            true
        }
        return if (shaEqual && hmacEqual && local.schemaVersion == remote.schemaVersion) {
            ChecksumVerificationStatus.MATCHED
        } else {
            ChecksumVerificationStatus.DRIFT_DETECTED
        }
    }
}
