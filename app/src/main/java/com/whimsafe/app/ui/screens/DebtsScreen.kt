// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.formatCurrency
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState

@Composable
fun DebtsScreen(
    state: WhimSafeUiState,
    onExtraPaymentChange: (Long) -> Unit,
    onLogPayment: (Long, Long, Double) -> Unit,
    onAddDebt: (String, String, Double, Double, Double, Int) -> Unit
) {
    var payingDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var showAddDebtDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Payoff Simulator Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = EmeraldContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Total Tracked Debt", style = MaterialTheme.typography.labelMedium, color = OnEmeraldContainer)
                    Text(
                        formatCurrency(state.breakdown.totalDebtCents),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = OnEmeraldContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Extra Monthly Payment: ${formatCurrency(state.extraDebtPaymentCents)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = OnEmeraldContainer
                    )
                    Slider(
                        value = (state.extraDebtPaymentCents / 100f),
                        onValueChange = { onExtraPaymentChange((it.toLong() / 25L * 25L) * 100L) },
                        valueRange = 0f..1000f
                    )
                    Text(
                        "Avalanche (Highest APR first): ${state.payoffComparison.avalanche.monthsToDebtFree} mos • " +
                            "Interest: ${formatCurrency(state.payoffComparison.avalanche.totalInterestPaidCents)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnEmeraldContainer
                    )
                    Text(
                        "Snowball (Smallest balance first): ${state.payoffComparison.snowball.monthsToDebtFree} mos • " +
                            "Interest: ${formatCurrency(state.payoffComparison.snowball.totalInterestPaidCents)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnEmeraldContainer
                    )
                    if (state.payoffComparison.interestSavedByAvalancheCents > 0L) {
                        Text(
                            "Avalanche saves ${formatCurrency(state.payoffComparison.interestSavedByAvalancheCents)} in interest.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnEmeraldContainer
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader("Active Debts", "Sorted highest APR first")
            }
            OutlinedButton(onClick = { showAddDebtDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Add Debt / Loan")
            }
        }

        items(state.debts, key = { it.id }) { debt ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(debt.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${debt.lender} • ${debt.aprPercent}% APR • Min ${formatCurrency(debt.minimumPaymentCents)} (Due ${debt.dueDayOfMonth}th)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            formatCurrency(debt.balanceCents),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (debt.balanceCents > 0L) CoralDanger else EmeraldPrimary
                        )
                        TextButton(onClick = { payingDebt = debt }) {
                            Text("Pay")
                        }
                    }
                }
            }
        }
    }

    payingDebt?.let { debt ->
        var paymentAmount by remember(debt.id) { mutableStateOf((debt.minimumPaymentCents / 100.0).toString()) }
        val defaultAccountId = state.accounts.firstOrNull()?.id ?: 1L
        AlertDialog(
            onDismissRequest = { payingDebt = null },
            title = { Text("Log Payment: ${debt.name}") },
            text = {
                OutlinedTextField(
                    value = paymentAmount,
                    onValueChange = { paymentAmount = it },
                    label = { Text("Payment Amount ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val amt = paymentAmount.toDoubleOrNull() ?: 0.0
                    if (amt > 0.0) {
                        onLogPayment(debt.id, defaultAccountId, amt)
                        payingDebt = null
                    }
                }) { Text("Record Payment") }
            },
            dismissButton = { TextButton(onClick = { payingDebt = null }) { Text("Cancel") } }
        )
    }

    if (showAddDebtDialog) {
        var name by remember { mutableStateOf("") }
        var lender by remember { mutableStateOf("") }
        var balance by remember { mutableStateOf("") }
        var apr by remember { mutableStateOf("19.99") }
        var minPay by remember { mutableStateOf("50") }
        var dueDay by remember { mutableStateOf("15") }

        AlertDialog(
            onDismissRequest = { showAddDebtDialog = false },
            title = { Text("Add Debt or Credit Card") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Debt Name") }, singleLine = true)
                    OutlinedTextField(value = lender, onValueChange = { lender = it }, label = { Text("Lender") }, singleLine = true)
                    OutlinedTextField(value = balance, onValueChange = { balance = it }, label = { Text("Balance ($)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = apr, onValueChange = { apr = it }, label = { Text("APR (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = minPay, onValueChange = { minPay = it }, label = { Text("Min Payment ($)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due Day (1-31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val bal = balance.toDoubleOrNull() ?: 0.0
                    if (name.isNotBlank() && bal > 0.0) {
                        onAddDebt(name, lender.ifBlank { "Lender" }, bal, apr.toDoubleOrNull() ?: 0.0, minPay.toDoubleOrNull() ?: 25.0, dueDay.toIntOrNull() ?: 15)
                        showAddDebtDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDebtDialog = false }) { Text("Cancel") } }
        )
    }
}
