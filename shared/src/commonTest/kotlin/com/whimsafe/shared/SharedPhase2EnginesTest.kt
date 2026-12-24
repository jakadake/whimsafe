// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

import com.whimsafe.shared.data.SharedVaultSnapshot
import com.whimsafe.shared.domain.PaydayCountdownCalculator
import com.whimsafe.shared.domain.TransactionReconciler
import com.whimsafe.shared.model.SharedAccount
import com.whimsafe.shared.model.SharedAccountType
import com.whimsafe.shared.model.SharedFinanceSettings
import com.whimsafe.shared.model.SharedPaydayScheduleType
import com.whimsafe.shared.model.SharedTransaction
import com.whimsafe.shared.model.SharedTransactionSource
import com.whimsafe.shared.model.SharedTransactionType
import com.whimsafe.shared.security.SharedChecksumVerificationStatus
import com.whimsafe.shared.security.VaultBackupCrypto
import com.whimsafe.shared.security.VaultChecksumService
import com.whimsafe.shared.security.VaultSecurityException
import com.whimsafe.shared.time.IsoDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SharedPhase2EnginesTest {

    @Test
    fun isoDateMatchesEpochDaysLeapYearsAndNegativeTimestamps() {
        val epoch = IsoDate(1970, 1, 1)
        assertEquals(0L, epoch.toEpochDay())
        assertEquals(4, epoch.dayOfWeekIso()) // Thursday
        assertEquals(epoch, IsoDate.fromEpochDay(0L))

        val preEpoch = IsoDate.fromEpochMillisUtc(-1L)
        assertEquals(IsoDate(1969, 12, 31), preEpoch)

        assertEquals(29, IsoDate.lengthOfMonth(2024, 2))
        assertEquals(28, IsoDate.lengthOfMonth(2025, 2))
        val leapDay = IsoDate.parseOrNull("2024-02-29")!!
        assertEquals(IsoDate(2024, 3, 1), leapDay.plusDays(1L))
        assertEquals(1L, IsoDate.daysBetween(leapDay, IsoDate(2024, 3, 1)))

        val christmas2026 = IsoDate(2026, 12, 25)
        assertEquals(5, christmas2026.dayOfWeekIso()) // Friday
        assertEquals("2026-12-25", christmas2026.toString())
    }

    @Test
    fun vaultBackupCryptoRoundTripsAndRejectsTamperOrBadPassphrase() {
        val snapshot = SharedVaultSnapshot(
            exportedAtEpochMs = 1_766_500_000_000L,
            accounts = listOf(SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, 125_000L)),
            settings = SharedFinanceSettings(safetyCushionCents = 25_000L, daysUntilNextPayday = 10)
        )
        val pass = "StrongShared!Pass2026".toCharArray()
        val container = VaultBackupCrypto.encryptSnapshot(snapshot, pass)
        val restored = VaultBackupCrypto.decryptSnapshot(container, pass)
        assertEquals(snapshot, restored)

        // Short passphrase rejected
        assertFailsWith<IllegalArgumentException> {
            VaultBackupCrypto.encryptSnapshot(snapshot, "short".toCharArray())
        }
        // Wrong passphrase rejected
        assertFailsWith<VaultSecurityException> {
            VaultBackupCrypto.decryptSnapshot(container, "WrongShared!Pass2026".toCharArray())
        }
        // 1-byte header/AAD tamper rejected
        val tampered = container.copyOf()
        tampered[10] = (tampered[10].toInt() xor 0x01).toByte()
        assertFailsWith<VaultSecurityException> {
            VaultBackupCrypto.decryptSnapshot(tampered, pass)
        }
    }

    @Test
    fun vaultChecksumServiceIsCanonicalAndDetectsOneCentTamper() {
        val snapA = SharedVaultSnapshot(
            exportedAtEpochMs = 1_000L,
            accounts = listOf(
                SharedAccount(2L, "Savings", "Bank", SharedAccountType.SAVINGS, 50_000L, lastSyncedEpochMs = 111L),
                SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, 100_000L, lastSyncedEpochMs = 222L)
            )
        )
        val snapB = SharedVaultSnapshot(
            exportedAtEpochMs = 999_999L,
            accounts = listOf(
                SharedAccount(1L, "Checking", "Bank", SharedAccountType.CHECKING, 100_000L, lastSyncedEpochMs = 333L),
                SharedAccount(2L, "Savings", "Bank", SharedAccountType.SAVINGS, 50_000L, lastSyncedEpochMs = 444L)
            )
        )
        val hmacKey = "test-hmac-key-bytes".encodeToByteArray()
        val proofA = VaultChecksumService.computeCanonicalProof(snapA, hmacKey)
        val proofB = VaultChecksumService.computeCanonicalProof(snapB, hmacKey)
        assertEquals(proofA.vaultSha256Hex, proofB.vaultSha256Hex)
        assertEquals(proofA.vaultHmacSha256Hex, proofB.vaultHmacSha256Hex)
        assertEquals(SharedChecksumVerificationStatus.MATCHED, VaultChecksumService.compareProofs(proofA, proofB))

        val tampered = snapB.copy(accounts = snapB.accounts.map { if (it.id == 1L) it.copy(balanceCents = 100_001L) else it })
        val proofTampered = VaultChecksumService.computeCanonicalProof(tampered, hmacKey)
        assertNotEquals(proofA.vaultSha256Hex, proofTampered.vaultSha256Hex)
        assertEquals(SharedChecksumVerificationStatus.DRIFT_DETECTED, VaultChecksumService.compareProofs(proofA, proofTampered))
    }

    @Test
    fun paydayCountdownHandlesBiweeklyMonthlyClampWeekendRolloverAndSameDay() {
        // Monthly 31st clamps to Feb 28 in non-leap year 2025
        val febResult = PaydayCountdownCalculator.compute(
            today = IsoDate(2025, 2, 10),
            settings = SharedFinanceSettings(
                paydayScheduleType = SharedPaydayScheduleType.MONTHLY,
                paydayAnchorDateIso = "2025-01-31",
                adjustPaydayForWeekends = false
            )
        )
        assertTrue(febResult.isAutoComputed)
        assertEquals(IsoDate(2025, 2, 28), febResult.nextPaydayDate)
        assertEquals(18, febResult.effectiveDaysUntilPayday)

        // Saturday 2026-12-26 rolls back to Friday 2026-12-25 when weekend rollover is enabled
        val weekendResult = PaydayCountdownCalculator.compute(
            today = IsoDate(2026, 12, 20),
            settings = SharedFinanceSettings(
                paydayScheduleType = SharedPaydayScheduleType.WEEKLY,
                paydayAnchorDateIso = "2026-12-26",
                adjustPaydayForWeekends = true
            )
        )
        assertTrue(weekendResult.adjustedFromWeekend)
        assertEquals(IsoDate(2026, 12, 25), weekendResult.nextPaydayDate)

        // Same-day payday clamps effectiveDays to 1 to avoid divide-by-zero
        val sameDay = PaydayCountdownCalculator.compute(
            today = IsoDate(2026, 12, 25),
            settings = SharedFinanceSettings(
                paydayScheduleType = SharedPaydayScheduleType.BIWEEKLY,
                paydayAnchorDateIso = "2026-12-25",
                adjustPaydayForWeekends = true
            )
        )
        assertEquals(1, sameDay.effectiveDaysUntilPayday)
        assertFalse(sameDay.adjustedFromWeekend)
    }

    @Test
    fun transactionReconcilerDeduplicatesAndMatchesTipAdjustedWhim() {
        val fp0 = TransactionReconciler.computeImportFingerprint(1L, 1_766_500_000_000L, "SQ *Coffee", 550L, SharedTransactionType.EXPENSE, 0)
        val fp1 = TransactionReconciler.computeImportFingerprint(1L, 1_766_500_000_000L, "SQ *Coffee", 550L, SharedTransactionType.EXPENSE, 1)
        assertNotEquals(fp0, fp1)

        val existing = listOf(
            SharedTransaction(1L, 1L, "Coffee", "Dining & Coffee", 550L, SharedTransactionType.EXPENSE, epochMs = 1_766_500_000_000L, source = SharedTransactionSource.IMPORTED_STATEMENT, importFingerprint = fp0),
            SharedTransaction(2L, 1L, "Corner Bistro", "Dining & Coffee", 4_200L, SharedTransactionType.EXPENSE, epochMs = 1_766_500_000_000L, source = SharedTransactionSource.MANUAL_WHIM, isReconciled = false)
        )
        val incoming = listOf(
            SharedTransaction(0L, 1L, "SQ *Coffee", "Dining & Coffee", 550L, SharedTransactionType.EXPENSE, epochMs = 1_766_500_000_000L, source = SharedTransactionSource.IMPORTED_STATEMENT, importFingerprint = fp0),
            SharedTransaction(0L, 1L, "TST*CORNER BISTRO #104", "Dining & Coffee", 4_820L, SharedTransactionType.EXPENSE, epochMs = 1_766_586_400_000L, source = SharedTransactionSource.IMPORTED_STATEMENT),
            SharedTransaction(0L, 1L, "Grocery Mart", "Groceries", 7_500L, SharedTransactionType.EXPENSE, epochMs = 1_766_586_400_000L, source = SharedTransactionSource.IMPORTED_STATEMENT)
        )

        val plan = TransactionReconciler.reconcile(incoming, existing)
        assertEquals(1, plan.exactDuplicatesSkipped)
        assertEquals(1, plan.whimMatches.size)
        assertEquals(620L, plan.whimMatches.first().amountDeltaCents)
        assertEquals(1, plan.newTransactions.size)
        assertEquals("Grocery Mart", plan.newTransactions.first().merchant)
    }
}
