// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.crypto.PlatformCrypto
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType
import com.whimsafe.shared.time.IsoDate
import kotlin.math.abs
import kotlin.math.max

data class SharedWhimReconciliationMatch(
    val whimTransaction: SharedTransaction,
    val incomingTransaction: SharedTransaction,
    val confidenceScore: Double,
    val amountDeltaCents: Long,
    val autoSelected: Boolean
)

data class SharedReconciliationPlan(
    val newTransactions: List<SharedTransaction>,
    val exactDuplicatesSkipped: Int,
    val whimMatches: List<SharedWhimReconciliationMatch>
)

/**
 * Pure-Kotlin 2-stage Transaction Reconciliation & Deduplication Engine
 * (Single Source of Truth for Android & iOS via [PlatformCrypto] and [IsoDate]).
 */
object TransactionReconciler {

    const val DEFAULT_DATE_WINDOW_DAYS: Long = 3L
    const val DEFAULT_AMOUNT_VARIANCE_RATIO: Double = 0.15
    private const val ONE_DAY_MS: Long = 86_400_000L
    private const val AUTO_SELECT_THRESHOLD: Double = 0.75

    fun computeImportFingerprint(
        accountId: Long,
        epochMs: Long,
        merchant: String,
        amountCents: Long,
        type: SharedTransactionType,
        occurrenceIndex: Int = 0
    ): String {
        val utcDay = IsoDate.fromEpochMillisUtc(epochMs).toString()
        val normMerchant = MerchantDictionaryEngine.normalizeMerchant(merchant)
        val canonical = "$accountId|$utcDay|$normMerchant|${amountCents.coerceAtLeast(0L)}|${type.name}|$occurrenceIndex"
        return PlatformCrypto.sha256Hex(canonical.encodeToByteArray())
    }

    fun reconcile(
        incoming: List<SharedTransaction>,
        existing: List<SharedTransaction>,
        dateWindowDays: Long = DEFAULT_DATE_WINDOW_DAYS,
        amountVarianceRatio: Double = DEFAULT_AMOUNT_VARIANCE_RATIO
    ): SharedReconciliationPlan {
        if (incoming.isEmpty()) return SharedReconciliationPlan(emptyList(), 0, emptyList())

        val safeWindowMs = dateWindowDays.coerceAtLeast(0L) * ONE_DAY_MS
        val safeVariance = amountVarianceRatio.coerceIn(0.0, 0.50)

        val existingFingerprints = existing
            .mapNotNull { it.importFingerprint.takeIf { fp -> fp.isNotBlank() } }
            .toMutableSet()

        var duplicatesSkipped = 0
        val nonDuplicateIncoming = mutableListOf<SharedTransaction>()
        for (tx in incoming) {
            val fp = tx.importFingerprint.ifBlank {
                computeImportFingerprint(tx.accountId, tx.epochMs, tx.merchant, tx.amountCents, tx.type)
            }
            val stamped = if (tx.importFingerprint.isBlank()) tx.copy(importFingerprint = fp) else tx
            if (fp in existingFingerprints) {
                duplicatesSkipped++
            } else {
                existingFingerprints.add(fp)
                nonDuplicateIncoming.add(stamped)
            }
        }

        val openWhims = existing.filter {
            it.source == SharedTransactionSource.MANUAL_WHIM &&
                !it.isReconciled &&
                it.type == SharedTransactionType.EXPENSE &&
                it.amountCents > 0L
        }

        if (openWhims.isEmpty()) {
            return SharedReconciliationPlan(nonDuplicateIncoming, duplicatesSkipped, emptyList())
        }

        data class ScoredPair(
            val incomingIdx: Int,
            val whimIdx: Int,
            val score: Double
        )

        val candidatePairs = mutableListOf<ScoredPair>()
        nonDuplicateIncoming.forEachIndexed { incIdx, inc ->
            if (inc.type != SharedTransactionType.EXPENSE || inc.amountCents <= 0L) return@forEachIndexed
            openWhims.forEachIndexed { whimIdx, whim ->
                val score = scoreWhimMatch(whim, inc, safeWindowMs, safeVariance)
                if (score != null) {
                    candidatePairs.add(ScoredPair(incIdx, whimIdx, score))
                }
            }
        }

        val matchedIncomingIndices = mutableSetOf<Int>()
        val matchedWhimIndices = mutableSetOf<Int>()
        val selectedMatches = mutableListOf<SharedWhimReconciliationMatch>()

        for (pair in candidatePairs.sortedByDescending { it.score }) {
            if (pair.incomingIdx in matchedIncomingIndices || pair.whimIdx in matchedWhimIndices) continue
            matchedIncomingIndices.add(pair.incomingIdx)
            matchedWhimIndices.add(pair.whimIdx)
            val whim = openWhims[pair.whimIdx]
            val inc = nonDuplicateIncoming[pair.incomingIdx]
            selectedMatches.add(
                SharedWhimReconciliationMatch(
                    whimTransaction = whim,
                    incomingTransaction = inc,
                    confidenceScore = pair.score,
                    amountDeltaCents = inc.amountCents - whim.amountCents,
                    autoSelected = pair.score >= AUTO_SELECT_THRESHOLD
                )
            )
        }

        val remainingNew = nonDuplicateIncoming.filterIndexed { idx, _ -> idx !in matchedIncomingIndices }
        return SharedReconciliationPlan(
            newTransactions = remainingNew,
            exactDuplicatesSkipped = duplicatesSkipped,
            whimMatches = selectedMatches
        )
    }

    private fun scoreWhimMatch(
        whim: SharedTransaction,
        incoming: SharedTransaction,
        maxDateDiffMs: Long,
        maxAmountVarianceRatio: Double
    ): Double? {
        val dateDiffMs = abs(incoming.epochMs - whim.epochMs)
        if (dateDiffMs > maxDateDiffMs) return null

        val amountDiff = abs(incoming.amountCents - whim.amountCents)
        val maxAllowedDiff = (whim.amountCents * maxAmountVarianceRatio).toLong()
        if (amountDiff > maxAllowedDiff) return null

        val merchantSim = computeMerchantSimilarity(whim.merchant, incoming.merchant)
        val isExactAmount = amountDiff == 0L
        val meetsMerchantThreshold = merchantSim >= 0.5 || (isExactAmount && dateDiffMs <= ONE_DAY_MS && merchantSim >= 0.25)
        if (!meetsMerchantThreshold) return null

        val amountScore = if (whim.amountCents > 0L) {
            (1.0 - (amountDiff.toDouble() / max(1L, whim.amountCents).toDouble())).coerceIn(0.0, 1.0)
        } else 0.0
        val dateScore = if (maxDateDiffMs > 0L) {
            (1.0 - (dateDiffMs.toDouble() / maxDateDiffMs.toDouble())).coerceIn(0.0, 1.0)
        } else 1.0

        return (merchantSim * 0.50 + amountScore * 0.35 + dateScore * 0.15).coerceIn(0.0, 1.0)
    }

    fun computeMerchantSimilarity(a: String, b: String): Double =
        MerchantDictionaryEngine.computeMerchantSimilarity(a, b)
}
