// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.domain.DebtPayoffCalculator
import com.whimsafe.app.domain.PayoffStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtPayoffCalculatorTest {

    private fun sampleDebts() = listOf(
        DebtEntity(id = 1, name = "Small Low APR", lender = "Bank A", balanceCents = 100_000L, aprPercent = 5.0, minimumPaymentCents = 5_000L, dueDayOfMonth = 10),
        DebtEntity(id = 2, name = "Large High APR", lender = "Bank B", balanceCents = 300_000L, aprPercent = 26.0, minimumPaymentCents = 10_000L, dueDayOfMonth = 15)
    )

    @Test
    fun avalancheSavesInterestOverSnowball() {
        val comparison = DebtPayoffCalculator.compareStrategies(sampleDebts(), extraMonthlyPaymentCents = 15_000L)
        assertTrue(comparison.avalanche.monthsToDebtFree > 0)
        assertTrue(comparison.avalanche.totalInterestPaidCents <= comparison.snowball.totalInterestPaidCents)
        assertTrue(comparison.interestSavedByAvalancheCents >= 0L)
    }

    @Test
    fun extraPaymentReducesPayoffDuration() {
        val base = DebtPayoffCalculator.simulate(sampleDebts(), extraMonthlyPaymentCents = 0L, PayoffStrategy.AVALANCHE)
        val boosted = DebtPayoffCalculator.simulate(sampleDebts(), extraMonthlyPaymentCents = 30_000L, PayoffStrategy.AVALANCHE)
        assertTrue(boosted.monthsToDebtFree < base.monthsToDebtFree)
        assertTrue(boosted.totalInterestPaidCents < base.totalInterestPaidCents)
    }

    @Test
    fun snowballPaysSmallestBalanceFirst() {
        val snowball = DebtPayoffCalculator.simulate(sampleDebts(), extraMonthlyPaymentCents = 25_000L, PayoffStrategy.SNOWBALL)
        assertEquals("Small Low APR", snowball.payoffOrderNames.first())
    }

    @Test
    fun emptyDebtListReturnsZeroMonthsAndZeroInterest() {
        val empty = DebtPayoffCalculator.simulate(emptyList(), extraMonthlyPaymentCents = 10_000L, PayoffStrategy.AVALANCHE)
        assertEquals(0, empty.monthsToDebtFree)
        assertEquals(0L, empty.totalInterestPaidCents)
        assertTrue(empty.payoffOrderNames.isEmpty())
    }
}
