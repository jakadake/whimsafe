<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — iOS Cross-Platform Roadmap & Architecture Spec

**Baseline:** Android Alpha Phase 3 (`v3.0.0-alpha3`, `versionCode = 3`, commit `633f4a7`)  
**Confirmed Architecture:** **Kotlin Multiplatform Shared Core (`:shared`) + Native SwiftUI iOS Shell (`iosApp/`)**  
**Owner:** Jacob Haapoja  
**Active Branch:** `ios-phase-0`

---

## 1. Architectural Decision & Rationale

WhimSafe's Android codebase (`v3.0.0-alpha3`) already isolates **25+ pure-Kotlin / JVM domain, backup, merge, anonymizer, and deterministic AI engines** behind thin seams. Sharing these engines via a zero-UI, zero-network `:shared` Kotlin Multiplatform module exported as `WhimSafeCore.xcframework` gives us:

- **100% Mathematical & Wire-Format Parity:** `WhimBalanceCalculator`, `DebtPayoffCalculator`, `VaultMergeEngine`, `VaultSnapshotCodec`, `DataAnonymizer`, `LeakCatcherEngine`, `BillAutoMatcher`, `TransactionReconciler`, and `LocalFinancialAnalyzer` have a **single source of truth**.
- **Native iOS UX & Hardware Security:** The iOS UI is built in **100% native SwiftUI**, backed by Apple **Secure Enclave / Keychain**, **LocalAuthentication (Face ID / Touch ID)**, **SQLCipher AES-256**, and **CryptoKit / CommonCrypto** — never compromising native iOS feel or App Store security expectations.
- **Cross-Device `.whimsafe` Vault Portability:** An encrypted `.whimsafe` (`WHMSF01`) backup exported from Android can be restored or intelligently merged directly into iOS (and vice versa) with bit-for-bit identical PBKDF2-HMAC-SHA256 + AES-256-GCM + GZIP + SHA-256 verification.
- **Joinery Method Alignment:** Thin `expect`/`actual` seams (`PlatformCrypto`, clock/date helpers) and pure-Kotlin domain DTOs keep `:shared` zero-lock-in and testable on Windows/Linux (`:shared:jvmTest`) and macOS (`:shared:iosSimulatorArm64Test`).

---

## 2. Phased Delivery Roadmap (`iOS-0` → `iOS-5`)

