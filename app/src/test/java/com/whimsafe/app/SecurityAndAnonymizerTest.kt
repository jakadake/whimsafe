// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.security.DataAnonymizer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAndAnonymizerTest {

    @Test
    fun redactsCardNumbersSsnsAccountsEmailsAndPhones() {
        val sensitive = "Paid Chase Visa 4532-1234-5678-9012 from Acct #9876543210, " +
            "SSN 123-45-6789, email alex.smith@example.com, phone (612) 555-0199."
        val redacted = DataAnonymizer.redactPii(sensitive)

        assertFalse(redacted.contains("4532"))
        assertFalse(redacted.contains("9876543210"))
        assertFalse(redacted.contains("123-45-6789"))
        assertFalse(redacted.contains("alex.smith@example.com"))
        assertFalse(redacted.contains("555-0199"))

        assertTrue(redacted.contains("[CARD_REDACTED]"))
        assertTrue(redacted.contains("[ACCOUNT_REDACTED]"))
        assertTrue(redacted.contains("[SSN_REDACTED]"))
        assertTrue(redacted.contains("[EMAIL_REDACTED]"))
        assertTrue(redacted.contains("[PHONE_REDACTED]"))
    }

    @Test
    fun redactsLabeledAccountAndRoutingNumbersWithNumberWord() {
        val raw = "Transfer from Account Number: 123456789 to Routing Number: 021000021"
        val redacted = DataAnonymizer.redactPii(raw)
        assertFalse(redacted.contains("123456789"))
        assertFalse(redacted.contains("021000021"))
        assertTrue(redacted.contains("[ACCOUNT_REDACTED]"))
    }

    @Test
    fun redactsUnlabeledIbanSpacedSsnAndCompactE164Phone() {
        val raw = "Wire to DE89370400440532013000, SSN 123 45 6789, tel +16125550199"
        val redacted = DataAnonymizer.redactPii(raw)
        assertFalse(redacted.contains("DE89370400440532013000"))
        assertFalse(redacted.contains("123 45 6789"))
        assertFalse(redacted.contains("16125550199"))
        assertTrue(redacted.contains("[IBAN_REDACTED]"))
        assertTrue(redacted.contains("[SSN_REDACTED]"))
        assertTrue(redacted.contains("[PHONE_REDACTED]"))
    }

    @Test
    fun anonymizeForAiPromptUsesWordBoundariesAndPreservesUnrelatedWords() {
        val prompt = "Ally Bank pays bills automatically and finally saves $2,485."
        val anonymized = DataAnonymizer.anonymizeForAiPrompt(
            prompt = prompt,
            sensitiveEntityNames = listOf("Ally", "Ally Bank")
        )

        assertFalse(Regex("\bAlly\b", RegexOption.IGNORE_CASE).containsMatchIn(anonymized))
        assertTrue(anonymized.contains("automatically"))
        assertTrue(anonymized.contains("finally"))
        assertTrue(anonymized.contains("$2,485"))
        assertTrue(anonymized.contains("Entity_1"))
    }

    @Test
    fun statementParserNeutralizesCsvFormulaInjection() {
        val sanitized = com.whimsafe.app.domain.StatementParser.sanitizeMerchant("=cmd|' /C calc'!A0")
        assertFalse(sanitized.startsWith("="))
        assertFalse(sanitized.startsWith("+"))
        assertFalse(sanitized.startsWith("@"))
    }
}
