// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.ai

/**
 * Normalized OS thermal status levels shared across Android and iOS.
 */
enum class SharedThermalLevel(val severity: Int, val label: String) {
    NONE(0, "Normal"),
    LIGHT(1, "Light"),
    MODERATE(2, "Moderate"),
    SEVERE(3, "Severe"),
    CRITICAL(4, "Critical");

    companion object {
        fun fromAndroidThermalStatus(status: Int): SharedThermalLevel = when {
            status <= 0 -> NONE
            status == 1 -> LIGHT
            status == 2 -> MODERATE
            status == 3 -> SEVERE
            else -> CRITICAL
        }
    }
}

data class SharedDeviceHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalLevel: SharedThermalLevel,
    val availableRamMb: Long,
    val totalRamMb: Long,
    val freeStorageMb: Long
) {
    companion object {
        fun healthyDefault(): SharedDeviceHealthSnapshot = SharedDeviceHealthSnapshot(
            batteryPercent = 85,
            isCharging = false,
            thermalLevel = SharedThermalLevel.NONE,
            availableRamMb = 2048L,
            totalRamMb = 6144L,
            freeStorageMb = 8192L
        )
    }
}

data class SharedGuardrailDecision(
    val allowLlmInference: Boolean,
    val reason: String?,
    val trippedChecks: List<String>
)

/**
 * Pure-Kotlin Thermal, Battery & RAM Guardrail for On-Device LLMs
 * (Single Source of Truth for Android & iOS).
 */
object DeviceHealthGuard {

    const val MIN_BATTERY_PERCENT: Int = 15
    const val MIN_AVAILABLE_RAM_MB: Long = 512L
    val MIN_THERMAL_BLOCK_LEVEL: SharedThermalLevel = SharedThermalLevel.MODERATE

    fun evaluate(snapshot: SharedDeviceHealthSnapshot): SharedGuardrailDecision {
        val tripped = mutableListOf<String>()

        if (snapshot.batteryPercent in 0 until MIN_BATTERY_PERCENT && !snapshot.isCharging) {
            tripped.add("Low battery (${snapshot.batteryPercent}% unplugged)")
        }
        if (snapshot.thermalLevel.severity >= MIN_THERMAL_BLOCK_LEVEL.severity) {
            tripped.add("Thermal throttling (${snapshot.thermalLevel.label})")
        }
        if (snapshot.availableRamMb in 0L until MIN_AVAILABLE_RAM_MB) {
            tripped.add("Low available RAM (${snapshot.availableRamMb} MB)")
        }

        val allow = tripped.isEmpty()
        val reason = if (allow) {
            null
        } else {
            "${tripped.joinToString(" • ")} — routed to <10ms Fast Engine"
        }
        return SharedGuardrailDecision(allowLlmInference = allow, reason = reason, trippedChecks = tripped)
    }

    fun hasSufficientStorageForInstall(freeStorageMb: Long, modelSizeMb: Int): Boolean {
        val requiredMb = (modelSizeMb.coerceAtLeast(1) * 2L).coerceAtLeast(256L)
        return freeStorageMb >= requiredMb
    }
}
