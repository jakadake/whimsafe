// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.SharedAccountSpendingCushion
import com.whimsafe.shared.domain.SharedBalanceBreakdown
import com.whimsafe.shared.domain.SharedImpulseVerdict
import com.whimsafe.shared.domain.WhimBalanceCalculator as SharedWhimBalanceCalculator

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

/**
 * Android Room-facing adapter delegating all Safe-to-Spend math to `:shared` [SharedWhimBalanceCalculator].
 */
object WhimBalanceCalculator {

    fun calculate(
        accounts: List<AccountEntity>,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        budgets: List<BudgetCategoryEntity>,
        settings: UserFinanceSettings,
        savingsGoals: List<SavingsGoalEntity> = emptyList()
    ): BalanceBreakdown {
        val shared = SharedWhimBalanceCalculator.calculate(
            accounts = accounts.map { it.toShared() },
            bills = bills.map { it.toShared() },
            debts = debts.map { it.toShared() },
            budgets = budgets.map { it.toShared() },
            settings = settings.toShared(),
            savingsGoals = savingsGoals.map { it.toShared() }
        )
        return BalanceBreakdown(
            totalLiquidCashCents = shared.totalLiquidCashCents,
            accountReservesCents = shared.accountReservesCents,
            unpaidBillsCents = shared.unpaidBillsCents,
            unpaidDebtMinimumsCents = shared.unpaidDebtMinimumsCents,
            remainingNeedsBudgetCents = shared.remainingNeedsBudgetCents,
            savingsGoalDeductionsCents = shared.savingsGoalDeductionsCents,
            safetyCushionCents = shared.safetyCushionCents,
            safeToSpendWhimCents = shared.safeToSpendWhimCents,
            dailyWhimAllowanceCents = shared.dailyWhimAllowanceCents,
            daysUntilPayday = shared.daysUntilPayday,
            accountCushions = shared.accountCushions.map {
                AccountSpendingCushion(
                    account = it.account.toEntity(),
                    earmarkedBillsCents = it.earmarkedBillsCents,
                    freeToSpendCents = it.freeToSpendCents
                )
            },
            totalDebtCents = shared.totalDebtCents,
            netWorthCashMinusDebtCents = shared.netWorthCashMinusDebtCents
        )
    }

    fun evaluateImpulseBuy(
        amountCents: Long,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>
    ): ImpulseEvaluation {
        val sharedBreakdown = SharedBalanceBreakdown(
            totalLiquidCashCents = breakdown.totalLiquidCashCents,
            accountReservesCents = breakdown.accountReservesCents,
            unpaidBillsCents = breakdown.unpaidBillsCents,
            unpaidDebtMinimumsCents = breakdown.unpaidDebtMinimumsCents,
            remainingNeedsBudgetCents = breakdown.remainingNeedsBudgetCents,
            savingsGoalDeductionsCents = breakdown.savingsGoalDeductionsCents,
            safetyCushionCents = breakdown.safetyCushionCents,
            safeToSpendWhimCents = breakdown.safeToSpendWhimCents,
            dailyWhimAllowanceCents = breakdown.dailyWhimAllowanceCents,
            daysUntilPayday = breakdown.daysUntilPayday,
            accountCushions = breakdown.accountCushions.map {
                SharedAccountSpendingCushion(
                    account = it.account.toShared(),
                    earmarkedBillsCents = it.earmarkedBillsCents,
                    freeToSpendCents = it.freeToSpendCents
                )
            },
            totalDebtCents = breakdown.totalDebtCents,
            netWorthCashMinusDebtCents = breakdown.netWorthCashMinusDebtCents
        )
        val sharedEval = SharedWhimBalanceCalculator.evaluateImpulseBuy(
            amountCents = amountCents,
            breakdown = sharedBreakdown,
            debts = debts.map { it.toShared() }
        )
        return ImpulseEvaluation(
            amountCents = sharedEval.amountCents,
            verdict = when (sharedEval.verdict) {
                SharedImpulseVerdict.SAFE_YES -> ImpulseVerdict.SAFE_YES
                SharedImpulseVerdict.CAUTION_TIGHT -> ImpulseVerdict.CAUTION_TIGHT
                SharedImpulseVerdict.WAIT_NO -> ImpulseVerdict.WAIT_NO
            },
            headline = sharedEval.headline,
            detail = sharedEval.detail,
            recommendedAccount = sharedEval.recommendedAccount?.let {
                AccountSpendingCushion(
                    account = it.account.toEntity(),
                    earmarkedBillsCents = it.earmarkedBillsCents,
                    freeToSpendCents = it.freeToSpendCents
                )
            },
            remainingWhimAfterCents = sharedEval.remainingWhimAfterCents,
            equivalentDaysOfWhim = sharedEval.equivalentDaysOfWhim,
            annualDebtInterestSavedIfRedirectedCents = sharedEval.annualDebtInterestSavedIfRedirectedCents,
            highestAprDebtName = sharedEval.highestAprDebtName
        )
    }
}
