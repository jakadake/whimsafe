// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.ai

enum class SharedAiQueryComplexity(val label: String) {
    SIMPLE_DETERMINISTIC("Simple / Math"),
    ROUTINE_SUMMARY("Routine Summary"),
    COMPLEX_MULTI_GOAL("Complex Multi-Goal")
}

enum class SharedAiExecutionTier(val displayName: String) {
    FAST_ENGINE("Local Fast Engine (<10ms)"),
    SMALL_FINANCE_LLM("Small Finance LLM (LiteRT)"),
    AICORE_GEMINI_NANO("Gemini Nano (AICore)")
}

data class SharedAiRoutingDecision(
    val complexity: SharedAiQueryComplexity,
    val preferredOrder: List<SharedAiExecutionTier>,
    val guardrailActive: Boolean,
    val routingReason: String
)

/**
 * Pure-Kotlin Complexity-Aware Local AI Router (Single Source of Truth for Android & iOS).
 */
object AiQueryRouter {

    private val complexKeywords = listOf(
        " vs ", "versus", "compare", "trade-off", "tradeoff", "strategy", "prioritize",
        "should i", "or should", "balance between", "optimize", "long-term", "plan for"
    )
    private val simpleKeywords = listOf(
        "can i afford", "daily safe limit", "daily whim", "how much", "what is my",
        "bills & cushion", "upcoming bills", "safety cushion", "where am i leaking", "whim balance"
    )
    private val financialDomains = listOf(
        listOf("debt", "apr", "loan", "avalanche", "snowball", "card"),
        listOf("saving", "goal", "emergency", "trip", "fund"),
        listOf("budget", "bill", "rent", "groceries", "leak", "subscription")
    )

    fun classifyComplexity(prompt: String, isStructuredTaskSummary: Boolean = false): SharedAiQueryComplexity {
        if (isStructuredTaskSummary) return SharedAiQueryComplexity.ROUTINE_SUMMARY
        val lower = prompt.trim().lowercase()
        if (lower.isBlank()) return SharedAiQueryComplexity.SIMPLE_DETERMINISTIC

        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        val domainCount = financialDomains.count { words -> words.any { lower.contains(it) } }
        val hasComplexCue = complexKeywords.any { lower.contains(it) }
        val hasSimpleCue = simpleKeywords.any { lower.contains(it) }

        return when {
            (hasComplexCue && wordCount >= 7) || (domainCount >= 2 && wordCount >= 9) -> SharedAiQueryComplexity.COMPLEX_MULTI_GOAL
            hasSimpleCue && wordCount <= 12 -> SharedAiQueryComplexity.SIMPLE_DETERMINISTIC
            wordCount <= 6 -> SharedAiQueryComplexity.SIMPLE_DETERMINISTIC
            else -> SharedAiQueryComplexity.ROUTINE_SUMMARY
        }
    }

    fun route(
        complexity: SharedAiQueryComplexity,
        preferredAiMode: String,
        geminiNanoReady: Boolean,
        smallModelReady: Boolean,
        deviceHealth: SharedDeviceHealthSnapshot
    ): SharedAiRoutingDecision {
        if (preferredAiMode == "FAST_HEURISTIC") {
            return SharedAiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(SharedAiExecutionTier.FAST_ENGINE),
                guardrailActive = false,
                routingReason = "User selected Fast Engine (<10ms)"
            )
        }

        val healthCheck = DeviceHealthGuard.evaluate(deviceHealth)
        if (!healthCheck.allowLlmInference) {
            return SharedAiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(SharedAiExecutionTier.FAST_ENGINE),
                guardrailActive = true,
                routingReason = healthCheck.reason ?: "Hardware guard active — using <10ms Fast Engine"
            )
        }

        if (preferredAiMode == "GEMINI_NANO") {
            val order = buildList {
                if (geminiNanoReady) add(SharedAiExecutionTier.AICORE_GEMINI_NANO)
                add(SharedAiExecutionTier.FAST_ENGINE)
            }
            return SharedAiRoutingDecision(
                complexity = complexity,
                preferredOrder = order,
                guardrailActive = false,
                routingReason = if (geminiNanoReady) "Pinned to Gemini Nano (AICore)" else "AICore unavailable — fallback to Fast Engine"
            )
        }

        if (preferredAiMode == "MEDIAPIPE") {
            val order = buildList {
                if (smallModelReady) add(SharedAiExecutionTier.SMALL_FINANCE_LLM)
                add(SharedAiExecutionTier.FAST_ENGINE)
            }
            return SharedAiRoutingDecision(
                complexity = complexity,
                preferredOrder = order,
                guardrailActive = false,
                routingReason = if (smallModelReady) "Pinned to Small Finance LLM" else "No verified .task model — fallback to Fast Engine"
            )
        }

        return when (complexity) {
            SharedAiQueryComplexity.SIMPLE_DETERMINISTIC -> SharedAiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(SharedAiExecutionTier.FAST_ENGINE),
                guardrailActive = false,
                routingReason = "Simple math/lookup -> <10ms Fast Engine (battery-optimal)"
            )

            SharedAiQueryComplexity.ROUTINE_SUMMARY -> {
                val order = buildList {
                    if (smallModelReady) add(SharedAiExecutionTier.SMALL_FINANCE_LLM)
                    if (geminiNanoReady) add(SharedAiExecutionTier.AICORE_GEMINI_NANO)
                    add(SharedAiExecutionTier.FAST_ENGINE)
                }
                val reason = when (order.first()) {
                    SharedAiExecutionTier.SMALL_FINANCE_LLM -> "Routine summary -> Bundled Small Finance LLM"
                    SharedAiExecutionTier.AICORE_GEMINI_NANO -> "Routine summary -> Gemini Nano (AICore)"
                    SharedAiExecutionTier.FAST_ENGINE -> "Routine summary -> Fast Engine (no local LLM ready)"
                }
                SharedAiRoutingDecision(complexity, order, guardrailActive = false, routingReason = reason)
            }

            SharedAiQueryComplexity.COMPLEX_MULTI_GOAL -> {
                val order = buildList {
                    if (geminiNanoReady) add(SharedAiExecutionTier.AICORE_GEMINI_NANO)
                    if (smallModelReady) add(SharedAiExecutionTier.SMALL_FINANCE_LLM)
                    add(SharedAiExecutionTier.FAST_ENGINE)
                }
                val reason = when (order.first()) {
                    SharedAiExecutionTier.AICORE_GEMINI_NANO -> "Multi-goal trade-off -> Gemini Nano (AICore)"
                    SharedAiExecutionTier.SMALL_FINANCE_LLM -> "Multi-goal trade-off -> Small Finance LLM (AICore unavailable)"
                    SharedAiExecutionTier.FAST_ENGINE -> "Multi-goal trade-off -> Fast Engine (no local LLM ready)"
                }
                SharedAiRoutingDecision(complexity, order, guardrailActive = false, routingReason = reason)
            }
        }
    }
}
