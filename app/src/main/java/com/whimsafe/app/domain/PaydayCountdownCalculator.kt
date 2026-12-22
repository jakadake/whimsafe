// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.UserFinanceSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Output of [PaydayCountdownCalculator.compute], feeding both the Hero "Until Payday" pill
 * and `WhimBalanceCalculator` so the Daily Whim Allowance automatically stays fresh every morning.
 *
 * Invariants:
 * - [effectiveDaysUntilPayday] is always in `1..31` (payday == today returns `1` to prevent
 *   divide-by-zero in daily allowance math).
 * - When [isAutoComputed] is `false`, [nextPaydayDate] is `null` and [adjustedFromWeekend] is `false`.
 */
data class PaydayCountdownResult(
    val effectiveDaysUntilPayday: Int,
    val nextPaydayDate: LocalDate?,
    val isAutoComputed: Boolean,
    val adjustedFromWeekend: Boolean,
    val scheduleType: PaydayScheduleType
)

/**
 * Pure-Kotlin auto-countdown engine for "Days Until Payday" (Phase 2 #5).
 *
 * Architectural "Why":
 * Uses `java.time.LocalDate` (native since Android API 26, our exact `minSdk`) for zero extra
 * dependencies and deterministic, timezone-bug-free calendar math (leap years, 28/30/31-day
 * months, and weekend-to-Friday bank direct-deposit rollovers).
 */
object PaydayCountdownCalculator {

    private const val MIN_VALID_YEAR = 2000
    private const val MAX_VALID_YEAR = 2100

