<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# Local On-Device AI Setup & Privacy Guide

WhimSafe prioritizes **on-device models** combined with **pre-prompt PII anonymization** so bank statements and balances never leave your phone and responses feel instantaneous.

## 3-Tier Inference Cascade

| Priority | Engine | Dependency | Latency | Hardware Requirement |
| :--- | :--- | :--- | :--- | :--- |
| **Tier 1** | **Gemini Nano (AICore)** | `com.google.mlkit:genai-prompt:1.0.0-beta4` | ~150–400 ms | Android 14+ AICore-supported phones (e.g., Pixel 9/10/11, Galaxy S25/S26) |
| **Tier 2** | **MediaPipe Local LLM** | `com.google.mediapipe:tasks-genai:0.10.35` | ~300–900 ms | Any Android device with 6 GB+ RAM and a sideloaded `.task` model |
| **Tier 3** | **Local Fast Engine** | Pure Kotlin (`LocalFinancialAnalyzer.kt`) | **< 10 ms** | Every Android 8.0+ (API 26+) device & emulator |

## Mandatory PII Anonymization Before Inference
Before any text reaches Tier 1 (Gemini Nano) or Tier 2 (MediaPipe), `LocalAiEngine` passes the prompt through `DataAnonymizer.anonymizeForAiPrompt()`:
- Redacts credit card PANs (`[CARD_REDACTED]`), US SSNs (`[SSN_REDACTED]`), IBANs (`[IBAN_REDACTED]`), labeled account/routing numbers (`[ACCOUNT_REDACTED]`), emails (`[EMAIL_REDACTED]`), and phone numbers (`[PHONE_REDACTED]`).
- Pseudonymizes real bank, lender, bill, and account names (`Chase`, `Ally Bank`, `Sapphire Rewards`) into neutral tokens (`Entity_1`, `Entity_2`) using whole-word boundaries.
- Raw CSV imports are scrubbed with `DataAnonymizer.redactPii()` prior to statement analysis.

## Sideloading a Gemma Model for Tier 2 (Optional)
If your phone does not support Gemini Nano via AICore, push a quantized LiteRT / MediaPipe `.task` bundle (such as `gemma3-1b-it-int4.task`) over ADB:

```bash
adb shell mkdir -p /data/local/tmp/llm
adb push gemma3-1b-it-int4.task /data/local/tmp/llm/gemma3-1b-it-int4.task
```

WhimSafe checks `/data/local/tmp/llm/gemma3-1b-it-int4.task` automatically on startup and displays the active engine badge on the **Local AI** tab.
