<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — Work-in-Progress (WIP) & Phase 2 Prioritization Backlog

**Owner:** Jacob Haapoja  
**Active Dev Branch:** `v2.0.0-alpha2-dev` (Updated 2026-12-05) | **Frozen Baseline:** `v1.2.1-alpha-kit1`

This document tracks all previously marked **[WIP]** features, Alpha Phase 2 (`v2.0.0-alpha2-dev`) backlog items, and Beta/Production roadmap entries—complete with **Pros** and **Cons** for prioritization.

---

## 1. Architecture-Hooked WIP Features (Deferred for Beta / Client-Server)

| Feature | Current State & Code Hook | Pros | Cons |
| :--- | :--- | :--- | :--- |
| **Direct Bank Account Sync (Plaid Link / SimpleFIN)** | Marked `[WIP — Coming Soon]` in Initial Setup Step 2; hook in `BankAggregatorConnector.kt` (`OpenBankingConnectorStub`). | Eliminates manual balance updates and CSV exports; keeps Whim Balance continuously fresh. | Requires re-enabling `INTERNET` permission, hosting a secure token-exchange backend, and per-connection API fees. |
| **Client/Server Auth (OAuth2 / OIDC / JWT)** | Local PBKDF2 + Biometric active; hooks in `AuthAndProfileApi.kt` (`AuthProvider`, `RemoteAuthProviderStub`). | Enables cross-device login and password recovery without resetting the local vault. | Introduces server infrastructure, session token lifecycle, and backend attack surface. |
| **Encrypted Multi-Device Profile & Vault Sync** | 100% local SQLCipher AES-256 vault; hook in `RemoteProfileSyncApi`. | Seamless sync across phone and tablet with end-to-end encrypted snapshots. | Requires conflict resolution for offline edits and cloud storage hosting. |
| **OCR for Scanned Image PDFs & Paper Receipts** | Text-extractable PDFs parse locally; image-only PDFs show notice in `DocumentImportParser.kt`. | Lets users snap photos of paper bills or scanned bank statements directly on-device. | Adds ML Kit Text Recognition dependency and OCR error handling on wrinkled receipts. |
| **Automated Savings Goal Transfers** | Savings Goals auto-deduct from Whim Balance (`v1.2.1-alpha-kit1`); auto-transfers await Open Banking write hooks. | Moves money automatically into HYSA sub-accounts without manual bank-app transfers. | Requires bank-level write/transfer authorization and strict fraud/confirmation controls. |

---

## 2. Alpha Phase 2 (`v2.0.0-alpha2-dev`) — Prioritization Backlog (21 Items)

### A. Quality-of-Life (QoL) & UX Enhancements
| # | Feature / Tweak | Justification | Pros | Cons |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **Quick-Amount Impulse Chips (`$10`, `$25`, `$50`, `$100`)** | Checking a quick coffee, lunch, or small impulse buy shouldn't require opening the keyboard every time. | One-tap impulse checks; faster, more tactile Home screen. | Uses a small horizontal strip; exact prices still need typing. |
| **2** | **24-Hour "Cool-Off Wishlist" Action** | Parking borderline impulse buys for 24 hours lets the urge pass without feeling restrictive. | Strong behavioral friction against frivolous spending; pure local Room storage. | Adds a third button beside *Buy & Log* / *Skip & Save* and a pending list. |
| **3** | **One-Tap "Start New Month / Reset Cycle"** | Manually unchecking bills and resetting monthly budget spend & savings-goal cycle contributions each month is tedious. | Eliminates monthly bookkeeping; prevents stale "Paid" flags from overstating Whim Balance. | Requires a confirmation dialog to prevent accidental mid-cycle resets. |
| **4** | **Top-Bar Privacy Mask (Eye Icon)** | Even with `FLAG_SECURE`, checking balances in public checkout lines exposes totals to shoulder-surfing. | Instant `$•,•••.••` privacy mask via one ViewModel toggle; fits the security-first brand. | Adds one extra top-bar icon; users might forget it's toggled on. |
| **5** | **Auto-Countdown "Days Until Payday"** | Static `daysUntilNextPayday` drifts out of date every morning unless edited manually. | Keeps Daily Whim Limit accurate automatically (weekly, biweekly, semi-monthly, monthly). | Needs an anchor payday date in settings and minor weekend/holiday handling. |
| **6** | **"Undo" Snackbar on Purchases, Debt Payments & Contributions** | Mistyping `$850` instead of `$85` or double-tapping *Pay* currently requires manual balance correction. | Forgiving UX via a lightweight 4-second rollback action. | Only covers immediate mistakes until full transaction edit/delete is added. |
| **7** | **Collapsible Balance Breakdown Waterfall** | Once trusted, scrolling past 7 waterfall rows hides *Free Cash by Account*. | Keeps Hero Whim Balance, Impulse Checker, and Free Cash above the fold. | Hides individual deductions until expanded. |
| **8** | **Tap-to-Ask Starter Chips on Local AI Tab** | Typing full prompts on mobile is slower than tapping common offline queries. | Showcases sub-10ms local AI and guides alpha testers on supported questions. | Uses a small scrollable row; less needed once users know the prompts. |

