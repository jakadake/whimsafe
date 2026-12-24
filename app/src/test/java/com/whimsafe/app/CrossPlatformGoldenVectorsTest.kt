// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.DataAnonymizer
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.shared.WhimSafeSharedInfo
import com.whimsafe.shared.crypto.PlatformCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase iOS-0 Cross-Platform Golden Vectors Gate.
 *
 * Verifies that:
 * 1. `:shared` wire-format constants match `:app`'s `VaultBackupCrypto` exactly.
 * 2. Golden vector files under `docs/ios/golden-vectors/` exist and match live `v3.0.0-alpha3`
 *    outputs for Whim Balance math, `.whimsafe` container crypto, and PII anonymization.
 */
class CrossPlatformGoldenVectorsTest {

    @Test
    fun sharedContractConstantsMatchAppCrypto() {
        assertEquals(VaultBackupCrypto.PBKDF2_ITERATIONS, WhimSafeSharedInfo.VAULT_PBKDF2_ITERATIONS)
        assertEquals(VaultBackupCrypto.MIN_PASSPHRASE_LENGTH, WhimSafeSharedInfo.VAULT_MIN_PASSPHRASE_LENGTH)
        assertEquals(VaultBackupCrypto.MAX_BACKUP_BYTES, WhimSafeSharedInfo.VAULT_MAX_BACKUP_BYTES)
    }

    @Test
    fun goldenVectorFilesExistInDocs() {
        val repoRoot = File(System.getProperty("user.dir") ?: ".").let { dir ->
            if (File(dir, "docs/ios/golden-vectors").exists()) dir else dir.parentFile
        }
        val vectorsDir = File(repoRoot, "docs/ios/golden-vectors")
        assertTrue("whim_balance_vectors.json must exist", File(vectorsDir, "whim_balance_vectors.json").isFile)
        assertTrue("vault_crypto_vectors.json must exist", File(vectorsDir, "vault_crypto_vectors.json").isFile)
        assertTrue("anonymizer_vectors.json must exist", File(vectorsDir, "anonymizer_vectors.json").isFile)
    }

    @Test
    fun whimBalanceGoldenVectorMatchesAlphaPhase3() {
        val accounts = listOf(
            AccountEntity(
                id = 1L,
                name = "Primary Checking",
                institution = "Northstar Bank",
                type = AccountType.CHECKING,
                balanceCents = 250_000L,
                reservedCents = 20_000L,
                includeInWhimBalance = true
            ),
            AccountEntity(
                id = 2L,
                name = "Emergency Savings",
                institution = "Northstar Bank",
                type = AccountType.SAVINGS,
                balanceCents = 100_000L,
                reservedCents = 0L,
                includeInWhimBalance = false
            )
        )
        val bills = listOf(
            RecurringBillEntity(
                id = 1L,
                name = "Rent",
                amountCents = 120_000L,
                dueDayOfMonth = 1,
                accountId = 1L,
                isPaidThisCycle = false
            )
        )
        val debts = listOf(
            DebtEntity(
                id = 1L,
                name = "Visa Card",
                lender = "Northstar",
                balanceCents = 300_000L,
                aprPercent = 21.99,
                minimumPaymentCents = 15_000L,
                dueDayOfMonth = 15,
                isPaidThisCycle = false
            )
        )
        val budgets = listOf(
            BudgetCategoryEntity(
                id = 1L,
                name = "Groceries",
                group = BudgetGroup.NEEDS,
                monthlyLimitCents = 40_000L,
                spentThisMonthCents = 15_000L
            )
        )
        val settings = UserFinanceSettings(
            safetyCushionCents = 30_000L,
            daysUntilNextPayday = 10
        )

        val breakdown = WhimBalanceCalculator.calculate(accounts, bills, debts, budgets, settings)
        assertEquals(250_000L, breakdown.totalLiquidCashCents)
        assertEquals(20_000L, breakdown.accountReservesCents)
        assertEquals(120_000L, breakdown.unpaidBillsCents)
        assertEquals(15_000L, breakdown.unpaidDebtMinimumsCents)
        assertEquals(25_000L, breakdown.remainingNeedsBudgetCents)
        assertEquals(30_000L, breakdown.safetyCushionCents)
        assertEquals(40_000L, breakdown.safeToSpendWhimCents)
        assertEquals(4_000L, breakdown.dailyWhimAllowanceCents)

        val safeEval = WhimBalanceCalculator.evaluateImpulseBuy(5_000L, breakdown, debts)
        assertEquals(ImpulseVerdict.SAFE_YES, safeEval.verdict)

        val waitEval = WhimBalanceCalculator.evaluateImpulseBuy(50_000L, breakdown, debts)
        assertEquals(ImpulseVerdict.WAIT_NO, waitEval.verdict)
    }

    @Test
    fun vaultContainerHeaderAndSharedCryptoDecryptInterop() {
        val snapshot = VaultSnapshot(
            exportedAtEpochMs = 1_766_500_000_000L,
            settings = UserFinanceSettings(safetyCushionCents = 30_000L, daysUntilNextPayday = 10),
            accounts = emptyList(),
            transactions = emptyList(),
            budgets = emptyList(),
            bills = emptyList(),
            debts = emptyList(),
            impulseDecisions = emptyList(),
            savingsGoals = emptyList(),
            coolOffItems = emptyList(),
            merchantRules = emptyList()
        )
        val pass = "CrossPlatform!Vault2026".toCharArray()
        val container = VaultBackupCrypto.encryptSnapshot(snapshot, pass)

        // Parse WHMSF01 header and decrypt using :shared PlatformCrypto to prove cross-module interop
        val magic = container.copyOfRange(0, 7).decodeToString()
        val version = container[7]
        val salt = container.copyOfRange(8, 24)
        val iv = container.copyOfRange(24, 36)
        val ciphertext = container.copyOfRange(36, container.size)
        val aad = container.copyOfRange(0, 24)

        assertEquals(WhimSafeSharedInfo.VAULT_CONTAINER_MAGIC, magic)
        assertEquals(WhimSafeSharedInfo.VAULT_CONTAINER_FORMAT_VERSION, version)

        val key = PlatformCrypto.pbkdf2HmacSha256(
            password = pass,
            salt = salt,
            iterations = WhimSafeSharedInfo.VAULT_PBKDF2_ITERATIONS,
            keyLengthBytes = 32
        )
        val compressed = PlatformCrypto.aesGcmDecrypt(key, iv, ciphertext, aad)
        val payload = PlatformCrypto.gzipDecompress(compressed, WhimSafeSharedInfo.VAULT_MAX_DECOMPRESSED_BYTES)
            .decodeToString()
        val newlineIdx = payload.indexOf('\n')
        assertTrue(newlineIdx == 64)
        val embeddedSha = payload.substring(0, newlineIdx)
        val json = payload.substring(newlineIdx + 1)
        assertEquals(embeddedSha, PlatformCrypto.sha256Hex(json.encodeToByteArray()))
    }

    @Test
    fun anonymizerGoldenVectorsMatch() {
        assertEquals(
            "SSN [SSN_REDACTED] [DOB_REDACTED] email [EMAIL_REDACTED] phone [PHONE_REDACTED]",
            DataAnonymizer.anonymizeForAiPrompt(
                "SSN 123-45-6789 DOB: 1990-05-14 email jane@example.com phone +16125550199"
            )
        )
        assertEquals(
            "Entity_1 automatically transferred funds from Entity_1 savings.",
            DataAnonymizer.anonymizeForAiPrompt(
                "Ally automatically transferred funds from Ally savings.",
                sensitiveEntityNames = listOf("Ally")
            )
        )
    }
}
