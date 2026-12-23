// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.time.LocalDate
import java.util.Random

/** Result returned by [SamplePdfStatementGenerator.generate]. */
data class GeneratedSamplePdf(
    val fileName: String,
    val pdfBytes: ByteArray,
    val suggestedCheckingBalanceCents: Long,
    val suggestedMonthlyIncomeCents: Long
)

/**
 * Pure-Kotlin, zero-dependency generator for standards-compliant PDF 1.4 sample bank statements.
 *
 * Joinery Seam & Architectural "Why":
 * Users testing WhimSafe's PDF statement importer during onboarding shouldn't have to hunt for a
 * real bank PDF just to verify import behavior. This generator builds a real `%PDF-1.4` document
 * with randomized merchants, amounts, dates, and recurring utility bills on every tap—opening
 * cleanly in standard PDF viewers AND round-tripping straight through [DocumentImportParser].
 */
object SamplePdfStatementGenerator {

    private val coffeeMerchants = listOf("Starbucks Coffee", "Blue Bottle Cafe", "Local Roasters", "Dunkin Coffee")
    private val groceryMerchants = listOf("Trader Joes", "Whole Foods Market", "Aldi Groceries", "Target Market")
    private val diningMerchants = listOf("DoorDash Thai", "Chipotle Grill", "Sweetgreen Salad", "Corner Bistro")
    private val subMerchants = listOf("Netflix Subscription", "Spotify Premium", "Cloud Storage Plan")
    private val utilityNames = listOf("Metro Electric Utility", "Fiber Internet Bill", "City Water Utility")

    fun generate(
        random: Random = SecureRandom(),
        referenceDate: LocalDate = LocalDate.now()
    ): GeneratedSamplePdf {
        val statementId = 1000 + random.nextInt(9000)
        val utilityName = utilityNames[random.nextInt(utilityNames.size)]
        val billAmountCents = (7_500L + random.nextInt(14_000)) // $75 - $215
        val dueDay = 10 + random.nextInt(18) // Day 10..27
        val dueDate = referenceDate.withDayOfMonth(dueDay.coerceAtMost(referenceDate.lengthOfMonth()))

        val paycheckCents = (185_000L + random.nextInt(95_000)) // $1,850 - $2,800 biweekly
        val checkingBalanceCents = (195_000L + random.nextInt(260_000)) // $1,950 - $4,550

        val lines = mutableListOf(
            "WHIMSAFE DEMO BANK - RANDOMIZED SAMPLE STATEMENT #$statementId",
            "Statement Period: ${referenceDate.minusDays(28)} to $referenceDate",
            "Account Summary: Checking Ending Balance ${fmt(checkingBalanceCents)}",
            "$utilityName - Monthly Statement",
            "Amount Due: ${fmt(billAmountCents)}",
            "Due Date: $dueDate",
            "--- Recent Posted Transactions ---",
            "${referenceDate.minusDays(14)} Direct Deposit Payroll ${fmtUnsigned(paycheckCents)}"
        )

        val txCount = 9 + random.nextInt(5) // 9..13 randomized expenses
        for (i in 0 until txCount) {
            val dayOffset = (i + 1).toLong().coerceAtMost(27L)
            val txDate = referenceDate.minusDays(dayOffset)
            val (merchant, cents) = when (i % 4) {
                0 -> coffeeMerchants[random.nextInt(coffeeMerchants.size)] to (525L + random.nextInt(450))
                1 -> groceryMerchants[random.nextInt(groceryMerchants.size)] to (4_800L + random.nextInt(7_500))
                2 -> diningMerchants[random.nextInt(diningMerchants.size)] to (1_650L + random.nextInt(3_200))
                else -> subMerchants[random.nextInt(subMerchants.size)] to (999L + random.nextInt(1_400))
            }
            lines.add("$txDate $merchant -${fmtUnsigned(cents)}")
        }

        val pdfBytes = buildMinimalPdf14(lines)
        val slug = utilityName.replace(' ', '_')
        return GeneratedSamplePdf(
            fileName = "${slug}_Sample_$statementId.pdf",
            pdfBytes = pdfBytes,
            suggestedCheckingBalanceCents = checkingBalanceCents,
            suggestedMonthlyIncomeCents = paycheckCents * 2L
        )
    }

    /** Constructs a minimal, standards-compliant PDF 1.4 byte array with accurate xref offsets. */
    private fun buildMinimalPdf14(lines: List<String>): ByteArray {
        val streamBody = buildString {
            append("BT\n/F1 10 Tf\n48 750 Td\n14 TL\n")
            lines.forEachIndexed { idx, line ->
                val escaped = line
                    .replace("\\", "\\\\")
                    .replace("(", "\\(")
                    .replace(")", "\\)")
                if (idx > 0) append("T*\n")
                append("(").append(escaped).append(") Tj\n")
            }
            append("ET\n")
        }.toByteArray(Charsets.ISO_8859_1)

        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))

        writeAscii("%PDF-1.4\n")
        val offsets = mutableListOf(0)

        fun startObj(num: Int, body: String) {
            offsets.add(out.size())
            writeAscii("$num 0 obj\n$body\nendobj\n")
        }

        startObj(1, "<< /Type /Catalog /Pages 2 0 R >>")
        startObj(2, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>")
        startObj(3, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>")
        startObj(4, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")

        offsets.add(out.size())
        writeAscii("5 0 obj\n<< /Length ${streamBody.size} >>\nstream\n")
        out.write(streamBody)
        writeAscii("endstream\nendobj\n")

        val xrefOffset = out.size()
        writeAscii("xref\n0 ${offsets.size}\n")
        writeAscii("0000000000 65535 f \n")
        for (i in 1 until offsets.size) {
            writeAscii(offsets[i].toString().padStart(10, '0') + " 00000 n \n")
        }
        writeAscii("trailer\n<< /Size ${offsets.size} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }

    private fun fmt(cents: Long): String = "$${fmtUnsigned(cents)}"
    private fun fmtUnsigned(cents: Long): String = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}
