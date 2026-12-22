// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.max

/**
 * Candidate match linking a previously logged manual Whim purchase to a newly imported bank
 * statement row (Phase 2 #9).
 *
 * [amountDeltaCents] = `incomingTransaction.amountCents - whimTransaction.amountCents`.
 * Positive delta means the settled charge was higher than estimated (e.g., restaurant tip added);
 * negative delta means the settled charge was lower (e.g., discount applied).
 */
data class WhimReconciliationMatch(
    val whimTransaction: TransactionEntity,
    val incomingTransaction: TransactionEntity,
    val confidenceScore: Double,
    val amountDeltaCents: Long,
    val autoSelected: Boolean
)

/**
 * Output of [TransactionReconciler.reconcile], displayed in the Import Reconciliation Preview
 * Dialog before any database write executes.
 */
data class ReconciliationPlan(
    val newTransactions: List<TransactionEntity>,
    val exactDuplicatesSkipped: Int,
    val whimMatches: List<WhimReconciliationMatch>
)

/**
 * Pure-Kotlin 2-stage Transaction Reconciliation & Deduplication Engine (Phase 2 #9).
 *
 * Stage 1 — Exact Statement Deduplication:
 *   Computes a deterministic SHA-256 `importFingerprint` over `(accountId, utcDay, normalizedMerchant,
 *   amountCents, type, sameDayBatchIndex)`. Re-importing overlapping monthly CSVs skips already-stored
 *   fingerprints cleanly with zero duplicates.
 *
 * Stage 2 — Fuzzy Whim Reconciliation:
 *   Links incoming `EXPENSE` rows to un-reconciled `MANUAL_WHIM` rows within `±3 days` and `±15%`
 *   amount variance using normalized merchant similarity. Uses greedy highest-confidence 1:1
 *   assignment so one bank row never matches two whims and vice versa.
 */
object TransactionReconciler {

    const val DEFAULT_DATE_WINDOW_DAYS: Long = 3L
    const val DEFAULT_AMOUNT_VARIANCE_RATIO: Double = 0.15
    private const val ONE_DAY_MS: Long = 86_400_000L
    private const val AUTO_SELECT_THRESHOLD: Double = 0.75

