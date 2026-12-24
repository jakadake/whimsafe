// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedDebt
import kotlin.math.roundToLong

enum class SharedPayoffStrategy {
    AVALANCHE,
    SNOWBALL
}

data class SharedDebtPayoffSummary(
    val strategy: SharedPayoffStrategy,
    val monthsToDebtFree: Int,
    val totalInterestPaidCents: Long,
    val payoffOrderNames: List<String>,
    val isPayoffPossible: Boolean = true
)

data class SharedPayoffComparison(
    val avalanche: SharedDebtPayoffSummary,
    val snowball: SharedDebtPayoffSummary,
    val interestSavedByAvalancheCents: Long
)

/**
 * Shared Avalanche vs. Snowball Debt Payoff Simulator (Single Source of Truth for Android & iOS).
 */
object DebtPayoffCalculator {

    fun compareStrategies(
        debts: List<SharedDebt>,
        extraMonthlyPaymentCents: Long
    ): SharedPayoffComparison {
        val avalanche = simulate(debts, extraMonthlyPaymentCents, SharedPayoffStrategy.AVALANCHE)
        val snowball = simulate(debts, extraMonthlyPaymentCents, SharedPayoffStrategy.SNOWBALL)
        val saved = if (avalanche.isPayoffPossible && snowball.isPayoffPossible) {
            (snowball.totalInterestPaidCents - avalanche.totalInterestPaidCents).coerceAtLeast(0L)
        } else 0L
        return SharedPayoffComparison(
            avalanche = avalanche,
            snowball = snowball,
            interestSavedByAvalancheCents = saved
        )
    }

    fun simulate(
        debts: List<SharedDebt>,
        extraMonthlyPaymentCents: Long,
        strategy: SharedPayoffStrategy
    ): SharedDebtPayoffSummary {
        val active = debts.filter { it.balanceCents > 0L }
        if (active.isEmpty()) {
            return SharedDebtPayoffSummary(strategy, 0, 0L, emptyList(), isPayoffPossible = true)
        }

        data class SimDebt(
            val name: String,
            var balance: Double,
            val monthlyRate: Double,
            val minPayment: Double
        )

        val simList = active.map {
            SimDebt(
                name = it.name,
                balance = it.balanceCents.toDouble(),
                monthlyRate = (it.aprPercent.coerceAtLeast(0.0) / 100.0) / 12.0,
                minPayment = it.minimumPaymentCents.coerceAtLeast(0L).toDouble()
            )
        }.toMutableList()

        val payoffOrder = mutableListOf<String>()
        var months = 0
        var totalInterest = 0.0
        val maxMonths = 360

        while (simList.any { it.balance > 1.0 } && months < maxMonths) {
            months++
            var monthlyInterestSum = 0.0
            for (d in simList) {
                if (d.balance > 0.0) {
                    val interest = d.balance * d.monthlyRate
                    d.balance += interest
                    totalInterest += interest
                    monthlyInterestSum += interest
                }
            }

            var rolloverPool = extraMonthlyPaymentCents.coerceAtLeast(0L).toDouble()
            var totalPaidThisMonth = 0.0
            for (d in simList) {
                if (d.balance <= 0.0) {
                    rolloverPool += d.minPayment
                } else {
                    val payment = minOf(d.balance, d.minPayment)
                    d.balance -= payment
                    totalPaidThisMonth += payment
                    if (d.balance <= 1.0) {
                        d.balance = 0.0
                        if (d.name !in payoffOrder) payoffOrder.add(d.name)
                    }
                }
            }

            val orderedTargets = when (strategy) {
                SharedPayoffStrategy.AVALANCHE -> simList.filter { it.balance > 0.0 }.sortedByDescending { it.monthlyRate }
                SharedPayoffStrategy.SNOWBALL -> simList.filter { it.balance > 0.0 }.sortedBy { it.balance }
            }
            for (target in orderedTargets) {
                if (rolloverPool <= 0.0) break
                val extra = minOf(target.balance, rolloverPool)
                target.balance -= extra
                rolloverPool -= extra
                totalPaidThisMonth += extra
                if (target.balance <= 1.0) {
                    target.balance = 0.0
                    if (target.name !in payoffOrder) payoffOrder.add(target.name)
                }
            }

            if (simList.any { it.balance > 1.0 } && totalPaidThisMonth <= monthlyInterestSum + 0.01) {
                return SharedDebtPayoffSummary(
                    strategy = strategy,
                    monthsToDebtFree = -1,
                    totalInterestPaidCents = totalInterest.roundToLong(),
                    payoffOrderNames = payoffOrder,
                    isPayoffPossible = false
                )
            }
        }

        val cleared = simList.none { it.balance > 1.0 }
        return SharedDebtPayoffSummary(
            strategy = strategy,
            monthsToDebtFree = if (cleared) months else -1,
            totalInterestPaidCents = totalInterest.roundToLong(),
            payoffOrderNames = payoffOrder,
            isPayoffPossible = cleared
        )
    }
}
