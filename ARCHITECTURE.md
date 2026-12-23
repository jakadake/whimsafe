<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Architecture & "Why" Decision Log

**Active Branch:** `v2.0.0-alpha2-dev` (Alpha Phase 2 Complete — Milestones 1–4, Features `#1–#21`)  
**Owner:** Jacob Haapoja  
**Stack:** Android (Min SDK 26, Target SDK 35, Compile SDK 37), AGP 9.1.1, Gradle 9.3.1, JDK 21 LTS, Kotlin (AGP Built-in + Compose Compiler 2.3.21), Jetpack Compose Material 3 (BOM `2026.08.00`), Room 2.8.5 + SQLCipher 4.20.0 AES-256 (`v5`), Google Tink 1.24.0 AEAD, AndroidX Biometric 1.1.0.

---

## 1. Layer Overview

| Layer | Package | Responsibility |
| :--- | :--- | :--- |
| **UI & Visual Tokens** | `com.whimsafe.app.ui` | Material 3 Compose screens (`Home`, `Accounts`, `Budgets`, `Debts`, `Local AI`, `Profile`) observing `StateFlow<WhimSafeUiState>`, protected by `FLAG_SECURE`, Biometric vault lock, and session-scoped `LocalPrivacyMasked`. All paint-over icons and brand tokens are isolated inside `WhimSafeVisualTokens.kt` and cataloged in `ART_ASSET_MANIFEST.md`. |
| **Security** | `com.whimsafe.app.security` | Hardware-backed `KeystoreVault` (StrongBox/TEE AES-256-GCM, `setUnlockedDeviceRequired(true)`, heap zeroing), `EncryptedPrefsCipher` (Tink AEAD), `DataAnonymizer` (PII redaction & word-boundary pseudonymization), `BiometricLockManager` (fail-closed), `LocalAuthService` (210k PBKDF2-HMAC-SHA256 + 5-attempt 60s lockout), `VaultBackupCrypto` (`.whimsafe` AES-256-GCM + 210k PBKDF2 offline backup `#16`), and `VaultChecksumService` (zero-PII canonical SHA-256/HMAC-SHA256 proofs `#21`). |
| **Domain (Pure Kotlin)** | `com.whimsafe.app.domain` | Zero-Android-dependency, JVM-testable engines: `WhimBalanceCalculator`, `DebtPayoffCalculator`, `StatementParser`, `DocumentImportParser`, `InitialSetupStateMachine`, M1 (`PaydayCountdownCalculator`, `CycleResetEngine`, `CoolOffPolicy`), M2 (`MerchantDictionaryEngine`, `TransactionReconciler`, `BillAutoMatcher`, `LeakCatcherEngine`), and M4 (`SyntheticPersonaFactory` — 4 deterministic PII-free stress personas `#18`). |
| **Local AI** | `com.whimsafe.app.ai` | Complexity-aware 3-tier on-device inference cascade (`AiQueryRouter` -> `GeminiNanoProvider` / `MediaPipeLlmProvider` / `LocalFinancialAnalyzer`), `LocalModelCatalog` (2 offline slots), `LocalModelManager` (app-private `filesDir/models/` + streaming SHA-256 `ModelIntegrityVerifier`), `DeviceHealthGuard` (battery/thermal/RAM protection), mandatory `DataAnonymizer`, and 6 `AiStarterPrompts`. |
| **Diagnostics & Telemetry** | `com.whimsafe.app.diagnostics` | 100% offline, PII-free alpha telemetry: `BlackBoxLogger` / `BlackBoxSanitizer` (rotating 64 KB crash & UI-freeze log with currency + path + PII redaction), `HardwareSelfTestRunner` (StrongBox/TEE, RAM/Thermal, SQLCipher speed, AI probe), and `BenchmarkReportFormatter` + Gradle `generateDiagnosticTestReport` task. |
| **Data & Transactions** | `com.whimsafe.app.data` | SQLCipher 4.20.0 encrypted Room v5 database (`whimsafe_encrypted.db`, `PRAGMA secure_delete = ON`, explicit `MIGRATION_1_2`..`MIGRATION_4_5`), Tink-encrypted `PreferencesStore` (`UserFinanceSettingsCodec` v1/v2 backward-compatible), zero-dependency `VaultSnapshotCodec` (`#16`), atomic `FinanceRepository` + `UndoTicketManager`, and server-ready `AuthAndProfileApi` (`ZeroDataAuthChecksumApi` `#21`) / `BankAggregatorConnector` stubs. |

---

## 2. Safe-to-Spend ("Whim Balance") Formula

