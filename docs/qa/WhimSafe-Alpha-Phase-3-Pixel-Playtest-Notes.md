<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe `v3.0.0-alpha3` — Real-Device Pixel 10 Pro XL Playtest Notes & Alpha Phase 4 Queue

**Device:** Google Pixel 10 Pro XL (`mustang`, Android 16 / `API 37`, `arm64-v8a`, Tensor G5, Titan M2 StrongBox)  
**Build:** `WhimSafe-v3.0.0-alpha3-Pixel10ProXL-signed.apk` (`versionCode = 3`, installed via Wi-Fi ADB)  
**Playtest Date:** 2026-12-29  

---

## 1. Verified Working Well on Real Hardware
- **Whim Tab:** Core impulse-check flows and spacing feel natural on device.
- **Setup Wizard / Account Creation Pages:** Fit cleanly on screen with zero controls-bar overlap.
- **Hardware Security & Performance (`76ms` full self-test):** StrongBox HSM detected (`1ms`), SQLCipher AES-256 encrypted read (`1ms`, `PRAGMA secure_delete=ON`), Local Fast Engine (`1ms`), and **0 crashes / 0 ANRs** in Black-Box Crash Log across the full playtest.

---

## 2. Findings to Address in Next Dev Cycle (Alpha Phase 4)

