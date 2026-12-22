// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.repository

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.DemoDataSeeder
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.PreferencesStore
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.WhimSafeDatabase
import kotlinx.coroutines.flow.Flow

class FinanceRepository(
    private val db: WhimSafeDatabase,
    private val prefs: PreferencesStore
) {
    val accounts: Flow<List<AccountEntity>> = db.accountDao().observeAll()
    val transactions: Flow<List<TransactionEntity>> = db.transactionDao().observeRecent(100)
    val budgets: Flow<List<BudgetCategoryEntity>> = db.budgetCategoryDao().observeAll()
    val bills: Flow<List<RecurringBillEntity>> = db.recurringBillDao().observeAll()
    val debts: Flow<List<DebtEntity>> = db.debtDao().observeAll()
    val savingsGoals: Flow<List<com.whimsafe.app.data.local.SavingsGoalEntity>> = db.savingsGoalDao().observeAll()
    val impulseDecisions: Flow<List<ImpulseDecisionEntity>> = db.impulseDecisionDao().observeRecent()
    val settings: Flow<UserFinanceSettings> = prefs.settingsFlow
    val userProfile: Flow<com.whimsafe.app.data.local.UserProfileEntity?> = db.userProfileDao().observeProfile()

    suspend fun saveUserProfile(profile: com.whimsafe.app.data.local.UserProfileEntity) {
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

    suspend fun recordImpulsePurchase(
        accountId: Long,
        itemName: String,
        amountCents: Long,
        recommendedAccountName: String
    ) {
        val account = db.accountDao().getById(accountId) ?: return
        val updatedBalance = if (account.type == com.whimsafe.app.data.local.AccountType.CREDIT_CARD) {
            account.balanceCents + amountCents
        } else {
            (account.balanceCents - amountCents).coerceAtLeast(0L)
        }
        db.accountDao().update(account.copy(balanceCents = updatedBalance, lastSyncedEpochMs = System.currentTimeMillis()))

        db.transactionDao().insert(
            TransactionEntity(
                accountId = accountId,
                merchant = itemName.ifBlank { "Impulse Purchase" },
                category = "Impulse & Fun",
                amountCents = amountCents,
                type = TransactionType.EXPENSE,
                isFrivolous = true
            )
        )

        val impulseCat = db.budgetCategoryDao().getAllOnce().firstOrNull {
            it.name.contains("Impulse", ignoreCase = true) || it.group == com.whimsafe.app.data.local.BudgetGroup.WANTS
        }
        if (impulseCat != null) {
            db.budgetCategoryDao().update(
                impulseCat.copy(spentThisMonthCents = impulseCat.spentThisMonthCents + amountCents)
            )
        }

        db.impulseDecisionDao().insert(
            ImpulseDecisionEntity(
                itemName = itemName.ifBlank { "Impulse Purchase" },
                amountCents = amountCents,
                skippedAndSaved = false,
                recommendedAccount = recommendedAccountName
            )
        )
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

    suspend fun toggleBillPaid(bill: RecurringBillEntity) {
        db.recurringBillDao().update(bill.copy(isPaidThisCycle = !bill.isPaidThisCycle))
    }

    suspend fun addBill(bill: RecurringBillEntity) {
        db.recurringBillDao().insert(bill)
    }

    suspend fun addDebt(debt: DebtEntity) {
        db.debtDao().insert(debt)
    }

    suspend fun logDebtPayment(debtId: Long, fromAccountId: Long, paymentCents: Long) {
        val debt = db.debtDao().getById(debtId) ?: return
        val account = db.accountDao().getById(fromAccountId)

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

        db.transactionDao().insert(
            TransactionEntity(
                accountId = fromAccountId,
                merchant = "Payment: ${debt.name}",
                category = "Debt Payment",
                amountCents = paymentCents,
                type = TransactionType.DEBT_PAYMENT
            )
        )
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

    suspend fun addSavingsGoal(goal: com.whimsafe.app.data.local.SavingsGoalEntity) {
        db.savingsGoalDao().insert(goal)
    }

    suspend fun toggleSavingsGoalPause(goal: com.whimsafe.app.data.local.SavingsGoalEntity) {
        db.savingsGoalDao().update(goal.copy(isPaused = !goal.isPaused))
    }

    suspend fun contributeToSavingsGoal(goalId: Long, fromAccountId: Long, amountCents: Long) {
        if (amountCents <= 0L) return
        val goal = db.savingsGoalDao().getById(goalId) ?: return
        val account = db.accountDao().getById(fromAccountId)
        if (account != null && account.type == com.whimsafe.app.data.local.AccountType.CREDIT_CARD) {
            return // Reject cash savings transfer from a credit card
        }
        db.savingsGoalDao().update(
            goal.copy(
                currentSavedCents = goal.currentSavedCents + amountCents,
                contributedThisCycleCents = goal.contributedThisCycleCents + amountCents
            )
        )
        if (account != null && account.type != com.whimsafe.app.data.local.AccountType.CREDIT_CARD) {
            db.accountDao().update(
                account.copy(
                    balanceCents = (account.balanceCents - amountCents).coerceAtLeast(0L),
                    lastSyncedEpochMs = System.currentTimeMillis()
                )
            )
        }
        db.transactionDao().insert(
            TransactionEntity(
                accountId = fromAccountId,
                merchant = "Savings Goal: ${goal.name}",
                category = "Savings Goal",
                amountCents = amountCents,
                type = TransactionType.TRANSFER
            )
        )
    }

    suspend fun clearAllData() {
        db.savingsGoalDao().clearAll()
        db.transactionDao().clearAll()
        db.recurringBillDao().clearAll()
        db.debtDao().clearAll()
        db.budgetCategoryDao().clearAll()
        db.impulseDecisionDao().clearAll()
        db.accountDao().clearAll()
    }
}
