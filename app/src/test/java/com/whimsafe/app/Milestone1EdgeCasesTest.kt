// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiStarterPrompts
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.CoolOffItemEntity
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
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Milestone 1 — Round 2 (Edge Cases, 2-pass boundary sweep).
 * Covers leap years, month-end clamping, payday==today, weekend rollover boundary, legacy v1 prefs,
 * no-op cycle resets, exact millisecond boundaries, and empty-vault AI queries.
 */
class Milestone1EdgeCasesTest {

    @Test
    fun monthlyPaydayClamps31stToFeb28InCommonYearAndFeb29InLeapYear() {
        val commonYear = PaydayCountdownCalculator.compute(
            LocalDate.of(2027, 2, 10),
            UserFinanceSettings(
                paydayScheduleType = PaydayScheduleType.MONTHLY,
                paydayAnchorDateIso = "2026-01-31",
                adjustPaydayForWeekends = false
            )
        )
        assertEquals(LocalDate.of(2027, 2, 28), commonYear.nextPaydayDate)
        assertEquals(18, commonYear.effectiveDaysUntilPayday)

        val leapYear = PaydayCountdownCalculator.compute(
            LocalDate.of(2028, 2, 10),
            UserFinanceSettings(
                paydayScheduleType = PaydayScheduleType.MONTHLY,
                paydayAnchorDateIso = "2026-01-31",
                adjustPaydayForWeekends = false
            )
        )
        assertEquals(LocalDate.of(2028, 2, 29), leapYear.nextPaydayDate)
        assertEquals(19, leapYear.effectiveDaysUntilPayday)
    }

    @Test
    fun paydayTodayClampsToOneDaySoDailyAllowanceNeverDividesByZero() {
        val today = LocalDate.of(2026, 12, 25)
        val result = PaydayCountdownCalculator.compute(
            today,
            UserFinanceSettings(paydayScheduleType = PaydayScheduleType.WEEKLY, paydayAnchorDateIso = "2026-12-18")
        )
        assertEquals(LocalDate.of(2026, 12, 25), result.nextPaydayDate)
        assertEquals(1, result.effectiveDaysUntilPayday)
    }

    @Test
    fun weekendPaydayAlreadyRolledToYesterdayAdvancesToNextCycle() {
        // Saturday Dec 26 rolls back to Friday Dec 25; if today is Saturday Dec 26, Friday Dec 25 is in the past,
        // so Weekly must advance to the next Friday (Jan 1, 2027).
        val saturday = LocalDate.of(2026, 12, 26)
        val result = PaydayCountdownCalculator.compute(
            saturday,
            UserFinanceSettings(
                paydayScheduleType = PaydayScheduleType.WEEKLY,
                paydayAnchorDateIso = "2026-12-19", // Saturday
                adjustPaydayForWeekends = true
            )
        )
        assertEquals(LocalDate.of(2027, 1, 1), result.nextPaydayDate)
        assertTrue(result.adjustedFromWeekend)
        assertEquals(6, result.effectiveDaysUntilPayday)
    }

    @Test
    fun anchorDateYearsInPastResolvesInConstantTime() {
        val result = PaydayCountdownCalculator.compute(
            LocalDate.of(2026, 12, 22),
            UserFinanceSettings(
                paydayScheduleType = PaydayScheduleType.BIWEEKLY,
                paydayAnchorDateIso = "2010-01-01",
                adjustPaydayForWeekends = false
            )
        )
        assertTrue(result.isAutoComputed)
        assertNotNull(result.nextPaydayDate)
        assertTrue(!result.nextPaydayDate!!.isBefore(LocalDate.of(2026, 12, 22)))
        assertTrue(result.effectiveDaysUntilPayday in 1..14)
    }

