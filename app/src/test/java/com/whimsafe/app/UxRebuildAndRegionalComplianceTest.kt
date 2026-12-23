// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.domain.RegionalDateFormatter
import com.whimsafe.app.domain.RegionalDateOrder
import com.whimsafe.app.domain.SamplePdfStatementGenerator
import com.whimsafe.app.security.PasswordHasher
import com.whimsafe.app.security.PasswordStrengthTier
import com.whimsafe.app.ui.components.parseCurrencyInputToCents
import com.whimsafe.app.ui.components.sanitizeDecimalInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Locale
import java.util.Random
import java.util.zip.Deflater

/**
 * Joinery Break/Fix Lab 3-Round + E2E JUnit 4 suite covering the Ground-Up Mobile UX Rebuild:
 * - Regional compliance detection & auto-punctuated DOB (stored as ISO YYYY-MM-DD)
 * - Live complex Vault Password auto-verification sweep
 * - Randomized Sample PDF 1.4 statement generator & FlateDecode stream extraction
 * - Backspace-safe currency input parsing
 * - Budget strategy visual allocation preview parity
 */
class UxRebuildAndRegionalComplianceTest {

    private val today = LocalDate.of(2026, 12, 23)

    // --- Round 1: Intended Use ---

    @Test
    fun regionalComplianceEngine_detectsUsUkEuCanadaAndJapanProfiles() {
        val us = RegionalComplianceEngine.detectProfile(Locale.US)
        assertEquals(RegionalDateOrder.MDY, us.dateOrder)
        assertEquals("$", us.currencySymbol)
        assertEquals("ZIP Code", us.postalCodeLabel)
        assertTrue(us.complianceFramework.contains("NIST"))

        val uk = RegionalComplianceEngine.detectProfile(Locale.UK)
        assertEquals(RegionalDateOrder.DMY, uk.dateOrder)
        assertEquals("£", uk.currencySymbol)

        val de = RegionalComplianceEngine.detectProfile(Locale.GERMANY)
        assertEquals(RegionalDateOrder.DMY, de.dateOrder)
        assertEquals("€", de.currencySymbol)
        assertTrue(de.complianceFramework.contains("GDPR"))

        val ca = RegionalComplianceEngine.detectProfile(Locale.CANADA)
        assertEquals(RegionalDateOrder.YMD, ca.dateOrder)
        assertTrue(ca.complianceFramework.contains("PIPEDA"))

        val jp = RegionalComplianceEngine.detectProfile(Locale.JAPAN)
        assertEquals(RegionalDateOrder.YMD, jp.dateOrder)
    }

    @Test
    fun regionalDateFormatter_autoPunctuatesDigitsAndRoundTripsIsoAcrossAllOrders() {
        // US (MM/DD/YYYY)
        assertEquals("04/15/1992", RegionalDateFormatter.formatDigitsWithSlashes("04151992", RegionalDateOrder.MDY))
        assertEquals("1992-04-15", RegionalDateFormatter.digitsToIsoOrNull("04151992", RegionalDateOrder.MDY))
        assertEquals("04/15/1992", RegionalDateFormatter.isoToRegionalDisplay("1992-04-15", RegionalDateOrder.MDY))
        assertEquals("04151992", RegionalDateFormatter.isoToRawDigits("1992-04-15", RegionalDateOrder.MDY))

        // UK / EU (DD/MM/YYYY)
        assertEquals("15/04/1992", RegionalDateFormatter.formatDigitsWithSlashes("15041992", RegionalDateOrder.DMY))
        assertEquals("1992-04-15", RegionalDateFormatter.digitsToIsoOrNull("15041992", RegionalDateOrder.DMY))
        assertEquals("15/04/1992", RegionalDateFormatter.isoToRegionalDisplay("1992-04-15", RegionalDateOrder.DMY))

        // Japan / Canada (YYYY/MM/DD)
        assertEquals("1992/04/15", RegionalDateFormatter.formatDigitsWithSlashes("19920415", RegionalDateOrder.YMD))
        assertEquals("1992-04-15", RegionalDateFormatter.digitsToIsoOrNull("19920415", RegionalDateOrder.YMD))
        assertEquals("1992/04/15", RegionalDateFormatter.isoToRegionalDisplay("1992-04-15", RegionalDateOrder.YMD))
    }

    @Test
    fun livePasswordSweep_acceptsComplexPasswordAndRejectsIncompleteRulesImmediately() {
        val strong = PasswordHasher.evaluateLive(
            password = "Maple!River#2026".toCharArray(),
            confirmPassword = "Maple!River#2026".toCharArray(),
            usernameOrEmail = "jordan@example.com"
        )
        assertTrue(strong.isPolicyValid)
        assertTrue(strong.isReadyToSubmit)
        assertNull(strong.blockingReason)
        assertEquals(PasswordStrengthTier.VAULT_GRADE, strong.strengthTier)

        val missingSymbol = PasswordHasher.evaluateLive(
            password = "MapleRiver2026".toCharArray(),
            confirmPassword = "MapleRiver2026".toCharArray()
        )
        assertFalse(missingSymbol.hasSymbol)
        assertFalse(missingSymbol.isPolicyValid)
        assertNotNull(missingSymbol.blockingReason)
    }

