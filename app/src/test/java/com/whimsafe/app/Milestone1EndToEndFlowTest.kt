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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * End-to-End Milestone 1 Integration Flow Test.
 * Simulates an Alpha Kit 1 tester upgrading to Alpha 2 Milestone 1 and exercising every
 * Section 2A workflow (#1-#8) sequentially in one cohesive user journey.
 */
class Milestone1EndToEndFlowTest {

    @Test
    fun fullMilestone1UserJourneyFromLegacyUpgradeThroughCycleReset() {
        // 1. Upgrade legacy Alpha Kit 1 Tink settings blob -> v2 settings (waterfall defaults collapsed #7)
        val upgradedSettings = UserFinanceSettingsCodec.deserialize(
            "490000|9|20000|gemma3-1b-it-int4.task|AUTO_LOCAL"
        )
        assertFalse(upgradedSettings.waterfallExpanded)

        // 2. Configure Biweekly Auto-Countdown Payday (#5) and verify days until payday
        val configuredSettings = upgradedSettings.copy(
            paydayScheduleType = PaydayScheduleType.BIWEEKLY,
            paydayAnchorDateIso = "2026-12-18",
            adjustPaydayForWeekends = true
        )
        val persistedRoundTrip = UserFinanceSettingsCodec.deserialize(UserFinanceSettingsCodec.serialize(configuredSettings))
        val countdown = PaydayCountdownCalculator.compute(LocalDate.of(2026, 12, 22), persistedRoundTrip)
        assertTrue(countdown.isAutoComputed)
        assertEquals(10, countdown.effectiveDaysUntilPayday)

        val effectiveSettings = persistedRoundTrip.copy(daysUntilNextPayday = countdown.effectiveDaysUntilPayday)

        // 3. Initial vault state + live breakdown
        var checking = AccountEntity(id = 1L, name = "Everyday Checking", institution = "Ally", type = AccountType.CHECKING, balanceCents = 250_000L, reservedCents = 20_000L)
        val bills = listOf(
            RecurringBillEntity(id = 1L, name = "Rent", amountCents = 120_000L, dueDayOfMonth = 1, accountId = 1L, isPaidThisCycle = true),
            RecurringBillEntity(id = 2L, name = "Internet", amountCents = 7_000L, dueDayOfMonth = 18, accountId = 1L, isPaidThisCycle = false)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Card", lender = "Chase", balanceCents = 60_000L, aprPercent = 24.0, minimumPaymentCents = 3_000L, dueDayOfMonth = 20, isPaidThisCycle = true)
        )
        val budgets = listOf(
            BudgetCategoryEntity(id = 1L, name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 40_000L, spentThisMonthCents = 25_000L)
        )
        val goals = listOf(
            SavingsGoalEntity(id = 1L, name = "Emergency", targetAmountCents = 500_000L, currentSavedCents = 100_000L, monthlyContributionCents = 20_000L, contributedThisCycleCents = 20_000L)
        )

        val initialBreakdown = WhimBalanceCalculator.calculate(
            accounts = listOf(checking),
            bills = bills,
            debts = debts,
            budgets = budgets,
            settings = effectiveSettings,
            savingsGoals = goals
        )
        // 250k - 20k reserve - 7k unpaid bill - 0 paid debt - 15k rem groceries - 0 funded goal - 20k cushion = 188k
        assertEquals(188_000L, initialBreakdown.safeToSpendWhimCents)
        assertEquals(18_800L, initialBreakdown.dailyWhimAllowanceCents)

        // 4. Tap $50 Quick-Amount Impulse Chip (#1) and park in 24-Hour Cool-Off Wishlist (#2)
        val chip50Cents = WhimSafeVisualTokens.QuickImpulseAmountsDollars[2] * 100L
        assertEquals(5_000L, chip50Cents)
        val eval50 = WhimBalanceCalculator.evaluateImpulseBuy(chip50Cents, initialBreakdown, debts)
        assertEquals(ImpulseVerdict.SAFE_YES, eval50.verdict)

        val parkedAt = 1_700_000_000_000L
        val parked = CoolOffItemEntity(
            id = 10L,
            itemName = CoolOffPolicy.sanitizeItemName("  Desk Lamp "),
            amountCents = chip50Cents,
            recommendedAccountId = checking.id,
            recommendedAccountName = checking.name,
            createdEpochMs = parkedAt,
            expiresEpochMs = parkedAt + CoolOffPolicy.DEFAULT_COOL_OFF_DURATION_MS,
            status = CoolOffStatus.PENDING
        )
        assertEquals("Desk Lamp", parked.itemName)
        assertEquals("24h 0m left", CoolOffPolicy.formatCountdown(parked, parkedAt))

        // 5. 24 hours elapse -> Ready to Decide -> Buy -> Undo within 4 seconds (#6) -> Balance restored!
        val after24h = parkedAt + CoolOffPolicy.DEFAULT_COOL_OFF_DURATION_MS
        assertTrue(parked.isReadyToDecide(after24h))
        assertEquals("Ready to Decide", CoolOffPolicy.formatCountdown(parked, after24h))

        val undoManager = UndoTicketManager()
        val prevBalance = checking.balanceCents
        checking = checking.copy(balanceCents = checking.balanceCents - parked.amountCents)
        val ticket = UndoTicket(
            tokenId = "e2e-undo-1",
            summaryMessage = "Purchased Desk Lamp",
            action = UndoableAction.ImpulsePurchaseUndo(101L, 201L, checking.id, prevBalance, null, null, parked.id, CoolOffStatus.PENDING),
            createdEpochMs = after24h
        )
        undoManager.issue(ticket)
        val consumed = undoManager.consumeIfValid("e2e-undo-1", after24h + 2_000L)
        assertNotNull(consumed)
        // Rollback restores exact prior checking balance
        checking = checking.copy(balanceCents = (consumed!!.action as UndoableAction.ImpulsePurchaseUndo).previousAccountBalanceCents)
        assertEquals(250_000L, checking.balanceCents)

        // 6. Toggle Top-Bar Privacy Mask (#4)
        assertEquals(WhimSafeVisualTokens.PRIVACY_MASK_TEXT, formatCurrencyDisplay(initialBreakdown.safeToSpendWhimCents, isPrivacyMasked = true))

        // 7. One-Tap Monthly Cycle Reset preview (#3)
        val resetPreview = CycleResetEngine.buildPreview(listOf(checking), bills, debts, budgets, goals, effectiveSettings)
        assertTrue(resetPreview.hasChanges)
        assertEquals(1, resetPreview.paidBillsToReset)
        assertEquals(1, resetPreview.paidDebtsToReset)
        assertEquals(1, resetPreview.budgetsWithSpendToReset)
        assertEquals(1, resetPreview.goalsWithCycleContribToReset)
        assertTrue(resetPreview.projectedWhimBalanceCents < resetPreview.currentWhimBalanceCents)

        // 8. Tap Local AI Starter Chip (#8)
        val dailyChip = AiStarterPrompts.ALL.first { it.id == "daily_limit" }
        val aiAnswer = LocalFinancialAnalyzer.answerQuickQuestion(dailyChip.prompt, initialBreakdown, debts, emptyList())
        assertTrue(aiAnswer.contains("$1880.00"))
        assertTrue(aiAnswer.contains("$188.00/day"))
    }
}
