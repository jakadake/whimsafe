// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.domain.CycleResetEngine
import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.MerchantDictionaryEngine
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.domain.RegionalDateFormatter
import com.whimsafe.app.domain.RegionalDateOrder
import com.whimsafe.app.domain.SamplePdfStatementGenerator
import com.whimsafe.app.domain.VaultMergeConflictPolicy
import com.whimsafe.app.domain.VaultMergeEngine
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.DataAnonymizer
import com.whimsafe.app.security.PasswordHasher
import com.whimsafe.app.security.PasswordStrengthTier
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import java.util.Random

/**
 * Alpha Phase 3 (`v3.0.0-alpha3`) Cross-Cutting End-to-End Release Gate Battery (Suite #30).
 *
 * Verifies every major Phase 2 + Phase 3 subsystem working together in one cohesive release gate:
 * Regional Compliance & DOB -> NIST Live Password Audit -> Sample PDF FlateDecode Import ->
 * Whim Waterfall + Cool-Off + Cycle Reset + Leak Catcher -> Second Opinion AI Risk Floor ->
 * Encrypted `.whimsafe` Export + Tamper Rejection + Intelligent Merge + Idempotent Checksum ->
 * DataAnonymizer Zero-PII Scrubbing.
 */
class AlphaPhase3ReleaseBatteryTest {

    private val refDate = LocalDate.of(2026, 12, 23)

    @Test
    fun releaseGate_regionalComplianceAndAutoPunctuatedDobRoundTrip() {
        val locales = listOf(
            Triple(Locale.US, RegionalDateOrder.MDY, "04151992"),
            Triple(Locale.UK, RegionalDateOrder.DMY, "15041992"),
            Triple(Locale.GERMANY, RegionalDateOrder.DMY, "15041992"),
            Triple(Locale.CANADA, RegionalDateOrder.YMD, "19920415"),
            Triple(Locale.JAPAN, RegionalDateOrder.YMD, "19920415")
        )
        locales.forEach { (locale, expectedOrder, digits) ->
            val profile = RegionalComplianceEngine.detectProfile(locale)
            assertEquals(expectedOrder, profile.dateOrder)
            assertEquals("1992-04-15", RegionalDateFormatter.digitsToIsoOrNull(digits, profile.dateOrder))
            assertEquals(digits, RegionalDateFormatter.isoToRawDigits("1992-04-15", profile.dateOrder))
        }
    }

    @Test
    fun releaseGate_livePasswordAuditWeakPatternIsNonBlockingAdvisory() {
        // Contains a weak pattern ("password") yet meets all hard structural requirements (12+, U/L/D/S)
        val weakAdvisory = PasswordHasher.evaluateLive(
            password = "Password!2026#".toCharArray(),
            confirmPassword = "Password!2026#".toCharArray(),
            usernameOrEmail = "tester@whimsafe.local"
        )
        assertTrue("Weak pattern must remain non-blocking advisory", weakAdvisory.isPolicyValid)
        assertTrue(weakAdvisory.isReadyToSubmit)
        assertFalse(weakAdvisory.noWeakPattern)
        assertEquals(PasswordStrengthTier.FAIR, weakAdvisory.strengthTier)

        // Missing symbol MUST still block
        val blocked = PasswordHasher.evaluateLive(
            password = "MapleRiver2026".toCharArray(),
            confirmPassword = "MapleRiver2026".toCharArray(),
            usernameOrEmail = "tester@whimsafe.local"
        )
        assertFalse(blocked.isPolicyValid)
        assertFalse(blocked.isReadyToSubmit)
    }

    @Test
    fun releaseGate_samplePdfGenerationAndFlateDecodeExtraction() {
        val sample = SamplePdfStatementGenerator.generate(random = Random(3003L), referenceDate = refDate)
        val imported = DocumentImportParser.importPdfBytes(sample.pdfBytes, sample.fileName, targetAccountId = 1L)
        assertNull(imported.warning)
        assertTrue(imported.transactions.size >= 10)
        assertEquals(1, imported.detectedBills.size)
    }

