// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.domain.BillAutoMatcher
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.MerchantDictionaryEngine
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.TransactionReconciler
import com.whimsafe.app.security.DataAnonymizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milestone 2 — Round 3 (Adversarial Checks, 2-pass security & performance sweep).
 * Tests formula/SQL/control-char injection, overflow/negative amounts, 5,000-row stress performance,
 * and PII scrubbing invariants.
 */
class Milestone2AdversarialTest {

    @Test
    fun merchantDictionaryNeutralizesFormulaInjectionControlCharsAndOverlongStrings() {
        assertNull(MerchantDictionaryEngine.buildRule("=", "Dining & Coffee", true))
        assertNull(MerchantDictionaryEngine.buildRule("  \u0000\n  ", "Dining & Coffee", true))

        val evil = "=CMD|' /C calc'!A0 " + "X".repeat(200)
        val norm = MerchantDictionaryEngine.normalizeMerchant(evil)
        assertTrue(norm.length <= 64)
        assertFalse(norm.startsWith("="))
        assertFalse(norm.any { it.isISOControl() })

        val rule = MerchantDictionaryEngine.buildRule("=SQ *EVIL CAFE\n\r", "Dining & Coffee\u0007", true)
        assertTrue(rule != null)
        assertFalse(rule!!.displayLabel.startsWith("="))
        assertFalse(rule.category.any { it.isISOControl() })
    }

    @Test
    fun reconcilerAndBillMatcherIgnoreZeroNegativeAndCorruptAmounts() {
        val badIncoming = listOf(
            TransactionEntity(id = 1L, accountId = 1L, merchant = "BadZero", category = "Impulse & Fun", amountCents = 0L, type = TransactionType.EXPENSE, source = TransactionSource.IMPORTED_STATEMENT),
            TransactionEntity(id = 2L, accountId = 1L, merchant = "BadNeg", category = "Impulse & Fun", amountCents = -5_000L, type = TransactionType.EXPENSE, source = TransactionSource.IMPORTED_STATEMENT)
        )
        val badWhim = TransactionEntity(
            id = 9L, accountId = 1L, merchant = "BadZero", category = "Impulse & Fun", amountCents = 0L, type = TransactionType.EXPENSE, source = TransactionSource.MANUAL_WHIM
        )
        val plan = TransactionReconciler.reconcile(badIncoming, listOf(badWhim))
        assertEquals(0, plan.whimMatches.size)

        val bill = RecurringBillEntity(id = 1L, name = "BadZero", amountCents = 0L, dueDayOfMonth = 1, accountId = 1L, amountTolerancePercent = 999)
        assertEquals(0, BillAutoMatcher.findAutoMatches(listOf(bill), badIncoming).size)
    }

    @Test
    fun leakCatcherPreventsLongOverflowOnExtremeAmounts() {
        val hugeTx = TransactionEntity(
            id = 1L, accountId = 1L, merchant = "Whale", category = "Subscriptions",
            amountCents = Long.MAX_VALUE / 4, type = TransactionType.EXPENSE, isFrivolous = true
        )
        val report = LeakCatcherEngine.analyze(
            transactions = listOf(hugeTx),
            budgets = emptyList(),
            debts = listOf(DebtEntity(id = 1L, name = "Card", lender = "Bank", balanceCents = 100_000L, aprPercent = 20.0, minimumPaymentCents = 2_500L, dueDayOfMonth = 10)),
            impulseDecisions = emptyList()
        )
        assertEquals(Long.MAX_VALUE, report.annualizedLeakCents)
        assertTrue(report.totalLeakCents > 0L)
    }

    @Test
    fun fiveThousandRowStressParseAndReconcileRunsFastWithoutCrash() {
        val rules = (1..25).map { idx ->
            MerchantRuleEntity(
                id = idx.toLong(),
                normalizedPattern = "merchant $idx",
                displayLabel = "Merchant $idx",
                category = "Dining & Coffee",
                isFrivolous = true
            )
        }
        val csv = buildString {
            appendLine("Date,Description,Amount")
            for (i in 1..5_000) {
                appendLine("2026-12-${(i % 28 + 1).toString().padStart(2, '0')},SQ *MERCHANT ${i % 25 + 1} #$i,-12.34")
            }
        }
        val start = System.nanoTime()
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L, learnedRules = rules)
        val plan = TransactionReconciler.reconcile(parsed.transactions, emptyList())
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L

        assertTrue(parsed.transactions.size >= 4_999)
        assertEquals(parsed.transactions.size, plan.newTransactions.size)
        // Must comfortably clear <1ms/row budget (< 5000ms total on JVM)
        assertTrue("5,000-row parse+reconcile took ${elapsedMs}ms", elapsedMs < 5_000L)
    }

    @Test
    fun leakCatcherMitigationTipsRemainPiiFreeAfterDataAnonymizer() {
        val sensitive = listOf("Chase Private Reserve", "Jacob Haapoja")
        val txs = listOf(
            TransactionEntity(id = 1L, accountId = 1L, merchant = "Starbucks", category = "Dining & Coffee", amountCents = 900L, type = TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(id = 2L, accountId = 1L, merchant = "Starbucks", category = "Dining & Coffee", amountCents = 900L, type = TransactionType.EXPENSE, isFrivolous = true)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Chase Private Reserve", lender = "Chase", balanceCents = 50_000L, aprPercent = 24.99, minimumPaymentCents = 2_500L, dueDayOfMonth = 15)
        )
        val report = LeakCatcherEngine.analyze(txs, emptyList(), debts, emptyList())
        val combined = report.mitigationTips.joinToString(" ") { "${it.title}: ${it.detail}" }
        val scrubbed = DataAnonymizer.anonymizeForAiPrompt(combined, sensitive)
        assertFalse(scrubbed.contains("Chase Private Reserve"))
    }
}
