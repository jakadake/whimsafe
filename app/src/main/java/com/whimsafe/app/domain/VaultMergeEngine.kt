// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec.toEntity
import com.whimsafe.app.data.backup.VaultSnapshotCodec.toShared
import com.whimsafe.shared.domain.SharedVaultMergeConflictPolicy
import com.whimsafe.shared.domain.SharedVaultMergeTableStats
import com.whimsafe.shared.domain.VaultMergeEngine as SharedVaultMergeEngine

enum class VaultRestoreMode(val label: String) {
    INTELLIGENT_MERGE("Intelligent Merge"),
    REPLACE_ALL("Replace Vault")
}

enum class VaultMergeConflictPolicy(val label: String, val summary: String) {
    PREFER_NEWER_OR_LOCAL(
        label = "Keep Current / Newer",
        summary = "Keeps newer timestamped entries and preserves edits already entered on this device."
    ),
    PREFER_BACKUP(
        label = "Prefer Backup",
        summary = "Keeps unique records on this device, while updating matching items from the backup."
    )
}

data class VaultMergeTableStats(
    val added: Int = 0,
    val merged: Int = 0,
    val duplicatesSkipped: Int = 0
)

data class VaultMergePlan(
    val mergedSnapshot: VaultSnapshot,
    val conflictPolicy: VaultMergeConflictPolicy,
    val accountsStats: VaultMergeTableStats,
    val transactionsStats: VaultMergeTableStats,
    val budgetsStats: VaultMergeTableStats,
    val billsStats: VaultMergeTableStats,
    val debtsStats: VaultMergeTableStats,
    val savingsGoalsStats: VaultMergeTableStats,
    val coolOffStats: VaultMergeTableStats,
    val merchantRulesStats: VaultMergeTableStats,
    val impulseDecisionsStats: VaultMergeTableStats,
    val settingsResolutionSummary: String,
    val conflictHighlights: List<String>
) {
    val totalAdded: Int
        get() = accountsStats.added + transactionsStats.added + budgetsStats.added +
            billsStats.added + debtsStats.added + savingsGoalsStats.added +
            coolOffStats.added + merchantRulesStats.added + impulseDecisionsStats.added

    val totalMerged: Int
        get() = accountsStats.merged + transactionsStats.merged + budgetsStats.merged +
            billsStats.merged + debtsStats.merged + savingsGoalsStats.merged +
            coolOffStats.merged + merchantRulesStats.merged + impulseDecisionsStats.merged

    val totalDuplicatesSkipped: Int
        get() = accountsStats.duplicatesSkipped + transactionsStats.duplicatesSkipped +
            budgetsStats.duplicatesSkipped + billsStats.duplicatesSkipped +
            debtsStats.duplicatesSkipped + savingsGoalsStats.duplicatesSkipped +
            coolOffStats.duplicatesSkipped + merchantRulesStats.duplicatesSkipped +
            impulseDecisionsStats.duplicatesSkipped

    fun summaryLine(): String =
        "+$totalAdded new • $totalMerged merged • $totalDuplicatesSkipped duplicates skipped"

    fun detailedBreakdownLine(): String {
        val parts = mutableListOf<String>()
        fun addPart(name: String, s: VaultMergeTableStats) {
            val bits = mutableListOf<String>()
            if (s.added > 0) bits += "+${s.added} new"
            if (s.merged > 0) bits += "${s.merged} merged"
            if (s.duplicatesSkipped > 0) bits += "${s.duplicatesSkipped} skipped"
            if (bits.isNotEmpty()) parts += "$name: ${bits.joinToString(", ")}"
        }
        addPart("Accounts", accountsStats)
        addPart("Tx", transactionsStats)
        addPart("Budgets", budgetsStats)
        addPart("Bills", billsStats)
        addPart("Debts", debtsStats)
        addPart("Goals", savingsGoalsStats)
        addPart("Cool-Off", coolOffStats)
        addPart("Rules", merchantRulesStats)
        addPart("Decisions", impulseDecisionsStats)
        return if (parts.isEmpty()) "No incoming records to merge." else parts.joinToString(" • ")
    }
}

/**
 * Android Room-facing adapter delegating Intelligent Vault Backup Merge to `:shared` [SharedVaultMergeEngine].
 */
object VaultMergeEngine {

    fun merge(
        current: VaultSnapshot,
        incoming: VaultSnapshot,
        policy: VaultMergeConflictPolicy = VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL
    ): VaultMergePlan {
        val sharedPolicy = when (policy) {
            VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL -> SharedVaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL
            VaultMergeConflictPolicy.PREFER_BACKUP -> SharedVaultMergeConflictPolicy.PREFER_BACKUP
        }
        val shared = SharedVaultMergeEngine.merge(current.toShared(), incoming.toShared(), sharedPolicy)
        return VaultMergePlan(
            mergedSnapshot = shared.mergedSnapshot.toEntity(),
            conflictPolicy = policy,
            accountsStats = shared.accountsStats.toApp(),
            transactionsStats = shared.transactionsStats.toApp(),
            budgetsStats = shared.budgetsStats.toApp(),
            billsStats = shared.billsStats.toApp(),
            debtsStats = shared.debtsStats.toApp(),
            savingsGoalsStats = shared.savingsGoalsStats.toApp(),
            coolOffStats = shared.coolOffStats.toApp(),
            merchantRulesStats = shared.merchantRulesStats.toApp(),
            impulseDecisionsStats = shared.impulseDecisionsStats.toApp(),
            settingsResolutionSummary = shared.settingsResolutionSummary,
            conflictHighlights = shared.conflictHighlights
        )
    }

    private fun SharedVaultMergeTableStats.toApp(): VaultMergeTableStats =
        VaultMergeTableStats(added = added, merged = merged, duplicatesSkipped = duplicatesSkipped)
}