    /**
     * Computes a deterministic SHA-256 hex fingerprint for an imported statement row.
     * [occurrenceIndex] differentiates genuinely separate identical purchases on the same day
     * within a single CSV (e.g., two $5.50 coffees on the same morning), while ensuring
     * re-importing that same CSV produces the exact same fingerprints (`#0`, `#1`) and skips both.
     */
    fun computeImportFingerprint(
        accountId: Long,
        epochMs: Long,
        merchant: String,
        amountCents: Long,
        type: TransactionType,
        occurrenceIndex: Int = 0
    ): String {
        val utcDay = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).toLocalDate().toString()
        val normMerchant = MerchantDictionaryEngine.normalizeMerchant(merchant)
        val canonical = "$accountId|$utcDay|$normMerchant|${amountCents.coerceAtLeast(0L)}|${type.name}|$occurrenceIndex"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Plans deduplication and Whim reconciliation for [incoming] statement rows against [existing]
     * vault transactions without mutating either list.
     */
    fun reconcile(
        incoming: List<TransactionEntity>,
        existing: List<TransactionEntity>,
        dateWindowDays: Long = DEFAULT_DATE_WINDOW_DAYS,
        amountVarianceRatio: Double = DEFAULT_AMOUNT_VARIANCE_RATIO
    ): ReconciliationPlan {
        if (incoming.isEmpty()) return ReconciliationPlan(emptyList(), 0, emptyList())

        val safeWindowMs = dateWindowDays.coerceAtLeast(0L) * ONE_DAY_MS
        val safeVariance = amountVarianceRatio.coerceIn(0.0, 0.50)

        val existingFingerprints = existing
            .mapNotNull { it.importFingerprint.takeIf { fp -> fp.isNotBlank() } }
            .toMutableSet()

        // Stage 1: Exact statement deduplication
        var duplicatesSkipped = 0
        val nonDuplicateIncoming = mutableListOf<TransactionEntity>()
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

        // Stage 2: Score candidate 1:1 matches against un-reconciled MANUAL_WHIM expenses
        val openWhims = existing.filter {
            it.source == TransactionSource.MANUAL_WHIM &&
                !it.isReconciled &&
                it.type == TransactionType.EXPENSE &&
                it.amountCents > 0L
        }

        if (openWhims.isEmpty()) {
            return ReconciliationPlan(nonDuplicateIncoming, duplicatesSkipped, emptyList())
        }

        data class ScoredPair(
            val incomingIdx: Int,
            val whimIdx: Int,
            val score: Double
        )

        val candidatePairs = mutableListOf<ScoredPair>()
        nonDuplicateIncoming.forEachIndexed { incIdx, inc ->
            if (inc.type != TransactionType.EXPENSE || inc.amountCents <= 0L) return@forEachIndexed
            openWhims.forEachIndexed { whimIdx, whim ->
                val score = scoreWhimMatch(whim, inc, safeWindowMs, safeVariance)
                if (score != null) {
                    candidatePairs.add(ScoredPair(incIdx, whimIdx, score))
                }
            }
        }

        // Greedy highest-confidence 1:1 bipartite assignment
        val matchedIncomingIndices = mutableSetOf<Int>()
        val matchedWhimIndices = mutableSetOf<Int>()
        val selectedMatches = mutableListOf<WhimReconciliationMatch>()

        for (pair in candidatePairs.sortedByDescending { it.score }) {
            if (pair.incomingIdx in matchedIncomingIndices || pair.whimIdx in matchedWhimIndices) continue
            matchedIncomingIndices.add(pair.incomingIdx)
            matchedWhimIndices.add(pair.whimIdx)
            val whim = openWhims[pair.whimIdx]
            val inc = nonDuplicateIncoming[pair.incomingIdx]
            selectedMatches.add(
                WhimReconciliationMatch(
                    whimTransaction = whim,
                    incomingTransaction = inc,
                    confidenceScore = pair.score,
                    amountDeltaCents = inc.amountCents - whim.amountCents,
                    autoSelected = pair.score >= AUTO_SELECT_THRESHOLD
                )
            )
        }

        val remainingNew = nonDuplicateIncoming.filterIndexed { idx, _ -> idx !in matchedIncomingIndices }
        return ReconciliationPlan(
            newTransactions = remainingNew,
            exactDuplicatesSkipped = duplicatesSkipped,
            whimMatches = selectedMatches
        )
    }

    /**
     * Scores a potential `(whim, incoming)` pair in `0.0..1.0`, or returns `null` if outside
     * the date window, amount variance, or merchant similarity thresholds.
     */
    private fun scoreWhimMatch(
        whim: TransactionEntity,
        incoming: TransactionEntity,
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
        // Require strong merchant match (>= 0.5), or moderate (>= 0.25) when exact amount & within 1 day
        val meetsMerchantThreshold = merchantSim >= 0.5 || (isExactAmount && dateDiffMs <= ONE_DAY_MS && merchantSim >= 0.25)
        if (!meetsMerchantThreshold) return null

        val amountScore = if (whim.amountCents > 0L) {
            (1.0 - (amountDiff.toDouble() / max(1L, whim.amountCents).toDouble())).coerceIn(0.0, 1.0)
        } else 0.0
        val dateScore = if (maxDateDiffMs > 0L) {
            (1.0 - (dateDiffMs.toDouble() / maxDateDiffMs.toDouble())).coerceIn(0.0, 1.0)
        } else 1.0

        // Weighted blend: 50% merchant similarity, 35% amount proximity, 15% date proximity
        return (merchantSim * 0.50 + amountScore * 0.35 + dateScore * 0.15).coerceIn(0.0, 1.0)
    }

    /**
     * Computes merchant similarity in `0.0..1.0` after POS prefix normalization.
     * Substring containment (e.g., `"corner cafe"` inside `"sq corner cafe downtown"`) yields >= 0.85.
     */
    fun computeMerchantSimilarity(a: String, b: String): Double {
        val normA = MerchantDictionaryEngine.normalizeMerchant(a)
        val normB = MerchantDictionaryEngine.normalizeMerchant(b)
        if (normA.isBlank() || normB.isBlank()) return 0.0
        if (normA == normB) return 1.0
        if (normA.length >= 3 && normB.contains(normA)) return 0.88
        if (normB.length >= 3 && normA.contains(normB)) return 0.88

        val tokensA = normA.split(" ").filter { it.length >= 2 }.toSet()
        val tokensB = normB.split(" ").filter { it.length >= 2 }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return intersection.toDouble() / union.toDouble()
    }
}
