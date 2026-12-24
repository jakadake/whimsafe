// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun fromAccountType(value: AccountType): String = value.name
    @TypeConverter fun toAccountType(value: String): AccountType = AccountType.valueOf(value)

    @TypeConverter fun fromBudgetGroup(value: BudgetGroup): String = value.name
    @TypeConverter fun toBudgetGroup(value: String): BudgetGroup = BudgetGroup.valueOf(value)

    @TypeConverter fun fromTransactionType(value: TransactionType): String = value.name
    @TypeConverter fun toTransactionType(value: String): TransactionType = TransactionType.valueOf(value)

    @TypeConverter fun fromCoolOffStatus(value: CoolOffStatus): String = value.name

    /** Safe enum deserialization so corrupted or future status values fail-safe to PENDING. */
    @TypeConverter
    fun toCoolOffStatus(value: String): CoolOffStatus =
        runCatching { CoolOffStatus.valueOf(value) }.getOrDefault(CoolOffStatus.PENDING)

    @TypeConverter fun fromTransactionSource(value: TransactionSource): String = value.name

    /** Safe enum deserialization so corrupted or future transaction source values fail-safe to MANUAL_WHIM. */
    @TypeConverter
    fun toTransactionSource(value: String): TransactionSource =
        runCatching { TransactionSource.valueOf(value) }.getOrDefault(TransactionSource.MANUAL_WHIM)
}

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        BudgetCategoryEntity::class,
        RecurringBillEntity::class,
        DebtEntity::class,
        ImpulseDecisionEntity::class,
        UserProfileEntity::class,
        SavingsGoalEntity::class,
        CoolOffItemEntity::class,
        MerchantRuleEntity::class
    ],
    version = 5,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class WhimSafeDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetCategoryDao(): BudgetCategoryDao
    abstract fun recurringBillDao(): RecurringBillDao
    abstract fun debtDao(): DebtDao
    abstract fun impulseDecisionDao(): ImpulseDecisionDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun savingsGoalDao(): SavingsGoalDao
    abstract fun coolOffItemDao(): CoolOffItemDao
    abstract fun merchantRuleDao(): MerchantRuleDao

    companion object {
        @Volatile private var INSTANCE: WhimSafeDatabase? = null

        fun getInstance(context: Context): WhimSafeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildEncryptedDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `user_profile` (" +
                        "`id` INTEGER NOT NULL, `userId` TEXT NOT NULL, `fullName` TEXT NOT NULL, " +
                        "`usernameOrEmail` TEXT NOT NULL, `dateOfBirthIso` TEXT NOT NULL, " +
                        "`streetAddress` TEXT NOT NULL, `city` TEXT NOT NULL, `stateRegion` TEXT NOT NULL, " +
                        "`postalCode` TEXT NOT NULL, `country` TEXT NOT NULL, `photoLocalPath` TEXT, " +
                        "`setupCompleted` INTEGER NOT NULL, `updatedEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `savings_goals` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`targetAmountCents` INTEGER NOT NULL, `currentSavedCents` INTEGER NOT NULL, " +
                        "`monthlyContributionCents` INTEGER NOT NULL, `contributedThisCycleCents` INTEGER NOT NULL DEFAULT 0, `isPaused` INTEGER NOT NULL, " +
                        "`deductFromWhimBalance` INTEGER NOT NULL, `targetDateIso` TEXT)"
                )
            }
        }

        /**
         * Explicit non-destructive Room migration v3 -> v4 (Phase 2 Milestone 1).
         * Adds the `cool_off_items` table for the 24-Hour Cool-Off Wishlist (#2).
         * Column types and nullability match [CoolOffItemEntity] 1:1.
         */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cool_off_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`itemName` TEXT NOT NULL, " +
                        "`amountCents` INTEGER NOT NULL, " +
                        "`recommendedAccountId` INTEGER, " +
                        "`recommendedAccountName` TEXT NOT NULL, " +
                        "`createdEpochMs` INTEGER NOT NULL, " +
                        "`expiresEpochMs` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`resolvedEpochMs` INTEGER)"
                )
            }
        }

        /**
         * Explicit non-destructive Room migration v4 -> v5 (Phase 2 Milestone 2).
         * - Extends `transactions` with reconciliation & deduplication columns (#9).
         * - Extends `recurring_bills` with smart auto-matching columns (#10).
         * - Creates `merchant_rules` with unique `normalizedPattern` index (#19).
         */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'MANUAL_WHIM'")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `isReconciled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `originalWhimAmountCents` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `importFingerprint` TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `matchPattern` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `amountTolerancePercent` INTEGER NOT NULL DEFAULT 15")
                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `exampleTransactionId` INTEGER")
                db.execSQL("ALTER TABLE `recurring_bills` ADD COLUMN `lastAutoMatchedEpochMs` INTEGER")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `merchant_rules` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`normalizedPattern` TEXT NOT NULL, " +
                        "`displayLabel` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`isFrivolous` INTEGER NOT NULL, " +
                        "`hitCount` INTEGER NOT NULL DEFAULT 0, " +
                        "`updatedEpochMs` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_merchant_rules_normalizedPattern` " +
                        "ON `merchant_rules` (`normalizedPattern`)"
                )
            }
        }

        private fun buildEncryptedDatabase(appContext: Context): WhimSafeDatabase {
            appContext.deleteDatabase("whimsafe.db") // Remove any legacy unencrypted DB
            System.loadLibrary("sqlcipher")
            val vault = com.whimsafe.app.security.KeystoreVault(appContext)
            val passphrase = vault.getOrCreateDatabasePassphrase()
            // Pass an independent copy because SupportOpenHelperFactory opens SQLCipher lazily on first query
            // (and clears its own copy internally via clearPassphrase=true), while we immediately zero our local buffer.
            val factory = net.zetetic.database.sqlcipher.SupportOpenHelperFactory(passphrase.copyOf())
            return try {
                Room.databaseBuilder(
                    appContext,
                    WhimSafeDatabase::class.java,
                    "whimsafe_encrypted.db"
                )
                    .openHelperFactory(factory)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            super.onOpen(db)
                            // Overwrite freed pages with zeroes so deleted records are unrecoverable.
                            // SQLCipher 4.20.0 returns a cursor row for PRAGMA secure_delete, so use query().use instead of execSQL().
                            db.query("PRAGMA secure_delete = ON;").use { it.moveToFirst() }
                        }
                    })
                    .build()
            } finally {
                // Zero our local plaintext key copy immediately
                java.util.Arrays.fill(passphrase, 0.toByte())
            }
        }
    }
}

