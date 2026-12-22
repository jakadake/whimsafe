// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

/**
 * Local PII Redaction & Pseudonymization Engine.
 *
 * Strips sensitive personal and banking identifiers BEFORE any prompt, bank statement,
 * or transaction text is passed to an on-device LLM (Gemini Nano / MediaPipe) or any
 * future external connector. Enforces PCI-DSS / GLBA / GDPR data-minimization principles.
 */
object DataAnonymizer {

    // Matches 13-19 digit PANs / card numbers with optional spaces or hyphens
    private val cardNumberRegex = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    // Matches US SSNs with hyphens or spaces (XXX-XX-XXXX or XXX XX XXXX)
    private val ssnRegex = Regex("""\b\d{3}[-\s]\d{2}[-\s]\d{4}\b""")
    private val dobRegex = Regex("""(?i)\b(?:dob|date\s+of\s+birth|born)[:\s]*\d{4}-\d{2}-\d{2}\b""")
    // Matches international IBANs (2-letter country + 2 check digits + 11-30 alphanumeric BBAN)
    private val ibanRegex = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b""")
    // Matches labeled account / routing / card numbers including optional "number"/"no."/"#" words
    private val accountRoutingRegex = Regex(
        """(?i)\b(?:acct|account|routing|iban|card|ending\s+in)(?:\s+(?:number|num|no\.?))?[\s#:.-]*[A-Z0-9*]{4,24}\b"""
    )
    // Matches email addresses
    private val emailRegex = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    // Matches US/international phone numbers (formatted or compact E.164 like +16125550199)
    private val phoneRegex = Regex(
        """(?<!\d)(?:\+\d{1,3}\d{9,12}|(?:\+?1[\s.-]?)?\(?\d{3}\)?[\s.-]\d{3}[\s.-]\d{4})(?!\d)"""
    )

    /**
     * Redacts all raw PII and financial account/card numbers from arbitrary text.
     */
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

    /**
     * Pseudonymizes institution/account names (e.g. "Chase", "Ally Bank", "Sapphire Rewards")
     * using whole-word boundaries so unrelated English words (e.g. "automatically") are never corrupted,
     * while redacting all raw PII.
     */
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
