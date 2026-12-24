// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedCoolOffItem
import com.whimsafe.shared.model.SharedCoolOffStatus
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal

/**
 * Thin Android Room <-> `:shared` pure-Kotlin DTO mappers (Joinery Method boundary).
 */

fun AccountType.toShared(): SharedAccountType = when (this) {
    AccountType.CHECKING -> SharedAccountType.CHECKING
    AccountType.SAVINGS -> SharedAccountType.SAVINGS
    AccountType.CREDIT_CARD -> SharedAccountType.CREDIT_CARD
    AccountType.CASH -> SharedAccountType.CASH
}

fun SharedAccountType.toEntity(): AccountType = when (this) {
    SharedAccountType.CHECKING -> AccountType.CHECKING
    SharedAccountType.SAVINGS -> AccountType.SAVINGS
    SharedAccountType.CREDIT_CARD -> AccountType.CREDIT_CARD
    SharedAccountType.CASH -> AccountType.CASH
}

fun BudgetGroup.toShared(): SharedBudgetGroup = when (this) {
    BudgetGroup.NEEDS -> SharedBudgetGroup.NEEDS
    BudgetGroup.WANTS -> SharedBudgetGroup.WANTS
    BudgetGroup.SAVINGS -> SharedBudgetGroup.SAVINGS
    BudgetGroup.DEBT -> SharedBudgetGroup.DEBT
}

fun CoolOffStatus.toShared(): SharedCoolOffStatus = when (this) {
    CoolOffStatus.PENDING -> SharedCoolOffStatus.PENDING
    CoolOffStatus.PURCHASED -> SharedCoolOffStatus.PURCHASED
    CoolOffStatus.SKIPPED -> SharedCoolOffStatus.SKIPPED
}

fun SharedCoolOffStatus.toEntity(): CoolOffStatus = when (this) {
    SharedCoolOffStatus.PENDING -> CoolOffStatus.PENDING
    SharedCoolOffStatus.PURCHASED -> CoolOffStatus.PURCHASED
    SharedCoolOffStatus.SKIPPED -> CoolOffStatus.SKIPPED
}

fun AccountEntity.toShared(): SharedAccount = SharedAccount(
    id = id,
    name = name,
    institution = institution,
    type = type.toShared(),
    balanceCents = balanceCents,
    reservedCents = reservedCents,
    creditLimitCents = creditLimitCents,
    includeInWhimBalance = includeInWhimBalance,
    lastSyncedEpochMs = lastSyncedEpochMs
)

fun SharedAccount.toEntity(): AccountEntity = AccountEntity(
    id = id,
    name = name,
    institution = institution,
    type = type.toEntity(),
    balanceCents = balanceCents,
    reservedCents = reservedCents,
    creditLimitCents = creditLimitCents,
    includeInWhimBalance = includeInWhimBalance,
    lastSyncedEpochMs = lastSyncedEpochMs
)

fun BudgetCategoryEntity.toShared(): SharedBudgetCategory = SharedBudgetCategory(
    id = id,
    name = name,
    group = group.toShared(),
    monthlyLimitCents = monthlyLimitCents,
    spentThisMonthCents = spentThisMonthCents
)

fun RecurringBillEntity.toShared(): SharedRecurringBill = SharedRecurringBill(
    id = id,
    name = name,
    amountCents = amountCents,
    dueDayOfMonth = dueDayOfMonth,
    accountId = accountId,
    isPaidThisCycle = isPaidThisCycle,
    isAutoPay = isAutoPay,
    matchPattern = matchPattern,
    amountTolerancePercent = amountTolerancePercent,
    exampleTransactionId = exampleTransactionId,
    lastAutoMatchedEpochMs = lastAutoMatchedEpochMs
)

fun DebtEntity.toShared(): SharedDebt = SharedDebt(
    id = id,
    name = name,
    lender = lender,
    balanceCents = balanceCents,
    aprPercent = aprPercent,
    minimumPaymentCents = minimumPaymentCents,
    dueDayOfMonth = dueDayOfMonth,
    isPaidThisCycle = isPaidThisCycle
)

fun SavingsGoalEntity.toShared(): SharedSavingsGoal = SharedSavingsGoal(
    id = id,
    name = name,
    targetAmountCents = targetAmountCents,
    currentSavedCents = currentSavedCents,
    monthlyContributionCents = monthlyContributionCents,
    contributedThisCycleCents = contributedThisCycleCents,
    isPaused = isPaused,
    deductFromWhimBalance = deductFromWhimBalance,
    targetDateIso = targetDateIso
)

fun CoolOffItemEntity.toShared(): SharedCoolOffItem = SharedCoolOffItem(
    id = id,
    itemName = itemName,
    amountCents = amountCents,
    recommendedAccountId = recommendedAccountId,
    recommendedAccountName = recommendedAccountName,
    createdEpochMs = createdEpochMs,
    expiresEpochMs = expiresEpochMs,
    status = status.toShared(),
    resolvedEpochMs = resolvedEpochMs
)

fun SharedCoolOffItem.toEntity(): CoolOffItemEntity = CoolOffItemEntity(
    id = id,
    itemName = itemName,
    amountCents = amountCents,
    recommendedAccountId = recommendedAccountId,
    recommendedAccountName = recommendedAccountName,
    createdEpochMs = createdEpochMs,
    expiresEpochMs = expiresEpochMs,
    status = status.toEntity(),
    resolvedEpochMs = resolvedEpochMs
)

fun MerchantRuleEntity.toShared(): SharedMerchantRule = SharedMerchantRule(
    id = id,
    normalizedPattern = normalizedPattern,
    displayLabel = displayLabel,
    category = category,
    isFrivolous = isFrivolous,
    hitCount = hitCount,
    updatedEpochMs = updatedEpochMs
)

fun SharedMerchantRule.toEntity(): MerchantRuleEntity = MerchantRuleEntity(
    id = id,
    normalizedPattern = normalizedPattern,
    displayLabel = displayLabel,
    category = category,
    isFrivolous = isFrivolous,
    hitCount = hitCount,
    updatedEpochMs = updatedEpochMs
)

fun UserFinanceSettings.toShared(): SharedFinanceSettings = SharedFinanceSettings(
    monthlyNetIncomeCents = monthlyNetIncomeCents,
    daysUntilNextPayday = daysUntilNextPayday,
    safetyCushionCents = safetyCushionCents
)
