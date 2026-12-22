// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.ProfileDraft
import com.whimsafe.app.domain.SetupBillDraft
import com.whimsafe.app.domain.SetupStep
import com.whimsafe.app.security.DataAnonymizer
import com.whimsafe.app.security.PasswordHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InitialSetupEdgeCasesTest {

    private val today = LocalDate.of(2026, 12, 3)

    @Test
    fun dobValidationHandlesLeapYearsFutureDatesAndUnderage() {
        assertNull(InitialSetupStateMachine.validateDob("2000-02-29", today))
        assertNotNull(InitialSetupStateMachine.validateDob("2023-02-29", today)) // non-leap year
        assertNotNull(InitialSetupStateMachine.validateDob("2099-01-01", today)) // future
        assertNotNull(InitialSetupStateMachine.validateDob("2015-05-01", today)) // underage
        assertNotNull(InitialSetupStateMachine.validateDob("1850-01-01", today)) // >120 yrs
    }

    @Test
    fun passwordPolicyRejectsWhitespaceOnlyAndShortPasswords() {
        assertNotNull(PasswordHasher.validatePasswordPolicy("          ".toCharArray()))
        assertNotNull(PasswordHasher.validatePasswordPolicy("Short1!".toCharArray()))
        assertNotNull(PasswordHasher.validatePasswordPolicy("alllettersonly".toCharArray()))
        assertNull(PasswordHasher.validatePasswordPolicy("Str0ngPass!2026".toCharArray()))
    }

    @Test
    fun backNavigationPreservesDraftWithoutLosingData() {
        val draft = ProfileDraft("Jacob Haapoja", "jacob@example.com", "VaultPass2026!", "VaultPass2026!", "1995-06-15", "123 Maple St", "Maplewood", "MN", "55109")
        val step2 = InitialSetupStateMachine.nextStep(InitialSetupState(profile = draft), today)
        val backTo1 = InitialSetupStateMachine.previousStep(step2)
        assertEquals(SetupStep.ACCOUNT_AND_PROFILE, backTo1.step)
        assertEquals("Jacob Haapoja", backTo1.profile.fullName)
        assertEquals("123 Maple St", backTo1.profile.streetAddress)
    }

    @Test
    fun pdfImporterRejectsCorruptEncryptedAndOversizedFilesSafely() {
        val corrupt = DocumentImportParser.importPdfBytes("NOT_A_PDF".toByteArray(), "bad.pdf", 1L)
        assertNotNull(corrupt.warning)
        assertTrue(corrupt.transactions.isEmpty())

        val encrypted = DocumentImportParser.importPdfBytes("%PDF-1.7 /Encrypt <<>>".toByteArray(), "locked.pdf", 1L)
        assertTrue(encrypted.warning?.contains("Password-protected", ignoreCase = true) == true)

        val oversized = DocumentImportParser.importPdfBytes(ByteArray(DocumentImportParser.MAX_PDF_BYTES + 10), "huge.pdf", 1L)
        assertTrue(oversized.warning?.contains("5 MB", ignoreCase = true) == true)
    }

    @Test
    fun financialsStepRejectsNegativeIncomeAndInvalidBillDueDay() {
        val badIncome = InitialSetupState(step = SetupStep.INCOME_BILLS_BUDGETS, monthlyNetIncomeCents = -100L)
        assertNotNull(InitialSetupStateMachine.validateFinancialsStep(badIncome))

        val badBill = InitialSetupState(
            step = SetupStep.INCOME_BILLS_BUDGETS,
            monthlyNetIncomeCents = 400_000L,
            importedBills = listOf(SetupBillDraft("Rent", 150_000L, dueDay = 42))
        )
        assertNotNull(InitialSetupStateMachine.validateFinancialsStep(badBill))
    }

    @Test
    fun dataAnonymizerRedactsDobFromPrompts() {
        val scrubbed = DataAnonymizer.redactPii("User DOB: 1995-06-15, SSN 123-45-6789")
        assertFalse(scrubbed.contains("1995-06-15"))
        assertTrue(scrubbed.contains("[DOB_REDACTED]"))
    }
}
