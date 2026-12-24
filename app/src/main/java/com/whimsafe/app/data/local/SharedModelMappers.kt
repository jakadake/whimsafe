// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.shared.ai.SharedAiRiskProfile
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedBudgetCategory
import com.whimsafe.shared.model.SharedBudgetGroup
import com.whimsafe.shared.model.SharedCoolOffItem
import com.whimsafe.shared.model.SharedCoolOffStatus
import com.whimsafe.shared.model.SharedDebt
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedImpulseDecision
import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedPaydayScheduleType
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedSavingsGoal
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType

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

fun SharedBudgetGroup.toEntity(): BudgetGroup = when (this) {
    SharedBudgetGroup.NEEDS -> BudgetGroup.NEEDS
    SharedBudgetGroup.WANTS -> BudgetGroup.WANTS
    SharedBudgetGroup.SAVINGS -> BudgetGroup.SAVINGS
    SharedBudgetGroup.DEBT -> BudgetGroup.DEBT
}

fun PaydayScheduleType.toShared(): SharedPaydayScheduleType = when (this) {
    PaydayScheduleType.MANUAL -> SharedPaydayScheduleType.MANUAL
    PaydayScheduleType.WEEKLY -> SharedPaydayScheduleType.WEEKLY
    PaydayScheduleType.BIWEEKLY -> SharedPaydayScheduleType.BIWEEKLY
    PaydayScheduleType.SEMI_MONTHLY -> SharedPaydayScheduleType.SEMI_MONTHLY
    PaydayScheduleType.MONTHLY -> SharedPaydayScheduleType.MONTHLY
}

fun SharedPaydayScheduleType.toEntity(): PaydayScheduleType = when (this) {
    SharedPaydayScheduleType.MANUAL -> PaydayScheduleType.MANUAL
    SharedPaydayScheduleType.WEEKLY -> PaydayScheduleType.WEEKLY
    SharedPaydayScheduleType.BIWEEKLY -> PaydayScheduleType.BIWEEKLY
    SharedPaydayScheduleType.SEMI_MONTHLY -> PaydayScheduleType.SEMI_MONTHLY
    SharedPaydayScheduleType.MONTHLY -> PaydayScheduleType.MONTHLY
}

fun AiRiskProfile.toSharedRiskProfile(): SharedAiRiskProfile = when (this) {
    AiRiskProfile.RISK_AVERSE -> SharedAiRiskProfile.RISK_AVERSE
    AiRiskProfile.MEDIUM_RISK -> SharedAiRiskProfile.MEDIUM_RISK
    AiRiskProfile.HIGH_RISK -> SharedAiRiskProfile.HIGH_RISK
}

