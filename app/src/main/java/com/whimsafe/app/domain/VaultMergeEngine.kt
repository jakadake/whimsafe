// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.UserFinanceSettings
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

/**
 * User-selectable strategy when restoring an encrypted `.whimsafe` backup archive.
 *
 * - [INTELLIGENT_MERGE]: Combines the incoming backup with existing records on this device,
 *   deduplicating identical records, remapping cross-device primary/foreign keys cleanly, and
 *   preserving newly added local items during multi-device consolidation or in-flight migration.
 * - [REPLACE_ALL]: Classic atomic full replacement of all financial tables from the backup
 *   (still preserves `user_profile` and local hardware Keystore / PBKDF2 login credentials).
 */
enum class VaultRestoreMode(val label: String) {
    INTELLIGENT_MERGE("Intelligent Merge"),
    REPLACE_ALL("Replace Vault")
}

/**
 * Tie-breaker used by [VaultMergeEngine] when the exact same logical entity exists both on the
 * current device and in the incoming `.whimsafe` backup.
 */
enum class VaultMergeConflictPolicy(val label: String, val summary: String) {
    PREFER_NEWER_OR_LOCAL(
        label = "Keep Current / Newer",
        summary = "Keeps newer timestamped entries and preserves edits already entered on this device."
    ),
    PREFER_BACKUP(
        label = "Prefer Backup",
        summary = "Keeps unique records on this device, while updating matching items from the backup."
    )
}

/** Per-table merge accounting surfaced in the Intermediate Restore Preview Dialog. */
data class VaultMergeTableStats(
    val added: Int = 0,
    val merged: Int = 0,
    val duplicatesSkipped: Int = 0
)

/**
 * Complete, deterministic output of [VaultMergeEngine.merge].
 *
 * [mergedSnapshot] is a self-consistent, foreign-key-remapped, SQLite-UNIQUE-safe [VaultSnapshot]
 * ready to be committed atomically inside `FinanceRepository.restoreFromSnapshot`.
 */
data class VaultMergePlan(
    val mergedSnapshot: VaultSnapshot,
    val conflictPolicy: VaultMergeConflictPolicy,
    val accountsStats: VaultMergeTableStats,
    val transactionsStats: VaultMergeTableStats,
    val budgetsStats: VaultMergeTableStats,
    val billsStats: VaultMergeTableStats,
    val debtsStats: VaultMergeTableStats,
    val savingsGoalsStats: VaultMergeTableStats,
    val coolOffStats: VaultMergeTableStats,
    val merchantRulesStats: VaultMergeTableStats,
    val impulseDecisionsStats: VaultMergeTableStats,
    val settingsResolutionSummary: String,
    val conflictHighlights: List<String>
) {
    val totalAdded: Int
        get() = accountsStats.added + transactionsStats.added + budgetsStats.added +
            billsStats.added + debtsStats.added + savingsGoalsStats.added +
            coolOffStats.added + merchantRulesStats.added + impulseDecisionsStats.added

    val totalMerged: Int
        get() = accountsStats.merged + transactionsStats.merged + budgetsStats.merged +
            billsStats.merged + debtsStats.merged + savingsGoalsStats.merged +
            coolOffStats.merged + merchantRulesStats.merged + impulseDecisionsStats.merged

    val totalDuplicatesSkipped: Int
        get() = accountsStats.duplicatesSkipped + transactionsStats.duplicatesSkipped +
            budgetsStats.duplicatesSkipped + billsStats.duplicatesSkipped +
            debtsStats.duplicatesSkipped + savingsGoalsStats.duplicatesSkipped +
            coolOffStats.duplicatesSkipped + merchantRulesStats.duplicatesSkipped +
            impulseDecisionsStats.duplicatesSkipped

    fun summaryLine(): String =
        "+$totalAdded new • $totalMerged merged • $totalDuplicatesSkipped duplicates skipped"

    fun detailedBreakdownLine(): String {
        val parts = mutableListOf<String>()
        fun addPart(name: String, s: VaultMergeTableStats) {
            val bits = mutableListOf<String>()
            if (s.added > 0) bits += "+${s.added} new"
            if (s.merged > 0) bits += "${s.merged} merged"
            if (s.duplicatesSkipped > 0) bits += "${s.duplicatesSkipped} skipped"
            if (bits.isNotEmpty()) parts += "$name: ${bits.joinToString(", ")}"
        }
        addPart("Accounts", accountsStats)
        addPart("Tx", transactionsStats)
        addPart("Budgets", budgetsStats)
        addPart("Bills", billsStats)
        addPart("Debts", debtsStats)
        addPart("Goals", savingsGoalsStats)
        addPart("Cool-Off", coolOffStats)
        addPart("Rules", merchantRulesStats)
        addPart("Decisions", impulseDecisionsStats)
        return if (parts.isEmpty()) "No incoming records to merge." else parts.joinToString(" • ")
    }
}

