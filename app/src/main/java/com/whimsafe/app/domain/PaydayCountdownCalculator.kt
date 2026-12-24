// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.PaydayCountdownCalculator as SharedPaydayCountdownCalculator
import com.whimsafe.shared.time.IsoDate
import java.time.LocalDate

data class PaydayCountdownResult(
    val effectiveDaysUntilPayday: Int,
    val nextPaydayDate: LocalDate?,
    val isAutoComputed: Boolean,
    val adjustedFromWeekend: Boolean,
    val scheduleType: PaydayScheduleType
)

/**
 * Android adapter delegating payday countdown math to `:shared` [SharedPaydayCountdownCalculator]
 * and converting `java.time.LocalDate <-> IsoDate` at the thin platform boundary.
 */
object PaydayCountdownCalculator {

    fun validateAnchorDate(isoDate: String): String? =
        SharedPaydayCountdownCalculator.validateAnchorDate(isoDate)

    fun compute(today: LocalDate, settings: UserFinanceSettings): PaydayCountdownResult {
        val shared = SharedPaydayCountdownCalculator.compute(
            today = IsoDate(today.year, today.monthValue, today.dayOfMonth),
            settings = settings.toShared()
        )
        return PaydayCountdownResult(
            effectiveDaysUntilPayday = shared.effectiveDaysUntilPayday,
            nextPaydayDate = shared.nextPaydayDate?.let { LocalDate.of(it.year, it.month, it.dayOfMonth) },
            isAutoComputed = shared.isAutoComputed,
            adjustedFromWeekend = shared.adjustedFromWeekend,
            scheduleType = shared.scheduleType.toEntity()
        )
    }
}