### B. Transaction Reconciliation & Smart Insights
| # | Feature / Tweak | Justification | Pros | Cons |
| :--- | :--- | :--- | :--- | :--- |
| **9** | **Whim Transaction Reconciliation & Deduplication** | Check logged whims against incoming bank records/statements so posted transactions aren't double-counted and the whim amount updates to match the exact settled amount. | Prevents duplicate deductions once bank sync or CSV/PDF imports settle. | Requires fuzzy merchant/date/amount matching window (e.g., ±3 days, ±15% tip variance). |
| **10** | **Smart Bill Auto-Matching (with Example Transaction Picker)** | Alongside the existing manual Paid toggle, automatically scan incoming transactions for matching recurring bills and mark them paid, letting users pick an example transaction to compare against. | Eliminates manual bill-checking each month while giving users transparent matching control. | Needs merchant/amount tolerance settings so variable utility bills still match cleanly. |
| **11** | **Dedicated "Leak Catcher" Tab** | Dedicated tab scanning transaction history and budgets to pinpoint where money is leaking and recommend concrete mitigation strategies. | Elevates spending-leak discovery from the Local AI screen into an always-visible coaching dashboard. | Adds a 6th navigation destination (may require grouping or moving into Budgets/AI sub-tabs). |

### C. Local AI Resilience, Tester Telemetry & Platform Hardening
| # | Feature / Tweak | Justification | Pros | Cons |
| :--- | :--- | :--- | :--- | :--- |
| **12** | **Diagnostic Unit Test & Benchmark Report Generator** | Generate a shareable test report document (platform/OS, available & used CPU/RAM resources, per-suite runtimes, and pass/fail results) for alpha testers to return alongside the feedback form. | Gives objective hardware, latency, and pass/fail telemetry across diverse Android devices with zero cloud analytics. | Requires a custom JUnit 4 RunListener / Gradle report task and strict PII-free verification. |
| **13** | **Bundled Small Finance-Specialized Local AI Model (AICore-Independent)** | Package a lightweight quantized finance-tuned model inside app-private storage (or on-demand asset pack) so every device gets offline LLM inference without requiring AICore, while keeping AICore / Gemini Nano as an optional smarter tier for complex questions. | Eliminates hardware fragmentation across Android phones while preserving zero-cloud privacy and flagship AICore quality. | Increases APK/asset-pack download size (hundreds of MB) and requires memory/thermal management on lower-RAM phones. |
| **14** | **Complexity-Aware Local AI Router** | Automatically routes simple math/affordability queries to the `<10ms` Kotlin engine, routine summaries to the bundled small finance model, and multi-goal trade-offs to AICore / Gemini Nano when available. | Maximizes speed and battery life while reserving heavier LLM inference only for questions that benefit from it. | Adds routing heuristics and prompt-classification edge cases to maintain and test. |
| **15** | **In-App "Hardware & AI Self-Test" Diagnostics Panel** | Lets alpha testers run a 1-tap check on their physical phone (StrongBox vs. TEE Keystore, available RAM, SQLCipher speed, AICore status, local LLM tokens/sec) and export a PII-free diagnostic bundle. | Captures real physical-device bottlenecks and hardware quirks that JVM unit tests on a PC cannot see. | Adds a tester-only UI screen that should stay behind a settings toggle before production. |
| **16** | **Encrypted Offline Vault Backup & Restore (`.whimsafe`)** | Because `allowBackup="false"` intentionally disables cloud/ADB backups, upgrading or wiping a phone currently loses local history. A passphrase-encrypted AES-256-GCM export enables safe offline portability. | Solves phone upgrades and data recovery with zero cloud servers or third-party storage. | If a user forgets their backup passphrase, the archive is permanently unrecoverable (requires clear warning). |
| **17** | **Local Model Manager with SHA-256 Checksums & Thermal/Battery Guard** | Manages installing/removing local `.task` weights in app-private storage, verifies SHA-256 hashes before loading, and falls back to the `<10ms` engine under low battery (`<15%`) or OS thermal throttling. | Prevents tampered weights, OOM crashes, and overheating on mid-range Android phones. | Adds model-lifecycle state management and storage-space checks. |
| **18** | **Synthetic Alpha Stress-Test Personas** | Lets testers load sandboxed demo profiles (*Paycheck-to-Paycheck*, *Predatory Debt*, *Overdrawn Checking*, *5,000-Transaction Stress Profile*) without exposing real financial data. | Makes alpha testing repeatable, fast, and safe to share screenshots/feedback from. | Must strictly isolate sandbox personas from a user's real encrypted vault. |
| **19** | **On-Device Merchant Learning Dictionary** | Small local SQLite mapping table that remembers user category/frivolous corrections (e.g., `"SQ *CORNER CAFE"` → `Dining & Coffee`), accelerating CSV/PDF imports without invoking an LLM. | Improves accuracy over time in `<1ms` per row with 100% deterministic privacy. | Needs a simple UI to view or reset learned merchant overrides if misclassified. |
| **20** | **Local PII-Scrubbed Crash & Freeze Black-Box Log** | Captures uncaught exceptions and UI freezes into a tiny rotating local file scrubbed via `DataAnonymizer.redactPii()`, letting alpha testers attach crash traces to feedback with zero cloud telemetry. | Replaces cloud crash reporters (like Crashlytics) while preserving WhimSafe's zero-`INTERNET` guarantee. | Requires careful scrubbing so exception messages never leak raw amounts or merchant names. |
| **21** | **Zero-Data Auth & Vault-Checksum Server Architecture** | Configure the future server-side application to handle only user authentication and store a cryptographic checksum hash (SHA-256 / HMAC) of the local vault for integrity/tamper verification—never storing user financial data or PII on the server. | Minimizes breach blast radius and PCI-DSS/GLBA/GDPR server compliance scope (a server compromise exposes zero financial records) while preserving local-first privacy. | Cannot provide cloud-hosted multi-device restore on its own; moving devices still relies on encrypted offline `.whimsafe` backups (#16) or direct peer-to-peer sync. |

---

## 3. Additional Beta & Production Roadmap Items

| Feature | Summary | Pros | Cons |
| :--- | :--- | :--- | :--- |
| **Home Screen Whim Balance Widget (Jetpack Glance)** | At-a-glance Safe-to-Spend tile on Android home screen with optional tap-to-reveal privacy mask. | Eliminates opening the app to check whim balance at checkout. | Requires careful privacy masking so balances aren't exposed on lock screen. |
| **Custom Categories & Split Transactions** | Split a single receipt (e.g., Target) across Groceries (`NEEDS`) and Impulse (`WANTS`). | Much more accurate budget tracking for big-box store trips. | Requires `MIGRATION_3_4` schema update and a multi-line split editor UI. |
| **Multi-Currency & International Bank CSV Presets** | Native EUR/GBP/CAD formatting and European decimal-comma CSV parsing. | Opens WhimSafe to international users and travel spending. | Requires FX conversion logic and currency-code storage per account. |
| **TLS Certificate Pinning & Independent Pen Test** | Pin backend SPKI hashes in `network_security_config.xml` when `INTERNET` permission is re-enabled. | Required for banking-grade transport security and formal PCI-DSS / SOC 2 certification. | Requires pin-rotation planning so expired certificates don't lock out older app builds. |
