// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedImpulseDecision
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionType
import kotlin.math.abs
import kotlin.math.roundToLong

data class SharedCategoryLeakItem(
    val category: String,
    val spentCents: Long,
    val transactionCount: Int,
    val sharePercent: Int
)

data class SharedHabitTrapItem(
    val merchant: String,
    val normalizedKey: String,
    val visitCount: Int,
    val totalSpentCents: Long,
    val avgTicketCents: Long,
    val isHighFrequency: Boolean
)

data class SharedSubscriptionLeakItem(
    val merchant: String,
    val monthlyEstimateCents: Long,
    val annualEstimateCents: Long,
    val occurrences: Int
)

data class SharedLeakMitigationTip(
    val title: String,
    val detail: String,
    val monthlySavingsCents: Long,
    val annualSavingsCents: Long
)

data class SharedLeakCatcherReport(
    val totalLeakCents: Long,
    val annualizedLeakCents: Long,
    val highestAprDebtName: String?,
    val potentialAnnualDebtInterestSavedCents: Long,
    val categoryLeaks: List<SharedCategoryLeakItem>,
    val habitTraps: List<SharedHabitTrapItem>,
    val subscriptionCreeps: List<SharedSubscriptionLeakItem>,
    val mitigationTips: List<SharedLeakMitigationTip>,
    val resistedSavingsCents: Long,
    val analyzedTransactionCount: Int
)

/**
 * Pure-Kotlin `<10ms` Spending Leak Catcher Engine (Single Source of Truth for Android & iOS).
 */
object LeakCatcherEngine {

