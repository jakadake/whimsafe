// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec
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
import com.whimsafe.app.data.remote.AuthSession
import com.whimsafe.app.data.remote.ZeroDataAuthChecksumStub
import com.whimsafe.app.domain.SyntheticPersonaFactory
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.security.ChecksumVerificationStatus
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milestone 4 — Round 1 (Intended Use) JUnit 4 suite covering:
 * - #16 Encrypted Offline `.whimsafe` Vault Backup & Restore (`VaultSnapshotCodec`, `VaultBackupCrypto`)
 * - #18 Synthetic Alpha Stress-Test Personas (`SyntheticPersonaFactory`)
 * - #21 Zero-Data Auth & Vault-Checksum Integrity Engine (`VaultChecksumService`, `ZeroDataAuthChecksumStub`)
 */
class Milestone4IntendedUseTest {

    private fun sampleSnapshot(): VaultSnapshot = VaultSnapshot(
        schemaVersion = VaultSnapshot.CURRENT_SCHEMA_VERSION,
        exportedAtEpochMs = 1_765_000_000_000L,
        accounts = listOf(
            AccountEntity(1L, "Main Checking", "Local CU", AccountType.CHECKING, 250_000L, 25_000L, 0L, true, 1_765_000_000_000L)
        ),
        transactions = listOf(
            TransactionEntity(1L, 1L, "Trader Joe's", "Groceries", 8_450L, TransactionType.EXPENSE, false, "Weekly run", 1_764_900_000_000L, TransactionSource.IMPORTED_STATEMENT, false, null, "fp-abc")
        ),
        budgets = listOf(
            BudgetCategoryEntity(1L, "Groceries", BudgetGroup.NEEDS, 50_000L, 8_450L)
        ),
        bills = listOf(
            RecurringBillEntity(1L, "Rent", 145_000L, 1, 1L, false, true, "rent", 5, 1L, 1_764_800_000_000L)
        ),
        debts = listOf(
            DebtEntity(1L, "Auto Loan", "Local CU", 900_000L, 5.49, 28_500L, 15, false)
        ),
        savingsGoals = listOf(
            SavingsGoalEntity(1L, "Emergency Fund", 500_000L, 120_000L, 30_000L, 10_000L, false, true, "2027-06-01")
        ),
        coolOffItems = listOf(
            CoolOffItemEntity(1L, "Mechanical Keyboard", 14_900L, 1L, "Main Checking", 1_764_950_000_000L, 1_765_036_400_000L, CoolOffStatus.PENDING, null)
        ),
        merchantRules = listOf(
            MerchantRuleEntity(1L, "trader joes", "Trader Joe's", "Groceries", false, 3, 1_764_999_000_000L)
        ),
        impulseDecisions = listOf(
            ImpulseDecisionEntity(1L, "Fancy Coffee", 750L, true, "Main Checking", 1_764_920_000_000L)
        ),
        settings = UserFinanceSettings(
            monthlyNetIncomeCents = 480_000L,
            daysUntilNextPayday = 9,
            safetyCushionCents = 25_000L,
            localLlmModelPath = "gemma3-1b-it-int4.task",
            preferredAiMode = "AUTO_LOCAL",
            paydayScheduleType = PaydayScheduleType.BIWEEKLY,
            paydayAnchorDateIso = "2026-12-04",
            adjustPaydayForWeekends = true,
            waterfallExpanded = false
        )
    )

