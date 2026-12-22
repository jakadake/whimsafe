// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiStarterPrompts
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserFinanceSettingsCodec
import com.whimsafe.app.data.repository.UndoTicket
import com.whimsafe.app.data.repository.UndoTicketManager
import com.whimsafe.app.data.repository.UndoableAction
import com.whimsafe.app.domain.CoolOffPolicy
import com.whimsafe.app.domain.CycleResetEngine
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.formatCurrencyDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Milestone 1 — Round 1 (Intended Use, 2-pass hardened).
 * Verifies the primary happy-path behavior of every Section 2A QoL feature (#1-#8).
 */
class Milestone1IntendedUseTest {

    @Test
    fun quickAmountImpulseChipsEvaluateAccuratelyAcrossAllFourPresets() {
        assertEquals(listOf(10, 25, 50, 100), WhimSafeVisualTokens.QuickImpulseAmountsDollars)
        val accounts = listOf(
            AccountEntity(id = 1L, name = "Checking", institution = "Ally", type = AccountType.CHECKING, balanceCents = 150_000L, reservedCents = 20_000L)
        )
        val breakdown = WhimBalanceCalculator.calculate(
            accounts = accounts,
            bills = emptyList(),
            debts = emptyList(),
            budgets = emptyList(),
            settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 10_000L)
        )
        // Whim = $1,200; all 4 quick chips ($10/$25/$50/$100) should evaluate to SAFE_YES
        WhimSafeVisualTokens.QuickImpulseAmountsDollars.forEach { dollars ->
            val eval = WhimBalanceCalculator.evaluateImpulseBuy(dollars * 100L, breakdown, emptyList())
            assertEquals(dollars * 100L, eval.amountCents)
            assertEquals(ImpulseVerdict.SAFE_YES, eval.verdict)
            assertEquals(120_000L - dollars * 100L, eval.remainingWhimAfterCents)
        }
    }

    @Test
    fun coolOffWishlistFormatsCountdownsAndSortsReadyItemsFirst() {
        val now = 1_700_100_000_000L
        val coolingSoon = CoolOffItemEntity(
            id = 1L,
            itemName = "Headphones",
            amountCents = 12_900L,
            createdEpochMs = now - 72_000_000L,
            expiresEpochMs = now + 14_400_000L // 4h left
        )
        val ready = CoolOffItemEntity(
            id = 2L,
            itemName = "Jacket",
            amountCents = 8_500L,
            createdEpochMs = now - 90_000_000L,
            expiresEpochMs = now - 3_600_000L // expired 1h ago
        )
        val coolingLonger = CoolOffItemEntity(
            id = 3L,
            itemName = "Keyboard",
            amountCents = 14_000L,
            createdEpochMs = now,
            expiresEpochMs = now + 86_400_000L // 24h left
        )

        assertEquals("Ready to Decide", CoolOffPolicy.formatCountdown(ready, now))
        assertEquals("4h 0m left", CoolOffPolicy.formatCountdown(coolingSoon, now))
        assertEquals("24h 0m left", CoolOffPolicy.formatCountdown(coolingLonger, now))
        assertTrue(ready.isReadyToDecide(now))
        assertFalse(coolingSoon.isReadyToDecide(now))

        val sorted = CoolOffPolicy.sortForDisplay(listOf(coolingLonger, coolingSoon, ready), now)
        assertEquals(listOf(2L, 1L, 3L), sorted.map { it.id })
    }

    @Test
    fun cycleResetPreviewComputesAccurateCountsAndWhimDelta() {
        val accounts = listOf(
            AccountEntity(id = 1L, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 300_000L)
        )
        val bills = listOf(
            RecurringBillEntity(id = 1L, name = "Rent", amountCents = 100_000L, dueDayOfMonth = 1, accountId = 1L, isPaidThisCycle = true),
            RecurringBillEntity(id = 2L, name = "Internet", amountCents = 6_000L, dueDayOfMonth = 15, accountId = 1L, isPaidThisCycle = false)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Card", lender = "Chase", balanceCents = 50_000L, aprPercent = 22.0, minimumPaymentCents = 4_000L, dueDayOfMonth = 18, isPaidThisCycle = true)
        )
        val budgets = listOf(
            BudgetCategoryEntity(id = 1L, name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 40_000L, spentThisMonthCents = 30_000L)
        )
        val goals = listOf(
            SavingsGoalEntity(id = 1L, name = "Trip", targetAmountCents = 200_000L, currentSavedCents = 50_000L, monthlyContributionCents = 20_000L, contributedThisCycleCents = 20_000L)
        )

        val preview = CycleResetEngine.buildPreview(
            accounts = accounts,
            bills = bills,
            debts = debts,
            budgets = budgets,
            savingsGoals = goals,
            settings = UserFinanceSettings(safetyCushionCents = 20_000L)
        )

        assertTrue(preview.hasChanges)
        assertEquals(1, preview.paidBillsToReset)
        assertEquals(1, preview.paidDebtsToReset)
        assertEquals(1, preview.budgetsWithSpendToReset)
        assertEquals(30_000L, preview.totalBudgetSpendClearedCents)
        assertEquals(1, preview.goalsWithCycleContribToReset)
        assertEquals(20_000L, preview.totalGoalCycleContribClearedCents)
        // Before reset: 300k - 6k (unpaid bill) - 10k (rem groceries) - 0 (goal already funded) - 20k cushion = 264k
        assertEquals(264_000L, preview.currentWhimBalanceCents)
        // After reset: 300k - 106k bills - 4k debt min - 40k groceries - 20k goal - 20k cushion = 110k
        assertEquals(110_000L, preview.projectedWhimBalanceCents)
        assertEquals(-154_000L, preview.whimBalanceDeltaCents)
    }

    @Test
    fun privacyMaskFormatsCurrencyCleanlyWhenToggled() {
        assertEquals("$1,234.56", formatCurrencyDisplay(123_456L, isPrivacyMasked = false))
        assertEquals(WhimSafeVisualTokens.PRIVACY_MASK_TEXT, formatCurrencyDisplay(123_456L, isPrivacyMasked = true))
        assertEquals(WhimSafeVisualTokens.PRIVACY_MASK_TEXT, formatCurrencyDisplay(0L, isPrivacyMasked = true))
    }

    @Test
    fun paydayCountdownSupportsWeeklyBiweeklySemiMonthlyAndMonthlyWithWeekendRollover() {
        val today = LocalDate.of(2026, 12, 22) // Tuesday

        val weekly = PaydayCountdownCalculator.compute(
            today,
            UserFinanceSettings(paydayScheduleType = PaydayScheduleType.WEEKLY, paydayAnchorDateIso = "2026-12-18") // Friday
        )
        assertTrue(weekly.isAutoComputed)
        assertEquals(LocalDate.of(2026, 12, 25), weekly.nextPaydayDate)
        assertEquals(3, weekly.effectiveDaysUntilPayday)
        assertFalse(weekly.adjustedFromWeekend)

        val biweekly = PaydayCountdownCalculator.compute(
            today,
            UserFinanceSettings(paydayScheduleType = PaydayScheduleType.BIWEEKLY, paydayAnchorDateIso = "2026-12-18")
        )
        assertEquals(LocalDate.of(2027, 1, 1), biweekly.nextPaydayDate)
        assertEquals(10, biweekly.effectiveDaysUntilPayday)

        val semiMonthly = PaydayCountdownCalculator.compute(
            LocalDate.of(2026, 12, 5),
            UserFinanceSettings(paydayScheduleType = PaydayScheduleType.SEMI_MONTHLY, paydayAnchorDateIso = "2026-01-15")
        )
        assertEquals(LocalDate.of(2026, 12, 15), semiMonthly.nextPaydayDate)
        assertEquals(10, semiMonthly.effectiveDaysUntilPayday)

        // Monthly on the 26th -> Dec 26, 2026 is Saturday -> rolls back to Friday Dec 25, 2026
        val monthlyWeekend = PaydayCountdownCalculator.compute(
            today,
            UserFinanceSettings(
                paydayScheduleType = PaydayScheduleType.MONTHLY,
                paydayAnchorDateIso = "2026-01-26",
                adjustPaydayForWeekends = true
            )
        )
        assertEquals(LocalDate.of(2026, 12, 25), monthlyWeekend.nextPaydayDate)
        assertTrue(monthlyWeekend.adjustedFromWeekend)
        assertEquals(3, monthlyWeekend.effectiveDaysUntilPayday)
    }

    @Test
    fun undoTicketManagerIssuesPeeksAndConsumesOnceWithinWindow() {
        val manager = UndoTicketManager()
        val now = 10_000L
        val ticket = UndoTicket(
            tokenId = "tok-1",
            summaryMessage = "Logged purchase",
            action = UndoableAction.ImpulsePurchaseUndo(1L, 2L, 3L, 50_000L, null, null),
            createdEpochMs = now
        )
        manager.issue(ticket)
        assertNotNull(manager.peekActive(now + 2_000L))
        val consumed = manager.consumeIfValid("tok-1", now + 3_500L)
        assertNotNull(consumed)
        assertEquals("tok-1", consumed?.tokenId)
        assertNull(manager.peekActive(now + 3_501L))
    }

    @Test
    fun settingsCodecRoundTripsPhase2FieldsAndDefaultsWaterfallCollapsed() {
        val defaults = UserFinanceSettings()
        assertFalse(defaults.waterfallExpanded)

        val customized = UserFinanceSettings(
            monthlyNetIncomeCents = 620_000L,
            daysUntilNextPayday = 12,
            safetyCushionCents = 35_000L,
            localLlmModelPath = "finance-mini.task",
            preferredAiMode = "FAST_HEURISTIC",
            paydayScheduleType = PaydayScheduleType.BIWEEKLY,
            paydayAnchorDateIso = "2026-12-18",
            adjustPaydayForWeekends = false,
            waterfallExpanded = true
        )
        val encoded = UserFinanceSettingsCodec.serialize(customized)
        val decoded = UserFinanceSettingsCodec.deserialize(encoded)
        assertEquals(customized, decoded)
    }

    @Test
    fun allSixLocalAiStarterChipsReturnGroundedNonEmptyOfflineAnswers() {
        assertEquals(6, AiStarterPrompts.ALL.size)
        val accounts = listOf(
            AccountEntity(id = 1L, name = "Checking", institution = "Ally", type = AccountType.CHECKING, balanceCents = 250_000L, reservedCents = 20_000L)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Sapphire", lender = "Chase", balanceCents = 80_000L, aprPercent = 24.99, minimumPaymentCents = 3_500L, dueDayOfMonth = 18)
        )
        val txs = listOf(
            TransactionEntity(id = 1L, accountId = 1L, merchant = "DoorDash", category = "Dining & Coffee", amountCents = 4_200L, type = TransactionType.EXPENSE, isFrivolous = true)
        )
        val breakdown = WhimBalanceCalculator.calculate(
            accounts = accounts,
            bills = emptyList(),
            debts = debts,
            budgets = emptyList(),
            settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 20_000L),
            savingsGoals = listOf(SavingsGoalEntity(id = 1L, name = "Emergency", targetAmountCents = 500_000L, monthlyContributionCents = 25_000L))
        )

        AiStarterPrompts.ALL.forEach { chip ->
            val start = System.nanoTime()
            val answer = LocalFinancialAnalyzer.answerQuickQuestion(chip.prompt, breakdown, debts, txs)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000L
            assertTrue("Chip ${chip.id} returned blank answer", answer.isNotBlank())
            assertTrue("Chip ${chip.id} exceeded fast offline threshold (${elapsedMs}ms)", elapsedMs < 250L)
        }
    }
}
