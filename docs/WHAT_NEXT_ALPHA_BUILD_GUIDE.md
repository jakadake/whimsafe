<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# What Next — Complete Alpha Kit 1 Build, Install & Testing Guide (`v1.2.1-alpha-kit1`)

**Owner:** Jacob Haapoja  
**Baseline Release:** `v1.2.1-alpha-kit1` (Alpha Kit 1 — 2026-12-04)

This guide covers every step from downloading the Alpha Kit 1 archive to setting up your environment, compiling the Android app, installing it on a physical Android phone, and submitting alpha feedback.

---

## Step 1: Download & Extract the Alpha Test Kit
1. Download `WhimSafe-Alpha-Kit-1-v1.2.1.zip` to your computer (Windows, macOS, or Linux).
2. Extract the archive to a clean local folder (avoid cloud-synced folders like OneDrive/Dropbox during Gradle builds):
   - **macOS / Linux:** `unzip WhimSafe-Alpha-Kit-1-v1.2.1.zip -d ~/Projects/`
   - **Windows:** Right-click → **Extract All…** → e.g. `C:\Projects\WhimSafe-Alpha-Kit-1-v1.2.1\`
3. Verify the extracted folder contains `WhimSafe/` (Android Studio project), `WhimSafe-User-Manual.pdf`, `WhimSafe-Feature-List.md`, `WhimSafe-WIP-Features.md`, `WhimSafe-UI-Preview.html`, `WhimSafe-Alpha-Feedback-Form.pdf`, and `VERSION_HISTORY.md`.

---

## Step 2: Set Up Your Development Environment
1. **Install Android Studio:** Download and install **Android Studio Ladybug (2024.2)**, **Meerkat (2024.3)**, or newer from `developer.android.com/studio`.
2. **Install Required SDK Components:** Open Android Studio → **Settings / Preferences → Languages & Frameworks → Android SDK**:
   - **SDK Platforms tab:** Check **Android 15.0 ("VanillaIceCream" — API Level 35)** and click **Apply**.
   - **SDK Tools tab:** Ensure **Android SDK Build-Tools 35**, **Android SDK Platform-Tools** (includes `adb`), and **Android Emulator** (optional) are checked.
3. **Verify JDK 17:** Go to **Settings → Build, Execution, Deployment → Build Tools → Gradle** and confirm **Gradle JDK** is set to **JetBrains Runtime 17** or **Temurin JDK 17**.
4. **Open the Project:** Click **Open** in Android Studio and select the `WhimSafe/` directory inside your extracted kit. Wait for **Gradle Sync** to finish downloading dependencies from Google Maven and Maven Central.

---

## Step 3: Run All 10 Unit Test Suites
Before compiling an APK, open the **Terminal** tab inside Android Studio and run:
```bash
./gradlew testDebugUnitTest
```
*(On Windows Command Prompt/PowerShell, use `gradlew.bat testDebugUnitTest`.)*

Confirm all **10 JUnit 4 suites** pass:
`AccountEntityTest`, `WhimBalanceCalculatorTest`, `DebtPayoffCalculatorTest`, `StatementParserAndAnalyzerTest`, `AdversarialEdgeCaseTest`, `SecurityAndAnonymizerTest`, `InitialSetupAndAuthTest`, `InitialSetupEdgeCasesTest`, `FinalAlphaSweepTest`, and `SavingsGoalTest`.

---

## Step 4: Compile the Installable APK
Choose either build type depending on how you are testing:
- **Option A — Debug Alpha APK (Fastest for USB/tester sideloading):**
  ```bash
  ./gradlew assembleDebug
  ```
  Output path: `WhimSafe/app/build/outputs/apk/debug/app-debug.apk`
- **Option B — Hardened Release Alpha APK (R8 minification + `android.util.Log` stripping):**
  1. In Android Studio, select **Build → Generate Signed App Bundle or APK… → APK**.
  2. Create a new upload keystore (e.g. `whimsafe-alpha.jks` stored **outside** the repository) or select an existing one.
  3. Select the **`release`** build variant and click **Create**.
  Output path: `WhimSafe/app/release/app-release.apk`

---

## Step 5: Prepare a Physical Android Device (API 26+)
1. **Enable Screen Lock (Required):** On your Android phone, open **Settings → Security & privacy → Device unlock** and ensure a **PIN, Pattern, Password, or Biometric** is enrolled. *(WhimSafe fails closed without a device lock.)*
2. **Enable Developer Options:** Open **Settings → About phone** and tap **Build number** 7 times until *"You are now a developer!"* appears.
3. **Enable USB Debugging:** Open **Settings → System → Developer options** and toggle **USB debugging** ON.
4. **Connect via USB:** Plug your phone into your computer with a data-capable USB cable and tap **Allow** on the *"Allow USB debugging?"* RSA fingerprint prompt on your phone screen.
5. **Confirm Device Connection:** Run `adb devices` in Android Studio's terminal and confirm your phone appears as `device` (not `unauthorized`).

---

## Step 6: Install & Launch on Your Physical Device
- **Method 1 — Direct from Android Studio (Recommended for Developers):** Select your connected phone in the top device dropdown and click the green **Run (`▶`)** button.
- **Method 2 — Command Line via ADB:**
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```
  *(Replace with `app/release/app-release.apk` if installing the signed release build.)*
- **Method 3 — Direct APK Sideload (For Non-Technical Alpha Testers):**
  1. Copy the compiled `.apk` to the tester's phone (via USB, AirDrop/Quick Share, or private Drive link).
  2. Tap the `.apk` file in the phone's **Files** app.
  3. If prompted, tap **Settings → Allow from this source** (*Install unknown apps*), go back, and tap **Install**.

---

## Step 7: Alpha Testing Walkthrough & Optional Local LLM Sideload
1. **Complete Initial Setup:** On first launch, finish the 4-step wizard (Account & Profile, PDF/CSV import or manual balance, Income/Bills/Budgets, Review).
2. **Test Core Flows:** Verify Login Challenge + Biometric unlock, 60s background auto-relock, `FLAG_SECURE` screenshot block, Safe-to-Spend Waterfall, Impulse Checker (*Buy & Log* / *Skip & Save*), Savings Goals (*Contribute* / *Pause* without double-deduction), Debt Avalanche/Snowball slider, Profile edits, and Local AI Coach.
3. *(Optional) Sideload a Local MediaPipe Gemma `.task` Model:* On phones without Android AICore / Gemini Nano, copy a `.task` bundle into WhimSafe's app-private `files/models/` directory:
   ```bash
   adb shell run-as com.whimsafe.app mkdir -p files/models
   adb push gemma3-1b-it-int4.task /data/local/tmp/gemma3-1b-it-int4.task
   adb shell run-as com.whimsafe.app cp /data/local/tmp/gemma3-1b-it-int4.task files/models/gemma3-1b-it-int4.task
   adb shell rm /data/local/tmp/gemma3-1b-it-int4.task
   ```
4. **Submit Feedback:** Fill out `WhimSafe-Alpha-Feedback-Form.pdf` (or `ALPHA_FEEDBACK_FORM.md`) and return it to Jacob Haapoja. All fixes and QoL additions from Alpha Kit 1 feedback will be tracked under **Alpha Round 2 (`v2.0.0-alpha2`)**.
