<!-- Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved. -->
# WhimSafe Art & UI Asset Manifest (Human Paint-Over Registry)

**Owner:** Jacob Haapoja  
**Code Boundary:** `app/src/main/java/com/whimsafe/app/ui/components/WhimSafeVisualTokens.kt`  
**Theme Palette:** Deep Blue (`#0B1D3A`), Brushed Silver (`#CBD5E1`), Electric Cyan (`#22D3EE`)

> Every placeholder icon, badge, and visual token below is isolated inside `WhimSafeIcons` / `WhimSafeVisualTokens`. Human artists can deliver drop-in Android Vector Drawables (`res/drawable/ic_whimsafe_*.xml`) and swap them in that single file with zero screen logic changes.

---

## 1. Semantic Icon Registry (`WhimSafeIcons`)

| Asset ID (`WhimSafeIcons.*`) | Current Placeholder | Target Spec (dp / Format) | Surface & Contrast Target | Art-Direction Prompt for Human Artist |
| :--- | :--- | :--- | :--- | :--- |
| `TabWhim` | `Icons.Default.Home` | `24x24dp` Vector XML (2dp stroke) | NavBar (`#0B1D3A` / `#22D3EE` active) | Minimal geometric shield-home silhouette with subtle cyan inner notch conveying safe spending. |
| `TabAccounts` | `Icons.Default.AccountBalance` | `24x24dp` Vector XML (2dp stroke) | NavBar (`#0B1D3A` / `#22D3EE` active) | Clean modern bank vault pillar icon in brushed silver stroke, cyan highlight when active. |
| `TabBudgets` | `Icons.Default.PieChart` | `24x24dp` Vector XML (2dp stroke) | NavBar (`#0B1D3A` / `#22D3EE` active) | Precision segmented ring gauge icon representing protected needs vs. wants buckets. |
| `TabDebts` | `Icons.Default.CreditCard` | `24x24dp` Vector XML (2dp stroke) | NavBar (`#0B1D3A` / `#22D3EE` active) | Crisp card silhouette with downward payoff chevron accent. |
| `TabLocalAi` | `Icons.Default.AutoAwesome` | `24x24dp` Vector XML (2dp stroke) | NavBar (`#0B1D3A` / `#22D3EE` active) | Local-chip sparkle motif (on-device silicon node + star) signaling offline AI. |
| `Profile` | `Icons.Default.AccountCircle` | `24x24dp` Vector XML (48dp touch) | TopAppBar (`#CBD5E1` / `#0B1D3A`) | Geometric user emblem framed by a subtle vault ring. |
| `PrivacyVisible` | `Icons.Default.Visibility` | `24x24dp` Vector XML (48dp touch) | TopAppBar (`onSurface`) | Minimal open-eye glyph with crisp geometric iris matching silver/navy line weight. |
| `PrivacyMasked` | `Icons.Default.VisibilityOff` | `24x24dp` Vector XML (48dp touch) | TopAppBar (`#22D3EE` active tint) | Slashed-eye privacy shield glyph in electric cyan signaling active balance masking. |
| `CoolOff` | `Icons.Default.HourglassTop` | `24x24dp` Vector XML | Card Header (`#22D3EE` accent) | Frosted-glass hourglass with cyan sand grains symbolizing calm 24-hour impulse pause. |
| `CycleReset` | `Icons.Default.RestartAlt` | `24x24dp` Vector XML | Dialog / Action Button | Circular calendar-refresh arrow suggesting a clean monthly slate without data loss. |
| `PaydaySchedule` | `Icons.Default.CalendarToday` | `24x24dp` Vector XML | Hero Pill / Schedule Sheet | Crisp calendar badge with cyan payday dot highlight. |
| `ExpandWaterfall` | `Icons.Default.ExpandMore` | `24x24dp` Vector XML (48dp row) | Collapsible Waterfall Header | Minimal downward chevron in brushed silver (`#CBD5E1` / muted slate). |
| `CollapseWaterfall` | `Icons.Default.ExpandLess` | `24x24dp` Vector XML (48dp row) | Collapsible Waterfall Header | Minimal upward chevron matching `ExpandWaterfall`. |
| `AiQuickChip` | `Icons.Default.AutoAwesome` | `18x18dp` Vector XML | Local AI AssistChip leading icon | Compact cyan spark glyph indicating sub-10ms offline quick query. |
| `UndoAction` | `Icons.Default.Undo` | `20x20dp` Vector XML | Snackbar / Rollback action | Clean curved rollback arrow with sharp geometric arrowhead. |
| `VerdictSafe` | `Icons.Default.CheckCircle` | `22x22dp` Vector XML | Ice Cyan Verdict Card (`#0A1628`) | Confident geometric checkmark inside a rounded shield-circle. |
| `VerdictCaution` | `Icons.Default.Warning` | `22x22dp` Vector XML | Amber Verdict Card (`#78350F`) | Rounded triangle caution glyph with balanced exclamation stroke. |
| `VerdictWait` | `Icons.Default.Shield` | `22x22dp` Vector XML | Coral Verdict Card (`#7F1D1D`) | Protective pause-shield emblem signaling "hold off to protect bills/reserves." |
| `Reconcile` | `Icons.Default.CompareArrows` | `24x24dp` Vector XML | Import Preview Dialog (`#22D3EE`) | Balanced opposing sync arrows representing manual Whim-to-bank settlement reconciliation. |
| `AutoMatch` | `Icons.Default.AutoFixHigh` | `22x22dp` Vector XML | Bill Card / Picker (`#22D3EE`) | Clean geometric sparkle-wand signifying automatic recurring bill detection. |
| `LeakCatcher` | `Icons.Default.WaterDrop` | `24x24dp` Vector XML | Leak Catcher Hero (`#22D3EE` on `#0B1D3A`) | Crisp geometric droplet with subtle cyan highlight symbolizing small-drip spending leaks. |
| `MerchantRule` | `Icons.AutoMirrored.Filled.Rule` | `22x22dp` Vector XML | Merchant Dictionary Card (`#22D3EE`) | Minimal checklist/rule lines conveying deterministic on-device merchant categorization. |
| `ModelManager` | `Icons.Default.Memory` | `22x22dp` Vector XML | Local Model Manager (`#22D3EE`) | Minimal on-device silicon chip silhouette with clean pins symbolizing offline `.task` weights. |
| `ThermalGuard` | `Icons.Default.Thermostat` | `20x20dp` Vector XML | AI Guardrail Pill (`#D97706` amber) | Crisp thermometer emblem signaling active thermal/battery hardware protection. |
| `Diagnostics` | `Icons.Default.MonitorHeart` | `22x22dp` Vector XML | Hardware Self-Test Card (`#22D3EE`) | Clean pulse waveform inside a rounded frame conveying 1-tap hardware & AI health checks. |
| `BlackBoxLog` | `Icons.Default.BugReport` | `22x22dp` Vector XML | Black-Box Crash Log (`#0A1628`) | Geometric shielded insect/recorder emblem representing local PII-scrubbed crash capture. |
| `VaultBackup` | `Icons.Default.Backup` | `22x22dp` Vector XML | Offline Backup Card (`#22D3EE`) | Crisp armored vault capsule with upward export arrow signifying encrypted `.whimsafe` backup. |
| `VaultRestore` | `Icons.Default.Restore` | `22x22dp` Vector XML | Offline Restore Button (`#CBD5E1`) | Clean counter-clockwise vault restore ring signaling verified atomic recovery. |
| `SandboxPersona` | `Icons.Default.Science` | `22x22dp` Vector XML | Sandbox Personas Card (`#D97706` amber) | Minimal lab-flask emblem indicating an isolated in-memory alpha stress-test sandbox. |
| `VaultChecksum` | `Icons.Default.VerifiedUser` | `22x22dp` Vector XML | Zero-Data Checksum Card (`#10B981`) | Geometric verification shield with subtle hash-grid notch representing zero-PII integrity proof. |
| `SecondOpinion` | `Icons.Default.Balance` | `22x22dp` Vector XML | Local AI Risk Lens / Second Opinion (`#22D3EE`) | Balanced geometric scales icon representing switching between Risk-Averse, Medium Risk, and High Risk lenses. |
| `HelpTooltip` | `Icons.AutoMirrored.Filled.HelpOutline` | `20x20dp` Vector XML (`40dp+` touch) | Inline Field & Card Tooltips (`#22D3EE`) | Crisp circled question-mark glyph signaling plain-English explanations on tap. |
| `PasswordVisible` | `Icons.Default.Visibility` | `22x22dp` Vector XML | Password Fields (`onSurfaceVariant`) | Minimal open-eye glyph toggling vault password visibility cleanly. |
| `PasswordHidden` | `Icons.Default.VisibilityOff` | `22x22dp` Vector XML | Password Fields (`onSurfaceVariant`) | Minimal slashed-eye glyph re-masking vault password input. |
| `SamplePdf` | `Icons.Default.PictureAsPdf` | `22x22dp` Vector XML | Setup Step 2 Sample PDF Button (`#22D3EE`) | Clean document badge with subtle PDF corner fold for randomized test statement import. |
| `RegionalShield` | `Icons.Default.Public` | `22x22dp` Vector XML | Regional Compliance Banner (`#0A1628`) | Geometric globe emblem conveying locale-aware privacy and regional security compliance. |
| `RemoveItem` | `Icons.Default.Close` | `20x20dp` Vector XML (`48dp` touch) | Removable Bill / Draft Rows (`#EF4444`) | Clean minimal cross icon for removing draft recurring bills during onboarding. |

