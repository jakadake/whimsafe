// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhimBalanceCalculatorTest {

    private fun baseAccounts() = listOf(
        AccountEntity(id = 1, name = "Everyday Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 200_000L, reservedCents = 20_000L),
        AccountEntity(id = 2, name = "Bills Checking", institution = "Ally", type = AccountType.CHECKING, balanceCents = 150_000L, reservedCents = 0L),
        AccountEntity(id = 3, name = "Emergency HYSA", institution = "Marcus", type = AccountType.SAVINGS, balanceCents = 600_000L, reservedCents = 600_000L, includeInWhimBalance = false),
        AccountEntity(id = 4, name = "Rewards Card", institution = "Chase", type = AccountType.CREDIT_CARD, balanceCents = 80_000L, creditLimitCents = 500_000L, includeInWhimBalance = false)
    )

    @Test
    fun calculatesWaterfallAndDailyWhimAllowanceAccurately() {
        val bills = listOf(
            RecurringBillEntity(id = 1, name = "Rent", amountCents = 140_000L, dueDayOfMonth = 1, accountId = 2, isPaidThisCycle = false),
            RecurringBillEntity(id = 2, name = "Streaming", amountCents = 2_000L, dueDayOfMonth = 5, accountId = 1, isPaidThisCycle = true)
        )
        val debts = listOf(
            DebtEntity(id = 1, name = "Visa", lender = "Chase", balanceCents = 80_000L, aprPercent = 24.0, minimumPaymentCents = 5_000L, dueDayOfMonth = 15)
        )
        val budgets = listOf(
            BudgetCategoryEntity(id = 1, name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 40_000L, spentThisMonthCents = 20_000L),
            BudgetCategoryEntity(id = 2, name = "Dining", group = BudgetGroup.WANTS, monthlyLimitCents = 20_000L, spentThisMonthCents = 5_000L)
        )
        val settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 15_000L)

        // Liquid = 3500; Reserves = 200; Unpaid Bills = 1400; DebtMin = 50; NeedsLeft = 200; Cushion = 150 -> Safe = 1500
        val breakdown = WhimBalanceCalculator.calculate(baseAccounts(), bills, debts, budgets, settings)
        assertEquals(350_000L, breakdown.totalLiquidCashCents)
        assertEquals(140_000L, breakdown.unpaidBillsCents)
        assertEquals(150_000L, breakdown.safeToSpendWhimCents)
        assertEquals(15_000L, breakdown.dailyWhimAllowanceCents)
    }

    @Test
    fun evaluateImpulseReturnsSafeCautionAndWaitVerdicts() {
        val bills = listOf(
            RecurringBillEntity(id = 1, name = "Rent", amountCents = 140_000L, dueDayOfMonth = 1, accountId = 2, isPaidThisCycle = false)
        )
        val debts = listOf(
            DebtEntity(id = 1, name = "Store Card", lender = "Target", balanceCents = 50_000L, aprPercent = 28.0, minimumPaymentCents = 3_000L, dueDayOfMonth = 15)
        )
        val settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 17_000L)
        // Liquid = 3500; Reserves = 200; Bills = 1400; DebtMin = 30; Cushion = 170 -> Safe = 1700
        val breakdown = WhimBalanceCalculator.calculate(baseAccounts(), bills, debts, emptyList(), settings)

        val safe = WhimBalanceCalculator.evaluateImpulseBuy(50_000L, breakdown, debts)
        assertEquals(ImpulseVerdict.SAFE_YES, safe.verdict)
        assertEquals("Everyday Checking", safe.recommendedAccount?.account?.name)
        assertEquals(14_000L, safe.annualDebtInterestSavedIfRedirectedCents) // $500 * 28% = $140

        val tight = WhimBalanceCalculator.evaluateImpulseBuy(140_000L, breakdown, debts)
        assertEquals(ImpulseVerdict.CAUTION_TIGHT, tight.verdict)

        val over = WhimBalanceCalculator.evaluateImpulseBuy(200_000L, breakdown, debts)
        assertEquals(ImpulseVerdict.WAIT_NO, over.verdict)
        assertTrue(over.remainingWhimAfterCents < 0L)
    }

    @Test
    fun clampsZeroDaysUntilPaydayAndZeroSafeToSpend() {
        val accounts = listOf(
            AccountEntity(id = 1, name = "Checking", institution = "Bank", type = AccountType.CHECKING, balanceCents = 50_000L)
        )
        val bills = listOf(
            RecurringBillEntity(id = 1, name = "Rent", amountCents = 100_000L, dueDayOfMonth = 1, accountId = 1, isPaidThisCycle = false)
        )
        val settings = UserFinanceSettings(daysUntilNextPayday = 0, safetyCushionCents = 10_000L)

        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, emptyList(), emptyList(), settings)
        assertEquals(0L, breakdown.safeToSpendWhimCents)
        assertEquals(1, breakdown.daysUntilPayday)
        assertEquals(0L, breakdown.dailyWhimAllowanceCents)
    }
}
