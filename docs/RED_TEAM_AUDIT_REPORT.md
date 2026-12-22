<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Simulated Red-Team & Certification Audit Report

**Audit Date:** 2026-12-03  
**Owner:** Jacob Haapoja  
**Scope:** Full Android codebase (`app/src/main/`), Gradle configuration, AndroidManifest, cryptographic storage, local AI pipeline, and CSV importer.  
**Reference Frameworks:** OWASP MASVS v2, NIST SP 800-57, PCI-DSS v4.0 (data minimization), GLBA Safeguards Rule, GDPR Art. 25.

## Round 1 Findings & Remediation Summary

| ID | Severity | Vulnerability Identified | Remediation Applied | Round 2 Status |
| :--- | :--- | :--- | :--- | :--- |
| **VULN-01** | High | `MediaPipeLlmProvider` loaded `.task` weights from world-writable `/data/local/tmp/llm/` without canonical path containment. | Restricted model loading strictly to app-private `filesDir/models/*.task` with `canonicalPath` containment and traversal rejection. | **Closed** |
| **VULN-02** | High | `BiometricLockManager` failed open (`onSuccess()`) when no device PIN/biometric was enrolled. | Changed to fail-closed (`onNoDeviceLockEnrolled()`); `MainActivity` blocks vault access and directs the user to Android Security Settings. | **Closed** |
| **VULN-03** | Medium | `WhimSafeDatabase` lacked `PRAGMA secure_delete = ON` and used `fallbackToDestructiveMigration()`. | Added `RoomDatabase.Callback` executing `PRAGMA secure_delete = ON` on open and removed blind destructive migration. | **Closed** |
| **VULN-04** | Medium | `KeystoreVault` omitted `setUnlockedDeviceRequired(true)` and silently overwrote corrupted wrapped key files. | Enabled `setUnlockedDeviceRequired(true)` (API 28+) and added `KeystoreVaultException` to abort on corrupted key files. | **Closed** |
| **VULN-05** | Medium | Unbounded CSV file reads (`readText()`) risked OOM/DoS, and merchant fields allowed leading spreadsheet formula triggers (`=`, `+`, `@`). | Enforced 2 MB / 5,000-row caps in `StatementParser` and `AccountsScreen`, plus `sanitizeMerchant()` stripping leading formula characters and control chars. | **Closed** |
| **VULN-06** | Low | `AndroidManifest.xml` declared `INTERNET` permission despite the alpha being 100% offline local-first. | Removed `INTERNET` permission for OS-level zero-exfiltration enforcement in alpha builds. | **Closed** |

## Round 2 Re-Audit Result
All 6 Round-1 findings verified **Closed (0 High, 0 Medium, 0 Low open findings)**. Automated static checks confirmed zero hardcoded secrets, zero `android.util.Log` financial leaks, zero cleartext HTTP URLs, zero fail-open auth paths, and zero untrusted model paths.
