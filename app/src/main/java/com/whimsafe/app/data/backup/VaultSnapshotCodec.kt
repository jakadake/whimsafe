// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.backup

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.BudgetGroup
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.CoolOffStatus
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.TransactionSource
import com.whimsafe.app.data.local.TransactionType
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserFinanceSettingsCodec

/**
 * Logical snapshot of all financial tables and encrypted preferences exported into an
 * encrypted offline `.whimsafe` container (Phase 2 #16) and hashed by `VaultChecksumService` (#21).
 *
 * Security invariant: `UserProfileEntity` and `LocalAuthService` PBKDF2 password hashes are
 * intentionally excluded so restoring onto a new device re-binds to the new device's hardware
 * Keystore & authentication vault cleanly.
 */
data class VaultSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<BudgetCategoryEntity> = emptyList(),
    val bills: List<RecurringBillEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val coolOffItems: List<CoolOffItemEntity> = emptyList(),
    val merchantRules: List<MerchantRuleEntity> = emptyList(),
    val impulseDecisions: List<ImpulseDecisionEntity> = emptyList(),
    val settings: UserFinanceSettings = UserFinanceSettings()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 5
    }

    val totalRecordCount: Int
        get() = accounts.size + transactions.size + budgets.size + bills.size + debts.size +
            savingsGoals.size + coolOffItems.size + merchantRules.size + impulseDecisions.size

    fun recordCountsSummary(): String =
        "${accounts.size} accounts • ${transactions.size} transactions • ${bills.size} bills • " +
            "${debts.size} debts • ${savingsGoals.size} goals • ${merchantRules.size} rules"
}

/**
 * Zero-dependency, 100% JVM-testable canonical JSON codec for [VaultSnapshot] (Phase 2 #16).
 *
 * Architectural "Why":
 * Android's `org.json.JSONObject` is stubbed in local JVM `testDebugUnitTest` runs, and adding
 * Gson/Moshi/Jackson violates WhimSafe's minimal-dependency rule. This self-contained RFC-8259
 * JSON writer & recursive-descent reader guarantees deterministic key ordering, full Unicode and
 * control-character escaping, and zero third-party bloat.
 */
object VaultSnapshotCodec {

