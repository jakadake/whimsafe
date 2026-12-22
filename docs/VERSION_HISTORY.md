<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Version History & Release Split

**Owner:** Jacob Haapoja  
**Creation Date:** 2026-12-03 | **Alpha Kit 1 Freeze Date:** 2026-12-04

---

## ALPHA ROUND 2 — `v2.0.0-alpha2-dev` (Active Development)
> *All future changes, QoL additions, WIP feature implementations, and bug fixes discovered by Alpha Kit 1 testers will be logged under this section so Alpha Kit 1 remains a clean, reproducible baseline.*

- **Planned (Phase 2 Local AI Packaging):** Bundle a compact, finance-specialized quantized local model inside app-private storage (or on-demand asset pack) to remove the AICore hardware requirement while retaining AICore / Gemini Nano as an optional smarter tier for complex questions.
- **Planned (Phase 2 Test Telemetry):** Add automated unit test & device-diagnostic report generation (platform/OS, available & used CPU/RAM resources, per-test runtimes, and pass/fail results) exported as a returnable document to pair with the Alpha Feedback Form (zero PII).

---

## ALPHA KIT 1 BASELINE FREEZE — `v1.2.1-alpha-kit1` (2026-12-04)
> **Official Redistributable Alpha Kit 1 Baseline.** Includes all features documented in `FEATURE_LIST.md`, 10 JUnit 4 unit test suites, full SQLCipher/Keystore/Tink/Biometric security hardening, and zero open red-team findings.

---

## v1.2.1-alpha (2026-12-04) — Savings Goals Unit Test Hardening & Bug Fixes
### Bugs Fixed (Savings Goals Standard & Edge-Case Audit)
1. **Mid-cycle contribution double-deduction (`Entities.kt`, `WhimSafeDatabase.kt`, `FinanceRepository.kt`):** Added `contributedThisCycleCents` to `SavingsGoalEntity` and `MIGRATION_2_3` so transferring cash toward a savings goal mid-cycle reduces the remaining cycle deduction dollar-for-dollar instead of deducting twice from Whim Balance.
2. **Unwired Contribute UI (`BudgetsScreen.kt`, `WhimSafeNavHost.kt`):** Added a **Contribute** action and transfer dialog on each savings goal card wired to `WhimSafeViewModel.contributeToSavingsGoal()`.
3. **Credit-card source guard (`FinanceRepository.kt`):** Blocked cash savings contributions from `AccountType.CREDIT_CARD` accounts so card balances are never inverted.

### Tests Added
- Expanded `SavingsGoalTest.kt` to cover mid-cycle zero-double-deduction, over-contribution beyond monthly target, zero-target goals, completed goals, paused/opted-out goals, and negative corrupt values.

---

## v1.2.0-alpha (2026-12-04) — Savings Goals Auto-Deduction & WIP Features List
### Added
- **Savings Goals (`SavingsGoalEntity`, `SavingsGoalDao`, Room `MIGRATION_2_3`, `BudgetsScreen`, `HomeScreen`):** Track target savings goals with monthly allocations that automatically deduct from `safeToSpendWhimCents` (capped at remaining goal gap; `$0` when paused, completed, or opted out), with Pause/Resume toggles and an Add Goal dialog.
- **WIP Features List (`docs/WIP_FEATURES.md` & `WhimSafe-WIP-Features.md`):** Consolidated registry of all previously marked WIP features (Direct Bank Sync, Client/Server Auth & Multi-Device Sync, OCR for scanned PDFs/receipts) plus Beta/Production roadmap items.
- **Unit Tests:** Added `SavingsGoalTest.kt` (10th JUnit 4 suite) and synced live Savings Goals into `WhimSafe-UI-Preview.html`.

---

## v1.1.1-alpha (2026-12-03) — Final Full-App Sweep, Room Migration & Alpha Test Kit
### Bugs Fixed (Final Cross-Feature Sweep)
1. **`ProfileScreen` unreachable in navigation (`WhimSafeNavHost.kt`, `WhimSafeViewModel.kt`, `MainActivity.kt`):** Wired `userProfile` and `saveUserProfile()` into `WhimSafeUiState`, added a top-bar Profile button and `profile` navigation route, and connected the `Lock Vault & Sign Out` callback to `MainActivity`.
2. **Missing Room schema migration 1 → 2 (`WhimSafeDatabase.kt`):** Added explicit `MIGRATION_1_2` creating the `user_profile` table safely for testers upgrading from v1 databases without destructive data loss.

