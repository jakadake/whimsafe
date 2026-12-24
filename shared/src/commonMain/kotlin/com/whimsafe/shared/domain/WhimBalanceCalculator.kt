// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal
import kotlin.math.abs
import kotlin.math.max

data class SharedAccountSpendingCushion(
    val account: SharedAccount,
    val earmarkedBillsCents: Long,
    val freeToSpendCents: Long
)

data class SharedBalanceBreakdown(
    val totalLiquidCashCents: Long,
    val accountReservesCents: Long,
    val unpaidBillsCents: Long,
    val unpaidDebtMinimumsCents: Long,
    val remainingNeedsBudgetCents: Long,
    val savingsGoalDeductionsCents: Long = 0L,
    val safetyCushionCents: Long,
    val safeToSpendWhimCents: Long,
    val dailyWhimAllowanceCents: Long,
    val daysUntilPayday: Int,
    val accountCushions: List<SharedAccountSpendingCushion>,
    val totalDebtCents: Long,
    val netWorthCashMinusDebtCents: Long
)

enum class SharedImpulseVerdict {
    SAFE_YES,
    CAUTION_TIGHT,
    WAIT_NO
}

data class SharedImpulseEvaluation(
    val amountCents: Long,
    val verdict: SharedImpulseVerdict,
    val headline: String,
    val detail: String,
    val recommendedAccount: SharedAccountSpendingCushion?,
    val remainingWhimAfterCents: Long,
    val equivalentDaysOfWhim: Double,
    val annualDebtInterestSavedIfRedirectedCents: Long,
    val highestAprDebtName: String?
)

/**
 * Shared Safe-to-Spend ("Whim Balance") & Impulse Guard Calculator (Single Source of Truth for Android & iOS).
 */
object WhimBalanceCalculator {

    fun calculate(
        accounts: List<SharedAccount>,
        bills: List<SharedRecurringBill>,
        debts: List<SharedDebt>,
        budgets: List<SharedBudgetCategory>,
        settings: SharedFinanceSettings,
        savingsGoals: List<SharedSavingsGoal> = emptyList()
    ): SharedBalanceBreakdown {
        val spendableAccounts = accounts.filter {
            it.includeInWhimBalance && it.type != SharedAccountType.CREDIT_CARD
        }
        val totalLiquidCash = spendableAccounts.sumOf { it.balanceCents }
        val accountReserves = spendableAccounts.sumOf { it.reservedCents.coerceAtLeast(0L) }

        val unpaidBills = bills.filter { !it.isPaidThisCycle && it.amountCents > 0L }
        val unpaidBillsTotal = unpaidBills.sumOf { it.amountCents }

        val unpaidDebtMinimums = debts
            .filter { !it.isPaidThisCycle && it.balanceCents > 0L }
            .sumOf { minOf(it.minimumPaymentCents.coerceAtLeast(0L), it.balanceCents) }

        val remainingNeedsBudget = budgets
            .filter { it.group == SharedBudgetGroup.NEEDS }
            .sumOf { (it.monthlyLimitCents.coerceAtLeast(0L) - it.spentThisMonthCents.coerceAtLeast(0L)).coerceAtLeast(0L) }

        val savingsGoalDeductions = savingsGoals.sumOf { it.activeCycleDeductionCents }
        val sanitizedCushion = settings.safetyCushionCents.coerceAtLeast(0L)

        val billsByAccount = unpaidBills.groupBy { it.accountId }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }

        val accountCushions = spendableAccounts.map { acct ->
            val earmarked = billsByAccount[acct.id] ?: 0L
            val reserve = acct.reservedCents.coerceAtLeast(0L)
            val free = (acct.balanceCents - reserve - earmarked).coerceAtLeast(0L)
            SharedAccountSpendingCushion(
                account = acct,
                earmarkedBillsCents = earmarked,
                freeToSpendCents = free
            )
        }.sortedByDescending { it.freeToSpendCents }

        val totalObligations = accountReserves +
            unpaidBillsTotal +
            unpaidDebtMinimums +
            remainingNeedsBudget +
            savingsGoalDeductions +
            sanitizedCushion

        val safeToSpend = (totalLiquidCash - totalObligations).coerceAtLeast(0L)
        val days = max(1, settings.daysUntilNextPayday)
        val dailyWhim = safeToSpend / days