    @Test
    fun encryptedWhimsafeBackup_roundTripsAllTablesAndSettingsLosslessly() {
        val original = sampleSnapshot()
        val passphrase = "WhimSafe-Strong-Passphrase-2026!".toCharArray()
        val container = VaultBackupCrypto.encryptSnapshot(original, passphrase)

        // Binary magic header must start with WHMSF01 and ciphertext must not contain plaintext merchant
        val header = String(container.copyOfRange(0, 7), Charsets.US_ASCII)
        assertEquals("WHMSF01", header)
        assertFalse(String(container, Charsets.ISO_8859_1).contains("Trader Joe"))

        val restored = VaultBackupCrypto.decryptSnapshot(container, passphrase)
        assertEquals(original.schemaVersion, restored.schemaVersion)
        assertEquals(original.accounts, restored.accounts)
        assertEquals(original.transactions, restored.transactions)
        assertEquals(original.budgets, restored.budgets)
        assertEquals(original.bills, restored.bills)
        assertEquals(original.debts, restored.debts)
        assertEquals(original.savingsGoals, restored.savingsGoals)
        assertEquals(original.coolOffItems, restored.coolOffItems)
        assertEquals(original.merchantRules, restored.merchantRules)
        assertEquals(original.impulseDecisions, restored.impulseDecisions)
        assertEquals(original.settings, restored.settings)
    }

    @Test
    fun vaultChecksumService_producesDeterministicZeroPiiProofAndMatchesStubOffline() = runBlocking {
        val snap = sampleSnapshot()
        val hmacKey = "device-hmac-secret-key-32-bytes!".toByteArray(Charsets.UTF_8)

        val proof1 = VaultChecksumService.computeCanonicalProof(snap, hmacKey, nowEpochMs = 1_000L)
        // Reordering list elements & changing volatile sync timestamps must produce identical SHA-256 & HMAC
        val reordered = snap.copy(
            exportedAtEpochMs = 9_999_999L,
            accounts = snap.accounts.map { it.copy(lastSyncedEpochMs = 9_999_999L) },
            merchantRules = snap.merchantRules.map { it.copy(updatedEpochMs = 9_999_999L) }
        )
        val proof2 = VaultChecksumService.computeCanonicalProof(reordered, hmacKey, nowEpochMs = 2_000L)

        assertEquals(64, proof1.vaultSha256Hex.length)
        assertNotNull(proof1.vaultHmacSha256Hex)
        assertEquals(proof1.vaultSha256Hex, proof2.vaultSha256Hex)
        assertEquals(proof1.vaultHmacSha256Hex, proof2.vaultHmacSha256Hex)
        assertEquals(ChecksumVerificationStatus.MATCHED, VaultChecksumService.compareProofs(proof1, proof2))

        // Offline alpha stub must stay 100% local
        val stub = ZeroDataAuthChecksumStub()
        val session = AuthSession(userId = "user_1", username = "alpha_tester")
        assertEquals(
            ChecksumVerificationStatus.OFFLINE_LOCAL_ONLY,
            stub.verifyVaultChecksum(session, proof1).getOrThrow()
        )
    }

    @Test
    fun syntheticPersonaFactory_buildsAllFourDeterministicPersonasCleanly() {
        val now = 1_765_000_000_000L
        assertEquals(4, SyntheticPersonaType.entries.size)

        val paycheck = SyntheticPersonaFactory.build(SyntheticPersonaType.PAYCHECK_TO_PAYCHECK, now)
        assertEquals(1, paycheck.accounts.size)
        assertEquals(1, paycheck.coolOffItems.size)

        val predatory = SyntheticPersonaFactory.build(SyntheticPersonaType.PREDATORY_DEBT, now)
        assertTrue(predatory.debts.size >= 3)
        assertTrue(predatory.debts.any { it.aprPercent >= 28.0 })

        val overdrawn = SyntheticPersonaFactory.build(SyntheticPersonaType.OVERDRAWN_CHECKING, now)
        assertTrue(overdrawn.bills.sumOf { it.amountCents } > overdrawn.accounts.sumOf { it.balanceCents })

        val stress = SyntheticPersonaFactory.build(SyntheticPersonaType.STRESS_5000_TX, now)
        assertEquals(5_000, stress.transactions.size)
    }

    @Test
    fun passphraseValidation_acceptsStrongPassphrase() {
        assertNull(VaultBackupCrypto.validatePassphrase("Correct-Horse-Battery-Staple".toCharArray()))
        val codecEncoded = VaultSnapshotCodec.encode(sampleSnapshot())
        assertTrue(codecEncoded.startsWith("{"))
        assertTrue(codecEncoded.endsWith("}"))
    }
}
