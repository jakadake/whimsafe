// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.UserFinanceSettings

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
 * Pure-Kotlin simulation engine for One-Tap Monthly Cycle Reset (Phase 2 #3).
 *
 * What a cycle reset touches (atomically in [com.whimsafe.app.data.repository.FinanceRepository.resetMonthlyCycle]):
 * 1. `RecurringBillEntity.isPaidThisCycle` -> `false`
 * 2. `DebtEntity.isPaidThisCycle` -> `false`
 * 3. `BudgetCategoryEntity.spentThisMonthCents` -> `0L`
 * 4. `SavingsGoalEntity.contributedThisCycleCents` -> `0L`
 *
 * What a cycle reset NEVER touches:
 * - Account balances, historical transactions, cumulative `SavingsGoalEntity.currentSavedCents`,
 *   debt principal balances, or Cool-Off Wishlist items.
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
        val currentBreakdown = WhimBalanceCalculator.calculate(
            accounts = accounts,
            bills = bills,
            debts = debts,
            budgets = budgets,
            settings = settings,
            savingsGoals = savingsGoals
        )

        val resetBills = bills.map { it.copy(isPaidThisCycle = false) }
        val resetDebts = debts.map { it.copy(isPaidThisCycle = false) }
        val resetBudgets = budgets.map { it.copy(spentThisMonthCents = 0L) }
        val resetGoals = savingsGoals.map { it.copy(contributedThisCycleCents = 0L) }

        val projectedBreakdown = WhimBalanceCalculator.calculate(
            accounts = accounts,
            bills = resetBills,
            debts = resetDebts,
            budgets = resetBudgets,
            settings = settings,
            savingsGoals = resetGoals
        )

        return CycleResetPreview(
            paidBillsToReset = bills.count { it.isPaidThisCycle },
            paidDebtsToReset = debts.count { it.isPaidThisCycle },
            budgetsWithSpendToReset = budgets.count { it.spentThisMonthCents > 0L },
            totalBudgetSpendClearedCents = budgets.sumOf { it.spentThisMonthCents.coerceAtLeast(0L) },
            goalsWithCycleContribToReset = savingsGoals.count { it.contributedThisCycleCents > 0L },
            totalGoalCycleContribClearedCents = savingsGoals.sumOf { it.contributedThisCycleCents.coerceAtLeast(0L) },
            currentWhimBalanceCents = currentBreakdown.safeToSpendWhimCents,
            projectedWhimBalanceCents = projectedBreakdown.safeToSpendWhimCents
        )
    }
}