```text
Safe-to-Spend Whim Balance =
    Total Spendable Liquid Cash (Checking + Cash + opted-in Savings)
  - Account Minimum Reserves (clamped >= 0)
  - Upcoming Unpaid Recurring Bills (clamped >= 0)
  - Upcoming Unpaid Minimum Debt Payments (clamped >= 0)
  - Remaining Monthly Needs Budget (Groceries, Gas/Transit)
  - Active Savings Goal Cycle Allocations (capped at remaining goal gap)
  - Personal Safety Cushion (clamped >= 0)
```

Pending items in the **24-Hour Cool-Off Wishlist** (`cool_off_items` with `status = PENDING`) intentionally do **not** deduct from Whim Balance because they represent paused urges rather than commitments. When purchased later, they are re-evaluated against the live Whim Balance.

---

## 3. Running "Why" Decision Log

| Date | Decision | Architectural / Security / UX "Why" |
| :--- | :--- | :--- |
| 2026-12-22 | **Upgrade build toolchain to JDK 21 LTS + AGP 9.1.1 + Gradle 9.3.1 + Room 2.8.5 + KSP 2.3.16 + `compileSdk = 37`** | Alpha 2 ships 2026 security-patched `sqlcipher-android:4.20.0` (requiring `compileSdk >= 36`) and `compose-bom:2026.08.00` (requiring `compileSdk >= 37` and AGP `>= 9.1.0`). Rather than downgrading any security or UI dependency, we upgraded the build toolchain to actively patched JDK 21 LTS and AGP 9.1.1 while preserving `minSdk = 26` and `targetSdk = 35`. |
| 2026-12-22 | **Explicit Room `MIGRATION_3_4` (`cool_off_items`) without `fallbackToDestructiveMigration()`** | Preserves encrypted user history across Alpha Kit 1 -> Alpha 2 upgrades. `CoolOffStatus` uses a fail-safe `TypeConverter` defaulting unknown values to `PENDING` so corrupted strings never crash startup. |
| 2026-12-22 | **Pure-Kotlin `UserFinanceSettingsCodec` with v1 (5-field) -> v2 (9-field) backward compatibility** | Keeps the existing Tink AEAD DataStore key (`settings_aead_blob_v1`) so Alpha Kit 1 testers upgrade seamlessly without losing income/cushion/AI settings. Sanitizes `|`, `\r`, and `\n` to prevent field injection, and isolates serialization for fast JVM adversarial testing. |
| 2026-12-22 | **Auto-Countdown Payday (`PaydayCountdownCalculator`) using `java.time.LocalDate`** | `minSdk = 26` natively includes `java.time`, avoiding third-party date libraries. O(1) modular math handles past/future anchors across Weekly/Biweekly/Semi-Monthly/Monthly schedules, clamps month-end days (e.g., 31st -> Feb 28/29), rolls Sat/Sun paydays to Friday when enabled, and clamps same-day payday to `1` day so daily allowance never divides by zero. |
| 2026-12-22 | **Atomic `db.withTransaction` + Single-Slot `UndoTicketManager` (#6)** | Storing exact pre-mutation snapshots (rather than adding/subtracting deltas) prevents balance drift when a payment was clamped at `0L` or when `isPaidThisCycle` was already `true`. Any newer financial mutation, Monthly Cycle Reset, or Vault Lock immediately invalidates prior undo tokens so stale snapshots can never overwrite newer data. |
| 2026-12-22 | **Session-Scoped Top-Bar Privacy Mask (`LocalPrivacyMasked`) (#4)** | Defaults to `false` on launch and resets on Vault Lock so users never forget it is permanently stuck on, while masking all currency via a fixed-width `"$•,•••.••"` placeholder that hides both sign and digit count from shoulder-surfers. Impulse price input stays visible so the user can see what they are typing. |
| 2026-12-22 | **Balance Breakdown Waterfall Defaulted Collapsed (`waterfallExpanded = false`) (#7)** | User-confirmed preference: keeps the Hero Whim Balance, Quick-Amount Impulse Checker, Collapsed Waterfall Summary Badge, and Free Cash by Account above the fold on `360x800dp` mobile viewports while persisting expand/collapse state in Tink encrypted prefs. |
| 2026-12-22 | **Paint-Over Asset Isolation (`WhimSafeVisualTokens.kt` + `ART_ASSET_MANIFEST.md`)** | Centralizes every icon, brand color (`#0B1D3A` / `#CBD5E1` / `#22D3EE`), and mask string so future human artists can drop in custom vector drawables without editing screen composables. |
| 2026-12-22 | **Pull #19 On-Device Merchant Learning Dictionary into Milestone 2 (`MIGRATION_4_5`)** | Normalizing messy POS strings (`SQ *`, `TST*`, `PAYPAL *`, store `#1234`) in `<1ms` powers `#9` Reconciliation, `#10` Smart Bill Auto-Matching, and `#11` Leak Catcher habit grouping simultaneously without invoking an LLM. |
| 2026-12-22 | **Delta-Only Settlement Adjustment in Whim Reconciliation (`TransactionReconciler`, #9)** | When a posted bank row matches a logged manual Whim (e.g., `$42.00` dinner settles at `$48.20` with tip), updating the account balance and Impulse budget by `settled - original` (`+$6.20`) prevents double-counting while capturing the exact tip/tax variance. Per-batch occurrence suffixes on SHA-256 `importFingerprint` allow two distinct same-day coffees to import once while skipping both on re-import. |
| 2026-12-22 | **Leak Catcher (`#11`) as Segmented Sub-Tab Inside `BudgetsScreen` (`"Budgets"` \| `"Leaks"`)** | User-approved UX choice: keeps the bottom navigation bar ergonomic and uncrowded at 5 tabs on `360x800dp` mobile viewports while making spending leaks, habit traps, subscription creep, and `#19` learned merchant rules 1 tap away from budgets and bills. |
| 2026-12-22 | **Complexity-Aware Local AI Router (`AiQueryRouter`, #14) + Hardware Guard (`DeviceHealthGuard`, #17)** | Short affordability/balance queries route directly to `<10ms` Kotlin Fast Engine (zero LLM spin-up); routine summaries prefer the AICore-independent Small Finance LLM (`#13`); multi-goal trade-offs prefer AICore Gemini Nano when available. Unplugged battery `<15%`, thermal `>= MODERATE`, or free RAM `<512 MB` unconditionally force Tier 0 fallback to prevent OOM and overheating. |
| 2026-12-22 | **Streaming SHA-256 Model Integrity Verification (`ModelIntegrityVerifier`, #17)** | Uses constant 64 KB buffered streaming SHA-256 over app-private `filesDir/models/*.task` before `MediaPipeLlmProvider` opens any weight file, rejecting tampered or undersized weights without OOMing mid-range phones and preserving zero `INTERNET` permission. |
| 2026-12-22 | **Double-Scrubbed Local Black-Box Log (`#20`) & Profile-Gated Diagnostics (`#15`, `#12`)** | Replaces cloud crash reporters (Crashlytics) with a rotating 64 KB local log scrubbed via `DataAnonymizer` + currency/path regexes. Hardware Self-Test and Model Manager live behind a Profile toggle so production UI stays clean while physical-device alpha telemetry is 1 tap away. |
| 2026-12-22 | **Passphrase-Encrypted Offline `.whimsafe` Backup Container (`VaultBackupCrypto` + `VaultSnapshotCodec`, `#16`)** | Uses `WHMSF01` binary framing with 210,000-iteration PBKDF2-HMAC-SHA256, AES-256-GCM with header AAD binding, GZIP compression with a 50 MB zip-bomb cap, inner SHA-256 verification, and immediate heap zeroing. Pure-Kotlin RFC-8259 JSON avoids Android `org.json` JVM stub issues and third-party serializer bloat while excluding device-bound auth hashes and `user_profile`. |
| 2026-12-22 | **In-Memory Isolated Sandbox Overlay for Synthetic Alpha Personas (`SyntheticPersonaFactory`, `#18`)** | Projects all 4 deterministic PII-free personas (Paycheck-to-Paycheck, Predatory High-APR Debt, Overdrawn Checking, 5,000-Tx Stress Profile) purely in `WhimSafeViewModel` memory with write-guards blocking all DB/prefs mutations and an unmistakable amber `SANDBOX` top-bar badge + 1-tap `Exit`. Real encrypted user data is never touched. |
| 2026-12-22 | **Zero-Data Auth & Vault-Checksum Server Architecture (`VaultChecksumService`, `#21`)** | Canonicalizes all tables sorted by primary key (zeroing volatile timestamps) to emit a zero-PII SHA-256/HMAC-SHA256 `VaultChecksumProof` compared in constant time (`MessageDigest.isEqual`). Eliminates server-side financial data storage and pairs directly with `.whimsafe` offline restores while keeping zero `INTERNET` permission in Alpha 2 (see `docs/ZERO_DATA_SERVER_SPEC.md`). |
| 2026-12-23 | **Local AI "Get a Second Opinion" Risk Profile Switcher (`AiRiskProfile`)** | Lets users persist a default risk lens (`Risk-Averse`, `Medium Risk`, `High Risk`) in backward-compatible Tink settings v3 and compare any AI answer side-by-side under another lens in 1 tap. Enforces a hard protected-floor invariant: even under `High Risk`, unpaid bills, debt minimums, and account reserves remain strictly off-limits. |
| 2026-12-23 | **Explicit `tools:node="remove"` Stripping of Transitive AAR Network Permissions** | `aapt2 dump permissions` on the release APK caught transitive `INTERNET` and `ACCESS_NETWORK_STATE` permissions silently merged by ML Kit / MediaPipe AARs. Adding `tools:node="remove"` in `AndroidManifest.xml` guarantees the final signed APK has strictly zero network permissions. |
