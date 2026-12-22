// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whimsafe.app.domain.BillMatchSuggestion
import com.whimsafe.app.domain.ReconciliationPlan
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import kotlin.math.roundToInt

/**
 * Intermediate Preview Dialog displayed after CSV/statement parsing and BEFORE writing to SQLCipher
 * (Phase 2 #9 + #10).
 *
 * Lets the user inspect exact counts (`new`, `reconciled whims`, `duplicates skipped`, `auto-matched bills`),
 * toggle individual Whim reconciliation matches or Bill auto-matches, and commit atomically.
 * Honors [LocalPrivacyMasked] on all displayed monetary amounts.
 */
@Composable
fun ImportReconciliationDialog(
    reconciliationPlan: ReconciliationPlan,
    billMatches: List<BillMatchSuggestion>,
    onConfirm: (selectedWhimIds: Set<Long>, selectedBillIds: Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedWhimIds by remember(reconciliationPlan) {
        mutableStateOf(
            reconciliationPlan.whimMatches
                .filter { it.autoSelected }
                .map { it.whimTransaction.id }
                .toSet()
        )
    }
    var selectedBillIds by remember(billMatches) {
        mutableStateOf(billMatches.map { it.bill.id }.toSet())
    }

    // Any unchecked whim match falls back to being imported as a regular new transaction
    val uncheckedWhimsCount = reconciliationPlan.whimMatches.size - selectedWhimIds.size
    val totalNewToInsert = reconciliationPlan.newTransactions.size + uncheckedWhimsCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(WhimSafeIcons.Reconcile, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                Text("Review Statement Import")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "$totalNewToInsert new • ${selectedWhimIds.size} whims reconciled • " +
                                "${reconciliationPlan.exactDuplicatesSkipped} duplicates skipped",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnEmeraldContainer
                        )
                        if (billMatches.isNotEmpty()) {
                            Text(
                                text = "${selectedBillIds.size} recurring bill${if (selectedBillIds.size == 1) "" else "s"} ready to auto-mark Paid",
                                style = MaterialTheme.typography.labelMedium,
                                color = OnEmeraldContainer
                            )
                        }
                    }
                }

                if (reconciliationPlan.whimMatches.isNotEmpty()) {
                    Text(
                        text = "Whim Reconciliations (adjusts balance by delta only)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    reconciliationPlan.whimMatches.forEach { match ->
                        val checked = match.whimTransaction.id in selectedWhimIds
                        val confidencePct = (match.confidenceScore * 100.0).roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedWhimIds = if (isChecked) {
                                        selectedWhimIds + match.whimTransaction.id
                                    } else {
                                        selectedWhimIds - match.whimTransaction.id
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${match.whimTransaction.merchant} ↔ ${match.incomingTransaction.merchant}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val deltaPrefix = if (match.amountDeltaCents >= 0L) "+" else "-"
                                Text(
                                    text = "Settled ${maskedCurrency(match.incomingTransaction.amountCents)} " +
                                        "(was ${maskedCurrency(match.whimTransaction.amountCents)}, " +
                                        "delta $deltaPrefix${maskedCurrency(kotlin.math.abs(match.amountDeltaCents))}) • $confidencePct% match",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }

                if (billMatches.isNotEmpty()) {
                    Text(
                        text = "Smart Bill Auto-Matches",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    billMatches.forEach { suggestion ->
                        val checked = suggestion.bill.id in selectedBillIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedBillIds = if (isChecked) {
                                        selectedBillIds + suggestion.bill.id
                                    } else {
                                        selectedBillIds - suggestion.bill.id
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${suggestion.bill.name} → Mark Paid",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${suggestion.matchedTransaction.merchant} (${maskedCurrency(suggestion.matchedTransaction.amountCents)}) • ${suggestion.matchReason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (totalNewToInsert == 0 && selectedWhimIds.isEmpty() && selectedBillIds.isEmpty()) {
                    Text(
                        text = "All rows in this statement were already imported earlier. Zero duplicates will be added.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedWhimIds, selectedBillIds) },
                enabled = totalNewToInsert > 0 || selectedWhimIds.isNotEmpty() || selectedBillIds.isNotEmpty()
            ) {
                Text("Confirm Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
