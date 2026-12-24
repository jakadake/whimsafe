// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.TransactionReconciler as SharedTransactionReconciler

data class WhimReconciliationMatch(
    val whimTransaction: TransactionEntity,
    val incomingTransaction: TransactionEntity,
    val confidenceScore: Double,
    val amountDeltaCents: Long,
    val autoSelected: Boolean
)

data class ReconciliationPlan(
    val newTransactions: List<TransactionEntity>,
    val exactDuplicatesSkipped: Int,
    val whimMatches: List<WhimReconciliationMatch>
)

/**
 * Android Room-facing adapter delegating 2-stage Transaction Reconciliation & Deduplication to `:shared`.
 */
object TransactionReconciler {

    const val DEFAULT_DATE_WINDOW_DAYS: Long = SharedTransactionReconciler.DEFAULT_DATE_WINDOW_DAYS
    const val DEFAULT_AMOUNT_VARIANCE_RATIO: Double = SharedTransactionReconciler.DEFAULT_AMOUNT_VARIANCE_RATIO

    fun computeImportFingerprint(
        accountId: Long,
        epochMs: Long,
        merchant: String,
        amountCents: Long,
        type: TransactionType,
        occurrenceIndex: Int = 0
    ): String = SharedTransactionReconciler.computeImportFingerprint(
        accountId = accountId,
        epochMs = epochMs,
        merchant = merchant,
        amountCents = amountCents,
        type = type.toShared(),
        occurrenceIndex = occurrenceIndex
    )

    fun reconcile(
        incoming: List<TransactionEntity>,
        existing: List<TransactionEntity>,
        dateWindowDays: Long = DEFAULT_DATE_WINDOW_DAYS,
        amountVarianceRatio: Double = DEFAULT_AMOUNT_VARIANCE_RATIO
    ): ReconciliationPlan {
        val shared = SharedTransactionReconciler.reconcile(
            incoming = incoming.map { it.toShared() },
            existing = existing.map { it.toShared() },
            dateWindowDays = dateWindowDays,
            amountVarianceRatio = amountVarianceRatio
        )
        return ReconciliationPlan(
            newTransactions = shared.newTransactions.map { it.toEntity() },
            exactDuplicatesSkipped = shared.exactDuplicatesSkipped,
            whimMatches = shared.whimMatches.map { m ->
                WhimReconciliationMatch(
                    whimTransaction = m.whimTransaction.toEntity(),
                    incomingTransaction = m.incomingTransaction.toEntity(),
                    confidenceScore = m.confidenceScore,
                    amountDeltaCents = m.amountDeltaCents,
                    autoSelected = m.autoSelected
                )
            }
        )
    }

    fun computeMerchantSimilarity(a: String, b: String): Double =
        SharedTransactionReconciler.computeMerchantSimilarity(a, b)
}
