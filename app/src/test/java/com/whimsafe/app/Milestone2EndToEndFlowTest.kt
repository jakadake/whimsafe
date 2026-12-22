// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.domain.BillAutoMatcher
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.MerchantDictionaryEngine
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.TransactionReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * End-to-End Milestone 2 Integration Flow Test.
 * Exercises #9 Reconciliation & Dedup, #10 Smart Bill Auto-Matching, #11 Leak Catcher,
 * and #19 On-Device Merchant Learning Dictionary in one complete statement-import lifecycle.
 */
class Milestone2EndToEndFlowTest {

    private fun utcNoon(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun completeStatementImportReconciliationBillMatchLeakCatcherAndLearningFlow() {
        // 1. Existing state: user logged a $42.00 manual Whim at Corner Cafe and has an unpaid Electric bill
        val manualWhim = TransactionEntity(
            id = 100L,
            accountId = 1L,
            merchant = "Corner Cafe",
            category = "Impulse & Fun",
            amountCents = 4_200L,
            type = TransactionType.EXPENSE,
            isFrivolous = true,
            epochMs = utcNoon(2026, 12, 10),
            source = TransactionSource.MANUAL_WHIM
        )
        val electricBill = RecurringBillEntity(
            id = 10L,
            name = "Electric & Gas",
            amountCents = 12_000L,
            dueDayOfMonth = 14,
            accountId = 1L,
            isPaidThisCycle = false,
            matchPattern = "coned electric",
            amountTolerancePercent = 15
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Sapphire", lender = "Chase", balanceCents = 110_000L, aprPercent = 24.99, minimumPaymentCents = 4_500L, dueDayOfMonth = 19)
        )

        // 2. Incoming CSV contains tip-adjusted Corner Cafe, ConEd Electric bill, 3x Starbucks, and Netflix
        val csv = """
            Date,Description,Amount
            2026-12-11,SQ *CORNER CAFE #104,-48.20
            2026-12-14,ACH DEBIT CONED ELECTRIC,-129.00
            2026-12-15,Starbucks #011,-7.25
            2026-12-16,Starbucks #011,-7.50
            2026-12-17,Starbucks #022,-6.95
            2026-12-18,Netflix Subscription,-17.99
        """.trimIndent()
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        assertEquals(6, parsed.transactions.size)

        // 3. Reconciler links Corner Cafe whim (+$6.20 tip delta) & leaves 5 new transactions
        val plan = TransactionReconciler.reconcile(parsed.transactions, listOf(manualWhim))
        assertEquals(0, plan.exactDuplicatesSkipped)
        assertEquals(1, plan.whimMatches.size)
        assertEquals(620L, plan.whimMatches.first().amountDeltaCents)
        assertEquals(5, plan.newTransactions.size)

        // 4. Smart Bill Auto-Matcher detects ConEd Electric ($129 is +7.5%, within ±15%)
        val billMatches = BillAutoMatcher.findAutoMatches(listOf(electricBill), plan.newTransactions)
        assertEquals(1, billMatches.size)
        assertEquals(10L, billMatches.first().bill.id)

        // 5. Commit reconciled ledger and verify re-importing the same CSV produces 0 duplicates
        val reconciledWhim = manualWhim.copy(
            amountCents = 4_820L,
            originalWhimAmountCents = 4_200L,
            isReconciled = true,
            source = TransactionSource.RECONCILED_WHIM,
            importFingerprint = plan.whimMatches.first().incomingTransaction.importFingerprint
        )
        val committedLedger = listOf(reconciledWhim) + plan.newTransactions
        val reimportPlan = TransactionReconciler.reconcile(parsed.transactions, committedLedger)
        assertEquals(6, reimportPlan.exactDuplicatesSkipped)
        assertEquals(0, reimportPlan.newTransactions.size)

        // 6. Leak Catcher flags Starbucks High-Frequency habit trap & Netflix subscription creep
        val leakReport = LeakCatcherEngine.analyze(committedLedger, emptyList(), debts, emptyList())
        assertTrue(leakReport.habitTraps.any { it.normalizedKey == "starbucks" && it.visitCount == 3 && it.isHighFrequency })
        assertTrue(leakReport.subscriptionCreeps.any { it.merchant.contains("Netflix", ignoreCase = true) })
        assertTrue(leakReport.mitigationTips.isNotEmpty())

        // 7. User teaches SQ *CORNER CAFE -> Groceries (non-frivolous) -> next CSV classifies in <1ms
        val learnedRule = MerchantDictionaryEngine.buildRule("SQ *CORNER CAFE #104", "Groceries", isFrivolous = false)
        assertNotNull(learnedRule)
        val nextMonthCsv = "Date,Description,Amount\n2027-01-05,SQ *CORNER CAFE #889,-22.00"
        val nextParsed = StatementParser.parseCsv(nextMonthCsv, targetAccountId = 1L, learnedRules = listOf(learnedRule!!))
        assertEquals("Groceries", nextParsed.transactions.first().category)
        assertFalse(nextParsed.transactions.first().isFrivolous)
    }
}
