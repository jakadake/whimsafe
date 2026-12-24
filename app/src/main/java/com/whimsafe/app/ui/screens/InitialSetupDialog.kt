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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.whimsafe.app.domain.DocumentImportParser
import com.whimsafe.app.domain.InitialSetupState
import com.whimsafe.app.domain.InitialSetupStateMachine
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.domain.RegionalDateFormatter
import com.whimsafe.app.domain.SamplePdfStatementGenerator
import com.whimsafe.app.domain.SetupBillDraft
import com.whimsafe.app.domain.SetupStep
import com.whimsafe.app.domain.StatementParser
import com.whimsafe.app.security.PasswordHasher
import com.whimsafe.app.ui.components.BudgetStrategySelectorCard
import com.whimsafe.app.ui.components.CurrencyInputField
import com.whimsafe.app.ui.components.InfoTooltipButton
import com.whimsafe.app.ui.components.LivePasswordAuditCard
import com.whimsafe.app.ui.components.RegionalDobTextField
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.dismissKeyboardOnTapOutside
import com.whimsafe.app.ui.components.formatCurrency
import com.whimsafe.app.ui.components.parseCurrencyInputToCents
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import java.io.File

/**
 * Rebuilt 4-Step WhimSafe Onboarding & Encrypted Vault Setup Wizard.
 *
 * Human-Usability & Joinery Invariants:
 * - Tapping anywhere outside an active text field dismisses focus & collapses the soft keyboard.
 * - Vault Password runs a live auto-verification sweep on every keystroke, blocking weak or
 *   mismatched passwords in real time before the user ever taps Continue.
 * - Date of Birth accepts digits-only input auto-formatted in the device's regional order
 *   (e.g. `MM/DD/YYYY` in the US) while storing canonical ISO-8601 (`YYYY-MM-DD`) in SQLCipher.
 * - Every numeric field uses decoupled raw text state so backspacing never traps `"0.0"`.
 * - Step 2 includes a 1-tap Randomized Sample PDF Statement generator for instant live testing.
 * - Step 3 provides a working Recurring Bills builder with visible removable rows, clear
 *   "Due Day (1–31)" tooltips, and live visual Budget Strategy previews.
 */
