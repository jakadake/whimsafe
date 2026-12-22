// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.ProfileDraft
import com.whimsafe.app.domain.SetupStep
import com.whimsafe.app.security.PasswordHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InitialSetupAndAuthTest {

    private val today = LocalDate.of(2026, 12, 3)

    private fun validProfile() = ProfileDraft(
        fullName = "Jacob Haapoja",
        usernameOrEmail = "jacob@example.com",
        password = "VaultPassword2026!",
        confirmPassword = "VaultPassword2026!",
        dateOfBirthIso = "1995-06-15",
        streetAddress = "123 Maple St",
        city = "Maplewood",
        stateRegion = "MN",
        postalCode = "55109"
    )

    @Test
    fun setupWizardAdvancesThroughAllFourStepsWhenValid() {
        var state = InitialSetupState(profile = validProfile(), monthlyNetIncomeCents = 500_000L)
        state = InitialSetupStateMachine.nextStep(state, today)
        assertEquals(SetupStep.BANKS_AND_DOCUMENTS, state.step)
        assertNull(state.validationError)

        state = InitialSetupStateMachine.nextStep(state, today)
        assertEquals(SetupStep.INCOME_BILLS_BUDGETS, state.step)

        state = InitialSetupStateMachine.nextStep(state, today)
        assertEquals(SetupStep.REVIEW_AND_FINISH, state.step)
    }

    @Test
    fun pbkdf2HashesAndVerifiesPasswordsWithUniqueSalts() {
        val salt1 = PasswordHasher.generateSalt()
        val salt2 = PasswordHasher.generateSalt()
        val hash1 = PasswordHasher.hashPassword("VaultPassword2026!".toCharArray(), salt1, iterations = 10_000)
        val hash2 = PasswordHasher.hashPassword("VaultPassword2026!".toCharArray(), salt2, iterations = 10_000)

        assertFalse(hash1.contentEquals(hash2))
        assertTrue(PasswordHasher.verifyPassword("VaultPassword2026!".toCharArray(), salt1, hash1, iterations = 10_000))
        assertFalse(PasswordHasher.verifyPassword("WrongPassword2026!".toCharArray(), salt1, hash1, iterations = 10_000))
    }

    @Test
    fun pdfStatementAndBillParserExtractsDueAmountAndTransactions() {
        val samplePdfText = "Monthly Utility Bill\nAmount Due: $128.45\nDue Date: 2026-12-18\n" +
            "2026-12-01 Starbucks Coffee -7.45\n2026-12-02 Trader Joe's -84.20"
        val result = DocumentImportParser.parseExtractedPdfText(samplePdfText, "Electric_Bill.pdf", targetAccountId = 1L)
        assertEquals(1, result.detectedBills.size)
        assertEquals(12_845L, result.detectedBills.first().amountCents)
        assertEquals(18, result.detectedBills.first().dueDayOfMonth)
        assertEquals(2, result.transactions.size)
    }
}
