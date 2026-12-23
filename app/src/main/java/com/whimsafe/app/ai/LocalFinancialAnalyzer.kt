// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.domain.DebtPayoffCalculator
import com.whimsafe.app.domain.ParsedStatementResult
import com.whimsafe.app.domain.StatementParser
import kotlin.math.roundToLong

/** Transparent percentage split & plain-English explanation for UI strategy cards. */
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

    /** Mirrors the exact allocation weights used by [LocalFinancialAnalyzer.generateBudget]. */
    fun allocationPreview(): StrategyAllocationPreview = when (this) {
        BALANCED_50_30_20 -> StrategyAllocationPreview(
            needsPct = 34,
            wantsPct = 30,
            savingsPct = 20,
            extraDebtPct = 16,
            explanation = "Splits leftover income evenly across groceries/transit (34%), dining & fun (30%), emergency savings (20%), and extra debt paydown (16%)."
        )
        DEBT_CRUSHER -> StrategyAllocationPreview(
            needsPct = 31,
            wantsPct = 16,
            savingsPct = 13,
            extraDebtPct = 40,
            explanation = "Cuts dining & impulse spending nearly in half (16%) and redirects 40% of leftover income straight to crushing high-APR debt."
        )
        WHIM_MAXIMIZER -> StrategyAllocationPreview(
            needsPct = 31,
            wantsPct = 46,
            savingsPct = 13,
            extraDebtPct = 10,
            explanation = "After locking away bills, debt minimums, and essentials, puts 46% into your Safe-to-Spend Whim & dining pool for maximum guilt-free enjoyment."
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
 * Tier-3 Ultra-Fast Deterministic On-Device Engine (<10ms latency).
 * Guarantees instant offline AI budget generation, statement auditing, and Q&A
 * on every Android device even without Gemini Nano or a sideloaded .task model.
 */
object LocalFinancialAnalyzer {

    private val currencyAmountRegex = Regex("\\$\\s*(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)")
    private val standaloneAmountRegex = Regex("(?<![a-zA-Z0-9])(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?![a-zA-Z0-9])")

    fun generateBudget(
        monthlyIncomeCents: Long,
        bills: List<RecurringBillEntity>,
        debts: List<DebtEntity>,
        strategy: BudgetStrategy
    ): GeneratedBudgetPlan {
        val start = System.currentTimeMillis()
        if (monthlyIncomeCents <= 0L) {
            val zeroCategories = listOf(
                BudgetCategoryEntity(name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 0L),
                BudgetCategoryEntity(name = "Gas & Transit", group = BudgetGroup.NEEDS, monthlyLimitCents = 0L),
                BudgetCategoryEntity(name = "Dining & Coffee", group = BudgetGroup.WANTS, monthlyLimitCents = 0L),
                BudgetCategoryEntity(name = "Impulse & Fun", group = BudgetGroup.WANTS, monthlyLimitCents = 0L),
                BudgetCategoryEntity(name = "Emergency Savings", group = BudgetGroup.SAVINGS, monthlyLimitCents = 0L),
                BudgetCategoryEntity(name = "Extra Debt Paydown", group = BudgetGroup.DEBT, monthlyLimitCents = 0L)
            )
            return GeneratedBudgetPlan(
                strategy = strategy,
                categories = zeroCategories,
                summary = "Monthly net income is $0.00. Enter your monthly income in Settings to allocate discretionary budgets; focus on preserving cash reserves.",
                engineUsed = "Local Fast Engine (On-Device)",
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            )
        }

        val totalBills = bills.sumOf { it.amountCents.coerceAtLeast(0L) }
        val totalMinDebt = debts.filter { it.balanceCents > 0L }.sumOf { it.minimumPaymentCents.coerceAtLeast(0L) }
        val discretionaryPool = (monthlyIncomeCents - totalBills - totalMinDebt).coerceAtLeast(0L)

        val weights = when (strategy) {
            BudgetStrategy.BALANCED_50_30_20 -> listOf(0.24, 0.10, 0.14, 0.16, 0.20, 0.16)
            BudgetStrategy.DEBT_CRUSHER -> listOf(0.22, 0.09, 0.08, 0.08, 0.13, 0.40)
            BudgetStrategy.WHIM_MAXIMIZER -> listOf(0.22, 0.09, 0.18, 0.28, 0.13, 0.10)
        }
        val groceriesPct = weights[0]
        val transitPct = weights[1]
        val diningPct = weights[2]
        val impulsePct = weights[3]
        val savingsPct = weights[4]
        val extraDebtPct = weights[5]

        fun alloc(pct: Double): Long = ((discretionaryPool * pct) / 500.0).roundToLong() * 500L

        val categories = listOf(
            BudgetCategoryEntity(name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = alloc(groceriesPct)),
            BudgetCategoryEntity(name = "Gas & Transit", group = BudgetGroup.NEEDS, monthlyLimitCents = alloc(transitPct)),
            BudgetCategoryEntity(name = "Dining & Coffee", group = BudgetGroup.WANTS, monthlyLimitCents = alloc(diningPct)),
            BudgetCategoryEntity(name = "Impulse & Fun", group = BudgetGroup.WANTS, monthlyLimitCents = alloc(impulsePct)),
            BudgetCategoryEntity(name = "Emergency Savings", group = BudgetGroup.SAVINGS, monthlyLimitCents = alloc(savingsPct)),
            BudgetCategoryEntity(name = "Extra Debt Paydown", group = BudgetGroup.DEBT, monthlyLimitCents = alloc(extraDebtPct))
        )

        val whimTotal = alloc(diningPct) + alloc(impulsePct)
        val extraDebt = alloc(extraDebtPct)
        val payoff = DebtPayoffCalculator.compareStrategies(debts, extraDebt)

        val summary = if (discretionaryPool == 0L) {
            "Fixed bills (${fmt(totalBills)}) and debt minimums (${fmt(totalMinDebt)}) exceed your ${fmt(monthlyIncomeCents)}/mo income. Discretionary budgets are set to $0.00 until fixed obligations are reduced."
        } else {
            buildString {
                append("Built ${strategy.label} from ${fmt(monthlyIncomeCents)}/mo net income after ${fmt(totalBills)} in bills and ${fmt(totalMinDebt)} in debt minimums. ")
                append("Sets aside ${fmt(whimTotal)}/mo for dining & guilt-free impulse buys and ${fmt(extraDebt)}/mo for extra debt paydown")
                if (debts.any { it.balanceCents > 0L } && payoff.avalanche.isPayoffPossible) {
                    append(" (debt-free in ~${payoff.avalanche.monthsToDebtFree} months via Avalanche).")
                } else {
                    append(".")
                }
            }
        }

        return GeneratedBudgetPlan(
            strategy = strategy,
            categories = categories,
            summary = summary,
            engineUsed = "Local Fast Engine (On-Device)",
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

    fun extractPriceCentsFromQuery(question: String): Long? {
        val currencyMatch = currencyAmountRegex.find(question)
        val raw = currencyMatch?.groupValues?.get(1)
            ?: standaloneAmountRegex.find(question)?.groupValues?.get(1)
            ?: return null
        val dollars = raw.replace(",", "").toDoubleOrNull() ?: return null
        return (dollars * 100.0).roundToLong().coerceAtLeast(0L)
    }

    fun answerQuickQuestion(
        question: String,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>,
        transactions: List<TransactionEntity>,
        riskProfile: AiRiskProfile = AiRiskProfile.MEDIUM_RISK
    ): String {
        val q = question.lowercase()
        val priceCents = extractPriceCentsFromQuery(question)
        // Graceful empty-vault onboarding guidance when the user cleared demo data and has no records yet.
        val isEmptyVault = breakdown.totalLiquidCashCents == 0L &&
            breakdown.accountCushions.isEmpty() &&
            breakdown.unpaidBillsCents == 0L &&
            debts.isEmpty() &&
            transactions.isEmpty()
        if (isEmptyVault && priceCents == null) {
            return "[${riskProfile.label}] Your local vault is currently empty. Add a checking account on the Accounts tab or import a CSV statement to unlock live Whim Balance, leak detection, and debt insights."
        }
        return when {
            (q.contains("afford") || q.contains("buy") || q.contains("spend")) && priceCents != null -> {
                answerAffordabilityForRiskProfile(priceCents, breakdown, debts, riskProfile)
            }
            q.contains("debt") || q.contains("payoff") || q.contains("apr") -> {
                answerDebtForRiskProfile(debts, riskProfile)
            }
            q.contains("leak") || q.contains("frivolous") || q.contains("impulse") -> {
                answerLeaksForRiskProfile(breakdown, transactions, riskProfile)
            }
            q.contains("bill") || q.contains("cushion") || q.contains("reserve") -> {
                val protectedTotal = breakdown.accountReservesCents + breakdown.unpaidBillsCents + breakdown.safetyCushionCents
                val lensNote = when (riskProfile) {
                    AiRiskProfile.RISK_AVERSE -> "Risk-Averse advice: consider raising your safety cushion by 25% before discretionary purchases."
                    AiRiskProfile.MEDIUM_RISK -> "Medium Risk advice: your protected floor is healthy; keep discretionary spend within ${fmt(breakdown.dailyWhimAllowanceCents)}/day."
                    AiRiskProfile.HIGH_RISK -> "High Risk advice: bills and account reserves stay strictly locked, while surplus cash above your cushion can be deployed freely."
                }
                "Protected cash breakdown: ${fmt(breakdown.unpaidBillsCents)} for upcoming unpaid bills, " +
                    "${fmt(breakdown.accountReservesCents)} in account minimum reserves, and ${fmt(breakdown.safetyCushionCents)} personal safety cushion " +
                    "(total ${fmt(protectedTotal)} shielded from impulse spending). $lensNote"
            }
            q.contains("saving") || q.contains("goal") -> {
                val lensNote = when (riskProfile) {
                    AiRiskProfile.RISK_AVERSE -> "Risk-Averse view: prioritize topping up emergency savings before increasing wants."
                    AiRiskProfile.MEDIUM_RISK -> "Medium Risk view: stay on your current automated monthly goal cadence."
                    AiRiskProfile.HIGH_RISK -> "High Risk view: once your core cushion is funded, extra whim surplus can target higher-growth goals."
                }
                "Active savings goals reserve ${fmt(breakdown.savingsGoalDeductionsCents)}/mo from your Safe-to-Spend Whim Balance, " +
                    "leaving ${fmt(breakdown.safeToSpendWhimCents)} (${fmt(breakdown.dailyWhimAllowanceCents)}/day for ${breakdown.daysUntilPayday} days). $lensNote"
            }
            else -> {
                val lensTail = when (riskProfile) {
                    AiRiskProfile.RISK_AVERSE -> "Risk-Averse cap: keep any single impulse under ${fmt((breakdown.safeToSpendWhimCents * riskProfile.maxWhimSpendRatio).roundToLong())} (35% of whim balance)."
                    AiRiskProfile.MEDIUM_RISK -> "Medium Risk posture: balanced daily pace of ${fmt(breakdown.dailyWhimAllowanceCents)}/day."
                    AiRiskProfile.HIGH_RISK -> "High Risk posture: up to ${fmt((breakdown.safeToSpendWhimCents * riskProfile.maxWhimSpendRatio).roundToLong())} flexible spend while keeping bills & reserves 100% protected."
                }
                "Safe-to-spend whim balance is ${fmt(breakdown.safeToSpendWhimCents)} (${fmt(breakdown.dailyWhimAllowanceCents)}/day for ${breakdown.daysUntilPayday} days). " +
                    "Liquid cash: ${fmt(breakdown.totalLiquidCashCents)}, unpaid bills: ${fmt(breakdown.unpaidBillsCents)}, total debt: ${fmt(breakdown.totalDebtCents)}. $lensTail"
            }
        }
    }

    private fun answerAffordabilityForRiskProfile(
        priceCents: Long,
        breakdown: BalanceBreakdown,
        debts: List<DebtEntity>,
        riskProfile: AiRiskProfile
    ): String {
        val eval = com.whimsafe.app.domain.WhimBalanceCalculator.evaluateImpulseBuy(priceCents, breakdown, debts)
        if (priceCents == 0L) {
            return "[${riskProfile.label}] ${eval.headline}. ${eval.detail}"
        }

        // HARD SAFETY FLOOR: Never permit spending past Safe-to-Spend Whim Balance in ANY risk profile.
        if (priceCents > breakdown.safeToSpendWhimCents) {
            val shortfall = fmt(priceCents - breakdown.safeToSpendWhimCents)
            return when (riskProfile) {
                AiRiskProfile.RISK_AVERSE ->
                    "Skip for now (Risk-Averse). Exceeds safe whim balance by $shortfall and would breach protected bills, reserves, or cushion. Park it or pass."
                AiRiskProfile.MEDIUM_RISK ->
                    "${eval.headline}. ${eval.detail} Remaining whim balance after purchase: ${fmt(eval.remainingWhimAfterCents)}."
                AiRiskProfile.HIGH_RISK ->
                    "Skip for now — Protected Floor Active (High Risk). Even in High Risk mode, unpaid bills, debt minimums, and account reserves stay off-limits (short by $shortfall)."
            }
        }

        val spendRatio = if (breakdown.safeToSpendWhimCents > 0L) {
            priceCents.toDouble() / breakdown.safeToSpendWhimCents.toDouble()
        } else 1.0
        val topDebt = debts.filter { it.balanceCents > 0L && it.aprPercent > 0.0 }.maxByOrNull { it.aprPercent }

        return when (riskProfile) {
            AiRiskProfile.RISK_AVERSE -> {
                val hasNotableDebt = topDebt != null && topDebt.aprPercent >= riskProfile.highAprAlertThreshold
                when {
                    spendRatio > riskProfile.maxWhimSpendRatio ->
                        "Hold off — 24h Cool-Off Recommended (Risk-Averse). ${fmt(priceCents)} uses ${(spendRatio * 100).roundToLong()}% of your whim balance (over the 35% conservative cap). " +
                            "Remaining after purchase: ${fmt(eval.remainingWhimAfterCents)}."
                    hasNotableDebt ->
                        "Caution — Debt Priority (Risk-Averse). Cash covers ${fmt(priceCents)} (leaving ${fmt(eval.remainingWhimAfterCents)}), " +
                            "but redirecting it to ${topDebt.name} (${topDebt.aprPercent}% APR) saves ~${fmt(eval.annualDebtInterestSavedIfRedirectedCents)}/yr in interest."
                    else ->
                        "Yes — Conservative Safe Buy (Risk-Averse). Fits within your strict 35% whim cap with ${fmt(eval.remainingWhimAfterCents)} still buffered until payday."
                }
            }
            AiRiskProfile.MEDIUM_RISK ->
                "${eval.headline}. ${eval.detail} Remaining whim balance after purchase: ${fmt(eval.remainingWhimAfterCents)}."
            AiRiskProfile.HIGH_RISK -> {
                val hasPredatoryDebt = topDebt != null && topDebt.aprPercent >= riskProfile.highAprAlertThreshold
                when {
                    spendRatio <= riskProfile.maxWhimSpendRatio && !hasPredatoryDebt ->
                        "Green Light — Opportunity-Forward (High Risk). ${fmt(priceCents)} fits within your flexible 90% whim ceiling while bills and reserves stay 100% protected. Remaining: ${fmt(eval.remainingWhimAfterCents)}."
                    spendRatio <= riskProfile.maxWhimSpendRatio ->
                        "Approved with Predatory-APR Note (High Risk). Bills & reserves stay safe (remaining ${fmt(eval.remainingWhimAfterCents)}), " +
                            "though ${topDebt!!.name} (${topDebt.aprPercent}% APR) costs ~${fmt(eval.annualDebtInterestSavedIfRedirectedCents)}/yr if you don't redirect."
                    else ->
                        "Tight High-Risk Fit. Uses ${(spendRatio * 100).roundToLong()}% of safe whim balance (leaving ${fmt(eval.remainingWhimAfterCents)}); bills stay protected, but zero discretionary buffer remains until payday."
                }
            }
        }
    }

    private fun answerDebtForRiskProfile(debts: List<DebtEntity>, riskProfile: AiRiskProfile): String {
        val activeDebts = debts.filter { it.balanceCents > 0L }
        val top = activeDebts.maxByOrNull { it.aprPercent }
            ?: return "You have no active debts tracked right now."
        val extraCents = when (riskProfile) {
            AiRiskProfile.RISK_AVERSE -> 30_000L
            AiRiskProfile.MEDIUM_RISK -> 20_000L
            AiRiskProfile.HIGH_RISK -> 20_000L
        }
        val comp = DebtPayoffCalculator.compareStrategies(activeDebts, extraCents)
        if (!comp.avalanche.isPayoffPossible) {
            return "Warning: Your current payments do not cover monthly interest on ${top.name} (${top.aprPercent}% APR). Increase monthly debt payments to reduce principal."
        }
        return when (riskProfile) {
            AiRiskProfile.RISK_AVERSE ->
                "Risk-Averse Debt Plan: Attack ${top.name} (${top.aprPercent}% APR, ${fmt(top.balanceCents)}) first before discretionary spending. " +
                    "Sweeping +$300/mo via Avalanche clears debt in ${comp.avalanche.monthsToDebtFree} months and saves ${fmt(comp.interestSavedByAvalancheCents)} vs. Snowball."
            AiRiskProfile.MEDIUM_RISK ->
                "Your highest-APR debt is ${top.name} at ${top.aprPercent}% (${fmt(top.balanceCents)}). " +
                    "With +$200/mo extra, Avalanche clears all debt in ${comp.avalanche.monthsToDebtFree} months " +
                    "and saves ${fmt(comp.interestSavedByAvalancheCents)} in interest vs. Snowball."
            AiRiskProfile.HIGH_RISK -> {
                if (top.aprPercent >= riskProfile.highAprAlertThreshold) {
                    "High Risk Debt Plan: ${top.name} at ${top.aprPercent}% APR is predatory — wipe it out aggressively (+$200/mo clears debt in ${comp.avalanche.monthsToDebtFree} months), while keeping lower-APR balances at minimums."
                } else {
                    "High Risk Debt Plan: Your highest APR is ${top.name} at ${top.aprPercent}% (${fmt(top.balanceCents)}). " +
                        "Below the 24% predatory threshold, you can pay minimums steadily and keep surplus cash flexible for higher-return opportunities (or +$200/mo clears in ${comp.avalanche.monthsToDebtFree} months)."
                }
            }
        }
    }

    private fun answerLeaksForRiskProfile(
        breakdown: BalanceBreakdown,
        transactions: List<TransactionEntity>,
        riskProfile: AiRiskProfile
    ): String {
        val friv = transactions.filter { it.isFrivolous }
        val total = friv.sumOf { it.amountCents }
        val topMerchant = friv.groupBy { it.merchant }
            .maxByOrNull { (_, list) -> list.sumOf { it.amountCents } }?.key ?: "None yet"
        return when (riskProfile) {
            AiRiskProfile.RISK_AVERSE ->
                "Risk-Averse Leak Audit: ${fmt(total)} across ${friv.size} frivolous purchases (top: $topMerchant). " +
                    "Trimming 35% frees ${fmt((total * 0.35).roundToLong())} for your safety cushion or high-APR debt."
            AiRiskProfile.MEDIUM_RISK ->
                "Tracked frivolous spend: ${fmt(total)} across ${friv.size} purchases. Top impulse merchant: $topMerchant. " +
                    "Your current daily whim allowance is ${fmt(breakdown.dailyWhimAllowanceCents)}/day."
            AiRiskProfile.HIGH_RISK ->
                "High Risk Leak Audit: ${fmt(total)} in discretionary spend (top: $topMerchant). " +
                    "Spontaneous spend inside your ${fmt(breakdown.dailyWhimAllowanceCents)}/day allowance is fine—only cut recurring passive drips (~15% = ${fmt((total * 0.15).roundToLong())}) that don't add value."
        }
    }

    private fun fmt(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val abs = kotlin.math.abs(cents)
        return "$sign$${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
    }
}
