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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.whimsafe.app.ai.InstalledModelStatus
import com.whimsafe.app.data.local.UserProfileEntity
import com.whimsafe.app.diagnostics.HardwareSelfTestReport
import com.whimsafe.app.domain.CycleResetPreview
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.PaydayCountdownResult
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.domain.RegionalDateFormatter
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.domain.VaultMergeConflictPolicy
import com.whimsafe.app.domain.VaultRestoreMode
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumProof
import com.whimsafe.app.ui.components.CycleResetConfirmationDialog
import com.whimsafe.app.ui.components.InfoTooltipButton
import com.whimsafe.app.ui.components.RegionalDobTextField
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import com.whimsafe.app.ui.viewmodel.PendingRestorePreview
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
    activeSandboxPersona: SyntheticPersonaType? = null,
    pendingRestorePreview: PendingRestorePreview? = null,
    vaultChecksumProof: VaultChecksumProof? = null,
    onSaveProfile: (UserProfileEntity) -> Unit,
    onConfirmCycleReset: () -> Unit = {},
    onRunSelfTest: () -> Unit = {},
    onBuildShareableReport: () -> String = { "" },
    onImportModelUri: (Uri, String) -> Unit = { _, _ -> },
    onDeleteModel: (String) -> Unit = {},
    onClearBlackBoxLog: () -> Unit = {},
    onEnterSandboxPersona: (SyntheticPersonaType) -> Unit = {},
    onExitSandboxPersona: () -> Unit = {},
    onExportEncryptedBackup: (CharArray, (ByteArray) -> Unit) -> Unit = { _, _ -> },
    onStageEncryptedRestore: (ByteArray, CharArray) -> Unit = { _, _ -> },
    onSelectRestoreMode: (VaultRestoreMode) -> Unit = {},
    onSelectRestoreConflictPolicy: (VaultMergeConflictPolicy) -> Unit = {},
    onConfirmPendingRestore: () -> Unit = {},
    onDismissPendingRestore: () -> Unit = {},
    onComputeVaultChecksum: () -> Unit = {},
    onLockVault: () -> Unit
) {
    val context = LocalContext.current
    val regionalProfile = remember { RegionalComplianceEngine.detectProfile() }
    var showCycleResetDialog by remember { mutableStateOf(false) }
    var showAlphaDiagnostics by remember { mutableStateOf(false) }
    var showExportBackupDialog by remember { mutableStateOf(false) }
    var showRestorePassphraseDialog by remember { mutableStateOf(false) }
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var backupPassphrase by remember { mutableStateOf("") }
    var backupPassphraseConfirm by remember { mutableStateOf("") }
    var backupError by remember { mutableStateOf<String?>(null) }
    var fullName by remember(profile?.fullName) { mutableStateOf(profile?.fullName ?: "") }
    var dob by remember(profile?.dateOfBirthIso) { mutableStateOf(profile?.dateOfBirthIso ?: "") }
    var dobDigits by remember(profile?.dateOfBirthIso, regionalProfile.dateOrder) {
        mutableStateOf(RegionalDateFormatter.isoToRawDigits(profile?.dateOfBirthIso ?: "", regionalProfile.dateOrder))
    }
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
            context.contentResolver.openInputStream(uri)?.use { dest.writeBytes(it.readBoundedBytes(2 * 1024 * 1024)) }
            photoPath = dest.canonicalPath
        }
    }

    // SAF launcher for saving passphrase-encrypted `.whimsafe` offline backup (#16)
    val backupSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        val bytes = pendingExportBytes
        pendingExportBytes = null
        if (uri != null && bytes != null) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
    }

    // SAF launcher for opening a `.whimsafe` archive before passphrase entry (#16)
    val backupOpenLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                it.readBoundedBytes(VaultBackupCrypto.MAX_BACKUP_BYTES)
            }
            if (bytes != null && bytes.isNotEmpty()) {
                pendingRestoreBytes = bytes
                backupPassphrase = ""
                backupError = null
                showRestorePassphraseDialog = true
            }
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
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Full Name") },
                placeholder = { Text("e.g. Jordan Taylor", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            RegionalDobTextField(
                rawDigits = dobDigits,
                onRawDigitsChange = { digits ->
                    dobDigits = digits
                    dob = RegionalDateFormatter.digitsToIsoOrNull(digits, regionalProfile.dateOrder).orEmpty()
                },
                profile = regionalProfile
            )
            OutlinedTextField(
                value = street,
                onValueChange = { street = it },
                label = { Text("Payment Street Address") },
                placeholder = { Text("e.g. 742 Evergreen Terrace", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City") },
                placeholder = { Text("e.g. Maplewood", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = stateRegion,
                onValueChange = { stateRegion = it },
                label = { Text(regionalProfile.stateRegionLabel) },
                placeholder = { Text(regionalProfile.stateRegionExample, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = postal,
                onValueChange = { postal = it },
                label = { Text(regionalProfile.postalCodeLabel) },
                placeholder = { Text(regionalProfile.postalCodeExample, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Card(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Regional Security Compliance", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${regionalProfile.complianceFramework} • ${regionalProfile.dateOrder.patternLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    InfoTooltipButton(
                        title = regionalProfile.complianceFramework,
                        explanation = regionalProfile.complianceSummary
                    )
                }
            }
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
        // Encrypted Offline Backup & Restore (.whimsafe) card (#16)
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(WhimSafeIcons.VaultBackup, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                        Text("Encrypted Offline Backup (.whimsafe)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "AES-256-GCM + 210,000-iteration PBKDF2-HMAC-SHA256. Zero cloud upload — store your file on USB, Drive, or local storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Warning: Passphrases are never stored or recoverable. Losing your backup passphrase permanently locks the archive.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberCaution,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                backupPassphrase = ""
                                backupPassphraseConfirm = ""
                                backupError = null
                                showExportBackupDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export .whimsafe")
                        }
                        OutlinedButton(
                            onClick = { backupOpenLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(WhimSafeIcons.VaultRestore, contentDescription = null)
                            Text(" Restore", maxLines = 1)
                        }
                    }
                }
            }
        }
        // Zero-Data Vault Integrity Checksum card (#21)
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(WhimSafeIcons.VaultChecksum, contentDescription = null, tint = EmeraldPrimary)
                        Text("Zero-Data Vault Integrity Checksum", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Computes a deterministic SHA-256 proof of your financial tables with zero PII, ready for future Zero-Data Auth & Checksum Server sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    vaultChecksumProof?.let { proof ->
                        Text(
                            text = "SHA-256: ${proof.vaultSha256Hex.take(24)}… (${proof.totalRecordCount} records, v${proof.schemaVersion})",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = EmeraldPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = onComputeVaultChecksum,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify Integrity")
                    }
                }
            }
        }
        // Alpha Tester Diagnostics toggle (#15, #17, #18, #20)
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
                            "Hardware Self-Test, Local Model Manager, Synthetic Sandbox & Black-Box Log",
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
                    activeSandboxPersona = activeSandboxPersona,
                    onRunSelfTest = onRunSelfTest,
                    onBuildShareableReport = onBuildShareableReport,
                    onImportModelUri = onImportModelUri,
                    onDeleteModel = onDeleteModel,
                    onClearBlackBoxLog = onClearBlackBoxLog,
                    onEnterSandboxPersona = onEnterSandboxPersona,
                    onExitSandboxPersona = onExitSandboxPersona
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

    // Export Passphrase Dialog (#16)
    if (showExportBackupDialog) {
        AlertDialog(
            onDismissRequest = { showExportBackupDialog = false },
            title = { Text("Create Encrypted .whimsafe Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose a strong passphrase (min ${VaultBackupCrypto.MIN_PASSPHRASE_LENGTH} chars). It cannot be recovered if lost.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberCaution
                    )
                    OutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it; backupError = null },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = backupPassphraseConfirm,
                        onValueChange = { backupPassphraseConfirm = it; backupError = null },
                        label = { Text("Confirm Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    backupError?.let {
                        Text(it, color = CoralDanger, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val chars = backupPassphrase.toCharArray()
                    val err = VaultBackupCrypto.validatePassphrase(chars)
                    when {
                        err != null -> backupError = err
                        backupPassphrase != backupPassphraseConfirm -> backupError = "Passphrases do not match."
                        else -> {
                            showExportBackupDialog = false
                            backupPassphrase = ""
                            backupPassphraseConfirm = ""
                            onExportEncryptedBackup(chars) { encryptedBytes ->
                                pendingExportBytes = encryptedBytes
                                backupSaveLauncher.launch("whimsafe-backup.whimsafe")
                            }
                        }
                    }
                }) { Text("Encrypt & Save") }
            },
            dismissButton = {
                TextButton(onClick = { showExportBackupDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Restore Passphrase Dialog (#16)
    if (showRestorePassphraseDialog && pendingRestoreBytes != null) {
        AlertDialog(
            onDismissRequest = {
                showRestorePassphraseDialog = false
                pendingRestoreBytes = null
            },
            title = { Text("Unlock .whimsafe Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the backup passphrase to verify integrity and preview records before replacing your local vault.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it; backupError = null },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    backupError?.let {
                        Text(it, color = CoralDanger, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val raw = pendingRestoreBytes ?: return@Button
                    val chars = backupPassphrase.toCharArray()
                    showRestorePassphraseDialog = false
                    pendingRestoreBytes = null
                    backupPassphrase = ""
                    onStageEncryptedRestore(raw, chars)
                }) { Text("Verify & Preview") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestorePassphraseDialog = false
                    pendingRestoreBytes = null
                }) { Text("Cancel") }
            }
        )
    }

    // Intermediate Restore Preview Confirmation Dialog (#16 — Intelligent Merge vs Replace Vault)
    pendingRestorePreview?.let { preview ->
        val snap = preview.incomingSnapshot
        val isMerge = preview.selectedMode == VaultRestoreMode.INTELLIGENT_MERGE
        AlertDialog(
            onDismissRequest = onDismissPendingRestore,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Restore Encrypted Backup", modifier = Modifier.weight(1f))
                    InfoTooltipButton(
                        title = "Intelligent Merge vs Replace Vault",
                        explanation = "Intelligent Merge combines the backup with data already on this device — ideal when merging multi-device profiles or migrating after you have already added new accounts or expenses. Duplicate transactions, bills, debts, and merchant rules are skipped automatically.\n\nReplace Vault clears all current financial tables and loads the exact backup snapshot while keeping your local user profile."
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Archive signature & SHA-256 verified (Schema v${snap.schemaVersion}).",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Backup contents: ${snap.recordCountsSummary()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Restore Mode Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VaultRestoreMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preview.selectedMode == mode,
                                onClick = { onSelectRestoreMode(mode) },
                                label = { Text(mode.label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (isMerge) {
                        Text(
                            "Conflict tie-breaker (when an item exists on both devices):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VaultMergeConflictPolicy.entries.forEach { policy ->
                                FilterChip(
                                    selected = preview.conflictPolicy == policy,
                                    onClick = { onSelectRestoreConflictPolicy(policy) },
                                    label = { Text(policy.label, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text(
                            preview.conflictPolicy.summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Live Intermediate Merge Preview Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Live Merge Preview",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = OnEmeraldContainer
                                )
                                Text(
                                    text = preview.mergePlan.summaryLine(),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = OnEmeraldContainer
                                )
                                Text(
                                    text = preview.mergePlan.detailedBreakdownLine(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnEmeraldContainer
                                )
                                if (preview.mergePlan.conflictHighlights.isNotEmpty()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                    preview.mergePlan.conflictHighlights.take(4).forEach { note ->
                                        Text(
                                            text = "• $note",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OnEmeraldContainer
                                        )
                                    }
                                }
                                Text(
                                    text = preview.mergePlan.settingsResolutionSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnEmeraldContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    } else {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = AmberCaution.copy(alpha = 0.14f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Replace Vault will atomically clear and overwrite your current financial accounts, transactions, bills, budgets, debts, and settings with this backup while keeping your local user profile.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmPendingRestore,
                    colors = if (isMerge) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.buttonColors(containerColor = CoralDanger)
                    }
                ) {
                    Text(if (isMerge) "Merge Into Vault" else "Replace Vault")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPendingRestore) { Text("Cancel") }
            }
        )
    }
}

/**
 * API-26-compatible bounded stream reader replacing `InputStream.readNBytes(int)` (API 33+).
 * Caps memory allocation strictly at [maxBytes] to protect against oversized SAF document reads.
 */
internal fun java.io.InputStream.readBoundedBytes(maxBytes: Int): ByteArray {
    if (maxBytes <= 0) return ByteArray(0)
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var remaining = maxBytes
    while (remaining > 0) {
        val n = read(buf, 0, minOf(buf.size, remaining))
        if (n <= 0) break
        out.write(buf, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}
