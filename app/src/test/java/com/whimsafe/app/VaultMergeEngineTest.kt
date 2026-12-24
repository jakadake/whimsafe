// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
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
import com.whimsafe.app.domain.TransactionReconciler
import com.whimsafe.app.domain.VaultMergeConflictPolicy
import com.whimsafe.app.domain.VaultMergeEngine
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3-Round Verification Suite for [VaultMergeEngine]:
 * - Round 1: Intended Use (multi-device merge, cross-device deduplication, conflict policies, idempotency)
 * - Round 2: Edge Cases (empty vaults, same-day identical txs, same account name across banks, monotonicity)
 * - Round 3: Adversarial Checks (ID collision storm, orphan FKs, duplicate merchant rules, encrypted round-trip)
 */
class VaultMergeEngineTest {

    private val day1Ms = 1_764_547_200_000L // 2025-12-01T00:00:00Z
    private val day2Ms = day1Ms + 86_400_000L

    // =========================================================================
    // ROUND 1 — INTENDED USE
    // =========================================================================

    @Test
    fun intendedUse_multiDeviceDistinctProfilesMergeWithForeignKeyRemapping() {
        val current = VaultSnapshot(
            exportedAtEpochMs = day2Ms,
            accounts = listOf(
                AccountEntity(id = 1, name = "SoFi Checking", institution = "SoFi", type = AccountType.CHECKING, balanceCents = 250_000L, lastSyncedEpochMs = day2Ms)
            ),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Trader Joe's", category = "Groceries", amountCents = 8_500L, type = TransactionType.EXPENSE, epochMs = day2Ms)
            ),
            budgets = listOf(BudgetCategoryEntity(id = 1, name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 50_000L)),
            bills = listOf(RecurringBillEntity(id = 1, name = "Rent", amountCents = 150_000L, dueDayOfMonth = 1, accountId = 1)),
            debts = listOf(DebtEntity(id = 1, name = "Auto Loan", lender = "Credit Union", balanceCents = 900_000L, aprPercent = 5.2, minimumPaymentCents = 30_000L, dueDayOfMonth = 15)),
            savingsGoals = listOf(SavingsGoalEntity(id = 1, name = "Emergency Fund", targetAmountCents = 500_000L, currentSavedCents = 100_000L)),
            coolOffItems = listOf(CoolOffItemEntity(id = 1, itemName = "Mechanical Keyboard", amountCents = 15_000L, recommendedAccountId = 1, createdEpochMs = day2Ms)),
            merchantRules = listOf(MerchantRuleEntity(id = 1, normalizedPattern = "trader joes", displayLabel = "Trader Joe's", category = "Groceries", isFrivolous = false, hitCount = 3, updatedEpochMs = day2Ms)),
            impulseDecisions = listOf(ImpulseDecisionEntity(id = 1, itemName = "Sneakers", amountCents = 12_000L, skippedAndSaved = true, recommendedAccount = "SoFi Checking", epochMs = day2Ms))
        )

