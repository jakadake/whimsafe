// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiStarterPrompts
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserFinanceSettingsCodec
import com.whimsafe.app.data.repository.UndoTicket
import com.whimsafe.app.data.repository.UndoTicketManager
import com.whimsafe.app.data.repository.UndoableAction
import com.whimsafe.app.domain.CoolOffPolicy
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.DataAnonymizer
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
 * Milestone 1 — Round 3 (Adversarial Checks, 2-pass security & resilience sweep).
 * Tests delimiter injection, malformed/SQL-like dates, Undo double-tap replay & clock skew,
 * privacy-mask non-leakage on extreme/negative values, and PII scrubbing on AI outputs.
 */
class Milestone1AdversarialTest {

    @Test
    fun settingsCodecNeutralizesPipeAndNewlineInjectionAndCorruptEnums() {
        val malicious = UserFinanceSettings(
            monthlyNetIncomeCents = -999_999L,
            daysUntilNextPayday = -50,
            safetyCushionCents = -10_000L,
            localLlmModelPath = "evil.task|BIWEEKLY|2026-01-01\n|true",
            preferredAiMode = "AUTO|INJECTED\r\n",
            paydayScheduleType = PaydayScheduleType.MONTHLY,
            paydayAnchorDateIso = "2026-01-01|DROP TABLE",
            adjustPaydayForWeekends = true,
            waterfallExpanded = true
        )
        val encoded = UserFinanceSettingsCodec.serialize(malicious)
        // Must have strictly 10 pipe-delimited fields (9 pipes, v3 with aiRiskProfile), zero newlines
        assertEquals(10, encoded.split("|").size)
        assertFalse(encoded.contains("\n"))
        assertFalse(encoded.contains("\r"))

        val decoded = UserFinanceSettingsCodec.deserialize(encoded)
        assertEquals(0L, decoded.monthlyNetIncomeCents)
        assertEquals(1, decoded.daysUntilNextPayday)
        assertEquals(0L, decoded.safetyCushionCents)
        assertEquals("", decoded.paydayAnchorDateIso) // rejected injected date

        val corruptBlob = "500000|9|20000|model.task|AUTO_LOCAL|UNKNOWN_ENUM|9999-99-99|notabool|nope"
        val safe = UserFinanceSettingsCodec.deserialize(corruptBlob)
        assertEquals(PaydayScheduleType.MANUAL, safe.paydayScheduleType)
        assertEquals("", safe.paydayAnchorDateIso)
        assertTrue(safe.adjustPaydayForWeekends)
        assertFalse(safe.waterfallExpanded)
    }

    @Test
    fun paydayCalculatorRejectsMalformedAndAdversarialDatesWithoutThrowing() {
        val badDates = listOf("", "   ", "2026-02-30", "2026-13-01", "1999-12-31", "2101-01-01", "'; DROP TABLE accounts;--", "2026/12/25")
        badDates.forEach { bad ->
            assertNotNull("Expected validation error for '$bad'", PaydayCountdownCalculator.validateAnchorDate(bad))
            val fallback = PaydayCountdownCalculator.compute(
                LocalDate.of(2026, 12, 22),
                UserFinanceSettings(
                    daysUntilNextPayday = 7,
                    paydayScheduleType = PaydayScheduleType.BIWEEKLY,
                    paydayAnchorDateIso = bad
                )
            )
            assertFalse(fallback.isAutoComputed)
            assertEquals(7, fallback.effectiveDaysUntilPayday)
        }
    }

    @Test
    fun undoTicketManagerBlocksDoubleTapReplayForgedTokensAndClockSkew() {
        val manager = UndoTicketManager()
        val ticket = UndoTicket(
            tokenId = "secret-uuid-123",
            summaryMessage = "Transfer",
            action = UndoableAction.SavingsContributionUndo(1L, 1L, 10_000L, 0L, 1L, 50_000L),
            createdEpochMs = 50_000L
        )
        manager.issue(ticket)

        // Forged token rejected (without consuming the real ticket)
        assertNull(manager.consumeIfValid("forged-token", 51_000L))
        // Clock skew backwards rejected (clears ticket safely)
        assertNull(manager.consumeIfValid("secret-uuid-123", 49_999L))

        // Re-issue and test double-tap replay
        manager.issue(ticket)
        assertNotNull(manager.consumeIfValid("secret-uuid-123", 51_000L))
        assertNull("Second Undo tap must be idempotently rejected", manager.consumeIfValid("secret-uuid-123", 51_050L))

        // Vault lock invalidation
        manager.issue(ticket)
        manager.invalidateAll()
        assertNull(manager.consumeIfValid("secret-uuid-123", 51_100L))
    }

    @Test
    fun privacyMaskNeverLeaksDigitsOrSignForExtremeOrNegativeAmounts() {
        val extremes = listOf(Long.MIN_VALUE, -999_999_999L, -1L, 0L, 1L, 999_999_999L, Long.MAX_VALUE / 100)
        extremes.forEach { cents ->
            val masked = formatCurrencyDisplay(cents, isPrivacyMasked = true)
            assertEquals(WhimSafeVisualTokens.PRIVACY_MASK_TEXT, masked)
            assertFalse("Masked value must not contain ASCII digits", masked.any { it.isDigit() })
            assertFalse("Masked value must not leak negative sign", masked.contains("-"))
        }
    }

    @Test
    fun coolOffSanitizerStripsControlCharsAndCapsOverlongPayloads() {
        val raw = "\u0000\u0007  " + "A".repeat(200) + "\n\r\tExtra"
        val sanitized = CoolOffPolicy.sanitizeItemName(raw)
        assertTrue(sanitized.length <= 80)
        assertFalse(sanitized.any { it.isISOControl() })
        assertEquals("Parked Impulse", CoolOffPolicy.sanitizeItemName("   \n\t  "))

        val negativeRemaining = CoolOffItemEntity(
            id = 1L,
            itemName = "Test",
            amountCents = 1_000L,
            createdEpochMs = 1_000L,
            expiresEpochMs = 500L // corrupt expires < created
        )
        assertEquals(0L, negativeRemaining.remainingMillis(1_000L))
        assertEquals("Ready to Decide", CoolOffPolicy.formatCountdown(negativeRemaining, 1_000L))
    }

    @Test
    fun aiStarterPromptsStayPiiFreeAfterDataAnonymizer() {
        val sensitiveNames = listOf("Chase Private Checking", "Sapphire Reserve", "Jacob Haapoja")
        val accounts = listOf(
            AccountEntity(id = 1L, name = "Chase Private Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 250_000L)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Sapphire Reserve", lender = "Chase", balanceCents = 90_000L, aprPercent = 24.99, minimumPaymentCents = 3_500L, dueDayOfMonth = 15)
        )
        val breakdown = WhimBalanceCalculator.calculate(accounts, emptyList(), debts, emptyList(), UserFinanceSettings())

        AiStarterPrompts.ALL.forEach { chip ->
            val rawAnswer = LocalFinancialAnalyzer.answerQuickQuestion(chip.prompt, breakdown, debts, emptyList())
            val scrubbed = DataAnonymizer.anonymizeForAiPrompt(rawAnswer, sensitiveNames)
            assertFalse("PII leaked in anonymized output for ${chip.id}", scrubbed.contains("Sapphire Reserve"))
            assertFalse("PII leaked in anonymized output for ${chip.id}", scrubbed.contains("Chase Private Checking"))
        }
    }
}