| Phase | Status | Goal | Key Deliverables | Host / Verification |
| :--- | :---: | :--- | :--- | :--- |
| **Phase iOS-0** | **DONE** (`de24688`) | **Foundation, Audit & `:shared` Scaffold** | Branch `ios-phase-0`, this Roadmap & Portability Matrix, `:shared` KMP Gradle module (`jvm` + `iosArm64` + `iosSimulatorArm64` XCFramework), `PlatformCrypto` `expect`/`actual` seam, Golden Cross-Platform Test Vectors (`whim_balance`, `vault_crypto`, `anonymizer`), macOS CI workflow `.github/workflows/kmp-ios-ci.yml`. | Windows (`:shared:jvmTest` + `:app:testDebugUnitTest` + `:app:lintDebug`) |
| **Phase iOS-1** | **DONE** (`b9a1741`–`475eb42`) | **Pure-Kotlin Models & Core Engine Extraction** | Extracted pure-Kotlin DTOs (`com.whimsafe.shared.model.*`) decoupled from Room `@Entity`; migrated `DataAnonymizer`, `WhimBalanceCalculator`, `DebtPayoffCalculator`, `CoolOffPolicy`, `MerchantDictionaryEngine`, `CycleResetEngine`, `BillAutoMatcher`, `LeakCatcherEngine`, `AiRiskProfile`, `DeviceHealthGuard`, `AiQueryRouter`, `AiStarterPrompts`, `LocalModelCatalog`, `UserFinanceSettingsCodec`, `VaultSnapshotCodec`, and `LocalFinancialAnalyzer` into `:shared:commonMain` with thin `:app` adapters. | Windows (`4/4` `:shared` suites, `31/31` `:app` suites, `0` lint errors) |
| **Phase iOS-2** | **DONE** (`158b633`–`c5f65a7`) | **Cross-Platform Crypto, Dates & iOS Bridge Seam** | Pure-Kotlin `IsoDate` (Howard Hinnant O(1) civil ↔ epoch-day), migrated `VaultBackupCrypto` (`WHMSF01` + `@Throws`), `VaultChecksumService`, `PaydayCountdownCalculator`, `TransactionReconciler`, `StatementParser`, `VaultMergeEngine`, and `LocalFinancialAnalyzer.analyzeStatementText`; added Swift `PlatformCryptoDelegate` + `ApplePlatformCryptoBridge.swift` (`CryptoKit`, `CommonCrypto`, `SecRandomCopyBytes`, bounded `zlib` GZIP). | Windows (`6/6` `:shared` suites / `24` tests, `31/31` `:app` suites / `151` tests) |
| **Phase iOS-3** | **DONE** (`339a57d`) | **Native SwiftUI Core Screens & Security Shell** | `iosApp/` XcodeGen project (`project.yml`, `Info.plist`) linking `WhimSafeCore.xcframework`: Deep Blue / Brushed Silver / Electric Cyan theme, `KeychainVault` (`WhenUnlockedThisDeviceOnly`), fail-closed `BiometricLockManager` (60s auto-lock), `AppPrivacyOverlay`, Welcome Splash, 5 core tabs (`Whim`, `Accounts`, `Budgets | Leaks`, `Debts`, `Local AI`), and `kmp-ios-ci.yml` zero-network audit + `xcodebuild` Simulator job. | Windows static audit (`ZERO_NETWORK_IOS=VERIFIED`); macOS CI ready |
| **Phase iOS-4** | **DONE** (`1f21fa7`) | **Encrypted Storage, `.whimsafe` Merge & CSV UI** | `KotlinInteropHelpers.swift`, `EncryptedVaultStore.swift` (AES-256-GCM + `.completeFileProtection` + `isExcludedFromBackup = true`), `VaultProfileSheet.swift` (Zero-Data SHA-256 Checksum, `.whimsafe` export/import + Intelligent Merge preview, Monthly Cycle Reset preview, CSV Import & Reconciliation preview). | Windows static audit + Gradle gate |
| **Phase iOS-5** | **DONE (Windows)** | **Readiness Pack, Security Audit & TestFlight Handoff** | `docs/qa/WhimSafe-iOS-Readiness-Report.md` (iOS Security & Privacy Red-Team Checklist, Android ↔ iOS `.whimsafe` round-trip E2E protocol, Joinery handoff footer), refreshed PII-free benchmark report, synced `ARCHITECTURE.md`. Next Mac-hosted step: run `kmp-ios-ci.yml` `macos-15` job and archive to TestFlight. | Windows full verification; macOS CI / TestFlight pending |

---

## 3. Codebase Portability Audit (`v3.0.0-alpha3`)

### Tier A — Pure Kotlin Ready (Zero `android.*`, Zero `java.*`)
> Only requires decoupling from Room `@Entity` annotations into `:shared` domain DTOs (Phase iOS-1).

- `domain/WhimBalanceCalculator.kt`
- `domain/DebtPayoffCalculator.kt`
- `domain/BillAutoMatcher.kt`
- `domain/CoolOffPolicy.kt`
- `domain/CycleResetEngine.kt`
- `domain/LeakCatcherEngine.kt`
- `domain/MerchantDictionaryEngine.kt`
- `domain/SyntheticPersonaFactory.kt`
- `data/backup/VaultSnapshotCodec.kt`
- `data/repository/UndoContracts.kt`
- `data/remote/AuthAndProfileApi.kt` *(interfaces & DTOs)*
- `data/remote/BankAggregatorConnector.kt` *(interfaces & DTOs)*
- `security/DataAnonymizer.kt`
- `ai/AiQueryRouter.kt`, `ai/AiRiskProfile.kt`, `ai/AiStarterPrompts.kt`, `ai/DeviceHealthGuard.kt`, `ai/LocalFinancialAnalyzer.kt`, `ai/LocalModelCatalog.kt`
- `diagnostics/BenchmarkReportFormatter.kt`

### Tier B — Pure JVM Engines (Zero `android.*`, Small `java.*` Seam)
> Portable to `commonMain` via thin `expect`/`actual` `PlatformCrypto` + `IsoDate` / `kotlinx-datetime` (Phase iOS-1/2).

