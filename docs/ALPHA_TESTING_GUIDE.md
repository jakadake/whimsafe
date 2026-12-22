<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Alpha Testing Guide

**Version:** 1.2.1-alpha-kit1  
**Owner:** Jacob Haapoja  
**Date:** 2026-12-03

## Pre-Flight Checklist for Alpha Testers
1. **Device Lock Required:** Ensure your Android device/emulator (API 26+) has a screen PIN, pattern, or biometric enrolled (WhimSafe fails closed without a lock screen).
2. **Build & Test:** Open `WhimSafe/` in Android Studio (JDK 17, Android SDK 35) and run `./gradlew testDebugUnitTest` to verify all 10 JUnit 4 suites pass.
3. **Offline Guarantee:** The alpha APK intentionally omits `android.permission.INTERNET` so no financial data can leave the device.

## Alpha Verification Scenarios
- **Vault Lock & Relock:** Background WhimSafe for 60+ seconds, return to the app, and confirm Biometric/PIN prompt re-triggers; verify Recents switcher shows a blank/protected frame (`FLAG_SECURE`).
- **Impulse Buy Flow:** Test a safe purchase (`$85`), tight fit (`$950`), and over-budget item (`$1,500`) on the **Whim** tab; test both **Buy & Log** and **Skip & Save**.
- **CSV Import:** Import a bank CSV on **Accounts** (including quoted descriptions or separate Debit/Credit columns) and confirm zero crashes and accurate categorization.
- **Local AI Coach:** Generate budgets across all 3 strategies and test Q&A prompts with comma-formatted prices (e.g., `"Can I afford a 2nd jacket for $1,250.50?"`).
