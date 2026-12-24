// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.ai.AiQueryRouter
import com.whimsafe.shared.ai.DeviceHealthGuard
import com.whimsafe.shared.ai.SharedAiExecutionTier
import com.whimsafe.shared.ai.SharedAiQueryComplexity
import com.whimsafe.shared.ai.SharedAiRiskProfile
import com.whimsafe.shared.ai.SharedDeviceHealthSnapshot
import com.whimsafe.shared.ai.SharedThermalLevel
import com.whimsafe.shared.domain.BillAutoMatcher
import com.whimsafe.shared.domain.CycleResetEngine
import com.whimsafe.shared.domain.LeakCatcherEngine
import com.whimsafe.shared.domain.MerchantDictionaryEngine
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedImpulseDecision
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedBatch2EnginesTest {

    @Test
    fun cycleResetPreviewCalculatesResetCountsAndWhimDelta() {
        val accounts = listOf(
            SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, balanceCents = 200_000L)
        )
        val bills = listOf(
            SharedRecurringBill(1L, "Rent", 100_000L, 1, 1L, isPaidThisCycle = true),
            SharedRecurringBill(2L, "Internet", 8_000L, 10, 1L, isPaidThisCycle = false)
        )
        val debts = listOf(
            SharedDebt(1L, "Card", "Issuer", 100_000L, 20.0, 5_000L, 15, isPaidThisCycle = true)
        )
        val budgets = listOf(
            SharedBudgetCategory(1L, "Groceries", SharedBudgetGroup.NEEDS, 40_000L, spentThisMonthCents = 30_000L)
        )
        val goals = listOf(
            SharedSavingsGoal(1L, "Rainy Day", 100_000L, currentSavedCents = 20_000L, monthlyContributionCents = 15_000L, contributedThisCycleCents = 15_000L)
        )
        val settings = SharedFinanceSettings(safetyCushionCents = 20_000L, daysUntilNextPayday = 10)

        val preview = CycleResetEngine.buildPreview(accounts, bills, debts, budgets, goals, settings)
        assertTrue(preview.hasChanges)
        assertEquals(1, preview.paidBillsToReset)
        assertEquals(1, preview.paidDebtsToReset)
        assertEquals(1, preview.budgetsWithSpendToReset)
        assertEquals(30_000L, preview.totalBudgetSpendClearedCents)
        assertEquals(1, preview.goalsWithCycleContribToReset)
        assertEquals(15_000L, preview.totalGoalCycleContribClearedCents)
        // Before reset: 200k - (8k bill + 10k remaining needs + 20k cushion) = 162k
        assertEquals(162_000L, preview.currentWhimBalanceCents)
        // After reset: 200k - (108k bills + 5k debt min + 40k needs + 15k goal + 20k cushion) = 12k
        assertEquals(12_000L, preview.projectedWhimBalanceCents)
        assertEquals(-150_000L, preview.whimBalanceDeltaCents)
    }

    @Test
    fun billAutoMatcherHandlesToleranceLastMatchedGuardAndOneToOneMapping() {
        val bills = listOf(
            SharedRecurringBill(
                id = 1L,
                name = "City Electric",
                amountCents = 10_000L,
                dueDayOfMonth = 12,
                accountId = 1L,
                isPaidThisCycle = false,
                matchPattern = "city electric",
                amountTolerancePercent = 15,
                lastAutoMatchedEpochMs = 5_000L
            ),
            SharedRecurringBill(
                id = 2L,
                name = "Water Utility",
                amountCents = 5_000L,
                dueDayOfMonth = 20,
                accountId = 1L,
                isPaidThisCycle = false
            )
        )
        val txs = listOf(
            // Old transaction <= lastAutoMatchedEpochMs must be skipped
            SharedTransaction(1L, 1L, "CITY ELECTRIC #102", "Bills & Utilities", 10_200L, SharedTransactionType.EXPENSE, epochMs = 4_000L),
            // New transaction within +15% ($112 vs $100) should match City Electric
            SharedTransaction(2L, 1L, "SQ *CITY ELECTRIC AUTOPAY", "Bills & Utilities", 11_200L, SharedTransactionType.EXPENSE, epochMs = 9_000L),
            // Out of tolerance ($130 vs $100) should not match
            SharedTransaction(3L, 1L, "CITY ELECTRIC", "Bills & Utilities", 13_000L, SharedTransactionType.EXPENSE, epochMs = 9_500L),
            // Matches Water Utility by bill name
            SharedTransaction(4L, 1L, "Water Utility Co", "Bills & Utilities", 5_100L, SharedTransactionType.EXPENSE, epochMs = 10_000L)
        )

        val matches = BillAutoMatcher.findAutoMatches(bills, txs)
        assertEquals(2, matches.size)
        assertEquals(2L, matches[0].matchedTransaction.id)
        assertEquals(1_200L, matches[0].amountDifferenceCents)
        assertEquals(4L, matches[1].matchedTransaction.id)

        val preview = BillAutoMatcher.previewExampleMatches("City Electric", 10_000L, 15, txs)
        assertEquals(listOf(1L, 2L), preview.map { it.id })
        assertTrue(MerchantDictionaryEngine.computeMerchantSimilarity("SQ *Corner Cafe", "Corner Cafe Downtown") >= 0.85)
    }

    @Test
    fun leakCatcherIdentifiesHabitTrapsSubscriptionsInterestAndResistedSavings() {
        val txs = listOf(
            SharedTransaction(1L, 1L, "SQ *Coffee Spot #1", "Dining & Coffee", 600L, SharedTransactionType.EXPENSE, isFrivolous = true),
            SharedTransaction(2L, 1L, "SQ *Coffee Spot #2", "Dining & Coffee", 700L, SharedTransactionType.EXPENSE, isFrivolous = true),
            SharedTransaction(3L, 1L, "Coffee Spot", "Dining & Coffee", 800L, SharedTransactionType.EXPENSE, isFrivolous = true),
            SharedTransaction(4L, 1L, "StreamBox", "Subscriptions", 1_500L, SharedTransactionType.EXPENSE, isFrivolous = false),
            SharedTransaction(5L, 1L, "Grocer", "Groceries", 10_000L, SharedTransactionType.EXPENSE, isFrivolous = false)
        )
        val budgets = listOf(
            SharedBudgetCategory(1L, "Dining & Coffee", SharedBudgetGroup.WANTS, 1_500L, spentThisMonthCents = 2_100L)
        )
        val debts = listOf(
            SharedDebt(1L, "High APR Card", "Issuer", 200_000L, 25.0, 6_000L, 15)
        )
        val decisions = listOf(
            SharedImpulseDecision(1L, "Gadget", 4_500L, skippedAndSaved = true, recommendedAccount = "Checking"),
            SharedImpulseDecision(2L, "Shoes", 8_000L, skippedAndSaved = false, recommendedAccount = "Checking")
        )

        val report = LeakCatcherEngine.analyze(txs, budgets, debts, decisions)
        assertEquals(3_600L, report.totalLeakCents)
        assertEquals(43_200L, report.annualizedLeakCents)
        assertEquals("High APR Card", report.highestAprDebtName)
        assertEquals(900L, report.potentialAnnualDebtInterestSavedCents)
        assertEquals(1, report.habitTraps.size)
        assertTrue(report.habitTraps.first().isHighFrequency)
        assertEquals(1, report.subscriptionCreeps.size)
        assertEquals(18_000L, report.subscriptionCreeps.first().annualEstimateCents)
        assertEquals(4_500L, report.resistedSavingsCents)
        assertEquals(5, report.analyzedTransactionCount)
        assertTrue(report.mitigationTips.isNotEmpty())
    }

    @Test
    fun riskProfileFromRawAndHighRiskSafetyFloorWork() {
        assertEquals(SharedAiRiskProfile.RISK_AVERSE, SharedAiRiskProfile.fromRaw("risk_averse"))
        assertEquals(SharedAiRiskProfile.HIGH_RISK, SharedAiRiskProfile.fromRaw("  high_risk  "))
        assertEquals(SharedAiRiskProfile.MEDIUM_RISK, SharedAiRiskProfile.fromRaw("corrupt-value"))
        assertEquals(SharedAiRiskProfile.MEDIUM_RISK, SharedAiRiskProfile.fromRaw(null))
        assertEquals(2, SharedAiRiskProfile.HIGH_RISK.otherProfiles().size)
        assertTrue(SharedAiRiskProfile.HIGH_RISK.promptGuidance().contains("HARD SAFETY FLOOR"))
    }

    @Test
    fun deviceHealthGuardAndAiQueryRouterEnforceTieringAndHardwareProtection() {
        val healthy = SharedDeviceHealthSnapshot.healthyDefault()
        assertTrue(DeviceHealthGuard.evaluate(healthy).allowLlmInference)
        assertTrue(DeviceHealthGuard.hasSufficientStorageForInstall(freeStorageMb = 1024L, modelSizeMb = 400))
        assertFalse(DeviceHealthGuard.hasSufficientStorageForInstall(freeStorageMb = 500L, modelSizeMb = 400))

        val lowBattery = healthy.copy(batteryPercent = 10, isCharging = false)
        val guardTripped = AiQueryRouter.route(
            complexity = SharedAiQueryComplexity.COMPLEX_MULTI_GOAL,
            preferredAiMode = "AUTO_LOCAL",
            geminiNanoReady = true,
            smallModelReady = true,
            deviceHealth = lowBattery
        )
        assertTrue(guardTripped.guardrailActive)
        assertEquals(listOf(SharedAiExecutionTier.FAST_ENGINE), guardTripped.preferredOrder)

        val hotDevice = healthy.copy(thermalLevel = SharedThermalLevel.MODERATE)
        assertFalse(DeviceHealthGuard.evaluate(hotDevice).allowLlmInference)

        val lowRam = healthy.copy(availableRamMb = 256L)
        assertFalse(DeviceHealthGuard.evaluate(lowRam).allowLlmInference)

        assertEquals(
            SharedAiQueryComplexity.SIMPLE_DETERMINISTIC,
            AiQueryRouter.classifyComplexity("Can I afford $50 today?")
        )
        assertEquals(
            SharedAiQueryComplexity.COMPLEX_MULTI_GOAL,
            AiQueryRouter.classifyComplexity("Should I prioritize high APR debt versus my emergency savings goal?")
        )

        val autoComplex = AiQueryRouter.route(
            complexity = SharedAiQueryComplexity.COMPLEX_MULTI_GOAL,
            preferredAiMode = "AUTO_LOCAL",
            geminiNanoReady = true,
            smallModelReady = true,
            deviceHealth = healthy
        )
        assertEquals(SharedAiExecutionTier.AICORE_GEMINI_NANO, autoComplex.preferredOrder.first())

        val autoRoutine = AiQueryRouter.route(
            complexity = SharedAiQueryComplexity.ROUTINE_SUMMARY,
            preferredAiMode = "AUTO_LOCAL",
            geminiNanoReady = true,
            smallModelReady = true,
            deviceHealth = healthy
        )
        assertEquals(SharedAiExecutionTier.SMALL_FINANCE_LLM, autoRoutine.preferredOrder.first())
    }
}
