// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserFinanceSettingsCodec
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive 3-Round + E2E JUnit 4 suite for the Local AI "Get a Second Opinion"
 * Risk Profile Switcher (`Risk-Averse`, `Medium Risk`, `High Risk`).
 */
class SecondOpinionRiskProfileTest {

    private fun sampleVault() = Triple(
        // Safe-to-Spend Whim Balance = $1,000 ($1,500 checking - $100 reserve - $200 bills - $200 cushion)
        WhimBalanceCalculator.calculate(
            accounts = listOf(AccountEntity(1L, "Checking", "Local CU", AccountType.CHECKING, 150_000L, 10_000L)),
            bills = listOf(RecurringBillEntity(1L, "Internet", 20_000L, 15, 1L, isPaidThisCycle = false)),
            debts = listOf(DebtEntity(1L, "Rewards Card", "Demo Bank", 200_000L, 16.5, 5_000L, 20, isPaidThisCycle = true)),
            budgets = emptyList(),
            settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 20_000L)
        ),
        listOf(DebtEntity(1L, "Rewards Card", "Demo Bank", 200_000L, 16.5, 5_000L, 20, isPaidThisCycle = true)),
        listOf(TransactionEntity(1L, 1L, "Coffee Shop", "Dining & Coffee", 10_000L, TransactionType.EXPENSE, isFrivolous = true))
    )

    // --- Round 1: Intended Use ---

    @Test
    fun otherProfiles_returnsExactTwoAlternatives() {
        assertEquals(listOf(AiRiskProfile.MEDIUM_RISK, AiRiskProfile.HIGH_RISK), AiRiskProfile.RISK_AVERSE.otherProfiles())
        assertEquals(listOf(AiRiskProfile.RISK_AVERSE, AiRiskProfile.HIGH_RISK), AiRiskProfile.MEDIUM_RISK.otherProfiles())
        assertEquals(listOf(AiRiskProfile.RISK_AVERSE, AiRiskProfile.MEDIUM_RISK), AiRiskProfile.HIGH_RISK.otherProfiles())
    }

    @Test
    fun settingsCodec_v3RoundTripsAllRiskProfiles() {
        AiRiskProfile.entries.forEach { profile ->
            val original = UserFinanceSettings(aiRiskProfile = profile)
            val encoded = UserFinanceSettingsCodec.serialize(original)
            val decoded = UserFinanceSettingsCodec.deserialize(encoded)
            assertEquals(profile, decoded.aiRiskProfile)
        }
    }

    @Test
    fun affordabilityQuery_producesDistinctRecommendationsAcrossAllThreeLenses() {
        val (breakdown, debts, txs) = sampleVault()
        // $800 purchase = 80% of $1,000 safe whim balance (above Risk-Averse 35% and Medium 75%, inside High Risk 90%)
        val question = "Can I afford $800?"

        val averse = LocalFinancialAnalyzer.answerQuickQuestion(question, breakdown, debts, txs, AiRiskProfile.RISK_AVERSE)
        val medium = LocalFinancialAnalyzer.answerQuickQuestion(question, breakdown, debts, txs, AiRiskProfile.MEDIUM_RISK)
        val high = LocalFinancialAnalyzer.answerQuickQuestion(question, breakdown, debts, txs, AiRiskProfile.HIGH_RISK)

        assertTrue("Expected Risk-Averse cool-off guidance: $averse", averse.contains("Cool-Off", ignoreCase = true))
        assertTrue("Expected Medium Risk tight-fit caution: $medium", medium.contains("Tight fit", ignoreCase = true))
        assertTrue("Expected High Risk green light with protected floor note: $high", high.contains("Green Light", ignoreCase = true) && high.contains("protected", ignoreCase = true))
        assertNotEquals(averse, medium)
        assertNotEquals(medium, high)
    }

    // --- Round 2: Edge Cases ---

    @Test
    fun settingsCodec_v1AndV2BlobsBackwardCompatiblyDefaultToMediumRisk() {
        val v1Blob = "490000|9|20000|gemma3-1b-it-int4.task|AUTO_LOCAL"
        val v2Blob = "490000|9|20000|gemma3-1b-it-int4.task|AUTO_LOCAL|BIWEEKLY|2026-12-04|true|false"

        assertEquals(AiRiskProfile.MEDIUM_RISK, UserFinanceSettingsCodec.deserialize(v1Blob).aiRiskProfile)
        assertEquals(AiRiskProfile.MEDIUM_RISK, UserFinanceSettingsCodec.deserialize(v2Blob).aiRiskProfile)
    }

    @Test
    fun emptyVaultAndZeroDollarQuery_handleAllLensesGracefully() {
        val emptyBreakdown = WhimBalanceCalculator.calculate(emptyList(), emptyList(), emptyList(), emptyList(), UserFinanceSettings())
        AiRiskProfile.entries.forEach { profile ->
            val emptyAns = LocalFinancialAnalyzer.answerQuickQuestion("How am I doing?", emptyBreakdown, emptyList(), emptyList(), profile)
            assertTrue(emptyAns.contains(profile.label))
            val zeroAns = LocalFinancialAnalyzer.answerQuickQuestion("Can I afford $0?", emptyBreakdown, emptyList(), emptyList(), profile)
            assertTrue(zeroAns.contains(profile.label))
        }
    }

    // --- Round 3: Adversarial & Safety Floor ---

    @Test
    fun highRiskModel_neverPermitsBreachingProtectedBillsOrReserves() {
        val (breakdown, debts, txs) = sampleVault()
        // $1,200 exceeds $1,000 safe whim balance by $200 — MUST be blocked even in HIGH_RISK!
        val highRiskOverBudget = LocalFinancialAnalyzer.answerQuickQuestion(
            "Can I afford $1200?",
            breakdown,
            debts,
            txs,
            AiRiskProfile.HIGH_RISK
        )
        assertTrue("High Risk must hard-block over-budget purchases: $highRiskOverBudget", highRiskOverBudget.contains("Skip for now", ignoreCase = true))
        assertTrue("High Risk must cite protected floor: $highRiskOverBudget", highRiskOverBudget.contains("off-limits", ignoreCase = true))
        assertFalse(highRiskOverBudget.contains("Green Light", ignoreCase = true))
    }

    @Test
    fun corruptAndInjectedRiskProfileBlob_failsSafeToMediumRisk() {
        assertEquals(AiRiskProfile.MEDIUM_RISK, AiRiskProfile.fromRaw(null))
        assertEquals(AiRiskProfile.MEDIUM_RISK, AiRiskProfile.fromRaw("UNKNOWN_MODEL"))
        assertEquals(AiRiskProfile.MEDIUM_RISK, AiRiskProfile.fromRaw("HIGH_RISK|INJECTED"))
        val corruptBlob = "490000|9|20000|model.task|AUTO_LOCAL|MANUAL||true|false|NOT_A_PROFILE"
        assertEquals(AiRiskProfile.MEDIUM_RISK, UserFinanceSettingsCodec.deserialize(corruptBlob).aiRiskProfile)
    }

    // --- End-to-End Comparison Flow ---

    @Test
    fun endToEndSecondOpinionComparison_debtAndLeaksDifferMeaningfully() {
        val (breakdown, debts, txs) = sampleVault()

        val debtAverse = LocalFinancialAnalyzer.answerQuickQuestion("How should I pay off debt?", breakdown, debts, txs, AiRiskProfile.RISK_AVERSE)
        val debtHigh = LocalFinancialAnalyzer.answerQuickQuestion("How should I pay off debt?", breakdown, debts, txs, AiRiskProfile.HIGH_RISK)
        assertTrue(debtAverse.contains("+$300/mo"))
        assertTrue(debtHigh.contains("24%"))

        val leakAverse = LocalFinancialAnalyzer.answerQuickQuestion("Where am I leaking money?", breakdown, debts, txs, AiRiskProfile.RISK_AVERSE)
        val leakHigh = LocalFinancialAnalyzer.answerQuickQuestion("Where am I leaking money?", breakdown, debts, txs, AiRiskProfile.HIGH_RISK)
        assertTrue(leakAverse.contains("35%"))
        assertTrue(leakHigh.contains("15%"))
    }
}
