<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Architecture & "Why" Decision Log

> Canonical living architecture document maintained at repository root: [../ARCHITECTURE.md](../ARCHITECTURE.md).  
> Keep this summary synchronized with root `ARCHITECTURE.md` at each milestone close.

WhimSafe follows an offline-first, encrypted **MVVM + Unidirectional Data Flow (UDF)** architecture built with Kotlin, Jetpack Compose Material 3, Room 2.8.5 + SQLCipher 4.20.0 AES-256 (`whimsafe_encrypted.db`, schema v4), Google Tink 1.24.0 AEAD DataStore, and hardware-backed Android Keystore.

## Milestone 1 & 2 Additions (v2.0.0-alpha2-dev)
- **Room `v3 -> v4` (`MIGRATION_3_4`)**: Adds `cool_off_items` (`CoolOffItemEntity`, `CoolOffItemDao`) for the 24-Hour Cool-Off Wishlist (`#2`).
- **Room `v4 -> v5` (`MIGRATION_4_5`)**: Extends `transactions` (reconciliation/dedup `#9`), extends `recurring_bills` (smart bill auto-matching `#10`), and adds `merchant_rules` (`MerchantRuleEntity`, unique `normalizedPattern` index, `#19`).
- **Tink Prefs Codec (`UserFinanceSettingsCodec`)**: Backward-compatible v1 (5-field) -> v2 (9-field) serialization for Auto-Countdown Payday (`#5`) and persisted Collapsible Waterfall (`#7`, collapsed by default).
- **Pure-Kotlin Domain Engines**: M1 (`PaydayCountdownCalculator`, `CycleResetEngine`, `CoolOffPolicy`, `UndoTicketManager`, `AiStarterPrompts`) + M2 (`MerchantDictionaryEngine`, `TransactionReconciler`, `BillAutoMatcher`, `LeakCatcherEngine`).
- **Modular Visual Boundary**: `WhimSafeVisualTokens.kt` (`LocalPrivacyMasked`, 22 `WhimSafeIcons`, `WhimSafeVisualTokens`) mapped 1:1 to [../ART_ASSET_MANIFEST.md](../ART_ASSET_MANIFEST.md).
