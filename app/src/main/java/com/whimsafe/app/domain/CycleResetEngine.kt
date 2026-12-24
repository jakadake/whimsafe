// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.CycleResetEngine as SharedCycleResetEngine

/**
 * Immutable intermediate preview shown to the user BEFORE confirming "Start New Month / Reset Cycle"
 * (Phase 2 #3). Surfaces exact mutation counts and the projected Whim Balance delta so the user
 * never triggers a surprise mid-cycle reset.
 */
data class CycleResetPreview(
    val paidBillsToReset: Int,
    val paidDebtsToReset: Int,
    val budgetsWithSpendToReset: Int,
    val totalBudgetSpendClearedCents: Long,
    val goalsWithCycleContribToReset: Int,
    val totalGoalCycleContribClearedCents: Long,
    val currentWhimBalanceCents: Long,
    val projectedWhimBalanceCents: Long
) {
    /** True if at least one entity has cycle state that will be reset. */
    val hasChanges: Boolean
        get() = paidBillsToReset > 0 ||
            paidDebtsToReset > 0 ||
            budgetsWithSpendToReset > 0 ||
            goalsWithCycleContribToReset > 0

    /** Signed change in Safe-to-Spend Whim Balance after reset (typically <= 0 as bills re-arm). */
    val whimBalanceDeltaCents: Long
        get() = projectedWhimBalanceCents - currentWhimBalanceCents
}

/**
 * Android Room-facing adapter delegating One-Tap Monthly Cycle Reset preview math to `:shared`.
 */
object CycleResetEngine {

    fun buildPreview(
        accounts: List<AccountEntity>,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        budgets: List<BudgetCategoryEntity>,
        savingsGoals: List<SavingsGoalEntity>,
        settings: UserFinanceSettings
    ): CycleResetPreview {
        val shared = SharedCycleResetEngine.buildPreview(
            accounts = accounts.map { it.toShared() },
            bills = bills.map { it.toShared() },
            debts = debts.map { it.toShared() },
            budgets = budgets.map { it.toShared() },
            savingsGoals = savingsGoals.map { it.toShared() },
            settings = settings.toShared()
        )
        return CycleResetPreview(
            paidBillsToReset = shared.paidBillsToReset,
            paidDebtsToReset = shared.paidDebtsToReset,
            budgetsWithSpendToReset = shared.budgetsWithSpendToReset,
            totalBudgetSpendClearedCents = shared.totalBudgetSpendClearedCents,
            goalsWithCycleContribToReset = shared.goalsWithCycleContribToReset,
            totalGoalCycleContribClearedCents = shared.totalGoalCycleContribClearedCents,
            currentWhimBalanceCents = shared.currentWhimBalanceCents,
            projectedWhimBalanceCents = shared.projectedWhimBalanceCents
        )
    }
}
