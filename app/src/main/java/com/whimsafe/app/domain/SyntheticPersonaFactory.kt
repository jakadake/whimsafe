// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings

/**
 * Curated synthetic alpha testing personas (Phase 2 #18).
 * Loaded strictly into an isolated in-memory Sandbox Overlay so testers can stress-test
 * edge-case financial states without risking or exposing real encrypted vault data.
 */
enum class SyntheticPersonaType(val id: String, val title: String, val subtitle: String) {
    PAYCHECK_TO_PAYCHECK(
        id = "paycheck_to_paycheck",
        title = "Paycheck-to-Paycheck",
        subtitle = "Tight $48 whim balance, unpaid bills & active 24h cool-off"
    ),
    PREDATORY_DEBT(
        id = "predatory_debt",
        title = "Predatory High-APR Debt",
        subtitle = "3 high-APR cards (28.99%+) & negative-amortization warning"
    ),
    OVERDRAWN_CHECKING(
        id = "overdrawn_checking",
        title = "Overdrawn / Clamped Checking",
        subtitle = "Earmarked bills exceed cash ($0 safe whim, WAIT_NO guard)"
    ),
    STRESS_5000_TX(
        id = "stress_5000_tx",
        title = "5,000-Transaction Stress Profile",
        subtitle = "5,000 deterministic rows for scroll, Leak Catcher & budget stress"
    )
}

data class SyntheticPersonaBundle(
    val type: SyntheticPersonaType,
    val accounts: List<AccountEntity>,
    val transactions: List<TransactionEntity>,
    val budgets: List<BudgetCategoryEntity>,
    val bills: List<RecurringBillEntity>,
    val debts: List<DebtEntity>,
    val savingsGoals: List<SavingsGoalEntity>,
    val coolOffItems: List<CoolOffItemEntity>,
    val merchantRules: List<MerchantRuleEntity>,
    val impulseDecisions: List<ImpulseDecisionEntity>,
    val settings: UserFinanceSettings
)

/**
 * Pure-Kotlin deterministic generator for all 4 Synthetic Alpha Stress-Test Personas (#18).
 * Zero real PII; every figure is crafted to exercise specific WhimSafe safety guards.
 */
object SyntheticPersonaFactory {

    private const val DAY_MS = 86_400_000L

    fun build(type: SyntheticPersonaType, nowEpochMs: Long = System.currentTimeMillis()): SyntheticPersonaBundle {
        return when (type) {
            SyntheticPersonaType.PAYCHECK_TO_PAYCHECK -> buildPaycheckToPaycheck(nowEpochMs)
            SyntheticPersonaType.PREDATORY_DEBT -> buildPredatoryDebt(nowEpochMs)
            SyntheticPersonaType.OVERDRAWN_CHECKING -> buildOverdrawnChecking(nowEpochMs)
            SyntheticPersonaType.STRESS_5000_TX -> buildStress5000(nowEpochMs)
        }
    }

