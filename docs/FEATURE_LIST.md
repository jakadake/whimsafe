<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe — Complete Feature List (`v1.2.1-alpha-kit1`)

**Owner:** Jacob Haapoja  
**Release Baseline:** `v1.2.1-alpha-kit1` (Official Alpha Kit 1 — Frozen 2026-12-04)  
**Platform:** Android 8.0+ (API 26+, Target SDK 35) • Kotlin + Jetpack Compose (Material 3) • Deep Blue, Silver & Cyan Theme

---

## 1. At-a-Glance Safe-to-Spend & Impulse Guard (Home / Whim Tab)
- **Safe-to-Spend ("Whim Balance") Hero Card:** Displays true discretionary cash remaining after all obligations, alongside a live **Daily Whim Limit** (`Safe-to-Spend ÷ Days Until Payday`) and payday countdown.
- **Transparent Balance Breakdown Waterfall:** Itemizes `Total Spendable Liquid Cash` minus `Account Minimum Reserves`, `Upcoming Unpaid Bills`, `Minimum Debt Payments`, `Remaining Needs Budgets`, `Active Savings Goal Allocations`, and `Personal Safety Cushion`.
- **Instant "Can I Afford This?" Impulse Checker:** Enter any price and optional item name for an immediate verdict (`Yes — Safe to buy`, `Tight fit — Proceed with caution`, `Split across accounts`, or `Skip for now — Over budget`), exact **recommended checking account** with un-earmarked cash, remaining Whim Balance, equivalent days of whim allowance, and annual debt-interest opportunity cost.
- **One-Tap Buy & Log / Skip & Save:** Automatically deducts logged impulse purchases from the recommended checking account and Impulse budget, or adds resisted purchases to your **Saved by Resisting Impulses** streak.
- **Free Cash by Account List:** Shows every spendable account's total balance vs. earmarked bills/reserves vs. actually free cash so you never have to check multiple bank apps.

## 2. Multi-Account Aggregation & Statement Import (Accounts Tab)
- **Unified Local Account Vault:** Tracks Checking, Savings (with opt-in/out Whim Balance toggle for protected HYSA emergency funds), Credit Cards (with credit limit tracking), and Cash.
- **Quick Add & Balance Update Dialogs:** Add accounts with protected minimum reserves and update balances in two taps.
- **Hardened CSV / TSV Bank Statement Importer:** Parses exports from Chase, Ally, Capital One, Bank of America, Amex, and Wells Fargo—handling UTF-8 BOM, RFC-4180 escaped quotes (`""`), parentheses negatives `(14.25)`, trailing-minus mainframe amounts (`45.00-`), mid-file duplicate headers, and separate `Debit`/`Credit` columns, with 2 MB / 5,000-row DoS caps and formula-injection sanitization.
- **PDF Statement & Bill Document Importer (`DocumentImportParser`):** Extracts text, transactions, bill amounts due, and due dates from text-extractable PDFs locally (5 MB cap, encrypted-PDF detection, PII scrubbed before analysis).
- **Demo Data Reset:** Pre-loaded sample dataset on first launch for instant exploration, with a one-tap **Clear Demo Data & Start Fresh** action.

## 3. Budgets, Recurring Bills & Savings Goals (Budgets Tab)
- **Category Budgets (`NEEDS`, `WANTS`, `SAVINGS`, `DEBT`):** Color-coded progress meters (Cyan / Amber / Rose); remaining `NEEDS` limits automatically protect your Whim Balance.
- **Recurring Bills Checklist:** Track due dates and monthly amounts; checking/unchecking a bill as Paid immediately recalculates Whim Balance and per-account earmarked cash.
- **Savings Goals with Auto-Deduction:** Create savings goals with target amounts and monthly allocations that automatically deduct from `safeToSpendWhimCents` (capped at remaining goal gap). Supports **Pause/Resume**, **Contribute** transfers from checking (tracking `contributedThisCycleCents` to prevent double-deduction and blocking credit-card transfers), and **Add Goal**.

