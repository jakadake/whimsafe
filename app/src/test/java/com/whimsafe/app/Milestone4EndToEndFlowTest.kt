// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.domain.SyntheticPersonaFactory
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.ChecksumVerificationStatus
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Milestone 4 — End-to-End Integration Flow verifying the complete Phase 2 lifecycle:
 * Synthetic Persona -> Snapshot Export -> `.whimsafe` Encrypted Backup -> Offline Restore ->
 * Zero-Data Checksum Proof Verification -> Identical Whim Balance Calculation.
 */
class Milestone4EndToEndFlowTest {

    @Test
    fun fullBackupRestoreAndZeroDataChecksumVerificationFlow() {
        val persona = SyntheticPersonaFactory.build(SyntheticPersonaType.PAYCHECK_TO_PAYCHECK, 1_765_000_000_000L)
        val sourceSnapshot = VaultSnapshot(
            schemaVersion = VaultSnapshot.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = 1_765_000_000_000L,
            accounts = persona.accounts,
            transactions = persona.transactions,
            budgets = persona.budgets,
            bills = persona.bills,
            debts = persona.debts,
            savingsGoals = persona.savingsGoals,
            coolOffItems = persona.coolOffItems,
            merchantRules = persona.merchantRules,
            impulseDecisions = persona.impulseDecisions,
            settings = persona.settings
        )

        // Step 1: Compute pre-export Zero-Data Checksum proof (#21)
        val hmacKey = "e2e-zero-data-device-key-2026".toByteArray(Charsets.UTF_8)
        val preExportProof = VaultChecksumService.computeCanonicalProof(sourceSnapshot, hmacKey)
        val preExportBreakdown = WhimBalanceCalculator.calculate(
            accounts = sourceSnapshot.accounts,
            bills = sourceSnapshot.bills,
            debts = sourceSnapshot.debts,
            budgets = sourceSnapshot.budgets,
            settings = sourceSnapshot.settings,
            savingsGoals = sourceSnapshot.savingsGoals
        )
        assertEquals(4_800L, preExportBreakdown.safeToSpendWhimCents) // Exact $48.00 Paycheck-to-Paycheck guard

        // Step 2: Encrypt into `.whimsafe` offline container (#16)
        val passphrase = "End2End-WhimSafe-Vault-Key-2026!".toCharArray()
        val encryptedArchive = VaultBackupCrypto.encryptSnapshot(sourceSnapshot, passphrase)
        assertTrue(encryptedArchive.size > 64)

        // Step 3: Decrypt & preview on a "new device" (#16)
        val restoredSnapshot = VaultBackupCrypto.decryptSnapshot(encryptedArchive, passphrase)
        assertTrue(restoredSnapshot.recordCountsSummary().contains("1 accounts"))

        // Step 4: Verify restored vault against registered Zero-Data Checksum proof (#21)
        val postRestoreProof = VaultChecksumService.computeCanonicalProof(restoredSnapshot, hmacKey)
        assertEquals(
            ChecksumVerificationStatus.MATCHED,
            VaultChecksumService.compareProofs(postRestoreProof, preExportProof)
        )

        // Step 5: Verify restored Whim Balance is cent-for-cent identical
        val postRestoreBreakdown = WhimBalanceCalculator.calculate(
            accounts = restoredSnapshot.accounts,
            bills = restoredSnapshot.bills,
            debts = restoredSnapshot.debts,
            budgets = restoredSnapshot.budgets,
            settings = restoredSnapshot.settings,
            savingsGoals = restoredSnapshot.savingsGoals
        )
        assertEquals(preExportBreakdown.safeToSpendWhimCents, postRestoreBreakdown.safeToSpendWhimCents)
    }
}
