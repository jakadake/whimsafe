// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.BillAutoMatcher as SharedBillAutoMatcher

/**
 * Suggested auto-match linking an unpaid [RecurringBillEntity] to an incoming statement transaction
 * (Phase 2 #10). Surfaced in the Import Preview Dialog so the user retains transparent control.
 */
data class BillMatchSuggestion(
    val bill: RecurringBillEntity,
    val matchedTransaction: TransactionEntity,
    val amountDifferenceCents: Long,
    val matchReason: String
)

/**
 * Android Room-facing adapter delegating Smart Bill Auto-Matching to `:shared`.
 */
object BillAutoMatcher {

    const val MIN_TOLERANCE_PERCENT: Int = SharedBillAutoMatcher.MIN_TOLERANCE_PERCENT
    const val MAX_TOLERANCE_PERCENT: Int = SharedBillAutoMatcher.MAX_TOLERANCE_PERCENT
    const val DEFAULT_TOLERANCE_PERCENT: Int = SharedBillAutoMatcher.DEFAULT_TOLERANCE_PERCENT

    fun extractMatchPattern(tx: TransactionEntity): String =
        SharedBillAutoMatcher.extractMatchPattern(tx.toShared())

    fun findAutoMatches(
        bills: List<RecurringBillEntity>,
        incomingTransactions: List<TransactionEntity>
    ): List<BillMatchSuggestion> = SharedBillAutoMatcher.findAutoMatches(
        bills = bills.map { it.toShared() },
        incomingTransactions = incomingTransactions.map { it.toShared() }
    ).map { s ->
        BillMatchSuggestion(
            bill = s.bill.toEntity(),
            matchedTransaction = s.matchedTransaction.toEntity(),
            amountDifferenceCents = s.amountDifferenceCents,
            matchReason = s.matchReason
        )
    }

    fun previewExampleMatches(
        pattern: String,
        expectedAmountCents: Long,
        tolerancePercent: Int,
        transactions: List<TransactionEntity>
    ): List<TransactionEntity> = SharedBillAutoMatcher.previewExampleMatches(
        pattern = pattern,
        expectedAmountCents = expectedAmountCents,
        tolerancePercent = tolerancePercent,
        transactions = transactions.map { it.toShared() }
    ).map { it.toEntity() }
}
