// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.shared.ai.DeviceHealthGuard as SharedDeviceHealthGuard
import com.whimsafe.shared.ai.SharedDeviceHealthSnapshot
import com.whimsafe.shared.ai.SharedThermalLevel

/**
 * Normalized OS thermal status levels mapped from Android `PowerManager.THERMAL_STATUS_*`
 * (API 29+) delegating policy to `:shared`.
 */
enum class ThermalLevel(val severity: Int, val label: String) {
    NONE(0, "Normal"),
    LIGHT(1, "Light"),
    MODERATE(2, "Moderate"),
    SEVERE(3, "Severe"),
    CRITICAL(4, "Critical");

    internal fun toShared(): SharedThermalLevel = when (this) {
        NONE -> SharedThermalLevel.NONE
        LIGHT -> SharedThermalLevel.LIGHT
        MODERATE -> SharedThermalLevel.MODERATE
        SEVERE -> SharedThermalLevel.SEVERE
        CRITICAL -> SharedThermalLevel.CRITICAL
    }

    companion object {
        fun fromAndroidThermalStatus(status: Int): ThermalLevel =
            when (SharedThermalLevel.fromAndroidThermalStatus(status)) {
                SharedThermalLevel.NONE -> NONE
                SharedThermalLevel.LIGHT -> LIGHT
                SharedThermalLevel.MODERATE -> MODERATE
                SharedThermalLevel.SEVERE -> SEVERE
                SharedThermalLevel.CRITICAL -> CRITICAL
            }
    }
}

data class DeviceHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalLevel: ThermalLevel,
    val availableRamMb: Long,
    val totalRamMb: Long,
    val freeStorageMb: Long
) {
    internal fun toShared(): SharedDeviceHealthSnapshot = SharedDeviceHealthSnapshot(
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        thermalLevel = thermalLevel.toShared(),
        availableRamMb = availableRamMb,
        totalRamMb = totalRamMb,
        freeStorageMb = freeStorageMb
    )

    companion object {
        fun healthyDefault(): DeviceHealthSnapshot = DeviceHealthSnapshot(
            batteryPercent = 85,
            isCharging = false,
            thermalLevel = ThermalLevel.NONE,
            availableRamMb = 2048L,
            totalRamMb = 6144L,
            freeStorageMb = 8192L
        )
    }
}

data class GuardrailDecision(
    val allowLlmInference: Boolean,
    val reason: String?,
    val trippedChecks: List<String>
)

/**
 * Android adapter delegating Thermal, Battery & RAM Guardrail checks to `:shared` [SharedDeviceHealthGuard].
 */
object DeviceHealthGuard {

    const val MIN_BATTERY_PERCENT: Int = SharedDeviceHealthGuard.MIN_BATTERY_PERCENT
    const val MIN_AVAILABLE_RAM_MB: Long = SharedDeviceHealthGuard.MIN_AVAILABLE_RAM_MB
    val MIN_THERMAL_BLOCK_LEVEL: ThermalLevel = ThermalLevel.MODERATE

    fun evaluate(snapshot: DeviceHealthSnapshot): GuardrailDecision {
        val shared = SharedDeviceHealthGuard.evaluate(snapshot.toShared())
        return GuardrailDecision(
            allowLlmInference = shared.allowLlmInference,
            reason = shared.reason,
            trippedChecks = shared.trippedChecks
        )
    }

    fun hasSufficientStorageForInstall(freeStorageMb: Long, modelSizeMb: Int): Boolean =
        SharedDeviceHealthGuard.hasSufficientStorageForInstall(freeStorageMb, modelSizeMb)
}