    private fun buildPaycheckToPaycheck(now: Long): SyntheticPersonaBundle {
        // Liquid 148,000 - Reserve 10,000 - Bills 95,000 - DebtMin 8,200 - NeedsRem 20,000 - Cushion 10,000 = 4,800 ($48.00)
        return SyntheticPersonaBundle(
            type = SyntheticPersonaType.PAYCHECK_TO_PAYCHECK,
            accounts = listOf(
                AccountEntity(1L, "Sandbox Checking", "Demo Bank", AccountType.CHECKING, balanceCents = 148_000L, reservedCents = 10_000L)
            ),
            transactions = listOf(
                TransactionEntity(1L, 1L, "Local Grocery", "Groceries", 10_000L, TransactionType.EXPENSE, false, epochMs = now - 2 * DAY_MS, source = TransactionSource.IMPORTED_STATEMENT),
                TransactionEntity(2L, 1L, "Corner Coffee", "Dining & Coffee", 650L, TransactionType.EXPENSE, true, epochMs = now - DAY_MS, source = TransactionSource.MANUAL_WHIM)
            ),
            budgets = listOf(
                BudgetCategoryEntity(1L, "Groceries", BudgetGroup.NEEDS, monthlyLimitCents = 30_000L, spentThisMonthCents = 10_000L),
                BudgetCategoryEntity(2L, "Dining & Coffee", BudgetGroup.WANTS, monthlyLimitCents = 10_000L, spentThisMonthCents = 6_500L)
            ),
            bills = listOf(
                RecurringBillEntity(1L, "Studio Rent", 85_000L, 1, 1L, isPaidThisCycle = false),
                RecurringBillEntity(2L, "Electric Utility", 10_000L, 18, 1L, isPaidThisCycle = false, matchPattern = "electric utility")
            ),
            debts = listOf(
                DebtEntity(1L, "Starter Card", "Demo Credit", 120_000L, 21.99, 8_200L, 22, isPaidThisCycle = false)
            ),
            savingsGoals = emptyList(),
            coolOffItems = listOf(
                CoolOffItemEntity(1L, "Wireless Earbuds", 7_900L, 1L, "Sandbox Checking", now - 6 * 3_600_000L, now + 18 * 3_600_000L, CoolOffStatus.PENDING)
            ),
            merchantRules = emptyList(),
            impulseDecisions = listOf(
                ImpulseDecisionEntity(1L, "Takeout Combo", 2_400L, skippedAndSaved = true, recommendedAccount = "Sandbox Checking", epochMs = now - DAY_MS)
            ),
            settings = UserFinanceSettings(
                monthlyNetIncomeCents = 280_000L,
                daysUntilNextPayday = 6,
                safetyCushionCents = 10_000L,
                paydayScheduleType = PaydayScheduleType.MANUAL
            )
        )
    }

