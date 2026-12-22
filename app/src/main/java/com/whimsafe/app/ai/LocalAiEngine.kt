// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import android.content.Context
import com.whimsafe.app.data.local.DebtEntity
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
    val privacyBadge: String = "100% On-Device • Zero Cloud Upload • PII Anonymized"
)

data class AiChatResponse(
    val answer: String,
    val engineUsed: String,
    val latencyMs: Long
)

/**
 * 3-Tier Local-First AI Cascade:
 *   1. Gemini Nano (Android AICore / ML Kit GenAI Prompt API)
 *   2. MediaPipe Tasks GenAI (Local quantized Gemma .task file)
 *   3. Ultra-Fast Deterministic Local Financial Engine (<10ms fallback)
 *
 * Every prompt sent to Tier 1 or Tier 2 is first scrubbed through DataAnonymizer
 * (redacting PANs, SSNs, IBANs, account/routing numbers, emails, phones, and
 * pseudonymizing bank/lender/account names).
 */
class LocalAiEngine(context: Context) {

    private val geminiNano = GeminiNanoProvider()
    private val mediaPipe = MediaPipeLlmProvider(context.applicationContext)

    suspend fun detectStatus(settings: UserFinanceSettings): AiEngineStatus = withContext(Dispatchers.Default) {
        val nanoReady = geminiNano.isAvailable()
        val mpReady = mediaPipe.isModelFilePresent(settings.localLlmModelPath)
        val active = when {
            settings.preferredAiMode == "FAST_HEURISTIC" -> "Local Fast Engine (<10ms)"
            nanoReady && (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "GEMINI_NANO") -> "Gemini Nano (AICore On-Device)"
            mpReady && (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "MEDIAPIPE") -> "MediaPipe Local LLM (LiteRT)"
            else -> "Local Fast Engine (On-Device)"
        }
        AiEngineStatus(
            activeBackendName = active,
            geminiNanoReady = nanoReady,
            mediaPipeModelReady = mpReady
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

        val (enrichedText, engineName) = runLocalLlmOrFallback(
            settings = settings,
            rawPrompt = prompt,
            fallbackText = basePlan.summary,
            sensitiveNames = sensitiveNames
        )
        basePlan.copy(
            summary = enrichedText,
            engineUsed = engineName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    suspend fun analyzeStatement(
        settings: UserFinanceSettings,
        rawCsv: String,
        targetAccountId: Long,
        learnedRules: List<com.whimsafe.app.data.local.MerchantRuleEntity> = emptyList()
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

        val (enrichedText, engineName) = runLocalLlmOrFallback(
            settings = settings,
            rawPrompt = prompt,
            fallbackText = baseReport.narrative,
            sensitiveNames = emptyList()
        )
        baseReport.copy(
            narrative = enrichedText,
            engineUsed = engineName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    suspend fun askFinanceQuestion(
        question: String,
        settings: UserFinanceSettings,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>,
        transactions: List<TransactionEntity>
    ): AiChatResponse = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val deterministicAnswer = LocalFinancialAnalyzer.answerQuickQuestion(question, breakdown, debts, transactions)

        val sensitiveNames = buildList {
            breakdown.accountCushions.forEach { add(it.account.name); add(it.account.institution) }
            debts.forEach { add(it.name); add(it.lender) }
        }

        val prompt = """
            You are WhimSafe, a fast local personal finance assistant. Answer the user's question in 2-3 concise sentences using ONLY these exact verified figures:
            Safe-to-spend whim balance: $${breakdown.safeToSpendWhimCents / 100.0}
            Daily whim allowance: $${breakdown.dailyWhimAllowanceCents / 100.0} (${breakdown.daysUntilPayday} days to payday)
            Total liquid cash: $${breakdown.totalLiquidCashCents / 100.0}
            Unpaid bills: $${breakdown.unpaidBillsCents / 100.0}
            Total debt: $${breakdown.totalDebtCents / 100.0}
            Reference analysis: $deterministicAnswer
            User question: $question
        """.trimIndent()

        val (answer, engineName) = runLocalLlmOrFallback(
            settings = settings,
            rawPrompt = prompt,
            fallbackText = deterministicAnswer,
            sensitiveNames = sensitiveNames
        )
        AiChatResponse(
            answer = answer,
            engineUsed = engineName,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    private suspend fun runLocalLlmOrFallback(
        settings: UserFinanceSettings,
        rawPrompt: String,
        fallbackText: String,
        sensitiveNames: List<String> = emptyList()
    ): Pair<String, String> {
        val prompt = DataAnonymizer.anonymizeForAiPrompt(rawPrompt, sensitiveNames)
        if (settings.preferredAiMode == "FAST_HEURISTIC") {
            return fallbackText to "Local Fast Engine (<10ms)"
        }
        if (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "GEMINI_NANO") {
            val nanoResult = geminiNano.generate(prompt)
            if (nanoResult.isSuccess) {
                return nanoResult.getOrThrow() to "Gemini Nano (AICore On-Device)"
            }
        }
        if (settings.preferredAiMode == "AUTO_LOCAL" || settings.preferredAiMode == "MEDIAPIPE") {
            val mpResult = mediaPipe.generate(settings.localLlmModelPath, prompt)
            if (mpResult.isSuccess) {
                return mpResult.getOrThrow() to "MediaPipe Local LLM (LiteRT)"
            }
        }
        return fallbackText to "Local Fast Engine (On-Device)"
    }
}
