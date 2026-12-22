// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.repository

import androidx.room.withTransaction
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.DemoDataSeeder
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.PreferencesStore
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserProfileEntity
import com.whimsafe.app.data.local.WhimSafeDatabase
import com.whimsafe.app.domain.CoolOffPolicy
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Single source of truth mediating encrypted SQLCipher Room storage and Tink encrypted settings.
 *
 * Phase 2 Milestone 1 invariants:
 * - Multi-table financial mutations (`recordImpulsePurchase`, `logDebtPayment`,
 *   `contributeToSavingsGoal`, `resolveCoolOffAsPurchased`, `resetMonthlyCycle`,
 *   `rollbackUndoTicket`) run atomically inside `db.withTransaction { ... }` so crashes or
 *   concurrent flows can never observe half-applied balances.
 * - Undoable mutations return a self-contained [UndoTicket] capturing exact pre-mutation
 *   snapshots so 4-second rollbacks (#6) restore exact balances and flags without drift.
 */
class FinanceRepository(
    private val db: WhimSafeDatabase,
    private val prefs: PreferencesStore
) {
    val accounts: Flow<List<AccountEntity>> = db.accountDao().observeAll()
    val transactions: Flow<List<TransactionEntity>> = db.transactionDao().observeRecent(100)
    val budgets: Flow<List<BudgetCategoryEntity>> = db.budgetCategoryDao().observeAll()
    val bills: Flow<List<RecurringBillEntity>> = db.recurringBillDao().observeAll()
    val debts: Flow<List<DebtEntity>> = db.debtDao().observeAll()
    val savingsGoals: Flow<List<SavingsGoalEntity>> = db.savingsGoalDao().observeAll()
    val impulseDecisions: Flow<List<ImpulseDecisionEntity>> = db.impulseDecisionDao().observeRecent()
    val pendingCoolOffItems: Flow<List<CoolOffItemEntity>> = db.coolOffItemDao().observePending()
    val settings: Flow<UserFinanceSettings> = prefs.settingsFlow
    val userProfile: Flow<UserProfileEntity?> = db.userProfileDao().observeProfile()

    suspend fun saveUserProfile(profile: UserProfileEntity) {
        db.userProfileDao().upsert(profile.copy(updatedEpochMs = System.currentTimeMillis()))
    }

    suspend fun isSetupCompleted(): Boolean = db.userProfileDao().getProfileOnce()?.setupCompleted == true

    suspend fun ensureSeeded() {
        DemoDataSeeder.seedIfEmpty(db)
    }

    suspend fun addOrUpdateAccount(account: AccountEntity) {
        if (account.id == 0L) db.accountDao().insert(account) else db.accountDao().update(account)
    }

    suspend fun deleteAccount(account: AccountEntity) {
        db.accountDao().delete(account)
    }

    /**
     * Atomically logs an impulse purchase across `accounts`, `transactions`, `budget_categories`,
     * and `impulse_decisions`, returning an [UndoTicket] for the 4-second rollback snackbar (#6).
     */
    suspend fun recordImpulsePurchase(
        accountId: Long,
        itemName: String,
        amountCents: Long,
        recommendedAccountName: String
    ): UndoTicket? {
        if (amountCents <= 0L) return null
        return db.withTransaction {
            val account = db.accountDao().getById(accountId) ?: return@withTransaction null
            val previousBalance = account.balanceCents
            val updatedBalance = if (account.type == AccountType.CREDIT_CARD) {
                account.balanceCents + amountCents
            } else {
                (account.balanceCents - amountCents).coerceAtLeast(0L)
            }
            db.accountDao().update(
                account.copy(balanceCents = updatedBalance, lastSyncedEpochMs = System.currentTimeMillis())
            )

            val label = itemName.ifBlank { "Impulse Purchase" }
            val txId = db.transactionDao().insert(
                TransactionEntity(
                    accountId = accountId,
                    merchant = label,
                    category = "Impulse & Fun",
                    amountCents = amountCents,
                    type = TransactionType.EXPENSE,
                    isFrivolous = true
                )
            )

            val impulseCat = db.budgetCategoryDao().getAllOnce().firstOrNull {
                it.name.contains("Impulse", ignoreCase = true) || it.group == BudgetGroup.WANTS
            }
            val prevBudgetSpent = impulseCat?.spentThisMonthCents
            if (impulseCat != null) {
                db.budgetCategoryDao().update(
                    impulseCat.copy(spentThisMonthCents = impulseCat.spentThisMonthCents + amountCents)
                )
            }

            val decisionId = db.impulseDecisionDao().insert(
                ImpulseDecisionEntity(
                    itemName = label,
                    amountCents = amountCents,
                    skippedAndSaved = false,
                    recommendedAccount = recommendedAccountName
                )
            )

            UndoTicket(
                tokenId = UUID.randomUUID().toString(),
                summaryMessage = "Logged purchase from $recommendedAccountName",
                action = UndoableAction.ImpulsePurchaseUndo(
                    transactionId = txId,
                    impulseDecisionId = decisionId,
                    accountId = accountId,
                    previousAccountBalanceCents = previousBalance,
                    budgetCategoryId = impulseCat?.id,
                    previousBudgetSpentCents = prevBudgetSpent
                ),
                createdEpochMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordSkippedImpulse(itemName: String, amountCents: Long, recommendedAccountName: String) {
        db.impulseDecisionDao().insert(
            ImpulseDecisionEntity(
                itemName = itemName.ifBlank { "Impulse Resisted" },
                amountCents = amountCents,
                skippedAndSaved = true,
                recommendedAccount = recommendedAccountName
            )
        )
    }

    /**
     * Parks a borderline impulse buy in the 24-Hour Cool-Off Wishlist (#2).
     * Pending items do NOT deduct from Whim Balance.
     */
    suspend fun parkCoolOffItem(
        itemName: String,
        amountCents: Long,
        recommendedAccountId: Long?,
        recommendedAccountName: String
    ): Long? {
        if (amountCents <= 0L) return null
        val now = System.currentTimeMillis()
        return db.coolOffItemDao().insert(
            CoolOffItemEntity(
                itemName = CoolOffPolicy.sanitizeItemName(itemName),
                amountCents = amountCents,
                recommendedAccountId = recommendedAccountId,
                recommendedAccountName = recommendedAccountName.ifBlank { "None" },
                createdEpochMs = now,
                expiresEpochMs = now + CoolOffPolicy.DEFAULT_COOL_OFF_DURATION_MS,
                status = CoolOffStatus.PENDING
            )
        )
    }

    /**
     * Marks a parked Cool-Off item as resisted/skipped and credits the user's resisted-impulse streak.
     */
    suspend fun resolveCoolOffAsSkipped(itemId: Long) {
        db.withTransaction {
            val item = db.coolOffItemDao().getById(itemId) ?: return@withTransaction
            if (item.status != CoolOffStatus.PENDING) return@withTransaction
            db.coolOffItemDao().update(
                item.copy(status = CoolOffStatus.SKIPPED, resolvedEpochMs = System.currentTimeMillis())
            )
            db.impulseDecisionDao().insert(
                ImpulseDecisionEntity(
                    itemName = item.itemName,
                    amountCents = item.amountCents,
                    skippedAndSaved = true,
                    recommendedAccount = item.recommendedAccountName
                )
            )
        }
    }

    /**
     * Atomically transitions a Cool-Off item to [CoolOffStatus.PURCHASED] and logs the impulse
     * purchase against the live-evaluated [accountId], returning an [UndoTicket] that also
     * restores the item back to [CoolOffStatus.PENDING] if undone within 4 seconds.
     */
    suspend fun resolveCoolOffAsPurchased(
        itemId: Long,
        accountId: Long,
        accountName: String
    ): UndoTicket? {
        return db.withTransaction {
            val item = db.coolOffItemDao().getById(itemId) ?: return@withTransaction null
            if (item.status != CoolOffStatus.PENDING || item.amountCents <= 0L) return@withTransaction null
            val account = db.accountDao().getById(accountId) ?: return@withTransaction null

            val previousBalance = account.balanceCents
            val updatedBalance = if (account.type == AccountType.CREDIT_CARD) {
                account.balanceCents + item.amountCents
            } else {
                (account.balanceCents - item.amountCents).coerceAtLeast(0L)
            }
            db.accountDao().update(
                account.copy(balanceCents = updatedBalance, lastSyncedEpochMs = System.currentTimeMillis())
            )

            val txId = db.transactionDao().insert(
                TransactionEntity(
                    accountId = accountId,
                    merchant = item.itemName,
                    category = "Impulse & Fun",
                    amountCents = item.amountCents,
                    type = TransactionType.EXPENSE,
                    isFrivolous = true
                )
            )

            val impulseCat = db.budgetCategoryDao().getAllOnce().firstOrNull {
                it.name.contains("Impulse", ignoreCase = true) || it.group == BudgetGroup.WANTS
            }
            val prevBudgetSpent = impulseCat?.spentThisMonthCents
            if (impulseCat != null) {
                db.budgetCategoryDao().update(
                    impulseCat.copy(spentThisMonthCents = impulseCat.spentThisMonthCents + item.amountCents)
                )
            }

            val decisionId = db.impulseDecisionDao().insert(
                ImpulseDecisionEntity(
                    itemName = item.itemName,
                    amountCents = item.amountCents,
                    skippedAndSaved = false,
                    recommendedAccount = accountName
                )
            )

            db.coolOffItemDao().update(
                item.copy(status = CoolOffStatus.PURCHASED, resolvedEpochMs = System.currentTimeMillis())
            )

            UndoTicket(
                tokenId = UUID.randomUUID().toString(),
                summaryMessage = "Purchased ${item.itemName} from $accountName",
                action = UndoableAction.ImpulsePurchaseUndo(
                    transactionId = txId,
                    impulseDecisionId = decisionId,
                    accountId = accountId,
                    previousAccountBalanceCents = previousBalance,
                    budgetCategoryId = impulseCat?.id,
                    previousBudgetSpentCents = prevBudgetSpent,
                    coolOffItemId = item.id,
                    previousCoolOffStatus = CoolOffStatus.PENDING
                ),
                createdEpochMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun deleteCoolOffItem(itemId: Long) {
        db.coolOffItemDao().deleteById(itemId)
    }

    suspend fun toggleBillPaid(bill: RecurringBillEntity) {
        db.recurringBillDao().update(bill.copy(isPaidThisCycle = !bill.isPaidThisCycle))
    }

    suspend fun addBill(bill: RecurringBillEntity) {
        db.recurringBillDao().insert(bill)
    }

    suspend fun addDebt(debt: DebtEntity) {
        db.debtDao().insert(debt)
    }

    /**
     * Atomically records a debt payment and returns an [UndoTicket] for 4-second rollback (#6).
     */
    suspend fun logDebtPayment(debtId: Long, fromAccountId: Long, paymentCents: Long): UndoTicket? {
        if (paymentCents <= 0L) return null
        return db.withTransaction {
            val debt = db.debtDao().getById(debtId) ?: return@withTransaction null
            val account = db.accountDao().getById(fromAccountId)

            val prevDebtBalance = debt.balanceCents
            val prevDebtPaidFlag = debt.isPaidThisCycle
            val prevAccountBalance = account?.balanceCents

            val newDebtBalance = (debt.balanceCents - paymentCents).coerceAtLeast(0L)
            db.debtDao().update(
                debt.copy(
                    balanceCents = newDebtBalance,
                    isPaidThisCycle = paymentCents >= debt.minimumPaymentCents || debt.isPaidThisCycle
                )
            )

            if (account != null) {
                db.accountDao().update(
                    account.copy(
                        balanceCents = (account.balanceCents - paymentCents).coerceAtLeast(0L),
                        lastSyncedEpochMs = System.currentTimeMillis()
                    )
                )
            }

            val txId = db.transactionDao().insert(
                TransactionEntity(
                    accountId = fromAccountId,
                    merchant = "Payment: ${debt.name}",
                    category = "Debt Payment",
                    amountCents = paymentCents,
                    type = TransactionType.DEBT_PAYMENT
                )
            )

            UndoTicket(
                tokenId = UUID.randomUUID().toString(),
                summaryMessage = "Debt payment logged for ${debt.name}",
                action = UndoableAction.DebtPaymentUndo(
                    transactionId = txId,
                    debtId = debt.id,
                    previousDebtBalanceCents = prevDebtBalance,
                    previousDebtPaidThisCycle = prevDebtPaidFlag,
                    accountId = account?.id,
                    previousAccountBalanceCents = prevAccountBalance
                ),
                createdEpochMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun replaceBudgets(categories: List<BudgetCategoryEntity>) {
        db.budgetCategoryDao().clearAll()
        db.budgetCategoryDao().insertAll(categories)
    }

    suspend fun importTransactions(transactions: List<TransactionEntity>) {
        if (transactions.isNotEmpty()) {
            db.transactionDao().insertAll(transactions)
        }
    }

    suspend fun updateSettings(transform: (UserFinanceSettings) -> UserFinanceSettings) {
        prefs.updateSettings(transform)
    }

    suspend fun addSavingsGoal(goal: SavingsGoalEntity) {
        db.savingsGoalDao().insert(goal)
    }

    suspend fun toggleSavingsGoalPause(goal: SavingsGoalEntity) {
        db.savingsGoalDao().update(goal.copy(isPaused = !goal.isPaused))
    }

    /**
     * Atomically transfers funds toward a savings goal (rejecting credit-card sources) and
     * returns an [UndoTicket] for 4-second rollback (#6).
     */
    suspend fun contributeToSavingsGoal(goalId: Long, fromAccountId: Long, amountCents: Long): UndoTicket? {
        if (amountCents <= 0L) return null
        return db.withTransaction {
            val goal = db.savingsGoalDao().getById(goalId) ?: return@withTransaction null
            val account = db.accountDao().getById(fromAccountId)
            if (account != null && account.type == AccountType.CREDIT_CARD) {
                return@withTransaction null // Reject cash savings transfer from a credit card
            }

            val prevSaved = goal.currentSavedCents
            val prevCycleContrib = goal.contributedThisCycleCents
            val prevAccountBalance = account?.balanceCents

            db.savingsGoalDao().update(
                goal.copy(
                    currentSavedCents = goal.currentSavedCents + amountCents,
                    contributedThisCycleCents = goal.contributedThisCycleCents + amountCents
                )
            )
            if (account != null) {
                db.accountDao().update(
                    account.copy(
                        balanceCents = (account.balanceCents - amountCents).coerceAtLeast(0L),
                        lastSyncedEpochMs = System.currentTimeMillis()
                    )
                )
            }
            val txId = db.transactionDao().insert(
                TransactionEntity(
                    accountId = fromAccountId,
                    merchant = "Savings Goal: ${goal.name}",
                    category = "Savings Goal",
                    amountCents = amountCents,
                    type = TransactionType.TRANSFER
                )
            )

            UndoTicket(
                tokenId = UUID.randomUUID().toString(),
                summaryMessage = "Contributed to ${goal.name}",
                action = UndoableAction.SavingsContributionUndo(
                    transactionId = txId,
                    goalId = goal.id,
                    previousGoalSavedCents = prevSaved,
                    previousGoalCycleContribCents = prevCycleContrib,
                    accountId = account?.id,
                    previousAccountBalanceCents = prevAccountBalance
                ),
                createdEpochMs = System.currentTimeMillis()
            )
        }
    }

    /**
     * Atomically rolls back a consumed [UndoTicket] inside a SQLCipher transaction (#6).
     * Returns `false` cleanly if any primary referenced record was deleted in the interim.
     */
    suspend fun rollbackUndoTicket(ticket: UndoTicket): Boolean {
        return db.withTransaction {
            when (val action = ticket.action) {
                is UndoableAction.ImpulsePurchaseUndo -> {
                    val account = db.accountDao().getById(action.accountId) ?: return@withTransaction false
                    db.accountDao().update(
                        account.copy(
                            balanceCents = action.previousAccountBalanceCents,
                            lastSyncedEpochMs = System.currentTimeMillis()
                        )
                    )
                    if (action.budgetCategoryId != null && action.previousBudgetSpentCents != null) {
                        db.budgetCategoryDao().getById(action.budgetCategoryId)?.let { cat ->
                            db.budgetCategoryDao().update(cat.copy(spentThisMonthCents = action.previousBudgetSpentCents))
                        }
                    }
                    if (action.coolOffItemId != null && action.previousCoolOffStatus != null) {
                        db.coolOffItemDao().getById(action.coolOffItemId)?.let { item ->
                            db.coolOffItemDao().update(
                                item.copy(status = action.previousCoolOffStatus, resolvedEpochMs = null)
                            )
                        }
                    }
                    db.transactionDao().deleteById(action.transactionId)
                    db.impulseDecisionDao().deleteById(action.impulseDecisionId)
                    true
                }

                is UndoableAction.DebtPaymentUndo -> {
                    val debt = db.debtDao().getById(action.debtId) ?: return@withTransaction false
                    db.debtDao().update(
                        debt.copy(
                            balanceCents = action.previousDebtBalanceCents,
                            isPaidThisCycle = action.previousDebtPaidThisCycle
                        )
                    )
                    if (action.accountId != null && action.previousAccountBalanceCents != null) {
                        val acct = db.accountDao().getById(action.accountId) ?: return@withTransaction false
                        db.accountDao().update(
                            acct.copy(
                                balanceCents = action.previousAccountBalanceCents,
                                lastSyncedEpochMs = System.currentTimeMillis()
                            )
                        )
                    }
                    db.transactionDao().deleteById(action.transactionId)
                    true
                }

                is UndoableAction.SavingsContributionUndo -> {
                    val goal = db.savingsGoalDao().getById(action.goalId) ?: return@withTransaction false
                    db.savingsGoalDao().update(
                        goal.copy(
                            currentSavedCents = action.previousGoalSavedCents,
                            contributedThisCycleCents = action.previousGoalCycleContribCents
                        )
                    )
                    if (action.accountId != null && action.previousAccountBalanceCents != null) {
                        val acct = db.accountDao().getById(action.accountId) ?: return@withTransaction false
                        db.accountDao().update(
                            acct.copy(
                                balanceCents = action.previousAccountBalanceCents,
                                lastSyncedEpochMs = System.currentTimeMillis()
                            )
                        )
                    }
                    db.transactionDao().deleteById(action.transactionId)
                    true
                }
            }
        }
    }

    /**
     * One-Tap Monthly Cycle Reset (#3): atomically unchecks bills/debts and zeroes monthly
     * budget spend & mid-cycle savings goal counters while preserving balances and history.
     */
    suspend fun resetMonthlyCycle(): Boolean {
        return db.withTransaction {
            db.recurringBillDao().resetAllPaidFlags()
            db.debtDao().resetAllPaidFlags()
            db.budgetCategoryDao().resetAllMonthlySpend()
            db.savingsGoalDao().resetAllCycleContributions()
            true
        }
    }

    suspend fun clearAllData() {
        db.withTransaction {
            db.coolOffItemDao().clearAll()
            db.savingsGoalDao().clearAll()
            db.transactionDao().clearAll()
            db.recurringBillDao().clearAll()
            db.debtDao().clearAll()
            db.budgetCategoryDao().clearAll()
            db.impulseDecisionDao().clearAll()
            db.accountDao().clearAll()
        }
    }
}