/**
 * Pure-Kotlin Intelligent Vault Backup Merge Engine.
 *
 * Architectural "Why":
 * Users frequently maintain WhimSafe on multiple devices or begin logging fresh accounts and
 * expenses on a new phone before importing their `.whimsafe` backup. A naive destructive replace
 * wipes newly entered data, while a naive `INSERT OR REPLACE` causes cross-device auto-increment
 * primary-key collisions (`id = 1` on Device A overwriting a different account `id = 1` on
 * Device B), dangling `accountId` / `exampleTransactionId` foreign keys, duplicate transactions
 * (because `importFingerprint` includes local `accountId`), and SQLite `UNIQUE` index crashes on
 * `merchant_rules.normalizedPattern`.
 *
 * Core Invariants:
 * 1. **Zero Data Loss**: Every unique record from both `current` and `incoming` survives.
 * 2. **Referential Integrity**: All incoming `accountId`, `exampleTransactionId`, and
 *    `recommendedAccountId` references are remapped through deterministic ID tables before commit.
 * 3. **Strict Idempotency**: Merging the exact same backup a second time yields `totalAdded == 0`,
 *    zero duplicate inflation, and an identical `VaultChecksumService` SHA-256 hash.
 * 4. **Monotonic Lifecycle**: Resolved Cool-Off items (`PURCHASED`/`SKIPPED`) never regress to
 *    `PENDING`, and reconciled Whim transactions never regress to un-reconciled `MANUAL_WHIM`.
 * 5. **SQLite Safety**: `merchant_rules.normalizedPattern` is strictly normalized & deduplicated
 *    so Room insertion can never throw a `UNIQUE` constraint violation.
 */
object VaultMergeEngine {

    private const val MAX_CONFLICT_HIGHLIGHTS = 6

    fun merge(
        current: VaultSnapshot,
        incoming: VaultSnapshot,
        policy: VaultMergeConflictPolicy = VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL
    ): VaultMergePlan {
        val highlights = mutableListOf<String>()

        // 1. ACCOUNTS — natural key: (normName, normInstitution, type)
        val mergedAccounts = current.accounts.toMutableList()
        val accountKeyToIndex = HashMap<String, Int>(mergedAccounts.size * 2)
        mergedAccounts.forEachIndexed { idx, acct ->
            accountKeyToIndex[accountKey(acct)] = idx
        }
        var nextAccountId = (mergedAccounts.maxOfOrNull { it.id } ?: 0L) + 1L
        val incomingAccountIdMap = HashMap<Long, Long>(incoming.accounts.size * 2)
        var acctAdded = 0
        var acctMerged = 0
        var acctSkipped = 0

        for (inc in incoming.accounts) {
            val key = accountKey(inc)
            val existingIdx = accountKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedAccounts[existingIdx]
                incomingAccountIdMap[inc.id] = cur.id
                val identical = cur.balanceCents == inc.balanceCents &&
                    cur.reservedCents == inc.reservedCents &&
                    cur.creditLimitCents == inc.creditLimitCents &&
                    cur.includeInWhimBalance == inc.includeInWhimBalance
                if (identical) {
                    acctSkipped++
                } else {
                    val useIncoming = when (policy) {
                        VaultMergeConflictPolicy.PREFER_BACKUP -> true
                        VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL -> inc.lastSyncedEpochMs > cur.lastSyncedEpochMs
                    }
                    val resolved = if (useIncoming) {
                        inc.copy(id = cur.id)
                    } else {
                        cur
                    }
                    mergedAccounts[existingIdx] = resolved
                    acctMerged++
                    if (highlights.size < MAX_CONFLICT_HIGHLIGHTS) {
                        val action = if (useIncoming) "updated from backup" else "kept current"
                        highlights += "${cur.name}: $action (${formatCents(resolved.balanceCents)})"
                    }
                }
            } else {
                val newId = nextAccountId++
                incomingAccountIdMap[inc.id] = newId
                accountKeyToIndex[key] = mergedAccounts.size
                mergedAccounts.add(inc.copy(id = newId))
                acctAdded++
            }
        }

