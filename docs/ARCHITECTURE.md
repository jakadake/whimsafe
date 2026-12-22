<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Architecture

WhimSafe follows an offline-first, encrypted **MVVM + Unidirectional Data Flow (UDF)** architecture built with Kotlin, Jetpack Compose, SQLCipher-encrypted Room, Tink-encrypted DataStore, and Android Keystore.

## Layer Overview

| Layer | Package | Responsibility |
| :--- | :--- | :--- |
| **UI** | `com.whimsafe.app.ui` | Material 3 Compose screens (`Home`, `Accounts`, `Budgets`, `Debts`, `Local AI`) observing `StateFlow<WhimSafeUiState>`, protected by `FLAG_SECURE` and Biometric vault lock in `MainActivity`. |
| **Security** | `com.whimsafe.app.security` | Hardware-backed `KeystoreVault` (StrongBox/TEE AES-256-GCM), `EncryptedPrefsCipher` (Tink AEAD), `DataAnonymizer` (PII redaction & word-boundary pseudonymization), and `BiometricLockManager`. |
| **Domain** | `com.whimsafe.app.domain` | Pure Kotlin, JVM-testable engines: `WhimBalanceCalculator` (clamped waterfall), `DebtPayoffCalculator` (Avalanche/Snowball + negative-amortization guard), and `StatementParser` (RFC-4180 CSV/TSV + Debit/Credit column detection). |
| **Local AI** | `com.whimsafe.app.ai` | 3-tier on-device inference cascade (`GeminiNanoProvider` → `MediaPipeLlmProvider` → `LocalFinancialAnalyzer`) with mandatory pre-prompt anonymization. |
| **Data** | `com.whimsafe.app.data` | SQLCipher 4.20.0 encrypted Room database (`whimsafe_encrypted.db`), Tink-encrypted `PreferencesStore`, `FinanceRepository`, and `OpenBankingConnectorStub`. |

## Safe-to-Spend ("Whim Balance") Formula

```text
Safe-to-Spend Whim Balance =
    Total Spendable Liquid Cash (Checking + Cash + opted-in Savings)
  - Account Minimum Reserves (clamped >= 0)
  - Upcoming Unpaid Recurring Bills (clamped >= 0)
  - Upcoming Unpaid Minimum Debt Payments (clamped >= 0)
  - Remaining Monthly Needs Budget (Groceries, Gas/Transit)
  - Personal Safety Cushion (clamped >= 0)
```

Every checking account is also evaluated individually (`freeToSpendCents = max(0, balance - reserve - earmarkedBills)`) so the impulse checker recommends the exact account with free cash without risking an overdraft.