        val allCash = accounts.filter { it.type != SharedAccountType.CREDIT_CARD }.sumOf { it.balanceCents }
        val totalDebt = debts.sumOf { it.balanceCents.coerceAtLeast(0L) }

        return SharedBalanceBreakdown(
            totalLiquidCashCents = totalLiquidCash,
            accountReservesCents = accountReserves,
            unpaidBillsCents = unpaidBillsTotal,
            unpaidDebtMinimumsCents = unpaidDebtMinimums,
            remainingNeedsBudgetCents = remainingNeedsBudget,
            savingsGoalDeductionsCents = savingsGoalDeductions,
            safetyCushionCents = sanitizedCushion,
            safeToSpendWhimCents = safeToSpend,
            dailyWhimAllowanceCents = dailyWhim,
            daysUntilPayday = days,
            accountCushions = accountCushions,
            totalDebtCents = totalDebt,
            netWorthCashMinusDebtCents = allCash - totalDebt
        )
    }

    fun evaluateImpulseBuy(
        amountCents: Long,
        breakdown: SharedBalanceBreakdown,
        debts: List<SharedDebt>
    ): SharedImpulseEvaluation {
        val safeAmount = amountCents.coerceAtLeast(0L)
        val remainingAfter = breakdown.safeToSpendWhimCents - safeAmount
        val bestAccount = breakdown.accountCushions.firstOrNull { it.freeToSpendCents >= safeAmount }
            ?: breakdown.accountCushions.firstOrNull()

        val daysCost = when {
            safeAmount == 0L -> 0.0
            breakdown.dailyWhimAllowanceCents > 0L -> safeAmount.toDouble() / breakdown.dailyWhimAllowanceCents.toDouble()
            else -> 99.0
        }

        val topDebt = debts.filter { it.balanceCents > 0L && it.aprPercent > 0.0 }.maxByOrNull { it.aprPercent }
        val annualInterestSaved = if (safeAmount > 0L && topDebt != null) {
            (safeAmount * (topDebt.aprPercent / 100.0)).toLong()
        } else 0L

        val (verdict, headline, detail) = when {
            safeAmount <= 0L -> Triple(
                SharedImpulseVerdict.SAFE_YES,
                "Enter a price to check",
                "Type a positive impulse item cost to see if it fits your safe-to-spend buffer."
            )
            remainingAfter >= breakdown.safeToSpendWhimCents * 0.25 && bestAccount != null && bestAccount.freeToSpendCents >= safeAmount -> Triple(
                SharedImpulseVerdict.SAFE_YES,
                "Yes — Safe to buy",
                "Use ${bestAccount.account.name} (${bestAccount.account.institution}). All upcoming bills, minimums, and essentials stay fully covered."
            )
            remainingAfter >= 0L && bestAccount != null && bestAccount.freeToSpendCents >= safeAmount -> Triple(
                SharedImpulseVerdict.CAUTION_TIGHT,
                "Tight fit — Proceed with caution",
                "You can cover it from ${bestAccount.account.name}, but it uses over 75% of your remaining whim budget until payday."
            )
            remainingAfter >= 0L -> Triple(
                SharedImpulseVerdict.CAUTION_TIGHT,
                "Split across accounts",
                "Your aggregate whim balance covers it, but no single checking account has enough un-earmarked cash without a transfer."
            )
            else -> Triple(
                SharedImpulseVerdict.WAIT_NO,
                "Skip for now — Over budget",
                "This exceeds your safe-to-spend balance by ${formatDollars(-remainingAfter)} and would dip into bills, essentials, or your safety cushion."
            )
        }

        return SharedImpulseEvaluation(
            amountCents = safeAmount,
            verdict = verdict,
            headline = headline,
            detail = detail,
            recommendedAccount = bestAccount,
            remainingWhimAfterCents = remainingAfter,
            equivalentDaysOfWhim = daysCost,
            annualDebtInterestSavedIfRedirectedCents = annualInterestSaved,
            highestAprDebtName = topDebt?.name
        )
    }

    private fun formatDollars(cents: Long): String {
        val absCents = abs(cents)
        return "$${absCents / 100}.${(absCents % 100).toString().padStart(2, '0')}"
    }
}
