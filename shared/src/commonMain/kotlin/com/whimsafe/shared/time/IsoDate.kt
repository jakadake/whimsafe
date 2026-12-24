// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.time

/**
 * Pure-Kotlin proleptic Gregorian calendar date (`YYYY-MM-DD`) using Howard Hinnant's O(1)
 * civil <-> epoch-day algorithms. Zero `java.time` or `kotlinx-datetime` dependency.
 *
 * Matches `java.time.LocalDate.toEpochDay()` and `LocalDate.ofEpochDay()` bit-for-bit.
 */
data class IsoDate(
    val year: Int,
    val month: Int,
    val dayOfMonth: Int
) : Comparable<IsoDate> {

    init {
        require(month in 1..12) { "Invalid month: $month" }
        val maxDay = lengthOfMonth(year, month)
        require(dayOfMonth in 1..maxDay) { "Invalid day $dayOfMonth for $year-$month" }
    }

    fun toEpochDay(): Long = daysFromCivil(year, month, dayOfMonth)

    fun plusDays(days: Long): IsoDate = fromEpochDay(toEpochDay() + days)

    fun minusDays(days: Long): IsoDate = fromEpochDay(toEpochDay() - days)

    /** ISO-8601 day-of-week: `1 = Monday` ... `6 = Saturday`, `7 = Sunday`. */
    fun dayOfWeekIso(): Int = ((toEpochDay() + 3L).mod(7L)).toInt() + 1

    fun isBefore(other: IsoDate): Boolean = compareTo(other) < 0

    override fun compareTo(other: IsoDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return dayOfMonth.compareTo(other.dayOfMonth)
    }

    override fun toString(): String {
        val y = year.toString().padStart(4, '0')
        val m = month.toString().padStart(2, '0')
        val d = dayOfMonth.toString().padStart(2, '0')
        return "$y-$m-$d"
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L
        private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        fun lengthOfMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> throw IllegalArgumentException("Invalid month: $month")
        }

        fun parseOrNull(iso: String): IsoDate? {
            val trimmed = iso.trim()
            if (!isoDateRegex.matches(trimmed)) return null
            val year = trimmed.substring(0, 4).toIntOrNull() ?: return null
            val month = trimmed.substring(5, 7).toIntOrNull() ?: return null
            val day = trimmed.substring(8, 10).toIntOrNull() ?: return null
            if (month !in 1..12) return null
            if (day !in 1..lengthOfMonth(year, month)) return null
            return IsoDate(year, month, day)
        }

        fun fromEpochDay(epochDay: Long): IsoDate = civilFromDays(epochDay)

        fun fromEpochMillisUtc(epochMs: Long): IsoDate {
            val epochDay = floorDiv(epochMs, MILLIS_PER_DAY)
            return civilFromDays(epochDay)
        }

        fun daysBetween(start: IsoDate, end: IsoDate): Long =
            end.toEpochDay() - start.toEpochDay()

        private fun floorDiv(x: Long, y: Long): Long {
            val q = x / y
            return if ((x xor y) < 0L && q * y != x) q - 1L else q
        }

        private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = if (y >= 0L) y / 400L else (y - 399L) / 400L
            val yoe = y - era * 400L
            val m = month.toLong()
            val doy = (153L * (if (m > 2L) m - 3L else m + 9L) + 2L) / 5L + day.toLong() - 1L
            val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
            return era * 146_097L + doe - 719_468L
        }

        private fun civilFromDays(zInput: Long): IsoDate {
            val z = zInput + 719_468L
            val era = if (z >= 0L) z / 146_097L else (z - 146_096L) / 146_097L
            val doe = z - era * 146_097L
            val yoe = (doe - doe / 1460L + doe / 36_524L - doe / 146_096L) / 365L
            val y = yoe + era * 400L
            val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
            val mp = (5L * doy + 2L) / 153L
            val d = doy - (153L * mp + 2L) / 5L + 1L
            val m = if (mp < 10L) mp + 3L else mp - 9L
            val finalYear = if (m <= 2L) y + 1L else y
            return IsoDate(finalYear.toInt(), m.toInt(), d.toInt())
        }
    }
}
