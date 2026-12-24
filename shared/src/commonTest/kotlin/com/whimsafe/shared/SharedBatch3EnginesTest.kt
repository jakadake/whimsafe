// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.ai.AiStarterPrompts
import com.whimsafe.shared.ai.LocalFinancialAnalyzer
import com.whimsafe.shared.ai.LocalModelCatalog
import com.whimsafe.shared.ai.SharedAiRiskProfile
import com.whimsafe.shared.ai.SharedBudgetStrategy
import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.data.UserFinanceSettingsCodec
import com.whimsafe.shared.data.VaultSnapshotCodec
import com.whimsafe.shared.domain.WhimBalanceCalculator
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedCoolOffItem
import com.whimsafe.shared.model.SharedCoolOffStatus
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedImpulseDecision
import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedPaydayScheduleType
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedBatch3EnginesTest {

    @Test
    fun settingsCodecSupportsV1CompatV3RoundTripAndIsoDates() {
        assertTrue(UserFinanceSettingsCodec.isValidIsoDate("2024-02-29"))
        assertFalse(UserFinanceSettingsCodec.isValidIsoDate("2026-02-30"))
        assertFalse(UserFinanceSettingsCodec.isValidIsoDate("2025-02-29"))
        assertFalse(UserFinanceSettingsCodec.isValidIsoDate("1999-12-31"))

        val v1 = UserFinanceSettingsCodec.deserialize("500000|14|30000|custom.task|FAST_HEURISTIC")
        assertEquals(500_000L, v1.monthlyNetIncomeCents)
        assertEquals(14, v1.daysUntilNextPayday)
        assertEquals(SharedPaydayScheduleType.MANUAL, v1.paydayScheduleType)
        assertEquals(SharedAiRiskProfile.MEDIUM_RISK, v1.aiRiskProfile)

        val v3 = SharedFinanceSettings(
            monthlyNetIncomeCents = 610_000L,
            daysUntilNextPayday = 7,
            safetyCushionCents = 45_000L,
            localLlmModelPath = "bad|model\nname.task",
            preferredAiMode = "AUTO_LOCAL",
            paydayScheduleType = SharedPaydayScheduleType.BIWEEKLY,
            paydayAnchorDateIso = "2026-12-25",
            adjustPaydayForWeekends = false,
            waterfallExpanded = true,
            aiRiskProfile = SharedAiRiskProfile.RISK_AVERSE
        )
        val roundTripped = UserFinanceSettingsCodec.deserialize(UserFinanceSettingsCodec.serialize(v3))
        assertEquals(610_000L, roundTripped.monthlyNetIncomeCents)
        assertEquals("badmodelname.task", roundTripped.localLlmModelPath)
        assertEquals(SharedPaydayScheduleType.BIWEEKLY, roundTripped.paydayScheduleType)
        assertEquals("2026-12-25", roundTripped.paydayAnchorDateIso)
        assertFalse(roundTripped.adjustPaydayForWeekends)
        assertTrue(roundTripped.waterfallExpanded)
        assertEquals(SharedAiRiskProfile.RISK_AVERSE, roundTripped.aiRiskProfile)
    }

    @Test
    fun vaultSnapshotCodecRoundTripsAllTablesWithUnicodeAndEscapes() {
        val original = SharedVaultSnapshot(
            schemaVersion = 5,
            exportedAtEpochMs = 1_766_500_000_000L,
            accounts = listOf(
                SharedAccount(1L, "Checking \"Main\"", "Northstar\\Bank", SharedAccountType.CHECKING, 250_000L, 20_000L, 0L, true, 100L)
            ),
            transactions = listOf(
                SharedTransaction(
                    id = 10L,
                    accountId = 1L,
                    merchant = "Café ☕ \"Downtown\"",
                    category = "Dining & Coffee",
                    amountCents = 1_450L,
                    type = SharedTransactionType.EXPENSE,
                    isFrivolous = true,
                    note = "Line1\nLine2\t\u0007",
                    epochMs = 200L,
                    source = SharedTransactionSource.RECONCILED_WHIM,
                    isReconciled = true,
                    originalWhimAmountCents = 1_200L,
                    importFingerprint = "abc123"
                )
            ),
            budgets = listOf(SharedBudgetCategory(2L, "Groceries", SharedBudgetGroup.NEEDS, 40_000L, 12_000L)),
            bills = listOf(SharedRecurringBill(3L, "Rent", 120_000L, 1, 1L, false, true, "rent", 5, 10L, 300L)),
            debts = listOf(SharedDebt(4L, "Visa", "Issuer", 150_000L, 19.99, 5_000L, 15, false)),
            savingsGoals = listOf(SharedSavingsGoal(5L, "Trip", 200_000L, 50_000L, 20_000L, 5_000L, false, true, "2027-06-01")),
            coolOffItems = listOf(SharedCoolOffItem(6L, "Watch", 30_000L, 1L, "Checking", 10L, 20L, SharedCoolOffStatus.PENDING, null)),
            merchantRules = listOf(SharedMerchantRule(7L, "cafe", "Café", "Dining & Coffee", true, 3, 400L)),
            impulseDecisions = listOf(SharedImpulseDecision(8L, "Headphones", 10_000L, true, "Checking", 500L)),
            settings = SharedFinanceSettings(aiRiskProfile = SharedAiRiskProfile.HIGH_RISK)
        )

        val encoded = VaultSnapshotCodec.encode(original)
        val decoded = VaultSnapshotCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun starterPromptsAndModelCatalogResolveCleanly() {
        assertEquals(6, AiStarterPrompts.ALL.size)
        assertNotNull(LocalModelCatalog.findByFileName("GEMMA3-1B-IT-INT4.TASK"))
        assertNull(LocalModelCatalog.findByFileName("missing.task"))

        val accounts = listOf(SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, 200_000L))
        val debts = listOf(SharedDebt(1L, "Card", "Issuer", 100_000L, 22.0, 4_000L, 15))
        val settings = SharedFinanceSettings(safetyCushionCents = 20_000L, daysUntilNextPayday = 10)
        val breakdown = WhimBalanceCalculator.calculate(accounts, emptyList(), debts, emptyList(), settings)

        AiStarterPrompts.ALL.forEach { chip ->
            val answer = LocalFinancialAnalyzer.answerQuickQuestion(chip.prompt, breakdown, debts, emptyList())
            assertTrue(answer.isNotBlank(), "Starter chip ${chip.id} must return a non-empty answer")
        }
    }

    @Test
    fun localFinancialAnalyzerBudgetPriceExtractionAndRiskFloor() {
        val zeroPlan = LocalFinancialAnalyzer.generateBudget(0L, emptyList(), emptyList(), SharedBudgetStrategy.BALANCED_50_30_20)
        assertTrue(zeroPlan.categories.all { it.monthlyLimitCents == 0L })

        val normalPlan = LocalFinancialAnalyzer.generateBudget(
            monthlyIncomeCents = 500_000L,
            bills = listOf(SharedRecurringBill(1L, "Rent", 150_000L, 1, 1L)),
            debts = listOf(SharedDebt(1L, "Card", "Issuer", 200_000L, 22.0, 10_000L, 15)),
            strategy = SharedBudgetStrategy.DEBT_CRUSHER
        )
        assertTrue(normalPlan.categories.any { it.name == "Extra Debt Paydown" && it.monthlyLimitCents > 0L })
        assertEquals(125_050L, LocalFinancialAnalyzer.extractPriceCentsFromQuery("Can I buy a $1,250.50 laptop on my 2nd trip?"))

        val accounts = listOf(SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, 100_000L))
        val bills = listOf(SharedRecurringBill(1L, "Rent", 60_000L, 1, 1L))
        val settings = SharedFinanceSettings(safetyCushionCents = 20_000L, daysUntilNextPayday = 10)
        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, emptyList(), emptyList(), settings)
        assertEquals(20_000L, breakdown.safeToSpendWhimCents)

        // Hard safety floor blocks exceeding safe whim balance even under HIGH_RISK
        val highRiskOver = LocalFinancialAnalyzer.answerQuickQuestion(
            question = "Can I afford $500 right now?",
            breakdown = breakdown,
            debts = emptyList(),
            transactions = emptyList(),
            riskProfile = SharedAiRiskProfile.HIGH_RISK
        )
        assertTrue(highRiskOver.contains("Protected Floor Active"))

        // Risk-Averse flags spending over 35% cap ($100 of $200 = 50%)
        val averseCaution = LocalFinancialAnalyzer.answerQuickQuestion(
            question = "Can I afford $100 right now?",
            breakdown = breakdown,
            debts = emptyList(),
            transactions = emptyList(),
            riskProfile = SharedAiRiskProfile.RISK_AVERSE
        )
        assertTrue(averseCaution.contains("24h Cool-Off Recommended"))
    }
}
