// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.shared.ai.AiStarterPrompts as SharedAiStarterPrompts

data class AiStarterChip(
    val id: String,
    val label: String,
    val prompt: String,
    val categoryTag: String
)

/**
 * Android adapter delegating Tap-to-Ask starter chip registry to `:shared`.
 */
object AiStarterPrompts {
    val ALL: List<AiStarterChip> = SharedAiStarterPrompts.ALL.map {
        AiStarterChip(it.id, it.label, it.prompt, it.categoryTag)
    }
}
