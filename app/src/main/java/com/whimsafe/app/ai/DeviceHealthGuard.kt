// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

/**
 * Normalized OS thermal status levels mapped from Android `PowerManager.THERMAL_STATUS_*`
 * (API 29+) so pure-Kotlin guardrails remain 100% JVM-testable without Robolectric.
 */
enum class ThermalLevel(val severity: Int, val label: String) {
    NONE(0, "Normal"),
    LIGHT(1, "Light"),
    MODERATE(2, "Moderate"),
    SEVERE(3, "Severe"),
    CRITICAL(4, "Critical");

    companion object {
        fun fromAndroidThermalStatus(status: Int): ThermalLevel = when {
            status <= 0 -> NONE
            status == 1 -> LIGHT
            status == 2 -> MODERATE
            status == 3 -> SEVERE
            else -> CRITICAL
        }
    }
}

/**
 * Point-in-time hardware health snapshot evaluated before invoking any on-device LLM.
 */
data class DeviceHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalLevel: ThermalLevel,
    val availableRamMb: Long,
    val totalRamMb: Long,
    val freeStorageMb: Long
) {
    companion object {
        /** Safe default used in pure JVM unit tests or when OS telemetry is unavailable. */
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

/**
 * Result of [DeviceHealthGuard.evaluate]: when [allowLlmInference] is `false`, [AiQueryRouter]
 * forces an immediate fallback to the `<10ms` deterministic Kotlin Fast Engine regardless of
 * user preference to prevent OOM crashes, battery drain, or thermal throttling.
 */
data class GuardrailDecision(
    val allowLlmInference: Boolean,
    val reason: String?,
    val trippedChecks: List<String>
)

/**
 * Pure-Kotlin Thermal, Battery & RAM Guardrail for On-Device LLMs (Phase 2 #17).
 *
 * Thresholds:
 * - Battery `< 15%` AND not charging -> block LLM
 * - Thermal `>= MODERATE` -> block LLM
 * - Available RAM `< 512 MB` -> block LLM
 * - Model install free storage `< 2x modelSizeMb` (min 256 MB) -> block install
 */
object DeviceHealthGuard {

    const val MIN_BATTERY_PERCENT: Int = 15
    const val MIN_AVAILABLE_RAM_MB: Long = 512L
    val MIN_THERMAL_BLOCK_LEVEL: ThermalLevel = ThermalLevel.MODERATE

    fun evaluate(snapshot: DeviceHealthSnapshot): GuardrailDecision {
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
        return GuardrailDecision(allowLlmInference = allow, reason = reason, trippedChecks = tripped)
    }

    /** Requires at least 2x model size free (floor 256 MB) before unpacking/importing a `.task` file. */
    fun hasSufficientStorageForInstall(freeStorageMb: Long, modelSizeMb: Int): Boolean {
        val requiredMb = (modelSizeMb.coerceAtLeast(1) * 2L).coerceAtLeast(256L)
        return freeStorageMb >= requiredMb
    }
}
