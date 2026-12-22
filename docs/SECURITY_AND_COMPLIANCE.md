<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Security, Encryption & Regulatory Alignment

WhimSafe is engineered with defense-in-depth controls aligned with financial-grade mobile security standards (**OWASP MASVS v2**, **NIST SP 800-57**, **PCI-DSS v4.0 data-minimization**, **GLBA Safeguards Rule**, and **GDPR/CCPA**).

> **Compliance Notice:** Implementing technical security controls aligns the codebase with banking and government security frameworks, but formal regulatory certification (such as PCI-DSS RoC, SOC 2 Type II, or institution-specific penetration sign-off) requires an independent audit of the full production build and any connected backend services.

## Security Controls Matrix

| Control Area | Implementation in WhimSafe | Standard Alignment |
| :--- | :--- | :--- |
| **Database Encryption at Rest** | Full SQLite database encrypted with **SQLCipher 4.20.0 (AES-256-CBC + HMAC-SHA512)** via `WhimSafeDatabase.kt`. | OWASP MASVS-STORAGE-1, GLBA, PCI-DSS Req 3.5 |
| **Hardware-Backed Key Management** | Non-exportable **AES-256-GCM** master wrapping key in **Android Keystore** (StrongBox HSM preferred, TEE fallback) wraps a random 256-bit DB key in `noBackupFilesDir`; heap bytes zeroed after open (`KeystoreVault.kt`). | OWASP MASVS-CRYPTO-1/2, NIST SP 800-57 |
| **Encrypted Preferences** | Jetpack DataStore settings encrypted via **Google Tink AEAD (`AES256_GCM`)** (`EncryptedPrefsCipher.kt`, `PreferencesStore.kt`). | OWASP MASVS-STORAGE-1 |
| **Local-First & AI Anonymization** | All AI runs on-device (Gemini Nano / MediaPipe / Kotlin Fast Engine). `DataAnonymizer.kt` strips card PANs, SSNs, account/routing numbers, emails, phone numbers, and pseudonymizes bank/account names before any LLM prompt. | GDPR Art. 25 (Privacy by Design), PCI-DSS Req 3.3 |
| **Access Control & Session Lock** | **BiometricPrompt** (`BIOMETRIC_STRONG` or `DEVICE_CREDENTIAL`) on launch + automatic 60-second background relock (`BiometricLockManager.kt`, `MainActivity.kt`). | OWASP MASVS-AUTH-2, FFIEC Auth Guidance |
| **Screen & Backup Hardening** | `WindowManager.LayoutParams.FLAG_SECURE` blocks screenshots/screen recording/Recents thumbnails; `android:allowBackup="false"` disables ADB & cloud backups. | OWASP MASVS-STORAGE-2, MASVS-PLATFORM |
| **Transport & Release Hardening** | `network_security_config.xml` enforces HTTPS/TLS only (zero cleartext, zero user CAs); R8 minification & `Log.*` stripping enabled in release builds. | OWASP MASVS-NETWORK-1, MASVS-RESILIENCE |

## Alpha Red-Team Hardening Additions
- **OS-Level Zero-Exfiltration:** `android.permission.INTERNET` is removed from the alpha `AndroidManifest.xml`.
- **Fail-Closed Biometrics:** Devices without a PIN/biometric screen lock are blocked from opening the vault until a lock is enrolled.
- **SQLite Slack-Space Zeroing:** `PRAGMA secure_delete = ON` runs on every database open.
- **App-Private AI Models:** MediaPipe `.task` weights are restricted to `filesDir/models/` via canonical path validation.
- **Bounded & Sanitized CSV Parsing:** 2 MB / 5,000-row import caps and formula-injection sanitization protect against malformed statements.
- Full audit log: [RED_TEAM_AUDIT_REPORT.md](RED_TEAM_AUDIT_REPORT.md).
