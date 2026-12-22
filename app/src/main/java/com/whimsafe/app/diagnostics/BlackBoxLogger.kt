// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.diagnostics

import android.content.Context
import com.whimsafe.app.security.DataAnonymizer
import java.io.File
import java.time.Instant

/**
 * Double-scrubbing PII & Financial Redaction sanitizer for diagnostic logs & reports (Phase 2 #20 & #12).
 *
 * Guarantees that uncaught exception messages, stack traces, and host benchmark reports NEVER leak:
 * - Card PANs, SSNs, IBANs, DOBs, emails, phone numbers, or account/routing numbers (`DataAnonymizer`)
 * - Raw currency amounts (`$4,820.50`, `€120.00`) or cents fields (`balanceCents=248500`)
 * - Host/device user directory paths (`C:\Users\Jacob\...`, `/data/user/0/...`, `/storage/emulated/0/...`)
 */
object BlackBoxSanitizer {

    private val currencyRegex = Regex("""-?[$€£]\s*\d[\d,]*(?:\.\d{1,2})?""")
    private val financialKvRegex = Regex(
        """(?i)\b(?:balance|amount|cents|income|debt|payment|whim|cushion|reserve)(?:Cents)?\s*[=:]\s*-?\d+(?:\.\d+)?"""
    )
    private val userPathRegex = Regex(
        """(?i)(?:[A-Z]:\\Users\\[^\\\s"']+(?:\\[^\s"']*)?|/Users/[^/\s"']+(?:/[^\s"']*)?|/home/[^/\s"']+(?:/[^\s"']*)?|/data/user/\d+/[^\s"']+|/storage/emulated/\d+/[^\s"']+)"""
    )

    fun sanitize(rawText: String, sensitiveNames: List<String> = emptyList()): String {
        if (rawText.isBlank()) return ""
        var out = DataAnonymizer.anonymizeForAiPrompt(rawText, sensitiveNames)
        out = currencyRegex.replace(out, "[AMOUNT_REDACTED]")
        out = financialKvRegex.replace(out, "[FINANCIAL_REDACTED]")
        out = userPathRegex.replace(out, "[PATH_REDACTED]")
        return out
    }
}

/**
 * Pure JVM-testable rotating local Black-Box Log Store (Phase 2 #20).
 *
 * Enforces a hard disk cap (`maxFileBytes` active + `maxFileBytes` backup = max 128 KB default)
 * and scrubs every single line through [BlackBoxSanitizer.sanitize] before touching disk.
 */
class BlackBoxLogStore(
    private val logDir: File,
    private val maxFileBytes: Long = 65_536L
) {
    private val activeFile: File get() = File(logDir, "whimsafe_blackbox.log")
    private val backupFile: File get() = File(logDir, "whimsafe_blackbox.prev.log")

    @Synchronized
    fun recordEvent(
        level: String,
        tag: String,
        message: String,
        throwable: Throwable? = null,
        sensitiveNames: List<String> = emptyList()
    ) {
        runCatching {
            if (!logDir.exists()) logDir.mkdirs()
            val safeMsg = BlackBoxSanitizer.sanitize(message, sensitiveNames)
            val trace = throwable?.let { t ->
                val rawTrace = buildString {
                    append(t::class.java.name).append(": ").append(t.message ?: "no message")
                    t.stackTrace.take(8).forEach { frame ->
                        append(" | at ").append(frame.className).append(".").append(frame.methodName)
                            .append(":").append(frame.lineNumber)
                    }
                }
                " :: " + BlackBoxSanitizer.sanitize(rawTrace, sensitiveNames)
            } ?: ""
            val line = "[${Instant.now()}] [$level] [$tag] $safeMsg$trace\n"

            rotateIfNeeded(line.toByteArray(Charsets.UTF_8).size.toLong())
            activeFile.appendText(line, Charsets.UTF_8)
        }
    }

    fun recordCrash(threadName: String, throwable: Throwable) {
        recordEvent("CRASH", "Uncaught/$threadName", "Unhandled exception captured", throwable)
    }

    fun recordFreeze(stallDurationMs: Long, screenHint: String = "UI") {
        if (stallDurationMs < 2_500L) return
        recordEvent("FREEZE", screenHint, "UI stall detected (${stallDurationMs}ms)")
    }

    @Synchronized
    fun readAllScrubbed(): String {
        val parts = buildList {
            if (backupFile.exists()) add(backupFile.readText(Charsets.UTF_8))
            if (activeFile.exists()) add(activeFile.readText(Charsets.UTF_8))
        }
        return parts.joinToString("").trim()
    }

    @Synchronized
    fun entryCount(): Int {
        val content = readAllScrubbed()
        if (content.isBlank()) return 0
        return content.lines().count { it.isNotBlank() }
    }

    @Synchronized
    fun clear() {
        runCatching {
            if (activeFile.exists()) activeFile.delete()
            if (backupFile.exists()) backupFile.delete()
        }
    }

    private fun rotateIfNeeded(incomingBytes: Long) {
        if (activeFile.exists() && (activeFile.length() + incomingBytes) > maxFileBytes.coerceAtLeast(1024L)) {
            if (backupFile.exists()) backupFile.delete()
            activeFile.renameTo(backupFile)
        }
    }
}

/**
 * Process-wide Android entry point installing a chained uncaught exception handler that writes
 * strictly PII-scrubbed crash traces into app-private `filesDir/diagnostics/`.
 */
object BlackBoxLogger {
    @Volatile private var store: BlackBoxLogStore? = null
    @Volatile private var installed = false

    fun install(appContext: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val diagnosticsDir = File(appContext.applicationContext.filesDir, "diagnostics")
            val localStore = BlackBoxLogStore(diagnosticsDir)
            store = localStore

            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                localStore.recordCrash(thread.name, throwable)
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun reportUiFreeze(stallDurationMs: Long, screenHint: String = "UI") {
        store?.recordFreeze(stallDurationMs, screenHint)
    }

    fun recordInfo(tag: String, message: String) {
        store?.recordEvent("INFO", tag, message)
    }

    fun readScrubbedLog(): String = store?.readAllScrubbed() ?: ""

    fun entryCount(): Int = store?.entryCount() ?: 0

    fun clear() {
        store?.clear()
    }
}
