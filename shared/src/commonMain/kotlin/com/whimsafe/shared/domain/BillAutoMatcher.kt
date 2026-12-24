// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionType
import kotlin.math.abs
import kotlin.math.roundToLong

data class SharedBillMatchSuggestion(
    val bill: SharedRecurringBill,
    val matchedTransaction: SharedTransaction,
    val amountDifferenceCents: Long,
    val matchReason: String
)

/**
 * Pure-Kotlin Smart Bill Auto-Matcher with Example Transaction Picker support
 * (Single Source of Truth for Android & iOS).
 */
object BillAutoMatcher {

    const val MIN_TOLERANCE_PERCENT: Int = 0
    const val MAX_TOLERANCE_PERCENT: Int = 50
    const val DEFAULT_TOLERANCE_PERCENT: Int = 15

    fun extractMatchPattern(tx: SharedTransaction): String =
        MerchantDictionaryEngine.normalizeMerchant(tx.merchant)

    fun findAutoMatches(
        bills: List<SharedRecurringBill>,
        incomingTransactions: List<SharedTransaction>
    ): List<SharedBillMatchSuggestion> {
        val eligibleBills = bills.filter { !it.isPaidThisCycle && it.amountCents > 0L }
        val eligibleTxs = incomingTransactions.filter {
            (it.type == SharedTransactionType.EXPENSE || it.type == SharedTransactionType.DEBT_PAYMENT) && it.amountCents > 0L
        }
        if (eligibleBills.isEmpty() || eligibleTxs.isEmpty()) return emptyList()

        val usedTxIndices = mutableSetOf<Int>()
        val suggestions = mutableListOf<SharedBillMatchSuggestion>()

        for (bill in eligibleBills) {
            val effectivePattern = bill.matchPattern.trim().ifBlank {
                MerchantDictionaryEngine.normalizeMerchant(bill.name)
            }
            if (effectivePattern.length < 3) continue

            val tolerancePct = bill.amountTolerancePercent.coerceIn(MIN_TOLERANCE_PERCENT, MAX_TOLERANCE_PERCENT)
            val maxAllowedDiff = (bill.amountCents * (tolerancePct / 100.0)).roundToLong()

            var bestTxIdx = -1
            var bestDiff = Long.MAX_VALUE

            eligibleTxs.forEachIndexed { idx, tx ->
                if (idx in usedTxIndices) return@forEachIndexed
                val lastMatched = bill.lastAutoMatchedEpochMs
                if (lastMatched != null && tx.epochMs <= lastMatched) return@forEachIndexed

                val normTx = MerchantDictionaryEngine.normalizeMerchant(tx.merchant)
                val merchantMatches = normTx.contains(effectivePattern) ||
                    (normTx.length >= 3 && effectivePattern.contains(normTx)) ||
                    MerchantDictionaryEngine.computeMerchantSimilarity(effectivePattern, normTx) >= 0.65
                if (!merchantMatches) return@forEachIndexed

                val diff = abs(tx.amountCents - bill.amountCents)
                if (diff <= maxAllowedDiff && diff < bestDiff) {
                    bestDiff = diff
                    bestTxIdx = idx
                }
            }

            if (bestTxIdx >= 0) {
                usedTxIndices.add(bestTxIdx)
                val matchedTx = eligibleTxs[bestTxIdx]
                val reason = if (bill.matchPattern.isNotBlank()) {
                    "Matched rule \"${bill.matchPattern}\" (±$tolerancePct%)"
                } else {
                    "Matched bill name \"${bill.name}\" (±$tolerancePct%)"
                }
                suggestions.add(
                    SharedBillMatchSuggestion(
                        bill = bill,
                        matchedTransaction = matchedTx,
                        amountDifferenceCents = matchedTx.amountCents - bill.amountCents,
                        matchReason = reason
                    )
                )
            }
        }
        return suggestions
    }

    fun previewExampleMatches(
        pattern: String,
        expectedAmountCents: Long,
        tolerancePercent: Int,
        transactions: List<SharedTransaction>
    ): List<SharedTransaction> {
        val cleanPattern = MerchantDictionaryEngine.normalizeMerchant(pattern)
        if (cleanPattern.length < 3 || expectedAmountCents <= 0L) return emptyList()
        val tol = tolerancePercent.coerceIn(MIN_TOLERANCE_PERCENT, MAX_TOLERANCE_PERCENT)
        val maxDiff = (expectedAmountCents * (tol / 100.0)).roundToLong()

        return transactions.filter { tx ->
            if (tx.type != SharedTransactionType.EXPENSE && tx.type != SharedTransactionType.DEBT_PAYMENT) return@filter false
            if (tx.amountCents <= 0L) return@filter false
            val normTx = MerchantDictionaryEngine.normalizeMerchant(tx.merchant)
            val nameOk = normTx.contains(cleanPattern) ||
                MerchantDictionaryEngine.computeMerchantSimilarity(cleanPattern, normTx) >= 0.65
            nameOk && abs(tx.amountCents - expectedAmountCents) <= maxDiff
        }
    }
}
