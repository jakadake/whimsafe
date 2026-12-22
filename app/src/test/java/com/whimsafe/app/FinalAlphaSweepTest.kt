// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.ProfileDraft
import com.whimsafe.app.domain.SetupStep
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.DataAnonymizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** End-to-end cross-feature sweep for v1.1.1-alpha release sign-off. */
class FinalAlphaSweepTest {

    @Test
    fun endToEndOnboardingPdfImportToImpulseAndAnonymizedAiFlow() {
        val today = LocalDate.of(2026, 12, 3)
        val profile = ProfileDraft(
            fullName = "Jacob Haapoja",
            usernameOrEmail = "jacob@example.com",
            password = "AlphaVault2026!",
            confirmPassword = "AlphaVault2026!",
            dateOfBirthIso = "1995-06-15",
            streetAddress = "123 Maple St",
            city = "Maplewood",
            stateRegion = "MN",
            postalCode = "55109"
        )
        var setup = InitialSetupState(
            profile = profile,
            startingCheckingBalanceCents = 300_000L,
            monthlyNetIncomeCents = 520_000L,
            safetyCushionCents = 20_000L,
            daysUntilNextPayday = 10
        )
        setup = InitialSetupStateMachine.nextStep(setup, today)
        assertEquals(SetupStep.BANKS_AND_DOCUMENTS, setup.step)

        val pdfText = "Internet Statement\nTotal Due: $1,250.00\nDue Date: 2026-12-20\n2026-12-01 Starbucks -6.50"
        val doc = DocumentImportParser.parseExtractedPdfText(pdfText, "Rent_Bill.pdf", targetAccountId = 1L)
        setup = InitialSetupStateMachine.attachImportedDocument(setup, doc)
        assertEquals(1, setup.importedBills.size)
        assertEquals(125_000L, setup.importedBills.first().amountCents)

        val accounts = listOf(AccountEntity(id = 1L, name = setup.startingCheckingName, institution = "Ally", type = AccountType.CHECKING, balanceCents = setup.startingCheckingBalanceCents))
        val bills = setup.importedBills.map { RecurringBillEntity(name = it.name, amountCents = it.amountCents, dueDayOfMonth = it.dueDay, accountId = 1L) }
        val debts = listOf(DebtEntity(name = "Card", lender = "Chase", balanceCents = 50_000L, aprPercent = 24.0, minimumPaymentCents = 5_000L, dueDayOfMonth = 15))
        val plan = LocalFinancialAnalyzer.generateBudget(setup.monthlyNetIncomeCents, bills, debts, BudgetStrategy.BALANCED_50_30_20)
        assertTrue(plan.categories.sumOf { it.monthlyLimitCents } > 0L)

        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, debts, emptyList(), UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 20_000L))
        assertEquals(150_000L, breakdown.safeToSpendWhimCents)
        assertEquals(ImpulseVerdict.SAFE_YES, WhimBalanceCalculator.evaluateImpulseBuy(30_000L, breakdown, debts).verdict)

        val anonymized = DataAnonymizer.anonymizeForAiPrompt(
            "DOB: 1995-06-15 Chase balance $3,000.00",
            sensitiveEntityNames = listOf("Chase")
        )
        assertFalse(anonymized.contains("1995-06-15"))
        assertFalse(anonymized.contains("Chase"))
    }

    @Test
    fun statementParserEnforcesMaxRowCapWithoutCrash() {
        val hugeCsv = buildString {
            appendLine("Date,Description,Amount")
            repeat(5_050) { i -> appendLine("2026-12-01,Coffee Shop #$i,-5.00") }
        }
        val parsed = StatementParser.parseCsv(hugeCsv, targetAccountId = 1L)
        assertTrue(parsed.transactions.size <= StatementParser.MAX_ROWS)
    }
}
