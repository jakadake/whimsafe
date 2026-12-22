// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.whimsafe.app.ai.InstalledModelStatus
import com.whimsafe.app.ai.ModelVerificationStatus
import com.whimsafe.app.diagnostics.CheckSeverity
import com.whimsafe.app.diagnostics.HardwareSelfTestReport
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer

/**
 * Alpha Tester Diagnostics, Local Model Manager, and Black-Box Crash Log Panel
 * (Phase 2 #15, #17, #13, #20).
 *
 * Rendered inside `ProfileScreen` only when the user enables the "Alpha Tester Diagnostics"
 * switch so production UI stays clean while physical-device alpha telemetry is 1 tap away.
 */
@Composable
fun DiagnosticsPanel(
    selfTestReport: HardwareSelfTestReport?,
    isSelfTestRunning: Boolean,
    installedModels: List<InstalledModelStatus>,
    freeStorageMb: Long,
    blackBoxEntryCount: Int,
    blackBoxPreview: String,
    activeSandboxPersona: SyntheticPersonaType? = null,
    onRunSelfTest: () -> Unit,
    onBuildShareableReport: () -> String,
    onImportModelUri: (Uri, String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onClearBlackBoxLog: () -> Unit,
    onEnterSandboxPersona: (SyntheticPersonaType) -> Unit = {},
    onExitSandboxPersona: () -> Unit = {}
) {
    val context = LocalContext.current
    var pendingImportFileName by remember { mutableStateOf<String?>(null) }
    var showBlackBoxPreview by remember { mutableStateOf(false) }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val target = pendingImportFileName
        if (uri != null && target != null) {
            onImportModelUri(uri, target)
        }
        pendingImportFileName = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. HARDWARE & AI SELF-TEST CARD (#15)
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(WhimSafeIcons.Diagnostics, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                    Text("Hardware & AI Self-Test", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Checks StrongBox/TEE Keystore, RAM, Battery/Thermal Guard, SQLCipher latency, and Local AI readiness with zero PII.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onRunSelfTest,
                    enabled = !isSelfTestRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isSelfTestRunning) "Running Self-Test..." else "Run 1-Tap Self-Test")
                }
                if (isSelfTestRunning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                selfTestReport?.let { report ->
                    report.checks.forEach { item ->
                        HorizontalDivider()
                        val badgeColor = when (item.status) {
                            CheckSeverity.PASS -> EmeraldPrimary
                            CheckSeverity.WARN -> AmberCaution
                            CheckSeverity.INFO -> WhimSafeVisualTokens.CyanAccent
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(
                                "${item.status.name} • ${item.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor
                            )
                        }
                        Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = {
                            val bundle = onBuildShareableReport()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "WhimSafe PII-Free Diagnostic Report")
                                putExtra(Intent.EXTRA_TEXT, bundle)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share PII-Free Diagnostics"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Share PII-Free Diagnostic Bundle")
                    }
                }
            }
        }

        // 2. LOCAL MODEL MANAGER WITH SHA-256 & STORAGE CHECK (#13 & #17)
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
                        Icon(WhimSafeIcons.ModelManager, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                        Text("Local Model Manager", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "${freeStorageMb} MB free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "App-private filesDir/models/ storage with SHA-256 verification and automatic Thermal/Battery fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                installedModels.forEach { entry ->
                    HorizontalDivider()
                    val statusColor = when (entry.verification.status) {
                        ModelVerificationStatus.VERIFIED, ModelVerificationStatus.VERIFIED_UNPINNED -> EmeraldPrimary
                        ModelVerificationStatus.CHECKSUM_MISMATCH, ModelVerificationStatus.TOO_SMALL -> CoralDanger
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.spec.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${entry.spec.specializationTag} • ~${entry.spec.approxSizeMb} MB • Min ${entry.spec.minRamMb} MB RAM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                entry.verification.status.name.replace('_', ' '),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                        Text(entry.verification.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    pendingImportFileName = entry.spec.fileName
                                    modelPicker.launch(arrayOf("application/octet-stream", "*/*"))
                                }
                            ) {
                                Text("Import .task")
                            }
                            if (entry.verification.isLoadable || entry.verification.status == ModelVerificationStatus.CHECKSUM_MISMATCH) {
                                TextButton(onClick = { onDeleteModel(entry.spec.fileName) }) {
                                    Text("Remove", color = CoralDanger)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. LOCAL PII-SCRUBBED CRASH & FREEZE BLACK-BOX LOG (#20)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(WhimSafeIcons.BlackBoxLog, contentDescription = null, tint = OnEmeraldContainer)
                        Text("Black-Box Crash Log ($blackBoxEntryCount)", style = MaterialTheme.typography.titleMedium, color = OnEmeraldContainer)
                    }
                    Row {
                        if (blackBoxEntryCount > 0) {
                            TextButton(onClick = { showBlackBoxPreview = !showBlackBoxPreview }) {
                                Text(if (showBlackBoxPreview) "Hide" else "View")
                            }
                            TextButton(onClick = onClearBlackBoxLog) {
                                Text("Clear", color = CoralDanger)
                            }
                        }
                    }
                }
                Text(
                    "Rotating local 64 KB log scrubbed via DataAnonymizer + currency redaction. Zero cloud crash telemetry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnEmeraldContainer
                )
                AnimatedVisibility(visible = showBlackBoxPreview && blackBoxPreview.isNotBlank()) {
                    Text(
                        text = blackBoxPreview.takeLast(1200),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = OnEmeraldContainer
                    )
                }
            }
        }

        // 4. SYNTHETIC ALPHA STRESS-TEST PERSONAS — ISOLATED SANDBOX (#18)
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
                        Icon(WhimSafeIcons.SandboxPersona, contentDescription = null, tint = AmberCaution)
                        Text("Synthetic Alpha Personas (Sandbox)", style = MaterialTheme.typography.titleMedium)
                    }
                    if (activeSandboxPersona != null) {
                        TextButton(onClick = onExitSandboxPersona) {
                            Text("Exit Sandbox", color = AmberCaution, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(
                    "Loads deterministic PII-free stress profiles strictly in memory. Your real encrypted vault is never modified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SyntheticPersonaType.entries.forEach { persona ->
                    val isActive = activeSandboxPersona == persona
                    OutlinedButton(
                        onClick = { onEnterSandboxPersona(persona) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isActive) "${persona.title} (Active)" else persona.title,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isActive) AmberCaution else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = persona.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