@Composable
fun InitialSetupDialog(
    isSubmitting: Boolean = false,
    submitError: String? = null,
    onBackToWelcome: (() -> Unit)? = null,
    onCompleteSetup: (InitialSetupState) -> Unit
) {
    val context = LocalContext.current
    val regionalProfile = remember { RegionalComplianceEngine.detectProfile() }

    var setupState by remember {
        mutableStateOf(
            InitialSetupState(
                profile = com.whimsafe.app.domain.ProfileDraft(country = regionalProfile.regionDisplayName)
            )
        )
    }

    // Decoupled raw UI field states so backspacing never snaps back to "0.0"
    var dobDigits by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var startingBalanceText by remember { mutableStateOf("") }
    var monthlyIncomeText by remember { mutableStateOf("") }
    var safetyCushionText by remember { mutableStateOf("200") }
    var lastSamplePdfName by remember { mutableStateOf<String?>(null) }

    // Step 3 recurring bill draft inputs + explicit inline validation feedback
    var newBillName by remember { mutableStateOf("") }
    var newBillAmtText by remember { mutableStateOf("") }
    var newBillDueDayText by remember { mutableStateOf("") }
    var billInputError by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val dir = File(context.filesDir, "profile").apply { mkdirs() }
            val dest = File(dir, "avatar.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBoundedBytes(2 * 1024 * 1024)
                dest.writeBytes(bytes)
            }
            setupState = setupState.copy(profile = setupState.profile.copy(photoLocalPath = dest.canonicalPath))
        }
    }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "statement"
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                it.readBoundedBytes(DocumentImportParser.MAX_PDF_BYTES + 1)
            } ?: ByteArray(0)
            if (name.endsWith(".pdf", ignoreCase = true) || bytes.take(5).toByteArray().toString(Charsets.ISO_8859_1).startsWith("%PDF-")) {
                val res = DocumentImportParser.importPdfBytes(bytes, name, targetAccountId = 1L)
                setupState = InitialSetupStateMachine.attachImportedDocument(setupState, res)
                lastSamplePdfName = name
            } else {
                val csvText = bytes.take(StatementParser.MAX_CSV_CHARS).toByteArray().toString(Charsets.UTF_8)
                val parsed = StatementParser.parseCsv(csvText, targetAccountId = 1L)
                setupState = setupState.copy(
                    importedTransactions = setupState.importedTransactions + parsed.transactions,
                    validationError = if (parsed.transactions.isEmpty()) "No rows parsed from CSV." else null
                )
                lastSamplePdfName = name
            }
        }
    }

    // Live auto-verification sweep for Step 1 so the user never submits a broken form
    val livePasswordAudit = remember(
        setupState.profile.password,
        setupState.profile.confirmPassword,
        setupState.profile.usernameOrEmail,
        regionalProfile.minPasswordLength
    ) {
        PasswordHasher.evaluateLive(
            password = setupState.profile.password.toCharArray(),
            confirmPassword = setupState.profile.confirmPassword.toCharArray(),
            usernameOrEmail = setupState.profile.usernameOrEmail,
            minLength = regionalProfile.minPasswordLength
        )
    }

    val liveStep1Error = remember(setupState.profile, regionalProfile.minPasswordLength) {
        InitialSetupStateMachine.validateProfileStep(
            draft = setupState.profile,
            minPasswordLength = regionalProfile.minPasswordLength
        )
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .dismissKeyboardOnTapOutside(),
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Welcome to WhimSafe", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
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

                        // Regional Security & Compliance auto-configuration banner
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(WhimSafeIcons.RegionalShield, contentDescription = null, tint = OnEmeraldContainer)
                                    Column {
                                        Text(
                                            text = "${regionalProfile.regionDisplayName} • ${regionalProfile.dateOrder.patternLabel}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = OnEmeraldContainer
                                        )
                                        Text(
                                            text = regionalProfile.complianceFramework,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OnEmeraldContainer.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                                InfoTooltipButton(
                                    title = "Regional Security Compliance",
                                    explanation = "${regionalProfile.complianceFramework}\n\n${regionalProfile.complianceSummary}\n\n" +
                                        "Date entry/display is automatically set to ${regionalProfile.dateOrder.patternLabel} with ${regionalProfile.minPasswordLength}+ character complex vault passwords and ${regionalProfile.autoLockTimeoutSeconds}s idle auto-lock."
                                )
                            }
                        }

                        // 1-Tap Alpha Testing Auto-Fill Profile button (generates valid regional DOB & strong password)
                        OutlinedButton(
                            onClick = {
                                val sampleIso = "1992-04-15"
                                dobDigits = RegionalDateFormatter.isoToRawDigits(sampleIso, regionalProfile.dateOrder)
                                setupState = setupState.copy(
                                    profile = p.copy(
                                        fullName = "Jordan Taylor",
                                        usernameOrEmail = "tester@whimsafe.local",
                                        password = "Maple!River#2026",
                                        confirmPassword = "Maple!River#2026",
                                        dateOfBirthIso = sampleIso,
                                        streetAddress = "742 Evergreen Terrace",
                                        city = "Maplewood",
                                        stateRegion = if (regionalProfile.countryCode == "US") "MN" else regionalProfile.stateRegionExample.removePrefix("e.g. "),
                                        postalCode = if (regionalProfile.countryCode == "US") "55109" else regionalProfile.postalCodeExample.removePrefix("e.g. ")
                                    ),
                                    validationError = null
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Auto-Fill Test Profile (Alpha Testing)")
                        }

                        OutlinedTextField(
                            value = p.fullName,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(fullName = it), validationError = null) },
                            label = { Text("Full Name") },
                            placeholder = { Text("e.g. Jordan Taylor", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.usernameOrEmail,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(usernameOrEmail = it), validationError = null) },
                            label = { Text("Username or Email") },
                            placeholder = { Text("e.g. jordan@example.com", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.password,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(password = it), validationError = null) },
                            label = { Text("Vault Password (${regionalProfile.minPasswordLength}+ chars)") },
                            placeholder = { Text("e.g. Maple!River#2026", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) WhimSafeIcons.PasswordHidden else WhimSafeIcons.PasswordVisible,
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                    )
                                }
                            },
                            isError = p.password.isNotEmpty() && !livePasswordAudit.isPolicyValid,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = p.confirmPassword,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(confirmPassword = it), validationError = null) },
                            label = { Text("Confirm Vault Password") },
                            placeholder = { Text("Re-enter your vault password", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                    Icon(
                                        imageVector = if (showConfirmPassword) WhimSafeIcons.PasswordHidden else WhimSafeIcons.PasswordVisible,
                                        contentDescription = if (showConfirmPassword) "Hide confirm password" else "Show confirm password"
                                    )
                                }
                            },
                            isError = p.confirmPassword.isNotEmpty() && !livePasswordAudit.matchesConfirm,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Live Auto-Verification Password Sweep Card
                        LivePasswordAuditCard(
                            audit = livePasswordAudit,
                            hasTypedPassword = p.password.isNotEmpty(),
                            hasTypedConfirm = p.confirmPassword.isNotEmpty()
                        )

                        // Auto-punctuated Regional DOB Field (stores ISO YYYY-MM-DD internally)
                        RegionalDobTextField(
                            rawDigits = dobDigits,
                            onRawDigitsChange = { digits ->
                                dobDigits = digits
                                val iso = RegionalDateFormatter.digitsToIsoOrNull(digits, regionalProfile.dateOrder).orEmpty()
                                setupState = setupState.copy(
                                    profile = p.copy(dateOfBirthIso = iso),
                                    validationError = null
                                )
                            },
                            profile = regionalProfile
                        )

                        OutlinedTextField(
                            value = p.streetAddress,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(streetAddress = it), validationError = null) },
                            label = { Text("Payment Street Address") },
                            placeholder = { Text("e.g. 742 Evergreen Terrace", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = p.city,
                                onValueChange = { setupState = setupState.copy(profile = p.copy(city = it), validationError = null) },
                                label = { Text("City") },
                                placeholder = { Text("e.g. Maplewood", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = p.stateRegion,
                                onValueChange = { setupState = setupState.copy(profile = p.copy(stateRegion = it), validationError = null) },
                                label = { Text(regionalProfile.stateRegionLabel) },
                                placeholder = { Text(regionalProfile.stateRegionExample, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                                singleLine = true,
                                modifier = Modifier.weight(0.75f)
                            )
                        }
                        OutlinedTextField(
                            value = p.postalCode,
                            onValueChange = { setupState = setupState.copy(profile = p.copy(postalCode = it), validationError = null) },
                            label = { Text(regionalProfile.postalCodeLabel) },
                            placeholder = { Text(regionalProfile.postalCodeExample, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { photoPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (p.photoLocalPath != null) "Profile Photo Added (Change)" else "Add Profile Photo (Optional)")
                        }
                    }

                    SetupStep.BANKS_AND_DOCUMENTS -> {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Direct Bank Sync [WIP]", style = MaterialTheme.typography.titleMedium)
                                    InfoTooltipButton(
                                        title = "Why Direct Bank Sync Is WIP",
                                        explanation = "Alpha 2 has zero internet permissions so your financial data never leaves your phone. You can import PDF or CSV bank statements offline, or generate a random sample PDF below to test the importer right away."
                                    )
                                }
                                Text(
                                    setupState.directBankSyncStatus,
                                    style = MaterialTheme.typography.bodySmall,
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

                        // 1-tap Randomly Generated Sample PDF Statement for instant offline testing
                        OutlinedButton(
                            onClick = {
                                val generated = SamplePdfStatementGenerator.generate()
                                val parsed = DocumentImportParser.importPdfBytes(
                                    rawBytes = generated.pdfBytes,
                                    fileName = generated.fileName,
                                    targetAccountId = 1L
                                )
                                setupState = InitialSetupStateMachine.attachImportedDocument(setupState, parsed)
                                lastSamplePdfName = generated.fileName
                                if (startingBalanceText.isBlank()) {
                                    val dollars = generated.suggestedCheckingBalanceCents / 100.0
                                    startingBalanceText = "%.2f".format(dollars)
                                    setupState = setupState.copy(startingCheckingBalanceCents = generated.suggestedCheckingBalanceCents)
                                }
                                if (monthlyIncomeText.isBlank()) {
                                    val incDollars = generated.suggestedMonthlyIncomeCents / 100.0
                                    monthlyIncomeText = "%.2f".format(incDollars)
                                    setupState = setupState.copy(monthlyNetIncomeCents = generated.suggestedMonthlyIncomeCents)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(WhimSafeIcons.SamplePdf, contentDescription = null, tint = WhimSafeVisualTokens.CyanAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (lastSamplePdfName == null) "Generate & Import Random Sample PDF" else "Generate Another Random Sample PDF")
                        }

                        if (setupState.importedTransactions.isNotEmpty() || setupState.importedBills.isNotEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.55f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    lastSamplePdfName?.let {
                                        Text("Imported: $it", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = OnEmeraldContainer)
                                    }
                                    Text(
                                        "✓ ${setupState.importedTransactions.size} transactions & ${setupState.importedBills.size} bills parsed locally.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OnEmeraldContainer
                                    )
                                }
                            }
                        }

                        CurrencyInputField(
                            rawText = startingBalanceText,
                            onRawTextChange = { text ->
                                startingBalanceText = text
                                val cents = parseCurrencyInputToCents(text) ?: 0L
                                setupState = setupState.copy(startingCheckingBalanceCents = cents, validationError = null)
                            },
                            label = "Starting Checking Balance",
                            placeholderExample = "e.g. 2,450.00",
                            currencySymbol = regionalProfile.currencySymbol,
                            tooltipTitle = "Starting Checking Balance",
                            tooltipBody = "Enter your current spendable checking balance. WhimSafe subtracts your unpaid bills, reserves, and safety cushion from this number to calculate your Safe-to-Spend Whim Balance."
                        )
                    }

                    SetupStep.INCOME_BILLS_BUDGETS -> {
                        CurrencyInputField(
                            rawText = monthlyIncomeText,
                            onRawTextChange = { text ->
                                monthlyIncomeText = text
                                val cents = parseCurrencyInputToCents(text) ?: 0L
                                setupState = setupState.copy(monthlyNetIncomeCents = cents, validationError = null)
                            },
                            label = "Monthly Net (Take-Home) Income",
                            placeholderExample = "e.g. 4,800.00",
                            currencySymbol = regionalProfile.currencySymbol,
                            tooltipTitle = "Monthly Net Income",
                            tooltipBody = "Your average after-tax monthly take-home pay. Used to size your starter Needs, Fun/Whim, Savings, and Extra Debt buckets."
                        )

                        CurrencyInputField(
                            rawText = safetyCushionText,
                            onRawTextChange = { text ->
                                safetyCushionText = text
                                val cents = parseCurrencyInputToCents(text) ?: 0L
                                setupState = setupState.copy(safetyCushionCents = cents, validationError = null)
                            },
                            label = "Personal Safety Cushion",
                            placeholderExample = "e.g. 250.00",
                            currencySymbol = regionalProfile.currencySymbol,
                            tooltipTitle = "Personal Safety Cushion",
                            tooltipBody = "Extra cash buffer you never want to dip below (for surprise expenses). WhimSafe automatically locks this cushion out of your Safe-to-Spend Whim Balance."
                        )

                        // Interactive, visually distinct Budget Strategy selector with live dollar & % breakdown
                        BudgetStrategySelectorCard(
                            selected = setupState.budgetStrategy,
                            onSelect = { setupState = setupState.copy(budgetStrategy = it) },
                            monthlyIncomeCents = setupState.monthlyNetIncomeCents,
                            monthlyBillsCents = setupState.importedBills.sumOf { it.amountCents },
                            currencySymbol = regionalProfile.currencySymbol
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                        // Working Recurring Bills Builder with clear "Due Day (1-31)" explanation & visible list
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recurring Monthly Bills", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            InfoTooltipButton(
                                title = "Recurring Bills & Due Day (1–31)",
                                explanation = "Enter fixed bills you pay every month (e.g. Rent, Electric, Internet).\n\n" +
                                    "'Due Day (1–31)' is the calendar day of the month the bill is due (for example, 1 for the 1st of the month, or 15 for the 15th). " +
                                    "WhimSafe automatically reserves unpaid bills so you can never accidentally spend bill money on an impulse buy."
                            )
                        }

                        OutlinedTextField(
                            value = newBillName,
                            onValueChange = { newBillName = it; billInputError = null },
                            label = { Text("Bill Name") },
                            placeholder = { Text("e.g. Rent or Electric Utility", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            CurrencyInputField(
                                rawText = newBillAmtText,
                                onRawTextChange = { newBillAmtText = it; billInputError = null },
                                label = "Monthly Amount",
                                placeholderExample = "e.g. 1,450.00",
                                currencySymbol = regionalProfile.currencySymbol,
                                modifier = Modifier.weight(1.1f)
                            )
                            OutlinedTextField(
                                value = newBillDueDayText,
                                onValueChange = { v ->
                                    newBillDueDayText = v.filter { it.isDigit() }.take(2)
                                    billInputError = null
                                },
                                label = { Text("Due Day (1–31)") },
                                placeholder = { Text("e.g. 1", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                        billInputError?.let { err ->
                            Text(err, color = CoralDanger, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = {
                                val cleanName = newBillName.trim()
                                val amtCents = parseCurrencyInputToCents(newBillAmtText) ?: 0L
                                val parsedDay = newBillDueDayText.toIntOrNull()
                                when {
                                    cleanName.isEmpty() -> billInputError = "Enter a bill name (e.g. Rent or Internet)."
                                    amtCents <= 0L -> billInputError = "Enter a monthly amount greater than ${regionalProfile.currencySymbol}0."
                                    parsedDay == null || parsedDay !in 1..31 -> billInputError = "Enter a Due Day between 1 and 31 (day of month)."
                                    else -> {
                                        setupState = setupState.copy(
                                            importedBills = setupState.importedBills + SetupBillDraft(cleanName, amtCents, parsedDay),
                                            validationError = null
                                        )
                                        newBillName = ""
                                        newBillAmtText = ""
                                        newBillDueDayText = ""
                                        billInputError = null
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("+ Add Recurring Bill")
                        }

                        // Visible list of added bills with remove buttons & total
                        if (setupState.importedBills.isNotEmpty()) {
                            val totalBillsCents = setupState.importedBills.sumOf { it.amountCents }
                            Text(
                                text = "Added Bills (${setupState.importedBills.size}) • Total ${formatCurrency(totalBillsCents)}/mo",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = EmeraldPrimary
                            )
                            setupState.importedBills.forEachIndexed { idx, bill ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bill.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "${formatCurrency(bill.amountCents)} • Due day ${bill.dueDay} of month",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = {
                                            setupState = setupState.copy(
                                                importedBills = setupState.importedBills.filterIndexed { i, _ -> i != idx }
                                            )
                                        }) {
                                            Icon(WhimSafeIcons.RemoveItem, contentDescription = "Remove ${bill.name}", tint = CoralDanger)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SetupStep.REVIEW_AND_FINISH -> {
                        val displayDob = RegionalDateFormatter.isoToRegionalDisplay(
                            setupState.profile.dateOfBirthIso,
                            regionalProfile.dateOrder
                        )
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Profile: ${setupState.profile.fullName} (${setupState.profile.usernameOrEmail})", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Date of Birth: $displayDob (${regionalProfile.dateOrder.patternLabel}; stored as ${setupState.profile.dateOfBirthIso})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text("Region & Compliance: ${regionalProfile.complianceFramework}", style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                                Text("Starting Checking: ${formatCurrency(setupState.startingCheckingBalanceCents)}", style = MaterialTheme.typography.bodyMedium)
                                Text("Monthly Income: ${formatCurrency(setupState.monthlyNetIncomeCents)} • Cushion: ${formatCurrency(setupState.safetyCushionCents)}", style = MaterialTheme.typography.bodyMedium)
                                Text("Recurring Bills: ${setupState.importedBills.size} (${formatCurrency(setupState.importedBills.sumOf { it.amountCents })}/mo)", style = MaterialTheme.typography.bodyMedium)
                                Text("Imported Transactions: ${setupState.importedTransactions.size}", style = MaterialTheme.typography.bodyMedium)
                                Text("Budget Strategy: ${setupState.budgetStrategy.label}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Live helper hint on Step 1 when Continue is disabled so user knows exactly what's left
                if (setupState.step == SetupStep.ACCOUNT_AND_PROFILE && liveStep1Error != null) {
                    Text(
                        text = "Next required: $liveStep1Error",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                setupState.validationError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                submitError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                if (isSubmitting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (setupState.step != SetupStep.ACCOUNT_AND_PROFILE) {
                        OutlinedButton(
                            onClick = { setupState = InitialSetupStateMachine.previousStep(setupState) },
                            enabled = !isSubmitting
                        ) {
                            Text("Back")
                        }
                    } else if (onBackToWelcome != null) {
                        OutlinedButton(onClick = onBackToWelcome, enabled = !isSubmitting) {
                            Text("Back")
                        }
                    } else {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                    if (setupState.step != SetupStep.REVIEW_AND_FINISH) {
                        Button(
                            onClick = { setupState = InitialSetupStateMachine.nextStep(setupState) },
                            enabled = !isSubmitting && (setupState.step != SetupStep.ACCOUNT_AND_PROFILE || liveStep1Error == null)
                        ) {
                            Text("Continue")
                        }
                    } else {
                        Button(
                            onClick = { onCompleteSetup(setupState) },
                            enabled = !isSubmitting
                        ) {
                            Text(if (isSubmitting) "Encrypting Vault..." else "Encrypt & Finish Setup")
                        }
                    }
                }
            }
        }
    }
}
