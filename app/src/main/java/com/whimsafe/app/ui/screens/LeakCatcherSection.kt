// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.domain.LeakCatcherReport
import com.whimsafe.app.domain.MerchantDictionaryEngine
import com.whimsafe.app.ui.components.ProgressMeterBar
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.maskedCurrency
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldDark
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer

/**
 * Modular Leak Catcher Dashboard sub-tab (Phase 2 #11 + #19 Merchant Learning Dictionary UI).
 *
 * Rendered inside `BudgetsScreen`'s `LazyColumn` when the user selects the `"Leaks"` segmented
 * sub-tab, keeping the bottom navigation bar clean at 5 tabs on 360dp phones.
 */
fun LazyListScope.leakCatcherSectionItems(
    report: LeakCatcherReport,
    merchantRules: List<MerchantRuleEntity>,
    onRequestTeachMerchant: (String) -> Unit,
    onDeleteMerchantRule: (Long) -> Unit,
    onClearAllMerchantRules: () -> Unit
) {
    // 1. HERO LEAK SUMMARY CARD
    item(key = "leak_hero") {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = EmeraldDark)
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = WhimSafeIcons.LeakCatcher,
                        contentDescription = "Leak Catcher",
                        tint = WhimSafeVisualTokens.CyanAccent
                    )
                    Text(
                        text = "TRACKED SPENDING LEAKS",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Text(
                    text = maskedCurrency(report.totalLeakCents),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White
                )
                Text(
                    text = "Annualized drain: ${maskedCurrency(report.annualizedLeakCents)}/yr across ${report.analyzedTransactionCount} expenses",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WhimSafeVisualTokens.SilverBorder
                )
                if (report.highestAprDebtName != null && report.potentialAnnualDebtInterestSavedCents > 0L) {
                    Text(
                        text = "Opportunity cost: Redirecting leaks to ${report.highestAprDebtName} saves ~${maskedCurrency(report.potentialAnnualDebtInterestSavedCents)}/yr in interest.",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = WhimSafeVisualTokens.CyanAccent
                    )
                }
            }
        }
    }

    // Empty state onboarding when no leaks exist
    if (report.totalLeakCents == 0L) {
        item(key = "leak_empty") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("No Spending Leaks Detected", style = MaterialTheme.typography.titleMedium, color = OnEmeraldContainer)
                    Text(
                        "Import a bank CSV on the Accounts tab or log purchases from Home to pinpoint small-drip habits and subscription creep 100% offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnEmeraldContainer
                    )
                }
            }
        }
    }

    // 2. CONCRETE MITIGATION ACTIONS
    if (report.mitigationTips.isNotEmpty()) {
        item(key = "leak_tips_hdr") {
            SectionHeader("Actionable Mitigation Plan", "Highest-impact cuts calculated offline")
        }
        items(report.mitigationTips, key = { "tip_${it.title}" }) { tip ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tip.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            text = "+${maskedCurrency(tip.monthlySavingsCents)}/mo",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldPrimary
                        )
                    }
                    Text(tip.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    // 3. TOP LEAK CATEGORIES
    if (report.categoryLeaks.isNotEmpty()) {
        item(key = "leak_cats_hdr") {
            SectionHeader("Leak Breakdown by Category", "Share of discretionary & subscription spend")
        }
        items(report.categoryLeaks, key = { "cat_${it.category}" }) { item ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${item.category} (${item.transactionCount}x)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${maskedCurrency(item.spentCents)} (${item.sharePercent}%)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ProgressMeterBar(
                        progress = item.sharePercent / 100f,
                        color = if (item.sharePercent >= 50) CoralDanger else AmberCaution
                    )
                }
            }
        }
    }

    // 4. SMALL-DRIP HABIT TRAPS (with 1-tap Teach Category -> #19 Merchant Dictionary)
    if (report.habitTraps.isNotEmpty()) {
        item(key = "leak_habits_hdr") {
            SectionHeader("Small-Drip Habit Traps", "Repeat discretionary merchants; tap Teach to reclassify")
        }
        items(report.habitTraps, key = { "habit_${it.normalizedKey}" }) { trap ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(trap.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (trap.isHighFrequency) {
                                Text(
                                    text = "High-Freq",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CoralDanger
                                )
                            }
                        }
                        Text(
                            text = "${trap.visitCount} visits • avg ${maskedCurrency(trap.avgTicketCents)} • total ${maskedCurrency(trap.totalSpentCents)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onRequestTeachMerchant(trap.merchant) }) {
                        Text("Teach")
                    }
                }
            }
        }
    }

    // 5. SUBSCRIPTION CREEP
    if (report.subscriptionCreeps.isNotEmpty()) {
        item(key = "leak_subs_hdr") {
            SectionHeader("Subscription Creep", "Recurring charges and estimated annual run-rate")
        }
        items(report.subscriptionCreeps, key = { "sub_${it.merchant}" }) { sub ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sub.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${maskedCurrency(sub.monthlyEstimateCents)}/mo • ~${maskedCurrency(sub.annualEstimateCents)}/yr",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onRequestTeachMerchant(sub.merchant) }) {
                        Text("Teach")
                    }
                }
            }
        }
    }

    // 6. ON-DEVICE MERCHANT LEARNING DICTIONARY (#19) MANAGEMENT
    item(key = "merchant_dict_card") {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(WhimSafeIcons.MerchantRule, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                        Text("Learned Merchant Rules (${merchantRules.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    if (merchantRules.isNotEmpty()) {
                        TextButton(onClick = onClearAllMerchantRules) {
                            Text("Reset All", color = CoralDanger)
                        }
                    }
                }
                if (merchantRules.isEmpty()) {
                    Text(
                        "No custom merchant rules yet. Tap \"Teach\" on any merchant above to remember its category in <1ms on future CSV imports.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    merchantRules.forEach { rule ->
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.displayLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "\"${rule.normalizedPattern}\" → ${rule.category} (${if (rule.isFrivolous) "Leak/Wants" else "Needs/Core"}) • ${rule.hitCount}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { onDeleteMerchantRule(rule.id) }) {
                                Text("Remove", color = CoralDanger)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact dialog allowing the user to teach WhimSafe how to classify a merchant (#19),
 * updating both future imports and matching existing vault transactions.
 */
@Composable
fun TeachMerchantCategoryDialog(
    rawMerchant: String,
    onSave: (category: String, isFrivolous: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("Dining & Coffee") }
    var isFrivolous by remember { mutableStateOf(true) }
    val normalizedPreview = remember(rawMerchant) { MerchantDictionaryEngine.normalizeMerchant(rawMerchant) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Teach Merchant Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pattern: \"$normalizedPreview\" (from $rawMerchant)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MerchantDictionaryEngine.AVAILABLE_CATEGORIES) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                selectedCategory = cat
                                isFrivolous = cat in setOf("Dining & Coffee", "Impulse & Fun", "Subscriptions", "General Shopping")
                            },
                            label = { Text(cat) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Count as spending leak / frivolous?", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isFrivolous, onCheckedChange = { isFrivolous = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selectedCategory, isFrivolous) }) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
