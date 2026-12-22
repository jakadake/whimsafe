// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.ai.DeviceHealthGuard
import com.whimsafe.app.ai.DeviceHealthSnapshot
import com.whimsafe.app.ai.ModelIntegrityVerifier
import com.whimsafe.app.ai.ModelVerificationStatus
import com.whimsafe.app.ai.ThermalLevel
import com.whimsafe.app.diagnostics.BenchmarkReportFormatter
import com.whimsafe.app.diagnostics.BlackBoxLogStore
import com.whimsafe.app.diagnostics.HostBenchmarkTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Milestone 3 — Round 2 (Edge Cases, 2-pass boundary sweep).
 * Tests exact battery/thermal/RAM/storage thresholds, log rotation caps, unpinned/undersized
 * model verification, and empty JUnit XML handling.
 */
class Milestone3EdgeCasesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun deviceHealthGuardEnforcesExactBatteryThermalRamAndStorageBoundaries() {
        // 14% unplugged -> BLOCK; 14% charging -> ALLOW; 15% unplugged -> ALLOW
        assertFalse(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(batteryPercent = 14, isCharging = false)).allowLlmInference)
        assertTrue(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(batteryPercent = 14, isCharging = true)).allowLlmInference)
        assertTrue(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(batteryPercent = 15, isCharging = false)).allowLlmInference)

        // Thermal LIGHT -> ALLOW; MODERATE -> BLOCK
        assertTrue(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(thermalLevel = ThermalLevel.LIGHT)).allowLlmInference)
        assertFalse(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(thermalLevel = ThermalLevel.MODERATE)).allowLlmInference)

        // RAM 511 MB -> BLOCK; 512 MB -> ALLOW
        assertFalse(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(availableRamMb = 511L)).allowLlmInference)
        assertTrue(DeviceHealthGuard.evaluate(DeviceHealthSnapshot.healthyDefault().copy(availableRamMb = 512L)).allowLlmInference)

        // Storage 2x boundary: 420 MB model requires >= 840 MB free
        assertFalse(DeviceHealthGuard.hasSufficientStorageForInstall(839L, 420))
        assertTrue(DeviceHealthGuard.hasSufficientStorageForInstall(840L, 420))
    }

    @Test
    fun modelVerifierHandlesMissingUndersizedAndUnpinnedFiles() {
        val missing = File(tempFolder.root, "does-not-exist.task")
        assertEquals(ModelVerificationStatus.NOT_INSTALLED, ModelIntegrityVerifier.verifyFile(missing, null, 1024L).status)

        val tiny = tempFolder.newFile("tiny.task").apply { writeBytes(ByteArray(100)) }
        assertEquals(ModelVerificationStatus.TOO_SMALL, ModelIntegrityVerifier.verifyFile(tiny, null, 1024L).status)

        val validUnpinned = tempFolder.newFile("unpinned.task").apply { writeBytes(ByteArray(2048) { 7 }) }
        val res = ModelIntegrityVerifier.verifyFile(validUnpinned, null, 1024L)
        assertEquals(ModelVerificationStatus.VERIFIED_UNPINNED, res.status)
        assertTrue(res.isLoadable)
    }

    @Test
    fun blackBoxLogStoreRotatesCleanlyAndIgnoresShortSubThresholdStalls() {
        val dir = File(tempFolder.root, "rot")
        val store = BlackBoxLogStore(dir, maxFileBytes = 1024L)
        // Stalls < 2500ms are ignored
        store.recordFreeze(2_499L, "HomeScreen")
        assertEquals(0, store.entryCount())

        // Write enough entries to trigger rotation
        repeat(30) { i ->
            store.recordEvent("INFO", "Test", "Diagnostic event number $i with safe padding text for rotation check")
        }
        val active = File(dir, "whimsafe_blackbox.log")
        val backup = File(dir, "whimsafe_blackbox.prev.log")
        assertTrue(active.exists())
        assertTrue(backup.exists())
        assertTrue(active.length() <= 1400L) // strictly bounded around 1024B cap
    }

    @Test
    fun benchmarkReportFormatterHandlesMalformedAndEmptyXmlCleanly() {
        assertNull(BenchmarkReportFormatter.parseJunitXml("<invalid/>"))
        val emptyReport = BenchmarkReportFormatter.formatMarkdownReport(
            telemetry = HostBenchmarkTelemetry("Windows", "amd64", "21", 8, 64, 1024, "2026-12-22T00:00:00Z"),
            suites = emptyList()
        )
        assertTrue(emptyReport.contains("`FAIL`"))
        assertTrue(emptyReport.contains("0 tests across 0 suites"))
    }
}
