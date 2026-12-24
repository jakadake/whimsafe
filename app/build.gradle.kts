// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import java.time.Instant

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.whimsafe.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.whimsafe.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0.0-alpha3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Encrypted Local Storage (Room + SQLCipher AES-256 + Google Tink AEAD)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.sqlite.ktx)
    implementation(libs.sqlcipher.android)
    implementation(libs.tink.android)
    ksp(libs.androidx.room.compiler)

    // Biometric & Device Credential Access Control
    implementation(libs.androidx.biometric)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)

    // On-device / Local AI stack (zero cloud latency, data stays on device)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.mediapipe.tasks.genai)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.ui.tooling)
}

/**
 * Phase 2 #12 — PII-Free Diagnostic Unit Test & Benchmark Report Generator.
 * Parses JUnit 4 XML suite outputs + safe host telemetry (scrubbing usernames, local paths, and PII)
 * and writes a returnable Markdown benchmark report to `docs/qa/WhimSafe-Diagnostic-Benchmark-Report.md`.
 */
tasks.register("generateDiagnosticTestReport") {
    group = "verification"
    description = "Generates a PII-free diagnostic unit test & hardware benchmark report."
    dependsOn("testDebugUnitTest")

    val xmlDir = layout.buildDirectory.dir("test-results/testDebugUnitTest")
    val outFile = rootProject.layout.projectDirectory.file("docs/qa/WhimSafe-Diagnostic-Benchmark-Report.md")

    doLast {
        val resultsDir = xmlDir.get().asFile
        val xmlFiles = resultsDir.listFiles { f -> f.name.startsWith("TEST-") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            ?: emptyList()

        val testsuiteRegex = Regex("""<testsuite\b([^>]*)>""")
        val attrRegex = Regex("""(\w+)="([^"]*)"""")

        val rows = xmlFiles.mapNotNull { file ->
            val xml = file.readText(Charsets.UTF_8)
            val m = testsuiteRegex.find(xml) ?: return@mapNotNull null
            val attrs = attrRegex.findAll(m.groupValues[1]).associate { it.groupValues[1] to it.groupValues[2] }
            val name = attrs["name"]?.substringAfterLast('.') ?: return@mapNotNull null
            mapOf(
                "name" to name,
                "tests" to (attrs["tests"]?.toIntOrNull() ?: 0),
                "failures" to (attrs["failures"]?.toIntOrNull() ?: 0),
                "errors" to (attrs["errors"]?.toIntOrNull() ?: 0),
                "time" to (attrs["time"]?.toDoubleOrNull() ?: 0.0)
            )
        }

        val rt = Runtime.getRuntime()
        val usedHeapMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxHeapMb = rt.maxMemory() / (1024L * 1024L)
        val totalTests = rows.sumOf { it["tests"] as Int }
        val totalFailures = rows.sumOf { it["failures"] as Int }
        val totalErrors = rows.sumOf { it["errors"] as Int }
        val totalTime = rows.sumOf { it["time"] as Double }
        val status = if (totalFailures == 0 && totalErrors == 0 && rows.isNotEmpty()) "PASS" else "FAIL"

        var report = buildString {
            appendLine("<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->")
            appendLine("# WhimSafe — PII-Free Diagnostic Unit Test & Benchmark Report")
            appendLine()
            appendLine("- **Status:** `$status` ($totalTests tests across ${rows.size} suites, $totalFailures failures, $totalErrors errors)")
            appendLine("- **Generated (UTC):** `${Instant.now()}`")
            appendLine("- **Platform / OS:** `${System.getProperty("os.name")}` (`${System.getProperty("os.arch")}`)")
            appendLine("- **JVM / JDK:** `${System.getProperty("java.version")}` | **CPU Cores:** `${rt.availableProcessors()}`")
            appendLine("- **JVM Heap:** `${usedHeapMb} MB` used / `${maxHeapMb} MB` max")
            appendLine("- **Total Suite Runtime:** `${"%.3f".format(totalTime)} s`")
            appendLine()
            appendLine("## Per-Suite Breakdown")
            appendLine("| Suite | Tests | Failures | Errors | Runtime (s) | Status |")
            appendLine("| :--- | ---: | ---: | ---: | ---: | :---: |")
            rows.forEach { r ->
                val f = r["failures"] as Int
                val e = r["errors"] as Int
                val s = if (f == 0 && e == 0) "PASS" else "FAIL"
                appendLine("| `${r["name"]}` | ${r["tests"]} | $f | $e | ${"%.3f".format(r["time"] as Double)} | $s |")
            }
            appendLine()
            appendLine("_Verified PII-Free: zero local usernames, filesystem paths, account numbers, or balances included._")
        }

        // Scrub any accidental host username / home directory path / email patterns
        val userHome = System.getProperty("user.home") ?: ""
        val userName = System.getProperty("user.name") ?: ""
        if (userHome.isNotBlank()) report = report.replace(userHome, "[PATH_REDACTED]", ignoreCase = true)
        if (userName.length >= 3) {
            report = report.replace(Regex("""(?i)[A-Z]:\\Users\\${Regex.escape(userName)}"""), "[PATH_REDACTED]")
        }
        report = report.replace(Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"""), "[EMAIL_REDACTED]")

        val target = outFile.asFile
        target.parentFile.mkdirs()
        target.writeText(report, Charsets.UTF_8)
        logger.lifecycle("Generated PII-free diagnostic benchmark report: ${target.name} (${rows.size} suites, $totalTests tests)")
    }
}