    private fun buildPredatoryDebt(now: Long): SyntheticPersonaBundle {
        return SyntheticPersonaBundle(
            type = SyntheticPersonaType.PREDATORY_DEBT,
            accounts = listOf(
                AccountEntity(1L, "Primary Checking", "Demo Credit Union", AccountType.CHECKING, balanceCents = 220_000L, reservedCents = 15_000L)
            ),
            transactions = listOf(
                TransactionEntity(1L, 1L, "DoorDash", "Dining & Coffee", 4_200L, TransactionType.EXPENSE, true, epochMs = now - 3 * DAY_MS),
                TransactionEntity(2L, 1L, "DoorDash", "Dining & Coffee", 3_900L, TransactionType.EXPENSE, true, epochMs = now - 2 * DAY_MS),
                TransactionEntity(3L, 1L, "DoorDash", "Dining & Coffee", 4_400L, TransactionType.EXPENSE, true, epochMs = now - DAY_MS)
            ),
            budgets = listOf(
                BudgetCategoryEntity(1L, "Groceries", BudgetGroup.NEEDS, 35_000L, 20_000L),
                BudgetCategoryEntity(2L, "Dining & Coffee", BudgetGroup.WANTS, 10_000L, 12_500L)
            ),
            bills = listOf(
                RecurringBillEntity(1L, "Rent", 110_000L, 1, 1L, isPaidThisCycle = false)
            ),
            debts = listOf(
                DebtEntity(1L, "Retail Store Card", "StoreBank", 420_000L, 31.99, 10_000L, 12), // Negative amortization risk if min < interest
                DebtEntity(2L, "Cash Advance Card", "FastCredit", 310_000L, 28.99, 9_500L, 16),
                DebtEntity(3L, "Rewards Card", "DemoCard", 280_000L, 24.99, 8_500L, 21)
            ),
            savingsGoals = emptyList(),
            coolOffItems = emptyList(),
            merchantRules = emptyList(),
            impulseDecisions = emptyList(),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 380_000L, daysUntilNextPayday = 10, safetyCushionCents = 15_000L)
        )
    }

    private fun buildOverdrawnChecking(now: Long): SyntheticPersonaBundle {
        return SyntheticPersonaBundle(
            type = SyntheticPersonaType.OVERDRAWN_CHECKING,
            accounts = listOf(
                AccountEntity(1L, "Stretched Checking", "Demo Bank", AccountType.CHECKING, balanceCents = 42_000L, reservedCents = 10_000L)
            ),
            transactions = listOf(
                TransactionEntity(1L, 1L, "Gas Station", "Gas & Transit", 5_400L, TransactionType.EXPENSE, false, epochMs = now - DAY_MS)
            ),
            budgets = listOf(
                BudgetCategoryEntity(1L, "Groceries", BudgetGroup.NEEDS, 30_000L, 15_000L)
            ),
            bills = listOf(
                RecurringBillEntity(1L, "Apartment Rent", 125_000L, 1, 1L, isPaidThisCycle = false),
                RecurringBillEntity(2L, "Auto Insurance", 16_500L, 20, 1L, isPaidThisCycle = false)
            ),
            debts = listOf(
                DebtEntity(1L, "Auto Loan", "Demo Auto", 850_000L, 7.99, 28_500L, 15)
            ),
            savingsGoals = emptyList(),
            coolOffItems = emptyList(),
            merchantRules = emptyList(),
            impulseDecisions = emptyList(),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 260_000L, daysUntilNextPayday = 8, safetyCushionCents = 20_000L)
        )
    }

    private fun buildStress5000(now: Long): SyntheticPersonaBundle {
        val merchants = listOf(
            Triple("Starbucks #104", "Dining & Coffee", true),
            Triple("DoorDash Delivery", "Dining & Coffee", true),
            Triple("Amazon Marketplace", "Impulse & Fun", true),
            Triple("Netflix Subscription", "Subscriptions", true),
            Triple("Trader Joe's", "Groceries", false),
            Triple("Shell Gas", "Gas & Transit", false),
            Triple("ConEd Electric", "Bills & Utilities", false)
        )
        val txs = List(5_000) { idx ->
            val (merchant, cat, friv) = merchants[idx % merchants.size]
            val amount = when (idx % 7) {
                0 -> 695L
                1 -> 3_450L
                2 -> 4_999L
                3 -> 1_799L
                4 -> 8_420L
                5 -> 4_600L
                else -> 11_800L
            }
            TransactionEntity(
                id = (idx + 1).toLong(),
                accountId = 1L,
                merchant = merchant,
                category = cat,
                amountCents = amount,
                type = TransactionType.EXPENSE,
                isFrivolous = friv,
                epochMs = now - ((idx % 90) * DAY_MS),
                source = TransactionSource.IMPORTED_STATEMENT
            )
        }

        return SyntheticPersonaBundle(
            type = SyntheticPersonaType.STRESS_5000_TX,
            accounts = listOf(
                AccountEntity(1L, "Stress Checking", "Demo Bank", AccountType.CHECKING, balanceCents = 540_000L, reservedCents = 50_000L),
                AccountEntity(2L, "Stress Savings", "Demo HYSA", AccountType.SAVINGS, balanceCents = 1_200_000L, reservedCents = 1_200_000L, includeInWhimBalance = false)
            ),
            transactions = txs,
            budgets = listOf(
                BudgetCategoryEntity(1L, "Groceries", BudgetGroup.NEEDS, 50_000L, 28_000L),
                BudgetCategoryEntity(2L, "Dining & Coffee", BudgetGroup.WANTS, 25_000L, 31_000L),
                BudgetCategoryEntity(3L, "Impulse & Fun", BudgetGroup.WANTS, 25_000L, 18_000L)
            ),
            bills = listOf(
                RecurringBillEntity(1L, "Apartment Rent", 150_000L, 1, 1L, isPaidThisCycle = false),
                RecurringBillEntity(2L, "Electric Utility", 11_800L, 14, 1L, isPaidThisCycle = false, matchPattern = "coned electric")
            ),
            debts = listOf(
                DebtEntity(1L, "Stress Rewards Card", "DemoCard", 145_000L, 24.99, 4_800L, 19)
            ),
            savingsGoals = listOf(
                SavingsGoalEntity(1L, "Emergency Top-Up", 1_500_000L, 1_200_000L, 30_000L)
            ),
            coolOffItems = emptyList(),
            merchantRules = listOf(
                MerchantRuleEntity(1L, "starbucks", "Starbucks", "Dining & Coffee", true, hitCount = 12)
            ),
            impulseDecisions = listOf(
                ImpulseDecisionEntity(1L, "Stress Skipped Buy", 9_900L, skippedAndSaved = true, recommendedAccount = "Stress Checking", epochMs = now - DAY_MS)
            ),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 580_000L, daysUntilNextPayday = 11, safetyCushionCents = 25_000L)
        )
    }
}
