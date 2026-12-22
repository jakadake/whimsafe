// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import kotlin.math.max

data class AccountSpendingCushion(
    val account: AccountEntity,
    val earmarkedBillsCents: Long,
    val freeToSpendCents: Long
)

data class BalanceBreakdown(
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
    val accountCushions: List<AccountSpendingCushion>,
    val totalDebtCents: Long,
    val netWorthCashMinusDebtCents: Long
)

enum class ImpulseVerdict {
    SAFE_YES,
    CAUTION_TIGHT,
    WAIT_NO
}

data class ImpulseEvaluation(
    val amountCents: Long,
    val verdict: ImpulseVerdict,
    val headline: String,
    val detail: String,
    val recommendedAccount: AccountSpendingCushion?,
    val remainingWhimAfterCents: Long,
    val equivalentDaysOfWhim: Double,
    val annualDebtInterestSavedIfRedirectedCents: Long,
    val highestAprDebtName: String?
)

object WhimBalanceCalculator {

    fun calculate(
        accounts: List<AccountEntity>,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        budgets: List<BudgetCategoryEntity>,
        settings: UserFinanceSettings,
        savingsGoals: List<SavingsGoalEntity> = emptyList()
    ): BalanceBreakdown {
        val spendableAccounts = accounts.filter {
            it.includeInWhimBalance && it.type != AccountType.CREDIT_CARD
        }
        val totalLiquidCash = spendableAccounts.sumOf { it.balanceCents }
        val accountReserves = spendableAccounts.sumOf { it.reservedCents.coerceAtLeast(0L) }

        val unpaidBills = bills.filter { !it.isPaidThisCycle && it.amountCents > 0L }
        val unpaidBillsTotal = unpaidBills.sumOf { it.amountCents }

        val unpaidDebtMinimums = debts
            .filter { !it.isPaidThisCycle && it.balanceCents > 0L }
            .sumOf { minOf(it.minimumPaymentCents.coerceAtLeast(0L), it.balanceCents) }

        val remainingNeedsBudget = budgets
            .filter { it.group == BudgetGroup.NEEDS }
            .sumOf { (it.monthlyLimitCents.coerceAtLeast(0L) - it.spentThisMonthCents.coerceAtLeast(0L)).coerceAtLeast(0L) }

        val savingsGoalDeductions = savingsGoals.sumOf { it.activeCycleDeductionCents }
        val sanitizedCushion = settings.safetyCushionCents.coerceAtLeast(0L)

        val billsByAccount = unpaidBills.groupBy { it.accountId }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }

        val accountCushions = spendableAccounts.map { acct ->
            val earmarked = billsByAccount[acct.id] ?: 0L
            val reserve = acct.reservedCents.coerceAtLeast(0L)
            val free = (acct.balanceCents - reserve - earmarked).coerceAtLeast(0L)
            AccountSpendingCushion(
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

        val allCash = accounts.filter { it.type != AccountType.CREDIT_CARD }.sumOf { it.balanceCents }
        val totalDebt = debts.sumOf { it.balanceCents.coerceAtLeast(0L) }

        return BalanceBreakdown(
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

    /**
     * Instantly evaluates an impulse purchase so the user never has to rifle through bank apps.
     */
    fun evaluateImpulseBuy(
        amountCents: Long,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>
    ): ImpulseEvaluation {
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
                ImpulseVerdict.SAFE_YES,
                "Enter a price to check",
                "Type a positive impulse item cost to see if it fits your safe-to-spend buffer."
            )
            remainingAfter >= breakdown.safeToSpendWhimCents * 0.25 && bestAccount != null && bestAccount.freeToSpendCents >= safeAmount -> Triple(
                ImpulseVerdict.SAFE_YES,
                "Yes — Safe to buy",
                "Use ${bestAccount.account.name} (${bestAccount.account.institution}). All upcoming bills, minimums, and essentials stay fully covered."
            )
            remainingAfter >= 0L && bestAccount != null && bestAccount.freeToSpendCents >= safeAmount -> Triple(
                ImpulseVerdict.CAUTION_TIGHT,
                "Tight fit — Proceed with caution",
                "You can cover it from ${bestAccount.account.name}, but it uses over 75% of your remaining whim budget until payday."
            )
            remainingAfter >= 0L -> Triple(
                ImpulseVerdict.CAUTION_TIGHT,
                "Split across accounts",
                "Your aggregate whim balance covers it, but no single checking account has enough un-earmarked cash without a transfer."
            )
            else -> Triple(
                ImpulseVerdict.WAIT_NO,
                "Skip for now — Over budget",
                "This exceeds your safe-to-spend balance by ${formatDollars(-remainingAfter)} and would dip into bills, essentials, or your safety cushion."
            )
        }

        return ImpulseEvaluation(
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
        val absCents = kotlin.math.abs(cents)
        return "$${absCents / 100}.${(absCents % 100).toString().padStart(2, '0')}"
    }
}
