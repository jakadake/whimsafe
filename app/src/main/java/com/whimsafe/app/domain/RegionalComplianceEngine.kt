// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import java.time.LocalDate
import java.util.Locale

/**
 * Regional date ordering used for user-facing entry and display while the encrypted SQLCipher
 * vault always stores canonical ISO-8601 (`YYYY-MM-DD`) dates internally.
 *
 * Joinery Seam Invariant:
 * Separating input/display order from storage format keeps `UserProfileEntity`, `DataAnonymizer`,
 * and `.whimsafe` backups globally portable regardless of the user's device locale.
 */
enum class RegionalDateOrder(
    val patternLabel: String,
    val exampleDigits: String,
    val exampleFormatted: String
) {
    MDY("MM/DD/YYYY", "04151992", "04/15/1992"),
    DMY("DD/MM/YYYY", "15041992", "15/04/1992"),
    YMD("YYYY/MM/DD", "19920415", "1992/04/15")
}

/**
 * Locale-derived regional formatting and privacy/security compliance profile.
 * Configures date entry/display, address labels, currency symbol, and local security disclosures
 * automatically for the jurisdiction where WhimSafe is running.
 */
data class RegionalSecurityProfile(
    val countryCode: String,
    val regionDisplayName: String,
    val dateOrder: RegionalDateOrder,
    val currencySymbol: String,
    val stateRegionLabel: String,
    val stateRegionExample: String,
    val postalCodeLabel: String,
    val postalCodeExample: String,
    val complianceFramework: String,
    val complianceSummary: String,
    val minPasswordLength: Int = 12,
    val autoLockTimeoutSeconds: Int = 60,
    val requiresLocalOnlySovereignty: Boolean = true
)

/** Real-time keystroke validation result for digits-only regional DOB input. */
data class RegionalDobAudit(
    val rawDigits: String,
    val formattedDisplay: String,
    val isoDateOrNull: String?,
    val isComplete: Boolean,
    val isValid: Boolean,
    val helperOrErrorMessage: String
)

/**
 * Pure-Kotlin regional compliance & locale profile detector.
 * Injectable [Locale] parameter allows deterministic JVM unit testing across US, UK, EU, CA, AU,
 * and APAC regions without requiring an Android Context.
 */
object RegionalComplianceEngine {

    private val euEeaCountries = setOf(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IS",
        "IE", "IT", "LV", "LI", "LT", "LU", "MT", "NL", "NO", "PL", "PT", "RO", "SK", "SI",
        "ES", "SE", "CH"
    )

