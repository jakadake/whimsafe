// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiExecutionTier
import com.whimsafe.app.ai.AiQueryRouter
import com.whimsafe.app.ai.DeviceHealthSnapshot
import com.whimsafe.app.ai.LocalModelCatalog
import com.whimsafe.app.ai.ModelIntegrityVerifier
import com.whimsafe.app.ai.ModelVerificationStatus
import com.whimsafe.app.ai.ThermalLevel
import com.whimsafe.app.diagnostics.BenchmarkReportFormatter
import com.whimsafe.app.diagnostics.BlackBoxLogStore
import com.whimsafe.app.diagnostics.HostBenchmarkTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * End-to-End Milestone 3 Integration Flow Test.
 * Exercises model SHA-256 verification -> complexity-aware routing (healthy vs throttled) ->
 * scrubbed Black-Box crash/freeze logging -> PII-free diagnostic benchmark report generation.
 */
class Milestone3EndToEndFlowTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun fullMilestone3ResilienceAndDiagnosticsLifecycle() {
        // 1. Install & SHA-256 verify synthetic Finance Mini .task model (#13 & #17)
        val modelSpec = LocalModelCatalog.FINANCE_MINI
        val modelFile = File(tempFolder.root, modelSpec.fileName).apply {
            writeBytes(ByteArray(4096) { (it * 7 % 251).toByte() })
        }
        val sha256 = ModelIntegrityVerifier.computeSha256Hex(modelFile)
        val verifyResult = ModelIntegrityVerifier.verifyFile(modelFile, sha256, minSizeBytes = 1024L)
        assertEquals(ModelVerificationStatus.VERIFIED, verifyResult.status)

        // 2. Healthy device routes simple -> Fast, routine -> Small Finance LLM, complex -> AICore (#14)
        val healthy = DeviceHealthSnapshot.healthyDefault()
        val rSimple = AiQueryRouter.route(AiQueryRouter.classifyComplexity("Can I afford $25?"), "AUTO_LOCAL", true, verifyResult.isLoadable, healthy)
        val rRoutine = AiQueryRouter.route(AiQueryRouter.classifyComplexity("Summarize my week", true), "AUTO_LOCAL", true, verifyResult.isLoadable, healthy)
        val rComplex = AiQueryRouter.route(AiQueryRouter.classifyComplexity("Should I pay off my 24% card or fund my emergency savings goal first?"), "AUTO_LOCAL", true, verifyResult.isLoadable, healthy)

        assertEquals(AiExecutionTier.FAST_ENGINE, rSimple.preferredOrder.first())
        assertEquals(AiExecutionTier.SMALL_FINANCE_LLM, rRoutine.preferredOrder.first())
        assertEquals(AiExecutionTier.AICORE_GEMINI_NANO, rComplex.preferredOrder.first())

        // 3. Phone overheats -> Thermal Guard forces Fast Engine fallback seamlessly (#17)
        val hot = healthy.copy(thermalLevel = ThermalLevel.MODERATE)
        val rHot = AiQueryRouter.route(AiQueryRouter.classifyComplexity("Should I pay off debt or save for vacation?"), "AUTO_LOCAL", true, verifyResult.isLoadable, hot)
        assertTrue(rHot.guardrailActive)
        assertEquals(listOf(AiExecutionTier.FAST_ENGINE), rHot.preferredOrder)

        // 4. Crash + UI freeze captured cleanly with zero PII on disk (#20)
        val blackBox = BlackBoxLogStore(File(tempFolder.root, "blackbox"))
        blackBox.recordCrash("main", IllegalStateException("Overflow at $1,250.00 for alice@bank.com"))
        blackBox.recordFreeze(3_100L, "AiCoachScreen")
        assertEquals(2, blackBox.entryCount())
        val scrubbed = blackBox.readAllScrubbed()
        assertFalse(scrubbed.contains("1,250.00"))
        assertFalse(scrubbed.contains("alice@bank.com"))

        // 5. Generate PII-free Diagnostic Benchmark Report from JUnit XML (#12)
        val suite = BenchmarkReportFormatter.parseJunitXml(
            """<testsuite name="com.whimsafe.app.Milestone3EndToEndFlowTest" tests="1" failures="0" errors="0" time="0.011"/>"""
        )
        assertNotNull(suite)
        val md = BenchmarkReportFormatter.formatMarkdownReport(
            telemetry = HostBenchmarkTelemetry("Windows 10", "amd64", "21.0.13", 16, 120, 4096, "2026-12-22T22:15:00Z"),
            suites = listOf(suite!!)
        )
        assertTrue(md.contains("Milestone3EndToEndFlowTest"))
        assertTrue(md.contains("`PASS`"))
    }
}
