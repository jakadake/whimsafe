// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal

/**
 * Immutable intermediate preview shown to the user BEFORE confirming "Start New Month / Reset Cycle".
 * Shared across Android and iOS.
 */
data class SharedCycleResetPreview(
    val paidBillsToReset: Int,
    val paidDebtsToReset: Int,
    val budgetsWithSpendToReset: Int,
    val totalBudgetSpendClearedCents: Long,
    val goalsWithCycleContribToReset: Int,
    val totalGoalCycleContribClearedCents: Long,
    val currentWhimBalanceCents: Long,
    val projectedWhimBalanceCents: Long
) {
    val hasChanges: Boolean
        get() = paidBillsToReset > 0 ||
            paidDebtsToReset > 0 ||
            budgetsWithSpendToReset > 0 ||
            goalsWithCycleContribToReset > 0

    val whimBalanceDeltaCents: Long
        get() = projectedWhimBalanceCents - currentWhimBalanceCents
}

/**
 * Pure-Kotlin simulation engine for One-Tap Monthly Cycle Reset (Single Source of Truth for Android & iOS).
 */
object CycleResetEngine {

    fun buildPreview(
        accounts: List<SharedAccount>,
        bills: List<SharedRecurringBill>,
        debts: List<SharedDebt>,
        budgets: List<SharedBudgetCategory>,
        savingsGoals: List<SharedSavingsGoal>,
        settings: SharedFinanceSettings
    ): SharedCycleResetPreview {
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

        return SharedCycleResetPreview(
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
