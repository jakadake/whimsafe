// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import android.content.Context
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.security.DataAnonymizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AiEngineStatus(
    val activeBackendName: String,
    val geminiNanoReady: Boolean,
    val mediaPipeModelReady: Boolean,
    val privacyBadge: String = "100% On-Device • Zero Cloud Upload • PII Anonymized",
    // Phase 2 Milestone 3 additions (#14 & #17, backward-compatible defaults):
    val activeTier: AiExecutionTier = AiExecutionTier.FAST_ENGINE,
    val guardrailActive: Boolean = false,
    val guardrailReason: String? = null
)

data class AiChatResponse(
    val answer: String,
    val engineUsed: String,
    val latencyMs: Long,
    // Phase 2 Milestone 3 additions (#14 & #17, backward-compatible defaults):
    val routingTier: AiExecutionTier = AiExecutionTier.FAST_ENGINE,
    val routingReason: String = "",
    val guardrailActive: Boolean = false,
    // Second Opinion risk-profile comparison additions (backward-compatible defaults):
    val question: String = "",
    val riskProfile: AiRiskProfile = AiRiskProfile.MEDIUM_RISK
)

/**
 * Complexity-Aware 3-Tier Local-First AI Cascade (Phase 2 #13, #14, #17):
 *   - Tier 0: Ultra-Fast Deterministic Kotlin Financial Engine (`<10ms`) — simple math & safe fallback
 *   - Tier 2: Bundled / Sideloaded Small Finance-Specialized Model (LiteRT `.task`, SHA-256 verified, AICore-independent)
 *   - Tier 1: Gemini Nano (Android AICore / ML Kit GenAI Prompt API) — optional smarter tier for multi-goal trade-offs
 *
 * Security & Hardware Guarantees:
 * - Every prompt sent to Tier 1 or Tier 2 is scrubbed through [DataAnonymizer.anonymizeForAiPrompt].
 * - [DeviceHealthGuard] blocks LLM inference under low battery (<15% unplugged), thermal throttling
 *   (>= MODERATE), or low available RAM (<512 MB), automatically routing to Tier 0.
 */
class LocalAiEngine(context: Context) {

    private val appContext = context.applicationContext
    private val geminiNano = GeminiNanoProvider()
    private val mediaPipe = MediaPipeLlmProvider(appContext)
    val modelManager = LocalModelManager(appContext)
    private val healthProvider = AndroidDeviceHealthProvider(appContext)

    fun getDeviceHealthSnapshot(): DeviceHealthSnapshot = healthProvider.snapshot()

    suspend fun detectStatus(settings: UserFinanceSettings): AiEngineStatus = withContext(Dispatchers.Default) {
        val nanoReady = geminiNano.isAvailable()
        val preferredModel = resolveActiveModelFileName(settings)
        val mpReady = modelManager.verifyModelBeforeLoad(preferredModel).isLoadable
        val health = healthProvider.snapshot()
        val guard = DeviceHealthGuard.evaluate(health)

        val activeTier = when {
            settings.preferredAiMode == "FAST_HEURISTIC" || !guard.allowLlmInference -> AiExecutionTier.FAST_ENGINE
            nanoReady && (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "GEMINI_NANO") -> AiExecutionTier.AICORE_GEMINI_NANO
            mpReady && (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "MEDIAPIPE") -> AiExecutionTier.SMALL_FINANCE_LLM
            else -> AiExecutionTier.FAST_ENGINE
        }

        AiEngineStatus(
            activeBackendName = activeTier.displayName,
            geminiNanoReady = nanoReady,
            mediaPipeModelReady = mpReady,
            activeTier = activeTier,
            guardrailActive = !guard.allowLlmInference,
            guardrailReason = guard.reason
        )
    }

    suspend fun generateSmartBudget(
        settings: UserFinanceSettings,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        strategy: BudgetStrategy
    ): GeneratedBudgetPlan = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val basePlan = LocalFinancialAnalyzer.generateBudget(
            monthlyIncomeCents = settings.monthlyNetIncomeCents,
            bills = bills,
            debts = debts,
            strategy = strategy
        )

        val sensitiveNames = buildList {
            debts.forEach { add(it.name); add(it.lender) }
            bills.forEach { add(it.name) }
        }

        val prompt = """
            You are a concise personal finance coach running locally on-device.
            Summarize this ${strategy.label} budget in 2 crisp sentences with one actionable tip to curb impulse buying:
            ${basePlan.summary}
        """.trimIndent()

