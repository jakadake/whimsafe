// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiExecutionTier
import com.whimsafe.app.ai.AiQueryComplexity
import com.whimsafe.app.ai.AiQueryRouter
import com.whimsafe.app.ai.DeviceHealthSnapshot
import com.whimsafe.app.ai.ModelIntegrityVerifier
import com.whimsafe.app.ai.ModelVerificationStatus
import com.whimsafe.app.ai.ThermalLevel
import com.whimsafe.app.diagnostics.BenchmarkReportFormatter
import com.whimsafe.app.diagnostics.BlackBoxLogStore
import com.whimsafe.app.diagnostics.BlackBoxSanitizer
import com.whimsafe.app.diagnostics.HostBenchmarkTelemetry
import com.whimsafe.app.diagnostics.SuiteBenchmarkEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Milestone 3 — Round 3 (Adversarial Checks, 2-pass security sweep).
 * Verifies 1-byte weight tamper detection, path traversal rejection, forced-LLM thermal override,
 * and zero PII/financial/path leakage in Black-Box crash logs and diagnostic benchmark reports.
 */
class Milestone3AdversarialTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun tamperedModelFileAndPathTraversalAreStrictlyRejected() {
        val badNames = listOf("", "../evil.task", "/data/local/tmp/m.task", "C:\\evil.task", "model.bin", ".task", "bad\u0000.task")
        badNames.forEach { name ->
            assertFalse("Expected unsafe filename rejection for '$name'", ModelIntegrityVerifier.isSafeModelFileName(name))
        }

        val modelFile = tempFolder.newFile("whimsafe-finance-mini-int4.task")
        val originalBytes = ByteArray(2048) { (it % 199).toByte() }
        modelFile.writeBytes(originalBytes)
        val pinnedHash = ModelIntegrityVerifier.computeSha256Hex(modelFile)

        // Flip a single bit in the weight file
        originalBytes[1024] = (originalBytes[1024].toInt() xor 0x01).toByte()
        modelFile.writeBytes(originalBytes)

        val result = ModelIntegrityVerifier.verifyFile(modelFile, pinnedHash, minSizeBytes = 1024L)
        assertEquals(ModelVerificationStatus.CHECKSUM_MISMATCH, result.status)
        assertFalse(result.isLoadable)
    }

    @Test
    fun thermalAndBatteryGuardOverridesEvenForcedLlmModes() {
        val hotLowBattery = DeviceHealthSnapshot(
            batteryPercent = 9,
            isCharging = false,
            thermalLevel = ThermalLevel.SEVERE,
            availableRamMb = 300L,
            totalRamMb = 4096L,
            freeStorageMb = 1024L
        )
        listOf("AUTO_LOCAL", "GEMINI_NANO", "MEDIAPIPE").forEach { mode ->
            val route = AiQueryRouter.route(
                complexity = AiQueryComplexity.COMPLEX_MULTI_GOAL,
                preferredAiMode = mode,
                geminiNanoReady = true,
                smallModelReady = true,
                deviceHealth = hotLowBattery
            )
            assertTrue(route.guardrailActive)
            assertEquals(listOf(AiExecutionTier.FAST_ENGINE), route.preferredOrder)
        }
    }

    @Test
    fun blackBoxLoggerScrubsAllPiiCurrencyAmountsAndUserPathsBeforeDiskWrite() {
        val store = BlackBoxLogStore(File(tempFolder.root, "sec"))
        val toxicException = RuntimeException(
            "Failed charging $4,820.50 on card 4532-1234-5678-9012 for user@example.com " +
                "SSN 123-45-6789 balanceCents=248500 path C:\\Users\\Jacob\\secret.db phone (612) 555-0199"
        )
        store.recordCrash("main", toxicException)

        val onDisk = store.readAllScrubbed()
        assertFalse(onDisk.contains("4,820.50"))
        assertFalse(onDisk.contains("4532-1234-5678-9012"))
        assertFalse(onDisk.contains("user@example.com"))
        assertFalse(onDisk.contains("123-45-6789"))
        assertFalse(onDisk.contains("248500"))
        assertFalse(onDisk.contains("C:\\Users\\Jacob"))
        assertFalse(onDisk.contains("555-0199"))
        assertTrue(onDisk.contains("[AMOUNT_REDACTED]"))
        assertTrue(onDisk.contains("[CARD_REDACTED]"))
        assertTrue(onDisk.contains("[EMAIL_REDACTED]"))
        assertTrue(onDisk.contains("[SSN_REDACTED]"))
        assertTrue(onDisk.contains("[FINANCIAL_REDACTED]"))
        assertTrue(onDisk.contains("[PATH_REDACTED]"))
    }

    @Test
    fun benchmarkReportFormatterRedactsInjectedUserPathsAndEmails() {
        val report = BenchmarkReportFormatter.formatMarkdownReport(
            telemetry = HostBenchmarkTelemetry(
                osName = "Windows C:\\Users\\Jacob\\work",
                osArch = "amd64",
                javaVersion = "21.0.13",
                cpuCores = 16,
                usedHeapMb = 100,
                maxHeapMb = 4096,
                generatedIsoUtc = "2026-12-22T22:00:00Z"
            ),
            suites = listOf(SuiteBenchmarkEntry("TestSuite", 10, 0, 0, 0.05)),
            sensitiveTokens = listOf("Jacob")
        )
        assertFalse(report.contains("C:\\Users\\Jacob"))
        assertFalse(BlackBoxSanitizer.sanitize("owner jahappo@gmail.com").contains("jahappo@gmail.com"))
    }
}