## 4. Debt & Payment Tracker (Debts Tab)
- **Debt Ledger:** Tracks credit cards, auto loans, student loans, and personal loans sorted by highest APR first (balance, APR, minimum payment, due day).
- **Interactive Avalanche vs. Snowball Payoff Simulator:** Live extra monthly payment slider (`$0–$1,000`) comparing payoff months, total interest paid, and Avalanche interest savings, with early-exit **negative amortization detection** when payments don't cover monthly interest.
- **One-Tap Payment Logging:** Atomically reduces debt balance, marks the cycle minimum paid, deducts from checking, and records a transaction.

## 5. Local-First On-Device AI Coach (Local AI Tab)
- **3-Tier Local-First Inference Cascade:**
  1. **Gemini Nano (Android AICore)** via ML Kit GenAI Prompt API (`1.0.0-beta4`) — hardware-accelerated, zero API key.
  2. **MediaPipe Tasks GenAI** (`0.10.35`) — runs sideloaded `.task` weights strictly inside app-private `filesDir/models/`.
  3. **Local Fast Engine (`<10ms`)** — deterministic Kotlin analyzer that works offline on every Android 8.0+ phone.
- **AI Budget Generator:** Generates cent-accurate category limits across 3 strategies (*Balanced 50/30/20*, *Debt Crusher*, *Guilt-Free Whim*) with one-tap **Apply to My Budgets** (handles `$0` income safely without fabricating phantom limits).
- **Bank Statement Analyzer:** Audits CSV rows locally to highlight top spending leaks, recurring subscriptions, frivolous spending %, and 20% cut savings.
- **Local Finance Q&A:** Answers natural-language affordability, leak, and debt questions grounded in live Room balances (parses `$1,250.50` comma amounts while ignoring ordinals/quantities).

## 6. Onboarding, User Profile & Authentication
- **4-Step First-Launch Initial Setup Dialog:** Walks new users through Account & Profile creation, WIP Direct Bank Sync notice + PDF/CSV import, Monthly Income/Bills/Budgets, and Encrypted Vault review.
- **User Profile Management (`ProfileScreen`):** Edit Full Name, Date of Birth (`YYYY-MM-DD` with leap-year/age validation), Payment Address, and app-private Profile Photo (`filesDir/profile/avatar.jpg`, 2 MB cap), reachable from the top-bar Profile icon.
- **Login Challenge & Client/Server-Ready Interfaces:** Salted **PBKDF2-HMAC-SHA256** (210,000 iterations, 16-byte salt, constant-time verification), 5-attempt lockout (60s cooldown), and fail-closed **AndroidX Biometric 1.1.0** quick unlock with 60-second background auto-relock—all behind `AuthProvider` and `RemoteProfileSyncApi` interfaces ready for future server migration.

## 7. Security, Encryption & Quality Assurance
- **SQLCipher 4.20.0 AES-256** encrypted Room database (`whimsafe_encrypted.db`, `PRAGMA secure_delete = ON`, explicit `MIGRATION_1_2` and `MIGRATION_2_3`, legacy DB cleanup).
- **Android Keystore** AES-256-GCM master key wrapping (StrongBox HSM preferred, TEE fallback, `setUnlockedDeviceRequired(true)`, heap key zeroing) + **Google Tink 1.24.0 AEAD** encrypted DataStore preferences.
- **`DataAnonymizer` PII Scrubbing:** Redacts card PANs, SSNs, IBANs, DOBs, labeled account/routing numbers, emails, and phones, and pseudonymizes bank/lender names with whole-word boundaries before any LLM prompt.
- **OS-Level Hardening:** Zero `INTERNET` permission in Alpha Kit 1, `FLAG_SECURE` anti-screenshot/Recents protection, `android:allowBackup="false"`, wildcard backup exclusions, HTTPS-only `network_security_config.xml`, and R8 `android.util.Log` stripping.
- **10 JUnit 4 Unit Test Suites & Interactive UI Simulator:** Full coverage across domain calculators, adversarial CSV/finance edge cases, security/PII redaction, setup/auth, savings goals, and an interactive Deep Blue/Silver/Cyan HTML simulator (`WhimSafe-UI-Preview.html`).
