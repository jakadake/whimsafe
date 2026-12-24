// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedMerchantRule

/**
 * Shared On-Device Merchant Learning Dictionary Engine (Single Source of Truth for Android & iOS).
 */
object MerchantDictionaryEngine {

    private const val MAX_PATTERN_LENGTH = 64

    val AVAILABLE_CATEGORIES: List<String> = listOf(
        "Dining & Coffee",
        "Impulse & Fun",
        "Subscriptions",
        "Groceries",
        "Gas & Transit",
        "Bills & Utilities",
        "General Shopping",
        "Debt Payment",
        "Income"
    )

    private val leadingNoisePrefixes = listOf(
        Regex("^(sq\\s*\\*|tst\\s*\\*|sp\\s*\\*|pp\\s*\\*|paypal\\s*\\*|amzn\\s*mktp\\s*us\\*?)", RegexOption.IGNORE_CASE),
        Regex("^(pos\\s+debit|ach\\s+debit|debit\\s+card\\s+purchase|checkcard\\s*\\d*|purchase\\s+authorized\\s+on\\s+\\d{2}/\\d{2})", RegexOption.IGNORE_CASE),
        Regex("^(payment\\s*:\\s*|savings\\s+goal\\s*:\\s*)", RegexOption.IGNORE_CASE)
    )

    private val storeNumberNoise = Regex("(#\\s*\\d+|\\b\\d{4,}\\b)")
    private val nonAlnumNoise = Regex("[^a-z0-9\\s]+")
    private val multiSpace = Regex("\\s+")

    fun normalizeMerchant(raw: String): String {
        var cleaned = raw
            .filter { !it.isISOControl() }
            .trim()
            .trimStart('=', '+', '@')
            .trim()

        var changed = true
        var passes = 0
        while (changed && passes < 3) {
            changed = false
            for (prefix in leadingNoisePrefixes) {
                val stripped = cleaned.replace(prefix, "").trim()
                if (stripped.length != cleaned.length) {
                    cleaned = stripped
                    changed = true
                }
            }
            passes++
        }

        return cleaned
            .lowercase()
            .replace(storeNumberNoise, " ")
            .replace(nonAlnumNoise, " ")
            .replace(multiSpace, " ")
            .trim()
            .take(MAX_PATTERN_LENGTH)
    }

    fun matchLearnedRule(rawMerchant: String, rules: List<SharedMerchantRule>): SharedMerchantRule? {
        if (rules.isEmpty()) return null
        val normalized = normalizeMerchant(rawMerchant)
        if (normalized.length < 2) return null

        rules.firstOrNull { it.normalizedPattern == normalized }?.let { return it }

        return rules
            .filter { it.normalizedPattern.length >= 3 && normalized.contains(it.normalizedPattern) }
            .maxByOrNull { it.normalizedPattern.length }
    }

    /**
     * Computes merchant similarity in `0.0..1.0` after POS prefix normalization.
     * Substring containment (e.g., `"corner cafe"` inside `"sq corner cafe downtown"`) yields >= 0.85.
     */
    fun computeMerchantSimilarity(a: String, b: String): Double {
        val normA = normalizeMerchant(a)
        val normB = normalizeMerchant(b)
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