    fun detectProfile(locale: Locale = Locale.getDefault()): RegionalSecurityProfile {
        val cc = locale.country.uppercase(Locale.US).ifBlank { "US" }
        return when {
            cc == "US" -> RegionalSecurityProfile(
                countryCode = "US",
                regionDisplayName = "United States",
                dateOrder = RegionalDateOrder.MDY,
                currencySymbol = "$",
                stateRegionLabel = "State",
                stateRegionExample = "e.g. MN",
                postalCodeLabel = "ZIP Code",
                postalCodeExample = "e.g. 55109",
                complianceFramework = "US — NIST SP 800-63B / GLBA / CCPA",
                complianceSummary = "100% on-device AES-256 SQLCipher vault, 210k PBKDF2-HMAC-SHA256, StrongBox/TEE Keystore, FLAG_SECURE, and zero cloud financial storage."
            )
            cc == "GB" -> RegionalSecurityProfile(
                countryCode = "GB",
                regionDisplayName = "United Kingdom",
                dateOrder = RegionalDateOrder.DMY,
                currencySymbol = "£",
                stateRegionLabel = "County / Region",
                stateRegionExample = "e.g. Greater London",
                postalCodeLabel = "Postcode",
                postalCodeExample = "e.g. SW1A 1AA",
                complianceFramework = "UK — UK GDPR / FCA / NCSC",
                complianceSummary = "Data minimization by design: all personal finance data stays encrypted on-device with zero third-party cloud telemetry or tracking."
            )
            cc in euEeaCountries -> RegionalSecurityProfile(
                countryCode = cc,
                regionDisplayName = locale.getDisplayCountry(Locale.ENGLISH).ifBlank { "European Union" },
                dateOrder = RegionalDateOrder.DMY,
                currencySymbol = "€",
                stateRegionLabel = "Region / State",
                stateRegionExample = "e.g. Bavaria",
                postalCodeLabel = "Postal Code",
                postalCodeExample = "e.g. 80331",
                complianceFramework = "EU/EEA — GDPR Art. 25 & PSD2/SCA Local Vault",
                complianceSummary = "Privacy-by-design local sovereignty: zero cross-border transfers, zero cloud profiling, biometric/hardware-backed local encryption."
            )
            cc == "CA" -> RegionalSecurityProfile(
                countryCode = "CA",
                regionDisplayName = "Canada",
                dateOrder = RegionalDateOrder.YMD,
                currencySymbol = "CA$",
                stateRegionLabel = "Province",
                stateRegionExample = "e.g. ON",
                postalCodeLabel = "Postal Code",
                postalCodeExample = "e.g. K1A 0B1",
                complianceFramework = "Canada — PIPEDA / OSFI Local Vault",
                complianceSummary = "Local-first encrypted storage with zero unconsented disclosure, 12+ character complex vault key, and automatic 60-second idle lock."
            )
            cc == "AU" || cc == "NZ" -> RegionalSecurityProfile(
                countryCode = cc,
                regionDisplayName = if (cc == "AU") "Australia" else "New Zealand",
                dateOrder = RegionalDateOrder.DMY,
                currencySymbol = if (cc == "AU") "A$" else "NZ$",
                stateRegionLabel = "State / Territory",
                stateRegionExample = if (cc == "AU") "e.g. NSW" else "e.g. Auckland",
                postalCodeLabel = "Postcode",
                postalCodeExample = if (cc == "AU") "e.g. 2000" else "e.g. 1010",
                complianceFramework = "$cc — Privacy Act / CDR Local-First Vault",
                complianceSummary = "Strict on-device encryption with zero cloud bank-credential storage and full user portability via encrypted .whimsafe backups."
            )
            cc in setOf("JP", "KR", "CN", "TW") -> RegionalSecurityProfile(
                countryCode = cc,
                regionDisplayName = locale.getDisplayCountry(Locale.ENGLISH).ifBlank { "Asia-Pacific" },
                dateOrder = RegionalDateOrder.YMD,
                currencySymbol = when (cc) {
                    "JP" -> "¥"
                    "KR" -> "₩"
                    else -> "¥"
                },
                stateRegionLabel = "Prefecture / Region",
                stateRegionExample = "e.g. Tokyo",
                postalCodeLabel = "Postal Code",
                postalCodeExample = "e.g. 100-0001",
                complianceFramework = "APAC — APPI / Local-First Encrypted Vault",
                complianceSummary = "All financial records remain encrypted on-device under hardware-backed AES-256 with zero network permissions."
            )
            else -> RegionalSecurityProfile(
                countryCode = cc,
                regionDisplayName = locale.getDisplayCountry(Locale.ENGLISH).ifBlank { "International" },
                dateOrder = RegionalDateOrder.DMY,
                currencySymbol = "$",
                stateRegionLabel = "State / Region",
                stateRegionExample = "e.g. Region",
                postalCodeLabel = "Postal Code",
                postalCodeExample = "e.g. 10001",
                complianceFramework = "International — ISO 27001 / NIST Local Vault",
                complianceSummary = "Hardware-backed AES-256 encryption, zero cloud storage, and strict offline privacy controls."
            )
        }
    }
}

/**
 * Digits-only regional date auto-formatter and ISO-8601 (`YYYY-MM-DD`) converter.
 * Users never type slashes or dashes; punctuation is inserted automatically according to locale.
 */
object RegionalDateFormatter {

    /** Filters input to at most 8 ASCII digits (`0..9`). */
    fun sanitizeDigits(input: String): String = input.filter { it in '0'..'9' }.take(8)

    /** Formats up to 8 digits with regional `/` separators (e.g. `"04151992"` -> `"04/15/1992"`). */
    fun formatDigitsWithSlashes(rawDigits: String, order: RegionalDateOrder): String {
        val d = sanitizeDigits(rawDigits)
        if (d.isEmpty()) return ""
        return when (order) {
            RegionalDateOrder.MDY, RegionalDateOrder.DMY -> buildString {
                for (i in d.indices) {
                    if (i == 2 || i == 4) append('/')
                    append(d[i])
                }
            }
            RegionalDateOrder.YMD -> buildString {
                for (i in d.indices) {
                    if (i == 4 || i == 6) append('/')
                    append(d[i])
                }
            }
        }
    }

    /** Converts 8 regional digits into canonical ISO `YYYY-MM-DD`, or `null` if incomplete. */
    fun digitsToIsoOrNull(rawDigits: String, order: RegionalDateOrder): String? {
        val d = sanitizeDigits(rawDigits)
        if (d.length != 8) return null
        val (year, month, day) = when (order) {
            RegionalDateOrder.MDY -> Triple(d.substring(4, 8), d.substring(0, 2), d.substring(2, 4))
            RegionalDateOrder.DMY -> Triple(d.substring(4, 8), d.substring(2, 4), d.substring(0, 2))
            RegionalDateOrder.YMD -> Triple(d.substring(0, 4), d.substring(4, 6), d.substring(6, 8))
        }
        return "$year-$month-$day"
    }

