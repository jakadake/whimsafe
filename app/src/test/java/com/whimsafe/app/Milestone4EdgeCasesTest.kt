// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.SyntheticPersonaFactory
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.security.ChecksumVerificationStatus
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milestone 4 — Round 2 (Edge Cases) JUnit 4 suite covering:
 * - Empty vault backup & restore round-trip
 * - Unicode, quotes, backslashes, and control-character JSON escaping in `VaultSnapshotCodec`
 * - Overdrawn persona `$0` safe whim clamping + `WAIT_NO` impulse guard
 * - 5,000-transaction stress persona execution latency under 1.5s
 * - Null remote checksum returning `NOT_REGISTERED`
 */
class Milestone4EdgeCasesTest {

    @Test
    fun emptyVaultSnapshot_encryptsAndRestoresWithZeroRecords() {
        val empty = VaultSnapshot(exportedAtEpochMs = 1_765_000_000_000L)
        val pass = "EmptyVault-Backup-Key-2026!".toCharArray()
        val bytes = VaultBackupCrypto.encryptSnapshot(empty, pass)
        val restored = VaultBackupCrypto.decryptSnapshot(bytes, pass)

        assertEquals(0, restored.totalRecordCount)
        assertTrue(restored.accounts.isEmpty())
        assertTrue(restored.transactions.isEmpty())
    }

    @Test
    fun vaultSnapshotCodec_preservesUnicodeQuotesBackslashesAndNewlines() {
        val trickyMerchant = "Café \"L'Étoile\" \\ Suite #4\nLine2\tTab"
        val trickyNote = "Paid €42 — 🎉 \"quoted\" \\ end"
        val snap = VaultSnapshot(
            accounts = listOf(AccountEntity(1L, "Checking \"Primary\"", "Bank\\CU", AccountType.CHECKING, 100_000L)),
            transactions = listOf(
                TransactionEntity(
                    id = 7L,
                    accountId = 1L,
                    merchant = trickyMerchant,
                    category = "Dining & Coffee",
                    amountCents = 4_200L,
                    type = TransactionType.EXPENSE,
                    isFrivolous = true,
                    note = trickyNote,
                    epochMs = 1_765_000_000_000L,
                    source = TransactionSource.MANUAL_WHIM,
                    isReconciled = true,
                    originalWhimAmountCents = 4_000L,
                    importFingerprint = "fp\\123\"456"
                )
            )
        )

        val encoded = VaultSnapshotCodec.encode(snap)
        val decoded = VaultSnapshotCodec.decode(encoded)

        assertEquals(trickyMerchant, decoded.transactions.single().merchant)
        assertEquals(trickyNote, decoded.transactions.single().note)
        assertEquals("Checking \"Primary\"", decoded.accounts.single().name)
        assertEquals("fp\\123\"456", decoded.transactions.single().importFingerprint)
        assertEquals(4_000L, decoded.transactions.single().originalWhimAmountCents)
    }

    @Test
    fun overdrawnPersona_clampsWhimBalanceToZeroAndTriggersWaitNo() {
        val overdrawn = SyntheticPersonaFactory.build(SyntheticPersonaType.OVERDRAWN_CHECKING, 1_765_000_000_000L)
        val breakdown = WhimBalanceCalculator.calculate(
            accounts = overdrawn.accounts,
            bills = overdrawn.bills,
            debts = overdrawn.debts,
            budgets = overdrawn.budgets,
            settings = overdrawn.settings,
            savingsGoals = overdrawn.savingsGoals
        )
        assertEquals(0L, breakdown.safeToSpendWhimCents)
        val eval = WhimBalanceCalculator.evaluateImpulseBuy(1_000L, breakdown, overdrawn.debts)
        assertEquals(ImpulseVerdict.WAIT_NO, eval.verdict)
    }

    @Test
    fun stress5000Persona_buildsAndAnalyzesInUnder1500ms() {
        val startMs = System.currentTimeMillis()
        val bundle = SyntheticPersonaFactory.build(SyntheticPersonaType.STRESS_5000_TX, 1_765_000_000_000L)
        val leakReport = LeakCatcherEngine.analyze(
            transactions = bundle.transactions,
            budgets = bundle.budgets,
            debts = bundle.debts,
            impulseDecisions = bundle.impulseDecisions
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(5_000, bundle.transactions.size)
        assertTrue("Expected habit leaks detected in 5,000-tx profile", leakReport.habitTraps.isNotEmpty())
        assertTrue("Expected 5,000-tx build+analysis < 1500ms, took ${elapsedMs}ms", elapsedMs < 1500L)
    }

    @Test
    fun compareProofs_returnsNotRegisteredWhenRemoteIsNull() {
        val proof = VaultChecksumService.computeCanonicalProof(VaultSnapshot())
        assertEquals(ChecksumVerificationStatus.NOT_REGISTERED, VaultChecksumService.compareProofs(proof, null))
    }
}
