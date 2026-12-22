// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedStatementResult(
    val transactions: List<TransactionEntity>,
    val skippedRows: Int,
    val totalInflowCents: Long,
    val totalOutflowCents: Long,
    val frivolousSpendCents: Long,
    /** IDs of learned [MerchantRuleEntity] entries that matched during this parse (for hitCount tracking). */
    val matchedRuleIds: List<Long> = emptyList()
)

/**
 * Ultra-fast, 100% on-device bank statement parser supporting CSV/TSV exports from
 * Chase, Bank of America, Capital One, Ally, Amex, Wells Fargo, and pasted statement lines.
 *
 * Phase 2 Milestone 2 upgrades:
 * - Applies On-Device Merchant Learning Dictionary ([MerchantDictionaryEngine], #19) in `<1ms`
 *   BEFORE default regex rules so user overrides always win.
 * - Parses real CSV date columns (`YYYY-MM-DD`, `MM/DD/YYYY`, `M/D/YYYY`, `YYYY/MM/DD`) to UTC
 *   noon epoch milliseconds for accurate ±3-day Whim reconciliation (#9), falling back safely
 *   when no date column is present.
 * - Stamps each parsed row with `source = TransactionSource.IMPORTED_STATEMENT` and a deterministic
 *   `importFingerprint` (including a per-batch occurrence counter so two distinct identical coffees
 *   in one CSV both import cleanly while re-importing the same CSV skips both as exact duplicates).
 */
object StatementParser {

    const val MAX_CSV_CHARS = 2_000_000
    const val MAX_ROWS = 5_000