object DemoDataSeeder {
    suspend fun seedIfEmpty(db: WhimSafeDatabase) {
        if (db.accountDao().getAllOnce().isNotEmpty()) return

        val mainCheckingId = db.accountDao().insert(
            AccountEntity(
                name = "Everyday Checking",
                institution = "Chase",
                type = AccountType.CHECKING,
                balanceCents = 248_500L, // $2,485.00
                reservedCents = 20_000L, // $200 min buffer
                includeInWhimBalance = true
            )
        )
        val billsCheckingId = db.accountDao().insert(
            AccountEntity(
                name = "Bills & Rent Checking",
                institution = "Ally Bank",
                type = AccountType.CHECKING,
                balanceCents = 175_000L, // $1,750.00
                reservedCents = 0L,
                includeInWhimBalance = true
            )
        )
        db.accountDao().insert(
            AccountEntity(
                name = "Emergency HYSA",
                institution = "Marcus",
                type = AccountType.SAVINGS,
                balanceCents = 640_000L, // $6,400.00
                reservedCents = 640_000L, // Protected emergency fund
                includeInWhimBalance = false
            )
        )
        val cardId = db.accountDao().insert(
            AccountEntity(
                name = "Sapphire Rewards",
                institution = "Chase",
                type = AccountType.CREDIT_CARD,
                balanceCents = 112_400L, // $1,124.00 balance
                creditLimitCents = 800_000L,
                includeInWhimBalance = false
            )
        )

        db.recurringBillDao().insertAll(
            listOf(
                RecurringBillEntity(name = "Apartment Rent", amountCents = 145_000L, dueDayOfMonth = 1, accountId = billsCheckingId, isPaidThisCycle = false),
                RecurringBillEntity(name = "Electric & Gas", amountCents = 11_800L, dueDayOfMonth = 14, accountId = billsCheckingId, isPaidThisCycle = false),
                RecurringBillEntity(name = "Fiber Internet", amountCents = 6_500L, dueDayOfMonth = 18, accountId = mainCheckingId, isPaidThisCycle = false),
                RecurringBillEntity(name = "Car Insurance", amountCents = 13_400L, dueDayOfMonth = 22, accountId = billsCheckingId, isPaidThisCycle = false),
                RecurringBillEntity(name = "Streaming Bundle", amountCents = 2_499L, dueDayOfMonth = 25, accountId = cardId, isPaidThisCycle = true)
            )
        )

        db.debtDao().insertAll(
            listOf(
                DebtEntity(name = "Sapphire Rewards", lender = "Chase", balanceCents = 112_400L, aprPercent = 24.99, minimumPaymentCents = 4_500L, dueDayOfMonth = 19),
                DebtEntity(name = "Store Credit Card", lender = "Target RedCard", balanceCents = 48_500L, aprPercent = 28.99, minimumPaymentCents = 3_000L, dueDayOfMonth = 15),
                DebtEntity(name = "Auto Loan", lender = "Capital One", balanceCents = 945_000L, aprPercent = 6.49, minimumPaymentCents = 31_500L, dueDayOfMonth = 12),
                DebtEntity(name = "Federal Student Loan", lender = "Nelnet", balanceCents = 1_420_000L, aprPercent = 4.99, minimumPaymentCents = 16_500L, dueDayOfMonth = 27)
            )
        )

        db.savingsGoalDao().insertAll(
            listOf(
                SavingsGoalEntity(name = "Emergency Fund Top-Up", targetAmountCents = 1_000_000L, currentSavedCents = 640_000L, monthlyContributionCents = 25_000L),
                SavingsGoalEntity(name = "Japan Trip Fund", targetAmountCents = 350_000L, currentSavedCents = 110_000L, monthlyContributionCents = 15_000L)
            )
        )

        db.budgetCategoryDao().insertAll(
            listOf(
                BudgetCategoryEntity(name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 45_000L, spentThisMonthCents = 21_400L),
                BudgetCategoryEntity(name = "Gas & Transit", group = BudgetGroup.NEEDS, monthlyLimitCents = 16_000L, spentThisMonthCents = 7_800L),
                BudgetCategoryEntity(name = "Dining & Coffee", group = BudgetGroup.WANTS, monthlyLimitCents = 22_000L, spentThisMonthCents = 14_650L),
                BudgetCategoryEntity(name = "Impulse & Fun", group = BudgetGroup.WANTS, monthlyLimitCents = 25_000L, spentThisMonthCents = 8_900L),
                BudgetCategoryEntity(name = "Emergency Savings", group = BudgetGroup.SAVINGS, monthlyLimitCents = 35_000L, spentThisMonthCents = 20_000L),
                BudgetCategoryEntity(name = "Extra Debt Paydown", group = BudgetGroup.DEBT, monthlyLimitCents = 25_000L, spentThisMonthCents = 10_000L)
            )
        )

        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        db.transactionDao().insertAll(
            listOf(
                TransactionEntity(accountId = mainCheckingId, merchant = "Direct Deposit Payroll", category = "Income", amountCents = 245_000L, type = TransactionType.INCOME, epochMs = now - 5 * dayMs),
                TransactionEntity(accountId = mainCheckingId, merchant = "Trader Joe's", category = "Groceries", amountCents = 8_420L, type = TransactionType.EXPENSE, epochMs = now - 4 * dayMs),
                TransactionEntity(accountId = cardId, merchant = "Starbucks", category = "Dining & Coffee", amountCents = 745L, type = TransactionType.EXPENSE, isFrivolous = true, epochMs = now - 3 * dayMs),
                TransactionEntity(accountId = cardId, merchant = "Amazon Marketplace", category = "Impulse & Fun", amountCents = 5_499L, type = TransactionType.EXPENSE, isFrivolous = true, note = "Desk LED strip", epochMs = now - 2 * dayMs),
                TransactionEntity(accountId = mainCheckingId, merchant = "DoorDash", category = "Dining & Coffee", amountCents = 3_680L, type = TransactionType.EXPENSE, isFrivolous = true, epochMs = now - 1 * dayMs),
                TransactionEntity(accountId = mainCheckingId, merchant = "Shell Gas Station", category = "Gas & Transit", amountCents = 4_850L, type = TransactionType.EXPENSE, epochMs = now - 1 * dayMs)
            )
        )
    }
}
