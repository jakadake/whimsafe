// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AccountType {
    CHECKING,
    SAVINGS,
    CREDIT_CARD,
    CASH
}

enum class BudgetGroup {
    NEEDS,
    WANTS,
    SAVINGS,
    DEBT
}

enum class TransactionType {
    EXPENSE,
    INCOME,
    DEBT_PAYMENT,
    TRANSFER
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val institution: String,
    val type: AccountType,
    val balanceCents: Long,
    /** Earmarked cushion or emergency reserve that should NOT count as spendable whim money. */
    val reservedCents: Long = 0,
    /** Credit limit in cents (applicable to CREDIT_CARD accounts). */
    val creditLimitCents: Long = 0,
    val includeInWhimBalance: Boolean = true,
    val lastSyncedEpochMs: Long = System.currentTimeMillis()
) {
    val availableCents: Long
        get() = when (type) {
            AccountType.CHECKING, AccountType.CASH -> (balanceCents - reservedCents).coerceAtLeast(0L)
            AccountType.SAVINGS -> if (includeInWhimBalance) (balanceCents - reservedCents).coerceAtLeast(0L) else 0L
            AccountType.CREDIT_CARD -> (creditLimitCents - balanceCents).coerceAtLeast(0L)
        }
}

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val merchant: String,
    val category: String,
    val amountCents: Long,
    val type: TransactionType,
    val isFrivolous: Boolean = false,
    val note: String = "",
    val epochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "budget_categories")
data class BudgetCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val group: BudgetGroup,
    val monthlyLimitCents: Long,
    val spentThisMonthCents: Long = 0
) {
    val remainingCents: Long
        get() = monthlyLimitCents - spentThisMonthCents
}

@Entity(tableName = "recurring_bills")
data class RecurringBillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val dueDayOfMonth: Int,
    val accountId: Long,
    val isPaidThisCycle: Boolean = false,
    val isAutoPay: Boolean = true
)

@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lender: String,
    val balanceCents: Long,
    val aprPercent: Double,
    val minimumPaymentCents: Long,
    val dueDayOfMonth: Int,
    val isPaidThisCycle: Boolean = false
)

@Entity(tableName = "impulse_decisions")
data class ImpulseDecisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemName: String,
    val amountCents: Long,
    /** True if the user resisted the impulse buy and saved the money. */
    val skippedAndSaved: Boolean,
    val recommendedAccount: String,
    val epochMs: Long = System.currentTimeMillis()
)


@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val userId: String,
    val fullName: String,
    val usernameOrEmail: String,
    val dateOfBirthIso: String,
    val streetAddress: String,
    val city: String,
    val stateRegion: String,
    val postalCode: String,
    val country: String = "United States",
    val photoLocalPath: String? = null,
    val setupCompleted: Boolean = false,
    val updatedEpochMs: Long = System.currentTimeMillis()
)


@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetAmountCents: Long,
    val currentSavedCents: Long = 0L,
    val monthlyContributionCents: Long = 0L,
    val contributedThisCycleCents: Long = 0L,
    val isPaused: Boolean = false,
    val deductFromWhimBalance: Boolean = true,
    val targetDateIso: String? = null
) {
    val remainingToTargetCents: Long
        get() = (targetAmountCents.coerceAtLeast(0L) - currentSavedCents.coerceAtLeast(0L)).coerceAtLeast(0L)

    /** Remaining cycle allocation deducted from Whim Balance (prevents double-deduction after mid-cycle transfers). */
    val activeCycleDeductionCents: Long
        get() {
            if (isPaused || !deductFromWhimBalance) return 0L
            val remainingCycle = (monthlyContributionCents.coerceAtLeast(0L) - contributedThisCycleCents.coerceAtLeast(0L)).coerceAtLeast(0L)
            return minOf(remainingCycle, remainingToTargetCents)
        }
}

/**
 * Lifecycle state of an impulse buy parked in the 24-Hour Cool-Off Wishlist (Phase 2 #2).
 *
 * State transitions:
 * - [PENDING] -> [PURCHASED] when the user decides to buy (re-evaluated against live Whim Balance).
 * - [PENDING] -> [SKIPPED] when the user resists the urge and logs the saved amount.
 *
 * Invariant: Items in [PENDING] NEVER deduct from `safeToSpendWhimCents` because they represent
 * deferred urges rather than financial commitments.
 */
enum class CoolOffStatus {
    PENDING,
    PURCHASED,
    SKIPPED
}

/**
 * Encrypted Room entity storing an impulse buy parked for a 24-hour behavioral cool-off window.
 *
 * Added in database schema v4 via explicit [WhimSafeDatabase.MIGRATION_3_4].
 * Every monetary field is stored in integer cents to avoid IEEE-754 floating-point drift.
 */
@Entity(tableName = "cool_off_items")
data class CoolOffItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemName: String,
    val amountCents: Long,
    /** Snapshot of the account recommended at park time; re-evaluated live if purchased later. */
    val recommendedAccountId: Long? = null,
    val recommendedAccountName: String = "None",
    val createdEpochMs: Long = System.currentTimeMillis(),
    val expiresEpochMs: Long = createdEpochMs + 86_400_000L,
    val status: CoolOffStatus = CoolOffStatus.PENDING,
    val resolvedEpochMs: Long? = null
) {
    /**
     * Returns remaining milliseconds until the 24-hour cool-off window finishes, clamped at `>= 0`.
     * Pure function accepting [nowEpochMs] so JVM tests can assert exact millisecond boundaries.
     */
    fun remainingMillis(nowEpochMs: Long): Long = (expiresEpochMs - nowEpochMs).coerceAtLeast(0L)

    /**
     * Returns `true` once the 24-hour behavioral pause has elapsed and the item is ready for a
     * calm, re-evaluated purchase or skip decision.
     */
    fun isReadyToDecide(nowEpochMs: Long): Boolean = nowEpochMs >= expiresEpochMs
}
