<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — Local-First, Encrypted Android Personal Finance & Impulse-Buy Guard

![Platform](https://img.shields.io/badge/Platform-Android%20(API%2026%2B)-0D9488?style=flat-square)
![Language](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=flat-square)
![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)
![Encryption](https://img.shields.io/badge/Encryption-SQLCipher%20AES--256%20%2B%20Tink-059669?style=flat-square)
![AI](https://img.shields.io/badge/AI-100%25%20On--Device%20%2B%20Anonymized-10B981?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-slate?style=flat-square)

**WhimSafe** aggregates all your checking, savings, and credit accounts into an encrypted, local-first **Safe-to-Spend ("Whim Balance")** dashboard so you can tell at a glance whether you can afford an impulse purchase — and exactly which bank account to use — without rifling through multiple banking apps.

## Table of Contents
- [Core Features](#core-features)
- [Security, Encryption & Privacy Disclosures](#security-encryption--privacy-disclosures)
- [Local-First AI Stack](#local-first-ai-stack)
- [Project Structure](#project-structure)
- [Quick Start](#quick-start)
- [Running Unit Tests](#running-unit-tests)
- [Documentation](#documentation)

## Core Features
- **Whim Balance Waterfall (Home)**: Real-time breakdown from Total Liquid Cash minus Account Reserves, Unpaid Bills, Minimum Debt Payments, Remaining Needs Budgets, and Safety Cushion.
- **Instant Impulse Checker**: Type a price for an immediate `Safe` / `Tight Fit` / `Skip` verdict, exact recommended checking account, debt-interest opportunity cost, and 1-tap **Buy & Log** or **Skip & Save** streak tracking.
- **Encrypted Account Aggregation & CSV Import**: Local SQLCipher-encrypted Room vault for Checking, Savings, Credit Cards, and Cash, RFC-4180 CSV/TSV bank statement parser (handling UTF-8 BOM, trailing-minus, and separate Debit/Credit columns), plus `OpenBankingConnectorStub` ready for Plaid Link / SimpleFIN.
- **Budgets & Recurring Bills**: Category progress bars (`NEEDS`, `WANTS`, `SAVINGS`, `DEBT`) and bill checklists dynamically updating Safe-to-Spend.
- **Debt & Payment Tracker**: Tracks APR, balances, due dates, payment logging, and an interactive **Avalanche vs. Snowball** payoff simulator with negative-amortization detection.

## Security, Encryption & Privacy Disclosures
WhimSafe is engineered around **OWASP MASVS v2**, **NIST SP 800-57**, **PCI-DSS v4.0 data-minimization**, **GLBA Safeguards Rule**, and **GDPR/CCPA Privacy-by-Design** principles:
- **Database Encryption at Rest**: All financial tables are stored in `whimsafe_encrypted.db` encrypted via **SQLCipher for Android 4.20.0 (AES-256)**; any legacy unencrypted `whimsafe.db` is deleted on startup.
- **Hardware-Backed Key Management**: `KeystoreVault` generates a non-exportable **Android Keystore AES-256-GCM** master wrapping key (StrongBox HSM preferred, TEE fallback) to wrap a random 256-bit database key stored in `noBackupFilesDir`, zeroing plaintext key bytes in memory immediately after open.
- **Encrypted Preferences**: Sensitive settings (income, safety cushion, model paths) are encrypted via **Google Tink 1.24.0 AEAD (`AES256_GCM`)** backed by Android Keystore.
- **PII Redaction & Anonymization**: `DataAnonymizer` strips card PANs, SSNs, IBANs, account/routing numbers, emails, and phone numbers, and pseudonymizes bank/lender/account names using whole-word boundaries before any prompt enters an on-device LLM.
- **Access Control & OS Hardening**: Enforces **AndroidX Biometric 1.1.0** (`BIOMETRIC_STRONG` or device PIN) with a 60-second background auto-relock, `FLAG_SECURE` screenshot/Recents protection, `android:allowBackup="false"`, HTTPS-only `network_security_config.xml`, and R8 `android.util.Log` stripping in release builds.

> *Compliance Note:* Technical controls align with banking and government security frameworks, but formal regulatory certification (e.g., PCI-DSS RoC, SOC 2 Type II, or institution-specific pen-test sign-off) requires an independent audit of the final production deployment. See [docs/SECURITY_AND_COMPLIANCE.md](docs/SECURITY_AND_COMPLIANCE.md) for the full controls matrix.

## Local-First AI Stack
All AI inference runs locally on-device with anonymized prompts:
1. **Gemini Nano (Android AICore)** via `com.google.mlkit:genai-prompt:1.0.0-beta4`
2. **MediaPipe Tasks GenAI** via `com.google.mediapipe:tasks-genai:0.10.35` (for sideloaded Gemma `.task` weights)
3. **Local Fast Engine** (`LocalFinancialAnalyzer.kt`) — sub-10ms deterministic budget generator, statement leak/subscription detector, and finance Q&A.

## Project Structure
```text
WhimSafe/
├── .github/workflows/android-ci.yml   # GitHub Actions CI for unit tests
├── docs/
│   ├── ARCHITECTURE.md                # MVVM, encrypted Room schema, Safe-to-Spend math
│   ├── LOCAL_AI_SETUP.md              # Gemini Nano, MediaPipe .task, PII anonymization
│   └── SECURITY_AND_COMPLIANCE.md     # Full security disclosures & standards alignment
├── gradle/libs.versions.toml          # Version catalog (Compose, Room, SQLCipher, Tink, GenAI)
└── app/src/
    ├── main/java/com/whimsafe/app/
    │   ├── ai/                        # 3-tier Local AI engine
    │   ├── data/                      # Encrypted Room entities/DAOs, Tink prefs, Repo
    │   ├── domain/                    # Calculators & hardened CSV statement parser
    │   ├── security/                  # KeystoreVault, EncryptedPrefsCipher, DataAnonymizer, BiometricLockManager
    │   └── ui/                        # Compose Material 3 screens & ViewModel
    └── test/
        ├── java/com/whimsafe/app/     # 6 JUnit 4 test suites (domain, adversarial, security)
        └── resources/fixtures/        # JSON & CSV adversarial test fixtures
```

## Quick Start
1. Extract `WhimSafe-Android.zip` and open `WhimSafe/` in **Android Studio** (JDK 17, Android SDK 35).
2. Let Gradle sync and run on any Android API 26+ emulator or device.
3. Unlock with biometrics or device PIN; tap **Clear Demo Data & Start Fresh** in **Accounts** when ready to enter real balances or import bank CSVs.

## Running Unit Tests
```bash
./gradlew testDebugUnitTest
```
Includes 10 JUnit 4 test suites (including `SavingsGoalTest`) (plus `InitialSetupAndAuthTest`, `InitialSetupEdgeCasesTest`, and `FinalAlphaSweepTest`):
- `AccountEntityTest` — checking/savings/credit available-balance rules & clamping
- `WhimBalanceCalculatorTest` — waterfall math, impulse verdicts, account routing
- `DebtPayoffCalculatorTest` — Avalanche vs. Snowball amortization & interest savings
- `StatementParserAndAnalyzerTest` — CSV parsing, frivolous leak flags, AI budget strategies
- `AdversarialEdgeCaseTest` — corrupt negative inputs, negative amortization, dirty bank CSVs, zero-income & comma/ordinal Q&A edge cases
- `SecurityAndAnonymizerTest` — PAN, SSN, IBAN, account/routing number, email, phone redaction & word-boundary institution pseudonymization

## Documentation
- [Security, Encryption & Compliance Disclosures](docs/SECURITY_AND_COMPLIANCE.md)
- [Architecture Overview](docs/ARCHITECTURE.md)
- [Local AI Setup Guide](docs/LOCAL_AI_SETUP.md)
- [Contributing Guidelines](CONTRIBUTING.md)
- [Complete Feature List (`v1.2.1-alpha-kit1`)](docs/FEATURE_LIST.md)
- [What Next: Build & Physical Device Testing Guide](docs/WHAT_NEXT_ALPHA_BUILD_GUIDE.md)
- [WIP & Planned Features List](docs/WIP_FEATURES.md)
- [Version History & Bug-Fix Log](docs/VERSION_HISTORY.md)
- [Red-Team Audit Report](docs/RED_TEAM_AUDIT_REPORT.md)
- [Alpha Testing Guide](docs/ALPHA_TESTING_GUIDE.md)
- [License (MIT)](LICENSE)
