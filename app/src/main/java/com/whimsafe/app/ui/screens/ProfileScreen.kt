// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.whimsafe.app.ai.InstalledModelStatus
import com.whimsafe.app.data.local.UserProfileEntity
import com.whimsafe.app.diagnostics.HardwareSelfTestReport
import com.whimsafe.app.domain.CycleResetPreview
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.PaydayCountdownResult
import com.whimsafe.app.ui.components.CycleResetConfirmationDialog
import java.io.File

@Composable
fun ProfileScreen(
    profile: UserProfileEntity?,
    paydayCountdown: PaydayCountdownResult? = null,
    cycleResetPreview: CycleResetPreview? = null,
    selfTestReport: HardwareSelfTestReport? = null,
    isSelfTestRunning: Boolean = false,
    installedModels: List<InstalledModelStatus> = emptyList(),
    freeStorageMb: Long = 0L,
    blackBoxEntryCount: Int = 0,
    blackBoxPreview: String = "",
    onSaveProfile: (UserProfileEntity) -> Unit,
    onConfirmCycleReset: () -> Unit = {},
    onRunSelfTest: () -> Unit = {},
    onBuildShareableReport: () -> String = { "" },
    onImportModelUri: (Uri, String) -> Unit = { _, _ -> },
    onDeleteModel: (String) -> Unit = {},
    onClearBlackBoxLog: () -> Unit = {},
    onLockVault: () -> Unit
) {
    val context = LocalContext.current
    var showCycleResetDialog by remember { mutableStateOf(false) }
    var showAlphaDiagnostics by remember { mutableStateOf(false) }
    var fullName by remember(profile?.fullName) { mutableStateOf(profile?.fullName ?: "") }
    var dob by remember(profile?.dateOfBirthIso) { mutableStateOf(profile?.dateOfBirthIso ?: "") }
    var street by remember(profile?.streetAddress) { mutableStateOf(profile?.streetAddress ?: "") }
    var city by remember(profile?.city) { mutableStateOf(profile?.city ?: "") }
    var stateRegion by remember(profile?.stateRegion) { mutableStateOf(profile?.stateRegion ?: "") }
    var postal by remember(profile?.postalCode) { mutableStateOf(profile?.postalCode ?: "") }
    var photoPath by remember(profile?.photoLocalPath) { mutableStateOf(profile?.photoLocalPath) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val dir = File(context.filesDir, "profile").apply { mkdirs() }
            val dest = File(dir, "avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { dest.writeBytes(it.readNBytes(2 * 1024 * 1024)) }
            photoPath = dest.canonicalPath
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Account & Personal Profile", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Stored locally in SQLCipher AES-256 vault; structured for future server sync.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (photoPath != null) "Update Profile Photo (Saved)" else "Add Profile Photo")
            }
            OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = dob, onValueChange = { dob = it }, label = { Text("Date of Birth (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = street, onValueChange = { street = it }, label = { Text("Payment Street Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = stateRegion, onValueChange = { stateRegion = it }, label = { Text("State / Region") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = postal, onValueChange = { postal = it }, label = { Text("Postal Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            Button(
                onClick = {
                    val dobErr = InitialSetupStateMachine.validateDob(dob)
                    if (fullName.trim().length < 2) {
                        errorMsg = "Enter a valid full name."
                    } else if (dobErr != null) {
                        errorMsg = dobErr
                    } else {
                        errorMsg = null
                        onSaveProfile(
                            (profile ?: UserProfileEntity(userId = "local_user", fullName = fullName, usernameOrEmail = "", dateOfBirthIso = dob, streetAddress = street, city = city, stateRegion = stateRegion, postalCode = postal, setupCompleted = true))
                                .copy(
                                    fullName = fullName.trim(),
                                    dateOfBirthIso = dob.trim(),
                                    streetAddress = street.trim(),
                                    city = city.trim(),
                                    stateRegion = stateRegion.trim(),
                                    postalCode = postal.trim(),
                                    photoLocalPath = photoPath
                                )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text("Save Profile Changes") }
            OutlinedButton(onClick = onLockVault, modifier = Modifier.fillMaxWidth()) {
                Text("Lock Vault & Sign Out")
            }
        }
        if (cycleResetPreview != null || paydayCountdown != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Billing Cycle & Payday", style = MaterialTheme.typography.titleMedium)
                        paydayCountdown?.let { cd ->
                            Text(
                                text = "Payday mode: ${cd.scheduleType.label} (${cd.effectiveDaysUntilPayday} days remaining)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (cycleResetPreview != null) {
                            OutlinedButton(
                                onClick = { showCycleResetDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Start New Month / Reset Cycle")
                            }
                        }
                    }
                }
            }
        }
        // Alpha Tester Diagnostics toggle (#15, #17, #20)
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alpha Tester Diagnostics", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Hardware Self-Test, Local Model Manager & Black-Box Crash Log",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = showAlphaDiagnostics, onCheckedChange = { showAlphaDiagnostics = it })
                }
            }
        }
        if (showAlphaDiagnostics) {
            item {
                DiagnosticsPanel(
                    selfTestReport = selfTestReport,
                    isSelfTestRunning = isSelfTestRunning,
                    installedModels = installedModels,
                    freeStorageMb = freeStorageMb,
                    blackBoxEntryCount = blackBoxEntryCount,
                    blackBoxPreview = blackBoxPreview,
                    onRunSelfTest = onRunSelfTest,
                    onBuildShareableReport = onBuildShareableReport,
                    onImportModelUri = onImportModelUri,
                    onDeleteModel = onDeleteModel,
                    onClearBlackBoxLog = onClearBlackBoxLog
                )
            }
        }
    }

    if (showCycleResetDialog && cycleResetPreview != null) {
        CycleResetConfirmationDialog(
            preview = cycleResetPreview,
            onConfirm = {
                onConfirmCycleReset()
                showCycleResetDialog = false
            },
            onDismiss = { showCycleResetDialog = false }
        )
    }
}
