// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.security.DataAnonymizer
import kotlin.math.roundToLong

data class ImportedDocumentResult(
    val sourceFileName: String,
    val format: String,
    val transactions: List<TransactionEntity>,
    val detectedBills: List<RecurringBillEntity>,
    val warning: String? = null
)

/**
 * Local-only importer for CSV/TSV bank statements and text-extractable PDF statements/bills.
 * Enforces a strict 5 MB payload cap and scrubs PII prior to downstream analysis.
 */
object DocumentImportParser {

    const val MAX_PDF_BYTES = 5 * 1024 * 1024 // 5 MB DoS cap
    private val pdfTextLiteralRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
    private val billDueRegex = Regex(
        """(?i)(?:amount\s+due|total\s+due|balance\s+due|payment\s+due)[^$\d]{0,24}\$?\s*(\d{1,3}(?:,\d{3})*(?:\.\d{2})|\d+\.\d{2})"""
    )
    private val dueDayRegex = Regex("""(?i)due\s+(?:date|by|on)?[:\s]*(?:\d{4}-\d{2}-(\d{2})|\d{1,2}/(\d{1,2})(?:/\d{2,4})?)""")
    private val lineTxRegex = Regex("""(\d{1,4}[-/]\d{1,2}[-/]\d{1,4})\s+([A-Za-z0-9 '&.,-]{3,40}?)\s+(-?\$?\d{1,3}(?:,\d{3})*\.\d{2}|\(\d{1,3}(?:,\d{3})*\.\d{2}\))""")

    fun importPdfBytes(
        rawBytes: ByteArray,
        fileName: String,
        targetAccountId: Long
    ): ImportedDocumentResult {
        if (rawBytes.isEmpty()) {
            return ImportedDocumentResult(fileName, "PDF", emptyList(), emptyList(), "PDF file is empty.")
        }
        if (rawBytes.size > MAX_PDF_BYTES) {
            return ImportedDocumentResult(fileName, "PDF", emptyList(), emptyList(), "PDF exceeds 5 MB safety limit.")
        }
        val header = rawBytes.take(5).toByteArray().toString(Charsets.ISO_8859_1)
        if (!header.startsWith("%PDF-")) {
            return ImportedDocumentResult(fileName, "PDF", emptyList(), emptyList(), "Invalid PDF header; file may be corrupted.")
        }

        val rawAscii = rawBytes.toString(Charsets.ISO_8859_1)
        if (rawAscii.contains("/Encrypt")) {
            return ImportedDocumentResult(fileName, "PDF", emptyList(), emptyList(), "Password-protected PDF detected. Remove PDF encryption before importing.")
        }

        // Extract printable text literals from uncompressed PDF content streams
        val extracted = buildString {
            pdfTextLiteralRegex.findAll(rawAscii).forEach { m ->
                val chunk = m.groupValues[1]
                    .replace("\\(", "(")
                    .replace("\\)", ")")
                    .replace("\\\\", "\\")
                append(chunk).append('\n')
            }
        }.ifBlank {
            // Fallback for plain text-embedded test fixtures or linearized text blocks
            rawAscii.lines()
                .filter { line -> line.any { it.isLetterOrDigit() } && !line.startsWith("%") && !line.contains("endobj") }
                .joinToString("\n")
        }

        return parseExtractedPdfText(extracted, fileName, targetAccountId)
    }

    fun parseExtractedPdfText(
        extractedText: String,
        fileName: String,
        targetAccountId: Long
    ): ImportedDocumentResult {
        val safeText = DataAnonymizer.redactPii(extractedText.take(StatementParser.MAX_CSV_CHARS))
        if (safeText.isBlank()) {
            return ImportedDocumentResult(fileName, "PDF", emptyList(), emptyList(), "No selectable text found in PDF (scanned image PDFs require OCR).")
        }

        val csvLikeLines = mutableListOf<String>()
        lineTxRegex.findAll(safeText).forEach { m ->
            val dateStr = m.groupValues[1]
            val desc = m.groupValues[2].replace(",", " ").trim()
            val amt = m.groupValues[3].replace(",", "")
            csvLikeLines.add("$dateStr,$desc,$amt")
        }

        val parsedTxs = if (csvLikeLines.isNotEmpty()) {
            StatementParser.parseCsv(csvLikeLines.joinToString("\n"), targetAccountId).transactions
        } else {
            emptyList()
        }

        val bills = mutableListOf<RecurringBillEntity>()
        val dueMatch = billDueRegex.find(safeText)
        if (dueMatch != null) {
            val dollars = dueMatch.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
            val cents = (dollars * 100.0).roundToLong()
            if (cents > 0L) {
                val dayMatch = dueDayRegex.find(safeText)
                val day = (dayMatch?.groupValues?.get(1)?.toIntOrNull()
                    ?: dayMatch?.groupValues?.get(2)?.toIntOrNull()
                    ?: 15).coerceIn(1, 31)
                val cleanName = StatementParser.sanitizeMerchant(fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' '))
                bills.add(
                    RecurringBillEntity(
                        name = cleanName.ifBlank { "Imported PDF Bill" },
                        amountCents = cents,
                        dueDayOfMonth = day,
                        accountId = targetAccountId
                    )
                )
            }
        }

        val warning = if (parsedTxs.isEmpty() && bills.isEmpty()) {
            "No structured transactions or bill totals detected in $fileName."
        } else null

        return ImportedDocumentResult(
            sourceFileName = fileName,
            format = "PDF",
            transactions = parsedTxs,
            detectedBills = bills,
            warning = warning
        )
    }
}
