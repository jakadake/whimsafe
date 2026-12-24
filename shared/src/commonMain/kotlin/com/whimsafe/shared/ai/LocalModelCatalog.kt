// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.ai

data class SharedLocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val expectedSha256Hex: String?,
    val minSizeBytes: Long,
    val approxSizeMb: Int,
    val minRamMb: Int,
    val specializationTag: String,
    val isBundledAssetCandidate: Boolean
)

/**
 * Shared curated offline catalog of supported local `.task` model slots.
 */
object LocalModelCatalog {

    val FINANCE_MINI = SharedLocalModelSpec(
        id = "whimsafe_finance_mini",
        displayName = "WhimSafe Finance Mini (INT4)",
        fileName = "whimsafe-finance-mini-int4.task",
        expectedSha256Hex = null,
        minSizeBytes = 1_000_000L,
        approxSizeMb = 420,
        minRamMb = 3072,
        specializationTag = "Finance-Specialized (AICore-Independent)",
        isBundledAssetCandidate = true
    )

    val GEMMA_3_1B = SharedLocalModelSpec(
        id = "gemma3_1b_int4",
        displayName = "Gemma 3 1B Instruct (INT4)",
        fileName = "gemma3-1b-it-int4.task",
        expectedSha256Hex = null,
        minSizeBytes = 1_000_000L,
        approxSizeMb = 550,
        minRamMb = 4096,
        specializationTag = "General On-Device LLM",
        isBundledAssetCandidate = false
    )

    val ALL: List<SharedLocalModelSpec> = listOf(FINANCE_MINI, GEMMA_3_1B)

    fun findByFileName(fileName: String): SharedLocalModelSpec? =
        ALL.firstOrNull { it.fileName.equals(fileName.trim(), ignoreCase = true) }
}
