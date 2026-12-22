// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import kotlin.math.abs
import kotlin.math.roundToLong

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
 * Pure-Kotlin Smart Bill Auto-Matcher with Example Transaction Picker support (Phase 2 #10).
 *
 * Architectural "Why":
 * Variable utility bills (electric, gas, water) fluctuate ±10–15% month-to-month, so exact-amount
 * matching fails in real life. Pairing a user-picked Example Transaction's normalized merchant
 * pattern with a configurable tolerance (`0%..50%`, default `15%`) automates monthly bill tracking
 * while keeping manual Paid toggles strictly authoritative.
 */
object BillAutoMatcher {

    const val MIN_TOLERANCE_PERCENT: Int = 0
    const val MAX_TOLERANCE_PERCENT: Int = 50
    const val DEFAULT_TOLERANCE_PERCENT: Int = 15

    /** Extracts a clean normalized merchant match pattern from a user-selected example transaction. */
    fun extractMatchPattern(tx: TransactionEntity): String =
        MerchantDictionaryEngine.normalizeMerchant(tx.merchant)

    /**
     * Scans [incomingTransactions] against unpaid [bills] and returns 1:1 [BillMatchSuggestion]s.
     *
     * Guardrails:
     * - Already-paid bills (`isPaidThisCycle == true`) are skipped.
     * - Transactions with `epochMs <= bill.lastAutoMatchedEpochMs` are skipped so manually unchecking
     *   a bill never immediately re-checks on old statement history.
     * - Each transaction can satisfy at most one bill.
     */
    fun findAutoMatches(
        bills: List<RecurringBillEntity>,
        incomingTransactions: List<TransactionEntity>
    ): List<BillMatchSuggestion> {
        val eligibleBills = bills.filter { !it.isPaidThisCycle && it.amountCents > 0L }
        val eligibleTxs = incomingTransactions.filter {
            (it.type == TransactionType.EXPENSE || it.type == TransactionType.DEBT_PAYMENT) && it.amountCents > 0L
        }
        if (eligibleBills.isEmpty() || eligibleTxs.isEmpty()) return emptyList()

        val usedTxIndices = mutableSetOf<Int>()
        val suggestions = mutableListOf<BillMatchSuggestion>()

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
                    TransactionReconciler.computeMerchantSimilarity(effectivePattern, normTx) >= 0.65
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
                    BillMatchSuggestion(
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

    /**
     * Live preview helper for the Example Transaction Picker dialog: shows which past transactions
     * in the local vault match the chosen [pattern] and [tolerancePercent].
     */
    fun previewExampleMatches(
        pattern: String,
        expectedAmountCents: Long,
        tolerancePercent: Int,
        transactions: List<TransactionEntity>
    ): List<TransactionEntity> {
        val cleanPattern = MerchantDictionaryEngine.normalizeMerchant(pattern)
        if (cleanPattern.length < 3 || expectedAmountCents <= 0L) return emptyList()
        val tol = tolerancePercent.coerceIn(MIN_TOLERANCE_PERCENT, MAX_TOLERANCE_PERCENT)
        val maxDiff = (expectedAmountCents * (tol / 100.0)).roundToLong()

        return transactions.filter { tx ->
            if (tx.type != TransactionType.EXPENSE && tx.type != TransactionType.DEBT_PAYMENT) return@filter false
            if (tx.amountCents <= 0L) return@filter false
            val normTx = MerchantDictionaryEngine.normalizeMerchant(tx.merchant)
            val nameOk = normTx.contains(cleanPattern) ||
                TransactionReconciler.computeMerchantSimilarity(cleanPattern, normTx) >= 0.65
            nameOk && abs(tx.amountCents - expectedAmountCents) <= maxDiff
        }
    }
}
