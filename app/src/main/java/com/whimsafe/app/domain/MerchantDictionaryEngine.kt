// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.MerchantRuleEntity

/**
 * Pure-Kotlin On-Device Merchant Learning Dictionary Engine (Phase 2 #19).
 *
 * Architectural "Why":
 * Bank CSV/PDF statements prepend noisy POS processor prefixes (`SQ *`, `TST*`, `PAYPAL *`,
 * `POS DEBIT`, `CHECKCARD`) and append store numbers (`#1042`, `00381`) that break naive exact
 * string matching. Normalizing into a canonical lowercase pattern lets WhimSafe:
 * 1. Match user-taught merchant overrides in `<1ms` per row with zero LLM latency.
 * 2. Power fuzzy Whim reconciliation (#9), Smart Bill Auto-Matching (#10), and Leak Catcher
 *    habit grouping (#11) from one consistent merchant normalizer.
 */
object MerchantDictionaryEngine {

    private const val MAX_PATTERN_LENGTH = 64

    /** Canonical category options surfaced in the "Teach Category" UI dialog. */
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

    /**
     * Normalizes a raw bank statement merchant string into a stable lowercase pattern.
     * Example: `"SQ *CORNER CAFE #1042"` -> `"corner cafe"`.
     */
    fun normalizeMerchant(raw: String): String {
        var cleaned = raw
            .filter { !it.isISOControl() }
            .trim()
            .trimStart('=', '+', '@')
            .trim()

        // Iteratively strip known POS processor prefixes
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

    /**
     * Matches [rawMerchant] against user-learned [rules] in `<1ms`:
     * 1. Exact normalized pattern match wins immediately.
     * 2. Otherwise, the longest normalized pattern (`length >= 3`) contained in [rawMerchant] wins.
     */
    fun matchLearnedRule(rawMerchant: String, rules: List<MerchantRuleEntity>): MerchantRuleEntity? {
        if (rules.isEmpty()) return null
        val normalized = normalizeMerchant(rawMerchant)
        if (normalized.length < 2) return null

        rules.firstOrNull { it.normalizedPattern == normalized }?.let { return it }

        return rules
            .filter { it.normalizedPattern.length >= 3 && normalized.contains(it.normalizedPattern) }
            .maxByOrNull { it.normalizedPattern.length }
    }

    /**
     * Builds a sanitized [MerchantRuleEntity] ready for Room upsert, returning `null` if the
     * normalized pattern is too short (`< 2` chars) to avoid overly broad catch-all rules.
     */
    fun buildRule(
        rawMerchant: String,
        category: String,
        isFrivolous: Boolean,
        nowEpochMs: Long = System.currentTimeMillis()
    ): MerchantRuleEntity? {
        val normalized = normalizeMerchant(rawMerchant)
        if (normalized.length < 2) return null
        val safeCategory = category.filter { !it.isISOControl() }.trim().ifBlank { "General Shopping" }.take(40)
        val safeLabel = StatementParser.sanitizeMerchant(rawMerchant).take(48)
        return MerchantRuleEntity(
            normalizedPattern = normalized,
            displayLabel = safeLabel,
            category = safeCategory,
            isFrivolous = isFrivolous,
            hitCount = 1,
            updatedEpochMs = nowEpochMs
        )
    }
}
