// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * UI-ready status snapshot of a single cataloged `.task` model slot (#13 & #17).
 */
data class InstalledModelStatus(
    val spec: LocalModelSpec,
    val verification: ModelVerificationResult
)

/**
 * Android hardware telemetry adapter feeding [DeviceHealthGuard] & [AiQueryRouter] (#17).
 * Guards API 29+ `PowerManager.currentThermalStatus` cleanly for `minSdk = 26`.
 */
class AndroidDeviceHealthProvider(private val context: Context) {

    fun snapshot(): DeviceHealthSnapshot {
        val appContext = context.applicationContext

        // Battery % and charging state
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        // OS Thermal status (API 29+)
        val thermalLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ThermalLevel.fromAndroidThermalStatus(pm?.currentThermalStatus ?: 0)
        } else {
            ThermalLevel.NONE
        }

        // Available & total RAM
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val (availRamMb, totalRamMb) = if (am != null) {
            am.getMemoryInfo(memInfo)
            (memInfo.availMem / (1024L * 1024L)) to (memInfo.totalMem / (1024L * 1024L))
        } else {
            2048L to 4096L
        }

        // Free app-private storage
        val freeStorageMb = runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        }.getOrDefault(4096L)

        return DeviceHealthSnapshot(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            thermalLevel = thermalLevel,
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb,
            freeStorageMb = freeStorageMb
        )
    }
}

/**
 * Local Model Manager for app-private `filesDir/models/` `.task` weights (Phase 2 #13 & #17).
 *
 * Security invariants:
 * - Zero `INTERNET` permission: models are extracted from bundled assets or imported via local
 *   Android `OpenDocument` file picker only.
 * - Strict canonical-path containment inside `filesDir/models/` (preserves VULN-01 hardening).
 * - Verifies free storage (`>= 2x model size`) and streaming SHA-256 before promoting any file;
 *   tampered or undersized files are deleted immediately.
 */
class LocalModelManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val modelsDir: File
        get() = File(appContext.filesDir, "models").apply { mkdirs() }

    fun resolveTrustedFile(fileName: String): File? {
        if (!ModelIntegrityVerifier.isSafeModelFileName(fileName)) return null
        val candidate = File(modelsDir, fileName.trim())
        val prefix = modelsDir.canonicalPath + File.separator
        return if (candidate.canonicalPath.startsWith(prefix)) candidate else null
    }

    fun getFreeStorageMb(): Long = runCatching {
        StatFs(modelsDir.absolutePath).availableBytes / (1024L * 1024L)
    }.getOrDefault(0L)

    fun listModelStatuses(): List<InstalledModelStatus> {
        return LocalModelCatalog.ALL.map { spec ->
            val file = resolveTrustedFile(spec.fileName)
            val result = ModelIntegrityVerifier.verifyFile(file, spec.expectedSha256Hex, spec.minSizeBytes)
            InstalledModelStatus(spec, result)
        }
    }

    fun verifyModelBeforeLoad(fileName: String, expectedSha256Hex: String? = null): ModelVerificationResult {
        val spec = LocalModelCatalog.findByFileName(fileName)
        val file = resolveTrustedFile(fileName)
        return ModelIntegrityVerifier.verifyFile(
            file = file,
            expectedSha256Hex = expectedSha256Hex ?: spec?.expectedSha256Hex,
            minSizeBytes = spec?.minSizeBytes ?: 1_000_000L
        )
    }

    /**
     * Extracts a bundled `.task` asset from `assets/models/<fileName>` if packaged in an asset pack.
     */
    suspend fun extractBundledAssetIfPresent(spec: LocalModelSpec): Result<ModelVerificationResult> = withContext(Dispatchers.IO) {
        val target = resolveTrustedFile(spec.fileName)
            ?: return@withContext Result.failure(SecurityException("Rejected untrusted model filename."))
        if (!DeviceHealthGuard.hasSufficientStorageForInstall(getFreeStorageMb(), spec.approxSizeMb)) {
            return@withContext Result.failure(IllegalStateException("Insufficient free storage for ${spec.displayName}."))
        }
        val temp = File(modelsDir, "${spec.fileName}.tmp")
        try {
            appContext.assets.open("models/${spec.fileName}").use { input ->
                temp.outputStream().use { output -> input.copyTo(output, bufferSize = 65_536) }
            }
            val verify = ModelIntegrityVerifier.verifyFile(temp, spec.expectedSha256Hex, spec.minSizeBytes)
            if (!verify.isLoadable) {
                temp.delete()
                return@withContext Result.failure(SecurityException(verify.detail))
            }
            if (target.exists()) target.delete()
            temp.renameTo(target)
            Result.success(verify)
        } catch (t: Throwable) {
            temp.delete()
            Result.failure(t)
        }
    }

    /**
     * Imports a user-selected local `.task` file from Android storage into app-private `filesDir/models/`,
     * verifying size and SHA-256 before making it loadable.
     */
    suspend fun importModelFromUri(
        uri: Uri,
        targetFileName: String,
        expectedSha256Hex: String? = null
    ): Result<ModelVerificationResult> = withContext(Dispatchers.IO) {
        val spec = LocalModelCatalog.findByFileName(targetFileName)
        val target = resolveTrustedFile(targetFileName)
            ?: return@withContext Result.failure(SecurityException("Invalid .task target filename."))
        val requiredMb = spec?.approxSizeMb ?: 256
        if (!DeviceHealthGuard.hasSufficientStorageForInstall(getFreeStorageMb(), requiredMb)) {
            return@withContext Result.failure(IllegalStateException("Insufficient storage (need >= ${requiredMb * 2} MB free)."))
        }

        val temp = File(modelsDir, "${target.name}.importing")
        try {
            val stream = appContext.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected model file."))
            stream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output, bufferSize = 65_536) }
            }
            val verify = ModelIntegrityVerifier.verifyFile(
                file = temp,
                expectedSha256Hex = expectedSha256Hex ?: spec?.expectedSha256Hex,
                minSizeBytes = spec?.minSizeBytes ?: 1_000_000L
            )
            if (!verify.isLoadable) {
                temp.delete()
                return@withContext Result.failure(SecurityException(verify.detail))
            }
            if (target.exists()) target.delete()
            temp.renameTo(target)
            Result.success(verify)
        } catch (t: Throwable) {
            temp.delete()
            Result.failure(t)
        }
    }

    fun deleteModel(fileName: String): Boolean {
        val target = resolveTrustedFile(fileName) ?: return false
        return if (target.exists()) target.delete() else false
    }
}
