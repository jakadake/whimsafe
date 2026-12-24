// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.domain.ParsedStatementResult
import com.whimsafe.shared.ai.LocalFinancialAnalyzer as SharedLocalFinancialAnalyzer
import com.whimsafe.shared.ai.SharedBudgetStrategy
import com.whimsafe.shared.domain.SharedAccountSpendingCushion
import com.whimsafe.shared.domain.SharedBalanceBreakdown

data class StrategyAllocationPreview(
    val needsPct: Int,
    val wantsPct: Int,
    val savingsPct: Int,
    val extraDebtPct: Int,
    val explanation: String
)

enum class BudgetStrategy(val label: String, val tagline: String) {
    BALANCED_50_30_20("Balanced 50/30/20", "Steady essentials, fun money, and savings"),
    DEBT_CRUSHER("Debt Crusher", "Tightens impulse budget to wipe out high-APR debt faster"),
    WHIM_MAXIMIZER("Guilt-Free Whim", "Covers bills & minimums first, maximizes safe spending");

    internal fun toShared(): SharedBudgetStrategy = when (this) {
        BALANCED_50_30_20 -> SharedBudgetStrategy.BALANCED_50_30_20
        DEBT_CRUSHER -> SharedBudgetStrategy.DEBT_CRUSHER
        WHIM_MAXIMIZER -> SharedBudgetStrategy.WHIM_MAXIMIZER
    }

    fun allocationPreview(): StrategyAllocationPreview {
        val shared = toShared().allocationPreview()
        return StrategyAllocationPreview(
            needsPct = shared.needsPct,
            wantsPct = shared.wantsPct,
            savingsPct = shared.savingsPct,
            extraDebtPct = shared.extraDebtPct,
            explanation = shared.explanation
        )
    }
}

data class GeneratedBudgetPlan(
    val strategy: BudgetStrategy,
    val categories: List<BudgetCategoryEntity>,
    val summary: String,
    val engineUsed: String,
    val latencyMs: Long
)

data class StatementAnalysisReport(
    val parsed: ParsedStatementResult,
    val topLeaks: List<String>,
    val subscriptionFlags: List<String>,
    val narrative: String,
    val engineUsed: String,
    val latencyMs: Long
)

/**
 * Android adapter delegating budget generation, price extraction, and risk-lens Q&A to `:shared`.
 * `analyzeStatementText` remains here until `StatementParser` moves in Phase iOS-2.
 */
object LocalFinancialAnalyzer {

    fun generateBudget(
        monthlyIncomeCents: Long,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        strategy: BudgetStrategy
    ): GeneratedBudgetPlan {
        val start = System.currentTimeMillis()
        val shared = SharedLocalFinancialAnalyzer.generateBudget(
            monthlyIncomeCents = monthlyIncomeCents,
            bills = bills.map { it.toShared() },
            debts = debts.map { it.toShared() },
            strategy = strategy.toShared(),
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
        return GeneratedBudgetPlan(
            strategy = strategy,
            categories = shared.categories.map { it.toEntity() },
            summary = shared.summary,
            engineUsed = shared.engineUsed,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    fun analyzeStatementText(
        rawCsv: String,
        targetAccountId: Long,
        learnedRules: List<com.whimsafe.app.data.local.MerchantRuleEntity> = emptyList()
    ): StatementAnalysisReport {
        val start = System.currentTimeMillis()
        val shared = SharedLocalFinancialAnalyzer.analyzeStatementText(
            rawCsv = rawCsv,
            targetAccountId = targetAccountId,
            learnedRules = learnedRules.map { it.toShared() },
            nowEpochMs = start,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
        return StatementAnalysisReport(
            parsed = ParsedStatementResult(
                transactions = shared.parsed.transactions.map { it.toEntity() },
                skippedRows = shared.parsed.skippedRows,
                totalInflowCents = shared.parsed.totalInflowCents,
                totalOutflowCents = shared.parsed.totalOutflowCents,
                frivolousSpendCents = shared.parsed.frivolousSpendCents,
                matchedRuleIds = shared.parsed.matchedRuleIds
            ),
            topLeaks = shared.topLeaks,
            subscriptionFlags = shared.subscriptionFlags,
            narrative = shared.narrative,
            engineUsed = shared.engineUsed,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    fun extractPriceCentsFromQuery(question: String): Long? =
        SharedLocalFinancialAnalyzer.extractPriceCentsFromQuery(question)

    fun answerQuickQuestion(
        question: String,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>,
        transactions: List<TransactionEntity>,
        riskProfile: AiRiskProfile = AiRiskProfile.MEDIUM_RISK
    ): String {
        val sharedBreakdown = SharedBalanceBreakdown(
            totalLiquidCashCents = breakdown.totalLiquidCashCents,
            accountReservesCents = breakdown.accountReservesCents,
            unpaidBillsCents = breakdown.unpaidBillsCents,
            unpaidDebtMinimumsCents = breakdown.unpaidDebtMinimumsCents,
            remainingNeedsBudgetCents = breakdown.remainingNeedsBudgetCents,
            savingsGoalDeductionsCents = breakdown.savingsGoalDeductionsCents,
            safetyCushionCents = breakdown.safetyCushionCents,
            safeToSpendWhimCents = breakdown.safeToSpendWhimCents,
            dailyWhimAllowanceCents = breakdown.dailyWhimAllowanceCents,
            daysUntilPayday = breakdown.daysUntilPayday,
            accountCushions = breakdown.accountCushions.map {
                SharedAccountSpendingCushion(
                    account = it.account.toShared(),
                    earmarkedBillsCents = it.earmarkedBillsCents,
                    freeToSpendCents = it.freeToSpendCents
                )
            },
            totalDebtCents = breakdown.totalDebtCents,
            netWorthCashMinusDebtCents = breakdown.netWorthCashMinusDebtCents
        )
        return SharedLocalFinancialAnalyzer.answerQuickQuestion(
            question = question,
            breakdown = sharedBreakdown,
            debts = debts.map { it.toShared() },
            transactions = transactions.map { it.toShared() },
            riskProfile = riskProfile.toShared()
        )
    }
}