        val incoming = VaultSnapshot(
            exportedAtEpochMs = day1Ms,
            accounts = listOf(
                AccountEntity(id = 1, name = "Chase Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 400_000L, lastSyncedEpochMs = day1Ms)
            ),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Fiber Internet", category = "Utilities", amountCents = 7_500L, type = TransactionType.EXPENSE, epochMs = day1Ms)
            ),
            budgets = listOf(BudgetCategoryEntity(id = 1, name = "Dining", group = BudgetGroup.WANTS, monthlyLimitCents = 30_000L)),
            bills = listOf(RecurringBillEntity(id = 1, name = "Fiber Internet", amountCents = 7_500L, dueDayOfMonth = 10, accountId = 1, matchPattern = "fiber internet", exampleTransactionId = 1)),
            debts = listOf(DebtEntity(id = 1, name = "Sapphire Card", lender = "Chase", balanceCents = 240_000L, aprPercent = 22.99, minimumPaymentCents = 7_500L, dueDayOfMonth = 18)),
            savingsGoals = listOf(SavingsGoalEntity(id = 1, name = "Vacation", targetAmountCents = 200_000L, currentSavedCents = 40_000L)),
            coolOffItems = listOf(CoolOffItemEntity(id = 1, itemName = "Headphones", amountCents = 25_000L, recommendedAccountId = 1, createdEpochMs = day1Ms)),
            merchantRules = listOf(MerchantRuleEntity(id = 1, normalizedPattern = "starbucks", displayLabel = "Starbucks", category = "Dining & Coffee", isFrivolous = true, hitCount = 5, updatedEpochMs = day1Ms)),
            impulseDecisions = listOf(ImpulseDecisionEntity(id = 1, itemName = "Watch", amountCents = 30_000L, skippedAndSaved = true, recommendedAccount = "Chase Checking", epochMs = day1Ms))
        )

        val plan = VaultMergeEngine.merge(current, incoming)
        val merged = plan.mergedSnapshot

        assertEquals(2, merged.accounts.size)
        assertEquals(2, merged.transactions.size)
        assertEquals(2, merged.budgets.size)
        assertEquals(2, merged.bills.size)
        assertEquals(2, merged.debts.size)
        assertEquals(2, merged.savingsGoals.size)
        assertEquals(2, merged.coolOffItems.size)
        assertEquals(2, merged.merchantRules.size)
        assertEquals(2, merged.impulseDecisions.size)
        assertEquals(9, plan.totalAdded)