### Added
- Added `FinalAlphaSweepTest.kt` (9th JUnit 4 test suite) verifying end-to-end onboarding → PDF import → waterfall → impulse check → AI budget → PII anonymization and 5,000-row CSV DoS caps.
- Packaged official redistributable **WhimSafe Alpha Test Kit (`WhimSafe-Alpha-Test-Kit-v1.1.1.zip`)** including `WHAT_NEXT_ALPHA_BUILD_GUIDE.md` and `WhimSafe-Alpha-Feedback-Form.pdf`.

---

## v1.1.0-alpha (2026-12-03) — User Profile, Local/Server-Ready Auth & Initial Setup Wizard
### Added
- **User Profile Management (`UserProfileEntity`, `UserProfileDao`, `ProfileScreen.kt`):** Encrypted local storage for full name, username/email, Date of Birth (`YYYY-MM-DD`), payment address (street, city, state/region, postal code, country), and app-private profile photo (`filesDir/profile/avatar.jpg`, capped at 2 MB).
- **Login Challenge & Server-Ready Auth (`AuthAndProfileApi.kt`, `LocalAuthService.kt`, `MainActivity.kt`):** Salted **PBKDF2-HMAC-SHA256** (210,000 iterations, 16-byte random salt, constant-time `MessageDigest.isEqual`) stored via Tink AEAD, 5-attempt brute-force lockout (60s cooldown), Biometric/PIN quick unlock, and `AuthProvider` / `RemoteProfileSyncApi` interfaces ready for future client/server migration.
- **First-Launch Initial Setup Wizard (`InitialSetupStateMachine.kt`, `InitialSetupDialog.kt`):** 4-step guided onboarding covering account creation & profile, WIP Direct Bank Sync placeholder + **PDF/CSV statement & bill import** (`DocumentImportParser.kt` with 5 MB cap, encrypted-PDF detection, and bill due-date extraction), monthly income/bills/budget limits, and encrypted vault review.
- **Expanded PII Redaction (`DataAnonymizer.kt`):** Added `dobRegex` (`[DOB_REDACTED]`) to redact Date of Birth alongside PANs, SSNs, IBANs, account/routing numbers, emails, and phones.
- **Unit Tests:** Added `InitialSetupAndAuthTest.kt` (Pass 1) and `InitialSetupEdgeCasesTest.kt` (Pass 2).

### Bugs Fixed (Validation Passes 1 & 2)
1. **`PasswordHasher.verifyPassword()` iteration mismatch:** Added configurable `iterations` parameter (defaulting to `210_000`) so custom-iteration unit tests and future migration paths verify cleanly.
2. **Orphaned bill `accountId` on $0 starting balance during initial setup:** Updated `MainActivity` setup completion to always persist the user's primary checking account even when starting balance is `$0.00`.

---

## v1.0.4-alpha (2026-12-03) — Deep Blue, Silver & Cyan Theme + Creative Direction Simulator
### Added
- Redesigned Material 3 theme (`Color.kt`, `Theme.kt`) and interactive Canvas simulator (`WhimSafe-UI-Preview.html`) to **Deep Blue (`#0B1D3A`)**, **Brushed Silver (`#CBD5E1`)**, and **Electric Cyan (`#22D3EE`)** with live surface finish, corner radius, Biometric Vault Lock, and impulse scenario controls.

---

## v1.0.3-alpha (2026-12-03) — Simulated Red-Team Audit, Alpha Hardening & Copyright Ownership
### Bugs & Vulnerabilities Fixed (Round 1 → Round 2: 0 Open Findings)
1. **VULN-01 (High):** Replaced world-writable `/data/local/tmp/llm/` model loading in `MediaPipeLlmProvider` with strict canonical path containment inside `filesDir/models/*.task`.
2. **VULN-02 (High):** Converted `BiometricLockManager` from fail-open to fail-closed when no device lock screen is enrolled, directing users to Android Security Settings.
3. **VULN-03 (Medium):** Added `PRAGMA secure_delete = ON` on Room database open and removed `fallbackToDestructiveMigration()`.
4. **VULN-04 (Medium):** Added `setUnlockedDeviceRequired(true)` (API 28+) and `KeystoreVaultException` in `KeystoreVault` to prevent silent overwriting of corrupted wrapped key files.
5. **VULN-05 (Medium):** Enforced 2 MB / 5,000-row CSV import caps and `sanitizeMerchant()` stripping leading spreadsheet formula triggers (`=`, `+`, `@`).
6. **VULN-06 (Low):** Removed `android.permission.INTERNET` from the offline-first alpha `AndroidManifest.xml` for OS-level zero-exfiltration enforcement.