        val fallbackAccountId = mergedAccounts.firstOrNull { it.type == AccountType.CHECKING }?.id
            ?: mergedAccounts.firstOrNull()?.id
            ?: 1L

        // 2. TRANSACTIONS — cross-device multiset deduplication + ID remapping
        val mergedTxs = current.transactions.toMutableList()
        var nextTxId = (mergedTxs.maxOfOrNull { it.id } ?: 0L) + 1L
        val incomingTxIdMap = HashMap<Long, Long>(incoming.transactions.size * 2)

        val currentFpToIndex = HashMap<String, Int>(mergedTxs.size * 2)
        val currentContentOccurrences = HashMap<String, MutableList<Int>>(mergedTxs.size * 2)
        mergedTxs.forEachIndexed { idx, tx ->
            if (tx.importFingerprint.isNotBlank()) {
                currentFpToIndex.putIfAbsent(tx.importFingerprint, idx)
            }
            val contentKey = txContentKey(tx.accountId, tx)
            currentContentOccurrences.getOrPut(contentKey) { mutableListOf() }.add(idx)
        }

        val incomingSeenPerKey = HashMap<String, Int>()
        var txAdded = 0
        var txMerged = 0
        var txSkipped = 0

        for (inc in incoming.transactions) {
            val remappedAcct = incomingAccountIdMap[inc.accountId] ?: fallbackAccountId
            val contentKey = txContentKey(remappedAcct, inc)
            val occIdx = incomingSeenPerKey.getOrDefault(contentKey, 0)
            incomingSeenPerKey[contentKey] = occIdx + 1

            // Match by exact non-blank fingerprint (same-account re-import) or content multiset occurrence
            val fpMatchIdx = inc.importFingerprint.takeIf { it.isNotBlank() }?.let { currentFpToIndex[it] }
            val matchedIdx = when {
                fpMatchIdx != null && mergedTxs[fpMatchIdx].accountId == remappedAcct -> fpMatchIdx
                else -> currentContentOccurrences[contentKey]?.getOrNull(occIdx)
            }

            if (matchedIdx != null) {
                val cur = mergedTxs[matchedIdx]
                incomingTxIdMap[inc.id] = cur.id
                // Monotonic upgrade: if local row is an un-reconciled manual whim and backup has
                // the reconciled settled bank version, upgrade in place without duplicating.
                if (cur.source == TransactionSource.MANUAL_WHIM && !cur.isReconciled && inc.isReconciled) {
                    val upgradedFp = if (remappedAcct != inc.accountId && inc.importFingerprint.isNotBlank()) {
                        TransactionReconciler.computeImportFingerprint(
                            remappedAcct, inc.epochMs, inc.merchant, inc.amountCents, inc.type, occIdx
                        )
                    } else {
                        inc.importFingerprint
                    }
                    mergedTxs[matchedIdx] = cur.copy(
                        amountCents = inc.amountCents,
                        originalWhimAmountCents = inc.originalWhimAmountCents ?: cur.amountCents,
                        isReconciled = true,
                        source = TransactionSource.RECONCILED_WHIM,
                        importFingerprint = upgradedFp
                    )
                    if (upgradedFp.isNotBlank()) currentFpToIndex[upgradedFp] = matchedIdx
                    txMerged++
                } else {
                    txSkipped++
                }
            } else {
                val newId = nextTxId++
                incomingTxIdMap[inc.id] = newId
                val adjustedFp = if (remappedAcct != inc.accountId && inc.importFingerprint.isNotBlank()) {
                    TransactionReconciler.computeImportFingerprint(
                        remappedAcct, inc.epochMs, inc.merchant, inc.amountCents, inc.type, occIdx
                    )
                } else {
                    inc.importFingerprint
                }
                val newTx = inc.copy(
                    id = newId,
                    accountId = remappedAcct,
                    importFingerprint = adjustedFp
                )
                val newIdx = mergedTxs.size
                mergedTxs.add(newTx)
                if (adjustedFp.isNotBlank()) currentFpToIndex[adjustedFp] = newIdx
                currentContentOccurrences.getOrPut(contentKey) { mutableListOf() }.add(newIdx)
                txAdded++
            }
        }

