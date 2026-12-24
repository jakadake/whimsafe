// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.shared.ai.LocalModelCatalog as SharedLocalModelCatalog
import com.whimsafe.shared.ai.SharedLocalModelSpec

data class LocalModelSpec(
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
 * Android adapter delegating local `.task` model catalog metadata to `:shared`.
 */
object LocalModelCatalog {

    val FINANCE_MINI = SharedLocalModelCatalog.FINANCE_MINI.toApp()
    val GEMMA_3_1B = SharedLocalModelCatalog.GEMMA_3_1B.toApp()
    val ALL: List<LocalModelSpec> = listOf(FINANCE_MINI, GEMMA_3_1B)

    fun findByFileName(fileName: String): LocalModelSpec? =
        SharedLocalModelCatalog.findByFileName(fileName)?.toApp()

    private fun SharedLocalModelSpec.toApp(): LocalModelSpec = LocalModelSpec(
        id = id,
        displayName = displayName,
        fileName = fileName,
        expectedSha256Hex = expectedSha256Hex,
        minSizeBytes = minSizeBytes,
        approxSizeMb = approxSizeMb,
        minRamMb = minRamMb,
        specializationTag = specializationTag,
        isBundledAssetCandidate = isBundledAssetCandidate
    )
}