    @Test
    fun randomSamplePdfGenerator_createsValidRandomizedPdfsThatImportCleanly() {
        val pdf1 = SamplePdfStatementGenerator.generate(random = Random(42L), referenceDate = today)
        val pdf2 = SamplePdfStatementGenerator.generate(random = Random(99L), referenceDate = today)

        assertTrue(pdf1.pdfBytes.take(8).toByteArray().toString(Charsets.ISO_8859_1).startsWith("%PDF-1.4"))
        assertNotEquals(pdf1.fileName, pdf2.fileName)

        val parsed = DocumentImportParser.importPdfBytes(pdf1.pdfBytes, pdf1.fileName, targetAccountId = 1L)
        assertNull("Unexpected PDF parser warning: ${parsed.warning}", parsed.warning)
        assertTrue("Expected >= 10 transactions, got ${parsed.transactions.size}", parsed.transactions.size >= 10)
        assertEquals("Expected 1 detected utility bill", 1, parsed.detectedBills.size)

        val attached = InitialSetupStateMachine.attachImportedDocument(InitialSetupState(), parsed)
        assertEquals(parsed.transactions.size, attached.importedTransactions.size)
        assertEquals(1, attached.importedBills.size)
    }

    // --- Round 2: Edge Cases ---

    @Test
    fun currencyInputHelpers_allowCleanBackspaceToEmptyAndStripSymbols() {
        assertNull(parseCurrencyInputToCents(""))
        assertNull(parseCurrencyInputToCents("   "))
        assertEquals(245_050L, parseCurrencyInputToCents("$2,450.50"))
        assertEquals(120_000L, parseCurrencyInputToCents("£1,200"))
        assertEquals("", sanitizeDecimalInput(""))
        assertEquals("123.45", sanitizeDecimalInput("$123.4567"))
    }

    @Test
    fun liveDobSweep_catchesInvalidMonthAndDayMidEntryBeforeAll8Digits() {
        val badMonthUs = RegionalDateFormatter.validateLiveDobDigits("15", RegionalDateOrder.MDY, today)
        assertFalse(badMonthUs.isValid)
        assertTrue(badMonthUs.helperOrErrorMessage.contains("Month must be 01–12"))

        val badDayUs = RegionalDateFormatter.validateLiveDobDigits("0439", RegionalDateOrder.MDY, today)
        assertFalse(badDayUs.isValid)
        assertTrue(badDayUs.helperOrErrorMessage.contains("Day must be 01–31"))

        val leapValid = RegionalDateFormatter.validateLiveDobDigits("02292000", RegionalDateOrder.MDY, today)
        assertTrue(leapValid.isValid)
        assertEquals("2000-02-29", leapValid.isoDateOrNull)

        val nonLeap = RegionalDateFormatter.validateLiveDobDigits("02292023", RegionalDateOrder.MDY, today)
        assertFalse(nonLeap.isValid)
    }

    @Test
    fun flateDecodeCompressedPdfStream_extractsTransactionsAndBillsSafely() {
        val content = "BT (2026-12-01 Starbucks Coffee -6.75) Tj (Amount Due: $142.50) Tj (Due Date: 2026-12-20) Tj ET"
        val deflater = Deflater()
        deflater.setInput(content.toByteArray(Charsets.ISO_8859_1))
        deflater.finish()
        val compOut = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) compOut.write(buf, 0, n)
        }
        deflater.end()

        val pdfOut = ByteArrayOutputStream()
        pdfOut.write("%PDF-1.4\n1 0 obj\n<< /Filter /FlateDecode /Length ${compOut.size()} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        pdfOut.write(compOut.toByteArray())
        pdfOut.write("\nendstream\nendobj\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))

        val res = DocumentImportParser.importPdfBytes(pdfOut.toByteArray(), "Compressed_Utility.pdf", 1L)
        assertEquals(1, res.transactions.size)
        assertEquals(1, res.detectedBills.size)
        assertEquals(14_250L, res.detectedBills.first().amountCents)
    }

    // --- Round 3: Adversarial Checks ---

    @Test
    fun passwordSweep_warnsNonBlockinglyOnWeakPatternsAndBlocksUsernameOverlap() {
        val weakWord = PasswordHasher.evaluateLive("Password2026!#".toCharArray())
        assertFalse(weakWord.noWeakPattern)
        assertNotNull(weakWord.advisoryWarning)
        assertEquals(PasswordStrengthTier.FAIR, weakWord.strengthTier)
        assertTrue("Weak pattern should warn non-blockingly", weakWord.isPolicyValid)
        assertNull(weakWord.blockingReason)

        val repeated = PasswordHasher.evaluateLive("Aaaa1234!@#\$".toCharArray())
        assertFalse(repeated.noWeakPattern)
        assertNotNull(repeated.advisoryWarning)
        assertEquals(PasswordStrengthTier.FAIR, repeated.strengthTier)
        assertTrue("Repeated-char pattern should warn non-blockingly", repeated.isPolicyValid)

        val userOverlap = PasswordHasher.evaluateLive(
            password = "Jordan!Secure#99".toCharArray(),
            usernameOrEmail = "jordan@example.com"
        )
        assertFalse(userOverlap.noUsernameOverlap)
        assertFalse(userOverlap.isPolicyValid)
    }

    @Test
    fun budgetStrategyPreviews_sumTo100AndDifferentiateAllThreeOptions() {
        val previews = BudgetStrategy.entries.map { it.allocationPreview() }
        previews.forEach { p ->
            assertEquals(100, p.needsPct + p.wantsPct + p.savingsPct + p.extraDebtPct)
            assertTrue(p.explanation.isNotBlank())
        }
        assertTrue(BudgetStrategy.DEBT_CRUSHER.allocationPreview().extraDebtPct > BudgetStrategy.BALANCED_50_30_20.allocationPreview().extraDebtPct)
        assertTrue(BudgetStrategy.WHIM_MAXIMIZER.allocationPreview().wantsPct > BudgetStrategy.BALANCED_50_30_20.allocationPreview().wantsPct)
    }
}