        // 3. BUDGET CATEGORIES — natural key: (normName, group)
        val mergedBudgets = current.budgets.toMutableList()
        val budgetKeyToIndex = HashMap<String, Int>(mergedBudgets.size * 2)
        mergedBudgets.forEachIndexed { idx, b -> budgetKeyToIndex[budgetKey(b)] = idx }
        var nextBudgetId = (mergedBudgets.maxOfOrNull { it.id } ?: 0L) + 1L
        var budgetAdded = 0
        var budgetMerged = 0
        var budgetSkipped = 0

        for (inc in incoming.budgets) {
            val key = budgetKey(inc)
            val existingIdx = budgetKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedBudgets[existingIdx]
                if (cur.monthlyLimitCents == inc.monthlyLimitCents && cur.spentThisMonthCents == inc.spentThisMonthCents) {
                    budgetSkipped++
                } else {
                    val resolved = when (policy) {
                        VaultMergeConflictPolicy.PREFER_BACKUP -> inc.copy(id = cur.id)
                        VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL -> {
                            if (cur.monthlyLimitCents == 0L && inc.monthlyLimitCents > 0L) {
                                cur.copy(monthlyLimitCents = inc.monthlyLimitCents)
                            } else {
                                cur
                            }
                        }
                    }
                    mergedBudgets[existingIdx] = resolved
                    budgetMerged++
                }
            } else {
                val newId = nextBudgetId++
                budgetKeyToIndex[key] = mergedBudgets.size
                mergedBudgets.add(inc.copy(id = newId))
                budgetAdded++
            }
        }

        // 4. RECURRING BILLS — natural key: (normName, remappedAccountId), preserving learned matchPattern
        val mergedBills = current.bills.toMutableList()
        val billKeyToIndex = HashMap<String, Int>(mergedBills.size * 2)
        mergedBills.forEachIndexed { idx, b -> billKeyToIndex[billKey(b.name, b.accountId)] = idx }
        var nextBillId = (mergedBills.maxOfOrNull { it.id } ?: 0L) + 1L
        var billAdded = 0
        var billMerged = 0
        var billSkipped = 0

        for (inc in incoming.bills) {
            val remappedAcct = incomingAccountIdMap[inc.accountId] ?: fallbackAccountId
            val remappedExTx = inc.exampleTransactionId?.let { incomingTxIdMap[it] }
            val key = billKey(inc.name, remappedAcct)
            val existingIdx = billKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedBills[existingIdx]
                val base = if (policy == VaultMergeConflictPolicy.PREFER_BACKUP) {
                    inc.copy(id = cur.id, accountId = remappedAcct, exampleTransactionId = remappedExTx)
                } else {
                    cur
                }
                // Never discard a learned auto-match rule when the winning side has a blank pattern
                val preservedPattern = base.matchPattern.ifBlank {
                    if (base === cur) inc.matchPattern else cur.matchPattern
                }
                val preservedTolerance = if (base.matchPattern.isNotBlank()) {
                    base.amountTolerancePercent
                } else if (inc.matchPattern.isNotBlank() && base === cur) {
                    inc.amountTolerancePercent
                } else {
                    base.amountTolerancePercent
                }
                val preservedExTx = base.exampleTransactionId ?: if (base === cur) remappedExTx else cur.exampleTransactionId
                val newestAutoMatched = listOfNotNull(cur.lastAutoMatchedEpochMs, inc.lastAutoMatchedEpochMs).maxOrNull()

                val resolved = base.copy(
                    matchPattern = preservedPattern,
                    amountTolerancePercent = preservedTolerance,
                    exampleTransactionId = preservedExTx,
                    lastAutoMatchedEpochMs = newestAutoMatched
                )
                if (resolved == cur && inc.amountCents == cur.amountCents &&
                    inc.dueDayOfMonth == cur.dueDayOfMonth && inc.isPaidThisCycle == cur.isPaidThisCycle
                ) {
                    billSkipped++
                } else {
                    mergedBills[existingIdx] = resolved
                    billMerged++
                }
            } else {
                val newId = nextBillId++
                billKeyToIndex[key] = mergedBills.size
                mergedBills.add(
                    inc.copy(
                        id = newId,
                        accountId = remappedAcct,
                        exampleTransactionId = remappedExTx
                    )
                )
                billAdded++
            }
        }

        // 5. DEBTS — natural key: (normName, normLender)
        val mergedDebts = current.debts.toMutableList()
        val debtKeyToIndex = HashMap<String, Int>(mergedDebts.size * 2)
        mergedDebts.forEachIndexed { idx, d -> debtKeyToIndex[debtKey(d)] = idx }
        var nextDebtId = (mergedDebts.maxOfOrNull { it.id } ?: 0L) + 1L
        var debtAdded = 0
        var debtMerged = 0
        var debtSkipped = 0

        for (inc in incoming.debts) {
            val key = debtKey(inc)
            val existingIdx = debtKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedDebts[existingIdx]
                val identical = cur.balanceCents == inc.balanceCents &&
                    cur.aprPercent == inc.aprPercent &&
                    cur.minimumPaymentCents == inc.minimumPaymentCents &&
                    cur.dueDayOfMonth == inc.dueDayOfMonth &&
                    cur.isPaidThisCycle == inc.isPaidThisCycle
                if (identical) {
                    debtSkipped++
                } else {
                    val useIncoming = policy == VaultMergeConflictPolicy.PREFER_BACKUP
                    val resolved = if (useIncoming) inc.copy(id = cur.id) else cur
                    mergedDebts[existingIdx] = resolved
                    debtMerged++
                    if (highlights.size < MAX_CONFLICT_HIGHLIGHTS && cur.balanceCents != inc.balanceCents) {
                        val action = if (useIncoming) "updated from backup" else "kept current"
                        highlights += "${cur.name}: $action (${formatCents(resolved.balanceCents)})"
                    }
                }
            } else {
                val newId = nextDebtId++
                debtKeyToIndex[key] = mergedDebts.size
                mergedDebts.add(inc.copy(id = newId))
                debtAdded++
            }
        }

        // 6. SAVINGS GOALS — natural key: normName
        val mergedGoals = current.savingsGoals.toMutableList()
        val goalKeyToIndex = HashMap<String, Int>(mergedGoals.size * 2)
        mergedGoals.forEachIndexed { idx, g -> goalKeyToIndex[normKey(g.name)] = idx }
        var nextGoalId = (mergedGoals.maxOfOrNull { it.id } ?: 0L) + 1L
        var goalAdded = 0
        var goalMerged = 0
        var goalSkipped = 0

        for (inc in incoming.savingsGoals) {
            val key = normKey(inc.name)
            val existingIdx = goalKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedGoals[existingIdx]
                val identical = cur.targetAmountCents == inc.targetAmountCents &&
                    cur.currentSavedCents == inc.currentSavedCents &&
                    cur.monthlyContributionCents == inc.monthlyContributionCents &&
                    cur.contributedThisCycleCents == inc.contributedThisCycleCents &&
                    cur.isPaused == inc.isPaused &&
                    cur.deductFromWhimBalance == inc.deductFromWhimBalance &&
                    cur.targetDateIso == inc.targetDateIso
                if (identical) {
                    goalSkipped++
                } else {
                    val base = if (policy == VaultMergeConflictPolicy.PREFER_BACKUP) inc.copy(id = cur.id) else cur
                    val resolved = base.copy(targetDateIso = base.targetDateIso ?: inc.targetDateIso ?: cur.targetDateIso)
                    mergedGoals[existingIdx] = resolved
                    goalMerged++
                }
            } else {
                val newId = nextGoalId++
                goalKeyToIndex[key] = mergedGoals.size
                mergedGoals.add(inc.copy(id = newId))
                goalAdded++
            }
        }

        // 7. 24-HOUR COOL-OFF ITEMS — natural key: (normItemName, amountCents, createdEpochMs)
        // Monotonic lifecycle invariant: resolved (PURCHASED/SKIPPED) always beats PENDING.
        val mergedCoolOffs = current.coolOffItems.toMutableList()
        val coolOffKeyToIndex = HashMap<String, Int>(mergedCoolOffs.size * 2)
        mergedCoolOffs.forEachIndexed { idx, c -> coolOffKeyToIndex[coolOffKey(c)] = idx }
        var nextCoolOffId = (mergedCoolOffs.maxOfOrNull { it.id } ?: 0L) + 1L
        var coolAdded = 0
        var coolMerged = 0
        var coolSkipped = 0

        for (inc in incoming.coolOffItems) {
            val remappedAcct = inc.recommendedAccountId?.let { incomingAccountIdMap[it] }
            val key = coolOffKey(inc)
            val existingIdx = coolOffKeyToIndex[key]
            if (existingIdx != null) {
                val cur = mergedCoolOffs[existingIdx]
                if (cur.status == inc.status && cur.resolvedEpochMs == inc.resolvedEpochMs) {
                    coolSkipped++
                } else {
                    val resolved = when {
                        cur.status == CoolOffStatus.PENDING && inc.status != CoolOffStatus.PENDING ->
                            inc.copy(id = cur.id, recommendedAccountId = remappedAcct ?: cur.recommendedAccountId)
                        cur.status != CoolOffStatus.PENDING && inc.status == CoolOffStatus.PENDING ->
                            cur
                        else -> {
                            val curResolved = cur.resolvedEpochMs ?: 0L
                            val incResolved = inc.resolvedEpochMs ?: 0L
                            val useInc = when (policy) {
                                VaultMergeConflictPolicy.PREFER_BACKUP -> true
                                VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL -> incResolved > curResolved
                            }
                            if (useInc) inc.copy(id = cur.id, recommendedAccountId = remappedAcct ?: cur.recommendedAccountId) else cur
                        }
                    }
                    mergedCoolOffs[existingIdx] = resolved
                    coolMerged++
                }
            } else {
                val newId = nextCoolOffId++
                coolOffKeyToIndex[key] = mergedCoolOffs.size
                mergedCoolOffs.add(inc.copy(id = newId, recommendedAccountId = remappedAcct))
                coolAdded++
            }
        }

        // 8. MERCHANT LEARNING DICTIONARY — strictly normalized unique `normalizedPattern`
        val mergedRules = mutableListOf<MerchantRuleEntity>()
        val ruleKeyToIndex = HashMap<String, Int>(current.merchantRules.size * 2)
        for (cur in current.merchantRules) {
            val normPat = canonicalRulePattern(cur)
            if (normPat.isBlank()) continue
            val normalizedCur = if (cur.normalizedPattern == normPat) cur else cur.copy(normalizedPattern = normPat)
            val idx = ruleKeyToIndex[normPat]
            if (idx == null) {
                ruleKeyToIndex[normPat] = mergedRules.size
                mergedRules.add(normalizedCur)
            } else {
                val prev = mergedRules[idx]
                mergedRules[idx] = if (normalizedCur.updatedEpochMs > prev.updatedEpochMs) {
                    normalizedCur.copy(id = prev.id, hitCount = maxOf(prev.hitCount, normalizedCur.hitCount))
                } else {
                    prev.copy(hitCount = maxOf(prev.hitCount, normalizedCur.hitCount))
                }
            }
        }
        var nextRuleId = (mergedRules.maxOfOrNull { it.id } ?: 0L) + 1L
        var ruleAdded = 0
        var ruleMerged = 0
        var ruleSkipped = 0

        for (inc in incoming.merchantRules) {
            val normPat = canonicalRulePattern(inc)
            if (normPat.isBlank()) continue
            val existingIdx = ruleKeyToIndex[normPat]
            if (existingIdx != null) {
                val cur = mergedRules[existingIdx]
                val combinedHits = maxOf(cur.hitCount, inc.hitCount)
                val identical = cur.category == inc.category &&
                    cur.isFrivolous == inc.isFrivolous &&
                    cur.hitCount == combinedHits
                if (identical) {
                    ruleSkipped++
                } else {
                    val useIncoming = when (policy) {
                        VaultMergeConflictPolicy.PREFER_BACKUP -> true
                        VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL -> inc.updatedEpochMs > cur.updatedEpochMs
                    }
                    val resolved = if (useIncoming) {
                        inc.copy(id = cur.id, normalizedPattern = normPat, hitCount = combinedHits)
                    } else {
                        cur.copy(hitCount = combinedHits)
                    }
                    mergedRules[existingIdx] = resolved
                    ruleMerged++
                }
            } else {
                val newId = nextRuleId++
                ruleKeyToIndex[normPat] = mergedRules.size
                mergedRules.add(inc.copy(id = newId, normalizedPattern = normPat))
                ruleAdded++
            }
        }

        // 9. IMPULSE DECISIONS — natural key: (normItemName, amountCents, skippedAndSaved, epochMs)
        val mergedDecisions = current.impulseDecisions.toMutableList()
        val seenDecisionKeys = HashSet<String>(mergedDecisions.size * 2)
        mergedDecisions.forEach { seenDecisionKeys.add(decisionKey(it)) }
        var nextDecisionId = (mergedDecisions.maxOfOrNull { it.id } ?: 0L) + 1L
        var decAdded = 0
        var decSkipped = 0

        for (inc in incoming.impulseDecisions) {
            val key = decisionKey(inc)
            if (seenDecisionKeys.add(key)) {
                mergedDecisions.add(inc.copy(id = nextDecisionId++))
                decAdded++
            } else {
                decSkipped++
            }
        }

        // 10. ENCRYPTED SETTINGS RESOLUTION
        val (resolvedSettings, settingsSummary) = resolveSettings(current, incoming, policy)

        val mergedSnapshot = VaultSnapshot(
            schemaVersion = VaultSnapshot.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = maxOf(current.exportedAtEpochMs, incoming.exportedAtEpochMs),
            accounts = mergedAccounts,
            transactions = mergedTxs,
            budgets = mergedBudgets,
            bills = mergedBills,
            debts = mergedDebts,
            savingsGoals = mergedGoals,
            coolOffItems = mergedCoolOffs,
            merchantRules = mergedRules,
            impulseDecisions = mergedDecisions,
            settings = resolvedSettings
        )

        return VaultMergePlan(
            mergedSnapshot = mergedSnapshot,
            conflictPolicy = policy,
            accountsStats = VaultMergeTableStats(acctAdded, acctMerged, acctSkipped),
            transactionsStats = VaultMergeTableStats(txAdded, txMerged, txSkipped),
            budgetsStats = VaultMergeTableStats(budgetAdded, budgetMerged, budgetSkipped),
            billsStats = VaultMergeTableStats(billAdded, billMerged, billSkipped),
            debtsStats = VaultMergeTableStats(debtAdded, debtMerged, debtSkipped),
            savingsGoalsStats = VaultMergeTableStats(goalAdded, goalMerged, goalSkipped),
            coolOffStats = VaultMergeTableStats(coolAdded, coolMerged, coolSkipped),
            merchantRulesStats = VaultMergeTableStats(ruleAdded, ruleMerged, ruleSkipped),
            impulseDecisionsStats = VaultMergeTableStats(decAdded, 0, decSkipped),
            settingsResolutionSummary = settingsSummary,
            conflictHighlights = highlights
        )
    }

    private fun resolveSettings(
        current: VaultSnapshot,
        incoming: VaultSnapshot,
        policy: VaultMergeConflictPolicy
    ): Pair<UserFinanceSettings, String> {
        if (current.totalRecordCount == 0) {
            return incoming.settings to "Settings: imported from backup (empty local vault)"
        }
        if (policy == VaultMergeConflictPolicy.PREFER_BACKUP) {
            return incoming.settings to "Settings: updated from backup"
        }
        val cur = current.settings
        val inc = incoming.settings
        val canBackfillPayday = cur.paydayScheduleType == PaydayScheduleType.MANUAL &&
            cur.paydayAnchorDateIso.isBlank() &&
            inc.paydayScheduleType != PaydayScheduleType.MANUAL
        return if (canBackfillPayday) {
            cur.copy(
                paydayScheduleType = inc.paydayScheduleType,
                paydayAnchorDateIso = inc.paydayAnchorDateIso,
                adjustPaydayForWeekends = inc.adjustPaydayForWeekends
            ) to "Settings: kept current device settings + imported payday schedule"
        } else {
            cur to "Settings: kept current device settings"
        }
    }

    private fun normKey(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    private fun accountKey(a: AccountEntity): String =
        "${normKey(a.name)}|${normKey(a.institution)}|${a.type.name}"

    private fun txContentKey(remappedAccountId: Long, tx: TransactionEntity): String {
        val utcDay = Instant.ofEpochMilli(tx.epochMs).atZone(ZoneOffset.UTC).toLocalDate().toString()
        val normMerchant = MerchantDictionaryEngine.normalizeMerchant(tx.merchant).ifBlank { normKey(tx.merchant) }
        return "$remappedAccountId|$utcDay|$normMerchant|${tx.amountCents}|${tx.type.name}"
    }

    private fun budgetKey(b: BudgetCategoryEntity): String =
        "${normKey(b.name)}|${b.group.name}"

    private fun billKey(name: String, accountId: Long): String =
        "${normKey(name)}|$accountId"

    private fun debtKey(d: DebtEntity): String =
        "${normKey(d.name)}|${normKey(d.lender)}"

    private fun coolOffKey(c: CoolOffItemEntity): String =
        "${normKey(c.itemName)}|${c.amountCents}|${c.createdEpochMs}"

    private fun canonicalRulePattern(r: MerchantRuleEntity): String =
        MerchantDictionaryEngine.normalizeMerchant(r.normalizedPattern).ifBlank { normKey(r.displayLabel) }

    private fun decisionKey(d: ImpulseDecisionEntity): String =
        "${normKey(d.itemName)}|${d.amountCents}|${d.skippedAndSaved}|${d.epochMs}"

    private fun formatCents(cents: Long): String {
        val negative = cents < 0L
        val absCents = kotlin.math.abs(cents)
        val dollars = absCents / 100L
        val rem = absCents % 100L
        val formatted = String.format(Locale.US, "$%,d.%02d", dollars, rem)
        return if (negative) "-$formatted" else formatted
    }
}
