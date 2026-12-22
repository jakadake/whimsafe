// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.DebtPayoffCalculator
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.PayoffStrategy
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Adversarial & non-standard workflow test suite paired with fixtures in
 * app/src/test/resources/fixtures/.
 */
class AdversarialEdgeCaseTest {

    @Test
    fun negativeCorruptReservesBillsAndCushionNeverInflateWhimBalance() {
        val accounts = listOf(
            AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 100_000L, reservedCents = -25_000L)
        )
        val bills = listOf(
            RecurringBillEntity(id = 1, name = "Corrupt Bill", amountCents = -10_000L, dueDayOfMonth = 1, accountId = 1, isPaidThisCycle = false)
        )
        val settings = UserFinanceSettings(daysUntilNextPayday = 5, safetyCushionCents = -15_000L)

        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, emptyList(), emptyList(), settings)
        assertEquals(100_000L, breakdown.safeToSpendWhimCents)
    }

    @Test
    fun negativeImpulsePriceDoesNotAddMoneyOrNegativeInterest() {
        val accounts = listOf(
            AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 100_000L)
        )
        val debts = listOf(
            DebtEntity(id = 1, name = "Card", lender = "Chase", balanceCents = 50_000L, aprPercent = 24.0, minimumPaymentCents = 0L, dueDayOfMonth = 15, isPaidThisCycle = true)
        )
        val breakdown = WhimBalanceCalculator.calculate(accounts, emptyList(), debts, emptyList(), UserFinanceSettings(safetyCushionCents = 0L))
        val eval = WhimBalanceCalculator.evaluateImpulseBuy(-5_000L, breakdown, debts)
        assertEquals(0L, eval.amountCents)
        assertEquals(100_000L, eval.remainingWhimAfterCents)
        assertEquals(0L, eval.annualDebtInterestSavedIfRedirectedCents)
    }

    @Test
    fun splitAcrossTwoCheckingAccountsReturnsCautionSplitMessage() {
        val accounts = listOf(
            AccountEntity(id = 1, name = "Checking A", institution = "Chase", type = AccountType.CHECKING, balanceCents = 25_000L),
            AccountEntity(id = 2, name = "Checking B", institution = "Ally", type = AccountType.CHECKING, balanceCents = 25_000L)
        )
        val breakdown = WhimBalanceCalculator.calculate(accounts, emptyList(), emptyList(), emptyList(), UserFinanceSettings(safetyCushionCents = 0L))
        val eval = WhimBalanceCalculator.evaluateImpulseBuy(40_000L, breakdown, emptyList())
        assertEquals(ImpulseVerdict.CAUTION_TIGHT, eval.verdict)
        assertTrue(eval.headline.contains("Split", ignoreCase = true))
    }

    @Test
    fun negativeAmortizationPredatoryDebtFlagsPayoffImpossible() {
        val predatory = listOf(
            DebtEntity(id = 1, name = "Payday Loan", lender = "Lender", balanceCents = 1_000_000L, aprPercent = 36.0, minimumPaymentCents = 15_000L, dueDayOfMonth = 1)
        )
        val result = DebtPayoffCalculator.simulate(predatory, extraMonthlyPaymentCents = 0L, PayoffStrategy.AVALANCHE)
        assertFalse(result.isPayoffPossible)
        assertEquals(-1, result.monthsToDebtFree)
    }

    @Test
    fun negativeAprIsClampedToZeroPercent() {
        val corrupt = listOf(
            DebtEntity(id = 1, name = "Corrupt Loan", lender = "Bank", balanceCents = 100_000L, aprPercent = -10.0, minimumPaymentCents = 10_000L, dueDayOfMonth = 1)
        )
        val result = DebtPayoffCalculator.simulate(corrupt, extraMonthlyPaymentCents = 0L, PayoffStrategy.AVALANCHE)
        assertTrue(result.isPayoffPossible)
        assertEquals(10, result.monthsToDebtFree)
        assertEquals(0L, result.totalInterestPaidCents)
    }

    @Test
    fun adversarialCsvWithBomEscapedQuotesTrailingMinusAndMidHeaderParsesCleanly() {
        val csv = this::class.java.classLoader
            ?.getResource("fixtures/bank_statement_adversarial.csv")
            ?.readText()
            ?: error("Missing fixture bank_statement_adversarial.csv")

        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        assertEquals(4, parsed.transactions.size)
        assertTrue(parsed.transactions.any { it.merchant.contains("Joe's \"Best\" Diner") })
        assertTrue(parsed.transactions.any { it.merchant.contains("Mainframe Utility") && it.amountCents == 4_500L && it.type == TransactionType.EXPENSE })
    }

    @Test
    fun debitCreditColumnsClassifyUnrecognizedDebitAsExpense() {
        val csv = this::class.java.classLoader
            ?.getResource("fixtures/bank_statement_debit_credit.csv")
            ?.readText()
            ?: error("Missing fixture bank_statement_debit_credit.csv")

        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        val bodega = parsed.transactions.first { it.merchant.contains("Corner Bodega") }
        assertEquals(TransactionType.EXPENSE, bodega.type)
        assertEquals(1_850L, bodega.amountCents)
    }

    @Test
    fun zeroIncomeDoesNotFabricatePhantomBudget() {
        val plan = LocalFinancialAnalyzer.generateBudget(0L, emptyList(), emptyList(), BudgetStrategy.BALANCED_50_30_20)
        assertEquals(0L, plan.categories.sumOf { it.monthlyLimitCents })
        assertTrue(plan.summary.contains("$0.00"))
    }

    @Test
    fun quickQaParsesCurrencyWithCommasAndIgnoresOrdinalsAndQuantities() {
        assertEquals(125_050L, LocalFinancialAnalyzer.extractPriceCentsFromQuery("Can I afford a 2nd pair of boots for $1,250.50?"))
        assertEquals(4_500L, LocalFinancialAnalyzer.extractPriceCentsFromQuery("Can I buy 3 shirts for $45?"))
    }
}
