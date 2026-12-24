// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.LeakCatcherEngine as SharedLeakCatcherEngine

data class CategoryLeakItem(
    val category: String,
    val spentCents: Long,
    val transactionCount: Int,
    val sharePercent: Int
)

data class HabitTrapItem(
    val merchant: String,
    val normalizedKey: String,
    val visitCount: Int,
    val totalSpentCents: Long,
    val avgTicketCents: Long,
    val isHighFrequency: Boolean
)

data class SubscriptionLeakItem(
    val merchant: String,
    val monthlyEstimateCents: Long,
    val annualEstimateCents: Long,
    val occurrences: Int
)

data class LeakMitigationTip(
    val title: String,
    val detail: String,
    val monthlySavingsCents: Long,
    val annualSavingsCents: Long
)

data class LeakCatcherReport(
    val totalLeakCents: Long,
    val annualizedLeakCents: Long,
    val highestAprDebtName: String?,
    val potentialAnnualDebtInterestSavedCents: Long,
    val categoryLeaks: List<CategoryLeakItem>,
    val habitTraps: List<HabitTrapItem>,
    val subscriptionCreeps: List<SubscriptionLeakItem>,
    val mitigationTips: List<LeakMitigationTip>,
    val resistedSavingsCents: Long,
    val analyzedTransactionCount: Int
)

/**
 * Android Room-facing adapter delegating Spending Leak Catcher analysis to `:shared`.
 */
object LeakCatcherEngine {

    fun analyze(
        transactions: List<TransactionEntity>,
        budgets: List<BudgetCategoryEntity>,
        debts: List<DebtEntity>,
        impulseDecisions: List<ImpulseDecisionEntity>
    ): LeakCatcherReport {
        val shared = SharedLeakCatcherEngine.analyze(
            transactions = transactions.map { it.toShared() },
            budgets = budgets.map { it.toShared() },
            debts = debts.map { it.toShared() },
            impulseDecisions = impulseDecisions.map { it.toShared() }
        )
        return LeakCatcherReport(
            totalLeakCents = shared.totalLeakCents,
            annualizedLeakCents = shared.annualizedLeakCents,
            highestAprDebtName = shared.highestAprDebtName,
            potentialAnnualDebtInterestSavedCents = shared.potentialAnnualDebtInterestSavedCents,
            categoryLeaks = shared.categoryLeaks.map {
                CategoryLeakItem(it.category, it.spentCents, it.transactionCount, it.sharePercent)
            },
            habitTraps = shared.habitTraps.map {
                HabitTrapItem(
                    merchant = it.merchant,
                    normalizedKey = it.normalizedKey,
                    visitCount = it.visitCount,
                    totalSpentCents = it.totalSpentCents,
                    avgTicketCents = it.avgTicketCents,
                    isHighFrequency = it.isHighFrequency
                )
            },
            subscriptionCreeps = shared.subscriptionCreeps.map {
                SubscriptionLeakItem(
                    merchant = it.merchant,
                    monthlyEstimateCents = it.monthlyEstimateCents,
                    annualEstimateCents = it.annualEstimateCents,
                    occurrences = it.occurrences
                )
            },
            mitigationTips = shared.mitigationTips.map {
                LeakMitigationTip(it.title, it.detail, it.monthlySavingsCents, it.annualSavingsCents)
            },
            resistedSavingsCents = shared.resistedSavingsCents,
            analyzedTransactionCount = shared.analyzedTransactionCount
        )
    }
}