    /**
     * Validates an ISO-8601 anchor date string (`YYYY-MM-DD`).
     * Returns `null` when valid, or a concise human-readable error message for inline UI display.
     */
    fun validateAnchorDate(isoDate: String): String? {
        val trimmed = isoDate.trim()
        if (trimmed.isBlank()) return "Enter an anchor payday date (YYYY-MM-DD)."
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) {
            return "Use YYYY-MM-DD format (e.g., 2026-12-25)."
        }
        val parsed = runCatching { LocalDate.parse(trimmed) }.getOrNull()
            ?: return "Invalid calendar date (check month/day)."
        if (parsed.year !in MIN_VALID_YEAR..MAX_VALID_YEAR) {
            return "Year must be between $MIN_VALID_YEAR and $MAX_VALID_YEAR."
        }
        return null
    }

    /**
     * Computes the effective days remaining until the next payday relative to [today].
     *
     * Fallback contract:
     * - If `settings.paydayScheduleType == MANUAL` or `paydayAnchorDateIso` fails validation,
     *   gracefully falls back to `settings.daysUntilNextPayday.coerceIn(1, 31)` so calculations
     *   never throw or crash on corrupt/legacy preferences.
     */
    fun compute(today: LocalDate, settings: UserFinanceSettings): PaydayCountdownResult {
        val manualDays = settings.daysUntilNextPayday.coerceIn(1, 31)
        if (settings.paydayScheduleType == PaydayScheduleType.MANUAL) {
            return PaydayCountdownResult(
                effectiveDaysUntilPayday = manualDays,
                nextPaydayDate = null,
                isAutoComputed = false,
                adjustedFromWeekend = false,
                scheduleType = PaydayScheduleType.MANUAL
            )
        }

        if (validateAnchorDate(settings.paydayAnchorDateIso) != null) {
            return PaydayCountdownResult(
                effectiveDaysUntilPayday = manualDays,
                nextPaydayDate = null,
                isAutoComputed = false,
                adjustedFromWeekend = false,
                scheduleType = PaydayScheduleType.MANUAL
            )
        }

        val anchor = LocalDate.parse(settings.paydayAnchorDateIso.trim())
        val (adjustedPayday, wasWeekendAdjusted) = resolveNextPayday(
            today = today,
            anchor = anchor,
            scheduleType = settings.paydayScheduleType,
            adjustForWeekends = settings.adjustPaydayForWeekends
        )

        val rawDays = ChronoUnit.DAYS.between(today, adjustedPayday).toInt()
        // Payday today (0 days) clamps to 1 day so daily whim allowance divides safely by 1.
        val effectiveDays = rawDays.coerceIn(1, 31)

        return PaydayCountdownResult(
            effectiveDaysUntilPayday = effectiveDays,
            nextPaydayDate = adjustedPayday,
            isAutoComputed = true,
            adjustedFromWeekend = wasWeekendAdjusted,
            scheduleType = settings.paydayScheduleType
        )
    }

    /**
     * Finds the earliest scheduled payday whose weekend-adjusted date is `>= today`.
     * Handles anchors both in the past (years ago) and in the future.
     */
    private fun resolveNextPayday(
        today: LocalDate,
        anchor: LocalDate,
        scheduleType: PaydayScheduleType,
        adjustForWeekends: Boolean
    ): Pair<LocalDate, Boolean> {
        return when (scheduleType) {
            PaydayScheduleType.WEEKLY -> resolveFixedInterval(today, anchor, 7L, adjustForWeekends)
            PaydayScheduleType.BIWEEKLY -> resolveFixedInterval(today, anchor, 14L, adjustForWeekends)
            PaydayScheduleType.MONTHLY -> resolveMonthly(today, anchor.dayOfMonth, adjustForWeekends)
            PaydayScheduleType.SEMI_MONTHLY -> resolveSemiMonthly(today, anchor.dayOfMonth, adjustForWeekends)
            PaydayScheduleType.MANUAL -> today.plusDays(1) to false
        }
    }

    /**
     * O(1) modular step calculation for WEEKLY (7d) and BIWEEKLY (14d) schedules, avoiding
     * slow loops even if an anchor date is decades in the past or future.
     */
    private fun resolveFixedInterval(
        today: LocalDate,
        anchor: LocalDate,
        periodDays: Long,
        adjustForWeekends: Boolean
    ): Pair<LocalDate, Boolean> {
        val diff = ChronoUnit.DAYS.between(anchor, today)
        var cycleIndex = if (diff <= 0L) 0L else diff / periodDays
        // Check candidate at cycleIndex, then cycleIndex + 1, + 2 to account for Friday rollover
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

    /**
     * Monthly schedule preserving [anchorDay] (clamped to each month's actual length so
     * anchor day 31 maps cleanly to Feb 28/29 and Apr 30).
     */
    private fun resolveMonthly(
        today: LocalDate,
        anchorDay: Int,
        adjustForWeekends: Boolean
    ): Pair<LocalDate, Boolean> {
        var ym = YearMonth.from(today)
        for (monthOffset in 0L..3L) {
            val targetYm = ym.plusMonths(monthOffset)
            val day = anchorDay.coerceAtMost(targetYm.lengthOfMonth())
            val rawCandidate = targetYm.atDay(day)
            val (adjusted, wasAdjusted) = applyWeekendRule(rawCandidate, adjustForWeekends)
            if (!adjusted.isBefore(today)) {
                return adjusted to wasAdjusted
            }
        }
        val nextYm = ym.plusMonths(1)
        return applyWeekendRule(nextYm.atDay(anchorDay.coerceAtMost(nextYm.lengthOfMonth())), adjustForWeekends)
    }

    /**
     * Semi-monthly schedule: two paydays per calendar month.
     * - Standard 1st & 15th if [anchorDay] is 1 or 15.
     * - If [anchorDay] <= 15: `(anchorDay, min(anchorDay + 15, monthLen))` (e.g., 10th & 25th).
     * - If [anchorDay] > 15: `(anchorDay - 15, min(anchorDay, monthLen))` (e.g., 15th & 30th/31st).
     */
    private fun resolveSemiMonthly(
        today: LocalDate,
        anchorDay: Int,
        adjustForWeekends: Boolean
    ): Pair<LocalDate, Boolean> {
        val (firstDay, secondDay) = when {
            anchorDay == 1 || anchorDay == 15 -> 1 to 15
            anchorDay < 15 -> anchorDay to (anchorDay + 15)
            else -> (anchorDay - 15).coerceAtLeast(1) to anchorDay
        }

        val baseYm = YearMonth.from(today)
        val candidates = buildList {
            for (monthOffset in 0L..2L) {
                val ym = baseYm.plusMonths(monthOffset)
                val d1 = firstDay.coerceAtMost(ym.lengthOfMonth())
                val d2 = secondDay.coerceAtMost(ym.lengthOfMonth())
                add(ym.atDay(d1))
                if (d2 != d1) add(ym.atDay(d2))
            }
        }

        for (rawCandidate in candidates) {
            val (adjusted, wasAdjusted) = applyWeekendRule(rawCandidate, adjustForWeekends)
            if (!adjusted.isBefore(today)) {
                return adjusted to wasAdjusted
            }
        }
        val nextYm = baseYm.plusMonths(1)
        return applyWeekendRule(nextYm.atDay(firstDay.coerceAtMost(nextYm.lengthOfMonth())), adjustForWeekends)
    }

    /**
     * Rolls Saturday (-1d) and Sunday (-2d) back to Friday when [adjustForWeekends] is enabled,
     * mirroring standard US ACH payroll settlement behavior.
     */
    private fun applyWeekendRule(date: LocalDate, adjustForWeekends: Boolean): Pair<LocalDate, Boolean> {
        if (!adjustForWeekends) return date to false
        return when (date.dayOfWeek) {
            DayOfWeek.SATURDAY -> date.minusDays(1) to true
            DayOfWeek.SUNDAY -> date.minusDays(2) to true
            else -> date to false
        }
    }
}