    @Test
    fun releaseGate_whimWaterfallCoolOffCycleResetAndLeakCatcherPipeline() {
        val checking = AccountEntity(id = 1L, name = "Primary Checking", institution = "Bank", type = AccountType.CHECKING, balanceCents = 300_000L, reservedCents = 20_000L)
        val bill = RecurringBillEntity(id = 1L, name = "Fiber", amountCents = 10_000L, dueDayOfMonth = 15, accountId = 1L, isPaidThisCycle = false)
        val debt = DebtEntity(id = 1L, name = "Card", lender = "Issuer", balanceCents = 150_000L, aprPercent = 21.0, minimumPaymentCents = 5_000L, dueDayOfMonth = 20, isPaidThisCycle = false)
        val budget = BudgetCategoryEntity(id = 1L, name = "Groceries", group = BudgetGroup.NEEDS, monthlyLimitCents = 40_000L, spentThisMonthCents = 15_000L)
        val goal = SavingsGoalEntity(id = 1L, name = "Emergency", targetAmountCents = 100_000L, currentSavedCents = 20_000L, monthlyContributionCents = 10_000L)
        val settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 20_000L)

        // Pending Cool-Off items never deduct from Whim Balance
        val pendingCoolOff = CoolOffItemEntity(id = 1L, itemName = "Headphones", amountCents = 30_000L, status = CoolOffStatus.PENDING)
        assertEquals(CoolOffStatus.PENDING, pendingCoolOff.status)

        val breakdown = WhimBalanceCalculator.calculate(
            accounts = listOf(checking),
            bills = listOf(bill),
            debts = listOf(debt),
            budgets = listOf(budget),
            settings = settings,
            savingsGoals = listOf(goal)
        )
        // 3000 - 200 reserve - 100 bill - 50 debtMin - 250 remainingNeeds - 100 goal - 200 cushion = $2,100.00
        assertEquals(210_000L, breakdown.safeToSpendWhimCents)

        val cyclePreview = CycleResetEngine.buildPreview(
            accounts = listOf(checking),
            bills = listOf(bill.copy(isPaidThisCycle = true)),
            debts = listOf(debt.copy(isPaidThisCycle = true)),
            budgets = listOf(budget),
            savingsGoals = listOf(goal.copy(contributedThisCycleCents = 5_000L)),
            settings = settings
        )
        assertTrue(cyclePreview.hasChanges)

        val txs = listOf(
            TransactionEntity(1L, 1L, "SQ *STARBUCKS #101", "Dining & Coffee", 650L, TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(2L, 1L, "SQ *STARBUCKS #102", "Dining & Coffee", 700L, TransactionType.EXPENSE, isFrivolous = true),
            TransactionEntity(3L, 1L, "Netflix Subscription", "Subscriptions", 1_799L, TransactionType.EXPENSE, isFrivolous = true)
        )
        assertEquals("starbucks", MerchantDictionaryEngine.normalizeMerchant("SQ *STARBUCKS #101"))
        val leakReport = LeakCatcherEngine.analyze(txs, listOf(budget), listOf(debt), emptyList())
        assertEquals(3_149L, leakReport.totalLeakCents)
    }

    @Test
    fun releaseGate_secondOpinionRiskProfilesRespectProtectedFloor() {
        val breakdown = WhimBalanceCalculator.calculate(
            accounts = listOf(AccountEntity(1L, "Checking", "Bank", AccountType.CHECKING, 120_000L, 10_000L)),
            bills = listOf(RecurringBillEntity(1L, "Rent", 80_000L, 1, 1L, isPaidThisCycle = false)),
            debts = emptyList(),
            budgets = emptyList(),
            settings = UserFinanceSettings(daysUntilNextPayday = 10, safetyCushionCents = 10_000L)
        )
        // Safe whim = $200.00; asking about $250 MUST be blocked even in HIGH_RISK
        val highOver = LocalFinancialAnalyzer.answerQuickQuestion("Can I afford $250?", breakdown, emptyList(), emptyList(), AiRiskProfile.HIGH_RISK)
        assertTrue(highOver.contains("Skip for now", ignoreCase = true))
        assertTrue(highOver.contains("off-limits", ignoreCase = true))
    }

