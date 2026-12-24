// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.DebtPayoffCalculator as SharedDebtPayoffCalculator
import com.whimsafe.shared.domain.SharedDebtPayoffSummary
import com.whimsafe.shared.domain.SharedPayoffStrategy

enum class PayoffStrategy {
    AVALANCHE, // Highest APR first (minimizes total interest)
    SNOWBALL   // Lowest balance first (fastest psychological wins)
}

data class DebtPayoffSummary(
    val strategy: PayoffStrategy,
    val monthsToDebtFree: Int,
    val totalInterestPaidCents: Long,
    val payoffOrderNames: List<String>,
    val isPayoffPossible: Boolean = true
)

data class PayoffComparison(
    val avalanche: DebtPayoffSummary,
    val snowball: DebtPayoffSummary,
    val interestSavedByAvalancheCents: Long
)

/**
 * Android Room-facing adapter delegating Avalanche/Snowball payoff simulation to `:shared`.
 */
object DebtPayoffCalculator {

    fun compareStrategies(
        debts: List<DebtEntity>,
        extraMonthlyPaymentCents: Long
    ): PayoffComparison {
        val shared = SharedDebtPayoffCalculator.compareStrategies(
            debts = debts.map { it.toShared() },
            extraMonthlyPaymentCents = extraMonthlyPaymentCents
        )
        return PayoffComparison(
            avalanche = shared.avalanche.toApp(),
            snowball = shared.snowball.toApp(),
            interestSavedByAvalancheCents = shared.interestSavedByAvalancheCents
        )
    }

    fun simulate(
        debts: List<DebtEntity>,
        extraMonthlyPaymentCents: Long,
        strategy: PayoffStrategy
    ): DebtPayoffSummary {
        val sharedStrategy = when (strategy) {
            PayoffStrategy.AVALANCHE -> SharedPayoffStrategy.AVALANCHE
            PayoffStrategy.SNOWBALL -> SharedPayoffStrategy.SNOWBALL
        }
        return SharedDebtPayoffCalculator.simulate(
            debts = debts.map { it.toShared() },
            extraMonthlyPaymentCents = extraMonthlyPaymentCents,
            strategy = sharedStrategy
        ).toApp()
    }

    private fun SharedDebtPayoffSummary.toApp(): DebtPayoffSummary = DebtPayoffSummary(
        strategy = when (strategy) {
            SharedPayoffStrategy.AVALANCHE -> PayoffStrategy.AVALANCHE
            SharedPayoffStrategy.SNOWBALL -> PayoffStrategy.SNOWBALL
        },
        monthsToDebtFree = monthsToDebtFree,
        totalInterestPaidCents = totalInterestPaidCents,
        payoffOrderNames = payoffOrderNames,
        isPayoffPossible = isPayoffPossible
    )
}
