// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.security

/**
 * Shared Local PII Redaction & Pseudonymization Engine (Single Source of Truth for Android & iOS).
 *
 * Strips sensitive personal and banking identifiers BEFORE any prompt, bank statement,
 * or transaction text is passed to an on-device LLM or diagnostic log.
 */
object DataAnonymizer {

    private val cardNumberRegex = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val ssnRegex = Regex("""\b\d{3}[-\s]\d{2}[-\s]\d{4}\b""")
    private val dobRegex = Regex("""(?i)\b(?:dob|date\s+of\s+birth|born)[:\s]*\d{4}-\d{2}-\d{2}\b""")
    private val ibanRegex = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b""")
    private val accountRoutingRegex = Regex(
        """(?i)\b(?:acct|account|routing|iban|card|ending\s+in)(?:\s+(?:number|num|no\.?))?[\s#:.-]*[A-Z0-9*]{4,24}\b"""
    )
    private val emailRegex = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val phoneRegex = Regex(
        """(?<!\d)(?:\+\d{1,3}\d{9,12}|(?:\+?1[\s.-]?)?\(?\d{3}\)?[\s.-]\d{3}[\s.-]\d{4})(?!\d)"""
    )

    fun redactPii(input: String): String {
        if (input.isBlank()) return input
        var out = input
        out = ssnRegex.replace(out, "[SSN_REDACTED]")
        out = dobRegex.replace(out, "[DOB_REDACTED]")
        out = ibanRegex.replace(out, "[IBAN_REDACTED]")
        out = cardNumberRegex.replace(out, "[CARD_REDACTED]")
        out = accountRoutingRegex.replace(out, "[ACCOUNT_REDACTED]")
        out = emailRegex.replace(out, "[EMAIL_REDACTED]")
        out = phoneRegex.replace(out, "[PHONE_REDACTED]")
        return out
    }

    fun anonymizeForAiPrompt(
        prompt: String,
        sensitiveEntityNames: List<String> = emptyList()
    ): String {
        var sanitized = redactPii(prompt)
        sensitiveEntityNames
            .map { it.trim() }
            .filter { it.length >= 3 }
            .distinctBy { it.lowercase() }
            .sortedByDescending { it.length }
            .forEachIndexed { index, entity ->
                val wordBoundaryRegex = Regex("""\b${Regex.escape(entity)}\b""", RegexOption.IGNORE_CASE)
                sanitized = wordBoundaryRegex.replace(sanitized, "Entity_${index + 1}")
            }
        return sanitized
    }
}
