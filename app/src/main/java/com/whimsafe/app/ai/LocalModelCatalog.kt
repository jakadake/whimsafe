// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

/**
 * Specification for an offline MediaPipe / LiteRT `.task` model managed in app-private storage
 * (`filesDir/models/`) (Phase 2 #13 & #17).
 *
 * Architectural "Why":
 * Decoupling model metadata into a pure-Kotlin catalog lets alpha builds package or sideload
 * an AICore-independent small finance-specialized model while retaining SHA-256 verification
 * and RAM/storage preflight checks across diverse Android hardware.
 */
data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    /** Optional pinned SHA-256 lowercase hex digest; null permits alpha sideloads while still logging computed SHA-256. */
    val expectedSha256Hex: String?,
    val minSizeBytes: Long,
    val approxSizeMb: Int,
    val minRamMb: Int,
    val specializationTag: String,
    val isBundledAssetCandidate: Boolean
)

/**
 * Curated offline catalog of supported local `.task` model slots (zero cloud downloads in alpha).
 */
object LocalModelCatalog {

    val FINANCE_MINI = LocalModelSpec(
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

    val GEMMA_3_1B = LocalModelSpec(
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

    val ALL: List<LocalModelSpec> = listOf(FINANCE_MINI, GEMMA_3_1B)

    fun findByFileName(fileName: String): LocalModelSpec? =
        ALL.firstOrNull { it.fileName.equals(fileName.trim(), ignoreCase = true) }
}
