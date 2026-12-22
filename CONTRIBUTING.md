<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# Contributing to WhimSafe

Thanks for your interest in improving **WhimSafe**! Follow these guidelines to keep the codebase fast, private, and secure.

## Development Setup
1. Install **Android Studio Ladybug / Meerkat** or newer with **JDK 17** and Android SDK 35.
2. Open the `WhimSafe/` directory and let Gradle sync dependencies from `gradle/libs.versions.toml`.
3. Run all 6 unit test suites locally before opening a pull request:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Coding, Security & Privacy Standards
- **Encrypted Storage Only**: All financial records must be stored in the SQLCipher-encrypted Room database (`whimsafe_encrypted.db`) or Tink-encrypted DataStore (`PreferencesStore`). Never write balances or statements to plaintext files or `SharedPreferences`.
- **Zero Telemetry & Anonymized AI**: Never add cloud analytics or hardcoded API keys. Any prompt passed to an LLM must go through `DataAnonymizer.anonymizeForAiPrompt()`.
- **Integer Cents Only**: Store and compute all currency values in `Long` cents (`balanceCents`, `amountCents`) with `>= 0` clamping on deductions and APRs.
- **Test Coverage**: Any change to `domain/`, `security/`, or `ai/` must include JUnit 4 unit tests under `app/src/test/java/com/whimsafe/app/`.

## Pull Request Checklist
- [ ] `./gradlew testDebugUnitTest` passes cleanly (including `AdversarialEdgeCaseTest` and `SecurityAndAnonymizerTest`).
- [ ] No `android.util.Log` statements print financial amounts, account numbers, or PII.
- [ ] No large model weights (`.task`, `.bin`) or real bank CSV exports are committed.
