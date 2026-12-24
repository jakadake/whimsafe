// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.CoolOffPolicy as SharedCoolOffPolicy

/**
 * Android Room-facing adapter delegating 24-Hour Cool-Off Wishlist policy to `:shared`.
 */
object CoolOffPolicy {

    const val DEFAULT_COOL_OFF_DURATION_MS: Long = SharedCoolOffPolicy.DEFAULT_COOL_OFF_DURATION_MS

    fun sanitizeItemName(raw: String): String = SharedCoolOffPolicy.sanitizeItemName(raw)

    fun formatCountdown(item: CoolOffItemEntity, nowEpochMs: Long): String =
        SharedCoolOffPolicy.formatCountdown(item.toShared(), nowEpochMs)

    fun sortForDisplay(items: List<CoolOffItemEntity>, nowEpochMs: Long): List<CoolOffItemEntity> =
        SharedCoolOffPolicy.sortForDisplay(items.map { it.toShared() }, nowEpochMs).map { it.toEntity() }
}