---

## 2. Visual Surface & Brand Tokens (`WhimSafeVisualTokens`)

| Token ID | Current Value | Purpose | Paint-Over Notes |
| :--- | :--- | :--- | :--- |
| `DeepBlueHero` | `#0B1D3A` | Hero Whim Balance card surface | Can be upgraded to a subtle Deep Blue -> Midnight Navy linear gradient with fine metallic sheen. |
| `SilverBorder` | `#CBD5E1` | Card dividers & metallic hairline strokes | Brushed metallic silver outline for high-clarity card separation. |
| `CyanAccent` | `#22D3EE` | Active privacy mask, ready cool-off badge, active quick chips, offline AI indicator | High-contrast electric cyan accent; maintain >= 4.5:1 contrast on `#0B1D3A`. |
| `CyanBadgeContainer` / `CyanBadgeContent` | `#0E3A5C` / `#CFFAFE` | Top-bar `"Masked"` micro-badge | Pill container (`8dp` radius) for status micro-badges. |
| `PRIVACY_MASK_TEXT` | `"$•,•••.••"` | Uniform masked currency string | Fixed width so digit counts and negative signs are never leaked. |
| `MinTouchTarget` | `48.dp` | Minimum interactive touch floor | Enforced across TopAppBar icons, Hero Payday pill, Waterfall toggle, and Impulse action buttons. |
| `QuickImpulseAmountsDollars` | `[10, 25, 50, 100]` | Quick-Amount Impulse Chips (`#1`) | Configurable list in one constant if alpha feedback suggests different denominations. |

---

## 3. Illustration & Splash Art Assets (`res/drawable-nodpi/`)

| Drawable Resource | File Path | Format & Aspect | Surface | Human Artist Paint-Over Direction |
| :--- | :--- | :--- | :--- | :--- |
| `R.drawable.whimsafe_welcome_hero` | `app/src/main/res/drawable-nodpi/whimsafe_welcome_hero.png` | PNG (`4:3`, zero baked text) | `WelcomeSplashScreen` Hero (`236dp` rounded card on `#0B1D3A`) | Minimalist sculpted metallic silver (`#CBD5E1`) geometric vault-shield emblem floating serenely over soft electric cyan (`#22D3EE`) protective light rings on a deep midnight blue (`#0B1D3A`) backdrop. Zero text or UI chrome. |
| `@mipmap/ic_launcher` & `@mipmap/ic_launcher_round` | `app/src/main/res/mipmap-{mdpi..xxxhdpi,anydpi-v26}/ic_launcher*` | Adaptive Icon (`108dp` fg + `#0B1D3A` bg) & Legacy PNGs | Android Home Screen / App Drawer / Recents | Centered metallic silver WhimSafe shield emblem with subtle cyan glow inside adaptive icon safe zone on solid Deep Blue (`#0B1D3A`) background. |
