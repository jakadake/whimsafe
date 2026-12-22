// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.repository

import com.whimsafe.app.data.local.CoolOffStatus

/**
 * Strongly-typed rollback payload capturing exact pre-mutation state for the 4-second Undo Snackbar (#6).
 *
 * Architectural "Why":
 * Storing exact pre-mutation snapshots (rather than blindly adding/subtracting deltas) prevents
 * balance drift when a payment was clamped at `0L` or when a debt's `isPaidThisCycle` flag was
 * already `true` prior to the payment.
 */
sealed interface UndoableAction {
    data class ImpulsePurchaseUndo(
        val transactionId: Long,
        val impulseDecisionId: Long,
        val accountId: Long,
        val previousAccountBalanceCents: Long,
        val budgetCategoryId: Long?,
        val previousBudgetSpentCents: Long?,
        val coolOffItemId: Long? = null,
        val previousCoolOffStatus: CoolOffStatus? = null
    ) : UndoableAction

    data class DebtPaymentUndo(
        val transactionId: Long,
        val debtId: Long,
        val previousDebtBalanceCents: Long,
        val previousDebtPaidThisCycle: Boolean,
        val accountId: Long?,
        val previousAccountBalanceCents: Long?
    ) : UndoableAction

    data class SavingsContributionUndo(
        val transactionId: Long,
        val goalId: Long,
        val previousGoalSavedCents: Long,
        val previousGoalCycleContribCents: Long,
        val accountId: Long?,
        val previousAccountBalanceCents: Long?
    ) : UndoableAction
}

/**
 * Time-bounded, single-use rollback token issued by [FinanceRepository] after an undoable mutation.
 */
data class UndoTicket(
    val tokenId: String,
    val summaryMessage: String,
    val action: UndoableAction,
    val createdEpochMs: Long,
    val expiresAtEpochMs: Long = createdEpochMs + DEFAULT_UNDO_WINDOW_MS
) {
    companion object {
        /** 4-second forgiveness window specified in WIP_FEATURES.md #6. */
        const val DEFAULT_UNDO_WINDOW_MS: Long = 4_000L
    }
}

/**
 * Thread-safe, single-slot coordinator for active [UndoTicket] instances.
 *
 * Security & correctness invariants:
 * 1. Only ONE undo ticket can be active at a time; issuing a newer ticket immediately invalidates
 *    the previous one so stale snapshots can never overwrite newer mutations.
 * 2. [consumeIfValid] is strictly one-shot (atomic compare-and-clear): double-tapping "Undo"
 *    always returns `null` on the second call.
 * 3. Rejects expired tickets (`nowEpochMs > expiresAtEpochMs`), clock-skewed calls
 *    (`nowEpochMs < createdEpochMs`), and mismatched/forged token IDs.
 * 4. [invalidateAll] is called on Monthly Cycle Reset, Clear Demo Data, and Vault Lock.
 */
class UndoTicketManager {
    private var activeTicket: UndoTicket? = null

    @Synchronized
    fun issue(ticket: UndoTicket) {
        activeTicket = ticket
    }

    @Synchronized
    fun peekActive(nowEpochMs: Long): UndoTicket? {
        val current = activeTicket ?: return null
        if (nowEpochMs < current.createdEpochMs || nowEpochMs > current.expiresAtEpochMs) {
            activeTicket = null
            return null
        }
        return current
    }

    @Synchronized
    fun consumeIfValid(tokenId: String, nowEpochMs: Long): UndoTicket? {
        val current = activeTicket ?: return null
        if (current.tokenId != tokenId) return null
        if (nowEpochMs < current.createdEpochMs || nowEpochMs > current.expiresAtEpochMs) {
            activeTicket = null
            return null
        }
        activeTicket = null
        return current
    }

    @Synchronized
    fun invalidateAll() {
        activeTicket = null
    }
}
