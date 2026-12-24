// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.ai

data class SharedAiStarterChip(
    val id: String,
    val label: String,
    val prompt: String,
    val categoryTag: String
)

/**
 * Shared registry of Tap-to-Ask Starter Chips for Android and iOS.
 */
object AiStarterPrompts {
    val ALL: List<SharedAiStarterChip> = listOf(
        SharedAiStarterChip(
            id = "daily_limit",
            label = "Daily Safe Limit",
            prompt = "What is my safe daily whim limit until payday?",
            categoryTag = "Whim"
        ),
        SharedAiStarterChip(
            id = "afford_50",
            label = "Can I afford $50?",
            prompt = "Can I afford a $50 impulse purchase right now?",
            categoryTag = "Check"
        ),
        SharedAiStarterChip(
            id = "leaks",
            label = "Where am I leaking?",
            prompt = "Where am I leaking money on frivolous spending?",
            categoryTag = "Leaks"
        ),
        SharedAiStarterChip(
            id = "debt_plan",
            label = "Debt Strategy",
            prompt = "Which debt should I pay off first with Avalanche vs Snowball?",
            categoryTag = "Debt"
        ),
        SharedAiStarterChip(
            id = "bills_check",
            label = "Bills & Cushion",
            prompt = "How much cash is reserved for upcoming bills and my safety cushion?",
            categoryTag = "Bills"
        ),
        SharedAiStarterChip(
            id = "savings_check",
            label = "Savings Impact",
            prompt = "How do my savings goals affect my safe-to-spend balance?",
            categoryTag = "Savings"
        )
    )
}
