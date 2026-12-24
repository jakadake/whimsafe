// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.backup

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.data.VaultSnapshotCodec as SharedVaultSnapshotCodec

/**
 * Logical snapshot of all financial tables and encrypted preferences exported into an
 * encrypted offline `.whimsafe` container (Phase 2 #16) and hashed by `VaultChecksumService` (#21).
 */
data class VaultSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<BudgetCategoryEntity> = emptyList(),
    val bills: List<RecurringBillEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val coolOffItems: List<CoolOffItemEntity> = emptyList(),
    val merchantRules: List<MerchantRuleEntity> = emptyList(),
    val impulseDecisions: List<ImpulseDecisionEntity> = emptyList(),
    val settings: UserFinanceSettings = UserFinanceSettings()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = SharedVaultSnapshot.CURRENT_SCHEMA_VERSION
    }

    val totalRecordCount: Int
        get() = accounts.size + transactions.size + budgets.size + bills.size + debts.size +
            savingsGoals.size + coolOffItems.size + merchantRules.size + impulseDecisions.size

    fun recordCountsSummary(): String =
        "${accounts.size} accounts • ${transactions.size} transactions • ${bills.size} bills • " +
            "${debts.size} debts • ${savingsGoals.size} goals • ${merchantRules.size} rules"
}

/**
 * Android Room-facing adapter delegating canonical JSON serialization/deserialization to `:shared`.
 */
object VaultSnapshotCodec {

    fun encode(snapshot: VaultSnapshot): String =
        SharedVaultSnapshotCodec.encode(snapshot.toShared())

    fun decode(json: String): VaultSnapshot =
        SharedVaultSnapshotCodec.decode(json).toEntity()

    internal fun VaultSnapshot.toShared(): SharedVaultSnapshot = SharedVaultSnapshot(
        schemaVersion = schemaVersion,
        exportedAtEpochMs = exportedAtEpochMs,
        accounts = accounts.map { it.toShared() },
        transactions = transactions.map { it.toShared() },
        budgets = budgets.map { it.toShared() },
        bills = bills.map { it.toShared() },
        debts = debts.map { it.toShared() },
        savingsGoals = savingsGoals.map { it.toShared() },
        coolOffItems = coolOffItems.map { it.toShared() },
        merchantRules = merchantRules.map { it.toShared() },
        impulseDecisions = impulseDecisions.map { it.toShared() },
        settings = settings.toShared()
    )

    internal fun SharedVaultSnapshot.toEntity(): VaultSnapshot = VaultSnapshot(
        schemaVersion = schemaVersion,
        exportedAtEpochMs = exportedAtEpochMs,
        accounts = accounts.map { it.toEntity() },
        transactions = transactions.map { it.toEntity() },
        budgets = budgets.map { it.toEntity() },
        bills = bills.map { it.toEntity() },
        debts = debts.map { it.toEntity() },
        savingsGoals = savingsGoals.map { it.toEntity() },
        coolOffItems = coolOffItems.map { it.toEntity() },
        merchantRules = merchantRules.map { it.toEntity() },
        impulseDecisions = impulseDecisions.map { it.toEntity() },
        settings = settings.toEntity()
    )
}
