// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.maskedCurrency
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState

@Composable
fun AccountsScreen(
    state: WhimSafeUiState,
    onAddAccount: (String, String, AccountType, Double, Double) -> Unit,
    onUpdateBalance: (AccountEntity, Double) -> Unit,
    onImportCsvText: (String) -> Unit,
    onClearDemoData: () -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val buf = CharArray(com.whimsafe.app.domain.StatementParser.MAX_CSV_CHARS)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n) else ""
            }
            if (!text.isNullOrBlank()) {
                onImportCsvText(text)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Aggregated Accounts",
                subtitle = "All checking, savings, and credit cards in one local vault"
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { showAddDialog = true }, modifier = Modifier.weight(1f)) {
                    Text("Add Account")
                }
                OutlinedButton(
                    onClick = { csvPicker.launch(arrayOf("text/*", "text/csv", "application/csv")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import CSV")
                }
            }
        }

        items(state.accounts, key = { it.id }) { account ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = account.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${account.institution} • ${account.type.name.replace('_', ' ')}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (account.reservedCents > 0L) {
                            Text(
                                text = "Protected reserve: ${maskedCurrency(account.reservedCents)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = maskedCurrency(account.balanceCents),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (account.type == AccountType.CREDIT_CARD) CoralDanger else EmeraldPrimary
                        )
                        TextButton(onClick = { editingAccount = account }) {
                            Text("Update")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Bank Sync & Privacy", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "WhimSafe stores all balances locally in Room SQLite. Import CSV/TSV statements directly or wire up OpenBankingConnectorStub to Plaid Link / SimpleFIN.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onClearDemoData) {
                        Text("Clear Demo Data & Start Fresh", color = CoralDanger)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var institution by remember { mutableStateOf("") }
        var balance by remember { mutableStateOf("") }
        var reserve by remember { mutableStateOf("0") }
        var type by remember { mutableStateOf(AccountType.CHECKING) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Financial Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Account Name") }, singleLine = true)
                    OutlinedTextField(value = institution, onValueChange = { institution = it }, label = { Text("Bank / Institution") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(AccountType.CHECKING, AccountType.SAVINGS, AccountType.CREDIT_CARD).forEach { t ->
                            FilterChip(
                                selected = type == t,
                                onClick = { type = t },
                                label = { Text(t.name.take(6)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = balance,
                        onValueChange = { balance = it },
                        label = { Text("Current Balance ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = reserve,
                        onValueChange = { reserve = it },
                        label = { Text("Protected Reserve ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val bal = balance.toDoubleOrNull() ?: 0.0
                    val res = reserve.toDoubleOrNull() ?: 0.0
                    if (name.isNotBlank()) {
                        onAddAccount(name, institution.ifBlank { "Manual" }, type, bal, res)
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    editingAccount?.let { target ->
        var newBal by remember(target.id) { mutableStateOf((target.balanceCents / 100.0).toString()) }
        AlertDialog(
            onDismissRequest = { editingAccount = null },
            title = { Text("Update ${target.name}") },
            text = {
                OutlinedTextField(
                    value = newBal,
                    onValueChange = { newBal = it },
                    label = { Text("New Balance ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    newBal.toDoubleOrNull()?.let { onUpdateBalance(target, it) }
                    editingAccount = null
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editingAccount = null }) { Text("Cancel") } }
        )
    }
}
