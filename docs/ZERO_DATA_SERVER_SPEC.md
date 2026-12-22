<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Zero-Data Auth & Vault-Checksum Server Specification (`#21`)

**Status:** Alpha Phase 2 Client-Side Architecture Complete (Offline Stubbed — Zero `INTERNET` Permission in Alpha Builds)  
**Owner:** Jacob Haapoja  
**Client Interfaces:**
- `app/src/main/java/com/whimsafe/app/security/VaultChecksumService.kt`
- `app/src/main/java/com/whimsafe/app/data/remote/AuthAndProfileApi.kt` (`ZeroDataAuthChecksumApi`, `ZeroDataAuthChecksumStub`)
- `app/src/main/java/com/whimsafe/app/security/VaultBackupCrypto.kt` (`.whimsafe` offline encrypted archive)

---

## 1. Core Privacy Principle: Zero Financial Data on Server

WhimSafe's optional future backend is intentionally constrained to **authentication, subscription/entitlements, and cryptographic vault integrity verification**. The server **never** receives, processes, or stores:
- Account balances, transaction rows, merchants, budgets, bills, debts, or savings goals;
- User financial notes or Local AI prompts;
- Passphrases or SQLCipher / Tink / `.whimsafe` decryption keys.

Instead, the client computes a deterministic **SHA-256 + optional HMAC-SHA256** digest (`VaultChecksumProof`) over a canonicalized `VaultSnapshot` (all tables sorted by primary key, volatile sync timestamps zeroed) and registers only that opaque 64-character hex digest.

---

## 2. Minimal Server Schema (Reference Blueprint)

| Table | Columns | PII / Financial Exposure |
| :--- | :--- | :--- |
| `auth_users` | `user_id (UUID PK)`, `email_hash (SHA-256)`, `password_verifier (Argon2id/SRP)`, `created_at`, `mfa_enabled` | Auth credentials only; zero financial data |
| `entitlements` | `user_id (FK)`, `tier (FREE\|PRO)`, `receipt_token_hash`, `expires_at` | Billing entitlement only |
| `vault_checksums` | `user_id (FK)`, `device_id_hash`, `schema_version (INT)`, `total_record_count (INT)`, `vault_sha256_hex (CHAR 64)`, `vault_hmac_hex (CHAR 64 NULL)`, `updated_at` | **Zero PII, Zero Financial Data** — cryptographic digest only |

---

## 3. Protocol Flows & Pairing with `.whimsafe` Offline Backups (`#16`)

1. **Register / Update Checksum (`registerVaultChecksum`)**:
   - Triggered locally after significant vault writes or `.whimsafe` export.
   - Client calls `VaultChecksumService.computeCanonicalProof(snapshot, deviceHmacKey)`.
   - Sends only `VaultChecksumProof` (`schemaVersion`, `totalRecordCount`, `vaultSha256Hex`, `vaultHmacSha256Hex`, `computedAtEpochMs`).
2. **Verify Device / Restore Integrity (`verifyVaultChecksum`)**:
   - When restoring a `.whimsafe` backup onto a new phone (from USB, Google Drive, or local storage), the client decrypts & validates the container locally, computes `VaultChecksumProof`, and compares against the server's registered digest using constant-time `MessageDigest.isEqual` (`VaultChecksumService.compareProofs`).
   - Returns `MATCHED`, `DRIFT_DETECTED`, `NOT_REGISTERED`, or `OFFLINE_LOCAL_ONLY`.
3. **Alpha Build Guardrail**:
   - Alpha 2 ships with `ZeroDataAuthChecksumStub` returning `OFFLINE_LOCAL_ONLY` and **zero `INTERNET` permission** in `AndroidManifest.xml`.

---

## 4. Threat Model & Compliance Scope Reduction

- **Server Breach Impact:** An attacker compromising the entire backend database obtains zero balances, zero bank names, zero transaction histories, and zero decryption keys.
- **Compliance Surface:** Because the server never touches cardholder data, bank credentials, or financial records, PCI-DSS and sensitive financial-aggregator storage scopes are eliminated from the auth/checksum backend.
- **Tamper Detection:** Any 1-cent or 1-row unauthorized modification to a restored `.whimsafe` snapshot flips `vaultSha256Hex` completely and surfaces `DRIFT_DETECTED`.
