// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whimsafe.app.domain.CycleResetPreview
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldPrimary
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

fun formatCurrency(cents: Long): String {
    val formatter = NumberFormat.getCurrencyInstance(Locale.US)
    return formatter.format(cents / 100.0)
}

/**
 * Pure JVM-testable currency formatter honoring the Top-Bar Privacy Mask (#4).
 *
 * Security invariant: when [isPrivacyMasked] is `true`, returns the fixed-width placeholder
 * [WhimSafeVisualTokens.PRIVACY_MASK_TEXT] (`"$•,•••.••"`) regardless of sign or magnitude
 * so shoulder-surfers cannot infer negative balances or order-of-magnitude digit counts.
 */
fun formatCurrencyDisplay(cents: Long, isPrivacyMasked: Boolean): String {
    return if (isPrivacyMasked) WhimSafeVisualTokens.PRIVACY_MASK_TEXT else formatCurrency(cents)
}

/** Composable shorthand reading [LocalPrivacyMasked] automatically. */
@Composable
fun maskedCurrency(cents: Long): String {
    return formatCurrencyDisplay(cents, LocalPrivacyMasked.current)
}

fun formatCompactCurrency(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val dollars = abs(cents) / 100.0
    return if (dollars >= 1000.0) {
        String.format(Locale.US, "%s$%,.0f", sign, dollars)
    } else {
        String.format(Locale.US, "%s$%.2f", sign, dollars)
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun WaterfallRow(
    label: String,
    amountCents: Long,
    isDeduction: Boolean = false,
    isResult: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.onSurface,
    isPrivacyMasked: Boolean = LocalPrivacyMasked.current
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (isResult) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (isResult) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
        )
        val prefix = if (isDeduction && (amountCents > 0L || isPrivacyMasked)) "- " else ""
        Text(
            text = "$prefix${formatCurrencyDisplay(amountCents, isPrivacyMasked)}",
            style = if (isResult) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (isResult) FontWeight.Bold else FontWeight.Medium,
            color = accentColor
        )
    }
}

@Composable
fun ProgressMeterBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
    }
}

@Composable
fun MetricPill(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) {
        modifier
            .heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    } else {
        modifier
    }
    Card(
        modifier = cardModifier,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.85f)
                )
                if (!badgeText.isNullOrBlank()) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = WhimSafeVisualTokens.CyanAccent
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
        }
    }
}

/**
 * Shared Confirmation & Intermediate Preview Dialog for One-Tap Monthly Cycle Reset (#3).
 * Reused by both `BudgetsScreen` and `ProfileScreen` so preview wording and safety invariants
 * stay identical everywhere.
 */
@Composable
fun CycleResetConfirmationDialog(
    preview: CycleResetPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start New Monthly Cycle?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!preview.hasChanges) {
                    Text(
                        "All recurring bills, debt paid flags, monthly budget spend, and savings cycle counters are already fresh.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        "Preview of what will reset atomically (account balances, transactions, and total savings are preserved):",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("• Recurring bills → Unpaid: ${preview.paidBillsToReset}", style = MaterialTheme.typography.bodyMedium)
                    Text("• Debt minimum flags → Unpaid: ${preview.paidDebtsToReset}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "• Budget categories → $0 spent: ${preview.budgetsWithSpendToReset} (${maskedCurrency(preview.totalBudgetSpendClearedCents)} cleared)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "• Savings goal cycle counters → $0: ${preview.goalsWithCycleContribToReset} (${maskedCurrency(preview.totalGoalCycleContribClearedCents)} cycle reset)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Current Whim Balance: ${maskedCurrency(preview.currentWhimBalanceCents)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = "Projected After Reset: ${maskedCurrency(preview.projectedWhimBalanceCents)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (preview.projectedWhimBalanceCents >= preview.currentWhimBalanceCents) EmeraldPrimary else CoralDanger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = preview.hasChanges
            ) {
                Text("Reset Cycle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
