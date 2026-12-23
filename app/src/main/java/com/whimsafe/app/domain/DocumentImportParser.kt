// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.security.DataAnonymizer
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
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
    private const val MAX_INFLATED_STREAM_BYTES = 2 * 1024 * 1024 // 2 MB zip-bomb cap per PDF stream
    private val pdfTextLiteralRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
    private val pdfStreamBlockRegex = Regex("""stream\r?\n([\s\S]*?)\r?\n?endstream""")
    private val billDueRegex = Regex(
        """(?i)(?:amount\s+due|total\s+due|balance\s+due|payment\s+due)[^$\d]{0,24}\$?\s*(\d{1,3}(?:,\d{3})*(?:\.\d{2})|\d+\.\d{2})"""
    )
    private val dueDayRegex = Regex("""(?i)due\s+(?:date|by|on)?[:\s]*(?:\d{4}-\d{2}-(\d{2})|\d{1,2}/(\d{1,2})(?:/\d{2,4})?)""")
    private val lineTxRegex = Regex("""(\d{1,4}[-/]\d{1,2}[-/]\d{1,4})\s+([A-Za-z0-9 '&.,-]{3,40}?)\s+(-?\$?(?:\d{1,3}(?:,\d{3})+|\d+)\.\d{2}|\((?:\d{1,3}(?:,\d{3})+|\d+)\.\d{2}\))""")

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

        // Extract printable text literals from uncompressed AND FlateDecode-compressed PDF streams
        val extracted = buildString {
            appendPdfTextLiterals(rawAscii, this)
            if (rawAscii.contains("/FlateDecode")) {
                pdfStreamBlockRegex.findAll(rawAscii).forEach { match ->
                    val rawStream = match.groupValues[1].toByteArray(Charsets.ISO_8859_1)
                    val inflated = tryInflateStream(rawStream)
                    if (inflated != null) {
                        appendPdfTextLiterals(inflated, this)
                    }
                }
            }
        }.ifBlank {
            // Fallback for plain text-embedded test fixtures or linearized text blocks
            rawAscii.lines()
                .filter { line -> line.any { it.isLetterOrDigit() } && !line.startsWith("%") && !line.contains("endobj") }
                .joinToString("\n")
        }

        return parseExtractedPdfText(extracted, fileName, targetAccountId)
    }

    private fun appendPdfTextLiterals(source: String, out: StringBuilder) {
        pdfTextLiteralRegex.findAll(source).forEach { m ->
            val chunk = m.groupValues[1]
                .replace("\\(", "(")
                .replace("\\)", ")")
                .replace("\\\\", "\\")
            out.append(chunk).append('\n')
        }
    }

    /** Safely decompresses a zlib/FlateDecode PDF stream with a 2 MB cap to defeat zip bombs. */
    private fun tryInflateStream(compressed: ByteArray): String? {
        if (compressed.isEmpty()) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(compressed)
            val buffer = ByteArray(8192)
            val baos = ByteArrayOutputStream()
            var total = 0
            while (!inflater.finished() && !inflater.needsInput()) {
                val n = inflater.inflate(buffer)
                if (n <= 0) break
                total += n
                if (total > MAX_INFLATED_STREAM_BYTES) return null
                baos.write(buffer, 0, n)
            }
            if (baos.size() > 0) baos.toString(Charsets.ISO_8859_1.name()) else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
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
