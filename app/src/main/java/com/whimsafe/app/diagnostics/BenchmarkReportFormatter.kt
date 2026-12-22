// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.diagnostics

/**
 * Parsed JUnit 4 XML suite benchmark entry (Phase 2 #12).
 */
data class SuiteBenchmarkEntry(
    val suiteName: String,
    val tests: Int,
    val failures: Int,
    val errors: Int,
    val timeSeconds: Double
) {
    val passed: Boolean get() = failures == 0 && errors == 0
}

/**
 * Strictly PII-free host/runtime hardware telemetry paired with unit test results.
 */
data class HostBenchmarkTelemetry(
    val osName: String,
    val osArch: String,
    val javaVersion: String,
    val cpuCores: Int,
    val usedHeapMb: Long,
    val maxHeapMb: Long,
    val generatedIsoUtc: String
)

/**
 * Pure-Kotlin PII-Free Diagnostic Unit Test & Benchmark Report Formatter (Phase 2 #12).
 *
 * Parses Gradle JUnit XML outputs and emits a clean, returnable Markdown telemetry report
 * scrubbed through [BlackBoxSanitizer.sanitize] so alpha testers can attach it alongside
 * the Alpha Feedback Form with zero local usernames, file paths, or financial PII.
 */
object BenchmarkReportFormatter {

    private val testsuiteTagRegex = Regex("""<testsuite\b([^>]*)>""")
    private val attrRegex = Regex("""(\w+)="([^"]*)"""")

    fun parseJunitXml(xmlText: String): SuiteBenchmarkEntry? {
        val tagMatch = testsuiteTagRegex.find(xmlText) ?: return null
        val attrs = attrRegex.findAll(tagMatch.groupValues[1])
            .associate { it.groupValues[1] to it.groupValues[2] }
        val name = attrs["name"]?.substringAfterLast('.') ?: return null
        return SuiteBenchmarkEntry(
            suiteName = name,
            tests = attrs["tests"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            failures = attrs["failures"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            errors = attrs["errors"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            timeSeconds = attrs["time"]?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        )
    }

    fun formatMarkdownReport(
        telemetry: HostBenchmarkTelemetry,
        suites: List<SuiteBenchmarkEntry>,
        sensitiveTokens: List<String> = emptyList()
    ): String {
        val totalTests = suites.sumOf { it.tests }
        val totalFailures = suites.sumOf { it.failures }
        val totalErrors = suites.sumOf { it.errors }
        val totalTime = suites.sumOf { it.timeSeconds }
        val overallStatus = if (totalFailures == 0 && totalErrors == 0 && suites.isNotEmpty()) "PASS" else "FAIL"

        val rawReport = buildString {
            appendLine("<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->")
            appendLine("# WhimSafe — PII-Free Diagnostic Unit Test & Benchmark Report")
            appendLine()
            appendLine("- **Status:** `$overallStatus` ($totalTests tests across ${suites.size} suites, $totalFailures failures, $totalErrors errors)")
            appendLine("- **Generated (UTC):** `${telemetry.generatedIsoUtc}`")
            appendLine("- **Platform / OS:** `${telemetry.osName}` (`${telemetry.osArch}`)")
            appendLine("- **JVM / JDK:** `${telemetry.javaVersion}` | **CPU Cores:** `${telemetry.cpuCores}`")
            appendLine("- **JVM Heap:** `${telemetry.usedHeapMb} MB` used / `${telemetry.maxHeapMb} MB` max")
            appendLine("- **Total Suite Runtime:** `${"%.3f".format(totalTime)} s`")
            appendLine()
            appendLine("## Per-Suite Breakdown")
            appendLine("| Suite | Tests | Failures | Errors | Runtime (s) | Status |")
            appendLine("| :--- | ---: | ---: | ---: | ---: | :---: |")
            suites.sortedBy { it.suiteName }.forEach { s ->
                val status = if (s.passed) "PASS" else "FAIL"
                appendLine("| `${s.suiteName}` | ${s.tests} | ${s.failures} | ${s.errors} | ${"%.3f".format(s.timeSeconds)} | $status |")
            }
            appendLine()
            appendLine("_Verified PII-Free: zero usernames, local filesystem paths, account numbers, or balances included._")
        }

        return BlackBoxSanitizer.sanitize(rawReport, sensitiveTokens)
    }
}