### Added
- Added `docs/RED_TEAM_AUDIT_REPORT.md` and `docs/ALPHA_TESTING_GUIDE.md`.
- Finalized concise non-obvious code comments and stamped `Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03.` on all generated files.

---

## v1.0.2-alpha (2026-12-03) — Banking-Grade Encryption, Biometrics & Security Unit Test Fixes
### Added
- Integrated **SQLCipher for Android 4.20.0** (AES-256 Room DB `whimsafe_encrypted.db`), **Android Keystore** (`KeystoreVault.kt`), **Google Tink 1.24.0 AEAD** (`EncryptedPrefsCipher.kt`), **AndroidX Biometric 1.1.0**, `FLAG_SECURE`, HTTPS-only `network_security_config.xml`, R8 log stripping, `DataAnonymizer.kt`, `SecurityAndAnonymizerTest.kt`, and `docs/SECURITY_AND_COMPLIANCE.md`.

### Bugs Fixed (Security Test Audit)
1. `DataAnonymizer.kt`: Fixed `"Account Number: 123456789"` / `"Routing Number: 021000021"` leaving digits unredacted.
2. `DataAnonymizer.kt`: Added unlabeled IBAN, space-separated SSN (`123 45 6789`), and compact E.164 phone (`+16125550199`) redaction.
3. `DataAnonymizer.kt`: Switched entity pseudonymization to `\b...\b` word boundaries to prevent corrupting words like `"automatically"` when redacting `"Ally"`.
4. `LocalAiEngine.kt`: Wired all account, bank, debt, lender, and bill names into `sensitiveNames` across all callers and scrubbed raw CSV input before analysis.
5. `backup_rules.xml` / `data_extraction_rules.xml` / `WhimSafeDatabase.kt`: Switched to wildcard backup exclusions and startup deletion of legacy unencrypted `whimsafe.db`.

---

## v1.0.1-alpha (2026-12-03) — Adversarial Test Fixtures & Domain Logic Bug Fixes
### Added
- Added 5 adversarial JSON/CSV test fixtures under `app/src/test/resources/fixtures/` and `AdversarialEdgeCaseTest.kt`.

### Bugs Fixed (10 Domain & Parser Bugs)
1–2. `WhimBalanceCalculator.kt`: Clamped negative reserves, negative bills, negative safety cushions, and negative impulse prices at `>= 0`.
3–4. `DebtPayoffCalculator.kt`: Added `isPayoffPossible` negative-amortization detection with early exit and clamped negative APRs to `>= 0.0`.
5–8. `StatementParser.kt`: Added UTF-8 BOM stripping, RFC-4180 escaped-quote (`""`) handling, trailing-minus mainframe numbers (`45.00-`), mid-file header skipping, and separate `Debit`/`Credit` column classification.
9–10. `LocalFinancialAnalyzer.kt` & UI Preview: Stopped coercing `$0` monthly income to `$1,000/mo` phantom budgets, and upgraded Q&A regex to prioritize `$`-prefixed comma-formatted amounts (`$1,250.50`) over ordinals/quantities (`2nd`, `3 shirts`).

---

## v1.0.0-alpha (2026-12-03) — Initial Android App, GitHub Docs, UI Preview & Illustrated User Manual
### Added
- Built complete Kotlin + Jetpack Compose Material 3 Android app (**WhimSafe**) with 5 screens (`Whim`, `Accounts`, `Budgets`, `Debts`, `Local AI`), Room database, Safe-to-Spend Waterfall & Impulse Checker, Avalanche/Snowball payoff simulator, and 3-tier local-first AI cascade (Gemini Nano AICore → MediaPipe Tasks GenAI → Local Fast Engine).
- Added GitHub Actions CI (`android-ci.yml`), `README.md`, `CONTRIBUTING.md`, `LICENSE`, `docs/ARCHITECTURE.md`, `docs/LOCAL_AI_SETUP.md`, interactive Canvas UI preview (`WhimSafe-UI-Preview.html`), and illustrated PDF User Manual (`WhimSafe-User-Manual.pdf`).
