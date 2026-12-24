// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.domain.CoolOffPolicy
import com.whimsafe.shared.domain.DebtPayoffCalculator
import com.whimsafe.shared.domain.MerchantDictionaryEngine
import com.whimsafe.shared.domain.SharedImpulseVerdict
import com.whimsafe.shared.domain.SharedPayoffStrategy
import com.whimsafe.shared.domain.WhimBalanceCalculator
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedCoolOffItem
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal
import com.whimsafe.shared.security.DataAnonymizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedCoreEnginesTest {

    @Test
    fun dataAnonymizerRedactsPiiAndPreservesWordBoundaries() {
        assertEquals(
            "SSN [SSN_REDACTED] [DOB_REDACTED] email [EMAIL_REDACTED] phone [PHONE_REDACTED]",
            DataAnonymizer.anonymizeForAiPrompt(
                "SSN 123-45-6789 DOB: 1990-05-14 email jane@example.com phone +16125550199"
            )
        )
        assertEquals(
            "Entity_1 automatically transferred funds from Entity_1 savings.",
            DataAnonymizer.anonymizeForAiPrompt(
                "Ally automatically transferred funds from Ally savings.",
                sensitiveEntityNames = listOf("Ally")
            )
        )
    }

    @Test
    fun whimBalanceMatchesGoldenVectorAndSavingsGoalNoDoubleDeduction() {
        val accounts = listOf(
            SharedAccount(
                id = 1L,
                name = "Primary Checking",
                institution = "Northstar Bank",
                type = SharedAccountType.CHECKING,
                balanceCents = 250_000L,
                reservedCents = 20_000L,
                includeInWhimBalance = true
            ),
            SharedAccount(
                id = 2L,
                name = "Emergency Savings",
                institution = "Northstar Bank",
                type = SharedAccountType.SAVINGS,
                balanceCents = 100_000L,
                reservedCents = 0L,
                includeInWhimBalance = false
            )
        )
        val bills = listOf(
            SharedRecurringBill(1L, "Rent", 120_000L, 1, 1L, isPaidThisCycle = false)
        )
        val debts = listOf(
            SharedDebt(1L, "Visa Card", "Northstar", 300_000L, 21.99, 15_000L, 15, isPaidThisCycle = false)
        )
        val budgets = listOf(
            SharedBudgetCategory(1L, "Groceries", SharedBudgetGroup.NEEDS, 40_000L, 15_000L)
        )
        val settings = SharedFinanceSettings(safetyCushionCents = 30_000L, daysUntilNextPayday = 10)

        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, debts, budgets, settings)
        assertEquals(40_000L, breakdown.safeToSpendWhimCents)
        assertEquals(4_000L, breakdown.dailyWhimAllowanceCents)
        assertEquals(
            SharedImpulseVerdict.SAFE_YES,
            WhimBalanceCalculator.evaluateImpulseBuy(5_000L, breakdown, debts).verdict
        )
        assertEquals(
            SharedImpulseVerdict.WAIT_NO,
            WhimBalanceCalculator.evaluateImpulseBuy(50_000L, breakdown, debts).verdict
        )

        // Mid-cycle savings goal contribution reduces remaining cycle deduction dollar-for-dollar
        val goal = SharedSavingsGoal(
            id = 1L,
            name = "Vacation",
            targetAmountCents = 100_000L,
            currentSavedCents = 25_000L,
            monthlyContributionCents = 20_000L,
            contributedThisCycleCents = 15_000L
        )
        assertEquals(5_000L, goal.activeCycleDeductionCents)
        val withGoal = WhimBalanceCalculator.calculate(accounts, bills, debts, budgets, settings, listOf(goal))
        assertEquals(35_000L, withGoal.safeToSpendWhimCents)
    }

    @Test
    fun debtPayoffAvalancheSavesInterestAndDetectsNegativeAmortization() {
        val debts = listOf(
            SharedDebt(1L, "Store Card", "Store", 200_000L, 28.0, 6_000L, 10),
            SharedDebt(2L, "Auto Loan", "Credit Union", 150_000L, 6.0, 5_000L, 20)
        )
        val comparison = DebtPayoffCalculator.compareStrategies(debts, extraMonthlyPaymentCents = 10_000L)
        assertTrue(comparison.avalanche.isPayoffPossible)
        assertTrue(comparison.snowball.isPayoffPossible)
        assertTrue(comparison.interestSavedByAvalancheCents > 0L)
        assertEquals("Store Card", comparison.avalanche.payoffOrderNames.first())

        val predatory = listOf(
            SharedDebt(3L, "Predatory", "Lender", 1_000_000L, 36.0, 10_000L, 5)
        )
        val impossible = DebtPayoffCalculator.simulate(predatory, 0L, SharedPayoffStrategy.AVALANCHE)
        assertFalse(impossible.isPayoffPossible)
        assertEquals(-1, impossible.monthsToDebtFree)
    }

    @Test
    fun coolOffPolicySanitizesFormatsAndSorts() {
        assertEquals("Parked Impulse", CoolOffPolicy.sanitizeItemName("   \u0000\t\n  "))
        assertEquals("Noise Headphones", CoolOffPolicy.sanitizeItemName("Noise\u0007   Headphones"))

        val ready = SharedCoolOffItem(1L, "Item A", 5_000L, createdEpochMs = 0L, expiresEpochMs = 1_000L)
        val cooling = SharedCoolOffItem(2L, "Item B", 5_000L, createdEpochMs = 0L, expiresEpochMs = 10_000_000L)
        assertEquals("Ready to Decide", CoolOffPolicy.formatCountdown(ready, nowEpochMs = 2_000L))
        assertEquals(listOf(1L, 2L), CoolOffPolicy.sortForDisplay(listOf(cooling, ready), nowEpochMs = 2_000L).map { it.id })
    }

    @Test
    fun merchantDictionaryNormalizesAndMatchesLongestRule() {
        assertEquals("corner cafe", MerchantDictionaryEngine.normalizeMerchant("SQ *CORNER CAFE #1042"))
        val rules = listOf(
            SharedMerchantRule(1L, "cafe", "Cafe", "Dining & Coffee", true),
            SharedMerchantRule(2L, "corner cafe", "Corner Cafe", "Impulse & Fun", true)
        )
        val matched = MerchantDictionaryEngine.matchLearnedRule("SQ *CORNER CAFE #1042", rules)
        assertNotNull(matched)
        assertEquals("corner cafe", matched.normalizedPattern)
    }
}
