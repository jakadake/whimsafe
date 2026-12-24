// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedMerchantRule
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType
import com.whimsafe.shared.time.IsoDate
import kotlin.math.abs
import kotlin.math.roundToLong

data class SharedParsedStatementResult(
    val transactions: List<SharedTransaction>,
    val skippedRows: Int,
    val totalInflowCents: Long,
    val totalOutflowCents: Long,
    val frivolousSpendCents: Long,
    val matchedRuleIds: List<Long> = emptyList()
)

/**
 * Pure-Kotlin, zero-`java.*` bank statement CSV/TSV parser (Single Source of Truth for Android & iOS).
 */
object StatementParser {

    const val MAX_CSV_CHARS = 2_000_000
    const val MAX_ROWS = 5_000
    private const val MILLIS_PER_DAY = 86_400_000L
    private const val UTC_NOON_OFFSET_MS = 43_200_000L

    private val isoDateRegex = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")
    private val slashDateYmdRegex = Regex("""^(\d{4})/(\d{1,2})/(\d{1,2})$""")
    private val slashDateMdyRegex = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""")
    private val dashDateMdyRegex = Regex("""^(\d{1,2})-(\d{1,2})-(\d{4})$""")
    private val genericDateRegex = Regex("""^\d{1,4}[-/]\d{1,2}[-/]\d{1,4}$""")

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
        learnedRules: List<SharedMerchantRule> = emptyList(),
        nowEpochMs: Long = 0L
    ): SharedParsedStatementResult {
        val cleanedRaw = rawText.take(MAX_CSV_CHARS).removePrefix("\uFEFF")
        val lines = cleanedRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return SharedParsedStatementResult(emptyList(), 0, 0L, 0L, 0L)
        }

        val delimiter = if (lines.first().count { it == '\t' } > lines.first().count { it == ',' }) '\t' else ','
        val transactions = mutableListOf<SharedTransaction>()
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
                amountDouble > 0 && (category == "Income" || creditColIdx >= 0 || cols.any { it.contains("credit", true) || it.contains("deposit", true) }) -> SharedTransactionType.INCOME
                category == "Debt Payment" -> SharedTransactionType.DEBT_PAYMENT
                else -> SharedTransactionType.EXPENSE
            }

            if (txType == SharedTransactionType.INCOME) {
                inflow += amountCents
            } else {
                outflow += amountCents
                if (isFriv) frivolous += amountCents
            }

            val parsedEpochMs = extractDateEpochMs(cols) ?: (nowEpochMs - (i * 3_600_000L))
            val normMerchant = MerchantDictionaryEngine.normalizeMerchant(merchant)
            val batchKey = "$targetAccountId|${parsedEpochMs / MILLIS_PER_DAY}|$normMerchant|$amountCents|${txType.name}"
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
                SharedTransaction(
                    accountId = targetAccountId,
                    merchant = merchant,
                    category = category,
                    amountCents = amountCents,
                    type = txType,
                    isFrivolous = isFriv && txType == SharedTransactionType.EXPENSE,
                    epochMs = parsedEpochMs,
                    source = SharedTransactionSource.IMPORTED_STATEMENT,
                    isReconciled = false,
                    importFingerprint = fingerprint
                )
            )
        }

        return SharedParsedStatementResult(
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
        learnedRules: List<SharedMerchantRule> = emptyList()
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

    fun extractDateEpochMs(cols: List<String>): Long? {
        for (col in cols) {
            val token = col.trim()
            if (token.length !in 8..10) continue
            val parsed = parseSupportedDate(token)
            if (parsed != null && parsed.year in 2000..2100) {
                return parsed.toEpochDay() * MILLIS_PER_DAY + UTC_NOON_OFFSET_MS
            }
        }
        return null
    }

    private fun parseSupportedDate(token: String): IsoDate? {
        isoDateRegex.matchEntire(token)?.let { m ->
            return buildValidDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])
        }
        slashDateMdyRegex.matchEntire(token)?.let { m ->
            return buildValidDate(m.groupValues[3], m.groupValues[1], m.groupValues[2])
        }
        dashDateMdyRegex.matchEntire(token)?.let { m ->
            return buildValidDate(m.groupValues[3], m.groupValues[1], m.groupValues[2])
        }
        slashDateYmdRegex.matchEntire(token)?.let { m ->
            return buildValidDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])
        }
        return null
    }

    private fun buildValidDate(yearStr: String, monthStr: String, dayStr: String): IsoDate? {
        val y = yearStr.toIntOrNull() ?: return null
        val m = monthStr.toIntOrNull() ?: return null
        val d = dayStr.toIntOrNull() ?: return null
        if (m !in 1..12) return null
        if (d !in 1..IsoDate.lengthOfMonth(y, m)) return null
        return IsoDate(y, m, d)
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
                !genericDateRegex.matches(trimmed)
        }
        val rawMerchant = candidates.firstOrNull()?.take(48) ?: "Bank Transaction"
        return sanitizeMerchant(rawMerchant)
    }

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
                    i++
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
