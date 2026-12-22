// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.remote

import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.TransactionEntity

/**
 * Clean abstraction for live bank aggregation (Plaid Link, SimpleFIN Bridge, Teller, or MX).
 * Keeping this behind an interface lets WhimSafe stay 100% offline/local-first by default
 * while making it trivial to plug in your own backend token exchange later.
 */
interface BankAggregatorConnector {
    val providerName: String
    suspend fun isConfigured(): Boolean
    suspend fun syncBalances(existingAccounts: List<AccountEntity>): Result<List<AccountEntity>>
    suspend fun fetchRecentTransactions(accountId: Long): Result<List<TransactionEntity>>
}

/**
 * Placeholder connector documenting the exact SimpleFIN / Plaid Link hook.
 * Never embeds API keys in the APK; supply a local bridge URL or backend endpoint in settings.
 */
class OpenBankingConnectorStub(
    private val bridgeBaseUrl: String? = null
) : BankAggregatorConnector {
    override val providerName: String = "Plaid / SimpleFIN Bridge"

    override suspend fun isConfigured(): Boolean = !bridgeBaseUrl.isNullOrBlank()

    override suspend fun syncBalances(existingAccounts: List<AccountEntity>): Result<List<AccountEntity>> {
        if (bridgeBaseUrl.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Live bank sync is not configured yet. Import a CSV/OFX statement or connect a SimpleFIN/Plaid bridge URL."
                )
            )
        }
        return Result.success(existingAccounts.map { it.copy(lastSyncedEpochMs = System.currentTimeMillis()) })
    }

    override suspend fun fetchRecentTransactions(accountId: Long): Result<List<TransactionEntity>> {
        return Result.success(emptyList())
    }
}
