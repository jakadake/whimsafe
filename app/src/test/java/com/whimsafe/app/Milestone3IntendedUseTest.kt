// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.AiExecutionTier
import com.whimsafe.app.ai.AiQueryComplexity
import com.whimsafe.app.ai.AiQueryRouter
import com.whimsafe.app.ai.DeviceHealthGuard
import com.whimsafe.app.ai.DeviceHealthSnapshot
import com.whimsafe.app.ai.LocalModelCatalog
import com.whimsafe.app.ai.ModelIntegrityVerifier
import com.whimsafe.app.ai.ModelVerificationStatus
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
 * Milestone 3 — Round 1 (Intended Use, 2-pass hardened).
 * Verifies #12 Diagnostic Benchmark Report Formatter, #13/#17 Local Model Catalog & SHA-256 Verifier,
 * #14 Complexity-Aware AI Router, and #20 Local PII-Scrubbed Black-Box Crash & Freeze Log.
 */
class Milestone3IntendedUseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun complexityAwareRouterRoutesSimpleRoutineAndComplexQueriesCorrectly() {
        val healthy = DeviceHealthSnapshot.healthyDefault()

        val simple = AiQueryRouter.classifyComplexity("Can I afford $50?")
        assertEquals(AiQueryComplexity.SIMPLE_DETERMINISTIC, simple)
        val simpleRoute = AiQueryRouter.route(simple, "AUTO_LOCAL", geminiNanoReady = true, smallModelReady = true, deviceHealth = healthy)
        assertEquals(listOf(AiExecutionTier.FAST_ENGINE), simpleRoute.preferredOrder)
        assertFalse(simpleRoute.guardrailActive)

        val routine = AiQueryRouter.classifyComplexity("Summarize my dining spending this week", isStructuredTaskSummary = true)
        assertEquals(AiQueryComplexity.ROUTINE_SUMMARY, routine)
        val routineRoute = AiQueryRouter.route(routine, "AUTO_LOCAL", geminiNanoReady = true, smallModelReady = true, deviceHealth = healthy)
        assertEquals(AiExecutionTier.SMALL_FINANCE_LLM, routineRoute.preferredOrder.first())

        val complex = AiQueryRouter.classifyComplexity("Should I pay off my high APR credit card or build my emergency savings fund first?")
        assertEquals(AiQueryComplexity.COMPLEX_MULTI_GOAL, complex)
        val complexRoute = AiQueryRouter.route(complex, "AUTO_LOCAL", geminiNanoReady = true, smallModelReady = true, deviceHealth = healthy)
        assertEquals(AiExecutionTier.AICORE_GEMINI_NANO, complexRoute.preferredOrder.first())
        assertEquals(AiExecutionTier.SMALL_FINANCE_LLM, complexRoute.preferredOrder[1])
        assertEquals(AiExecutionTier.FAST_ENGINE, complexRoute.preferredOrder.last())
    }

    @Test
    fun modelIntegrityVerifierComputesAndMatchesStreamingSha256() {
        assertEquals(2, LocalModelCatalog.ALL.size)
        assertNotNull(LocalModelCatalog.findByFileName("whimsafe-finance-mini-int4.task"))

        val modelFile = tempFolder.newFile("whimsafe-finance-mini-int4.task")
        modelFile.writeBytes(ByteArray(4096) { (it % 251).toByte() })

        val expectedHash = ModelIntegrityVerifier.computeSha256Hex(modelFile)
        assertEquals(64, expectedHash.length)

        val verified = ModelIntegrityVerifier.verifyFile(modelFile, expectedHash, minSizeBytes = 1024L)
        assertEquals(ModelVerificationStatus.VERIFIED, verified.status)
        assertTrue(verified.isLoadable)
        assertEquals(expectedHash, verified.computedSha256Hex)
    }

    @Test
    fun deviceHealthGuardAllowsHealthyDeviceAndValidatesStorageHeadroom() {
        val decision = DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault())
        assertTrue(decision.allowLlmInference)
        assertTrue(decision.trippedChecks.isEmpty())
        assertTrue(DeviceHealthGuard.hasSufficientStorageForInstall(freeStorageMb = 1000L, modelSizeMb = 420))
    }

    @Test
    fun blackBoxLogStoreRecordsCrashAndFreezeEntriesLocally() {
        val store = BlackBoxLogStore(File(tempFolder.root, "diag"))
        store.recordCrash("main", IllegalStateException("Unexpected navigation state"))
        store.recordFreeze(3_200L, "BudgetsScreen")

        assertEquals(2, store.entryCount())
        val content = store.readAllScrubbed()
        assertTrue(content.contains("[CRASH]"))
        assertTrue(content.contains("[FREEZE]"))
        assertTrue(content.contains("3200ms"))

        store.clear()
        assertEquals(0, store.entryCount())
    }

    @Test
    fun benchmarkReportFormatterParsesJunitXmlAndFormatsMarkdown() {
        val xml = """<testsuite name="com.whimsafe.app.WhimBalanceCalculatorTest" tests="3" skipped="0" failures="0" errors="0" time="0.012"></testsuite>"""
        val parsed = BenchmarkReportFormatter.parseJunitXml(xml)
        assertNotNull(parsed)
        assertEquals("WhimBalanceCalculatorTest", parsed!!.suiteName)
        assertEquals(3, parsed.tests)
        assertTrue(parsed.passed)

        val report = BenchmarkReportFormatter.formatMarkdownReport(
            telemetry = HostBenchmarkTelemetry("Windows 10", "amd64", "21.0.13", 16, 128, 4096, "2026-12-22T22:00:00Z"),
            suites = listOf(parsed)
        )
        assertTrue(report.contains("WhimBalanceCalculatorTest"))
        assertTrue(report.contains("`PASS`"))
        assertTrue(report.contains("21.0.13"))
    }
}
