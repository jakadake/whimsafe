// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.MerchantDictionaryEngine as SharedMerchantDictionaryEngine

/**
 * Android Room-facing adapter delegating merchant normalization & rule matching to `:shared`.
 */
object MerchantDictionaryEngine {

    val AVAILABLE_CATEGORIES: List<String> = SharedMerchantDictionaryEngine.AVAILABLE_CATEGORIES

    fun normalizeMerchant(raw: String): String =
        SharedMerchantDictionaryEngine.normalizeMerchant(raw)

    fun matchLearnedRule(rawMerchant: String, rules: List<MerchantRuleEntity>): MerchantRuleEntity? =
        SharedMerchantDictionaryEngine.matchLearnedRule(rawMerchant, rules.map { it.toShared() })?.toEntity()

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