    @Test
    fun settingsCodecBackwardCompatiblyReadsAlphaKit1FiveFieldBlob() {
        val legacyV1 = "520000|14|30000|gemma3-1b-it-int4.task|AUTO_LOCAL"
        val decoded = UserFinanceSettingsCodec.deserialize(legacyV1)
        assertEquals(520_000L, decoded.monthlyNetIncomeCents)
        assertEquals(14, decoded.daysUntilNextPayday)
        assertEquals(30_000L, decoded.safetyCushionCents)
        assertEquals("gemma3-1b-it-int4.task", decoded.localLlmModelPath)
        assertEquals("AUTO_LOCAL", decoded.preferredAiMode)
        // New Phase 2 defaults applied cleanly
        assertEquals(PaydayScheduleType.MANUAL, decoded.paydayScheduleType)
        assertEquals("", decoded.paydayAnchorDateIso)
        assertTrue(decoded.adjustPaydayForWeekends)
        assertFalse(decoded.waterfallExpanded)
    }

    @Test
    fun cycleResetPreviewReportsNoChangesWhenCycleIsAlreadyFresh() {
        val preview = CycleResetEngine.buildPreview(
            accounts = listOf(AccountEntity(id = 1L, name = "Checking", institution = "Ally", type = AccountType.CHECKING, balanceCents = 100_000L)),
            bills = listOf(RecurringBillEntity(id = 1L, name = "Rent", amountCents = 50_000L, dueDayOfMonth = 1, accountId = 1L, isPaidThisCycle = false)),
            debts = emptyList(),
            budgets = emptyList(),
            savingsGoals = listOf(SavingsGoalEntity(id = 1L, name = "Goal", targetAmountCents = 100_000L, currentSavedCents = 25_000L, monthlyContributionCents = 10_000L, contributedThisCycleCents = 0L)),
            settings = UserFinanceSettings()
        )
        assertFalse(preview.hasChanges)
        assertEquals(0L, preview.whimBalanceDeltaCents)
    }

    @Test
    fun coolOffPolicyHandlesExactMillisecondBoundaries() {
        val base = 1_000_000L
        val item = CoolOffItemEntity(id = 1L, itemName = "Watch", amountCents = 9_900L, createdEpochMs = base, expiresEpochMs = base + 86_400_000L)
        assertEquals("24h 0m left", CoolOffPolicy.formatCountdown(item, base))
        assertEquals("1h 0m left", CoolOffPolicy.formatCountdown(item, item.expiresEpochMs - 3_600_000L))
        assertEquals("1m left", CoolOffPolicy.formatCountdown(item, item.expiresEpochMs - 60_000L))
        assertEquals("<1m left", CoolOffPolicy.formatCountdown(item, item.expiresEpochMs - 59_999L))
        assertEquals("<1m left", CoolOffPolicy.formatCountdown(item, item.expiresEpochMs - 1L))
        assertEquals("Ready to Decide", CoolOffPolicy.formatCountdown(item, item.expiresEpochMs))
    }

    @Test
    fun undoTicketManagerEnforcesExact4000msBoundaryAndReplacementInvalidation() {
        val manager = UndoTicketManager()
        val t1 = UndoTicket("t1", "First", UndoableAction.DebtPaymentUndo(1L, 1L, 10_000L, false, 1L, 50_000L), createdEpochMs = 1_000L)
        val t2 = UndoTicket("t2", "Second", UndoableAction.DebtPaymentUndo(2L, 1L, 8_000L, true, 1L, 48_000L), createdEpochMs = 2_000L)

        manager.issue(t1)
        // Issuing t2 immediately invalidates t1
        manager.issue(t2)
        assertNull(manager.consumeIfValid("t1", 2_500L))
        // Exact boundary (2000 + 4000 = 6000) is still valid; 6001 is expired
        assertNotNull(manager.peekActive(6_000L))
        assertNull(manager.consumeIfValid("t2", 6_001L))
    }

    @Test
    fun localAiStarterChipsHandleEmptyVaultGracefullyWithoutDivisionByZero() {
        val emptyBreakdown = WhimBalanceCalculator.calculate(
            accounts = emptyList(),
            bills = emptyList(),
            debts = emptyList(),
            budgets = emptyList(),
            settings = UserFinanceSettings()
        )
        AiStarterPrompts.ALL.forEach { chip ->
            val answer = LocalFinancialAnalyzer.answerQuickQuestion(chip.prompt, emptyBreakdown, emptyList(), emptyList())
            assertTrue("Empty-vault answer should be helpful for ${chip.id}", answer.isNotBlank())
            assertFalse("Must never contain NaN", answer.contains("NaN"))
        }
    }
}
