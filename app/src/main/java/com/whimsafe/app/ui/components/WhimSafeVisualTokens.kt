// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * CompositionLocal propagating the Top-Bar Privacy Mask toggle (#4) across every Compose screen
 * and shared currency component without threading a boolean through dozens of UI parameters.
 *
 * Security invariant: defaults to `false` on fresh unlock and resets to `false` on vault lock
 * so users are never confused by a permanently stuck mask across sessions.
 */
val LocalPrivacyMasked = compositionLocalOf { false }

/**
 * Centralized visual tokens and paint-over boundaries for WhimSafe Alpha Phase 2.
 *
 * Human Artist & Rework Handoff Note:
 * Every brand color accent, touch target floor, and mask placeholder is isolated here and
 * documented 1:1 in `ART_ASSET_MANIFEST.md` so artists can swap illustrations, icons, or
 * surfaces without hunting through individual screen composables.
 */
object WhimSafeVisualTokens {
    /** Canonical brand palette specified in the WhimSafe design spec. */
    val DeepBlueHero = Color(0xFF0B1D3A)
    val SilverBorder = Color(0xFFCBD5E1)
    val CyanAccent = Color(0xFF22D3EE)
    val CyanBadgeContainer = Color(0xFF0E3A5C)
    val CyanBadgeContent = Color(0xFFCFFAFE)

    /** Uniform privacy mask string — intentionally fixed-width so even digit counts stay hidden. */
    const val PRIVACY_MASK_TEXT: String = "$•,•••.••"

    /** Minimum accessible touch target per Material 3 & WCAG 2.1 mobile guidelines. */
    val MinTouchTarget: Dp = 48.dp

    /** Curated Quick-Amount Impulse Chips (#1) in whole US dollars. */
    val QuickImpulseAmountsDollars: List<Int> = listOf(10, 25, 50, 100)
}

/**
 * Semantic icon registry decoupling UI screens from concrete Material icon vectors.
 *
 * Human Paint-Over Boundary:
 * Replace any property below with a custom `painterResource(R.drawable.ic_whimsafe_*)` wrapper
 * when final vector artwork is delivered. Every asset ID here is cataloged in `ART_ASSET_MANIFEST.md`.
 */
object WhimSafeIcons {
    // Primary navigation & profile
    val TabWhim: ImageVector = Icons.Default.Home
    val TabAccounts: ImageVector = Icons.Default.AccountBalance
    val TabBudgets: ImageVector = Icons.Default.PieChart
    val TabDebts: ImageVector = Icons.Default.CreditCard
    val TabLocalAi: ImageVector = Icons.Default.AutoAwesome
    val Profile: ImageVector = Icons.Default.AccountCircle

    // Phase 2 Milestone 1 semantic icons
    val PrivacyVisible: ImageVector = Icons.Default.Visibility
    val PrivacyMasked: ImageVector = Icons.Default.VisibilityOff
    val CoolOff: ImageVector = Icons.Default.HourglassTop
    val CycleReset: ImageVector = Icons.Default.RestartAlt
    val PaydaySchedule: ImageVector = Icons.Default.CalendarToday
    val ExpandWaterfall: ImageVector = Icons.Default.ExpandMore
    val CollapseWaterfall: ImageVector = Icons.Default.ExpandLess
    val AiQuickChip: ImageVector = Icons.Default.AutoAwesome
    val UndoAction: ImageVector = Icons.AutoMirrored.Filled.Undo

    // Impulse verdict badges
    val VerdictSafe: ImageVector = Icons.Default.CheckCircle
    val VerdictCaution: ImageVector = Icons.Default.Warning
    val VerdictWait: ImageVector = Icons.Default.Shield

    // Phase 2 Milestone 2 semantic icons (#9-#11, #19)
    val Reconcile: ImageVector = Icons.AutoMirrored.Filled.CompareArrows
    val AutoMatch: ImageVector = Icons.Default.AutoFixHigh
    val LeakCatcher: ImageVector = Icons.Default.WaterDrop
    val MerchantRule: ImageVector = Icons.AutoMirrored.Filled.Rule

    // Phase 2 Milestone 3 semantic icons (#13-#15, #17, #20)
    val ModelManager: ImageVector = Icons.Default.Memory
    val ThermalGuard: ImageVector = Icons.Default.Thermostat
    val Diagnostics: ImageVector = Icons.Default.MonitorHeart
    val BlackBoxLog: ImageVector = Icons.Default.BugReport

    // Phase 2 Milestone 4 semantic icons (#16, #18, #21)
    val VaultBackup: ImageVector = Icons.Default.Backup
    val VaultRestore: ImageVector = Icons.Default.Restore
    val SandboxPersona: ImageVector = Icons.Default.Science
    val VaultChecksum: ImageVector = Icons.Default.VerifiedUser

    // Second Opinion AI Risk Profile switcher icon
    val SecondOpinion: ImageVector = Icons.Default.Balance

    // Mobile UX Kit & Regional Compliance semantic icons
    val HelpTooltip: ImageVector = Icons.AutoMirrored.Filled.HelpOutline
    val PasswordVisible: ImageVector = Icons.Default.Visibility
    val PasswordHidden: ImageVector = Icons.Default.VisibilityOff
    val SamplePdf: ImageVector = Icons.Default.PictureAsPdf
    val RegionalShield: ImageVector = Icons.Default.Public
    val RemoveItem: ImageVector = Icons.Default.Close
}
