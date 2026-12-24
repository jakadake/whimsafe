// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.domain.ParsedStatementResult
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.shared.ai.LocalFinancialAnalyzer as SharedLocalFinancialAnalyzer
import com.whimsafe.shared.ai.SharedBudgetStrategy
import com.whimsafe.shared.domain.SharedAccountSpendingCushion
import com.whimsafe.shared.domain.SharedBalanceBreakdown
import kotlin.math.roundToLong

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
        val parsed = StatementParser.parseCsv(rawCsv, targetAccountId, learnedRules)
        val expenses = parsed.transactions.filter { it.type == TransactionType.EXPENSE }

        val byCategory = expenses.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
            .entries
            .sortedByDescending { it.value }

        val byMerchantCount = expenses.groupBy { it.merchant }
            .filter { it.value.size >= 2 }
            .entries
            .sortedByDescending { it.value.sumOf { tx -> tx.amountCents } }

        val topLeaks = byCategory.take(3).map { (cat, cents) ->
            val pct = if (parsed.totalOutflowCents > 0L) (cents * 100 / parsed.totalOutflowCents) else 0L
            "$cat: ${fmt(cents)} ($pct% of outflow)"
        }

        val subscriptionFlags = buildList {
            expenses.filter { it.category == "Subscriptions" }.forEach {
                add("Recurring: ${it.merchant} (${fmt(it.amountCents)})")
            }
            byMerchantCount.take(3).forEach { (merchant, list) ->
                add("Frequent spend: $merchant (${list.size}x, total ${fmt(list.sumOf { it.amountCents })})")
            }
        }.distinct().take(4)

        val frivolousPct = if (parsed.totalOutflowCents > 0L) {
            (parsed.frivolousSpendCents * 100 / parsed.totalOutflowCents)
        } else 0L

        val narrative = if (expenses.isEmpty()) {
            "No expense rows were detected. Paste CSV lines like: 2026-12-01,Starbucks,-7.45"
        } else {
            "Parsed ${parsed.transactions.size} transactions locally. Outflow: ${fmt(parsed.totalOutflowCents)}, " +
                "Inflow: ${fmt(parsed.totalInflowCents)}. Frivolous/discretionary spending accounts for " +
                "${fmt(parsed.frivolousSpendCents)} ($frivolousPct% of spending). " +
                "Cutting discretionary leaks by 20% would free up ${fmt((parsed.frivolousSpendCents * 0.2).roundToLong())}."
        }

        return StatementAnalysisReport(
            parsed = parsed,
            topLeaks = topLeaks,
            subscriptionFlags = subscriptionFlags,
            narrative = narrative,
            engineUsed = "Local Fast Engine (On-Device)",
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

    private fun fmt(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val abs = kotlin.math.abs(cents)
        return "$sign$${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
    }
}
