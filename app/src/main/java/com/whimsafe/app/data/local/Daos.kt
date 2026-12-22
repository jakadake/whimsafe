// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY type ASC, name ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun getAllOnce(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Update
    suspend fun update(account: AccountEntity)

    @Delete
    suspend fun delete(account: AccountEntity)

    @Query("DELETE FROM accounts")
    suspend fun clearAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY epochMs DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY epochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY epochMs DESC")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tx: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(txs: List<TransactionEntity>)

    @Update
    suspend fun update(tx: TransactionEntity)

    /** Removes a single transaction by primary key — used exclusively by atomic Undo rollback (#6). */
    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun clearAll()
}

@Dao
interface BudgetCategoryDao {
    @Query("SELECT * FROM budget_categories ORDER BY `group` ASC, name ASC")
    fun observeAll(): Flow<List<BudgetCategoryEntity>>

    @Query("SELECT * FROM budget_categories")
    suspend fun getAllOnce(): List<BudgetCategoryEntity>

    @Query("SELECT * FROM budget_categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BudgetCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: BudgetCategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<BudgetCategoryEntity>)

    @Update
    suspend fun update(category: BudgetCategoryEntity)

    /** Resets monthly spent counters to $0.00 during One-Tap Monthly Cycle Reset (#3). */
    @Query("UPDATE budget_categories SET spentThisMonthCents = 0")
    suspend fun resetAllMonthlySpend()

    @Query("DELETE FROM budget_categories")
    suspend fun clearAll()
}

@Dao
interface RecurringBillDao {
    @Query("SELECT * FROM recurring_bills ORDER BY dueDayOfMonth ASC")
    fun observeAll(): Flow<List<RecurringBillEntity>>

    @Query("SELECT * FROM recurring_bills ORDER BY dueDayOfMonth ASC")
    suspend fun getAllOnce(): List<RecurringBillEntity>

    @Query("SELECT * FROM recurring_bills WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RecurringBillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bill: RecurringBillEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(bills: List<RecurringBillEntity>)

    @Update
    suspend fun update(bill: RecurringBillEntity)

    /** Unmarks all recurring bills as unpaid at the start of a new billing cycle (#3). */
    @Query("UPDATE recurring_bills SET isPaidThisCycle = 0")
    suspend fun resetAllPaidFlags()

    @Delete
    suspend fun delete(bill: RecurringBillEntity)

    @Query("DELETE FROM recurring_bills")
    suspend fun clearAll()
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts ORDER BY aprPercent DESC")
    fun observeAll(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY aprPercent DESC")
    suspend fun getAllOnce(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DebtEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(debt: DebtEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(debts: List<DebtEntity>)

    @Update
    suspend fun update(debt: DebtEntity)

    /** Unmarks minimum-payment paid flags at the start of a new monthly cycle (#3). */
    @Query("UPDATE debts SET isPaidThisCycle = 0")
    suspend fun resetAllPaidFlags()

    @Delete
    suspend fun delete(debt: DebtEntity)

    @Query("DELETE FROM debts")
    suspend fun clearAll()
}

@Dao
interface ImpulseDecisionDao {
    @Query("SELECT * FROM impulse_decisions ORDER BY epochMs DESC LIMIT 30")
    fun observeRecent(): Flow<List<ImpulseDecisionEntity>>

    @Query("SELECT * FROM impulse_decisions ORDER BY epochMs DESC")
    suspend fun getAllOnce(): List<ImpulseDecisionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(decision: ImpulseDecisionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(decisions: List<ImpulseDecisionEntity>)

    /** Removes a single impulse decision row — used by atomic Undo rollback (#6). */
    @Query("DELETE FROM impulse_decisions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM impulse_decisions")
    suspend fun clearAll()
}


@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    suspend fun getProfileOnce(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: UserProfileEntity)

    @Query("DELETE FROM user_profile")
    suspend fun clearAll()
}


@Dao
interface SavingsGoalDao {
    @Query("SELECT * FROM savings_goals ORDER BY isPaused ASC, name ASC")
    fun observeAll(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals ORDER BY isPaused ASC, name ASC")
    suspend fun getAllOnce(): List<SavingsGoalEntity>

    @Query("SELECT * FROM savings_goals WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavingsGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(goal: SavingsGoalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(goals: List<SavingsGoalEntity>)

    @Update
    suspend fun update(goal: SavingsGoalEntity)

    /** Resets mid-cycle contribution counters while preserving cumulative `currentSavedCents` (#3). */
    @Query("UPDATE savings_goals SET contributedThisCycleCents = 0")
    suspend fun resetAllCycleContributions()

    @Delete
    suspend fun delete(goal: SavingsGoalEntity)

    @Query("DELETE FROM savings_goals")
    suspend fun clearAll()
}

/**
 * DAO for the 24-Hour Cool-Off Wishlist (`cool_off_items` table, added in DB schema v4).
 * Only [CoolOffStatus.PENDING] rows are surfaced in the Home wishlist card; resolved rows remain
 * in encrypted local history for future behavioral insights.
 */
@Dao
interface CoolOffItemDao {
    @Query("SELECT * FROM cool_off_items WHERE status = 'PENDING' ORDER BY expiresEpochMs ASC")
    fun observePending(): Flow<List<CoolOffItemEntity>>

    @Query("SELECT * FROM cool_off_items ORDER BY createdEpochMs DESC")
    fun observeAll(): Flow<List<CoolOffItemEntity>>

    @Query("SELECT * FROM cool_off_items ORDER BY createdEpochMs DESC")
    suspend fun getAllOnce(): List<CoolOffItemEntity>

    @Query("SELECT * FROM cool_off_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CoolOffItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CoolOffItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CoolOffItemEntity>)

    @Update
    suspend fun update(item: CoolOffItemEntity)

    @Query("DELETE FROM cool_off_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM cool_off_items")
    suspend fun clearAll()
}

/**
 * DAO for the On-Device Merchant Learning Dictionary (`merchant_rules` table, added in DB schema v5).
 * Rules are ordered by usage frequency (`hitCount DESC`) so the user's most-used overrides surface first.
 */
@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules ORDER BY hitCount DESC, displayLabel ASC")
    fun observeAll(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rules")
    suspend fun getAllOnce(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules WHERE normalizedPattern = :pattern LIMIT 1")
    suspend fun getByPattern(pattern: String): MerchantRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: MerchantRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<MerchantRuleEntity>)

    @Query("UPDATE merchant_rules SET hitCount = hitCount + 1, updatedEpochMs = :nowMs WHERE id = :id")
    suspend fun incrementHitCount(id: Long, nowMs: Long)

    @Query("DELETE FROM merchant_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM merchant_rules")
    suspend fun clearAll()
}
