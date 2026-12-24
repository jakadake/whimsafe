// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.data

import com.whimsafe.shared.ai.SharedAiRiskProfile
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedPaydayScheduleType

/**
 * Pure-Kotlin v1 (5-field) -> v2 (9-field) -> v3 (10-field) pipe-delimited settings codec
 * shared between Android and iOS (Single Source of Truth).
 */
object UserFinanceSettingsCodec {

    private const val MIN_VALID_YEAR = 2000
    private const val MAX_VALID_YEAR = 2100
    private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    private fun sanitizeField(raw: String): String =
        raw.replace("|", "")
            .replace("\r", "")
            .replace("\n", "")
            .trim()

    /**
     * Pure-Kotlin Gregorian calendar validator matching `PaydayCountdownCalculator.validateAnchorDate`
     * without requiring `java.time.LocalDate`.
     */
    fun isValidIsoDate(isoDate: String): Boolean {
        val trimmed = isoDate.trim()
        if (!isoDateRegex.matches(trimmed)) return false
        val year = trimmed.substring(0, 4).toIntOrNull() ?: return false
        val month = trimmed.substring(5, 7).toIntOrNull() ?: return false
        val day = trimmed.substring(8, 10).toIntOrNull() ?: return false
        if (year !in MIN_VALID_YEAR..MAX_VALID_YEAR) return false
        if (month !in 1..12) return false
        val maxDay = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> return false
        }
        return day in 1..maxDay
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun serialize(s: SharedFinanceSettings): String {
        val cleanAnchor = sanitizeField(s.paydayAnchorDateIso).let { candidate ->
            if (isValidIsoDate(candidate)) candidate else ""
        }
        return listOf(
            s.monthlyNetIncomeCents.coerceAtLeast(0L).toString(),
            s.daysUntilNextPayday.coerceIn(1, 31).toString(),
            s.safetyCushionCents.coerceAtLeast(0L).toString(),
            sanitizeField(s.localLlmModelPath).ifBlank { "gemma3-1b-it-int4.task" },
            sanitizeField(s.preferredAiMode).ifBlank { "AUTO_LOCAL" },
            s.paydayScheduleType.name,
            cleanAnchor,
            s.adjustPaydayForWeekends.toString(),
            s.waterfallExpanded.toString(),
            s.aiRiskProfile.name
        ).joinToString("|")
    }

    fun deserialize(raw: String?): SharedFinanceSettings {
        if (raw.isNullOrBlank()) return SharedFinanceSettings()
        val parts = raw.split("|")
        if (parts.size < 5) return SharedFinanceSettings()

        val scheduleType = parts.getOrNull(5)
            ?.let { name -> runCatching { SharedPaydayScheduleType.valueOf(name.trim()) }.getOrNull() }
            ?: SharedPaydayScheduleType.MANUAL

        val anchorIso = parts.getOrNull(6)
            ?.trim()
            ?.takeIf { isValidIsoDate(it) }
            ?: ""

        val adjustWeekends = parts.getOrNull(7)
            ?.trim()
            ?.toBooleanStrictOrNull()
            ?: true

        val waterfallExpanded = parts.getOrNull(8)
            ?.trim()
            ?.toBooleanStrictOrNull()
            ?: false

        val riskProfile = SharedAiRiskProfile.fromRaw(parts.getOrNull(9))

        return SharedFinanceSettings(
            monthlyNetIncomeCents = parts[0].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 490_000L,
            daysUntilNextPayday = parts[1].trim().toIntOrNull()?.coerceIn(1, 31) ?: 9,
            safetyCushionCents = parts[2].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 20_000L,
            localLlmModelPath = sanitizeField(parts[3]).ifBlank { "gemma3-1b-it-int4.task" },
            preferredAiMode = sanitizeField(parts[4]).ifBlank { "AUTO_LOCAL" },
            paydayScheduleType = scheduleType,
            paydayAnchorDateIso = anchorIso,
            adjustPaydayForWeekends = adjustWeekends,
            waterfallExpanded = waterfallExpanded,
            aiRiskProfile = riskProfile
        )
    }
}
