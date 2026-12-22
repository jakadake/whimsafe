// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.WhimBalanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class SavingsGoalTest {

    @Test
    fun activeSavingsGoalsDeductFromSafeToSpendAndCapAtRemainingGap() {
        val accounts = listOf(
            AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 200_000L)
        )
        val goals = listOf(
            SavingsGoalEntity(name = "Emergency", targetAmountCents = 100_000L, currentSavedCents = 20_000L, monthlyContributionCents = 25_000L),
            SavingsGoalEntity(name = "Nearly Done", targetAmountCents = 50_000L, currentSavedCents = 45_000L, monthlyContributionCents = 20_000L),
            SavingsGoalEntity(name = "Paused Vacation", targetAmountCents = 300_000L, currentSavedCents = 0L, monthlyContributionCents = 30_000L, isPaused = true),
            SavingsGoalEntity(name = "Non-Deducting", targetAmountCents = 100_000L, currentSavedCents = 0L, monthlyContributionCents = 15_000L, deductFromWhimBalance = false)
        )

        val breakdown = WhimBalanceCalculator.calculate(
            accounts = accounts,
            bills = emptyList(),
            debts = emptyList(),
            budgets = emptyList(),
            settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 0L),
            savingsGoals = goals
        )
        assertEquals(30_000L, breakdown.savingsGoalDeductionsCents)
        assertEquals(170_000L, breakdown.safeToSpendWhimCents)
    }

    @Test
    fun midCycleContributionReducesRemainingDeductionWithoutDoubleCounting() {
        val checkingBefore = listOf(
            AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 200_000L)
        )
        val goalBefore = listOf(
            SavingsGoalEntity(name = "Emergency", targetAmountCents = 100_000L, currentSavedCents = 0L, monthlyContributionCents = 25_000L, contributedThisCycleCents = 0L)
        )
        val before = WhimBalanceCalculator.calculate(checkingBefore, emptyList(), emptyList(), emptyList(), UserFinanceSettings(safetyCushionCents = 0L), goalBefore)
        assertEquals(175_000L, before.safeToSpendWhimCents)

        // User transfers $100 from checking to Emergency goal mid-cycle -> checking drops $100, remaining cycle deduction drops to $150
        val checkingAfter = listOf(checkingBefore.first().copy(balanceCents = 190_000L))
        val goalAfter = listOf(goalBefore.first().copy(currentSavedCents = 10_000L, contributedThisCycleCents = 10_000L))
        val after = WhimBalanceCalculator.calculate(checkingAfter, emptyList(), emptyList(), emptyList(), UserFinanceSettings(safetyCushionCents = 0L), goalAfter)
        assertEquals(15_000L, after.savingsGoalDeductionsCents)
        assertEquals(175_000L, after.safeToSpendWhimCents)
    }

    @Test
    fun overContributingBeyondMonthlyTargetClampsCycleDeductionAtZero() {
        val goal = SavingsGoalEntity(
            name = "Trip",
            targetAmountCents = 300_000L,
            currentSavedCents = 50_000L,
            monthlyContributionCents = 20_000L,
            contributedThisCycleCents = 35_000L
        )
        assertEquals(0L, goal.activeCycleDeductionCents)
    }

    @Test
    fun completedZeroTargetAndNegativeGoalValuesClampSafelyAtZero() {
        val completed = SavingsGoalEntity(name = "Done", targetAmountCents = 50_000L, currentSavedCents = 60_000L, monthlyContributionCents = 10_000L)
        val zeroTarget = SavingsGoalEntity(name = "Zero", targetAmountCents = 0L, currentSavedCents = 0L, monthlyContributionCents = 10_000L)
        val negative = SavingsGoalEntity(name = "Corrupt", targetAmountCents = -10_000L, currentSavedCents = -5_000L, monthlyContributionCents = -2_000L, contributedThisCycleCents = -1_000L)
        assertEquals(0L, completed.activeCycleDeductionCents)
        assertEquals(0L, zeroTarget.activeCycleDeductionCents)
        assertEquals(0L, negative.activeCycleDeductionCents)
    }
}