    private val dateFormatters: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/yyyy"),
        DateTimeFormatter.ofPattern("M-d-yyyy"),
        DateTimeFormatter.ofPattern("yyyy/M/d")
    )

    private val categoryRules: List<Pair<Regex, Pair<String, Boolean>>> = listOf(
        Regex("starbucks|dunkin|coffee|cafe|boba|bakery", RegexOption.IGNORE_CASE) to ("Dining & Coffee" to true),
        Regex("doordash|ubereats|grubhub|postmates|chipotle|mcdonald|wendy|taco bell|pizza|restaurant|diner|bar|pub", RegexOption.IGNORE_CASE) to ("Dining & Coffee" to true),
        Regex("amazon|target|best buy|apple store|etsy|nike|sephora|steam|playstation|xbox|impulse|boutique", RegexOption.IGNORE_CASE) to ("Impulse & Fun" to true),
        Regex("netflix|spotify|hulu|disney|hbo|max|youtube|audible|patreon|prime", RegexOption.IGNORE_CASE) to ("Subscriptions" to true),
        Regex("trader joe|whole foods|kroger|aldi|costco|safeway|publix|walmart grocery|market", RegexOption.IGNORE_CASE) to ("Groceries" to false),
        Regex("shell|chevron|exxon|bp |gas|fuel|uber trip|lyft|metro|transit|parking", RegexOption.IGNORE_CASE) to ("Gas & Transit" to false),
        Regex("rent|mortgage|electric|water|utility|comcast|xfinity|verizon|t-mobile|att|insurance", RegexOption.IGNORE_CASE) to ("Bills & Utilities" to false),
        Regex("payroll|direct dep|salary|gusto|adp|venmo cashout|refund", RegexOption.IGNORE_CASE) to ("Income" to false),
        Regex("payment thank you|autopay|nelnet|navient|loan", RegexOption.IGNORE_CASE) to ("Debt Payment" to false)
    )

    fun parseCsv(
        rawText: String,
        targetAccountId: Long,
        learnedRules: List<MerchantRuleEntity> = emptyList()
    ): ParsedStatementResult {
        val cleanedRaw = rawText.take(MAX_CSV_CHARS).removePrefix("\uFEFF")
        val lines = cleanedRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return ParsedStatementResult(emptyList(), 0, 0L, 0L, 0L)
        }

        val delimiter = if (lines.first().count { it == '\t' } > lines.first().count { it == ',' }) '\t' else ','
        val transactions = mutableListOf<TransactionEntity>()
        val matchedRuleIds = mutableListOf<Long>()
        val occurrenceCounts = mutableMapOf<String, Int>()
        var skipped = 0
        var inflow = 0L
        var outflow = 0L
        var frivolous = 0L

        var debitColIdx = -1
        var creditColIdx = -1
        if (looksLikeHeader(lines.first())) {
            val headerCols = splitCsvLine(lines.first(), delimiter).map { it.lowercase() }
            debitColIdx = headerCols.indexOfFirst { it.contains("debit") || it.contains("withdrawal") }
            creditColIdx = headerCols.indexOfFirst { it.contains("credit") || it.contains("deposit") }
        }

        val now = System.currentTimeMillis()

        for (i in lines.indices.take(MAX_ROWS)) {
            if (looksLikeHeader(lines[i])) continue

            val cols = splitCsvLine(lines[i], delimiter)
            if (cols.size < 2) {
                skipped++
                continue
            }

            val amountDouble = extractSignedAmount(cols, debitColIdx, creditColIdx)
            if (amountDouble == null || amountDouble == 0.0) {
                skipped++
                continue
            }

            val merchant = extractMerchant(cols)
            val amountCents = (abs(amountDouble) * 100.0).roundToLong()
            val matchedRule = MerchantDictionaryEngine.matchLearnedRule(merchant, learnedRules)
            val (category, isFriv) = if (matchedRule != null) {
                if (matchedRule.id > 0L) matchedRuleIds.add(matchedRule.id)
                matchedRule.category to matchedRule.isFrivolous
            } else {
                classifyMerchant(merchant, amountDouble)
            }

            val txType = when {
                amountDouble > 0 && (category == "Income" || creditColIdx >= 0 || cols.any { it.contains("credit", true) || it.contains("deposit", true) }) -> TransactionType.INCOME
                category == "Debt Payment" -> TransactionType.DEBT_PAYMENT
                else -> TransactionType.EXPENSE
            }

            if (txType == TransactionType.INCOME) {
                inflow += amountCents
            } else {
                outflow += amountCents
                if (isFriv) frivolous += amountCents
            }

            val parsedEpochMs = extractDateEpochMs(cols) ?: (now - (i * 3_600_000L))
            val normMerchant = MerchantDictionaryEngine.normalizeMerchant(merchant)
            val batchKey = "$targetAccountId|${parsedEpochMs / 86_400_000L}|$normMerchant|$amountCents|${txType.name}"
            val occIndex = occurrenceCounts[batchKey] ?: 0
            occurrenceCounts[batchKey] = occIndex + 1

            val fingerprint = TransactionReconciler.computeImportFingerprint(
                accountId = targetAccountId,
                epochMs = parsedEpochMs,
                merchant = merchant,
                amountCents = amountCents,
                type = txType,
                occurrenceIndex = occIndex
            )

            transactions.add(
                TransactionEntity(
                    accountId = targetAccountId,
                    merchant = merchant,
                    category = category,
                    amountCents = amountCents,
                    type = txType,
                    isFrivolous = isFriv && txType == TransactionType.EXPENSE,
                    epochMs = parsedEpochMs,
                    source = TransactionSource.IMPORTED_STATEMENT,
                    isReconciled = false,
                    importFingerprint = fingerprint
                )
            )
        }

        return ParsedStatementResult(
            transactions = transactions,
            skippedRows = skipped,
            totalInflowCents = inflow,
            totalOutflowCents = outflow,
            frivolousSpendCents = frivolous,
            matchedRuleIds = matchedRuleIds
        )
    }

    fun classifyMerchant(
        merchant: String,
        signedAmount: Double,
        learnedRules: List<MerchantRuleEntity> = emptyList()
    ): Pair<String, Boolean> {
        MerchantDictionaryEngine.matchLearnedRule(merchant, learnedRules)?.let { rule ->
            return rule.category to rule.isFrivolous
        }
        for ((regex, result) in categoryRules) {
            if (regex.containsMatchIn(merchant)) {
                return result
            }
        }
        return if (signedAmount > 0) ("Income" to false) else ("General Shopping" to true)
    }

    /**
     * Parses a date token from CSV columns into UTC noon epoch milliseconds.
     * Returns `null` if no recognized date column is present so callers can fall back safely.
     */
    fun extractDateEpochMs(cols: List<String>): Long? {
        for (col in cols) {
            val token = col.trim()
            if (token.length !in 8..10) continue
            for (formatter in dateFormatters) {
                val parsed = runCatching { LocalDate.parse(token, formatter) }.getOrNull()
                if (parsed != null && parsed.year in 2000..2100) {
                    return parsed.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
                }
            }
        }
        return null
    }

    private fun looksLikeHeader(line: String): Boolean {
        val lower = line.removePrefix("\uFEFF").lowercase()
        return lower.contains("date") && (
            lower.contains("amount") || lower.contains("description") ||
                lower.contains("merchant") || lower.contains("debit") || lower.contains("credit")
            )
    }

    private fun extractSignedAmount(cols: List<String>, debitColIdx: Int, creditColIdx: Int): Double? {
        if (debitColIdx >= 0 && debitColIdx < cols.size) {
            val debitVal = parseNumberToken(cols[debitColIdx])
            if (debitVal != null && debitVal != 0.0) return -abs(debitVal)
        }
        if (creditColIdx >= 0 && creditColIdx < cols.size) {
            val creditVal = parseNumberToken(cols[creditColIdx])
            if (creditVal != null && creditVal != 0.0) return abs(creditVal)
        }
        for (col in cols.reversed()) {
            val parsed = parseNumberToken(col)
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseNumberToken(raw: String): Double? {
        var cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val trailingNeg = cleaned.endsWith("-") && !cleaned.startsWith("-")
        if (trailingNeg) cleaned = "-" + cleaned.dropLast(1)
        val parenNeg = cleaned.startsWith("(") && cleaned.endsWith(")")
        if (parenNeg) cleaned = "-" + cleaned.substring(1, cleaned.length - 1)
        cleaned = cleaned
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace(",", "")
            .replace("+", "")
            .trim()
        return cleaned.toDoubleOrNull()
    }

    private fun extractMerchant(cols: List<String>): String {
        val candidates = cols.filter { col ->
            val trimmed = col.trim()
            trimmed.length >= 3 &&
                parseNumberToken(trimmed) == null &&
                !Regex("^\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}$").matches(trimmed)
        }
        val rawMerchant = candidates.firstOrNull()?.take(48) ?: "Bank Transaction"
        return sanitizeMerchant(rawMerchant)
    }

    /** Strips leading spreadsheet formula triggers (=, +, @) and control characters. */
    fun sanitizeMerchant(name: String): String {
        val noCtrl = name.filter { !it.isISOControl() }.trim()
        return noCtrl.trimStart('=', '+', '@').trim().ifBlank { "Bank Transaction" }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++ // consume RFC-4180 escaped quote
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }
}