    /** Converts stored ISO `YYYY-MM-DD` to user-facing regional display (e.g. `04/15/1992`). */
    fun isoToRegionalDisplay(isoYyyyMmDd: String, order: RegionalDateOrder): String {
        val digits = isoToRawDigits(isoYyyyMmDd, order)
        return if (digits.length == 8) formatDigitsWithSlashes(digits, order) else isoYyyyMmDd
    }

    /** Converts stored ISO `YYYY-MM-DD` back into 8 raw regional digits for editing. */
    fun isoToRawDigits(isoYyyyMmDd: String, order: RegionalDateOrder): String {
        val trimmed = isoYyyyMmDd.trim()
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) return ""
        val y = trimmed.substring(0, 4)
        val m = trimmed.substring(5, 7)
        val d = trimmed.substring(8, 10)
        return when (order) {
            RegionalDateOrder.MDY -> "$m$d$y"
            RegionalDateOrder.DMY -> "$d$m$y"
            RegionalDateOrder.YMD -> "$y$m$d"
        }
    }

    /**
     * Real-time keystroke sweep for regional DOB digits: flags impossible months (`00` or `>12`)
     * or days (`00` or `>31`) immediately as typed, without waiting for form submission.
     */
    fun validateLiveDobDigits(
        rawDigits: String,
        order: RegionalDateOrder,
        today: LocalDate = LocalDate.now()
    ): RegionalDobAudit {
        val d = sanitizeDigits(rawDigits)
        val formatted = formatDigitsWithSlashes(d, order)
        if (d.isEmpty()) {
            return RegionalDobAudit(
                rawDigits = "",
                formattedDisplay = "",
                isoDateOrNull = null,
                isComplete = false,
                isValid = false,
                helperOrErrorMessage = "Enter digits only (${order.patternLabel}, e.g. ${order.exampleFormatted})"
            )
        }

        // Catch impossible month or day as soon as the 2-digit segment is typed
        when (order) {
            RegionalDateOrder.MDY -> {
                if (d.length >= 2) {
                    val m = d.substring(0, 2).toInt()
                    if (m !in 1..12) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Month must be 01–12 (${order.patternLabel}).")
                    }
                }
                if (d.length >= 4) {
                    val day = d.substring(2, 4).toInt()
                    if (day !in 1..31) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Day must be 01–31 (${order.patternLabel}).")
                    }
                }
            }
            RegionalDateOrder.DMY -> {
                if (d.length >= 2) {
                    val day = d.substring(0, 2).toInt()
                    if (day !in 1..31) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Day must be 01–31 (${order.patternLabel}).")
                    }
                }
                if (d.length >= 4) {
                    val m = d.substring(2, 4).toInt()
                    if (m !in 1..12) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Month must be 01–12 (${order.patternLabel}).")
                    }
                }
            }
            RegionalDateOrder.YMD -> {
                if (d.length >= 6) {
                    val m = d.substring(4, 6).toInt()
                    if (m !in 1..12) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Month must be 01–12 (${order.patternLabel}).")
                    }
                }
                if (d.length == 8) {
                    val day = d.substring(6, 8).toInt()
                    if (day !in 1..31) {
                        return RegionalDobAudit(d, formatted, null, false, false, "Day must be 01–31 (${order.patternLabel}).")
                    }
                }
            }
        }

        if (d.length < 8) {
            return RegionalDobAudit(
                rawDigits = d,
                formattedDisplay = formatted,
                isoDateOrNull = null,
                isComplete = false,
                isValid = false,
                helperOrErrorMessage = "${d.length}/8 digits • Format: ${order.patternLabel}"
            )
        }

        val iso = digitsToIsoOrNull(d, order)!!
        val err = InitialSetupStateMachine.validateDob(iso, today)
        return if (err == null) {
            RegionalDobAudit(
                rawDigits = d,
                formattedDisplay = formatted,
                isoDateOrNull = iso,
                isComplete = true,
                isValid = true,
                helperOrErrorMessage = "Valid (${order.patternLabel} • stored securely as $iso)"
            )
        } else {
            RegionalDobAudit(
                rawDigits = d,
                formattedDisplay = formatted,
                isoDateOrNull = null,
                isComplete = true,
                isValid = false,
                helperOrErrorMessage = err
            )
        }
    }
}
