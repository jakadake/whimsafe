// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.SetupBillDraft
import com.whimsafe.app.domain.SetupStep
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.ui.components.formatCurrency
import java.io.File
import kotlin.math.roundToLong

@Composable
fun InitialSetupDialog(
    onCompleteSetup: (InitialSetupState) -> Unit
) {
    val context = LocalContext.current
    var setupState by remember { mutableStateOf(InitialSetupState()) }
    var newBillName by remember { mutableStateOf("") }
    var newBillAmt by remember { mutableStateOf("") }
    var newBillDay by remember { mutableStateOf("1") }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val dir = File(context.filesDir, "profile").apply { mkdirs() }
            val dest = File(dir, "avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readNBytes(2 * 1024 * 1024)
                dest.writeBytes(bytes)
            }
            setupState = setupState.copy(profile = setupState.profile.copy(photoLocalPath = dest.canonicalPath))
        }
    }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "statement"
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                it.readNBytes(DocumentImportParser.MAX_PDF_BYTES + 1)
            } ?: ByteArray(0)
            if (name.endsWith(".pdf", ignoreCase = true) || bytes.take(5).toByteArray().toString(Charsets.ISO_8859_1).startsWith("%PDF-")) {
                val res = DocumentImportParser.importPdfBytes(bytes, name, targetAccountId = 1L)
                setupState = InitialSetupStateMachine.attachImportedDocument(setupState, res)
            } else {
                val csvText = bytes.take(StatementParser.MAX_CSV_CHARS).toByteArray().toString(Charsets.UTF_8)
                val parsed = StatementParser.parseCsv(csvText, targetAccountId = 1L)
                setupState = setupState.copy(
                    importedTransactions = setupState.importedTransactions + parsed.transactions,
                    validationError = if (parsed.transactions.isEmpty()) "No rows parsed from CSV." else null
                )
            }
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Welcome to WhimSafe", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Step ${setupState.step.index + 1} of ${SetupStep.entries.size}: ${setupState.step.title}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = { (setupState.step.index + 1).toFloat() / SetupStep.entries.size.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )

                when (setupState.step) {
                    SetupStep.ACCOUNT_AND_PROFILE -> {
                        val p = setupState.profile
                        OutlinedTextField(
                            value = p.fullName,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(fullName = it)) },
                            label = { Text("Full Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.usernameOrEmail,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(usernameOrEmail = it)) },
                            label = { Text("Username or Email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.password,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(password = it)) },
                            label = { Text("Vault Password (10+ chars, letter + digit)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.confirmPassword,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(confirmPassword = it)) },
                            label = { Text("Confirm Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.dateOfBirthIso,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(dateOfBirthIso = it)) },
                            label = { Text("Date of Birth (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.streetAddress,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(streetAddress = it)) },
                            label = { Text("Payment Street Address") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = p.city,
                                onValueChange = { setupState = setupState.copy(profile = p.copy(city = it)) },
                                label = { Text("City") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = p.postalCode,
                                onValueChange = { setupState = setupState.copy(profile = p.copy(postalCode = it)) },
                                label = { Text("ZIP / Postal") },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                        OutlinedButton(
                            onClick = { photoPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (p.photoLocalPath != null) "Profile Photo Added (Change)" else "Add Profile Photo (Optional)")
                        }
                    }

                    SetupStep.BANKS_AND_DOCUMENTS -> {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Direct Bank Sync [WIP]", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    setupState.directBankSyncStatus,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(onClick = {}, enabled = false) {
                                    Text("Link Bank Account (Coming Soon)")
                                }
                            }
                        }
                        Button(
                            onClick = { documentPicker.launch(arrayOf("application/pdf", "text/csv", "text/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Import PDF Statement / Bill or CSV")
                        }
                        if (setupState.importedTransactions.isNotEmpty() || setupState.importedBills.isNotEmpty()) {
                            Text(
                                "Imported ${setupState.importedTransactions.size} transactions & ${setupState.importedBills.size} bills locally.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedTextField(
                            value = (setupState.startingCheckingBalanceCents / 100.0).toString(),
                            onValueChange = { v ->
                                val cents = ((v.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong()
                                setupState = setupState.copy(startingCheckingBalanceCents = cents)
                            },
                            label = { Text("Starting Checking Balance ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SetupStep.INCOME_BILLS_BUDGETS -> {
                        OutlinedTextField(
                            value = if (setupState.monthlyNetIncomeCents == 0L) "" else (setupState.monthlyNetIncomeCents / 100.0).toString(),
                            onValueChange = { v ->
                                setupState = setupState.copy(monthlyNetIncomeCents = ((v.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong())
                            },
                            label = { Text("Monthly Net Income ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = (setupState.safetyCushionCents / 100.0).toString(),
                            onValueChange = { v ->
                                setupState = setupState.copy(safetyCushionCents = ((v.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong())
                            },
                            label = { Text("Personal Safety Cushion ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            BudgetStrategy.entries.forEach { strat ->
                                FilterChip(
                                    selected = setupState.budgetStrategy == strat,
                                    onClick = { setupState = setupState.copy(budgetStrategy = strat) },
                                    label = { Text(strat.label.substringBefore(" ")) }
                                )
                            }
                        }
                        Text("Add Recurring Bill", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = newBillName, onValueChange = { newBillName = it }, label = { Text("Bill") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = newBillAmt, onValueChange = { newBillAmt = it }, label = { Text("$") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(0.7f))
                            OutlinedTextField(value = newBillDay, onValueChange = { newBillDay = it.filter { c -> c.isDigit() } }, label = { Text("Day") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.5f))
                        }
                        TextButton(onClick = {
                            val amt = ((newBillAmt.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong()
                            val day = (newBillDay.toIntOrNull() ?: 1).coerceIn(1, 31)
                            if (newBillName.isNotBlank() && amt > 0L) {
                                setupState = setupState.copy(importedBills = setupState.importedBills + SetupBillDraft(newBillName.trim(), amt, day))
                                newBillName = ""; newBillAmt = ""
                            }
                        }) { Text("+ Add Bill") }
                    }

                    SetupStep.REVIEW_AND_FINISH -> {
                        Text("Profile: ${setupState.profile.fullName} (${setupState.profile.usernameOrEmail})", style = MaterialTheme.typography.bodyMedium)
                        Text("DOB: ${setupState.profile.dateOfBirthIso} • ${setupState.profile.city}, ${setupState.profile.postalCode}", style = MaterialTheme.typography.bodyMedium)
                        Text("Monthly Income: ${formatCurrency(setupState.monthlyNetIncomeCents)}", style = MaterialTheme.typography.bodyMedium)
                        Text("Bills: ${setupState.importedBills.size} • Imported Tx: ${setupState.importedTransactions.size}", style = MaterialTheme.typography.bodyMedium)
                        Text("Budget Strategy: ${setupState.budgetStrategy.label}", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                setupState.validationError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (setupState.step != SetupStep.ACCOUNT_AND_PROFILE) {
                        OutlinedButton(onClick = { setupState = InitialSetupStateMachine.previousStep(setupState) }) {
                            Text("Back")
                        }
                    } else {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                    if (setupState.step != SetupStep.REVIEW_AND_FINISH) {
                        Button(onClick = { setupState = InitialSetupStateMachine.nextStep(setupState) }) {
                            Text("Continue")
                        }
                    } else {
                        Button(onClick = { onCompleteSetup(setupState) }) {
                            Text("Encrypt & Finish Setup")
                        }
                    }
                }
            }
        }
    }
}
