// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

/**
 * Query complexity classification used by [AiQueryRouter] (Phase 2 #14).
 */
enum class AiQueryComplexity(val label: String) {
    SIMPLE_DETERMINISTIC("Simple / Math"),
    ROUTINE_SUMMARY("Routine Summary"),
    COMPLEX_MULTI_GOAL("Complex Multi-Goal")
}

/**
 * Execution tiers in WhimSafe's local-first AI cascade.
 */
enum class AiExecutionTier(val displayName: String) {
    FAST_ENGINE("Local Fast Engine (<10ms)"),
    SMALL_FINANCE_LLM("Small Finance LLM (LiteRT)"),
    AICORE_GEMINI_NANO("Gemini Nano (AICore)")
}

/**
 * Deterministic routing plan explaining which tier(s) will execute and why.
 */
data class AiRoutingDecision(
    val complexity: AiQueryComplexity,
    val preferredOrder: List<AiExecutionTier>,
    val guardrailActive: Boolean,
    val routingReason: String
)

/**
 * Pure-Kotlin Complexity-Aware Local AI Router (Phase 2 #14).
 *
 * Architectural "Why":
 * Running a 1B+ parameter LLM for `"Can I afford $50?"` wastes battery and adds 1–4 seconds of
 * latency for arithmetic our Kotlin engine solves in `<10ms`. Conversely, multi-goal trade-offs
 * benefit from AICore / Gemini Nano when available and healthy. This router picks the leanest
 * accurate tier while enforcing [DeviceHealthGuard] unconditionally.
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

    fun classifyComplexity(prompt: String, isStructuredTaskSummary: Boolean = false): AiQueryComplexity {
        if (isStructuredTaskSummary) return AiQueryComplexity.ROUTINE_SUMMARY
        val lower = prompt.trim().lowercase()
        if (lower.isBlank()) return AiQueryComplexity.SIMPLE_DETERMINISTIC

        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        val domainCount = financialDomains.count { words -> words.any { lower.contains(it) } }
        val hasComplexCue = complexKeywords.any { lower.contains(it) }
        val hasSimpleCue = simpleKeywords.any { lower.contains(it) }

        return when {
            (hasComplexCue && wordCount >= 7) || (domainCount >= 2 && wordCount >= 9) -> AiQueryComplexity.COMPLEX_MULTI_GOAL
            hasSimpleCue && wordCount <= 12 -> AiQueryComplexity.SIMPLE_DETERMINISTIC
            wordCount <= 6 -> AiQueryComplexity.SIMPLE_DETERMINISTIC
            else -> AiQueryComplexity.ROUTINE_SUMMARY
        }
    }

    fun route(
        complexity: AiQueryComplexity,
        preferredAiMode: String,
        geminiNanoReady: Boolean,
        smallModelReady: Boolean,
        deviceHealth: DeviceHealthSnapshot
    ): AiRoutingDecision {
        // Explicit Fast Engine mode always wins
        if (preferredAiMode == "FAST_HEURISTIC") {
            return AiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(AiExecutionTier.FAST_ENGINE),
                guardrailActive = false,
                routingReason = "User selected Fast Engine (<10ms)"
            )
        }

        // Thermal / Battery / RAM Guardrail unconditionally protects hardware over LLM modes
        val healthCheck = DeviceHealthGuard.evaluate(deviceHealth)
        if (!healthCheck.allowLlmInference) {
            return AiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(AiExecutionTier.FAST_ENGINE),
                guardrailActive = true,
                routingReason = healthCheck.reason ?: "Hardware guard active — using <10ms Fast Engine"
            )
        }

        // Explicit user overrides when device is healthy
        if (preferredAiMode == "GEMINI_NANO") {
            val order = buildList {
                if (geminiNanoReady) add(AiExecutionTier.AICORE_GEMINI_NANO)
                add(AiExecutionTier.FAST_ENGINE)
            }
            return AiRoutingDecision(
                complexity = complexity,
                preferredOrder = order,
                guardrailActive = false,
                routingReason = if (geminiNanoReady) "Pinned to Gemini Nano (AICore)" else "AICore unavailable — fallback to Fast Engine"
            )
        }

        if (preferredAiMode == "MEDIAPIPE") {
            val order = buildList {
                if (smallModelReady) add(AiExecutionTier.SMALL_FINANCE_LLM)
                add(AiExecutionTier.FAST_ENGINE)
            }
            return AiRoutingDecision(
                complexity = complexity,
                preferredOrder = order,
                guardrailActive = false,
                routingReason = if (smallModelReady) "Pinned to Small Finance LLM" else "No verified .task model — fallback to Fast Engine"
            )
        }

        // AUTO_LOCAL complexity-aware routing
        return when (complexity) {
            AiQueryComplexity.SIMPLE_DETERMINISTIC -> AiRoutingDecision(
                complexity = complexity,
                preferredOrder = listOf(AiExecutionTier.FAST_ENGINE),
                guardrailActive = false,
                routingReason = "Simple math/lookup -> <10ms Fast Engine (battery-optimal)"
            )

            AiQueryComplexity.ROUTINE_SUMMARY -> {
                val order = buildList {
                    if (smallModelReady) add(AiExecutionTier.SMALL_FINANCE_LLM)
                    if (geminiNanoReady) add(AiExecutionTier.AICORE_GEMINI_NANO)
                    add(AiExecutionTier.FAST_ENGINE)
                }
                val reason = when (order.first()) {
                    AiExecutionTier.SMALL_FINANCE_LLM -> "Routine summary -> Bundled Small Finance LLM"
                    AiExecutionTier.AICORE_GEMINI_NANO -> "Routine summary -> Gemini Nano (AICore)"
                    AiExecutionTier.FAST_ENGINE -> "Routine summary -> Fast Engine (no local LLM ready)"
                }
                AiRoutingDecision(complexity, order, guardrailActive = false, routingReason = reason)
            }

            AiQueryComplexity.COMPLEX_MULTI_GOAL -> {
                val order = buildList {
                    if (geminiNanoReady) add(AiExecutionTier.AICORE_GEMINI_NANO)
                    if (smallModelReady) add(AiExecutionTier.SMALL_FINANCE_LLM)
                    add(AiExecutionTier.FAST_ENGINE)
                }
                val reason = when (order.first()) {
                    AiExecutionTier.AICORE_GEMINI_NANO -> "Multi-goal trade-off -> Gemini Nano (AICore)"
                    AiExecutionTier.SMALL_FINANCE_LLM -> "Multi-goal trade-off -> Small Finance LLM (AICore unavailable)"
                    AiExecutionTier.FAST_ENGINE -> "Multi-goal trade-off -> Fast Engine (no local LLM ready)"
                }
                AiRoutingDecision(complexity, order, guardrailActive = false, routingReason = reason)
            }
        }
    }
}
