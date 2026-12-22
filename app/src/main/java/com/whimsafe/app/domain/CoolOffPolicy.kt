// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.CoolOffItemEntity

/**
 * Pure-Kotlin formatting, sanitization, and ordering policy for the 24-Hour Cool-Off Wishlist (#2).
 *
 * Keeping this logic outside Composables ensures human developers can tweak cool-off durations,
 * countdown copy, or sorting rules in one place with full JVM unit-test coverage.
 */
object CoolOffPolicy {

    /** Standard 24-hour behavioral pause window in milliseconds. */
    const val DEFAULT_COOL_OFF_DURATION_MS: Long = 86_400_000L

    private const val MAX_ITEM_NAME_LENGTH = 80
    private const val ONE_MINUTE_MS = 60_000L
    private const val ONE_HOUR_MS = 3_600_000L

    /**
     * Sanitizes user-entered impulse item names by stripping control characters, trimming whitespace,
     * capping length to prevent layout overflow, and falling back to `"Parked Impulse"` when blank.
     */
    fun sanitizeItemName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(MAX_ITEM_NAME_LENGTH)
        return cleaned.ifBlank { "Parked Impulse" }
    }

    /**
     * Formats a concise, human-friendly countdown badge label for a pending cool-off item.
     *
     * Examples:
     * - `<= 0 ms` -> `"Ready to Decide"`
     * - `1..59,999 ms` -> `"<1m left"`
     * - `60,000..3,599,999 ms` -> `"Xm left"`
     * - `>= 3,600,000 ms` -> `"Xh Ym left"`
     */
    fun formatCountdown(item: CoolOffItemEntity, nowEpochMs: Long): String {
        val remaining = item.remainingMillis(nowEpochMs)
        if (remaining <= 0L) return "Ready to Decide"
        if (remaining < ONE_MINUTE_MS) return "<1m left"
        val hours = remaining / ONE_HOUR_MS
        val minutes = (remaining % ONE_HOUR_MS) / ONE_MINUTE_MS
        return if (hours > 0L) "${hours}h ${minutes}m left" else "${minutes}m left"
    }

    /**
     * Orders pending cool-off items so ready-to-decide items surface first (oldest ready first),
     * followed by items still cooling down ordered by soonest expiration.
     */
    fun sortForDisplay(items: List<CoolOffItemEntity>, nowEpochMs: Long): List<CoolOffItemEntity> {
        return items.sortedWith(
            compareByDescending<CoolOffItemEntity> { it.isReadyToDecide(nowEpochMs) }
                .thenBy { it.expiresEpochMs }
                .thenBy { it.id }
        )
    }
}