| File | Current JVM Import(s) | KMP Replacement Seam |
| :--- | :--- | :--- |
| `domain/PaydayCountdownCalculator.kt` | `java.time.LocalDate`, `YearMonth`, `DayOfWeek` | Pure-Kotlin `IsoDate` or `kotlinx-datetime` |
| `domain/RegionalComplianceEngine.kt` | `java.time.LocalDate`, `java.util.Locale` | `IsoDate` + `expect fun currentRegionCode(): String` |
| `domain/InitialSetupStateMachine.kt` | `java.time.LocalDate` | `IsoDate` |
| `domain/StatementParser.kt` | `java.time.LocalDate`, `DateTimeFormatter` | `IsoDate` parser |
| `domain/DocumentImportParser.kt` | `java.util.zip.Inflater` | `PlatformCrypto.inflateZlib(...)` |
| `domain/SamplePdfStatementGenerator.kt` | `java.security.SecureRandom`, `java.time.LocalDate` | `PlatformCrypto.randomBytes(...)` + `IsoDate` |
| `domain/TransactionReconciler.kt` | `java.security.MessageDigest`, `java.time.Instant` | `PlatformCrypto.sha256(...)` + epoch-day math |
| `domain/VaultMergeEngine.kt` | `java.time.Instant`, `java.util.Locale` | Epoch-ms + Kotlin `lowercase()` |
| `security/VaultBackupCrypto.kt` | `javax.crypto.*`, `java.util.zip.GZIP*`, `SecureRandom` | `PlatformCrypto` (`PBKDF2`, `AES-GCM`, `GZIP`, `SHA-256`) |
| `security/VaultChecksumService.kt` | `java.security.MessageDigest`, `javax.crypto.Mac` | `PlatformCrypto.sha256(...)` / `hmacSha256(...)` |

### Tier C — Platform-Native Shells (Android stays in `:app`, iOS built natively in `iosApp/`)

| Subsystem | Android (`:app`) | iOS (`iosApp/` + `iosMain`) |
| :--- | :--- | :--- |
| **UI & Navigation** | Jetpack Compose Material 3 (`ui/*`) | Native SwiftUI (`NavigationStack`, `TabView`) |
| **Hardware Key Vault** | `KeystoreVault.kt` (StrongBox / TEE AES-256-GCM) | `KeychainVault.swift` (Secure Enclave + `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`) |
| **Encrypted Database** | Room 2.8.5 + SQLCipher 4.20.0 (`v5`, `PRAGMA secure_delete = ON`) | SQLCipher iOS (matching v5 schema + `PRAGMA secure_delete = ON`) |
| **Encrypted Prefs** | Google Tink 1.24.0 AEAD + DataStore | Keychain / AES-GCM encrypted local settings store (v3 codec from `:shared`) |
| **Biometric Lock** | AndroidX Biometric 1.1.0 (fail-closed) | `LocalAuthentication` (`LAPolicy.deviceOwnerAuthentication`, fail-closed) |
| **Screen Privacy** | `WindowManager.LayoutParams.FLAG_SECURE` | `scenePhase != .active` privacy blur overlay + sensitive text field masking |
| **On-Device LLM** | ML Kit Gemini Nano + MediaPipe Tasks GenAI | Apple Foundation Models / CoreML + MediaPipe GenAI iOS + `:shared` Fast Engine |
| **Network Isolation** | `tools:node="remove"` stripping `INTERNET` | Zero network usage, no `URLSession` calls, strict ATS, static binary audit |

---

## 4. iOS Security & Privacy Parity Non-Negotiables

1. **Zero Network Exfiltration (Alpha/Local-First):** Zero outbound network code in `:shared` or `iosApp/`. CI checks forbid `URLSession`, `NSURLConnection`, and `NWConnection` in tracked iOS sources until explicit opt-in Phase 5+ server sync.
2. **Fail-Closed Auth & Hardware Backing:** Master SQLCipher passphrase wrapped in Keychain with `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` (never synced to iCloud Keychain or iTunes/iCloud backups; `NSURLIsExcludedFromBackupKey = true` on vault files).
3. **Wire-Format Interoperability (`WHMSF01`):** `.whimsafe` container framing (`"WHMSF01"` magic + `0x01` version + 16B salt + 12B IV + AES-256-GCM with header AAD over `GZIP(sha256Hex + "\n" + canonicalJson)`, 210,000 PBKDF2-HMAC-SHA256 iterations) is locked by `docs/ios/golden-vectors/vault_crypto_vectors.json`.
4. **PII-Free Diagnostics & AI Prompts:** Every prompt and crash log passes through `:shared` `DataAnonymizer` before reaching any model or diagnostic viewer.
