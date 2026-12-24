<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — iOS Cross-Platform Readiness & Security Audit Report

**Branch:** `ios-phase-0` (branched from Android Alpha Phase 3 `v3.0.0-alpha3` @ `633f4a7`)  
**Architecture:** Kotlin Multiplatform Shared Core (`:shared` → `WhimSafeCore.xcframework`) + Native SwiftUI Shell (`iosApp/`)  
**Owner:** Jacob Haapoja  
**Audit Date:** 2026-12-24  

---

## 1. Shared Core Inventory (`:shared/src/commonMain`)

Seventeen domain, security, backup/merge, and deterministic AI engines now live in `:shared` as the single source of truth for both Android (`:app` via thin adapters) and iOS (`iosApp/` via `WhimSafeCore.xcframework`):

| Category | Shared Module (`com.whimsafe.shared.*`) | Platform Seam |
| :--- | :--- | :--- |
| **Core Models & Info** | `WhimSafeSharedInfo`, `model/SharedModels` | Pure Kotlin |
| **Calendar** | `time/IsoDate` (Howard Hinnant O(1) civil ↔ epoch-day) | Pure Kotlin |
| **Cryptography Seam** | `crypto/PlatformCrypto` | `jvmMain` JCA / `iosMain` `PlatformCryptoDelegate` (`ApplePlatformCryptoBridge.swift`) |
| **Domain Engines** | `WhimBalanceCalculator`, `DebtPayoffCalculator`, `CoolOffPolicy`, `MerchantDictionaryEngine`, `CycleResetEngine`, `BillAutoMatcher`, `LeakCatcherEngine`, `PaydayCountdownCalculator`, `TransactionReconciler`, `StatementParser`, `VaultMergeEngine` | Pure Kotlin + `IsoDate` + `PlatformCrypto` |
| **Security & Codecs** | `DataAnonymizer`, `UserFinanceSettingsCodec`, `VaultSnapshotCodec`, `VaultBackupCrypto` (`WHMSF01`, `@Throws`), `VaultChecksumService` | Pure Kotlin + `PlatformCrypto` |
| **Local AI Policy** | `AiRiskProfile`, `DeviceHealthGuard`, `AiQueryRouter`, `AiStarterPrompts`, `LocalModelCatalog`, `LocalFinancialAnalyzer` | Pure Kotlin |

---

## 2. iOS Security & Privacy Red-Team Checklist (Parity vs. Android `v3.0.0-alpha3`)

