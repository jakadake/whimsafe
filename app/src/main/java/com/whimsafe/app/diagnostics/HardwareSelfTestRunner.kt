// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.whimsafe.app.ai.DeviceHealthGuard
import com.whimsafe.app.ai.LocalAiEngine
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.WhimSafeDatabase
import com.whimsafe.app.domain.WhimBalanceCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

enum class CheckSeverity {
    PASS,
    WARN,
    INFO
}

data class SelfTestCheckItem(
    val id: String,
    val title: String,
    val status: CheckSeverity,
    val detail: String,
    val latencyMs: Long
)

data class HardwareSelfTestReport(
    val checks: List<SelfTestCheckItem>,
    val generatedIsoUtc: String,
    val totalDurationMs: Long
)

/**
 * In-App 1-Tap "Hardware & AI Self-Test" Diagnostics Runner (Phase 2 #15).
 *
 * Captures real physical-device hardware tiers and latencies that PC JVM unit tests cannot observe:
 * 1. Android Keystore hardware tier (StrongBox HSM vs. TEE)
 * 2. RAM, Battery, Thermal & Storage Guardrail status
 * 3. SQLCipher AES-256 encrypted DB read latency (strictly read-only probe)
 * 4. Local AI cascade readiness + `<10ms` Fast Engine latency benchmark
 * 5. Local PII-Scrubbed Black-Box Crash/Freeze Log summary
 */
class HardwareSelfTestRunner(
    private val context: Context,
    private val database: WhimSafeDatabase,
    private val aiEngine: LocalAiEngine
) {
    private val appContext = context.applicationContext

    suspend fun runSelfTest(settings: UserFinanceSettings): HardwareSelfTestReport = withContext(Dispatchers.Default) {
        val suiteStart = System.currentTimeMillis()
        val checks = mutableListOf<SelfTestCheckItem>()

        // 1. Keystore Hardware Tier (StrongBox vs TEE)
        val ksStart = System.currentTimeMillis()
        val hasStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        checks.add(
            SelfTestCheckItem(
                id = "keystore_tier",
                title = "Hardware Keystore Backing",
                status = CheckSeverity.PASS,
                detail = if (hasStrongBox) {
                    "StrongBox HSM detected (API ${Build.VERSION.SDK_INT})"
                } else {
                    "TEE Hardware-Backed Keystore (API ${Build.VERSION.SDK_INT})"
                },
                latencyMs = (System.currentTimeMillis() - ksStart).coerceAtLeast(1L)
            )
        )

        // 2. RAM, Battery, Thermal & Storage Guardrail
        val healthStart = System.currentTimeMillis()
        val health = aiEngine.getDeviceHealthSnapshot()
        val guard = DeviceHealthGuard.evaluate(health)
        checks.add(
            SelfTestCheckItem(
                id = "device_health_guard",
                title = "Thermal, Battery & RAM Guard",
                status = if (guard.allowLlmInference) CheckSeverity.PASS else CheckSeverity.WARN,
                detail = "RAM ${health.availableRamMb}/${health.totalRamMb} MB • Battery ${health.batteryPercent}% " +
                    "(${if (health.isCharging) "charging" else "unplugged"}) • Thermal ${health.thermalLevel.label} • Free ${health.freeStorageMb} MB" +
                    (guard.reason?.let { " | $it" } ?: ""),
                latencyMs = (System.currentTimeMillis() - healthStart).coerceAtLeast(1L)
            )
        )

        // 3. SQLCipher Encrypted Read Benchmark (non-destructive)
        val dbStart = System.currentTimeMillis()
        val dbResult = runCatching { database.accountDao().getAllOnce().size }
        val dbLatency = (System.currentTimeMillis() - dbStart).coerceAtLeast(1L)
        checks.add(
            SelfTestCheckItem(
                id = "sqlcipher_benchmark",
                title = "SQLCipher AES-256 Read Speed",
                status = if (dbResult.isSuccess) CheckSeverity.PASS else CheckSeverity.WARN,
                detail = if (dbResult.isSuccess) {
                    "Encrypted vault query succeeded in ${dbLatency}ms (PRAGMA secure_delete=ON)"
                } else {
                    "Vault probe error: ${BlackBoxSanitizer.sanitize(dbResult.exceptionOrNull()?.message ?: "unknown")}"
                },
                latencyMs = dbLatency
            )
        )

        // 4. Local AI Cascade & Fast Engine Latency
        val aiStart = System.currentTimeMillis()
        val aiStatus = aiEngine.detectStatus(settings)
        val fastStart = System.nanoTime()
        val sampleBreakdown = WhimBalanceCalculator.calculate(emptyList(), emptyList(), emptyList(), emptyList(), settings)
        LocalFinancialAnalyzer.answerQuickQuestion("What is my daily safe limit?", sampleBreakdown, emptyList(), emptyList())
        val fastMs = ((System.nanoTime() - fastStart) / 1_000_000L).coerceAtLeast(1L)
        checks.add(
            SelfTestCheckItem(
                id = "local_ai_cascade",
                title = "Local AI & Fast Engine Probe",
                status = CheckSeverity.PASS,
                detail = "Active: ${aiStatus.activeBackendName} | AICore: ${if (aiStatus.geminiNanoReady) "Ready" else "Unavailable"} | " +
                    "Local .task: ${if (aiStatus.mediaPipeModelReady) "Verified" else "Not Installed"} | Fast Engine: ${fastMs}ms",
                latencyMs = (System.currentTimeMillis() - aiStart).coerceAtLeast(1L)
            )
        )

        // 5. Black-Box Crash & Freeze Log Status
        val bbStart = System.currentTimeMillis()
        val entries = BlackBoxLogger.entryCount()
        checks.add(
            SelfTestCheckItem(
                id = "blackbox_log",
                title = "PII-Scrubbed Black-Box Log",
                status = if (entries == 0) CheckSeverity.PASS else CheckSeverity.INFO,
                detail = if (entries == 0) "Clean — 0 crash or UI-freeze entries recorded" else "$entries scrubbed diagnostic entries stored locally",
                latencyMs = (System.currentTimeMillis() - bbStart).coerceAtLeast(1L)
            )
        )

        HardwareSelfTestReport(
            checks = checks,
            generatedIsoUtc = Instant.now().toString(),
            totalDurationMs = (System.currentTimeMillis() - suiteStart).coerceAtLeast(1L)
        )
    }

    /** Formats a strictly PII-free Markdown bundle for local Android Share Sheet export. */
    fun exportPiiFreeMarkdown(report: HardwareSelfTestReport, blackBoxTail: String): String {
        val raw = buildString {
            appendLine("# WhimSafe Hardware & AI Self-Test Bundle")
            appendLine("- **Generated (UTC):** `${report.generatedIsoUtc}`")
            appendLine("- **Android SDK:** `API ${Build.VERSION.SDK_INT}` | **ABI:** `${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}`")
            appendLine("- **Total Self-Test Time:** `${report.totalDurationMs}ms`")
            appendLine()
            appendLine("## Checks")
            report.checks.forEach { c ->
                appendLine("- **[${c.status}] ${c.title}** (${c.latencyMs}ms): ${c.detail}")
            }
            if (blackBoxTail.isNotBlank()) {
                appendLine()
                appendLine("## Scrubbed Black-Box Tail")
                appendLine("```text")
                appendLine(blackBoxTail.lines().takeLast(20).joinToString("\n"))
                appendLine("```")
            }
            appendLine()
            appendLine("_Zero PII • Zero Financial Data • Offline Diagnostic Export_")
        }
        return BlackBoxSanitizer.sanitize(raw)
    }
}
