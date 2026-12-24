// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedPaydayScheduleType
import com.whimsafe.shared.time.IsoDate

data class SharedPaydayCountdownResult(
    val effectiveDaysUntilPayday: Int,
    val nextPaydayDate: IsoDate?,
    val isAutoComputed: Boolean,
    val adjustedFromWeekend: Boolean,
    val scheduleType: SharedPaydayScheduleType
)

/**
 * Pure-Kotlin auto-countdown engine for "Days Until Payday" (Single Source of Truth for Android & iOS).
 * Zero `java.time` dependency — powered by [IsoDate].
 */
object PaydayCountdownCalculator {

    private const val MIN_VALID_YEAR = 2000
    private const val MAX_VALID_YEAR = 2100
    private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun validateAnchorDate(isoDate: String): String? {
        val trimmed = isoDate.trim()
        if (trimmed.isBlank()) return "Enter an anchor payday date (YYYY-MM-DD)."
        if (!isoDateRegex.matches(trimmed)) {
            return "Use YYYY-MM-DD format (e.g., 2026-12-25)."
        }
        val parsed = IsoDate.parseOrNull(trimmed)
            ?: return "Invalid calendar date (check month/day)."
        if (parsed.year !in MIN_VALID_YEAR..MAX_VALID_YEAR) {
            return "Year must be between $MIN_VALID_YEAR and $MAX_VALID_YEAR."
        }
        return null
    }

    fun compute(today: IsoDate, settings: SharedFinanceSettings): SharedPaydayCountdownResult {
        val manualDays = settings.daysUntilNextPayday.coerceIn(1, 31)
        if (settings.paydayScheduleType == SharedPaydayScheduleType.MANUAL) {
            return SharedPaydayCountdownResult(
                effectiveDaysUntilPayday = manualDays,
                nextPaydayDate = null,
                isAutoComputed = false,
                adjustedFromWeekend = false,
                scheduleType = SharedPaydayScheduleType.MANUAL
            )
        }

        if (validateAnchorDate(settings.paydayAnchorDateIso) != null) {
            return SharedPaydayCountdownResult(
                effectiveDaysUntilPayday = manualDays,
                nextPaydayDate = null,
                isAutoComputed = false,
                adjustedFromWeekend = false,
                scheduleType = SharedPaydayScheduleType.MANUAL
            )
        }

        val anchor = IsoDate.parseOrNull(settings.paydayAnchorDateIso.trim())!!
        val (adjustedPayday, wasWeekendAdjusted) = resolveNextPayday(
            today = today,
            anchor = anchor,
            scheduleType = settings.paydayScheduleType,
            adjustForWeekends = settings.adjustPaydayForWeekends
        )

        val rawDays = IsoDate.daysBetween(today, adjustedPayday).toInt()
        val effectiveDays = rawDays.coerceIn(1, 31)

        return SharedPaydayCountdownResult(
            effectiveDaysUntilPayday = effectiveDays,
            nextPaydayDate = adjustedPayday,
            isAutoComputed = true,
            adjustedFromWeekend = wasWeekendAdjusted,
            scheduleType = settings.paydayScheduleType
        )
    }

    private fun resolveNextPayday(
        today: IsoDate,
        anchor: IsoDate,
        scheduleType: SharedPaydayScheduleType,
        adjustForWeekends: Boolean
    ): Pair<IsoDate, Boolean> = when (scheduleType) {
        SharedPaydayScheduleType.WEEKLY -> resolveFixedInterval(today, anchor, 7L, adjustForWeekends)
        SharedPaydayScheduleType.BIWEEKLY -> resolveFixedInterval(today, anchor, 14L, adjustForWeekends)
        SharedPaydayScheduleType.MONTHLY -> resolveMonthly(today, anchor.dayOfMonth, adjustForWeekends)
        SharedPaydayScheduleType.SEMI_MONTHLY -> resolveSemiMonthly(today, anchor.dayOfMonth, adjustForWeekends)
        SharedPaydayScheduleType.MANUAL -> today.plusDays(1L) to false
    }

