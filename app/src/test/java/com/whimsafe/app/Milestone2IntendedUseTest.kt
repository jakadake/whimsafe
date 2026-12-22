// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Milestone 2 — Round 1 (Intended Use, 2-pass hardened).
 * Verifies primary happy paths for #9 Reconciliation & Dedup, #10 Smart Bill Auto-Matching,
 * #11 Leak Catcher Engine, and #19 On-Device Merchant Learning Dictionary.
 */
class Milestone2IntendedUseTest {

    private fun utcNoon(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun merchantDictionaryNormalizesPosPrefixesAndOverridesDefaultRegex() {
        assertEquals("corner cafe", MerchantDictionaryEngine.normalizeMerchant("SQ *CORNER CAFE #1042"))
        assertEquals("taco stand", MerchantDictionaryEngine.normalizeMerchant("TST* TACO STAND 00912"))
        assertEquals("etsy studio", MerchantDictionaryEngine.normalizeMerchant("PAYPAL *ETSY STUDIO"))

        val learned = listOf(
            MerchantRuleEntity(
                id = 1L,
                normalizedPattern = "corner cafe",
                displayLabel = "Corner Cafe",
                category = "Groceries",
                isFrivolous = false
            )
        )
        val csv = """
            Date,Description,Amount
            2026-12-10,SQ *CORNER CAFE #1042,-14.50
        """.trimIndent()
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L, learnedRules = learned)
        assertEquals(1, parsed.transactions.size)
        // Learned rule overrides default "cafe" -> Dining & Coffee (frivolous=true)
        assertEquals("Groceries", parsed.transactions.first().category)
        assertFalse(parsed.transactions.first().isFrivolous)
        assertEquals(listOf(1L), parsed.matchedRuleIds)
    }

    @Test
    fun reconcilerDeduplicatesReimportedCsvAndLinksFuzzyTipAdjustedWhim() {
        val whimEpoch = utcNoon(2026, 12, 10)
        val existingWhim = TransactionEntity(
            id = 50L,
            accountId = 1L,
            merchant = "Corner Cafe",
            category = "Impulse & Fun",
            amountCents = 4_200L, // $42.00 before tip
            type = TransactionType.EXPENSE,
            isFrivolous = true,
            epochMs = whimEpoch,
            source = TransactionSource.MANUAL_WHIM,
            isReconciled = false
        )

        val csv = """
            Date,Description,Amount
            2026-12-11,SQ *CORNER CAFE #1042,-48.20
            2026-12-12,Trader Joe's,-85.00
        """.trimIndent()
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        val plan = TransactionReconciler.reconcile(parsed.transactions, listOf(existingWhim))

        assertEquals(0, plan.exactDuplicatesSkipped)
        assertEquals(1, plan.newTransactions.size)
        assertEquals("Trader Joe's", plan.newTransactions.first().merchant)
        assertEquals(1, plan.whimMatches.size)
        val match = plan.whimMatches.first()
        assertEquals(50L, match.whimTransaction.id)
        assertEquals(620L, match.amountDeltaCents) // +$6.20 tip delta
        assertTrue(match.autoSelected)

        // Re-importing the exact same CSV after committing must skip all rows as exact duplicates
        val committed = listOf(
            existingWhim.copy(
                amountCents = 4_820L,
                isReconciled = true,
                source = TransactionSource.RECONCILED_WHIM,
                importFingerprint = match.incomingTransaction.importFingerprint
            ),
            plan.newTransactions.first()
        )
        val secondPass = TransactionReconciler.reconcile(parsed.transactions, committed)
        assertEquals(2, secondPass.exactDuplicatesSkipped)
        assertEquals(0, secondPass.newTransactions.size)
        assertEquals(0, secondPass.whimMatches.size)
    }

    @Test
    fun billAutoMatcherMatchesVariableUtilityBillUsingExampleTransactionPattern() {
        val exampleTx = TransactionEntity(
            id = 7L,
            accountId = 1L,
            merchant = "ACH DEBIT CONED ELECTRIC #88321",
            category = "Bills & Utilities",
            amountCents = 11_800L,
            type = TransactionType.EXPENSE,
            epochMs = utcNoon(2026, 11, 14)
        )
        val extractedPattern = BillAutoMatcher.extractMatchPattern(exampleTx)
        assertEquals("coned electric", extractedPattern)

        val electricBill = RecurringBillEntity(
            id = 2L,
            name = "Electric & Gas",
            amountCents = 11_800L,
            dueDayOfMonth = 14,
            accountId = 1L,
            isPaidThisCycle = false,
            matchPattern = extractedPattern,
            amountTolerancePercent = 15,
            exampleTransactionId = 7L
        )

        val decemberTx = TransactionEntity(
            id = 20L,
            accountId = 1L,
            merchant = "CONED ELECTRIC",
            category = "Bills & Utilities",
            amountCents = 12_950L, // +9.7% winter spike, within ±15%
            type = TransactionType.EXPENSE,
            epochMs = utcNoon(2026, 12, 14)
        )

        val suggestions = BillAutoMatcher.findAutoMatches(listOf(electricBill), listOf(decemberTx))
        assertEquals(1, suggestions.size)
        assertEquals(2L, suggestions.first().bill.id)
        assertEquals(1_150L, suggestions.first().amountDifferenceCents)
    }

    @Test
    fun leakCatcherIdentifiesHabitTrapsSubscriptionsDebtOpportunityCostAndMitigationTips() {
        val txs = listOf(
            TransactionEntity(id = 1L, accountId = 1L, merchant = "Starbucks #101", category = "Dining & Coffee", amountCents = 750L, type = TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(id = 2L, accountId = 1L, merchant = "Starbucks #204", category = "Dining & Coffee", amountCents = 800L, type = TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(id = 3L, accountId = 1L, merchant = "Starbucks #101", category = "Dining & Coffee", amountCents = 700L, type = TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(id = 4L, accountId = 1L, merchant = "Netflix Subscription", category = "Subscriptions", amountCents = 1_799L, type = TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(id = 5L, accountId = 1L, merchant = "Trader Joe's", category = "Groceries", amountCents = 9_500L, type = TransactionType.EXPENSE, isFrivolous = false)
        )
        val debts = listOf(
            DebtEntity(id = 1L, name = "Sapphire", lender = "Chase", balanceCents = 100_000L, aprPercent = 25.0, minimumPaymentCents = 3_500L, dueDayOfMonth = 15)
        )
        val budgets = listOf(
            BudgetCategoryEntity(id = 1L, name = "Dining & Coffee", group = BudgetGroup.WANTS, monthlyLimitCents = 2_000L, spentThisMonthCents = 2_250L)
        )
        val decisions = listOf(
            ImpulseDecisionEntity(id = 1L, itemName = "Sneakers", amountCents = 12_000L, skippedAndSaved = true, recommendedAccount = "Checking")
        )

        val report = LeakCatcherEngine.analyze(txs, budgets, debts, decisions)
        assertEquals(4_049L, report.totalLeakCents) // 750+800+700+1799 (excludes Groceries)
        assertEquals(48_588L, report.annualizedLeakCents)
        assertEquals("Sapphire", report.highestAprDebtName)
        assertTrue(report.potentialAnnualDebtInterestSavedCents > 0L)
        assertEquals(1, report.habitTraps.size)
        assertEquals(3, report.habitTraps.first().visitCount)
        assertTrue(report.habitTraps.first().isHighFrequency)
        assertEquals(1, report.subscriptionCreeps.size)
        assertTrue(report.mitigationTips.size >= 3)
        assertEquals(12_000L, report.resistedSavingsCents)
    }
}
