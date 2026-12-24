// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.model

import com.whimsafe.shared.ai.SharedAiRiskProfile

/**
 * Pure-Kotlin, zero-framework domain models shared between Android (`:app`) and iOS (`WhimSafeCore.xcframework`).
 *
 * All monetary amounts are stored in signed 64-bit integer cents to prevent IEEE-754 floating-point drift.
 */

enum class SharedAccountType {
    CHECKING,
    SAVINGS,
    CREDIT_CARD,
    CASH
}

enum class SharedBudgetGroup {
    NEEDS,
    WANTS,
    SAVINGS,
    DEBT
}

enum class SharedCoolOffStatus {
    PENDING,
    PURCHASED,
    SKIPPED
}

data class SharedAccount(
    val id: Long = 0L,
    val name: String,
    val institution: String,
    val type: SharedAccountType,
    val balanceCents: Long,
    val reservedCents: Long = 0L,
    val creditLimitCents: Long = 0L,
    val includeInWhimBalance: Boolean = true,
    val lastSyncedEpochMs: Long = 0L
) {
    val availableCents: Long
        get() = when (type) {
            SharedAccountType.CHECKING, SharedAccountType.CASH -> (balanceCents - reservedCents).coerceAtLeast(0L)
            SharedAccountType.SAVINGS -> if (includeInWhimBalance) (balanceCents - reservedCents).coerceAtLeast(0L) else 0L
            SharedAccountType.CREDIT_CARD -> (creditLimitCents - balanceCents).coerceAtLeast(0L)
        }
}

data class SharedBudgetCategory(
    val id: Long = 0L,
    val name: String,
    val group: SharedBudgetGroup,
    val monthlyLimitCents: Long,
    val spentThisMonthCents: Long = 0L
) {
    val remainingCents: Long
        get() = monthlyLimitCents - spentThisMonthCents
}

data class SharedRecurringBill(
    val id: Long = 0L,
    val name: String,
    val amountCents: Long,
    val dueDayOfMonth: Int,
    val accountId: Long,
    val isPaidThisCycle: Boolean = false,
    val isAutoPay: Boolean = true,
    val matchPattern: String = "",
    val amountTolerancePercent: Int = 15,
    val exampleTransactionId: Long? = null,
    val lastAutoMatchedEpochMs: Long? = null
)

data class SharedDebt(
    val id: Long = 0L,
    val name: String,
    val lender: String,
    val balanceCents: Long,
    val aprPercent: Double,
    val minimumPaymentCents: Long,
    val dueDayOfMonth: Int,
    val isPaidThisCycle: Boolean = false
)

data class SharedSavingsGoal(
    val id: Long = 0L,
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

    val activeCycleDeductionCents: Long
        get() {
            if (isPaused || !deductFromWhimBalance) return 0L
            val remainingCycle = (monthlyContributionCents.coerceAtLeast(0L) - contributedThisCycleCents.coerceAtLeast(0L)).coerceAtLeast(0L)
            return minOf(remainingCycle, remainingToTargetCents)
        }
}

data class SharedCoolOffItem(
    val id: Long = 0L,
    val itemName: String,
    val amountCents: Long,
    val recommendedAccountId: Long? = null,
    val recommendedAccountName: String = "None",
    val createdEpochMs: Long = 0L,
    val expiresEpochMs: Long = createdEpochMs + 86_400_000L,
    val status: SharedCoolOffStatus = SharedCoolOffStatus.PENDING,
    val resolvedEpochMs: Long? = null
) {
    fun remainingMillis(nowEpochMs: Long): Long = (expiresEpochMs - nowEpochMs).coerceAtLeast(0L)
    fun isReadyToDecide(nowEpochMs: Long): Boolean = nowEpochMs >= expiresEpochMs
}

data class SharedMerchantRule(
    val id: Long = 0L,
    val normalizedPattern: String,
    val displayLabel: String,
    val category: String,
    val isFrivolous: Boolean,
    val hitCount: Int = 0,
    val updatedEpochMs: Long = 0L
)

enum class SharedPaydayScheduleType(val label: String) {
    MANUAL("Manual"),
    WEEKLY("Weekly"),
    BIWEEKLY("Biweekly"),
    SEMI_MONTHLY("Semi-Monthly"),
    MONTHLY("Monthly")
}

data class SharedFinanceSettings(
    val monthlyNetIncomeCents: Long = 490_000L,
    val daysUntilNextPayday: Int = 9,
    val safetyCushionCents: Long = 20_000L,
    val localLlmModelPath: String = "gemma3-1b-it-int4.task",
    val preferredAiMode: String = "AUTO_LOCAL",
    val paydayScheduleType: SharedPaydayScheduleType = SharedPaydayScheduleType.MANUAL,
    val paydayAnchorDateIso: String = "",
    val adjustPaydayForWeekends: Boolean = true,
    val waterfallExpanded: Boolean = false,
    val aiRiskProfile: SharedAiRiskProfile = SharedAiRiskProfile.MEDIUM_RISK
)

enum class SharedTransactionType {
    EXPENSE,
    INCOME,
    DEBT_PAYMENT,
    TRANSFER
}

enum class SharedTransactionSource {
    MANUAL_WHIM,
    IMPORTED_STATEMENT,
    RECONCILED_WHIM,
    SYSTEM
}

data class SharedTransaction(
    val id: Long = 0L,
    val accountId: Long,
    val merchant: String,
    val category: String,
    val amountCents: Long,
    val type: SharedTransactionType,
    val isFrivolous: Boolean = false,
    val note: String = "",
    val epochMs: Long = 0L,
    val source: SharedTransactionSource = SharedTransactionSource.MANUAL_WHIM,
    val isReconciled: Boolean = false,
    val originalWhimAmountCents: Long? = null,
    val importFingerprint: String = ""
)

data class SharedImpulseDecision(
    val id: Long = 0L,
    val itemName: String,
    val amountCents: Long,
    val skippedAndSaved: Boolean,
    val recommendedAccount: String,
    val epochMs: Long = 0L
)
