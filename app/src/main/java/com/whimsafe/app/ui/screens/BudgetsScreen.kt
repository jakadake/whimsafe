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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.ui.components.CycleResetConfirmationDialog
import com.whimsafe.app.ui.components.ProgressMeterBar
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.maskedCurrency
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState

@Composable
fun BudgetsScreen(
    state: WhimSafeUiState,
    onToggleBillPaid: (RecurringBillEntity) -> Unit,
    onAddBill: (String, Double, Int, Long) -> Unit,
    onAddSavingsGoal: (String, Double, Double) -> Unit = { _, _, _ -> },
    onToggleGoalPause: (com.whimsafe.app.data.local.SavingsGoalEntity) -> Unit = {},
    onContributeGoal: (Long, Long, Double) -> Unit = { _, _, _ -> },
    onConfirmCycleReset: () -> Unit = {},
    onOpenAiBudgetGenerator: () -> Unit
) {
    var showAddBillDialog by remember { mutableStateOf(false) }
    var showAddGoalDialog by remember { mutableStateOf(false) }
    var showCycleResetDialog by remember { mutableStateOf(false) }
    var contributingGoal by remember { mutableStateOf<com.whimsafe.app.data.local.SavingsGoalEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Monthly Budgets", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Needs budgets automatically protect your Whim Balance",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showCycleResetDialog = true }) {
                        Text("New Month")
                    }
                    TextButton(onClick = onOpenAiBudgetGenerator) {
                        Text("AI Generate")
                    }
                }
            }
        }

        items(state.budgets, key = { it.id }) { cat ->
            val ratio = if (cat.monthlyLimitCents > 0L) {
                cat.spentThisMonthCents.toFloat() / cat.monthlyLimitCents.toFloat()
            } else 0f
            val barColor = when {
                ratio >= 1f -> CoralDanger
                ratio >= 0.75f -> AmberCaution
                else -> EmeraldPrimary
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${cat.name} (${cat.group.name})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${maskedCurrency(cat.spentThisMonthCents)} / ${maskedCurrency(cat.monthlyLimitCents)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    ProgressMeterBar(progress = ratio, color = barColor)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (cat.remainingCents >= 0L) "${maskedCurrency(cat.remainingCents)} left" else "Over by ${maskedCurrency(-cat.remainingCents)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (cat.remainingCents >= 0L) MaterialTheme.colorScheme.onSurfaceVariant else CoralDanger
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader("Recurring Bills", "Unpaid bills are deducted from Safe-to-Spend")
            }
            Button(onClick = { showAddBillDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Add Recurring Bill")
            }
        }

        items(state.bills, key = { it.id }) { bill ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = bill.isPaidThisCycle,
                        onCheckedChange = { onToggleBillPaid(bill) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(bill.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Due day ${bill.dueDayOfMonth} • ${if (bill.isPaidThisCycle) "Paid" else "Upcoming"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        maskedCurrency(bill.amountCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            SectionHeader("Savings Goals", "Active monthly goal targets are deducted from Whim Balance")
            Button(onClick = { showAddGoalDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Add Savings Goal")
            }
        }

        items(state.savingsGoals, key = { "goal_${it.id}" }) { goal ->
            val progress = if (goal.targetAmountCents > 0L) {
                goal.currentSavedCents.toFloat() / goal.targetAmountCents.toFloat()
            } else 0f
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(goal.name, style = MaterialTheme.typography.titleMedium)
                        Row {
                            TextButton(onClick = { contributingGoal = goal }) { Text("Contribute") }
                            TextButton(onClick = { onToggleGoalPause(goal) }) {
                                Text(if (goal.isPaused) "Resume" else "Pause")
                            }
                        }
                    }
                    ProgressMeterBar(progress = progress, color = if (goal.isPaused) AmberCaution else EmeraldPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${maskedCurrency(goal.currentSavedCents)} / ${maskedCurrency(goal.targetAmountCents)} • " +
                            if (goal.isPaused) "Paused ($0 deducted)" else "-${maskedCurrency(goal.activeCycleDeductionCents)}/mo from Whim",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showAddGoalDialog) {
        var gName by remember { mutableStateOf("") }
        var gTarget by remember { mutableStateOf("") }
        var gMonthly by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddGoalDialog = false },
            title = { Text("Add Savings Goal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gName, onValueChange = { gName = it }, label = { Text("Goal Name") }, singleLine = true)
                    OutlinedTextField(value = gTarget, onValueChange = { gTarget = it }, label = { Text("Target Amount ($)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = gMonthly, onValueChange = { gMonthly = it }, label = { Text("Monthly Deduction from Whim ($)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val t = gTarget.toDoubleOrNull() ?: 0.0
                    val m = gMonthly.toDoubleOrNull() ?: 0.0
                    if (gName.isNotBlank() && t > 0.0) {
                        onAddSavingsGoal(gName, t, m)
                        showAddGoalDialog = false
                    }
                }) { Text("Save Goal") }
            },
            dismissButton = { TextButton(onClick = { showAddGoalDialog = false }) { Text("Cancel") } }
        )
    }


    contributingGoal?.let { goal ->
        var amtText by remember(goal.id) { mutableStateOf((goal.activeCycleDeductionCents.coerceAtLeast(5_000L) / 100.0).toString()) }
        val checkingId = state.accounts.firstOrNull { it.type == com.whimsafe.app.data.local.AccountType.CHECKING }?.id ?: 1L
        AlertDialog(
            onDismissRequest = { contributingGoal = null },
            title = { Text("Contribute to ${goal.name}") },
            text = {
                OutlinedTextField(
                    value = amtText,
                    onValueChange = { amtText = it },
                    label = { Text("Contribution Amount ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amtText.toDoubleOrNull() ?: 0.0
                    if (amt > 0.0) {
                        onContributeGoal(goal.id, checkingId, amt)
                        contributingGoal = null
                    }
                }) { Text("Transfer") }
            },
            dismissButton = { TextButton(onClick = { contributingGoal = null }) { Text("Cancel") } }
        )
    }

    if (showAddBillDialog) {
        var name by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var dueDay by remember { mutableStateOf("15") }
        val defaultAccountId = state.accounts.firstOrNull()?.id ?: 1L

        AlertDialog(
            onDismissRequest = { showAddBillDialog = false },
            title = { Text("Add Recurring Bill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Bill Name") }, singleLine = true)
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Monthly Amount ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = dueDay,
                        onValueChange = { dueDay = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Due Day of Month (1-31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amount.toDoubleOrNull() ?: 0.0
                    val day = dueDay.toIntOrNull() ?: 1
                    if (name.isNotBlank() && amt > 0.0) {
                        onAddBill(name, amt, day, defaultAccountId)
                        showAddBillDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddBillDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCycleResetDialog) {
        CycleResetConfirmationDialog(
            preview = state.cycleResetPreview,
            onConfirm = {
                onConfirmCycleReset()
                showCycleResetDialog = false
            },
            onDismiss = { showCycleResetDialog = false }
        )
    }
}
