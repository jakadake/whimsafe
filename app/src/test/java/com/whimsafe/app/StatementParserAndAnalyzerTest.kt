// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementParserAndAnalyzerTest {

    @Test
    fun parsesCsvWithQuotesAndParenthesesNegatives() {
        val csv = """
            Date,Description,Amount
            2026-12-01,"Starbucks, Store #104",(7.50)
            2026-12-02,Trader Joe's,-85.00
            2026-12-02,Netflix Subscription,-17.99
            2026-12-03,Direct Deposit Payroll,2500.00
        """.trimIndent()

        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        assertEquals(4, parsed.transactions.size)
        assertEquals(250_000L, parsed.totalInflowCents)
        assertEquals(11_049L, parsed.totalOutflowCents)
        assertEquals(2_549L, parsed.frivolousSpendCents) // Starbucks + Netflix

        val report = LocalFinancialAnalyzer.analyzeStatementText(csv, targetAccountId = 1L)
        assertTrue(report.topLeaks.isNotEmpty())
        assertTrue(report.subscriptionFlags.any { it.contains("Netflix") })
    }

    @Test
    fun generatesDistinctBudgetsPerStrategy() {
        val bills = listOf(RecurringBillEntity(name = "Rent", amountCents = 140_000L, dueDayOfMonth = 1, accountId = 1))
        val debts = listOf(DebtEntity(name = "Card", lender = "Chase", balanceCents = 100_000L, aprPercent = 24.0, minimumPaymentCents = 5_000L, dueDayOfMonth = 15))

        val debtPlan = LocalFinancialAnalyzer.generateBudget(480_000L, bills, debts, BudgetStrategy.DEBT_CRUSHER)
        val whimPlan = LocalFinancialAnalyzer.generateBudget(480_000L, bills, debts, BudgetStrategy.WHIM_MAXIMIZER)

        val debtExtra = debtPlan.categories.first { it.name == "Extra Debt Paydown" }.monthlyLimitCents
        val whimExtra = whimPlan.categories.first { it.name == "Extra Debt Paydown" }.monthlyLimitCents
        assertTrue(debtExtra > whimExtra)
    }

    @Test
    fun localQuickQaAnswersAffordabilityQuestion() {
        val breakdown = WhimBalanceCalculator.calculate(emptyList(), emptyList(), emptyList(), emptyList(), UserFinanceSettings())
        val reply = LocalFinancialAnalyzer.answerQuickQuestion("Can I afford a $120 jacket?", breakdown, emptyList(), emptyList())
        assertTrue(reply.contains("Skip", ignoreCase = true) || reply.contains("Over budget", ignoreCase = true))
    }
}
