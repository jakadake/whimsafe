// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.shared.ai.AiQueryRouter as SharedAiQueryRouter
import com.whimsafe.shared.ai.SharedAiExecutionTier
import com.whimsafe.shared.ai.SharedAiQueryComplexity

enum class AiQueryComplexity(val label: String) {
    SIMPLE_DETERMINISTIC("Simple / Math"),
    ROUTINE_SUMMARY("Routine Summary"),
    COMPLEX_MULTI_GOAL("Complex Multi-Goal");

    internal fun toShared(): SharedAiQueryComplexity = when (this) {
        SIMPLE_DETERMINISTIC -> SharedAiQueryComplexity.SIMPLE_DETERMINISTIC
        ROUTINE_SUMMARY -> SharedAiQueryComplexity.ROUTINE_SUMMARY
        COMPLEX_MULTI_GOAL -> SharedAiQueryComplexity.COMPLEX_MULTI_GOAL
    }
}

enum class AiExecutionTier(val displayName: String) {
    FAST_ENGINE("Local Fast Engine (<10ms)"),
    SMALL_FINANCE_LLM("Small Finance LLM (LiteRT)"),
    AICORE_GEMINI_NANO("Gemini Nano (AICore)")
}

data class AiRoutingDecision(
    val complexity: AiQueryComplexity,
    val preferredOrder: List<AiExecutionTier>,
    val guardrailActive: Boolean,
    val routingReason: String
)

/**
 * Android adapter delegating Complexity-Aware Local AI Routing to `:shared` [SharedAiQueryRouter].
 */
object AiQueryRouter {

    fun classifyComplexity(prompt: String, isStructuredTaskSummary: Boolean = false): AiQueryComplexity =
        when (SharedAiQueryRouter.classifyComplexity(prompt, isStructuredTaskSummary)) {
            SharedAiQueryComplexity.SIMPLE_DETERMINISTIC -> AiQueryComplexity.SIMPLE_DETERMINISTIC
            SharedAiQueryComplexity.ROUTINE_SUMMARY -> AiQueryComplexity.ROUTINE_SUMMARY
            SharedAiQueryComplexity.COMPLEX_MULTI_GOAL -> AiQueryComplexity.COMPLEX_MULTI_GOAL
        }

    fun route(
        complexity: AiQueryComplexity,
        preferredAiMode: String,
        geminiNanoReady: Boolean,
        smallModelReady: Boolean,
        deviceHealth: DeviceHealthSnapshot
    ): AiRoutingDecision {
        val shared = SharedAiQueryRouter.route(
            complexity = complexity.toShared(),
            preferredAiMode = preferredAiMode,
            geminiNanoReady = geminiNanoReady,
            smallModelReady = smallModelReady,
            deviceHealth = deviceHealth.toShared()
        )
        return AiRoutingDecision(
            complexity = when (shared.complexity) {
                SharedAiQueryComplexity.SIMPLE_DETERMINISTIC -> AiQueryComplexity.SIMPLE_DETERMINISTIC
                SharedAiQueryComplexity.ROUTINE_SUMMARY -> AiQueryComplexity.ROUTINE_SUMMARY
                SharedAiQueryComplexity.COMPLEX_MULTI_GOAL -> AiQueryComplexity.COMPLEX_MULTI_GOAL
            },
            preferredOrder = shared.preferredOrder.map {
                when (it) {
                    SharedAiExecutionTier.FAST_ENGINE -> AiExecutionTier.FAST_ENGINE
                    SharedAiExecutionTier.SMALL_FINANCE_LLM -> AiExecutionTier.SMALL_FINANCE_LLM
                    SharedAiExecutionTier.AICORE_GEMINI_NANO -> AiExecutionTier.AICORE_GEMINI_NANO
                }
            },
            guardrailActive = shared.guardrailActive,
            routingReason = shared.routingReason
        )
    }
}