fun SharedAiRiskProfile.toAppRiskProfile(): AiRiskProfile = when (this) {
    SharedAiRiskProfile.RISK_AVERSE -> AiRiskProfile.RISK_AVERSE
    SharedAiRiskProfile.MEDIUM_RISK -> AiRiskProfile.MEDIUM_RISK
    SharedAiRiskProfile.HIGH_RISK -> AiRiskProfile.HIGH_RISK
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

fun SharedBudgetCategory.toEntity(): BudgetCategoryEntity = BudgetCategoryEntity(
    id = id,
    name = name,
    group = group.toEntity(),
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

fun SharedDebt.toEntity(): DebtEntity = DebtEntity(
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

fun SharedSavingsGoal.toEntity(): SavingsGoalEntity = SavingsGoalEntity(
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
    safetyCushionCents = safetyCushionCents,
    localLlmModelPath = localLlmModelPath,
    preferredAiMode = preferredAiMode,
    paydayScheduleType = paydayScheduleType.toShared(),
    paydayAnchorDateIso = paydayAnchorDateIso,
    adjustPaydayForWeekends = adjustPaydayForWeekends,
    waterfallExpanded = waterfallExpanded,
    aiRiskProfile = aiRiskProfile.toSharedRiskProfile()
)

fun SharedFinanceSettings.toEntity(): UserFinanceSettings = UserFinanceSettings(
    monthlyNetIncomeCents = monthlyNetIncomeCents,
    daysUntilNextPayday = daysUntilNextPayday,
    safetyCushionCents = safetyCushionCents,
    localLlmModelPath = localLlmModelPath,
    preferredAiMode = preferredAiMode,
    paydayScheduleType = paydayScheduleType.toEntity(),
    paydayAnchorDateIso = paydayAnchorDateIso,
    adjustPaydayForWeekends = adjustPaydayForWeekends,
    waterfallExpanded = waterfallExpanded,
    aiRiskProfile = aiRiskProfile.toAppRiskProfile()
)

fun SharedRecurringBill.toEntity(): RecurringBillEntity = RecurringBillEntity(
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

fun TransactionType.toShared(): SharedTransactionType = when (this) {
    TransactionType.EXPENSE -> SharedTransactionType.EXPENSE
    TransactionType.INCOME -> SharedTransactionType.INCOME
    TransactionType.DEBT_PAYMENT -> SharedTransactionType.DEBT_PAYMENT
    TransactionType.TRANSFER -> SharedTransactionType.TRANSFER
}

fun SharedTransactionType.toEntity(): TransactionType = when (this) {
    SharedTransactionType.EXPENSE -> TransactionType.EXPENSE
    SharedTransactionType.INCOME -> TransactionType.INCOME
    SharedTransactionType.DEBT_PAYMENT -> TransactionType.DEBT_PAYMENT
    SharedTransactionType.TRANSFER -> TransactionType.TRANSFER
}

fun TransactionSource.toShared(): SharedTransactionSource = when (this) {
    TransactionSource.MANUAL_WHIM -> SharedTransactionSource.MANUAL_WHIM
    TransactionSource.IMPORTED_STATEMENT -> SharedTransactionSource.IMPORTED_STATEMENT
    TransactionSource.RECONCILED_WHIM -> SharedTransactionSource.RECONCILED_WHIM
    TransactionSource.SYSTEM -> SharedTransactionSource.SYSTEM
}

fun SharedTransactionSource.toEntity(): TransactionSource = when (this) {
    SharedTransactionSource.MANUAL_WHIM -> TransactionSource.MANUAL_WHIM
    SharedTransactionSource.IMPORTED_STATEMENT -> TransactionSource.IMPORTED_STATEMENT
    SharedTransactionSource.RECONCILED_WHIM -> TransactionSource.RECONCILED_WHIM
    SharedTransactionSource.SYSTEM -> TransactionSource.SYSTEM
}

fun TransactionEntity.toShared(): SharedTransaction = SharedTransaction(
    id = id,
    accountId = accountId,
    merchant = merchant,
    category = category,
    amountCents = amountCents,
    type = type.toShared(),
    isFrivolous = isFrivolous,
    note = note,
    epochMs = epochMs,
    source = source.toShared(),
    isReconciled = isReconciled,
    originalWhimAmountCents = originalWhimAmountCents,
    importFingerprint = importFingerprint
)

fun SharedTransaction.toEntity(): TransactionEntity = TransactionEntity(
    id = id,
    accountId = accountId,
    merchant = merchant,
    category = category,
    amountCents = amountCents,
    type = type.toEntity(),
    isFrivolous = isFrivolous,
    note = note,
    epochMs = epochMs,
    source = source.toEntity(),
    isReconciled = isReconciled,
    originalWhimAmountCents = originalWhimAmountCents,
    importFingerprint = importFingerprint
)

fun ImpulseDecisionEntity.toShared(): SharedImpulseDecision = SharedImpulseDecision(
    id = id,
    itemName = itemName,
    amountCents = amountCents,
    skippedAndSaved = skippedAndSaved,
    recommendedAccount = recommendedAccount,
    epochMs = epochMs
)

fun SharedImpulseDecision.toEntity(): ImpulseDecisionEntity = ImpulseDecisionEntity(
    id = id,
    itemName = itemName,
    amountCents = amountCents,
    skippedAndSaved = skippedAndSaved,
    recommendedAccount = recommendedAccount,
    epochMs = epochMs
)
