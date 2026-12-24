<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — Local-First, Encrypted Android Personal Finance & Impulse-Buy Guard

![Release](https://img.shields.io/badge/Release-v3.0.0--alpha3-22D3EE?style=flat-square)
![Platform](https://img.shields.io/badge/Platform-Android%20(API%2026%2B)-0B1D3A?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=flat-square)
![JDK](https://img.shields.io/badge/JDK-21%20LTS-ED8B00?style=flat-square)
![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)
![Encryption](https://img.shields.io/badge/Vault-SQLCipher%204.20%20%2B%20Tink%201.24-059669?style=flat-square)
![Network](https://img.shields.io/badge/Internet%20Permission-ZERO%20(Offline--Only)-10B981?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-slate?style=flat-square)

**WhimSafe** (`v3.0.0-alpha3`) is a 100% local-first, hardware-encrypted Android personal finance and impulse-buy guard application. It aggregates your checking, savings, cash, and credit accounts into a real-time **Safe-to-Spend ("Whim Balance")** dashboard so you know instantly what you can spend guilt-free — and which account to use — while keeping bills, reserves, debt minimums, and savings goals untouchable.

> **Zero Cloud / Zero Network Permission:** The Alpha Phase 3 release APK explicitly strips `INTERNET` and `ACCESS_NETWORK_STATE` (even from transitive AI SDKs) via `tools:node="remove"`, verified by `aapt2 dump permissions`.

---

## Key Capabilities (Alpha Phase 3 — `v3.0.0-alpha3`)

### Core Safe-to-Spend & Impulse Guard
- **Collapsible Whim Balance Waterfall**: Real-time breakdown from Spendable Liquid Cash minus Account Reserves, Unpaid Bills, Minimum Debt Payments, Remaining Needs Budgets, Active Savings Goal Allocations, and Personal Safety Cushion.
- **Quick-Amount Impulse Checker (`$10 / $25 / $50 / $100`)**: Instant `Safe` / `Tight Fit` / `Skip` verdict, recommended checking account, debt-interest opportunity cost, 1-tap **Buy & Log**, **4-Second Undo Snackbar**, and **Skip & Save** streak tracking.
- **24-Hour Cool-Off Wishlist**: Park borderline impulse buys for 24 hours without deducting from Whim Balance, with live re-evaluation before buying.
- **Top-Bar Privacy Mask**: One-tap session toggle masking all currency amounts (`••••`) in public.
- **Auto-Countdown Days Until Payday**: Weekly, Biweekly, Semi-Monthly, or Monthly schedules with optional weekend-to-Friday ACH adjustment.
- **One-Tap Monthly Cycle Reset**: Atomically resets monthly spend & bill/debt paid flags while preserving account balances, savings progress, and transaction history.

### Reconciliation, Budgets, Debts & Insights
- **Transaction Reconciliation & Deduplication**: 2-stage SHA-256 fingerprint + fuzzy Whim settlement matching with an intermediate preview dialog (adjusting balances by settlement delta only).
- **Smart Bill Auto-Matching**: Pick an example transaction to learn merchant patterns and variable-bill variance tolerances (`±0–50%`).
- **Dedicated Leak Catcher Sub-Tab & On-Device Merchant Learning Dictionary**: Surfaces small-drip habit traps, subscription creep, annualized drain, debt opportunity cost, and `<1ms` custom merchant rules.
- **Debt Payoff Simulator**: Tracks APR, minimum payments, due dates, payment logging, and live **Avalanche vs. Snowball** extra-payment comparisons with negative-amortization detection.

### Local-First AI & "Get a Second Opinion"
- **Complexity-Aware 3-Tier On-Device Cascade**:
  1. **Gemini Nano (Android AICore)** via `mlkit:genai-prompt`
  2. **MediaPipe Tasks GenAI** with app-private `filesDir/models/` SHA-256 verification and Thermal/Battery Guard
  3. **Local Fast Engine (`<10ms`)** — deterministic offline budget generator, statement analyzer, and finance Q&A with Tap-to-Ask starter chips
- **"Get a Second Opinion" Risk-Profile Switcher**: Switch between **Risk-Averse**, **Medium Risk**, and **High Risk** recommendation lenses side-by-side (with a hard protected-floor invariant: bills and reserves stay untouchable even under High Risk).

### Mobile-First Onboarding, Encrypted Backups & Intelligent Merge
- **Bespoke Welcome Splash & Adaptive Launcher Icons**: Deep Blue (`#0B1D3A`), Brushed Silver (`#CBD5E1`), and Electric Cyan (`#22D3EE`) visual theme.
- **Regional Compliance & Auto-Punctuated DOB**: Automatic locale-aware compliance framing (US NIST/GLBA/CCPA, UK/EU GDPR, CA PIPEDA, AU Privacy Act, JP APPI) with digits-only DOB entry stored internally as ISO `YYYY-MM-DD`.
- **Live Vault Password Auto-Verification**: Real-time entropy and NIST SP 800-63B audit (non-blocking amber advisory for weak patterns) plus randomized **Sample PDF 1.4 Statement Generator** (`FlateDecode` extraction).
- **Encrypted Offline Vault Backup (`.whimsafe`) + Intelligent Merge**:
  - AES-256-GCM + 210,000-iteration PBKDF2-HMAC-SHA256 + bounded GZIP + inner SHA-256 manifest.
  - **Intelligent Merge** (default when local data exists) combines multi-device vaults or in-flight migrations with cross-device Account/Transaction ID remapping, multiset transaction deduplication, `Keep Current / Newer` vs. `Prefer Backup` conflict resolution, live merge preview, and strict idempotency — alongside classic **Replace Vault**.
- **Zero-Data Vault Integrity Checksum & Alpha Diagnostics**: Deterministic zero-PII SHA-256 vault proofs, 1-Tap Hardware & AI Self-Test, Local Model Manager, rotating PII-scrubbed Black-Box Crash Log, and 4 isolated in-memory **Synthetic Alpha Stress-Test Personas**.

---

## Security & Privacy Architecture
- **Database at Rest**: SQLCipher 4.20.0 AES-256 (`whimsafe_encrypted.db`, `PRAGMA secure_delete = ON`, explicit Room migrations `v1 → v5`).
- **Hardware Key Management**: `KeystoreVault` AES-256-GCM wrapping (StrongBox HSM / TEE backed, `setUnlockedDeviceRequired(true)` on secured devices, immediate heap zeroing).
- **Encrypted Preferences**: Google Tink 1.24.0 AEAD DataStore (`EncryptedPrefsCipher`).
- **Fail-Closed Auth**: AndroidX Biometric 1.1.0 + 210,000-iteration PBKDF2-HMAC-SHA256 off-Main authentication with 5-attempt 60s lockout and 60s background auto-lock.
- **PII Anonymization**: `DataAnonymizer` scrubs PANs, SSNs, IBANs, DOBs, labeled account/routing numbers, emails, phones, and whole-word institution names before any AI prompt or diagnostic export.
- **OS Hardening**: `FLAG_SECURE`, `allowBackup="false"`, `usesCleartextTraffic="false"`, R8 log stripping, 16 KB Android 15+/16+ page alignment, and zero network permissions.

---

## Quick Start (Build from Source)
- **Requirements**: Eclipse Temurin **JDK 21 LTS**, Android SDK (`compileSdk = 37`, `targetSdk = 35`, `minSdk = 26`), Gradle `9.3.1` (included via wrapper), AGP `9.1.1`.
- **Clone & Run Unit Tests**:
  ```bash
  ./gradlew testDebugUnitTest generateDiagnosticTestReport lintDebug
  ```
- **Build R8 Release APK**:
  ```bash
  ./gradlew assembleRelease
  ```

## Testing & Engineering Discipline
- **30 JUnit 4 Test Suites** covering Intended Use, Edge Cases, Adversarial Checks, Security/PII Anonymization, Regional Compliance, Second Opinion Risk Models, Intelligent Backup Merge, and Alpha Phase 3 End-to-End Release Gates.
- **The Joinery Method (`v1.0.1`)**: Thin, swappable architectural seams, intent-only human-handoff documentation, living `ARCHITECTURE.md` decision log, and `ART_ASSET_MANIFEST.md` paint-over parity.

## Documentation
- [Architecture & Decision Log](ARCHITECTURE.md)
- [Art & UI Asset Manifest](ART_ASSET_MANIFEST.md)
- [Security & Compliance Disclosures](docs/SECURITY_AND_COMPLIANCE.md)
- [Zero-Data Auth & Checksum Server Spec](docs/ZERO_DATA_SERVER_SPEC.md)
- [Local AI Setup Guide](docs/LOCAL_AI_SETUP.md)
- [Version History & Release Notes](docs/VERSION_HISTORY.md)
- [Alpha Phase 3 QA Report (PDF)](docs/qa/WhimSafe-Alpha-Phase-3-QA-Report.pdf)
- [PII-Free Diagnostic Benchmark Report](docs/qa/WhimSafe-Diagnostic-Benchmark-Report.md)
- [The Joinery Method Guide](JOINERY.md)
- [License (MIT)](LICENSE)