    fun encode(snapshot: VaultSnapshot): String {
        val sb = StringBuilder(4096)
        sb.append('{')
        appendField(sb, "schemaVersion", snapshot.schemaVersion, first = true)
        appendField(sb, "exportedAtEpochMs", snapshot.exportedAtEpochMs)
        appendField(sb, "settingsEncoded", UserFinanceSettingsCodec.serialize(snapshot.settings))
        appendArray(sb, "accounts", snapshot.accounts) { a ->
            buildObj(
                "id" to a.id, "name" to a.name, "institution" to a.institution, "type" to a.type.name,
                "balanceCents" to a.balanceCents, "reservedCents" to a.reservedCents,
                "creditLimitCents" to a.creditLimitCents, "includeInWhimBalance" to a.includeInWhimBalance,
                "lastSyncedEpochMs" to a.lastSyncedEpochMs
            )
        }
        appendArray(sb, "transactions", snapshot.transactions) { t ->
            buildObj(
                "id" to t.id, "accountId" to t.accountId, "merchant" to t.merchant, "category" to t.category,
                "amountCents" to t.amountCents, "type" to t.type.name, "isFrivolous" to t.isFrivolous,
                "note" to t.note, "epochMs" to t.epochMs, "source" to t.source.name,
                "isReconciled" to t.isReconciled, "originalWhimAmountCents" to t.originalWhimAmountCents,
                "importFingerprint" to t.importFingerprint
            )
        }
        appendArray(sb, "budgets", snapshot.budgets) { b ->
            buildObj(
                "id" to b.id, "name" to b.name, "group" to b.group.name,
                "monthlyLimitCents" to b.monthlyLimitCents, "spentThisMonthCents" to b.spentThisMonthCents
            )
        }
        appendArray(sb, "bills", snapshot.bills) { b ->
            buildObj(
                "id" to b.id, "name" to b.name, "amountCents" to b.amountCents, "dueDayOfMonth" to b.dueDayOfMonth,
                "accountId" to b.accountId, "isPaidThisCycle" to b.isPaidThisCycle, "isAutoPay" to b.isAutoPay,
                "matchPattern" to b.matchPattern, "amountTolerancePercent" to b.amountTolerancePercent,
                "exampleTransactionId" to b.exampleTransactionId, "lastAutoMatchedEpochMs" to b.lastAutoMatchedEpochMs
            )
        }
        appendArray(sb, "debts", snapshot.debts) { d ->
            buildObj(
                "id" to d.id, "name" to d.name, "lender" to d.lender, "balanceCents" to d.balanceCents,
                "aprPercent" to d.aprPercent, "minimumPaymentCents" to d.minimumPaymentCents,
                "dueDayOfMonth" to d.dueDayOfMonth, "isPaidThisCycle" to d.isPaidThisCycle
            )
        }
        appendArray(sb, "savingsGoals", snapshot.savingsGoals) { g ->
            buildObj(
                "id" to g.id, "name" to g.name, "targetAmountCents" to g.targetAmountCents,
                "currentSavedCents" to g.currentSavedCents, "monthlyContributionCents" to g.monthlyContributionCents,
                "contributedThisCycleCents" to g.contributedThisCycleCents, "isPaused" to g.isPaused,
                "deductFromWhimBalance" to g.deductFromWhimBalance, "targetDateIso" to g.targetDateIso
            )
        }
        appendArray(sb, "coolOffItems", snapshot.coolOffItems) { c ->
            buildObj(
                "id" to c.id, "itemName" to c.itemName, "amountCents" to c.amountCents,
                "recommendedAccountId" to c.recommendedAccountId, "recommendedAccountName" to c.recommendedAccountName,
                "createdEpochMs" to c.createdEpochMs, "expiresEpochMs" to c.expiresEpochMs,
                "status" to c.status.name, "resolvedEpochMs" to c.resolvedEpochMs
            )
        }
        appendArray(sb, "merchantRules", snapshot.merchantRules) { r ->
            buildObj(
                "id" to r.id, "normalizedPattern" to r.normalizedPattern, "displayLabel" to r.displayLabel,
                "category" to r.category, "isFrivolous" to r.isFrivolous, "hitCount" to r.hitCount,
                "updatedEpochMs" to r.updatedEpochMs
            )
        }
        appendArray(sb, "impulseDecisions", snapshot.impulseDecisions) { d ->
            buildObj(
                "id" to d.id, "itemName" to d.itemName, "amountCents" to d.amountCents,
                "skippedAndSaved" to d.skippedAndSaved, "recommendedAccount" to d.recommendedAccount,
                "epochMs" to d.epochMs
            )
        }
        sb.append('}')
        return sb.toString()
    }

