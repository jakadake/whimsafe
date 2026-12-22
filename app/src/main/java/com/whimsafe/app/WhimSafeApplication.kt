// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import android.app.Application
import com.whimsafe.app.ai.LocalAiEngine
import com.whimsafe.app.data.local.PreferencesStore
import com.whimsafe.app.data.local.WhimSafeDatabase
import com.whimsafe.app.data.remote.AuthProvider
import com.whimsafe.app.data.repository.FinanceRepository
import com.whimsafe.app.diagnostics.BlackBoxLogger
import com.whimsafe.app.diagnostics.HardwareSelfTestRunner
import com.whimsafe.app.security.LocalAuthService

class WhimSafeApplication : Application() {
    val database: WhimSafeDatabase by lazy { WhimSafeDatabase.getInstance(this) }
    val preferencesStore: PreferencesStore by lazy { PreferencesStore(this) }
    val repository: FinanceRepository by lazy { FinanceRepository(database, preferencesStore) }
    val localAiEngine: LocalAiEngine by lazy { LocalAiEngine(this) }
    val hardwareSelfTestRunner: HardwareSelfTestRunner by lazy {
        HardwareSelfTestRunner(this, database, localAiEngine)
    }
    // Swap to RemoteAuthProvider implementation when migrating to client/server auth
    val authProvider: AuthProvider by lazy { LocalAuthService(this) }

    override fun onCreate() {
        super.onCreate()
        // Install local PII-scrubbed crash & freeze Black-Box Log (#20) early at process startup
        BlackBoxLogger.install(this)
    }
}