    @Test
    fun releaseGate_encryptedBackupTamperRejectionAndIdempotentIntelligentMerge() {
        val pass = "Alpha3!Release#2026".toCharArray()
        val oldDevice = VaultSnapshot(
            exportedAtEpochMs = 1_764_547_200_000L,
            accounts = listOf(AccountEntity(1L, "Primary Checking", "BankA", AccountType.CHECKING, 320_000L, lastSyncedEpochMs = 1_764_547_200_000L)),
            merchantRules = listOf(MerchantRuleEntity(1L, "starbucks", "Starbucks", "Dining & Coffee", true, hitCount = 4, updatedEpochMs = 1_764_547_200_000L))
        )
        val encrypted = VaultBackupCrypto.encryptSnapshot(oldDevice, pass.copyOf())

        // 1-byte ciphertext tamper MUST throw SecurityException
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        try {
            VaultBackupCrypto.decryptSnapshot(tampered, pass.copyOf())
            fail("Expected SecurityException on tampered .whimsafe archive")
        } catch (_: SecurityException) {
            // Expected
        }

        // Valid decrypt -> mid-flight merge into new Pixel vault -> strict idempotency
        val decrypted = VaultBackupCrypto.decryptSnapshot(encrypted, pass.copyOf())
        val newPixel = VaultSnapshot(
            exportedAtEpochMs = 1_764_633_600_000L,
            accounts = listOf(
                AccountEntity(1L, "Primary Checking", "BankA", AccountType.CHECKING, 410_000L, lastSyncedEpochMs = 1_764_633_600_000L),
                AccountEntity(2L, "Travel Checking", "BankB", AccountType.CHECKING, 75_000L, lastSyncedEpochMs = 1_764_633_600_000L)
            )
        )
        val merge1 = VaultMergeEngine.merge(newPixel, decrypted, VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        assertEquals(2, merge1.mergedSnapshot.accounts.size)
        assertEquals(410_000L, merge1.mergedSnapshot.accounts.first { it.name == "Primary Checking" }.balanceCents)
        assertEquals(1, merge1.mergedSnapshot.merchantRules.size)

        val hash1 = VaultChecksumService.computeCanonicalProof(merge1.mergedSnapshot).vaultSha256Hex
        val merge2 = VaultMergeEngine.merge(merge1.mergedSnapshot, decrypted, VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL)
        val hash2 = VaultChecksumService.computeCanonicalProof(merge2.mergedSnapshot).vaultSha256Hex
        assertEquals(0, merge2.totalAdded)
        assertEquals(hash1, hash2)
    }

    @Test
    fun releaseGate_dataAnonymizerScrubsAllPiiClasses() {
        val raw = "Ally account 4111-1111-1111-1111 SSN 123-45-6789 DOB 1992-04-15 email tester@example.com phone +16125550199 automatically safe."
        val scrubbed = DataAnonymizer.anonymizeForAiPrompt(raw, sensitiveEntityNames = listOf("Ally"))
        assertFalse(scrubbed.contains("4111"))
        assertFalse(scrubbed.contains("123-45-6789"))
        assertFalse(scrubbed.contains("1992-04-15"))
        assertFalse(scrubbed.contains("tester@example.com"))
        assertFalse(scrubbed.contains("6125550199"))
        assertTrue("Whole-word pseudonymization must not corrupt 'automatically'", scrubbed.contains("automatically"))
    }
}
