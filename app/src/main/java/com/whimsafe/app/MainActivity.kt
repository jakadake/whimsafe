// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.whimsafe.app.ai.LocalFinancialAnalyzer
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.UserProfileEntity
import com.whimsafe.app.data.remote.AuthResult
import com.whimsafe.app.domain.RegionalComplianceEngine
import com.whimsafe.app.security.BiometricLockManager
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.dismissKeyboardOnTapOutside
import com.whimsafe.app.ui.navigation.WhimSafeAppShell
import com.whimsafe.app.ui.screens.InitialSetupDialog
import com.whimsafe.app.ui.screens.WelcomeSplashScreen
import com.whimsafe.app.ui.theme.WhimSafeTheme
import com.whimsafe.app.ui.viewmodel.WhimSafeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {

    private var isVaultUnlocked by mutableStateOf(false)
    private var requiresDeviceLockSetup by mutableStateOf(false)
    private var lockErrorMessage by mutableStateOf<String?>(null)
    private var lastBackgroundedEpochMs: Long = 0L

    companion object {
        private const val AUTO_LOCK_TIMEOUT_MS = 60_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        val app = application as WhimSafeApplication
        setContent {
            WhimSafeTheme {
                val scope = rememberCoroutineScope()
                var needsInitialSetup by remember { mutableStateOf<Boolean?>(null) }
                var hasDismissedWelcomeSplash by remember { mutableStateOf(false) }
                var isEncryptingSetup by remember { mutableStateOf(false) }
                var setupSubmitError by remember { mutableStateOf<String?>(null) }
                var isSigningIn by remember { mutableStateOf(false) }
                var loginUser by remember { mutableStateOf("") }
                var loginPass by remember { mutableStateOf("") }
                var showLoginPass by remember { mutableStateOf(false) }
                val regionalProfile = remember { RegionalComplianceEngine.detectProfile() }

                LaunchedEffect(Unit) {
                    needsInitialSetup = !app.authProvider.hasRegisteredAccount()
                }

                when {
                    needsInitialSetup == true && !hasDismissedWelcomeSplash -> {
                        WelcomeSplashScreen(
                            onGetStarted = { hasDismissedWelcomeSplash = true }
                        )
                    }

                    needsInitialSetup == true -> {
                        InitialSetupDialog(
                            isSubmitting = isEncryptingSetup,
                            submitError = setupSubmitError,
                            onBackToWelcome = { hasDismissedWelcomeSplash = false },
                            onCompleteSetup = { setup ->
                                if (isEncryptingSetup) return@InitialSetupDialog
                                isEncryptingSetup = true
                                setupSubmitError = null
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val reg = app.authProvider.register(
                                                setup.profile.usernameOrEmail,
                                                setup.profile.password.toCharArray()
                                            )
                                            when (reg) {
                                                is AuthResult.Success -> {
                                                    app.repository.saveUserProfile(
                                                        UserProfileEntity(
                                                            userId = reg.session.userId,
                                                            fullName = setup.profile.fullName.trim(),
                                                            usernameOrEmail = reg.session.username,
                                                            dateOfBirthIso = setup.profile.dateOfBirthIso.trim(),
                                                            streetAddress = setup.profile.streetAddress.trim(),
                                                            city = setup.profile.city.trim(),
                                                            stateRegion = setup.profile.stateRegion.trim(),
                                                            postalCode = setup.profile.postalCode.trim(),
                                                            country = setup.profile.country.trim(),
                                                            photoLocalPath = setup.profile.photoLocalPath,
                                                            setupCompleted = true
                                                        )
                                                    )
                                                    app.repository.addOrUpdateAccount(
                                                        AccountEntity(
                                                            name = setup.startingCheckingName,
                                                            institution = setup.startingCheckingBank,
                                                            type = AccountType.CHECKING,
                                                            balanceCents = setup.startingCheckingBalanceCents
                                                        )
                                                    )
                                                    setup.importedBills.forEach { b ->
                                                        app.repository.addBill(
                                                            RecurringBillEntity(
                                                                name = b.name,
                                                                amountCents = b.amountCents,
                                                                dueDayOfMonth = b.dueDay,
                                                                accountId = 1L
                                                            )
                                                        )
                                                    }
                                                    if (setup.importedTransactions.isNotEmpty()) {
                                                        app.repository.importTransactions(setup.importedTransactions)
                                                    }
                                                    app.repository.updateSettings {
                                                        it.copy(
                                                            monthlyNetIncomeCents = setup.monthlyNetIncomeCents,
                                                            daysUntilNextPayday = setup.daysUntilNextPayday,
                                                            safetyCushionCents = setup.safetyCushionCents
                                                        )
                                                    }
                                                    val plan = LocalFinancialAnalyzer.generateBudget(
                                                        setup.monthlyNetIncomeCents,
                                                        setup.importedBills.map {
                                                            RecurringBillEntity(
                                                                name = it.name,
                                                                amountCents = it.amountCents,
                                                                dueDayOfMonth = it.dueDay,
                                                                accountId = 1L
                                                            )
                                                        },
                                                        emptyList(),
                                                        setup.budgetStrategy
                                                    )
                                                    app.repository.replaceBudgets(plan.categories)
                                                    null
                                                }
                                                is AuthResult.Error -> reg.message
                                                else -> "Unable to initialize encrypted vault."
                                            }
                                        }
                                    }
                                    isEncryptingSetup = false
                                    if (outcome.isSuccess && outcome.getOrNull() == null) {
                                        needsInitialSetup = false
                                        isVaultUnlocked = true
                                    } else {
                                        setupSubmitError = outcome.getOrNull()
                                            ?: outcome.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" }
                                            ?: "Vault encryption failed."
                                    }
                                }
                            }
                        )
                    }

                    isVaultUnlocked -> {
                        val vm: WhimSafeViewModel = viewModel(
                            factory = WhimSafeViewModel.Factory(app.repository, app.localAiEngine, app.hardwareSelfTestRunner)
                        )
                        WhimSafeAppShell(viewModel = vm, onLockVault = { isVaultUnlocked = false })
                    }

                    else -> {
                        Surface(modifier = Modifier.fillMaxSize().dismissKeyboardOnTapOutside()) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = "Vault Locked", tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("WhimSafe Login Challenge", style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    text = regionalProfile.complianceFramework,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = loginUser,
                                    onValueChange = { loginUser = it },
                                    label = { Text("Username or Email") },
                                    placeholder = { Text("e.g. jordan@example.com", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = loginPass,
                                    onValueChange = { loginPass = it },
                                    label = { Text("Vault Password") },
                                    placeholder = { Text("Enter your vault password", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
                                    visualTransformation = if (showLoginPass) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showLoginPass = !showLoginPass }) {
                                            Icon(
                                                imageVector = if (showLoginPass) WhimSafeIcons.PasswordHidden else WhimSafeIcons.PasswordVisible,
                                                contentDescription = if (showLoginPass) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                lockErrorMessage?.let { msg ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        if (isSigningIn) return@Button
                                        isSigningIn = true
                                        lockErrorMessage = null
                                        scope.launch {
                                            val res = withContext(Dispatchers.Default) {
                                                app.authProvider.login(loginUser, loginPass.toCharArray())
                                            }
                                            isSigningIn = false
                                            when (res) {
                                                is AuthResult.Success -> {
                                                    loginPass = ""
                                                    lockErrorMessage = null
                                                    isVaultUnlocked = true
                                                }
                                                is AuthResult.InvalidCredentials -> lockErrorMessage = "Invalid credentials (${res.remainingAttempts} attempts left)."
                                                is AuthResult.LockedOut -> lockErrorMessage = "Too many failed attempts. Try again in ${res.retryAfterSeconds}s."
                                                is AuthResult.Error -> lockErrorMessage = res.message
                                            }
                                        }
                                    },
                                    enabled = !isSigningIn && loginUser.isNotBlank() && loginPass.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (isSigningIn) "Verifying Vault Key..." else "Sign In") }
                                Spacer(modifier = Modifier.height(8.dp))
                                if (requiresDeviceLockSetup) {
                                    OutlinedButton(
                                        onClick = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Enable Device Lock for Biometrics") }
                                } else {
                                    OutlinedButton(onClick = { promptBiometricUnlock() }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Unlock with Biometrics")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundedEpochMs = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        if (isVaultUnlocked && lastBackgroundedEpochMs > 0L) {
            if (System.currentTimeMillis() - lastBackgroundedEpochMs >= AUTO_LOCK_TIMEOUT_MS) {
                isVaultUnlocked = false
            }
        }
    }

    private fun promptBiometricUnlock() {
        lockErrorMessage = null
        requiresDeviceLockSetup = false
        BiometricLockManager.authenticate(
            activity = this,
            onSuccess = { isVaultUnlocked = true },
            onNoDeviceLockEnrolled = {
                requiresDeviceLockSetup = true
                lockErrorMessage = "Enable a device PIN or biometric in Android Settings to use biometric unlock."
            },
            onFailure = { msg -> lockErrorMessage = msg }
        )
    }
}