    @Suppress("UNCHECKED_CAST")
    fun decode(json: String): VaultSnapshot {
        val root = MinimalJsonParser(json).parseObject()
        val schemaVersion = root.int("schemaVersion")
        require(schemaVersion in 1..VaultSnapshot.CURRENT_SCHEMA_VERSION) {
            "Unsupported vault backup schema version: $schemaVersion"
        }

        val settings = UserFinanceSettingsCodec.deserialize(root.str("settingsEncoded"))
        val accounts = root.objList("accounts").map { o ->
            AccountEntity(
                id = o.long("id"),
                name = o.str("name"),
                institution = o.str("institution"),
                type = runCatching { AccountType.valueOf(o.str("type")) }.getOrDefault(AccountType.CHECKING),
                balanceCents = o.long("balanceCents"),
                reservedCents = o.long("reservedCents"),
                creditLimitCents = o.long("creditLimitCents"),
                includeInWhimBalance = o.bool("includeInWhimBalance", true),
                lastSyncedEpochMs = o.long("lastSyncedEpochMs")
            )
        }
        val transactions = root.objList("transactions").map { o ->
            TransactionEntity(
                id = o.long("id"),
                accountId = o.long("accountId"),
                merchant = o.str("merchant"),
                category = o.str("category"),
                amountCents = o.long("amountCents"),
                type = runCatching { TransactionType.valueOf(o.str("type")) }.getOrDefault(TransactionType.EXPENSE),
                isFrivolous = o.bool("isFrivolous", false),
                note = o.str("note"),
                epochMs = o.long("epochMs"),
                source = runCatching { TransactionSource.valueOf(o.str("source")) }.getOrDefault(TransactionSource.MANUAL_WHIM),
                isReconciled = o.bool("isReconciled", false),
                originalWhimAmountCents = o.nullableLong("originalWhimAmountCents"),
                importFingerprint = o.str("importFingerprint")
            )
        }
        val budgets = root.objList("budgets").map { o ->
            BudgetCategoryEntity(
                id = o.long("id"),
                name = o.str("name"),
                group = runCatching { BudgetGroup.valueOf(o.str("group")) }.getOrDefault(BudgetGroup.WANTS),
                monthlyLimitCents = o.long("monthlyLimitCents"),
                spentThisMonthCents = o.long("spentThisMonthCents")
            )
        }
        val bills = root.objList("bills").map { o ->
            RecurringBillEntity(
                id = o.long("id"),
                name = o.str("name"),
                amountCents = o.long("amountCents"),
                dueDayOfMonth = o.int("dueDayOfMonth", 1).coerceIn(1, 31),
                accountId = o.long("accountId"),
                isPaidThisCycle = o.bool("isPaidThisCycle", false),
                isAutoPay = o.bool("isAutoPay", true),
                matchPattern = o.str("matchPattern"),
                amountTolerancePercent = o.int("amountTolerancePercent", 15).coerceIn(0, 50),
                exampleTransactionId = o.nullableLong("exampleTransactionId"),
                lastAutoMatchedEpochMs = o.nullableLong("lastAutoMatchedEpochMs")
            )
        }
        val debts = root.objList("debts").map { o ->
            DebtEntity(
                id = o.long("id"),
                name = o.str("name"),
                lender = o.str("lender"),
                balanceCents = o.long("balanceCents"),
                aprPercent = o.double("aprPercent"),
                minimumPaymentCents = o.long("minimumPaymentCents"),
                dueDayOfMonth = o.int("dueDayOfMonth", 15).coerceIn(1, 31),
                isPaidThisCycle = o.bool("isPaidThisCycle", false)
            )
        }
        val savingsGoals = root.objList("savingsGoals").map { o ->
            SavingsGoalEntity(
                id = o.long("id"),
                name = o.str("name"),
                targetAmountCents = o.long("targetAmountCents"),
                currentSavedCents = o.long("currentSavedCents"),
                monthlyContributionCents = o.long("monthlyContributionCents"),
                contributedThisCycleCents = o.long("contributedThisCycleCents"),
                isPaused = o.bool("isPaused", false),
                deductFromWhimBalance = o.bool("deductFromWhimBalance", true),
                targetDateIso = o.nullableStr("targetDateIso")
            )
        }
        val coolOffItems = root.objList("coolOffItems").map { o ->
            CoolOffItemEntity(
                id = o.long("id"),
                itemName = o.str("itemName"),
                amountCents = o.long("amountCents"),
                recommendedAccountId = o.nullableLong("recommendedAccountId"),
                recommendedAccountName = o.str("recommendedAccountName"),
                createdEpochMs = o.long("createdEpochMs"),
                expiresEpochMs = o.long("expiresEpochMs"),
                status = runCatching { CoolOffStatus.valueOf(o.str("status")) }.getOrDefault(CoolOffStatus.PENDING),
                resolvedEpochMs = o.nullableLong("resolvedEpochMs")
            )
        }
        val merchantRules = root.objList("merchantRules").map { o ->
            MerchantRuleEntity(
                id = o.long("id"),
                normalizedPattern = o.str("normalizedPattern"),
                displayLabel = o.str("displayLabel"),
                category = o.str("category"),
                isFrivolous = o.bool("isFrivolous", false),
                hitCount = o.int("hitCount", 0),
                updatedEpochMs = o.long("updatedEpochMs")
            )
        }
        val impulseDecisions = root.objList("impulseDecisions").map { o ->
            ImpulseDecisionEntity(
                id = o.long("id"),
                itemName = o.str("itemName"),
                amountCents = o.long("amountCents"),
                skippedAndSaved = o.bool("skippedAndSaved", false),
                recommendedAccount = o.str("recommendedAccount"),
                epochMs = o.long("epochMs")
            )
        }

        return VaultSnapshot(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = root.long("exportedAtEpochMs"),
            accounts = accounts,
            transactions = transactions,
            budgets = budgets,
            bills = bills,
            debts = debts,
            savingsGoals = savingsGoals,
            coolOffItems = coolOffItems,
            merchantRules = merchantRules,
            impulseDecisions = impulseDecisions,
            settings = settings
        )
    }

