// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountEntityTest {

    @Test
    fun checkingAccountSubtractsReserveAndClampsAtZero() {
        val checking = AccountEntity(
            name = "Main Checking",
            institution = "Chase",
            type = AccountType.CHECKING,
            balanceCents = 150_000L,
            reservedCents = 25_000L
        )
        assertEquals(125_000L, checking.availableCents)

        val overReserved = checking.copy(reservedCents = 200_000L)
        assertEquals(0L, overReserved.availableCents)
    }

    @Test
    fun savingsAccountRespectsIncludeInWhimFlag() {
        val excludedHysa = AccountEntity(
            name = "Emergency HYSA",
            institution = "Marcus",
            type = AccountType.SAVINGS,
            balanceCents = 500_000L,
            reservedCents = 0L,
            includeInWhimBalance = false
        )
        assertEquals(0L, excludedHysa.availableCents)

        val includedSavings = excludedHysa.copy(includeInWhimBalance = true, reservedCents = 100_000L)
        assertEquals(400_000L, includedSavings.availableCents)
    }

    @Test
    fun creditCardAvailableIsLimitMinusBalance() {
        val card = AccountEntity(
            name = "Sapphire",
            institution = "Chase",
            type = AccountType.CREDIT_CARD,
            balanceCents = 120_000L,
            creditLimitCents = 800_000L
        )
        assertEquals(680_000L, card.availableCents)
    }
}
