// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.domain

import com.whimsafe.shared.model.SharedCoolOffItem

/**
 * Shared 24-Hour Cool-Off Wishlist Policy (Single Source of Truth for Android & iOS).
 */
object CoolOffPolicy {

    const val DEFAULT_COOL_OFF_DURATION_MS: Long = 86_400_000L

    private const val MAX_ITEM_NAME_LENGTH = 80
    private const val ONE_MINUTE_MS = 60_000L
    private const val ONE_HOUR_MS = 3_600_000L

    fun sanitizeItemName(raw: String): String {
        val cleaned = raw
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(MAX_ITEM_NAME_LENGTH)
        return cleaned.ifBlank { "Parked Impulse" }
    }

    fun formatCountdown(item: SharedCoolOffItem, nowEpochMs: Long): String {
        val remaining = item.remainingMillis(nowEpochMs)
        if (remaining <= 0L) return "Ready to Decide"
        if (remaining < ONE_MINUTE_MS) return "<1m left"
        val hours = remaining / ONE_HOUR_MS
        val minutes = (remaining % ONE_HOUR_MS) / ONE_MINUTE_MS
        return if (hours > 0L) "${hours}h ${minutes}m left" else "${minutes}m left"
    }

    fun sortForDisplay(items: List<SharedCoolOffItem>, nowEpochMs: Long): List<SharedCoolOffItem> {
        return items.sortedWith(
            compareByDescending<SharedCoolOffItem> { it.isReadyToDecide(nowEpochMs) }
                .thenBy { it.expiresEpochMs }
                .thenBy { it.id }
        )
    }
}