        val execution = executeRoutedInference(
            settings = settings,
            userQuery = strategy.label,
            isStructuredTaskSummary = true,
            rawPrompt = prompt,
            fallbackText = basePlan.summary,
            sensitiveNames = sensitiveNames
        )
        basePlan.copy(
            summary = execution.text,
            engineUsed = execution.tier.displayName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    suspend fun analyzeStatement(
        settings: UserFinanceSettings,
        rawCsv: String,
        targetAccountId: Long,
        learnedRules: List<MerchantRuleEntity> = emptyList()
    ): StatementAnalysisReport = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val scrubbedCsv = DataAnonymizer.redactPii(rawCsv)
        val baseReport = LocalFinancialAnalyzer.analyzeStatementText(scrubbedCsv, targetAccountId, learnedRules)
        if (baseReport.parsed.transactions.isEmpty()) return@withContext baseReport

        val prompt = """
            You are an on-device financial analyst. Give a crisp 2-sentence takeaway on these anonymized bank statement findings:
            ${baseReport.narrative}
            Top categories: ${baseReport.topLeaks.joinToString("; ")}
        """.trimIndent()

        val execution = executeRoutedInference(
            settings = settings,
            userQuery = "statement summary",
            isStructuredTaskSummary = true,
            rawPrompt = prompt,
            fallbackText = baseReport.narrative,
            sensitiveNames = emptyList()
        )
        baseReport.copy(
            narrative = execution.text,
            engineUsed = execution.tier.displayName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    suspend fun askFinanceQuestion(
        question: String,
        settings: UserFinanceSettings,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>,
        transactions: List<TransactionEntity>,
        riskProfile: AiRiskProfile = settings.aiRiskProfile
    ): AiChatResponse = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val deterministicAnswer = LocalFinancialAnalyzer.answerQuickQuestion(
            question = question,
            breakdown = breakdown,
            debts = debts,
            transactions = transactions,
            riskProfile = riskProfile
        )

        val sensitiveNames = buildList {
            breakdown.accountCushions.forEach { add(it.account.name); add(it.account.institution) }
            debts.forEach { add(it.name); add(it.lender) }
        }

        val prompt = """
            You are WhimSafe, a fast local personal finance assistant. Answer the user's question in 2-3 concise sentences using ONLY these exact verified figures:
            ${riskProfile.promptGuidance()}
            Safe-to-spend whim balance: $${breakdown.safeToSpendWhimCents / 100.0}
            Daily whim allowance: $${breakdown.dailyWhimAllowanceCents / 100.0} (${breakdown.daysUntilPayday} days to payday)
            Total liquid cash: $${breakdown.totalLiquidCashCents / 100.0}
            Unpaid bills: $${breakdown.unpaidBillsCents / 100.0}
            Total debt: $${breakdown.totalDebtCents / 100.0}
            Reference analysis: $deterministicAnswer
            User question: $question
        """.trimIndent()

        val execution = executeRoutedInference(
            settings = settings,
            userQuery = question,
            isStructuredTaskSummary = false,
            rawPrompt = prompt,
            fallbackText = deterministicAnswer,
            sensitiveNames = sensitiveNames
        )
        AiChatResponse(
            answer = execution.text,
            engineUsed = execution.tier.displayName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
            routingTier = execution.tier,
            routingReason = execution.routingReason,
            guardrailActive = execution.guardrailActive,
            question = question.trim(),
            riskProfile = riskProfile
        )
    }

    private data class RoutedExecutionResult(
        val text: String,
        val tier: AiExecutionTier,
        val routingReason: String,
        val guardrailActive: Boolean
    )

    private suspend fun executeRoutedInference(
        settings: UserFinanceSettings,
        userQuery: String,
        isStructuredTaskSummary: Boolean,
        rawPrompt: String,
        fallbackText: String,
        sensitiveNames: List<String>
    ): RoutedExecutionResult {
        val complexity = AiQueryRouter.classifyComplexity(userQuery, isStructuredTaskSummary)
        val health = healthProvider.snapshot()
        val preferredModel = resolveActiveModelFileName(settings)
        val smallModelReady = modelManager.verifyModelBeforeLoad(preferredModel).isLoadable
        val nanoReady = if (complexity == AiQueryComplexity.SIMPLE_DETERMINISTIC && settings.preferredAiMode == "AUTO_LOCAL") {
            false // Skip AICore IPC on simple math queries for <10ms latency
        } else {
            geminiNano.isAvailable()
        }

        val decision = AiQueryRouter.route(
            complexity = complexity,
            preferredAiMode = settings.preferredAiMode,
            geminiNanoReady = nanoReady,
            smallModelReady = smallModelReady,
            deviceHealth = health
        )

        val anonymizedPrompt = DataAnonymizer.anonymizeForAiPrompt(rawPrompt, sensitiveNames)

        for (tier in decision.preferredOrder) {
            when (tier) {
                AiExecutionTier.FAST_ENGINE -> {
                    return RoutedExecutionResult(fallbackText, tier, decision.routingReason, decision.guardrailActive)
                }
                AiExecutionTier.AICORE_GEMINI_NANO -> {
                    val res = geminiNano.generate(anonymizedPrompt)
                    if (res.isSuccess) {
                        return RoutedExecutionResult(res.getOrThrow(), tier, decision.routingReason, decision.guardrailActive)
                    }
                }
                AiExecutionTier.SMALL_FINANCE_LLM -> {
                    val res = mediaPipe.generate(preferredModel, anonymizedPrompt)
                    if (res.isSuccess) {
                        return RoutedExecutionResult(res.getOrThrow(), tier, decision.routingReason, decision.guardrailActive)
                    }
                }
            }
        }

        return RoutedExecutionResult(fallbackText, AiExecutionTier.FAST_ENGINE, decision.routingReason, decision.guardrailActive)
    }

    /** Prefers the bundled/installed Finance Mini model if present, otherwise uses settings.localLlmModelPath. */
    private fun resolveActiveModelFileName(settings: UserFinanceSettings): String {
        val financeMini = LocalModelCatalog.FINANCE_MINI.fileName
        return if (modelManager.verifyModelBeforeLoad(financeMini).isLoadable) {
            financeMini
        } else {
            settings.localLlmModelPath
        }
    }
}
