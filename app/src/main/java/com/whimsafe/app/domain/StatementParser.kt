// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.toEntity
import com.whimsafe.app.data.local.toShared
import com.whimsafe.shared.domain.StatementParser as SharedStatementParser

data class ParsedStatementResult(
    val transactions: List<TransactionEntity>,
    val skippedRows: Int,
    val totalInflowCents: Long,
    val totalOutflowCents: Long,
    val frivolousSpendCents: Long,
    val matchedRuleIds: List<Long> = emptyList()
)

/**
 * Android Room-facing adapter delegating CSV/TSV bank statement parsing to `:shared` [SharedStatementParser].
 */
object StatementParser {

    const val MAX_CSV_CHARS = SharedStatementParser.MAX_CSV_CHARS
    const val MAX_ROWS = SharedStatementParser.MAX_ROWS

    fun parseCsv(
        rawText: String,
        targetAccountId: Long,
        learnedRules: List<MerchantRuleEntity> = emptyList()
    ): ParsedStatementResult {
        val shared = SharedStatementParser.parseCsv(
            rawText = rawText,
            targetAccountId = targetAccountId,
            learnedRules = learnedRules.map { it.toShared() },
            nowEpochMs = System.currentTimeMillis()
        )
        return ParsedStatementResult(
            transactions = shared.transactions.map { it.toEntity() },
            skippedRows = shared.skippedRows,
            totalInflowCents = shared.totalInflowCents,
            totalOutflowCents = shared.totalOutflowCents,
            frivolousSpendCents = shared.frivolousSpendCents,
            matchedRuleIds = shared.matchedRuleIds
        )
    }

    fun classifyMerchant(
        merchant: String,
        signedAmount: Double,
        learnedRules: List<MerchantRuleEntity> = emptyList()
    ): Pair<String, Boolean> = SharedStatementParser.classifyMerchant(
        merchant = merchant,
        signedAmount = signedAmount,
        learnedRules = learnedRules.map { it.toShared() }
    )

    fun extractDateEpochMs(cols: List<String>): Long? =
        SharedStatementParser.extractDateEpochMs(cols)

    fun sanitizeMerchant(name: String): String =
        SharedStatementParser.sanitizeMerchant(name)
}