| ID | Severity | Screen / Area | Finding | Root Cause & Planned Fix |
| :--- | :--- | :--- | :--- | :--- |
| **PT-01** | **High** | Welcome Splash (`WelcomeSplashScreen.kt`) | Bottom of Welcome Splash is cut off by the system controls/navigation bar; the **"Get Started"** button is sliced in half. | Fixed `236.dp` hero + 3 highlight cards inside a single `verticalScroll` `Column` pushes the CTA onto the nav-bar boundary (`Modifier.weight(1f)` does not compress inside `verticalScroll`). **Fix:** Pin the **"Get Started"** footer outside the scroll container with `navigationBarsPadding()` and use a responsive hero height (`heightIn(min = 150.dp, max = 200.dp)`). Audit all full-screen overlays for 3-button & gesture nav clearance. |
| **PT-02** | **Medium** | Setup Wizard Step 3 — Recurring Bills (`InitialSetupDialog.kt`, `BudgetsScreen.kt`) | Always-visible blank bill fields with a `+ Add Recurring Bill` submit button feels backwards/cluttered. | **Fix:** Show the Recurring Bills list first with a **`+ Add Bill`** trigger at the bottom of the list. Tapping **`+ Add Bill`** expands an inline collapsible dropdown card (`AnimatedVisibility`) with fields (`Name`, `Amount`, `Due Day`) + **`Submit`** / **`Cancel`** buttons; submitting appends the bill, resets draft inputs, and collapses the form back to `+ Add Bill`. Align parity in `BudgetsScreen.kt`. |
| **PT-03** | **Medium** | Privacy Eye Default (`WhimSafeViewModel.kt`, `WhimSafeNavHost.kt`) | Privacy Eye starts disabled on launch, exposing balances immediately. | **Fix:** Enable privacy mask (`isPrivacyMasked = true`) by default on app launch (and re-mask on unlock/foreground) so users must explicitly tap the eye icon to reveal numbers. Expose as a toggle in App Settings (`PT-07`). |
| **PT-04** | **Medium** | Impulse Buy Categorization (`HomeScreen.kt`, `WhimSafeViewModel.kt`, `TransactionReconciler`) | Test impulse buy silently defaulted to **"Dining & Coffee"**. | **Fix:** Leave manual/impulse purchases as **`Uncategorized`** unless the user manually selects a category (e.g., cash purchases that never appear on a statement). Keep `Uncategorized` until either a matching statement transaction validates merchant/category details during reconciliation, or the user manually categorizes it. |
| **PT-05** | **High** | Budgets Tab — Budget Generation Style (`WhimSafeNavHost.kt`, `BudgetsScreen.kt`) | Changing budget generation style breaks the **Budgets** tab and forces navigation back to the **Local AI** tab when returning to Budgets. | **Root Cause Confirmed:** `WhimSafeNavHost.kt` line 259 calls `navController.navigate(WhimTab.AI_COACH.route)` without `popUpTo`/`saveState`, pushing `AI_COACH` directly onto the `BUDGETS` back stack so Compose `restoreState = true` traps `BUDGETS` on `AI_COACH`. **Fix:** Allow switching/applying budget generation strategies inline on the **Budgets** tab (card/sheet) and ensure any cross-tab navigation uses proper bottom-bar switching so tab back stacks never cross-contaminate. |
| **PT-06** | **High** | Quick Lock Control (`WhimSafeNavHost.kt`, `ProfileScreen.kt`) | No visible **Lock Vault** button in main app chrome (currently buried inside `ProfileScreen` as `"Lock Vault & Sign Out"`). | **Fix:** Add an immediate 1-tap **Lock Vault** control in the top app bar and/or prominently inside the top-right Profile & App Settings dropdown tray (`PT-07`). |
| **PT-07** | **Medium** | App Settings Tray + Separate DB Table (`WhimSafeNavHost.kt`, `WhimSafeDatabase` Room migration `v5 → v6`) | App-level settings should live in an **App Settings tray** alongside Profile in the top-bar dropdown, stored in a **separate database table** from `user_profile`. | **Fix:** Convert the top-right Profile icon into a dropdown/tray with **Profile**, **App Settings**, and **Lock Vault**. Add a dedicated SQLCipher Room table (`app_settings`, explicit migration `v5 → v6`, mirrored in `.whimsafe` snapshot schema `v6` + `VaultMergeEngine` parity) strictly separated from `user_profile` identity PII. |
| **PT-08** | **Low** | Local AI / Self-Test AICore Diagnostics (`DeviceHealthGuard`, `LocalAiDiagnostics`) | Self-Test reported `AICore: Unavailable` on Pixel 10 Pro XL (19% battery, unplugged) without explaining why. | **Fix:** Surface exact `mlkit:genai-prompt` `FeatureStatus` (`AVAILABLE` / `DOWNLOADABLE` / `DOWNLOADING` / `UNAVAILABLE`) + low-battery note (`<20%` unplugged) in Self-Test and Local AI header. |
| **PT-09** | **High** | App-Wide UX Density, Copy Verbosity & Spacing (All 5 Tabs) | App feels clunky and visually overwhelming — verbose inline text and tightly packed tools make tabs feel busy. | **Fix (Progressive Disclosure & Breathing Room):** (1) Trim inline copy to crisp 1-line labels and tuck detailed explanations behind optional `(i)` info popovers / collapsible "Learn more" disclosures; (2) widen vertical rhythm between distinct tools (`20–24.dp` section gaps, cleaner padding, fewer competing borders/nested cards); (3) anchor each tab around 1 clear primary hero/action with secondary tools cleanly spaced or collapsed by default so every tab feels calm, airy, and fast to scan. |
| **PT-DIST-01** | **Medium** | Release Distribution (Google Play Internal Testing) | Android 16 **Advanced Protection Mode** blocks browser/Files manual APK sideloading regardless of signing certificate. | **Fix:** Add signed release **`.aab`** (`bundleRelease`) packaging for Google Play Console **Internal Testing** track so Pixel Advanced Protection users can install cleanly via Play Store while keeping Wi-Fi/USB ADB available for local dev. |

---

## 3. Live 1-Tap Hardware & AI Self-Test Telemetry (Pixel 10 Pro XL)

```markdown
# WhimSafe Hardware & AI Self-Test Bundle
- **Generated (UTC):** `2026-12-30T03:54:09.506851Z`
- **Android SDK:** `API 37` | **ABI:** `arm64-v8a`
- **Total Self-Test Time:** `76ms`

## Checks
- **[PASS] Hardware Keystore Backing** (1ms): StrongBox HSM detected (API 37)
- **[PASS] Thermal, Battery & RAM Guard** (24ms): RAM 4860/15063 MB • Battery 19% (unplugged) • Thermal Normal • Free 58114 MB
- **[PASS] SQLCipher AES-256 Read Speed** (1ms): Encrypted vault query succeeded in 1ms (PRAGMA secure_delete=ON)
- **[PASS] Local AI & Fast Engine Probe** (51ms): Active: Local Fast Engine (<10ms) | AICore: Unavailable | Local .task: Not Installed | Fast Engine: 1ms
- **[PASS] PII-Scrubbed Black-Box Log** (1ms): Clean — 0 crash or UI-freeze entries recorded

_Zero PII • Zero Financial Data • Offline Diagnostic Export_
```
