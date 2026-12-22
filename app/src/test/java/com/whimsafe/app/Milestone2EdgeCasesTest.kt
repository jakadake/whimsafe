// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.domain.BillAutoMatcher
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.domain.TransactionReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Milestone 2 — Round 2 (Edge Cases, 2-pass boundary sweep).
 * Tests exact ±3-day / ±15% boundaries, two identical same-day coffees in one CSV,
 * 1:1 bipartite matching contention, manual bill uncheck guard, and empty-history safety.
 */
class Milestone2EdgeCasesTest {

    private fun utcNoon(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun reconcilerEnforcesExactThreeDayAndFifteenPercentBoundaries() {
        val whim = TransactionEntity(
            id = 1L,
            accountId = 1L,
            merchant = "Bistro Cafe",
            category = "Impulse & Fun",
            amountCents = 10_000L, // $100.00 -> max ±15% = $15.00 ($85.00..$115.00)
            type = TransactionType.EXPENSE,
            isFrivolous = true,
            epochMs = utcNoon(2026, 12, 10),
            source = TransactionSource.MANUAL_WHIM
        )

        // Exactly +3 days and +15% ($115.00) -> MUST match
        val onBoundary = TransactionEntity(
            id = 0L, accountId = 1L, merchant = "Bistro Cafe", category = "Dining & Coffee",
            amountCents = 11_500L, type = TransactionType.EXPENSE, epochMs = utcNoon(2026, 12, 13),
            source = TransactionSource.IMPORTED_STATEMENT
        )
        assertEquals(1, TransactionReconciler.reconcile(listOf(onBoundary), listOf(whim)).whimMatches.size)

        // +4 days (outside window) -> MUST NOT match
        val outsideDate = onBoundary.copy(epochMs = utcNoon(2026, 12, 14))
        assertEquals(0, TransactionReconciler.reconcile(listOf(outsideDate), listOf(whim)).whimMatches.size)

        // +$15.01 (1 cent outside ±15%) -> MUST NOT match
        val outsideAmount = onBoundary.copy(amountCents = 11_501L)
        assertEquals(0, TransactionReconciler.reconcile(listOf(outsideAmount), listOf(whim)).whimMatches.size)
    }

    @Test
    fun twoIdenticalSameDayCoffeesImportBothOnceThenSkipBothOnReimport() {
        val csv = """
            Date,Description,Amount
            2026-12-10,Starbucks Coffee,-5.50
            2026-12-10,Starbucks Coffee,-5.50
        """.trimIndent()
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L)
        assertEquals(2, parsed.transactions.size)
        // Fingerprints must differ via occurrence index (#0 vs #1)
        assertTrue(parsed.transactions[0].importFingerprint != parsed.transactions[1].importFingerprint)

        val firstPlan = TransactionReconciler.reconcile(parsed.transactions, emptyList())
        assertEquals(2, firstPlan.newTransactions.size)
        assertEquals(0, firstPlan.exactDuplicatesSkipped)

        // Re-importing the exact same CSV skips BOTH rows
        val secondPlan = TransactionReconciler.reconcile(parsed.transactions, firstPlan.newTransactions)
        assertEquals(0, secondPlan.newTransactions.size)
        assertEquals(2, secondPlan.exactDuplicatesSkipped)
    }

    @Test
    fun reconcilerEnforcesStrictOneToOneMatchingWhenTwoWhimsCompete() {
        val w1 = TransactionEntity(
            id = 1L, accountId = 1L, merchant = "Target", category = "Impulse & Fun",
            amountCents = 5_000L, type = TransactionType.EXPENSE, epochMs = utcNoon(2026, 12, 10),
            source = TransactionSource.MANUAL_WHIM
        )
        val w2 = TransactionEntity(
            id = 2L, accountId = 1L, merchant = "Target", category = "Impulse & Fun",
            amountCents = 5_400L, type = TransactionType.EXPENSE, epochMs = utcNoon(2026, 12, 10),
            source = TransactionSource.MANUAL_WHIM
        )
        val incoming = TransactionEntity(
            id = 0L, accountId = 1L, merchant = "TARGET #0412", category = "Impulse & Fun",
            amountCents = 5_000L, type = TransactionType.EXPENSE, epochMs = utcNoon(2026, 12, 10),
            source = TransactionSource.IMPORTED_STATEMENT
        )
        val plan = TransactionReconciler.reconcile(listOf(incoming), listOf(w1, w2))
        assertEquals(1, plan.whimMatches.size)
        // Exact-amount whim w1 wins over w2
        assertEquals(1L, plan.whimMatches.first().whimTransaction.id)
    }

    @Test
    fun billAutoMatcherRespectsAlreadyPaidFlagAndLastAutoMatchedTimestampGuard() {
        val txTime = utcNoon(2026, 12, 15)
        val billPaid = RecurringBillEntity(
            id = 1L, name = "Fiber Internet", amountCents = 6_500L, dueDayOfMonth = 15, accountId = 1L,
            isPaidThisCycle = true, matchPattern = "fiber internet"
        )
        val billManuallyUnchecked = RecurringBillEntity(
            id = 2L, name = "Water Utility", amountCents = 4_000L, dueDayOfMonth = 15, accountId = 1L,
            isPaidThisCycle = false, matchPattern = "water utility", lastAutoMatchedEpochMs = txTime
        )
        val txs = listOf(
            TransactionEntity(id = 10L, accountId = 1L, merchant = "FIBER INTERNET", category = "Bills & Utilities", amountCents = 6_500L, type = TransactionType.EXPENSE, epochMs = txTime),
            TransactionEntity(id = 11L, accountId = 1L, merchant = "WATER UTILITY", category = "Bills & Utilities", amountCents = 4_000L, type = TransactionType.EXPENSE, epochMs = txTime)
        )
        val matches = BillAutoMatcher.findAutoMatches(listOf(billPaid, billManuallyUnchecked), txs)
        assertEquals(0, matches.size)
    }

    @Test
    fun csvDateParserSupportsMultipleFormatsAndFallsBackCleanlyWhenAbsent() {
        assertEquals(utcNoon(2026, 12, 1), StatementParser.extractDateEpochMs(listOf("2026-12-01", "Starbucks", "-7.50")))
        assertEquals(utcNoon(2026, 12, 1), StatementParser.extractDateEpochMs(listOf("12/01/2026", "Starbucks", "-7.50")))
        assertEquals(utcNoon(2026, 1, 5), StatementParser.extractDateEpochMs(listOf("1/5/2026", "Starbucks", "-7.50")))
        assertEquals(null, StatementParser.extractDateEpochMs(listOf("NoDateHere", "Starbucks", "-7.50")))
    }

    @Test
    fun leakCatcherHandlesEmptyVaultCleanly() {
        val report = LeakCatcherEngine.analyze(emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(0L, report.totalLeakCents)
        assertEquals(0L, report.annualizedLeakCents)
        assertTrue(report.categoryLeaks.isEmpty())
        assertTrue(report.habitTraps.isEmpty())
        assertTrue(report.subscriptionCreeps.isEmpty())
        assertTrue(report.mitigationTips.isEmpty())
    }
}
