// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionType
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedStatementResult(
    val transactions: List<TransactionEntity>,
    val skippedRows: Int,
    val totalInflowCents: Long,
    val totalOutflowCents: Long,
    val frivolousSpendCents: Long
)

/**
 * Ultra-fast, 100% on-device bank statement parser supporting CSV/TSV exports from
 * Chase, Bank of America, Capital One, Ally, Amex, Wells Fargo, and pasted statement lines.
 * Handles UTF-8 BOM, RFC-4180 escaped quotes, trailing-minus mainframe numbers,
 * concatenated multi-month headers, and separate Debit/Credit columns.
 */
object StatementParser {

    const val MAX_CSV_CHARS = 2_000_000
    const val MAX_ROWS = 5_000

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

    fun parseCsv(rawText: String, targetAccountId: Long): ParsedStatementResult {
        val cleanedRaw = rawText.take(MAX_CSV_CHARS).removePrefix("\uFEFF")
        val lines = cleanedRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return ParsedStatementResult(emptyList(), 0, 0L, 0L, 0L)
        }

        val delimiter = if (lines.first().count { it == '\t' } > lines.first().count { it == ',' }) '\t' else ','
        val transactions = mutableListOf<TransactionEntity>()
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
            val (category, isFriv) = classifyMerchant(merchant, amountDouble)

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

            transactions.add(
                TransactionEntity(
                    accountId = targetAccountId,
                    merchant = merchant,
                    category = category,
                    amountCents = amountCents,
                    type = txType,
                    isFrivolous = isFriv && txType == TransactionType.EXPENSE,
                    epochMs = now - (i * 3_600_000L)
                )
            )
        }

        return ParsedStatementResult(
            transactions = transactions,
            skippedRows = skipped,
            totalInflowCents = inflow,
            totalOutflowCents = outflow,
            frivolousSpendCents = frivolous
        )
    }

    fun classifyMerchant(merchant: String, signedAmount: Double): Pair<String, Boolean> {
        for ((regex, result) in categoryRules) {
            if (regex.containsMatchIn(merchant)) {
                return result
            }
        }
        return if (signedAmount > 0) ("Income" to false) else ("General Shopping" to true)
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
