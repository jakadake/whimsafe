// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.ai.LocalFinancialAnalyzer
import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.domain.SharedVaultMergeConflictPolicy
import com.whimsafe.shared.domain.StatementParser
import com.whimsafe.shared.domain.TransactionReconciler
import com.whimsafe.shared.domain.VaultMergeEngine
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedCoolOffItem
import com.whimsafe.shared.model.SharedCoolOffStatus
import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedRecurringBill
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType
import com.whimsafe.shared.security.VaultChecksumService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SharedPhase2Batch2Test {

    @Test
    fun statementParserHandlesDatesQuotesTrailingMinusFormulaInjectionAndRules() {
        val csv = listOf(
            "Date,Description,Amount",
            "2026-12-01,\"Coffee, \"\"Corner\"\"\",5.50-",
            "12/2/2026,Coffee Corner,-5.50",
            "12-3-2026,=SUM(A1) Store,-12.00",
            "2026/12/04,StreamBox,-15.99",
            "2026-12-04,Custom Roaster,-9.00"
        ).joinToString("\n")
        val rule = SharedMerchantRule(7L, "custom roaster", "Custom Roaster", "Groceries", isFrivolous = false)
        val parsed = StatementParser.parseCsv(csv, targetAccountId = 1L, learnedRules = listOf(rule), nowEpochMs = 1_000L)

        assertEquals(5, parsed.transactions.size)
        assertEquals(0, parsed.skippedRows)
        assertEquals(550L, parsed.transactions[0].amountCents)
        assertEquals(550L, parsed.transactions[1].amountCents)
        assertEquals(SharedTransactionType.EXPENSE, parsed.transactions[0].type)
        assertTrue(!parsed.transactions[2].merchant.startsWith("="))
        assertEquals("Groceries", parsed.transactions[4].category)
        assertEquals(listOf(7L), parsed.matchedRuleIds)

        // Same-day duplicate coffees get distinct occurrence fingerprints
        val sameDayCsv = "2026-12-05,Starbucks,-5.00\n2026-12-05,Starbucks,-5.00"
        val dup = StatementParser.parseCsv(sameDayCsv, targetAccountId = 1L)
        assertEquals(2, dup.transactions.size)
        assertNotEquals(dup.transactions[0].importFingerprint, dup.transactions[1].importFingerprint)

        // Shared LocalFinancialAnalyzer.analyzeStatementText works directly in commonMain
        val report = LocalFinancialAnalyzer.analyzeStatementText(csv, targetAccountId = 1L, learnedRules = listOf(rule))
        assertTrue(report.topLeaks.isNotEmpty())
        assertTrue(report.narrative.contains("Parsed 5 transactions locally"))
    }

    @Test
    fun vaultMergeRemapsIdsUpgradesReconciledPreservesCoolOffAndIsIdempotent() {
        val fpWhim = TransactionReconciler.computeImportFingerprint(1L, 1_766_500_000_000L, "Bistro", 4_200L, SharedTransactionType.EXPENSE, 0)
        val current = SharedVaultSnapshot(
            exportedAtEpochMs = 1_000L,
            accounts = listOf(
                SharedAccount(1L, "Local Checking", "Local Bank", SharedAccountType.CHECKING, 100_000L, lastSyncedEpochMs = 100L)
            ),
            transactions = listOf(
                SharedTransaction(1L, 1L, "Bistro", "Dining & Coffee", 4_200L, SharedTransactionType.EXPENSE, epochMs = 1_766_500_000_000L, source = SharedTransactionSource.MANUAL_WHIM, isReconciled = false, importFingerprint = fpWhim)
            ),
            coolOffItems = listOf(
                SharedCoolOffItem(1L, "Keyboard", 15_000L, 1L, "Local Checking", createdEpochMs = 500L, expiresEpochMs = 86_400_500L, status = SharedCoolOffStatus.SKIPPED, resolvedEpochMs = 900L)
            ),
            merchantRules = listOf(
                SharedMerchantRule(1L, "SQ *CAFE", "Cafe", "Dining & Coffee", true, hitCount = 2, updatedEpochMs = 200L)
            )
        )

        val incoming = SharedVaultSnapshot(
            exportedAtEpochMs = 2_000L,
            accounts = listOf(
                // Collides on id = 1L with Local Checking, but different natural key
                SharedAccount(1L, "Backup Checking", "Backup Bank", SharedAccountType.CHECKING, 250_000L, lastSyncedEpochMs = 200L),
                SharedAccount(2L, "Local Checking", "Local Bank", SharedAccountType.CHECKING, 100_000L, lastSyncedEpochMs = 100L)
            ),
            transactions = listOf(
                // Reconciled upgrade of local Bistro manual whim on remapped Local Checking (id 2 -> 1)
                SharedTransaction(10L, 2L, "Bistro", "Dining & Coffee", 4_820L, SharedTransactionType.EXPENSE, epochMs = 1_766_500_000_000L, source = SharedTransactionSource.RECONCILED_WHIM, isReconciled = true, originalWhimAmountCents = 4_200L, importFingerprint = fpWhim),
                // Unique transaction on Backup Checking (id 1 -> remapped to 2)
                SharedTransaction(11L, 1L, "Grocery", "Groceries", 8_000L, SharedTransactionType.EXPENSE, epochMs = 1_766_586_400_000L, source = SharedTransactionSource.IMPORTED_STATEMENT)
            ),
            bills = listOf(
                SharedRecurringBill(1L, "Rent", 120_000L, 1, accountId = 1L, exampleTransactionId = 11L)
            ),
            coolOffItems = listOf(
                // Stale PENDING must NOT overwrite local SKIPPED
                SharedCoolOffItem(9L, "Keyboard", 15_000L, 2L, "Local Checking", createdEpochMs = 500L, expiresEpochMs = 86_400_500L, status = SharedCoolOffStatus.PENDING, resolvedEpochMs = null)
            ),
            merchantRules = listOf(
                SharedMerchantRule(5L, "cafe", "Cafe", "Impulse & Fun", true, hitCount = 5, updatedEpochMs = 500L)
            )
        )

        val plan1 = VaultMergeEngine.merge(current, incoming, SharedVaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        val merged = plan1.mergedSnapshot

        // Both accounts survive without overwriting id=1
        assertEquals(2, merged.accounts.size)
        val backupAcctId = merged.accounts.first { it.name == "Backup Checking" }.id
        assertEquals(2L, backupAcctId)

        // Bill foreign keys remapped to new account & transaction IDs
        val rentBill = merged.bills.first()
        assertEquals(backupAcctId, rentBill.accountId)
        assertEquals(merged.transactions.first { it.merchant == "Grocery" }.id, rentBill.exampleTransactionId)

        // Bistro upgraded monotonically to RECONCILED_WHIM ($48.20)
        val bistro = merged.transactions.first { it.merchant == "Bistro" }
        assertTrue(bistro.isReconciled)
        assertEquals(4_820L, bistro.amountCents)

        // Cool-Off stayed SKIPPED
        assertEquals(SharedCoolOffStatus.SKIPPED, merged.coolOffItems.first().status)

        // Merchant rule normalized & deduplicated (no UNIQUE collision), hitCount combined, newer category wins
        assertEquals(1, merged.merchantRules.size)
        assertEquals("cafe", merged.merchantRules.first().normalizedPattern)
        assertEquals(5, merged.merchantRules.first().hitCount)
        assertEquals("Impulse & Fun", merged.merchantRules.first().category)

        // Strict idempotency: merging incoming a second time adds 0 records & keeps identical SHA-256
        val plan2 = VaultMergeEngine.merge(merged, incoming, SharedVaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        assertEquals(0, plan2.totalAdded)
        assertEquals(
            VaultChecksumService.computeCanonicalProof(merged).vaultSha256Hex,
            VaultChecksumService.computeCanonicalProof(plan2.mergedSnapshot).vaultSha256Hex
        )
    }
}