        val chaseAcct = merged.accounts.first { it.name == "Chase Checking" }
        assertNotEquals(1L, chaseAcct.id)
        val fiberTx = merged.transactions.first { it.merchant == "Fiber Internet" }
        assertEquals(chaseAcct.id, fiberTx.accountId)
        val fiberBill = merged.bills.first { it.name == "Fiber Internet" }
        assertEquals(chaseAcct.id, fiberBill.accountId)
        assertEquals(fiberTx.id, fiberBill.exampleTransactionId)
        val headphonesCool = merged.coolOffItems.first { it.itemName == "Headphones" }
        assertEquals(chaseAcct.id, headphonesCool.recommendedAccountId)
    }

    @Test
    fun intendedUse_crossDeviceOverlappingTransactionsDeduplicateEvenWithDifferentAccountIds() {
        val current = VaultSnapshot(
            accounts = listOf(
                AccountEntity(id = 1, name = "SoFi Checking", institution = "SoFi", type = AccountType.CHECKING, balanceCents = 100_000L),
                AccountEntity(id = 2, name = "Chase Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 300_000L)
            ),
            transactions = listOf(
                TransactionEntity(
                    id = 10, accountId = 2, merchant = "SQ *STARBUCKS #104", category = "Dining",
                    amountCents = 650L, type = TransactionType.EXPENSE, epochMs = day1Ms,
                    importFingerprint = TransactionReconciler.computeImportFingerprint(2L, day1Ms, "SQ *STARBUCKS #104", 650L, TransactionType.EXPENSE, 0)
                )
            )
        )
        // On the backup device, Chase Checking had id = 1, so its stored fingerprint differs!
        val incoming = VaultSnapshot(
            accounts = listOf(
                AccountEntity(id = 1, name = "Chase Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 300_000L)
            ),
            transactions = listOf(
                TransactionEntity(
                    id = 5, accountId = 1, merchant = "Starbucks", category = "Dining",
                    amountCents = 650L, type = TransactionType.EXPENSE, epochMs = day1Ms,
                    importFingerprint = TransactionReconciler.computeImportFingerprint(1L, day1Ms, "Starbucks", 650L, TransactionType.EXPENSE, 0)
                ),
                TransactionEntity(
                    id = 6, accountId = 1, merchant = "Amazon", category = "Shopping",
                    amountCents = 4_200L, type = TransactionType.EXPENSE, epochMs = day1Ms,
                    importFingerprint = TransactionReconciler.computeImportFingerprint(1L, day1Ms, "Amazon", 4_200L, TransactionType.EXPENSE, 0)
                )
            )
        )

        val plan = VaultMergeEngine.merge(current, incoming)
        assertEquals(2, plan.mergedSnapshot.transactions.size)
        assertEquals(1, plan.transactionsStats.duplicatesSkipped)
        assertEquals(1, plan.transactionsStats.added)
        val amazonTx = plan.mergedSnapshot.transactions.first { it.merchant == "Amazon" }
        assertEquals(2L, amazonTx.accountId)
        // Recomputed fingerprint matches remapped accountId=2 so future CSV imports deduplicate
        val expectedFp = TransactionReconciler.computeImportFingerprint(2L, day1Ms, "Amazon", 4_200L, TransactionType.EXPENSE, 0)
        assertEquals(expectedFp, amazonTx.importFingerprint)
    }

    @Test
    fun intendedUse_preferNewerOrLocalVsPreferBackupConflictPolicies() {
        val current = VaultSnapshot(
            accounts = listOf(
                AccountEntity(id = 1, name = "Primary Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 410_000L, lastSyncedEpochMs = day2Ms)
            ),
            debts = listOf(
                DebtEntity(id = 1, name = "Sapphire", lender = "Chase", balanceCents = 232_500L, aprPercent = 22.99, minimumPaymentCents = 7_500L, dueDayOfMonth = 18)
            ),
            merchantRules = listOf(
                MerchantRuleEntity(id = 1, normalizedPattern = "target", displayLabel = "Target", category = "Groceries", isFrivolous = false, hitCount = 2, updatedEpochMs = day1Ms)
            ),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 600_000L, safetyCushionCents = 30_000L)
        )
        val incoming = VaultSnapshot(
            accounts = listOf(
                AccountEntity(id = 1, name = "Primary Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 320_000L, lastSyncedEpochMs = day1Ms)
            ),
            debts = listOf(
                DebtEntity(id = 1, name = "Sapphire", lender = "Chase", balanceCents = 240_000L, aprPercent = 22.99, minimumPaymentCents = 7_500L, dueDayOfMonth = 18)
            ),
            merchantRules = listOf(
                MerchantRuleEntity(id = 1, normalizedPattern = "target", displayLabel = "Target", category = "General Shopping", isFrivolous = true, hitCount = 6, updatedEpochMs = day2Ms)
            ),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 500_000L, safetyCushionCents = 20_000L)
        )

        val localPlan = VaultMergeEngine.merge(current, incoming, VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        assertEquals(410_000L, localPlan.mergedSnapshot.accounts.single().balanceCents) // current is newer
        assertEquals(232_500L, localPlan.mergedSnapshot.debts.single().balanceCents)    // current preserved
        assertEquals("General Shopping", localPlan.mergedSnapshot.merchantRules.single().category) // incoming rule had newer updatedEpochMs
        assertEquals(6, localPlan.mergedSnapshot.merchantRules.single().hitCount)
        assertEquals(600_000L, localPlan.mergedSnapshot.settings.monthlyNetIncomeCents)
        assertTrue(localPlan.conflictHighlights.isNotEmpty())

        val backupPlan = VaultMergeEngine.merge(current, incoming, VaultMergeConflictPolicy.PREFER_BACKUP)
        assertEquals(320_000L, backupPlan.mergedSnapshot.accounts.single().balanceCents)
        assertEquals(240_000L, backupPlan.mergedSnapshot.debts.single().balanceCents)
        assertEquals(500_000L, backupPlan.mergedSnapshot.settings.monthlyNetIncomeCents)
    }

    @Test
    fun intendedUse_mergingSameBackupTwiceIsStrictlyIdempotent() {
        val current = VaultSnapshot(
            exportedAtEpochMs = day2Ms,
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 300_000L, lastSyncedEpochMs = day2Ms)),
            transactions = listOf(TransactionEntity(id = 1, accountId = 1, merchant = "Coffee", category = "Dining", amountCents = 550L, type = TransactionType.EXPENSE, epochMs = day1Ms)),
            merchantRules = listOf(MerchantRuleEntity(id = 1, normalizedPattern = "coffee", displayLabel = "Coffee", category = "Dining", isFrivolous = true, hitCount = 4, updatedEpochMs = day1Ms))
        )
        val incoming = VaultSnapshot(
            exportedAtEpochMs = day1Ms,
            accounts = listOf(AccountEntity(id = 1, name = "Savings", institution = "Ally", type = AccountType.SAVINGS, balanceCents = 150_000L, lastSyncedEpochMs = day1Ms)),
            transactions = listOf(TransactionEntity(id = 1, accountId = 1, merchant = "Transfer", category = "Savings", amountCents = 10_000L, type = TransactionType.TRANSFER, epochMs = day1Ms)),
            merchantRules = listOf(MerchantRuleEntity(id = 1, normalizedPattern = "coffee", displayLabel = "Coffee", category = "Dining", isFrivolous = true, hitCount = 4, updatedEpochMs = day1Ms))
        )

        val first = VaultMergeEngine.merge(current, incoming)
        val firstHash = VaultChecksumService.computeCanonicalProof(first.mergedSnapshot).vaultSha256Hex

        val second = VaultMergeEngine.merge(first.mergedSnapshot, incoming)
        val secondHash = VaultChecksumService.computeCanonicalProof(second.mergedSnapshot).vaultSha256Hex

        assertEquals(0, second.totalAdded)
        assertEquals(0, second.totalMerged)
        assertEquals(firstHash, secondHash)
        assertEquals(first.mergedSnapshot.totalRecordCount, second.mergedSnapshot.totalRecordCount)
    }

    // =========================================================================
    // ROUND 2 — EDGE CASES
    // =========================================================================

    @Test
    fun edgeCase_mergingIntoEmptyLocalVaultAdoptsAllRecordsAndSettings() {
        val empty = VaultSnapshot()
        val incoming = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Bank", type = AccountType.CHECKING, balanceCents = 123_456L)),
            settings = UserFinanceSettings(
                monthlyNetIncomeCents = 750_000L,
                paydayScheduleType = PaydayScheduleType.BIWEEKLY,
                paydayAnchorDateIso = "2026-12-18"
            )
        )
        val plan = VaultMergeEngine.merge(empty, incoming)
        assertEquals(1, plan.mergedSnapshot.accounts.size)
        assertEquals(750_000L, plan.mergedSnapshot.settings.monthlyNetIncomeCents)
        assertEquals(PaydayScheduleType.BIWEEKLY, plan.mergedSnapshot.settings.paydayScheduleType)
    }

    @Test
    fun edgeCase_mergingEmptyBackupPreservesLocalVaultUntouched() {
        val current = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Bank", type = AccountType.CHECKING, balanceCents = 200_000L)),
            settings = UserFinanceSettings(monthlyNetIncomeCents = 550_000L)
        )
        val plan = VaultMergeEngine.merge(current, VaultSnapshot())
        assertEquals(0, plan.totalAdded)
        assertEquals(0, plan.totalMerged)
        assertEquals(1, plan.mergedSnapshot.accounts.size)
        assertEquals(550_000L, plan.mergedSnapshot.settings.monthlyNetIncomeCents)
    }

    @Test
    fun edgeCase_sameDayIdenticalTransactionsPreservedByMultisetCount() {
        val current = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 100_000L)),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Starbucks", category = "Dining", amountCents = 550L, type = TransactionType.EXPENSE, epochMs = day1Ms)
            )
        )
        val incoming = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 100_000L)),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Starbucks", category = "Dining", amountCents = 550L, type = TransactionType.EXPENSE, epochMs = day1Ms),
                TransactionEntity(id = 2, accountId = 1, merchant = "Starbucks", category = "Dining", amountCents = 550L, type = TransactionType.EXPENSE, epochMs = day1Ms + 3_600_000L)
            )
        )
        val plan = VaultMergeEngine.merge(current, incoming)
        assertEquals(2, plan.mergedSnapshot.transactions.size)
        assertEquals(1, plan.transactionsStats.duplicatesSkipped)
        assertEquals(1, plan.transactionsStats.added)
    }

    @Test
    fun edgeCase_sameAccountNameAtDifferentInstitutionsRemainDistinct() {
        val current = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 100_000L))
        )
        val incoming = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "SoFi", type = AccountType.CHECKING, balanceCents = 250_000L))
        )
        val plan = VaultMergeEngine.merge(current, incoming)
        assertEquals(2, plan.mergedSnapshot.accounts.size)
        assertEquals(1, plan.accountsStats.added)
    }

    @Test
    fun edgeCase_coolOffMonotonicityAndBillAutoMatchPreservationAndWhimUpgrade() {
        val current = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 200_000L)),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Cafe", category = "Impulse & Fun", amountCents = 1_500L, type = TransactionType.EXPENSE, epochMs = day1Ms, source = TransactionSource.MANUAL_WHIM, isReconciled = false)
            ),
            bills = listOf(
                RecurringBillEntity(id = 1, name = "Internet", amountCents = 8_000L, dueDayOfMonth = 15, accountId = 1, matchPattern = "")
            ),
            coolOffItems = listOf(
                CoolOffItemEntity(id = 1, itemName = "Drone", amountCents = 40_000L, createdEpochMs = day1Ms, status = CoolOffStatus.PENDING)
            )
        )
        val incoming = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Checking", institution = "Chase", type = AccountType.CHECKING, balanceCents = 200_000L)),
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 1, merchant = "Cafe", category = "Impulse & Fun", amountCents = 1_500L, type = TransactionType.EXPENSE, epochMs = day1Ms, source = TransactionSource.RECONCILED_WHIM, isReconciled = true, originalWhimAmountCents = 1_500L)
            ),
            bills = listOf(
                RecurringBillEntity(id = 1, name = "Internet", amountCents = 8_000L, dueDayOfMonth = 15, accountId = 1, matchPattern = "fiber net", amountTolerancePercent = 20)
            ),
            coolOffItems = listOf(
                CoolOffItemEntity(id = 1, itemName = "Drone", amountCents = 40_000L, createdEpochMs = day1Ms, status = CoolOffStatus.SKIPPED, resolvedEpochMs = day2Ms)
            )
        )

        val plan = VaultMergeEngine.merge(current, incoming, VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        assertTrue(plan.mergedSnapshot.transactions.single().isReconciled)
        assertEquals(TransactionSource.RECONCILED_WHIM, plan.mergedSnapshot.transactions.single().source)
        assertEquals("fiber net", plan.mergedSnapshot.bills.single().matchPattern)
        assertEquals(CoolOffStatus.SKIPPED, plan.mergedSnapshot.coolOffItems.single().status)
    }

    // =========================================================================
    // ROUND 3 — ADVERSARIAL CHECKS
    // =========================================================================

    @Test
    fun adversarial_orphanForeignKeysAndDuplicateMerchantRuleVariantsDoNotCrashOrViolateUnique() {
        val current = VaultSnapshot(
            accounts = listOf(AccountEntity(id = 1, name = "Primary", institution = "BankA", type = AccountType.CHECKING, balanceCents = 50_000L)),
            merchantRules = listOf(
                MerchantRuleEntity(id = 1, normalizedPattern = "SQ *CORNER CAFE #10", displayLabel = "Corner Cafe", category = "Dining", isFrivolous = true, hitCount = 2, updatedEpochMs = day1Ms)
            )
        )
        val incoming = VaultSnapshot(
            accounts = emptyList(),
            // Orphan accountId=999 and exampleTransactionId=888
            transactions = listOf(
                TransactionEntity(id = 1, accountId = 999L, merchant = "Orphan Spend", category = "Misc", amountCents = 1_200L, type = TransactionType.EXPENSE, epochMs = day1Ms)
            ),
            bills = listOf(
                RecurringBillEntity(id = 1, name = "Orphan Bill", amountCents = 5_000L, dueDayOfMonth = 5, accountId = 999L, exampleTransactionId = 888L)
            ),
            coolOffItems = listOf(
                CoolOffItemEntity(id = 1, itemName = "Orphan CoolOff", amountCents = 9_000L, recommendedAccountId = 999L, createdEpochMs = day1Ms)
            ),
            merchantRules = listOf(
                MerchantRuleEntity(id = 1, normalizedPattern = "corner cafe", displayLabel = "Corner Cafe", category = "Coffee", isFrivolous = true, hitCount = 5, updatedEpochMs = day2Ms),
                MerchantRuleEntity(id = 2, normalizedPattern = "  CORNER   CAFE  ", displayLabel = "Corner Cafe 2", category = "Coffee", isFrivolous = true, hitCount = 3, updatedEpochMs = day1Ms)
            )
        )

        val plan = VaultMergeEngine.merge(current, incoming)
        val merged = plan.mergedSnapshot

        // Orphan FKs remapped safely to existing checking account 1 (or null for missing exampleTx)
        assertEquals(1L, merged.transactions.single().accountId)
        assertEquals(1L, merged.bills.single().accountId)
        assertEquals(null, merged.bills.single().exampleTransactionId)
        assertEquals(null, merged.coolOffItems.single().recommendedAccountId)

        // All duplicate normalizedPattern variants collapsed into 1 unique SQLite-safe row
        assertEquals(1, merged.merchantRules.size)
        assertEquals("corner cafe", merged.merchantRules.single().normalizedPattern)
        assertEquals(5, merged.merchantRules.single().hitCount)
    }

    @Test
    fun adversarial_fullEncryptedContainerRoundTripIntoIntelligentMerge() {
        val backupPass = "Backup!Merge#2026".toCharArray()
        val deviceASnapshot = VaultSnapshot(
            exportedAtEpochMs = day1Ms,
            accounts = listOf(AccountEntity(id = 1, name = "Old Checking", institution = "BankA", type = AccountType.CHECKING, balanceCents = 180_000L, lastSyncedEpochMs = day1Ms)),
            debts = listOf(DebtEntity(id = 1, name = "Old Card", lender = "BankA", balanceCents = 95_000L, aprPercent = 19.9, minimumPaymentCents = 3_500L, dueDayOfMonth = 12))
        )
        val encrypted = VaultBackupCrypto.encryptSnapshot(deviceASnapshot, backupPass.copyOf())
        val decrypted = VaultBackupCrypto.decryptSnapshot(encrypted, backupPass.copyOf())

        val deviceBCurrent = VaultSnapshot(
            exportedAtEpochMs = day2Ms,
            accounts = listOf(AccountEntity(id = 1, name = "New Pixel Checking", institution = "BankB", type = AccountType.CHECKING, balanceCents = 310_000L, lastSyncedEpochMs = day2Ms))
        )

        val plan = VaultMergeEngine.merge(deviceBCurrent, decrypted)
        assertEquals(2, plan.mergedSnapshot.accounts.size)
        assertEquals(1, plan.mergedSnapshot.debts.size)
        assertEquals(2, plan.totalAdded)
        val proof = VaultChecksumService.computeCanonicalProof(plan.mergedSnapshot)
        assertEquals(64, proof.vaultSha256Hex.length)
        assertEquals(3, proof.totalRecordCount)
    }
}