    // --- Minimal RFC-8259 JSON Writer Helpers ---
    private fun appendField(sb: StringBuilder, key: String, value: Any?, first: Boolean = false) {
        if (!first) sb.append(',')
        appendJsonString(sb, key)
        sb.append(':')
        appendJsonValue(sb, value)
    }

    private fun <T> appendArray(sb: StringBuilder, key: String, items: List<T>, encodeItem: (T) -> String) {
        sb.append(',')
        appendJsonString(sb, key)
        sb.append(":[")
        items.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            sb.append(encodeItem(item))
        }
        sb.append(']')
    }

    private fun buildObj(vararg pairs: Pair<String, Any?>): String {
        val sb = StringBuilder(128)
        sb.append('{')
        pairs.forEachIndexed { idx, (k, v) ->
            appendField(sb, k, v, first = idx == 0)
        }
        sb.append('}')
        return sb.toString()
    }

    private fun appendJsonValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is String -> appendJsonString(sb, value)
            is Boolean, is Int, is Long -> sb.append(value.toString())
            is Double -> sb.append(if (value.isFinite()) value.toString() else "0.0")
            else -> appendJsonString(sb, value.toString())
        }
    }

    private fun appendJsonString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    // --- Typed Map Accessors ---
    private fun Map<String, Any?>.str(key: String): String = this[key] as? String ?: ""
    private fun Map<String, Any?>.nullableStr(key: String): String? = this[key] as? String
    private fun Map<String, Any?>.bool(key: String, default: Boolean): Boolean = this[key] as? Boolean ?: default
    private fun Map<String, Any?>.long(key: String): Long = (this[key] as? Number)?.toLong() ?: 0L
    private fun Map<String, Any?>.nullableLong(key: String): Long? = (this[key] as? Number)?.toLong()
    private fun Map<String, Any?>.int(key: String, default: Int = 0): Int = (this[key] as? Number)?.toInt() ?: default
    private fun Map<String, Any?>.double(key: String): Double = (this[key] as? Number)?.toDouble() ?: 0.0

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.objList(key: String): List<Map<String, Any?>> =
        (this[key] as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()

    // --- Minimal RFC-8259 Recursive-Descent JSON Parser ---
    private class MinimalJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                map[key] = parseValue()
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Malformed JSON object at offset $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                skipWs()
                list.add(parseValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Malformed JSON array at offset $pos")
                }
            }
        }

        private fun parseValue(): Any? = when (peek()) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { expectLiteral("true"); true }
            'f' -> { expectLiteral("false"); false }
            'n' -> { expectLiteral("null"); null }
            else -> parseNumber()
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape at EOF")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> throw IllegalArgumentException("Unknown escape \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string literal")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && (src[pos].isDigit() || src[pos] in ".eE+-")) pos++
            val token = src.substring(start, pos)
            if (token.isEmpty()) throw IllegalArgumentException("Expected number at offset $start")
            return if (token.contains('.') || token.contains('e', true)) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid double '$token'")
            } else {
                token.toLongOrNull() ?: throw IllegalArgumentException("Invalid long '$token'")
            }
        }

        private fun expectLiteral(lit: String) {
            if (!src.startsWith(lit, pos)) throw IllegalArgumentException("Expected '$lit' at offset $pos")
            pos += lit.length
        }

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at offset $pos")
            }
            pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