    fun analyze(
        transactions: List<SharedTransaction>,
        budgets: List<SharedBudgetCategory>,
        debts: List<SharedDebt>,
        impulseDecisions: List<SharedImpulseDecision>
    ): SharedLeakCatcherReport {
        val expenses = transactions.filter { it.type == SharedTransactionType.EXPENSE && it.amountCents > 0L }
        val leakTransactions = expenses.filter {
            it.isFrivolous || it.category.equals("Subscriptions", ignoreCase = true)
        }

        val totalLeakCents = leakTransactions.sumOf { it.amountCents }
        val annualizedLeakCents = safeMultiply(totalLeakCents, 12L)

        val highestAprDebt = debts.filter { it.balanceCents > 0L && it.aprPercent > 0.0 }
            .maxByOrNull { it.aprPercent }
        val potentialInterestSaved = if (highestAprDebt != null && totalLeakCents > 0L) {
            (totalLeakCents * (highestAprDebt.aprPercent / 100.0)).roundToLong().coerceAtLeast(0L)
        } else 0L

        val categoryLeaks = leakTransactions
            .groupBy { it.category.ifBlank { "General Shopping" } }
            .map { (cat, list) ->
                val sum = list.sumOf { it.amountCents }
                val share = if (totalLeakCents > 0L) ((sum * 100L) / totalLeakCents).toInt().coerceIn(0, 100) else 0
                SharedCategoryLeakItem(cat, sum, list.size, share)
            }
            .sortedByDescending { it.spentCents }
            .take(5)

        val habitTraps = leakTransactions
            .filter { !it.category.equals("Subscriptions", ignoreCase = true) }
            .groupBy { MerchantDictionaryEngine.normalizeMerchant(it.merchant).ifBlank { it.merchant.lowercase() } }
            .mapNotNull { (normKey, list) ->
                if (list.size < 2) return@mapNotNull null
                val total = list.sumOf { it.amountCents }
                if (total < 1_000L) return@mapNotNull null
                val displayName = list.first().merchant
                SharedHabitTrapItem(
                    merchant = displayName,
                    normalizedKey = normKey,
                    visitCount = list.size,
                    totalSpentCents = total,
                    avgTicketCents = total / list.size,
                    isHighFrequency = list.size >= 3
                )
            }
            .sortedByDescending { it.totalSpentCents }
            .take(5)

        val subscriptionCreeps = expenses
            .filter { it.category.equals("Subscriptions", ignoreCase = true) }
            .groupBy { MerchantDictionaryEngine.normalizeMerchant(it.merchant).ifBlank { it.merchant.lowercase() } }
            .map { (_, list) ->
                val avgCharge = list.sumOf { it.amountCents } / list.size
                SharedSubscriptionLeakItem(
                    merchant = list.first().merchant,
                    monthlyEstimateCents = avgCharge,
                    annualEstimateCents = safeMultiply(avgCharge, 12L),
                    occurrences = list.size
                )
            }
            .sortedByDescending { it.annualEstimateCents }
            .take(6)

        val tips = buildList {
            habitTraps.firstOrNull()?.let { topHabit ->
                val halfSave = topHabit.totalSpentCents / 2L
                add(
                    SharedLeakMitigationTip(
                        title = "Cut ${topHabit.merchant} visits in half",
                        detail = "${topHabit.visitCount} visits totaling ${fmt(topHabit.totalSpentCents)}. Halving this habit frees ${fmt(halfSave)}/mo (${fmt(safeMultiply(halfSave, 12L))}/yr).",
                        monthlySavingsCents = halfSave,
                        annualSavingsCents = safeMultiply(halfSave, 12L)
                    )
                )
            }
            if (subscriptionCreeps.isNotEmpty()) {
                val subTotal = subscriptionCreeps.sumOf { it.monthlyEstimateCents }
                val trimOne = subscriptionCreeps.first().monthlyEstimateCents
                add(
                    SharedLeakMitigationTip(
                        title = "Audit ${subscriptionCreeps.size} recurring subscription${if (subscriptionCreeps.size == 1) "" else "s"}",
                        detail = "Active subscriptions total ${fmt(subTotal)}/mo. Canceling just ${subscriptionCreeps.first().merchant} saves ${fmt(safeMultiply(trimOne, 12L))}/yr.",
                        monthlySavingsCents = trimOne,
                        annualSavingsCents = safeMultiply(trimOne, 12L)
                    )
                )
            }
            val overBudget = budgets.filter { it.monthlyLimitCents > 0L && it.spentThisMonthCents > it.monthlyLimitCents }
                .maxByOrNull { it.spentThisMonthCents - it.monthlyLimitCents }
            if (overBudget != null) {
                val overage = overBudget.spentThisMonthCents - overBudget.monthlyLimitCents
                add(
                    SharedLeakMitigationTip(
                        title = "Cap ${overBudget.name} overage",
                        detail = "${overBudget.name} is over its monthly limit by ${fmt(overage)}. Use the 24h Cool-Off Wishlist for remaining purchases this cycle.",
                        monthlySavingsCents = overage,
                        annualSavingsCents = safeMultiply(overage, 12L)
                    )
                )
            }
            if (highestAprDebt != null && totalLeakCents > 0L) {
                val redirect25 = (totalLeakCents * 0.25).roundToLong()
                add(
                    SharedLeakMitigationTip(
                        title = "Redirect 25% of leaks to ${highestAprDebt.name}",
                        detail = "Putting ${fmt(redirect25)}/mo toward your ${highestAprDebt.aprPercent}% APR balance accelerates debt-free payoff with zero lifestyle shock.",
                        monthlySavingsCents = redirect25,
                        annualSavingsCents = safeMultiply(redirect25, 12L)
                    )
                )
            }
        }

        val resistedSavingsCents = impulseDecisions
            .filter { it.skippedAndSaved && it.amountCents > 0L }
            .sumOf { it.amountCents }

        return SharedLeakCatcherReport(
            totalLeakCents = totalLeakCents,
            annualizedLeakCents = annualizedLeakCents,
            highestAprDebtName = highestAprDebt?.name,
            potentialAnnualDebtInterestSavedCents = potentialInterestSaved,
            categoryLeaks = categoryLeaks,
            habitTraps = habitTraps,
            subscriptionCreeps = subscriptionCreeps,
            mitigationTips = tips,
            resistedSavingsCents = resistedSavingsCents,
            analyzedTransactionCount = expenses.size
        )
    }

    private fun safeMultiply(value: Long, factor: Long): Long {
        if (value <= 0L || factor <= 0L) return 0L
        return if (value > Long.MAX_VALUE / factor) Long.MAX_VALUE else value * factor
    }

    private fun fmt(cents: Long): String {
        val absVal = abs(cents)
        return "$${absVal / 100}.${(absVal % 100).toString().padStart(2, '0')}"
    }
}