| Control | Android (`:app`) | iOS (`iosApp/`) | Status |
| :--- | :--- | :--- | :---: |
| **Zero Network Access** | `tools:node="remove"` stripping `INTERNET` / `ACCESS_NETWORK_STATE` | Zero `URLSession` / `NSURLConnection` / `NWConnection` in `iosApp/Sources/`; no `NSAllowsArbitraryLoads` in `Info.plist` | **PASS (Static Audit)** |
| **Hardware Key Management** | `KeystoreVault` (StrongBox / TEE AES-256-GCM) | `KeychainVault.swift` (`kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, `kSecAttrSynchronizable = false`, buffer zeroing) | **CODE COMPLETE** |
| **Encrypted Local Vault** | Room 2.8.5 + SQLCipher 4.20.0 (`PRAGMA secure_delete = ON`) | `EncryptedVaultStore.swift` (AES-256-GCM via `CryptoKit`, `.completeFileProtection`, `isExcludedFromBackup = true`, plaintext zeroing) | **CODE COMPLETE** |
| **Fail-Closed Auth** | AndroidX Biometric 1.1.0 + 60s auto-lock | `BiometricLockManager.swift` (`LAContext.canEvaluatePolicy(.deviceOwnerAuthentication)`, blocks unlock without passcode, 60s background auto-lock) | **CODE COMPLETE** |
| **Screen & Currency Privacy** | `FLAG_SECURE` + fixed-width `$•,•••.••` mask | `AppPrivacyOverlay.swift` (Deep Blue shield on `scenePhase != .active`) + `WhimSafeCurrency.format(..., masked:)` | **CODE COMPLETE** |
| **Backup Wire Interop** | `WHMSF01` (210k PBKDF2-HMAC-SHA256 + AES-256-GCM + AAD + GZIP + inner SHA-256) | Same `:shared` `VaultBackupCrypto` backed by `ApplePlatformCryptoBridge.swift` (`CryptoKit`, `CommonCrypto`, `SecRandomCopyBytes`, bounded `zlib`) | **JVM VERIFIED / READY FOR MACOS CI** |
| **Cross-Device Merge & Proofs** | `VaultMergeEngine` + `VaultChecksumService` | Same `:shared` engines surfaced in `VaultProfileSheet.swift` (`fileExporter` / `fileImporter`) | **JVM VERIFIED / READY FOR MACOS CI** |
| **PII Anonymization** | `DataAnonymizer` (word-boundary pseudonymization) | Same `:shared` `DataAnonymizer` | **JVM VERIFIED** |

---

## 3. Verification Matrix

### Verified on Windows Host
- **Zero-Network Static Audit (`iosApp/Sources/` & `Info.plist`):** `ZERO_NETWORK_IOS=VERIFIED` (0 hits for `URLSession`, `NSURLConnection`, `NWConnection`; 0 hits for `NSAllowsArbitraryLoads`).
- **`:shared:jvmTest`:** `6 / 6` suites, `24 / 24` tests passing (`0` failures, `0` errors).
- **`:app:testDebugUnitTest`:** `31 / 31` suites, `151 / 151` tests passing (`0` failures, `0` errors).
- **`:app:lintDebug`:** `0` errors.
- **PII-Free Diagnostic Report:** Refreshed via `:app:generateDiagnosticTestReport` at `docs/qa/WhimSafe-Diagnostic-Benchmark-Report.md`.

### Ready for macOS GitHub Actions CI & TestFlight Physical-Device E2E
> **Explicit Host Note:** Xcode and iOS Simulator are unavailable on this Windows host. All macOS compilation and physical-iPhone steps below are **NOT RUN ON WINDOWS HOST** and execute via `.github/workflows/kmp-ios-ci.yml` (`macos-15`) and a Mac with Xcode for TestFlight.

1. **GitHub Actions `macos-15` Job (`kmp-ios-ci.yml`):**
   - Assemble `:shared:assembleWhimSafeCoreDebugXCFramework`
   - Generate Xcode project (`brew install xcodegen && cd iosApp && xcodegen generate`)
   - Compile `xcodebuild -project WhimSafe.xcodeproj -scheme WhimSafe -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build`
2. **Android ↔ iOS `.whimsafe` Round-Trip E2E Checklist (Physical Pixel + iPhone):**
   - Export `.whimsafe` from Android `v3.0.0-alpha3` with a 12+ character passphrase.
   - Open on iOS `Vault & Profile` → `Choose .whimsafe File` → decrypt → verify **Zero-Data SHA-256** matches Android byte-for-byte.
   - Edit an account balance & add a new transaction on iOS; re-export `.whimsafe`.
   - Restore onto Android using **Intelligent Merge** (`Keep Current / Newer`); verify zero duplicates, intact foreign keys, and idempotent second merge (`+0 new`).
   - Verify Face ID / Passcode fail-closed lock, 60s background auto-lock, and App Switcher privacy shield.
   - Sign and upload archive to **TestFlight** (`com.whimsafe.app`, `3.0.0 (3)`).

---

<!-- Assembled with The Joinery Method (v1.0.1) -->
- **Autonomy Mode(s):** `L2: Modular`
- **Code Joinery (Human-Authored Core):** `WhimSafe` domain, security, and merge invariants (`ARCHITECTURE.md`)
- **AI-Printed Parts:** `:shared` KMP extraction, thin `:app` adapters, `iosApp/` SwiftUI shell & `ApplePlatformCryptoBridge.swift`, `kmp-ios-ci.yml`
- **Fit-Check Command:** `.\gradlew.bat :shared:jvmTest :app:testDebugUnitTest :app:generateDiagnosticTestReport :app:lintDebug --stacktrace` (`PASS in 11s; macOS xcodebuild NOT RUN BY AGENT`)
- **Break/Fix Lab Status:** `PASS (static zero-network audit & Gradle suites green; macOS xcodebuild / physical iPhone E2E pending macOS CI & TestFlight)`