    private fun resolveFixedInterval(
        today: IsoDate,
        anchor: IsoDate,
        periodDays: Long,
        adjustForWeekends: Boolean
    ): Pair<IsoDate, Boolean> {
        val diff = IsoDate.daysBetween(anchor, today)
        val cycleIndex = if (diff <= 0L) 0L else diff / periodDays
        for (offset in 0L..3L) {
            val rawCandidate = anchor.plusDays((cycleIndex + offset) * periodDays)
            val (adjusted, wasAdjusted) = applyWeekendRule(rawCandidate, adjustForWeekends)
            if (!adjusted.isBefore(today)) {
                return adjusted to wasAdjusted
            }
        }
        val fallback = anchor.plusDays((cycleIndex + 4L) * periodDays)
        return applyWeekendRule(fallback, adjustForWeekends)
    }

    private fun resolveMonthly(
        today: IsoDate,
        anchorDay: Int,
        adjustForWeekends: Boolean
    ): Pair<IsoDate, Boolean> {
        for (monthOffset in 0..3) {
            val (y, m) = addMonths(today.year, today.month, monthOffset)
            val day = anchorDay.coerceAtMost(IsoDate.lengthOfMonth(y, m))
            val rawCandidate = IsoDate(y, m, day)
            val (adjusted, wasAdjusted) = applyWeekendRule(rawCandidate, adjustForWeekends)
            if (!adjusted.isBefore(today)) {
                return adjusted to wasAdjusted
            }
        }
        val (ny, nm) = addMonths(today.year, today.month, 1)
        return applyWeekendRule(IsoDate(ny, nm, anchorDay.coerceAtMost(IsoDate.lengthOfMonth(ny, nm))), adjustForWeekends)
    }

    private fun resolveSemiMonthly(
        today: IsoDate,
        anchorDay: Int,
        adjustForWeekends: Boolean
    ): Pair<IsoDate, Boolean> {
        val (firstDay, secondDay) = when {
            anchorDay == 1 || anchorDay == 15 -> 1 to 15
            anchorDay < 15 -> anchorDay to (anchorDay + 15)
            else -> (anchorDay - 15).coerceAtLeast(1) to anchorDay
        }

        val candidates = buildList {
            for (monthOffset in 0..2) {
                val (y, m) = addMonths(today.year, today.month, monthOffset)
                val maxD = IsoDate.lengthOfMonth(y, m)
                val d1 = firstDay.coerceAtMost(maxD)
                val d2 = secondDay.coerceAtMost(maxD)
                add(IsoDate(y, m, d1))
                if (d2 != d1) add(IsoDate(y, m, d2))
            }
        }

        for (rawCandidate in candidates) {
            val (adjusted, wasAdjusted) = applyWeekendRule(rawCandidate, adjustForWeekends)
            if (!adjusted.isBefore(today)) {
                return adjusted to wasAdjusted
            }
        }
        val (ny, nm) = addMonths(today.year, today.month, 1)
        return applyWeekendRule(IsoDate(ny, nm, firstDay.coerceAtMost(IsoDate.lengthOfMonth(ny, nm))), adjustForWeekends)
    }

    private fun addMonths(year: Int, month: Int, offset: Int): Pair<Int, Int> {
        val total = year * 12 + (month - 1) + offset
        val newYear = total.floorDiv(12)
        val newMonth = total.mod(12) + 1
        return newYear to newMonth
    }

    private fun applyWeekendRule(date: IsoDate, adjustForWeekends: Boolean): Pair<IsoDate, Boolean> {
        if (!adjustForWeekends) return date to false
        return when (date.dayOfWeekIso()) {
            6 -> date.minusDays(1L) to true // Saturday -> Friday
            7 -> date.minusDays(2L) to true // Sunday -> Friday
            else -> date to false
        }
    }
}
