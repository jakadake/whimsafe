// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

/**
 * Represents a one-tap offline prompt chip on the Local AI tab (Phase 2 #8).
 *
 * Each chip is engineered to hit a deterministic `<10ms` path in [LocalFinancialAnalyzer] even
 * on devices without AICore or a downloaded `.task` LLM, while still benefiting from on-device
 * LLM enrichment when available.
 */
data class AiStarterChip(
    val id: String,
    val label: String,
    val prompt: String,
    val categoryTag: String
)

/**
 * Modular registry of Tap-to-Ask Starter Chips displayed in [com.whimsafe.app.ui.screens.AiCoachScreen].
 * Kept as a standalone pure-Kotlin catalog so unit tests can execute every chip against
 * [LocalFinancialAnalyzer.answerQuickQuestion] and verify zero PII leakage and non-empty answers.
 */
object AiStarterPrompts {
    val ALL: List<AiStarterChip> = listOf(
        AiStarterChip(
            id = "daily_limit",
            label = "Daily Safe Limit",
            prompt = "What is my safe daily whim limit until payday?",
            categoryTag = "Whim"
        ),
        AiStarterChip(
            id = "afford_50",
            label = "Can I afford $50?",
            prompt = "Can I afford a $50 impulse purchase right now?",
            categoryTag = "Check"
        ),
        AiStarterChip(
            id = "leaks",
            label = "Where am I leaking?",
            prompt = "Where am I leaking money on frivolous spending?",
            categoryTag = "Leaks"
        ),
        AiStarterChip(
            id = "debt_plan",
            label = "Debt Strategy",
            prompt = "Which debt should I pay off first with Avalanche vs Snowball?",
            categoryTag = "Debt"
        ),
        AiStarterChip(
            id = "bills_check",
            label = "Bills & Cushion",
            prompt = "How much cash is reserved for upcoming bills and my safety cushion?",
            categoryTag = "Bills"
        ),
        AiStarterChip(
            id = "savings_check",
            label = "Savings Impact",
            prompt = "How do my savings goals affect my safe-to-spend balance?",
            categoryTag = "Savings"
        )
    )
}
